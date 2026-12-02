package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;

/**
 * Small helpers shared by the Cat pages: monochrome text, hairline surfaces and
 * outline buttons. No accent colours — the pages take their tone from the theme's
 * own black and white and let the hairline do the structuring.
 */
public final class CatUi {
    private CatUi() {}

    public static final float R_CARD = 18f;
    public static final float R_ROW = 14f;
    public static final float R_PLATE = 12f;
    public static final float R_PILL = 99f;

    public static Typeface bold() {
        return AndroidUtilities.getTypeface("fonts/rmedium.ttf");
    }

    /** Single-line, start-aligned label. */
    public static TextView text(Context c, float sp, boolean bold, int color) {
        final TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? bold() : Typeface.DEFAULT);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        CatRtl.alignStart(t, Gravity.CENTER_VERTICAL);
        return t;
    }

    /** Flat rounded fill with optional hairline (stroke == 0 for none). */
    public static GradientDrawable pill(int fill, int stroke, float radiusDp) {
        final GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        // A pill reads as a pill: keep the radius finite so the shape survives.
        d.setCornerRadius(dp(Math.min(radiusDp, 60f)));
        if (stroke != 0) {
            d.setStroke(Math.max(1, dp(1)), stroke);
        }
        return d;
    }

    /**
     * The design's single button style: filled with the ink colour and written in
     * the surface colour, or a hairline outline with muted ink.
     */
    public static TextView button(Context c, CharSequence label, int ignoredAccent, boolean outline) {
        final TextView b = text(c, 13f, true, outline ? CatColors.muted() : CatColors.onFill());
        b.setGravity(Gravity.CENTER);
        b.setText(label);
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setBackground(outline
                ? pill(0x00000000, CatColors.hair(), R_PILL)
                : pill(CatColors.fill(), 0, R_PILL));
        b.setClickable(true);
        return b;
    }

    /** LinearLayout does not mirror in this app: reverse the children by hand in RTL. */
    public static void addLogical(LinearLayout row, View... logical) {
        if (CatRtl.rtl()) {
            for (int i = logical.length - 1; i >= 0; i--) {
                row.addView(logical[i]);
            }
        } else {
            for (View v : logical) {
                row.addView(v);
            }
        }
    }

    /** One number format for the whole hub: Persian digits and separator under RTL. */
    public static String num(long v) {
        return CatRtl.number(v);
    }

    /** The percent sign in the page's own script. */
    public static String percent() {
        return CatRtl.rtl() ? "٪" : "%";
    }

    /** A price with the unit for its kind: numbers are quoted flat, names in Tomo. */
    public static String priceLabel(long price, int kind) {
        if (kind == CatModels.KIND_NUMBER) {
            return CatText.get(R.string.CatMarketNumberSub);
        }
        return num(price) + " " + CatText.get(R.string.CatTomo);
    }

    /**
     * How long ago something happened, in the user's own language.
     *
     * <p>Relative time is a UI concern, not a data one: the provider sends a
     * timestamp and this decides the words, so the label can never arrive in
     * whatever language the server happens to speak.
     */
    public static CharSequence ago(long whenMs) {
        final long diff = Math.max(0, System.currentTimeMillis() - whenMs);
        final long min = diff / 60_000L;
        if (min < 1) {
            return CatText.get(R.string.CatAgoNow);
        }
        if (min < 60) {
            return CatText.format(R.string.CatAgoMinutes, num(min));
        }
        final long hours = min / 60;
        if (hours < 24) {
            return CatText.format(R.string.CatAgoHours, num(hours));
        }
        final long days = hours / 24;
        if (days < 30) {
            return CatText.format(R.string.CatAgoDays, num(days));
        }
        return CatText.format(R.string.CatAgoMonths, num(days / 30));
    }

    /**
     * A countdown for an auction, phrased rather than colon-separated: "2:57"
     * reads as a clock time and says nothing about what it is counting.
     */
    public static CharSequence countdown(long endsMs) {
        final long left = Math.max(0, endsMs - System.currentTimeMillis());
        final long min = left / 60_000L;
        if (min < 1) {
            return CatText.get(R.string.CatAuctionEnded);
        }
        if (min < 60) {
            return CatText.format(R.string.CatLeftMinutes, num(min));
        }
        final long hours = min / 60;
        if (hours < 24) {
            return CatText.format(R.string.CatLeftHours, num(hours));
        }
        return CatText.format(R.string.CatLeftDays, num(hours / 24));
    }

    /**
     * Avatar for a user id. Falls back to a name-only avatar when the user is
     * not loaded yet, so a recycled row never shows a stale picture.
     */
    public static void bindAvatar(BackupImageView view, AvatarDrawable drawable, long userId, String name) {
        final int account = UserConfig.selectedAccount;
        final TLRPC.User u = MessagesController.getInstance(account).getUser(userId);
        if (u != null) {
            drawable.setInfo(account, u);
            view.setForUserOrChat(u, drawable);
        } else {
            drawable.setInfo(userId, name, null);
            view.setImageDrawable(drawable);
        }
    }
}