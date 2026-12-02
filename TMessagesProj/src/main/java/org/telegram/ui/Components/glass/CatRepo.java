package org.telegram.ui.Components.glass;

import java.util.List;

/** The only seam between UI and server. Swap CatMock for a TL-backed class later. */
public interface CatRepo {

    interface Cb<T> {
        /** value != null on success, error != null on failure. Always on the UI thread. */
        void done(T value, String error);
    }

    /** Everything the hub tab shows, in one payload. */
    void hub(Cb<CatModels.Hub> cb);

    void games(Cb<List<CatModels.Game>> cb);

    void leaderboard(int period, Cb<CatModels.Leaderboard> cb);

    void invite(Cb<CatModels.Invite> cb);

    void applyInviteCode(String code, Cb<Long> cb);

    void claimMilestone(int milestoneId, Cb<Long> cb);

    void balance(Cb<Long> cb);

    void city(Cb<List<CatModels.District>> cb);

    /** Recent activity for one page; {@code scope} is one of the {@code CatModels.H_*} constants. */
    void history(int scope, Cb<List<CatModels.Activity>> cb);

    void market(CatModels.MarketQuery q, Cb<List<CatModels.Listing>> cb);

    void myItems(Cb<List<CatModels.Listing>> cb);

    /** Bids on one item, newest first. */
    void offers(long listingId, Cb<List<CatModels.Offer>> cb);

    void buy(long listingId, Cb<CatModels.Listing> cb);

    void list(long itemId, long price, Cb<CatModels.Listing> cb);

    void unlist(long listingId, Cb<CatModels.Listing> cb);

    /** Display only — the server decides the real fee. */
    long FEE_PERCENT = 5;

    static CatRepo get() {
        return CatMock.INSTANCE;
    }
}