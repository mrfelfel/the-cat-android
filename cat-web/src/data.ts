/* Static content mirrored from the bundled Cat page (data.js). */

export const FEATURES = {
 market: true, charge: true, games: true, premium: true, stars: true,
 invite: true, board: true, groups: true, near: true, appsBazaar: false,
};

export const PRICES = { tomanPerPoint: 10, pointsPerStar: 100 };

export const HOME_DEFAULT = {
 v: 1,
 sections: [
 { t: 'wallet' },
 {
  t: 'tiles', id: 'qg', items: [
  { route: 'games', label: 'بازیها', icon: 'game' },
  { route: 'board', label: 'برترینها', icon: 'trophy' },
  { route: 'invite', label: 'ماموریتها', icon: 'gift' },
  { route: 'market', label: 'بازار', icon: 'shop' },
  { route: 'services', label: 'شارژ', icon: 'bolt' },
  { route: 'wallet', label: 'کیف پول', icon: 'wallet' },
  ],
 },
 {
  t: 'car', id: 'groups', title: 'برترین گروهها', items: [
  { title: 'irgamers', sub: '۱۲٫۴K عضو', badge: 'رتبه ۱' },
  { title: 'catlovers', sub: '۸٫۱K عضو', badge: 'رتبه ۲' },
  { title: 'namemarket', sub: '۵٫۹K عضو', badge: 'رتبه ۳' },
  { title: 'mafianight', sub: '۴٫۲K عضو', badge: 'رتبه ۴' },
  ],
 },
 {
  t: 'car', id: 'hot', title: 'داغ ترینها', items: [
  { title: '@meow', sub: '+۲۲٪ این هفته', badge: '۱۲ پیشنهاد تازه' },
  { title: '@nova', sub: '+۱۵٪ این هفته', badge: 'حراج داغ' },
  { title: '@pixel', sub: '+۷٪ این هفته', badge: '۳ خرید امروز' },
  ],
 },
 ],
 games: [
 { id: 'dots', title: 'نقطه خط', sub: 'دو نفره یا مقابل ربات', players: '۲ نفر', reward: 40, icon: 'game', badge: 'داغ', on: true },
 { id: 'mafia', title: 'مافیا', sub: 'بازی گروهی با گرداننده خودکار', players: '۸ تا ۱۵ نفر', reward: 120, icon: 'users', badge: 'جدید', on: true },
 { id: 'word', title: 'حدس کلمه', sub: 'کلمه ی مخفی را پیدا کن', players: '۱ نفر', reward: 25, icon: 'text', badge: '', on: true },
 { id: 'speed', title: 'مسابقه سرعت', sub: 'سریع ترین پاسخ برنده است', players: '۲ تا ۶ نفر', reward: 60, icon: 'bolt', badge: '', on: true },
 ],
 charge: [
 { id: 'mci', title: 'خرید شارژ', sub: 'همراه اول · ایرانسل · رایتل', icon: 'bolt', on: true },
 { id: 'net', title: 'بسته اینترنت', sub: 'روزانه · هفتگی · ماهانه', icon: 'bolt', on: true },
 { id: 'bill', title: 'پرداخت قبض', sub: 'برق · گاز · آب', icon: 'tag', on: true },
 { id: 'ins', title: 'بیمه ی موبایل', sub: 'پوشش سرقت و آسیب', icon: 'lock', on: true },
 ],
};

export const PREM = [
 ['پرمیوم ۱ ماهه', 'تمهای ویژه · حذف تبلیغات', 450000],
 ['پرمیوم ۶ ماهه', '۲۰٪ صرفه جویی', 2150000],
 ['پرمیوم ۱۲ ماهه', '۳۵٪ صرفه جویی', 3500000],
];

export const STARP = [
 ['۱۰۰ ستاره', 'هدیه ی شروع', 99000, 100],
 ['۵۰۰ ستاره', 'محبوب ترین', 450000, 500],
 ['۲۰۰۰ ستاره', 'برای حرفه ایها', 1650000, 2000],
];

export const INVITE = {
 code: 'CAT7K2M9',
 link: 'cr0.ir/?start=CAT7K2M9',
 milestones: [[1, 300], [3, 800], [5, 1500], [10, 5000]],
 friends: [['@mina', 1, 500], ['@amir', 1, 500], ['@kiyan', 1, 500], ['@nia', 0, 0]],
 active: 3,
};

export const KIND_LABEL: Record<number, string> = {
 0: 'همه', 1: 'نام کاربری', 2: 'نام', 3: 'شماره',
};

export const STATE_LABEL: Record<number, string> = {
 0: 'برای فروش', 1: 'فروختهشده', 2: 'لغوشده', 3: 'منقضی', 4: 'مالکیت شما',
};

export const SORTS = ['جدیدترین', 'ارزانترین', 'گرانترین', 'کوتاه ترین'];

export function fa(n: number | string): string {
 return String(n ?? 0).replace(/\d/g, (d) => '۰۱۲۳۴۵۶۷۸۹'[Number(d)]);
}

/** Parses a user-typed amount: Persian/Arabic digits, separators, spaces. */
export function parseNum(value: unknown): number {
 const s = String(value ?? '')
 .replace(/[۰-۹]/g, (d) => String('۰۱۲۳۴۵۶۷۸۹'.indexOf(d)))
 .replace(/[٠-٩]/g, (d) => String('٠١٢٣٤٥٦٧٨٩'.indexOf(d)))
 // Persian/Arabic decimal separator becomes a dot; thousands separators and
 // spaces are dropped. Without this, the placeholder «۱٫۵» parsed as NaN.
 .replace(/٫/g, '.')
 .replace(/[٬،,\s'’]/g, '');
 const n = Number(s);
 return Number.isFinite(n) ? n : NaN;
}

/**
 * Exact integer parse for amounts that arrive as digits.
 *
 * Every balance and price here is a nanoton count, and those run past 2^53:
 * `Number("931882246082529252")` is `…529300`, so a page that read a balance
 * through Number() displayed a different number than the wallet held, and a
 * `toLocaleString` on the rounded float printed it with invented trailing
 * digits. BigInt keeps every digit the server sent.
 */
export function nanoOf(v: unknown): bigint {
 const s = String(v ?? '').trim();
 const digits = s.replace(/[^0-9-]/g, '');
 if (!digits || digits === '-') return 0n;
 try { return BigInt(digits); } catch { return 0n; }
}

/** Whole Tomo in a nanoton count, exact (truncating, matching tomo()). */
export function nanoToTomo(v: unknown): bigint {
 const n = nanoOf(v);
 // Truncate toward zero the way Math.trunc did.
 return n / 1000000000n;
}

/**
 * Order two nanoton amounts.
 *
 * Bid amounts are nanoton counts and every realistic one is past 2^53, where
 * `Number()` stops being exact: `Number("931882246082529252")` and
 * `Number("931882246082529251")` are the same double. Sorting the offer list
 * with `Number(b.amount) - Number(a.amount)` therefore left equal-looking
 * entries in whatever order the server sent, which is why the bidder list did
 * not match the price it was supposedly ranked by.
 */
export function cmpAmount(a: unknown, b: unknown): number {
 const x = nanoOf(a);
 const y = nanoOf(b);
 return x === y ? 0 : x < y ? -1 : 1;
}

/** Whether an amount is non-zero, exactly: the `x > 0` guard without Number(). */
export function positive(v: unknown): boolean {
  return nanoOf(v) > 0n;
}

/**
 * Whole Tomo typed by the user → nanoton count, exact.
 *
 * `Math.round(tomo * 1e9)` in a double loses a nanoton or more once the
 * product passes 2^53, and the value that ends up on the wire is the one the
 * server escrows — so a bid could differ from the number on the sheet.
 * Fractional Tomo is accepted (up to three decimals, which is one nanoton).
 */
export function tomoToNano(tomoAmount: number | string): bigint {
 const s = String(tomoAmount ?? '').trim().replace(/[۰-۹]/g, (d) => String('۰۱۲۳۴۵۶۷۸۹'.indexOf(d)));
 if (!/^\d+(\.\d+)?$/.test(s)) return 0n;
 const [whole, frac = ''] = s.split('.');
 const fraction = (frac + '000000000').slice(0, 9);
 return BigInt(whole) * 1000000000n + BigInt(fraction);
}

/** A nanoton count in whole Tomo, as the decimal string an input shows. */
export function nanoToTomoString(v: unknown): string {
 const n = nanoOf(v);
 return n === 0n ? '' : String(n / 1000000000n);
}

export function toman(n: number | string | bigint): string {
 // Amounts in Toman can themselves exceed 2^53 once they are nanoton-derived,
 // so format the exact integer and only group the digits.
 const s = typeof n === 'bigint' ? n.toString() : String(n ?? 0).trim();
 const exact = /^-?\d+$/.test(s) ? s : String(Math.round(Number(s) || 0));
 return fa(exact.replace(/\B(?=(\d{3})+(?!\d))/g, ','));
}

/** 1 Tomo = 1 Toman for now; one constant so a future rate change is one edit. */
export const TOMAN_PER_TOMO = 1;

/** Nanoton → Toman amount, formatted for the secondary line under Tomo values. */
export function tomanOf(nanoton: number | string | bigint): string {
 // Exact integer math: (nanoton / 1e9) * rate, rounded the way the old float
 // path did but without ever leaving integer arithmetic.
 const n = nanoOf(nanoton);
 const rate = Number(TOMAN_PER_TOMO);
 const exact = rate === 1 ? n / 1000000000n : BigInt(Math.round(Number(n) / 1e9 * rate));
 return toman(exact);
}

/** Server image field → usable src.
 * Absolute URLs pass through; a relative path is resolved against the
 * document's `assetsBase` (the page itself runs from file://, so a bare
 * relative path would otherwise point into the APK). */
export function mediaUrl(src: unknown, base?: unknown): string {
 const s = String(src ?? '').trim();
 if (!s) return '';
 if (/^(https?:|data:|file:)/i.test(s)) return s;
 const b = String(base ?? '').trim();
 if (!b) return '';
 return b.replace(/\/+$/, '') + '/' + s.replace(/^\/+/, '');
}

/** Nanoton → Tomo, matching the bundled page's formatting, exactly. */
export function tomo(n: number | string | bigint): string {
 const v = nanoOf(n);
 if (v === 0n) return '۰';
 const negative = v < 0n;
 const abs = negative ? -v : v;
 const whole = abs / 1000000000n;
 // Three decimals, rounded half-up, matching the old Math.round((v%1e9)/1e6).
 const frac = (abs % 1000000000n + 500000n) / 1000000n;
 const fracStr = frac >= 1000n ? '' : String(frac).padStart(3, '0').replace(/0+$/, '');
 const body = fracStr ? whole + '.' + fracStr : String(whole);
 return fa((negative ? '-' : '') + body);
}
