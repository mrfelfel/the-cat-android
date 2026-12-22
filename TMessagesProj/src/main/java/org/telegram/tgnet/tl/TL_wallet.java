package org.telegram.tgnet.tl;

import org.telegram.tgnet.InputSerializedData;
import org.telegram.tgnet.OutputSerializedData;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;

import java.util.ArrayList;

/**
 * The official wallet surface this client uses beside {@link TL_cat}: state,
 * transactions and an internal Tomo transfer. Shapes come from the server's
 * Telegram layer; amounts are nanoton.
 */
public class TL_wallet {

    private TL_wallet() {
    }

    public static final int CONSTRUCTOR_walletStateEmpty        = 0x9cb9b2ec;
    public static final int CONSTRUCTOR_walletState             = 0x95c5346b;
    public static final int CONSTRUCTOR_getState                = 0xab83b33a;
    public static final int CONSTRUCTOR_getTransactions         = 0xa8830a83;
    public static final int CONSTRUCTOR_transactions            = 0x4322d5a5;
    public static final int CONSTRUCTOR_walletTransaction       = 0x952dc143;
    public static final int CONSTRUCTOR_txPeerUser              = 0xd4ea706d;
    public static final int CONSTRUCTOR_txPeerAddress           = 0x062cc1bc;
    public static final int CONSTRUCTOR_txPeerOnramp            = 0xe595186e;
    public static final int CONSTRUCTOR_txPeerUnsupported       = 0x728bed5a;
    public static final int CONSTRUCTOR_txPeerChannel           = 0x54e70c31;
    public static final int CONSTRUCTOR_txPeerTelegramGift      = 0xf4729499;
    public static final int CONSTRUCTOR_sendTransfer            = 0xd9e5d9e2;
    public static final int CONSTRUCTOR_nftItem                 = 0x173dfaf3;
    public static final int CONSTRUCTOR_nftAttribute            = 0x4c1ef10e;

    // ---- WalletState ----

    public static abstract class WalletState extends TLObject {
        public static WalletState TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            WalletState result = null;
            switch (constructor) {
                case CONSTRUCTOR_walletStateEmpty:
                    result = new TL_walletStateEmpty();
                    break;
                case CONSTRUCTOR_walletState:
                    result = new TL_walletState();
                    break;
            }
            return TLdeserialize(WalletState.class, result, stream, constructor, exception);
        }
    }

    public static class TL_walletStateEmpty extends WalletState {
        public static final int constructor = CONSTRUCTOR_walletStateEmpty;
        public boolean creating;

        public void readParams(InputSerializedData stream, boolean exception) {
            final int flags = stream.readInt32(exception);
            creating = hasFlag(flags, FLAG_0);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(setFlag(0, FLAG_0, creating));
        }
    }

    public static class TL_walletState extends WalletState {
        public static final int constructor = CONSTRUCTOR_walletState;
        public int flags;
        public boolean backup_enabled;
        public boolean can_export_phrase;
        public boolean can_enable_backup;
        public String address;
        public byte[] public_key;
        public long balance;

        public void readParams(InputSerializedData stream, boolean exception) {
            flags = stream.readInt32(exception);
            backup_enabled = hasFlag(flags, FLAG_0);
            can_export_phrase = hasFlag(flags, FLAG_1);
            can_enable_backup = hasFlag(flags, FLAG_2);
            address = stream.readString(exception);
            public_key = stream.readByteArray(exception);
            balance = stream.readInt64(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            flags = setFlag(flags, FLAG_0, backup_enabled);
            flags = setFlag(flags, FLAG_1, can_export_phrase);
            flags = setFlag(flags, FLAG_2, can_enable_backup);
            stream.writeInt32(flags);
            stream.writeString(address);
            stream.writeByteArray(public_key);
            stream.writeInt64(balance);
        }
    }

    public static class TL_wallet_getState extends TLMethod<WalletState> {
        public static final int constructor = CONSTRUCTOR_getState;

        public WalletState deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return WalletState.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    // ---- transactions ----

    public static abstract class WalletTransactionPeer extends TLObject {
        public static WalletTransactionPeer TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            WalletTransactionPeer result = null;
            switch (constructor) {
                case CONSTRUCTOR_txPeerUser:
                    result = new TL_walletTransactionPeerUser();
                    break;
                case CONSTRUCTOR_txPeerAddress:
                    result = new TL_walletTransactionPeerAddress();
                    break;
                case CONSTRUCTOR_txPeerOnramp:
                    result = new TL_walletTransactionPeerOnramp();
                    break;
                case CONSTRUCTOR_txPeerUnsupported:
                    result = new TL_walletTransactionPeerUnsupported();
                    break;
                case CONSTRUCTOR_txPeerChannel:
                    result = new TL_walletTransactionPeerChannel();
                    break;
                case CONSTRUCTOR_txPeerTelegramGift:
                    result = new TL_walletTransactionPeerTelegramGift();
                    break;
            }
            return TLdeserialize(WalletTransactionPeer.class, result, stream, constructor, exception);
        }
    }

    public static class TL_walletTransactionPeerUser extends WalletTransactionPeer {
        public static final int constructor = CONSTRUCTOR_txPeerUser;
        public long user_id;
        public String address;
        public String domain;

        public void readParams(InputSerializedData stream, boolean exception) {
            final int flags = stream.readInt32(exception);
            user_id = stream.readInt64(exception);
            address = stream.readString(exception);
            if (hasFlag(flags, FLAG_0)) {
                domain = stream.readString(exception);
            }
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(setFlag(0, FLAG_0, domain != null));
            stream.writeInt64(user_id);
            stream.writeString(address);
            if (domain != null) {
                stream.writeString(domain);
            }
        }
    }

    public static class TL_walletTransactionPeerAddress extends WalletTransactionPeer {
        public static final int constructor = CONSTRUCTOR_txPeerAddress;
        public String address;
        public String domain;

        public void readParams(InputSerializedData stream, boolean exception) {
            final int flags = stream.readInt32(exception);
            address = stream.readString(exception);
            if (hasFlag(flags, FLAG_0)) {
                domain = stream.readString(exception);
            }
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(setFlag(0, FLAG_0, domain != null));
            stream.writeString(address);
            if (domain != null) {
                stream.writeString(domain);
            }
        }
    }

    public static class TL_walletTransactionPeerOnramp extends WalletTransactionPeer {
        public static final int constructor = CONSTRUCTOR_txPeerOnramp;
        public String address;
        public String domain;
        public String provider_name;

        public void readParams(InputSerializedData stream, boolean exception) {
            final int flags = stream.readInt32(exception);
            address = stream.readString(exception);
            if (hasFlag(flags, FLAG_0)) {
                domain = stream.readString(exception);
            }
            provider_name = stream.readString(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(setFlag(0, FLAG_0, domain != null));
            stream.writeString(address);
            if (domain != null) {
                stream.writeString(domain);
            }
            stream.writeString(provider_name);
        }
    }

    public static class TL_walletTransactionPeerUnsupported extends WalletTransactionPeer {
        public static final int constructor = CONSTRUCTOR_txPeerUnsupported;

        public void readParams(InputSerializedData stream, boolean exception) {
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
        }
    }

    public static class TL_walletTransactionPeerChannel extends WalletTransactionPeer {
        public static final int constructor = CONSTRUCTOR_txPeerChannel;
        public long channel_id;
        public String address;
        public String domain;

        public void readParams(InputSerializedData stream, boolean exception) {
            final int flags = stream.readInt32(exception);
            channel_id = stream.readInt64(exception);
            address = stream.readString(exception);
            if (hasFlag(flags, FLAG_0)) {
                domain = stream.readString(exception);
            }
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(setFlag(0, FLAG_0, domain != null));
            stream.writeInt64(channel_id);
            stream.writeString(address);
            if (domain != null) {
                stream.writeString(domain);
            }
        }
    }

    public static class TL_walletTransactionPeerTelegramGift extends WalletTransactionPeer {
        public static final int constructor = CONSTRUCTOR_txPeerTelegramGift;
        public boolean own_profile;

        public void readParams(InputSerializedData stream, boolean exception) {
            final int flags = stream.readInt32(exception);
            own_profile = hasFlag(flags, FLAG_0);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(setFlag(0, FLAG_0, own_profile));
        }
    }

    public static class TL_nftAttribute extends TLObject {
        public static final int constructor = CONSTRUCTOR_nftAttribute;
        public String trait_type;
        public String value;

        public static TL_nftAttribute TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_nftAttribute result = TL_nftAttribute.constructor != constructor ? null : new TL_nftAttribute();
            return TLdeserialize(TL_nftAttribute.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            trait_type = stream.readString(exception);
            value = stream.readString(exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(trait_type);
            stream.writeString(value);
        }
    }

    /** Present on NFT transfers; read in full so the stream stays aligned. */
    public static class TL_nftItem extends TLObject {
        public static final int constructor = CONSTRUCTOR_nftItem;
        public int flags;
        public String collection_address;
        public String address;
        public String owner_address;
        public String index;
        public String name;
        public String description;
        public TLRPC.WebDocument image;
        public TLRPC.WebDocument image_small;
        public TLRPC.WebDocument content_url;
        public TLRPC.WebDocument lottie;
        public ArrayList<TL_nftAttribute> attributes;
        public TLRPC.TL_dataJSON extra;
        public TL_stars.StarGift gift;

        public static TL_nftItem TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_nftItem result = TL_nftItem.constructor != constructor ? null : new TL_nftItem();
            return TLdeserialize(TL_nftItem.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            flags = stream.readInt32(exception);
            if (hasFlag(flags, FLAG_0)) {
                collection_address = stream.readString(exception);
            }
            address = stream.readString(exception);
            owner_address = stream.readString(exception);
            index = stream.readString(exception);
            if (hasFlag(flags, FLAG_1)) {
                name = stream.readString(exception);
            }
            if (hasFlag(flags, FLAG_2)) {
                description = stream.readString(exception);
            }
            if (hasFlag(flags, FLAG_3)) {
                image = TLRPC.WebDocument.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_4)) {
                image_small = TLRPC.WebDocument.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_5)) {
                content_url = TLRPC.WebDocument.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_6)) {
                lottie = TLRPC.WebDocument.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_7)) {
                attributes = Vector.deserialize(stream, TL_nftAttribute::TLdeserialize, exception);
            }
            if (hasFlag(flags, FLAG_8)) {
                extra = TLRPC.TL_dataJSON.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_9)) {
                gift = TL_stars.StarGift.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
        }

        public void serializeToStream(OutputSerializedData stream) {
            throw new UnsupportedOperationException();
        }
    }

    public static class WalletTransaction extends TLObject {
        public static final int constructor = CONSTRUCTOR_walletTransaction;
        public int flags;
        public boolean incoming;
        public boolean gasless;
        public boolean failed;
        public boolean key_change;
        public boolean comment_encrypted;
        public String id;
        public long amount;
        public long fee;
        public int date;
        public WalletTransactionPeer peer;
        public String comment;
        public String tx_hash;
        public TL_nftItem nft;

        public static WalletTransaction TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final WalletTransaction result = WalletTransaction.constructor != constructor ? null : new WalletTransaction();
            return TLdeserialize(WalletTransaction.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            flags = stream.readInt32(exception);
            incoming = hasFlag(flags, FLAG_0);
            gasless = hasFlag(flags, FLAG_1);
            failed = hasFlag(flags, FLAG_2);
            key_change = hasFlag(flags, FLAG_5);
            comment_encrypted = hasFlag(flags, FLAG_6);
            id = stream.readString(exception);
            amount = stream.readInt64(exception);
            fee = stream.readInt64(exception);
            date = stream.readInt32(exception);
            peer = WalletTransactionPeer.TLdeserialize(stream, stream.readInt32(exception), exception);
            if (hasFlag(flags, FLAG_3)) {
                comment = stream.readString(exception);
            }
            if (hasFlag(flags, FLAG_4)) {
                tx_hash = stream.readString(exception);
            }
            if (hasFlag(flags, FLAG_7)) {
                nft = TL_nftItem.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
        }

        public void serializeToStream(OutputSerializedData stream) {
            throw new UnsupportedOperationException();
        }
    }

    public static class TL_wallet_transactions extends TLObject {
        public static final int constructor = CONSTRUCTOR_transactions;
        public int flags;
        public long balance;
        public ArrayList<WalletTransaction> transactions = new ArrayList<>();
        public String next_offset;
        public ArrayList<TLRPC.Chat> chats = new ArrayList<>();
        public ArrayList<TLRPC.User> users = new ArrayList<>();

        public static TL_wallet_transactions TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final TL_wallet_transactions result = TL_wallet_transactions.constructor != constructor ? null : new TL_wallet_transactions();
            return TLdeserialize(TL_wallet_transactions.class, result, stream, constructor, exception);
        }

        public void readParams(InputSerializedData stream, boolean exception) {
            flags = stream.readInt32(exception);
            balance = stream.readInt64(exception);
            transactions = Vector.deserialize(stream, WalletTransaction::TLdeserialize, exception);
            if (hasFlag(flags, FLAG_0)) {
                next_offset = stream.readString(exception);
            }
            chats = Vector.deserialize(stream, TLRPC.Chat::TLdeserialize, exception);
            users = Vector.deserialize(stream, TLRPC.User::TLdeserialize, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            throw new UnsupportedOperationException();
        }
    }

    public static class TL_wallet_getTransactions extends TLMethod<TL_wallet_transactions> {
        public static final int constructor = CONSTRUCTOR_getTransactions;
        public boolean inbound;
        public boolean outbound;
        public String offset;
        public int limit;

        public TL_wallet_transactions deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TL_wallet_transactions.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            int flags = 0;
            flags = setFlag(flags, FLAG_0, inbound);
            flags = setFlag(flags, FLAG_1, outbound);
            stream.writeInt32(flags);
            stream.writeString(offset != null ? offset : "");
            stream.writeInt32(limit);
        }
    }

    public static class TL_wallet_sendTransfer extends TLMethod<TLRPC.Updates> {
        public static final int constructor = CONSTRUCTOR_sendTransfer;
        public byte[] data_normal;
        public byte[] data_gasless;
        public TLRPC.InputUser user_id;
        public long random_id;

        public TLRPC.Updates deserializeResponseT(InputSerializedData stream, int constructor, boolean exception) {
            return TLRPC.Updates.TLdeserialize(stream, constructor, exception);
        }

        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            final int flags = setFlag(0, FLAG_0, data_gasless != null);
            stream.writeInt32(flags);
            stream.writeByteArray(data_normal);
            if (data_gasless != null) {
                stream.writeByteArray(data_gasless);
            }
            user_id.serializeToStream(stream);
            stream.writeInt64(random_id);
        }
    }

    public static class card extends TLObject {
        public static final int constructor = 0x8ed043b1;

        public ArrayList<cardSticker> stickers = new ArrayList<>();
        public nftItem bg_nft_item;
        public String address;
        public long balance;

        public static card TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final card result = card.constructor != constructor ? null : new card();
            return TLdeserialize(card.class, result, stream, constructor, exception);
        }

        @Override
        public void readParams(InputSerializedData stream, boolean exception) {
            int flags = stream.readInt32(exception);
            if (hasFlag(flags, FLAG_0)) {
                stickers = Vector.deserialize(stream, cardSticker::TLdeserialize, exception);
            }
            if (hasFlag(flags, FLAG_1)) {
                bg_nft_item = nftItem.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            address = stream.readString(exception);
            balance = stream.readInt64(exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            int flags = 0;
            flags = setFlag(flags, FLAG_0, stickers != null && !stickers.isEmpty());
            flags = setFlag(flags, FLAG_1, bg_nft_item != null);
            stream.writeInt32(flags);
            if (hasFlag(flags, FLAG_0)) {
                Vector.serialize(stream, stickers);
            }
            if (hasFlag(flags, FLAG_1)) {
                bg_nft_item.serializeToStream(stream);
            }
            stream.writeString(address);
            stream.writeInt64(balance);
        }
    }

    public static class cardSticker extends TLObject {
        public static final int constructor = 0xf3010cba;

        public TL_stories.MediaAreaCoordinates coordinates;
        public nftItem nft;

        public static cardSticker TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final cardSticker result = cardSticker.constructor != constructor ? null : new cardSticker();
            return TLdeserialize(cardSticker.class, result, stream, constructor, exception);
        }

        @Override
        public void readParams(InputSerializedData stream, boolean exception) {
            coordinates = TL_stories.MediaAreaCoordinates.TLdeserialize(stream, stream.readInt32(exception), exception);
            nft = nftItem.TLdeserialize(stream, stream.readInt32(exception), exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            coordinates.serializeToStream(stream);
            nft.serializeToStream(stream);
        }
    }

    public static class inputTonConnectOauthSession extends TLObject {
        public static final int constructor = 0x629f66ce;

        public long session_id;
        public byte[] challenge_answer;
        public byte[] body;
        public walletOwnershipProof proof;

        public static inputTonConnectOauthSession TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final inputTonConnectOauthSession result = inputTonConnectOauthSession.constructor != constructor ? null : new inputTonConnectOauthSession();
            return TLdeserialize(inputTonConnectOauthSession.class, result, stream, constructor, exception);
        }

        @Override
        public void readParams(InputSerializedData stream, boolean exception) {
            session_id = stream.readInt64(exception);
            challenge_answer = stream.readByteArray(exception);
            body = stream.readByteArray(exception);
            proof = walletOwnershipProof.TLdeserialize(stream, stream.readInt32(exception), exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt64(session_id);
            stream.writeByteArray(challenge_answer);
            stream.writeByteArray(body);
            proof.serializeToStream(stream);
        }
    }

    public static class nftAttribute extends TLObject {
        public static final int constructor = 0x4c1ef10e;

        public String trait_type;
        public String value;

        public static nftAttribute TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final nftAttribute result = nftAttribute.constructor != constructor ? null : new nftAttribute();
            return TLdeserialize(nftAttribute.class, result, stream, constructor, exception);
        }

        @Override
        public void readParams(InputSerializedData stream, boolean exception) {
            trait_type = stream.readString(exception);
            value = stream.readString(exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeString(trait_type);
            stream.writeString(value);
        }
    }

    public static class nftItem extends TLObject {
        public static final int constructor = 0x173dfaf3;

        public String collection_address;
        public String address;
        public String owner_address;
        public String index;
        public String name;
        public String description;
        public TLRPC.WebDocument image;
        public TLRPC.WebDocument image_small;
        public TLRPC.WebDocument content_url;
        public TLRPC.WebDocument lottie;
        public ArrayList<nftAttribute> attributes = new ArrayList<>();
        public TLRPC.TL_dataJSON extra;
        public TL_stars.StarGift gift;

        public static nftItem TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final nftItem result = nftItem.constructor != constructor ? null : new nftItem();
            return TLdeserialize(nftItem.class, result, stream, constructor, exception);
        }

        @Override
        public void readParams(InputSerializedData stream, boolean exception) {
            int flags = stream.readInt32(exception);
            if (hasFlag(flags, FLAG_0)) {
                collection_address = stream.readString(exception);
            }
            address = stream.readString(exception);
            owner_address = stream.readString(exception);
            index = stream.readString(exception);
            if (hasFlag(flags, FLAG_1)) {
                name = stream.readString(exception);
            }
            if (hasFlag(flags, FLAG_2)) {
                description = stream.readString(exception);
            }
            if (hasFlag(flags, FLAG_3)) {
                image = TLRPC.WebDocument.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_4)) {
                image_small = TLRPC.WebDocument.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_5)) {
                content_url = TLRPC.WebDocument.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_6)) {
                lottie = TLRPC.WebDocument.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_7)) {
                attributes = Vector.deserialize(stream, nftAttribute::TLdeserialize, exception);
            }
            if (hasFlag(flags, FLAG_8)) {
                extra = TLRPC.TL_dataJSON.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_9)) {
                gift = TL_stars.StarGift.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            int flags = 0;
            flags = setFlag(flags, FLAG_0, collection_address != null);
            flags = setFlag(flags, FLAG_1, name != null);
            flags = setFlag(flags, FLAG_2, description != null);
            flags = setFlag(flags, FLAG_3, image != null);
            flags = setFlag(flags, FLAG_4, image_small != null);
            flags = setFlag(flags, FLAG_5, content_url != null);
            flags = setFlag(flags, FLAG_6, lottie != null);
            flags = setFlag(flags, FLAG_7, attributes != null && !attributes.isEmpty());
            flags = setFlag(flags, FLAG_8, extra != null);
            flags = setFlag(flags, FLAG_9, gift != null);
            stream.writeInt32(flags);
            if (hasFlag(flags, FLAG_0)) {
                stream.writeString(collection_address);
            }
            stream.writeString(address);
            stream.writeString(owner_address);
            stream.writeString(index);
            if (hasFlag(flags, FLAG_1)) {
                stream.writeString(name);
            }
            if (hasFlag(flags, FLAG_2)) {
                stream.writeString(description);
            }
            if (hasFlag(flags, FLAG_3)) {
                image.serializeToStream(stream);
            }
            if (hasFlag(flags, FLAG_4)) {
                image_small.serializeToStream(stream);
            }
            if (hasFlag(flags, FLAG_5)) {
                content_url.serializeToStream(stream);
            }
            if (hasFlag(flags, FLAG_6)) {
                lottie.serializeToStream(stream);
            }
            if (hasFlag(flags, FLAG_7)) {
                Vector.serialize(stream, attributes);
            }
            if (hasFlag(flags, FLAG_8)) {
                extra.serializeToStream(stream);
            }
            if (hasFlag(flags, FLAG_9)) {
                gift.serializeToStream(stream);
            }
        }

        public boolean isGift() {
            return (
                content_url != null && content_url.url != null && content_url.url.startsWith("https://nft.fragment.com/gift/") ||
                image != null && image.url != null && image.url.startsWith("https://nft.fragment.com/gift/")
            );
        }
        public boolean isUsername() {
            return (
                content_url != null && content_url.url != null && content_url.url.startsWith("https://nft.fragment.com/username/") ||
                image != null && image.url != null && image.url.startsWith("https://nft.fragment.com/username/")
            );
        }
        public boolean isPhoneNumber() {
            return (
                content_url != null && content_url.url != null && content_url.url.startsWith("https://nft.fragment.com/number/") ||
                image != null && image.url != null && image.url.startsWith("https://nft.fragment.com/number/")
            );
        }
    }

    public static class walletOwnershipProof extends TLObject {
        public static final int constructor = 0x60bccb0d;

        public int timestamp;
        public byte[] signature;

        public static walletOwnershipProof TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final walletOwnershipProof result = walletOwnershipProof.constructor != constructor ? null : new walletOwnershipProof();
            return TLdeserialize(walletOwnershipProof.class, result, stream, constructor, exception);
        }

        @Override
        public void readParams(InputSerializedData stream, boolean exception) {
            timestamp = stream.readInt32(exception);
            signature = stream.readByteArray(exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            stream.writeInt32(timestamp);
            stream.writeByteArray(signature);
        }
    }

    public static class tonConnectManifest extends TLObject {
        public static final int constructor = 0x12229264;

        public static tonConnectManifest TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final tonConnectManifest result = tonConnectManifest.constructor != constructor ? null : new tonConnectManifest();
            return TLdeserialize(tonConnectManifest.class, result, stream, constructor, exception);
        }

        public String url;
        public String name;
        public TLRPC.WebDocument icon;

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            int flags = 0;
            flags = setFlag(flags, FLAG_0, icon != null);
            stream.writeInt32(flags);
            stream.writeString(url);
            stream.writeString(name);
            if (hasFlag(flags, FLAG_0)) {
                icon.serializeToStream(stream);
            }
        }

        @Override
        public void readParams(InputSerializedData stream, boolean exception) {
            int flags = stream.readInt32(exception);
            url = stream.readString(exception);
            name = stream.readString(exception);
            if (hasFlag(flags, FLAG_0)) {
                icon = TLRPC.WebDocument.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
        }
    }

    public static class tonConnectSession extends TLObject {
        public static final int constructor = 0x126556c6;

        public boolean pending;
        public boolean closing;
        public boolean closed;
        public long id;
        public String dapp_client_id;
        public String client_id;
        public byte[] nonce;
        public tonConnectManifest manifest;
        public Integer manifest_error;
        public int date;

        public static tonConnectSession TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final tonConnectSession result = tonConnectSession.constructor != constructor ? null : new tonConnectSession();
            return TLdeserialize(tonConnectSession.class, result, stream, constructor, exception);
        }

        @Override
        public void readParams(InputSerializedData stream, boolean exception) {
            int flags = stream.readInt32(exception);
            pending = hasFlag(flags, FLAG_0);
            closing = hasFlag(flags, FLAG_1);
            closed = hasFlag(flags, FLAG_2);
            id = stream.readInt64(exception);
            dapp_client_id = stream.readString(exception);
            if (hasFlag(flags, FLAG_3)) {
                client_id = stream.readString(exception);
            }
            nonce = stream.readByteArray(exception);
            if (hasFlag(flags, FLAG_4)) {
                manifest = tonConnectManifest.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
            if (hasFlag(flags, FLAG_5)) {
                manifest_error = stream.readInt32(exception);
            }
            date = stream.readInt32(exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            int flags = 0;
            flags = setFlag(flags, FLAG_0, pending);
            flags = setFlag(flags, FLAG_1, closing);
            flags = setFlag(flags, FLAG_2, closed);
            flags = setFlag(flags, FLAG_3, client_id != null);
            flags = setFlag(flags, FLAG_4, manifest != null);
            flags = setFlag(flags, FLAG_5, manifest_error != null);
            stream.writeInt32(flags);
            stream.writeInt64(id);
            stream.writeString(dapp_client_id);
            if (hasFlag(flags, FLAG_3)) {
                stream.writeString(client_id);
            }
            stream.writeByteArray(nonce);
            if (hasFlag(flags, FLAG_4)) {
                manifest.serializeToStream(stream);
            }
            if (hasFlag(flags, FLAG_5)) {
                stream.writeInt32(manifest_error);
            }
            stream.writeInt32(date);
        }
    }

    public static class walletTransaction extends TLObject {
        public static final int constructor = 0x952dc143;

        public static walletTransaction TLdeserialize(InputSerializedData stream, int constructor, boolean exception) {
            final walletTransaction result = walletTransaction.constructor != constructor ? null : new walletTransaction();
            return TLdeserialize(walletTransaction.class, result, stream, constructor, exception);
        }

        public boolean incoming;
        public boolean failed;
        public boolean key_change;
        public boolean comment_encrypted;
        public boolean gasless;
        public String id;
        public long amount;
        public long fee;
        public int date;
        public WalletTransactionPeer peer;
        public String comment;
        public String tx_hash;
        public nftItem nft;

        public boolean comment_encrypted_preparing; //custom, comment still contains local plaintext
        public boolean pending; //custom
        public boolean preview; //custom
        public boolean feeUnknown; //custom
        public String traceFeesNanograms; //custom
        public long validUntil; //custom
        public boolean traceSucceeded; //custom
        public boolean traceIncomplete; //custom
        public String operationId; //custom
        public long random_id; //custom, not serialized
        public int localMessageId; //custom, local chat message used by the send flight
        public String messageHash; //custom
        public String gaslessMessageBodyHash; //custom
        public String normalMessageBodyHash; //custom

        @Override
        public void readParams(InputSerializedData stream, boolean exception) {
            int flags = stream.readInt32(exception);
            incoming = hasFlag(flags, FLAG_0);
            gasless = hasFlag(flags, FLAG_1);
            failed = hasFlag(flags, FLAG_2);
            key_change = hasFlag(flags, FLAG_5);
            comment_encrypted = hasFlag(flags, FLAG_6);
            id = stream.readString(exception);
            amount = stream.readInt64(exception);
            fee = stream.readInt64(exception);
            date = stream.readInt32(exception);
            peer = WalletTransactionPeer.TLdeserialize(stream, stream.readInt32(exception), exception);
            if (hasFlag(flags, FLAG_3)) {
                comment = stream.readString(exception);
            }
            if (hasFlag(flags, FLAG_4)) {
                tx_hash = stream.readString(exception);
            }
            if (hasFlag(flags, FLAG_7)) {
                nft = nftItem.TLdeserialize(stream, stream.readInt32(exception), exception);
            }
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(constructor);
            int flags = 0;
            flags = setFlag(flags, FLAG_0, incoming);
            flags = setFlag(flags, FLAG_1, gasless);
            flags = setFlag(flags, FLAG_2, failed);
            flags = setFlag(flags, FLAG_3, comment != null);
            flags = setFlag(flags, FLAG_4, tx_hash != null);
            flags = setFlag(flags, FLAG_5, key_change);
            flags = setFlag(flags, FLAG_6, comment_encrypted);
            flags = setFlag(flags, FLAG_7, nft != null);
            stream.writeInt32(flags);
            stream.writeString(id);
            stream.writeInt64(amount);
            stream.writeInt64(fee);
            stream.writeInt32(date);
            peer.serializeToStream(stream);
            if (hasFlag(flags, FLAG_3)) {
                stream.writeString(comment);
            }
            if (hasFlag(flags, FLAG_4)) {
                stream.writeString(tx_hash);
            }
            if (hasFlag(flags, FLAG_7)) {
                nft.serializeToStream(stream);
            }
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof walletTransaction)) return false;
            final walletTransaction t = (walletTransaction) obj;
            return
                this.incoming == t.incoming &&
                this.pending == t.pending &&
                this.key_change == t.key_change &&
                this.failed == t.failed &&
                this.amount == t.amount &&
                this.fee == t.fee &&
                this.date == t.date &&
                peerEquals(this.peer, t.peer) &&
                this.comment_encrypted == t.comment_encrypted &&
                this.comment_encrypted_preparing == t.comment_encrypted_preparing &&
                this.preview == t.preview && //custom
                this.feeUnknown == t.feeUnknown && //custom
                this.validUntil == t.validUntil && //custom
                this.traceSucceeded == t.traceSucceeded && //custom
                this.traceIncomplete == t.traceIncomplete; //custom
        }

        private static boolean peerEquals(WalletTransactionPeer a, WalletTransactionPeer b) {
            return a == b || (a != null && b != null && a.equals(b));
        }

        public boolean set(walletTransaction t) {
            // assuming id is the same
            if (
                this.incoming != t.incoming ||
                this.pending != t.pending ||
                this.key_change != t.key_change ||
                this.failed != t.failed ||
                this.amount != t.amount ||
                this.fee != t.fee ||
                this.date != t.date ||
                !peerEquals(this.peer, t.peer) ||
                this.comment_encrypted != t.comment_encrypted ||
                this.comment_encrypted_preparing != t.comment_encrypted_preparing ||
                this.preview != t.preview || //custom
                this.feeUnknown != t.feeUnknown || //custom
                this.validUntil != t.validUntil || //custom
                this.traceSucceeded != t.traceSucceeded || //custom
                this.traceIncomplete != t.traceIncomplete //custom
            ) {
                this.incoming = t.incoming;
                this.pending = t.pending;
                this.key_change = t.key_change;
                this.failed = t.failed;
                this.amount = t.amount;
                this.fee = t.fee;
                this.date = t.date;
                this.peer = t.peer;
                this.comment_encrypted = t.comment_encrypted;
                this.comment_encrypted_preparing = t.comment_encrypted_preparing;
                this.comment = t.comment;
                this.tx_hash = t.tx_hash;
                this.nft = t.nft;
                this.preview = t.preview; //custom
                this.feeUnknown = t.feeUnknown; //custom
                this.traceFeesNanograms = t.traceFeesNanograms; //custom
                this.validUntil = t.validUntil; //custom
                this.traceSucceeded = t.traceSucceeded; //custom
                this.traceIncomplete = t.traceIncomplete; //custom
                this.operationId = t.operationId; //custom
                this.messageHash = t.messageHash; //custom
                return true;
            }
            return false;
        }
    }
}
