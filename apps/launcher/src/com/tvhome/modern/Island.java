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
 * "Now playing" as a dynamic island: a capsule at the top centre made of the cover itself, blurred
 * and darkened, with the cover, title, artist and app, a live progress bar, and four buttons:
 * previous, play-pause, next and "open in the app" (the app's own icon).
 *
 * When the track changes the island swells for a moment (taller, bigger cover and title) and settles
 * back. The view is laid out at its expanded size; the capsule is drawn centred at the top of it.
 *
 * Shared by the home (focusable from the top panel) and the idle screen ({@link IdleDream}, larger).
 */
public class Island extends View {

    public static final int PREV = 0, PLAY = 1, NEXT = 2, OPEN = 3;

    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint sub = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint time = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private final Matrix m = new Matrix();
    private final float u;          // scale: 1 on the home, larger on the idle screen
    private final boolean times;    // elapsed / total beside the bar

    private Usage.Playing now;
    private String app, lastKey;
    private Bitmap art, blur, icon;
    private BitmapShader artShader, blurShader, iconShader;
    private int tint = 0xFF3A4E8C;
    private int focus = -1;
    private float ring;
    private long pressAt = -1, swellAt = -1;
    private int pressed = -1;
    private float hx0, hw, hh, cPrev, cPlay, cNext, cOpen, cR;   // last drawn geometry, for taps

    public Island(Context c, float scale, boolean showTimes) {
        super(c);
        u = scale;
        times = showTimes;
        title.setTypeface(Fonts.get("semibold"));
        title.setColor(0xFFFFFFFF);
        sub.setTypeface(Fonts.get("sans-serif"));
        sub.setColor(0xB3F4F6FA);
        time.setTypeface(Fonts.get("sans-serif-medium"));
        time.setTextSize(17 * u);
        time.setColor(0x99F4F6FA);
    }

    /** Layout size (the swollen capsule fits inside). */
    public static int width(float scale) {
        return (int) (700 * scale);
    }

    public static int height(float scale) {
        return (int) (128 * scale);
    }

    public void set(Usage.Playing p, String appName, Bitmap appIcon) {
        now = p;
        app = appName;
        if (appIcon != icon) {
            icon = appIcon;
            iconShader = appIcon == null ? null : new BitmapShader(appIcon, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        Bitmap a = p == null ? null : p.art;
        if (a != art) {
            art = a;
            artShader = a == null ? null : new BitmapShader(a, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            blur = a == null ? null : soften(a);
            blurShader = blur == null ? null : new BitmapShader(blur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            tint = a == null ? 0xFF3A4E8C : average(a);
        }
        String key = p == null ? null : p.pkg + "|" + p.title + "|" + p.artist;
        if (key != null && lastKey != null && !key.equals(lastKey)) {
            swellAt = SystemClock.uptimeMillis();   // a new track: swell
        }
        if (key != null) {
            lastKey = key;
        }
        invalidate();
    }

    public void swell() {
        swellAt = SystemClock.uptimeMillis();
        invalidate();
    }

    public Usage.Playing playing() {
        return now;
    }

    public int tint() {
        return tint;
    }

    public void setFocus(int f) {
        if (f != focus) {
            focus = f;
            invalidate();
        }
    }

    public void press(int which) {
        pressed = which;
        pressAt = SystemClock.uptimeMillis();
        invalidate();
    }

    /** A soft, dark copy of the cover for the capsule's body. */
    private static Bitmap soften(Bitmap b) {
        try {
            Bitmap s = Bitmap.createScaledBitmap(b, 12, 12, true);
            return Bitmap.createScaledBitmap(s, 48, 48, true);
        } catch (Exception e) {
            return null;
        }
    }

    static int average(Bitmap b) {
        try {
            Bitmap s = Bitmap.createScaledBitmap(b, 16, 16, true);
            double rr = 0, gg = 0, bb = 0, ws = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int c = s.getPixel(x, y);
                    Color.colorToHSV(c, hsv);
                    double w = hsv[1] * hsv[1] * hsv[2] + .02;   // vivid pixels count most
                    rr += Color.red(c) * w;
                    gg += Color.green(c) * w;
                    bb += Color.blue(c) * w;
                    ws += w;
                }
            }
            int c = Color.rgb((int) (rr / ws), (int) (gg / ws), (int) (bb / ws));
            Color.colorToHSV(c, hsv);
            hsv[1] = Math.min(.75f, Math.max(.35f, hsv[1]));
            hsv[2] = .8f;
            return Color.HSVToColor(hsv);
        } catch (Exception e) {
            return 0xFF3A4E8C;
        }
    }

    private static float ease(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x * x * (3f - 2f * x);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (now == null) {
            return;
        }
        boolean anim = false;
        // swell: up in 0.35 s, hold 2 s, back in 0.6 s
        float sw = 0f;
        if (swellAt >= 0) {
            float t = (SystemClock.uptimeMillis() - swellAt) / 1000f;
            sw = t < .35f ? ease(t / .35f) : t < 2.35f ? 1f : 1f - ease((t - 2.35f) / .6f);
            if (t > 2.95f) {
                swellAt = -1;
                sw = 0f;
            } else {
                anim = true;
            }
        }
        float vw = getWidth();
        float w = (600 + 80 * sw) * u, h = (92 + 30 * sw) * u;
        float x0 = (vw - w) / 2f, y0 = 0;
        float pad = (14 + 4 * sw) * u;
        c.save();
        c.translate(x0, y0);

        // body: the blurred cover, darkened, then a hairline rim
        r.set(0, 0, w, h);
        if (blurShader != null) {
            m.setScale(w / blur.getWidth(), w / blur.getHeight());
            m.postTranslate(0, -(w - h) / 2f);
            blurShader.setLocalMatrix(m);
            p.setColor(0xFFFFFFFF);
            p.setShader(blurShader);
            c.drawRoundRect(r, h / 2, h / 2, p);
            p.setShader(null);
            p.setColor(0xC4070910);
            c.drawRoundRect(r, h / 2, h / 2, p);
        } else {
            p.setColor(0xF0080A0F);
            c.drawRoundRect(r, h / 2, h / 2, p);
        }
        p.setColor(0xFFFFFFFF);
        p.setShader(new LinearGradient(0, 0, 0, h, 0x14FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setColor(Tile.blend(0x2EFFFFFF, (tint & 0x00FFFFFF) | 0x99000000, .5f));
        r.inset(.75f, .75f);
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setStyle(Paint.Style.FILL);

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
            c.drawRoundRect(r, as / 2, as / 2, p);   // round, like a record
            p.setShader(null);
        } else {
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(ax, ay, ax + as, ay + as, tint, 0xFF1A1F2E, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, as / 2, as / 2, p);
            p.setShader(null);
            Glyphs.draw(c, Glyphs.MUSIC, ax + as / 2, ay + as / 2, as * .5f, 0xE6FFFFFF);
        }

        // buttons on the right: previous, play/pause (white disc), next, open in the app
        float cyc = h / 2f;
        float big = h * .58f, sm = h * .24f;
        float xOpen = w - pad - sm - 2 * u;
        float xNext = xOpen - sm * 2 - 16 * u;
        float xPlay = xNext - sm - 12 * u - big / 2;
        float xPrev = xPlay - big / 2 - 12 * u - sm;
        ring += ((focus >= 0 ? 1f : 0f) - ring) * .3f;
        if (Math.abs((focus >= 0 ? 1f : 0f) - ring) > .01f) {
            anim = true;
        }
        float press = 1f;
        if (pressAt >= 0) {
            float t = (SystemClock.uptimeMillis() - pressAt) / 220f;
            if (t >= 1) {
                pressAt = -1;
            } else {
                press = 1f - .14f * (float) Math.sin(Math.PI * t);
                anim = true;
            }
        }
        hx0 = x0;
        hw = w;
        hh = h;
        cPrev = xPrev;
        cPlay = xPlay;
        cNext = xNext;
        cOpen = xOpen;
        cR = big / 2 + 8 * u;
        control(c, Glyphs.PREV, xPrev, cyc, sm, false, focus == PREV, pressed == PREV ? press : 1f);
        control(c, now.playing ? Glyphs.PAUSE : Glyphs.PLAY, xPlay, cyc, big / 2, true, focus == PLAY, pressed == PLAY ? press : 1f);
        control(c, Glyphs.NEXT, xNext, cyc, sm, false, focus == NEXT, pressed == NEXT ? press : 1f);
        // open in the app: its icon in a small round frame
        float or = sm * (pressed == OPEN ? press : 1f);
        p.setColor(focus == OPEN ? 0x40FFFFFF : 0x1FFFFFFF);
        c.drawCircle(xOpen, cyc, or + 6 * u, p);
        if (iconShader != null) {
            float is = or + 1 * u;
            m.setScale(is * 2 / icon.getWidth(), is * 2 / icon.getHeight());
            m.postTranslate(xOpen - is, cyc - is);
            iconShader.setLocalMatrix(m);
            p.setColor(0xFFFFFFFF);
            p.setShader(iconShader);
            c.drawCircle(xOpen, cyc, is, p);
            p.setShader(null);
        } else {
            Glyphs.draw(c, Glyphs.APPS, xOpen, cyc, or * 1.3f, 0xE6FFFFFF);
        }
        if (focus == OPEN) {
            focusRing(c, xOpen, cyc, or + 11 * u);
        }

        // text
        float tx = ax + as + 16 * u;
        float tw = xPrev - sm - 18 * u - tx;
        title.setTextSize((25 + 5 * sw) * u);
        sub.setTextSize((20 + 2 * sw) * u);
        String t = now.title != null && !now.title.isEmpty() ? now.title : (app != null ? app : L.t("Lecture en cours", "Now playing"));
        String s = now.artist != null && !now.artist.isEmpty() ? now.artist : "";
        if (app != null && now.title != null) {
            s = s.isEmpty() ? app : s + "  ·  " + app;
        }
        boolean bar = now.duration > 0;
        float ty = h * (bar ? .36f : .44f) + 3 * u;
        float mx = tx;
        if (now.playing) {   // a small level meter before the title
            float tt = SystemClock.uptimeMillis() / 1000f;
            p.setColor(Tile.blend(0xFFFFFFFF, tint | 0xFF000000, .45f));
            for (int i = 0; i < 3; i++) {
                float lv = .35f + .65f * (float) Math.abs(Math.sin(tt * (3.1f + i * 1.7f) + i));
                float bh = 15 * u * lv;
                c.drawRoundRect(mx + i * 6 * u, ty - bh, mx + i * 6 * u + 3.6f * u, ty, 1.8f * u, 1.8f * u, p);
            }
            mx += 26 * u;
            anim = true;
        }
        c.drawText(TextUtils.ellipsize(t, title, tw - (mx - tx), TextUtils.TruncateAt.END).toString(), mx, ty, title);
        if (!s.isEmpty()) {
            c.drawText(TextUtils.ellipsize(s, sub, tw, TextUtils.TruncateAt.END).toString(), tx, ty + (24 + 3 * sw) * u, sub);
        }
        if (bar) {
            float by = h - pad - 1 * u;
            float f = Math.max(0f, Math.min(1f, now.now() / (float) now.duration));
            float bx0 = tx, bx1 = tx + tw;
            if (times) {
                String a = fmt(now.now()), b = fmt(now.duration);
                c.drawText(a, tx, by + 6 * u, time);
                float bw = time.measureText(b);
                c.drawText(b, bx1 - bw, by + 6 * u, time);
                bx0 = tx + time.measureText(a) + 12 * u;
                bx1 = bx1 - bw - 12 * u;
            }
            p.setColor(0x33FFFFFF);
            c.drawRoundRect(bx0, by - 1.5f * u, bx1, by + 1.5f * u, 1.5f * u, 1.5f * u, p);
            p.setColor(Tile.blend(0xFFFFFFFF, tint | 0xFF000000, .25f));
            c.drawRoundRect(bx0, by - 1.5f * u, bx0 + (bx1 - bx0) * f, by + 1.5f * u, 1.5f * u, 1.5f * u, p);
        }
        c.restore();

        if (anim) {
            postInvalidateOnAnimation();
        } else if (now.playing && bar) {
            postInvalidateDelayed(500);
        }
    }

    /** Which button a tap at (lx, ly) in view coordinates hits: PREV..OPEN, or -1 for the capsule, -2 outside. */
    public int hit(float lx, float ly) {
        if (now == null || ly < 0 || ly > hh || lx < hx0 || lx > hx0 + hw) {
            return -2;
        }
        float x = lx - hx0;
        float[] cs = {cPrev, cPlay, cNext, cOpen};
        for (int i = 0; i < 4; i++) {
            if (Math.abs(x - cs[i]) < cR) {
                return i;
            }
        }
        return -1;
    }

    private void focusRing(Canvas c, float cx, float cy, float rad) {
        if (ring <= .01f) {
            return;
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3.5f * u);
        p.setColor(((int) (255 * ring) << 24) | 0xFFFFFF);
        c.drawCircle(cx, cy, rad, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void control(Canvas c, int glyph, float cx, float cy, float rad, boolean main, boolean foc, float s) {
        rad *= s;
        if (main) {
            p.setColor(0xFFF7F8FB);
            c.drawCircle(cx, cy, rad, p);
            Glyphs.draw(c, glyph, cx, cy, rad, 0xFF10131A);
        } else {
            if (foc) {
                p.setColor(0x38FFFFFF);
                c.drawCircle(cx, cy, rad + 8 * u, p);
            }
            Glyphs.draw(c, glyph, cx, cy, rad * 1.15f, 0xE6FFFFFF);
        }
        if (foc) {
            focusRing(c, cx, cy, rad + (main ? 6 : 8) * u);
        }
    }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }
}
