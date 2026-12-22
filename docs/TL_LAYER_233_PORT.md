# پورت کلاینت به لایه‌ی TL ۲۳۳ — سنجش دامنه

گزارش فنی، ۲۰۲۶-۱۲-۲۲. منبع: `github.com/DrKLO/Telegram` (public)، تگ
`13.2.0` (`55356b2a7b7e6d3d5ec188b54f0ce3e05c5e9601`).

---

## ۱. چرا

سرور برای profileهای ۲۲۵ تا ۲۳۲ پاسخ `updates.getDifference` را **rewrite**
می‌کند و فقط برای `Profile233` مستقیم می‌فرستد
([`tl_profile_route_gen.go:8657`](../../cat-server/td/tlprofile/tl_profile_route_gen.go)).
کلاینت `LAYER = 229` است، پس بسته‌ی بازنویسی‌شده را parse نمی‌کند و در لاگ
دستگاه:

```
tgnet: not found request to parse constructor 0x74ae4240   × 526
tgnet: connection received unparsed packet                 × 526
```

این حلقه، CPU بیکارِ ~۱۰۰٪ یک هسته و رشد ترد را می‌سازد.

## ۲. نسخه‌ی درست

| تگ upstream | LAYER |
|---|---|
| 13.1.0 / 13.1.1 | 232 |
| **13.2.0** | **233** |
| 13.2.1 / 13.2.2 / master (13.4.6) | 233 / 237 |

پس **`13.2.0` دقیقاً لایه‌ی ۲۳۳ است** و مرجع درست همین است.

## ۳. دامنه‌ی واقعی

| فایل | خطوط تغییر نسبت به upstream 13.2.0 |
|---|---|
| `tgnet/TLRPC.java` | **۲۵۳۹** |
| `jni/tgnet/ConnectionSocket.cpp` | ۵۴۷ |
| `jni/tgnet/ConnectionsManager.cpp` | ۴۱۳ |
| `tgnet/ConnectionsManager.java` | ۴۸۲ |
| `jni/tgnet/Connection.cpp` | ۷۱ |
| `jni/tgnet/Handshake.cpp` | ۶۹ |
| `jni/tgnet/ConnectionsManager.h` | ۴۴ |
| `tgnet/Vector.java` / `TLClassStore.java` / `SerializedData.java` | ۴۱ / ۵۲ / ۱۱ |
| `jni/tgnet/TLSHello.{h,cpp}` | **در فورک وجود ندارد** |

یادآوری: این «diff» نه فقط لایه است، بلکه همه‌ی کار خودِ فورک (مسیر CatNet،
WebSocket، long-poll، حذف fake-TLS) را هم شامل می‌شود. جایگزینی ساده فایل،
همه‌ی آن را پاک می‌کند.

## ۴. آنچه ۲۳۳ اضافه می‌کند (فقط TLRPC)

۴۵ کلاس تازه در upstream هست که فورک ندارد:

```
TL_botInlineMessageWidget   TL_inputMediaWidget          TL_messageMediaWidget*
TL_channelFull_layer231     TL_channel_layer232          TL_inputReplyToMessage_layer231
TL_contacts_exportNoPaidMessagesToken   TL_contacts_importNoPaidMessagesToken
TL_exportedNoPaidMessagesToken*         TL_messageActionNoPaidMessagesTokenUsed
TL_inputShareThemeGift      TL_messages_getShareTheme   TL_messages_getShareThemeBackdrops
TL_messages_*WidgetData*    TL_messages_botWidgetQueryAnswer*
TL_messageActionGramTransfer   TL_messageActionWalletTonConnectRequest
TL_messageEntityTonAddress
```

این‌ها **کلاس‌های جدید** (فیلدها/سازنده‌های تازه در آبجکت‌های موجود) هستند،
نه تغییر در قالب `updates`.

## ۵. کاری که واقعاً باید بشود

- **`updates` خودش تغییر نکرده:** فیلدهای `TL_updates` در fork و upstream 13.2.0
  **یکسان** است (`updates, users, chats, date, seq`). یعنی آنچه ۵۲۶ بار رد
  می‌شود، نه از قالب `updates` است بلکه از حضور آبجکت‌های تازه‌ی ۲۳۳ داخل
  بردار `updates`.
- پس مسیر درست **بالا بردن TLRPC به 13.2.0 است**، و adapterهای فورک
  (`Vector.deserializeTolerant`، `TL_cat`، `CatApi`) باید همچنان روی همان
  `TLdeserialize` عمومی کار کنند.
- **دو جای دیگر** باید هم‌زمان بررسی شوند:
  - `jni/tgnet/ApiScheme.{h,cpp}` — بدون آن، هیچ متد ۲۳۳ روی شبکه پذیرفته
    نمی‌شود.
  - `jni/tgnet/ConnectionsManager.cpp` — تعداد متدهای ثبت‌شده‌ی JNI و ثابت‌های
    لایه (`LAYER`) باید ۲۳۳ شود.

## ۶. پیشنهاد مسیر

1. یک branch جدا (`tl/233`).
2. `TLRPC.java` و `ApiScheme.{h,cpp}` را از upstream `13.2.0` بردار.
3. `ConnectionsManager.cpp` و `.h` را **دستی merge** کن (نه جایگزینی): CatNet و
   WebSocket باید بمانند.
4. `LAYER = 233`.
5. بیلد + نصب + چک اینکه `not found request to parse constructor` صفر شد.

## ۷. ریسک

- `TLRPC.java` ۲۵۳۹ خط اختلاف دارد؛ از دست رفتن `TL_cat`/`TL_wallet` یا
  `Vector.deserializeTolerant` صفحه‌ی کت و بازار را می‌شکند. جایگزینی کامل
  فایل **امن نیست** — باید merge شود.
- `Vector.deserializeTolerant` **فقط در فورک هست** و upstream 13.2.0 ندارد
  (تأیید شد). همین برای `TL_cat`/`TL_wallet` هم صادق است؛ هر merge باید
  آن‌ها را نگه دارد.
- `TLSHello.{h,cpp}` در فورک حذف شده؛ هر merge خودکار می‌تواند آن را برگرداند.

---

## ۸. نتیجه‌ی پورت (انجام شد)

روش: تزریق بلوک‌کلاس، نه merge. هر کلاس upstream که فورک نداشت اضافه شد،
کلاس‌های فقط-فورک دست‌نخورده ماندند. سنجش نهایی روی `TLRPC.java`:

```
کلاس‌های قبل: ۲۲۴۲   بعد: ۲۲۹۱
از دست رفته: ۰        اضافه‌شده: ۴۹
```

فایل‌های تغییریافته:

| فایل | خطوط | ماهیت |
|---|---|---|
| `TLRPC.java` | +۳۱۱۵ | ۴۹ کلاس تازه + بازسازی موارد تغییریافته |
| `TL_wallet.java` | +۵۴۶ | `card`, `cardSticker`, `inputTonConnectOauthSession`, `nftAttribute`, `nftItem`, `walletOwnershipProof`, `tonConnectManifest`, `tonConnectSession`, `walletTransaction` |
| `TL_update.java` | +۴۴۵ | ۱۰ آپدیت تازه (widget، wallet، forum topic) |
| `TL_cat.java` | +۸۵ | فقط افزودنی: `TL_tomoFeeQuote` / `TL_getTomoFeeQuote` |
| `Vector.java` | +۴۱ | `deserializeTolerant` (فقط-فورک) حفظ شد |
| `RichMessageLayout.java` | +۹ | فقط `QuoteRootSpan`؛ جایگزینی upstream انجام نشد |
| `RichQuote.java` | فایل تازه | زیرمجموعه‌ی لازم: `fillFlat` / `flatText` / `appendFlat` |
| `TlUtils.java` | +۲۰ | `validateEntities` |
| `TL_bots.java` | ۱۳ | `botVerification` → `BotVerification` (۴ مصرف‌کننده به‌روز شد) |

`ApiScheme.{h,cpp}` از قبل با ۱۳.۲.۰ یکسان بود — تغییری لازم نشد.
`LAYER = 233` و از `ConnectionsManager.java` به `native_init` می‌رود، پس سمت
C++ ثابتی برای تغییر نداشت.

### نکته‌ی باز (باید بعداً حل شود)

`TL_wallet` حالا **دو کلاس** با یک سازنده‌ی سیم دارد:

- `TL_wallet.WalletTransaction` (فورک) — `0x952dc143`
- `TL_wallet.walletTransaction` (upstream) — `0x952dc143`

هر دو بایت‌به‌بایت یکسان parse می‌کنند و `CatApi` فقط از نسخه‌ی فورک
استفاده می‌کند، پس امروز بی‌ضرر است. اما اگر روزی
`TL_updateSentWalletTransaction.transaction` مصرف شود، آبجکتِ upstream
فیلدهای فقط-فورک (`pending`, `preview`, `validUntil`, `traceSucceeded`,
`operationId`, `messageHash`, …) را ندارد. راه‌حل درست: `TL_update.java`
را به `WalletTransaction` فورک وصل کن و کلاس upstream را حذف کن.
