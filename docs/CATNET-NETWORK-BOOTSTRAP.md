# CatNet bootstrap failure: what the fleet reported, and the parallel path

Status: client change implemented in `network-base` + the app wrapper; mirror 1
live, mirror 2 waiting for host access.
Evidence window: 2026-12-01 → 2026-12-08 (canalyze diagnostics, prod Prometheus).

## 1. Summary

Users report two different things — "the app is stuck/stopped" and "it is very
slow". canalyze says they are one incident:

- **No crash.** In seven days: 0 fatal, 0 crash rows, 3 ANR. The app is not
  dying; address discovery is failing and the user sees an app that never gets
  a working endpoint.
- **23,844 `catnet: no layer produced a valid document`** reports from **120 of
  143 active people** (84 %) in the same week. The daily count climbed from 833
  (Dec 1) to 4,161 (Dec 7) as the fleet grew.
- **87,247 slow-request reports** (> 5 s) from **139 people**, on methods whose
  server side answers in **5–25 ms**. The wait is before the request reaches
  the server.

Both point at one thing: on Iranian mobile networks the published document is
not reachable through any of the sources the client currently tries, and the
client spends its timeouts one after another before admitting it.

## 2. What the report actually carries

A representative failure, from the diagnostics table:

```
catnet: no layer produced a valid document:
 L0 probe: no seed reachable;
 L1 static:185.199.108.133→raw.githubusercontent.com: context deadline exceeded;
 L2 static:185.199.109.133→raw.githubusercontent.com: context deadline exceeded;
 L3 static:185.199.110.133→raw.githubusercontent.com: context deadline exceeded;
 L4 static:185.199.111.133→raw.githubusercontent.com: context deadline exceeded;
 L5 static:185.199.108.133→raw.githubusercontent.com: context deadline exceeded;
 L6 goproxy:package-mirror.liara.ir: context deadline exceeded;
 L7 goproxy:goproxy.cn: context deadline exceeded;
 L8 goproxy:proxy.golang.org: context deadline exceeded;
 L9 dns: dns cdn.jsdelivr.net: system: lookup ... i/o timeout; dot:8.8.8.8 ...;
 doh:https://8.8.8.8/dns-query ...; 10.202.10.202 ...; 178.22.122.100 ...
```

Every layer is a different route to **`servers-v5.json`**, the signed bootstrap
document (1.5–2.5 KiB, AES-256-GCM + Ed25519). The payload is not optional: the
document is what names the reachable endpoint and the transports (tcp / ws /
http) that reach it. A client that cannot read it still has the compiled-in
seed `62.220.127.238:30001`, and that seed is also what layer 0 probes — it is
the one thing that can still work.

The failure distribution is not a niche network:

| OS version | reports | people |
|---|---|---|
| 16 | 5,638 | 22 |
| 15 | 4,555 | 29 |
| 14 | 4,510 | 16 |
| 17 | 2,900 | 13 |
| 11 | 2,896 | 13 |
| 13 | 2,564 | 16 |

It is the whole install base, not one carrier or one OEM.

`L0 probe: no seed reachable` matters on its own: when the seed does not answer
either, the client has no address at all and retries the document every few
seconds. Two reports from the same install 28 seconds apart (`b=2994237`,
`b=2994240`) show the retry loop.

## 3. Why "stopped" and "slow" are the same incident

Client-measured p50 for requests that exceeded 5 s, seven days:

| method | slow reports | people | client p50 | server `ok` mean |
|---|---|---|---|---|
| `upload.getFile` | 19,683 | 106 | 9.8 s | 15.5 ms |
| `messages.reportMessagesDelivery` | 7,517 | 71 | 33 s | 12.6 ms |
| `help.getAppConfig` | 5,817 | **134** | **50 s** | 4.9 ms |
| `messages.getMessagesReactions` | 2,999 | 72 | 8.7 s | 11–35 ms |
| `account.updateStatus` | 2,903 | 117 | 20 s | 10–24 ms |
| `updates.getChannelDifference` | 2,797 | 93 | 16 s | 29 ms |

The server is not slow: 1.67 M RPC/day, 22,420 errors (1.3 %), and the methods
above answer in milliseconds. The 50 s on `help.getAppConfig` — a request the
server handles in 5 ms — is time spent waiting for a connection that the client
never establishes properly because it is pinned to an endpoint it reached
without the document.

Server-side connection counters agree:

- 545,804 connections opened / 24 h;
- 4,409 handshake aborts `exchange_error` and 2,556 `req_pq_loop` / 24 h.

Those are clients failing the handshake, not the server refusing.

## 4. Crash-safety audit (the "it crashes" reports)

canalyze has no fatal crash for this build, so the crash claim is not proven by
telemetry. What we can prove is that the path had no fence:

1. **Go escaping panics.** `catnet` is a gomobile library inside the app
   process. Any panic in a source, a decoder or a resolver goroutine aborts the
   process with **no Java stack trace** — it looks exactly like a native crash
   and never reaches the `crash` diagnostic handler.
2. **Java startup call not guarded.** `ApplicationLoader.onCreate` called
   `TheCatServers.startCatNetResolution()` bare. Anything thrown there — a
   `SharedPreferences` failure, thread creation, the native library — killed
   startup. That is indistinguishable from "cat stopped on open".
3. **The resolve thread is guarded** (`catch (Throwable)` in `runResolve`), so
   the async part was already safe; the synchronous entry points were not.

Fixed in this change (see §5). The invariant is now explicit:

> address discovery is an enhancement; the compiled-in seed is the floor.
> Nothing in discovery may throw past its own boundary.

The failure itself is still reported, once per resolve, as
`catnet_resolve_failed` (`network` kind) with the reason truncated to 300 chars
— not as `error`/`FileLog`, which is what used to turn a blocked network into
75 k "app errors" on the dashboard.

## 5. The parallel path

### 5.1 Client: a dedicated manager

New file `network-base/lib/manager.go`:

```go
type Manager struct {
    Sources          []Source      // mirrors, static IPs, Go proxies
    PerSourceTimeout time.Duration // default 4 s
    HedgeDelay       time.Duration // default 350 ms
    Eager            int           // default 4
    Parse            func([]byte) (*Envelope, error) // default ParseEnvelope
}
```

Semantics:

- The first `Eager` sources start **immediately**. The rest start after
  `HedgeDelay`, so a reachable operator mirror usually wins before the
  expensive fallbacks open a socket at all.
- **Verification decides the winner**, never latency. A captive portal that
  answers 200 with HTML loses the race; a 200 from a mirror is not trusted
  until the Ed25519 signature verifies.
- The winner cancels every in-flight sibling. The result channel is buffered to
  the number of sources, so a slow loser can always deliver its attempt and no
  goroutine blocks on a channel nobody reads any more.
- Every source runs under `recover()`. One panicking source costs that source,
  not the process.
- `Resolver.Resolve` itself is wrapped in `recover()`; at the gomobile boundary
  `ResolveJSON`, `FirstAddr`, `ConfigJSON`, `PaymentsEnabled` and `PaymentMode`
  each have their own guard as well.

`Options.Parallel` turns the layer-1 block (mirrors → static GitHub IPs → Go
proxies) into a single `ParallelLayer`. `Options.MirrorHost` gained an optional
`Port`, so a mirror can live on a high port where 80/443 belong to another
vhost.

One latent bug fixed on the way: after the first successful fetch, `learn()`
rebuilt the layer chain from `repo/branch/file` alone, silently dropping every
caller-supplied input (mirrors included). The resolver now keeps the original
`Options` and rebuilds from it.

### 5.2 Ordering

The operator's mirrors move to the **front** of the chain, ahead of the GitHub
literal IPs. They are the only endpoints controlled end to end, and a blocked
static IP is the slowest thing in the old chain: four addresses × 3 s of
timeouts before the first mirror was even tried.

### 5.3 Server side

Mirrors serve the published document over **plain HTTP on port 30055**. Not
HTTPS, not 443, on purpose:

- no DNS name to poison and no certificate to expire or mis-issue;
- the document is already signed and encrypted — the transport carries no
  trust, so TLS would only add a failure mode;
- 80/443 on both hosts already belong to unrelated vhosts.

| host | path | status |
|---|---|---|
| `5.56.132.253:30055` | `/servers.json`, `/servers-v3.json`, `/servers-v5.json` | **live** — systemd user unit `catnet-mirror`, `Restart=always`, linger enabled |
| `62.220.127.235:30055` | same | **live** — same unit as user `catroom`; linger enabled, `ufw allow 30055/tcp` |

Document roots: `/home/main/catnet` and `/home/catroom/catnet`.

Republishing a document is one command; it installs or refreshes the unit on
every host, copies the files, restarts the service and compares SHA-256 of the
bytes served over HTTP:

```bash
scripts/publish-mirror.sh main@5.56.132.253 main@62.220.127.235
```

No restart is needed for a document change alone — the client cache-busts with
`?t=` — but the script restarts anyway so a first install is one step. The
30-day `expires_at` is the deadline that forces a republish.

## 6. Decision chain

| decision | why | rejected alternative |
|---|---|---|
| Race in parallel, not sequentially | blocked layers never answer; sequential pays every timeout (measured: 30 s+ before first success) | "shorter timeouts" — hides the same sum, breaks slow-but-alive carriers |
| Hedge the tail instead of firing all at once | a mobile radio pays per connection; the eager four are the operator mirrors | full fan-out — battery/radio cost on every retry loop |
| Verify before winning | a captive portal is the common 200 in Iran | "first response wins" — poisons the chain |
| Plain HTTP on a high port for mirrors | no DNS, no certificate, signature is the trust; host ports 80/443 are taken | HTTPS on the IP — fails verification unless the cert covers an IP, and pins the operator to a cert lifecycle |
| Operator mirrors before GitHub IPs | only endpoints under our control; GitHub raw is blocked on every measured network | GitHub first — the current behaviour, and the incident |
| Keep the seed as floor | the seed probe is the one route that does not need a document | "fail closed when no document" — turns a discovery problem into an outage |
| Recover at every boundary | a Go panic inside gomobile is an abort with no Java trace | trust the code — this is the crash-shaped report |
| Report as `network`, not `error` | 4 k blocked-network events/week were inflating the error dashboard | keep `FileLog.e` — this is how it read as 75 k app errors |

## 7. Verification

- `go test ./lib/... ./mobile/... -count=1` — green, including new tests:
  first valid wins, unverified bytes rejected, losers cancelled, tail not
  started after a win, panic becomes error, mirror port handling, parallel
  layer inside the resolver chain.
- End-to-end against the live mirror, with the real embedded signing keys:
  `source=http:5.56.132.253:30055 addr=62.220.127.238:30001 took=103ms`.
  Previously the same machine needed the GitHub path or failed.
- Failover: with `5.56.132.253` stopped, the same resolve came from
  `62.220.127.235` in 289 ms; with both up, either wins in ~110 ms. The
  compiled-in seed address was identical in all three runs.
- AAR rebuilt with `gomobile bind -androidapi 21 -target=android`; mirror IPs
  are present in all four ABIs; `Mobile.version()` reports `1.1.0`.
- Java: `startCatNetResolution` / `refreshCatNetResolution` wrapped in
  `catch (Throwable)` and downgraded to `FileLog.d`.

Not verified: the Android build itself and a device install — the release
pipeline has to produce the APK, and the first device should be checked with
`adb logcat | grep CatNetResolver` (expected: `endpoint -> auto (...) host=...`,
no `resolve failed`).

## 8. Rollout

1. Publish `servers-v5.json` and copy it to every mirror (`5.56.132.253` done).
2. Deploy the rebuilt AAR + Java guard in the next release build.
3. Watch `GET /v1/stats/diagnostics?app=thecat&kind=network&days=1` — the
   `catnet_resolve_failed` count should fall to near zero, and `slow` should
   follow within a day.
4. Re-check `help.getAppConfig` p50 on the client dashboard; it is the cleanest
   signal that clients hold a real endpoint.

## 9. Open items

- **Port reachability from Iranian mobile networks** is the one thing not
  measurable from here: 30055 is not a well-known port, and a carrier that
  filters unknown high ports would hide both mirrors at once. A device test on
  mobile data is the acceptance check. If it fails, move both units to a
  permitted port (the publish script takes `CATNET_MIRROR_PORT`) and rebuild the
  AAR with the matching constant.
- **Firewall state is part of the deployment**: `.235` runs `ufw` with a default
  deny, so the mirror needs `ufw allow 30055/tcp` and a user lingering
  (`loginctl enable-linger`) for the unit to survive logout. Both were applied
  once; a rebuilt host needs them again.
- **Document version skew**: the mirror serves `servers.json` (kid 4 era),
  `servers-v3.json` and `servers-v5.json`. Older clients keep reading what they
  understand; no client is forced onto the new file.
- **`thecat_channel.txt`**: the current source already downgraded the missing
  asset to `FileLog.d`; the 17 k reports in the fleet come from the shipped
  build, and the next release closes them.

## 10. Build handoff (Android agent)

Everything below is already in the working tree. The only thing missing is the
APK.

### What is already done

| path | state |
|---|---|
| `network-base/lib/manager.go` | new — the racing manager |
| `network-base/lib/manager_test.go` | new — 9 tests, all green |
| `network-base/lib/resolve.go` | `Options.Parallel*`, `ParallelLayer` handling, panic guard, mirrors first, `learn()` keeps caller options |
| `network-base/lib/payload.go` | `MirrorHost.Port` |
| `network-base/mobile/mobile.go` | mirrors + `Parallel: true`, recover at every boundary, `Version() = 1.1.0` |
| `network-base/scripts/publish-mirror.sh` | new — deploy/refresh the mirrors |
| `TMessagesProj/libs/catnet.aar` | **replaced** with the v1.1.0 gomobile build (4 ABIs, both mirror IPs present) |
| `TMessagesProj/src/main/java/org/telegram/thecat/TheCatServers.java` | startup/refresh guarded with `catch (Throwable)` |

The Java API of the AAR did not change; verified with `javap` on `classes.jar`:
`newForFile`, `resolveJSON`, `firstAddr`, `configJSON`, `paymentMode`,
`paymentsEnabled`, `version`. No Java call site needs editing.

### Build

```bash
scripts/release-apk.sh --arm
```

Nothing else to configure — the AAR is consumed from `TMessagesProj/libs/`.

### Verify the artifact

```bash
APK=dist/TheCat-*-ARM-ZeroHub.apk
unzip -l "$APK" | grep -E 'libgojni\.so|catnet'
unzip -p "$APK" lib/arm64-v8a/libgojni.so | LC_ALL=C grep -c 62.220.127.235   # expect 1
unzip -p "$APK" lib/arm64-v8a/libgojni.so | LC_ALL=C grep -c 5.56.132.253    # expect 1
```

`lib/armeabi-v7a/libgojni.so` must show the same two hits. If it does not, the
build picked up a stale AAR.

### Device check

```bash
adb logcat -s CatNetResolver TheCatServers
```

Expected within ~2 s of a cold start, on **mobile data, no VPN**:

```
CatNetResolver: endpoint -> auto (...) host=<ip> port=<port>
```

Failure signatures to look for instead:

- `CatNetResolver: resolve failed, keeping seed` — no source answered; check
  first that the phone can open `http://62.220.127.235:30055/servers-v5.json`
  in a browser.
- No `CatNetResolver` line at all — the startup guard swallowed an exception;
  the `TheCatServers: catnet start skipped:` line carries the reason.

### Acceptance

1. Cold start on Iranian mobile data reaches the login/chat list.
2. One `endpoint ->` line, no `resolve failed`, within 2 s.
3. canalyze `GET /v1/stats/diagnostics?app=thecat&kind=network&days=1` — the
   `catnet_resolve_failed` count stops climbing; `slow` follows within a day.

### Rollback

```bash
git checkout -- TMessagesProj/libs/catnet.aar \
                TMessagesProj/src/main/java/org/telegram/thecat/TheCatServers.java
```

and rebuild. The mirrors keep serving the older documents (`servers.json`,
`servers-v3.json`) for clients that are still installed, so rolling the client
back does not require touching the servers.

### Repository hygiene

The working tree already carried unrelated modifications before this change.
Do not `git add -A`; stage by path. In `network-base`, the new files are
`lib/manager.go`, `lib/manager_test.go` and `scripts/`; `lib/endpoint_test.go`,
`lib/transport_learn*.go` and `lib/upgrade_test.go` were untracked before this
work and belong to the earlier transport-learning change.
