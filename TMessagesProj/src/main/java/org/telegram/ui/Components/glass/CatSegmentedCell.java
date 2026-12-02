package org.telegram.ui.Components.glass;

import android.content.Context;

import org.telegram.ui.Components.LayoutHelper;

/**
 * Puts {@link CatSegmentedView} inside the same glass panel the rows use, so the
 * filter strip and the list below it read as one surface. The tabs themselves
 * paint their own track and thumb inside the panel.
 */
public class CatSegmentedCell extends CatGlassCell {

    private final CatSegmentedView tabs;

    public CatSegmentedCell(Context c, String[] labels, int accent) {
        super(c, 68);
        setAccent(accent);

        tabs = new CatSegmentedView(c, labels, accent);
        addView(tabs, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                android.view.Gravity.CENTER, contentEdgeDp() - 14, VGAP_DP,
                contentEdgeDp() - 14, VGAP_DP + DROP_DP));
    }

    public void setListener(CatSegmentedView.Listener l) {
        tabs.setListener(l);
    }

    public void select(int index, boolean animate) {
        tabs.select(index, animate);
    }
}