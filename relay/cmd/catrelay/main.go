// catrelay — a WS-to-TCP relay for The Cat.
//
// Terminates WebSocket sessions from Cat clients and pipes the raw byte
// stream to the Cat server over plain TCP. Sits behind a CDN (HTTP layer) so
// its front domain rides shared anycast IPs; unauthenticated probes are
// reverse-proxied to a real cover site.
//
// Config comes from environment variables:
//
//	CATRELAY_LISTEN=:443              bind address
//	CATRELAY_UPSTREAM=127.0.0.1:30001 Cat server
//	CATRELAY_SECRET=hex               shared auth secret (32 bytes = 64 hex)
//	CATRELAY_FALLBACK_URL=https://example.org   cover site for probes
//	CATRELAY_TLS_CERT=fullchain.pem   optional, leave empty behind a CDN
//	CATRELAY_TLS_KEY=privkey.pem
package main

import (
	"context"
	"encoding/hex"
	"fmt"
	"log"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/mrfelfel/the-cat/relay/internal/relay"
)

func main() {
	secretHex := os.Getenv("CATRELAY_SECRET")
	if secretHex == "" {
		fmt.Fprintln(os.Stderr, "CATRELAY_SECRET is required (hex, >=16 bytes)")
		os.Exit(2)
	}
	secret, err := hex.DecodeString(secretHex)
	if err != nil || len(secret) < 16 {
		fmt.Fprintln(os.Stderr, "CATRELAY_SECRET must be valid hex, >=16 bytes")
		os.Exit(2)
	}

	cfg := relay.Config{
		Listen:     env("CATRELAY_LISTEN", ":8443"),
		Upstream:   env("CATRELAY_UPSTREAM", "127.0.0.1:30001"),
		Secret:     secret,
		FallbackURL: os.Getenv("CATRELAY_FALLBACK_URL"),
		TLSCertFile: os.Getenv("CATRELAY_TLS_CERT"),
		TLSKeyFile:  os.Getenv("CATRELAY_TLS_KEY"),
		PingInterval: 25 * time.Second,
		WriteTimeout: 30 * time.Second,
		IdleTimeout:  10 * time.Minute,
	}

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	if err := relay.New(cfg, log.Default()).ListenAndServe(ctx); err != nil {
		log.Fatalf("catrelay: %v", err)
	}
}

func env(key, def string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return def
}
