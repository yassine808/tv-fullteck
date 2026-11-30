package com.tvhome.modern;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * The home's background: a dark stage lit from above the top-left corner.
 *
 *   - ground: near-black blue charcoal, a touch lighter low on the left where haze gathers;
 *   - light rays: seven soft warm-peach beams fanning down from above the top-left corner;
 *   - haze: grey mist low on the left;
 *   - bokeh: a band of amber light motes across the middle of the screen, crisp at full
 *     resolution (anti-aliased circles with a soft glow), a few large out-of-focus discs, all
 *     twinkling; on every focus move they are pushed the other way, faster the nearer they are,
 *     and glow a little brighter for a moment.
 *
 * Ground, rays and haze are soft light, so they are baked once into one half-resolution
 * bitmap and drawn as a single full-screen quad (on this GPU every extra full-screen layer cost
 * ~7 fps while navigating). Only the motes move: crisp pin-points in a few batched
 * drawPoints() calls, glow sprites for the mid and near ones.
 */
public class LightStage extends View {

    // ground
    private static final int TOP = 0xFF101219, MID = 0xFF0E1016, LOW = 0xFF12141A;
    // light
    private static final int RAY = 0xFFE9B9A0, MOTE = 0xFFFFB27A, MOTE_HOT = 0xFFFFD2A8;

    private static final int N = 170;
    private final float[] x = new float[N], y = new float[N], z = new float[N], r = new float[N],
            ph = new float[N], tw = new float[N], vx = new float[N], vy = new float[N], dx = new float[N];
    private final Random rnd = new Random(23);

    private final Paint ground = new Paint();
    private final Paint haze = new Paint();
    private final Paint rays = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();
    private final Matrix m = new Matrix();
    private Bitmap rayBmp, glowBmp, baseBmp;
    private final Paint base = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final android.graphics.Rect full = new android.graphics.Rect();
    // pin-point motes are drawn in batches: 2 sizes x 4 brightness steps, one drawPoints() each
    private static final int SIZES = 2, STEPS = 4;
    private final float[][] pts = new float[SIZES * STEPS][N * 2];
    private final int[] cnt = new int[SIZES * STEPS];
    private final Paint pin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int w, h;

    private long last, t0 = SystemClock.uptimeMillis();
    private boolean running;
    private boolean motion = true, particles = true;
    private float excite;   // 0..1, decays: brightness kick after a focus move

    public LightStage(Context c) {
        super(c);
        setWillNotDraw(false);
        glowBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient(32, 32, 32, new int[]{0xFFFFFFFF, 0x66FFFFFF, 0x14FFFFFF, 0x00FFFFFF},
                new float[]{0f, .22f, .55f, 1f}, Shader.TileMode.CLAMP));
        new Canvas(glowBmp).drawCircle(32, 32, 32, g);
        glow.setColorFilter(new android.graphics.PorterDuffColorFilter(MOTE, android.graphics.PorterDuff.Mode.MULTIPLY));
        for (int i = 0; i < N; i++) {
            spawn(i, true);
        }
    }

    public void setMotion(boolean on) {
        motion = on;
        invalidate();
    }

    public void setParticles(boolean on) {
        particles = on;
        invalidate();
    }

    /** A focus move: motes drift against it (dir -1 left, +1 right), nearer ones faster, and glow up. */
    public void nudge(int dir) {
        for (int i = 0; i < N; i++) {
            vx[i] -= dir * (55f + 120f * z[i]) * (.7f + .6f * rnd.nextFloat());
            vy[i] += (rnd.nextFloat() - .5f) * 26f * z[i];
        }
        excite = Math.min(1f, excite + .55f);
        start();
    }

    public void start() {
        if (!running) {
            running = true;
            last = 0;
            postInvalidateOnAnimation();
        }
    }

    public void stop() {
        running = false;
    }

    private void spawn(int i, boolean anywhere) {
        float layer = rnd.nextFloat();
        z[i] = layer < .62f ? .2f + rnd.nextFloat() * .35f        // far: tiny, sharp
                : layer < .93f ? .55f + rnd.nextFloat() * .35f    // mid: small with glow
                : .95f + rnd.nextFloat() * .3f;                   // near: large out-of-focus disc
        r[i] = z[i] < .55f ? 1.1f + rnd.nextFloat() * 1.2f
                : z[i] < .95f ? 2.2f + rnd.nextFloat() * 2.4f
                : 10f + rnd.nextFloat() * 16f;
        // the band: most motes between 48 % and 78 % of the height, a few strays lower left
        // a band through the middle, thicker towards the right like the reference; a few strays lower left
        float bx = rnd.nextFloat();
        float band = rnd.nextFloat() < .88f
                ? .44f + (float) rnd.nextGaussian() * (.045f + .04f * bx) + .06f * bx
                : .74f + rnd.nextFloat() * .22f;
        y[i] = band;
        x[i] = anywhere ? bx : (vx[i] > 0 ? -.02f : 1.02f);
        dx[i] = (rnd.nextFloat() - .5f) * .006f;   // own slow drift, screen-widths per second
        ph[i] = rnd.nextFloat() * 6.283f;
        tw[i] = .4f + rnd.nextFloat() * 1.4f;
        if (anywhere) {
            vx[i] = 0;
            vy[i] = 0;
        }
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        ground.setShader(new LinearGradient(0, 0, 0, h, new int[]{TOP, MID, LOW},
                new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP));
        haze.setShader(new RadialGradient(w * .16f, h * 1.08f, w * .7f,
                new int[]{0x707C828C, 0x305E636C, 0x00000000}, new float[]{0f, .42f, 1f}, Shader.TileMode.CLAMP));
        rayBmp = renderRays(w / 2, h / 2);
        baseBmp = Bitmap.createBitmap(w / 2, h / 2, Bitmap.Config.ARGB_8888);
        Canvas bc = new Canvas(baseBmp);
        bc.scale(.5f, .5f);
        bc.drawRect(0, 0, w, h, ground);
        bc.scale(2f, 2f);
        bc.drawBitmap(rayBmp, 0, -PAD, rays);   // the rays are baked in: one full-screen quad per frame
        bc.scale(.5f, .5f);
        bc.drawRect(0, 0, w, h, haze);
        full.set(0, 0, w, h);
        pin.setStrokeCap(Paint.Cap.ROUND);
        pin.setColor(MOTE_HOT);
    }

    /**
     * Five beams from a point just above the top-left corner, drawn at half resolution (they
     * are soft light, so the 2x stretch adds no visible blur) with each beam fading along its
     * length and across its width.
     */
    /** Half-resolution ray layer; PAD rows of overscan above the top edge so the sway never uncovers it. */
    private static final int PAD = 40;

    private static Bitmap renderRays(int bw, int bh) {
        Bitmap b = Bitmap.createBitmap(bw, bh + PAD, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.translate(0, PAD);
        float ox = bw * .18f, oy = -bh * .14f;   // the source: just above the top edge, a fifth of the way across
        // angle from vertical (degrees, + = right), half-width at the far end (of bw), strength, length (of bh)
        float[][] beams = {
                {-4f, .030f, .48f, .80f}, {3f, .020f, .60f, .92f}, {9f, .042f, .52f, .95f}, {15f, .018f, .66f, .88f},
                {21f, .035f, .45f, .82f}, {28f, .022f, .36f, .74f}, {36f, .045f, .24f, .66f}};
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setMaskFilter(new android.graphics.BlurMaskFilter(bw * .011f, android.graphics.BlurMaskFilter.Blur.NORMAL));
        for (float[] be : beams) {
            double a = Math.toRadians(be[0]);
            float len = bh * be[3];
            float ex = ox + (float) Math.sin(a) * len, ey = oy + (float) Math.cos(a) * len;
            float half = bw * be[1];
            float nx = (float) Math.cos(a) * half, ny = -(float) Math.sin(a) * half;
            Path path = new Path();
            path.moveTo(ox - nx * .15f, oy - ny * .15f);
            path.lineTo(ox + nx * .15f, oy + ny * .15f);
            path.lineTo(ex + nx, ey + ny);
            path.lineTo(ex - nx, ey - ny);
            path.close();
            int a0 = (int) (255 * be[2]);
            p.setShader(new LinearGradient(ox, oy, ex, ey,
                    new int[]{(RAY & 0xFFFFFF) | (a0 << 24), (RAY & 0xFFFFFF) | ((a0 * 2 / 5) << 24), RAY & 0xFFFFFF},
                    new float[]{0f, .4f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(path, p);
        }
        // a wide, faint wash under the beams so they sit in lit air, not on black; heavily blurred so
        // the cone never shows an edge, and gone by two thirds of the height
        p.setMaskFilter(new android.graphics.BlurMaskFilter(bw * .06f, android.graphics.BlurMaskFilter.Blur.NORMAL));
        Path wash = new Path();
        wash.moveTo(ox - bw * .02f, oy);
        wash.lineTo(ox + bw * .36f, bh * .7f);
        wash.lineTo(ox - bw * .16f, bh * .7f);
        wash.close();
        p.setShader(new LinearGradient(ox, oy, ox + bw * .08f, bh * .7f, 0x30E9B9A0, 0x00E9B9A0, Shader.TileMode.CLAMP));
        c.drawPath(wash, p);
        p.setMaskFilter(null);
        // the hot spot where the light enters
        p.setShader(new RadialGradient(ox, 0, bw * .22f,
                new int[]{0xA0F6D6C2, 0x30E9B9A0, 0x00E9B9A0}, new float[]{0f, .35f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, -PAD, bw, bh, p);
        return b;
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0f : Math.min(.05f, (now - last) / 1000f);
        last = now;
        float t = (now - t0) / 1000f;
        if (!motion) {
            dt = 0f;
        }
        excite *= (float) Math.exp(-dt / .9f);

        if (baseBmp != null) {
            c.drawBitmap(baseBmp, null, full, base);   // ground + haze, one quad
        }


        if (particles) {
            java.util.Arrays.fill(cnt, 0);
            float relax = 1f - (float) Math.exp(-dt / .8f);
            for (int i = 0; i < N; i++) {
                // own drift + the push from focus moves, which relaxes back to rest
                x[i] += (dx[i] + vx[i] / w) * dt;
                y[i] += vy[i] / h * dt;
                vx[i] -= vx[i] * relax;
                vy[i] -= vy[i] * relax;
                if (x[i] < -.03f || x[i] > 1.03f) {
                    spawn(i, false);
                    x[i] = x[i] < 0 ? 1.02f : -.02f;
                }
                float px = x[i] * w, py = y[i] * h + 6f * (float) Math.sin(t * .3f * tw[i] + ph[i]);
                float twk = .5f + .5f * (float) Math.sin(t * 1.7f * tw[i] + ph[i]);
                float lift = 1f + excite * .8f;
                if (z[i] < .55f) {                 // far: crisp pin-point, batched
                    float a = Math.min(1f, (.35f + .55f * twk) * lift);
                    int b = (r[i] < 1.7f ? 0 : 1) * STEPS + Math.min(STEPS - 1, (int) (a * STEPS));
                    pts[b][cnt[b]++] = px;
                    pts[b][cnt[b]++] = py;
                } else if (z[i] < .95f) {          // mid: glow sprite + a crisp core (batched)
                    float s = r[i] * 4.5f;
                    dst.set(px - s, py - s, px + s, py + s);
                    glow.setAlpha((int) Math.min(255, 255 * (.25f + .35f * twk) * lift));
                    c.drawBitmap(glowBmp, null, dst, glow);
                    int b = STEPS + STEPS - 1;   // large, brightest
                    pts[b][cnt[b]++] = px;
                    pts[b][cnt[b]++] = py;
                } else {                           // near: soft bokeh disc
                    float s = r[i];
                    dst.set(px - s, py - s, px + s, py + s);
                    glow.setAlpha((int) Math.min(255, 255 * (.10f + .08f * twk) * lift));
                    c.drawBitmap(glowBmp, null, dst, glow);
                }
            }
            for (int b = 0; b < SIZES * STEPS; b++) {
                if (cnt[b] == 0) {
                    continue;
                }
                pin.setStrokeWidth(b < STEPS ? 2.4f : 4.2f);
                pin.setAlpha((int) (255 * ((b % STEPS) + .75f) / STEPS));
                c.drawPoints(pts[b], 0, cnt[b], pin);
            }
        }
        if (running && (motion || excite > .01f)) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
