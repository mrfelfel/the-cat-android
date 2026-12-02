/*
 * Cat relay transport: WebSocket (over TLS optionally) and HTTP long-poll.
 *
 * Kept in its own class so upstream changes to ConnectionSocket touch only
 * a handful of hooks, not the relay state machine.
 *
 * Licensed with the rest of tgnet (GPL-2.0-or-later).
 */

#ifndef CATTRANSPORT_H
#define CATTRANSPORT_H

#include <stddef.h>
#include <stdint.h>
#include <sys/types.h>
#include <string>

class ConnectionSocket;
class NativeByteBuffer;
class ByteArray;

namespace ws {
class Parser;
}
namespace httpx {
class Parser;
}
namespace tlsx {
class Session;
}

class CatTransport {
public:
    enum ConfigureResult {
        NotRelay = 0, // secret is not a relay secret
        Ok = 1,
        Malformed = 2 // relay prefix but unusable payload
    };

    enum SendResult {
        SendNotHandled = 0,
        SendHandled = 1,
        SendClose = 2
    };

    explicit CatTransport(ConnectionSocket *socket);
    ~CatTransport();

    // Secret layout: \xff | flags | [pin32] | shared-secret  (WebSocket)
    //                \xfe | flags | [pin32] | shared-secret  (HTTP long-poll)
    //   flags bit0 = use real TLS, bit1 = 32-byte SPKI pin follows.
    // `address` is the connect target and becomes the Host/SNI name.
    ConfigureResult configure(const std::string &secret, const std::string &address);

    bool isRelay() const { return relay; }
    bool isHttpMode() const { return httpMode; }
    bool isUpgraded() const { return wsMode; }
    bool usesTls() const { return useTls; }

    int initialAuthState() const;
    uint32_t tempBufferSize() const;
    int transportCode() const;
    const char *transportName() const;
    uint32_t pendingPayload() const { return wsSendPayload; }

    // Read path. Returns the byte count; *stop asks the caller to break out
    // of its read loop (TLS handshake progressed or needs IO).
    ssize_t recvInto(NativeByteBuffer *buffer, int32_t *errOut, bool *stop);

    // Returns false when a protocol error closed the socket already.
    bool processRead(NativeByteBuffer *buffer);

    // EPOLLOUT while the relay is still in a pre-session state. Returns false
    // when the socket was closed.
    bool onWritable();

    // Outgoing MTProto bytes on an upgraded WebSocket. sentOut may be
    // negative on failure. SendClose means the socket was closed.
    SendResult sendStream(NativeByteBuffer *buffer, ssize_t *sentOut);

    bool wantsWrite() const;

    void reset();

private:
    ConnectionSocket *s;

    bool relay = false;
    bool useTls = false;
    bool wsMode = false;   // upgrade completed, frames in use
    bool httpMode = false;

    std::string secret;
    std::string domain;

    uint8_t wsKey[16];
    ByteArray *wsSendBuf = nullptr;
    uint32_t wsSendOff = 0;
    uint32_t wsSendPayload = 0;
    ws::Parser *wsParser = nullptr;
    NativeByteBuffer *wsScratch = nullptr;
    uint32_t wsScratchCapacity = 0;
    tlsx::Session *wsTls = nullptr;
    std::string wsTlsPin;

    int64_t httpOffset = 0;
    std::string httpSid;
    httpx::Parser *httpParser = nullptr;
    ByteArray *httpSendBuf = nullptr;
    uint32_t httpSendOff = 0;
    int httpReq = 0;
    NativeByteBuffer *httpScratch = nullptr;
    uint32_t httpScratchCapacity = 0;

    bool wsProcessRead(NativeByteBuffer *buffer);
    bool wsStartTls();
    ssize_t wsRecvBytes(uint8_t *out, uint32_t len, int32_t *err);
    ssize_t wsSendBytes(const uint8_t *in, uint32_t len, int32_t *err);
    bool wsBuildAndQueue(uint8_t opcode, const uint8_t *data, uint32_t size);
    void wsTrySend();

    bool httpProcessRead(NativeByteBuffer *buffer);
    void httpSendNext();
    bool httpQueue(const uint8_t *req, uint32_t len);
};

#endif
