package relay

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"strconv"
	"time"
)

// HTTP long-poll transport: the fallback envelope when WS is blocked.
//
//	POST /v1/session   body=hello frame          → {"sid":"…"}   (new session)
//	POST /v1/push      body=bytes                → 204            (client→server)
//	GET  /v1/poll?sid=&from=                      → bytes + X-Cat-Next, or 204
//
// Stream offsets are byte counts of the server→client stream; the client
// re-polls from the X-Cat-Next it last saw, so nothing is lost between polls.
// Everything else falls through to the probe-resistant cover site.

const defaultPollHold = 25 * time.Second // well under CDN idle limits

func (s *Server) registerHTTP(mux *http.ServeMux) {
	mux.HandleFunc("/v1/session", s.handleSession)
	mux.HandleFunc("/v1/push", s.handlePush)
	mux.HandleFunc("/v1/poll", s.handlePoll)
}

type sessionResp struct {
	SID string `json:"sid"`
}

func (s *Server) handleSession(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		s.fallback(w, r)
		return
	}
	body, err := io.ReadAll(io.LimitReader(r.Body, HelloSize+1))
	if err != nil || !s.auth.Verify(body, time.Now()) {
		s.log.Printf("http session auth failed from %s", clientIP(r))
		// Same blind spot as the WS path: a probe gets the cover site, never
		// a protocol error to learn from. Restore the body first — the
		// reverse proxy needs it to look like a real request.
		r.Body = io.NopCloser(bytes.NewReader(body))
		s.fallback(w, r)
		return
	}
	up, err := net.DialTimeout("tcp", s.cfg.Upstream, 10*time.Second)
	if err != nil {
		s.log.Printf("upstream dial %s failed: %v", s.cfg.Upstream, err)
		http.Error(w, "try again later", http.StatusServiceUnavailable)
		return
	}
	id, err := newSessionID()
	if err != nil {
		up.Close()
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	sess := newSession(id, up, s.sessions)
	s.sessions.add(sess)
	s.track(1)
	sess.onClose = func() {
		s.track(-1)
		s.log.Printf("http session %s closed (live %d)", id, s.live())
	}
	s.log.Printf("transport=http-long-poll session %s open from %s (live %d)", id, clientIP(r), s.live())

	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	_ = json.NewEncoder(w).Encode(sessionResp{SID: id})
}

func (s *Server) handlePush(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		s.fallback(w, r)
		return
	}
	sess := s.lookup(w, r)
	if sess == nil {
		return
	}
	body, err := io.ReadAll(io.LimitReader(r.Body, s.cfg.MaxMessageBytes))
	if err != nil {
		http.Error(w, "bad request", http.StatusBadRequest)
		return
	}
	if err := sess.Push(body); err != nil {
		if errors.Is(err, errSessionClosed) {
			http.Error(w, "gone", http.StatusGone)
		} else {
			http.Error(w, "upstream error", http.StatusBadGateway)
		}
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

func (s *Server) handlePoll(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		s.fallback(w, r)
		return
	}
	sess := s.lookup(w, r)
	if sess == nil {
		return
	}
	from, err := strconv.ParseInt(r.URL.Query().Get("from"), 10, 64)
	if err != nil || from < 0 {
		http.Error(w, "bad request", http.StatusBadRequest)
		return
	}

	hold := s.cfg.PollHold
	if hold <= 0 {
		hold = defaultPollHold
	}
	// The client may ask for a shorter hold (it owns the keepalive budget);
	// it may never ask for longer than the operator configured.
	if v := r.URL.Query().Get("hold"); v != "" {
		if ms, err := strconv.Atoi(v); err == nil && ms > 0 {
			req := time.Duration(ms) * time.Millisecond
			if req < hold {
				hold = req
			}
		}
	}
	ctx, cancel := context.WithTimeout(r.Context(), hold)
	defer cancel()
	deadline := time.Now().Add(hold)

	// Bridge the deadline onto the request context so a client disconnect
	// ends the hold immediately.
	waitDone := make(chan struct{})
	var (
		data  []byte
		done  bool
		werr  error
	)
	go func() {
		defer close(waitDone)
		data, done, werr = sess.WaitData(from, deadline)
	}()
	select {
	case <-waitDone:
	case <-ctx.Done():
		if ctx.Err() == context.DeadlineExceeded {
			// Hold elapsed with no data: empty 204 is the quiet-poll answer.
			w.WriteHeader(http.StatusNoContent)
			return
		}
		return // client hung up
	}

	if werr != nil {
		if errors.Is(werr, errSessionGone) || errors.Is(werr, errBadOffset) {
			// Offset is in the past or far ahead: client must resync.
			http.Error(w, "gone", http.StatusGone)
		} else {
			http.Error(w, "internal error", http.StatusInternalServerError)
		}
		return
	}
	if done && len(data) == 0 {
		// Session ended: tell the client to stop re-polling.
		w.WriteHeader(http.StatusGone)
		return
	}
	w.Header().Set("X-Cat-Next", strconv.FormatInt(from+int64(len(data)), 10))
	w.Header().Set("Content-Type", "application/octet-stream")
	w.Header().Set("Cache-Control", "no-store")
	if len(data) == 0 {
		w.WriteHeader(http.StatusNoContent)
		return
	}
	// Explicit length: net/http would switch to chunked for anything over its
	// 2 KiB sniff buffer, and the client codec reads Content-Length only.
	w.Header().Set("Content-Length", strconv.Itoa(len(data)))
	_, _ = w.Write(data)
}

// lookup resolves the session from the X-Cat-Sid header and writes an error
// response when it is missing or expired.
func (s *Server) lookup(w http.ResponseWriter, r *http.Request) *Session {
	id := r.Header.Get("X-Cat-Sid")
	if id == "" {
		http.Error(w, "bad request", http.StatusBadRequest)
		return nil
	}
	sess := s.sessions.get(id)
	if sess == nil {
		http.Error(w, "gone", http.StatusGone)
		return nil
	}
	return sess
}
