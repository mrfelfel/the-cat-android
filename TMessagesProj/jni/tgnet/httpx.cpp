/*
 * HTTP/1.1 long-poll client codec for the Cat relay fallback transport.
 * See httpx.h.
 *
 * Licensed with the rest of tgnet (GPL-2.0-or-later).
 */

#include <cstdio>
#include <cstring>
#include <cstdlib>
#include <algorithm>
#include "httpx.h"

namespace httpx {

// Upper bound on a response body: one poll chunk is at most 64KB server-side,
// and the session reply is a tiny JSON. Anything larger is hostile.
static const uint32_t kMaxBody = 1 << 20;

uint32_t buildSessionRequest(const char *host, const uint8_t *hello, uint32_t helloLen,
                             uint8_t *out, uint32_t outCap) {
    // The relay reads the body raw and Verify()s it; send the hello frame
    // as binary, not hex.
    int n = snprintf((char *) out, outCap,
                     "POST /v1/session HTTP/1.1\r\n"
                     "Host: %s\r\n"
                     "Content-Type: application/octet-stream\r\n"
                     "Content-Length: %u\r\n"
                     "Connection: keep-alive\r\n"
                     "\r\n",
                     host, helloLen);
    if (n <= 0 || n >= (int) outCap || outCap - (uint32_t) n < helloLen) {
        return 0;
    }
    memcpy(out + n, hello, helloLen);
    return (uint32_t) n + helloLen;
}

uint32_t buildPushRequest(const char *host, const char *sid,
                          const uint8_t *payload, uint32_t payloadLen,
                          uint8_t *out, uint32_t outCap) {
    int n = snprintf((char *) out, outCap,
                     "POST /v1/push HTTP/1.1\r\n"
                     "Host: %s\r\n"
                     "X-Cat-Sid: %s\r\n"
                     "Content-Type: application/octet-stream\r\n"
                     "Content-Length: %u\r\n"
                     "Connection: keep-alive\r\n"
                     "\r\n",
                     host, sid, payloadLen);
    if (n <= 0 || n >= (int) outCap || outCap - (uint32_t) n < payloadLen) {
        return 0;
    }
    memcpy(out + n, payload, payloadLen);
    return (uint32_t) n + payloadLen;
}

uint32_t buildPollRequest(const char *host, const char *sid, int64_t offset,
                          uint32_t holdMs, uint8_t *out, uint32_t outCap) {
    char hold[32] = "";
    if (holdMs > 0) {
        snprintf(hold, sizeof(hold), "&hold=%u", holdMs);
    }
    int n = snprintf((char *) out, outCap,
                     "GET /v1/poll?from=%lld%s HTTP/1.1\r\n"
                     "Host: %s\r\n"
                     "X-Cat-Sid: %s\r\n"
                     "Connection: keep-alive\r\n"
                     "\r\n",
                     (long long) offset, hold, host, sid);
    if (n <= 0 || n >= (int) outCap) {
        return 0;
    }
    return (uint32_t) n;
}

Parser::Parser() {}

Parser::~Parser() {
    if (body != nullptr) {
        delete[] body;
        body = nullptr;
    }
}

void Parser::reset() {
    state = Headers;
    hdrs.clear();
    r = Response();
    bodyHave = 0;
}

bool Parser::growBody(uint32_t need) {
    if (need > kMaxBody) {
        return false;
    }
    if (body != nullptr && bodyCap >= need) {
        return true;
    }
    uint32_t cap = std::max(need, (uint32_t) 256);
    uint8_t *nb = new (std::nothrow) uint8_t[cap];
    if (nb == nullptr) {
        return false;
    }
    if (body != nullptr) {
        memcpy(nb, body, bodyHave);
        delete[] body;
    }
    body = nb;
    bodyCap = cap;
    return true;
}

// parseHeaders fills r from a complete header block (without the trailing
// CRLFCRLF). Returns false on anything we cannot interpret.
bool Parser::parseHeaders(const uint8_t *b, uint32_t n, uint32_t *headerLen) {
    uint32_t end = 0;
    for (uint32_t i = 0; i + 3 < n; i++) {
        if (b[i] == '\r' && b[i + 1] == '\n' && b[i + 2] == '\r' && b[i + 3] == '\n') {
            end = i + 4;
            break;
        }
    }
    if (end == 0) {
        return false; // caller sees NeedMore
    }
    // Status line: HTTP/1.1 <code> ...
    if (n < 12 || memcmp(b, "HTTP/1.", 7) != 0) {
        return false;
    }
    const char *p = (const char *) b;
    r.status = atoi(p + 9);
    if (r.status <= 0) {
        return false;
    }
    // Headers we care about: Content-Length, X-Cat-Next.
    r.contentLength = -1;
    r.catNext = -1;
    for (uint32_t i = 0; i + 1 < end;) {
        // Find the start of a header line (after a CRLF, or the first line).
        uint32_t line = i;
        while (line + 1 < end && !(b[line] == '\r' && b[line + 1] == '\n')) {
            line++;
        }
        // b[i..line) is one line including its CRLF at line.
        uint32_t lineEnd = line;
        // The colon splits name from value. Measure the name as the exact
        // distance to the colon — v points at the value and is useless for
        // that, because the space after the colon shifts it by one.
        uint32_t colon = lineEnd;
        for (uint32_t j = i; j < lineEnd; j++) {
            if (b[j] == ':') {
                colon = j;
                break;
            }
        }
        if (colon > i) {
            uint32_t nlen = colon - i;
            while (nlen > 0 && (b[i + nlen - 1] == ' ' || b[i + nlen - 1] == '\t')) {
                nlen--;
            }
            uint32_t v = colon + 1;
            while (v < lineEnd && (b[v] == ' ' || b[v] == '\t')) {
                v++;
            }
            if (nlen == 14 && strncasecmp((const char *) b + i, "Content-Length", 14) == 0) {
                r.contentLength = atoll((const char *) b + v);
            } else if (nlen == 10 && strncasecmp((const char *) b + i, "X-Cat-Next", 10) == 0) {
                r.catNext = atoll((const char *) b + v);
            }
        }
        i = line + 2;
    }
    *headerLen = end;
    return true;
}

ParseResult Parser::feed(const uint8_t *data, uint32_t len, uint32_t *consumed) {
    if (state == Headers) {
        uint32_t old = (uint32_t) hdrs.size();
        hdrs.append((const char *) data, len);
        uint32_t hlen = 0;
        if (!parseHeaders((const uint8_t *) hdrs.data(), (uint32_t) hdrs.size(), &hlen)) {
            if (hdrs.size() > 64 * 1024) {
                return Failed;
            }
            *consumed = len;
            return NeedMore;
        }
        // Everything after the header block is body. Only the part of this
        // feed that fell inside the header block belongs to this response;
        // the rest is body (and anything past the body is the next response,
        // which the caller still holds and must re-feed).
        uint32_t hdrUsed = hlen > old ? hlen - old : 0;
        if (hdrUsed > len) {
            hdrUsed = len;
        }
        uint32_t bodyStart = hlen;
        uint32_t bodyAvail = (uint32_t) hdrs.size() - bodyStart;
        if (r.contentLength < 0) {
            r.contentLength = 0;
        }
        if ((uint64_t) r.contentLength > kMaxBody) {
            return Failed;
        }
        if (!growBody((uint32_t) r.contentLength)) {
            return Failed;
        }
        // A previous response's body must not leak into this one: growBody()
        // keeps the buffer, so the length has to be reset explicitly.
        bodyHave = 0;
        uint32_t copy = std::min(bodyAvail, (uint32_t) r.contentLength);
        if (copy > 0) {
            memcpy(body, hdrs.data() + bodyStart, copy);
            bodyHave = copy;
        }
        *consumed = hdrUsed + copy;
        hdrs.clear();
        if (bodyHave >= (uint32_t) r.contentLength) {
            r.body = body;
            r.bodyLen = bodyHave;
            state = Headers;
            return Done;
        }
        state = Body;
        return NeedMore;
    }

    // Body state.
    uint32_t want = (uint32_t) r.contentLength - bodyHave;
    uint32_t copy = std::min(want, len);
    if (copy > 0) {
        memcpy(body + bodyHave, data, copy);
        bodyHave += copy;
    }
    *consumed = copy;
    if (bodyHave >= (uint32_t) r.contentLength) {
        r.body = body;
        r.bodyLen = bodyHave;
        state = Headers;
        return Done;
    }
    return NeedMore;
}

} // namespace httpx
