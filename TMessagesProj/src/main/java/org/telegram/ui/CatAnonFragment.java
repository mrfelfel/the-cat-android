package org.telegram.ui;

import org.telegram.ui.Components.glass.CatIcons;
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
import org.telegram.ui.Components.glass.CatItem;
import org.telegram.ui.Components.glass.CatRowCell;
import org.telegram.ui.Components.glass.CatRtl;
import org.telegram.ui.Components.glass.CatUi;

/**
 * The anonymous-message entry: explains the bot and hands the user to it.
 *
 * <p>A page, not a chat screen. Anonymous conversations happen in Telegram
 * itself; this only says what the bot is for and opens it.
 */
public class CatAnonFragment extends CatPageFragment {

    private static final int T_HERO = 0;
    private static final int T_ROW = 1;

    @Override
    protected CharSequence pageTitle() {
        return CatText.get(R.string.CatHubAnon);
    }

    @Override
    protected int extraTopDp() {
        return 10;
    }

    @Override
    protected void load() {
        items.clear();
        items.add(new CatItem(T_HERO, null));
        items.add(new CatItem(T_ROW, "bot"));
        items.add(new CatItem(T_ROW, "rules"));
        refreshAll();
    }

    @Override
    protected View createRow(Context context, int type) {
        if (type == T_HERO) {
            final LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(CatRtl.start());
            col.setPadding(dp(20), dp(6), dp(20), dp(14));

            final TextView title = CatUi.text(context, 22, true, CatColors.ink());
            title.setText(CatText.get(R.string.CatHubAnon));
            final TextView body = CatUi.text(context, 13, false, CatColors.muted());
            body.setText(CatText.get(R.string.CatAnonBody));
            body.setMaxLines(4);
            body.setGravity(CatRtl.start());

            col.addView(title, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            col.addView(body, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
            return col;
        }
        return new CatRowCell(context);
    }

    @Override
    protected void bindRow(View v, CatItem item, int position) {
        if (item.type != T_ROW) {
            return;
        }
        final CatRowCell c = (CatRowCell) v;
        c.setAccent(0);
        c.rank(0);
        if ("bot".equals(item.data)) {
            c.leadIcon(CatIcons.ANON, 0)
                    .texts(CatText.get(R.string.CatAnonOpenBot), CatText.get(R.string.CatAnonOpenBotSub))
                    .value(null, 0)
                    .action(CatText.get(R.string.CatAnonStart), false, 0, x -> openBot());
        } else {
            c.leadIcon(CatIcons.SUPPORT, 0)
                    .texts(CatText.get(R.string.CatAnonRules), CatText.get(R.string.CatAnonRulesSub))
                    .value(null, 0)
                    .action(null, true, 0, null);
        }
    }

    private void openBot() {
        getMessagesController().openByUserName("thecat_bot", this, 1);
    }
}
