package com.local.tvsources;

// Recovered 2026-11-30 from the installed 1.1 build (its source was never committed) with jadx 1.5.1. See README.

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BackdropView extends View {
    private static final int BG = -16513524;
    private static final double LAT = 34.02d;
    private static final double LNG = -6.83d;
    private static final long MOON_EPOCH = 947182440000L;
    private static final double SYNODIC = 29.530588853d;
    private boolean attached;
    private final Paint blit;
    private Bitmap[] buf;
    private long fadeAt;
    private boolean fading;
    private int front;
    private int generation;
    private boolean haveImage;
    private long infoAt;
    private final ExecutorService io;
    private final float[][] light;
    private Bitmap mistMask;
    private float night;
    private float nightFrom;
    private float nightTo;
    private boolean rendering;
    private final float[] starB;
    private final boolean[] starLayer;
    private final Paint starPaint;
    private final float[] starX;
    private final float[] starY;
    private LinearGradient veilLinear;
    private final Paint veilPaint;
    private RadialGradient veilRadial;
    private static final double[] ALT = {-90.0d, -18.0d, -12.0d, -6.0d, -2.0d, 2.0d, 8.0d, 20.0d, 90.0d};
    private static final int[][] PAL = {new int[]{197899, 395541, 659229}, new int[]{263694, 593179, 1119784}, new int[]{461338, 1251891, 2564664}, new int[]{791344, 2762824, 5978955}, new int[]{1384518, 4470875, 10510414}, new int[]{1780818, 5133174, 12946015}, new int[]{2111584, 5137799, 10849398}, new int[]{1915486, 3889790, 8227733}, new int[]{1718368, 3364478, 6980501}};
    private static final double HORIZON = 0.69d;
    private static final double[] RIDGE_BASE = {HORIZON, 0.772d, 0.872d};
    private static final double[][][] RIDGE = {new double[][]{new double[]{0.016d, 2.1d, 0.3d}, new double[]{0.008d, 5.3d, 1.7d}, new double[]{0.003d, 13.0d, 2.2d}}, new double[][]{new double[]{0.022d, 1.6d, 2.1d}, new double[]{0.009d, 4.1d, 0.4d}, new double[]{0.0035d, 11.0d, 1.1d}}, new double[][]{new double[]{0.028d, 1.2d, 4.0d}, new double[]{0.011d, 3.3d, 2.6d}, new double[]{0.004d, 9.0d, 0.3d}}};
    private static final float[] RIDGE_MIX = {0.55f, 0.3f, 0.13f};

    private static double screenX(double d) {
        return ((d / 120.0d) * 0.42d) + 0.5d;
    }

    private static double screenY(double d) {
        return HORIZON - ((d / 70.0d) * 0.62d);
    }

    public BackdropView(Context context) {
        super(context);
        this.io = Executors.newSingleThreadExecutor();
        this.blit = new Paint(2);
        Paint paint = new Paint(1);
        this.starPaint = paint;
        this.veilPaint = new Paint(1);
        this.buf = new Bitmap[2];
        this.starX = new float[190];
        this.starY = new float[190];
        this.starB = new float[190];
        this.starLayer = new boolean[190];
        this.night = 0.1f;
        this.light = new float[34][];
        setWillNotDraw(false);
        paint.setColor(-1512193);
        buildLights();
    }

    @Override // android.view.View
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        this.attached = true;
        invalidate();
    }

    @Override // android.view.View
    protected void onDetachedFromWindow() {
        this.attached = false;
        this.io.shutdownNow();
        super.onDetachedFromWindow();
    }

    @Override // android.view.View
    protected void onSizeChanged(int i, int i2, int i3, int i4) {
        super.onSizeChanged(i, i2, i3, i4);
        if (i <= 0 || i2 <= 0) {
            return;
        }
        this.generation++;
        this.haveImage = false;
        this.fading = false;
        this.rendering = false;
        this.front = 0;
        this.buf[0] = Bitmap.createBitmap(i, i2, Bitmap.Config.ARGB_8888);
        this.buf[1] = Bitmap.createBitmap(i, i2, Bitmap.Config.ARGB_8888);
        this.buf[0].setHasAlpha(false);
        this.buf[1].setHasAlpha(false);
        this.blit.setFilterBitmap(false);
        buildStars();
        buildMist(i, i2);
        this.veilRadial = new RadialGradient(0.0f, 0.0f, 1.0f, new int[]{1963131913, 197641}, new float[]{0.0f, 0.72f}, Shader.TileMode.CLAMP);
        this.veilLinear = new LinearGradient(0.0f, 0.0f, 0.0f, i2 * 0.34f, 1292043273, 197641, Shader.TileMode.CLAMP);
        setTime(System.currentTimeMillis());
    }

    public void setTime(final long j) {
        Bitmap[] bitmapArr = this.buf;
        if (bitmapArr[0] == null || this.rendering || this.fading) {
            return;
        }
        this.rendering = true;
        final int i = this.generation;
        final Bitmap bitmap = this.haveImage ? bitmapArr[1 - this.front] : bitmapArr[this.front];
        this.io.execute(new Runnable() { // from class: com.local.tvsources.BackdropView$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                BackdropView.this.m1lambda$setTime$1$comlocaltvsourcesBackdropView(bitmap, j, i);
            }
        });
    }

    /* renamed from: lambda$setTime$1$com-local-tvsources-BackdropView, reason: not valid java name */
    /* synthetic */ void m1lambda$setTime$1$comlocaltvsourcesBackdropView(Bitmap bitmap, long j, final int i) {
        final SkyInfo paintSky = paintSky(bitmap, j);
        post(new Runnable() { // from class: com.local.tvsources.BackdropView$$ExternalSyntheticLambda1
            @Override // java.lang.Runnable
            public final void run() {
                BackdropView.this.m0lambda$setTime$0$comlocaltvsourcesBackdropView(i, paintSky);
            }
        });
    }

    /* renamed from: lambda$setTime$0$com-local-tvsources-BackdropView, reason: not valid java name */
    /* synthetic */ void m0lambda$setTime$0$comlocaltvsourcesBackdropView(int i, SkyInfo skyInfo) {
        if (i != this.generation || !this.attached) {
            this.rendering = false;
            return;
        }
        apply(skyInfo, this.haveImage);
        this.haveImage = true;
        this.rendering = false;
        invalidate();
    }

    private void apply(SkyInfo skyInfo, boolean z) {
        // Start from the value currently on screen. this.night holds the first sky's
        // value only, so reusing it makes the stars jump back every minute.
        this.nightFrom = nightNow();
        this.nightTo = (float) skyInfo.night;
        this.infoAt = SystemClock.uptimeMillis();
        if (z) {
            this.fadeAt = SystemClock.uptimeMillis();
            this.fading = true;
        } else {
            this.night = this.nightTo;
        }
    }

    @Override // android.view.View
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0) {
            return;
        }
        if (!this.haveImage) {
            canvas.drawColor(BG);
            return;
        }
        long uptimeMillis = SystemClock.uptimeMillis();
        if (this.fading) {
            float clamp01 = Ease.clamp01((uptimeMillis - this.fadeAt) / 6000.0f);
            this.blit.setAlpha(255);
            canvas.drawBitmap(this.buf[this.front], 0.0f, 0.0f, this.blit);
            if (clamp01 >= 1.0f) {
                this.front = 1 - this.front;
                this.fading = false;
            } else {
                this.blit.setAlpha((int) (clamp01 * 255.0f));
                canvas.drawBitmap(this.buf[1 - this.front], 0.0f, 0.0f, this.blit);
                this.blit.setAlpha(255);
            }
        } else {
            canvas.drawBitmap(this.buf[this.front], 0.0f, 0.0f, this.blit);
        }
        drawStars(canvas, uptimeMillis);
    }

    public boolean busy() {
        return this.fading || this.rendering;
    }

    private void buildStars() {
        Rng rng = new Rng(42);
        for (int i = 0; i < 190; i++) {
            double next = rng.next();
            double pow = Math.pow(rng.next(), 1.35d) * (ridgeY(0, next) - 0.03d);
            double pow2 = Math.pow(rng.next(), 2.2d);
            this.starX[i] = (float) next;
            this.starY[i] = (float) pow;
            this.starB[i] = (float) pow2;
            this.starLayer[i] = (i & 1) == 0;
        }
    }

    private void drawStars(Canvas canvas, long j) {
        float nightNow = nightNow();
        if (nightNow <= 0.01f) {
            return;
        }
        float cos = 0.65f - (((float) Math.cos(((j % 18000) * 6.283185307179586d) / 18000.0d)) * 0.35f);
        float cos2 = 0.65f - (((float) Math.cos((((j + 6000) % 26000) * 6.283185307179586d) / 26000.0d)) * 0.35f);
        int width = getWidth();
        int height = getHeight();
        for (int i = 0; i < 190; i++) {
            float f = this.starB[i];
            float f2 = height;
            float f3 = (((1.1f * f) + 0.5f) * f2) / 1080.0f;
            this.starPaint.setAlpha((int) (Ease.clamp01(((f * 0.6f) + 0.25f) * (this.starLayer[i] ? cos2 : cos) * nightNow * 0.9f) * 255.0f));
            canvas.drawCircle(this.starX[i] * width, this.starY[i] * f2, Math.max(f3, 0.5f), this.starPaint);
        }
    }

    private void buildMist(int i, int i2) {
        int max = Math.max(1, Math.round(i * 1.5f));
        int max2 = Math.max(1, Math.round(i2 * 0.36f));
        this.mistMask = Bitmap.createBitmap(max, max2, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(this.mistMask);
        float f = max;
        float f2 = max2;
        float f3 = f2 * 0.5f;
        blob(canvas, f * 0.28f, f3, f * 0.38f, f3);
        blob(canvas, f * 0.7f, f2 * 0.58f, f * 0.3f, f2 * 0.42f);
        blob(canvas, f * 0.5f, f2 * 0.4f, f * 0.26f, f2 * 0.36f);
    }

    private void blob(Canvas canvas, float f, float f2, float f3, float f4) {
        canvas.save();
        canvas.translate(f, f2);
        canvas.scale(f3, f4);
        Paint paint = new Paint(1);
        paint.setShader(new RadialGradient(0.0f, 0.0f, 1.0f, new int[]{-1, 16777215}, new float[]{0.0f, 0.72f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0.0f, 0.0f, 1.0f, paint);
        canvas.restore();
    }

    private void drawMist(Canvas canvas, int i, int i2, long j, int i3, float f) {
        if (this.mistMask == null || f <= 0.01f) {
            return;
        }
        float f2 = i;
        Paint paint = new Paint(2);
        paint.setColorFilter(new PorterDuffColorFilter(i3, PorterDuff.Mode.SRC_IN));
        paint.setAlpha((int) (Ease.clamp01(f) * 255.0f));
        float ph = (j / 1000.0f) % 480.0f;   // 8-minute back-and-forth drift of the mist
        canvas.drawBitmap(this.mistMask, (f2 * (-0.25f)) + (((Ease.smooth(ph < 240.0f ? ph / 240.0f : 1.0f - ((ph - 240.0f) / 240.0f)) * 0.14f) - 0.07f) * 1.5f * f2), i2 * 0.56f, paint);
    }

    private void drawVeil(Canvas canvas, int i, int i2) {
        RadialGradient radialGradient = this.veilRadial;
        if (radialGradient == null) {
            return;
        }
        this.veilPaint.setShader(radialGradient);
        canvas.save();
        float f = i;
        float f2 = i2;
        canvas.translate(0.5f * f, 0.44f * f2);
        canvas.scale(0.58f * f, 0.52f * f2);
        canvas.drawCircle(0.0f, 0.0f, 1.0f, this.veilPaint);
        canvas.restore();
        this.veilPaint.setShader(this.veilLinear);
        canvas.drawRect(0.0f, 0.0f, f, f2 * 0.34f, this.veilPaint);
        this.veilPaint.setShader(null);
    }

    private float nightNow() {
        float clamp01 = Ease.clamp01((SystemClock.uptimeMillis() - this.infoAt) / 8000.0f);
        float f = this.nightFrom;
        return f + ((this.nightTo - f) * clamp01);
    }

    private SkyInfo paintSky(Bitmap bitmap, long j) {
        float f;
        Paint paint;
        float f2;
        Object obj;
        char c;
        char c2;
        Canvas canvas;
        int i;
        int i2;
        double d;
        float f3;
        float[][] fArr;
        int i3;
        float f4;
        Canvas canvas2;
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        Canvas canvas3 = new Canvas(bitmap);
        canvas3.drawColor(BG);
        double[] sun = sun((j / 8.64E7d) + 2440587.5d);
        // hour angle: (UT hours + LNG/15 + equation of time folded to +-12 h - 12) * 15, as in the HTML template
        double round = ((((((double) j / 3600000.0d) % 24.0d) - 0.4553333333333333d) + (sun[1] - (Math.round(sun[1] / 24.0d) * 24))) - 12.0d) * 15.0d;
        double[] altAz = altAz(round, sun[0]);
        double d2 = altAz[0];
        double d3 = altAz[1];
        double fix = fix((j - MOON_EPOCH) / 8.64E7d, SYNODIC) / SYNODIC;
        double d4 = 360.0d * fix;
        double[] altAz2 = altAz(round - d4, Math.toDegrees(Math.asin(Math.sin(Math.toRadians(23.44d)) * Math.sin(Math.toRadians(sun[2] + d4)))));
        double clamp01 = Ease.clamp01((float) (((-d2) - 3.0d) / 12.0d));
        int[] palette = palette(d2);
        int i4 = palette[0];
        int i5 = palette[1];
        int i6 = palette[2];
        Paint paint2 = new Paint(1);
        float f5 = height;
        paint2.setShader(new LinearGradient(0.0f, 0.0f, 0.0f, f5, new int[]{i4, i5, i6, mix(i6, i4, 0.5f)}, new float[]{0.0f, 0.42f, 0.69f, 1.0f}, Shader.TileMode.CLAMP));
        float f6 = width;
        double d5 = clamp01;
        canvas3.drawRect(0.0f, 0.0f, f6, f5, paint2);
        paint2.setShader(null);
        float screenX = ((float) screenX(d3)) * f6;
        float screenY = ((float) screenY(d2)) * f5;
        double exp = Math.exp(-Math.pow((d2 + 1.0d) / 7.0d, 2.0d));
        if (exp > 0.01d) {
            paint2.setShader(new RadialGradient(screenX, Math.min(screenY, (0.69f * f5) + (0.03f * f5)), f6 * 0.6f, new int[]{alpha(exp * 0.42d, 16755312), alpha(exp * 0.16d, 15764590), 15764590}, new float[]{0.0f, 0.35f, 1.0f}, Shader.TileMode.CLAMP));
            f = screenY;
            canvas3.drawRect(0.0f, 0.0f, f6, f5, paint2);
            paint2.setShader(null);
        } else {
            f = screenY;
        }
        if (d2 > 4.0d) {
            f2 = f;
            c = 2;
            paint2.setShader(new RadialGradient(screenX, Math.max(f, (-height) * 0.25f), f6 * 0.9f, new int[]{alpha(Ease.clamp01(((float) (d2 - 4.0d)) / 20.0f) * 0.11d, 16773340), 16773340}, new float[]{0.0f, 1.0f}, Shader.TileMode.CLAMP));
            paint = paint2;
            canvas3.drawRect(0.0f, 0.0f, f6, f5, paint2);
            obj = null;
            paint.setShader(null);
        } else {
            paint = paint2;
            f2 = f;
            obj = null;
            c = 2;
        }
        float f7 = f6;
        Canvas canvas4 = canvas3;
        Paint paint3 = paint;
        char c3 = c;
        int i7 = width;
        drawMoon(canvas3, width, height, altAz2[0], altAz2[1], fix, d5, screenX, f2);
        int i8 = i6;
        int mix = mix(i8, i4, 0.45f);
        int i9 = 0;
        while (i9 < 3) {
            int mix2 = mix(395020, mix, RIDGE_MIX[i9]);
            Path path = new Path();
            path.moveTo(0.0f, f5);
            for (int i10 = 0; i10 <= i7 + 8; i10 += 8) {
                path.lineTo(i10, ((float) ridgeY(i9, i10 / i7)) * f5);
            }
            int i11 = i7;
            float f8 = f7;
            path.lineTo(f8, f5);
            path.close();
            Paint paint4 = paint3;
            paint4.setShader(new LinearGradient(0.0f, ((float) (RIDGE_BASE[i9] - 0.04d)) * f5, 0.0f, f5, mix2, mix(mix2, 395020, 0.6f), Shader.TileMode.CLAMP));
            Canvas canvas5 = canvas4;
            canvas5.drawPath(path, paint4);
            paint4.setShader(null);
            if (i9 == 1) {
                double d6 = d5;
                i = i8;
                i2 = mix;
                d = d6;
                c2 = 1;
                canvas = canvas5;
                minaret(canvas5, f8 * 0.905f, (((float) ridgeY(1, 0.905d)) * f5) + 2.0f, f5, mix2, (float) d6);
            } else {
                c2 = 1;
                canvas = canvas5;
                i = i8;
                i2 = mix;
                d = d5;
            }
            if (d > 0.0d) {
                f3 = f5;
                float[][] fArr2 = this.light;
                int length = fArr2.length;
                int i12 = 0;
                while (i12 < length) {
                    float[] fArr3 = fArr2[i12];
                    if (((int) fArr3[c2]) != i9) {
                        fArr = fArr2;
                        i3 = length;
                        f4 = f8;
                        canvas2 = canvas;
                    } else {
                        float f9 = fArr3[0];
                        float f10 = f9 * f8;
                        fArr = fArr2;
                        i3 = length;
                        f4 = f8;
                        float ridgeY = ((float) (ridgeY(i9, f9) + fArr3[c3])) * f3;
                        paint4.setColor(alpha(fArr3[3] * 0.55d * d, 16761984));
                        canvas2 = canvas;
                        canvas2.drawCircle(f10, ridgeY, Math.max(1.0f, 0.0013f * f3), paint4);
                    }
                    i12++;
                    canvas = canvas2;
                    fArr2 = fArr;
                    length = i3;
                    f8 = f4;
                }
                f7 = f8;
            } else {
                f7 = f8;
                f3 = f5;
            }
            i9++;
            f5 = f3;
            d5 = d;
            canvas4 = canvas;
            i7 = i11;
            paint3 = paint4;
            mix = i2;
            i8 = i;
        }
        int i13 = i8;
        int i14 = i7;
        double d7 = d5;
        Canvas canvas6 = canvas4;
        int mix3 = mix(i13, 13159905, 0.35f);
        float f11 = (float) (((1.0d - d7) * 0.06d) + 0.07d);
        drawMist(canvas6, i14, height, j, mix3, f11);
        drawVeil(canvas6, i14, height);
        return new SkyInfo(d7, mix3, f11);
    }

    private void buildLights() {
        float next;
        float f;
        Rng rng = new Rng(7);
        for (int i = 0; i < 34; i++) {
            if (i < 24) {
                next = ((float) rng.next()) * 0.16f;
                f = 0.83f;
            } else {
                next = ((float) rng.next()) * 0.12f;
                f = 0.03f;
            }
            this.light[i] = new float[]{next + f, rng.next() < 0.6d ? 1 : 2, (((float) rng.next()) * 0.02f) + 0.004f, (((float) rng.next()) * 0.7f) + 0.3f};
        }
    }

    private void drawMoon(Canvas canvas, int i, int i2, double d, double d2, double d3, double d4, float f, float f2) {
        double d5 = 6.283185307179586d * d3;
        double cos = (1.0d - Math.cos(d5)) / 2.0d;
        if (d <= -3.0d || cos <= 0.015d) {
            return;
        }
        float screenX = ((float) screenX(d2)) * i;
        float f3 = i2;
        float screenY = ((float) screenY(d)) * f3;
        float f4 = f3 * 0.017f;
        Paint paint = new Paint(1);
        float f5 = 7.0f * f4;
        double d6 = (float) ((0.7d * d4) + 0.3d);
        paint.setShader(new RadialGradient(screenX, screenY, f5, new int[]{alpha(cos * 0.16d * d6, 16051416), 16051416}, new float[]{0.0f, 1.0f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(screenX, screenY, f5, paint);
        paint.setShader(null);
        canvas.save();
        canvas.translate(screenX, screenY);
        canvas.rotate((float) Math.toDegrees(Math.atan2(f2 - screenY, f - screenX)));
        paint.setColor(alpha(0.05d * d6, 16051416));
        canvas.drawCircle(0.0f, 0.0f, f4, paint);
        float cos2 = (float) Math.cos(d5);
        Path path = new Path();
        float f6 = -f4;
        path.moveTo(0.0f, f6);
        path.arcTo(new RectF(f6, f6, f4, f4), -90.0f, 180.0f, false);
        path.arcTo(new RectF(Math.abs(cos2) * f6, f6, Math.abs(cos2) * f4, f4), 90.0f, cos2 <= 0.0f ? -180.0f : 180.0f, false);
        path.close();
        paint.setColor(alpha(d6 * 0.9d, 16183004));
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    private void minaret(Canvas canvas, float f, float f2, float f3, int i, float f4) {
        float f5 = f3 * 0.013f;
        float f6 = f3 * 0.068f;
        float f7 = f5 * 0.46f;
        float f8 = f6 * 0.2f;
        Paint paint = new Paint(1);
        paint.setColor(i);
        float f9 = f6 * 0.16f;
        float f10 = f2 - f9;
        canvas.drawRect(f - (5.6f * f5), f10, f - (0.3f * f5), f9 + f10 + 3.0f, paint);
        float f11 = 0.95f * f5;
        canvas.drawArc(new RectF(f - (4.15f * f5), f10 - f11, f - (1.85f * f5), f10 + f11), 180.0f, 180.0f, true, paint);
        float f12 = f5 / 2.0f;
        float f13 = f - f12;
        float f14 = f2 - f6;
        canvas.drawRect(f13, f14, f + f12, f2 + 3.0f, paint);
        for (int i2 = 0; i2 < 4; i2++) {
            float f15 = f5 * 0.16f;
            float f16 = f13 + ((i2 * (f5 - f15)) / 3.0f);
            canvas.drawRect(f16, f14 - (0.26f * f5), f16 + f15, f14 + (0.01f * f5), paint);
        }
        float f17 = f - (f7 / 2.0f);
        float f18 = f14 - f8;
        canvas.drawRect(f17, f18, f17 + f7, f14, paint);
        float f19 = f7 * 0.5f;
        float f20 = 0.42f * f7;
        float f21 = f18 - f20;
        canvas.drawArc(new RectF(f - f19, f21, f19 + f, f18 + f20), 180.0f, 180.0f, true, paint);
        float f22 = 0.035f * f5;
        canvas.drawRect(f - f22, f21 - (0.75f * f5), f + f22, f21, paint);
        canvas.drawCircle(f, f21 - (f5 * 0.55f), 0.1f * f5, paint);
        canvas.drawCircle(f, f21 - (0.33f * f5), 0.085f * f5, paint);
        canvas.drawCircle(f, f21 - (0.14f * f5), 0.07f * f5, paint);
        if (f4 > 0.0f) {
            float f23 = f14 - (0.55f * f8);
            float f24 = 2.2f * f5;
            double d = f4;
            paint.setShader(new RadialGradient(f, f23, f24, new int[]{alpha(0.45d * d, 16763010), 16763010}, new float[]{0.0f, 1.0f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(f, f23, f24, paint);
            paint.setShader(null);
            paint.setColor(alpha(d * 0.85d, 16766614));
            float f25 = 0.17f * f7;
            float f26 = f14 - (0.78f * f8);
            canvas.drawRect(f - f25, f26, f25 + f, f26 + (f8 * 0.5f), paint);
        }
    }

    private static double[] sun(double d) {
        double d2 = d - 2451545.0d;
        double fix = fix((0.98560028d * d2) + 357.529d, 360.0d);
        double fix2 = fix((0.98564736d * d2) + 280.459d, 360.0d);
        double fix3 = fix((Math.sin(Math.toRadians(fix)) * 1.915d) + fix2 + (Math.sin(Math.toRadians(fix * 2.0d)) * 0.02d), 360.0d);
        double d3 = 23.439d - (d2 * 3.6E-7d);
        return new double[]{Math.toDegrees(Math.asin(Math.sin(Math.toRadians(d3)) * Math.sin(Math.toRadians(fix3)))), (fix2 / 15.0d) - fix(Math.toDegrees(Math.atan2(Math.cos(Math.toRadians(d3)) * Math.sin(Math.toRadians(fix3)), Math.cos(Math.toRadians(fix3)))) / 15.0d, 24.0d), fix3};
    }

    private static double[] altAz(double d, double d2) {
        double radians = Math.toRadians(LAT);
        double radians2 = Math.toRadians(d);
        double radians3 = Math.toRadians(d2);
        return new double[]{Math.toDegrees(Math.asin((Math.sin(radians) * Math.sin(radians3)) + (Math.cos(radians) * Math.cos(radians3) * Math.cos(radians2)))), Math.toDegrees(Math.atan2(Math.sin(radians2), (Math.cos(radians2) * Math.sin(radians)) - (Math.tan(radians3) * Math.cos(radians))))};
    }

    private static double fix(double d, double d2) {
        double floor = d - (Math.floor(d / d2) * d2);
        return floor < 0.0d ? floor + d2 : floor;
    }

    private static int[] palette(double d) {
        double[] dArr;
        int i = 0;
        while (true) {
            dArr = ALT;
            if (i >= dArr.length - 2) {
                break;
            }
            int i2 = i + 1;
            if (d <= dArr[i2]) {
                break;
            }
            i = i2;
        }
        double d2 = dArr[i];
        int i3 = i + 1;
        float clamp01 = Ease.clamp01((float) ((d - d2) / (dArr[i3] - d2)));
        int[][] iArr = PAL;
        return new int[]{mix(iArr[i][0], iArr[i3][0], clamp01), mix(iArr[i][1], iArr[i3][1], clamp01), mix(iArr[i][2], iArr[i3][2], clamp01)};
    }

    private static int mix(int i, int i2, float f) {
        float clamp01 = Ease.clamp01(f);
        int i3 = (i >> 16) & 255;
        int i4 = (i >> 8) & 255;
        return ((int) ((i & 255) + (((i2 & 255) - (i & 255)) * clamp01))) | (((int) (i3 + ((((i2 >> 16) & 255) - i3) * clamp01))) << 16) | (-16777216) | (((int) (i4 + ((((i2 >> 8) & 255) - i4) * clamp01))) << 8);
    }

    private static int alpha(double d, int i) {
        return (((int) (Ease.clamp01((float) d) * 255.0f)) << 24) | i;
    }

    private static double ridgeY(int i, double d) {
        double d2 = RIDGE_BASE[i];
        for (double[] dArr : RIDGE[i]) {
            d2 += dArr[0] * Math.sin((dArr[1] * 2.0d * 3.141592653589793d * d) + dArr[2]);
        }
        return d2;
    }

    /* JADX INFO: Access modifiers changed from: private */
    static final class SkyInfo {
        final float mistAlpha;
        final int mistColor;
        final double night;

        SkyInfo(double d, int i, float f) {
            this.night = d;
            this.mistColor = i;
            this.mistAlpha = f;
        }
    }

    private static final class Rng {
        private int s;

        Rng(int i) {
            this.s = i;
        }

        double next() {
            int i = this.s + 1831565813;
            this.s = i;
            int i2 = ((i >>> 15) ^ i) * (i | 1);
            int i3 = i2 + ((((i2 >>> 7) ^ i2) * (i2 | 61)) ^ i2);
            return (((i3 >>> 14) ^ i3) & 4294967295L) / 4.294967296E9d;
        }
    }
}
