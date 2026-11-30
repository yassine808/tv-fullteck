package com.local.tvsources;

// Recovered 2026-11-30 from the installed 1.1 build (its source was never committed) with
// jadx 1.5.1, then cleaned by hand where the decompiler left placeholders. See README.

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.icu.text.DateFormat;
import android.icu.util.IslamicCalendar;
import android.icu.util.ULocale;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

public class StageView extends View {
    static final int A_INK2 = 163;
    static final int A_INK3 = 87;
    private static final long BEAD_MS = 3000;
    private static final long DRIFT_MS = 6000;
    static final int GOLD = -2310784;
    static final int INK = -1054500;
    private static final long NOW_WINDOW_MS = 900000;
    private static final long PAST_MS = 2000;
    private static final long ROLL_IN = 1400;
    private static final long ROLL_OUT = 900;
    private static final long ROLL_STEP = 120;
    private static final long STATE_MS = 1800;
    private static final long SWAP_IN = 1400;
    private static final long SWAP_OUT = 900;
    private static final long SWAP_STEP = 200;
    private float H;
    private float W;
    private boolean attached;
    private boolean beadAnimated;
    private long beadAt;
    private float beadFrom;
    private RadialGradient beadGlow;
    private float beadPos;
    private LinearGradient beadTrail;
    private final Roller clock;
    private float clockBox;
    private float clockColonW;
    private float clockDigitW;
    private float clockSize;
    private final Swapper[] count;
    private float countSize;
    private float countTop;
    private RadialGradient dotGlow;
    private boolean driftAnimated;
    private long driftAt;
    private float driftFromX;
    private float driftFromY;
    private float driftToX;
    private float driftToY;
    private final Swapper greg;
    private float gregSize;
    private final Swapper hijri;
    private float hijriBox;
    private float hijriSize;
    private LinearGradient lineGrad;
    private float lineY;
    private float nameBox;
    private float nameSize;
    private final boolean[] on;
    private final float[] onFrom;
    private final float[] onTo;
    private float ornEdge;
    private float ornGap;
    private LinearGradient ornLeftGrad;
    private float ornLineW;
    private LinearGradient ornRightGrad;
    private float ornSize;
    private final Paint pBead;
    private final Paint pClock;
    private final Paint pColon;
    private final Paint pCount;
    private final Paint pGrain;
    private final Paint pGreg;
    private final Paint pHijri;
    private final Paint pName;
    private final Paint pOrn;
    private final Paint pPlace;
    private final Paint pRule;
    private final Paint pTime;
    private final Paint pTimeSep;
    private final boolean[] past;
    private final float[] pastFrom;
    private final float[] pastTo;
    private float placeSize;
    private boolean ready;

    /** Options from the console home's Settings (ClockDream reads them). */
    private boolean h24 = true, showPrayers = true, showHijri = true;

    public void configure(boolean h24, boolean prayers, boolean hijri) {
        this.h24 = h24;
        this.showPrayers = prayers;
        this.showHijri = hijri;
    }
    private final boolean[] stateAnimated;
    private final long[] stateAt;
    private final Roller[] time;
    private float timeBox;
    private float timeSize;
    private float timeTop;
    private float tlH;
    private float tlLeft;
    private float tlW;
    private float top;
    private static final int[] X = {90, 70, 50, 30, 10};
    private static final ULocale FR = new ULocale("fr_FR");
    private static final ULocale AR = new ULocale("ar_MA@calendar=islamic-umalqura;numbers=latn");

    public StageView(Context context) {
        super(context);
        Paint paint = new Paint(1);
        this.pClock = paint;
        Paint paint2 = new Paint(1);
        this.pColon = paint2;
        Paint paint3 = new Paint(1);
        this.pGreg = paint3;
        Paint paint4 = new Paint(1);
        this.pHijri = paint4;
        Paint paint5 = new Paint(1);
        this.pName = paint5;
        Paint paint6 = new Paint(1);
        this.pTime = paint6;
        Paint paint7 = new Paint(1);
        this.pTimeSep = paint7;
        Paint paint8 = new Paint(1);
        this.pCount = paint8;
        Paint paint9 = new Paint(1);
        this.pPlace = paint9;
        Paint paint10 = new Paint(1);
        this.pOrn = paint10;
        this.pRule = new Paint();
        Paint paint11 = new Paint(1);
        this.pBead = paint11;
        this.pGrain = new Paint();
        this.clock = new Roller();
        this.time = new Roller[]{new Roller(), new Roller(), new Roller(), new Roller(), new Roller()};
        this.greg = new Swapper();
        this.hijri = new Swapper();
        this.count = new Swapper[]{new Swapper(), new Swapper(), new Swapper(), new Swapper(), new Swapper()};
        this.on = new boolean[5];
        this.past = new boolean[5];
        this.onFrom = new float[5];
        this.onTo = new float[5];
        this.pastFrom = new float[5];
        this.pastTo = new float[5];
        this.stateAt = new long[5];
        this.stateAnimated = new boolean[5];
        setWillNotDraw(false);
        Typeface variable = variable("fonts/Fraunces.ttf", "'wght' 200, 'opsz' 144, 'SOFT' 100, 'WONK' 0");
        Typeface variable2 = variable("fonts/Fraunces.ttf", "'wght' 300, 'opsz' 40, 'SOFT' 50, 'WONK' 0");
        Typeface font = font("fonts/Amiri-Regular.ttf");
        Typeface variable3 = variable("fonts/Inter.ttf", "'wght' 400, 'opsz' 14");
        Typeface variable4 = variable("fonts/Inter.ttf", "'wght' 500, 'opsz' 14");
        paint.setTypeface(variable);
        paint.setColor(INK);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFontFeatureSettings("'lnum' 1, 'tnum' 1");
        paint2.setTypeface(variable);
        paint2.setColor(GOLD);
        paint2.setTextAlign(Paint.Align.CENTER);
        paint3.setTypeface(variable3);
        paint3.setColor(INK);
        paint3.setTextAlign(Paint.Align.CENTER);
        paint3.setLetterSpacing(0.44f);
        paint4.setTypeface(font);
        paint4.setColor(GOLD);
        paint4.setTextAlign(Paint.Align.CENTER);
        paint5.setTypeface(font);
        paint5.setTextAlign(Paint.Align.CENTER);
        paint6.setTypeface(variable2);
        paint6.setColor(INK);
        paint6.setTextAlign(Paint.Align.CENTER);
        paint6.setFontFeatureSettings("'lnum' 1, 'tnum' 1");
        paint7.setTypeface(variable2);
        paint7.setColor(INK);
        paint7.setTextAlign(Paint.Align.CENTER);
        paint8.setTypeface(variable4);
        paint8.setColor(GOLD);
        paint8.setTextAlign(Paint.Align.CENTER);
        paint8.setLetterSpacing(0.3f);
        paint9.setTypeface(variable4);
        paint9.setColor(INK);
        paint9.setTextAlign(Paint.Align.CENTER);
        paint9.setLetterSpacing(0.55f);
        paint10.setStyle(Paint.Style.STROKE);
        paint10.setColor(-857948800);
        paint11.setStyle(Paint.Style.FILL);
        buildGrain();
    }

    private float vw(float f) {
        return (this.W * f) / 100.0f;
    }

    @Override // android.view.View
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        this.attached = true;
        if (this.ready) {
            return;
        }
        setTime(System.currentTimeMillis(), false);
    }

    @Override // android.view.View
    protected void onDetachedFromWindow() {
        this.attached = false;
        super.onDetachedFromWindow();
    }

    @Override // android.view.View
    protected void onSizeChanged(int i, int i2, int i3, int i4) {
        super.onSizeChanged(i, i2, i3, i4);
        this.W = i;
        this.H = i2;
        layout();
        if (!this.ready) {
            setTime(System.currentTimeMillis(), false);
        }
        invalidate();
    }

    private void layout() {
        float f;
        float vw = vw(15.5f);
        this.clockSize = vw;
        this.clockBox = vw;
        this.gregSize = vw(1.02f);
        float vw2 = vw(2.05f);
        this.hijriSize = vw2;
        this.hijriBox = vw2 * 1.5f;
        this.ornSize = vw(1.05f);
        this.ornGap = vw(1.1f);
        this.ornLineW = vw(7.0f);
        this.ornEdge = this.ornGap + (this.ornSize / 2.0f);
        this.tlW = vw(64.0f);
        this.tlH = vw(8.4f);
        this.tlLeft = (this.W - this.tlW) / 2.0f;
        this.lineY = vw(3.4f);
        this.nameSize = vw(1.55f);
        this.nameBox = vw(2.85f);
        this.timeTop = vw(3.95f);
        float vw3 = vw(1.55f);
        this.timeSize = vw3;
        this.timeBox = vw3 * 1.2f;
        this.countTop = vw(6.5f);
        this.countSize = vw(0.68f);
        this.placeSize = vw(0.66f);
        this.pClock.setTextSize(this.clockSize);
        this.pColon.setTextSize(this.clockSize);
        this.pGreg.setTextSize(this.gregSize);
        this.pHijri.setTextSize(this.hijriSize);
        this.pName.setTextSize(this.nameSize);
        this.pTime.setTextSize(this.timeSize);
        this.pTimeSep.setTextSize(this.timeSize);
        this.pCount.setTextSize(this.countSize);
        this.pPlace.setTextSize(this.placeSize);
        this.pOrn.setStrokeWidth(0.9f);
        Paint[] paintArr = {this.pGreg, this.pHijri, this.pName, this.pTime, this.pTimeSep, this.pCount, this.pPlace};
        int i = 0;
        int i2 = 0;
        while (true) {
            f = 0.0f;
            if (i2 >= 7) {
                break;
            }
            Paint paint = paintArr[i2];
            paint.setShadowLayer(Math.min(paint.getTextSize() * 0.5f, 26.0f), 0.0f, 0.0f, 1493304072);
            i2++;
        }
        this.clockDigitW = 0.0f;
        for (char c = '0'; c <= '9'; c = (char) (c + 1)) {
            this.clockDigitW = Math.max(this.clockDigitW, this.pClock.measureText(String.valueOf(c)));
        }
        float f2 = this.clockDigitW;
        float f3 = this.clockSize;
        float f4 = f2 + (f3 * 0.01f);
        this.clockDigitW = f4;
        this.clockColonW = f3 * 0.3f;
        this.clock.digitW = f4;
        this.clock.colonW = this.clockColonW;
        Roller[] rollerArr = this.time;
        int length = rollerArr.length;
        while (i < length) {
            Roller roller = rollerArr[i];
            roller.digitW = f;
            for (char c2 = '0'; c2 <= '9'; c2 = (char) (c2 + 1)) {
                roller.digitW = Math.max(roller.digitW, this.pTime.measureText(String.valueOf(c2)));
            }
            roller.digitW += this.timeSize * 0.01f;
            roller.colonW = this.timeSize * 0.3f;
            i++;
            f = 0.0f;
        }
        this.top = ((this.H - vw(1.0f)) - ((((((((((this.clockBox + vw(0.6f)) + this.gregSize) + vw(0.55f)) + this.hijriBox) + vw(1.5f)) + this.ornSize) + vw(1.3f)) + this.tlH) + vw(0.9f)) + this.placeSize)) / 2.0f;
        float f5 = this.tlLeft;
        this.lineGrad = new LinearGradient(f5, 0.0f, f5 + this.tlW, 0.0f, new int[]{15722716, 871360732, 871360732, 15722716}, new float[]{0.0f, 0.09f, 0.91f, 1.0f}, Shader.TileMode.CLAMP);
        this.ornLeftGrad = new LinearGradient(0.0f, 0.0f, this.ornLineW, 0.0f, new int[]{14466432, -1931690624}, new float[]{0.0f, 1.0f}, Shader.TileMode.CLAMP);
        this.ornRightGrad = new LinearGradient(0.0f, 0.0f, this.ornLineW, 0.0f, new int[]{-1931690624, 14466432}, new float[]{0.0f, 1.0f}, Shader.TileMode.CLAMP);
        this.beadGlow = new RadialGradient(0.0f, 0.0f, vw(1.3f), new int[]{1391911860, 553051060, 16180148}, new float[]{0.0f, 0.5f, 1.0f}, Shader.TileMode.CLAMP);
        this.dotGlow = new RadialGradient(0.0f, 0.0f, vw(1.15f), new int[]{-2133017216, 1088208256, 14466432}, new float[]{0.0f, 0.45f, 1.0f}, Shader.TileMode.CLAMP);
        this.beadTrail = new LinearGradient(0.0f, 0.0f, vw(7.0f), 0.0f, new int[]{-1931690624, 14466432}, new float[]{0.0f, 1.0f}, Shader.TileMode.CLAMP);
    }

    public void setTime(long j, boolean z) {
        float f;
        float f2;
        float f3;
        boolean z2;
        Date date = new Date(j);
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat(this.h24 ? "HH:mm" : "hh:mm", Locale.FRENCH);
        String format = simpleDateFormat.format(date);
        String upperCase = DateFormat.getPatternInstance("EEEE d MMMM yyyy", FR).format(date).toUpperCase(Locale.FRENCH);
        ULocale uLocale = AR;
        IslamicCalendar islamicCalendar = new IslamicCalendar(uLocale);
        islamicCalendar.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
        islamicCalendar.setTime(date);
        int i = 5;
        int i2 = -1;
        islamicCalendar.add(5, -1);
        String str = DateFormat.getPatternInstance(islamicCalendar, "d MMMM y", uLocale).format(islamicCalendar).trim().replaceAll("[\\s\\u0640]*\\u0647[\\u0640\\s]*$", "") + " هـ";
        boolean z3 = !this.ready;
        boolean z4 = false;
        this.clock.set(format, j, z && !z3);
        this.greg.set(upperCase, j, z && !z3);
        this.hijri.set(str, j, z && !z3);
        long[] forDay = PrayerTimes.forDay(j);
        long j2 = j + 86400000;
        long j3 = PrayerTimes.forDay(j2)[0];
        for (int i3 = 0; i3 < 5; i3++) {
            long j4 = forDay[i3];
            if (j >= j4 && j - j4 < NOW_WINDOW_MS) {
                i2 = i3;
            }
        }
        if (i2 < 0) {
            i2 = PrayerTimes.nextIndex(forDay, j);
        }
        long j5 = forDay[0];
        if (i2 < 0) {
            i2 = 0;
        } else {
            j3 = j5;
        }
        int i4 = 0;
        while (true) {
            if (i4 >= i) {
                break;
            }
            long j6 = i4 == 0 ? j3 : forDay[i4];
            Roller roller = this.time[i4];
            String format2 = simpleDateFormat.format(new Date(j6));
            if (z && !z3) {
                z4 = true;
            }
            roller.set(format2, j, z4);
            boolean z5 = i4 == i2;
            boolean z6 = !z5 && j >= j6;
            this.count[i4].set(j >= j6 ? "MAINTENANT" : until(j6 - j), j, z && !z3 && z5);
            if (z3) {
                float[] fArr = this.onFrom;
                float[] fArr2 = this.onTo;
                float f4 = z5 ? 1.0f : 0.0f;
                fArr2[i4] = f4;
                fArr[i4] = f4;
                float[] fArr3 = this.pastFrom;
                float[] fArr4 = this.pastTo;
                float f5 = z6 ? 1.0f : 0.0f;
                fArr4[i4] = f5;
                fArr3[i4] = f5;
                this.stateAt[i4] = j;
                this.stateAnimated[i4] = false;
            } else if (z5 != this.on[i4] || z6 != this.past[i4]) {
                this.onFrom[i4] = onNow(i4, j);
                this.pastFrom[i4] = pastNow(i4, j);
                this.onTo[i4] = z5 ? 1.0f : 0.0f;
                this.pastTo[i4] = z6 ? 1.0f : 0.0f;
                this.stateAt[i4] = j;
                this.stateAnimated[i4] = true;
            }
            this.on[i4] = z5;
            this.past[i4] = z6;
            i4++;
            i = 5;
            z4 = false;
        }
        if (j < forDay[z4 ? 1 : 0] || j >= forDay[4]) {
            long[] forDay2 = PrayerTimes.forDay(j - 86400000);
            long[] forDay3 = PrayerTimes.forDay(j2);
            long j7 = forDay[0];
            long j8 = j < j7 ? forDay2[4] : forDay[4];
            if (j >= j7) {
                j7 = forDay3[0];
            }
            float clamp01 = Ease.clamp01((float) (j - j8) / (float) (j7 - j8));
            if (clamp01 < 0.5f) {
                f2 = 10.0f;
                f = clamp01 * 20.0f;
            } else {
                f = (clamp01 - 0.5f) * 20.0f;
                f2 = 100.0f;
            }
            f3 = f2 - f;
        } else {
            int i5 = 0;
            while (i5 < 3) {
                int i6 = i5 + 1;
                if (j < forDay[i6]) {
                    break;
                } else {
                    i5 = i6;
                }
            }
            long j9 = forDay[i5];
            int i7 = i5 + 1;
            float clamp012 = Ease.clamp01((float) (j - j9) / (float) (forDay[i7] - j9));
            f3 = X[i5] + ((X[i7] - X[i5]) * clamp012);
        }
        if (z3 || Math.abs(f3 - this.beadPos) > 40.0f) {
            this.beadFrom = f3;
            this.beadPos = f3;
            this.beadAnimated = false;
        } else {
            float f6 = this.beadPos;
            if (f3 != f6) {
                this.beadFrom = f6;
                this.beadPos = f3;
                this.beadAt = j;
                this.beadAnimated = true;
            }
        }
        float[] drift = drift(j);
        if (z3) {
            float f7 = drift[0];
            this.driftToX = f7;
            this.driftFromX = f7;
            float f8 = drift[1];
            this.driftToY = f8;
            this.driftFromY = f8;
            this.driftAnimated = false;
            z2 = true;
        } else if (Math.abs(drift[0] - this.driftToX) >= 1.0f || Math.abs(drift[1] - this.driftToY) >= 1.0f) {
            this.driftFromX = driftNowX(j);
            this.driftFromY = driftNowY(j);
            this.driftToX = drift[0];
            z2 = true;
            this.driftToY = drift[1];
            this.driftAt = j;
            this.driftAnimated = true;
        } else {
            z2 = true;
        }
        this.ready = z2;
        invalidate();
    }

    private static String until(long j) {
        long max = Math.max(0L, (long) Math.ceil((j / 60000.0d) - 0.01d));
        if (max >= 60) {
            return String.format(Locale.FRENCH, "DANS %d H %02d", Long.valueOf(max / 60), Long.valueOf(max % 60));
        }
        return "DANS " + max + " MIN";
    }

    private float onNow(int i, long j) {
        if (!this.stateAnimated[i]) {
            return this.onTo[i];
        }
        float bezier = Ease.bezier(0.25f, 0.1f, 0.25f, 1.0f, (j - this.stateAt[i]) / 1800.0f);
        float f = this.onFrom[i];
        return f + ((this.onTo[i] - f) * bezier);
    }

    private float pastNow(int i, long j) {
        if (!this.stateAnimated[i]) {
            return this.pastTo[i];
        }
        float bezier = Ease.bezier(0.25f, 0.1f, 0.25f, 1.0f, (j - this.stateAt[i]) / 2000.0f);
        float f = this.pastFrom[i];
        return f + ((this.pastTo[i] - f) * bezier);
    }

    private float beadNow(long j) {
        if (!this.beadAnimated) {
            return this.beadPos;
        }
        float bezier = Ease.bezier(0.4f, 0.0f, 0.2f, 1.0f, (j - this.beadAt) / 3000.0f);
        if (bezier >= 1.0f) {
            this.beadAnimated = false;
            return this.beadPos;
        }
        float f = this.beadFrom;
        return f + ((this.beadPos - f) * bezier);
    }

    private float driftNowX(long j) {
        if (!this.driftAnimated) {
            return this.driftToX;
        }
        float f = (j - this.driftAt) / 6000.0f;
        if (f >= 1.0f) {
            this.driftAnimated = false;
            return this.driftToX;
        }
        float f2 = this.driftFromX;
        return f2 + ((this.driftToX - f2) * Ease.clamp01(f));
    }

    private float driftNowY(long j) {
        if (!this.driftAnimated) {
            return this.driftToY;
        }
        float clamp01 = Ease.clamp01((j - this.driftAt) / 6000.0f);
        float f = this.driftFromY;
        return f + ((this.driftToY - f) * clamp01);
    }

    private float[] drift(long j) {
        double d = j / 60000.0d;
        return new float[]{Math.round(Math.sin(d / 37.0d) * this.W * 0.006d), Math.round(Math.cos(d / 53.0d) * this.W * 0.0045d)};
    }

    private boolean animating(long j) {
        for (Roller roller : this.time) {
            if (roller.animating(j)) {
                return true;
            }
        }
        if (!this.clock.animating(j) && !this.greg.animating(j) && !this.hijri.animating(j)) {
            for (Swapper swapper : this.count) {
                if (swapper.animating(j)) {
                    return true;
                }
            }
            if (!this.beadAnimated && !this.driftAnimated) {
                for (int i = 0; i < 5; i++) {
                    if (this.stateAnimated[i] && j - this.stateAt[i] < Math.max(STATE_MS, PAST_MS)) {
                        return true;
                    }
                }
                return false;
            }
        }
        return true;
    }

    @Override // android.view.View
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (this.W <= 0.0f) {
            return;
        }
        long currentTimeMillis = System.currentTimeMillis();
        canvas.save();
        canvas.translate(driftNowX(currentTimeMillis), driftNowY(currentTimeMillis));
        float f = this.top;
        drawRoller(canvas, this.clock, this.W / 2.0f, baseline(this.pClock, f, this.clockBox), this.pClock, this.pColon, currentTimeMillis, 255, true);
        float vw = f + this.clockBox + vw(0.6f);
        Swapper swapper = this.greg;
        Paint paint = this.pGreg;
        float f2 = this.W / 2.0f;
        float f3 = this.gregSize;
        drawSwap(canvas, swapper, paint, f2 + (0.22f * f3), vw, f3, currentTimeMillis, A_INK2);
        float vw2 = vw + this.gregSize + vw(0.55f);
        if (this.showHijri) {
            drawSwap(canvas, this.hijri, this.pHijri, this.W / 2.0f, vw2, this.hijriBox, currentTimeMillis, 255);
        }
        float vw3 = vw2 + this.hijriBox + vw(1.5f);
        if (this.showPrayers) {
            drawOrnament(canvas, this.W / 2.0f, vw3);
            float vw4 = vw3 + this.ornSize + vw(1.3f);
            drawTimeline(canvas, vw4, currentTimeMillis);
            float vw5 = vw4 + this.tlH + vw(0.9f);
            Paint paint2 = this.pPlace;
            float f4 = this.W / 2.0f;
            float f5 = this.placeSize;
            drawText(canvas, "RABAT · SALÉ", paint2, f4 + (0.275f * f5), baseline(paint2, vw5, f5), A_INK3);
        }
        canvas.restore();
        this.pGrain.setAlpha(14);
        canvas.drawRect(0.0f, 0.0f, this.W, this.H, this.pGrain);
    }

    public boolean busy() {
        return animating(System.currentTimeMillis());
    }

    private void drawRoller(Canvas canvas, Roller roller, float f, float f2, Paint paint, Paint paint2, long j, int i, boolean z) {
        float f3;
        int i2;
        float f4 = f - (((roller.digitW * 4.0f) + roller.colonW) / 2.0f);
        for (int i3 = 0; i3 < 5; i3++) {
            boolean z2 = roller.cur[i3] == ':';
            float f5 = z2 ? roller.colonW : roller.digitW;
            float f6 = f4 + (f5 / 2.0f);
            if (z2) {
                if (z) {
                    i2 = (int) (i * (0.49000000953674316d - (Math.cos(((j % 5000) * 6.283185307179586d) / 5000.0d) * 0.20999999344348907d)));
                    f3 = (-paint.getTextSize()) * 0.06f;
                } else {
                    f3 = 0.0f;
                    i2 = i;
                }
                drawGlyph(canvas, ':', f6, f2, paint2, i2, f3);
            } else {
                drawSlot(canvas, roller, i3, f6, f2, paint, j, i);
            }
            f4 += f5;
        }
    }

    private void drawSlot(Canvas canvas, Roller roller, int i, float f, float f2, Paint paint, long j, int i2) {
        long j2 = j - roller.outAt[i];
        long j3 = j - roller.inAt[i];
        if (j2 >= 0 && j2 < 900 && roller.prev[i] != 0) {
            float bezier = Ease.bezier(0.45f, 0.0f, 0.25f, 1.0f, j2 / 900.0f);
            drawGlyph(canvas, roller.prev[i], f, f2, paint, (int) (i2 * (1.0f - bezier)), (-paint.getTextSize()) * 0.3f * bezier);
        }
        if (j3 >= 0 && j3 < 1400) {
            float bezier2 = Ease.bezier(0.16f, 1.0f, 0.3f, 1.0f, j3 / 1400.0f);
            drawGlyph(canvas, roller.cur[i], f, f2, paint, (int) (i2 * bezier2), paint.getTextSize() * 0.3f * (1.0f - bezier2));
        } else if (roller.prev[i] == 0 || j2 >= 900) {
            drawGlyph(canvas, roller.cur[i], f, f2, paint, i2, 0.0f);
        }
    }

    private void drawGlyph(Canvas canvas, char c, float f, float f2, Paint paint, int i, float f3) {
        canvas.save();
        canvas.translate(f, f2 + f3);
        paint.setAlpha(i);
        canvas.drawText(String.valueOf(c), 0.0f, 0.0f, paint);
        canvas.restore();
    }

    private void drawSwap(Canvas canvas, Swapper swapper, Paint paint, float f, float f2, float f3, long j, int i) {
        float baseline = baseline(paint, f2, f3);
        if (swapper.prev != null) {
            long j2 = j - swapper.at;
            if (j2 >= 0 && j2 < 900) {
                float bezier = Ease.bezier(0.45f, 0.0f, 0.25f, 1.0f, j2 / 900.0f);
                drawText(canvas, swapper.prev, paint, f, baseline - ((paint.getTextSize() * 0.45f) * bezier), (int) (i * (1.0f - bezier)));
            }
        }
        long j3 = (j - swapper.at) - SWAP_STEP;
        if (j3 >= 0 && j3 < 1400) {
            float bezier2 = Ease.bezier(0.16f, 1.0f, 0.3f, 1.0f, j3 / 1400.0f);
            drawText(canvas, swapper.cur, paint, f, baseline + (paint.getTextSize() * 0.45f * (1.0f - bezier2)), (int) (i * bezier2));
        } else if (j3 >= 1400 || swapper.prev == null) {
            drawText(canvas, swapper.cur, paint, f, baseline, i);
        }
    }

    private void drawText(Canvas canvas, String str, Paint paint, float f, float f2, int i) {
        if (str == null || str.isEmpty()) {
            return;
        }
        paint.setAlpha(i);
        canvas.drawText(str, f, f2, paint);
    }

    private void drawOrnament(Canvas canvas, float f, float f2) {
        float f3 = f2 + (this.ornSize / 2.0f);
        this.pRule.setShader(this.ornLeftGrad);
        float f4 = this.ornEdge;
        canvas.drawRect((f - f4) - this.ornLineW, f3 - 0.5f, f - f4, f3 + 0.5f, this.pRule);
        this.pRule.setShader(this.ornRightGrad);
        canvas.save();
        canvas.translate(this.ornEdge + f, f3);
        canvas.scale(-1.0f, 1.0f);
        canvas.drawRect(0.0f, -0.5f, this.ornLineW, 0.5f, this.pRule);
        canvas.restore();
        this.pRule.setShader(null);
        canvas.save();
        canvas.translate(f, f3);
        float f5 = this.ornSize;
        canvas.scale(f5 / 20.0f, f5 / 20.0f);
        this.pOrn.setStyle(Paint.Style.STROKE);
        canvas.drawRect(-6.0f, -6.0f, 6.0f, 6.0f, this.pOrn);
        canvas.save();
        canvas.rotate(45.0f);
        canvas.drawRect(-6.0f, -6.0f, 6.0f, 6.0f, this.pOrn);
        canvas.restore();
        this.pOrn.setStyle(Paint.Style.FILL);
        canvas.drawCircle(0.0f, 0.0f, 1.4f, this.pOrn);
        canvas.restore();
        this.pOrn.setStyle(Paint.Style.STROKE);
    }

    private void drawTimeline(Canvas canvas, float f, long j) {
        Object obj;
        boolean z;
        long j2 = j;
        float f2 = f + this.lineY;
        this.pRule.setShader(this.lineGrad);
        float f3 = this.tlLeft;
        canvas.drawRect(f3, f2 - 0.5f, f3 + this.tlW, f2 + 0.5f, this.pRule);
        this.pRule.setShader(null);
        float beadNow = beadNow(j2);
        float f4 = this.tlLeft + ((beadNow / 100.0f) * this.tlW);
        float clamp01 = Ease.clamp01(Math.min(beadNow, 100.0f - beadNow) / 7.0f);
        if (clamp01 > 0.01f) {
            this.pBead.setShader(this.beadTrail);
            this.pBead.setAlpha((int) (clamp01 * 255.0f));
            canvas.save();
            canvas.translate(f4, f2);
            canvas.drawRect(0.0f, -0.5f, vw(7.0f), 0.5f, this.pBead);
            canvas.restore();
            this.pBead.setShader(null);
        }
        int i = 0;
        while (i < 5) {
            float onNow = onNow(i, j2);
            float pastNow = 1.0f - (pastNow(i, j2) * 0.5f);
            float f5 = this.tlLeft + ((X[i] / 100.0f) * this.tlW);
            Paint paint = this.pName;
            float f6 = f + this.nameBox;
            float f7 = this.nameSize;
            float baseline = baseline(paint, f6 - f7, f7);
            this.pName.setColor(blend(INK, GOLD, onNow));
            canvas.save();
            canvas.translate(f5, f + this.nameBox);
            float f8 = (0.28f * onNow) + 1.0f;
            canvas.scale(f8, f8);
            drawText(canvas, PrayerTimes.AR[i], this.pName, 0.0f, baseline - (f + this.nameBox), mixAlpha(A_INK2, 255, onNow, pastNow));
            canvas.restore();
            float vw = vw(0.19f) * ((onNow * 0.7f) + 1.0f);
            if (onNow > 0.01f) {
                this.pBead.setShader(this.dotGlow);
                this.pBead.setAlpha((int) (onNow * pastNow * 255.0f));
                canvas.save();
                canvas.translate(f5, f2);
                z = false;
                canvas.drawCircle(0.0f, 0.0f, vw(1.15f), this.pBead);
                canvas.restore();
                obj = null;
                this.pBead.setShader(null);
            } else {
                obj = null;
                z = false;
            }
            this.pBead.setColor(blend(INK, GOLD, onNow));
            this.pBead.setAlpha(mixAlpha(97, 255, onNow, pastNow));
            canvas.drawCircle(f5, f2, vw, this.pBead);
            float baseline2 = baseline(this.pTime, f + this.timeTop, this.timeBox);
            this.pTime.setColor(INK);
            canvas.save();
            canvas.translate(f5, f + this.timeTop);
            float f9 = (onNow * 0.3f) + 1.0f;
            canvas.scale(f9, f9);
            int i2 = i;
            float f10 = f4;
            drawRoller(canvas, this.time[i], 0.0f, baseline2 - (f + this.timeTop), this.pTime, this.pTimeSep, j, mixAlpha(A_INK2, 255, onNow, pastNow), false);
            canvas.restore();
            float f11 = onNow * 0.9f * pastNow;
            if (f11 > 0.01f) {
                float baseline3 = baseline(this.pCount, f + this.countTop, this.countSize);
                int i3 = (int) (f11 * 255.0f);
                if (this.count[i2].prev != null && j - this.count[i2].at < 900) {
                    float bezier = Ease.bezier(0.45f, 0.0f, 0.25f, 1.0f, (j - this.count[i2].at) / 900.0f);
                    String str = this.count[i2].prev;
                    Paint paint2 = this.pCount;
                    float f12 = this.countSize;
                    drawText(canvas, str, paint2, f5 + (f12 * 0.15f), baseline3 - ((f12 * 0.45f) * bezier), (int) (i3 * (1.0f - bezier)));
                }
                long j3 = (j - this.count[i2].at) - SWAP_STEP;
                if (j3 >= 0 && j3 < 1400) {
                    float bezier2 = Ease.bezier(0.16f, 1.0f, 0.3f, 1.0f, j3 / 1400.0f);
                    String str2 = this.count[i2].cur;
                    Paint paint3 = this.pCount;
                    float f13 = this.countSize;
                    drawText(canvas, str2, paint3, f5 + (0.15f * f13), baseline3 + (f13 * 0.45f * (1.0f - bezier2)), (int) (i3 * bezier2));
                } else if (j3 >= 1400 || this.count[i2].prev == null) {
                    drawText(canvas, this.count[i2].cur, this.pCount, f5 + (this.countSize * 0.15f), baseline3, i3);
                }
            }
            i = i2 + 1;
            j2 = j;
            f4 = f10;
        }
        float f14 = f4;
        if (clamp01 > 0.01f) {
            this.pBead.setShader(this.beadGlow);
            int i4 = (int) (clamp01 * 255.0f);
            this.pBead.setAlpha(i4);
            canvas.save();
            canvas.translate(f14, f2);
            canvas.drawCircle(0.0f, 0.0f, vw(1.3f), this.pBead);
            this.pBead.setShader(null);
            this.pBead.setColor(-597068);
            this.pBead.setAlpha(i4);
            canvas.drawCircle(0.0f, 0.0f, vw(0.22f), this.pBead);
            canvas.restore();
        }
    }

    private float baseline(Paint paint, float f, float f2) {
        Paint.FontMetrics fontMetrics = paint.getFontMetrics();
        return (f + ((f2 - (fontMetrics.descent - fontMetrics.ascent)) / 2.0f)) - fontMetrics.ascent;
    }

    private static int mixAlpha(int i, int i2, float f, float f2) {
        return (int) (Ease.clamp01(f2) * (i + ((i2 - i) * Ease.clamp01(f))));
    }

    private static int blend(int i, int i2, float f) {
        float clamp01 = Ease.clamp01(f);
        int i3 = (i >>> 16) & 255;
        int i4 = (i >>> 8) & 255;
        return ((int) ((i & 255) + (((i2 & 255) - (i & 255)) * clamp01))) | (((int) (i3 + ((((i2 >>> 16) & 255) - i3) * clamp01))) << 16) | (-16777216) | (((int) (i4 + ((((i2 >>> 8) & 255) - i4) * clamp01))) << 8);
    }

    private void buildGrain() {
        Bitmap createBitmap = Bitmap.createBitmap(220, 220, Bitmap.Config.ARGB_8888);
        int[] iArr = new int[48400];
        Random random = new Random(11L);
        for (int i = 0; i < 48400; i++) {
            int nextInt = random.nextInt(256);
            iArr[i] = nextInt | (nextInt << 16) | (-16777216) | (nextInt << 8);
        }
        createBitmap.setPixels(iArr, 0, 220, 0, 0, 220, 220);
        this.pGrain.setShader(new BitmapShader(createBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        this.pGrain.setFilterBitmap(false);
    }

    private Typeface variable(String str, String str2) {
        try {
            Typeface build = new Typeface.Builder(getContext().getAssets(), str).setFontVariationSettings(str2).build();
            return build != null ? build : Typeface.createFromAsset(getContext().getAssets(), str);
        } catch (Exception unused) {
            return Typeface.createFromAsset(getContext().getAssets(), str);
        }
    }

    private Typeface font(String str) {
        return Typeface.createFromAsset(getContext().getAssets(), str);
    }

    private static final class Roller {
        float colonW;
        final char[] cur;
        float digitW;
        final long[] inAt;
        final long[] outAt;
        final char[] prev;

        private Roller() {
            this.cur = new char[5];
            this.prev = new char[5];
            this.outAt = new long[5];
            this.inAt = new long[5];
        }

        void set(String str, long j, boolean z) {
            if (str.length() != 5) {
                return;
            }
            if (this.cur[0] == 0) {
                for (int i = 0; i < 5; i++) {
                    this.cur[i] = str.charAt(i);
                }
                return;
            }
            int i2 = 0;
            for (int i3 = 4; i3 >= 0; i3--) {
                char charAt = str.charAt(i3);
                char[] cArr = this.cur;
                char c = cArr[i3];
                if (charAt != c) {
                    char[] cArr2 = this.prev;
                    cArr2[i3] = c;
                    cArr[i3] = charAt;
                    if (z) {
                        long[] jArr = this.outAt;
                        long j2 = (i2 * StageView.ROLL_STEP) + j;
                        jArr[i3] = j2;
                        this.inAt[i3] = j2 + StageView.SWAP_STEP;
                    } else {
                        cArr2[i3] = 0;
                        this.outAt[i3] = 0;
                        this.inAt[i3] = 0;
                    }
                    i2++;
                }
            }
        }

        boolean animating(long j) {
            for (int i = 0; i < 5; i++) {
                if (this.prev[i] != 0) {
                    long j2 = this.outAt[i];
                    if (j2 > 0 && j < j2 + 900) {
                        return true;
                    }
                }
                long j3 = this.inAt[i];
                if (j3 > 0 && j < j3 + 1400) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class Swapper {
        long at;
        String cur;
        String prev;

        private Swapper() {
            this.cur = "";
        }

        void set(String str, long j, boolean z) {
            if (str.equals(this.cur)) {
                return;
            }
            if (this.cur.isEmpty() || !z) {
                this.cur = str;
                this.prev = null;
            } else {
                this.prev = this.cur;
                this.cur = str;
                this.at = j;
            }
        }

        boolean animating(long j) {
            return this.prev != null && j - this.at < 1650;
        }
    }
}
