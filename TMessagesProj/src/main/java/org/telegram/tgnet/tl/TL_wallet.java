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
}
