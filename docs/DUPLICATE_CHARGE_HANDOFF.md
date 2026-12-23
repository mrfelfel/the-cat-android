# Android handoff — the duplicate-charge incident and what the client must do

Written 2026-12-23 for the Android team. Server work is already deployed to
production; this is what the client side needs to change, and the traps to avoid
while doing it.

---

## 1. What happened (the short version)

A user was charged several times for one action. The evidence is on chain, both
against the same wallet `EQD9vikQ2jmQ_j-qG6fV3Ry-x-PgByab7uPg-WC9E4YUH8FW`:

| action (RPC) | times charged | each | wasted |
| --- | --- | --- | --- |
| `cat.surrenderUsername` | 8 in 65 seconds | 30,000 Tomo | 210,000 |
| `cat.takebackUsername` | 187 in 75 minutes | 15,000 Tomo | 2,790,000 |

The interval between charges was 8 seconds and 24 seconds respectively — a
human hammering a button, or an automatic retry. **Every one of those calls took
money.** The user has been refunded 3,000,000 Tomo (tx `1a2aa2af…`, block 23214).

## 2. Why it could happen

Three things had to line up, and only the first is a server bug:

1. **The server answered a 500 for an operation that had already taken money.**
   A step after the fee failed (a DB hiccup, a lock timeout, the pod restarting),
   so the RPC returned `500 INTERNAL_SERVER_ERROR` even though the wallet had
   been debited.
2. **The ledger had no way to recognise the retry.** It deduplicated on
   `(from, seqno)`, and the seqno had already advanced when the first attempt
   committed. So a retry was, to the ledger, a brand-new transfer.
3. **The UI told the user to do exactly the wrong thing.**
   The bundled page maps `INTERNAL_SERVER_ERROR` to:

   > «سرور دچار خطای داخلی شد؛ کمی بعد دوباره تلاش کن»

   "the server had an internal error, try again in a moment." Following that
   advice charged them again.

Point 1 and 2 are fixed and deployed. Point 3 is still in the app and the web
bundle, and it is the part this document is about.

## 3. What the server now guarantees

Server-side, `cat.surrenderUsername` and `cat.takebackUsername` are safe to
retry. A repeated call with the same user, handle and asset cycle returns the
**same result** and **moves no money**. This is enforced in the ledger itself,
not in the app, so it holds even across a pod restart, a database failover, or a
timeout whose answer was lost.

Verified on production by sending the same refund request twice:

```
1st: {"tx_id":"1a2aa2af…","block":23214,"finalized":true}
2nd: {"tx_id":"1a2aa2af…","block":23214,"finalized":true}   ← same id, balance unchanged
```

**This does not mean every RPC is retry-safe.** See §5.

## 4. What the client must change

### 4.1 Do not auto-retry a 500 on a money RPC

This is the single change that matters most. A retry is only safe when the server
made it safe, and today that is a short list. Treat a 5xx on any of these as
**"unknown outcome"**, not as "try again":

- `cat.surrenderUsername`
- `cat.takebackUsername`
- `cat.buyMarketItem`
- `cat.sellMarketItem`
- `cat.attachUsername`
- `cat.bidMarketItem`
- `cat.withdrawBid` / `cat.acceptBid` / `cat.cancelMarketItem`
- `wallet.sendTransfer` and anything under `wallet.*`

For these, the correct behaviour on a 500 or a timeout is:

1. Keep the button disabled (see 4.2).
2. Re-read state from the server: `cat.getWallet`, `cat.myUsernames`,
   `cat.marketListings` / `cat.getMarketListing`, `cat.getWalletTransactions`.
3. Decide from the **read**, not from the failed call: if the name is already
   surrendered / the listing already exists / the balance already moved, the
   action succeeded — show success. If not, only then offer the user a retry,
   as an explicit tap, never automatically.

### 4.2 Disable the button for the duration of the call

The 187-vs-8 difference is button spam versus something automatic. Whatever the
cause, the guard is the same: a money button must be disabled from the moment it
is tapped until the server answers. The React bundle already does this — it has a
`finally` that re-enables. Check every screen, including the gift and wallet
flows, and check the case where the answer never comes (timeout): re-enable only
after the read in 4.1, not on a timer.

### 4.3 Never phrase a 500 as "try again"

Change the string. For a money action, `INTERNAL_SERVER_ERROR` must read as
"we could not confirm whether this went through — checking your balance" and the
app must then do the read in 4.1. A generic "try again" on a payment path is how
this incident turned into 187 charges.

The current bundle has this one line to change:

```
INTERNAL_SERVER_ERROR: `سرور دچار خطای داخلی شد؛ کمی بعد دوباره تلاش کن`
```

### 4.4 Show the amount before charging

`cat.surrenderUsername` and `cat.takebackUsername` cost real Tomo — 30,000 each
at the production setting (`defaultCatChainTransferNano`, no env override is set
on prod). The surrender screen must state the fee before the confirm tap. The
user should never learn the price from their balance dropping.

## 5. What is still NOT retry-safe (server side, read this before "just retry")

These paths reach the ledger through `wallet/submit`, which does **not** yet
carry an idempotency key. A retry after an unknown outcome can double-apply them:

- `cat.buyMarketItem` — a second buy on a sold listing is refused by the ledger,
  so this one is *probably* safe, but it has not been proven for the self-buyback
  case. Treat as unknown.
- `cat.sellMarketItem` — goes through the market-intent worker, which has its own
  timeout reconciliation. Safe in the worker path; the synchronous call is not.
- `cat.attachUsername` — attaching is free and idempotent in effect, but the
  fee path inside it is not proven.
- Everything the market-intent worker submits (`sell`, `bid`, `withdraw_bid`,
  `cancel`): the worker reconciles a timed-out row by reading the ledger, which
  is correct, but the *client* retrying the RPC is not covered by that.

**The plan is to give `wallet/submit` the same `IdemKey` the transfer path now
has.** Until that ships, §4.1 applies to all of the above. Do not assume
idempotency you have not been told about.

## 6. The `surrender` price trap (two clients disagree)

The server **refuses any non-zero price** on `cat.surrenderUsername`:

```
if req.Price != 0 { return nil, inputRequestInvalidErr() }
```

Surrender releases the name into the wallet; selling is a separate auction via
`cat.sellMarketItem`. There are two web UIs in the app assets and they disagree:

| asset | what it sends | correct? |
| --- | --- | --- |
| `assets/cat-react/` (loaded by `CatWebFragment`) | `price:0` | yes |
| `assets/cat/panel.js` (old, not loaded) | `price:<user input>` | **no — always fails** |

The bundle published to production (`/catpage/bundle.zip`, digest `53d8227f…`)
sends `price:0`, so users are fine today. But:

- **Delete `assets/cat/panel.js`** so it cannot be resurrected by a stale APK or
  a misrouted bundle.
- If you add a surrender screen, **always send `price = 0`**. Any other value is
  `400 INPUT_REQUEST_INVALID` and will read to the user as "invalid request" for
  a screen that looked fine.

## 7. Error codes the client should map explicitly

These are the ones the money flows return. Handle each; do not fall through to a
generic message.

| code | meaning | what to show / do |
| --- | --- | --- |
| `INPUT_REQUEST_INVALID` | malformed, **or** a non-zero surrender price | check the payload; for surrender force price 0 |
| `CAT_USERNAME_NOT_OWNED` | the name is not this wallet's | re-read ownership; do not retry |
| `CAT_USERNAME_COLLECTIBLE` | already a collectible; detach instead of surrender | route to detach |
| `CAT_USERNAME_ATTACHED` | bound to a profile/channel; detach first | route to detach |
| `CAT_USERNAME_TAKEBACK_REQUIRED` | a purchase record is needed before attach | route to takeback |
| `CAT_MARKET_PRICE_BELOW_FLOOR` | below the auction floor | show the floor |
| `CAT_MARKET_AUCTION_WINDOW_INVALID` | window outside 3h–30d | show the allowed window |
| `CAT_MARKET_SALE_MODE_INVALID` | fixed-price asks are retired | force auction |
| `CAT_MARKET_TIMEOUT` | the worker could not settle in budget | read state, do not blind-retry |
| `MESSAGE_INVALID` | text the server cannot store (NUL byte / bad UTF-8) | strip the offending character, do not retry as-is |
| `FLOOD_WAIT_<n>` | rate limited | disable for n seconds |

## 8. How to verify on your side

1. On dev, surrender a test name with the network killed right after the tap.
   The dev server is `62.220.127.238`: MTProto on `2399`, the web surface on
   `2401` (node ports `30098` and `30097` for `telesrv-external`). Restore the
   network, open the screen again: the wallet balance must have moved **once**.
2. Same test with a 500 forced (point the app at a host that answers 500): after
   the read in §4.1 the screen must show the true state, not "failed".
3. Spam the confirm button as fast as you can for 10 seconds: exactly one charge.
4. Check the log for a repeated `cat.surrenderUsername` for the same handle from
   one user within a minute — there must be none.

## 9. Reference

- Decision chain and the ledger change: `docs/surrender-double-charge.md`
- Ledger body field: `wire.Body.IdemKey` (`internal/vibechain/wire/wire.go`)
- Surrender rules: `internal/rpc/cat_surrender.go` (the header comment)
- Web bundle loader: `org/telegram/ui/CatPageBundle.java`
- The RPC bridge the web UI uses: `org/telegram/thecat/CatApi.java`
  (`surrender`, `listingAction`, `invalidateAfterMutation`)
