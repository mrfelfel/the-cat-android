package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.widget.FrameLayout;

import org.telegram.ui.Components.FilterTabsView;
import org.telegram.ui.Components.LayoutHelper;

/**
 * The chat list's own tab strip: {@link FilterTabsView}, the control that sits
 * under the action bar in DialogsActivity and slides its indicator between tabs.
 *
 * <p>Same construction as the chat list uses — tabs added by id, 36dp bar inside
 * 7dp vertical padding, 4dp side margins — so a Cat page filters exactly the way
 * the main screen does.
 */
public class CatTabsCell extends FrameLayout {

    private final FilterTabsView tabs;
    private final String[] labels;

    public CatTabsCell(Context c, String[] labels, int ignoredAccent) {
        super(c);
        this.labels = labels == null ? new String[0] : labels;

        setBackground(null);

        tabs = new FilterTabsView(c, null);
        tabs.setPadding(0, dp(7), 0, dp(7));
        // The delegate must be installed *before* any tab is added: addTab()
        // measures the title through delegate.getTabCounter() and would NPE.
        tabs.setDelegate(new FilterTabsView.FilterTabsViewDelegate() {
            @Override
            public void onPageSelected(FilterTabsView.Tab tab, boolean forward) {
                if (listener != null && tab != null) {
                    listener.onSelect(tab.id);
                }
            }

            @Override
            public void onPageScrolled(float progress) {
            }

            @Override
            public void onSamePageSelected() {
            }

            @Override
            public int getTabCounter(int tabId) {
                return 0;
            }

            @Override
            public boolean didSelectTab(FilterTabsView.TabView tabView, boolean selected) {
                return true;
            }

            @Override
            public boolean isTabMenuVisible() {
                return false;
            }

            @Override
            public void onDeletePressed(int id) {
            }

            @Override
            public void onPageReorder(int fromId, int toId) {
            }

            @Override
            public boolean canPerformActions() {
                return true;
            }
        });

        for (int i = 0; i < this.labels.length; i++) {
            tabs.addTab(i, i, this.labels[i], true, i == 0, false);
        }
        tabs.finishAddingTabs(false);
        tabs.setBackground(CatUi.pill(0x00000000, CatColors.hair(), CatDims.R_CARD));

        // LayoutHelper converts dp itself; dp(36) here would become 108dp.
        addView(tabs, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, 36, Gravity.TOP,
                4, 7, 4, 0));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int h = dp(36 + 7 + 7);
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    public interface Listener {
        void onSelect(int index);
    }

    private Listener listener;
    private int shown = -1;

    public void setListener(Listener l) {
        listener = l;
    }

    /**
     * Rebound rows must show the current tab without firing the listener. The
     * scroll is only requested once the strip has been laid out; before that the
     * list view has no children to scroll to.
     */
    public void select(int index) {
        if (index < 0 || index >= labels.length || index == shown) {
            return;
        }
        shown = index;
        if (tabs.isLaidOut() || tabs.getWidth() > 0) {
            tabs.selectTabWithId(index, 0f);
        } else {
            tabs.post(() -> tabs.selectTabWithId(index, 0f));
        }
    }
}