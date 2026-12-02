package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

/**
 * The shared list row on a Cat page: a glass panel carrying a leading slot
 * (avatar / icon / rank), title + subtitle and a trailing value with an
 * optional action.
 *
 * <p>It extends {@link CatGlassCell} so a pushed page reads as the same world as
 * the hub it came from, instead of reverting to the app's flat list rows.
 */
public class CatRowCell extends CatGlassCell {

    private static final int CELL_HEIGHT = CatDims.ROW_H;

    private final TextView rankView;
    private final TextView titleView;
    private final TextView subView;
    private final TextView valueView;
    private final TextView actionView;
    private final TextView badgeView;

    private final android.widget.FrameLayout lead;
    private final BackupImageView avatar;
    private final ImageView icon;
    private final TextView leadText;
    private final AvatarDrawable avatarDrawable = new AvatarDrawable();

    public CatRowCell(Context c) {
        this(c, CELL_HEIGHT);
    }

    protected CatRowCell(Context c, int heightDp) {
        super(c, heightDp);

        rankView = CatUi.text(c, CatDims.SP_TITLE, true, CatColors.ink());
        rankView.setGravity(Gravity.CENTER);
        rankView.setVisibility(GONE);

        lead = new android.widget.FrameLayout(c);
        avatar = new BackupImageView(c);
        avatar.setRoundRadius(dp(23));
        icon = new ImageView(c);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        leadText = CatUi.text(c, 20, true, CatColors.ink());
        leadText.setGravity(Gravity.CENTER);
        lead.addView(avatar, LayoutHelper.createFrame(46, 46, Gravity.CENTER));
        lead.addView(icon, LayoutHelper.createFrame(28, 28, Gravity.CENTER));
        lead.addView(leadText, LayoutHelper.createFrame(46, 46, Gravity.CENTER));

        titleView = CatUi.text(c, CatDims.SP_TITLE, true, CatColors.ink());
        subView = CatUi.text(c, CatDims.SP_SUB, false, CatColors.muted());
        badgeView = CatUi.text(c, 10.5f, true, CatColors.onFill());
        badgeView.setGravity(Gravity.CENTER);
        badgeView.setPadding(dp(7), 0, dp(7), 0);
        badgeView.setVisibility(GONE);

        valueView = CatUi.text(c, CatDims.SP_TITLE, true, CatColors.ink());
        actionView = CatUi.button(c, "", 0xFFFF4FD8, false);
        actionView.setVisibility(GONE);

        final LinearLayout titleRow = new LinearLayout(c);
        titleRow.setGravity(CatRtl.start() | Gravity.CENTER_VERTICAL);
        titleView.setLayoutParams(LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        badgeView.setLayoutParams(CatRtl.linear(
                LayoutHelper.WRAP_CONTENT, 18, Gravity.CENTER_VERTICAL, 6, 0, 0, 0));
        CatUi.addLogical(titleRow, titleView, badgeView);

        final LinearLayout textCol = new LinearLayout(c);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(CatRtl.start());
        textCol.addView(titleRow, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        textCol.addView(subView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        final LinearLayout trail = new LinearLayout(c);
        trail.setOrientation(LinearLayout.VERTICAL);
        trail.setGravity(CatRtl.end());
        trail.addView(valueView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        trail.addView(actionView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, 28, 0, 5, 0, 0));

        rankView.setLayoutParams(LayoutHelper.createLinear(26, LayoutHelper.WRAP_CONTENT));
        lead.setLayoutParams(CatRtl.linear(46, 46, Gravity.CENTER_VERTICAL, 0, 0, 10, 0));
        textCol.setLayoutParams(LayoutHelper.createLinear(
                0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));
        trail.setLayoutParams(CatRtl.linear(LayoutHelper.WRAP_CONTENT,
                LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 10, 0, 0, 0));

        final LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        CatUi.addLogical(row, rankView, lead, textCol, trail);
        final int edge = contentEdgeDp();
        addView(row, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER_VERTICAL,
                edge, VGAP_DP, edge, VGAP_DP + DROP_DP));
    }

    // ---- leading slot ----

    public CatRowCell leadAvatar(long userId, String name) {
        avatar.setVisibility(VISIBLE);
        icon.setVisibility(GONE);
        leadText.setVisibility(GONE);
        lead.setBackground(null);
        CatUi.bindAvatar(avatar, avatarDrawable, userId, name);
        return this;
    }

    public CatRowCell leadIcon(int res, int ignoredAccent) {
        avatar.setVisibility(GONE);
        icon.setVisibility(VISIBLE);
        leadText.setVisibility(GONE);
        icon.setImageResource(res);
        // These are the app's own menu glyphs: monochrome by design, so they take
        // the page's ink and stay legible on either theme.
        icon.setColorFilter(CatColors.ink(), android.graphics.PorterDuff.Mode.SRC_IN);
        lead.setBackground(CatUi.pill(0x00000000, CatColors.hair(), CatDims.R_PLATE));
        return this;
    }

    public CatRowCell leadGlyph(String glyph, int ignoredAccent) {
        avatar.setVisibility(GONE);
        icon.setVisibility(GONE);
        leadText.setVisibility(VISIBLE);
        leadText.setText(glyph);
        leadText.setTextColor(CatColors.ink());
        leadText.setTextDirection(View.TEXT_DIRECTION_LTR);
        lead.setBackground(CatUi.pill(0x00000000, CatColors.hair(), CatUi.R_PLATE));
        return this;
    }

    public CatRowCell rank(int rank) {
        rankView.setVisibility(rank > 0 ? VISIBLE : GONE);
        rankView.setText(CatUi.num(rank));
        rankView.setTextColor(rank <= 3 ? CatColors.ink() : CatColors.muted());
        return this;
    }

    // ---- content ----

    public CatRowCell texts(CharSequence t, CharSequence s) {
        titleView.setText(t);
        subView.setText(s);
        return this;
    }

    public CatRowCell ltrTitle(boolean ltr) {
        titleView.setTextDirection(ltr ? View.TEXT_DIRECTION_LTR : View.TEXT_DIRECTION_ANY_RTL);
        return this;
    }

    public CatRowCell badge(CharSequence text, int color) {
        badgeView.setVisibility(text == null ? GONE : VISIBLE);
        if (text != null) {
            badgeView.setText(text);
            badgeView.setTextColor(CatColors.ink());
            badgeView.setBackground(CatUi.pill(0x00000000, CatColors.hair(), 6));
        }
        return this;
    }

    public CatRowCell value(CharSequence text, int color) {
        valueView.setVisibility(text == null ? GONE : VISIBLE);
        if (text != null) {
            valueView.setText(text);
            valueView.setTextColor(color);
        }
        return this;
    }

    public CatRowCell action(CharSequence label, boolean ghost, int color, View.OnClickListener l) {
        actionView.setVisibility(label == null ? GONE : VISIBLE);
        if (label != null) {
            actionView.setText(label);
            actionView.setTextColor(ghost ? CatColors.ink() : CatColors.onFill());
            actionView.setBackground(ghost
                    ? CatUi.pill(0x00000000, CatColors.hair(), CatDims.R_PILL)
                    : CatUi.pill(CatColors.fill(), 0, CatDims.R_PILL));
            actionView.setOnClickListener(l);
        }
        return this;
    }
}