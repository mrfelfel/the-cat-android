package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

/**
 * One tile in the Cat hub grid. Drawn rather than composed from a background
 * drawable so it can carry the same top-left sheen and rim as the tab circle
 * and the score card, and recolour with the theme without extra assets.
 *
 * Every left/right decision goes through {@link CatRtl}. The body is inset
 * inside the view's bounds so the freed margin holds a real drop shadow.
 * Children are clipped to the chamfer path so nothing spills outside the rim.
 */
public class CatFeatureCard extends FrameLayout {

    /** The "hot" dot: the one lively red in the grid, used sparingly. */
    private static final int C_HOT = 0xFFFF2D55;

    // ── pre-allocated draw objects ──────────────────────────────────────────
    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint discPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path chamfer = new Path();
    private final Path clipPath = new Path();
    private final CatGlassPainter glass = new CatGlassPainter();
    private int glassAccent;
    private int glassWidth, glassHeight;

    // shaders rebuilt in onSizeChanged
    private Shader bodyShader;
    private Shader topBandShader;
    private Shader cornerShader;
    private Shader rimGradientShader;
    private Shader haloShader;
    private Shader hotDotShader;
    private float shaderW, shaderH;

    private final BlurMaskFilter shadowBlur =
            new BlurMaskFilter(dpf2(9f), BlurMaskFilter.Blur.NORMAL);
    private final BlurMaskFilter accentGlowBlur =
            new BlurMaskFilter(dpf2(14f), BlurMaskFilter.Blur.NORMAL);
    private final BlurMaskFilter rimBloomBlur =
            new BlurMaskFilter(dpf2(9f), BlurMaskFilter.Blur.NORMAL);

    // ── child views ─────────────────────────────────────────────────────────
    private final ImageView iconView;
    private final TextView titleView;
    private final TextView subView;
    private LinearLayout content;
    private LinearLayout textColumn;
    private final View spacer = new View(getContext());

    private int accentColor;
    private boolean wide;

    private final AnimatedFloat press = new AnimatedFloat(this, 140, CubicBezierInterpolator.EASE_OUT);
    private float pressTarget;

    private boolean entered;
    private long pendingEnterDelay = -1;
    private boolean showHotDot;

    // ────────────────────────────────────────────────────────────────────────

    public CatFeatureCard(Context context, @DrawableRes int icon, int accentColor,
                          CharSequence title, CharSequence subtitle) {
        super(context);
        this.accentColor = accentColor;
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);

        iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconView.setAdjustViewBounds(false);
        final Drawable iconDrawable = ContextCompat.getDrawable(context, icon);
        if (iconDrawable != null) {
            iconView.setImageDrawable(iconDrawable);
        }
        // These are the app's own monochrome menu glyphs, so they take the page's
        // ink. (The old tiles carried full-colour illustrations; tinting those
        // flattened them into silhouettes, which is why they were dropped.)
        iconView.setColorFilter(CatColors.ink(), android.graphics.PorterDuff.Mode.SRC_IN);

        titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(CatDims.SP_TITLE);
        titleView.setTextColor(CatColors.ink());
        titleView.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        CatRtl.alignStart(titleView, Gravity.CENTER_VERTICAL);

        subView = new TextView(context);
        subView.setText(subtitle);
        subView.setTextSize(CatDims.SP_SUB);
        subView.setTextColor(CatColors.muted());
        // Two lines, not one. A half-width tile cannot fit a full sentence on a
        // single line, and truncating it left the tile reading as a fragment.
        subView.setMaxLines(2);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        subView.setLineSpacing(dpf2(1f), 1.08f);
        CatRtl.alignStart(subView, Gravity.CENTER_VERTICAL);

        textColumn = new LinearLayout(context);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.setGravity(CatRtl.start());
        textColumn.addView(titleView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        textColumn.addView(subView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, CatDims.TEXT_GAP, 0, 0));

        // The panel fills the card's own bounds. The margin that keeps it off the
        // page edge belongs to whatever places the card, so a tile and a list row
        // inset by the same 14dp end up with their rims on the same line.
        content = new LinearLayout(context);
        addView(content, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT,
                Gravity.TOP | Gravity.FILL_HORIZONTAL,
                CatDims.CARD_PAD, CatDims.TILE_TOP,
                CatDims.CARD_PAD, CatDims.TILE_BOTTOM));
        arrange();
    }

    /**
     * Two arrangements, both collision-proof.
     *
     * <p>A square tile is one vertical column: artwork, a weighted spacer, then
     * the text. The spacer pushes the text to the bottom when the tile is tall
     * and collapses to nothing when it is short, so the two blocks can never
     * overlap — which is what cut the subtitle in half before.
     *
     * <p>A wide banner puts the artwork and the text side by side instead; a
     * 96dp strip has no vertical room to stack them.
     */
    private void arrange() {
        AndroidUtilities.removeFromParent(iconView);
        AndroidUtilities.removeFromParent(textColumn);
        AndroidUtilities.removeFromParent(spacer);
        content.removeAllViews();

        if (wide) {
            content.setOrientation(LinearLayout.HORIZONTAL);
            content.setGravity(Gravity.CENTER_VERTICAL);
            // Logical order: text first, artwork at the reading-end edge.
            textColumn.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            textColumn.setGravity(CatRtl.start() | Gravity.CENTER_VERTICAL);
            final LinearLayout.LayoutParams iconLp = iconRowParams();
            iconLp.gravity = Gravity.CENTER_VERTICAL;
            iconLp.setMarginStart(dp(CatDims.CARD_PAD));
            CatUi.addLogical(content, textColumn, iconView);
            iconView.setLayoutParams(iconLp);
        } else {
            content.setOrientation(LinearLayout.VERTICAL);
            content.setGravity(CatRtl.start());
            content.addView(iconView, iconRowParams());
            content.addView(spacer, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            textColumn.setLayoutParams(LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            textColumn.setGravity(CatRtl.start());
            content.addView(textColumn);
        }
    }

    /**
     * The icon sits at the far edge, so it reads as decoration rather than a
     * bullet for the title underneath it.
     */
    private LinearLayout.LayoutParams iconRowParams() {
        final int size = wide ? CatDims.ICON_WIDE : CatDims.ICON_TILE;
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(size), dp(size));
        lp.gravity = CatRtl.end();
        return lp;
    }

    // ── public API ──────────────────────────────────────────────────────────

    /** The full-width card: a smaller icon, and the text centred beside it. */
    public CatFeatureCard wide() {
        if (wide) {
            return this;
        }
        wide = true;
        arrange();
        requestLayout();
        return this;
    }

    /** Replaces both labels; used when a tile's copy comes from data. */
    public CatFeatureCard setTexts(CharSequence title, CharSequence subtitle) {
        titleView.setText(title);
        subView.setText(subtitle);
        return this;
    }

    /** Marks the card with the hub's single hot-red dot. */
    public CatFeatureCard hot() {
        showHotDot = true;
        invalidate();
        return this;
    }

    // ── measurement ─────────────────────────────────────────────────────────

    /** Height used when nothing above has an opinion. */
    private int defaultHeightDp() {
        return wide ? CatDims.TILE_WIDE_H : CatDims.TILE_H;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int mode = MeasureSpec.getMode(heightMeasureSpec);
        if (mode == MeasureSpec.UNSPECIFIED) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(
                    dp(defaultHeightDp()), MeasureSpec.EXACTLY);
        } else if (mode == MeasureSpec.AT_MOST) {
            // A wrap-content parent hands down the whole viewport as the limit;
            // taking it would stretch one tile over the screen.
            final int available = MeasureSpec.getSize(heightMeasureSpec);
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(
                    Math.min(available, dp(defaultHeightDp())), MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w <= 0 || h <= 0) return;
        shaderW = w;
        shaderH = h;

        // The panel is the whole card: the margins that keep it off the page
        // belong to the container, so its rim lines up with every list row.
        CatFx.chamfer(clipPath, 0f, 0f, w, h, dpf2(CatDims.R_CARD));
        glass.layout(0f, 0f, w, h, dpf2(CatDims.R_CARD), 0, 0f);

        // A faint well under the artwork, derived from where the icon actually
        // lands inside the content column, so it follows the layout instead of
        // duplicating its numbers.
        final float hx = content.getX() + iconView.getX() + iconView.getWidth() / 2f;
        final float hy = content.getY() + iconView.getY() + iconView.getHeight() / 2f;
        final float iconBoxPx = Math.max(1f, iconView.getWidth());
        haloShader = new RadialGradient(hx, hy, iconBoxPx * 0.78f,
                new int[]{CatColors.well(), 0x00000000}, new float[]{0f, 1f}, Shader.TileMode.CLAMP);
    }

    // ── clipping ────────────────────────────────────────────────────────────

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        canvas.save();
        canvas.clipPath(clipPath);
        super.dispatchDraw(canvas);
        canvas.restore();
    }

    // ── entrance ────────────────────────────────────────────────────────────

    public void animateEnter(long delay) {
        if (entered) return;
        pendingEnterDelay = delay;
        if (isAttachedToWindow()) startEnter();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (pendingEnterDelay >= 0 && !entered) startEnter();
    }

    private void startEnter() {
        if (entered) return;
        entered = true;
        final long delay = Math.max(0, pendingEnterDelay);
        pendingEnterDelay = -1;
        setAlpha(0f);
        setScaleX(0.94f);
        setScaleY(0.94f);
        setTranslationY(dp(8));
        animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(380)
                .setInterpolator(new OvershootInterpolator(0.7f))
                .start();
    }

    // ── press ───────────────────────────────────────────────────────────────

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        pressTarget = pressed ? 1f : 0f;
        invalidate();
    }

    // ── glass ───────────────────────────────────────────────────────────────

    private void syncGlass(float w, float h, int accent) {
        if (w <= 0 || h <= 0) return;
        final int width = (int) w;
        final int height = (int) h;
        if (width == glassWidth && height == glassHeight && accent == glassAccent) return;
        glassWidth = width;
        glassHeight = height;
        glassAccent = accent;
        glass.resize(width, height, accent);
    }

    /** Lifts the accent on a dark theme, where the raw hue reads too dim. */
    private int resolvedAccent() {
        return Theme.isCurrentThemeDark()
                ? Theme.adaptHSV(accentColor, -0.12f, 0.22f)
                : accentColor;
    }

    // ── draw ────────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float w = getMeasuredWidth();
        final float h = getMeasuredHeight();
        if (w <= 0 || h <= 0) return;

        // Rebuild shaders if size changed since last build.
        if (w != shaderW || h != shaderH || bodyShader == null) {
            onSizeChanged((int) w, (int) h, (int) shaderW, (int) shaderH);
        }

        final float pressed = press.set(pressTarget);

        // Same surface as every other Cat card: a flat panel cut from the
        // theme's background with one hairline. The tiles used to be four
        // saturated gradients, which made the grid read as a different app.
        glass.draw(canvas, pressed);

        if (shaderW != w || shaderH != h) {
            onSizeChanged((int) w, (int) h, (int) shaderW, (int) shaderH);
        }

        // A colourless well under the artwork, positioned from the real view.
        final float cx = content.getX() + iconView.getX() + iconView.getWidth() / 2f;
        final float cy = content.getY() + iconView.getY() + iconView.getHeight() / 2f;
        final float radius = Math.max(1f, iconView.getWidth()) * 0.78f;

        discPaint.setStyle(Paint.Style.FILL);
        discPaint.setShader(haloShader);
        discPaint.setAlpha(Math.round(255f * (0.55f + 0.45f * pressed)));
        canvas.drawCircle(cx, cy, radius, discPaint);
        discPaint.setShader(null);

        // The single live mark left in the grid: a small dot, no glow.
        if (showHotDot) {
            final float dx = CatRtl.rtl() ? w - dpf2(14f) : dpf2(14f);
            final float dy = dpf2(14f);
            discPaint.setColor(C_HOT);
            canvas.drawCircle(dx, dy, dpf2(3f), discPaint);
        }
    }
}