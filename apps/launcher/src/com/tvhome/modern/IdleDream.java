package com.tvhome.modern;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.icu.text.DateFormat;
import android.icu.util.IslamicCalendar;
import android.icu.util.ULocale;
import android.media.session.MediaController;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * The idle screen (screensaver), made of the home's own pieces: the copper light and its motes
 * behind a large clock, the date (and the Hijri date), the five Rabat-Salé prayer times with the
 * next one lit, and, while something plays or is paused, the now-playing island at the top with
 * its controls: LEFT/RIGHT pick previous / play-pause / next, OK presses it. Any other key wakes
 * the TV as usual.
 *
 * Réglages > Écran de veille drives it (light, prayers, Hijri, brightness). The whole face drifts
 * a few pixels every minute so nothing stays still on the panel.
 */
public class IdleDream extends DreamService {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LightStage stage;
    private Face face;
    private Island island;
    private Usage.Playing playing;
    private boolean islandShown;
    private int islandSel = Island.PLAY;
    private static final float ISL = 1.3f;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        Fonts.init(this);
        L.load(this);
        setInteractive(true);
        setFullscreen(true);
        setScreenBright(true);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF06080D);
        stage = new LightStage(this);
        stage.setMotion(Prefs.on(this, Prefs.DREAM_ANIM));
        stage.setParticles(Prefs.on(this, Prefs.DREAM_ANIM));
        root.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        face = new Face();
        root.addView(face, new FrameLayout.LayoutParams(-1, -1));
        island = new Island(this, ISL, true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Island.width(ISL), Island.height(ISL), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = 64;
        root.addView(island, lp);
        island.setAlpha(0f);
        island.setVisibility(View.INVISIBLE);
        setContentView(root);
        root.setAlpha(0f);
        root.animate().alpha(1f).setDuration(1200).start();
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        stage.start();
        handler.post(tick);
    }

    @Override
    public void onDreamingStopped() {
        handler.removeCallbacksAndMessages(null);
        stage.stop();
        super.onDreamingStopped();
    }

    /** Media once a second; the face repaints every second too (the colon, the countdown). */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            playing = Usage.nowPlaying(IdleDream.this);
            boolean show = playing != null && playing.controller != null && playing.title != null && !playing.title.isEmpty();
            if (show) {
                island.set(playing, label(playing.pkg));
            }
            if (show != islandShown) {
                islandShown = show;
                island.animate().cancel();
                if (show) {
                    island.setVisibility(View.VISIBLE);
                    island.animate().alpha(1f).setDuration(500).start();
                    island.setFocus(islandSel);
                } else {
                    island.animate().alpha(0f).setDuration(400).withEndAction(() -> island.setVisibility(View.INVISIBLE)).start();
                }
            }
            face.invalidate();
            handler.postDelayed(this, 1000);
        }
    };

    private String label(String pkg) {
        try {
            return String.valueOf(getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean media = islandShown && playing != null && playing.controller != null;
        if (media && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
            if (e.getAction() != KeyEvent.ACTION_DOWN) {
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) {
                islandSel = Math.max(Island.PREV, islandSel - 1);
            } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                islandSel = Math.min(Island.NEXT, islandSel + 1);
            } else if (e.getRepeatCount() == 0) {
                MediaController.TransportControls tc = playing.controller.getTransportControls();
                island.press(islandSel);
                try {
                    if (islandSel == Island.PREV) {
                        tc.skipToPrevious();
                    } else if (islandSel == Island.NEXT) {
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
            island.setFocus(islandSel);
            return true;
        }
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE
                || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            return super.dispatchKeyEvent(e);   // the system routes these to the session; stay asleep
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            finish();
        }
        return true;
    }

    /** Clock, dates and prayer times, centred, drifting slowly. */
    final class Face extends View {
        private final TextPaint clock = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint date = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint hijri = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint pName = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint pTime = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint pIn = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Face() {
            super(IdleDream.this);
            clock.setTypeface(Fonts.get("sans-serif-light"));
            clock.setTextSize(236);
            clock.setLetterSpacing(-.02f);
            clock.setTextAlign(Paint.Align.CENTER);
            clock.setColor(0xFFF8F4F0);
            clock.setShadowLayer(40, 0, 6, 0x66000000);
            date.setTypeface(Fonts.get("sans-serif-medium"));
            date.setTextSize(34);
            date.setLetterSpacing(.12f);
            date.setTextAlign(Paint.Align.CENTER);
            date.setColor(0xD9F4F6FA);
            hijri.setTextSize(32);
            hijri.setTextAlign(Paint.Align.CENTER);
            hijri.setColor(0xB3F2C66A);
            pName.setTypeface(Fonts.get("sans-serif-medium"));
            pName.setTextSize(22);
            pName.setLetterSpacing(.12f);
            pName.setTextAlign(Paint.Align.CENTER);
            pTime.setTypeface(Fonts.get("sans-serif-light"));
            pTime.setTextSize(40);
            pTime.setTextAlign(Paint.Align.CENTER);
            pIn.setTypeface(Fonts.get("sans-serif"));
            pIn.setTextSize(20);
            pIn.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas c) {
            long now = System.currentTimeMillis();
            float w = getWidth(), h = getHeight();
            int dim = Prefs.get(IdleDream.this, Prefs.DREAM_DIM);
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            boolean night = hour >= 22 || hour < 6;
            float veil = dim == 0 ? 0f : dim == 1 ? (night ? .45f : .28f) : (night ? .65f : .5f);
            if (veil > 0) {
                c.drawColor(((int) (255 * veil) << 24));
            }
            // drift: a slow Lissajous over ten minutes, at most 26 px
            double ph = now / 600_000.0 * Math.PI * 2;
            float dx = (float) (Math.sin(ph) * 26), dy = (float) (Math.sin(ph * 1.7 + 1) * 14);
            c.save();
            c.translate(dx, dy);
            boolean prayers = Prefs.on(IdleDream.this, Prefs.DREAM_PRAYERS);
            boolean showHijri = Prefs.on(IdleDream.this, Prefs.DREAM_HIJRI);
            float cy = prayers ? h * .47f : h * .53f;

            Calendar cal = Calendar.getInstance();
            String t = Prefs.clock(IdleDream.this, cal);
            c.drawText(t, w / 2, cy, clock);
            String d = new SimpleDateFormat("EEEE d MMMM", L.locale()).format(new Date(now)).toUpperCase(L.locale());
            c.drawText(d, w / 2, cy + 74, date);
            if (showHijri) {
                c.drawText(hijri(now), w / 2, cy + 124, hijri);
            }

            if (prayers) {
                long[] pt = PrayerTimes.forDay(now);
                int next = PrayerTimes.nextIndex(pt, now);
                float cw = 210, gap = 26;
                float total = 5 * cw + 4 * gap;
                float x0 = (w - total) / 2;
                float y0 = h * .74f;
                SimpleDateFormat hm = new SimpleDateFormat(Prefs.on(IdleDream.this, Prefs.CLOCK24) ? "HH:mm" : "h:mm", Locale.FRANCE);
                for (int i = 0; i < 5; i++) {
                    float x = x0 + i * (cw + gap);
                    boolean on = i == next;
                    r.set(x, y0, x + cw, y0 + 124);
                    if (on) {
                        p.setColor(0x33F2BCA6);
                        c.drawRoundRect(r, 26, 26, p);
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(2f);
                        p.setColor(0x99F2C66A);
                        c.drawRoundRect(r, 26, 26, p);
                        p.setStyle(Paint.Style.FILL);
                    } else {
                        p.setColor(0x14FFFFFF);
                        c.drawRoundRect(r, 26, 26, p);
                    }
                    boolean past = next < 0 || i < next;
                    pName.setColor(on ? 0xFFF2C66A : past ? 0x66F4F6FA : 0xA6F4F6FA);
                    c.drawText(PrayerTimes.FR[i].toUpperCase(Locale.FRANCE), x + cw / 2, y0 + 38, pName);
                    pTime.setColor(on ? 0xFFFFFFFF : past ? 0x73F4F6FA : 0xD9F4F6FA);
                    c.drawText(hm.format(new Date(pt[i])), x + cw / 2, y0 + 86, pTime);
                    if (on) {
                        long mins = Math.max(0, (pt[i] - now) / 60000);
                        String in = mins >= 60 ? L.t("dans ", "in ") + mins / 60 + " h " + String.format(Locale.FRANCE, "%02d", mins % 60)
                                : L.t("dans ", "in ") + mins + " min";
                        pIn.setColor(0xCCF2C66A);
                        c.drawText(in, x + cw / 2, y0 + 112, pIn);
                    }
                }
            }
            c.restore();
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
