package com.tvhome.modern;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Static backdrop: a near-black vertical wash with two soft colour pools.
 * Drawn with shaders (no per-pixel loop) so it costs nothing per frame.
 */
public class BackdropView extends View {

    private final Paint paint = new Paint();
    private LinearGradient base;
    private RadialGradient glowLow;
    private RadialGradient glowHigh;

    public BackdropView(Context context) {
        this(context, null);
    }

    public BackdropView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setDither(true);
        paint.setFilterBitmap(false);
        setWillNotDraw(false);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) {
            return;
        }
        base = new LinearGradient(
                0f, 0f, 0f, h,
                new int[]{0xFF05070C, 0xFF0A1018, 0xFF0C1520, 0xFF070B12},
                new float[]{0f, 0.38f, 0.72f, 1f},
                Shader.TileMode.CLAMP);

        glowLow = new RadialGradient(
                w * 0.16f, h * 1.02f, w * 0.78f,
                new int[]{0x4A2B5BD8, 0x1A2B5BD8, 0x00000000},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP);

        glowHigh = new RadialGradient(
                w * 0.92f, h * -0.12f, w * 0.66f,
                new int[]{0x3A1E7FC4, 0x121E7FC4, 0x00000000},
                new float[]{0f, 0.42f, 1f},
                Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        if (base == null) {
            onSizeChanged(w, h, 0, 0);
        }
        paint.setShader(base);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(glowLow);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(glowHigh);
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);
    }
}
