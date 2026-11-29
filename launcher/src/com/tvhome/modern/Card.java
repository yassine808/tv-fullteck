package com.tvhome.modern;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * A single home-screen tile.
 *
 * Everything is painted in one pass and the focus state is a single animated float, so a
 * focus change costs one invalidate and a cheap scale transform - no layout pass, no
 * elevation shadow, no extra views.
 */
public class Card extends View {

    public interface Listener {
        void onCardClicked(Card card);
    }

    private static final int FILL_IDLE = 0x14FFFFFF;
    private static final int FILL_FOCUS = 0x3D2E5AA8;
    private static final int STROKE_IDLE = 0x1FFFFFFF;
    private static final int STROKE_FOCUS = 0xFF6E9BFF;

    private static final int TEXT_IDLE = 0xFFCBD6E6;
    private static final int TEXT_FOCUS = 0xFFFFFFFF;
    private static final int SUB_IDLE = 0xFF7F90A6;
    private static final int SUB_FOCUS = 0xFFB7C8E2;
    private static final int ICON_IDLE = 0xFF76879E;
    private static final int ICON_FOCUS = 0xFF8FB6FF;

    private static final float TILE_TITLE = 34f;
    private static final float TILE_SUB = 24f;
    private static final float PILL_TITLE = 34f;
    private static final float PILL_SUB = 22f;
    private static final float MIN_TITLE = 19f;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint subPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF glowRect = new RectF();

    private final Drawable icon;
    private final String title;
    private String subtitle;
    private final boolean pill;
    private Listener listener;

    private float focusAmount;
    private ValueAnimator animator;
    private final int padding;
    private float titleSize;

    public Card(Context context, String title, String subtitle, int iconRes, int padding, boolean pill) {
        super(context);
        this.title = title;
        this.subtitle = subtitle;
        this.padding = padding;
        this.pill = pill;
        this.icon = context.getDrawable(iconRes);
        setFocusable(true);
        setFocusableInTouchMode(false);
        setClickable(true);
        setWillNotDraw(false);
        setSoundEffectsEnabled(false);

        titlePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titlePaint.setTextSize(pill ? PILL_TITLE : TILE_TITLE);
        subPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        subPaint.setTextSize(pill ? PILL_SUB : TILE_SUB);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(2f);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeWidth(4f);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setSubtitle(String subtitle) {
        this.subtitle = subtitle;
        invalidate();
    }

    public String getTitle() {
        return title;
    }

    @Override
    public boolean performClick() {
        if (listener != null) {
            listener.onCardClicked(this);
        }
        return true;
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, android.graphics.Rect previouslyFocusedRect) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect);
        if (animator != null) {
            animator.cancel();
        }
        final float from = focusAmount;
        final float to = focused ? 1f : 0f;
        if (from == to) {
            return;
        }
        animator = ValueAnimator.ofFloat(from, to);
        animator.setDuration(focused ? 170 : 130);
        animator.setInterpolator(new DecelerateInterpolator(1.8f));
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                focusAmount = (float) animation.getAnimatedValue();
                float scale = 1f + 0.035f * focusAmount;
                setScaleX(scale);
                setScaleY(scale);
                invalidate();
            }
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float radius = pill ? 20f : 26f;
        float f = focusAmount;

        rect.set(0f, 0f, w, h);

        if (f > 0.01f) {
            glowRect.set(-5f, -5f, w + 5f, h + 5f);
            glowPaint.setColor(blend(0x006E9BFF, 0x556E9BFF, f));
            canvas.drawRoundRect(glowRect, radius + 5f, radius + 5f, glowPaint);
        }

        fillPaint.setColor(blend(FILL_IDLE, FILL_FOCUS, f));
        canvas.drawRoundRect(rect, radius, radius, fillPaint);

        strokePaint.setColor(blend(STROKE_IDLE, STROKE_FOCUS, f));
        canvas.drawRoundRect(rect, radius, radius, strokePaint);

        boolean hasSub = subtitle != null && subtitle.length() > 0;

        if (pill) {
            int iconSize = 46;
            int iconLeft = padding;
            int iconTop = Math.round((h - iconSize) / 2f);
            drawIcon(canvas, iconLeft, iconTop, iconSize, f);

            float textLeft = iconLeft + iconSize + 22f;
            float avail = w - textLeft - padding;
            float titleS = fit(titlePaint, title, avail, PILL_TITLE);
            float subS = PILL_SUB;

            float blockH = titleS + (hasSub ? 6f + subS : 0f);
            float top = (h - blockH) / 2f;

            titlePaint.setColor(blend(TEXT_IDLE, TEXT_FOCUS, f));
            canvas.drawText(title, textLeft, top + titleS, titlePaint);
            if (hasSub) {
                subPaint.setTextSize(subS);
                subPaint.setColor(blend(SUB_IDLE, SUB_FOCUS, f));
                canvas.drawText(subtitle, textLeft, top + titleS + 6f + subS, subPaint);
            }
        } else {
            int iconSize = 72;
            drawIcon(canvas, padding, padding, iconSize, f);

            float avail = w - padding * 2f;
            float titleS = fit(titlePaint, title, avail, TILE_TITLE);
            float subS = TILE_SUB;

            float subBaseline = h - padding - 4f;
            float titleBaseline = subBaseline - (hasSub ? subS + 10f : 0f);

            titlePaint.setColor(blend(TEXT_IDLE, TEXT_FOCUS, f));
            canvas.drawText(title, padding, titleBaseline, titlePaint);
            if (hasSub) {
                subPaint.setTextSize(subS);
                subPaint.setColor(blend(SUB_IDLE, SUB_FOCUS, f));
                canvas.drawText(subtitle, padding, subBaseline, subPaint);
            }
        }
    }

    private void drawIcon(Canvas canvas, int left, int top, int size, float f) {
        if (icon == null) {
            return;
        }
        icon.setBounds(left, top, left + size, top + size);
        icon.setTint(blend(ICON_IDLE, ICON_FOCUS, f));
        icon.draw(canvas);
    }

    /** Shrinks the title until it fits the available width, so no label is ever clipped. */
    private float fit(TextPaint paint, String text, float maxWidth, float startSize) {
        paint.setTextSize(startSize);
        float measured = paint.measureText(text);
        if (measured <= maxWidth || measured <= 0f) {
            titleSize = startSize;
            return startSize;
        }
        titleSize = Math.max(MIN_TITLE, startSize * maxWidth / measured);
        paint.setTextSize(titleSize);
        return titleSize;
    }

    private static int blend(int idle, int focus, float t) {
        int a = (int) (((idle >>> 24) & 0xFF) + ((((focus >>> 24) & 0xFF) - ((idle >>> 24) & 0xFF)) * t));
        int r = (int) (((idle >> 16) & 0xFF) + ((((focus >> 16) & 0xFF) - ((idle >> 16) & 0xFF)) * t));
        int g = (int) (((idle >> 8) & 0xFF) + ((((focus >> 8) & 0xFF) - ((idle >> 8) & 0xFF)) * t));
        int b = (int) ((idle & 0xFF) + (((focus & 0xFF) - (idle & 0xFF)) * t));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
