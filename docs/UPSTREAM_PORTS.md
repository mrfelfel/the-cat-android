# Upstream ports — The Cat

What we cherry-picked from upstream Telegram Android, from which version, and
what we deliberately left out. Keep this file current whenever another port
lands: add a row to the table and a section with the exact files.

## Baseline

- Fork base: **12.10.1**, upstream commit `62b56a07c`, 2026-08-25, versionCode 7038.
- Upstream latest at the time of the first batch: **13.4.0**, commit `378037ad3`,
  2026-12-01, versionCode 7371.
- TL layer stays **229**. Upstream is at 235; anything that needs newer
  constructors must add them explicitly, never bump the whole layer.

## Ported

| Landed (local commit) | Upstream source | Upstream commit | What |
|---|---|---|---|
| `cat/rebrand` working tree | 13.0.3 (7183), cumulative 12.10.4→13.0.3 | `0aae95980` | GlassEngine + blur3 render pipeline |
| `cat/rebrand` working tree | 13.0.2 (7175) | `f32ffeec7` | Download scheduler: 8 connections + per-DC byte budget |
| `cat/rebrand` working tree | 13.0.0 (7158) | `5e56d3434` | Handshake hardening |
| `cat/rebrand` working tree | 13.4.0 (7371) | `378037ad3` | DownloadSpeedEstimator + cancelled-response policy |
| `cat/rebrand` working tree | 13.4.0 (7371) | `378037ad3` | Captcha generations + deserialize depth limit |
| `cat/rebrand` working tree | fork-local (not upstream) | — | CatTransport: WSS/HTTP relay moved out of ConnectionSocket |

## 1. CatTransport (fork-local refactor)

Not an upstream port. The fork's WebSocket and HTTP long-poll relay code lived
inside `ConnectionSocket`, so every upstream change to that file collided with
it. All relay state now lives in one class:

- New: `TMessagesProj/jni/tgnet/cattransport.h`, `cattransport.cpp`
- `ConnectionSocket.h/.cpp` keep only hooks: `configure`, `recvInto`,
  `processRead`, `onWritable`, `sendStream`, `wantsWrite`, `reset`.
- `CMakeLists.txt` adds `cattransport.cpp`.
- Secret formats are unchanged: `\xff` = WebSocket, `\xfe` = HTTP long-poll,
  flags in byte 1, optional 32-byte SPKI pin, shared secret after.

When merging upstream `ConnectionSocket.cpp`, keep the relay hooks and move any
new socket-phase logic through `CatTransport`; do not move framing state back.

## 2. GlassEngine and blur3 (upstream 13.0.3, `0aae95980`)

Cumulative state of the glass work introduced in 12.10.4 (`c84801762`) and
finished through 13.0.3. Ported as the 13.0.3 generation, not the later 13.4
`GlassDrawable` rewrite.

- New: `utils/glass/GlassEngine.java`,
  `utils/glass/positions/GlassPositionsArray.java`,
  `utils/glass/positions/GlassPositionsMerger.java`
- `ui/Components/blur3/`: `BlurredBackgroundDrawableViewFactory`,
  `DownscaleScrollableNoiseSuppressor`, `drawable/BlurredBackgroundDrawable`,
  `drawable/BlurredBackgroundDrawableRenderNode`,
  `drawable/color/BlurredBackgroundProviderBuilder`,
  `drawable/color/impl/BlurredBackgroundProviderImpl`, `utils/Blur3Utils`
- `RecyclerListView`: extracted `captureChildren`, added
  `shouldClipChildToSection`; `RecyclerListViewWithOverlayDraw` captures overlay
  children.
- `BaseFragment`: per-fragment `glassEngine`, `onViewCreated(view)` sets the root.
- `EmojiView`: engine wiring for emoji/GIF/sticker grids and pager, factory
  outset/engine registration, `Blur3Utils.captureRelativeParent`, animated-emoji
  `captureChildren`.
- `ChannelAdminLogActivity`: engine wiring, position merge/clip, old
  `OnPostDrawView`/`ViewPositionWatcher` path removed.

The fork's own `ui/Components/glass/Cat*` files were not touched.

## 3. Download scheduler (upstream 13.0.2, `f32ffeec7`)

- `jni/tgnet/DownloadRequestBudget.h` (new): per-DC, per-small/normal byte
  budget. 2 MB normal, 16 MB premium; control requests bypass the budget.
- `jni/tgnet/Defines.h`: `DOWNLOAD_CONNECTIONS_COUNT` 2 → 8;
  `RequestFlagSmallDownload`, `RequestFlagDownloadByteBudget`.
- `jni/tgnet/MTProtoScheme.h`: `TL_api_request::downloadSize` (local metadata,
  never serialized).
- `jni/tgnet/ConnectionsManager.cpp/.h`: budget snapshot per scheduling pass,
  per-socket download forcing, session-response filtering per download socket.
- `jni/TgNetWrapper.cpp`: `native_sendRequest` takes `downloadSize`.
- `tgnet/ConnectionsManager.java`: constants and `downloadSize` extraction.
- `messenger/FileLoadOperation.java`: opt-in policy, connection rotation across
  8 sockets, request flags.

## 4. Handshake hardening (upstream 13.0.0, `5e56d3434`)

`jni/tgnet/Handshake.cpp` only:

- `pq` must be present and exactly 8 bytes.
- `encrypted_answer` present, at least SHA1 length, AES-block aligned.
- Hash retry loop bounded by the actual buffer length.
- Decoded DH params must be non-null and carry nonce/server_nonce/dh_prime/g_a.

Retries go through `beginHandshake(false)`; no new state.

## 5. DownloadSpeedEstimator (upstream 13.4.0, `378037ad3`)

- New `messenger/DownloadSpeedEstimator.java`: 128 KB / 2 chunks / 500 ms
  samples, 3 Mbps fast threshold, 60 s freshness. **Adapted**: the fork still
  uses ExoPlayer2, so the fallback imports
  `com.google.android.exoplayer2.upstream.DefaultBandwidthMeter`, not Media3.
- `FileLoadOperation.java`: `measureSpeed` on successful chunks; cancelled-byte
  accounting per connection slot; `getMaxCancelledBytesPerConnection()` returns
  256 KB for slow story loads and 1 MB otherwise. `waitingDownloadSize` arrays
  are sized `ConnectionsManager.DownloadConnectionsCount` and indexed by
  `connectionType >>> 16`.

## 6. Captcha generations and deserialize depth (upstream 13.4.0, `378037ad3`)

- `Defines.h`: `MAX_DESERIALIZE_DEPTH 16`; delegate
  `onCaptchaCheck(..., int32_t generation, ...)`.
- `Request.h`: `captchaCheckGeneration`.
- `ConnectionsManager.cpp/.h`: capped `TLdeserialize` wrapper +
  `TLdeserializeInternal`; API request deserialization error cleanup; captcha
  generation increments with a 5-check cap; `removeCaptchaWrappers` rewrites the
  RPC chain before re-wrapping; `receivedCaptchaResult(token, generation, ...)`
  ignores stale generations.
- `TgNetWrapper.cpp`: new JNI signatures for `native_receivedCaptchaResult` and
  `onCaptchaCheck`.
- `tgnet/ConnectionsManager.java`: matching native/Java signatures; captcha
  request dispatched on the UI thread.
- `messenger/CaptchaController.java`: rewritten to one request per token with a
  generation and a single completion.

## Assessed, not ported

- **Web proxy** (12.10.2 `163356809` → 13.0.0 `5e56d3434`,
  `utils/proxy/WebProxyTransport`, `WebProxyConnectionTester`, `ProxySettings`,
  proxy UI and schema v3). Needs an MTProxy endpoint; the Cat server speaks the
  custom WS/HTTP relay instead. Would add ~2 000 lines and a second proxy stack
  with no server counterpart.
- **Media3 streaming** (12.10.2, `FileStreamLoadOperation`). The full delta is
  the ExoPlayer2→Media3 migration plus the listener plumbing `BaseDataSource`
  already provided; no functional gain without migrating the whole player.
- **UI performance bundle**: PiP overhaul (13.2.1), Compact Mode (13.2.0), HEIF
  motion photos (13.2.1). UI-only, needs device verification; deferred.

## Verification

- `:TMessagesProj_AppStandalone:assembleAarmStoreDebug` — green on 2026-12-02.
- Device SM-A556E (Android 14): app launched, WSS upgrade to `bizibazi.ir:443`
  succeeded (`ws upgrade ok, hello queued`), chat connected, no app crash.
- Still to verify on device: HTTP long-poll path, several simultaneous
  downloads under the byte budget, slow-network story policy, full captcha
  round-trip.

## Merge guidance for the next upstream bump

1. `ConnectionSocket.*` should only need the relay hooks; anything else is
   upstream's and merges normally.
2. `ConnectionsManager.cpp` still contains transport changes and the download
   scheduler. Apply upstream hunks selectively; do not replace the file.
3. `Defines.h` now carries request flags and `MAX_DESERIALIZE_DEPTH`; keep them
   aligned with `ConnectionsManager.java`.
4. TL layer remains 229. A feature that needs a newer constructor gets that
   constructor added explicitly, with its `_layerNNN` fallback, not a layer bump.
