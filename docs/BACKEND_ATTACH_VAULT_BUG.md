# باگ بک‌اند: وصل‌کردن نامِ در وضعیت vault همیشه `USERNAME_OCCUPIED` می‌دهد

گزارش برای تیم `cat-server`. تاریخ: ۲۰۲۶-۱۲-۲۲. سرور: `62.220.127.238:30001`.
کلاینت: `cat/rebrand` (اندروید) + `cat-web/` (پنل).

---

## ۱) خلاصه

یک نام کلکسیونی که با `cat.surrenderUsername` یا `take-back` به کیف پول برگشته
(وضعیت `vault`)، **هرگز دوباره قابل وصل‌کردن نیست**. `cat.attachUsername` همیشه
`USERNAME_OCCUPIED` می‌دهد و تنها راه رهایی، burn کردن دارایی است که از پنل
کاربر ممکن نیست. این یعنی نامی که کاربر برای تبدیلش ۱۵ استارز / ۱۵٬۰۰۰ تومو
پرداخت کرده، از نظر عملی گیر افتاده است.

## ۲) بازتولید (دقیق، روی سرور production)

```
cat.surrenderUsername {username:"felfel", price:0}   → ok  {state:4, owner:EQD9..., source:"user"}
cat.attachUsername    {username:"felfel", target:0}   → err USERNAME_OCCUPIED
cat.takeback          {username:"felfel"}            → ok  (۱۵٬۰۰۰ تومو کسر شد)
cat.attachUsername    {username:"felfel", target:0}   → err USERNAME_OCCUPIED  ← هنوز
```

هر سه مرحله از طریق پروب `cat-web/tp-*.cjs` (نه کلاینت موبایل) اجرا شد، پس
مستقل از کلاینت است. بعد از این توالی، `cat.getMyUsernames` دیگر `felfel` را
در فهرست ندارد و `cat.getMyMarketItems` هم آن را نشان نمی‌دهد — نام «گم» است.

## ۳) ریشه در کد

### ۳.۱ حلقهٔ `onCatAttachUsername`

`internal/rpc/cat_usernames.go`، تابع `onCatAttachUsername` (خط ۲۵۵). مسیر
تصمیم:

| خط | شرط | نتیجه |
|---|---|---|
| ۳۲۱ | `asset.Status == owned` | ✅ |
| ۳۴۲ | `burned` یا `amount <= 0` | `CAT_USERNAME_TAKEBACK_REQUIRED` |
| ۳۵۱ | `Reserved` | `usernameOccupiedErr()` (منطقی، درست) |
| ۳۵۶ | `!= Vault` | `internalErr()` |
| ۳۵۹ | `Vault` | `binder.Transfer(...)` ← **اینجا می‌شکند** |

### ۳.۲ `replacePeerUsernameTx` — دروازهٔ واقعی

`internal/store/postgres/peer_username.go:159`، خط **۱۷۳ تا ۱۸۵**:

```go
if !found {
    occupied, err := liveCollectibleAssetOccupies(ctx, tx, usernameLower)
    if occupied {
        return domain.ErrUsernameOccupied     // ← پیش‌شرطِ Insert در Transfer
    }
}
```

و `liveCollectibleAssetOccupies` (`peer_username.go:92`):

```sql
SELECT EXISTS (SELECT 1 FROM collectible_usernames
               WHERE username_lower = $1 AND status <> 'burned')
```

یعنی **هر ردیف غیر-burned** (شامل `vault`) نام را «مشغول» نگه می‌دارد.

### ۳.۳ تضاد مستقیم

- `TransferCollectibleUsername` (`collectible_username.go:299`) صریحاً می‌گوید
  فقط `Vault` یا `Owned` قابل جابه‌جایی است، و `Vault` را مجاز می‌داند
  (`Attachable()` خط ۱۴۲).
- مسیر `Transfer` **اول** `deleteCollectiblePeerUsernameTx` را صدا می‌زند
  (`collectible_username.go:338`)، که فقط ردیف‌هایی با `collectible_id` را پاک
  می‌کند. سپس `insertCollectiblePeerUsernameTx` (`peer_username.go:352`)
  درج می‌کند و اگر unique violation رخ دهد `ErrUsernameOccupied` می‌دهد —
  **اگر** یک ردیف editable با `collectible_id = NULL` روی همان
  `username_lower` مانده باشد، این درج می‌شکند. این ردیف editable از
  `ClearUsernameIfCurrent`/`surrender` باید حذف شده باشد؛ اگر باقی مانده،
  منبعش باید در DB دیده شود. **این گزارش بدون دسترسی به دیتابیس نمی‌تواند
  قطعی بگوید ردیف مانده است؛ SQLی که این را روشن می‌کند در §۶ است.**
- نکته‌ای که قطعاً در کد هست: کامنت `replacePeerUsernameTx` می‌گوید «only a
  burn releases the name» و `liveCollectibleAssetOccupies` وضعیت `vault` را
  هم اشغال‌شده گزارش می‌کند — این همان تناقض است که `Vault` را در
  `Attachable()` «مجاز» ولی در عمل همیشه `USERNAME_OCCUPIED` می‌سازد.

## ۴) پیشنهاد

دو رویکرد، اولی ساده‌تر و کم‌ریسک‌تر:

**A) `Transfer` روی `vault` مسیر جدا بگیرد.** برای `Vault`، `peer_usernames`
ردیف editable قدیمی را پاک کند (همان `deletePeerUsernameTx` که `Revoke` هم
صدا می‌زند) و فقط ردیف collectible درج کند. یعنی `liveCollectibleAssetOccupies`
برای «نامِ خودِ دارایی» مسدودکننده نباشد.

**B) پیش از `Transfer`، در صورت `Vault` و این که ردیف registry هنوز stale است،
اول `deletePeerUsernameTx` روی editable ردیف اجرا شود.**

در هر دو، **`replacePeerUsernameTx` باید مالکیت مالک/دارایی را از
همان تابعِ `liveCollectibleAssetOccupies` و با تفکیک «نامِ دارایی» از «نامِ
مشغول» بگیرد**، نه یک `EXISTS` ساده. یک تست هم لازم است:

```
mint → revoke (vault) → attach → باید ok باشد
```

## ۵) پیوند با بریف قبلی

این ریشه، خودِ مسیر «انتقال به بلاکچین» است که در صفحهٔ کت به `surrender` وصل
می‌شود. دکمه وقتی می‌شکند، نام در `vault` گیر می‌کند و attach آن ۴۰۳ می‌دهد —
پس **یک باگ بک‌اند، هم به دکمه و هم به مالکیت نام اثر می‌گذارد.**

## ۶) داده‌های فعلی (برای بازتولید)

- نام درگیر: `@felfel` (مالک: `1780243200`, آدرس
  `EQD9vikQ2jmQ_j-qG6fV3Ry-x-PgByab7uPg-WC9E4YUH8FW`)
- `takebackQuote` → `{purchasePrice:10000000000000, gasFee:5000000000000, total:15000000000000}`

### SQL تشخیص (برای pin-point دقیق)

```sql
-- ۱) ردیف دارایی: وضعیت، مالک، و آیا نامِ خرید ثبت شده
SELECT id, username, status, owner_peer_type, owner_peer_id, amount, purchase_date
FROM collectible_usernames
WHERE username_lower = 'felfel' AND status <> 'burned';

-- ۲) ردیف‌های registry: آیا یکی editable و بی‌collectible_id مانده؟
SELECT username_lower, peer_type, peer_id, editable, active, collectible_id
FROM peer_usernames
WHERE username_lower = 'felfel';
```

اگر (۲) یک ردیف `editable = true, collectible_id IS NULL` روی `peer_type='user',
peer_id=1780243200` برگرداند، ریشه دقیقاً همان ردیف است و `replacePeerUsernameTx`
نباید فقط با `deleteCollectiblePeerUsernameTx` (که با `collectible_id` فیلتر
می‌شود) پیش برود — باید `deletePeerUsernameTx(peerType, peerID)` هم صدا زده
شود. اگر (۲) خالی بود، ریشه در `liveCollectibleAssetOccupies` است که `vault`
را هم مسدود می‌کند و مسیر `Vault` در `onCatAttachUsername` باید پیش از
`Transfer` آن را آزاد کند.

## ۷) تست لازم

```
mint(felfel, vault) → revoke → (vault) → attachUsername → باید ok
mint(felfel, vault) → takeback → attachUsername      → باید ok
```

