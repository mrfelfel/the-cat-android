package org.telegram.ui;

import org.telegram.ui.Components.glass.CatSectionHeader;
import org.telegram.ui.Components.glass.CatDims;
import org.telegram.ui.Components.glass.CatColors;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.glass.CatHistoryCell;
import org.telegram.ui.Components.glass.CatItem;
import org.telegram.ui.Components.glass.CatModels;
import org.telegram.ui.Components.glass.CatRepo;
import org.telegram.ui.Components.glass.CatRowCell;
import org.telegram.ui.Components.glass.CatSegmentedView;
import org.telegram.ui.Components.glass.CatUi;

/**
 * Rankings by period. The user's own row is repeated at the end whenever they
 * are outside the visible list, so a low rank never means "no idea where I am".
 */
public class CatLeaderboardFragment extends CatPageFragment {

    private static final int T_PERIOD = 0;
    private static final int T_LABEL = 1;
    private static final int T_ROW = 2;
    private static final int T_HISTORY = 3;
    private static final int T_ACT = 4;

    private static final int CHROME = 2;

    private int period = CatModels.PERIOD_WEEK;
    private CatModels.Leaderboard data;
    private final java.util.List<CatModels.Activity> history = new java.util.ArrayList<>();

    @Override
    protected CharSequence pageTitle() {
        return CatText.get(R.string.CatLeaderTitle);
    }

    @Override
    protected void load() {
        CatRepo.get().leaderboard(period, (board, err) -> {
            if (!alive() || board == null) {
                return;
            }
            data = board;
            rebuildRows();
        });
        CatRepo.get().history(CatModels.H_LEADERBOARD, (list, err) -> {
            if (!alive() || list == null) {
                return;
            }
            history.clear();
            history.addAll(list);
            rebuildRows();
        });
    }

    private void buildChrome() {
        items.clear();
        items.add(new CatItem(T_PERIOD, null));
        items.add(new CatItem(T_LABEL, CatText.get(R.string.CatLeaderTop)));
        refreshAll();
    }

    private void rebuildRows() {
        if (items.size() < CHROME) {
            buildChrome();
        }
        final java.util.List<CatItem> tail = new java.util.ArrayList<>();
        final java.util.List<CatModels.RankEntry> entries =
                data == null ? java.util.Collections.emptyList() : data.entries;
        for (CatModels.RankEntry e : entries) {
            tail.add(new CatItem(T_ROW, e));
        }
        if (data != null && data.me != null
                && (entries.isEmpty() || !entries.get(entries.size() - 1).me)) {
            tail.add(new CatItem(T_LABEL, CatText.get(R.string.CatLeaderMyRank)));
            tail.add(new CatItem(T_ROW, data.me));
        }
        if (!history.isEmpty()) {
            tail.add(new CatItem(T_HISTORY, null));
            for (CatModels.Activity a : history) {
                tail.add(new CatItem(T_ACT, a));
            }
        }
        replaceTail(CHROME, tail);
    }

    @Override
    protected View createRow(Context context, int type) {
        if (type == T_PERIOD) {
            final CatSegmentedView seg = new CatSegmentedView(context, new String[]{
                    CatText.get(R.string.CatLeaderPeriodWeek),
                    CatText.get(R.string.CatLeaderPeriodMonth),
                    CatText.get(R.string.CatLeaderPeriodAll)}, 0);
            seg.select(period, false);
            seg.setListener(i -> {
                period = i;
                load();
            });
            return seg;
        }
        if (type == T_LABEL)         return new CatSectionHeader(context);
        if (type == T_HISTORY)         return new CatSectionHeader(context);
        if (type == T_ACT) {
            return new CatHistoryCell(context);
        }
        return new CatRowCell(context);
    }

    @Override
    protected void bindRow(View v, CatItem item, int position) {
        switch (item.type) {
            case T_PERIOD:
                ((CatSegmentedView) v).select(period, false);
                break;
            case T_LABEL:
                ((CatSectionHeader) v).setText((CharSequence) item.data);
                break;
            case T_HISTORY:
                ((CatSectionHeader) v).setText(CatText.get(R.string.CatHistory));
                break;
            case T_ACT:
                ((CatHistoryCell) v).set((CatModels.Activity) item.data);
                break;
            case T_ROW: {
                final CatModels.RankEntry e = (CatModels.RankEntry) item.data;
                final CatRowCell c = (CatRowCell) v;
                c.setAccent(0);
                c.rank(e.rank);
                if (e.me) {
                    c.leadGlyph("★", 0);
                } else {
                    c.leadAvatar(e.userId, e.name);
                }
                c.texts(e.name, CatText.get(R.string.CatLeaderLevel) + " " + CatUi.num(e.level));
                c.ltrTitle(false);
                c.value(CatUi.num(e.score), e.me ? CatColors.ink() : CatColors.ink());
                c.action(null, true, 0, null);
                break;
            }
        }
    }
}
