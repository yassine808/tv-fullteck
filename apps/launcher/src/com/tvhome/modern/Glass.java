package com.tvhome.modern;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * The home's surfaces, shared by Réglages and the network drawer so all three read as one system:
 *   card  - dark smoked glass over the stage: a deep base (keeps the motes from crossing text), a faint white
 *           body, a sheen along the top edge and a hairline rim;
 *   focus - what the home's tiles do when focused: the surface brightens and a white ring stands 7 px off it;
 *   pill  - a small glass capsule (toasts, chips).
 */
final class Glass {
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF R = new RectF();

    private Glass() {
    }

    static void card(Canvas c, RectF r, float rad) {
        P.setStyle(Paint.Style.FILL);
        P.setShader(null);
        P.setColor(0xA6080A10);
        c.drawRoundRect(r, rad, rad, P);
        P.setColor(0x12FFFFFF);
        c.drawRoundRect(r, rad, rad, P);
        P.setShader(new LinearGradient(0, r.top, 0, r.top + Math.min(120f, r.height() * .5f),
                0x14FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, P);
        P.setShader(null);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(1.5f);
        P.setColor(0x26FFFFFF);
        R.set(r.left + .75f, r.top + .75f, r.right - .75f, r.bottom - .75f);
        c.drawRoundRect(R, rad, rad, P);
        P.setStyle(Paint.Style.FILL);
    }

    /** amount 0..1: 0 = resting, 1 = focused (fill and ring fade in together). */
    static void focus(Canvas c, RectF r, float rad, float amount) {
        if (amount <= .004f) {
            return;
        }
        P.setStyle(Paint.Style.FILL);
        P.setShader(null);
        P.setColor(((int) (0x2E * amount) << 24) | 0xFFFFFF);
        c.drawRoundRect(r, rad, rad, P);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(3.5f);
        P.setColor(((int) (255 * amount) << 24) | 0xFFFFFF);
        R.set(r.left - 7, r.top - 7, r.right + 7, r.bottom + 7);
        c.drawRoundRect(R, rad + 7, rad + 7, P);
        P.setStyle(Paint.Style.FILL);
    }

    /** The selected-but-not-focused state: a quiet glass fill, no ring. */
    static void selected(Canvas c, RectF r, float rad, float amount) {
        P.setStyle(Paint.Style.FILL);
        P.setShader(null);
        P.setColor(((int) (0x1C * amount) << 24) | 0xFFFFFF);
        c.drawRoundRect(r, rad, rad, P);
    }

    static void pill(Canvas c, RectF r, float alpha) {
        P.setStyle(Paint.Style.FILL);
        P.setShader(null);
        P.setColor(((int) (0xE0 * alpha) << 24) | 0x12151E);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, P);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(1.5f);
        P.setColor(((int) (0x33 * alpha) << 24) | 0xFFFFFF);
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, P);
        P.setStyle(Paint.Style.FILL);
    }

    /** The home's switch: white capsule with a dark knob when on, smoked capsule when off. */
    static void toggle(Canvas c, float x, float y, boolean on, boolean focused) {
        P.setStyle(Paint.Style.FILL);
        P.setShader(null);
        R.set(x, y, x + 76, y + 40);
        P.setColor(on ? 0xFFF4F6FA : 0x33FFFFFF);
        c.drawRoundRect(R, 20, 20, P);
        P.setColor(on ? 0xFF161A24 : (focused ? 0xFFFFFFFF : 0xB3FFFFFF));
        c.drawCircle(on ? x + 56 : x + 20, y + 20, 14, P);
    }
}
