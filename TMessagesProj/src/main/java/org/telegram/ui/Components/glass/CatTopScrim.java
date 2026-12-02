package org.telegram.ui.Components.glass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;

/** Fades scrolled content under the status bar / action bar so icons and the title stay readable. */
public class CatTopScrim extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public CatTopScrim(Context context) {
        super(context);
        setClickable(false);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        paint.setShader(new LinearGradient(0f, 0f, 0f, h,
                new int[]{0xF2140A33, 0xB3140A33, 0x00140A33},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        canvas.drawRect(0f, 0f, getWidth(), getHeight(), paint);
    }
}