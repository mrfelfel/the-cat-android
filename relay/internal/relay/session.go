package relay

import (
	"crypto/rand"
	"encoding/hex"
	"errors"
	"net"
	"sync"
	"time"
)

var (
	errSessionClosed = errors.New("session closed")
	errSessionGone   = errors.New("session gone")
	errBadOffset     = errors.New("bad stream offset")
)

// Session is one HTTP long-poll tunnel: a raw TCP upstream plus a stream
// buffer the client pulls from in order. Offsets are byte offsets into the
// upstream->client stream, so a half-delivered poll response is recoverable
// (the client re-polls from where it stopped).
type Session struct {
	id      string
	up      net.Conn
	sess    *sessionSet
	created time.Time
	onClose func()

	mu     sync.Mutex
	buf    []byte // stream bytes not yet acked by the client
	base   int64  // stream offset of buf[0]
	closed bool
	wait   chan struct{} // closed+replaced whenever buf or closed changes
	last   time.Time
}

func newSession(id string, up net.Conn, set *sessionSet) *Session {
	s := &Session{
		id:      id,
		up:      up,
		sess:    set,
		created: time.Now(),
		wait:    make(chan struct{}),
		last:    time.Now(),
	}
	go s.readUpstream()
	return s
}

func (s *Session) readUpstream() {
	buf := make([]byte, 32*1024)
	for {
		n, err := s.up.Read(buf)
		if n > 0 {
			s.append(buf[:n])
		}
		if err != nil {
			s.Close()
			return
		}
	}
}

func (s *Session) append(b []byte) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.closed {
		return
	}
	s.buf = append(s.buf, b...)
	s.last = time.Now()
	// A client that stops polling must not grow the relay's memory.
	if len(s.buf) > maxStreamBuffer {
		s.closed = true
		s.up.Close()
	} else {
		s.broadcastLocked()
	}
}

func (s *Session) broadcastLocked() {
	close(s.wait)
	s.wait = make(chan struct{})
}

// WaitData blocks until the stream past offset `from` has bytes, the session
// closes, or the deadline passes. Returns what it found.
func (s *Session) WaitData(from int64, deadline time.Time) ([]byte, bool, error) {
	for {
		s.mu.Lock()
		s.last = time.Now()
		if s.closed && len(s.buf) == 0 {
			s.mu.Unlock()
			return nil, true, nil
		}
		off := from - s.base
		if off < 0 {
			s.mu.Unlock()
			return nil, false, errSessionGone
		}
		if off > int64(len(s.buf)) {
			s.mu.Unlock()
			return nil, false, errBadOffset
		}
		if off < int64(len(s.buf)) {
			n := int64(len(s.buf)) - off
			if n > maxPollChunk {
				n = maxPollChunk
			}
			out := make([]byte, n)
			copy(out, s.buf[off:off+n])
			s.mu.Unlock()
			return out, false, nil
		}
		// Nothing past `from` yet. Everything before it is acked — drop it.
		if off > 0 {
			s.buf = s.buf[off:]
			s.base = from
		}
		if s.closed {
			s.mu.Unlock()
			return nil, true, nil
		}
		w := s.wait
		s.mu.Unlock()

		d := time.Until(deadline)
		if d <= 0 {
			return nil, false, nil
		}
		timer := time.NewTimer(d)
		select {
		case <-w:
			timer.Stop()
		case <-timer.C:
			return nil, false, nil
		}
	}
}

// Push writes client bytes to the upstream server stream.
func (s *Session) Push(b []byte) error {
	s.mu.Lock()
	if s.closed {
		s.mu.Unlock()
		return errSessionClosed
	}
	s.last = time.Now()
	s.mu.Unlock()
	_ = s.up.SetWriteDeadline(time.Now().Add(30 * time.Second))
	_, err := s.up.Write(b)
	if err != nil {
		s.Close()
	}
	return err
}

// Close ends the session and its upstream. Idempotent.
func (s *Session) Close() {
	s.mu.Lock()
	if s.closed {
		s.mu.Unlock()
		return
	}
	s.closed = true
	s.broadcastLocked()
	s.mu.Unlock()
	s.up.Close()
	if s.sess != nil {
		s.sess.remove(s.id)
	}
	if s.onClose != nil {
		s.onClose()
	}
}

func (s *Session) idleSince(now time.Time) time.Duration {
	s.mu.Lock()
	defer s.mu.Unlock()
	return now.Sub(s.last)
}

const (
	maxStreamBuffer = 2 << 20 // cap on un-acked upstream bytes per session
	maxPollChunk    = 64 << 10
)

// sessionSet is the live-session table with expiry.
type sessionSet struct {
	mu      sync.Mutex
	sessions map[string]*Session
}

func newSessionSet() *sessionSet {
	return &sessionSet{sessions: make(map[string]*Session)}
}

func (t *sessionSet) add(s *Session) {
	t.mu.Lock()
	t.sessions[s.id] = s
	t.mu.Unlock()
}

func (t *sessionSet) get(id string) *Session {
	t.mu.Lock()
	defer t.mu.Unlock()
	return t.sessions[id]
}

func (t *sessionSet) remove(id string) {
	t.mu.Lock()
	delete(t.sessions, id)
	t.mu.Unlock()
}

// sweep closes sessions idle longer than maxAge.
func (t *sessionSet) sweep(now time.Time, maxAge time.Duration) {
	t.mu.Lock()
	var stale []*Session
	for _, s := range t.sessions {
		if s.idleSince(now) > maxAge {
			stale = append(stale, s)
		}
	}
	t.mu.Unlock()
	for _, s := range stale {
		s.Close()
	}
}

func newSessionID() (string, error) {
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		return "", err
	}
	return hex.EncodeToString(b[:]), nil
}
