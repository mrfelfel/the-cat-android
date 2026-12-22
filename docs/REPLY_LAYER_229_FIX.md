# ریپلای در بیلد ۱۳.۰.۰ — علت واقعی و اصلاح

تشخیص، ۲۰۲۶-۱۲-۲۲. شواهد از لاگ پروداکشن و سورس روی دستگاه.

---

## ۱. نشانه

```
RPC exact admission rejected  {"method": "messages.sendMessage#fef48f62",
 "selected_profile": 229, "profile_origin": "inherited",
 "raw_layer_evidence": 229, "layer_evidence_msg_id": 0,
 "explicit_layer_selector": false,
 "rpc_error_message": "CONNECTION_LAYER_INVALID",
 "error": "wire 0x75c1ad70 is not a member of class InputReplyTo in exact profile 229"}
```

- `0x75c1ad70` = `TL_inputReplyToMessage` — کانستراکتوری که فقط از **لایه ۲۳۲** وجود دارد.
- `selected_profile: 229` — سشن روی ۲۲۹ نشسته.
- `layer_evidence_msg_id: 0` و `explicit_layer_selector: false` — **سرور هیچ `invokeWithLayer` در این مسیر ندید.**

## ۲. چرا سرور لایه را نمی‌بیند

در کلاینت، `wrapInLayer()` (`ConnectionsManager.cpp:3283`) فقط وقتی
`invokeWithLayer` می‌سازد که **دو** شرط با هم برقرار باشند:

```cpp
if (object->isNeedLayer()) {                                  // ← شرط اول
    if (datacenter == nullptr || baseRequest->needInitRequest(datacenter, currentVersion)) {  // ← شرط دوم
```

`isNeedLayer()` به‌طور پیش‌فرض `false` است (`TLObject.cpp:36`) و فقط **پنج**
کلاس آن را override می‌کنند:

```
TL_help_getCdnConfig        TL_help_getConfig       TL_account_registerDevice
TL_auth_exportAuthorization TL_auth_importAuthorization
```

`messages.sendMessage` جزو این پنج نیست. پس `sendMessage` **هرگز** لایه‌اش را
اعلام نمی‌کند — نه در ۱۳.۰.۰، نه در upstream ۱۳.۲.۰ (بررسی شد: همان پنج کلاس).

لایه فقط در همان پنج درخواست bootstrap اعلام می‌شود. سرور پروفایل سشن را از
اولین `invokeWithLayer` می‌گیرد و روی آن **قفل** می‌کند.

## ۳. چرا قفل روی ۲۲۹ می‌ماند

`lastInitVersion` در کانفیگ ذخیره می‌شود (`Datacenter.cpp:546`). مسیر
بازنشانی آن (`ConnectionsManager::init`, خط ۳۷۷۴):

```cpp
if (datacenter != nullptr && datacenter->lastInitVersion != currentVersion) {
    needLoadConfig = true;      // ← فقط updateDcSettings را صدا می‌زند
}
```

و `resetInitVersion()` (که `lastInitVersion` را صفر می‌کند) در این مسیر
**صدا زده نمی‌شود**. یعنی:

1. کاربر نسخه‌ی 12.10.1-CAT1 (لایه ۲۲۹) داشته. کانفیگ ذخیره‌شده
   `lastInitVersion = 229`.
2. نسخه‌ی ۱۳.۰.۰ نصب می‌شود. `currentVersion` عوض شده، پس `updateDcSettings`
   اجرا می‌شود — ولی `lastInitVersion` هنوز ۲۲۹ است.
3. سرور سشن را با پروفایل ۲۲۹ می‌شناسد (evidence از قبل).
4. کلاینت `sendMessage` با `inputReplyToMessage#75c1ad70` می‌فرستد.
5. سرور روی پروفایل ۲۲۹ اعتبارسنجی می‌کند → آن کانستراکتور عضو نیست → رد.

## ۴. چرا خودش را درمان نمی‌کند

`CONNECTION_LAYER_INVALID` در کلاینت **هیچ‌جا مدیریت نمی‌شود**:

```
$ grep -rn "CONNECTION_LAYER_INVALID" TMessagesProj/
(هیچ)
```

تنها خطای مشابه که مدیریت می‌شود `CONNECTION_NOT_INITED` است
(`ConnectionsManager.java:457`) — و آن هم فقط برای `DEBUG_PRIVATE_VERSION`
و کاربر فعال‌نشده. پس در بیلد release، خطای لایه بی‌پاسخ می‌ماند و کاربر
فقط «ارسال نشد» می‌بیند.

## ۵. اصلاح

### الف) ریست کردن `lastInitVersion` وقتی نسخه عوض می‌شود

`ConnectionsManager.cpp`، در `init()`، جایی که `needLoadConfig` ست می‌شود:

```cpp
if (!needLoadConfig && currentUserId != 0) {
    Datacenter *datacenter = getDatacenterWithId(DEFAULT_DATACENTER_ID);
    if (datacenter != nullptr && datacenter->lastInitVersion != currentVersion) {
        needLoadConfig = true;
    }
}
```

باید به این تغییر کند:

```cpp
if (!needLoadConfig && currentUserId != 0) {
    Datacenter *datacenter = getDatacenterWithId(DEFAULT_DATACENTER_ID);
    if (datacenter != nullptr && datacenter->lastInitVersion != currentVersion) {
        needLoadConfig = true;
        // A saved init version from an older build pins the server's view of
        // this session's layer. Clearing it forces a fresh invokeWithLayer, so
        // a request that only exists in the new layer is not judged against
        // the old profile.
        for (auto &dc : datacenters) {
            dc.second->resetInitVersion();
        }
        saveConfig();
    }
}
```

### ب) مدیریت `CONNECTION_LAYER_INVALID`

در `ConnectionsManager.java`، کنار هندلر `CONNECTION_NOT_INITED` (خط ۴۵۷):

```java
if (error != null && error.code == 400 && Objects.equals(error.text, "CONNECTION_LAYER_INVALID")) {
    if (BuildVars.LOGS_ENABLED) {
        FileLog.d("Reset layer evidence for " + currentAccount + " because of CONNECTION_LAYER_INVALID");
    }
    native_resetInitVersion(currentAccount);
    sendRequest(object, onComplete, onCompleteTimestamp, onQuickAck, onWriteToSocket, flags, datacenterId, connectionType, immediate);
    return;
}
```

و در JNI:

```cpp
JNIEXPORT void Java_org_telegram_tgnet_ConnectionsManager_native_resetInitVersion(JNIEnv *env, jclass clazz, jint instanceNum) {
    ConnectionsManager::getInstance(instanceNum).scheduleTask([] {
        for (auto &dc : datacenters) {
            dc.second->resetInitVersion();
        }
        saveConfig();
    });
}
```

**نکته:** بدون (ب) هم (الف) مشکل را حل می‌کند، چون از دفعه‌ی بعد
`invokeWithLayer` تازه فرستاده می‌شود. (ب) برای کاربرانی است که همین حالا
گیر کرده‌اند و نمی‌خواهند اپ را دوباره نصب کنند.

### ج) تا انتشار بیلد اصلاح‌شده

نسخه‌ی `12.10.1-CAT1` (لایه ۲۲۹، `inputReplyToMessage#3BD4B7C2`) سالم است و
باید به کاربران داده شود.

## ۶. آنچه **نیست**

- **تداخل دو `invokeWithLayer` نیست.** `ErrProfileConflict` در دو ساعت لاگ
  **صفر** بار آمد. گزارش قبلی (`SERVER_LAYER_PROFILE_FIX.md`) بر فرض غلطی
  بنا شده بود و اصلاح پیشنهادی‌اش این باگ را حل نمی‌کند.
- **سرور هم مقصر نیست.** `ResolveProfile` هر ۹ لایه‌ی ۲۲۵..۲۳۳ را می‌پذیرد
  و پروفایل ۲۲۹ را درست اعمال می‌کند. سرور فقط آنچه کلاینت اعلام کرده را
  قضاوت می‌کند.

## ۷. باگ مستقل — NUL در متن پیام

جدا از لایه: `sendMessage` روی متنی که بایت `0x00` دارد با
`invalid byte sequence for encoding "UTF8" (SQLSTATE 22021)` از Postgres رد
می‌شود. ۲۴۸ خطا در ۹۰ دقیقه، تقریباً همه از یک اکانت.

اصلاح در `internal/rpc/messages_send.go`: قبل از نوشتن، NUL را حذف کنید یا
`400 MESSAGE_INVALID` برگردانید. این یکی واقعاً سمت سرور است.
