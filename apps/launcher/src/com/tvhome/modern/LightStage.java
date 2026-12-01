package com.tvhome.modern;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Arrays;
import java.util.Random;

/**
 * The home's background: a dark stage, light falling from above the top-left corner, cool haze
 * low on the left, and a deep field of light motes in a band that rises from the lower left to
 * the right of the screen.
 *
 * Palettes: each row of the home has its own light (gold for Récents, violet for Applications,
 * azure for Entrées et fonctions); {@link #setPalette} cross-fades the whole stage in ~0.9 s.
 *
 * Start-up: {@link #intro} plays once: the ground lifts from black, the light blooms out of its
 * source, and the motes stream out of the light and settle into the band.
 *
 * Cost: ground, rays and haze are soft light, so each palette is baked once (off the UI thread)
 * into one half-resolution bitmap and drawn as one full-screen quad; two during a palette change.
 * Motes: crisp pin-points in batched drawPoints(), glow sprites for the soft and the large
 * out-of-focus ones. On every focus move they drift against it, nearer ones faster, and glow up.
 */
public class LightStage extends View {

    /** rays, ray core, mote, mote hot core, haze */
    private static final int[][] PALETTES = {
            {0xFFEEC0AE, 0xFFFFE2D4, 0xFFF0A27A, 0xFFFFDCC4, 0xFF4A4E56},   // copper   - Récents
            {0xFFDCC8EC, 0xFFF1E6FA, 0xFFB98AF2, 0xFFE6D2FF, 0xFF3D3A58},   // violet - Applications
            {0xFFC2D6F2, 0xFFE4EEFC, 0xFF6FB2F0, 0xFFCFE7FF, 0xFF2F3E58},   // azure  - Entrées et fonctions
    };
    private static final int GROUND_TOP = 0xFF0D0F16, GROUND_MID = 0xFF0B0D13, GROUND_LOW = 0xFF101219;

    private static final int N = 150;
    private final float[] hx = new float[N], hy = new float[N];      // position in the band (0..1)
    private final float[] z = new float[N], r = new float[N], ph = new float[N], tw = new float[N];
    private final float[] vx = new float[N], vy = new float[N];
    private final float[] drift = new float[N], delay = new float[N];
    private final Random rnd = new Random(31);

    private final Bitmap[] baked = new Bitmap[PALETTES.length];
    private int palette = 0, prevPalette = 0;
    private long paletteAt = -1;
    private final int[] mote = new int[2];

    private final Paint quad = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint glow = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint pin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect full = new Rect();
    private final RectF dst = new RectF();
    private final Bitmap glowBmp, softBmp;
    private int w, h;

    private static final int SIZES = 2, STEPS = 4;
    private final float[][] pts = new float[SIZES * STEPS][N * 2];
    private final int[] cnt = new int[SIZES * STEPS];

    private long last;
    private final long t0 = SystemClock.uptimeMillis();
    private long introAt = -1;
    private boolean running, motion = true, particles = true;
    private float excite;
    // music: the cover's colour washes over the light; the motes swell with the beat
    private int tintCol = 0, tintPrev = 0;
    private float tintAmt, tintTarget, tintMix = 1f;
    private float pulse, pulseIn, beatGain = 1f;
    private final Paint wash = new Paint(Paint.DITHER_FLAG);
    private Shader washCur, washPrev;

    public LightStage(Context c) {
        super(c);
        setWillNotDraw(false);
        glowBmp = sprite(new int[]{0xFFFFFFFF, 0x80FFFFFF, 0x18FFFFFF, 0x00FFFFFF}, new float[]{0f, .2f, .5f, 1f});
        // out-of-focus disc: a flat bright body with a soft rim, the way a lens renders a point out of focus
        softBmp = sprite(new int[]{0xA6FFFFFF, 0x9AFFFFFF, 0x55FFFFFF, 0x00FFFFFF}, new float[]{0f, .55f, .78f, 1f});
        pin.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < N; i++) {
            place(i);
        }
        applyMoteColour(1f);
    }

    private static Bitmap sprite(int[] cols, float[] stops) {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient(32, 32, 32, cols, stops, Shader.TileMode.CLAMP));
        new Canvas(b).drawCircle(32, 32, 32, g);
        return b;
    }

    /** A mote's place in the band: rising from the lower left to the right, denser on the right. */
    /** Clumps of the band, read off the reference: x, y, spread x, spread y, share. */
    private static final float[][] CLUMPS = {
            {.16f, .665f, .13f, .025f, .20f},   // a thin, sparse line on the left
            {.42f, .60f, .05f, .035f, .10f},
            {.56f, .65f, .035f, .055f, .25f},   // the first dense clump
            {.78f, .61f, .045f, .045f, .32f},   // the densest, right of centre
            {.92f, .54f, .04f, .04f, .07f},
    };

    private void place(int i) {
        float x, y;
        float pick = rnd.nextFloat();
        if (pick < .06f) {   // a few strays anywhere in the band
            x = rnd.nextFloat();
            y = .50f + rnd.nextFloat() * .25f;
        } else {
            float[] k = CLUMPS[CLUMPS.length - 1];
            float acc = .06f;
            for (float[] cl : CLUMPS) {
                acc += cl[4] * .94f;
                if (pick < acc) {
                    k = cl;
                    break;
                }
            }
            x = k[0] + (float) rnd.nextGaussian() * k[2];
            y = k[1] + (float) rnd.nextGaussian() * k[3];
        }
        hx[i] = x;
        hy[i] = y;
        float layer = rnd.nextFloat();
        z[i] = layer < .30f ? .2f + rnd.nextFloat() * .3f          // far: pin-point
                : layer < .88f ? .5f + rnd.nextFloat() * .4f      // mid: small warm disc (most of them)
                : .9f + rnd.nextFloat() * .5f;                    // near: larger, out of focus
        r[i] = z[i] < .5f ? 1f + rnd.nextFloat() * 1f
                : z[i] < .9f ? 4f + rnd.nextFloat() * 5f
                : 9f + rnd.nextFloat() * 7f;
        drift[i] = (rnd.nextFloat() - .35f) * .005f;
        ph[i] = rnd.nextFloat() * 6.283f;
        tw[i] = .4f + rnd.nextFloat() * 1.3f;
        delay[i] = rnd.nextFloat() * .45f;
    }

    // ------------------------------------------------------------------ public

    public void setMotion(boolean on) {
        motion = on;
        start();
    }

    public void setParticles(boolean on) {
        particles = on;
        invalidate();
    }

    /** Cross-fades the stage to one of the row palettes (0 gold, 1 violet, 2 azure). */
    public void setPalette(int p) {
        p = Math.max(0, Math.min(PALETTES.length - 1, p));
        if (p == palette) {
            return;
        }
        prevPalette = paletteProgress() < .5f ? prevPalette : palette;
        palette = p;
        paletteAt = SystemClock.uptimeMillis();
        excite = Math.min(1f, excite + .35f);
        start();
    }

    /**
     * The music's colour: the light and the motes lean towards {@code color} (amount 0 = the palette as
     * is, 1 = fully the cover's colour). Cross-fades over about a second when either changes.
     */
    public void setTint(int color, float amount) {
        color |= 0xFF000000;
        if (amount > 0 && color != tintCol) {
            tintPrev = tintCol == 0 ? color : tintCol;
            washPrev = washCur;
            tintCol = color;
            washCur = null;
            tintMix = 0f;
        }
        tintTarget = amount;
        start();
    }

    /** One beat level from the music (0..1), called many times a second while it plays. */
    public void beat(float level, float gain) {
        pulseIn = Math.max(pulseIn, Math.max(0f, Math.min(1f, level)));
        beatGain = gain;
        if (level > .05f) {
            start();
        }
    }

    private Shader washShader(int col) {
        // the cover's colour where the light falls and in the band of motes, nothing in the corners
        RadialGradient a = new RadialGradient(w * .30f, h * .30f, w * .62f,
                new int[]{withA(col, 0x66), withA(col, 0x26), 0}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP);
        RadialGradient b = new RadialGradient(w * .68f, h * .64f, w * .45f,
                new int[]{withA(col, 0x55), withA(col, 0x18), 0}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP);
        return new android.graphics.ComposeShader(a, b, PorterDuff.Mode.SCREEN);
    }

    /** Plays the start-up animation once. */
    public void intro() {
        introAt = SystemClock.uptimeMillis();
        start();
    }

    /** A focus move: motes drift against it (dir -1 left, +1 right), nearer ones faster, and glow up. */
    public void nudge(int dir) {
        for (int i = 0; i < N; i++) {
            vx[i] -= dir * (45f + 130f * z[i]) * (.7f + .6f * rnd.nextFloat());
            vy[i] += (rnd.nextFloat() - .5f) * 24f * z[i];
        }
        excite = Math.min(1f, excite + .5f);
        start();
    }

    public void start() {
        if (!running) {
            running = true;
            last = 0;
        }
        postInvalidateOnAnimation();
    }

    public void stop() {
        running = false;
    }

    // ------------------------------------------------------------------ baking

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        full.set(0, 0, w, h);
        final int bw = Math.max(1, w / 2), bh = Math.max(1, h / 2);
        // the current palette at once (it is the start-up look), the others off the UI thread
        baked[palette] = bake(palette, bw, bh);
        new Thread(() -> {
            for (int p = 0; p < PALETTES.length; p++) {
                boolean need;
                synchronized (baked) {
                    need = baked[p] == null;
                }
                if (need) {
                    Bitmap b = bake(p, bw, bh);
                    synchronized (baked) {
                        baked[p] = b;
                    }
                }
            }
        }, "stage-bake").start();
    }

    /** Ground, light and haze of one palette at half resolution: all soft, so nothing is lost. */
    private static Bitmap bake(int p, int bw, int bh) {
        int[] pal = PALETTES[p];
        Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        // ground: warm dark grey where the light falls (left), deep navy away from it (right)
        q.setShader(new LinearGradient(0, 0, bw, 0, new int[]{0xFF1A181D, 0xFF121319, 0xFF0D101B},
                new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, bw, bh, q);
        q.setShader(new LinearGradient(0, 0, 0, bh, new int[]{0x00000000, 0x00000000, 0x33000000},
                new float[]{0f, .6f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, bw, bh, q);

        // the light: one broad, very soft cone from just above the top edge (~18 % across), spreading
        // down and a little left, gone by two thirds of the height; no hard beams
        float sx = bw * .17f, sy = -bh * .10f;
        q.setMaskFilter(new BlurMaskFilter(bw * .08f, BlurMaskFilter.Blur.NORMAL));
        Path cone = new Path();
        cone.moveTo(sx - bw * .02f, sy);
        cone.lineTo(sx + bw * .03f, sy);
        cone.lineTo(bw * .58f, bh * .82f);
        cone.lineTo(-bw * .20f, bh * .82f);
        cone.close();
        q.setShader(new LinearGradient(0, sy, 0, bh * .82f,
                new int[]{withA(pal[1], 0x40), withA(pal[0], 0x28), withA(pal[0], 0x10), withA(pal[0], 0)},
                new float[]{0f, .3f, .65f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(cone, q);

        // inside the cone, a few faint streaks of brighter light, as through dust
        q.setMaskFilter(new BlurMaskFilter(bw * .018f, BlurMaskFilter.Blur.NORMAL));
        float[][] streaks = {{-34f, .045f, .34f}, {-18f, .030f, .24f}, {-5f, .036f, .26f}, {7f, .030f, .28f}, {18f, .040f, .32f}, {30f, .034f, .30f}, {40f, .030f, .16f}};
        for (float[] st : streaks) {
            double a = Math.toRadians(st[0]);
            float len = bh * .95f;
            float ex = sx + (float) Math.sin(a) * len, ey = sy + (float) Math.cos(a) * len;
            float half = bw * st[1];
            float nx = (float) Math.cos(a) * half, ny = -(float) Math.sin(a) * half;
            Path path = new Path();
            path.moveTo(sx - nx * .3f, sy - ny * .3f);
            path.lineTo(sx + nx * .3f, sy + ny * .3f);
            path.lineTo(ex + nx, ey + ny);
            path.lineTo(ex - nx, ey - ny);
            path.close();
            int a0 = (int) (255 * st[2]);
            q.setShader(new LinearGradient(sx, sy, ex, ey,
                    new int[]{withA(pal[1], a0), withA(pal[0], a0 / 3), withA(pal[0], 0)},
                    new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(path, q);
        }
        q.setMaskFilter(null);

        // the source glow at the top edge, and the light it spills over the whole left side
        q.setShader(new RadialGradient(bw * .12f, 0, bw * .28f,
                new int[]{withA(pal[1], 0x22), withA(pal[0], 0x0E), 0}, new float[]{0f, .4f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, bw, bh, q);
        q.setShader(new RadialGradient(bw * .25f, bh * .55f, bw * .45f,
                new int[]{withA(pal[0], 0x22), withA(pal[0], 0x0C), 0}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, bw, bh, q);
        // the bright mouth of the light where it enters at the top edge, about a fifth across
        q.setShader(new RadialGradient(bw * .15f, -bh * .04f, bw * .16f,
                new int[]{withA(pal[1], 0x3C), withA(pal[0], 0x1C), 0}, new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, bw, bh, q);
        // the faint glow the band of motes gives the air around it, right of centre
        RadialGradient band = new RadialGradient(bw * .66f, bh * .64f, bw * .36f,
                new int[]{withA(pal[2], 0x2C), withA(pal[2], 0x10), 0}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP);
        Matrix squash = new Matrix();
        squash.setScale(1f, .5f, bw * .66f, bh * .66f);
        band.setLocalMatrix(squash);
        q.setShader(band);
        c.drawRect(0, 0, bw, bh, q);

        // the navy of the right side lightens towards the floor
        q.setShader(new RadialGradient(bw * .92f, bh * 1.15f, bw * .55f,
                new int[]{0x5A1C2848, 0x2A141C34, 0}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, bw, bh, q);

        // cool haze: a long horizontal band of blue-grey mist low on the left
        RadialGradient haze = new RadialGradient(bw * .14f, bh * .94f, bw * .56f,
                new int[]{withA(pal[4], 0xE6), withA(pal[4], 0x78), 0},
                new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP);
        Matrix flat = new Matrix();
        flat.setScale(1.3f, .3f, bw * .14f, bh * .94f);
        haze.setLocalMatrix(flat);
        q.setShader(haze);
        c.drawRect(0, 0, bw, bh, q);

        // vignette: the corners fall away
        q.setShader(new RadialGradient(bw * .45f, bh * .45f, bw * .8f,
                new int[]{0, 0, 0x8C000000}, new float[]{0f, .6f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, bw, bh, q);
        return b;
    }

    private static int lighten(int c, float k) {
        return Tile.blend(c | 0xFF000000, 0xFFFFFFFF, k);
    }

    private static int withA(int c, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF);
    }

    // ------------------------------------------------------------------ drawing

    private float paletteProgress() {
        if (paletteAt < 0) {
            return 1f;
        }
        float p = Math.min(1f, (SystemClock.uptimeMillis() - paletteAt) / 900f);
        return p * p * (3f - 2f * p);
    }

    private void applyMoteColour(float p) {
        int[] a = PALETTES[prevPalette], b = PALETTES[palette];
        mote[0] = Tile.blend(a[2], b[2], p);
        mote[1] = Tile.blend(a[3], b[3], p);
        glow.setColorFilter(new PorterDuffColorFilter(mote[0], PorterDuff.Mode.MULTIPLY));
    }

    private static float ease(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return 1f - (1f - x) * (1f - x) * (1f - x);
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0f : Math.min(.05f, (now - last) / 1000f);
        last = now;
        float t = (now - t0) / 1000f;
        float it = introAt < 0 ? 99f : (now - introAt) / 1000f;   // seconds into the start-up
        boolean introOn = it < 2.6f;
        if (!motion && !introOn) {
            dt = 0f;
        }
        excite *= (float) Math.exp(-Math.max(dt, .016f) / .9f);

        // --- stage: the ground lifts from black, the light blooms out of its source
        float ground = introOn ? ease(it / .9f) : 1f;
        float bloom = introOn ? ease((it - .25f) / 1.3f) : 1f;
        float pp = paletteProgress();
        Bitmap cur, prev;
        synchronized (baked) {
            cur = baked[palette];
            prev = baked[prevPalette];
        }
        c.save();
        if (bloom < 1f) {
            float s = 1.1f - .1f * bloom;
            c.scale(s, s, w * .17f, -h * .08f);
        }
        if (pp < 1f && prev != null && prev != cur) {
            quad.setAlpha((int) (255 * ground));
            c.drawBitmap(prev, null, full, quad);
            if (cur != null) {
                quad.setAlpha((int) (255 * ground * pp));
                c.drawBitmap(cur, null, full, quad);
            }
        } else if (cur != null) {
            quad.setAlpha((int) (255 * Math.min(ground, .25f + .75f * bloom)));
            c.drawBitmap(cur, null, full, quad);
        }
        c.restore();
        // the music's colour
        float kt = 1f - (float) Math.exp(-Math.max(dt, .016f) / .5f);
        tintAmt += (tintTarget - tintAmt) * kt;
        if (Math.abs(tintTarget - tintAmt) < .003f) {
            tintAmt = tintTarget;
        }
        tintMix = Math.min(1f, tintMix + Math.max(dt, .016f) / 1.1f);
        if (tintAmt > .004f && tintCol != 0 && w > 0) {
            if (washCur == null) {
                washCur = washShader(tintCol);
            }
            if (tintMix < 1f && washPrev != null) {
                wash.setShader(washPrev);
                wash.setAlpha((int) (255 * tintAmt * (1f - tintMix) * ground));
                c.drawRect(full, wash);
            }
            wash.setShader(washCur);
            wash.setAlpha((int) (255 * tintAmt * (washPrev == null ? 1f : tintMix) * ground));
            c.drawRect(full, wash);
        }
        // the beat: quick attack, ~180 ms release
        pulse = Math.max(pulseIn, pulse * (float) Math.exp(-Math.max(dt, .016f) / .18f));
        pulseIn = 0f;
        if (pp < 1f) {
            applyMoteColour(pp);
        } else if (mote[0] != PALETTES[palette][2] && tintAmt <= 0f) {
            prevPalette = palette;
            applyMoteColour(1f);
        }
        if (tintAmt > 0f) {
            int base = PALETTES[palette][2], hot = PALETTES[palette][3];
            int tc = Tile.blend(tintPrev == 0 ? tintCol : tintPrev, tintCol, tintMix);
            mote[0] = Tile.blend(base, lighten(tc, .25f), .75f * tintAmt);
            mote[1] = Tile.blend(hot, lighten(tc, .55f), .75f * tintAmt);
            glow.setColorFilter(new PorterDuffColorFilter(mote[0], PorterDuff.Mode.MULTIPLY));
        }

        // --- motes
        if (particles) {
            Arrays.fill(cnt, 0);
            float relax = 1f - (float) Math.exp(-dt / .8f);
            float beat = pulse * beatGain;
            float lift = 1f + excite * .7f + beat * .9f;
            float srcX = w * .17f;
            for (int i = 0; i < N; i++) {
                hx[i] += drift[i] * dt + vx[i] / w * dt;
                hy[i] += vy[i] / h * dt;
                vx[i] -= vx[i] * relax;
                vy[i] -= vy[i] * relax;
                if (hx[i] > 1.04f) {
                    hx[i] -= 1.08f;
                } else if (hx[i] < -.04f) {
                    hx[i] += 1.08f;
                }
                float px = hx[i] * w, py = hy[i] * h + 5f * (float) Math.sin(t * .28f * tw[i] + ph[i])
                        - beat * 14f * z[i];
                float a = 1f;
                if (introOn) {   // streaming out of the light into the band
                    float k = ease((it - .35f - delay[i]) / 1.6f);
                    if (k <= 0f) {
                        continue;
                    }
                    px = srcX + (px - srcX) * k;
                    py = py * k;
                    a = k;
                }
                float twk = .5f + .5f * (float) Math.sin(t * 1.6f * tw[i] + ph[i]);
                if (z[i] < .5f) {
                    float al = Math.min(1f, (.18f + .32f * twk) * lift * a);
                    int b = (r[i] < 1.6f ? 0 : 1) * STEPS + Math.min(STEPS - 1, (int) (al * STEPS));
                    pts[b][cnt[b]++] = px;
                    pts[b][cnt[b]++] = py;
                } else if (z[i] < .9f) {
                    float s = r[i] * (1f + .55f * beat * z[i]);
                    dst.set(px - s, py - s, px + s, py + s);
                    glow.setAlpha((int) (255 * Math.min(1f, (.50f + .35f * twk) * lift * a)));
                    c.drawBitmap(softBmp, null, dst, glow);
                } else {
                    float s = r[i] * (1f + .35f * beat);
                    dst.set(px - s, py - s, px + s, py + s);
                    glow.setAlpha((int) (255 * Math.min(1f, (.26f + .10f * twk) * lift * a)));
                    c.drawBitmap(softBmp, null, dst, glow);
                }
            }
            pin.setColor(mote[1]);
            for (int b = 0; b < SIZES * STEPS; b++) {
                if (cnt[b] == 0) {
                    continue;
                }
                pin.setStrokeWidth(b < STEPS ? 2.2f : 3.6f);
                pin.setAlpha((int) (255 * ((b % STEPS) + .8f) / STEPS));
                c.drawPoints(pts[b], 0, cnt[b], pin);
            }
        }
        if (running && (motion || introOn || pp < 1f || excite > .01f || pulse > .01f || tintAmt != tintTarget || tintMix < 1f)) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
