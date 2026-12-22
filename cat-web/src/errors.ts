/* One place that turns bridge/server errors into user-facing Persian and a
 category the UI can act on (retry, login, wait, unsupported). */

export type BridgeError = { code?: string; message?: string };

const TEXT: Record<string, string> = {
 AUTH_REQUIRED: 'برای ادامه باید وارد حساب شوی',
 AUTH_KEY_UNREGISTERED: 'نشست منقضی شده؛ دوباره وارد شو',
 DISCONNECTED: 'ارتباط قطع شد؛ دوباره تلاش کن',
 BRIDGE_ERROR: 'ارتباط با اپ برقرار نشد',
 TIMEOUT: 'پاسخی از سرور نیامد',
 EMPTY_RESULT: 'سرور پاسخی نداشت؛ کمی بعد دوباره تلاش کن',
 NETWORK: 'اینترنت وصل نیست',
 OFFLINE: 'اینترنت وصل نیست',
 METHOD_NOT_FOUND: 'این قابلیت روی این نسخه فعال نیست',
 METHOD_NOT_IMPLEMENTED: 'این قابلیت هنوز در سرور پیاده نشده',
 NOT_IMPLEMENTED: 'این بخش هنوز در سرور پیاده نشده',
 INTERNAL_SERVER_ERROR: 'سرور دچار خطای داخلی شد؛ کمی بعد دوباره تلاش کن',
 WALLET_UNAVAILABLE: 'کیف پولت هنوز ساخته نشده',
 CAT_MARKET_UNAVAILABLE: 'بازار در دسترس نیست',
 CAT_USERNAME_NOT_OWNED: 'این نام متعلق به شما نیست',
 CAT_USERNAME_LISTED: 'آگهی فعال دارد؛ اول لغو کنید',
 CAT_SURRENDER_UNAVAILABLE: 'تسلیم این نام در دسترس نیست',
 CAT_USERNAME_COLLECTIBLE: 'این نام دارایی است؛ از «قطع» استفاده کن',
 CAT_USERNAME_ATTACHED: 'این نام به حساب یا کانال وصل است؛ اول قطعش کن',
 CAT_CHANNEL_OWNER_REQUIRED: 'فقط سازندهٔ کانال میتواند نام را وصل کند',
 CAT_CHANNEL_NOT_PUBLIC: 'کانال باید از قبل عمومی با یوزرنیم باشد',
 USERNAMES_TOO_MANY: 'سقف نامهای کلکسیونی این حساب پر است',
 CAT_USERNAME_TAKEBACK_REQUIRED: 'برای وصلکردن، اول نام را با خرید بازگشتی بردار',
 USERNAME_OCCUPIED: 'این نام قبلاً گرفته شده',
 USERNAME_INVALID: 'نام کاربری نامعتبر است',
 CHAT_ADMIN_REQUIRED: 'حق تغییر اطلاعات کانال را ندارید',
 ALREADY_LISTED: 'آگهی فعال دارد',
 LISTING_HAS_BIDS: 'پیشنهاد باز دارد؛ اول تسویه یا پس بگیرید',
 LISTING_IS_AUCTION: 'این آگهی حراج است؛ فقط پیشنهاد بدهید',
 LISTING_NOT_AUCTION: 'این آگهی قیمت ثابت است',
 LISTING_EXPIRED: 'مهلت این حراج گذشته است',
 BID_TOO_LOW: 'پیشنهاد باید از بالاترین پیشنهاد بیشتر باشد',
 BALANCE_TOO_LOW: 'موجودی کافی نیست',
 PEER_WALLET_UNAVAILABLE: 'کیف پول گیرنده هنوز ساخته نشده',
 WALLET_NOT_CREATED: 'کیف پول گیرنده هنوز ساخته نشده',
 USER_WALLET_MISSING: 'کیف پول گیرنده هنوز ساخته نشده',
 CAT_WALLET_NOT_CREATED: 'کیف پول گیرنده هنوز ساخته نشده',
 PEER_ID_INVALID: 'کاربر پیدا نشد',
 NO_BID: 'پیشنهادی برای تسویه نیست',
 CHAT_NOT_MODIFIED: 'تغییری اعمال نشد',
 INPUT_REQUEST_INVALID: 'درخواست نامعتبر است',
 CAT_MARKET_PRICE_BELOW_FLOOR: 'قیمت از کف بازار کمتر است؛ کف فعلی سرور بالاتر از عدد این نسخه است',
 CAT_MARKET_AUCTION_WINDOW_INVALID: 'مدت حراج بیرون از بازه سرور است؛ یک بازه دیگر را امتحان کن',
 CAT_MARKET_KIND_UNSUPPORTED: 'فروش این نوع دارایی هنوز پشتیبانی نمیشود',
 CAT_MARKET_SALE_MODE_INVALID: 'این نوع فروش پشتیبانی نمیشود',
 CAT_MARKET_TIMEOUT: 'پاسخ زنجیره دیر رسید؛ آگهی را دوباره بخوان و اگر تغییر نکرده بود دوباره تلاش کن',
 CAT_MARKET_SELLER_UNAVAILABLE: 'فروشندهٔ این آگهی در دسترس نیست',
 LISTING_NOT_FOUND: 'این آگهی دیگر موجود نیست',
 NOT_OWNER: 'این آیتم مال شما نیست',
 NOT_LISTED: 'این آیتم در بازار نیست',
 AD_NOT_FOUND: 'این تبلیغ پیدا نشد',
 INVITE_CODE_INVALID: 'کد دعوت معتبر نیست',
 INVITE_CODE_NOT_FOUND: 'این کد دعوت پیدا نشد',
 INVITE_CODE_ALREADY_APPLIED: 'قبلاً یک کد دعوت ثبت کردهای',
 INVITE_SELF_CODE: 'نمیتوانی کد خودت را وارد کنی',
 INVITE_UNAVAILABLE: 'دعوت فعلاً در دسترس نیست',
};

export function errorCode(e: any): string {
 if (!e) return '';
 if (typeof e === 'string') return e;
 return String(e.code || e.errorMessage || e.message || '');
}

export function errorText(e: any): string {
 if (!e) return '';
 if (typeof e === 'string') return TEXT[e] || e;
 const code = errorCode(e);
 const wait = /FLOOD_WAIT_(\d+)/.exec(code);
 if (wait) return `کمی صبر کنید: ${wait[1]} ثانیه`;
 if (TEXT[code]) return TEXT[code];
 const message = e.message || e.errorMessage || '';
 return message || TEXT.INTERNAL_SERVER_ERROR;
}

export function isRetryable(e: any): boolean {
 const code = errorCode(e);
 return ['TIMEOUT', 'DISCONNECTED', 'NETWORK', 'OFFLINE', 'INTERNAL_SERVER_ERROR', 'BRIDGE_ERROR'].includes(code);
}

export function isUnsupported(e: any): boolean {
 const code = errorCode(e);
 return ['NOT_IMPLEMENTED', 'METHOD_NOT_IMPLEMENTED', 'METHOD_NOT_FOUND'].includes(code);
}

export function isAuthError(e: any): boolean {
 const code = errorCode(e);
 return code === 'AUTH_REQUIRED' || code === 'AUTH_KEY_UNREGISTERED';
}
