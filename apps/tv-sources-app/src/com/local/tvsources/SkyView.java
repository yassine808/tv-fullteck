package com.local.tvsources;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * The screensaver's living sky: colours follow the real sun over Rabat (night, blue hour,
 * dawn, a softened day, dusk), a warm glow sits where the sun is, broad veils of light
 * drift across very slowly, and soft stars twinkle at night.
 *
 * Everything except the stars is painted on a worker thread into a 160x90 bitmap and
 * stretched to the screen with bilinear filtering: at 12x magnification nothing can have
 * an edge, which is the point — the background is pure soft light. Buffers rotate in a
 * ring of four, so the worker never repaints a bitmap the RenderThread may be uploading.
 */
public class SkyView extends View {

    private static final int BW = 160, BH = 90;

    // sky keyframes by sun altitude (degrees): top, middle, horizon colours
    private static final float[] ALT = {-18f, -10f, -4f, 0f, 5f, 14f, 35f};
    private static final int[][] KEY = {
            {0xFF03050B, 0xFF060A16, 0xFF0B1124},   // night
            {0xFF050916, 0xFF0B1330, 0xFF1A2146},   // astronomical twilight
            {0xFF0A1430, 0xFF1C2556, 0xFF4A3B6A},   // blue hour
            {0xFF13234A, 0xFF3A3F72, 0xFFB56A55},   // sunrise / sunset
            {0xFF1B3462, 0xFF4B6596, 0xFFC98C66},   // golden hour
            {0xFF1E4373, 0xFF3F6A9E, 0xFF7E9DBE},   // morning / afternoon
            {0xFF1F4A7E, 0xFF3E6C9F, 0xFF6F91B4},   // day, kept soft: the clock must stay legible
    };

    private final Bitmap[] ring = new Bitmap[4];
    private int next = 1;
    private volatile Bitmap front;
    private final Canvas off = new Canvas();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint starP = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dst = new Rect();
    private final RectF sd = new RectF();
    private final Matrix m = new Matrix();
    private final Bitmap dot;

    private final float[] sx = new float[70], sy = new float[70], sr = new float[70], sph = new float[70], stw = new float[70];

    private Thread worker;
    private volatile boolean running;
    private volatile boolean animate = true;
    private volatile float night;   // 0 day .. 1 full night, for the stars
    private final long t0 = SystemClock.uptimeMillis();
    /** Testing only: `setprop debug.tvsources.sky_hours N` shifts the sky's clock by N hours. */
    volatile long offsetMs = sysInt("debug.tvsources.sky_hours") * 3_600_000L;

    private static int sysInt(String k) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return (Integer) sp.getMethod("getInt", String.class, int.class).invoke(null, k, 0);
        } catch (Throwable t) {
            return 0;
        }
    }

    public SkyView(Context c) {
        super(c);
        for (int i = 0; i < ring.length; i++) {
            ring[i] = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
        }
        front = ring[0];
        dot = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient(16, 16, 16, new int[]{0xFFFFFFFF, 0x66FFFFFF, 0x00FFFFFF},
                new float[]{0f, .3f, 1f}, Shader.TileMode.CLAMP));
        new Canvas(dot).drawCircle(16, 16, 16, g);
        Random r = new Random(3);
        for (int i = 0; i < sx.length; i++) {
            sx[i] = r.nextFloat();
            sy[i] = (float) Math.pow(r.nextFloat(), 1.6) * .7f;   // denser high up, none near the horizon
            sr[i] = 1.2f + r.nextFloat() * r.nextFloat() * 2.4f;
            sph[i] = r.nextFloat() * 6.283f;
            stw[i] = .3f + r.nextFloat() * .9f;
        }
        render(0f);   // a correct first frame before the worker starts
    }

    /** false = one still frame, refreshed once a minute (Settings: "Ciel animé" off). */
    public void setAnimate(boolean a) {
        animate = a;
    }

    public void start() {
        if (running) {
            return;
        }
        running = true;
        worker = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            while (running) {
                long now = SystemClock.uptimeMillis();
                render((now - t0) / 1000f);
                postInvalidateOnAnimation();
                long frame = animate ? 33 : 60_000;
                long wait = frame - (SystemClock.uptimeMillis() - now);
                if (wait > 0) {
                    try {
                        Thread.sleep(wait);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "sky");
        worker.start();
    }

    public void stop() {
        running = false;
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
    }

    private static int lerp(int a, int b, float t) {
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }

    private static int sky(float alt, int band) {
        if (alt <= ALT[0]) {
            return KEY[0][band];
        }
        for (int i = 1; i < ALT.length; i++) {
            if (alt <= ALT[i]) {
                float t = (alt - ALT[i - 1]) / (ALT[i] - ALT[i - 1]);
                t = t * t * (3 - 2 * t);
                return lerp(KEY[i - 1][band], KEY[i][band], t);
            }
        }
        return KEY[KEY.length - 1][band];
    }

    private void render(float t) {
        Bitmap b = ring[next];
        next = (next + 1) % ring.length;
        off.setBitmap(b);

        long wall = System.currentTimeMillis() + offsetMs;
        double[] sp = PrayerTimes.sunPos(wall);
        float alt = (float) sp[0], ha = (float) sp[1];
        night = Math.max(0f, Math.min(1f, (-alt - 4f) / 10f));

        int top = sky(alt, 0), mid = sky(alt, 1), hor = sky(alt, 2);
        paint.setShader(new LinearGradient(0, 0, 0, BH, new int[]{top, mid, hor},
                new float[]{0f, .58f, 1f}, Shader.TileMode.CLAMP));
        off.drawRect(0, 0, BW, BH, paint);

        // sun glow: hour angle -90..+90 maps across the screen; it sinks with the sun
        if (alt > -12f) {
            float gx = BW * (.5f + ha / 200f);
            float gy = BH * (.92f - Math.max(-.1f, Math.min(.6f, alt / 45f)));
            float strength = Math.max(0f, Math.min(1f, (alt + 12f) / 14f)) * (alt > 20 ? .55f : 1f);
            int warm = alt < 8 ? 0xFFFF9A5C : 0xFFFFE2B0;
            int a = (int) (110 * strength);
            paint.setShader(new RadialGradient(gx, gy, BW * .75f,
                    new int[]{(warm & 0xFFFFFF) | (a << 24), (warm & 0xFFFFFF) | ((a / 4) << 24), 0},
                    new float[]{0f, .35f, 1f}, Shader.TileMode.CLAMP));
            off.drawRect(0, 0, BW, BH, paint);
        }

        // drifting veils: four broad flattened glows, a full crossing takes several minutes
        int veil = lerp(mid, 0xFFFFFFFF, night > .5f ? .12f : .22f);
        for (int i = 0; i < 4; i++) {
            float speed = .0016f + i * .0005f;
            float cx = (float) (((t * speed + i * .29f) % 1.4f) - .2f) * BW;
            float cy = BH * (.22f + .15f * i + .05f * (float) Math.sin(t * .03f + i * 1.7f));
            float rad = BW * (.42f + .1f * (float) Math.sin(t * .02f + i));
            int a = (int) ((night > .5f ? 26 : 38) * (.7f + .3f * (float) Math.sin(t * .05f + i * 2f)));
            RadialGradient rg = new RadialGradient(0, 0, 100f,
                    new int[]{(veil & 0xFFFFFF) | (a << 24), (veil & 0xFFFFFF) | ((a / 3) << 24), 0},
                    new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP);
            m.setScale(rad / 100f, rad / 100f * .32f);
            m.postTranslate(cx, cy);
            rg.setLocalMatrix(m);
            paint.setShader(rg);
            off.drawRect(0, 0, BW, BH, paint);
        }

        // vignette keeps the eye on the clock
        paint.setShader(new RadialGradient(BW / 2f, BH * .45f, BW * .78f,
                new int[]{0x00000000, 0x00000000, 0x8C000000}, new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP));
        off.drawRect(0, 0, BW, BH, paint);
        paint.setShader(null);
        front = b;
    }

    @Override
    protected void onDraw(Canvas c) {
        dst.set(0, 0, getWidth(), getHeight());
        c.drawBitmap(front, null, dst, blit);
        float n = night;
        if (n > .02f) {
            float t = (SystemClock.uptimeMillis() - t0) / 1000f;
            float w = getWidth(), h = getHeight();
            for (int i = 0; i < sx.length; i++) {
                float tw = .55f + .45f * (float) Math.sin(t * stw[i] + sph[i]);
                float a = n * tw * (.25f + .5f * (1f - sy[i] / .7f));
                float r = sr[i] * 2.2f;
                float x = sx[i] * w + (animate ? t * .35f % w : 0);
                x = x % w;
                float y = sy[i] * h;
                sd.set(x - r, y - r, x + r, y + r);
                starP.setAlpha((int) (255 * Math.min(1f, a)));
                c.drawBitmap(dot, null, sd, starP);
            }
        }
    }
}
