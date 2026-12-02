package relay

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"sync"
	"time"
)

// Hello is the first binary frame on an accepted WS connection:
//
//	version(1) || timestamp_be64(8) || nonce(16) || mac(32)
//
// mac = HMAC-SHA256(secret, version || timestamp || nonce). Auth lives in the
// frame, not the HTTP request, so the upgrade looks like an ordinary app
// connection to anything watching the handshake (Trojan discipline).
const (
	HelloVersion  = 1
	HelloSize     = 1 + 8 + 16 + 32
	HelloTimeSkew = 5 * time.Minute
	NonceCacheTTL = 10 * time.Minute
	MaxNonces     = 1 << 16
)

type Auth struct {
	secret []byte

	mu     sync.Mutex
	nonces map[[16]byte]time.Time
}

func NewAuth(secret []byte) *Auth {
	return &Auth{secret: secret, nonces: make(map[[16]byte]time.Time)}
}

// Verify checks a hello frame: version, timestamp window, HMAC, and replay.
func (a *Auth) Verify(hello []byte, now time.Time) bool {
	if len(hello) != HelloSize || hello[0] != HelloVersion {
		return false
	}
	ts := int64(binary.BigEndian.Uint64(hello[1:9]))
	t := time.Unix(ts, 0)
	if skew := now.Sub(t); skew > HelloTimeSkew || -skew > HelloTimeSkew {
		return false
	}
	var nonce [16]byte
	copy(nonce[:], hello[9:25])
	mac := hello[25:]
	if !hmac.Equal(mac, a.mac(HelloVersion, ts, nonce)) {
		return false
	}
	return a.acceptNonce(nonce, now)
}

// DIAG returns which candidate key validates the hello, or "none". Temporary:
// it separates "wrong key material" from "nonce replay" and from a malformed
// frame, none of which Verify distinguishes from the outside.
func (a *Auth) DIAG(hello []byte) string {
	if len(hello) != HelloSize {
		return "frame-size"
	}
	ts := int64(binary.BigEndian.Uint64(hello[1:9]))
	var nonce [16]byte
	copy(nonce[:], hello[9:25])
	mac := hello[25:]
	// The document ships ÿ|flags|pin32|secret; a client that failed to
	// strip the pin would HMAC over the tail of that layout, so try the
	// layouts it could plausibly have used as the key.
	pin, _ := hex.DecodeString("b9c6f97f90e4fccbcb904d8a8af1d4a9ea28583cc8ff82de87ba1ab9b2880d1d")
	cands := map[string][]byte{
		"secret-bytes":    a.secret,
		"secret-hexascii": []byte(hex.EncodeToString(a.secret)),
		"pin+secret":      append(append([]byte{}, pin...), a.secret...),
		"full-secret-66":  append(append(append([]byte{0xff, 0x03}, pin...), a.secret...), nil...),
		"empty":           {},
	}
	for name, key := range cands {
		buf := make([]byte, 0, 25)
		buf = append(buf, HelloVersion)
		var be [8]byte
		binary.BigEndian.PutUint64(be[:], uint64(ts))
		buf = append(buf, be[:]...)
		buf = append(buf, nonce[:]...)
		h := hmac.New(sha256.New, key)
		h.Write(buf)
		if hmac.Equal(mac, h.Sum(nil)) {
			if a.acceptNonce(nonce, time.Now()) {
				return name
			}
			return name + " (nonce replay)"
		}
	}
	return "none"
}

func (a *Auth) mac(version byte, ts int64, nonce [16]byte) []byte {
	buf := make([]byte, 0, 1+8+16)
	buf = append(buf, version)
	var be [8]byte
	binary.BigEndian.PutUint64(be[:], uint64(ts))
	buf = append(buf, be[:]...)
	buf = append(buf, nonce[:]...)
	h := hmac.New(sha256.New, a.secret)
	h.Write(buf)
	return h.Sum(nil)
}

// acceptNonce records a nonce and rejects it if seen before. Expiry keeps the
// cache bounded between sweeps; the size cap collapses the table to itself if
// a peer floods nonces inside the time window.
func (a *Auth) acceptNonce(nonce [16]byte, now time.Time) bool {
	a.mu.Lock()
	defer a.mu.Unlock()
	for k, t := range a.nonces {
		if now.Sub(t) > NonceCacheTTL {
			delete(a.nonces, k)
		}
	}
	if _, seen := a.nonces[nonce]; seen {
		return false
	}
	if len(a.nonces) >= MaxNonces {
		a.nonces = make(map[[16]byte]time.Time)
	}
	a.nonces[nonce] = now
	return true
}

// NewHello builds a hello frame for the shared secret (client helper).
func NewHello(secret []byte, now time.Time) []byte {
	var nonce [16]byte
	if _, err := rand.Read(nonce[:]); err != nil {
		panic(err)
	}
	ver := byte(HelloVersion)
	ts := now.Unix()
	out := make([]byte, 0, HelloSize)
	out = append(out, ver)
	var be [8]byte
	binary.BigEndian.PutUint64(be[:], uint64(ts))
	out = append(out, be[:]...)
	out = append(out, nonce[:]...)
	out = append(out, (&Auth{secret: secret}).mac(ver, ts, nonce)...)
	return out
}
