/*
 * Non-blocking TLS client session for the Cat relay transport.
 *
 * Wraps BoringSSL around a connected socket, speaks SNI + ALPN "http/1.1"
 * (CDN edges pick h2 unless we say otherwise, and h2 Extended CONNECT is not
 * what the relay speaks), and either verifies the chain against a system
 * trust store or, when a pin is set, checks the peer's SPKI fingerprint
 * against it after the handshake. Both policies matter: the store path is
 * for public front domains, the pin path is what the signed address document
 * ships alongside an endpoint.
 *
 * Licensed with the rest of tgnet (GPL-2.0-or-later).
 */

#ifndef TLSX_H
#define TLSX_H

#include <stdint.h>
#include <string>

struct ssl_st;
struct ssl_ctx_st;
typedef struct ssl_st SSL;
typedef struct ssl_ctx_st SSL_CTX;

namespace tlsx {

// Result of one non-blocking operation.
enum Result {
    WantRead  = 0, // call again after the socket is readable
    WantWrite = 1, // call again after the socket is writable
    OK        = 2, // completed
    Error     = 3  // fatal: tear down
};

// Session owns the SSL handle for one connection. Never copy.
class Session {
public:
    Session();
    ~Session();

    // start begins a handshake to sniHost on the connected fd. pin is an
    // optional 32-byte SHA-256 of the peer's SubjectPublicKeyInfo; when set,
    // it replaces chain verification (which is the right trade for endpoints
    // that ship their own pin in the signed address document). Without a
    // pin, the system trust store is used and sniHost is required for
    // hostname verification.
    Result start(int fd, const std::string &sniHost, const uint8_t *pin, uint32_t pinLen);

    // handshake advances the handshake; call until it returns OK.
    Result handshake();

    // read/write report WantRead/WantWrite the same way; n receives the
    // byte count on OK (possibly 0).
    Result read(uint8_t *out, uint32_t outLen, uint32_t *n);
    Result write(const uint8_t *in, uint32_t inLen, uint32_t *n);

    // close sends close_notify. Best-effort.
    void close();

    bool ready() const { return established; }
    // lastError is a short description of the most recent failure, for logs.
    const std::string &lastError() const { return err; }

private:
    SSL_CTX *ctx = nullptr;
    SSL *ssl = nullptr;
    bool established = false;
    bool hasPin = false;
    uint8_t pin[32];
    std::string err;

    Result mapError(int ret);
    bool checkPin();
};

} // namespace tlsx

#endif
