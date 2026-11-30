package com.tvhome.modern;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;

import java.util.Random;

/**
 * Slow, living background: a dark base plus four soft colour pools drifting on Lissajous
 * paths, tinted by whatever is focused.
 *
 * It is rendered in software on its own thread into a 256x144 bitmap (1/7.5 scale) at ~25 fps and drawn
 * stretched with bilinear filtering. The content is pure soft gradients, so the low
 * resolution is invisible, while the GPU cost is a single textured quad instead of five
 * full-screen blended layers. A static grain tile is laid over it to kill 8-bit banding.
 */
public class AuroraView extends View implements Choreographer.FrameCallback {

    private static final int BW = 256, BH = 144;
    private static final boolean GRAIN = false;   // a second full-screen pass: too costly on this GPU
    private static final float R = 100f;   // shader radius; scaled per blob via its local matrix

    // Ring of 4 buffers. onDraw only records a reference: the RenderThread uploads the pixels a
    // frame later. With two buffers the worker could be repainting the very bitmap being uploaded,
    // which tears (half old, half new). A buffer is repainted only 3 publishes (~120 ms) after it
    // was last published, long after any frame that used it has been drawn.
    private final Bitmap[] ring = {
            Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888), Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888), Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888)};
    private int next = 1;
    private volatile Bitmap front = ring[0];
    private final Canvas off = new Canvas();
    private final Object lock = new Object();
    private volatile Thread worker;
    private Thread lastWorker;   // the thread stop() released; start() waits for it
    public long lastRenderMs;
    private final Paint paint = new Paint();
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint grain = new Paint();
    private final Rect dst = new Rect();
    private final Matrix m = new Matrix();

    // current and target colours: [0]=base top, [1]=base bottom, [2..5]=blobs
    private final float[][] cur = new float[6][3];
    private final float[][] dstCol = new float[6][3];
    private final RadialGradient[] blobs = new RadialGradient[4];
    private LinearGradient base;
    private LinearGradient shade;
    private boolean dirty = true;

    private final long t0 = SystemClock.uptimeMillis();
    private long lastFrame;
    private long lastNanos;
    private boolean running;

    // hero artwork: tiny blurred bitmaps cross-faded over the colour field (worker-drawn)
    private Bitmap pendingArt, artCur;
    private boolean pendingSet;
    private long artT0;
    // worker-only: `layer` is the art exactly as last shown; a change snapshots it into `prevLayer`
    // and blends the new art over that snapshot, so a fade never passes through a dimmer frame
    private final Bitmap layer = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
    private final Bitmap prevLayer = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
    private final Canvas lc = new Canvas(layer);
    private final Canvas pc = new Canvas(prevLayer);
    private final Paint plain = new Paint(Paint.FILTER_BITMAP_FLAG);
    private boolean layerValid, prevValid;
    private final Paint artPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF artDst = new RectF();
    private LinearGradient left;
    private static final float ART_ALPHA = .62f, ART_FADE = 700f;

    /** Settings: animate the background at all, and show the focused app's artwork. */
    public volatile boolean motion = true, artEnabled = true;
    private float clock;   // animation time; frozen while motion is off
    private final android.graphics.Path wave = new android.graphics.Path();
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static final float[][] PATH = {   // ax, ay, wx, wy, phase x, phase y, radius
            {.30f, .22f, .041f, .057f, 0.0f, 1.3f, 1.05f},
            {.34f, .26f, .033f, .049f, 2.1f, 0.4f, .90f},
            {.28f, .20f, .052f, .037f, 4.0f, 2.6f, .80f},
            {.38f, .18f, .027f, .061f, 5.2f, 3.9f, 1.15f},
    };

    public AuroraView(Context ctx) {
        super(ctx);
        setTint(0xFF3A4E8C, true);
        Bitmap noise = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
        Random r = new Random(11);
        int[] px = new int[160 * 160];
        for (int i = 0; i < px.length; i++) {
            int v = r.nextInt(256);
            px[i] = Color.argb(255, v, v, v);
        }
        noise.setPixels(px, 0, 160, 0, 0, 160, 160);
        grain.setShader(new BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        grain.setAlpha(9);
        shade = new LinearGradient(0, 0, 0, BH,
                new int[]{0x80000000, 0x1A000000, 0x1A000000, 0xB3000000},
                new float[]{0f, .22f, .55f, 1f}, Shader.TileMode.CLAMP);
        left = new LinearGradient(0, 0, BW, 0,
                new int[]{0xCC000000, 0x80000000, 0x1A000000},
                new float[]{0f, .4f, .85f}, Shader.TileMode.CLAMP);
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(1.4f);
        ColorMatrix dim = new ColorMatrix();
        dim.setScale(.58f, .58f, .58f, 1f);   // backdrop stays dark: light art would wash the text out
        cm.postConcat(dim);
        artPaint.setColorFilter(new ColorMatrixColorFilter(cm));
    }

    /** Cross-fades the backdrop artwork to `b` (null = colour field only). */
    public synchronized void setArt(Bitmap b) {
        pendingArt = b;
        pendingSet = true;
    }

    /** Re-themes the background around a colour; fades there over ~1.2 s. */
    public synchronized void setTint(int color, boolean instant) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        float h = hsv[0], s = Math.min(hsv[1], .72f);
        set(0, h + 8, s * .55f, .075f);
        set(1, h - 10, s * .45f, .035f);
        set(2, h, s, .50f);
        set(3, h + 28, s * .85f, .34f);
        set(4, h - 36, s * .9f, .30f);
        set(5, 228, .55f, .26f);   // a constant deep indigo keeps every theme in one family
        if (instant) {
            for (int i = 0; i < 6; i++) {
                System.arraycopy(dstCol[i], 0, cur[i], 0, 3);
            }
        }
        dirty = true;
    }

    private void set(int i, float h, float s, float v) {
        int c = Color.HSVToColor(new float[]{(h + 360) % 360, clamp(s), clamp(v)});
        dstCol[i][0] = Color.red(c);
        dstCol[i][1] = Color.green(c);
        dstCol[i][2] = Color.blue(c);
    }

    /**
     * One drawing thread at a time: the canvas and the buffer ring are not thread-safe. A quick
     * pause/resume (Home pressed while the activity restarts) used to start a second thread while
     * the first was still in its loop, and two threads drawing on {@code off} crashed in Skia
     * (SIGSEGV in SkCanvas::attemptBlurredRRectDraw, 2026-11-30). Each thread now runs only while it
     * is the current {@code worker}, and start() waits for the previous one to leave.
     */
    public void start() {
        if (running && worker != null) {
            return;
        }
        Thread old = worker != null ? worker : lastWorker;
        if (old != null && old != Thread.currentThread()) {
            try {
                old.join(200);
            } catch (InterruptedException ignored) {
            }
        }
        running = true;
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                long prev = SystemClock.uptimeMillis();
                while (running && worker == Thread.currentThread()) {
                    long now = SystemClock.uptimeMillis();
                    float elapsed = (now - prev) / 1000f;
                    stepColours(Math.min(.1f, elapsed));
                    prev = now;
                    Bitmap back = ring[next];
                    next = (next + 1) % ring.length;
                    off.setBitmap(back);
                    float step = elapsed;
                    if (motion) {
                        clock += Math.min(.1f, Math.max(0f, step));
                    }
                    render(clock);
                    synchronized (lock) {
                        front = back;
                    }
                    lastRenderMs = SystemClock.uptimeMillis() - now;
                    postInvalidateOnAnimation();
                    long wait = 40 - (SystemClock.uptimeMillis() - now);
                    if (wait > 0) {
                        try {
                            Thread.sleep(wait);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
            }
        }, "aurora");
        worker.start();
    }

    public void stop() {
        running = false;
        Thread old = worker;
        worker = null;
        lastWorker = old;
        if (old != null) {
            old.interrupt();   // wakes it from its frame sleep so it leaves the loop promptly
        }
    }

    @Override
    public void doFrame(long nanos) {
    }

    private synchronized void stepColours(float dt) {
        float k = 1f - (float) Math.exp(-dt / .38f);   // ~1.2 s to settle
        boolean moved = false;
        for (int i = 0; i < 6; i++) {
            for (int c = 0; c < 3; c++) {
                float d = dstCol[i][c] - cur[i][c];
                if (Math.abs(d) > .25f) {
                    cur[i][c] += d * k;
                    moved = true;
                } else {
                    cur[i][c] = dstCol[i][c];
                }
            }
        }
        if (moved) {
            dirty = true;
        }
    }

    private int col(int i, int alpha) {
        return Color.argb(alpha, (int) cur[i][0], (int) cur[i][1], (int) cur[i][2]);
    }

    private void render(float t) {   // worker thread only
        if (dirty || base == null) {
            base = new LinearGradient(0, 0, 0, BH, col(0, 255), col(1, 255), Shader.TileMode.CLAMP);
            for (int i = 0; i < 4; i++) {
                blobs[i] = new RadialGradient(0, 0, R,
                        new int[]{col(2 + i, 150), col(2 + i, 60), col(2 + i, 0)},
                        new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP);
            }
            dirty = false;
        }
        paint.setShader(base);
        off.drawRect(0, 0, BW, BH, paint);
        for (int i = 0; i < 4; i++) {
            float[] p = PATH[i];
            float cx = BW * (.5f + p[0] * (float) Math.sin(t * p[2] + p[4]));
            float cy = BH * (.42f + p[1] * (float) Math.sin(t * p[3] + p[5]));
            float rad = BW * .55f * p[6] * (1f + .08f * (float) Math.sin(t * .05f + i));
            m.setScale(rad / R, rad / R * .62f);   // flattened pools read as light, not balls
            m.postTranslate(cx, cy);
            blobs[i].setLocalMatrix(m);
            paint.setShader(blobs[i]);
            off.drawRect(0, 0, BW, BH, paint);
        }
        drawArt(t);
        paint.setShader(left);
        off.drawRect(0, 0, BW, BH, paint);
        paint.setShader(shade);
        off.drawRect(0, 0, BW, BH, paint);
        paint.setShader(null);
        drawWaves(t);   // last: light sits on top of the shading, like a glow
    }

    /**
     * Two translucent ribbons of light flowing across the lower half, like a slow tide:
     * each is the band between two sine curves, lit by a vertical gradient. Drawn in the
     * low-resolution buffer, so the stretch to full screen leaves them perfectly soft.
     */
    private void drawWaves(float t) {
        for (int k = 0; k < 2; k++) {
            float base = BH * (k == 0 ? .66f : .74f);
            float amp = BH * (k == 0 ? .07f : .05f);
            float thick = BH * (k == 0 ? .1f : .07f);
            float sp = k == 0 ? .09f : -.07f;
            wave.reset();
            int steps = 32;
            for (int i = 0; i <= steps; i++) {
                float xx = BW * i / (float) steps;
                float yy = base + amp * (float) Math.sin(xx / BW * 5.2f + t * sp * 6f + k * 1.7f)
                        + amp * .45f * (float) Math.sin(xx / BW * 11f - t * sp * 4f);
                if (i == 0) {
                    wave.moveTo(xx, yy);
                } else {
                    wave.lineTo(xx, yy);
                }
            }
            for (int i = steps; i >= 0; i--) {
                float xx = BW * i / (float) steps;
                float yy = base + thick * (.6f + .4f * (float) Math.sin(xx / BW * 3.1f + t * .2f + k))
                        + amp * (float) Math.sin(xx / BW * 4.4f + t * sp * 5f + k * 2.3f);
                wave.lineTo(xx, yy);
            }
            wave.close();
            int c = col(k == 0 ? 2 : 3, 255);
            int lit = Tile.blend(c, 0xFFFFFFFF, .45f);
            wavePaint.setShader(new LinearGradient(0, base - amp, 0, base + thick + amp,
                    new int[]{(lit & 0x00FFFFFF) | 0x6E000000, (c & 0x00FFFFFF) | 0x33000000, 0},
                    new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
            off.drawPath(wave, wavePaint);
        }
    }

    private void drawArt(float t) {   // worker thread only
        boolean changed = false;
        Bitmap next = null;
        synchronized (this) {
            if (pendingSet) {
                pendingSet = false;
                if (pendingArt != artCur) {
                    next = pendingArt;
                    changed = true;
                }
            }
        }
        long now = SystemClock.uptimeMillis();
        if (changed) {
            prevLayer.eraseColor(0);
            if (layerValid) {
                pc.drawBitmap(layer, 0, 0, null);
            }
            prevValid = layerValid;
            artCur = next;
            artT0 = now;
        }
        float p = Math.min(1f, (now - artT0) / ART_FADE);
        p = p * p * (3f - 2f * p);
        // slow Ken Burns: 8 % over-scan, drifting on a 40 s loop
        float s = 1.08f + .03f * (float) Math.sin(t * .11f);
        float w = BW * s, h = BH * s;
        float dx = (BW - w) / 2f + BW * .02f * (float) Math.sin(t * .07f);
        float dy = (BH - h) / 2f + BH * .02f * (float) Math.cos(t * .09f);
        artDst.set(dx, dy, dx + w, dy + h);   // over-scan keeps the edges off-screen

        layer.eraseColor(0);
        boolean any = false;
        if (prevValid && p < 1f) {
            // fading to another picture: the old one stays opaque underneath;
            // fading to no picture: the old one itself fades out
            plain.setAlpha(artCur == null ? (int) (255 * (1f - p)) : 255);
            lc.drawBitmap(prevLayer, 0, 0, plain);
            any = true;
        } else {
            prevValid = false;
        }
        if (artCur != null && artEnabled) {
            artPaint.setAlpha(prevValid ? (int) (255 * p) : 255);
            if (!prevValid && p < 1f) {
                artPaint.setAlpha((int) (255 * p));   // first picture: fade in from the colour field
            }
            lc.drawBitmap(artCur, null, artDst, artPaint);
            any = true;
        }
        layerValid = any;
        if (any) {
            plain.setAlpha((int) (255 * ART_ALPHA));
            off.drawBitmap(layer, 0, 0, plain);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        dst.set(0, 0, getWidth(), getHeight());
        synchronized (lock) {
            canvas.drawBitmap(front, null, dst, blit);
        }
        if (GRAIN) {
            canvas.drawRect(dst, grain);
        }
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
