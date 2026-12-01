package com.tvhome.modern;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.Calendar;
import java.util.Random;

/**
 * The goodbye animation, drawn over whatever is on screen before standby, restart or power-off.
 *
 *   0.00-0.45 s  the screen dims to night; the home's copper light gathers in the centre
 *   0.25-1.10 s  motes drift in towards the light and are swallowed by it
 *   0.90-1.45 s  the light folds into a thin horizontal line, then into a point (an old tube going off)
 *   1.10-1.75 s  "Bonne nuit" / "À bientôt" glows under it and fades with the point
 * Standby runs the same film 35 % faster. At the end the request goes to the root service
 * (see {@link Bye}); the activity finishes itself when the screen goes off, so waking up shows the
 * app that was there, not a black frame.
 */
public class ByeActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private String mode = Bye.SLEEP;
    private boolean sent;

    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            finish();
            overridePendingTransition(0, 0);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fonts.init(this);
        L.load(this);
        String m = getIntent().getStringExtra("mode");
        if (m != null) {
            mode = m;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean anim = Prefs.on(this, Prefs.POWER_ANIM);
        float speed = Bye.SLEEP.equals(mode) ? 1.35f : 1f;
        Film film = new Film(this, anim ? speed : 12f);
        setContentView(film);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        long total = (long) (Film.LEN / (anim ? speed : 12f));
        handler.postDelayed(this::send, total);
        // no service (or it ignored us): do not leave a black screen behind
        handler.postDelayed(() -> {
            if (!isFinishing()) {
                finish();
                overridePendingTransition(0, 0);
            }
        }, total + 9000);
    }

    private void send() {
        if (sent) {
            return;
        }
        sent = true;
        Bye.request(this, mode);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        return true;   // the film is short: keys do nothing until the TV is off
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(screenOff);
        } catch (Exception ignored) {
        }
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** The film, in ms of its own clock. */
    final class Film extends View {
        static final float LEN = 1750f;
        private final long t0 = SystemClock.uptimeMillis();
        private final float speed;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final float[] mx, my, ms, md;
        private final String words;

        Film(Context c, float speed) {
            super(c);
            this.speed = speed;
            Random r = new Random(7);
            int n = 46;
            mx = new float[n];
            my = new float[n];
            ms = new float[n];
            md = new float[n];
            for (int i = 0; i < n; i++) {
                double a = r.nextDouble() * Math.PI * 2;
                float d = 380 + r.nextFloat() * 700;
                mx[i] = (float) Math.cos(a) * d;
                my[i] = (float) Math.sin(a) * d * .55f;
                ms[i] = 2 + r.nextFloat() * 5;
                md[i] = r.nextFloat() * .35f;
            }
            text.setTypeface(Fonts.get("sans-serif-light"));
            text.setTextSize(46);
            text.setLetterSpacing(.18f);
            text.setTextAlign(Paint.Align.CENTER);
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            if (Bye.REBOOT.equals(mode)) {
                words = L.t("À tout de suite", "See you in a moment");
            } else if (h >= 20 || h < 5) {
                words = L.t("Bonne nuit", "Good night");
            } else {
                words = L.t("À bientôt", "See you soon");
            }
        }

        private float seg(float t, float a, float b) {
            return Math.max(0f, Math.min(1f, (t - a) / (b - a)));
        }

        private float ease(float x) {
            return 1f - (1f - x) * (1f - x) * (1f - x);
        }

        @Override
        protected void onDraw(Canvas c) {
            float t = (SystemClock.uptimeMillis() - t0) * speed;
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h * .46f;

            // the night falls
            float veil = ease(seg(t, 0, 450));
            c.drawColor(Color.argb((int) (235 * veil), 4, 5, 9));

            // the light gathers, holds, then folds into a line and a point
            float gather = ease(seg(t, 0, 600));
            float fold = seg(t, 900, 1300);       // height collapses
            float pinch = seg(t, 1180, 1450);     // width collapses
            float gone = seg(t, 1400, 1750);
            float rw = (120 + 420 * gather) * (1f - .985f * ease(pinch));
            float rh = (120 + 300 * gather) * (1f - .97f * ease(fold));
            float bright = gather * (1f - gone);
            if (rw > 1 && rh > 1 && bright > .004f) {
                c.save();
                c.scale(1f, rh / rw, cx, cy);
                p.setShader(new RadialGradient(cx, cy, rw,
                        new int[]{Color.argb((int) (255 * bright), 255, 236, 222),
                                Color.argb((int) (150 * bright), 240, 170, 128),
                                Color.argb((int) (40 * bright), 200, 120, 90), 0},
                        new float[]{0f, .18f, .5f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, rw, p);
                p.setShader(null);
                c.restore();
            }
            // the line's bright core once it has folded
            if (fold > 0 && bright > .004f) {
                float lw = rw * (1.1f - .1f * pinch);
                p.setColor(Color.argb((int) (230 * bright * fold), 255, 246, 238));
                c.drawRoundRect(cx - lw, cy - 2.2f, cx + lw, cy + 2.2f, 2.2f, 2.2f, p);
            }

            // motes drift into the light
            for (int i = 0; i < mx.length; i++) {
                float k = ease(seg(t, 250 + md[i] * 1000, 1100 + md[i] * 600));
                if (k <= 0 || k >= 1) {
                    continue;
                }
                float x = cx + mx[i] * (1f - k), y = cy + my[i] * (1f - k);
                float a = Math.min(1f, k * 4f) * (1f - k);
                p.setColor(Color.argb((int) (200 * a), 255, 214, 190));
                c.drawCircle(x, y, ms[i] * (1f - .6f * k), p);
            }

            // the words
            float wa = ease(seg(t, 1100, 1350)) * (1f - seg(t, 1450, 1750));
            if (wa > .004f) {
                text.setColor(Color.argb((int) (230 * wa), 244, 238, 232));
                c.drawText(words, cx, cy + 120 - 10 * wa, text);
            }

            if (t < LEN) {
                postInvalidateOnAnimation();
            } else {
                c.drawColor(0xFF000000);
            }
        }
    }
}
