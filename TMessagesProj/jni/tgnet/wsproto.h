/*
 * WebSocket client codec for the Cat relay transport.
 *
 * The client end of the long-lived pipe: an HTTP/1.1 upgrade handshake
 * (RFC 6455, no extensions), masked binary frames, and the signed hello
 * frame the relay authenticates on. Only what the protocol needs — no
 * fragmentation on send, no extensions, no text frames.
 *
 * Licensed with the rest of tgnet (GPL-2.0-or-later).
 */

#ifndef WSPROTO_H
#define WSPROTO_H

#include <stdint.h>
#include <string>

class NativeByteBuffer;

namespace ws {

// First client→relay frame, exactly as the Go relay parses it:
//
//	version(1) || timestamp_be64(8) || nonce(16) || mac(32)
//
// mac = HMAC-SHA256(secret, version || timestamp || nonce).
const uint32_t HelloSize = 1 + 8 + 16 + 32;

// Opcodes we produce/consume.
enum {
    OpContinuation = 0x0,
    OpText         = 0x1,
    OpBinary       = 0x2,
    OpClose        = 0x8,
    OpPing         = 0x9,
    OpPong         = 0xA
};

// Maximum inbound frame we will buffer before declaring the peer hostile.
const uint32_t MaxFrameSize = 1 << 20;

// buildUpgradeRequest writes the GET /ws handshake for host into out
// (outCap bytes). key is filled with the 16 raw bytes behind
// Sec-WebSocket-Key so the response can be verified later. Returns the
// request length written, or 0 if outCap is too small.
uint32_t buildUpgradeRequest(const char *host, uint8_t *key16, uint8_t *out, uint32_t outCap);

// UpgradeResult of a parse attempt on a receive buffer.
enum UpgradeResult {
    UpgradeNeedMore = 0, // header not complete yet
    UpgradeOK       = 1, // 101 + matching accept — session starts now
    UpgradeFailed   = 2  // not a handshake we can use: tear down
};

// parseUpgradeResponse scans a raw receive buffer for the 101 response.
// key16 is the key sent in the request. headerLen receives the size of the
// complete header block (including the trailing CRLFCRLF) so the caller can
// keep whatever followed it. On UpgradeNeedMore nothing is consumed.
UpgradeResult parseUpgradeResponse(const uint8_t *b, uint32_t n, const uint8_t *key16, uint32_t *headerLen);

// buildHello fills out (≥ HelloSize) with an authenticated hello frame for
// secret at unix seconds `now`. out is the raw frame body — caller wraps it
// with buildFrame before sending.
bool buildHello(const uint8_t *secret, uint32_t secretLen, int64_t now, uint8_t *out);

// buildFrame wraps payload in a masked client→server binary frame (FIN=1).
// Returns the total frame size written to out, or 0 if out is too small.
uint32_t buildFrame(uint8_t opcode, const uint8_t *payload, uint32_t payloadLen, uint8_t *out, uint32_t outCap);

// FrameResult of feeding received bytes into the frame parser.
enum FrameResult {
    FrameNeedMore = 0, // header or body still incomplete
    FramePayload = 1,  // a complete data frame body was appended to body
    FrameControl = 2,  // ping/pong/close — reply/ignore via the control fields
    FrameFailed  = 3   // protocol violation: tear down
};

// Parser is an incremental WS frame reader. Feed it TCP bytes; it holds
// partial frames between calls and reassembles fragmented messages.
class Parser {
public:
    Parser();
    ~Parser();

    // feed consumes up to len bytes from data and reports what completed.
    // When FramePayload is returned, payload()/payloadLen() hold a complete
    // message body (already unmasked and reassembled). When FrameControl,
    // opcode() says which control frame it was; payload() is its (tiny) body.
    FrameResult feed(const uint8_t *data, uint32_t len, uint32_t *consumed);

    uint8_t opcode() const { return frameOp; }
    const uint8_t *payload() const;
    uint32_t payloadLen() const;

    void reset();

private:
    enum State { Header, Body };
    State state = Header;
    uint8_t hdr[14];      // max header size we accept
    uint32_t hdrHave = 0;
    uint64_t bodyLen = 0;
    uint32_t maskOff = 0;
    uint8_t mask[4];
    NativeByteBuffer *body = nullptr;   // the current frame's payload
    NativeByteBuffer *asmBuf = nullptr; // fragmented-message accumulator
    uint8_t frameOp = 0;
    uint8_t msgOp = 0;   // opcode of the message being reassembled
    bool fin = false;
    bool frag = false;   // true while assembling a fragmented message

    bool appendToAssembly();
};

} // namespace ws

#endif
