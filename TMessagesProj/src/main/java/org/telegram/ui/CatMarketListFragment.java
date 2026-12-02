package org.telegram.ui;

import org.telegram.ui.Components.glass.CatColors;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.Components.glass.CatItem;
import org.telegram.ui.Components.glass.CatNumberFacts;
import org.telegram.ui.Components.glass.CatIcons;
import org.telegram.ui.Components.glass.CatModels;
import org.telegram.ui.Components.glass.CatRepo;
import org.telegram.ui.Components.glass.CatRowCell;
import org.telegram.ui.Components.glass.CatRtl;
import org.telegram.ui.Components.glass.CatSegmentedView;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.glass.CatUi;

import java.util.ArrayList;
import java.util.List;

/**
 * One category's stock: every username, every virtual number, or every gift.
 *
 * <p>The sorts differ by kind on purpose. A name's appeal is its length, so
 * "shortest" belongs there; a gift has no length to speak of, so it offers only
 * newest and cheapest. Showing a sort that means nothing is worse than showing
 * one fewer chip.
 */
public class CatMarketListFragment extends CatPageFragment {

    private static final int T_SORT = 0;
    private static final int T_ROW = 1;
    private static final int T_EMPTY = 2;

    private final int kind;
    private int sortIndex;

    private final List<CatModels.Listing> rows = new ArrayList<>();

    public CatMarketListFragment(int kind) {
        super();
        this.kind = kind;
    }

    /** Ordered to match the visible chips, so the index is the sort constant. */
    private int[] sorts() {
        if (kind == CatModels.KIND_COLLECTIBLE) {
            return new int[]{CatModels.SORT_NEW, CatModels.SORT_PRICE_ASC};
        }
        return new int[]{CatModels.SORT_NEW, CatModels.SORT_SHORTEST,
                CatModels.SORT_PRICE_DESC, CatModels.SORT_PRICE_ASC};
    }

    private String[] sortLabels() {
        if (kind == CatModels.KIND_COLLECTIBLE) {
            return new String[]{CatText.get(R.string.CatSortNew), CatText.get(R.string.CatSortCheap)};
        }
        return new String[]{CatText.get(R.string.CatSortNew), CatText.get(R.string.CatSortShort),
                CatText.get(R.string.CatSortDear), CatText.get(R.string.CatSortCheap)};
    }

    @Override
    protected CharSequence pageTitle() {
        switch (kind) {
            case CatModels.KIND_NUMBER:
                return CatText.get(R.string.CatMarketNumbers);
            case CatModels.KIND_COLLECTIBLE:
                return CatText.get(R.string.CatMarketCollectibles);
            default:
                return CatText.get(R.string.CatMarketUsers);
        }
    }

    @Override
    protected boolean isRowClickable(int type) {
        return type == T_ROW;
    }

    @Override
    protected void load() {
        reload();
    }

    private void reload() {
        final int sort = sorts()[Math.min(sortIndex, sorts().length - 1)];
        CatRepo.get().market(new CatModels.MarketQuery("", kind, sort), (list, err) -> {
            if (!alive() || list == null) {
                return;
            }
            rows.clear();
            rows.addAll(list);
            rebuild();
        });
    }

    private void rebuild() {
        items.clear();
        items.add(new CatItem(T_SORT, null));
        if (rows.isEmpty()) {
            items.add(new CatItem(T_EMPTY, CatText.get(R.string.CatNothingHere)));
        } else {
            for (CatModels.Listing l : rows) {
                items.add(new CatItem(T_ROW, l));
            }
        }
        refreshAll();
    }

    @Override
    protected View createRow(Context context, int type) {
        if (type == T_SORT) {
            final CatSegmentedView seg = new CatSegmentedView(context, sortLabels(), 0);
            seg.select(sortIndex, false);
            seg.setListener(i -> {
                sortIndex = i;
                reload();
            });
            return seg;
        }
        if (type == T_EMPTY) {
            final TextView t = CatUi.text(context, 13, false, CatColors.muted());
            t.setGravity(Gravity.CENTER);
            t.setTextDirection(View.TEXT_DIRECTION_RTL);
            t.setPadding(0, dp(56), 0, dp(24));
            return t;
        }
        return new CatRowCell(context);
    }

    @Override
    protected void bindRow(View v, CatItem item, int position) {
        switch (item.type) {
            case T_SORT:
                ((CatSegmentedView) v).select(sortIndex, false);
                break;
            case T_EMPTY:
                ((TextView) v).setText((CharSequence) item.data);
                break;
            case T_ROW: {
                final CatModels.Listing l = (CatModels.Listing) item.data;
                final CatRowCell c = (CatRowCell) v;
                c.setAccent(0);
                c.rank(0);
                c.leadIcon(CatIcons.forKind(l.kind), 0);
                c.ltrTitle(kind != CatModels.KIND_COLLECTIBLE);
                // The subtitle says what the item *is* — its shape or its
                // scarcity — because the price is already the trailing value and
                // repeating it there would waste the one line of detail.
                c.texts(display(l), fact(l));
                c.value(CatUi.num(l.price), CatColors.ink());
                c.action(null, true, 0, null);
                break;
            }
        }
    }

    /** The one line of detail a row has room for. */
    static String fact(CatModels.Listing l) {
        if (l.kind == CatModels.KIND_NUMBER) {
            return CatNumberFacts.pattern(l.username);
        }
        switch (CatModels.rarityOf(l.username)) {
            case 0:
                return CatText.get(R.string.CatRarityLegendary);
            case 1:
                return CatText.get(R.string.CatRarityEpic);
            case 2:
                return CatText.get(R.string.CatRarityRare);
            default:
                return CatText.get(R.string.CatRarityCommon);
        }
    }

    /**
     * An item's own name. A username reads with its @, a number as digits, and a
     * gift by the name it was minted with — these are not interchangeable.
     */
    static String display(CatModels.Listing l) {
        switch (l.kind) {
            case CatModels.KIND_NUMBER:
                return CatRtl.faDigits(l.username);
            case CatModels.KIND_COLLECTIBLE:
                return l.username;
            default:
                return "@" + l.username;
        }
    }

    @Override
    protected void onRowClick(View view, CatItem item, int position) {
        if (item.type == T_ROW) {
            presentFragment(new CatItemFragment((CatModels.Listing) item.data));
        }
    }
}
