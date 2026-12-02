# Tools

## StegoCarrier.html

Turns any photo into a carrier for the signed `servers-v2.json`.

Open it in a browser, paste (or fetch) the document, drop a photo, build.

Two modes, and the choice matters more than anything else here:

**نامرئی (LSB)** — the document goes into the least significant bits of the
RGB channels. The photo looks untouched and the output is small. It must stay
**PNG**: any re-encode destroys the bit plane. Measured on a real 750×500
photo, JPEG loses the payload at quality 100, 90 and 75 alike — JPEG's
transform quantises every pixel, so there is no quality setting that preserves
an LSB plane.

**مقاوم (QR)** — the document is zlib-compressed, base64-encoded and drawn as a
QR code on the picture. Visible, but it survives re-compression, which is what
matters if the image will pass through a service that re-encodes it.

### Sizing for the size that arrives

The export is rendered at the width the image will actually be seen at (the
"عرض نهایی" field, default 1280), not larger. Exporting 3000px and letting the
host downscale loses most of every module, which is how a code that looked fine
in the panel arrives unreadable.

The code sits on a flat white card rather than directly on the photo. Over
texture, JPEG's high-frequency loss blurs black modules into the background at
exactly the moment the code needs contrast. Modules are drawn at an integer
pixel count, and the panel picks the tier with the largest modules — for the
published document that is version 29 at 5px per module, which decoded at every
JPEG quality from 92 down to 30.

After building, the panel pushes the image through the same downscale-and-JPEG
path a chat app applies and counts how many modules came out changed. The
second canvas below the button is what the recipient sees; if the code is
legible there, it will be read.

### What actually limits decode reliability

Not ECC level, and not data corruption. Measured with `gozxing` — the decoder
the client uses — a clean 133-module code at 4px modules decoded at only 10 of
21 widths between 1280 and 480px, and the failures alternate rather than
following any size threshold. The same frames decode once edges are restored.
So the client's `decodeQRPayload` retries the frame sharpened and enlarged
after the plain pass; that took the sweep from 10/21 to a majority, and reads
the panel's own output at every width down to 700px.

`qr-encode.js` is a self-contained QR encoder (byte mode, versions 1–40, all
ECC levels). It is deliberately not loaded from a CDN: a tool for building
censorship-resistant carriers should not depend on a reachable third party.
Version selection matches `segno` exactly.

Verified against `gozxing` across all ECC levels, on the published document,
and after a second re-compression of the shipped file.

## ApkServerInspector.html

Opens an APK and pulls out the RSA public key(s), the server host and its port(s).
Everything runs in the page — the file is read with the File API and never leaves
the machine, and nothing is loaded from a CDN. `apk-server-inspect.mjs` is the same
core on the command line:

```bash
node tools/apk-server-inspect.mjs dist/TheCat-*-ARM-ZeroHub.apk
node tools/apk-server-inspect.mjs --json some.apk
node tools/apk-server-inspect.mjs --no-native some.apk
```

It reads the ZIP itself, then dex string pools and `code_item` instructions —
no decompiler. Keys come from `BEGIN ... PUBLIC KEY` blocks and from bare base64
blobs in dex strings, assets and (optionally) `lib*.so`; each is ASN.1-parsed so
the reported bits and exponent are the real ones. The fingerprint is Telegram's,
not a generic digest: TL `bytes(n)` then `bytes(e)` (length header *and* payload
padded to 4 bytes, as `NativeByteBuffer::writeByteArray` does), SHA-1, last 8
bytes little-endian. On this repo's key that is `0x19a8af0a0c89b11a`, checked
against an independent `node:crypto` implementation.

Ports are the hard part: `DEFAULT_PORT = 30001` is a compiled `const/16`, not a
string. The scanner walks each method that references a host string and takes
literals written into the register that is then stored by `iput` on a field whose
name contains `port`. A register-exact match is shown bare; anything weaker gets
a `?`. When two exact constants feed the same field — the dev/prod flavor
conditional in `TheCatServers.thecatServer()` — both are listed and flagged as
branch-dependent, because which one runs is a runtime decision.

Keys that only exist inside a shared object are marked: no app code references
them, and in this app they are the old Telegram keys still compiled into
`libtgnet`.

What it cannot see: strings built at runtime (split or encrypted key blobs),
and anything the client fetches later — the official Telegram DC list arrives
with `help.getConfig`, so it is never in the APK. Hostnames are filtered by a
real-TLD check so preference keys like `android.intent.extra.email` do not
masquerade as servers; the rest land in a collapsed list.

Checked on all four `dist/` APKs (standalone, Bazaar, DEV, fat): package,
version name/code, the 2048-bit key with class `org.telegram.thecat.TheCatServers`,
host `62.220.127.238` and ports 30001/30098 are recovered in ~1.3 s (ARM,
without native libs) and ~2 s on the fat APK with native scanning.
