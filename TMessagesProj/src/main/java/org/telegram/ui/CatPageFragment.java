package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.glass.CatColors;
import org.telegram.ui.Components.glass.CatConfettiView;
import org.telegram.ui.Components.glass.CatItem;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * Shared shell for the Cat hub's pushed pages: recycled rows, window-inset
 * padding, and the app's own window background underneath.
 *
 * <p>Pages build a plain {@code ArrayList<CatItem>} and let this adapter recycle
 * real view holders. Long lists must not use {@code UItem.asCustomShadow} rows.
 */
public abstract class CatPageFragment extends BaseFragment {

    protected RecyclerListView list;
    protected FrameLayout content;
    protected CatConfettiView confetti;
    protected int insetTop, insetBottom;

    protected final ArrayList<CatItem> items = new ArrayList<>();
    private final HashSet<Integer> entered = new HashSet<>();
    private CatPageAdapter adapter;

    protected abstract CharSequence pageTitle();

    protected abstract View createRow(Context context, int type);

    protected abstract void bindRow(View view, CatItem item, int position);

    protected abstract void load();

    protected boolean isRowClickable(int type) {
        return false;
    }

    protected void onRowClick(View view, CatItem item, int position) {
    }

    /** Sticky overlays (e.g. "my rank"). Called once after the list is added. */
    protected void onContentCreated(Context context, FrameLayout content) {
    }

    protected void onInsets(int top, int bottom) {
    }

    protected int extraBottomDp() {
        return 24;
    }

    /**
     * Breathing room between the stock header and the first row. Pages that open
     * with a tab strip want to sit flush (0); pages that open with a hero card
     * want a gap. The difference belongs to the page, not to a global constant.
     */
    protected int extraTopDp() {
        return 0;
    }

    protected boolean wantsKeyboard() {
        return false;
    }

    @Override
    public View createView(Context context) {
        // Inner pages wear the app's own header: theme background, theme title
        // and the stock back arrow. Only the hub gets a custom bar — a pushed
        // Cat page should still open like any other Telegram screen.
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(pageTitle());
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        list = new RecyclerListView(context);
        list.setBackground(null);
        list.setLayoutManager(new LinearLayoutManager(context, RecyclerView.VERTICAL, false));
        list.setClipToPadding(false);
        list.setVerticalScrollBarEnabled(false);
        list.setSelectorDrawableColor(0);
        list.setItemAnimator(null);
        adapter = new CatPageAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((view, position) -> {
            if (position >= 0 && position < items.size()) {
                onRowClick(view, items.get(position), position);
            }
        });
        list.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            @Override
            public void onChildViewAttachedToWindow(View v) {
                enterAnimation(v);
            }

            @Override
            public void onChildViewDetachedFromWindow(View v) {
            }
        });

        content = new FrameLayout(context);
        // The page is the app's own window background: the grey that makes white
        // cards read as cards. A drawn backdrop was what set these screens apart
        // from the rest of Telegram.
        content.setBackgroundColor(CatColors.page());
        content.addView(list, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        onContentCreated(context, content);

        confetti = new CatConfettiView(context);
        content.addView(confetti, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            final Insets s = AndroidUtilities.getDefaultWindowInsets(insets, false);
            applyInsets(s.top, s.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        // The bar has no height until it has been measured, so the first pass is
        // deferred until after layout. applyInsets() itself refuses to touch the
        // list when nothing changed, which is what kept re-laying the rows.
        content.post(this::reapplyInsets);
        // The container repositions fragmentView once the bar has a height; the
        // padding is derived from that position, so it has to be re-derived too.
        content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orOld, ob) -> {
            if (t != ot) {
                reapplyInsets();
            }
        });

        load();
        return fragmentView = content;
    }

    private void reapplyInsets() {
        applyInsets(Math.max(insetTop, AndroidUtilities.statusBarHeight), insetBottom);
    }

    private int appliedTopPad = -1;

    /**
     * Ask the framework where it actually put us instead of guessing.
     *
     * <p>{@code ActionBarLayout} lays a fragment's content at
     * {@code topMargin + actionBarHeight}, and {@code ActionBar.onMeasure()} makes
     * that height already include the status bar. Adding {@code insets.top} on top
     * of it counted the status bar twice and the header twice, which is what left
     * every page opening with a screenful of dead space.
     */
    private void applyInsets(int top, int bottom) {
        insetTop = top;
        insetBottom = bottom;

        if (actionBar.getMeasuredHeight() <= 0) {
            // Not measured yet; the post from createView retries once it is.
            return;
        }

        final int actualTop = content != null ? content.getTop() : 0;
        final int desiredTop = top + ActionBar.getCurrentActionBarHeight();
        final int topPad = Math.max(0, desiredTop - actualTop) + dp(extraTopDp());
        final int bottomPad = bottom + dp(extraBottomDp());
        if (list.getPaddingTop() != topPad || list.getPaddingBottom() != bottomPad) {
            appliedTopPad = topPad;
            list.setPadding(0, topPad, 0, bottomPad);
        }

        onInsets(top, bottom);
    }

    // ---- list helpers for pages ----

    /**
     * Replace everything after the first {@code keep} rows without touching the
     * header rows, so an EditText in a pinned header keeps focus.
     */
    protected void replaceTail(int keep, List<CatItem> tail) {
        final int old = items.size() - keep;
        while (items.size() > keep) {
            items.remove(items.size() - 1);
        }
        adapter.notifyItemRangeRemoved(keep, Math.max(0, old));
        items.addAll(tail);
        adapter.notifyItemRangeInserted(keep, tail.size());
    }

    protected void refreshAll() {
        entered.clear();
        adapter.notifyDataSetChanged();
    }

    /**
     * Re-bind the visible rows without replaying the entrance animation. For
     * values that change with the clock (a countdown) rather than with data.
     */
    protected void rebindVisible() {
        adapter.notifyDataSetChanged();
    }

    /** Cheap guard for async callbacks that touch views. */
    protected boolean alive() {
        return fragmentView != null && !isFinishing();
    }

    private void enterAnimation(View v) {
        final int pos = list.getChildAdapterPosition(v);
        if (pos < 0 || pos > 9 || !entered.add(pos)) {
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dp(14));
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(pos * 45L)
                .setDuration(320)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .start();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (wantsKeyboard() && getParentActivity() != null) {
            AndroidUtilities.requestAdjustResize(getParentActivity(), classGuid);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (wantsKeyboard() && getParentActivity() != null) {
            AndroidUtilities.removeAdjustResize(getParentActivity(), classGuid);
        }
    }

    private final class CatPageAdapter extends RecyclerListView.SelectionAdapter {

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return isRowClickable(holder.getItemViewType());
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            final View v = createRow(parent.getContext(), type);
            v.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(v);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            bindRow(holder.itemView, items.get(position), position);
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).type;
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}