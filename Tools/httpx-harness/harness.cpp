// Host harness for the client's HTTP long-poll codec (tgnet/httpx.cpp).
//
// Mirrors Tools/ws-harness: the relay answers with keep-alive HTTP/1.1
// responses that arrive in arbitrary socket slices, sometimes several per
// read. This exercises the request builders and the incremental response
// parser on the Mac, with no device, cable or Gradle build in the loop.
//
// The WS bugs were exactly this class — "assume one frame per read" — so the
// same matrix is applied here: every split boundary, every body size around
// the header/buffer edges, and multiple messages back to back.
//
// Build:  ./run.sh

#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "httpx.h"

static int failures = 0;

static void check(bool ok, const std::string &what) {
    if (!ok) {
        std::printf("  FAIL: %s\n", what.c_str());
        failures++;
    }
}

static std::vector<uint8_t> pattern(size_t n, uint8_t seed) {
    std::vector<uint8_t> v(n);
    for (size_t i = 0; i < n; i++) v[i] = (uint8_t) ((i * 31 + seed) & 0xff);
    return v;
}

// A relay response as it comes off the wire (Content-Length always present;
// the no-length 204 case is built inline in the tests).
static std::vector<uint8_t> response(int status, const std::string &reason,
                                     const std::string &extraHeaders,
                                     const std::vector<uint8_t> &body) {
    char head[256];
    std::snprintf(head, sizeof(head), "HTTP/1.1 %d %s\r\n", status, reason.c_str());
    std::string s = head;
    s += extraHeaders;
    char cl[64];
    std::snprintf(cl, sizeof(cl), "Content-Length: %zu\r\n", body.size());
    s += cl;
    s += "\r\n";
    std::vector<uint8_t> out(s.begin(), s.end());
    out.insert(out.end(), body.begin(), body.end());
    return out;
}

// One parsed response, copied out of the parser.
struct Got {
    int status = 0;
    int64_t catNext = -1;
    std::string body;
};

// Feeds one socket read the way the client *should*: keep going while the
// parser reports consumption, so bytes belonging to a following response are
// not dropped, and copy the response out before reset() (the real client hit
// a use-after-reset on exactly that).
static std::vector<Got> pump(httpx::Parser &p, const uint8_t *data, uint32_t len,
                             bool *failed) {
    std::vector<Got> out;
    uint32_t off = 0;
    while (off < len) {
        uint32_t consumed = 0;
        httpx::ParseResult r = p.feed(data + off, len - off, &consumed);
        if (r == httpx::Failed) {
            *failed = true;
            return out;
        }
        if (r == httpx::Done) {
            const httpx::Response &rp = p.resp();
            Got g;
            g.status = rp.status;
            g.catNext = rp.catNext;
            if (rp.body != nullptr) g.body.assign((const char *) rp.body, rp.bodyLen);
            out.push_back(g);
            p.reset();
        }
        if (consumed == 0) break;
        off += consumed;
    }
    return out;
}

// Feeds the whole buffer in fixed-size chunks and returns every response.
static std::vector<Got> feedChunked(const std::vector<uint8_t> &wire, size_t chunk,
                                    bool *failed) {
    httpx::Parser p;
    std::vector<Got> all;
    *failed = false;
    size_t off = 0;
    while (off < wire.size()) {
        size_t take = std::min(chunk, wire.size() - off);
        std::vector<Got> part = pump(p, wire.data() + off, (uint32_t) take, failed);
        all.insert(all.end(), part.begin(), part.end());
        if (*failed) return all;
        off += take;
    }
    return all;
}

static bool bodyEquals(const std::string &got, const std::vector<uint8_t> &want) {
    return got.size() == want.size() &&
           (want.empty() || std::memcmp(got.data(), want.data(), want.size()) == 0);
}

// ---------------------------------------------------------------------------
// Request builders
// ---------------------------------------------------------------------------

static void testBuilders() {
    std::printf("request builders\n");
    const char *host = "bizibazi.ir";
    std::vector<uint8_t> hello = pattern(57, 9);
    uint8_t buf[64 * 1024];

    uint32_t n = httpx::buildSessionRequest(host, hello.data(), (uint32_t) hello.size(),
                                            buf, sizeof(buf));
    check(n > 0, "session request built");
    std::string req((const char *) buf, n);
    check(req.rfind("POST /v1/session HTTP/1.1\r\n", 0) == 0, "session: request line");
    check(req.find("Host: bizibazi.ir\r\n") != std::string::npos, "session: Host");
    check(req.find("Content-Length: 57\r\n") != std::string::npos, "session: length");
    check(req.find("\r\n\r\n") != std::string::npos, "session: header terminator");
    size_t hs = req.find("\r\n\r\n") + 4;
    check(req.size() - hs == hello.size(), "session: body length matches header");
    check(std::memcmp(buf + hs, hello.data(), hello.size()) == 0, "session: hello bytes intact");

    // Push with a 32 KiB body — the client caps a push chunk at 32 KiB, and
    // tempBuffer is only 4 KiB today.
    std::vector<uint8_t> payload = pattern(32 * 1024, 3);
    n = httpx::buildPushRequest(host, "s7", payload.data(), (uint32_t) payload.size(),
                                buf, sizeof(buf));
    check(n > 0, "push 32K built");
    req.assign((const char *) buf, n);
    check(req.rfind("POST /v1/push HTTP/1.1\r\n", 0) == 0, "push: request line");
    check(req.find("X-Cat-Sid: s7\r\n") != std::string::npos, "push: sid header");
    check(req.find("Content-Length: 32768\r\n") != std::string::npos, "push: length");
    hs = req.find("\r\n\r\n") + 4;
    check(req.size() - hs == payload.size(), "push: body length");
    check(std::memcmp(buf + hs, payload.data(), payload.size()) == 0, "push: body intact");

    // Capacity handling: too small must report 0, not truncate.
    n = httpx::buildPushRequest(host, "s7", payload.data(), (uint32_t) payload.size(),
                                buf, 4096);
    check(n == 0, "push: rejects undersized buffer");
    n = httpx::buildSessionRequest(host, hello.data(), (uint32_t) hello.size(), buf, 10);
    check(n == 0, "session: rejects undersized buffer");

    // Poll: offsets, hold parameter.
    n = httpx::buildPollRequest(host, "s7", 0, 0, buf, sizeof(buf));
    check(n > 0, "poll offset 0 built");
    req.assign((const char *) buf, n);
    check(req.find("GET /v1/poll?from=0 HTTP/1.1\r\n") != std::string::npos, "poll: from=0");
    check(req.find("hold=") == std::string::npos, "poll: no hold when 0");
    n = httpx::buildPollRequest(host, "s7", 12345678901LL, 25000, buf, sizeof(buf));
    req.assign((const char *) buf, n);
    check(req.find("GET /v1/poll?from=12345678901&hold=25000 HTTP/1.1\r\n") != std::string::npos,
          "poll: 64-bit offset and hold");
    check(req.find("X-Cat-Sid: s7\r\n") != std::string::npos, "poll: sid header");
}

// ---------------------------------------------------------------------------
// Response parser
// ---------------------------------------------------------------------------

static void expectOne(const std::vector<uint8_t> &wire, size_t chunk, int status,
                      const std::vector<uint8_t> &body, int64_t catNext,
                      const char *label) {
    bool failed = false;
    std::vector<Got> got = feedChunked(wire, chunk, &failed);
    bool ok = !failed && got.size() == 1 && got[0].status == status &&
              bodyEquals(got[0].body, body) && got[0].catNext == catNext;
    std::printf("%-34s chunk=%-6zu status=%d body=%zu catNext=%lld %s\n", label, chunk,
                got.empty() ? 0 : got[0].status, got.empty() ? 0L : (long) got[0].body.size(),
                got.empty() ? -1LL : (long long) got[0].catNext, ok ? "ok" : "MISMATCH");
    if (!ok) failures++;
}

// Split the buffer at every possible boundary: fresh parser each time, feed
// [0..k) then [k..n). Catches any assumption about where a read ends.
static void splitEverywhere(const std::vector<uint8_t> &wire, int status,
                            const std::vector<uint8_t> &body, int64_t catNext,
                            const char *label) {
    for (size_t k = 0; k <= wire.size(); k++) {
        httpx::Parser p;
        bool failed = false;
        std::vector<Got> got;
        std::vector<Got> a = pump(p, wire.data(), (uint32_t) k, &failed);
        got.insert(got.end(), a.begin(), a.end());
        if (!failed && k < wire.size()) {
            std::vector<Got> b = pump(p, wire.data() + k, (uint32_t) (wire.size() - k), &failed);
            got.insert(got.end(), b.begin(), b.end());
        }
        bool ok = !failed && got.size() == 1 && got[0].status == status &&
                  bodyEquals(got[0].body, body) && got[0].catNext == catNext;
        if (!ok) {
            std::printf("  FAIL: %s split at %zu/%zu (failed=%d got=%zu)\n", label, k,
                        wire.size(), (int) failed, got.size());
            failures++;
        }
    }
}

static void testResponses() {
    std::printf("\nresponse parsing\n");
    const std::string json = "{\"sid\":\"abc123\"}";

    // Session reply.
    std::vector<uint8_t> sess = response(200, "OK", "", std::vector<uint8_t>(json.begin(), json.end()));
    expectOne(sess, 1, 200, std::vector<uint8_t>(json.begin(), json.end()), -1, "200 session json");
    expectOne(sess, 7, 200, std::vector<uint8_t>(json.begin(), json.end()), -1, "200 session json");
    splitEverywhere(sess, 200, std::vector<uint8_t>(json.begin(), json.end()), -1,
                    "200 session json");

    // Quiet hold: 204 with no Content-Length at all.
    {
        std::string s = "HTTP/1.1 204 No Content\r\nDate: x\r\n\r\n";
        std::vector<uint8_t> w(s.begin(), s.end());
        expectOne(w, 1, 204, {}, -1, "204 no content-length");
        splitEverywhere(w, 204, {}, -1, "204 no content-length");
    }
    // 204 with an explicit zero length.
    {
        std::vector<uint8_t> w = response(204, "No Content", "", {});
        expectOne(w, 3, 204, {}, -1, "204 content-length 0");
        splitEverywhere(w, 204, {}, -1, "204 content-length 0");
    }

    // Poll reply with the resume offset.
    {
        std::vector<uint8_t> body = pattern(1024, 5);
        std::vector<uint8_t> w = response(200, "OK", "X-Cat-Next: 4096\r\n", body);
        expectOne(w, 7, 200, body, 4096, "poll X-Cat-Next");
        expectOne(w, 4096, 200, body, 4096, "poll X-Cat-Next");
        splitEverywhere(w, 200, body, 4096, "poll X-Cat-Next");
    }
    // Same header, no space after the colon.
    {
        std::vector<uint8_t> body = pattern(16, 6);
        std::vector<uint8_t> w = response(200, "OK", "X-Cat-Next:8192\r\n", body);
        expectOne(w, 5, 200, body, 8192, "poll X-Cat-Next no space");
    }
    // Header order and lower case.
    {
        std::vector<uint8_t> body = pattern(32, 7);
        std::vector<uint8_t> w = response(200, "OK", "x-cat-next: 77\r\n", body);
        expectOne(w, 5, 200, body, 77, "poll x-cat-next lower");
    }

    // 410 gone.
    {
        std::vector<uint8_t> w = response(410, "Gone", "", {});
        expectOne(w, 4, 410, {}, -1, "410 gone");
    }

    // Body sizes around the header and buffer edges, several split points.
    const size_t sizes[] = {0, 1, 2, 124, 125, 126, 1024, 4096, 65535, 65536, 131072};
    for (size_t s : sizes) {
        std::vector<uint8_t> body = pattern(s, (uint8_t) s);
        std::vector<uint8_t> w = response(200, "OK", "X-Cat-Next: 1\r\n", body);
        char label[64];
        std::snprintf(label, sizeof(label), "body %zu", s);
        size_t hdr = w.size() - body.size();
        const size_t chunks[] = {1, 3, 4096, 32768};
        for (size_t c : chunks) {
            if (s > 2048 && c < 4096) continue; // O(n^2) guard for 1-byte feeds
            expectOne(w, c, 200, body, 1, label);
        }
        // Split right around the header/body boundary.
        const size_t points[] = {hdr - 1, hdr, hdr + 1, hdr + s / 2, w.size() - 1};
        for (size_t k : points) {
            if (k > w.size()) continue;
            httpx::Parser p;
            bool failed = false;
            std::vector<Got> got = pump(p, w.data(), (uint32_t) k, &failed);
            if (!failed && k < w.size()) {
                std::vector<Got> b = pump(p, w.data() + k, (uint32_t) (w.size() - k), &failed);
                got.insert(got.end(), b.begin(), b.end());
            }
            bool ok = !failed && got.size() == 1 && got[0].status == 200 &&
                      bodyEquals(got[0].body, body);
            if (!ok) {
                std::printf("  FAIL: %s split at %zu/%zu (failed=%d got=%zu)\n", label, k,
                            w.size(), (int) failed, got.size());
                failures++;
            }
        }
    }
}

// Keep-alive: several responses arriving in one buffer. The parser must
// report exactly the bytes it used so the client's drain loop can hand the
// rest back without losing the next response.
static void testBackToBack() {
    std::printf("\nkeep-alive back-to-back responses\n");
    std::vector<uint8_t> b1 = pattern(64, 1), b2 = pattern(1024, 2), b3 = pattern(0, 3);
    std::vector<uint8_t> w;
    {
        std::vector<uint8_t> r = response(200, "OK", "X-Cat-Next: 64\r\n", b1);
        w.insert(w.end(), r.begin(), r.end());
    }
    {
        std::vector<uint8_t> r = response(200, "OK", "X-Cat-Next: 1088\r\n", b2);
        w.insert(w.end(), r.begin(), r.end());
    }
    {
        std::vector<uint8_t> r = response(204, "No Content", "", b3);
        w.insert(w.end(), r.begin(), r.end());
    }

    bool failed = false;
    std::vector<Got> got = feedChunked(w, w.size(), &failed);
    bool ok = !failed && got.size() == 3 && got[0].status == 200 && got[0].catNext == 64 &&
              bodyEquals(got[0].body, b1) && got[1].status == 200 && got[1].catNext == 1088 &&
              bodyEquals(got[1].body, b2) && got[2].status == 204 && got[2].body.empty();
    std::printf("%-34s responses=%zu %s\n", "three responses in one read", got.size(),
                ok ? "ok" : "MISMATCH");
    if (!ok) failures++;

    // Two responses where the second starts mid-read: only the first must be
    // consumed by that feed.
    {
        std::vector<uint8_t> r1 = response(200, "OK", "", b1);
        std::vector<uint8_t> r2 = response(200, "OK", "", b2);
        std::vector<uint8_t> both = r1;
        both.insert(both.end(), r2.begin(), r2.end());
        httpx::Parser p;
        bool f = false;
        std::vector<Got> g = pump(p, both.data(), (uint32_t) both.size(), &f);
        ok = !f && g.size() == 2 && bodyEquals(g[0].body, b1) && bodyEquals(g[1].body, b2);
        std::printf("%-34s responses=%zu %s\n", "two responses, one read", g.size(),
                    ok ? "ok" : "MISMATCH");
        if (!ok) failures++;
    }

    // The realistic burst: the second response is cut mid-header.
    {
        std::vector<uint8_t> r1 = response(200, "OK", "", b1);
        std::vector<uint8_t> r2 = response(200, "OK", "", b2);
        std::vector<uint8_t> part = r2;
        part.resize(20); // partial header line
        std::vector<uint8_t> both = r1;
        both.insert(both.end(), part.begin(), part.end());
        httpx::Parser p;
        bool f = false;
        std::vector<Got> g = pump(p, both.data(), (uint32_t) both.size(), &f);
        std::vector<Got> g2 = pump(p, r2.data() + 20, (uint32_t) (r2.size() - 20), &f);
        g.insert(g.end(), g2.begin(), g2.end());
        bool ok2 = !f && g.size() == 2 && bodyEquals(g[0].body, b1) && bodyEquals(g[1].body, b2);
        std::printf("%-34s responses=%zu %s\n", "response cut mid-header", g.size(),
                    ok2 ? "ok" : "MISMATCH");
        if (!ok2) failures++;
    }
}

static void testRejects() {
    std::printf("\nmalformed input\n");
    {
        // Content-Length beyond the 1 MiB cap must be rejected, not buffered.
        std::string s = "HTTP/1.1 200 OK\r\nContent-Length: 2000000\r\n\r\n";
        std::vector<uint8_t> w(s.begin(), s.end());
        httpx::Parser p;
        bool failed = false;
        pump(p, w.data(), (uint32_t) w.size(), &failed);
        check(failed, "rejects oversized Content-Length");
    }
    {
        // Header block that never terminates must not grow forever.
        std::vector<uint8_t> w(80 * 1024, 'A');
        httpx::Parser p;
        bool failed = false;
        size_t off = 0;
        while (off < w.size() && !failed) {
            uint32_t consumed = 0;
            if (p.feed(w.data() + off, 4096, &consumed) == httpx::Failed) failed = true;
            off += 4096;
        }
        check(failed, "rejects unterminated header block");
    }
    std::printf("  rejects: %s\n", failures ? "see failures" : "ok");
}

int main() {
    std::printf("httpx codec harness\n\n");
    testBuilders();
    testResponses();
    testBackToBack();
    testRejects();
    std::printf(failures ? "\n%d FAILURE(S)\n" : "\nall ok\n", failures);
    return failures ? 1 : 0;
}
