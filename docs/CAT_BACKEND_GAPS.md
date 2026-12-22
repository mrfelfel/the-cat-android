# موارد ناقص/باگ سمت سرور کت — گزارش تست کلاینت محلی

تاریخ تست: ۲۰۲۶-۱۲-۰۲
سرور: `62.220.127.238:30001` (DC 2، لایه TL ۲۲۹)
کلاینت تست: `cat-web/` (Teleproto + TL سفارشی `TL_cat`)

برای بازتولید:

```bash
cd cat-web
node serve.cjs          # سپس در مرورگر http://localhost:5174 لاگین کن
node tp-features-probe.cjs
```

## ۱. `cat.getAds` — خطای داخلی سرور

- سازنده: `0xCB010056`، پاسخ مورد انتظار: `cat.ads` (`0xCB010048`)
- ورودی آزمایش‌شده: `slot = "home_ads"`, `offset = 0`, `limit = 5`
- نتیجه: `INTERNAL_SERVER_ERROR`
- با `slot = "market"` و `"profile"`: `INPUT_REQUEST_INVALID` (یعنی این دو نام معتبرند)
- با `"home"`, `"discover"`, `""`: دوباره `INTERNAL_SERVER_ERROR`

**انتظار:** برای slot معتبر (`home_ads`) پاسخ `cat.ads` با `slot`, `items`, `total` (حتی لیست خالی) برگردد، نه ۵۰۰.
**حدس:** هندلر تبلیغات روی slot پیش‌فرض/خالی به داده‌ای nil دست می‌زند.

## ۲. `wallet.getTransactions` — پیاده‌نشده

- سازنده: `0xA8830A83`، پاسخ مورد انتظار: `wallet.transactions` (`0x4322D5A5`)
- ورودی: `inbound=true/false`, `outbound=true/false`, `offset=""`, `limit=5`
- نتیجه: `NOT_IMPLEMENTED` برای هر دو حالت inbound/outbound.

**انتظار:** پاسخ با `flags`, `balance`, `transactions`, `next_offset` (اختیاری), `chats`, `users`.
اسکیمای تراکنش در `TL_wallet.java` (`walletTransaction#952DC143`) و peerها (`0xD4EA706D`, `0x062CC1BC`, `0xE595186E`, `0x728BED5A`, `0x54E70C31`, `0xF4729499`) موجود است.

## ۳. آپدیت‌ها / push بازار

- سرور در پاسخ `updates.getDifference` آبجکت `updates.difference#00F49CA0` می‌فرستد.
- کلاینت لایه ۲۲۹ آن را می‌شناسد؛ کتابخانهٔ تست (Teleproto 1.234) این سازنده را در رجیستری ندارد و parse می‌شکند.
- همچنین `cat.marketUpdate#CB010049` باید داخل `updates` بیاید تا صفحهٔ بازار لحظه‌ای تازه شود.

**درخواست:** تأیید کنید پاسخ `getDifference` با لایه ۲۲۹ دقیقاً چه سازنده‌ای دارد و `marketUpdate` در کدام کانتینر (updates/updatesCombined/difference) فرستاده می‌شود. اگر `difference#f49ca0` استفاده می‌شود، اسکیمای دقیق `new_messages`/`other_updates` را بفرستید تا پارسر کلاینت محلی کامل شود.

## ۴. `cat.getMarketList` خالی، ولی `cat.getMyMarketItems` پر است

- `getMarketList` → `{"items":[],"total":0}`
- `getMyMarketItems` → ۴ آیتم با `state=4` (owned/not listed)

اگر فروش فعالی وجود ندارد این طبیعی است؛ فقط تأیید کنید که برای تست UI، چند listing با `state=0` (active) در سرور seed شود.

## ۵. `cat.getServicesCatalog` خالی

- پاسخ `cat.servicesCatalog` با vector خالی.
اگر عمدی است مشکلی نیست؛ برای تست تب «خدمات» حداقل یک `serviceItem` با `on=true` لازم است.

## ۶. `cat.getHomeConfig` مینیمال

پاسخ فعلی: `{"locks":{"premium":true,"stars":true},"v":1}`

کلیدهای `sections`, `games`, `charge`, `prices`, `features` نیامده‌اند؛ صفحه به دیفالت باندل‌شده fallback می‌کند. اگر سرور باید صفحهٔ اول را کنترل کند، این کلیدها هم لازم است (قرارداد در `docs/CAT_SERVER_CONTRACT.md`).

## ۷. مواردی که درست کار کردند (برای مرجع)

| متد | نتیجه |
|---|---|
| `cat.getHomeConfig` | OK |
| `cat.getWallet` | OK: address, balance=0, held=0 |
| `cat.getAppProfile` | OK: stars=758, score=12569 |
| `cat.getLeaderboard` | OK: ۵ رکورد |
| `cat.getMyMarketItems` | OK: ۴ آیتم |
| `users.getUsers` | OK |
| `contacts.resolveUsername` | OK |
| `cat.getMyAds` | OK: خالی |
| `cat.getServicesCatalog` | OK: خالی |

## ۸. نکتهٔ کلاینت

کلاینت محلی هنوز `transfer` را فقط با `access_hash` می‌فرستد؛ برای انتقال واقعی باید سرور `access_hash` کاربر را در `users.getUsers` برگرداند (که الان می‌دهد) و مبلغ/کامنت داخل `cat.tomoTransferPayload#CB010041` باشد.

## ۹. تاریخچهٔ قیمت و دادهٔ تست بازار

- `marketListing.history` برای همهٔ دارایی‌ها خالی برمی‌گردد. نمودار «تغییرات قیمت» در کلاینت React از همین آرایه ساخته می‌شود: آرایه‌ای از قیمت‌ها به نانو‌تون، از قدیمی به جدید.
- انتظار: با هر معامله/پیشنهاد پذیرفته‌شده یک نقطه به history اضافه شود و برای دارایی‌های فعال حداقل ۱۴ نقطه وجود داشته باشد تا نمودار معنی‌دار شود.
- برای تست UI حداقل ۲–۳ listing با `state=0` و `history` غیرخالی seed شود.

## ۱۰. آواتار کاربران

- کلاینت محلی عکس پروفایل را با `downloadProfilePhoto` از MTProto می‌گیرد و به‌صورت data URL به صفحه می‌دهد؛ برای کاربر فعلی و سایر کاربران کار می‌کند.
- در اپ اندروید فعلاً فقط عکس خود کاربر (`state.photo`) به صفحه پاس می‌شود. اگر عکس سایر کاربران (مالک آگهی/لیدربورد) لازم است، یک متد پل مثل `CatNative.avatar(userId)` یا افزودن فیلد photo به `userJson` در `CatApi.getUsers` لازم است. این کار بعد از پورت به اندروید انجام می‌شود.

## ۱۱. دور محصولی ۲۰۲۶-۱۲-۰۵ — قراردادهای لازم از سمت سرور

کلاینت این دور را پیاده کرد؛ این‌ها چیزهایی است که بک‌اند باید تأمین کند.

### ۱۱.۱ انتقال به کاربر بدون کیف پول
سؤال محصول: اگر گیرنده کیف پول ندارد، سرور چه می‌کند؟ پیشنهاد قطعی کلاینت:

- **رفتار مطلوب:** کیف پول گیرنده در اولین دریافت به‌صورت تنبل ساخته شود و انتقال موفق باشد.
- اگر این را نمی‌خواهید، سرور باید **خطای مشخص** برگرداند: `PEER_WALLET_UNAVAILABLE` (یا `WALLET_NOT_CREATED`). کلاینت این خطا را جدا نشان می‌دهد («کیف پول گیرنده هنوز ساخته نشده؛ مبلغی کسر نشد») و تراکنش ناموفق ثبت نمی‌کند.
- در هیچ حالتی نباید انتقال «موفق» برگردد ولی پول در آدرس بی‌صاحب بنشیند.

### ۱۱.۲ یکپارچگی TON داخلی و تومو
- دارایی TON داخلی و تومو باید یک موجودی واحد باشند؛ کلاینت فقط یک عدد نشان می‌دهد (`wallet.balance`).
- هیچ فیلد جداگانهٔ TON در پاسخ‌ها لازم نیست؛ اگر هست، کلاینت آن را نمایش نمی‌دهد.

### ۱۱.۳ نام‌گذاری
- سکه: **تومو**. زنجیره: **وایب چین**. دیگر «TON»، «کت کوین» یا «بلاکچین کت» در UI نیست.
- نام‌های داخلی TL تغییر نمی‌کنند.

### ۱۱.۴ کارمزد
- `wallet.getTransactions`: `fee` همان کارمزد شبکه است؛ کلاینت آن را به‌صورت «کارمزد شبکه» و «مجموع کسر شده» نشان می‌دهد.
- برای انتقال، اگر سرور بتواند کارمزد را قبل از امضا تخمین بزند، یک متد `cat.getTransferQuote` (مبلغ → `fee`) یا فیلد `fee` در پاسخ `sendTransfer` لازم است. الان کلاینت «طبق شبکه، پس از امضا» نشان می‌دهد و اگر پاسخ `sendTransfer` فیلد `fee` داشته باشد آن را در توست نشان می‌دهد.
- کارمزد تسلیم/انتقال به زنجیره هم باید در پاسخ `surrenderUsername` یا یک quote برگردد تا در صفحهٔ تأیید دیده شود.

### ۱۱.۵ انتقال به زنجیره به‌جای «تسلیم برای فروش»
- کلاینت دکمه را به «انتقال به بلاکچین» تغییر داد و `cat.surrenderUsername` را با `price = 0` صدا می‌زند؛ فقط کارمزد شبکه تأیید می‌شود.
- سرور باید `price = 0` را بپذیرد و نام را به‌صورت دارایی در کیف پول بنشاند (بدون آگهی). فروش بعداً با `sellMarketItem` از «دارایی‌های من» انجام می‌شود.
- اگر سرور فعلاً `price > 0` می‌خواهد، این مسیر `INPUT_REQUEST_INVALID` می‌دهد و باید هم‌زمان با این نسخه به‌روز شود.

### ۱۱.۶ نام کاربری در تراکنش‌ها
- `wallet.getTransactions` بهتر است کنار `users` فیلد `peer_username` (یا نگاشت user_id → username) بدهد؛ کلاینت اگر `peerUsername` بیاید آن را جای آدرس طولانی نشان می‌دهد.

### ۱۱.۷ تأیید و امضا
- همهٔ عملیات زنجیره‌ای (انتقال، انتقال به زنجیره، خرید، پیشنهاد، برداشت بازگشتی) در کلاینت صفحهٔ تأیید مشترک دارند و بدون تأیید صریح ارسال نمی‌شوند.

## ۱۲. پروب واقعی ۲۰۲۶-۱۲-۰۵ (سرور ۳۰۰۰۱)

نتیجهٔ اجرای `cat-web/tp-contract-probe.cjs` با نشست فعلی. این‌ها اندازه‌گیری‌اند، نه حدس:

| متد | نتیجه | جزئیات |
|---|---|---|
| `cat.getHomeConfig` | OK ولی ناقص | فقط `{locks, v}` — بدون `sections/games/charge/invite/premium/stars` |
| `cat.getWallet` | OK | address + balance=0, held=0 |
| `cat.getMyUsernames` | **NOT_IMPLEMENTED** | همان خطای قبلی |
| `cat.getAttachTargets` | **NOT_IMPLEMENTED** | |
| `cat.getTakebackQuote` | **NOT_IMPLEMENTED** | |
| `cat.getMarketList` | OK (خالی) | `items: []`, total 0 |
| `cat.getMyMarketItems` | OK | ۵ آیتم state=4؛ `feePercent=0`, `source=""`, `history=[]`, `netAmount=0` |
| `wallet.getTransactions` | **NOT_IMPLEMENTED** | روی ۳۰۰۰۱ پیاده نشده |
| `cat.getAds` | **INTERNAL_SERVER_ERROR** | سه بار تلاش، هر سه ۵۰۰ |
| `cat.getMyAds` | OK (خالی) | |
| `cat.getServicesCatalog` | OK (خالی) | |
| `cat.getLeaderboard` | OK | ۳ رکورد |
| `cat.getAppProfile` | OK | stars=580, score=12613 |

نکتهٔ جانبی: در `updates.getChannelDifference` سرور سازندهٔ `0xA4BCC6FE` (channelDifferenceTooLong) را با ساختاری می‌فرستد که رجیستری لایهٔ ۲۲۹ نمی‌خواند و کلاینت هارنس خطای parse می‌دهد؛ در اپ اندروید باید جدا بررسی شود.

این جدول فقط برای ۳۰۰۰۱ است. سرور dev (۳۰۰۹۸) با نشست فعلی قابل پروب نیست (`AUTH_KEY_UNREGISTERED`)؛ برای گزارش کامل باید از داخل اپ dev یا با یک نشست معتبر همان سرور پروب شود.

## ۱۳. پروب ۲۰۲۶-۱۲-۰۵ روی سرور dev (۳۰۰۹۸)

نشست dev جدا در `cat-web/session-dev.txt` ذخیره شد و همان `tp-contract-probe.cjs` روی ۳۰۰۹۸ اجرا شد. برخلاف ۳۰۰۰۱، این‌ها پیاده شده‌اند:

| متد | نتیجه روی ۳۰۰۹۸ |
|---|---|
| `cat.getMyUsernames` | **OK** — ۱۵ نام، entries با `collectible` (مثلاً `admin` وصل‌شده) |
| `cat.getAttachTargets` | **OK** — حساب + کانال‌های عمومی (اموجی‌ها، هاگوارتز، tos، privacy، CatThemes و…) |
| `cat.getTakebackQuote` | **OK** — `purchasePrice=10,000`, `gasFee=5,000` تومو |
| `wallet.getTransactions` | **OK** — `peerUsername` هم می‌آید، `nextOffset=250:0`، `fee` صفر، `txHash` پر |
| `cat.getMarketList` | OK، خالی (آگهی فعالی نیست) |
| `cat.getMyMarketItems` | OK — `state=4` برای دارایی‌های کیف پول |
| `cat.getAds` | **INPUT_REQUEST_INVALID** برای هر slot امتحان‌شده (`home_ads`, `home`, `''`, `ads`, `homeAds`) — یا قرارداد درخواست فرق دارد یا پردازش اسلات |
| `cat.getHomeConfig` | OK ولی فقط `{locks, v}` (سند خانه هنوز نمی‌آید) |
| `getLeaderboard` / `getAppProfile` / `getMyAds` / `getServicesCatalog` | OK |

نکتهٔ داده: مبلغ تراکنش خروجی روی dev **منفی** می‌آید (`amount=-100000000000000`)؛ کلاینت اصلاح شد که `abs` بگیرد و دوباره منفی نشان ندهد.

آزمایش واقعی UI روی dev (هارنس روی ۳۰۰۹۸):
- کیف پول: `@admin · وایب چین` به‌جای آدرس، موجودی واقعی.
- تراکنش‌ها: `@mirza` از `peerUsername`، مبلغ درست.
- «دارایی‌های من»: کارت‌ها با وضعیت «وصل به کانال/حساب» و «در کیف پول».
- شیت «وصل کردن»: حساب + همهٔ کانال‌ها از `getAttachTargets` می‌آید.

## ۱۴. قراردادهای تازهٔ کلاینت (۲۰۲۶-۱۲-۰۶)

### ۱۴.۱ تصاویر بنر و کارت‌ها
- `sections[].t === 'banner'` → `items[].image` و `sections[].t === 'featured'|'car'` → `items[].image`.
- مقدار `image` یکی از این دو است:
  - URL مطلق `https://…` (توصیه‌شده)، یا
  - مسیر نسبی؛ کلاینت آن را با `config.assetsBase` (کلید اختیاری سند خانه) ترکیب می‌کند. بدون `assetsBase`، مسیر نسبی نادیده گرفته می‌شود (چون صفحه از `file://` اجرا می‌شود).
- سایز پیشنهادی: بنر ۱۶:۷ (مثلاً ۱۰۸۰×۴۷۲)، تصویر کارت ۱۶:۹ (حدود ۶۴۰×۳۶۰)، فرمت WebP/JPEG، حداکثر ~۳۰۰KB.
- کلاینت با `loading="lazy"` و `decoding="async"` لود می‌کند؛ اگر تصویر خطا بدهد، مخفی می‌شود و متن/بج روی کارت می‌ماند. برای به‌روزرسانی، نام فایل را نسخه‌دار کنید (`banner-2026-12.webp`) تا کش WebView خودش تازه شود.

### ۱۴.۲ ساختار `config.invite`
```json
{
  "code": "CAT7K2M9",
  "link": "https://cr0.ir/?start=CAT7K2M9",
  "shareText": "متن اختیاری برای اشتراک‌گذاری",
  "milestones": [[1, 300], [3, 800], [5, 1500], [10, 5000]],
  "friends": [["@mina", true, 500], ["@nia", false, 0]],
  "active": 3,
  "total": 4
}
```
- `active` = تعداد دعوت‌هایی که دوست با لینک وارد شده **و اولین فعالیتش ثبت شده**؛ بقیه «در انتظار» می‌شوند.
- **انتساب با کد است، نه لینک:** لینک فقط برای اشتراک/معرفی است و کلاینت `?start=` را
  نمی‌خواند. دوست، کد را داخل اپ وارد می‌کند (`cat.applyInviteCode`)؛ جزئیات در
  `CAT_WEB_SERVER_REQUIREMENTS.md` بخش ۱۰.۱.
- `milestones` جفت `[تعداد دعوت فعال, امتیاز]` است؛ UI اولین پلهٔ نرسیده را به‌عنوان «X نفر مانده» نشان می‌دهد.
- `total` اختیاری است؛ نبودش از طول `friends` حساب می‌شود.

### ۱۴.۳ متدهای جدید پل
- `CatNative.openProfile(userId)` → پروفایل خود اپ (ProfileActivity).
- `CatNative.openMiniApp(bot, startParam)` → شیت وب‌ویو بات.
- `CatNative.openBot(username)` → چت بات.

### ۱۴.۴ تومو و تومان
- نمایش اصلی همیشه «تومو» است و معادل تومانی زیر آن (`≈ X تومان`) با نرخ `TOMAN_PER_TOMO` در `cat-web/src/data.ts`. نرخ فعلاً ۱:۱ است؛ با تغییر نرخ فقط همان ثابت عوض می‌شود.
