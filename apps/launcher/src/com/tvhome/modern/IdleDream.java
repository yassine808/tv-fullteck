package com.tvhome.modern;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.icu.text.DateFormat;
import android.icu.util.IslamicCalendar;
import android.icu.util.ULocale;
import android.media.session.MediaController;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.dreams.DreamService;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * The idle screen, made for the panel: true black everywhere, thin light type, nothing bright for
 * long, and the whole face shifting a few pixels every minute.
 *
 *   - a large thin clock with the date (and the Hijri date) under it;
 *   - while music plays or is paused, the cover sits beside the clock, Samsung-ambient style, with
 *     the title, artist, a progress line and previous / play-pause / next / open: LEFT/RIGHT pick,
 *     OK presses, without waking the TV;
 *   - the five Rabat-Salé prayer times along the bottom, the next one in copper with a countdown.
 *
 * It fades in over the home (the window is translucent) and fades out on any other key, so going
 * idle and coming back feel like one surface dimming and lighting again.
 */
public class IdleDream extends DreamService {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Face face;
    private Usage.Playing playing;
    private int sel = Island.PLAY;
    private boolean leaving;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (leaving) {   // woken before the window existed: do not fade in a dream that is leaving
            finish();
            return;
        }
        Fonts.init(this);
        L.load(this);
        setInteractive(true);
        setFullscreen(true);
        setScreenBright(true);
        getWindow().setFormat(PixelFormat.TRANSLUCENT);
        getWindow().setBackgroundDrawable(new ColorDrawable(0));
        face = new Face();
        setContentView(face);
        face.setAlpha(0f);
        face.animate().alpha(1f).setDuration(1400).setInterpolator(new DecelerateInterpolator(1.6f)).start();
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        handler.post(tick);
    }

    @Override
    public void onDreamingStopped() {
        handler.removeCallbacksAndMessages(null);
        super.onDreamingStopped();
    }

    /** Asked to wake: fade out first, then let the home show through. */
    @Override
    public void onWakeUp() {
        leave();
    }

    private void leave() {
        if (leaving) {
            return;
        }
        leaving = true;
        if (face == null) {   // woken before the window existed: nothing to fade
            finish();
            return;
        }
        face.animate().cancel();
        face.animate().alpha(0f).setDuration(450).setInterpolator(new DecelerateInterpolator(1.4f))
                .withEndAction(this::finish).start();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            playing = Usage.nowPlaying(IdleDream.this);
            if (playing != null && (playing.controller == null || playing.title == null || playing.title.isEmpty())) {
                playing = null;
            }
            face.update(playing);
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean media = playing != null && playing.controller != null;
        if (media && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
            if (e.getAction() != KeyEvent.ACTION_DOWN) {
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) {
                sel = Math.max(Island.PREV, sel - 1);
            } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                sel = Math.min(Island.OPEN, sel + 1);
            } else if (e.getRepeatCount() == 0) {
                face.press(sel);
                MediaController.TransportControls tc = playing.controller.getTransportControls();
                try {
                    if (sel == Island.OPEN) {
                        android.content.Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(playing.pkg);
                        if (i == null) {
                            i = getPackageManager().getLaunchIntentForPackage(playing.pkg);
                        }
                        if (i != null) {
                            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(i);
                        }
                        leave();
                        return true;
                    } else if (sel == Island.PREV) {
                        tc.skipToPrevious();
                    } else if (sel == Island.NEXT) {
                        tc.skipToNext();
                    } else if (playing.playing) {
                        tc.pause();
                    } else {
                        tc.play();
                    }
                } catch (Exception ignored) {
                }
                handler.removeCallbacks(tick);
                handler.postDelayed(tick, 300);
            }
            face.invalidate();
            return true;
        }
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE
                || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            return super.dispatchKeyEvent(e);
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            leave();
        }
        return true;
    }

    /** Everything on one canvas. */
    final class Face extends View {
        private final TextPaint clock = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint date = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint hijri = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint pName = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint pTime = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mTitle = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mSub = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();
        private final Matrix m = new Matrix();
        private Usage.Playing now;
        private Bitmap art;
        private BitmapShader artShader;
        private int tint;
        private float music;                 // 0 clock alone .. 1 clock + cover
        private long pressAt = -1;
        private int pressed = -1;
        private String lastTrack;
        private long trackAt = -1;

        Face() {
            super(IdleDream.this);
            setBackgroundColor(0xFF000000);
            clock.setTypeface(Fonts.get("sans-serif-light"));
            clock.setLetterSpacing(-.03f);
            date.setTypeface(Fonts.get("sans-serif-medium"));
            date.setTextSize(30);
            date.setLetterSpacing(.22f);
            hijri.setTextSize(28);
            pName.setTypeface(Fonts.get("sans-serif-medium"));
            pName.setTextSize(19);
            pName.setLetterSpacing(.16f);
            pName.setTextAlign(Paint.Align.CENTER);
            pTime.setTypeface(Fonts.get("sans-serif-light"));
            pTime.setTextSize(36);
            pTime.setTextAlign(Paint.Align.CENTER);
            mTitle.setTypeface(Fonts.get("semibold"));
            mTitle.setTextSize(38);
            mSub.setTypeface(Fonts.get("sans-serif"));
            mSub.setTextSize(26);
        }

        void update(Usage.Playing pl) {
            now = pl;
            Bitmap a = pl == null ? null : pl.art;
            if (a != art) {
                art = a;
                artShader = a == null ? null : new BitmapShader(a, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                tint = a == null ? 0xFFF2C66A : Island.average(a);
            }
            String key = pl == null ? null : pl.title + "|" + pl.artist;
            if (key != null && !key.equals(lastTrack)) {
                if (lastTrack != null) {
                    trackAt = SystemClock.uptimeMillis();
                }
                lastTrack = key;
            }
            invalidate();
        }

        void press(int which) {
            pressed = which;
            pressAt = SystemClock.uptimeMillis();
            invalidate();
        }

        private float ease(float x) {
            x = Math.max(0f, Math.min(1f, x));
            return x * x * (3f - 2f * x);
        }

        @Override
        protected void onDraw(Canvas c) {
            long nowMs = System.currentTimeMillis();
            float w = getWidth(), h = getHeight();
            boolean anim = false;
            float target = now != null ? 1f : 0f;
            music += (target - music) * .08f;
            if (Math.abs(target - music) < .002f) {
                music = target;
            } else {
                anim = true;
            }
            int dim = Prefs.get(IdleDream.this, Prefs.DREAM_DIM);
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            boolean night = hour >= 22 || hour < 6;
            float ink = dim == 0 ? 1f : dim == 1 ? (night ? .62f : .8f) : (night ? .42f : .6f);
            int white = Color.argb((int) (255 * ink), 236, 232, 226);
            int soft = Color.argb((int) (150 * ink), 236, 232, 226);

            // pixel shift: a slow drift, at most 22 px, one full loop in 12 minutes
            double ph = nowMs / 720_000.0 * Math.PI * 2;
            float dx = (float) (Math.sin(ph) * 22), dy = (float) (Math.cos(ph * 1.3) * 12);
            c.save();
            c.translate(dx, dy);
            boolean prayers = Prefs.on(IdleDream.this, Prefs.DREAM_PRAYERS);
            boolean showHijri = Prefs.on(IdleDream.this, Prefs.DREAM_HIJRI);

            // ---- clock and dates: centred alone, on the left beside a cover
            float e = ease(music);
            float cx = w * (.5f - .22f * e);
            float cy = h * (prayers ? .44f : .5f) + 20 * e;
            clock.setTextSize(300 - 70 * e);
            clock.setTextAlign(Paint.Align.CENTER);
            clock.setColor(white);
            String t = Prefs.clock(IdleDream.this, Calendar.getInstance());
            c.drawText(t, cx, cy, clock);
            date.setTextAlign(Paint.Align.CENTER);
            date.setColor(soft);
            String d = new SimpleDateFormat("EEEE d MMMM", L.locale()).format(new Date(nowMs)).toUpperCase(L.locale());
            c.drawText(d, cx, cy + 78, date);
            if (showHijri) {
                hijri.setTextAlign(Paint.Align.CENTER);
                hijri.setColor(Color.argb((int) (170 * ink), 242, 198, 106));
                c.drawText(hijri(nowMs), cx, cy + 128, hijri);
            }

            // ---- music, beside the clock
            if (now != null && music > .01f) {
                float a = e;
                float size = 380;
                float mx = w * .62f, my = h * (prayers ? .44f : .5f) - size / 2 - 60;
                // a soft glow of the cover's colour behind it, very dim (OLED)
                p.setShader(new RadialGradient(mx + size / 2, my + size / 2, size * .95f,
                        Color.argb((int) (60 * a * ink), Color.red(tint), Color.green(tint), Color.blue(tint)), 0, Shader.TileMode.CLAMP));
                c.drawRect(mx - size, my - size, mx + size * 2, my + size * 2, p);
                p.setShader(null);
                // new track: the cover settles in with a small scale
                float swell = 0f;
                if (trackAt >= 0) {
                    float tt = (SystemClock.uptimeMillis() - trackAt) / 600f;
                    if (tt >= 1) {
                        trackAt = -1;
                    } else {
                        swell = 1f - ease(tt);
                        anim = true;
                    }
                }
                float s = size * (1f - .06f * swell);
                float ax = mx + (size - s) / 2, ay = my + (size - s) / 2;
                r.set(ax, ay, ax + s, ay + s);
                if (artShader != null) {
                    m.setScale(s / art.getWidth(), s / art.getHeight());
                    m.postTranslate(ax, ay);
                    artShader.setLocalMatrix(m);
                    p.setColor(Color.argb((int) (255 * a * ink), 255, 255, 255));
                    p.setShader(artShader);
                    c.drawRoundRect(r, 26, 26, p);
                    p.setShader(null);
                } else {
                    p.setColor(Color.argb((int) (40 * a), 255, 255, 255));
                    c.drawRoundRect(r, 26, 26, p);
                    Glyphs.draw(c, Glyphs.MUSIC, ax + s / 2, ay + s / 2, s * .35f, Color.argb((int) (200 * a * ink), 255, 255, 255));
                }
                float ty = my + size + 62;
                mTitle.setColor(Color.argb((int) (255 * a * ink), 244, 240, 236));
                c.drawText(TextUtils.ellipsize(now.title, mTitle, size + 260, TextUtils.TruncateAt.END).toString(), mx, ty, mTitle);
                String sub = now.artist == null ? "" : now.artist;
                mSub.setColor(Color.argb((int) (150 * a * ink), 236, 232, 226));
                c.drawText(TextUtils.ellipsize(sub, mSub, size + 260, TextUtils.TruncateAt.END).toString(), mx, ty + 40, mSub);
                // progress line
                if (now.duration > 0) {
                    float f = Math.max(0f, Math.min(1f, now.now() / (float) now.duration));
                    float by = ty + 72;
                    p.setColor(Color.argb((int) (50 * a), 255, 255, 255));
                    c.drawRoundRect(mx, by - 1.5f, mx + size, by + 1.5f, 1.5f, 1.5f, p);
                    p.setColor(Color.argb((int) (210 * a * ink), Color.red(tint), Color.green(tint), Color.blue(tint)));
                    c.drawRoundRect(mx, by - 1.5f, mx + size * f, by + 1.5f, 1.5f, 1.5f, p);
                }
                // controls: previous, play/pause, next, open
                float cyb = ty + 132;
                int[] g = {Glyphs.PREV, now.playing ? Glyphs.PAUSE : Glyphs.PLAY, Glyphs.NEXT, Glyphs.APPS};
                for (int i = 0; i < 4; i++) {
                    float bx = mx + 34 + i * 100;
                    float sc = 1f;
                    if (pressed == i && pressAt >= 0) {
                        float tt = (SystemClock.uptimeMillis() - pressAt) / 220f;
                        if (tt >= 1) {
                            pressAt = -1;
                        } else {
                            sc = 1f - .15f * (float) Math.sin(Math.PI * tt);
                            anim = true;
                        }
                    }
                    boolean foc = sel == i;
                    if (i == 1) {
                        p.setColor(Color.argb((int) (235 * a * ink), 240, 236, 230));
                        c.drawCircle(bx, cyb, 34 * sc, p);
                        Glyphs.draw(c, g[i], bx, cyb, 34 * sc, 0xFF000000);
                    } else {
                        Glyphs.draw(c, g[i], bx, cyb, 34 * sc, Color.argb((int) (220 * a * ink), 240, 236, 230));
                    }
                    if (foc) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(3f);
                        p.setColor(Color.argb((int) (200 * a * ink), 255, 255, 255));
                        c.drawCircle(bx, cyb, i == 1 ? 42 : 34, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                }
                if (now.playing) {
                    postInvalidateDelayed(500);
                }
            }

            // ---- prayer times, a quiet line along the bottom
            if (prayers) {
                long[] pt = PrayerTimes.forDay(nowMs);
                int next = PrayerTimes.nextIndex(pt, nowMs);
                float cw = 200, gap = 30, total = 5 * cw + 4 * gap, x0 = (w - total) / 2, y0 = h * .80f;
                SimpleDateFormat hm = new SimpleDateFormat(Prefs.on(IdleDream.this, Prefs.CLOCK24) ? "HH:mm" : "h:mm", Locale.FRANCE);
                for (int i = 0; i < 5; i++) {
                    float x = x0 + i * (cw + gap) + cw / 2;
                    boolean on = i == next;
                    boolean past = next < 0 || i < next;
                    pName.setColor(on ? Color.argb((int) (230 * ink), 242, 198, 106) : Color.argb((int) ((past ? 70 : 130) * ink), 236, 232, 226));
                    c.drawText(PrayerTimes.FR[i].toUpperCase(Locale.FRANCE), x, y0, pName);
                    pTime.setColor(on ? Color.argb((int) (255 * ink), 248, 240, 230) : Color.argb((int) ((past ? 80 : 170) * ink), 236, 232, 226));
                    c.drawText(hm.format(new Date(pt[i])), x, y0 + 48, pTime);
                    if (on) {
                        long mins = Math.max(0, (pt[i] - nowMs) / 60000);
                        String in = mins >= 60 ? L.t("dans ", "in ") + mins / 60 + " h " + String.format(Locale.FRANCE, "%02d", mins % 60)
                                : L.t("dans ", "in ") + mins + " min";
                        pName.setColor(Color.argb((int) (170 * ink), 242, 198, 106));
                        c.drawText(in.toUpperCase(L.locale()), x, y0 + 84, pName);
                        p.setColor(Color.argb((int) (200 * ink), 242, 198, 106));
                        c.drawCircle(x, y0 - 34, 3, p);
                    }
                }
            }
            c.restore();
            if (anim) {
                postInvalidateOnAnimation();
            }
        }

        private String cacheHijri;
        private long cacheDay = -1;

        private String hijri(long now) {
            long day = now / 86_400_000L;
            if (day == cacheDay && cacheHijri != null) {
                return cacheHijri;
            }
            try {
                ULocale ar = new ULocale("ar_MA@calendar=islamic-umalqura;numbers=latn");
                IslamicCalendar ic = new IslamicCalendar(ar);
                ic.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
                ic.setTime(new Date(now));
                ic.add(Calendar.DAY_OF_MONTH, -1);   // Morocco's sighting is a day behind Umm al-Qura
                cacheHijri = DateFormat.getPatternInstance(ic, "d MMMM y", ar).format(ic).trim()
                        .replaceAll("[\\s\\u0640]*\\u0647[\\u0640\\s]*$", "") + " هـ";
            } catch (Exception e) {
                cacheHijri = "";
            }
            cacheDay = day;
            return cacheHijri;
        }
    }
}
