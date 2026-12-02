package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.Components.glass.CatSectionHeader;
import org.telegram.ui.Components.glass.CatColors;
import org.telegram.ui.Components.glass.CatDims;
import org.telegram.ui.Components.glass.CatHistoryCell;
import org.telegram.ui.Components.glass.CatItem;
import org.telegram.ui.Components.glass.CatModels;
import org.telegram.ui.Components.glass.CatRepo;
import org.telegram.ui.Components.glass.CatRowCell;
import org.telegram.ui.Components.glass.CatTabsCell;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.glass.CatUi;

import java.util.ArrayList;
import java.util.List;

/**
 * The hub's games list: a category filter across the top, then one card per
 * game with its icon, player count, reward and a "Play" action. Tapping the
 * card or the button opens the game — a bot chat or a web page.
 */
public class CatGamesFragment extends CatPageFragment {

    private static final int T_SEG = 0;
    private static final int T_GAME = 1;
    private static final int T_EMPTY = 2;
    private static final int T_HISTORY = 3;
    private static final int T_ACT = 4;

    private static final int ACCENT = 0xFF3D8BFF;

    private final List<CatModels.Game> all = new ArrayList<>();
    private final List<CatModels.Activity> history = new ArrayList<>();
    private int category = CatModels.CAT_ALL;

    @Override
    protected CharSequence pageTitle() {
        return CatText.get(R.string.CatGamesTitle);
    }

    @Override
    protected boolean isRowClickable(int type) {
        return type == T_GAME;
    }

    @Override
    protected void load() {
        CatRepo.get().games((list, err) -> {
            if (!alive() || list == null) return;
            all.clear();
            all.addAll(list);
            rebuild();
        });
        CatRepo.get().history(CatModels.H_GAMES, (list, err) -> {
            if (!alive() || list == null) return;
            history.clear();
            history.addAll(list);
            rebuild();
        });
    }

    private void rebuild() {
        items.clear();
        items.add(new CatItem(T_SEG, null));
        boolean any = false;
        for (CatModels.Game g : all) {
            if (category == CatModels.CAT_ALL || g.category == category) {
                items.add(new CatItem(T_GAME, g));
                any = true;
            }
        }
        if (!any) {
            items.add(new CatItem(T_EMPTY, CatText.get(R.string.CatNothingHere)));
        }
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
        if (type == T_SEG) {
            final CatTabsCell tabs = new CatTabsCell(context, new String[]{
                    CatText.get(R.string.CatCatAll), CatText.get(R.string.CatCatGroup),
                    CatText.get(R.string.CatCatSolo), CatText.get(R.string.CatCatMaker)}, ACCENT);
            tabs.setListener(i -> {
                category = i;
                rebuild();
            });
            return tabs;
        }
        if (type == T_HISTORY)         return new CatSectionHeader(context);
        if (type == T_ACT) {
            return new CatHistoryCell(context);
        }
        if (type == T_EMPTY) {
            final TextView t = CatUi.text(context, 13, false, CatColors.muted());
            t.setGravity(Gravity.CENTER);
            t.setTextDirection(View.TEXT_DIRECTION_RTL);
            t.setPadding(0, org.telegram.messenger.AndroidUtilities.dp(56), 0,
                    org.telegram.messenger.AndroidUtilities.dp(24));
            return t;
        }
        return new CatRowCell(context);
    }

    @Override
    protected void bindRow(View v, CatItem item, int position) {
        switch (item.type) {
            case T_SEG:
                ((CatTabsCell) v).select(category);
                break;
            case T_HISTORY:
                ((CatSectionHeader) v).setText(CatText.get(R.string.CatHistory));
                break;
            case T_ACT:
                ((CatHistoryCell) v).set((CatModels.Activity) item.data);
                break;
            case T_EMPTY:
                ((TextView) v).setText((CharSequence) item.data);
                break;
            case T_GAME: {
                final CatModels.Game g = (CatModels.Game) item.data;
                final CatRowCell c = (CatRowCell) v;
                c.setAccent(0);
                c.leadIcon(g.icon, g.accent)
                        .texts(g.title, g.sub + " · " + g.players)
                        .ltrTitle(false)
                        .badge(g.isNew ? CatText.get(R.string.CatBadgeNew)
                                : g.hot ? CatText.get(R.string.CatBadgeHot) : null,
                                g.isNew ? 0xFF00E5A0 : 0xFFFF2D55)
                        .value("+" + CatUi.num(g.reward), CatColors.ink())
                        .action(CatText.get(R.string.CatPlay), false, g.accent, x -> launch(g))
                        .rank(0);
                break;
            }
        }
    }

    @Override
    protected void onRowClick(View view, CatItem item, int position) {
        if (item.type == T_GAME) {
            launch((CatModels.Game) item.data);
        }
    }

    private void launch(CatModels.Game g) {
        if (g.bot != null) {
            getMessagesController().openByUserName(g.bot, this, 1);
        } else if (g.url != null && getParentActivity() != null) {
            Browser.openUrl(getParentActivity(), g.url);
        }
    }
}