package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.telegram.messenger.R;
import org.telegram.ui.Components.LayoutHelper;

/**
 * A row of the market's square category tiles: one, two or three of them side by
 * side, each a {@link CatFeatureCard} so a tile here looks exactly like a tile
 * on the hub.
 *
 * <p>The tiles are built once per row type with a fixed count, so a recycled row
 * can never end up with a different number of children than its type expects.
 */
public class CatTilesCell extends FrameLayout {

    /** Matches the hub's grid margins so both pages are inset by the same amount. */
    private static final int SIDE_DP = CatDims.PAGE;

    public interface Listener {
        void onTile(int kind);
    }

    /** A single full-width tile, for a row that holds only one category. */
    private final boolean wide;
    /** The row's own height: a tile must not be sized by its content. */
    private final int heightDp;

    private final CatFeatureCard[] cards;
    private Listener listener;

    public void setListener(Listener l) {
        listener = l;
    }

    /**
     * @param firstKind the {@code CatModels.KIND_*} the first tile opens; each
     *                  following tile steps to the next kind
     * @param count     how many tiles this row holds
     */
    public CatTilesCell(Context c, int firstKind, int count) {
        super(c);
        setBackground(null);
        cards = new CatFeatureCard[count];
        wide = count == 1;
        this.heightDp = wide ? CatDims.TILE_WIDE_H : CatDims.TILE_H;

        final LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < count; i++) {
            final int kind = firstKind + i;
            final CatFeatureCard card = new CatFeatureCard(c, iconFor(kind), 0, "", "");
            if (wide) {
                // A lone category reads better as a banner than as a square
                // stretched across the screen.
                card.wide();
            }
            card.setTag(kind);
            card.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onTile((Integer) v.getTag());
                }
            });
            cards[i] = card;
            final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) {
                lp.setMarginStart(dp(CatDims.GAP));
            }
            row.addView(card, lp);
        }
        addView(row, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL,
                SIDE_DP, 3, SIDE_DP, 3));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec,
                MeasureSpec.makeMeasureSpec(dp(heightDp), MeasureSpec.EXACTLY));
    }

    public static int iconFor(int kind) {
        return CatIcons.forKind(kind);
    }

    public void set(int index, CharSequence title, CharSequence sub) {
        if (index >= 0 && index < cards.length) {
            cards[index].setTexts(title, sub);
        }
    }
}
