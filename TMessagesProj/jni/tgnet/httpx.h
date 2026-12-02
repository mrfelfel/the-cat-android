/*
 * HTTP/1.1 long-poll client codec for the Cat relay fallback transport.
 *
 * Speaks the same envelope the Go relay serves on /v1/session, /v1/push and
 * /v1/poll: one session opened with a signed hello frame, client→server bytes
 * pushed as POST bodies, server→client bytes pulled with a long-held GET and
 * a byte offset that makes each response resume-safe. No cookies, no
 * chunked encoding, no pipelining — one request in flight per connection.
 *
 * Licensed with the rest of tgnet (GPL-2.0-or-later).
 */

#ifndef HTTPX_H
#define HTTPX_H

#include <stdint.h>
#include <string>

namespace httpx {

// What one request/response round trip is for.
enum ReqType {
    ReqNone   = 0,
    ReqSession = 1, // POST /v1/session — body is the hello frame
    ReqPush   = 2,  // POST /v1/push    — body is a chunk of client bytes
    ReqPoll   = 3   // GET  /v1/poll    — long-hold, returns server bytes
};

// Result of parsing one HTTP response from a byte stream.
enum ParseResult {
    NeedMore = 0, // header block or body still incomplete
    Done     = 1, // one full response parsed; see accessors
    Failed   = 2  // not something we can use: tear down
};

// Response is one parsed HTTP reply. Fields are valid after ParseResult=Done.
struct Response {
    int status = 0;
    int64_t contentLength = 0;
    int64_t catNext = -1;    // X-Cat-Next, or -1 when absent
    std::string sid;         // from the session reply body, else empty
    const uint8_t *body = nullptr;
    uint32_t bodyLen = 0;
};

// buildSessionRequest writes POST /v1/session with the hello body. Returns
// the total length written, or 0 if outCap is too small.
uint32_t buildSessionRequest(const char *host, const uint8_t *hello, uint32_t helloLen,
                             uint8_t *out, uint32_t outCap);

// buildPushRequest writes POST /v1/push with the payload. sid is the
// session id from the session reply.
uint32_t buildPushRequest(const char *host, const char *sid,
                          const uint8_t *payload, uint32_t payloadLen,
                          uint8_t *out, uint32_t outCap);

// buildPollRequest writes GET /v1/poll?from=offset. holdMs is the client's
// requested maximum hold (the relay caps it server-side); 0 means "server
// default". Returns the length written.
uint32_t buildPollRequest(const char *host, const char *sid, int64_t offset,
                          uint32_t holdMs, uint8_t *out, uint32_t outCap);

// Parser is an incremental HTTP response reader. feed() consumes raw bytes;
// when it returns Done, the Response accessor is populated and the parser is
// ready for the next response on the same connection (keep-alive).
class Parser {
public:
    Parser();
    ~Parser();

    // feed appends data and returns NeedMore / Done / Failed. On Done the
    // response is complete and resp() describes it. The body lives inside
    // the parser until the next feed/reset.
    ParseResult feed(const uint8_t *data, uint32_t len, uint32_t *consumed);

    const Response &resp() const { return r; }

    // reset clears state between requests on a keep-alive connection.
    void reset();

private:
    enum State { Headers, Body };
    State state = Headers;
    std::string hdrs;      // accumulated header block
    Response r;
    uint8_t *body = nullptr;
    uint32_t bodyCap = 0;
    uint32_t bodyHave = 0;

    bool parseHeaders(const uint8_t *b, uint32_t n, uint32_t *headerLen);
    bool growBody(uint32_t need);
};

} // namespace httpx

#endif
