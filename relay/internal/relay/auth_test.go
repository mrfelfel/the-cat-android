package relay

import (
	"bytes"
	"testing"
	"time"
)

func TestHelloRoundTrip(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)
	now := time.Now()
	hello := NewHello(secret, now)
	if len(hello) != HelloSize {
		t.Fatalf("hello size = %d, want %d", len(hello), HelloSize)
	}
	a := NewAuth(secret)
	if !a.Verify(hello, now) {
		t.Fatal("fresh hello rejected")
	}
	if a.Verify(hello, now) {
		t.Fatal("replayed hello accepted")
	}
}

func TestHelloRejects(t *testing.T) {
	secret := bytes.Repeat([]byte{0x42}, 32)
	other := bytes.Repeat([]byte{0x43}, 32)
	now := time.Now()

	a := NewAuth(secret)

	if a.Verify(NewHello(other, now), now) {
		t.Fatal("wrong-secret hello accepted")
	}
	if a.Verify(NewHello(secret, now.Add(-10*time.Minute)), now) {
		t.Fatal("stale hello accepted")
	}
	if a.Verify(NewHello(secret, now.Add(10*time.Minute)), now) {
		t.Fatal("future hello accepted")
	}
	short := NewHello(secret, now)[:10]
	if a.Verify(short, now) {
		t.Fatal("truncated hello accepted")
	}
}
