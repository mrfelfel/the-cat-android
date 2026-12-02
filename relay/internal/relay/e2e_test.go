package relay

import (
	"bytes"
	"context"
	"encoding/binary"
	"io"
	"log"
	"net"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/coder/websocket"
)

// e2eEcho is a stand-in Cat server: echoes every byte back.
func e2eEcho(t *testing.T) string {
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

// e2eHello builds a hello frame exactly as the C++ client's wsproto does:
// version(1) || timestamp_be64(8) || nonce(16) || HMAC-SHA256(secret, …).
func e2eHello(t *testing.T, secret []byte) []byte {
	t.Helper()
	hello := NewHello(secret, time.Now())
	if len(hello) != HelloSize {
		t.Fatalf("hello size = %d, want %d", len(hello), HelloSize)
	}
	return hello
}

// e2eServer brings up a full relay against an echo upstream.
func e2eServer(t *testing.T, secret []byte) *httptest.Server {
	t.Helper()
	srv := New(Config{
		Upstream:       e2eEcho(t),
		Secret:         secret,
		ProbeDelay:     10 * time.Millisecond,
		PingInterval:   time.Hour,
		PollHold:       200 * time.Millisecond,
		SessionMaxIdle: time.Hour,
	}, log.New(io.Discard, "", 0))
	hs := httptest.NewServer(srv.Handler())
	t.Cleanup(hs.Close)
	return hs
}

// ---------------------------------------------------------------------------
// WebSocket envelope
// ---------------------------------------------------------------------------

// TestE2EWSAuthThenEcho runs the full client sequence the C++ wsproto path
// performs: upgrade, hello, payload, echo.
func TestE2EWSAuthThenEcho(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)
	hs := e2eServer(t, secret)

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	c, _, err := websocket.Dial(ctx, "ws://"+hs.Listener.Addr().String()+"/ws", nil)
	if err != nil {
		t.Fatalf("ws dial: %v", err)
	}
	defer c.CloseNow()

	hello := e2eHello(t, secret)
	if err := c.Write(ctx, websocket.MessageBinary, hello); err != nil {
		t.Fatalf("hello write: %v", err)
	}

	payload := []byte("mtproto-bytes-through-the-relay")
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

// TestE2EWSMultipleMessages streams several messages and checks ordering.
func TestE2EWSMultipleMessages(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)
	hs := e2eServer(t, secret)

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	c, _, err := websocket.Dial(ctx, "ws://"+hs.Listener.Addr().String()+"/ws", nil)
	if err != nil {
		t.Fatalf("ws dial: %v", err)
	}
	defer c.CloseNow()

	if err := c.Write(ctx, websocket.MessageBinary, e2eHello(t, secret)); err != nil {
		t.Fatalf("hello: %v", err)
	}
	const n = 5
	for i := 0; i < n; i++ {
		msg := []byte{byte(i), 0xAA, 0xBB}
		if err := c.Write(ctx, websocket.MessageBinary, msg); err != nil {
			t.Fatalf("write %d: %v", i, err)
		}
		typ, got, err := c.Read(ctx)
		if err != nil {
			t.Fatalf("read %d: %v", i, err)
		}
		if typ != websocket.MessageBinary || !bytes.Equal(got, msg) {
			t.Fatalf("msg %d: type=%v got=%q want=%q", i, typ, got, msg)
		}
	}
}

// TestE2EWSReplayRejected checks the relay rejects a reused hello (replay).
func TestE2EWSReplayRejected(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)
	hs := e2eServer(t, secret)

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	hello := e2eHello(t, secret)

	// First use: accepted.
	c1, _, err := websocket.Dial(ctx, "ws://"+hs.Listener.Addr().String()+"/ws", nil)
	if err != nil {
		t.Fatalf("dial 1: %v", err)
	}
	defer c1.CloseNow()
	if err := c1.Write(ctx, websocket.MessageBinary, hello); err != nil {
		t.Fatalf("hello 1: %v", err)
	}
	if err := c1.Write(ctx, websocket.MessageBinary, []byte("ok")); err != nil {
		t.Fatalf("payload 1: %v", err)
	}
	if _, _, err := c1.Read(ctx); err != nil {
		t.Fatalf("echo 1: %v", err)
	}

	// Replay: must be closed.
	c2, _, err := websocket.Dial(ctx, "ws://"+hs.Listener.Addr().String()+"/ws", nil)
	if err != nil {
		t.Fatalf("dial 2: %v", err)
	}
	defer c2.CloseNow()
	if err := c2.Write(ctx, websocket.MessageBinary, hello); err != nil {
		t.Fatalf("hello 2 write: %v", err)
	}
	if _, _, err := c2.Read(ctx); err == nil {
		t.Fatal("replayed hello was accepted")
	}
}

// ---------------------------------------------------------------------------
// HTTP long-poll envelope
// ---------------------------------------------------------------------------

// TestE2ELongPollAuthThenEcho runs the full long-poll sequence: session,
// push, poll (echo), quiet poll.
func TestE2ELongPollAuthThenEcho(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)
	hs := e2eServer(t, secret)
	hello := e2eHello(t, secret)

	// POST /v1/session — body is the raw hello frame (binary, as the C++
	// client sends it).
	resp, err := http.Post(hs.URL+"/v1/session", "application/octet-stream", bytes.NewReader(hello))
	if err != nil {
		t.Fatalf("session: %v", err)
	}
	body, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("session status = %d body=%q", resp.StatusCode, body)
	}
	sid := extractSID(body)
	if sid == "" {
		t.Fatalf("no sid in session reply: %q", body)
	}

	// POST /v1/push — client→server bytes.
	payload := []byte("long-poll-bytes")
	preq, _ := http.NewRequest(http.MethodPost, hs.URL+"/v1/push", bytes.NewReader(payload))
	preq.Header.Set("X-Cat-Sid", sid)
	presp, err := http.DefaultClient.Do(preq)
	if err != nil {
		t.Fatalf("push: %v", err)
	}
	presp.Body.Close()
	if presp.StatusCode != http.StatusNoContent {
		t.Fatalf("push status = %d", presp.StatusCode)
	}

	// GET /v1/poll — the echo comes back.
	var (
		got  []byte
		next int64
	)
	for i := 0; i < 50; i++ {
		greq, _ := http.NewRequest(http.MethodGet, hs.URL+"/v1/poll?from=0&hold=200", nil)
		greq.Header.Set("X-Cat-Sid", sid)
		gresp, err := http.DefaultClient.Do(greq)
		if err != nil {
			t.Fatalf("poll: %v", err)
		}
		got, _ = io.ReadAll(gresp.Body)
		gresp.Body.Close()
		if gresp.StatusCode == http.StatusOK && len(got) > 0 {
			if v := gresp.Header.Get("X-Cat-Next"); v != "" {
				n, _ := parseInt64(v)
				next = n
			}
			break
		}
		time.Sleep(10 * time.Millisecond)
	}
	if !bytes.Equal(got, payload) {
		t.Fatalf("poll echo = %q, want %q", got, payload)
	}
	if next != int64(len(payload)) {
		t.Fatalf("X-Cat-Next = %d, want %d", next, len(payload))
	}

	// Quiet poll: no new data → 204.
	qreq, _ := http.NewRequest(http.MethodGet, hs.URL+"/v1/poll?from="+itoa64(next)+"&hold=50", nil)
	qreq.Header.Set("X-Cat-Sid", sid)
	qresp, err := http.DefaultClient.Do(qreq)
	if err != nil {
		t.Fatalf("quiet poll: %v", err)
	}
	qresp.Body.Close()
	if qresp.StatusCode != http.StatusNoContent {
		t.Fatalf("quiet poll status = %d, want 204", qresp.StatusCode)
	}
}

// TestE2ELongPollReplayRejected checks a reused hello is refused.
func TestE2ELongPollReplayRejected(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)
	hs := e2eServer(t, secret)
	hello := e2eHello(t, secret)

	// First use: accepted.
	resp, err := http.Post(hs.URL+"/v1/session", "application/octet-stream", bytes.NewReader(hello))
	if err != nil {
		t.Fatalf("session 1: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("session 1 status = %d", resp.StatusCode)
	}

	// Replay: refused.
	resp2, err := http.Post(hs.URL+"/v1/session", "application/octet-stream", bytes.NewReader(hello))
	if err != nil {
		t.Fatalf("session 2: %v", err)
	}
	resp2.Body.Close()
	if resp2.StatusCode == http.StatusOK {
		t.Fatal("replayed hello accepted")
	}
}

// TestE2ELongPollProbeFallsToCover checks an unauthenticated probe gets the
// cover site, not a protocol error.
func TestE2ELongPollProbeFallsToCover(t *testing.T) {
	cover := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("innocent"))
	}))
	t.Cleanup(cover.Close)

	secret := bytes.Repeat([]byte{0x42}, 32)
	srv := New(Config{
		Upstream:    e2eEcho(t),
		Secret:      secret,
		ProbeDelay:  10 * time.Millisecond,
		FallbackURL: cover.URL,
		PingInterval: time.Hour,
		PollHold:    200 * time.Millisecond,
	}, log.New(io.Discard, "", 0))
	hs := httptest.NewServer(srv.Handler())
	t.Cleanup(hs.Close)

	// Bad hello → fallback.
	resp, err := http.Post(hs.URL+"/v1/session", "application/octet-stream",
		bytes.NewReader(e2eHello(t, bytes.Repeat([]byte{0x43}, 32))))
	if err != nil {
		t.Fatalf("probe: %v", err)
	}
	defer resp.Body.Close()
	body, _ := io.ReadAll(resp.Body)
	if !strings.Contains(string(body), "innocent") {
		t.Fatalf("probe got %q, want cover site", body)
	}
}

// TestE2EFallbackRewritesPathToCover pins the path-rewrite: a probe hitting
// /ws must land on the cover's front page ("/"), not recurse into the same
// path — which is exactly the loop a same-host deployment (nginx /ws →
// relay → cover on the same domain) would otherwise hit.
func TestE2EFallbackRewritesPathToCover(t *testing.T) {
	var gotPath string
	cover := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotPath = r.URL.Path
		_, _ = w.Write([]byte("front page"))
	}))
	t.Cleanup(cover.Close)

	secret := bytes.Repeat([]byte{0x42}, 32)
	srv := New(Config{
		Upstream:     e2eEcho(t),
		Secret:       secret,
		ProbeDelay:   10 * time.Millisecond,
		FallbackURL:  cover.URL,
		PingInterval: time.Hour,
		PollHold:     200 * time.Millisecond,
	}, log.New(io.Discard, "", 0))
	hs := httptest.NewServer(srv.Handler())
	t.Cleanup(hs.Close)

	client := &http.Client{Timeout: 2 * time.Second}
	resp, err := client.Get(hs.URL + "/ws?probe=1")
	if err != nil {
		t.Fatalf("probe /ws: %v", err)
	}
	defer resp.Body.Close()
	body, _ := io.ReadAll(resp.Body)
	if resp.StatusCode != http.StatusOK || !strings.Contains(string(body), "front page") {
		t.Fatalf("probe /ws: status=%d body=%q", resp.StatusCode, body)
	}
	if gotPath != "/" {
		t.Fatalf("cover saw path %q, want / (path must be rewritten to break loops)", gotPath)
	}
}

// ---------------------------------------------------------------------------
// TLS envelope (WSS through a self-signed relay)
// ---------------------------------------------------------------------------

// TestE2EWSThroughTLS runs the WS sequence over a real TLS listener with a
// self-signed cert — the same shape as a CDN edge talking to the relay.
func TestE2EWSThroughTLS(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)

	srv := New(Config{
		Upstream:    e2eEcho(t),
		Secret:      secret,
		ProbeDelay:  10 * time.Millisecond,
		PingInterval: time.Hour,
		PollHold:    200 * time.Millisecond,
	}, log.New(io.Discard, "", 0))

	// httptest.StartTLS generates its own self-signed cert and ts.Client()
	// trusts it — same shape as a CDN edge terminating TLS in front of us.
	ts := httptest.NewUnstartedServer(srv.Handler())
	ts.StartTLS()

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	c, _, err := websocket.Dial(ctx, "wss://"+ts.Listener.Addr().String()+"/ws", &websocket.DialOptions{
		HTTPClient: ts.Client(),
	})
	if err != nil {
		t.Fatalf("wss dial: %v", err)
	}
	defer c.CloseNow()

	if err := c.Write(ctx, websocket.MessageBinary, e2eHello(t, secret)); err != nil {
		t.Fatalf("hello: %v", err)
	}
	payload := []byte("through-tls")
	if err := c.Write(ctx, websocket.MessageBinary, payload); err != nil {
		t.Fatalf("payload: %v", err)
	}
	typ, got, err := c.Read(ctx)
	if err != nil {
		t.Fatalf("echo: %v", err)
	}
	if typ != websocket.MessageBinary || !bytes.Equal(got, payload) {
		t.Fatalf("echo mismatch: type=%v got=%q want=%q", typ, got, payload)
	}
}

// ---------------------------------------------------------------------------
// helpers
// ---------------------------------------------------------------------------

func extractSID(body []byte) string {
	// body is {"sid":"…"}
	s := string(body)
	i := strings.Index(s, `"sid"`)
	if i < 0 {
		return ""
	}
	s = s[i+5:]
	i = strings.Index(s, `"`)
	if i < 0 {
		return ""
	}
	s = s[i+1:]
	j := strings.Index(s, `"`)
	if j < 0 {
		return ""
	}
	return s[:j]
}

func parseInt64(s string) (int64, error) {
	var n int64
	for _, c := range s {
		if c < '0' || c > '9' {
			return 0, nil
		}
		n = n*10 + int64(c-'0')
	}
	return n, nil
}

func itoa64(n int64) string {
	if n == 0 {
		return "0"
	}
	var b [20]byte
	i := len(b)
	for n > 0 {
		i--
		b[i] = byte('0' + n%10)
		n /= 10
	}
	return string(b[i:])
}

// Ensure binary import is used for the hello timestamp helpers above.
var _ = binary.BigEndian
var _ = context.Background

// TestE2EHelloLayoutMatchesClient pins the byte layout the C++ wsproto
// builds: version(1) || timestamp_be64(8) || nonce(16) || mac(32). If either
// side drifts, auth breaks in the field — this is the contract check.
func TestE2EHelloLayoutMatchesClient(t *testing.T) {
	secret := []byte("0123456789abcdef") // 16 bytes, like a shared secret
	now := time.Unix(1700000000, 0)
	hello := NewHello(secret, now)

	if len(hello) != HelloSize {
		t.Fatalf("hello size = %d, want %d", len(hello), HelloSize)
	}
	if hello[0] != 1 {
		t.Fatalf("version = %d, want 1", hello[0])
	}
	// timestamp is big-endian unix seconds at offset 1.
	ts := int64(binary.BigEndian.Uint64(hello[1:9]))
	if ts != now.Unix() {
		t.Fatalf("timestamp = %d, want %d", ts, now.Unix())
	}
	// mac is HMAC-SHA256(secret, version||timestamp||nonce) over bytes 0..25.
	mac := hello[25:]
	if len(mac) != 32 {
		t.Fatalf("mac length = %d, want 32", len(mac))
	}
	// A fresh Verify must accept this exact layout.
	a := NewAuth(secret)
	if !a.Verify(hello, now) {
		t.Fatal("layout-verified hello rejected")
	}
}
