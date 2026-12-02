/*
 * Cat relay transport: WebSocket / HTTP long-poll state machine.
 * See cattransport.h for the secret layout and the ConnectionSocket hooks.
 *
 * Licensed with the rest of tgnet (GPL-2.0-or-later).
 */

#include "cattransport.h"

#include <errno.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>

#include "ByteArray.h"
#include "ByteStream.h"
#include "ConnectionSocket.h"
#include "ConnectionsManager.h"
#include "Defines.h"
#include "FileLog.h"
#include "NativeByteBuffer.h"
#include "httpx.h"
#include "tlsx.h"
#include "wsproto.h"

CatTransport::CatTransport(ConnectionSocket *socket) : s(socket) {
    memset(wsKey, 0, sizeof(wsKey));
}

CatTransport::~CatTransport() {
    reset();
}

CatTransport::ConfigureResult CatTransport::configure(const std::string &secretIn, const std::string &address) {
    reset();
    if (secretIn.size() <= 1) {
        return NotRelay;
    }
    const char tag = secretIn[0];
    if (tag != '\xff' && tag != '\xfe') {
        return NotRelay;
    }
    const uint8_t flags = (uint8_t) secretIn[1];
    size_t off = 2;
    useTls = (flags & 0x01) != 0;
    wsTlsPin.clear();
    if ((flags & 0x02) != 0 && secretIn.size() >= 2 + 32 + 1) {
        wsTlsPin = secretIn.substr(2, 32);
        off = 34;
    }
    if (secretIn.size() <= off) {
        reset();
        return Malformed;
    }
    httpMode = tag == '\xfe';
    relay = true;
    secret = secretIn.substr(off);
    domain = address;
    return Ok;
}

int CatTransport::initialAuthState() const {
    if (useTls) {
        return 19;
    }
    return httpMode ? 30 : 20;
}

uint32_t CatTransport::tempBufferSize() const {
    // A push carries up to 32 KiB of MTProto bytes plus headers.
    return httpMode ? 65 * 1024 : 4096;
}

int CatTransport::transportCode() const {
    if (httpMode) {
        return useTls ? 5 : 4;
    }
    return useTls ? 3 : 2;
}

const char *CatTransport::transportName() const {
    if (httpMode) {
        return useTls ? "HTTP long-poll over TLS" : "HTTP long-poll (plain)";
    }
    return useTls ? "WebSocket over TLS (wss)" : "WebSocket (ws)";
}

void CatTransport::reset() {
    relay = false;
    useTls = false;
    wsMode = false;
    httpMode = false;
    secret.clear();
    domain.clear();
    wsTlsPin.clear();
    memset(wsKey, 0, sizeof(wsKey));

    if (wsSendBuf != nullptr) {
        delete wsSendBuf;
        wsSendBuf = nullptr;
    }
    wsSendOff = 0;
    wsSendPayload = 0;
    if (wsParser != nullptr) {
        delete wsParser;
        wsParser = nullptr;
    }
    if (wsScratch != nullptr) {
        delete wsScratch;
        wsScratch = nullptr;
    }
    wsScratchCapacity = 0;
    if (wsTls != nullptr) {
        wsTls->close();
        delete wsTls;
        wsTls = nullptr;
    }

    httpOffset = 0;
    httpSid.clear();
    httpReq = httpx::ReqNone;
    if (httpParser != nullptr) {
        delete httpParser;
        httpParser = nullptr;
    }
    if (httpSendBuf != nullptr) {
        delete httpSendBuf;
        httpSendBuf = nullptr;
    }
    httpSendOff = 0;
    if (httpScratch != nullptr) {
        delete httpScratch;
        httpScratch = nullptr;
    }
    httpScratchCapacity = 0;
}

ssize_t CatTransport::recvInto(NativeByteBuffer *buffer, int32_t *errOut, bool *stop) {
    *stop = false;
    *errOut = 0;
    if (useTls && wsTls != nullptr && s->proxyAuthState != 19) {
        int32_t serr = 0;
        ssize_t n = wsRecvBytes(buffer->bytes(), READ_BUFFER_SIZE, &serr);
        *errOut = serr;
        if (n < 0) {
            errno = serr;
            if (serr == EAGAIN) {
                *stop = true;
            }
        }
        return n;
    }
    if (s->proxyAuthState == 19) {
        // TLS handshake still running: advance it, then break out of the loop.
        if (wsTls == nullptr && !wsStartTls()) {
            *errOut = EIO;
            errno = EIO;
            return -1;
        }
        tlsx::Result r = wsTls->handshake();
        if (r == tlsx::WantRead) {
            *stop = true;
            return 0;
        } else if (r == tlsx::WantWrite) {
            s->adjustWriteOp();
            *stop = true;
            return 0;
        } else if (r == tlsx::Error) {
            if (LOGS_ENABLED) DEBUG_E("connection(%p) tls handshake failed: %s", s, wsTls->lastError().c_str());
            *errOut = EIO;
            errno = EIO;
            return -1;
        }
        // Handshake done — fall into the upgrade / session send.
        s->proxyAuthState = httpMode ? 30 : 20;
        s->adjustWriteOp();
        *stop = true;
        return 0;
    }
    ssize_t n = recv(s->socketFd, buffer->bytes(), READ_BUFFER_SIZE, 0);
    *errOut = n < 0 ? errno : 0;
    return n;
}

bool CatTransport::processRead(NativeByteBuffer *buffer) {
    if (!relay) {
        return true;
    }
    if (s->proxyAuthState == 20 || s->proxyAuthState == 21 || wsMode) {
        return wsProcessRead(buffer);
    }
    if (httpMode) {
        return httpProcessRead(buffer);
    }
    return true;
}

bool CatTransport::wantsWrite() const {
    if (!relay) {
        return false;
    }
    if (wsMode && wsSendBuf != nullptr) {
        return true;
    }
    if (s->proxyAuthState == 21 && s->outgoingByteStream->hasData()) {
        return true;
    }
    if (httpMode && (s->proxyAuthState == 30 || httpSendBuf != nullptr || (s->proxyAuthState == 33 && s->outgoingByteStream->hasData()))) {
        return true;
    }
    return false;
}

bool CatTransport::onWritable() {
    if (s->proxyAuthState == 19) {
        // TLS handshake is the write-side of state 19. The session is created
        // here, not at openConnection, because the socket only exists after
        // the connect completes.
        if (wsTls == nullptr && !wsStartTls()) {
            s->closeSocket(1, -1);
            return false;
        }
        tlsx::Result r = wsTls->handshake();
        if (r == tlsx::Error) {
            if (LOGS_ENABLED) DEBUG_E("connection(%p) tls handshake failed: %s", s, wsTls->lastError().c_str());
            s->closeSocket(1, -1);
            return false;
        }
        if (r == tlsx::OK) {
            s->proxyAuthState = httpMode ? 30 : 20;
        }
        s->adjustWriteOp();
        return true;
    }
    if (s->proxyAuthState == 30 && httpMode) {
        // Long-poll: send the first request (session open).
        s->lastEventTime = ConnectionsManager::getInstance(s->instanceNum).getCurrentTimeMonotonicMillis();
        if (httpParser == nullptr) {
            httpParser = new httpx::Parser();
        }
        httpSendNext();
        return true;
    }
    if ((s->proxyAuthState == 31 || s->proxyAuthState == 32) && httpSendBuf != nullptr) {
        // Flush the pending request body/headers.
        int32_t werr = 0;
        ssize_t sent = wsSendBytes(httpSendBuf->bytes + httpSendOff, httpSendBuf->length - httpSendOff, &werr);
        if (sent < 0) {
            if (werr == EAGAIN) {
                s->adjustWriteOp();
                return true;
            }
            s->closeSocket(1, -1);
            return false;
        }
        httpSendOff += (uint32_t) sent;
        if (httpSendOff >= httpSendBuf->length) {
            delete httpSendBuf;
            httpSendBuf = nullptr;
            httpSendOff = 0;
            s->proxyAuthState = 33; // waiting for response
        }
        s->adjustWriteOp();
        return true;
    }
    if (s->proxyAuthState == 20) {
        // WS: send the HTTP/1.1 upgrade, then wait for 101.
        s->lastEventTime = ConnectionsManager::getInstance(s->instanceNum).getCurrentTimeMonotonicMillis();
        uint32_t reqLen = ws::buildUpgradeRequest(domain.c_str(), wsKey, s->tempBuffer->bytes, s->tempBuffer->length);
        if (reqLen == 0) {
            s->closeSocket(1, -1);
            return false;
        }
        s->proxyAuthState = 21;
        s->bytesRead = 0;
        int32_t serr = 0;
        ssize_t sent = wsSendBytes(s->tempBuffer->bytes, reqLen, &serr);
        if (sent < 0) {
            if (serr == EAGAIN) {
                s->adjustWriteOp();
                return true;
            }
            if (LOGS_ENABLED) DEBUG_E("connection(%p) send upgrade failed", s);
            s->closeSocket(1, -1);
            return false;
        }
        s->adjustWriteOp();
        return true;
    }
    // State 33 waits for a held poll to return; no write action here.
    return true;
}

CatTransport::SendResult CatTransport::sendStream(NativeByteBuffer *buffer, ssize_t *sentOut) {
    if (sentOut != nullptr) {
        *sentOut = 0;
    }
    if (!relay || !wsMode) {
        return SendNotHandled;
    }
    const uint32_t remaining = buffer->remaining();
    // Wrap outgoing MTProto bytes in one masked binary frame. wsSendBuf
    // survives partial sends; only when the whole frame is out do we discard
    // the payload bytes from the stream and free the buffer.
    if (wsSendBuf == nullptr) {
        if (LOGS_ENABLED) {
            DEBUG_D("connection(%p) ws tx payload %uB", s, (unsigned) remaining);
        }
        if (!wsBuildAndQueue(ws::OpBinary, buffer->bytes(), remaining)) {
            s->closeSocket(1, -1);
            return SendClose;
        }
        wsSendPayload = remaining;
    }
    uint32_t left = wsSendBuf->length - wsSendOff;
    int32_t werr = 0;
    ssize_t sentLength = wsSendBytes(wsSendBuf->bytes + wsSendOff, left, &werr);
    if (sentLength < 0) {
        if (LOGS_ENABLED) DEBUG_D("connection(%p) ws send failed", s);
        s->closeSocket(1, -1);
        return SendClose;
    }
    wsSendOff += (uint32_t) sentLength;
    if (ConnectionsManager::getInstance(s->instanceNum).delegate != nullptr) {
        ConnectionsManager::getInstance(s->instanceNum).delegate->onBytesSent((int32_t) sentLength, s->currentNetworkType, s->instanceNum);
    }
    if (wsSendOff >= wsSendBuf->length) {
        s->outgoingByteStream->discard(wsSendPayload);
        delete wsSendBuf;
        wsSendBuf = nullptr;
        wsSendOff = 0;
        wsSendPayload = 0;
    }
    s->adjustWriteOp();
    if (sentOut != nullptr) {
        *sentOut = sentLength;
    }
    return SendHandled;
}

bool CatTransport::wsStartTls() {
    if (wsTls != nullptr) {
        return true;
    }
    wsTls = new tlsx::Session();
    const uint8_t *pinPtr = wsTlsPin.size() == 32 ? (const uint8_t *) wsTlsPin.data() : nullptr;
    tlsx::Result r = wsTls->start(s->socketFd, domain, pinPtr, pinPtr != nullptr ? 32 : 0);
    if (r == tlsx::Error) {
        if (LOGS_ENABLED) DEBUG_E("connection(%p) tls start failed: %s", s, wsTls->lastError().c_str());
        delete wsTls;
        wsTls = nullptr;
        return false;
    }
    // WantRead/WantWrite both leave proxyAuthState at 19; the handshake
    // finishes from the read/write paths.
    return true;
}

ssize_t CatTransport::wsRecvBytes(uint8_t *out, uint32_t len, int32_t *err) {
    if (wsTls == nullptr) {
        ssize_t n = recv(s->socketFd, out, len, 0);
        *err = n < 0 ? errno : 0;
        return n;
    }
    uint32_t got = 0;
    tlsx::Result r = wsTls->read(out, len, &got);
    if (r == tlsx::OK) {
        *err = 0;
        return (ssize_t) got;
    }
    if (r == tlsx::WantRead) {
        *err = EAGAIN;
        return -1;
    }
    if (r == tlsx::WantWrite) {
        // TLS wants to write (key update etc.) — force an EPOLLOUT and let
        // the caller retry the read.
        *err = EAGAIN;
        s->adjustWriteOp();
        return -1;
    }
    if (LOGS_ENABLED) DEBUG_E("connection(%p) tls read failed: %s", s, wsTls->lastError().c_str());
    *err = EIO;
    return -1;
}

ssize_t CatTransport::wsSendBytes(const uint8_t *in, uint32_t len, int32_t *err) {
    if (wsTls == nullptr) {
        ssize_t n = send(s->socketFd, in, len, 0);
        *err = n < 0 ? errno : 0;
        return n;
    }
    uint32_t sent = 0;
    tlsx::Result r = wsTls->write(in, len, &sent);
    if (r == tlsx::OK) {
        *err = 0;
        return (ssize_t) sent;
    }
    if (r == tlsx::WantRead || r == tlsx::WantWrite) {
        *err = EAGAIN;
        return -1;
    }
    if (LOGS_ENABLED) DEBUG_E("connection(%p) tls write failed: %s", s, wsTls->lastError().c_str());
    *err = EIO;
    return -1;
}

bool CatTransport::wsBuildAndQueue(uint8_t opcode, const uint8_t *data, uint32_t size) {
    uint32_t cap = 14 + size;
    ByteArray *frame = new ByteArray(cap);
    uint32_t n = ws::buildFrame(opcode, data, size, frame->bytes, cap);
    if (n == 0) {
        delete frame;
        return false;
    }
    if (wsSendBuf != nullptr) {
        delete wsSendBuf;
    }
    wsSendBuf = frame;
    wsSendBuf->length = n;
    wsSendOff = 0;
    return true;
}

void CatTransport::wsTrySend() {
    if (wsSendBuf == nullptr) {
        return;
    }
    while (wsSendOff < wsSendBuf->length) {
        int32_t werr = 0;
        ssize_t sent = wsSendBytes(wsSendBuf->bytes + wsSendOff, wsSendBuf->length - wsSendOff, &werr);
        if (sent < 0) {
            if (werr == EAGAIN) {
                return;
            }
            s->closeSocket(1, -1);
            return;
        }
        wsSendOff += (uint32_t) sent;
    }
    delete wsSendBuf;
    wsSendBuf = nullptr;
    wsSendOff = 0;
}

bool CatTransport::wsProcessRead(NativeByteBuffer *buffer) {
    if (s->proxyAuthState == 20 || s->proxyAuthState == 21) {
        // Upgrade response in flight. Accumulate until the header block is
        // complete, verify the accept digest, then send the hello frame and
        // hand everything after the header to the frame parser.
        if (s->tempBuffer == nullptr) {
            s->closeSocket(1, -1);
            return false;
        }
        if (s->bytesRead + buffer->limit() > s->tempBuffer->length) {
            s->closeSocket(1, -1);
            return false;
        }
        memcpy(s->tempBuffer->bytes + s->bytesRead, buffer->bytes(), buffer->limit());
        s->bytesRead += buffer->limit();
        uint32_t headerLen = 0;
        ws::UpgradeResult r = ws::parseUpgradeResponse(s->tempBuffer->bytes, (uint32_t) s->bytesRead, wsKey, &headerLen);
        if (r == ws::UpgradeNeedMore) {
            return true;
        }
        if (r == ws::UpgradeFailed) {
            if (LOGS_ENABLED) DEBUG_E("connection(%p) ws upgrade rejected", s);
            s->closeSocket(1, -1);
            return false;
        }
        // Handshake verified — queue the signed hello as the first frame.
        uint8_t hello[ws::HelloSize];
        if (!ws::buildHello((const uint8_t *) secret.data(), (uint32_t) secret.size(),
                            ConnectionsManager::getInstance(s->instanceNum).getCurrentTime(), hello)) {
            s->closeSocket(1, -1);
            return false;
        }
        if (!wsBuildAndQueue(ws::OpBinary, hello, ws::HelloSize)) {
            s->closeSocket(1, -1);
            return false;
        }
        wsSendPayload = 0; // hello is not stream data
        wsMode = true;
        s->proxyAuthState = 0;
        if (LOGS_ENABLED) {
            DEBUG_D("connection(%p) ws upgrade ok, hello queued (%uB key), stream mode on",
                    s, (unsigned) secret.size());
        }
        if (wsParser == nullptr) {
            wsParser = new ws::Parser();
        }
        // A relay can put the first server frame right after the header;
        // feed whatever followed the CRLFCRLF.
        uint32_t total = (uint32_t) s->bytesRead;
        s->bytesRead = 0;
        if (headerLen < total) {
            uint32_t tail = total - headerLen;
            uint32_t consumed = 0;
            ws::FrameResult fr = wsParser->feed(s->tempBuffer->bytes + headerLen, tail, &consumed);
            if (fr == ws::FrameFailed) {
                s->closeSocket(1, -1);
                return false;
            }
            if (fr == ws::FramePayload) {
                if (LOGS_ENABLED) {
                    DEBUG_D("connection(%p) ws rx payload %uB", s, (unsigned) wsParser->payloadLen());
                }
                NativeByteBuffer *out = ConnectionsManager::getInstance(s->instanceNum).networkBuffer;
                out->clear();
                out->writeBytes((uint8_t *) wsParser->payload(), wsParser->payloadLen());
                out->flip();
                s->onReceivedData(out);
            } else if (fr == ws::FrameControl && wsParser->opcode() == ws::OpPing) {
                // Answer pings with pongs so CDN keepalives stay alive.
                wsBuildAndQueue(ws::OpPong, wsParser->payload(), wsParser->payloadLen());
                wsTrySend();
            } else if (fr == ws::FrameControl && wsParser->opcode() == ws::OpClose) {
                s->closeSocket(1, -1);
                return false;
            }
        }
        wsTrySend();
        s->adjustWriteOp();
        return true;
    }

    // Established WS session: feed the frame parser and dispatch messages.
    if (wsParser == nullptr) {
        s->closeSocket(1, -1);
        return false;
    }
    // A single read can carry several frames plus the start of the next one,
    // and onReceivedData reuses networkBuffer — the very buffer being parsed.
    // Copy the read into the parser's own scratch first, then drain it frame
    // by frame; feeding once and ignoring the consumed count silently dropped
    // every byte after the first frame and shifted the whole MTProto stream.
    uint32_t total = buffer->limit();
    if (wsScratch == nullptr || wsScratchCapacity < total) {
        // Size follows the read actually seen: a fixed READ_BUFFER_SIZE (2 MiB)
        // scratch per connection would cost more than the data it holds.
        delete wsScratch;
        wsScratch = new NativeByteBuffer((uint32_t) total);
        wsScratchCapacity = total;
    }
    wsScratch->clear();
    wsScratch->writeBytes(buffer->bytes(), total);
    wsScratch->flip();

    uint32_t off = 0;
    while (off < total) {
        uint32_t consumed = 0;
        ws::FrameResult fr = wsParser->feed(wsScratch->bytes() + off, total - off, &consumed);
        if (fr == ws::FrameFailed) {
            if (LOGS_ENABLED) DEBUG_E("connection(%p) ws frame error", s);
            s->closeSocket(1, -1);
            return false;
        }
        if (fr == ws::FramePayload) {
            if (LOGS_ENABLED) {
                DEBUG_D("connection(%p) ws rx payload %uB", s, (unsigned) wsParser->payloadLen());
            }
            NativeByteBuffer *out = ConnectionsManager::getInstance(s->instanceNum).networkBuffer;
            out->clear();
            out->writeBytes((uint8_t *) wsParser->payload(), wsParser->payloadLen());
            out->flip();
            s->onReceivedData(out);
        } else if (fr == ws::FrameControl && wsParser->opcode() == ws::OpPing) {
            wsBuildAndQueue(ws::OpPong, wsParser->payload(), wsParser->payloadLen());
            wsTrySend();
            s->adjustWriteOp();
        } else if (fr == ws::FrameControl && wsParser->opcode() == ws::OpClose) {
            s->closeSocket(1, -1);
            return false;
        }
        // Delivering a payload can close the connection (a bad message tears
        // the socket down), which frees the parser and this scratch buffer.
        if (wsParser == nullptr || wsScratch == nullptr) {
            return true;
        }
        if (consumed == 0) {
            // The parser is holding a partial frame; it has copied what it has,
            // so the rest of this read ends here.
            break;
        }
        off += consumed;
    }
    return true;
}

// ---------------------------------------------------------------------------
// HTTP long-poll transport (states 30-33). One request in flight at a time
// on a single connection: session → (push | poll) → (push | poll) → …
// Push wins whenever client bytes are queued so outbound data is never stuck
// behind a held poll.
// ---------------------------------------------------------------------------

bool CatTransport::httpQueue(const uint8_t *req, uint32_t len) {
    if (httpSendBuf != nullptr) {
        delete httpSendBuf;
        httpSendBuf = nullptr;
    }
    httpSendBuf = new ByteArray(len);
    memcpy(httpSendBuf->bytes, req, len);
    httpSendBuf->length = len;
    httpSendOff = 0;
    return true;
}

void CatTransport::httpSendNext() {
    if (s->tempBuffer == nullptr) {
        s->closeSocket(1, -1);
        return;
    }
    NativeByteBuffer *nsBuffer = ConnectionsManager::getInstance(s->instanceNum).networkBuffer;
    nsBuffer->clear();
    if (httpSid.empty()) {
        // First request on the connection: open the session with the hello
        // frame as a binary body.
        uint8_t hello[ws::HelloSize];
        if (!ws::buildHello((const uint8_t *) secret.data(), (uint32_t) secret.size(),
                            ConnectionsManager::getInstance(s->instanceNum).getCurrentTime(), hello)) {
            s->closeSocket(1, -1);
            return;
        }
        uint32_t n = httpx::buildSessionRequest(domain.c_str(), hello, ws::HelloSize,
                                                s->tempBuffer->bytes, s->tempBuffer->length);
        if (n == 0) {
            s->closeSocket(1, -1);
            return;
        }
        httpQueue(s->tempBuffer->bytes, n);
        httpReq = httpx::ReqSession;
        s->proxyAuthState = 31;
        s->adjustWriteOp();
        return;
    }
    // Prefer push when client bytes are waiting; otherwise long-poll.
    s->outgoingByteStream->get(nsBuffer);
    nsBuffer->flip();
    uint32_t pending = nsBuffer->remaining();
    uint32_t n;
    if (pending > 0) {
        // Cap a push chunk so one request stays within CDN message limits.
        if (pending > 32 * 1024) {
            pending = 32 * 1024;
        }
        n = httpx::buildPushRequest(domain.c_str(), httpSid.c_str(),
                                    nsBuffer->bytes(), pending,
                                    s->tempBuffer->bytes, s->tempBuffer->length);
        if (n == 0) {
            s->closeSocket(1, -1);
            return;
        }
        // The request body is a copy; take the bytes out of the outgoing
        // stream or every push would resend the same chunk forever.
        s->outgoingByteStream->discard(pending);
        if (LOGS_ENABLED) DEBUG_D("connection(%p) http push %uB", s, pending);
        httpQueue(s->tempBuffer->bytes, n);
        httpReq = httpx::ReqPush;
        s->proxyAuthState = 32;
    } else {
        // One request in flight means a push can only go out after the held
        // poll returns, so the hold is the worst-case delay on outbound data.
        // 25 s (the relay default) would make the app feel dead; 3 s keeps
        // quiet polls cheap and sends within a rounded human delay.
        n = httpx::buildPollRequest(domain.c_str(), httpSid.c_str(),
                                    httpOffset, 3000,
                                    s->tempBuffer->bytes, s->tempBuffer->length);
        if (n == 0) {
            s->closeSocket(1, -1);
            return;
        }
        if (LOGS_ENABLED) DEBUG_D("connection(%p) http poll from %lld", s, (long long) httpOffset);
        httpQueue(s->tempBuffer->bytes, n);
        httpReq = httpx::ReqPoll;
        s->proxyAuthState = 32;
    }
    s->adjustWriteOp();
}

bool CatTransport::httpProcessRead(NativeByteBuffer *buffer) {
    if (httpParser == nullptr) {
        s->closeSocket(1, -1);
        return false;
    }
    // A read can hold more than one complete response (keep-alive reply plus
    // whatever follows it). Drain on `consumed` the way wsProcessRead does;
    // feeding the whole slice once and forgetting the remainder is how the WS
    // path lost payloads. Copy the slice first: httpSendNext() and
    // onReceivedData() both use networkBuffer, which is this read's buffer.
    uint32_t total = buffer->limit();
    if (httpScratch == nullptr || httpScratchCapacity < total) {
        delete httpScratch;
        httpScratch = new NativeByteBuffer((uint32_t) total);
        httpScratchCapacity = total;
    }
    httpScratch->clear();
    httpScratch->writeBytes(buffer->bytes(), total);
    httpScratch->flip();
    const uint8_t *rdata = httpScratch->bytes();
    uint32_t off = 0;
    while (off < total && httpParser != nullptr) {
        uint32_t consumed = 0;
        httpx::ParseResult r = httpParser->feed(rdata + off, total - off, &consumed);
        if (r == httpx::Failed) {
            if (LOGS_ENABLED) DEBUG_E("connection(%p) http response malformed", s);
            s->closeSocket(1, -1);
            return false;
        }
        if (r != httpx::Done) {
            return true;
        }
        // Copy the fields we need: reset() writes over the parser's Response
        // and a reference into it would read back as an empty 0-status reply.
        const int status = httpParser->resp().status;
        const int64_t catNext = httpParser->resp().catNext;
        const uint8_t *body = httpParser->resp().body;
        const uint32_t bodyLen = httpParser->resp().bodyLen;
        int req = httpReq;
        httpReq = httpx::ReqNone;
        httpParser->reset();

        if (req == httpx::ReqSession) {
            // Body is {"sid":"…"}. Extract the value between the first pair of
            // quotes after "sid".
            httpSid.clear();
            if (body != nullptr && bodyLen > 0) {
                const char *p = (const char *) body;
                uint32_t n = bodyLen;
                for (uint32_t i = 0; i + 5 < n; i++) {
                    if (p[i] == 's' && p[i + 1] == 'i' && p[i + 2] == 'd' && p[i + 3] == '"') {
                        uint32_t j = i + 4;
                        while (j < n && (p[j] == ':' || p[j] == ' ' || p[j] == '"')) {
                            j++;
                        }
                        uint32_t start = j;
                        while (j < n && p[j] != '"') {
                            j++;
                        }
                        if (j > start) {
                            httpSid.assign(p + start, j - start);
                        }
                        break;
                    }
                }
            }
            if (httpSid.empty() || status != 200) {
                if (LOGS_ENABLED) DEBUG_E("connection(%p) http session open failed (%d %uB)", s, status, bodyLen);
                s->closeSocket(1, -1);
                return false;
            }
            if (LOGS_ENABLED) DEBUG_D("connection(%p) http session opened sid=%s", s, httpSid.c_str());
            // The transport is live. WS reaches this point by dropping back to
            // state 0 after the 101; HTTP never leaves 30-33, so the connect
            // has to be reported here or ConnectionsManager never releases a
            // queued request and the link sits idle with an open session.
            if (!s->onConnectedSent) {
                s->onConnected();
                s->onConnectedSent = true;
            }
            // Now that the session exists, the normal cycle can begin.
            httpSendNext();
            if (httpParser == nullptr) {
                return true;
            }
        } else if (status == 410) {
            // Session expired or offset lost: tear down and let the upper
            // layer reconnect, which reopens a fresh session.
            if (LOGS_ENABLED) DEBUG_E("connection(%p) http session gone (410)", s);
            s->closeSocket(1, -1);
            return false;
        } else if (req == httpx::ReqPush) {
            if (status != 204 && status != 200) {
                if (LOGS_ENABLED) DEBUG_E("connection(%p) http push failed (%d)", s, status);
                s->closeSocket(1, -1);
                return false;
            }
            httpSendNext();
            if (httpParser == nullptr) {
                return true;
            }
        } else if (req == httpx::ReqPoll) {
            if (status == 204 || bodyLen == 0) {
                // Quiet hold: just poll again.
                httpSendNext();
                if (httpParser == nullptr) {
                    return true;
                }
            } else if (status != 200) {
                // An HTML error page or a redirect is not MTProto: never feed
                // it upward.
                if (LOGS_ENABLED) DEBUG_E("connection(%p) http poll failed (%d %uB)", s, status, bodyLen);
                s->closeSocket(1, -1);
                return false;
            } else {
                if (catNext > httpOffset) {
                    httpOffset = catNext;
                } else {
                    httpOffset += bodyLen;
                }
                if (LOGS_ENABLED) DEBUG_D("connection(%p) http poll %uB from %lld", s, bodyLen, (long long) httpOffset);
                NativeByteBuffer *out = ConnectionsManager::getInstance(s->instanceNum).networkBuffer;
                out->clear();
                out->writeBytes((uint8_t *) body, bodyLen);
                out->flip();
                s->onReceivedData(out);
                if (httpParser == nullptr) {
                    return true;
                }
                httpSendNext();
                if (httpParser == nullptr) {
                    return true;
                }
            }
        } else {
            // A response arrived with no request recorded: protocol violation.
            s->closeSocket(1, -1);
            return false;
        }
        if (consumed == 0) {
            break;
        }
        off += consumed;
    }
    return true;
}
