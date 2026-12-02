package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

/**
 * The facts about one item, inside a single panel.
 *
 * <p>A spec sheet, not a list: each line is a muted label on the reading-start
 * side and its value on the reading-end side, separated by hairlines rather than
 * by gaps. The owner line is the exception — it carries the person's real avatar,
 * because "who holds this" is the fact people care about most.
 */
public class CatDetailCard extends FrameLayout {

    private static final int ROW_H = 44;
    private static final int PAD_X = CatDims.CARD_PAD;
    private static final int PAD_Y = 6;

    private final CatGlassPainter glass = new CatGlassPainter();
    private final LinearLayout rows;
    private int rowCount;

    public CatDetailCard(Context c) {
        super(c);
        setWillNotDraw(false);

        rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        addView(rows, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.TOP | Gravity.FILL_HORIZONTAL, PAD_X, PAD_Y, PAD_X, PAD_Y));
    }

    /** A plain label/value line. */
    public CatDetailCard row(CharSequence label, CharSequence value) {
        return row(label, value, false);
    }

    /** A line whose value is Latin and must run left-to-right whatever the page does. */
    public CatDetailCard ltrRow(CharSequence label, CharSequence value) {
        return row(label, value, true);
    }

    private CatDetailCard row(CharSequence label, CharSequence value, boolean ltr) {
        dividerIfNeeded();

        final TextView l = CatUi.text(getContext(), CatDims.SP_SUB, false, CatColors.muted());
        l.setText(label);
        final TextView v = CatUi.text(getContext(), CatDims.SP_SUB, true, CatColors.ink());
        v.setText(value);
        v.setGravity(CatRtl.end() | Gravity.CENTER_VERTICAL);
        v.setTextDirection(ltr ? View.TEXT_DIRECTION_LTR
                : (CatRtl.rtl() ? View.TEXT_DIRECTION_ANY_RTL : View.TEXT_DIRECTION_LTR));

        final LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        l.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        v.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        CatUi.addLogical(row, l, v);
        addRow(row);
        return this;
    }

    /** The current owner, with their avatar. */
    public CatDetailCard ownerRow(CharSequence label, long userId, String name) {
        dividerIfNeeded();

        final TextView l = CatUi.text(getContext(), CatDims.SP_SUB, false, CatColors.muted());
        l.setText(label);

        final BackupImageView avatar = new BackupImageView(getContext());
        avatar.setRoundRadius(dp(14));
        final AvatarDrawable drawable = new AvatarDrawable();
        CatUi.bindAvatar(avatar, drawable, userId, name);

        final TextView v = CatUi.text(getContext(), CatDims.SP_SUB, true, CatColors.ink());
        v.setText("@" + name);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        v.setMaxLines(1);

        final LinearLayout person = new LinearLayout(getContext());
        person.setGravity(Gravity.CENTER_VERTICAL);
        avatar.setLayoutParams(CatRtl.linear(28, 28, Gravity.CENTER_VERTICAL, 0, 0, 8, 0));
        v.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        CatUi.addLogical(person, avatar, v);

        final LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        l.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        person.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        CatUi.addLogical(row, l, person);
        addRow(row);
        return this;
    }

    private void addRow(View row) {
        row.setLayoutParams(LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, ROW_H));
        rows.addView(row);
        rowCount++;
    }

    private void dividerIfNeeded() {
        if (rowCount == 0) {
            return;
        }
        final View d = new View(getContext());
        d.setBackgroundColor(CatColors.hair());
        d.setLayoutParams(LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));
        rows.addView(d);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w <= 0 || h <= 0) {
            return;
        }
        glass.layout(dpf2(CatDims.BODY_INSET), dpf2(CatDims.BODY_INSET),
                w - dpf2(CatDims.BODY_INSET), h - dpf2(CatDims.BODY_INSET + CatDims.SHADOW_DROP),
                dpf2(CatDims.R_CARD), 0, dpf2(CatDims.SHADOW_DROP));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        glass.draw(canvas, 0f);
    }
}
