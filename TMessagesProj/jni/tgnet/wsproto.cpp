/*
 * WebSocket client codec for the Cat relay transport. See wsproto.h.
 *
 * Licensed with the rest of tgnet (GPL-2.0-or-later).
 */

#include <memory.h>
#include <cstdio>
#include <cstring>
#include <algorithm>
#include <openssl/hmac.h>
#include <openssl/rand.h>
#include <openssl/sha.h>
#include "wsproto.h"
#include "NativeByteBuffer.h"

namespace ws {

// RFC 6455 GUID for the accept digest.
static const char kWSGUID[] = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

static const char kB64[] =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

// base64Encode writes ceil(n/3)*4 bytes (with padding) into out.
static void base64Encode(const uint8_t *in, uint32_t n, char *out) {
    uint32_t i = 0, o = 0;
    while (i + 3 <= n) {
        uint32_t v = (in[i] << 16) | (in[i + 1] << 8) | in[i + 2];
        out[o++] = kB64[(v >> 18) & 0x3f];
        out[o++] = kB64[(v >> 12) & 0x3f];
        out[o++] = kB64[(v >> 6) & 0x3f];
        out[o++] = kB64[v & 0x3f];
        i += 3;
    }
    if (i < n) {
        uint32_t v = in[i] << 16;
        out[o++] = kB64[(v >> 18) & 0x3f];
        if (i + 1 < n) {
            v |= in[i + 1] << 8;
            out[o++] = kB64[(v >> 12) & 0x3f];
            out[o++] = kB64[(v >> 6) & 0x3f];
            out[o++] = '=';
        } else {
            out[o++] = kB64[(v >> 12) & 0x3f];
            out[o++] = '=';
            out[o++] = '=';
        }
    }
}

uint32_t buildUpgradeRequest(const char *host, uint8_t *key16, uint8_t *out, uint32_t outCap) {
    if (RAND_bytes(key16, 16) != 1) {
        return 0;
    }
    char keyB64[24 + 1];
    base64Encode(key16, 16, keyB64);
    keyB64[24] = 0;

    // Keep the request browser-shaped: same header set a minimal JS client
    // would send, so an edge WAF has nothing to lean on.
    int n = snprintf((char *) out, outCap,
                     "GET /ws HTTP/1.1\r\n"
                     "Host: %s\r\n"
                     "Upgrade: websocket\r\n"
                     "Connection: Upgrade\r\n"
                     "Sec-WebSocket-Key: %s\r\n"
                     "Sec-WebSocket-Version: 13\r\n"
                     "User-Agent: Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36\r\n"
                     "\r\n",
                     host, keyB64);
    if (n <= 0 || n >= (int) outCap) {
        return 0;
    }
    return (uint32_t) n;
}

// findHeader is a case-insensitive search for "name:" in a CRLF-delimited
// header block, returning the start of its value or nullptr.
static const uint8_t *findHeader(const uint8_t *b, uint32_t n, const char *name) {
    uint32_t nameLen = (uint32_t) strlen(name);
    for (uint32_t i = 0; i + nameLen + 1 < n; i++) {
        if (b[i] == '\r' && b[i + 1] == '\n') {
            i += 1;
        }
        bool match = true;
        for (uint32_t j = 0; j < nameLen; j++) {
            char c = (char) b[i + j];
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c - 'A' + 'a');
            }
            char w = name[j];
            if (w >= 'A' && w <= 'Z') {
                w = (char) (w - 'A' + 'a');
            }
            if (c != w) {
                match = false;
                break;
            }
        }
        if (match && b[i + nameLen] == ':') {
            uint32_t v = i + nameLen + 1;
            while (v < n && (b[v] == ' ' || b[v] == '\t')) {
                v++;
            }
            return b + v;
        }
    }
    return nullptr;
}

static uint32_t headerValueLen(const uint8_t *v, uint32_t max) {
    uint32_t n = 0;
    while (n < max && v[n] != '\r' && v[n] != '\n') {
        n++;
    }
    return n;
}

UpgradeResult parseUpgradeResponse(const uint8_t *b, uint32_t n, const uint8_t *key16, uint32_t *headerLen) {
    // A complete header block ends with CRLFCRLF.
    uint32_t end = 0;
    for (uint32_t i = 0; i + 3 < n; i++) {
        if (b[i] == '\r' && b[i + 1] == '\n' && b[i + 2] == '\r' && b[i + 3] == '\n') {
            end = i + 4;
            break;
        }
    }
    if (end == 0) {
        return UpgradeNeedMore;
    }
    // Status line: HTTP/1.1 101 ...
    if (n < 12 || memcmp(b, "HTTP/1.1 101", 12) != 0) {
        return UpgradeFailed;
    }
    const uint8_t *acc = findHeader(b, end, "Sec-WebSocket-Accept");
    if (acc == nullptr) {
        return UpgradeFailed;
    }
    uint32_t accLen = headerValueLen(acc, end - (uint32_t) (acc - b));
    // Accept = base64( SHA1( key + GUID ) )
    uint8_t digest[SHA_DIGEST_LENGTH];
    SHA_CTX sha;
    SHA1_Init(&sha);
    char keyB64[24];
    base64Encode(key16, 16, keyB64);
    SHA1_Update(&sha, keyB64, 24);
    SHA1_Update(&sha, kWSGUID, 36);
    SHA1_Final(digest, &sha);
    char want[28 + 1];
    base64Encode(digest, SHA_DIGEST_LENGTH, want);
    want[28] = 0;
    if (accLen != 28 || memcmp(acc, want, 28) != 0) {
        return UpgradeFailed;
    }
    if (headerLen != nullptr) {
        *headerLen = end;
    }
    return UpgradeOK;
}

bool buildHello(const uint8_t *secret, uint32_t secretLen, int64_t now, uint8_t *out) {
    out[0] = 1; // version
    for (int i = 0; i < 8; i++) {
        out[1 + i] = (uint8_t) ((uint64_t) now >> (56 - 8 * i));
    }
    if (RAND_bytes(out + 9, 16) != 1) {
        return false;
    }
    unsigned int macLen = 0;
    if (HMAC(EVP_sha256(), secret, secretLen, out, 1 + 8 + 16, out + 25, &macLen) == nullptr) {
        return false;
    }
    return macLen == 32;
}

uint32_t buildFrame(uint8_t opcode, const uint8_t *payload, uint32_t payloadLen, uint8_t *out, uint32_t outCap) {
    uint32_t hdr = 2;
    if (payloadLen > 0xffff) {
        hdr += 8;
    } else if (payloadLen > 125) {
        hdr += 2;
    }
    if (outCap < hdr + 4 + payloadLen) {
        return 0;
    }
    out[0] = (uint8_t) (0x80 | (opcode & 0x0f)); // FIN + opcode
    uint8_t maskBit = 0x80;
    if (payloadLen > 0xffff) {
        out[1] = maskBit | 127;
        for (int i = 0; i < 8; i++) {
            out[2 + i] = (uint8_t) ((uint64_t) payloadLen >> (56 - 8 * i));
        }
    } else if (payloadLen > 125) {
        out[1] = maskBit | 126;
        out[2] = (uint8_t) (payloadLen >> 8);
        out[3] = (uint8_t) (payloadLen & 0xff);
    } else {
        out[1] = maskBit | (uint8_t) payloadLen;
    }
    uint8_t *mask = out + hdr;
    if (RAND_bytes(mask, 4) != 1) {
        return 0;
    }
    uint8_t *body = out + hdr + 4;
    for (uint32_t i = 0; i < payloadLen; i++) {
        body[i] = payload[i] ^ mask[i & 3];
    }
    return hdr + 4 + payloadLen;
}

Parser::Parser() {
    body = new NativeByteBuffer(MaxFrameSize);
    asmBuf = new NativeByteBuffer(MaxFrameSize);
}

Parser::~Parser() {
    delete body;
    delete asmBuf;
}

void Parser::reset() {
    state = Header;
    hdrHave = 0;
    bodyLen = 0;
    maskOff = 0;
    frameOp = 0;
    msgOp = 0;
    fin = false;
    frag = false;
    if (body != nullptr) {
        body->clear();
    }
    if (asmBuf != nullptr) {
        asmBuf->clear();
    }
}

const uint8_t *Parser::payload() const {
    return body != nullptr ? body->bytes() : nullptr;
}

uint32_t Parser::payloadLen() const {
    return body != nullptr ? body->position() : 0;
}

// appendToAssembly folds the current frame body into the message
// accumulator and reports whether the message is complete.
bool Parser::appendToAssembly() {
    if (asmBuf == nullptr || body == nullptr) {
        return false;
    }
    if (asmBuf->position() + body->position() > MaxFrameSize) {
        return false;
    }
    body->flip();
    asmBuf->writeBytes(body);
    body->clear();
    return true;
}

FrameResult Parser::feed(const uint8_t *data, uint32_t len, uint32_t *consumed) {
    uint32_t used = 0;
    while (used < len) {
        if (state == Header) {
            // Read exactly the header's own length, never more: a socket hands
            // us header and body in one buffer, and stashing up to sizeof(hdr)
            // would swallow the first bytes of the payload. That is what made a
            // complete frame arrive as FrameNeedMore with a truncated body.
            while (used < len && hdrHave < 2) {
                hdr[hdrHave++] = data[used++];
            }
            if (hdrHave < 2) {
                continue;
            }
            uint32_t need = 2;
            uint8_t b1 = hdr[1];
            uint8_t len7 = b1 & 0x7f;
            if (b1 & 0x80) {
                need += 4; // client→server frames are masked
            }
            if (len7 == 126) {
                need += 2;
            } else if (len7 == 127) {
                need += 8;
            }
            while (used < len && hdrHave < need) {
                hdr[hdrHave++] = data[used++];
            }
            if (hdrHave < need) {
                continue;
            }
            if (need > sizeof(hdr)) {
                *consumed = used;
                return FrameFailed;
            }
            fin = (hdr[0] & 0x80) != 0;
            frameOp = hdr[0] & 0x0f;
            if ((hdr[0] & 0x70) != 0) {
                *consumed = used;
                return FrameFailed; // RSV bits: we negotiated no extensions
            }
            if (frameOp == OpContinuation && !frag) {
                *consumed = used;
                return FrameFailed; // continuation without a start
            }
            if (frameOp == OpText || frameOp == OpBinary) {
                if (frag) {
                    *consumed = used;
                    return FrameFailed; // new data frame while assembling
                }
                msgOp = frameOp;
                frag = !fin;
            }
            bool masked = (b1 & 0x80) != 0;
            uint32_t off = 2;
            if (len7 == 126) {
                bodyLen = ((uint64_t) hdr[2] << 8) | hdr[3];
                off = 4;
            } else if (len7 == 127) {
                bodyLen = 0;
                for (int i = 0; i < 8; i++) {
                    bodyLen = (bodyLen << 8) | hdr[2 + i];
                }
                off = 10;
            } else {
                bodyLen = len7;
            }
            // Control frames never fragment and stay under 125 bytes.
            if (frameOp >= OpClose && (!fin || bodyLen > 125)) {
                *consumed = used;
                return FrameFailed;
            }
            if (bodyLen > MaxFrameSize) {
                *consumed = used;
                return FrameFailed;
            }
            if (masked) {
                memcpy(mask, hdr + off, 4);
                off += 4;
            } else {
                memset(mask, 0, 4);
            }
            maskOff = 0;
            if (body != nullptr) {
                body->clear();
            }
            state = Body;
            if (bodyLen == 0) {
                // Empty frame: deliver immediately.
                *consumed = used;
                state = Header;
                hdrHave = 0;
                if (frameOp >= OpClose) {
                    return FrameControl;
                }
                if (frag || !fin) {
                    if (!appendToAssembly()) {
                        return FrameFailed;
                    }
                    if (!fin) {
                        continue; // more fragments coming
                    }
                    frag = false;
                    if (asmBuf != nullptr) {
                        asmBuf->flip();
                        body->writeBytes(asmBuf);
                        asmBuf->clear();
                    }
                    frameOp = msgOp;
                    return FramePayload;
                }
                return FramePayload;
            }
        } else {
            // Body state: copy up to the remaining length.
            uint32_t have = body != nullptr ? body->position() : 0;
            uint32_t want = (uint32_t) std::min<uint64_t>(bodyLen - have, len - used);
            for (uint32_t i = 0; i < want; i++) {
                uint8_t c = data[used + i] ^ mask[maskOff & 3];
                maskOff++;
                body->writeBytes(&c, 1);
            }
            used += want;
            have += want;
            if (have >= bodyLen) {
                state = Header;
                hdrHave = 0;
                *consumed = used;
                if (frameOp >= OpClose) {
                    return FrameControl;
                }
                if (frag || !fin) {
                    if (!appendToAssembly()) {
                        return FrameFailed;
                    }
                    if (!fin) {
                        continue; // more fragments coming
                    }
                    frag = false;
                    if (asmBuf != nullptr) {
                        asmBuf->flip();
                        body->writeBytes(asmBuf);
                        asmBuf->clear();
                    }
                    frameOp = msgOp;
                    return FramePayload;
                }
                return FramePayload;
            }
        }
    }
    *consumed = used;
    return FrameNeedMore;
}

} // namespace ws
