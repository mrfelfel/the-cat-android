# انتشار صفحه‌ی تب کت از سرور — راهنمای عملیاتی

صفحه‌ی تب کت (`cat-web` → `assets/cat-react`) حالا **از سرور به‌روز می‌شود**، نه با
APK تازه. این سند دقیقاً می‌گوید سرور چه می‌کند و اپراتور چه دستوری می‌زند.

پیش‌زمینه‌ی طراحی: [`cat-server/docs/cat-page-bundle.md`](../../cat-server/docs/cat-page-bundle.md).

---

## ۱. مکانیزم (که از قبل ساخته شده)

| سمت | کار |
|---|---|---|
| سرور | `GET /catpage/api/bundle` → manifest شامل `digest`, `size`, `built_at`, `source`, `url` |
| سرور | `GET /catpage/bundle.zip` → همان فایل zip که آپلود شده، **بایت‌به‌بایت** |
| سرور | `GET /catpage/…` → همان درخت برای باز‌کردن در مرورگر (برای دیباگ) |
| اپ | `CatPageBundle.refresh` → manifest را می‌خواند، `digest` را با باندل نصب‌شده مقایسه می‌کند، **فقط اگر تفاوت داشت** دانلود می‌کند |
| اپ | تأیید `sha256` بدنه، خواندن zip، نصب روی asset‌های APK |

سه قاعده که این را امن می‌کند:

1. **باندل فقط با داشتن `index.html` پذیرفته می‌شود.** آرشیو بی‌شل، تب خالی و
   بی‌راه‌برگشت می‌سازد.
2. **باندل APK همیشه قابل بازگشت است.** zip کنار asset‌های APK ذخیره می‌شود؛
   پاک‌کردنش اپ را به صفحه‌ی داخل APK برگرداند.
3. **یک دانلود در هر راه‌اندازی، فقط وقتی digest عوض شده.** مانيفست یک JSON
   کوچک است؛ polling حلقه‌ای هزینه‌ی بی‌دلیل دارد.

## ۲. محل نوشتن (تله‌ی اصلی)

`state` پاد یک `emptyDir` است — اسکرچِ per-pod. اگر zip را جایی جز حجم
`telesrv-catpage` بگذارید، روی اولین roll ناپدید می‌شود و همه‌ی اپ‌ها بی‌صدا به
باندل APK برگردند. حجم درست:

```
/var/lib/telesrv/catpage-storage        (network mount, volume telesrv-catpage, 27-catpage.yaml)
```

مبدأ **جدیدترین `*.zip`** در این پوشه سرو می‌شود (`LoadStored` بر اساس mtime)،
پس یک آپلود پس از restart برگشت نمی‌خورد.

## ۳. دستور انتشار

```bash
DEST=/var/lib/telesrv/catpage-storage ./cat-web/publish.sh
```

`DEST` را جایی بگذارید که واقعاً به پاد mount است — یا روی خود پاد (SSH/kubectl
exec) اجرا کنید، یا با `DEST=/var/lib/rancher/k3s/storage/telesrv-catpage-prod`
روی node `catroomdev` که `27-catpage.yaml` آن را به `cat-page-1.zip` mapping
می‌کند.

اسکریپت:

1. `npm run build`
2. چک می‌کند `index.html` باندل‌ای را name می‌کند که واقعاً تولید شده
3. zip می‌سازد با `index.html` در **ریشه** (نه `dist/index.html`)
4. `sha256` را چاپ می‌کند و تا ۶۰ ثانیه منتظر می‌ماند که cr0.ir همین digest را
   اعلام کند

## ۴. تأیید

```bash
./cat-web/publish.sh --check
```

خروجی `digest` باید همان `sha256` فایل zip باشد. مستقیم هم:

```bash
curl -s https://cr0.ir/catpage/api/bundle | python3 -m json.tool
curl -s -o /dev/null -w '%{http_code} %{size_download}\n' https://cr0.ir/catpage/bundle.zip
curl -s -o /dev/null -w '%{http_code}\n' https://cr0.ir/catpage/
```

## ۵. وقتی پاد نباید reload کند

پاد فقط در boot پوشه را می‌خواند. اگر zip را روی volume نوشتید ولی پاد restart
نکرد، manifest قدیمی می‌ماند تا restart/roll بعدی. اسکریپت این را صریح می‌گوید
(`wrote … but cr0.ir still serves …`).

## ۶. توصیه‌های انتشار

- **هرگز `dist` را با پیشوند zip کنید** (`zip -r dir dist`)؛ `Adopt` شل را در
  ریشه فایل می‌خواهد. اسکریپت این را درست انجام می‌دهد.
- **zip را دوباره نسازید**؛ `Archive` همان بایتی را می‌دهد که آپلود شده، چون
  digestی که به اپ داده شده به همان بایت‌ها بسته است.
- **نام فایل حتماً به `.zip` ختم شود.**
- **باندل بدون shl منتشر نکنید.** `Adopt` رد می‌کند (`bundle has no index.html`)
  و صفحه‌ی فعلی سرو می‌ماند — این باگ safety است، نه feature.
- **شل و assets باید کنار هم باشند**: `index.html` + `assets/index-<hash>.js`
  + `assets/star-data.js`. اسکریپت این را چک می‌کند.

## ۷. تنظیمات سرور

| env | مقدار prod |
|---|---|
| `TELESRV_PUBLIC_CAT_PAGE_BUNDLE_DIR` | `/var/lib/telesrv/catpage-storage` |

خالی = هیچ منتشر نمی‌شود و manifest 503 می‌دهد؛ همه‌ی کلاینت‌ها روی صفحه‌ی APK
می‌مانند (حالت shipped).

## ۸. آنچه مکانیزم انجام نمی‌دهد

- صفحه را رندر نمی‌کند؛ سرور فقط آرشیو static منتشر می‌کند.
- APK را عوض نمی‌کند.
- `CatPageBundle.refresh` فقط در launch اجرا می‌شود — کاربر باید اپ را یک بار
  باز/بسته کند تا صفحه‌ی تازه را ببیند.
