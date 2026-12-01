package com.tvhome.modern;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Every system icon, painted on a 24-unit grid with one stroke style (round caps and
 * joins, 1.6 units), so HDMI, network, settings and the status-bar icons all read as
 * one family at any size — no bitmaps to blur when a tile scales.
 */
public final class Glyphs {

    public static final int HDMI = 1, SHARE = 2, GLOBE = 3, GEAR = 4, GRID = 5,
            BTN_OK = 6, BTN_MENU = 7, BTN_LR = 8, BTN_BACK = 9, BTN_UD = 10, DOTS = 11,
            SLIDERS = 12, MOON = 13, SOUND = 14, DISPLAY = 15, WIFI = 16, INFO = 17, LANG = 18,
            SHIELD = 19, POWER = 20, BT = 21, CLOCK = 22, USER = 23, PICTURE = 24, PLAY = 25, PAUSE = 26,
            NEXT = 27, PREV = 28, APPS = 29, CHECK = 30, KEYBOARD = 31, MUSIC = 32;

    /** Network status icons (Windows-tray style). */
    public static final int NET_OFFLINE = -1, NET_ETHERNET = 100;   // 0..4 = Wi-Fi bars

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();
    private static final RectF R = new RectF();

    private Glyphs() {
    }

    /** Draws glyph `type` centred at (cx, cy), `size` px square. */
    public static void draw(Canvas c, int type, float cx, float cy, float size, int color) {
        float u = size / 24f;
        c.save();
        c.translate(cx - size / 2f, cy - size / 2f);
        c.scale(u, u);
        P.setColor(color);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(1.6f);
        P.setStrokeCap(Paint.Cap.ROUND);
        P.setStrokeJoin(Paint.Join.ROUND);
        switch (type) {
            case HDMI:
                PATH.reset();
                PATH.moveTo(3, 8.5f);
                PATH.lineTo(21, 8.5f);
                PATH.lineTo(21, 13.2f);
                PATH.lineTo(18.2f, 16);
                PATH.lineTo(5.8f, 16);
                PATH.lineTo(3, 13.2f);
                PATH.close();
                c.drawPath(PATH, P);
                for (int i = 0; i < 5; i++) {
                    c.drawLine(7.4f + i * 2.3f, 11.6f, 7.4f + i * 2.3f, 12.6f, P);
                }
                break;
            case SHARE:
                PATH.reset();
                PATH.moveTo(3, 9.5f);
                PATH.lineTo(3, 6.5f);
                PATH.quadTo(3, 5, 4.5f, 5);
                PATH.lineTo(19.5f, 5);
                PATH.quadTo(21, 5, 21, 6.5f);
                PATH.lineTo(21, 17.5f);
                PATH.quadTo(21, 19, 19.5f, 19);
                PATH.lineTo(13, 19);
                c.drawPath(PATH, P);
                R.set(3 - 6.5f, 19 - 6.5f, 3 + 6.5f, 19 + 6.5f);
                c.drawArc(R, -90, 90, false, P);
                R.set(3 - 3.2f, 19 - 3.2f, 3 + 3.2f, 19 + 3.2f);
                c.drawArc(R, -90, 90, false, P);
                P.setStyle(Paint.Style.FILL);
                c.drawCircle(3.6f, 18.4f, .9f, P);
                break;
            case GLOBE:
                c.drawCircle(12, 12, 9, P);
                R.set(8, 3, 16, 21);
                c.drawOval(R, P);
                c.drawLine(3.4f, 9, 20.6f, 9, P);
                c.drawLine(3.4f, 15, 20.6f, 15, P);
                break;
            case GEAR:
                PATH.reset();
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI / 4 * k;
                    double[] ang = {a - .26, a - .17, a + .17, a + .26};
                    double[] rad = {7.2, 9.6, 9.6, 7.2};
                    for (int j = 0; j < 4; j++) {
                        float x = (float) (12 + rad[j] * Math.cos(ang[j]));
                        float y = (float) (12 + rad[j] * Math.sin(ang[j]));
                        if (k == 0 && j == 0) {
                            PATH.moveTo(x, y);
                        } else {
                            PATH.lineTo(x, y);
                        }
                    }
                    double mid = a + Math.PI / 8;
                    PATH.quadTo((float) (12 + 7.6 * Math.cos(mid - .2)), (float) (12 + 7.6 * Math.sin(mid - .2)),
                            (float) (12 + 7.2 * Math.cos(a + Math.PI / 4 - .26)),
                            (float) (12 + 7.2 * Math.sin(a + Math.PI / 4 - .26)));
                }
                PATH.close();
                c.drawPath(PATH, P);
                c.drawCircle(12, 12, 3, P);
                break;
            case GRID:
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) {
                        R.set(4 + i * 6, 4 + j * 6, 8 + i * 6, 8 + j * 6);
                        c.drawRoundRect(R, 1.2f, 1.2f, P);
                    }
                }
                break;
            case BTN_OK:
                c.drawCircle(12, 12, 9, P);
                P.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 12, 3.4f, P);
                break;
            case BTN_MENU:
                c.drawCircle(12, 12, 9, P);
                c.drawLine(8, 9, 16, 9, P);
                c.drawLine(8, 12, 16, 12, P);
                c.drawLine(8, 15, 16, 15, P);
                break;
            case BTN_LR:
                c.drawCircle(12, 12, 9, P);
                PATH.reset();
                PATH.moveTo(9, 9.5f);
                PATH.lineTo(6.5f, 12);
                PATH.lineTo(9, 14.5f);
                PATH.moveTo(15, 9.5f);
                PATH.lineTo(17.5f, 12);
                PATH.lineTo(15, 14.5f);
                c.drawPath(PATH, P);
                break;
            case BTN_BACK:
                c.drawCircle(12, 12, 9, P);
                PATH.reset();
                PATH.moveTo(10.5f, 8.5f);
                PATH.lineTo(7.5f, 11.5f);
                PATH.lineTo(10.5f, 14.5f);
                PATH.moveTo(7.8f, 11.5f);
                PATH.lineTo(13.5f, 11.5f);
                PATH.quadTo(16.5f, 11.5f, 16.5f, 14);
                c.drawPath(PATH, P);
                break;
            case BTN_UD:
                c.drawCircle(12, 12, 9, P);
                PATH.reset();
                PATH.moveTo(9.5f, 9);
                PATH.lineTo(12, 6.5f);
                PATH.lineTo(14.5f, 9);
                PATH.moveTo(9.5f, 15);
                PATH.lineTo(12, 17.5f);
                PATH.lineTo(14.5f, 15);
                c.drawPath(PATH, P);
                break;
            case SLIDERS:
                c.drawLine(4, 7, 20, 7, P);
                c.drawLine(4, 12, 20, 12, P);
                c.drawLine(4, 17, 20, 17, P);
                P.setStyle(Paint.Style.FILL);
                c.drawCircle(15, 7, 2.3f, P);
                c.drawCircle(8.5f, 12, 2.3f, P);
                c.drawCircle(13, 17, 2.3f, P);
                break;
            case MOON:
                PATH.reset();
                PATH.moveTo(15.5f, 4.2f);
                PATH.cubicTo(9.5f, 4.6f, 5.5f, 9.4f, 6.6f, 14.8f);
                PATH.cubicTo(7.7f, 20.2f, 14.6f, 22.4f, 19.6f, 17.6f);
                PATH.cubicTo(14.2f, 18.2f, 10.6f, 13.4f, 12.2f, 8.8f);
                PATH.cubicTo(12.9f, 6.8f, 14.1f, 5.3f, 15.5f, 4.2f);
                PATH.close();
                c.drawPath(PATH, P);
                break;
            case SOUND:
                PATH.reset();
                PATH.moveTo(4, 9.5f);
                PATH.lineTo(7.5f, 9.5f);
                PATH.lineTo(12, 5.5f);
                PATH.lineTo(12, 18.5f);
                PATH.lineTo(7.5f, 14.5f);
                PATH.lineTo(4, 14.5f);
                PATH.close();
                c.drawPath(PATH, P);
                R.set(10.5f, 8.5f, 17.5f, 15.5f);
                c.drawArc(R, -50, 100, false, P);
                R.set(9, 5, 21, 19);
                c.drawArc(R, -50, 100, false, P);
                break;
            case DISPLAY:
                R.set(3, 4.5f, 21, 16.5f);
                c.drawRoundRect(R, 2, 2, P);
                c.drawLine(8.5f, 20, 15.5f, 20, P);
                c.drawLine(12, 16.5f, 12, 20, P);
                break;
            case WIFI: {
                float[] radii = {4.5f, 9f, 13.5f};
                for (float r : radii) {
                    R.set(12 - r, 19.5f - r, 12 + r, 19.5f + r);
                    c.drawArc(R, -135, 90, false, P);
                }
                P.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 19.2f, 1.6f, P);
                break;
            }
            case LANG:   // a speech bubble with two lines of text
                PATH.reset();
                PATH.moveTo(4, 6.5f);
                PATH.quadTo(4, 4.5f, 6, 4.5f);
                PATH.lineTo(18, 4.5f);
                PATH.quadTo(20, 4.5f, 20, 6.5f);
                PATH.lineTo(20, 14.5f);
                PATH.quadTo(20, 16.5f, 18, 16.5f);
                PATH.lineTo(11, 16.5f);
                PATH.lineTo(7, 20);
                PATH.lineTo(7, 16.5f);
                PATH.lineTo(6, 16.5f);
                PATH.quadTo(4, 16.5f, 4, 14.5f);
                PATH.close();
                c.drawPath(PATH, P);
                c.drawLine(8, 9, 16, 9, P);
                c.drawLine(8, 12.5f, 13.5f, 12.5f, P);
                break;
            case SHIELD:   // a shield with a check: privacy / ad blocking
                PATH.reset();
                PATH.moveTo(12, 3.2f);
                PATH.lineTo(20, 6.2f);
                PATH.lineTo(20, 12.2f);
                PATH.cubicTo(20, 16.6f, 16.4f, 19.6f, 12, 20.8f);
                PATH.cubicTo(7.6f, 19.6f, 4, 16.6f, 4, 12.2f);
                PATH.lineTo(4, 6.2f);
                PATH.close();
                c.drawPath(PATH, P);
                c.drawLine(8.5f, 12, 11, 14.5f, P);
                c.drawLine(11, 14.5f, 15.8f, 9.5f, P);
                break;
            case POWER:
                R.set(4.6f, 5.2f, 19.4f, 20f);
                c.drawArc(R, -55, 290, false, P);
                c.drawLine(12, 3.2f, 12, 11.6f, P);
                break;
            case BT:
                PATH.reset();
                PATH.moveTo(7, 7.6f);
                PATH.lineTo(16.6f, 16.2f);
                PATH.lineTo(12, 20.4f);
                PATH.lineTo(12, 3.6f);
                PATH.lineTo(16.6f, 7.8f);
                PATH.lineTo(7, 16.4f);
                c.drawPath(PATH, P);
                break;
            case CLOCK:
                c.drawCircle(12, 12, 9, P);
                c.drawLine(12, 7, 12, 12, P);
                c.drawLine(12, 12, 15.4f, 14, P);
                break;
            case USER:
                c.drawCircle(12, 8.6f, 3.8f, P);
                PATH.reset();
                PATH.moveTo(4.6f, 20);
                PATH.cubicTo(5.4f, 15.6f, 8.4f, 13.8f, 12, 13.8f);
                PATH.cubicTo(15.6f, 13.8f, 18.6f, 15.6f, 19.4f, 20);
                c.drawPath(PATH, P);
                break;
            case PICTURE:
                R.set(3, 5, 21, 19);
                c.drawRoundRect(R, 2.2f, 2.2f, P);
                PATH.reset();
                PATH.moveTo(3.6f, 17.4f);
                PATH.lineTo(9, 11.6f);
                PATH.lineTo(13, 15.4f);
                PATH.lineTo(15.6f, 12.8f);
                PATH.lineTo(20.4f, 17.4f);
                c.drawPath(PATH, P);
                c.drawCircle(16, 8.8f, 1.5f, P);
                break;
            case PLAY:
                P.setStyle(Paint.Style.FILL);
                PATH.reset();
                PATH.moveTo(8, 5.2f);
                PATH.lineTo(19, 12);
                PATH.lineTo(8, 18.8f);
                PATH.close();
                c.drawPath(PATH, P);
                break;
            case PAUSE:
                P.setStyle(Paint.Style.FILL);
                R.set(6.5f, 5.2f, 10, 18.8f);
                c.drawRoundRect(R, 1, 1, P);
                R.set(14, 5.2f, 17.5f, 18.8f);
                c.drawRoundRect(R, 1, 1, P);
                break;
            case NEXT:
            case PREV:
                if (type == PREV) {
                    c.scale(-1, 1, 12, 12);
                }
                P.setStyle(Paint.Style.FILL);
                PATH.reset();
                PATH.moveTo(5.5f, 6);
                PATH.lineTo(15, 12);
                PATH.lineTo(5.5f, 18);
                PATH.close();
                c.drawPath(PATH, P);
                R.set(15.6f, 6, 18.4f, 18);
                c.drawRoundRect(R, 1, 1, P);
                break;
            case APPS:
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) {
                        R.set(4 + i * 6.2f, 4 + j * 6.2f, 7.8f + i * 6.2f, 7.8f + j * 6.2f);
                        c.drawRoundRect(R, 1.2f, 1.2f, P);
                    }
                }
                break;
            case CHECK:
                c.drawLine(5.4f, 12.6f, 9.8f, 17, P);
                c.drawLine(9.8f, 17, 18.8f, 7.4f, P);
                break;
            case KEYBOARD:
                R.set(2.8f, 6.4f, 21.2f, 17.6f);
                c.drawRoundRect(R, 2, 2, P);
                for (int i = 0; i < 5; i++) {
                    c.drawPoint(6.4f + i * 2.8f, 10, P);
                }
                c.drawLine(8.4f, 14, 15.6f, 14, P);
                break;
            case MUSIC:
                c.drawLine(9.4f, 17, 9.4f, 5.6f, P);
                c.drawLine(9.4f, 5.6f, 19, 4, P);
                c.drawLine(19, 4, 19, 15.4f, P);
                c.drawCircle(7.2f, 17, 2.4f, P);
                c.drawCircle(16.8f, 15.4f, 2.4f, P);
                break;
            case INFO:
                c.drawCircle(12, 12, 9, P);
                c.drawLine(12, 11, 12, 16.5f, P);
                P.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 7.8f, 1.2f, P);
                break;
            case DOTS:
                P.setStyle(Paint.Style.FILL);
                c.drawCircle(6.5f, 12, 1.7f, P);
                c.drawCircle(12, 12, 1.7f, P);
                c.drawCircle(17.5f, 12, 1.7f, P);
                break;
            default:
                break;
        }
        c.restore();
    }

    /**
     * Network status in the Windows 11 tray idiom: a Wi-Fi fan whose lit arcs show signal
     * (unlit arcs stay faintly visible), an RJ45 jack for cable, a crossed fan for offline.
     */
    public static void drawNet(Canvas c, int state, float cx, float cy, float size, int color, int dim) {
        float u = size / 24f;
        c.save();
        c.translate(cx - size / 2f, cy - size / 2f);
        c.scale(u, u);
        P.setStrokeCap(Paint.Cap.ROUND);
        P.setStrokeJoin(Paint.Join.ROUND);
        if (state == NET_ETHERNET) {
            P.setStyle(Paint.Style.STROKE);
            P.setStrokeWidth(1.6f);
            P.setColor(color);
            PATH.reset();
            PATH.moveTo(5, 5);
            PATH.lineTo(19, 5);
            PATH.lineTo(19, 15.5f);
            PATH.lineTo(15.5f, 15.5f);
            PATH.lineTo(15.5f, 19);
            PATH.lineTo(8.5f, 19);
            PATH.lineTo(8.5f, 15.5f);
            PATH.lineTo(5, 15.5f);
            PATH.close();
            c.drawPath(PATH, P);
            for (int i = 0; i < 4; i++) {
                c.drawLine(8.6f + i * 2.25f, 8.2f, 8.6f + i * 2.25f, 10.4f, P);
            }
        } else {
            int bars = state < 0 ? 0 : state;
            P.setStyle(Paint.Style.STROKE);
            P.setStrokeWidth(2f);
            float[] radii = {4.5f, 9f, 13.5f};
            for (int i = 0; i < 3; i++) {
                P.setColor(bars >= i + 2 ? color : dim);
                float r = radii[i];
                R.set(12 - r, 19.5f - r, 12 + r, 19.5f + r);
                c.drawArc(R, -135, 90, false, P);
            }
            P.setStyle(Paint.Style.FILL);
            P.setColor(bars >= 1 ? color : dim);
            c.drawCircle(12, 19.2f, 1.7f, P);
            if (state == NET_OFFLINE) {
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(1.8f);
                P.setColor(color);
                c.drawLine(16.5f, 14.5f, 21, 19, P);
                c.drawLine(21, 14.5f, 16.5f, 19, P);
            }
        }
        c.restore();
    }
}
