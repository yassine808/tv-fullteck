package com.tvhome.modern;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewOutlineProvider;

/**
 * One square tile, painted once at its focused size; the activity shrinks idle tiles with
 * a scale transform (pivot top-left), so artwork is always sampled at full resolution and
 * a focus change never triggers a layout pass.
 *
 * App tiles draw a pre-composited square (see {@link HomeActivity#compose}); system tiles
 * paint a glyph on a tinted glass card.
 */
public class Tile extends View {

    public final int fw, fh;           // focused size in px (the view's real size)
    public final String title;
    public final String pkg;           // null for system tiles
    public final int tint;
    public final int glyph;            // 0 for app tiles
    public final Bitmap hero;          // tiny blurred art for the full-screen backdrop (may be null)
    public Runnable action;
    public String verb = "Ouvrir";     // the hero button's label
    public String kind = "Application";
    public String[] info = new String[0];   // label, value, label, value, ...
    public float labelW;               // width of the name shown beside the focused tile
    public int group;                  // Applications grid: section, most useful first (HomeActivity.GROUPS)
    public float gx, gy;               // Applications grid: top-left of the resting tile
    public float caption;              // Applications grid: name under the tile (0 hidden .. 1 shown)

    /** Animated by the activity: 0 idle → 1 focused; ring = focus ring visibility. */
    public float f, ring;

    private String sub;
    private final Bitmap art;
    private final float radius = 22f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fx = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titleP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint subP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF tmp = new RectF();
    private Shader body, gloss, glow, shineShader;
    private final Matrix shineM = new Matrix();

    private long shineStart = -1;
    private long pressStart = -1;

    static final TextPaint NAME = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    static {
        NAME.setTypeface(Fonts.get("sans-serif-medium"));
        NAME.setTextSize(30);
    }

    /** Live state on a system tile (an input with signal): its status line gets an amber lamp. */
    public boolean live;

    private Tile(Context ctx, int w, int h, String title, String pkg, Bitmap art, Bitmap hero,
                 int tint, int glyph, String sub) {
        super(ctx);
        this.fw = w;
        this.fh = h;
        this.title = title;
        this.pkg = pkg;
        this.art = art;
        this.hero = hero;
        this.tint = tint;
        this.glyph = glyph;
        this.sub = sub;
        NAME.setTypeface(Fonts.get("sans-serif-medium"));   // the static block may have run before Fonts.init
        this.labelW = Math.min(420f, NAME.measureText(title)) + 34f;
        setWillNotDraw(false);
        setPivotX(0);
        setPivotY(0);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        stroke.setStyle(Paint.Style.STROKE);
        titleP.setTypeface(Fonts.get("sans-serif-medium"));
        titleP.setColor(0xFFF4F6FA);
        subP.setTypeface(Fonts.get("sans-serif"));
    }

    public static Tile app(Context ctx, int w, int h, String title, String pkg, Bitmap art, Bitmap hero, int tint) {
        return new Tile(ctx, w, h, title, pkg, art, hero, tint, 0, null);
    }

    public static Tile system(Context ctx, int w, int h, String title, String sub, int glyph, int tint) {
        return new Tile(ctx, w, h, title, null, null, null, tint, glyph, sub);
    }

    public void setSub(String s) {
        if (!TextUtils.equals(s, sub)) {
            sub = s;
            invalidate();
        }
    }

    public String getSub() {
        return sub;
    }

    /** A light band sweeps across once — fired when the tile gains focus. */
    public void shine() {
        shineStart = SystemClock.uptimeMillis();
        invalidate();
    }

    public void press() {
        pressStart = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Extra scale from the press pulse (dip to .94, spring back). */
    public float pressScale() {
        if (pressStart < 0) {
            return 1f;
        }
        float t = (SystemClock.uptimeMillis() - pressStart) / 260f;
        if (t >= 1f) {
            pressStart = -1;
            return 1f;
        }
        return 1f - .06f * (float) Math.sin(Math.PI * t) * (1f - t * .3f);
    }

    public boolean animating() {
        return shineStart >= 0 || pressStart >= 0;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        rect.set(0, 0, w, h);
        gloss = new LinearGradient(0, 0, 0, h * .5f, 0x26FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        if (art != null) {
            BitmapShader bs = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(w / (float) art.getWidth(), h / (float) art.getHeight());
            bs.setLocalMatrix(m);
            body = bs;
        } else {
            float[] hsv = new float[3];
            Color.colorToHSV(tint, hsv);
            int hi = Color.HSVToColor(new float[]{hsv[0], Math.min(hsv[1], .62f), .52f});
            int lo = Color.HSVToColor(new float[]{(hsv[0] + 18) % 360, Math.min(hsv[1], .7f), .2f});
            body = new LinearGradient(0, 0, w * .4f, h, hi, lo, Shader.TileMode.CLAMP);
            glow = new RadialGradient(w * .5f, h * .4f, w * .55f,
                    (Color.HSVToColor(new float[]{hsv[0], .35f, 1f}) & 0x00FFFFFF) | 0x3A000000, 0,
                    Shader.TileMode.CLAMP);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();

        fill.setShader(body);
        c.drawRoundRect(rect, radius, radius, fill);
        fill.setShader(null);

        if (glyph != 0) {
            // 16:9 feature card: icon top-left, title, then the live status line
            fx.setShader(glow);
            c.drawRoundRect(rect, radius, radius, fx);
            fx.setShader(null);
            float pad = h * .17f, gs = h * .30f;
            Glyphs.draw(c, glyph, pad + gs / 2f, pad + gs / 2f, gs, 0xFFF4F6FA);
            titleP.setTextSize(h * .18f);
            titleP.setAlpha((int) (215 + 40 * f));
            c.drawText(title, pad, h * .70f, titleP);
            titleP.setAlpha(255);
            if (sub != null) {
                float sx = pad;
                if (live) {
                    fx.setColor(0xFFF2B233);
                    c.drawCircle(pad + h * .035f, h * .845f, h * .035f, fx);
                    sx += h * .1f;
                }
                subP.setTextSize(h * .135f);   // ~23 px idle, ~23x1.2 focused: readable from the sofa
                subP.setColor(live ? 0xFFF2C66A : 0xA6F4F6FA);
                c.drawText(TextUtils.ellipsize(sub, subP, w - sx - pad, TextUtils.TruncateAt.END).toString(),
                        sx, h * .88f, subP);
            }
        }

        // glass: top sheen + hairline edge
        fx.setShader(gloss);
        c.drawRoundRect(rect, radius, radius, fx);
        fx.setShader(null);
        stroke.setStrokeWidth(1.5f);
        stroke.setColor(blend(0x26FFFFFF, 0x4DFFFFFF, f));
        tmp.set(.75f, .75f, w - .75f, h - .75f);
        c.drawRoundRect(tmp, radius, radius, stroke);

        // shine sweep
        if (shineStart >= 0) {
            float t = (SystemClock.uptimeMillis() - shineStart) / 700f;
            if (t >= 1f) {
                shineStart = -1;
            } else {
                float e = 1f - (1f - t) * (1f - t) * (1f - t);
                float bx = -w * .7f + e * w * 2.4f;
                if (shineShader == null) {
                    shineShader = new LinearGradient(0, 0, w * .4f, h * .4f,
                            new int[]{0x00FFFFFF, 0x38FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
                }
                shineM.setTranslate(bx, 0);
                shineShader.setLocalMatrix(shineM);
                fx.setShader(shineShader);
                c.drawRoundRect(rect, radius, radius, fx);   // the shape clips it: no stencil pass
                fx.setShader(null);
                postInvalidateOnAnimation();
            }
        }

        // name under the tile (Applications grid; the parent does not clip children)
        if (caption > .01f) {
            NAME.setTextSize(34);
            NAME.setTextAlign(Paint.Align.CENTER);
            NAME.setColor(Color.argb((int) (caption * (150 + 105 * f)), 244, 246, 250));
            c.drawText(TextUtils.ellipsize(title, NAME, w - 10, TextUtils.TruncateAt.END).toString(), w / 2f, h + 50, NAME);
            NAME.setTextAlign(Paint.Align.LEFT);
            NAME.setTextSize(30);
        }

        // focus ring, drawn just outside the tile (parent does not clip children)
        if (ring > .01f && (HomeActivity.DBG & 2) == 0) {
            float o = 8f;
            tmp.set(-o, -o, w + o, h + o);
            stroke.setStrokeWidth(14f);
            stroke.setColor(Color.argb((int) (34 * ring), 255, 255, 255));
            c.drawRoundRect(tmp, radius + o, radius + o, stroke);
            stroke.setStrokeWidth(4f);
            stroke.setColor(Color.argb((int) (255 * ring), 255, 255, 255));
            c.drawRoundRect(tmp, radius + o, radius + o, stroke);
        }
    }

    /**
     * Tiles fade (inactive row, scrolled-past) every frame; without this, each translucent
     * tile would be rendered into its own offscreen layer first.
     */
    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    static int blend(int a, int b, float t) {
        int aa = (int) (((a >>> 24) & 255) + (((b >>> 24) & 255) - ((a >>> 24) & 255)) * t);
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bb = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return (aa << 24) | (r << 16) | (g << 8) | bb;
    }
}
