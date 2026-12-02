package relay

import (
	"bytes"
	"context"
	"io"
	"log"
	"net"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/coder/websocket"
)

// echoUpstream is a stand-in Cat server: bytes in, bytes back.
func echoUpstream(t *testing.T) string {
	t.Helper()
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { ln.Close() })
	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			go func(c net.Conn) {
				defer c.Close()
				_, _ = io.Copy(c, c)
			}(c)
		}
	}()
	return ln.Addr().String()
}

func newTestServer(t *testing.T, secret []byte) (*Server, *httptest.Server) {
	t.Helper()
	srv := New(Config{
		Upstream:     echoUpstream(t),
		Secret:       secret,
		ProbeDelay:   10 * time.Millisecond,
		PingInterval: time.Hour, // keep pings out of the way
	}, log.New(io.Discard, "", 0))
	hs := httptest.NewServer(srv.Handler())
	t.Cleanup(hs.Close)
	return srv, hs
}

func dialWS(t *testing.T, hs *httptest.Server) *websocket.Conn {
	t.Cleanup(func() {}) // per-call close handled by tests
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	t.Cleanup(cancel)
	c, _, err := websocket.Dial(ctx, "ws://"+hs.Listener.Addr().String()+"/ws", nil)
	if err != nil {
		t.Fatalf("ws dial: %v", err)
	}
	t.Cleanup(func() { c.CloseNow() })
	return c
}

func TestRelayEndToEnd(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)
	_, hs := newTestServer(t, secret)
	c := dialWS(t, hs)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	if err := c.Write(ctx, websocket.MessageBinary, NewHello(secret, time.Now())); err != nil {
		t.Fatalf("hello write: %v", err)
	}
	payload := []byte("salam az cat")
	if err := c.Write(ctx, websocket.MessageBinary, payload); err != nil {
		t.Fatalf("payload write: %v", err)
	}
	typ, got, err := c.Read(ctx)
	if err != nil {
		t.Fatalf("echo read: %v", err)
	}
	if typ != websocket.MessageBinary || !bytes.Equal(got, payload) {
		t.Fatalf("echo mismatch: type=%v got=%q want=%q", typ, got, payload)
	}
}

func TestRelayRejectsBadHello(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)
	_, hs := newTestServer(t, secret)
	c := dialWS(t, hs)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	bad := NewHello(bytes.Repeat([]byte{0x43}, 32), time.Now())
	if err := c.Write(ctx, websocket.MessageBinary, bad); err != nil {
		t.Fatalf("bad hello write: %v", err)
	}
	_, _, err := c.Read(ctx)
	if err == nil {
		t.Fatal("bad hello was not closed")
	}
}

func TestFallbackServesCover(t *testing.T) {
	cover := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("cover-site"))
	}))
	t.Cleanup(cover.Close)

	secret := bytes.Repeat([]byte{0x42}, 32)
	srv := New(Config{
		Upstream:     echoUpstream(t),
		Secret:       secret,
		FallbackURL:  cover.URL,
		ProbeDelay:   10 * time.Millisecond,
		PingInterval: time.Hour,
	}, log.New(io.Discard, "", 0))
	hs := httptest.NewServer(srv.Handler())
	t.Cleanup(hs.Close)

	resp, err := http.Get(hs.URL + "/probe")
	if err != nil {
		t.Fatalf("probe get: %v", err)
	}
	defer resp.Body.Close()
	body, _ := io.ReadAll(resp.Body)
	if resp.StatusCode != http.StatusOK || !bytes.Contains(body, []byte("cover-site")) {
		t.Fatalf("fallback mismatch: status=%d body=%q", resp.StatusCode, body)
	}
}
