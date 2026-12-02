package org.telegram.ui;

import org.telegram.ui.Components.glass.CatSectionHeader;
import org.telegram.ui.Components.glass.CatDims;
import org.telegram.ui.Components.glass.CatColors;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.glass.CatHistoryCell;
import org.telegram.ui.Components.glass.CatItem;
import org.telegram.ui.Components.glass.CatModels;
import org.telegram.ui.Components.glass.CatRepo;
import org.telegram.ui.Components.glass.CatRowCell;
import org.telegram.ui.Components.glass.CatRtl;
import org.telegram.ui.Components.glass.CatUi;

/**
 * The virtual city: districts, each with its own state and progress.
 *
 * <p>Locked districts are shown, unlike disabled hub features — the city is
 * something the user builds toward, so seeing what is still out of reach is the
 * point.
 */
public class CatCityFragment extends CatPageFragment {

    private static final int T_HERO = 0;
    private static final int T_DISTRICT = 1;
    private static final int T_HISTORY = 2;
    private static final int T_ACT = 3;

    private final java.util.List<CatModels.Activity> history = new java.util.ArrayList<>();
    private final java.util.List<CatModels.District> districts = new java.util.ArrayList<>();

    @Override
    protected CharSequence pageTitle() {
        return CatText.get(R.string.CatHubCity);
    }

    @Override
    protected int extraTopDp() {
        return 10;
    }

    @Override
    protected boolean isRowClickable(int type) {
        return type == T_DISTRICT;
    }

    @Override
    protected void load() {
        CatRepo.get().city((list, err) -> {
            if (!alive() || list == null) {
                return;
            }
            districts.clear();
            districts.addAll(list);
            rebuild();
        });
        CatRepo.get().history(CatModels.H_CITY, (list, err) -> {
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
        for (CatModels.District d : districts) {
            items.add(new CatItem(T_DISTRICT, d));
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
        if (type == T_HERO) {
            final LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(CatRtl.start());
            col.setPadding(dp(20), dp(6), dp(20), dp(12));

            final TextView title = CatUi.text(context, 22, true, CatColors.ink());
            title.setText(CatText.get(R.string.CatHubCity));
            final TextView body = CatUi.text(context, 13, false, CatColors.muted());
            body.setText(CatText.get(R.string.CatCityBody));
            body.setMaxLines(3);

            col.addView(title, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            col.addView(body, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
            return col;
        }
        if (type == T_HISTORY)         return new CatSectionHeader(context);
        if (type == T_ACT) {
            return new CatHistoryCell(context);
        }
        return new CatRowCell(context);
    }

    @Override
    protected void bindRow(View v, CatItem item, int position) {
        if (item.type == T_HISTORY) {
            ((TextView) v).setText(CatText.get(R.string.CatHistory));
            return;
        }
        if (item.type == T_ACT) {
            ((CatHistoryCell) v).set((CatModels.Activity) item.data);
            return;
        }
        if (item.type != T_DISTRICT) {
            return;
        }
        final CatModels.District d = (CatModels.District) item.data;
        final CatRowCell c = (CatRowCell) v;
        c.setAccent(0);
        c.rank(0);
        c.leadIcon(d.icon, 0);
        c.texts(d.name, d.sub);
        c.ltrTitle(false);
        switch (d.state) {
            case CatModels.D_BUILT:
                c.value(CatText.get(R.string.CatCityBuilt), CatColors.ink());
                c.action(null, true, 0, null);
                break;
            case CatModels.D_BUILDABLE:
                c.value(CatUi.num(d.progress) + "٪", CatColors.ink());
                c.action(CatText.get(R.string.CatCityBuild), false, 0, x -> {});
                break;
            default:
                c.value(CatUi.num(d.cost) + " " + CatText.get(R.string.CatTomo), CatColors.muted());
                c.action(null, true, 0, null);
                break;
        }
    }
}
