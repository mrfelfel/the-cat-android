// Host-side stand-in for tgnet's Java-backed buffer, so wsproto.cpp can be
// compiled and exercised outside Android. Only the surface wsproto uses.
#ifndef CAT_WS_HARNESS_NATIVEBYTEBUFFER_H
#define CAT_WS_HARNESS_NATIVEBYTEBUFFER_H

#include <cstdint>
#include <cstring>
#include <vector>

class NativeByteBuffer {
public:
    explicit NativeByteBuffer(uint32_t size) : buf(size), lim(0), pos(0) {}
    uint8_t *bytes() { return buf.data(); }
    uint32_t limit() { return lim; }
    void limit(uint32_t v) { lim = v; }
    uint32_t position() { return pos; }
    void position(uint32_t v) { pos = v; }
    void flip() { lim = pos; pos = 0; }
    void clear() { lim = 0; pos = 0; }
    void rewind() { pos = 0; }
    void reuse() { clear(); }
    void writeBytes(uint8_t *data, uint32_t len) {
        std::memcpy(buf.data() + pos, data, len);
        pos += len;
        if (pos > lim) lim = pos;
    }
    void writeBytes(const NativeByteBuffer *other) {
        if (other == nullptr) return;
        std::memcpy(buf.data() + pos, other->buf.data(), other->lim);
        pos += other->lim;
        if (pos > lim) lim = pos;
    }
    void writeBytes(const uint8_t *data, uint32_t len) {
        std::memcpy(buf.data() + pos, data, len);
        pos += len;
        if (pos > lim) lim = pos;
    }
    uint32_t length() { return lim; }

private:
    std::vector<uint8_t> buf;
    uint32_t lim;
    uint32_t pos;
};

#endif
