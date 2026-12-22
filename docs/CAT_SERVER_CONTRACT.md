# قرارداد سرور — پنل کت (کپی بده به تیم بک‌اند)

این سند قراردادی است که کلاینت (اندروید + صفحه‌ی وب پنل) از سرور انتظار دارد.
**همه‌چیز تا رسیدن این متدها با فالبک محلی کار می‌کند** — یعنی صفحه خالی نمی‌ماند،
ولی داده‌ها هنوز واقعی نیستند. هر متد که بالا بیاید، فالبک آن بخش خودکار کنار می‌رود.

سمت کلاینت، مدل‌های TL در فایل زیر تعریف شده‌اند (همین ساختارها را سرور باید
پیاده‌سازی کند):

```
TMessagesProj/src/main/java/org/telegram/tgnet/tl/TL_cat.java
```

---

## ۱. قواعد کلی (کل سیستم)

- **هویت = هندل.** هیچ نام فارسی‌ای در سطوح هویتی (کاربر، مالک آگهی، پیشنهاددهنده،
  رتبه‌بندی) وجود ندارد. نام‌های فارسی فقط برای متن رابط کاربری (دکمه‌ها، عنوان
  بخش‌ها) هستند.
- **لینک‌ها فقط `cr0.ir` و `cat://`.** هرگز `t.me` یا مسیرهای تلگرام.
- **هیچ اتصالی به تلگرام** — حتی چک‌های `isTelegram`. کشف آدرس فقط از مسیر catnet.
- **پرداخت ایران:** Zibal/Shaparak با callback روی `catroom.ir`. نه Stripe، نه Play.
- **موجودی و امتیاز کاربر را سرور جعل نمی‌کند:** موجودی ستاره از `StarsController`
  و امتیاز/سطح از `Tl_starsRating` می‌آید. سند خانه فقط چیدمان را می‌دهد.

---

## ۱.۵. قواعد بیزینس (تصمیم‌های محصول — الزام سرور)

این‌ها از بحث تیم بیرون آمده و سرور باید منطبق با آن‌ها پیاده شود:

1. **استارز سافت‌کوین است، پول نیست.** استارز قابل نقدشدن نیست و هیچ متدی برای
   تبدیل ستاره/امتیاز به تومان یا برداشت پول وجود ندارد. سرور نباید چنین قابلیتی
   بدهد و UI هم آن را نشان نمی‌دهد. (در تلگرام هم همین‌طور است: استارز فقط داخل
   اکوسیستم خرج می‌شود.)
2. **مارکت یوزرنیم فقط در نسخه‌ی مستقیم (standalone).** در نسخه‌ی بازار/استور
   اصلاً ارائه نمی‌شود — کلاینت خودش `features.market=false` را در بیلدهای استور
   اجبار می‌کند و سرور نمی‌تواند روشنش کند. دلیل: هر معامله‌ی مارکت از درگاه
   استور دور می‌زند و اپ را با خطر حذف از استور روبه‌رو می‌کند.
3. **تسویه‌ی ارزش واقعی از درگاه وب است.** خریدهای پولی (مارکت باارزش، شارژ،
   قبض) در مرورگر سیستم روی سایت fragment/cr0.ir (Zibal/Shaparak) انجام می‌شود،
   نه In-App Billing. کارمزدهای استور (۳۰٪ مارکت + ۱۰٪ ارزش افزوده، پلی ~۴۳٪)
   عملاً یک مارکت را می‌بلعد؛ به همین دلیل استارز برای معامله‌ی واقعی کاربرد ندارد
   و TON خارج از قواعد پلتفرم است.
4. **دو ریل پرداخت، دو معنی:**
   - **ریل داخلی (امتیاز/استارز):** معامله‌ی درون‌اکوسیستمی، بدون قابلیت نقدشدن.
   - **ریل واقعی (TON از طریق fragment وب):** تسویه‌ی ارزش واقعی، سمت سرور و خارج
     از اپ.
   قیمت‌گذاری مارکت تصمیم محصولی است؛ سرور نرخ ستاره↔تومان را در `prices` می‌دهد
   ولی هیچ endpoint نقدکردنی وجود ندارد.
5. **قیمت نمایشی تومان = تخمین جهت‌نمایی، نه وعده‌ی نقدشدن.**

---

## ۲. کانفیگ صفحه‌ی اول (`help.getAppConfig`)

### ۲.۱ کلید appConfig

| کلید | نوع | توضیح |
|------|-----|-------|
| `cat_home_config` | JSON object **یا** JSON string | سند چیدمان صفحه‌ی اول + سوییچ‌ها + قیمت‌ها |

این کلید در همان `help.getAppConfig` که بقیه‌ی فلگ‌ها در آن هستند می‌آید.
کلاینت آن را ذخیره می‌کند و با `CatApplyConfig` به صفحه می‌دهد. در نسخهٔ React
هیچ fallback داخلی وجود ندارد: تا وقتی کلید نیامده اسکلتون/لودینگ و بعد پیام
«چیدمان نیامده» نمایش داده می‌شود؛ فقط پروفایل کاربر از state حساب رندر می‌شود.
جزئیات banner/featured و بقیهٔ نیازمندی‌های جدید: `CAT_WEB_SERVER_REQUIREMENTS.md`.

### ۲.۲ شکل سند

```jsonc
{
  "v": 1,
  "sections": [
    { "t": "wallet" },
    { "t": "tiles", "id": "qg", "items": [
        { "route": "games",   "label": "بازی‌ها",    "icon": "game",   "on": true },
        { "route": "board",   "label": "برترین‌ها",  "icon": "trophy", "on": true },
        { "route": "invite",  "label": "ماموریت‌ها", "icon": "gift",   "on": true },
        { "route": "market",  "label": "بازار",     "icon": "shop",   "on": true },
        { "route": "premium", "label": "پرمیوم",    "icon": "crown",  "on": true },
        { "route": "stars",   "label": "استارز",    "icon": "star",   "on": true },
        { "route": "charge",  "label": "شارژ",      "icon": "bolt",   "on": true }
        // تایل «بازارچه» (اپ‌های دیگر) حذف شده — لطفاً برنگردانید
    ] },
    { "t": "car", "id": "groups", "title": "برترین گروه‌ها", "on": true, "items": [
        { "title": "irgamers", "sub": "۱۲٫۴K عضو", "badge": "رتبه ۱", "link": "cr0.ir/irgamers" }
    ] },
    { "t": "car", "id": "ads", "title": "آگهی شده‌ها", "on": true, "items": [
        { "listingId": 2 }
    ] },
    { "t": "car", "id": "hot", "title": "داغ ترین‌ها", "on": true, "items": [
        { "title": "@meow", "sub": "+۲۲٪ این هفته", "badge": "۱۲ پیشنهاد تازه", "link": "cr0.ir/meow" }
    ] },
    { "t": "car", "id": "near", "title": "نزدیک‌ترین‌ها", "on": true, "items": [
        { "title": "@goldis", "sub": "۳۵۰ متر", "badge": "کافه و رستوران", "link": "cat://place/1" }
    ] }
  ],
  "games": [
    { "id": "dots", "title": "نقطه‌خط", "sub": "دو نفره یا مقابل ربات", "players": "۲ نفر",
      "reward": 40, "tier": 3, "cat": 0, "icon": "game", "badge": "داغ",
      "link": "cat://miniapp/catgamesbot?startapp=dots", "on": true },
    { "id": "word", "title": "حدس کلمه", "cat": 1, "link": "cat://miniapp/wordbot",
      "fallback": "cr0.ir/wordbot", "on": true }
  ],
  "charge": [
    { "id": "mci",  "title": "خرید شارژ", "sub": "همراه اول · ایرانسل · رایتل",
      "method": "zibal", "catalog": "charge", "icon": "bolt", "on": true },
    { "id": "bill", "title": "پرداخت قبض", "sub": "برق · گاز · آب",
      "method": "zibal", "catalog": "bill", "icon": "tag", "on": true }
  ],
  "features": {
    "market": true, "charge": true, "games": true,
    "premium": true, "stars": true, "invite": true,
    "board": true, "groups": true, "near": true,
    "appsBazaar": false
  },
  "prices": { "tomanPerPoint": 10, "pointsPerStar": 100 },
  "locks": { "premium": false, "stars": false }
}
```

**نکات مهم:**
- `sections` مرتب است: ترتیب = ترتیب رندر در صفحه‌ی اول.
- `"on": false` یک آیتم/بخش را بدون حذف بلوک مخفی می‌کند.
- `link` هر آیتم یک لینک داخلی است (`cr0.ir/<handle>` یا `cat://...`). کلاینت آن را
  به‌صورت دیالوگ نیتیو باز می‌کند؛ رشته‌ی `link` را سرور کامل می‌دهد.
- `cat` در آیتم بازی دسته‌بندی است: 0 گروهی، 1 تک‌نفره، 2 بازی‌ساز.
- `listingId` در بخش `ads` به بازار یوزرنیم اشاره دارد (شیت خرید همان باز می‌شود).
- `features` را هم سرور و هم برند می‌توانند خاموش کنند؛ هیچ‌کدام نمی‌توانند بر خلاف
  دیگری روشن کنند. شکل `{"byBrand": {"TheCat": false}}` هم پذیرفته می‌شود.
- `appsBazaar` همیشه `false` — قابلیت «بازارچه‌ی اپ‌ها» حذف شده است.
- `prices.tomanPerPoint` و `prices.pointsPerStar` جایگزین ثابت‌های صفحه می‌شوند.
- `locks` با فلگ‌های خود `help.getAppConfig` هم باید هماهنگ باشد
  (`premium_purchase_blocked` / `stars_purchase_blocked`).

---

## ۳. TL — بازار یوزرنیم

> **واحد بازار در نسخهٔ جدید تومو است (نانوتون؛ ۱ تومو = ۱۰^۹ نانوتون و ۱ تومو = ۱ تومان).**
> متن‌های قدیمی این بخش که «امتیاز» نوشته‌اند legacy هستند؛ برای پیاده‌سازی،
> `CAT_LEDGER_PLAN.md` و `CAT_WEB_SERVER_REQUIREMENTS.md` (§۵ و §۱۲) مبنا هستند.

همه‌ی متدها زیرمجموعه‌ی `TL_cat` با constructor های بلوک `0xCB01xxxx`:

| متد | constructor | ورودی | خروجی |
|-----|-------------|-------|-------|
| `cat.getMarketList` | `0xCB010011` | `q`, `kind`, `sort`, `offset`, `limit` | `TL_marketListings` |
| `cat.getMarketListing` | `0xCB010014` | `id` | `TL_marketListing` |
| `cat.buyMarketItem` | `0xCB010021` | `id` | `TL_marketListing` |
| `cat.bidMarketItem` | `0xCB010022` | `id`, `amount` | `TL_marketListing` |
| `cat.withdrawBid` | `0xCB010023` | `id` | `TL_marketListing` |
| `cat.sellMarketItem` | `0xCB010024` | `id`, `price` | `TL_marketListing` |
| `cat.cancelMarketItem` | `0xCB010025` | `id` | `TL_marketListing` |
| `cat.getMyMarketItems` | `0xCB010026` | — | `TL_marketListings` |
| `cat.surrenderUsername` | `0xCB010054` | `username`, `price` | `TL_marketListing` |
| `cat.getHomeConfig` | `0xCB010001` | — | `TL_homeConfig` (جایگزین appConfig، اختیاری) |

### ۳.۱ `TL_marketListing` (`0xCB010013`)

| فیلد | نوع | توضیح |
|------|-----|-------|
| `id` | long | شناسه‌ی آگهی |
| `handle` | string | خود یوزرنیم (ASCII) |
| `kind` | int | 0=username، 1=collectible، 2=number |
| `state` | int | 0=sale، 1=auction، 2=sold، 3=mine، 4=relisted |
| `price` | long | قیمت به نانوتون (تومو)؛ 0 برای sold/mine |
| `owner` | string | هندل مالک (هرگز نام فارسی) |
| `owner_id` | long | شناسه‌ی عددی مالک |
| `tier` | int | کمیابی: 0=افسانه‌ای … 4=معمولی |
| `history` | Vector\<long\> | ~۱۴ نقطه‌ی قیمت برای نمودار |
| `offers` | Vector\<TL_marketOffer\> | پیشنهادها |
| `my_bid` | long | پیشنهاد من (0 اگر ندارم) |

### ۳.۲ `TL_marketOffer` (`0xCB010015`)

| فیلد | نوع |
|------|-----|
| `handle` | string (هندل پیشنهاددهنده) |
| `amount` | long (نانوتون/تومو) |
| `ago` | string («۲ روز پیش» و…) |
| `me` | bool |

### ۳.۲.۵ تسلیم یوزرنیم و کارمزد

- یوزرنیم حساب یا کانال/گروهی که مالک/ادمین با `change_info` هست می‌تواند تسلیم
  شود، از منبع حذف و در escrow بازار قفل شود، بعد آگهی بخورد.
- کارمزد عادی فروش **۵٪** است؛ تسلیم از کانال/گروه **۱۰٪ اضافه** دارد و فقط در
  فروش موفق مجموعاً **۱۵٪** کسر می‌شود. لغو/انقضا کارمزد ندارد.
- جزئیات کامل، فیلدهای جدید آگهی، رفتار rollback و لیست یوزرنیم‌های قابل‌تسلیم:
  `CAT_WEB_SERVER_REQUIREMENTS.md` §۱۲.

### ۳.۳ رفتار خرید

- خرید دومرحله‌ای در UI است، ولی روی سیم یک کال (`buyMarketItem`).
- **فقط سرور موجودی را کم می‌کند.** بعد از خرید، کلاینت موجودی را دوباره می‌خواند.
- خرید/پیشنهاد نباید از موجودی کاربر بیشتر باشد — سرور باید رد کند.
- **ریل داخلی تومو است؛ طبق `CAT_LEDGER_PLAN.md` دارایی درون‌اکوسیستمی است.** اگر معامله با ارزش واقعی (TON)
  لازم شد، سرور یک لینک checkout وب برمی‌گرداند (`createCheckout`) و کلاینت آن را
  در مرورگر سیستم باز می‌کند — نه یک تراکنش درون‌اپی.
- کلاینت در بیلدهای استور این متدها را اصلاً صدا نمی‌زند (مارکت خاموش است). سرور
  هم باید برای آن بیلدها مارکت را در `features` خاموش نگه دارد و از فراخوانی
  `buy/sell` برای حساب‌های استوری خودداری کند.

---

## ۴. TL — خدمات پرداختی (شارژ/قبض/بیمه)

| متد | constructor | ورودی | خروجی |
|-----|-------------|-------|-------|
| `cat.getServicesCatalog` | `0xCB010031` | — | `TL_servicesCatalog` |
| `cat.createCheckout` | `0xCB010033` | `service_id`, `product`, `amount` | `TL_checkout` |

### ۴.۱ `TL_serviceItem` (`0xCB010035`)

`id`, `title`, `sub`, `method` (مثلا `"zibal"`), `catalog` (مثلا `"charge"`), `icon`, `on`

### ۴.۲ `TL_checkout` (`0xCB010034`)

| فیلد | توضیح |
|------|-------|
| `url` | آدرس درگاه Zibal/Shaparak — کلاینت در مرورگر سیستم باز می‌کند |
| `return_url` | برگشت `webauth://` یا `catroom.ir` callback |
| `ref` | مرجع پیگیری |

**تا وقتی `createCheckout` بالا نیامده، دکمه‌ی «شروع» فقط پیام «پرداخت به‌زودی» می‌دهد.**

---

## ۵. استارز و پرمیوم

- دکمه‌های خرید به سیستم داخلی خود اپ وصل است (Bazaar در فلور بazaar، فاکتور/WebView
  در مستقیم). **سرور قیمت را در صفحه override نمی‌کند** — قیمت‌ها از سیستم محصول
  خود اپ می‌آیند.
- سرور فقط می‌تواند ترتیب/روشن‌بودن ردیف‌ها را در سند خانه بدهد.
- فلگ‌های `premium_purchase_blocked` / `stars_purchase_blocked` (در همان appConfig)
  سوییچ اصلی‌اند؛ وقتی روشن باشند، تایل مخفی و مسیر «در دسترس نیست» می‌شود.

---

## ۶. لینک‌های داخلی (دیالوگ روی تب)

گرامری که کلاینت می‌فهمد و سرور باید در `link` ها استفاده کند:

| لینک | نتیجه |
|------|-------|
| `cr0.ir/<handle>` | پروفایل کاربر به‌صورت دیالوگ روی تب |
| `cr0.ir/<chat>/<msg>` | چت در پیام مشخص |
| `cat://user/<id>` | پروفایل با شناسه |
| `cat://group/<id>` | صفحه‌ی گروه |
| `cat://place/<id>` | مکان/صفحه‌ی ویژه |
| `cat://miniapp/<bot>?startapp=<x>` | مینی‌اپ بات |
| `cat://listing/<id>` | شیت خرید همان آگهی |
| `cat://route/<page>` | روتر صفحه (`games`، `board`، …) |

- Back از دیالوگ فقط دیالوگ را می‌بندد و به همان نقطه‌ی صفحه برمی‌گردد.
- هیچ لینک `t.me` یا مسیر تلگرام پذیرفته نیست.

---

## ۷. مینی‌اپ بازی‌ها

هر آیتم بازی در سند خانه `link` دارد (مثلا `cat://miniapp/catgamesbot?startapp=dots`).
کلاینت آن را با `BotWebViewSheet` باز می‌کند. اگر بات در دسترس نبود، `fallback`
(معمولا `cr0.ir/<...>`) باز می‌شود. **نام بات و payload فقط از سرور می‌آید.**

---

## ۸. فالبک‌های کلاینت (رفتار تا پیاده‌سازی سرور)

| بخش | فالبک |
|-----|-------|
| چیدمان خانه | `assets/cat/data.js` — سند داخلی |
| بازار یوزرنیم | ۱۲ آگهی نمونه با هندل‌های `zeytoon`، `mina`، … |
| خدمات شارژ | ۴ سرویس نمونه؛ پرداخت پیام «به‌زودی» |
| استارز/پرمیوم | پلن‌های نمونه؛ خرید به فلوی داخلی اپ می‌رود |
| قیمت‌ها | `tomanPerPoint=10`، `pointsPerStar=100` |
| موجودی/امتیاز | **همیشه واقعی** از `StarsController` + `Tl_starsRating` |

هر متد TL که سرور بالا بیاورد، جایگزین فالبک همان بخش می‌شود — نیاز به انتشار اپ نیست.

---

## ۹. چک‌لیست تحویل بک‌اند

- [ ] کلید `cat_home_config` در `help.getAppConfig` (شکل بخش ۲)
- [ ] `cat.getMarketList` / `cat.getMarketListing` / `cat.getMyMarketItems`
- [ ] `cat.buyMarketItem` / `cat.bidMarketItem` / `cat.withdrawBid`
- [ ] `cat.sellMarketItem` / `cat.cancelMarketItem`
- [ ] `cat.getServicesCatalog` / `cat.createCheckout` (Zibal + callback `catroom.ir`)
- [ ] فلگ‌های `premium_purchase_blocked` / `stars_purchase_blocked` هماهنگ با `locks`
- [ ] مارکت در `features` برای حساب‌های نسخه‌ی استور خاموش باشد و `buy/sell` آن‌ها رد شود
- [ ] هیچ endpoint نقدکردن ستاره/امتیاز به پول وجود ندارد (بند ۱.۵)
- [ ] مالک و پیشنهاددهنده فقط با **هندل** برمی‌گردند (هیچ نام فارسی)
- [ ] constructor های TL دقیقا با `TL_cat.java` یکی‌اند (بلوک `0xCB01xxxx`)
- [ ] نمونه‌ی JSON سند خانه را تست بگیرید (کلاینت `v:1` را می‌پذیرد و بقیه را نادیده)