/*
 * Non-blocking TLS client session for the Cat relay transport. See tlsx.h.
 *
 * Licensed with the rest of tgnet (GPL-2.0-or-later).
 */

#include <cstdio>
#include <cstring>
#include <string>
#include <dirent.h>
#include <openssl/err.h>
#include <openssl/evp.h>
#include <openssl/pem.h>
#include <openssl/sha.h>
#include <openssl/ssl.h>
#include <openssl/x509.h>
#include <openssl/x509_vfy.h>
#include "cacerts_embedded.h"
#include "FileLog.h"
#include "tlsx.h"

namespace tlsx {

// ALPN we advertise. The relay speaks HTTP/1.1 (WS upgrade and long-poll);
// offering h2 would get us h2 on most CDN edges and break the upgrade.
static const uint8_t kAlpn[] = {8, 'h', 't', 't', 'p', '/', '1', '.', '1'};

// Android has no single CA bundle file: the trust store is a directory of
// hashed PEM files, and BoringSSL's SSL_CTX_load_verify_locations accepts a
// file only. Passing the directory as the file argument silently leaves the
// store empty, which turns into CERTIFICATE_VERIFY_FAILED on every handshake
// — exactly what a Let's Encrypt front hits. Add each cert to the store
// ourselves. Returns how many were loaded so a wrong path is detectable.
static int loadSystemCaDir(SSL_CTX *ctx, const char *dir) {
    DIR *d = opendir(dir);
    if (d == nullptr) {
        return 0;
    }
    X509_STORE *store = SSL_CTX_get_cert_store(ctx);
    if (store == nullptr) {
        closedir(d);
        return 0;
    }
    int added = 0;
    struct dirent *ent;
    while ((ent = readdir(d)) != nullptr) {
        const char *name = ent->d_name;
        if (name[0] == '.') {
            continue;
        }
        std::string path = std::string(dir) + "/" + name;
        FILE *f = fopen(path.c_str(), "r");
        if (f == nullptr) {
            continue;
        }
        X509 *x = PEM_read_X509(f, nullptr, nullptr, nullptr);
        fclose(f);
        if (x == nullptr) {
            continue;
        }
        if (X509_STORE_add_cert(store, x) == 1) {
            added++;
        }
        X509_free(x);
        ERR_clear_error();
    }
    closedir(d);
    ERR_clear_error();
    return added;
}

// Always-available anchors. The directory load above is the normal path, but
// it depends on where this Android build keeps its store; these two cover
// every Let's Encrypt chain, so the relay front verifies even when the
// directory could not be read at all.
static int loadEmbeddedCa(SSL_CTX *ctx) {
    X509_STORE *store = SSL_CTX_get_cert_store(ctx);
    if (store == nullptr) {
        return 0;
    }
    static const char *const kPems[] = {kIsrgRootX1, kIsrgRootX2};
    int added = 0;
    for (const char *pem : kPems) {
        BIO *bio = BIO_new_mem_buf(pem, -1);
        if (bio == nullptr) {
            continue;
        }
        X509 *x = PEM_read_bio_X509(bio, nullptr, nullptr, nullptr);
        BIO_free(bio);
        if (x == nullptr) {
            ERR_clear_error();
            continue;
        }
        if (X509_STORE_add_cert(store, x) == 1) {
            added++;
        }
        X509_free(x);
        ERR_clear_error();
    }
    return added;
}

Session::Session() {}

Session::~Session() {
    if (ssl != nullptr) {
        SSL_free(ssl);
        ssl = nullptr;
    }
    if (ctx != nullptr) {
        SSL_CTX_free(ctx);
        ctx = nullptr;
    }
}

Result Session::start(int fd, const std::string &sniHost, const uint8_t *pinIn, uint32_t pinLen) {
    if (pinIn != nullptr && pinLen == 32) {
        hasPin = true;
        memcpy(pin, pinIn, 32);
    } else {
        hasPin = false;
    }

    ctx = SSL_CTX_new(TLS_client_method());
    if (ctx == nullptr) {
        err = "SSL_CTX_new";
        return Error;
    }

    if (hasPin) {
        // The pin is the trust anchor; chain errors surface at the pin check.
        SSL_CTX_set_verify(ctx, SSL_VERIFY_NONE, nullptr);
    } else {
        if (sniHost.empty()) {
            err = "no pin and no hostname";
            return Error;
        }
        // Trust anchors: Android keeps hashed PEMs in a directory (APEX on
        // 14+), so load them one by one. Fall back to a bundle file on any
        // platform that has one.
        int loaded = loadSystemCaDir(ctx, "/apex/com.android.conscrypt/cacerts");
        loaded += loadSystemCaDir(ctx, "/system/etc/security/cacerts");
        if (loaded == 0) {
            if (SSL_CTX_load_verify_locations(ctx, "/etc/ssl/certs/ca-certificates.crt", nullptr) != 1) {
                // Keep going with an empty store — verification will fail loudly
                // rather than silently accept anything.
                err = "trust store not loaded";
            }
        }
        int embedded = loadEmbeddedCa(ctx);
        if (LOGS_ENABLED) {
            DEBUG_D("tlsx(%s) trust: %d from disk, %d embedded", sniHost.c_str(), loaded, embedded);
        }
        SSL_CTX_set_verify(ctx, SSL_VERIFY_PEER, nullptr);
    }

    ssl = SSL_new(ctx);
    if (ssl == nullptr) {
        err = "SSL_new";
        return Error;
    }
    // BoringSSL leaves ssl->do_handshake null until the role is declared, and
    // SSL_do_handshake() fails with SSL_R_CONNECTION_TYPE_NOT_SET if it is.
    SSL_set_connect_state(ssl);
    // TLS 1.2 floor; CDN edges all speak 1.2/1.3.
    SSL_set_min_proto_version(ssl, TLS1_2_VERSION);
    if (SSL_set_fd(ssl, fd) != 1) {
        err = "SSL_set_fd";
        return Error;
    }
    if (!sniHost.empty()) {
        SSL_set_tlsext_host_name(ssl, sniHost.c_str());
        if (!hasPin) {
            SSL_set1_host(ssl, sniHost.c_str());
        }
    }
    if (SSL_set_alpn_protos(ssl, kAlpn, (int) sizeof(kAlpn)) != 0) {
        err = "SSL_set_alpn_protos";
        return Error;
    }
    return handshake();
}

Result Session::handshake() {
    int ret = SSL_do_handshake(ssl);
    if (ret != 1 && LOGS_ENABLED) {
        long vr = SSL_get_verify_result(ssl);
        DEBUG_E("tlsx handshake ret=%d verify=%ld (%s)", ret, vr,
                vr == X509_V_OK ? "chain ok, other failure" : X509_verify_cert_error_string(vr));
    }
    if (ret == 1) {
        if (hasPin && !checkPin()) {
            return Error;
        }
        established = true;
        return OK;
    }
    return mapError(ret);
}

Result Session::read(uint8_t *out, uint32_t outLen, uint32_t *n) {
    int ret = SSL_read(ssl, out, (int) outLen);
    if (ret > 0) {
        *n = (uint32_t) ret;
        return OK;
    }
    if (ret == 0) {
        *n = 0;
        err = "eof";
        return Error;
    }
    return mapError(ret);
}

Result Session::write(const uint8_t *in, uint32_t inLen, uint32_t *n) {
    int ret = SSL_write(ssl, in, (int) inLen);
    if (ret > 0) {
        *n = (uint32_t) ret;
        return OK;
    }
    return mapError(ret);
}

void Session::close() {
    if (ssl != nullptr) {
        SSL_shutdown(ssl);
    }
}

// checkPin computes SHA-256 of the peer's SubjectPublicKeyInfo and compares
// to the pin. This is the SPKI form (RFC 7469): stable across renewals made
// with the same key, which is what a short-lived cert rotation needs.
bool Session::checkPin() {
    X509 *cert = SSL_get_peer_certificate(ssl);
    if (cert == nullptr) {
        err = "no peer certificate";
        return false;
    }
    bool ok = false;
    EVP_PKEY *pk = X509_get_pubkey(cert);
    if (pk != nullptr) {
        unsigned char *der = nullptr;
        int derLen = i2d_PUBKEY(pk, &der);
        if (derLen > 0 && der != nullptr) {
            uint8_t digest[32];
            SHA256(der, (size_t) derLen, digest);
            if (memcmp(digest, pin, 32) == 0) {
                ok = true;
            } else {
                err = "spki pin mismatch";
            }
            OPENSSL_free(der);
        } else {
            err = "pubkey encode";
        }
        EVP_PKEY_free(pk);
    } else {
        err = "no peer pubkey";
    }
    X509_free(cert);
    return ok;
}

Result Session::mapError(int ret) {
    int code = SSL_get_error(ssl, ret);
    switch (code) {
        case SSL_ERROR_WANT_READ:
            return WantRead;
        case SSL_ERROR_WANT_WRITE:
            return WantWrite;
        case SSL_ERROR_ZERO_RETURN:
            err = "close_notify";
            return Error;
        default: {
            unsigned long e = ERR_get_error();
            if (e != 0) {
                char buf[256];
                ERR_error_string_n(e, buf, sizeof(buf));
                err = buf;
            } else {
                err = "tls error " + std::to_string(code);
            }
            return Error;
        }
    }
}

} // namespace tlsx
