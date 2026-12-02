package org.telegram.ui;

import org.telegram.ui.Components.glass.CatSectionHeader;
import org.telegram.ui.Components.glass.CatDims;
import org.telegram.ui.Components.glass.CatColors;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.glass.CatItem;
import org.telegram.ui.Components.glass.CatModels;
import org.telegram.ui.Components.glass.CatRepo;
import org.telegram.ui.Components.glass.CatRtl;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.glass.CatTilesCell;
import org.telegram.ui.Components.glass.CatUi;

import java.util.ArrayList;
import java.util.List;

/**
 * Vibe Market, first screen: what kind of collectible the user came for.
 *
 * <p>Three square tiles — usernames, virtual numbers and gifts — each opening a
 * list of that kind. The wallet sits above them so the user always knows what
 * they can spend before they start browsing.
 */
public class CatMarketFragment extends CatPageFragment {

    private static final int T_HERO = 0;
    private static final int T_TILES_PAIR = 1;
    private static final int T_TILES_WIDE = 2;
    private static final int T_HISTORY = 3;
    private static final int T_ACT = 4;

    private long stars, tomo;
    private int countUsers, countNumbers, countCollectibles;

    private final List<CatModels.Activity> history = new ArrayList<>();

    @Override
    protected CharSequence pageTitle() {
        return CatText.get(R.string.CatMarketTitle);
    }

    /** The hero needs air under the stock header. */
    @Override
    protected int extraTopDp() {
        return 10;
    }

    @Override
    protected boolean isRowClickable(int type) {
        return false;
    }

    @Override
    protected void load() {
        CatRepo.get().hub((hub, err) -> {
            if (!alive() || hub == null) {
                return;
            }
            stars = hub.wallet.stars;
            tomo = hub.wallet.tomo;
            rebuild();
        });
        // One unfiltered query is enough to count each kind; the list pages do
        // their own filtering.
        CatRepo.get().market(new CatModels.MarketQuery("", CatModels.KIND_ANY, CatModels.SORT_NEW),
                (list, err) -> {
                    if (!alive() || list == null) {
                        return;
                    }
                    countUsers = countNumbers = countCollectibles = 0;
                    for (CatModels.Listing l : list) {
                        if (l.kind == CatModels.KIND_NUMBER) {
                            countNumbers++;
                        } else if (l.kind == CatModels.KIND_COLLECTIBLE) {
                            countCollectibles++;
                        } else {
                            countUsers++;
                        }
                    }
                    rebuild();
                });
        CatRepo.get().history(CatModels.H_MARKET, (list, err) -> {
            if (!alive() || list == null) {
                return;
            }
            history.clear();
            history.addAll(list);
            rebuild();
        });
    }

    private void rebuild() {
        items.clear();
        items.add(new CatItem(T_HERO, null));
        items.add(new CatItem(T_TILES_PAIR, null));
        items.add(new CatItem(T_TILES_WIDE, null));
        if (!history.isEmpty()) {
            items.add(new CatItem(T_HISTORY, null));
            for (CatModels.Activity a : history) {
                items.add(new CatItem(T_ACT, a));
            }
        }
        refreshAll();
    }

    @Override
    protected View createRow(Context context, int type) {
        switch (type) {
            case T_HERO:
                return hero(context);
            case T_TILES_PAIR: {
                final CatTilesCell tiles = new CatTilesCell(context, CatModels.KIND_USERNAME, 2);
                tiles.setListener(this::openKind);
                return tiles;
            }
            case T_TILES_WIDE: {
                final CatTilesCell tiles =
                        new CatTilesCell(context, CatModels.KIND_COLLECTIBLE, 1);
                tiles.setListener(this::openKind);
                return tiles;
            }
            case T_HISTORY:         return new CatSectionHeader(context);
            case T_ACT:
                return new org.telegram.ui.Components.glass.CatHistoryCell(context);
            default:
                return new View(context);
        }
    }

    private View hero(Context context) {
        final LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(CatRtl.start());
        col.setPadding(dp(20), dp(6), dp(20), dp(12));

        final TextView title = CatUi.text(context, 24, true, CatColors.ink());
        title.setText(CatText.get(R.string.CatMarketTitle));
        final TextView copy = CatUi.text(context, 13, false, CatColors.muted());
        copy.setText(CatText.get(R.string.CatMarketHeroCopy));
        copy.setMaxLines(2);
        final TextView bal = CatUi.text(context, 13, true, CatColors.ink());
        bal.setText(CatUi.num(tomo) + " " + CatText.get(R.string.CatTomo)
                + "  ·  " + CatUi.num(stars) + " " + CatText.get(R.string.CatStars));

        col.addView(title, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        col.addView(copy, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));
        col.addView(bal, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        return col;
    }

    private void openKind(int kind) {
        presentFragment(new CatMarketListFragment(kind));
    }

    @Override
    protected void bindRow(View v, CatItem item, int position) {
        switch (item.type) {
            case T_TILES_PAIR: {
                final CatTilesCell tiles = (CatTilesCell) v;
                tiles.set(0, CatText.get(R.string.CatMarketUsers),
                        CatUi.num(countUsers) + " " + CatText.get(R.string.CatMissionItems));
                tiles.set(1, CatText.get(R.string.CatMarketNumbers),
                        CatUi.num(countNumbers) + " " + CatText.get(R.string.CatMissionItems));
                break;
            }
            case T_TILES_WIDE: {
                ((CatTilesCell) v).set(0, CatText.get(R.string.CatMarketCollectibles),
                        CatUi.num(countCollectibles) + " " + CatText.get(R.string.CatMissionItems));
                break;
            }
            case T_HISTORY:
                ((CatSectionHeader) v).setText(CatText.get(R.string.CatHistory));
                break;
            case T_ACT:
                ((org.telegram.ui.Components.glass.CatHistoryCell) v)
                        .set((CatModels.Activity) item.data);
                break;
            default:
                break;
        }
    }
}
