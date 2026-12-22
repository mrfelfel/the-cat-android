# تحویل به تیم سرور — کدام سندها را بدهیم

تاریخ: ۲۰۲۶-۱۲-۰۲
کلاینت مرجع: `cat-web/` (React + پل محلی) و اپ اندروید ۱۲.۱۰.۱

این سند فقط نقشهٔ تحویل است؛ خودش قرارداد نیست. ترتیب مطالعه و اولویت هر سند
در جدول‌ها آمده است.

## ۱. بستهٔ اصلی (این سه را اول بده)

| # | سند | زبان | نقش | کاری که سرور باید بکند |
|---|---|---|---|---|
| ۱ | [`CAT_SERVER_CONTRACT.md`](CAT_SERVER_CONTRACT.md) | فارسی | قرارداد پایه: `cat_home_config`، متدهای `TL_cat` بازار/خدمات، قواعد کسب‌وکار | پیاده‌سازی پایه؛ بخش بازار با تومو/نانوتون هم‌تراز شود |
| ۲ | [`CAT_WEB_SERVER_REQUIREMENTS.md`](CAT_WEB_SERVER_REQUIREMENTS.md) | فارسی | **الحاقیهٔ معتبر و جدیدتر**: بنر، «ویژه» (اکانت/حراج جدا)، یوزرنیم، ویرایش قیمت، بازی‌ها، حذف fallback، loading/optimistic، شکل invite/premium/stars، **تسلیم یوزرنیم و کارمزد ۵٪/۱۵٪** + نمونهٔ کامل JSON | این را مبنا بگذارد؛ هرجا با سند ۱/۳ اختلاف داشت، این اولویت دارد |
| ۳ | [`CAT_BACKEND_GAPS.md`](CAT_BACKEND_GAPS.md) | فارسی | نتیجهٔ تست واقعی: باگ‌ها و کارهای ناقص | رفع `ads` (500)، پیاده‌سازی `wallet.getTransactions`، سازگاری `updates.difference`، تاریخچهٔ قیمت/seed بازار، آواتار، `myUsernames.entries` |

**بستهٔ حداقلی برای شروع: همین سه سند.**

## ۲. اسناد تکمیلی (وقتی دامنهٔ کار آن بخش فعال است)

| سند | زبان | چه زمانی بده | نقش |
|---|---|---|---|
| [`CAT_HOME_SERVER_SPEC.md`](CAT_HOME_SERVER_SPEC.md) | انگلیسی | برای جزئیات بیشتر سند خانه | پیش‌زمینهٔ کامل `cat_home_config`؛ بخش fallback آن قدیمی است (نسخهٔ React fallback ندارد) |
| [`CAT_LEDGER_PLAN.md`](CAT_LEDGER_PLAN.md) | فارسی | اگر لجر/کیف پول/TOMO/Jetton/NFT/Name Service در دامنه است | **مرجع واحد پول و لجر**؛ تومو، کیف پول، بلاک‌ها، Pebble |
| [`PAYMENT_BROWSER_HANDOFF.md`](PAYMENT_BROWSER_HANDOFF.md) | انگلیسی | برای پرداخت واقعی/checkout وب | قرارداد `webauth://` و برگشت از درگاه |
| [`BAZAAR_SERVER_TODO.md`](BAZAAR_SERVER_TODO.md) | انگلیسی | اگر نسخهٔ بازار/استور هم می‌رود | راهنمای سرور برای پرداخت‌های Cafe Bazaar |
| [`BAZAAR_SERVER_REPORT.md`](BAZAAR_SERVER_REPORT.md) | انگلیسی | برای وضعیت فعلی سرور بازار | گزارش وضعیت/اختلاف‌ها (مورخ ۲۰۲۶-۱۱-۰۵) |
| [`SERVER_MASKING_SPEC.md`](SERVER_MASKING_SPEC.md) | انگلیسی | برای لایهٔ شبکه/استتار ترافیک | مشخصات masking سازگار با کلاینت قدیمی |
| [`NETWORK_RESILIENCE.md`](NETWORK_RESILIENCE.md) | انگلیسی | اگر سرور در تایمر/ریکانکت دخیل است | رفتار کلاینت در قطعی و ری‌استارت (بیشتر کلاینت‌ساید) |
| [`REBRAND_BACKEND_REPORT.md`](REBRAND_BACKEND_REPORT.md) | انگلیسی | برای پاک‌سازی نام/هویت در سرور | چه چیزهایی سمت سرور باید تغییر کند |
| [`DEV_FLAVOR_PORT_PROBE.md`](DEV_FLAVOR_PORT_PROBE.md) | انگلیسی | برای تیم DevOps/سرور dev | پورت‌های dev و probe |
| [`CANALYZE_INTEGRATION.md`](CANALYZE_INTEGRATION.md) | انگلیسی | اگر سرور میزبان canalyze است | آنالیتیکس/کرش‌ریپورتینگ کلاینت |
| [`../network-base/README.md`](../network-base/README.md) | انگلیسی | برای تیم زیرساخت/شبکه | رجیستری `servers.json`، discovery، امضا/رمزنگاری |

## ۳. این‌ها را به تیم سرور نده (کلاینت‌ساید)

- [`BRANDS.md`](BRANDS.md) — پک برند و بیلد کلاینت
- [`UPSTREAM_PORTS.md`](UPSTREAM_PORTS.md) — تاریخچهٔ چری‌پیک آپ‌استریم
- [`BAZAAR_IAB_REPORT.md`](BAZAAR_IAB_REPORT.md) — طراحی/وضعیت In-App Billing کلاینت
- `REBRAND_en_changed_keys.txt` / `REBRAND_fa_changed_keys.txt` — کلیدهای رشته‌های کلاینت
- `handoff/` — پلن‌های UI/UX
- `cat-web/README.md` — راهنمای اجرای کلاینت محلی (فقط برای تست)

## ۴. اولویت در تعارض

اگر دو سند یک چیز را متفاوت گفتند، این ترتیب معتبر است:

1. `CAT_LEDGER_PLAN.md` برای واحد پول/لجر/کیف پول.
2. `CAT_WEB_SERVER_REQUIREMENTS.md` برای رفتار جدید کلاینت-سرور
   (بنر، ویژه، تسلیم، کارمزد، حذف fallback، بازی‌ها).
3. `CAT_SERVER_CONTRACT.md` برای پایهٔ TL و قواعد کسب‌وکار.
4. `CAT_HOME_SERVER_SPEC.md` برای جزئیات خانه؛ متن fallback آن منسوخ است.
5. `CAT_BACKEND_GAPS.md` فهرست باگ است، نه قرارداد.

نکتهٔ مهم: در `CAT_SERVER_CONTRACT.md` بخش بازار، هرجا «امتیاز» نوشته شده
legacy است؛ واحد جدید **تومو (نانوتون)** است.

## ۵. چک‌لیست یک‌صفحه‌ای کارهای سرور

### خانه (`cat_home_config`)
- [ ] `sections` شامل `banner`، `featured` (با `kind` جدا برای account/auction)، `tiles` (اختیاری)، `car`، `list`
- [ ] `games` با `type: webapp|miniapp|url`
- [ ] `charge`، `invite`، `premium`، `stars` (بدون دادهٔ ساختگی؛ کلاینت fallback ندارد)
- [ ] ارسال زودهنگام در اولین `help.getAppConfig` و push روی تغییر
- [ ] نمونهٔ کامل JSON در `CAT_WEB_SERVER_REQUIREMENTS.md`

### بازار و یوزرنیم
- [ ] ویرایش قیمت روی آگهی فعال (`sellMarketItem` = update یا متد جدید)
- [ ] افزودن نقطه به `history` با هر معامله/تغییر قیمت و seed چند آگهی فعال
- [ ] `myUsernames.entries` شامل یوزرنیم حساب + کانال/گروه با `source` و `feePercent`
- [ ] تسلیم اتمیک: بررسی مالکیت/`change_info`، حذف از منبع، escrow، ساخت آگهی، rollback
- [ ] کارمزد: ۵٪ عادی، ۱۵٪ برای تسلیم از کانال/گروه، فقط در فروش موفق
- [ ] برگشت یوزرنیم در لغو/انقضا؛ قفل race و لاگ حسابرسی

### دعوت (کد‌محور، بدون دیپ‌لینک)
- [ ] `cat.getInvite` و `cat.applyInviteCode` طبق `CAT_WEB_SERVER_REQUIREMENTS.md` بخش ۱۰.۱
- [ ] تولید کد، ثبت یک‌باره برای هر حساب، پاداش idempotent، ضدتقلب (خوددعوتی/دستگاه/شماره)
- [ ] push وضعیت (`applied`/`active`/`reward`) تا صفحه و پروفایل بدون بازکردن مجدد تازه شوند
- [ ] انتساب با کد انجام شود؛ `?start=` در لینک فقط نمایشی است و پارس نمی‌شود

### شبکه/داده
- [ ] رفع `cat.getAds` → `INTERNAL_SERVER_ERROR`
- [ ] پیاده‌سازی `wallet.getTransactions`
- [ ] سازگاری `updates.difference#f49ca0` لایهٔ ۲۲۹ و push `cat.marketUpdate`
- [ ] `username` اصلی در آبجکت User و `usernames` فعال
- [ ] آواتار برای `getUsers`/پل اندروید (اگر عکس سایر کاربران لازم است)

### پرداخت/زیرساخت (در صورت دامنه)
- [ ] checkout وب (Zibal/Shaparak) طبق `PAYMENT_BROWSER_HANDOFF.md`
- [ ] Bazaar طبق `BAZAAR_SERVER_TODO.md`
- [ ] masking طبق `SERVER_MASKING_SPEC.md`
- [ ] discovery/`servers.json` طبق `network-base/README.md`
- [ ] پاک‌سازی هویت طبق `REBRAND_BACKEND_REPORT.md`

## ۶. سؤال‌های باز برای جلسه با بک‌اند

1. آیا `sellMarketItem` روی آگهی فعال را به ویرایش تغییر می‌دهید یا متد جدید
   `updateMarketItem` می‌سازید؟
2. فیلدهای کارمزد/منبع را با constructor جدید `marketListing2` می‌دهید یا
   `TL_marketListing` را هم‌زمان با کلاینت گسترش می‌دهید؟
3. سیاست escrow در لغو/انقضا: برگشت خودکار به منبع یا ماندن در بازار؟
4. `updates.difference` لایهٔ ۲۲۹ دقیقاً با چه سازنده/ساختاری فرستاده می‌شود؟
5. آیا کانال‌های بدون `change_info` باید در `entries` با `canSurrender=false`
   بیایند یا اصلاً نیایند؟
