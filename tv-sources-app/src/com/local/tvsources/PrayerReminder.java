package com.local.tvsources;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Prayer reminder for Rabat-Salé. At each prayer time a small banner fades in at
 * the top-right for 20 s. It is not focusable or touchable, so it never pauses
 * or steals input from what is playing. Re-armed at boot, on app update and after
 * every reminder. Needs the overlay and exact-alarm app-ops (granted by adb).
 */
public class PrayerReminder extends BroadcastReceiver {

    static final String ACTION_FIRE = "com.local.tvsources.PRAYER";
    static final String EXTRA_INDEX = "i";
    static final String EXTRA_TIME = "t";
    static final long SHOW_MS = 20_000;

    @Override
    public void onReceive(Context ctx, Intent intent) {
        Context app = ctx.getApplicationContext();
        // onReceive() is documented to receive a null intent in some cases; without this
        // guard the receiver crashes before it can re-arm the next alarm.
        if (intent != null && ACTION_FIRE.equals(intent.getAction())) {
            int i = intent.getIntExtra(EXTRA_INDEX, -1);
            long t = intent.getLongExtra(EXTRA_TIME, 0);
            // ignore stale alarms (e.g. delivered late after a long standby) and any
            // index that would not exist in PrayerTimes.AR
            if (i >= 0 && i < PrayerTimes.AR.length
                    && Math.abs(System.currentTimeMillis() - t) < 10 * 60_000L) {
                show(app, i, t);
            }
        }
        scheduleNext(app);
    }

    /** Arms one alarm for the next prayer (today, or tomorrow's Fajr). */
    static void scheduleNext(Context ctx) {
        long now = System.currentTimeMillis();
        long[] t = PrayerTimes.forDay(now);
        int i = PrayerTimes.nextIndex(t, now + 1000);
        long when;
        if (i < 0) { i = 0; when = PrayerTimes.forDay(now + 86_400_000L)[0]; } else when = t[i];

        Intent fire = new Intent(ctx, PrayerReminder.class).setAction(ACTION_FIRE)
                .putExtra(EXTRA_INDEX, i).putExtra(EXTRA_TIME, when);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 1, fire,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am == null) return;
        // canScheduleExactAlarms() is API 31; this app declares minSdk 28, where exact
        // alarms need no user grant and the call would throw NoSuchMethodError.
        boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        else am.setWindow(AlarmManager.RTC_WAKEUP, when, 60_000, pi);
    }

    private static void show(Context ctx, int i, long t) {
        if (!Settings.canDrawOverlays(ctx)) return;
        final WindowManager wm = ctx.getSystemService(WindowManager.class);
        if (wm == null) return;
        float d = ctx.getResources().getDisplayMetrics().density;

        Typeface kufi = Typeface.createFromAsset(ctx.getAssets(), "fonts/NotoKufiArabic.ttf");
        Typeface inter = Typeface.createFromAsset(ctx.getAssets(), "fonts/Inter.ttf");

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.END);
        int p = Math.round(18 * d);
        box.setPadding(Math.round(26 * d), p, Math.round(26 * d), p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE60B0D11);
        bg.setCornerRadius(18 * d);
        bg.setStroke(Math.max(1, Math.round(d)), 0x33C9A86A);
        box.setBackground(bg);

        TextView title = new TextView(ctx);
        title.setText("حان وقت صلاة " + PrayerTimes.AR[i]);
        title.setTypeface(kufi);
        title.setTextColor(0xFFC9A86A);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTextDirection(View.TEXT_DIRECTION_RTL);

        TextView sub = new TextView(ctx);
        sub.setText(new SimpleDateFormat("HH:mm", Locale.FRENCH).format(new Date(t)) + "  ·  Rabat · Salé");
        sub.setTypeface(inter);
        sub.setTextColor(0xFFB8BEC8);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sub.setLetterSpacing(0.06f);

        box.addView(title);
        box.addView(sub);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = Math.round(40 * d);
        lp.y = Math.round(36 * d);
        lp.windowAnimations = android.R.style.Animation_Toast;

        box.setAlpha(0f);
        try {
            wm.addView(box, lp);
        } catch (RuntimeException e) {
            return;
        }
        box.animate().alpha(1f).setDuration(700).start();
        new Handler(Looper.getMainLooper()).postDelayed(() ->
                box.animate().alpha(0f).setDuration(900).withEndAction(() -> {
                    try { wm.removeView(box); } catch (RuntimeException ignored) {}
                }).start(), SHOW_MS);
    }
}
