package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.messenger.R;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Stars and Tomo side by side, so the user always knows what they can spend.
 *
 * <p>Two currencies that never mix: Stars are the app's own and are spent inside
 * The Cat; Tomo is the TON/Gram balance Vibe Market prices in. They sit in one
 * strip but stay visually separate, each in its own panel.
 */
public class CatWalletStrip extends FrameLayout {

    private final CatGlassPainter starsGlass = new CatGlassPainter();
    private final CatGlassPainter tomoGlass = new CatGlassPainter();
    private final TextView starsValue, tomoValue;

    public CatWalletStrip(Context c) {
        super(c);
        setWillNotDraw(false);

        starsValue = CatUi.text(c, CatDims.SP_NUM, true, CatColors.ink());
        tomoValue = CatUi.text(c, CatDims.SP_NUM, true, CatColors.ink());

        final FrameLayout starsCell = cell(c, CatText.get(R.string.CatStars), starsValue);
        final FrameLayout tomoCell = cell(c, CatText.get(R.string.CatTomo), tomoValue);

        final LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(starsCell, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        final LinearLayout.LayoutParams tomoLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        tomoLp.setMarginStart(dp(CatDims.GAP));
        row.addView(tomoCell, tomoLp);

        addView(row, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL,
                CatDims.BODY_INSET, CatDims.ROW_VGAP, CatDims.BODY_INSET, CatDims.ROW_VGAP));
    }

    private FrameLayout cell(Context c, String label, TextView value) {
        final TextView l = CatUi.text(c, CatDims.SP_LABEL, false, CatColors.muted());
        l.setText(label);

        final LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(CatRtl.start());
        col.addView(l, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        col.addView(value, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        final FrameLayout cell = new FrameLayout(c);
        cell.addView(col, CatRtl.frame(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, true,
                CatDims.CARD_PAD, CatDims.CARD_PAD, 0, 0));
        cell.setWillNotDraw(false);
        return cell;
    }

    public CatWalletStrip set(long stars, long tomo) {
        starsValue.setText(CatUi.num(stars));
        tomoValue.setText(CatUi.num(tomo));
        return this;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w <= 0 || h <= 0) {
            return;
        }
        final float mid = w / 2f;
        final float gap = dp(CatDims.GAP) / 2f;
        final float side = dp(CatDims.BODY_INSET);
        final float top = dp(CatDims.ROW_VGAP);
        starsGlass.layout(side, top, mid - gap, h - top, dp(CatDims.R_ROW), 0, 0f);
        tomoGlass.layout(mid + gap, top, w - side, h - top, dp(CatDims.R_ROW), 0, 0f);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        starsGlass.draw(canvas, 0f);
        tomoGlass.draw(canvas, 0f);
    }
}
