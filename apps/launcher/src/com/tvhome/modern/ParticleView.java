package com.tvhome.modern;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Floating light motes over the background, in three depth layers:
 * far sparkles (tiny, slow, twinkling), mid motes, and a few large out-of-focus bokeh discs.
 * They rise slowly with a gentle sway, drift a little against the focus direction
 * ({@link #nudge}) for parallax, and pick up the theme colour.
 *
 * Every mote is the same pre-blurred 64 px bitmap drawn scaled with an alpha, so a frame
 * is ~90 textured quads — no per-frame shader setup, no blur pass.
 */
public class ParticleView extends View {

    private static final int N = 90;
    private final float[] x = new float[N], y = new float[N], z = new float[N], r = new float[N],
            ph = new float[N], sp = new float[N], tw = new float[N];
    private final Bitmap dot;
    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();
    private long last;
    private boolean running;
    private float drift, driftTarget;
    private int tint = 0xFFBFD8FF, tintTarget = tint;
    private final Random rnd = new Random(7);

    public ParticleView(Context c) {
        super(c);
        dot = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas dc = new Canvas(dot);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient(32, 32, 32,
                new int[]{0xFFFFFFFF, 0xB0FFFFFF, 0x30FFFFFF, 0x00FFFFFF},
                new float[]{0f, .18f, .5f, 1f}, Shader.TileMode.CLAMP));
        dc.drawCircle(32, 32, 32, g);
        for (int i = 0; i < N; i++) {
            spawn(i, true);
        }
        setWillNotDraw(false);
    }

    private void spawn(int i, boolean anywhere) {
        float layer = rnd.nextFloat();
        z[i] = layer < .62f ? .25f + rnd.nextFloat() * .25f      // far sparkles
                : layer < .93f ? .55f + rnd.nextFloat() * .3f      // mid motes
                : 1f + rnd.nextFloat() * .4f;                       // near bokeh
        r[i] = z[i] < .5f ? 1.4f + rnd.nextFloat() * 1.6f
                : z[i] < .9f ? 3f + rnd.nextFloat() * 4f
                : 18f + rnd.nextFloat() * 26f;
        x[i] = rnd.nextFloat() * 1920f;
        y[i] = anywhere ? rnd.nextFloat() * 1080f : 1080f + r[i] * 3 + rnd.nextFloat() * 80f;
        sp[i] = (6f + rnd.nextFloat() * 10f) * z[i];
        ph[i] = rnd.nextFloat() * 6.283f;
        tw[i] = .4f + rnd.nextFloat() * 1.1f;
    }

    /** Parallax: motes slide a little opposite to a focus move (dir -1 / +1). */
    public void nudge(int dir) {
        driftTarget -= dir * 26f;
    }

    public void setTint(int color) {
        // keep motes luminous: lift the theme colour towards white
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.min(hsv[1], .35f);
        hsv[2] = 1f;
        tintTarget = Color.HSVToColor(hsv);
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

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0f : Math.min(.05f, (now - last) / 1000f);
        last = now;
        float t = now / 1000f;

        drift += (driftTarget - drift) * (1f - (float) Math.exp(-dt / .6f));
        driftTarget *= (float) Math.exp(-dt / 2.5f);   // parallax relaxes back over a few seconds
        if (tint != tintTarget) {
            int nt = Tile.blend(tint, tintTarget, Math.max(.02f, 1f - (float) Math.exp(-dt / .45f)));
            tint = nt == tint ? tintTarget : nt;   // integer rounding would otherwise stall short of the target
            p.setColorFilter(new PorterDuffColorFilter(tint, PorterDuff.Mode.MULTIPLY));
        } else if (p.getColorFilter() == null) {
            p.setColorFilter(new PorterDuffColorFilter(tint, PorterDuff.Mode.MULTIPLY));
        }

        for (int i = 0; i < N; i++) {
            y[i] -= sp[i] * dt;
            if (y[i] < -r[i] * 3) {
                spawn(i, false);
            }
            float sway = (float) Math.sin(t * .23f * tw[i] + ph[i]) * 18f * z[i];
            float px = x[i] + sway + drift * z[i];
            px = ((px % 1980f) + 1980f) % 1980f - 30f;
            float a;
            if (z[i] < .5f) {          // sparkle: twinkle
                a = .25f + .55f * (.5f + .5f * (float) Math.sin(t * 1.3f * tw[i] + ph[i]));
            } else if (z[i] < .9f) {   // mote: steady, soft
                a = .3f + .15f * (float) Math.sin(t * .5f * tw[i] + ph[i]);
            } else {                   // bokeh: faint
                a = .06f + .04f * (float) Math.sin(t * .3f * tw[i] + ph[i]);
            }
            // fade in from the bottom, out towards the top: no mote pops in or out
            float vy = y[i] / 1080f;
            a *= Math.min(1f, (1f - vy) * 4f + .15f) * Math.min(1f, vy * 3f + .1f);
            if (a <= .01f) {
                continue;
            }
            float s = r[i] * 3f;   // the dot's glow extends beyond its core
            dst.set(px - s, y[i] - s, px + s, y[i] + s);
            p.setAlpha((int) (255 * Math.min(1f, a)));
            c.drawBitmap(dot, null, dst, p);
        }
        if (running) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
