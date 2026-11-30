package com.local.tvsources;

import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Screensaver (design of preview/screensaver.template.html, native): a living sky over the
 * hills of Rabat ({@link BackdropView}) behind a serif clock whose digits roll, the French and
 * Hijri dates, and the five prayers on a timeline with a bead that follows the day
 * ({@link StageView}).
 *
 * Options come from the console home's Settings (content://com.tvhome.modern.settings/all):
 * animated sky, prayer timeline, Hijri date, brightness, 12/24 h. Without that app the
 * defaults below apply.
 */
public class ClockDream extends DreamService {

    /** Morocco's Hijri date is usually one day behind Umm al-Qura (used by StageView). */
    static final int HIJRI_OFFSET_DAYS = -1;

    private static final Uri SETTINGS = Uri.parse("content://com.tvhome.modern.settings/all");

    private BackdropView backdrop;
    private StageView stage;
    private boolean stageWasBusy;
    private boolean anim = true, prayers = true, hijri = true, h24 = true;
    private int dim = 1;
    private final Handler h = new Handler(Looper.getMainLooper());

    /** Repaint loop: 60 fps while text animates, slower while only the sky moves. */
    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (backdrop == null || stage == null) {
                return;
            }
            boolean busy = stage.busy();
            if (anim) {
                backdrop.invalidate();
            }
            if (busy || stageWasBusy) {
                stage.invalidate();
            }
            stageWasBusy = busy;
            long next = busy ? 16 : (anim && backdrop.busy() ? 50 : 200);
            h.postDelayed(this, next);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            if (stage != null) {
                stage.setTime(now, true);
            }
            if (backdrop != null) {
                backdrop.setTime(now);
                backdrop.invalidate();   // still sky: one repaint a minute
            }
            h.postDelayed(this, 60050 - (now % 60000));
        }
    };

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
                    case "dream_hijri": hijri = v != 0; break;
                    case "dream_dim": dim = v; break;
                    case "clock24": h24 = v != 0; break;
                    default: break;
                }
            }
        } catch (Exception ignored) {
            // console home not installed: keep the defaults
        }
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(false);
        loadSettings();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF04070C);
        backdrop = new BackdropView(this);
        stage = new StageView(this);
        stage.configure(h24, prayers, hijri);
        FrameLayout.LayoutParams full = new FrameLayout.LayoutParams(-1, -1);
        root.addView(backdrop, full);
        root.addView(stage, new FrameLayout.LayoutParams(full));
        // brightness: a black veil over everything (0 normal, 1 soft, 2 very soft)
        View veil = new View(this);
        veil.setBackgroundColor(dim <= 0 ? 0 : dim == 1 ? 0x40000000 : 0x80000000);
        root.addView(veil, new FrameLayout.LayoutParams(full));
        root.setAlpha(0f);
        setContentView(root);
        root.animate().alpha(1f).setDuration(2600).start();
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        h.removeCallbacks(tick);
        h.removeCallbacks(frame);
        h.post(tick);
        h.post(frame);
    }

    @Override
    public void onDreamingStopped() {
        h.removeCallbacks(tick);
        h.removeCallbacks(frame);
        super.onDreamingStopped();
    }
}
