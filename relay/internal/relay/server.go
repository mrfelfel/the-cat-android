package relay

import (
	"context"
	"crypto/tls"
	"encoding/binary"
	"fmt"
	"log"
	"net"
	"net/http"
	"net/http/httputil"
	"net/url"
	"os"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/coder/websocket"
)

type Config struct {
	// Listen is the bind address, e.g. ":443" or ":8443".
	Listen string
	// Upstream is the Cat server address the relay pipes to, "host:port".
	Upstream string
	// Secret is the shared auth secret for hello frames.
	Secret []byte
	// FallbackURL is where unauthenticated probes are reverse-proxied
	// (a real, innocuous HTTPS site). Empty closes them after a delay.
	FallbackURL string
	// ProbeDelay is how long a failed probe waits before close when no
	// FallbackURL is configured — makes active probing look like loss.
	ProbeDelay time.Duration
	// TLSCert/TLSCertFile enable TLS on the listener (leave empty when a
	// CDN edge terminates TLS and the relay sits on plain HTTP).
	TLSCertFile string
	TLSKeyFile  string
	// PingInterval between server WS pings; CDN idle timeouts need <=30s.
	PingInterval time.Duration
	// WriteTimeout bounds a blocked upstream->WS write so a slow client
	// cannot pin a relay goroutine forever.
	WriteTimeout time.Duration
	// IdleTimeout closes the whole session after this much silence on the
	// upstream side (0 disables).
	IdleTimeout time.Duration
	// MaxMessageBytes is the largest accepted WS message (frame body).
	MaxMessageBytes int64
	// SessionMaxIdle expires an HTTP long-poll session after this much
	// silence (no poll, push, or upstream data).
	SessionMaxIdle time.Duration
	// PollHold is how long GET /v1/poll waits for data before answering
	// empty (204). Keep it under CDN idle limits — default 25s.
	PollHold time.Duration
}

func (c *Config) defaults() {
	if c.ProbeDelay == 0 {
		c.ProbeDelay = 2 * time.Second
	}
	if c.PingInterval == 0 {
		c.PingInterval = 25 * time.Second
	}
	if c.WriteTimeout == 0 {
		c.WriteTimeout = 30 * time.Second
	}
	if c.MaxMessageBytes == 0 {
		c.MaxMessageBytes = 1 << 20
	}
	if c.SessionMaxIdle == 0 {
		c.SessionMaxIdle = 2 * time.Minute
	}
	if c.PollHold == 0 {
		c.PollHold = 25 * time.Second
	}
}

// Server is a WS-to-TCP relay with probe-resistant fallback, plus an HTTP
// long-poll envelope on /v1/* for when WS is blocked.
type Server struct {
	cfg      Config
	auth     *Auth
	log      *log.Logger
	sessions *sessionSet
	// debug turns on per-frame diagnostics (the first-chunk hex dump, close
	// detail). Off by default: a busy relay would drown its own log.
	debug bool

	mu    sync.Mutex
	conns int
}

// sessionSeq names sessions in order so a burst of reconnects can be read as
// a sequence rather than a wall of identical client addresses.
var sessionSeq atomic.Uint64

func New(cfg Config, logger *log.Logger) *Server {
	cfg.defaults()
	if logger == nil {
		logger = log.Default()
	}
	s := &Server{
		cfg:      cfg,
		auth:     NewAuth(cfg.Secret),
		log:      logger,
		sessions: newSessionSet(),
		debug:    os.Getenv("CATRELAY_DEBUG") != "",
	}
	go s.sessionJanitor()
	return s
}

func (s *Server) sessionJanitor() {
	t := time.NewTicker(30 * time.Second)
	defer t.Stop()
	for range t.C {
		s.sessions.sweep(time.Now(), s.cfg.SessionMaxIdle)
	}
}

// Handler returns the HTTP handler: WS upgrade and /v1/* long-poll on the
// relay paths, or the fallback site for anything else.
func (s *Server) Handler() http.Handler {
	mux := http.NewServeMux()
	s.registerHTTP(mux)
	mux.HandleFunc("/", s.handle)
	return mux
}

func (s *Server) handle(w http.ResponseWriter, r *http.Request) {
	if !isWebSocketUpgrade(r) || r.URL.Path != "/ws" {
		s.fallback(w, r)
		return
	}
	c, err := websocket.Accept(w, r, &websocket.AcceptOptions{
		// RFC 6455 subset: no extensions (deflate is unevenly implemented on
		// CDN edges), subprotocol stays empty.
		CompressionMode: websocket.CompressionDisabled,
		OriginPatterns:  []string{"*"},
	})
	if err != nil {
		s.log.Printf("upgrade failed from %s: %v", clientIP(r), err)
		return
	}
	// The client speaks binary frames only; anything else is a probe or a bug.
	c.SetReadLimit(s.cfg.MaxMessageBytes)
	defer c.CloseNow()

	ctx := r.Context()
	if s.cfg.IdleTimeout > 0 {
		var cancel context.CancelFunc
		ctx, cancel = context.WithTimeout(ctx, s.cfg.IdleTimeout)
		defer cancel()
	}

	up, err := net.DialTimeout("tcp", s.cfg.Upstream, 10*time.Second)
	if err != nil {
		s.log.Printf("upstream dial %s failed: %v", s.cfg.Upstream, err)
		// Close like a flaky network, not like a protocol error.
		_ = c.Close(websocket.StatusTryAgainLater, "")
		return
	}
	defer up.Close()

	s.track(1)
	defer s.track(-1)

	// A short per-session id makes the open/close pair greppable: the client
	// reconnects in bursts and the client address is the same for all of them.
	sid := fmt.Sprintf("s%d", sessionSeq.Add(1))
	s.log.Printf("transport=ws session=%s open from %s (live %d)", sid, clientIP(r), s.live())

	// Auth deadline: the hello must arrive quickly or the socket dies. A
	// real client sends it as the first frame; a probe usually hangs.
	hctx, hcancel := context.WithTimeout(ctx, 10*time.Second)
	defer hcancel()
	typ, hello, err := c.Read(hctx)
	if err != nil || typ != websocket.MessageBinary || !s.auth.Verify(hello, time.Now()) {
		// Say what arrived, not just that it failed: a wrong first frame, a
		// stale clock and a bad MAC all look identical from the outside.
		var detail string
		if len(hello) >= 9 {
			ts := int64(binary.BigEndian.Uint64(hello[1:9]))
			detail = fmt.Sprintf("len=%d ver=%d ts=%d skew=%s", len(hello), hello[0], ts,
				time.Since(time.Unix(ts, 0)).Round(time.Second))
		} else {
			detail = fmt.Sprintf("len=%d", len(hello))
		}
		s.log.Printf("auth failed from %s (type=%v, %s, key=%s)", clientIP(r), typ, detail, s.auth.DIAG(hello))
		// Silent, slow death: no signature for a probe to learn from.
		select {
		case <-time.After(s.cfg.ProbeDelay):
		case <-ctx.Done():
		}
		_ = c.Close(websocket.StatusPolicyViolation, "")
		return
	}

	err = s.pump(ctx, sid, c, up)
	if err != nil && ctx.Err() == nil {
		s.log.Printf("session=%s ended: %v", sid, err)
	}
	_ = c.Close(websocket.StatusNormalClosure, "")
}

// pump moves bytes between the authenticated WS client and the raw TCP
// upstream. WS message boundaries are a client/relay convenience only; the
// Cat server stream is byte-oriented, so payloads are reassembled as a stream.
// The WS conn is safe for concurrent writers, so data and keepalive pings
// share it without a serializer.
func (s *Server) pump(ctx context.Context, sid string, c *websocket.Conn, up net.Conn) (retErr error) {
	ctx, cancel := context.WithCancel(ctx)
	defer cancel()

	errc := make(chan error, 3)

	var (
		msgsIn, msgsOut   atomic.Uint64
		bytesIn, bytesOut atomic.Uint64
	)
	started := time.Now()
	// One close line per session, always: which side ended it, why, how long
	// it lived and how much it moved. Every earlier question ("did the client
	// leave or the server?") is answered here instead of guessed.
	defer func() {
		s.log.Printf("session=%s closed after %s msgs_in=%d up=%dB down=%dB err=%v (live %d)",
			sid, time.Since(started).Round(time.Millisecond),
			msgsIn.Load(), bytesIn.Load(), bytesOut.Load(), retErr, s.live())
	}()

	// WS -> upstream
	go func() {
		defer up.Close() // EOF the upstream when the client leaves
		first := true
		for {
			typ, msg, err := c.Read(ctx)
			if err != nil {
				errc <- fmt.Errorf("ws read: %w", err)
				return
			}
			if typ != websocket.MessageBinary || len(msg) == 0 {
				continue
			}
			msgsIn.Add(1)
			bytesIn.Add(uint64(len(msg)))
			if first {
				first = false
				if s.debug {
					head := msg
					if len(head) > 64 {
						head = head[:64]
					}
					s.log.Printf("session=%s upstream first chunk len=%d first64=%x", sid, len(msg), head)
				}
			}
			_ = up.SetWriteDeadline(time.Now().Add(s.cfg.WriteTimeout))
			if _, err := up.Write(msg); err != nil {
				errc <- fmt.Errorf("upstream write: %w", err)
				return
			}
		}
	}()

	// upstream -> WS, chunked into modest messages: CDN edges and middleboxes
	// treat huge messages differently, and a lost chunk costs less.
	go func() {
		defer c.CloseNow()
		buf := make([]byte, 32*1024)
		for {
			n, err := up.Read(buf)
			if n > 0 {
				msgsOut.Add(1)
				bytesOut.Add(uint64(n))
				if s.debug {
					s.log.Printf("session=%s upstream->ws chunk len=%d", sid, n)
				}
				wctx, wcancel := context.WithTimeout(ctx, s.cfg.WriteTimeout)
				werr := c.Write(wctx, websocket.MessageBinary, buf[:n])
				wcancel()
				if werr != nil {
					errc <- fmt.Errorf("ws write: %w", werr)
					return
				}
			}
			if err != nil {
				errc <- fmt.Errorf("upstream read: %w", err)
				return
			}
		}
	}()

	// WS keepalive: CDN idle timeouts drop quiet sessions; pings hold them.
	go func() {
		tick := time.NewTicker(s.cfg.PingInterval)
		defer tick.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-tick.C:
				pctx, pcancel := context.WithTimeout(ctx, s.cfg.WriteTimeout)
				err := c.Ping(pctx)
				pcancel()
				if err != nil {
					errc <- err
					return
				}
			}
		}
	}()

	select {
	case err := <-errc:
		cancel()
		return err
	case <-ctx.Done():
		return ctx.Err()
	}
}

func (s *Server) readIdle() time.Duration {
	if s.cfg.IdleTimeout > 0 {
		return s.cfg.IdleTimeout
	}
	return 60 * time.Second
}

func (s *Server) fallback(w http.ResponseWriter, r *http.Request) {
	if s.cfg.FallbackURL == "" {
		// No cover site: behave like a dead host.
		select {
		case <-time.After(s.cfg.ProbeDelay):
		case <-r.Context().Done():
		}
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	target, err := url.Parse(s.cfg.FallbackURL)
	if err != nil {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	// Always fetch the cover site's front page as a plain GET, never the
	// path or method the probe used. Three reasons: the probe sees an
	// innocuous page instead of a protocol error; a POST to a static cover
	// would get a 405 that reads as "something special lives here"; and —
	// when the cover is the same host that fronts this relay — stripping
	// the path breaks what would otherwise be an infinite proxy loop
	// (nginx /ws → relay → cover /ws → nginx → …).
	rp := httputil.NewSingleHostReverseProxy(target)
	rp.Transport = &http.Transport{
		TLSClientConfig: &tls.Config{MinVersion: tls.VersionTLS12},
		// Never leak the probe's identity upstream.
		Proxy: nil,
	}
	req, err := http.NewRequestWithContext(r.Context(), http.MethodGet, target.Scheme+"://"+target.Host+"/", nil)
	if err != nil {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	req.Host = target.Host
	rp.ServeHTTP(w, req)
}

func (s *Server) track(delta int) {
	s.mu.Lock()
	s.conns += delta
	s.mu.Unlock()
}

func (s *Server) live() int {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.conns
}

func isWebSocketUpgrade(r *http.Request) bool {
	return strings.EqualFold(r.Header.Get("Upgrade"), "websocket")
}

func clientIP(r *http.Request) string {
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return host
}

// ListenAndServe runs the configured server until ctx is cancelled.
func (s *Server) ListenAndServe(ctx context.Context) error {
	srv := &http.Server{
		Addr:              s.cfg.Listen,
		Handler:           s.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
	}
	// Shut down on ctx without killing live sessions abruptly.
	go func() {
		<-ctx.Done()
		shctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		_ = srv.Shutdown(shctx)
	}()
	s.log.Printf("listening on %s -> %s (fallback %q)", s.cfg.Listen, s.cfg.Upstream, s.cfg.FallbackURL)
	if s.cfg.TLSCertFile != "" && s.cfg.TLSKeyFile != "" {
		return srv.ListenAndServeTLS(s.cfg.TLSCertFile, s.cfg.TLSKeyFile)
	}
	return srv.ListenAndServe()
}
