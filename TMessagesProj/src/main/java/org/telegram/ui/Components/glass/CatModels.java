package org.telegram.ui.Components.glass;

import java.util.List;

/** Data shapes for the Cat hub's inner pages. Plain holders; no framework types. */
public final class CatModels {
    private CatModels() {}

    // ---- wallet ----

    /**
     * Two currencies, kept apart on purpose: Stars are the app's own currency and
     * are spent inside The Cat; Tomo is the display name for TON/Gram and is what
     * Vibe Market prices in. The balance strip never mixes them.
     */
    public static final class Wallet {
        public final long stars, tomo;

        public Wallet(long stars, long tomo) {
            this.stars = stars;
            this.tomo = tomo;
        }
    }

    // ---- hub ----

    /** The single call the hub makes: everything the tab shows, in one payload. */
    public static final class Hub {
        public final Wallet wallet;
        public final long score, nextLevel;
        public final int level;
        public final Mission mission;

        public Hub(Wallet wallet, long score, long nextLevel, int level, Mission mission) {
            this.wallet = wallet;
            this.score = score;
            this.nextLevel = nextLevel;
            this.level = level;
            this.mission = mission;
        }

        /** 0..1 toward the next level, clamped for a completed bar. */
        public float progress() {
            if (nextLevel <= 0 || score >= nextLevel) {
                return 1f;
            }
            return Math.max(0f, Math.min(1f, score / (float) nextLevel));
        }
    }

    /** The one thing the hub wants the user to do: open Vibe Market. */
    /**
     * The one thing the hub wants the user to do: open Vibe Market.
     *
     * <p>Carries a count and nothing else. The wording lives in the resources:
     * a server-supplied label would arrive in whatever language the server
     * happens to use and could not be translated here.
     */
    public static final class Mission {
        public final int listings;

        public Mission(int listings) {
            this.listings = listings;
        }
    }

    // ---- games ----
    public static final int CAT_ALL = 0, CAT_GROUP = 1, CAT_SOLO = 2, CAT_MAKER = 3;

    public static final class Game {
        public final int id, category, accent, icon, reward;
        public final String title, sub, players, bot, url;
        public final boolean isNew, hot;

        public Game(int id, int category, String title, String sub, String players, int reward,
                    int accent, int icon, boolean isNew, boolean hot, String bot, String url) {
            this.id = id;
            this.category = category;
            this.title = title;
            this.sub = sub;
            this.players = players;
            this.reward = reward;
            this.accent = accent;
            this.icon = icon;
            this.isNew = isNew;
            this.hot = hot;
            this.bot = bot;
            this.url = url;
        }
    }

    // ---- leaderboard ----
    public static final int PERIOD_WEEK = 0, PERIOD_MONTH = 1, PERIOD_ALL = 2;

    public static final class RankEntry {
        public final long userId, score;
        public final String name;
        public final int rank, level;
        public final boolean me;

        public RankEntry(long userId, String name, int rank, long score, int level, boolean me) {
            this.userId = userId;
            this.name = name;
            this.rank = rank;
            this.score = score;
            this.level = level;
            this.me = me;
        }
    }

    public static final class Leaderboard {
        public final List<RankEntry> entries;
        public final RankEntry me;
        public final long toNextRank;

        public Leaderboard(List<RankEntry> entries, RankEntry me, long toNextRank) {
            this.entries = entries;
            this.me = me;
            this.toNextRank = toNextRank;
        }
    }

    // ---- invite ----
    public static final class Invitee {
        public final long userId, earned;
        public final String name, when;
        public final boolean active;

        public Invitee(long userId, String name, boolean active, long earned, String when) {
            this.userId = userId;
            this.name = name;
            this.active = active;
            this.earned = earned;
            this.when = when;
        }
    }

    public static final class Milestone {
        public final int id, friends;
        public final long reward;
        public boolean claimed;

        public Milestone(int id, int friends, long reward, boolean claimed) {
            this.id = id;
            this.friends = friends;
            this.reward = reward;
            this.claimed = claimed;
        }
    }

    public static final class Invite {
        public final String code, link;
        public final long perFriend, joinBonus;
        public final List<Invitee> friends;
        public final List<Milestone> milestones;
        public boolean codeApplied;

        public Invite(String code, String link, long perFriend, long joinBonus,
                      List<Invitee> friends, List<Milestone> milestones, boolean codeApplied) {
            this.code = code;
            this.link = link;
            this.perFriend = perFriend;
            this.joinBonus = joinBonus;
            this.friends = friends;
            this.milestones = milestones;
            this.codeApplied = codeApplied;
        }

        public int activeCount() {
            int n = 0;
            for (Invitee i : friends) {
                if (i.active) n++;
            }
            return n;
        }

        public long earned() {
            long s = 0;
            for (Invitee i : friends) s += i.earned;
            return s;
        }
    }

    // ---- market ----
    /**
     * What is being sold. Three kinds: usernames, virtual numbers and gifts
     * (the collectibles). The word "NFT" is deliberately absent from the UI —
     * these are collectibles, and the app calls them that everywhere.
     */
    public static final int KIND_ANY = -1, KIND_USERNAME = 0, KIND_NUMBER = 1, KIND_COLLECTIBLE = 2;

    /** An offer on one item: who made it, how much, and when. */
    public static final class Offer {
        public final long userId, amount, whenMs;
        public final String name;
        public final boolean me;

        public Offer(long userId, String name, long amount, long whenMs, boolean me) {
            this.userId = userId;
            this.name = name;
            this.amount = amount;
            this.whenMs = whenMs;
            this.me = me;
        }
    }
    public static final int ST_FOR_SALE = 0, ST_AUCTION = 1, ST_OWNED = 2, ST_SOLD = 3;
    public static final int SORT_NEW = 0, SORT_PRICE_ASC = 1, SORT_PRICE_DESC = 2, SORT_SHORTEST = 3;

    public static final class Listing {
        public final long id, itemId;
        public final String username;
        public final int kind;
        public final long[] history;
        public final String owner;
        /** The owner's id, so the detail page can show their real avatar. */
        public final long ownerId;
        /** When the item was put on the market; 0 when unknown. */
        public final long listedAtMs;
        public int status;
        public long price;
        public long auctionEndsMs;

        public Listing(long id, long itemId, String username, int kind, int status, long price,
                       long auctionEndsMs, String owner, long[] history) {
            this(id, itemId, username, kind, status, price, auctionEndsMs, owner, 0, 0, history);
        }

        public Listing(long id, long itemId, String username, int kind, int status, long price,
                       long auctionEndsMs, String owner, long ownerId, long listedAtMs,
                       long[] history) {
            this.id = id;
            this.itemId = itemId;
            this.username = username;
            this.kind = kind;
            this.status = status;
            this.price = price;
            this.auctionEndsMs = auctionEndsMs;
            this.owner = owner;
            this.ownerId = ownerId;
            this.listedAtMs = listedAtMs;
            this.history = history == null ? new long[0] : history;
        }

        public boolean isListed() {
            return status == ST_FOR_SALE || status == ST_AUCTION;
        }
    }

    public static final class MarketQuery {
        public final String text;
        public final int kind, sort;

        public MarketQuery(String text, int kind, int sort) {
            this.text = text == null ? "" : text;
            this.kind = kind;
            this.sort = sort;
        }
    }

    // ---- history ----
    /** Which page a history feed belongs to. */
    public static final int H_GAMES = 0, H_MARKET = 1, H_LEADERBOARD = 2, H_INVITE = 3, H_CITY = 4;

    /**
     * One line of a page's history. Carries a timestamp rather than a formatted
     * "2 days ago": the wording is the UI's job, so it stays in the user's
     * language no matter where the data came from.
     */
    public static final class Activity {
        public final long whenMs, delta;
        public final String title, sub;

        public Activity(String title, String sub, long delta, long whenMs) {
            this.title = title;
            this.sub = sub;
            this.delta = delta;
            this.whenMs = whenMs;
        }
    }

    // ---- virtual city ----
    public static final int D_LOCKED = 0, D_BUILDABLE = 1, D_BUILT = 2;

    public static final class District {
        public final int id, state, progress, icon;
        public final String name, sub;
        public final long cost;

        public District(int id, String name, String sub, int state, int progress,
                        long cost, int icon) {
            this.id = id;
            this.name = name;
            this.sub = sub;
            this.state = state;
            this.progress = progress;
            this.cost = cost;
            this.icon = icon;
        }
    }

    // Rarity by length: the shorter, the rarer.
    public static final int[] RARITY_COLOR = {0xFFFFC857, 0xFFFF4FD8, 0xFFB44BFF, 0xFF3D8BFF, 0xFF8A90C8};

    public static int rarityOf(String username) {
        final int n = username == null ? 0 : username.length();
        if (n <= 3) return 0;
        if (n == 4) return 1;
        if (n == 5) return 2;
        if (n <= 7) return 3;
        return 4;
    }
}