package com.tvhome.modern;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/**
 * "Now playing" as a dynamic island: a black glass capsule at the top centre with the cover, the
 * title, the artist and app, a live progress bar and previous / play-pause / next.
 *
 * Shared by the home (focusable from the top panel) and the idle screen ({@link IdleDream}, drawn
 * larger). The owner feeds it with {@link #set}; while something plays it repaints itself twice a
 * second for the progress bar and the level meter.
 */
public class Island extends View {

    public static final int PREV = 0, PLAY = 1, NEXT = 2;

    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint sub = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint time = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private final Matrix m = new Matrix();
    private final float u;          // scale: 1 on the home, larger on the idle screen
    private final boolean times;    // show elapsed / total under the bar

    private Usage.Playing now;
    private String app;
    private Bitmap art;
    private BitmapShader artShader;
    private int tint = 0xFF3A4E8C;
    private int focus = -1;         // control with focus, -1 none
    private float ring;             // focus ring, animated
    private long pressAt = -1;
    private int pressed = -1;

    public Island(Context c, float scale, boolean showTimes) {
        super(c);
        u = scale;
        times = showTimes;
        title.setTypeface(Fonts.get("semibold"));
        title.setTextSize(25 * u);
        title.setColor(0xFFFFFFFF);
        sub.setTypeface(Fonts.get("sans-serif"));
        sub.setTextSize(20 * u);
        sub.setColor(0xA6F4F6FA);
        time.setTypeface(Fonts.get("sans-serif-medium"));
        time.setTextSize(17 * u);
        time.setColor(0x8CF4F6FA);
        setLayerType(LAYER_TYPE_NONE, null);
    }

    /** Natural size of the capsule. */
    public static int width(float scale) {
        return (int) (600 * scale);
    }

    public static int height(float scale) {
        return (int) (92 * scale);
    }

    public void set(Usage.Playing p, String appName) {
        now = p;
        app = appName;
        Bitmap a = p == null ? null : p.art;
        if (a != art) {
            art = a;
            artShader = a == null ? null : new BitmapShader(a, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            tint = a == null ? 0xFF3A4E8C : average(a);
        }
        invalidate();
    }

    public Usage.Playing playing() {
        return now;
    }

    public void setFocus(int f) {
        if (f != focus) {
            focus = f;
            invalidate();
        }
    }

    public int focus() {
        return focus;
    }

    public void press(int which) {
        pressed = which;
        pressAt = SystemClock.uptimeMillis();
        invalidate();
    }

    private static int average(Bitmap b) {
        try {
            int c = Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0);
            float[] hsv = new float[3];
            Color.colorToHSV(c, hsv);
            hsv[1] = Math.min(.7f, Math.max(.3f, hsv[1]));
            hsv[2] = .75f;
            return Color.HSVToColor(hsv);
        } catch (Exception e) {
            return 0xFF3A4E8C;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float pad = 14 * u;
        // capsule: deep black glass, a whisper of the cover's colour, hairline rim
        r.set(0, 0, w, h);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF0080A0F);
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setShader(new LinearGradient(0, 0, w * .6f, 0, (tint & 0x00FFFFFF) | 0x30000000, 0, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setColor(0x2EFFFFFF);
        r.inset(.75f, .75f);
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setStyle(Paint.Style.FILL);
        if (now == null) {
            return;
        }

        // cover
        float as = h - pad * 2;
        float ax = pad, ay = pad;
        r.set(ax, ay, ax + as, ay + as);
        if (artShader != null) {
            m.setScale(as / art.getWidth(), as / art.getHeight());
            m.postTranslate(ax, ay);
            artShader.setLocalMatrix(m);
            p.setColor(0xFFFFFFFF);
            p.setShader(artShader);
            c.drawRoundRect(r, as * .26f, as * .26f, p);
            p.setShader(null);
        } else {
            p.setShader(new LinearGradient(ax, ay, ax + as, ay + as, tint, 0xFF1A1F2E, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, as * .26f, as * .26f, p);
            p.setShader(null);
            Glyphs.draw(c, Glyphs.MUSIC, ax + as / 2, ay + as / 2, as * .5f, 0xE6FFFFFF);
        }

        // controls on the right: previous, play/pause (white disc), next
        float big = h * .62f, smallR = h * .26f;
        float cyc = h / 2f;
        float xNext = w - pad - smallR - 4 * u;
        float xPlay = xNext - smallR - 14 * u - big / 2;
        float xPrev = xPlay - big / 2 - 14 * u - smallR;
        float rf = ring;
        ring += ((focus >= 0 ? 1f : 0f) - ring) * .3f;
        boolean anim = Math.abs((focus >= 0 ? 1f : 0f) - ring) > .01f;
        float press = 1f;
        if (pressAt >= 0) {
            float t = (SystemClock.uptimeMillis() - pressAt) / 220f;
            if (t >= 1) {
                pressAt = -1;
            } else {
                press = 1f - .12f * (float) Math.sin(Math.PI * t);
                anim = true;
            }
        }
        control(c, Glyphs.PREV, xPrev, cyc, smallR, false, focus == PREV, pressed == PREV ? press : 1f, rf);
        control(c, now.playing ? Glyphs.PAUSE : Glyphs.PLAY, xPlay, cyc, big / 2, true, focus == PLAY, pressed == PLAY ? press : 1f, rf);
        control(c, Glyphs.NEXT, xNext, cyc, smallR, false, focus == NEXT, pressed == NEXT ? press : 1f, rf);

        // text
        float tx = ax + as + 16 * u;
        float tw = xPrev - smallR - 18 * u - tx;
        String t = now.title != null && !now.title.isEmpty() ? now.title : (app != null ? app : L.t("Lecture en cours", "Now playing"));
        String s = now.artist != null && !now.artist.isEmpty() ? now.artist : "";
        if (app != null && now.title != null) {
            s = s.isEmpty() ? app : s + "  ·  " + app;
        }
        float bar = (now.duration > 0) ? 1f : 0f;
        float ty = h * (bar > 0 ? (times ? .33f : .40f) : .44f);
        // level meter before the title while it plays
        float mx = tx;
        if (now.playing) {
            float tt = SystemClock.uptimeMillis() / 1000f;
            p.setColor((tint & 0x00FFFFFF) | 0xFF000000);
            p.setColor(Tile.blend(0xFFFFFFFF, tint | 0xFF000000, .35f));
            for (int i = 0; i < 3; i++) {
                float lv = .35f + .65f * (float) Math.abs(Math.sin(tt * (3.1f + i * 1.7f) + i));
                float bh = 16 * u * lv;
                c.drawRoundRect(mx + i * 6 * u, ty - bh, mx + i * 6 * u + 3.6f * u, ty, 1.8f * u, 1.8f * u, p);
            }
            mx += 26 * u;
            anim = true;
        }
        c.drawText(TextUtils.ellipsize(t, title, tw - (mx - tx), TextUtils.TruncateAt.END).toString(), mx, ty, title);
        if (!s.isEmpty()) {
            c.drawText(TextUtils.ellipsize(s, sub, tw, TextUtils.TruncateAt.END).toString(), tx, ty + (times ? 25 : 28) * u, sub);
        }

        // progress
        if (bar > 0) {
            float by = times ? h - pad + 2 * u : h - pad - 2 * u;
            float f = Math.max(0f, Math.min(1f, now.now() / (float) now.duration));
            float bx0 = tx, bx1 = tx + tw;
            if (times) {
                String a = fmt(now.now()), b = fmt(now.duration);
                c.drawText(a, tx, by + 1, time);
                float bw = time.measureText(b);
                c.drawText(b, bx1 - bw, by + 1, time);
                bx0 = tx + time.measureText(a) + 12 * u;
                bx1 = bx1 - bw - 12 * u;
                by -= 6 * u;
            }
            p.setColor(0x33FFFFFF);
            c.drawRoundRect(bx0, by - 1.6f * u, bx1, by + 1.6f * u, 1.6f * u, 1.6f * u, p);
            p.setColor(0xFFFFFFFF);
            c.drawRoundRect(bx0, by - 1.6f * u, bx0 + (bx1 - bx0) * f, by + 1.6f * u, 1.6f * u, 1.6f * u, p);
            if (now.playing) {
                c.drawCircle(bx0 + (bx1 - bx0) * f, by, 3.6f * u, p);
            }
        }

        if (anim) {
            postInvalidateOnAnimation();
        } else if (now.playing && now.duration > 0) {
            postInvalidateDelayed(500);
        }
    }

    private void control(Canvas c, int glyph, float cx, float cy, float rad, boolean main, boolean foc, float s, float rf) {
        rad *= s;
        if (main) {
            p.setColor(0xFFF7F8FB);
            c.drawCircle(cx, cy, rad, p);
            Glyphs.draw(c, glyph, cx, cy, rad * 1.0f, 0xFF10131A);
        } else {
            p.setColor(foc ? 0x38FFFFFF : 0x00FFFFFF);
            c.drawCircle(cx, cy, rad + 8 * u, p);
            Glyphs.draw(c, glyph, cx, cy, rad * 1.15f, 0xE6FFFFFF);
        }
        if (foc && rf > .01f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.5f * u);
            p.setColor(((int) (255 * rf) << 24) | 0xFFFFFF);
            c.drawCircle(cx, cy, rad + (main ? 6 : 8) * u, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }
}
