package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.glass.CatConfettiView;
import org.telegram.ui.Components.glass.CatDirection;
import org.telegram.ui.Components.glass.CatFogSky;
import org.telegram.ui.Components.glass.CatWheelView;

import java.util.ArrayList;

/**
 * The wheel-of-fortune screen, opened from the hub's banner.
 *
 * <p>The wheel only animates: the winning index is expected from the server via
 * {@link CatWheelView#spinTo(int)}. Until a spin endpoint exists, the button picks
 * an index locally so the screen is usable and the animation can be judged.
 */
public class CatWheelFragment extends BaseFragment {

    private CatWheelView wheel;
    private CatFogSky sky;
    private TextView resultView;
    private TextView spinButton;

    public CatWheelFragment() {
        super();
    }

    public CatWheelFragment(android.os.Bundle args) {
        super(args);
    }

    @Override
    public View createView(Context context) {
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.CatHubWheelTitle));
        actionBar.setBackground(null);
        actionBar.setCastShadows(false);
        actionBar.setTitleColor(0xFFFFFFFF);
        actionBar.setItemsColor(0xFFFFFFFF, false);
        actionBar.setItemsColor(0xFFFFFFFF, true);
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        final FrameLayout content = new FrameLayout(context);

        sky = new CatFogSky(context);
        content.addView(sky, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        final CatConfettiView confetti = new CatConfettiView(context);
        content.addView(confetti, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);

        wheel = new CatWheelView(context);
        wheel.setConfettiSink(confetti.sink());
        wheel.setListener((index, value) -> {
            if (resultView != null) {
                resultView.setText(value > 0
                        ? LocaleController.formatString(R.string.CatHubWheelWon, String.valueOf(value))
                        : LocaleController.getString(R.string.CatHubWheelEmpty));
            }
        });
        column.addView(wheel, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, 0, 1f));

        resultView = new TextView(context);
        resultView.setTextSize(15);
        resultView.setTextColor(0xCCFFFFFF);
        resultView.setGravity(Gravity.CENTER);
        column.addView(resultView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 10));

        spinButton = new TextView(context);
        spinButton.setText(LocaleController.getString(R.string.CatHubWheelSpin));
        spinButton.setTextSize(16);
        spinButton.setTextColor(0xFF1A0722);
        spinButton.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        spinButton.setGravity(Gravity.CENTER);
        spinButton.setBackground(new SpinButton());
        spinButton.setPadding(dp(28), dp(14), dp(28), dp(14));
        spinButton.setOnClickListener(v -> spin());
        column.addView(spinButton, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 24));

        content.addView(column, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            final Insets systemInsets = AndroidUtilities.getDefaultWindowInsets(insets, false);
            column.setPadding(dp(16),
                    systemInsets.top + actionBar.getMeasuredHeight() + dp(8),
                    dp(16),
                    systemInsets.bottom + dp(16));
            return WindowInsetsCompat.CONSUMED;
        });

        return fragmentView = content;
    }

    private void spin() {
        if (wheel == null || wheel.isSpinning()) {
            return;
        }
        // No spin endpoint yet: pick locally so the animation is usable. Replace
        // this with the server's index once it exists.
        final int index = (int) (Math.random() * 8);
        resultView.setText("");
        wheel.spinTo(index);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (sky != null) {
            sky.setActive(true);
        }
        if (wheel != null) {
            wheel.setActive(true);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (sky != null) {
            sky.setActive(false);
        }
        if (wheel != null) {
            wheel.setActive(false);
        }
    }

    /** The round neon button behind the spin label. */
    private static class SpinButton extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();

        @Override
        public void draw(android.graphics.Canvas canvas) {
            final android.graphics.Rect b = getBounds();
            rect.set(b.left, b.top, b.right, b.bottom);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setShader(new android.graphics.LinearGradient(
                    0, b.top, 0, b.bottom,
                    new int[]{0xFFFF8CE6, 0xFFFF2D9E},
                    new float[]{0f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            final float radius = b.height() / 2f;
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setShader(null);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        final ArrayList<ThemeDescription> themeDescriptions = super.getThemeDescriptions();
        themeDescriptions.add(new ThemeDescription(
                fragmentView, ThemeDescription.FLAG_BACKGROUND, null, null, null, null,
                Theme.key_windowBackgroundGray));
        return themeDescriptions;
    }
}
