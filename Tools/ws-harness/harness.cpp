// Host harness for the client's WebSocket codec (tgnet/wsproto.cpp).
//
// The relay sends 32 KiB binary frames; the phone never produced a single
// parsed payload from them. This reproduces that exact traffic on the Mac so
// the codec can be exercised without a device, a cable or a Gradle build.
//
// Build:  ./run.sh

#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "wsproto.h"

static int failures = 0;

static void check(bool ok, const std::string &what) {
    if (!ok) {
        std::printf("  FAIL: %s\n", what.c_str());
        failures++;
    }
}

// An unmasked server-to-client frame: FIN | opcode, length, payload.
static std::vector<uint8_t> serverFrame(const std::vector<uint8_t> &payload) {
    std::vector<uint8_t> out;
    out.push_back(0x80 | ws::OpBinary);
    size_t n = payload.size();
    if (n <= 125) {
        out.push_back((uint8_t) n);
    } else if (n <= 0xffff) {
        out.push_back(126);
        out.push_back((uint8_t) (n >> 8));
        out.push_back((uint8_t) (n & 0xff));
    } else {
        out.push_back(127);
        for (int i = 7; i >= 0; i--) {
            out.push_back((uint8_t) ((uint64_t) n >> (8 * i)));
        }
    }
    out.insert(out.end(), payload.begin(), payload.end());
    return out;
}

static std::vector<uint8_t> pattern(size_t n, uint8_t seed) {
    std::vector<uint8_t> v(n);
    for (size_t i = 0; i < n; i++) v[i] = (uint8_t) ((i * 31 + seed) & 0xff);
    return v;
}

// Feeds wire bytes in `chunk`-sized pieces, collecting every payload the parser
// reports. A real socket delivers arbitrary slices, so this must reassemble.
static std::vector<uint8_t> parseInChunks(const std::vector<uint8_t> &wire, size_t chunk,
                                          int *frameCount, bool *failed) {
    ws::Parser parser;
    std::vector<uint8_t> got;
    *frameCount = 0;
    *failed = false;
    size_t off = 0;
    while (off < wire.size()) {
        size_t take = std::min(chunk, wire.size() - off);
        uint32_t consumed = 0;
        ws::FrameResult fr = parser.feed(wire.data() + off, (uint32_t) take, &consumed);
        if (fr == ws::FrameFailed) {
            *failed = true;
            return got;
        }
        if (fr == ws::FramePayload || fr == ws::FrameControl) {
            (*frameCount)++;
            const uint8_t *p = parser.payload();
            got.insert(got.end(), p, p + parser.payloadLen());
        }
        off += consumed;
        if (consumed == 0 && fr == ws::FrameNeedMore && take == chunk) {
            // Parser held everything it was given; advance by the whole chunk
            // only if it reports consumption, otherwise stop to avoid a spin.
            if (consumed == 0) break;
        }
    }
    return got;
}

static void caseSize(size_t payloadSize, size_t chunk, const char *label) {
    std::vector<uint8_t> payload = pattern(payloadSize, (uint8_t) payloadSize);
    std::vector<uint8_t> wire = serverFrame(payload);

    int frames = 0;
    bool failed = false;
    std::vector<uint8_t> got = parseInChunks(wire, chunk, &frames, &failed);

    bool same = (got.size() == payload.size()) &&
                (payload.empty() || std::memcmp(got.data(), payload.data(), payload.size()) == 0);
    std::printf("%-28s payload=%-7zu chunk=%-6zu frames=%d got=%zu %s\n",
                label, payloadSize, chunk, frames, got.size(),
                failed ? "PARSER-FAILED" : (same ? "ok" : "MISMATCH"));
    if (failed || !same) failures++;
}

int main() {
    std::printf("ws codec harness\n");
    const size_t sizes[] = {1, 125, 126, 127, 1024, 32768, 65535, 65536, 131072};
    const size_t chunks[] = {1, 7, 4096, 32 * 1024};

    for (size_t s : sizes) {
        for (size_t c : chunks) {
            char label[64];
            std::snprintf(label, sizeof(label), "size %zu", s);
            caseSize(s, c, label);
        }
    }

    // Several frames back to back in one buffer, as the relay does when the
    // server replies in bursts.
    {
        std::vector<uint8_t> a = pattern(2000, 1), b = pattern(32768, 2), c = pattern(4096, 3);
        std::vector<uint8_t> wire = serverFrame(a);
        std::vector<uint8_t> wb = serverFrame(b);
        std::vector<uint8_t> wc = serverFrame(c);
        wire.insert(wire.end(), wb.begin(), wb.end());
        wire.insert(wire.end(), wc.begin(), wc.end());

        int frames = 0;
        bool failed = false;
        std::vector<uint8_t> got = parseInChunks(wire, 32 * 1024, &frames, &failed);
        size_t expect = a.size() + b.size() + c.size();
        bool same = (got.size() == expect) &&
                    std::memcmp(got.data(), a.data(), a.size()) == 0 &&
                    std::memcmp(got.data() + a.size(), b.data(), b.size()) == 0 &&
                    std::memcmp(got.data() + a.size() + b.size(), c.data(), c.size()) == 0;
        std::printf("%-28s frames=%d bytes=%zu %s\n", "three frames back-to-back", frames,
                    got.size(), failed ? "PARSER-FAILED" : (same ? "ok" : "MISMATCH"));
        if (failed || !same || frames != 3) failures++;
    }

    std::printf(failures ? "\n%d FAILURE(S)\n" : "\nall ok\n", failures);
    return failures ? 1 : 0;
}
