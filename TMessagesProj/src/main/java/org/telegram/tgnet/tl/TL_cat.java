package org.telegram.tgnet.tl;

import org.telegram.tgnet.InputSerializedData;
import org.telegram.tgnet.OutputSerializedData;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;

import java.util.ArrayList;

/**
 * The Cat server's own surface: home config, the username market, the wallet,
 * leaderboards, ads and the paid services catalog. Constructors live in the
 * 0xCB01xxxx block so they never collide with upstream TL.
 *
 * <p>This file mirrors {@code td/_schema/cat.tl} field for field, in order.
 * Change both together.
 */
public class TL_cat {

    private TL_cat() {
    }

    // ---- constructors (the server implements these numbers) ----
    public static final int CONSTRUCTOR_getHomeConfig      = 0xCB010001;
    public static final int CONSTRUCTOR_homeConfig         = 0xCB010002;
    public static final int CONSTRUCTOR_getMarketList      = 0xCB010011;
    public static final int CONSTRUCTOR_marketListings     = 0xCB010012;
    public static final int CONSTRUCTOR_marketListing      = 0xCB010013;
    public static final int CONSTRUCTOR_getMarketListing   = 0xCB010014;
    public static final int CONSTRUCTOR_marketOffer        = 0xCB010015;
    public static final int CONSTRUCTOR_buyMarketItem      = 0xCB010021;
    public static final int CONSTRUCTOR_bidMarketItem      = 0xCB010022;
    public static final int CONSTRUCTOR_withdrawBid        = 0xCB010023;
    public static final int CONSTRUCTOR_sellMarketItem     = 0xCB010024;
    public static final int CONSTRUCTOR_cancelMarketItem   = 0xCB010025;
    public static final int CONSTRUCTOR_getMyMarketItems   = 0xCB010026;
    public static final int CONSTRUCTOR_getServicesCatalog = 0xCB010031;
    public static final int CONSTRUCTOR_servicesCatalog    = 0xCB010032;
    public static final int CONSTRUCTOR_createCheckout     = 0xCB010033;
    public static final int CONSTRUCTOR_checkout           = 0xCB010034;
    public static final int CONSTRUCTOR_serviceItem        = 0xCB010035;
    public static final int CONSTRUCTOR_tomoTransferPayload = 0xCB010041;
    public static final int CONSTRUCTOR_leaderboardEntry   = 0xCB010042;
    public static final int CONSTRUCTOR_leaderboard        = 0xCB010043;
    public static final int CONSTRUCTOR_appProfile         = 0xCB010044;
    public static final int CONSTRUCTOR_serviceCall        = 0xCB010045;
    public static final int CONSTRUCTOR_wallet             = 0xCB010046;
    public static final int CONSTRUCTOR_ad                 = 0xCB010047;
    public static final int CONSTRUCTOR_ads                = 0xCB010048;
    public static final int CONSTRUCTOR_marketUpdate       = 0xCB010049;
    public static final int CONSTRUCTOR_getLeaderboard     = 0xCB010051;
    public static final int CONSTRUCTOR_getAppProfile      = 0xCB010052;
    public static final int CONSTRUCTOR_callService        = 0xCB010053;
    public static final int CONSTRUCTOR_surrenderUsername  = 0xCB010054;
    public static final int CONSTRUCTOR_getWallet          = 0xCB010055;
    public static final int CONSTRUCTOR_getAds             = 0xCB010056;
    public static final int CONSTRUCTOR_getMyAds           = 0xCB010057;
    public static final int CONSTRUCTOR_buyAd              = 0xCB010058;
    public static final int CONSTRUCTOR_cancelAd           = 0xCB010059;
    public static final int CONSTRUCTOR_marketListing2     = 0xCB01005A;
    public static final int CONSTRUCTOR_acceptBid          = 0xCB01005B;
    public static final int CONSTRUCTOR_myUsernameEntry    = 0xCB01005C;
    public static final int CONSTRUCTOR_myUsernames        = 0xCB01005D;
    public static final int CONSTRUCTOR_getMyUsernames     = 0xCB01005E;
    public static final int CONSTRUCTOR_attachUsername     = 0xCB01005F;
    public static final int CONSTRUCTOR_myUsernameEntry2   = 0xCB010060;
    public static final int CONSTRUCTOR_attachTarget       = 0xCB010061;
    public static final int CONSTRUCTOR_attachTargets      = 0xCB010062;
    public static final int CONSTRUCTOR_getAttachTargets   = 0xCB010063;
    public static final int CONSTRUCTOR_detachUsername     = 0xCB010064;
    public static final int CONSTRUCTOR_takebackQuote      = 0xCB010065;
    public static final int CONSTRUCTOR_getTakebackQuote   = 0xCB010066;
    public static final int CONSTRUCTOR_takebackUsername   = 0xCB010067;
    public static final int CONSTRUCTOR_tomoFeeQuote       = 0xCB010073;
    public static final int CONSTRUCTOR_getTomoFeeQuote    = 0xCB010074;
    public static final int CONSTRUCTOR_getInvite          = 0xCB010083;
    public static final int CONSTRUCTOR_invite             = 0xCB010082;
    public static final int CONSTRUCTOR_applyInviteCode    = 0xCB010085;
    public static final int CONSTRUCTOR_inviteResult       = 0xCB010084;
    public static final int CONSTRUCTOR_inviteMilestone    = 0xCB010080;
    public static final int CONSTRUCTOR_inviteFriend       = 0xCB010081;

    /* ── home config ─────────────────────────────────────────────────── */

    /** cat_home_config document. {@code config} is a TL_jsonObject. */
    public static class TL_homeConfig extends TLObject {
        public static final int constructor = CONSTRUCTOR_homeConfig;
        public TLRPC.JSONValue config;

        public static TL_homeConfig TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_homeConfig result = TL_homeConfig.constructor != constructor ? null : new TL_homeConfig();
            return TLdeserialize(TL_homeConfig.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            config = TLRPC.JSONValue.TLdeserialize(stream, stream.readInt32(exception), exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            config.serializeToStream(stream);
        }
    }

    public static class TL_cat_getHomeConfig extends TLMethod<TL_homeConfig> {
        public static final int constructor = CONSTRUCTOR_getHomeConfig;

        public TL_homeConfig deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_homeConfig.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    /* ── username market ────────────────────────────────────────────── */

    /**
     * One traded asset. {@code kind}: 0 any, 1 username, 2 collectible gift,
     * 3 number (unused). {@code state}: 0 active, 1 sold, 2 cancelled,
     * 3 expired, 4 owned (not listed). {@code sale_mode}: 0 fixed, 1 auction.
     * Money fields are nanoton (1 Tomo = 10^9).
     */
    public static class TL_marketListing extends TLObject {
        public static final int constructor = CONSTRUCTOR_marketListing;
        public long id;
        public String handle;
        public int kind;
        public int state;
        public long price;
        public String owner;
        public long owner_id;
        public int tier;
        public ArrayList<Long> history = new ArrayList<>();
        public ArrayList<TL_marketOffer> offers = new ArrayList<>();
        public long my_bid;
        public int sale_mode;
        public int ends_at;
        public long top_bid;
        public int bid_count;
        /** Only set by {@code marketListing2}: fee, source and seller payout. */
        public int fee_percent;
        public String source = "";
        public long origin_peer_id;
        public String origin_title = "";
        public long net_amount;

        public static TL_marketListing TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            if (constructor == CONSTRUCTOR_marketListing2) {
                final TL_marketListing2 result = new TL_marketListing2();
                result.readParams(stream, exception);
                result.fee_percent = stream.readInt32(exception);
                result.source = stream.readString(exception);
                result.origin_peer_id = stream.readInt64(exception);
                result.origin_title = stream.readString(exception);
                result.net_amount = stream.readInt64(exception);
                return result;
            }
            final TL_marketListing result = TL_marketListing.constructor != constructor ? null : new TL_marketListing();
            return TLdeserialize(TL_marketListing.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            id = stream.readInt64(exception);
            handle = stream.readString(exception);
            kind = stream.readInt32(exception);
            state = stream.readInt32(exception);
            price = stream.readInt64(exception);
            owner = stream.readString(exception);
            owner_id = stream.readInt64(exception);
            tier = stream.readInt32(exception);
            history = Vector.deserializeLongTolerant(stream, exception);
            offers = Vector.deserializeTolerant(stream, TL_marketOffer::TLdeserialize, exception);
            my_bid = stream.readInt64(exception);
            sale_mode = stream.readInt32(exception);
            ends_at = stream.readInt32(exception);
            top_bid = stream.readInt64(exception);
            bid_count = stream.readInt32(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(id);
            stream.writeString(handle);
            stream.writeInt32(kind);
            stream.writeInt32(state);
            stream.writeInt64(price);
            stream.writeString(owner);
            stream.writeInt64(owner_id);
            stream.writeInt32(tier);
            Vector.serializeLong(stream, history);
            Vector.serialize(stream, offers);
            stream.writeInt64(my_bid);
            stream.writeInt32(sale_mode);
            stream.writeInt32(ends_at);
            stream.writeInt64(top_bid);
            stream.writeInt32(bid_count);
        }
    }

    /** Current wire form; adds the fee/source/payout trailer. */
    public static class TL_marketListing2 extends TL_marketListing {
        public static final int constructor = CONSTRUCTOR_marketListing2;

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(id);
            stream.writeString(handle);
            stream.writeInt32(kind);
            stream.writeInt32(state);
            stream.writeInt64(price);
            stream.writeString(owner);
            stream.writeInt64(owner_id);
            stream.writeInt32(tier);
            Vector.serializeLong(stream, history);
            Vector.serialize(stream, offers);
            stream.writeInt64(my_bid);
            stream.writeInt32(sale_mode);
            stream.writeInt32(ends_at);
            stream.writeInt64(top_bid);
            stream.writeInt32(bid_count);
            stream.writeInt32(fee_percent);
            stream.writeString(source != null ? source : "");
            stream.writeInt64(origin_peer_id);
            stream.writeString(origin_title != null ? origin_title : "");
            stream.writeInt64(net_amount);
        }
    }

    /** A bid on a listing. The bidder names itself with a handle. */
    public static class TL_marketOffer extends TLObject {
        public static final int constructor = CONSTRUCTOR_marketOffer;
        public String handle;
        public long amount;
        public String ago;
        public boolean me;

        public static TL_marketOffer TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_marketOffer result = TL_marketOffer.constructor != constructor ? null : new TL_marketOffer();
            return TLdeserialize(TL_marketOffer.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            handle = stream.readString(exception);
            amount = stream.readInt64(exception);
            ago = stream.readString(exception);
            me = stream.readBool(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(handle);
            stream.writeInt64(amount);
            stream.writeString(ago);
            stream.writeBool(me);
        }
    }

    public static class TL_marketListings extends TLObject {
        public static final int constructor = CONSTRUCTOR_marketListings;
        public ArrayList<TL_marketListing> items = new ArrayList<>();
        public int total;

        public static TL_marketListings TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_marketListings result = TL_marketListings.constructor != constructor ? null : new TL_marketListings();
            return TLdeserialize(TL_marketListings.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            items = Vector.deserializeTolerant(stream, TL_marketListing::TLdeserialize, exception);
            total = stream.readInt32(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            Vector.serialize(stream, items);
            stream.writeInt32(total);
        }
    }

    public static class TL_cat_getMarketList extends TLMethod<TL_marketListings> {
        public static final int constructor = CONSTRUCTOR_getMarketList;
        public String q;
        public int kind;   // 0 any
        public int sort;
        public int offset;
        public int limit;
        public long seller_id;  // 0 / absent = no filter

        public TL_marketListings deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListings.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            int flags = 0;
            flags = setFlag(flags, FLAG_0, q != null);
            flags = setFlag(flags, FLAG_1, seller_id != 0);
            stream.writeInt32(flags);
            if (hasFlag(flags, FLAG_0)) {
                stream.writeString(q);
            }
            stream.writeInt32(kind);
            stream.writeInt32(sort);
            stream.writeInt32(offset);
            stream.writeInt32(limit);
            if (hasFlag(flags, FLAG_1)) {
                stream.writeInt64(seller_id);
            }
        }
    }

    public static class TL_cat_getMarketListing extends TLMethod<TL_marketListing> {
        public static final int constructor = CONSTRUCTOR_getMarketListing;
        public long id;

        public TL_marketListing deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListing.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(id);
        }
    }

    /** Buy debits the wallet on the server; the client re-reads the balance after. */
    public static class TL_cat_buyMarketItem extends TLMethod<TL_marketListing> {
        public static final int constructor = CONSTRUCTOR_buyMarketItem;
        public long id;

        public TL_marketListing deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListing.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(id);
        }
    }

    public static class TL_cat_bidMarketItem extends TLMethod<TL_marketListing> {
        public static final int constructor = CONSTRUCTOR_bidMarketItem;
        public long id;
        public long amount;

        public TL_marketListing deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListing.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(id);
            stream.writeInt64(amount);
        }
    }

    public static class TL_cat_withdrawBid extends TLMethod<TL_marketListing> {
        public static final int constructor = CONSTRUCTOR_withdrawBid;
        public long id;

        public TL_marketListing deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListing.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(id);
        }
    }

    public static class TL_cat_sellMarketItem extends TLMethod<TL_marketListing> {
        public static final int constructor = CONSTRUCTOR_sellMarketItem;
        public long id;
        public long price;
        public int sale_mode;   // 0 fixed, 1 auction
        public int ends_at;     // unix seconds, required when sale_mode == 1

        public TL_marketListing deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListing.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            int flags = 0;
            flags = setFlag(flags, FLAG_0, sale_mode != 0);
            flags = setFlag(flags, FLAG_1, ends_at != 0);
            stream.writeInt32(flags);
            stream.writeInt64(id);
            stream.writeInt64(price);
            if (hasFlag(flags, FLAG_0)) {
                stream.writeInt32(sale_mode);
            }
            if (hasFlag(flags, FLAG_1)) {
                stream.writeInt32(ends_at);
            }
        }
    }

    public static class TL_cat_cancelMarketItem extends TLMethod<TL_marketListing> {
        public static final int constructor = CONSTRUCTOR_cancelMarketItem;
        public long id;

        public TL_marketListing deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListing.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(id);
        }
    }

    public static class TL_cat_getMyMarketItems extends TLMethod<TL_marketListings> {
        public static final int constructor = CONSTRUCTOR_getMyMarketItems;
        public int offset;
        public int limit;

        public TL_marketListings deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListings.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(offset);
            stream.writeInt32(limit);
        }
    }

    public static class TL_cat_surrenderUsername extends TLMethod<TL_marketListing> {
        public static final int constructor = CONSTRUCTOR_surrenderUsername;
        public String username;
        public long price;

        public TL_marketListing deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListing.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(username);
            stream.writeInt64(price);
        }
    }

    /** Seller settles an auction with the current top bid. */
    public static class TL_cat_acceptBid extends TLMethod<TL_marketListing> {
        public static final int constructor = CONSTRUCTOR_acceptBid;
        public long id;

        public TL_marketListing deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_marketListing.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(id);
        }
    }

    /**
     * One name owned by the account. {@code source}: user, channel or group.
     * {@code fee_percent} is 5 for the account and 15 for a channel surrender.
     * {@code collectible} (only in {@code myUsernameEntry2}) marks a name that
     * is currently attached to an account or channel as a collection item.
     */
    public static class TL_myUsernameEntry extends TLObject {
        public static final int constructor = CONSTRUCTOR_myUsernameEntry;
        public int flags;
        public String username;
        public String source;
        public long peer_id;
        public String title;
        public int fee_percent;
        public boolean can_surrender;
        public boolean collectible;
        public String reason;
        /** Constructor actually read off the wire; picks {@code 05c} vs {@code 060}. */
        public int wireConstructor = CONSTRUCTOR_myUsernameEntry;

        public static TL_myUsernameEntry TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final boolean known = constructor == CONSTRUCTOR_myUsernameEntry || constructor == CONSTRUCTOR_myUsernameEntry2;
            final TL_myUsernameEntry result = known ? new TL_myUsernameEntry() : null;
            if (result != null) {
                result.wireConstructor = constructor;
            }
            return TLdeserialize(TL_myUsernameEntry.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            flags = stream.readInt32(exception);
            username = stream.readString(exception);
            source = stream.readString(exception);
            peer_id = stream.readInt64(exception);
            title = stream.readString(exception);
            fee_percent = stream.readInt32(exception);
            can_surrender = stream.readBool(exception);
            if (wireConstructor == CONSTRUCTOR_myUsernameEntry2) {
                collectible = stream.readBool(exception);
            }
            if (hasFlag(flags, FLAG_0)) {
                reason = stream.readString(exception);
            }
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(wireConstructor);
            flags = setFlag(flags, FLAG_0, reason != null);
            stream.writeInt32(flags);
            stream.writeString(username);
            stream.writeString(source);
            stream.writeInt64(peer_id);
            stream.writeString(title);
            stream.writeInt32(fee_percent);
            stream.writeBool(can_surrender);
            if (wireConstructor == CONSTRUCTOR_myUsernameEntry2) {
                stream.writeBool(collectible);
            }
            if (hasFlag(flags, FLAG_0)) {
                stream.writeString(reason);
            }
        }
    }

    public static class TL_myUsernames extends TLObject {
        public static final int constructor = CONSTRUCTOR_myUsernames;
        public ArrayList<String> usernames = new ArrayList<>();
        public ArrayList<TL_myUsernameEntry> entries = new ArrayList<>();

        public static TL_myUsernames TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_myUsernames result = TL_myUsernames.constructor != constructor ? null : new TL_myUsernames();
            return TLdeserialize(TL_myUsernames.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            usernames = Vector.deserializeStringTolerant(stream, exception);
            entries = Vector.deserializeTolerant(stream, TL_myUsernameEntry::TLdeserialize, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            Vector.serializeString(stream, usernames);
            Vector.serialize(stream, entries);
        }
    }

    public static class TL_cat_getMyUsernames extends TLMethod<TL_myUsernames> {
        public static final int constructor = CONSTRUCTOR_getMyUsernames;

        public TL_myUsernames deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_myUsernames.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    /** Re-attaches an owned username NFT: target 0 = account, 1 = channel. */
    public static class TL_cat_attachUsername extends TLMethod<TL_cat_boolResult> {
        public static final int constructor = CONSTRUCTOR_attachUsername;
        public int flags;
        public String username;
        public int target;
        public long channel_id;

        public TL_cat_boolResult deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_cat_boolResult.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            flags = setFlag(flags, FLAG_0, target == 1 && channel_id != 0);
            stream.writeInt32(flags);
            stream.writeString(username);
            stream.writeInt32(target);
            if (hasFlag(flags, FLAG_0)) {
                stream.writeInt64(channel_id);
            }
        }
    }

    /** One destination a collectible name can attach to: 0 account, 1 channel, 2 group. */
    public static class TL_attachTarget extends TLObject {
        public static final int constructor = CONSTRUCTOR_attachTarget;
        public int flags;
        public int kind;
        public long id;
        public String title;
        public String username;

        public static TL_attachTarget TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_attachTarget result = TL_attachTarget.constructor != constructor ? null : new TL_attachTarget();
            return TLdeserialize(TL_attachTarget.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            flags = stream.readInt32(exception);
            kind = stream.readInt32(exception);
            id = stream.readInt64(exception);
            title = stream.readString(exception);
            if (hasFlag(flags, FLAG_0)) {
                username = stream.readString(exception);
            }
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            flags = setFlag(flags, FLAG_0, username != null);
            stream.writeInt32(flags);
            stream.writeInt32(kind);
            stream.writeInt64(id);
            stream.writeString(title);
            if (hasFlag(flags, FLAG_0)) {
                stream.writeString(username);
            }
        }
    }

    public static class TL_attachTargets extends TLObject {
        public static final int constructor = CONSTRUCTOR_attachTargets;
        public ArrayList<TL_attachTarget> items = new ArrayList<>();

        public static TL_attachTargets TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_attachTargets result = TL_attachTargets.constructor != constructor ? null : new TL_attachTargets();
            return TLdeserialize(TL_attachTargets.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            items = Vector.deserializeTolerant(stream, TL_attachTarget::TLdeserialize, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            Vector.serialize(stream, items);
        }
    }

    public static class TL_cat_getAttachTargets extends TLMethod<TL_attachTargets> {
        public static final int constructor = CONSTRUCTOR_getAttachTargets;

        public TL_attachTargets deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_attachTargets.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    /** Moves an attached collectible name back into the vault (no fee). */
    public static class TL_cat_detachUsername extends TLMethod<TL_cat_boolResult> {
        public static final int constructor = CONSTRUCTOR_detachUsername;
        public String username;

        public TL_cat_boolResult deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_cat_boolResult.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(username);
        }
    }

    /** Cost of taking a surrendered name back out of the market. */
    public static class TL_takebackQuote extends TLObject {
        public static final int constructor = CONSTRUCTOR_takebackQuote;
        public long purchase_price;
        public long gas_fee;

        public static TL_takebackQuote TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_takebackQuote result = TL_takebackQuote.constructor != constructor ? null : new TL_takebackQuote();
            return TLdeserialize(TL_takebackQuote.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            purchase_price = stream.readInt64(exception);
            gas_fee = stream.readInt64(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(purchase_price);
            stream.writeInt64(gas_fee);
        }
    }

    /** What one body would cost before it is signed; fee is exact, not an estimate. */
    public static class TL_tomoFeeQuote extends TLObject {
        public static final int constructor = CONSTRUCTOR_tomoFeeQuote;
        public int flags;
        public String kind;
        public int bytes;
        public long fee;
        public String fee_payer;
        public long schedule;
        public int units_bytes;
        public int units_sigs;
        public int units_creates;
        public boolean active;

        public static TL_tomoFeeQuote TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_tomoFeeQuote result = TL_tomoFeeQuote.constructor != constructor ? null : new TL_tomoFeeQuote();
            return TLdeserialize(TL_tomoFeeQuote.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            flags = stream.readInt32(exception);
            kind = stream.readString(exception);
            bytes = stream.readInt32(exception);
            fee = stream.readInt64(exception);
            fee_payer = stream.readString(exception);
            schedule = stream.readInt64(exception);
            units_bytes = stream.readInt32(exception);
            units_sigs = stream.readInt32(exception);
            units_creates = stream.readInt32(exception);
            active = hasFlag(flags, FLAG_0);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(flags);
            stream.writeString(kind);
            stream.writeInt32(bytes);
            stream.writeInt64(fee);
            stream.writeString(fee_payer);
            stream.writeInt64(schedule);
            stream.writeInt32(units_bytes);
            stream.writeInt32(units_sigs);
            stream.writeInt32(units_creates);
        }
    }

    public static class TL_cat_getTomoFeeQuote extends TLMethod<TL_tomoFeeQuote> {
        public static final int constructor = CONSTRUCTOR_getTomoFeeQuote;
        public int flags;
        public String kind;
        public int bytes;
        public String to;
        public long amount;
        public String comment;

        public TL_tomoFeeQuote deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_tomoFeeQuote.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(flags);
            stream.writeString(kind);
            stream.writeInt32(bytes);
            if ((flags & 1) != 0) {
                stream.writeString(to);
            }
            if ((flags & 2) != 0) {
                stream.writeInt64(amount);
            }
            if ((flags & 4) != 0) {
                stream.writeString(comment);
            }
        }
    }

    public static class TL_cat_getTakebackQuote extends TLMethod<TL_takebackQuote> {
        public static final int constructor = CONSTRUCTOR_getTakebackQuote;

        public TL_takebackQuote deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_takebackQuote.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    public static class TL_cat_takebackUsername extends TLMethod<TL_cat_boolResult> {
        public static final int constructor = CONSTRUCTOR_takebackUsername;
        public String username;

        public TL_cat_boolResult deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_cat_boolResult.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(username);
        }
    }

    public static class TL_cat_boolResult extends TLObject {
        public boolean value;

        public static TL_cat_boolResult TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_cat_boolResult result = new TL_cat_boolResult();
            result.value = constructor == 0x997275B5;
            return result;
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(value ? 0x997275B5 : 0xBC799737);
        }
    }

    /* ── invite ─────────────────────────────────────────────────────── */

    /** One inviter milestone: {@code count} active invites grant {@code amount} of {@code currency}. */
    public static class TL_inviteMilestone extends TLObject {
        public static final int constructor = CONSTRUCTOR_inviteMilestone;
        public int count;
        public String currency;
        public long amount;

        public static TL_inviteMilestone TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_inviteMilestone result = TL_inviteMilestone.constructor != constructor ? null : new TL_inviteMilestone();
            return TLdeserialize(TL_inviteMilestone.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            count = stream.readInt32(exception);
            currency = stream.readString(exception);
            amount = stream.readInt64(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(count);
            stream.writeString(currency);
            stream.writeInt64(amount);
        }
    }

    /** One invited friend; {@code active} becomes 1 after their first activity. */
    public static class TL_inviteFriend extends TLObject {
        public static final int constructor = CONSTRUCTOR_inviteFriend;
        public String name;
        public int active;
        public int points;

        public static TL_inviteFriend TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_inviteFriend result = TL_inviteFriend.constructor != constructor ? null : new TL_inviteFriend();
            return TLdeserialize(TL_inviteFriend.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            name = stream.readString(exception);
            active = stream.readInt32(exception);
            points = stream.readInt32(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(name);
            stream.writeInt32(active);
            stream.writeInt32(points);
        }
    }

    /**
     * The caller's invite state. {@code applied} is 0/1 and, when 1,
     * {@code applied_code} and {@code reward} describe the code they entered.
     */
    public static class TL_cat_invite extends TLObject {
        public static final int constructor = CONSTRUCTOR_invite;
        public String code;
        public String link;
        public int active;
        public int applied;
        public int reward;
        public String applied_code;
        public ArrayList<TL_inviteMilestone> milestones = new ArrayList<>();
        public ArrayList<TL_inviteFriend> friends = new ArrayList<>();

        public static TL_cat_invite TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_cat_invite result = TL_cat_invite.constructor != constructor ? null : new TL_cat_invite();
            return TLdeserialize(TL_cat_invite.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            code = stream.readString(exception);
            link = stream.readString(exception);
            active = stream.readInt32(exception);
            applied = stream.readInt32(exception);
            reward = stream.readInt32(exception);
            applied_code = stream.readString(exception);
            milestones = Vector.deserializeTolerant(stream, TL_inviteMilestone::TLdeserialize, exception);
            friends = Vector.deserializeTolerant(stream, TL_inviteFriend::TLdeserialize, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(code);
            stream.writeString(link);
            stream.writeInt32(active);
            stream.writeInt32(applied);
            stream.writeInt32(reward);
            stream.writeString(applied_code);
            Vector.serialize(stream, milestones);
            Vector.serialize(stream, friends);
        }
    }

    public static class TL_cat_getInvite extends TLMethod<TL_cat_invite> {
        public static final int constructor = CONSTRUCTOR_getInvite;

        public TL_cat_invite deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_cat_invite.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    /** Result of entering a friend's code: 1 = accepted, reward in points. */
    public static class TL_inviteResult extends TLObject {
        public static final int constructor = CONSTRUCTOR_inviteResult;
        public int ok;
        public int reward;
        public String message;

        public static TL_inviteResult TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_inviteResult result = TL_inviteResult.constructor != constructor ? null : new TL_inviteResult();
            return TLdeserialize(TL_inviteResult.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            ok = stream.readInt32(exception);
            reward = stream.readInt32(exception);
            message = stream.readString(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(ok);
            stream.writeInt32(reward);
            stream.writeString(message);
        }
    }

    public static class TL_cat_applyInviteCode extends TLMethod<TL_inviteResult> {
        public static final int constructor = CONSTRUCTOR_applyInviteCode;
        public String code;

        public TL_inviteResult deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_inviteResult.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(code);
        }
    }

    /* ── wallet ─────────────────────────────────────────────────────── */

    /** The caller's custodial wallet: address, spendable balance, escrowed. */
    public static class TL_cat_wallet extends TLObject {
        public static final int constructor = CONSTRUCTOR_wallet;
        public String address;
        public long balance;
        public long held;

        public static TL_cat_wallet TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_cat_wallet result = TL_cat_wallet.constructor != constructor ? null : new TL_cat_wallet();
            return TLdeserialize(TL_cat_wallet.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            address = stream.readString(exception);
            balance = stream.readInt64(exception);
            held = stream.readInt64(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(address);
            stream.writeInt64(balance);
            stream.writeInt64(held);
        }
    }

    public static class TL_cat_getWallet extends TLMethod<TL_cat_wallet> {
        public static final int constructor = CONSTRUCTOR_getWallet;

        public TL_cat_wallet deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_cat_wallet.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    /**
     * The payload of an internal Tomo transfer. Serialized into
     * {@code wallet.sendTransfer.data_normal} as bytes, never sent standalone.
     */
    public static class TL_tomo_transferPayload extends TLObject {
        public static final int constructor = CONSTRUCTOR_tomoTransferPayload;
        public long amount;
        public String comment;

        public static TL_tomo_transferPayload TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_tomo_transferPayload result = TL_tomo_transferPayload.constructor != constructor ? null : new TL_tomo_transferPayload();
            return TLdeserialize(TL_tomo_transferPayload.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            amount = stream.readInt64(exception);
            comment = stream.readString(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(amount);
            stream.writeString(comment);
        }
    }

    /* ── leaderboard and profile ────────────────────────────────────── */

    public static class TL_leaderboardEntry extends TLObject {
        public static final int constructor = CONSTRUCTOR_leaderboardEntry;
        public int rank;
        public long user_id;
        public long value;

        public static TL_leaderboardEntry TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_leaderboardEntry result = TL_leaderboardEntry.constructor != constructor ? null : new TL_leaderboardEntry();
            return TLdeserialize(TL_leaderboardEntry.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            rank = stream.readInt32(exception);
            user_id = stream.readInt64(exception);
            value = stream.readInt64(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(rank);
            stream.writeInt64(user_id);
            stream.writeInt64(value);
        }
    }

    public static class TL_leaderboard extends TLObject {
        public static final int constructor = CONSTRUCTOR_leaderboard;
        public int kind;
        public ArrayList<TL_leaderboardEntry> entries = new ArrayList<>();

        public static TL_leaderboard TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_leaderboard result = TL_leaderboard.constructor != constructor ? null : new TL_leaderboard();
            return TLdeserialize(TL_leaderboard.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            kind = stream.readInt32(exception);
            entries = Vector.deserializeTolerant(stream, TL_leaderboardEntry::TLdeserialize, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(kind);
            Vector.serialize(stream, entries);
        }
    }

    public static class TL_cat_getLeaderboard extends TLMethod<TL_leaderboard> {
        public static final int constructor = CONSTRUCTOR_getLeaderboard;
        public int kind;
        public int limit;

        public TL_leaderboard deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_leaderboard.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(kind);
            stream.writeInt32(limit);
        }
    }

    public static class TL_appProfile extends TLObject {
        public static final int constructor = CONSTRUCTOR_appProfile;
        public long user_id;
        public long stars_balance;
        public int score;
        public int wins;

        public static TL_appProfile TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_appProfile result = TL_appProfile.constructor != constructor ? null : new TL_appProfile();
            return TLdeserialize(TL_appProfile.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            user_id = stream.readInt64(exception);
            stars_balance = stream.readInt64(exception);
            score = stream.readInt32(exception);
            wins = stream.readInt32(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(user_id);
            stream.writeInt64(stars_balance);
            stream.writeInt32(score);
            stream.writeInt32(wins);
        }
    }

    public static class TL_cat_getAppProfile extends TLMethod<TL_appProfile> {
        public static final int constructor = CONSTRUCTOR_getAppProfile;
        public long user_id;  // 0 = caller

        public TL_appProfile deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_appProfile.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(user_id);
        }
    }

    /* ── ads ────────────────────────────────────────────────────────── */

    public static class TL_ad extends TLObject {
        public static final int constructor = CONSTRUCTOR_ad;
        public long ad_id;
        public int kind;          // 0 profile, 1 listing
        public long owner_id;
        public String handle;
        public String link;
        public String slot;
        public int ends_at;
        public long spend_tomo;

        public static TL_ad TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_ad result = TL_ad.constructor != constructor ? null : new TL_ad();
            return TLdeserialize(TL_ad.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            ad_id = stream.readInt64(exception);
            kind = stream.readInt32(exception);
            owner_id = stream.readInt64(exception);
            handle = stream.readString(exception);
            link = stream.readString(exception);
            slot = stream.readString(exception);
            ends_at = stream.readInt32(exception);
            spend_tomo = stream.readInt64(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(ad_id);
            stream.writeInt32(kind);
            stream.writeInt64(owner_id);
            stream.writeString(handle);
            stream.writeString(link);
            stream.writeString(slot);
            stream.writeInt32(ends_at);
            stream.writeInt64(spend_tomo);
        }
    }

    public static class TL_ads extends TLObject {
        public static final int constructor = CONSTRUCTOR_ads;
        public String slot;
        public ArrayList<TL_ad> items = new ArrayList<>();
        public int total;

        public static TL_ads TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_ads result = TL_ads.constructor != constructor ? null : new TL_ads();
            return TLdeserialize(TL_ads.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            slot = stream.readString(exception);
            items = Vector.deserializeTolerant(stream, TL_ad::TLdeserialize, exception);
            total = stream.readInt32(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(slot);
            Vector.serialize(stream, items);
            stream.writeInt32(total);
        }
    }

    public static class TL_cat_getAds extends TLMethod<TL_ads> {
        public static final int constructor = CONSTRUCTOR_getAds;
        public String slot;
        public int offset;
        public int limit;

        public TL_ads deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_ads.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(slot);
            stream.writeInt32(offset);
            stream.writeInt32(limit);
        }
    }

    public static class TL_cat_getMyAds extends TLMethod<TL_ads> {
        public static final int constructor = CONSTRUCTOR_getMyAds;

        public TL_ads deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_ads.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    public static class TL_cat_buyAd extends TLMethod<TL_ad> {
        public static final int constructor = CONSTRUCTOR_buyAd;
        public int kind;         // 0 profile, 1 listing
        public String handle;    // kind 0
        public long listing_id;  // kind 1
        public int days;

        public TL_ad deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_ad.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(kind);
            stream.writeString(handle != null ? handle : "");
            stream.writeInt64(listing_id);
            stream.writeInt32(days);
        }
    }

    public static class TL_cat_cancelAd extends TLMethod<TL_ad> {
        public static final int constructor = CONSTRUCTOR_cancelAd;
        public long ad_id;

        public TL_ad deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_ad.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(ad_id);
        }
    }

    /* ── market push ────────────────────────────────────────────────── */

    /**
     * A market event: what happened, not a snapshot. Types 0 created,
     * 1 sold, 2 bid, 3 outbid, 4 withdrawn, 5 cancelled. No PTS; a missed
     * or duplicated update is harmless — refresh by id.
     */
    public static class TL_marketUpdate extends TLRPC.Update {
        public static final int constructor = CONSTRUCTOR_marketUpdate;
        public int type;
        public String handle;
        public long listing_id;
        public long amount;
        public long peer_id;

        public static TL_marketUpdate TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_marketUpdate result = TL_marketUpdate.constructor != constructor ? null : new TL_marketUpdate();
            return TLdeserialize(TL_marketUpdate.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            type = stream.readInt32(exception);
            handle = stream.readString(exception);
            listing_id = stream.readInt64(exception);
            amount = stream.readInt64(exception);
            peer_id = stream.readInt64(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(type);
            stream.writeString(handle);
            stream.writeInt64(listing_id);
            stream.writeInt64(amount);
            stream.writeInt64(peer_id);
        }
    }

    /* ── paid services (charge / bills / insurance) ─────────────────── */

    /**
     * One purchasable service row. {@code method}: checkout rail ("zibal").
     * {@code on}: server may disable a row without shipping an app.
     */
    public static class TL_serviceItem extends TLObject {
        public static final int constructor = CONSTRUCTOR_serviceItem;
        public String id;
        public String title;
        public String sub;
        public String method;
        public String catalog;
        public String icon;
        public boolean on;

        public static TL_serviceItem TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_serviceItem result = TL_serviceItem.constructor != constructor ? null : new TL_serviceItem();
            return TLdeserialize(TL_serviceItem.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            id = stream.readString(exception);
            title = stream.readString(exception);
            sub = stream.readString(exception);
            method = stream.readString(exception);
            catalog = stream.readString(exception);
            icon = stream.readString(exception);
            on = stream.readBool(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(id);
            stream.writeString(title);
            stream.writeString(sub);
            stream.writeString(method);
            stream.writeString(catalog);
            stream.writeString(icon);
            stream.writeBool(on);
        }
    }

    public static class TL_servicesCatalog extends TLObject {
        public static final int constructor = CONSTRUCTOR_servicesCatalog;
        public ArrayList<TL_serviceItem> items = new ArrayList<>();

        public static TL_servicesCatalog TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_servicesCatalog result = TL_servicesCatalog.constructor != constructor ? null : new TL_servicesCatalog();
            return TLdeserialize(TL_servicesCatalog.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            items = Vector.deserializeTolerant(stream, TL_serviceItem::TLdeserialize, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            Vector.serialize(stream, items);
        }
    }

    public static class TL_cat_getServicesCatalog extends TLMethod<TL_servicesCatalog> {
        public static final int constructor = CONSTRUCTOR_getServicesCatalog;

        public TL_servicesCatalog deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_servicesCatalog.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    /** A checkout the app opens in the system browser (Zibal/Shaparak). */
    public static class TL_checkout extends TLObject {
        public static final int constructor = CONSTRUCTOR_checkout;
        public String url;
        public String return_url;
        public String ref;

        public static TL_checkout TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_checkout result = TL_checkout.constructor != constructor ? null : new TL_checkout();
            return TLdeserialize(TL_checkout.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            url = stream.readString(exception);
            return_url = stream.readString(exception);
            ref = stream.readString(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(url);
            stream.writeString(return_url);
            stream.writeString(ref);
        }
    }

    public static class TL_cat_createCheckout extends TLMethod<TL_checkout> {
        public static final int constructor = CONSTRUCTOR_createCheckout;
        public String service_id;
        public String product;
        public long amount;

        public TL_checkout deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_checkout.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(service_id);
            stream.writeString(product);
            stream.writeInt64(amount);
        }
    }

    /* ── generic service call ───────────────────────────────────────── */

    public static class TL_serviceCall extends TLObject {
        public static final int constructor = CONSTRUCTOR_serviceCall;
        public TLRPC.JSONValue payload;

        public static TL_serviceCall TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_serviceCall result = TL_serviceCall.constructor != constructor ? null : new TL_serviceCall();
            return TLdeserialize(TL_serviceCall.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            payload = TLRPC.JSONValue.TLdeserialize(stream, stream.readInt32(exception), exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            payload.serializeToStream(stream);
        }
    }

    public static class TL_cat_callService extends TLMethod<TL_serviceCall> {
        public static final int constructor = CONSTRUCTOR_callService;
        public String service;
        public String method;
        public TLRPC.JSONValue payload;

        public TL_serviceCall deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_serviceCall.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(service);
            stream.writeString(method);
            payload.serializeToStream(stream);
        }
    }
}
