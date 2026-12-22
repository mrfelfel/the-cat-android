# بریف session: مسیر و وضعیت `CatWebFragment` پس از راند آپدیت صفحه

برای sessionی که ادامهٔ کارِ `CatWebFragment` را می‌گیرد. عیناً همین فایل را
بدهید. زبان: گزارش فارسی، کد/شناسه/کامیت انگلیسی.

---

## 0) اول این را بخوانید: این فایل روی کدام خط است؟

`CatWebFragment.java` **فقط روی یک برنچ هست و آن برنچ نیز push نشده بود** تا
دیشب. بررسی‌شده روی مخزن `the-cat-android` (`fork`):

| برنچ | `CatWebFragment.java` | آخرین کامیت |
|---|---|---|
| `cat/rebrand` (local، این workspace) | **دارد** | `3acf18647` — ۲۲ آذر |
| `fork/cat/rebrand-page` (تازه push شد) | **دارد** | `3acf18647` |
| `fork/cat/rebrand` | **ندارد** | `989145867` — ۱۲ آذر |
| `fork/main` | **ندارد** | `989145867` — ۲۴ آبان |
| `fork/dev` / `fork/dev2` | **ندارد** | — |

یعنی: تنها جایی که این فایل زنده است، برنچ لوکال `cat/rebrand` و کپی
`fork/cat/rebrand-page` است که همین راند push شد. **`fork/main` این فایل را
ندارد.** اگر session از `main` شروع کند، فایل را پیدا نمی‌کند.

نکتهٔ مهم: تاریخ commit این workspace بیشتر از «دیشب» عقب‌تر نیست — آخرین
کامیت `3acf18647` است (۲۲ آذر ۰۳:۰۰) و همین راند نوشته شد. تغییراتِ دیشب اگر
جای دیگری (روی fork یا ماشین دیگر) انجام شده، **در این workspace نیست** و آن
session باید آن را از همان‌جا بردارد.

## 1) چه چیزی در این فایل عوض شد (این راند)

`CatWebFragment` میزبان تب کت است: یک WebView روی origin مجازی
`https://cat.local` که همهٔ asset‌ها را از RAM (از `assets/cat-react`) سرو
می‌کند. سه تغییر:

1. **`PageAssets.prime` ** — اسکریپت‌ها با نام **هارد‌کد** پیش‌خوانده می‌شدند
   (`assets/index-BSCo9Cfk.js`) و Vite هر بیلد اسم را عوض می‌کند؛ یعنی کپی
   جاوا از قبل کهنه بود. حالا نام hashed از خود `index.html` خوانده می‌شود.
2. **`PageAssets.get`** — اول از باندل نصب‌شده (دانلودشده) می‌خواند، بعد از
   asset‌های APK. باندل دانلودی «سایه» است، نه جایگزین.
3. **`Bridge`** — دو متد تازه: `pageBundle()` (digest/source/زمان آپلود) و
   `resetPageBundle()` (پاک‌کردن باندل دانلودی و بازگشت به APK).

فایل کنارش: `CatPageBundle.java` (تازه) — polling مانيفست، دانلود zip،
تأیید `sha256`، unpack، reload. مسیر سرور:
`/catpage/api/bundle` و `/catpage/bundle.zip` (در cat-server،
`internal/web/catpage`، مستند: `docs/cat-page-bundle.md`).

## 2) کارهایی که session باید انجام دهد

- **قبل از هر تغییر، بررسی کند** فایل روی همان برنچی است که فکر می‌کند، و
  `git log --oneline -1 -- TMessagesProj/src/main/java/org/telegram/ui/CatWebFragment.java`
  را در گزارش بیاورد.
- تغییرات دیشب (باطری/کارایی) را **از منبعش** بیاورد؛ اگر در این workspace
  نیست، نگوید «اعمال شد».
- تست واقعی: `CatPageBundle.refresh` را روی یک شبکهٔ کند/قطع بررسی کند که
  صفحهٔ فعلی می‌ماند و تب خالی نمی‌شود.
- گزارش کوتاه بدهد: چه عوض شد، چه تأیید شد، چه تأیید نشد.

## 3) چیزی که نباید تکرار شود

force-push روی `fork/cat/rebrand` نزنید. آن برنچ ۱۳۹ کامیت دارد که در این
workspace نیست (تاریخ جدایی: ۶ آبان). کار این راند روی برنچ جدا
(`fork/cat/rebrand-page`) است.
