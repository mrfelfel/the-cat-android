package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.messenger.R;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

/**
 * The hub's one mission: get the user into Vibe Market.
 *
 * <p>Deliberately not a tile among tiles — the widest element on the page and
 * the only one with a filled call to action, so the eye lands here before the
 * grid.
 *
 * <p>Laid out as one column with a weighted spacer, the same construction as
 * {@link CatFeatureCard}: title and subtitle at the top, the button row at the
 * bottom, and a spacer between them absorbing whatever height the row is given.
 * Nothing is pinned to a corner, so no copy length can collide with anything.
 */
public class CatMissionCard extends FrameLayout {

    private static final int EDGE_DP = 18;

    private final CatGlassPainter glass = new CatGlassPainter();
    private final AnimatedFloat press = new AnimatedFloat(this, 140, CubicBezierInterpolator.EASE_OUT);
    private float pressTarget;
    private final TextView title, sub, cta, count;

    public CatMissionCard(Context c) {
        super(c);
        setWillNotDraw(false);
        setClickable(true);

        title = CatUi.text(c, CatDims.SP_HERO, true, CatColors.ink());
        title.setText(CatText.get(R.string.CatMissionTitle));

        sub = CatUi.text(c, CatDims.SP_SUB, false, CatColors.muted());
        sub.setText(CatText.get(R.string.CatMissionSub));
        sub.setMaxLines(2);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setLineSpacing(dpf2(1f), CatDims.LINE);

        count = CatUi.text(c, CatDims.SP_LABEL, false, CatColors.faint());
        count.setMaxLines(1);
        count.setLayoutParams(CatRtl.linear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL, 12, 0, 0, 0));

        cta = CatUi.button(c, CatText.get(R.string.CatMissionCta), 0, false);

        final LinearLayout buttonRow = new LinearLayout(c);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.CENTER_VERTICAL);
        CatUi.addLogical(buttonRow, cta, count);

        final LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(CatRtl.start());
        column.addView(title, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        column.addView(sub, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, CatDims.TEXT_GAP, 0, 0));
        column.addView(new View(c), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        column.addView(buttonRow, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        addView(column, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT,
                Gravity.TOP | Gravity.FILL_HORIZONTAL, EDGE_DP, EDGE_DP, EDGE_DP, EDGE_DP));
    }

    public CatMissionCard set(int listings) {
        count.setText(CatUi.num(listings) + " " + CatText.get(R.string.CatMissionItems));
        return this;
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        pressTarget = pressed ? 1f : 0f;
        invalidate();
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
        glass.draw(canvas, press.set(pressTarget));
    }
}
