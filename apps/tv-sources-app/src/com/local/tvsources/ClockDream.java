package com.local.tvsources;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.icu.text.DateFormat;
import android.icu.util.Calendar;
import android.icu.util.IslamicCalendar;
import android.icu.util.ULocale;
import android.os.Handler;
import android.os.Looper;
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
 * Nothing moves around; text cross-fades when it changes. Fonts: SIL OFL, assets/fonts.
 */
public class ClockDream extends DreamService {

    /** Morocco's Hijri date is usually one day behind Umm al-Qura. Adjust here if needed. */
    static final int HIJRI_OFFSET_DAYS = -1;
    /** a prayer stays highlighted this long after it starts */
    static final long NOW_WINDOW_MS = 15 * 60_000L;

    private static final int WHITE = 0xFFF2F3F5, MUTED = 0xFF6E7581, GOLD = 0xFFC9A86A;

    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView time, fr, hijri;
    private final TextView[] pName = new TextView[5], pTime = new TextView[5];
    private final LinearLayout[] pCell = new LinearLayout[5];
    private int highlighted = -2;
    private Typeface interReg, interMed;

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

        FrameLayout root = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        bg.setColors(new int[]{0xFF101216, 0xFF07080A});
        bg.setGradientCenter(0.5f, 0f);
        bg.setGradientRadius(vw(110));
        root.setBackground(bg);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);

        time = tv(interThin, vw(15), WHITE);
        time.setLetterSpacing(-0.045f);
        time.setFontFeatureSettings("'tnum' 1, 'cv11' 1");
        time.setIncludeFontPadding(false);

        fr = tv(interMed, vw(1.5f), 0xFF9AA1AC);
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

        TextView place = tv(interMed, vw(0.95f), 0xFF4C525C);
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
        root.setAlpha(0f);
        setContentView(root);
        root.animate().alpha(1f).setDuration(450).start();
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        h.post(tick);
    }

    @Override
    public void onDreamingStopped() {
        h.removeCallbacks(tick);
        super.onDreamingStopped();
    }

    private void update() {
        long nowMs = System.currentTimeMillis();
        Date now = new Date(nowMs);
        set(time, DateFormat.getPatternInstance("HH:mm", FR).format(now));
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

        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", Locale.FRENCH);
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
        return t;
    }

    /** Percent of screen width, like CSS vw. */
    private float vw(float v) {
        return getResources().getDisplayMetrics().widthPixels * v / 100f;
    }
}
