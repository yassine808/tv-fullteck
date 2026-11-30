package com.local.tvsources;

import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.icu.text.DateFormat;
import android.icu.util.Calendar;
import android.icu.util.IslamicCalendar;
import android.icu.util.ULocale;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.style.RelativeSizeSpan;
import android.service.dreams.DreamService;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Date;
import java.util.Locale;

/**
 * Screensaver, static and calm (matches preview/screensaver.template.html):
 *   21:20                          Inter thin, tabular digits
 *   SAMEDI 28 NOVEMBRE 2026        Inter, spaced capitals (the only Gregorian date)
 *   17 جمادى الآخرة 1448 هـ          Kufi, muted gold
 *   ───
 *   الفجر  الظهر  العصر  المغرب  العشاء   five prayers, Rabat-Salé; the next (or the one
 *   05:39  12:20  15:00  17:23  18:42    that just started) is enlarged and highlighted
 *   RABAT · SALÉ
 * Text cross-fades when it changes. Behind it a living sky ({@link SkyView}) follows the sun.
 * Options come from the console home's Settings (content://com.tvhome.modern.settings/all):
 * animated sky, prayer times, Hijri date, brightness, 12/24 h. If that app is missing, the
 * defaults below apply. The whole block drifts a few pixels each minute to spare the panel.
 * Fonts: SIL OFL, assets/fonts.
 */
public class ClockDream extends DreamService {

    /** Morocco's Hijri date is usually one day behind Umm al-Qura. Adjust here if needed. */
    static final int HIJRI_OFFSET_DAYS = -1;
    /** a prayer stays highlighted this long after it starts */
    static final long NOW_WINDOW_MS = 15 * 60_000L;

    private static final int WHITE = 0xFFF2F3F5, MUTED = 0xFF9AA3B0, GOLD = 0xFFD2B172;

    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView time, fr, hijri;
    private final TextView[] pName = new TextView[5], pTime = new TextView[5];
    private final LinearLayout[] pCell = new LinearLayout[5];
    private int highlighted = -2;
    private Typeface interReg, interMed;
    private SkyView sky;
    private LinearLayout column;
    private View dimmer;
    private boolean anim = true, prayers = true, hijriOn = true, h24 = true;
    private int dim = 1;
    private int minuteCount;

    private static final Uri SETTINGS = Uri.parse("content://com.tvhome.modern.settings/all");

    /** Reads the console home's settings; silently keeps the defaults if it is not installed. */
    private void loadSettings() {
        try (Cursor c = getContentResolver().query(SETTINGS, null, null, null, null)) {
            if (c == null) {
                return;
            }
            while (c.moveToNext()) {
                String k = c.getString(0);
                int v = c.getInt(1);
                switch (k) {
                    case "dream_anim": anim = v != 0; break;
                    case "dream_prayers": prayers = v != 0; break;
                    case "dream_hijri": hijriOn = v != 0; break;
                    case "dream_dim": dim = v; break;
                    case "clock24": h24 = v != 0; break;
                    default: break;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private final ULocale FR = new ULocale("fr_FR");
    private final ULocale AR_HIJRI = new ULocale("ar_MA@calendar=islamic-umalqura;numbers=latn");

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            update();
            long now = System.currentTimeMillis();
            h.postDelayed(this, 60_000 - (now % 60_000) + 50);
        }
    };

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(false);

        Typeface interThin = font("fonts/Inter.ttf", "'wght' 250, 'opsz' 32");
        interMed = font("fonts/Inter.ttf", "'wght' 500, 'opsz' 14");
        interReg = font("fonts/Inter.ttf", "'wght' 400, 'opsz' 14");
        Typeface kufiReg = font("fonts/NotoKufiArabic.ttf", "'wght' 400");
        Typeface kufiLight = font("fonts/NotoKufiArabic.ttf", "'wght' 300");

        loadSettings();
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF05070C);
        sky = new SkyView(this);
        sky.setAnimate(anim);
        root.addView(sky, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(this);
        column = col;
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);

        time = tv(interThin, vw(15), WHITE);
        time.setLetterSpacing(-0.045f);
        time.setFontFeatureSettings("'tnum' 1, 'cv11' 1");
        time.setIncludeFontPadding(false);

        fr = tv(interMed, vw(1.5f), 0xFFC2C8D1);
        fr.setLetterSpacing(0.28f);
        fr.setPadding(0, Math.round(vw(2f)), 0, 0);

        hijri = tv(kufiLight, vw(1.75f), GOLD);
        hijri.setPadding(0, Math.round(vw(1f)), 0, 0);

        View rule = new View(this);
        rule.setBackgroundColor(0x29FFFFFF);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(Math.round(vw(4)), 1);
        rlp.topMargin = Math.round(vw(2.4f));
        rlp.bottomMargin = Math.round(vw(2.2f));

        // prayers, right-to-left like the Arabic names
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setClipChildren(false);
        for (int i = 0; i < 5; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            pName[i] = tv(kufiReg, vw(1.45f), MUTED);
            pName[i].setText(PrayerTimes.AR[i]);
            pTime[i] = tv(interReg, vw(1.6f), MUTED);
            pTime[i].setFontFeatureSettings("'tnum' 1");
            cell.addView(pName[i]);
            cell.addView(pTime[i]);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    Math.round(vw(9)), LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMarginStart(Math.round(vw(1.6f)));
            clp.setMarginEnd(Math.round(vw(1.6f)));
            // grow from the bottom-centre, whatever the cell size turns out to be
            cell.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                v.setPivotX((r - l) / 2f);
                v.setPivotY(b - t);
            });
            row.addView(cell, clp);
            pCell[i] = cell;
        }

        TextView place = tv(interMed, vw(0.95f), 0xFF8A93A1);
        place.setText("RABAT · SALÉ");
        place.setLetterSpacing(0.3f);
        place.setPadding(0, Math.round(vw(2.6f)), 0, 0);

        // full-width lines, centred text: widths never depend on text arriving first
        LinearLayout.LayoutParams full = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        col.addView(time, full);
        col.addView(fr, new LinearLayout.LayoutParams(full));
        col.addView(hijri, new LinearLayout.LayoutParams(full));
        col.addView(rule, rlp);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(row, rowLp);
        col.addView(place, new LinearLayout.LayoutParams(full));

        root.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        if (!prayers) {
            rule.setVisibility(View.GONE);
            row.setVisibility(View.GONE);
            place.setVisibility(View.GONE);
        }
        if (!hijriOn) {
            hijri.setVisibility(View.GONE);
        }
        // brightness: a black veil over everything (0 normal, 1 soft, 2 very soft)
        dimmer = new View(this);
        dimmer.setBackgroundColor(dim <= 0 ? 0x00000000 : dim == 1 ? 0x40000000 : 0x80000000);
        root.addView(dimmer, new FrameLayout.LayoutParams(-1, -1));
        root.setAlpha(0f);
        setContentView(root);
        root.animate().alpha(1f).setDuration(1200).start();
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        sky.start();
        h.post(tick);
    }

    @Override
    public void onDreamingStopped() {
        h.removeCallbacks(tick);
        sky.stop();
        super.onDreamingStopped();
    }

    private void update() {
        long nowMs = System.currentTimeMillis();
        Date now = new Date(nowMs);
        setClock(now);
        drift();
        set(fr, DateFormat.getPatternInstance("EEEE d MMMM yyyy", FR).format(now).toUpperCase(Locale.FRENCH));

        IslamicCalendar ic = new IslamicCalendar(AR_HIJRI);
        ic.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
        ic.setTime(now);
        ic.add(Calendar.DATE, HIJRI_OFFSET_DAYS);
        // ICU already appends the era (هـ) for the Islamic calendar; add it only if missing
        String hd = DateFormat.getPatternInstance(ic, "d MMMM y", AR_HIJRI).format(ic).trim();
        set(hijri, hd.endsWith("هـ") ? hd : hd + " هـ");

        long[] t = PrayerTimes.forDay(nowMs);
        int hi = -1;
        for (int i = 0; i < 5; i++) if (nowMs >= t[i] && nowMs - t[i] < NOW_WINDOW_MS) hi = i;
        if (hi < 0) hi = PrayerTimes.nextIndex(t, nowMs);
        long fajr = t[0];
        if (hi < 0) { hi = 0; fajr = PrayerTimes.forDay(nowMs + 86_400_000L)[0]; } // after Isha: tomorrow's Fajr

        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.FRENCH);
        for (int i = 0; i < 5; i++) pTime[i].setText(f.format(new Date(i == 0 ? fajr : t[i])));

        if (hi != highlighted) {
            for (int i = 0; i < 5; i++) {
                boolean on = i == hi;
                pCell[i].animate().scaleX(on ? 1.45f : 1f).scaleY(on ? 1.45f : 1f).setDuration(800).start();
                pName[i].setTextColor(on ? GOLD : MUTED);
                pTime[i].setTextColor(on ? WHITE : MUTED);
                pTime[i].setTypeface(on ? interMed : interReg);
            }
            highlighted = hi;
        }
    }

    /** 24 h: "18:05". 12 h: "6:05" with a small "PM" beside it. */
    private void setClock(Date now) {
        if (h24) {
            set(time, DateFormat.getPatternInstance("HH:mm", FR).format(now));
            return;
        }
        String hm = new java.text.SimpleDateFormat("h:mm", Locale.FRENCH).format(now);
        String ap = new java.text.SimpleDateFormat("a", Locale.ENGLISH).format(now).toUpperCase(Locale.ENGLISH);
        SpannableString sp = new SpannableString(hm + " " + ap);
        sp.setSpan(new RelativeSizeSpan(.22f), hm.length(), sp.length(), 0);
        if (sp.toString().contentEquals(time.getText())) {
            return;
        }
        if (time.getText().length() == 0) {
            time.setText(sp);
            return;
        }
        time.animate().alpha(0f).setDuration(300).withEndAction(() -> {
            time.setText(sp);
            time.animate().alpha(1f).setDuration(300).start();
        }).start();
    }

    /** OLED care: the text block wanders on a slow 16-minute loop, never more than ~1 % of the screen. */
    private void drift() {
        minuteCount++;
        double a = minuteCount * Math.PI * 2 / 16;
        column.animate().translationX((float) (Math.sin(a) * vw(1.1f)))
                .translationY((float) (Math.sin(a * 2) * vw(.6f))).setDuration(8000).start();
    }

    /** Soft cross-fade when the text changes; no movement. */
    private static void set(final TextView t, final String s) {
        CharSequence cur = t.getText();
        if (s.contentEquals(cur)) return;
        if (cur.length() == 0) { t.setText(s); return; }
        t.animate().alpha(0f).setDuration(300).withEndAction(() -> {
            t.setText(s);
            t.animate().alpha(1f).setDuration(300).start();
        }).start();
    }

    private Typeface font(String asset, String variation) {
        Typeface tf = new Typeface.Builder(getAssets(), asset).setFontVariationSettings(variation).build();
        return tf != null ? tf : Typeface.createFromAsset(getAssets(), asset);
    }

    private TextView tv(Typeface tf, float px, int color) {
        TextView t = new TextView(this);
        t.setTypeface(tf);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        // the sky can be bright by day: a soft shadow keeps every line legible on it
        t.setShadowLayer(vw(1.2f), 0, vw(.08f), 0x66000000);
        return t;
    }

    /** Percent of screen width, like CSS vw. */
    private float vw(float v) {
        return getResources().getDisplayMetrics().widthPixels * v / 100f;
    }
}
