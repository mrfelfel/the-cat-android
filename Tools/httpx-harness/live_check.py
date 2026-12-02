#!/usr/bin/env python3
"""HTTP long-poll client for the Cat relay, written to the same contract the
C++ codec in TMessagesProj/jni/tgnet/httpx.cpp must satisfy.

It speaks the real envelope — hello auth, session, push, held poll, resume
offset — and checks the response shape the client depends on:

  * every response carries Content-Length (the client has no chunked decoder)
  * X-Cat-Next is the absolute server→client byte offset
  * a quiet hold is 204 with no body, an expired session is 410
  * a bad hello gets the cover site, never a protocol error

Usage:
  live_check.py --base http://127.0.0.1:18443 --secret <hex>
  live_check.py --base https://bizibazi.ir   (secret read from the document)
"""
import argparse
import hashlib
import hmac
import http.client
import json
import os
import secrets
import sys
import time
import urllib.parse

fails = 0


def check(ok, what):
    global fails
    print(("  ok   " if ok else "  FAIL ") + what)
    if not ok:
        fails += 1


def make_hello(secret):
    version = 1
    ts = int(time.time())
    nonce = secrets.token_bytes(16)
    msg = bytes([version]) + ts.to_bytes(8, "big") + nonce
    return msg + hmac.new(secret, msg, hashlib.sha256).digest()


def connect(base, timeout=40):
    u = urllib.parse.urlsplit(base)
    if u.scheme == "https":
        import ssl
        ctx = ssl.create_default_context()
        return http.client.HTTPSConnection(u.hostname, u.port or 443, timeout=timeout, context=ctx)
    return http.client.HTTPConnection(u.hostname, u.port or 80, timeout=timeout)


def request(conn, method, path, body=None, headers=None):
    h = {"Host": conn.host, "Connection": "keep-alive"}
    if body is not None:
        h["Content-Type"] = "application/octet-stream"
        h["Content-Length"] = str(len(body))
    h.update(headers or {})
    conn.request(method, path, body=body, headers=h)
    r = conn.getresponse()
    data = r.read()
    return r, data


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", required=True, help="relay base URL, e.g. http://127.0.0.1:18443")
    ap.add_argument("--secret", help="shared secret, hex")
    ap.add_argument("--document", help="plaintext network document to read the secret from")
    ap.add_argument("--session-only", action="store_true",
                    help="stop after the quiet poll (safe against the live server: "
                         "nothing is pushed into the Cat upstream)")
    args = ap.parse_args()

    secret_hex = args.secret
    if not secret_hex and args.document:
        doc = json.load(open(args.document))
        for s in doc["servers"]:
            for e in s.get("endpoints", []):
                if e.get("transport") == "http":
                    sec = e["secret"]
                    # \xfe | flags | [pin32] | secret
                    off = 34 if (int(sec[2:4], 16) & 0x02) else 2
                    secret_hex = sec[off:]
                    break
    if not secret_hex:
        sys.exit("need --secret or --document")
    secret = bytes.fromhex(secret_hex)

    conn = connect(args.base)
    print("relay:", args.base)

    # 1. Session open.
    r, data = request(conn, "POST", "/v1/session", make_hello(secret))
    check(r.status == 200, "session opens (%d)" % r.status)
    check(r.getheader("Transfer-Encoding") is None and r.getheader("Content-Length") is not None,
          "session reply has Content-Length")
    sid = ""
    try:
        sid = json.loads(data)["sid"]
    except Exception:
        pass
    check(bool(sid), "session reply carries a sid")
    if not sid:
        sys.exit("cannot continue without a sid")

    auth = {"X-Cat-Sid": sid}

    # 2. Quiet hold.
    t0 = time.time()
    r, data = request(conn, "GET", "/v1/poll?from=0&hold=700", headers=auth)
    dt = time.time() - t0
    check(r.status == 204 and not data, "quiet poll is 204 with no body (%d, %.2fs)" % (r.status, dt))

    if args.session_only:
        conn.close()
        print("\n%s" % ("all ok" if not fails else "%d FAILURE(S)" % fails))
        return 1 if fails else 0

    # 3. Push, then read it back through the poll.
    payload = bytes(range(256)) * 4  # 1 KiB, enough to expose chunking decisions
    r, data = request(conn, "POST", "/v1/push", payload, auth)
    check(r.status in (204, 200), "push accepted (%d)" % r.status)
    r, data = request(conn, "GET", "/v1/poll?from=0&hold=5000", headers=auth)
    check(r.status == 200, "poll returns data (%d)" % r.status)
    check(r.getheader("Transfer-Encoding") is None,
          "data poll is not chunked (TE=%s)" % r.getheader("Transfer-Encoding"))
    cl = r.getheader("Content-Length")
    check(cl is not None and int(cl) == len(data), "data poll Content-Length matches body")
    check(data == payload, "echoed bytes intact (%d)" % len(data))
    nxt = r.getheader("X-Cat-Next")
    check(nxt is not None and int(nxt) == len(payload), "X-Cat-Next offset (%s)" % nxt)

    # 4. Large payload: crosses Go's 2 KiB sniff buffer, where chunked starts.
    big = bytes([(i * 7) & 0xFF for i in range(9000)])
    r, data = request(conn, "POST", "/v1/push", big, auth)
    check(r.status in (204, 200), "large push accepted (%d)" % r.status)
    r, data = request(conn, "GET", "/v1/poll?from=%d&hold=5000" % len(payload), headers=auth)
    check(r.getheader("Transfer-Encoding") is None,
          "large poll is not chunked (TE=%s)" % r.getheader("Transfer-Encoding"))
    check(data == big, "large echoed bytes intact (%d)" % len(data))
    check(int(r.getheader("X-Cat-Next") or -1) == len(payload) + len(big), "large X-Cat-Next")

    # 5. Bad offset tells the client to resync.
    r, data = request(conn, "GET", "/v1/poll?from=999999&hold=500", headers=auth)
    check(r.status == 410, "bad offset is 410 (%d)" % r.status)

    # 6. Probe resistance: an unsigned hello never sees a protocol error.
    r, data = request(conn, "POST", "/v1/session", b"\x00" * 57)
    check(r.status == 200 and b"<" in data[:64],
          "bad hello gets the cover site (%d, %r)" % (r.status, data[:32]))

    conn.close()
    print("\n%s" % ("all ok" if not fails else "%d FAILURE(S)" % fails))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
