package org.telegram.ui.Components.glass;

import static org.telegram.ui.Components.glass.CatModels.CAT_GROUP;
import static org.telegram.ui.Components.glass.CatModels.CAT_MAKER;
import static org.telegram.ui.Components.glass.CatModels.CAT_SOLO;
import static org.telegram.ui.Components.glass.CatModels.KIND_COLLECTIBLE;
import static org.telegram.ui.Components.glass.CatModels.KIND_NUMBER;
import static org.telegram.ui.Components.glass.CatModels.KIND_USERNAME;
import static org.telegram.ui.Components.glass.CatModels.ST_AUCTION;
import static org.telegram.ui.Components.glass.CatModels.ST_FOR_SALE;
import static org.telegram.ui.Components.glass.CatModels.ST_OWNED;
import static org.telegram.ui.Components.glass.CatModels.SORT_PRICE_ASC;
import static org.telegram.ui.Components.glass.CatModels.SORT_PRICE_DESC;
import static org.telegram.ui.Components.glass.CatModels.SORT_SHORTEST;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;

import java.util.ArrayList;
import java.util.List;

/** In-memory stand-in for the Cat server. Development only. */
final class CatMock implements CatRepo {

    static final CatMock INSTANCE = new CatMock();

    private static final long LAT = 350;

    private long balance = 48_200;
    private long stars = 12_480;
    private long tomo = 3_240;
    private final List<CatModels.Listing> market = new ArrayList<>();
    private final List<CatModels.Listing> mine = new ArrayList<>();
    private final CatModels.Invite invite;
    private final java.util.Map<Integer, List<CatModels.Activity>> history = new java.util.HashMap<>();

    private static List<CatModels.Activity> list(CatModels.Activity... items) {
        final List<CatModels.Activity> out = new ArrayList<>();
        java.util.Collections.addAll(out, items);
        return out;
    }

    /**
     * A plausible price series ending at {@code end}. Seeded from the item id so
     * the same listing always draws the same chart — a chart that reshuffles on
     * every open reads as noise, not history.
     */
    private static long[] series(long seed, long end, int points) {
        final java.util.Random r = new java.util.Random(seed);
        final long[] out = new long[points];
        long v = Math.max(100, Math.round(end * 0.55f));
        for (int i = 0; i < points; i++) {
            // Drift upward toward the final price, with bounded noise.
            final long target = end;
            v += (target - v) / Math.max(1, points - i) + (long) ((r.nextDouble() - 0.45) * end * 0.10);
            v = Math.max(50, v);
            out[i] = v;
        }
        out[points - 1] = end;
        return out;
    }

    private CatMock() {
        final long now = System.currentTimeMillis();

        // Three kinds, deliberately mixed together: the kind chips are what
        // separate them, so the unfiltered list has to contain all three.
        final String[] usernames = {"cat", "meow", "kitty", "paws", "whisker",
                "nova", "luna", "pixel", "tiger", "shadow"};
        for (int i = 0; i < usernames.length; i++) {
            final String n = usernames[i];
            final long price = Math.max(900, 90_000 / (n.length() * n.length()) * 3);
            market.add(new CatModels.Listing(100 + i, 1000 + i, n, KIND_USERNAME,
                    i % 4 == 0 ? ST_AUCTION : ST_FOR_SALE,
                    price,
                    i % 4 == 0 ? now + (2 + i) * 3_600_000L + i * 7 * 60_000L : 0,
                    "user" + i, 50 + i, now - (i + 1) * 86_400_000L,
                    series(100 + i, price, 14)));
        }

        final String[] numbers = {"1024", "777", "0912", "4242", "10001", "9090"};
        for (int i = 0; i < numbers.length; i++) {
            market.add(new CatModels.Listing(200 + i, 3000 + i, numbers[i], KIND_NUMBER,
                    i == 0 ? ST_AUCTION : ST_FOR_SALE,
                    Math.max(1_200, 60_000 / numbers[i].length()),
                    i == 0 ? now + 5 * 3_600_000L + 41 * 60_000L : 0,
                    "num" + i, 60 + i, now - (i + 2) * 86_400_000L,
                    series(200 + i, Math.max(1_200, 60_000 / numbers[i].length()), 12)));
        }

        final String[] nfts = {"Cat Koopa #7", "Ghost Kitten #12", "Neon Whisker #3", "Moon Cat #21"};
        for (int i = 0; i < nfts.length; i++) {
            market.add(new CatModels.Listing(300 + i, 4000 + i, nfts[i], KIND_COLLECTIBLE,
                    i == 2 ? ST_AUCTION : ST_FOR_SALE,
                    8_000 + i * 3_500,
                    i == 2 ? now + 9 * 3_600_000L : 0,
                    "nft" + i, 70 + i, now - (i + 3) * 86_400_000L,
                    series(300 + i, 8_000 + i * 3_500, 16)));
        }

        mine.add(new CatModels.Listing(0, 2001, "catroom", KIND_USERNAME, ST_OWNED, 0, 0,
                "me", 1, now - 40L * 86_400_000L, new long[]{1_500}));
        mine.add(new CatModels.Listing(0, 2002, "zeytoon", KIND_USERNAME, ST_OWNED, 0, 0,
                "me", 1, now - 18L * 86_400_000L, new long[]{900, 1_200}));
        mine.add(new CatModels.Listing(0, 3001, "777", KIND_NUMBER, ST_OWNED, 0, 0,
                "me", 1, now - 9L * 86_400_000L, new long[]{2_400}));
        mine.add(new CatModels.Listing(0, 4001, "Moon Cat #21", KIND_COLLECTIBLE, ST_OWNED, 0, 0,
                "me", 1, now - 3L * 86_400_000L, new long[]{7_000}));

        final long now2 = now;
        history.put(CatModels.H_GAMES, list(
                new CatModels.Activity("حدس کلمه", "بردی · +۲۵", 25, now2 - 40 * 60_000L),
                new CatModels.Activity("مافیا", "باخت", 0, now2 - 5 * 3_600_000L),
                new CatModels.Activity("مسابقه سرعت", "بردی · +۶۰", 60, now2 - 26 * 3_600_000L),
                new CatModels.Activity("نقطه‌خط", "باخت", 0, now2 - 2 * 86_400_000L)));
        history.put(CatModels.H_MARKET, list(
                new CatModels.Activity("خرید @zeytoon", "۹۰۰ تومو", -900, now2 - 3 * 3_600_000L),
                new CatModels.Activity("فروش @catroom", "۱٫۵۰۰ تومو", 1_500, now2 - 30 * 3_600_000L),
                new CatModels.Activity("خرید Moon Cat #21", "۷٫۰۰۰ تومو", -7_000, now2 - 3 * 86_400_000L)));
        history.put(CatModels.H_LEADERBOARD, list(
                new CatModels.Activity("رتبه ۵۷", "از ۷۲ بالا آمدی", 0, now2 - 6 * 3_600_000L),
                new CatModels.Activity("رتبه ۷۲", "هفته‌ی قبل", 0, now2 - 7 * 86_400_000L),
                new CatModels.Activity("رتبه ۹۰", "دو هفته پیش", 0, now2 - 14 * 86_400_000L)));
        history.put(CatModels.H_INVITE, list(
                new CatModels.Activity("علی", "دوست پیوست · +۵۰۰", 500, now2 - 2 * 86_400_000L),
                new CatModels.Activity("سارا", "دوست پیوست · +۵۰۰", 500, now2 - 5 * 86_400_000L),
                new CatModels.Activity("مهدی", "دوست پیوست · +۵۰۰", 500, now2 - 7 * 86_400_000L),
                new CatModels.Activity("نشان ۱ دوست", "دریافت شد", 300, now2 - 8 * 86_400_000L)));
        history.put(CatModels.H_CITY, list(
                new CatModels.Activity("میدان کت", "ساخته شد", 0, now2 - 4 * 86_400_000L),
                new CatModels.Activity("بازار", "ساخته شد", 0, now2 - 9 * 86_400_000L),
                new CatModels.Activity("بندر", "ساخت شروع شد", -400, now2 - 36 * 3_600_000L)));

        final List<CatModels.Invitee> fr = new ArrayList<>();
        fr.add(new CatModels.Invitee(1, "علی", true, 500, "۲ روز پیش"));
        fr.add(new CatModels.Invitee(2, "سارا", true, 500, "۵ روز پیش"));
        fr.add(new CatModels.Invitee(3, "مهدی", true, 500, "هفته پیش"));
        fr.add(new CatModels.Invitee(4, "نیلوفر", false, 0, "دعوت شده"));

        final List<CatModels.Milestone> ms = new ArrayList<>();
        ms.add(new CatModels.Milestone(1, 1, 300, true));
        ms.add(new CatModels.Milestone(2, 3, 800, false));
        ms.add(new CatModels.Milestone(3, 5, 1500, false));
        ms.add(new CatModels.Milestone(4, 10, 5000, false));

        invite = new CatModels.Invite("CAT7K2M9", "t.me/thecat_bot?start=CAT7K2M9",
                500, 200, fr, ms, false);
    }

    private <T> void reply(Cb<T> cb, T v) {
        AndroidUtilities.runOnUIThread(() -> cb.done(v, null), LAT);
    }

    private <T> void fail(Cb<T> cb, String e) {
        AndroidUtilities.runOnUIThread(() -> cb.done(null, e), LAT);
    }

    @Override
    public void offers(long listingId, Cb<List<CatModels.Offer>> cb) {
        final long now = System.currentTimeMillis();
        // Every item gets the same shape of bid history — enough to judge the
        // detail page without inventing a different story per listing.
        final List<CatModels.Offer> out = new ArrayList<>();
        out.add(new CatModels.Offer(0, "me", 3_600, now - 12 * 60_000L, true));
        out.add(new CatModels.Offer(11, "سارا", 3_400, now - 2 * 3_600_000L, false));
        out.add(new CatModels.Offer(12, "مهدی", 3_100, now - 9 * 3_600_000L, false));
        out.add(new CatModels.Offer(13, "نیلوفر", 2_800, now - 26 * 3_600_000L, false));
        reply(cb, out);
    }

    @Override
    public void history(int scope, Cb<List<CatModels.Activity>> cb) {
        final List<CatModels.Activity> out = history.get(scope);
        reply(cb, out == null ? new ArrayList<>() : new ArrayList<>(out));
    }

    @Override
    public void hub(Cb<CatModels.Hub> cb) {
        reply(cb, new CatModels.Hub(
                new CatModels.Wallet(stars, tomo), 8_400, 12_000, 21,
                new CatModels.Mission(market.size())));
    }

    @Override
    public void city(Cb<List<CatModels.District>> cb) {
        final List<CatModels.District> out = new ArrayList<>();
        out.add(new CatModels.District(1, "میدان کت", "مرکز شهر، ساخته شده",
                CatModels.D_BUILT, 100, 0, CatIcons.CITY_SQUARE));
        out.add(new CatModels.District(2, "بازار", "محل معامله‌ی آیتم‌ها",
                CatModels.D_BUILT, 100, 0, CatIcons.CITY_MARKET));
        out.add(new CatModels.District(3, "بندر", "در حال ساخت",
                CatModels.D_BUILDABLE, 45, 1_200, CatIcons.CITY_HARBOR));
        out.add(new CatModels.District(4, "برج", "برای باز شدن به سطح ۲۵ نیاز است",
                CatModels.D_LOCKED, 0, 4_000, CatIcons.CITY_TOWER));
        reply(cb, out);
    }

    @Override
    public void games(Cb<List<CatModels.Game>> cb) {
        final List<CatModels.Game> g = new ArrayList<>();
        g.add(new CatModels.Game(1, CAT_MAKER, "نقطه‌خط", "دو نفره یا مقابل ربات", "۲ نفر", 40,
                0xFF3D8BFF, CatIcons.GAMES, false, true, null, "https://example.com/dots"));
        g.add(new CatModels.Game(2, CAT_GROUP, "مافیا", "بازی گروهی با گرداننده خودکار", "۸ تا ۱۵ نفر", 120,
                0xFF9B5CFF, CatIcons.GAMES, true, false, "catmafia_bot", null));
        g.add(new CatModels.Game(3, CAT_SOLO, "حدس کلمه", "کلمه‌ی مخفی را پیدا کن", "۱ نفر", 25,
                0xFF00E5A0, CatIcons.GAMES, false, false, null, "https://example.com/word"));
        g.add(new CatModels.Game(4, CAT_GROUP, "مسابقه سرعت", "سریع‌ترین پاسخ برنده است", "۲ تا ۶ نفر", 60,
                0xFFFFA426, CatIcons.GAMES, false, false, "catquiz_bot", null));
        reply(cb, g);
    }

    @Override
    public void leaderboard(int period, Cb<CatModels.Leaderboard> cb) {
        final String[] n = {"سارا", "علی", "مهدی", "نیلوفر", "رضا", "مینا", "امیر", "هانیه", "کیان", "پریسا", "بهنام", "ستاره"};
        final List<CatModels.RankEntry> list = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            list.add(new CatModels.RankEntry(100 + i,
                    n[i % n.length] + (i >= n.length ? " " + (i / n.length + 1) : ""),
                    i + 1, 98_000 - i * 2_100L - period * 900L, 30 - i / 2, false));
        }
        final CatModels.RankEntry me = new CatModels.RankEntry(1, "شما", 57, 11_340, 21, true);
        reply(cb, new CatModels.Leaderboard(list, me, 420));
    }

    @Override
    public void invite(Cb<CatModels.Invite> cb) {
        reply(cb, invite);
    }

    @Override
    public void applyInviteCode(String code, Cb<Long> cb) {
        if (invite.codeApplied) {
            fail(cb, "already");
            return;
        }
        if (code != null && code.equalsIgnoreCase(invite.code)) {
            fail(cb, "own");
            return;
        }
        invite.codeApplied = true;
        balance += invite.joinBonus;
        reply(cb, invite.joinBonus);
    }

    @Override
    public void claimMilestone(int id, Cb<Long> cb) {
        for (CatModels.Milestone m : invite.milestones) {
            if (m.id == id && !m.claimed && invite.activeCount() >= m.friends) {
                m.claimed = true;
                balance += m.reward;
                reply(cb, m.reward);
                return;
            }
        }
        fail(cb, "not_available");
    }

    @Override
    public void balance(Cb<Long> cb) {
        reply(cb, balance);
    }

    @Override
    public void market(CatModels.MarketQuery q, Cb<List<CatModels.Listing>> cb) {
        final List<CatModels.Listing> out = new ArrayList<>();
        for (CatModels.Listing l : market) {
            if (!l.isListed()) continue;
            if (q.kind != CatModels.KIND_ANY && l.kind != q.kind) continue;
            if (!q.text.isEmpty() && !l.username.contains(q.text.toLowerCase())) continue;
            out.add(l);
        }
        out.sort((a, b) -> {
            switch (q.sort) {
                case SORT_PRICE_ASC:
                    return Long.compare(a.price, b.price);
                case SORT_PRICE_DESC:
                    return Long.compare(b.price, a.price);
                case SORT_SHORTEST:
                    return Integer.compare(a.username.length(), b.username.length());
                default:
                    return Long.compare(b.id, a.id);
            }
        });
        reply(cb, out);
    }

    @Override
    public void myItems(Cb<List<CatModels.Listing>> cb) {
        reply(cb, new ArrayList<>(mine));
    }

    @Override
    public void buy(long listingId, Cb<CatModels.Listing> cb) {
        for (CatModels.Listing l : market) {
            if (l.id == listingId && l.isListed()) {
                if (balance < l.price) {
                    fail(cb, "balance");
                    return;
                }
                balance -= l.price;
                market.remove(l);
                l.status = ST_OWNED;
                mine.add(0, l);
                reply(cb, l);
                return;
            }
        }
        fail(cb, "gone");
    }

    @Override
    public void list(long itemId, long price, Cb<CatModels.Listing> cb) {
        for (CatModels.Listing l : mine) {
            if (l.itemId == itemId && l.status == ST_OWNED) {
                l.status = ST_FOR_SALE;
                l.price = price;
                reply(cb, l);
                return;
            }
        }
        fail(cb, "not_owned");
    }

    @Override
    public void unlist(long listingId, Cb<CatModels.Listing> cb) {
        for (CatModels.Listing l : mine) {
            if (l.isListed()) {
                l.status = ST_OWNED;
                reply(cb, l);
                return;
            }
        }
        fail(cb, "not_listed");
    }
}