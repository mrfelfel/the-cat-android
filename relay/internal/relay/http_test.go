package relay

import (
	"bytes"
	"encoding/json"
	"io"
	"log"
	"net/http"
	"net/http/httptest"
	"strconv"
	"testing"
	"time"
)

func newHTTPTestServer(t *testing.T) (*httptest.Server, []byte) {
	t.Helper()
	secret := bytes.Repeat([]byte{0x42}, 32)
	srv := New(Config{
		Upstream:       echoUpstream(t),
		Secret:         secret,
		ProbeDelay:     10 * time.Millisecond,
		SessionMaxIdle: time.Hour,
		PollHold:       200 * time.Millisecond,
	}, log.New(io.Discard, "", 0))
	hs := httptest.NewServer(srv.Handler())
	t.Cleanup(hs.Close)
	return hs, secret
}

func openSession(t *testing.T, hs *httptest.Server, secret []byte) string {
	t.Helper()
	resp, err := http.Post(hs.URL+"/v1/session", "application/octet-stream", bytes.NewReader(NewHello(secret, time.Now())))
	if err != nil {
		t.Fatalf("session post: %v", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		body, _ := io.ReadAll(resp.Body)
		t.Fatalf("session status = %d body=%q", resp.StatusCode, body)
	}
	var sr sessionResp
	if err := json.NewDecoder(resp.Body).Decode(&sr); err != nil || sr.SID == "" {
		t.Fatalf("session decode: %v %q", err, sr.SID)
	}
	return sr.SID
}

func pollOnce(t *testing.T, hs *httptest.Server, sid string, from int64) (int, []byte, int64) {
	t.Helper()
	req, _ := http.NewRequest(http.MethodGet, hs.URL+"/v1/poll?sid="+sid+"&from="+strconv.FormatInt(from, 10), nil)
	req.Header.Set("X-Cat-Sid", sid)
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("poll: %v", err)
	}
	defer resp.Body.Close()
	body, _ := io.ReadAll(resp.Body)
	next := from
	if v := resp.Header.Get("X-Cat-Next"); v != "" {
		n, _ := strconv.ParseInt(v, 10, 64)
		next = n
	}
	return resp.StatusCode, body, next
}

func push(t *testing.T, hs *httptest.Server, sid string, payload []byte) int {
	t.Helper()
	req, _ := http.NewRequest(http.MethodPost, hs.URL+"/v1/push", bytes.NewReader(payload))
	req.Header.Set("X-Cat-Sid", sid)
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("push: %v", err)
	}
	defer resp.Body.Close()
	return resp.StatusCode
}

func TestHTTPPollPushEcho(t *testing.T) {
	hs, secret := newHTTPTestServer(t)
	sid := openSession(t, hs, secret)

	payload := []byte("salam az poll")
	if code := push(t, hs, sid, payload); code != http.StatusNoContent {
		t.Fatalf("push status = %d, want 204", code)
	}

	// Poll until the echo arrives (may need one attempt after push is flushed).
	var (
		code int
		body []byte
		next int64
	)
	for i := 0; i < 50; i++ {
		code, body, next = pollOnce(t, hs, sid, 0)
		if len(body) > 0 {
			break
		}
		time.Sleep(10 * time.Millisecond)
	}
	if code != http.StatusOK || !bytes.Equal(body, payload) {
		t.Fatalf("poll echo mismatch: status=%d body=%q want=%q", code, body, payload)
	}
	if next != int64(len(payload)) {
		t.Fatalf("next = %d, want %d", next, len(payload))
	}

	// From the returned offset there is nothing new: quiet 204.
	code, body, _ = pollOnce(t, hs, sid, next)
	if code != http.StatusNoContent || len(body) != 0 {
		t.Fatalf("quiet poll: status=%d body=%q", code, body)
	}
}

func TestHTTPPollOffsetsResume(t *testing.T) {
	hs, secret := newHTTPTestServer(t)
	sid := openSession(t, hs, secret)

	if code := push(t, hs, sid, []byte("abcdef")); code != http.StatusNoContent {
		t.Fatalf("push status = %d", code)
	}
	// First poll at offset 0 returns the whole echo.
	var body []byte
	for i := 0; i < 50 && len(body) == 0; i++ {
		_, body, _ = pollOnce(t, hs, sid, 0)
		if len(body) == 0 {
			time.Sleep(10 * time.Millisecond)
		}
	}
	if !bytes.Equal(body, []byte("abcdef")) {
		t.Fatalf("body = %q", body)
	}
	// Resuming at 3 repeats the tail — offset semantics are byte-based.
	_, body, _ = pollOnce(t, hs, sid, 3)
	if !bytes.Equal(body, []byte("def")) {
		t.Fatalf("resume body = %q, want def", body)
	}
}

func TestHTTPSessionAuthRequired(t *testing.T) {
	hs, secret := newHTTPTestServer(t)
	bad := NewHello(bytes.Repeat([]byte{0x43}, 32), time.Now())
	resp, err := http.Post(hs.URL+"/v1/session", "application/octet-stream", bytes.NewReader(bad))
	if err != nil {
		t.Fatalf("session post: %v", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusOK {
		t.Fatal("bad hello was accepted")
	}
	_ = secret
}

func TestHTTPSessionGone(t *testing.T) {
	hs, _ := newHTTPTestServer(t)
	req, _ := http.NewRequest(http.MethodGet, hs.URL+"/v1/poll?from=0", nil)
	req.Header.Set("X-Cat-Sid", "deadbeef")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("poll: %v", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusGone {
		t.Fatalf("unknown sid status = %d, want 410", resp.StatusCode)
	}
}
