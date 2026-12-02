package org.telegram.ui.Components.glass;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.time.JalaliCalendar;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Every left/right decision on the hub goes through this class. The fork forces
 * {@link LocaleController#isRTL} to false for Persian, so {@code Gravity.START},
 * {@code marginStart} and {@code setLayoutDirection} are all useless here.
 * {@link CatDirection#isRtl} reads the real language instead.
 */
public final class CatRtl {
    private CatRtl() {}

    public static boolean rtl() {
        return CatDirection.isRtl();
    }

    /** Physical gravity of the reading-start side (right in RTL). */
    public static int start() {
        return rtl() ? Gravity.RIGHT : Gravity.LEFT;
    }

    /** Physical gravity of the reading-end side (left in RTL). */
    public static int end() {
        return rtl() ? Gravity.LEFT : Gravity.RIGHT;
    }

    /**
     * Frame params anchored to the logical START or END edge.
     * edgeDp is the gap from the anchored edge, farDp the gap on the opposite side.
     */
    public static FrameLayout.LayoutParams frame(int w, int h, int vGravity, boolean anchorStart,
                                          int edgeDp, int farDp, int topDp, int bottomDp) {
        final int g = (anchorStart ? start() : end()) | vGravity;
        final boolean anchoredLeft = anchorStart != rtl();
        return LayoutHelper.createFrame(w, h, g,
                anchoredLeft ? edgeDp : farDp, topDp,
                anchoredLeft ? farDp : edgeDp, bottomDp);
    }

    /** Linear params with logical margins: startDp is the gap on the reading-start side. */
    public static LinearLayout.LayoutParams linear(int w, int h, int gravity,
                                            int startDp, int topDp, int endDp, int bottomDp) {
        return LayoutHelper.createLinear(w, h, gravity,
                rtl() ? endDp : startDp, topDp, rtl() ? startDp : endDp, bottomDp);
    }

    /** Text and vertical alignment in one call, for every label on the hub. */
    public static void alignStart(TextView tv, int vGravity) {
        tv.setGravity(start() | vGravity);
        tv.setTextDirection(rtl() ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
    }

    public static String chevron() {
        return rtl() ? "‹" : "›";
    }

    /** Persian thousands separator in RTL, comma otherwise. */
    public static char thousands() {
        return rtl() ? '٬' : ',';
    }

    /** Long value rendered with locale digits and the correct separator. */
    public static String number(long value) {
        final String formatted = LocaleController.formatNumber(value, thousands());
        return rtl() ? JalaliCalendar.persianDigits(formatted) : formatted;
    }

    /** String with every ASCII digit replaced by its Persian equivalent (RTL only). */
    public static String faDigits(String s) {
        return rtl() ? JalaliCalendar.persianDigits(s) : s;
    }
}