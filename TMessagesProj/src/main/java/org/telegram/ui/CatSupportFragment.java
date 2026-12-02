package org.telegram.ui;


import android.content.Context;
import android.view.View;

import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.Components.glass.CatIcons;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.glass.CatItem;
import org.telegram.ui.Components.glass.CatRowCell;

/**
 * Support: three ways to reach a person. Static, so it never touches the data
 * provider — there is nothing here that can be out of date.
 */
public class CatSupportFragment extends CatPageFragment {

    private static final int T_ROW = 0;

    private static final int ROW_BOT = 0, ROW_CHANNEL = 1, ROW_EMAIL = 2;

    @Override
    protected CharSequence pageTitle() {
        return CatText.get(R.string.CatHubSupport);
    }

    @Override
    protected boolean isRowClickable(int type) {
        return true;
    }

    @Override
    protected void load() {
        items.clear();
        items.add(new CatItem(T_ROW, ROW_BOT));
        items.add(new CatItem(T_ROW, ROW_CHANNEL));
        items.add(new CatItem(T_ROW, ROW_EMAIL));
        refreshAll();
    }

    @Override
    protected View createRow(Context context, int type) {
        return new CatRowCell(context);
    }

    @Override
    protected void bindRow(View v, CatItem item, int position) {
        final int row = (Integer) item.data;
        final CatRowCell c = (CatRowCell) v;
        c.setAccent(0);
        c.rank(0);
        switch (row) {
            case ROW_BOT:
                c.leadIcon(CatIcons.SUPPORT_BOT, 0)
                        .texts(CatText.get(R.string.CatSupportBot), CatText.get(R.string.CatSupportBotSub))
                        .value(null, 0)
                        .action(CatText.get(R.string.CatSupportOpen), false, 0, x -> openBot());
                break;
            case ROW_CHANNEL:
                c.leadIcon(CatIcons.SUPPORT_CHANNEL, 0)
                        .texts(CatText.get(R.string.CatSupportChannel), CatText.get(R.string.CatSupportChannelSub))
                        .value(null, 0)
                        .action(CatText.get(R.string.CatSupportOpen), true, 0, x -> openChannel());
                break;
            default:
                c.leadIcon(CatIcons.SUPPORT_EMAIL, 0)
                        .texts(CatText.get(R.string.CatSupportEmail), CatText.get(R.string.CatSupportEmailSub))
                        .value(null, 0)
                        .action(null, true, 0, null);
                break;
        }
    }

    private void openBot() {
        getMessagesController().openByUserName("thecat_support_bot", this, 1);
    }

    private void openChannel() {
        getMessagesController().openByUserName("thecat", this, 1);
    }
}
