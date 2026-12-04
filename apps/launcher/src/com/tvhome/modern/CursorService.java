package com.tvhome.modern;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * The remote's mouse, redone. The vendor cursor (com.cvte.mouse inside the TV API) moved one step
 * per remote key repeat, about ten times a second, and "clicked" with a touchscreen event that the
 * TV apps and the home ignore. This one:
 *
 *   - toggles on the remote's mouse key (KEYCODE_IR_MOUSE, 1072), which it takes before the vendor
 *     sees it, so only one cursor ever shows;
 *   - glides at the display's frame rate while an arrow is held, accelerating from slow and precise
 *     to fast across the screen; a short gap between remote repeats does not stop it;
 *   - OK taps where it points (a held OK long-presses) through {@link #dispatchGesture}, which every
 *     app receives like a finger; pushing on past a screen edge scrolls that way;
 *   - BACK and HOME keep working; the cursor fades after a few seconds still and comes back on the
 *     next move.
 *
 * Enabled by projectivy_guard.sh at boot (enabled_accessibility_services); reads no screen content.
 */
public class CursorService extends AccessibilityService implements Choreographer.FrameCallback {

    private static final int KEY_IR_MOUSE = 1072;
    private static final int L_ = 1, R_ = 2, U_ = 4, D_ = 8;

    private WindowManager wm;
    private Pointer view;
    private boolean on, ticking;
    private float x = 960, y = 540, sw = 1920, sh = 1080;
    private int dirs;
    private final long[] upAt = new long[16];
    private long moveStart, lastFrame, lastMove, okDown = -1, lastScroll;
    private float shown;   // pointer opacity, animated

    @Override
    protected void onServiceConnected() {
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        sw = dm.widthPixels;
        sh = dm.heightPixels;
        x = sw / 2;
        y = sh / 2;
        view = new Pointer(this);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(view, lp);
        } catch (Exception ignored) {
            view = null;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(android.content.Intent i) {
        if (view != null) {
            try {
                wm.removeView(view);
            } catch (Exception ignored) {
            }
        }
        return super.onUnbind(i);
    }

    private static int dirOf(int k) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return L_;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return R_;
            case KeyEvent.KEYCODE_DPAD_UP: return U_;
            case KeyEvent.KEYCODE_DPAD_DOWN: return D_;
            default: return 0;
        }
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (k == KEY_IR_MOUSE) {
            if (down && e.getRepeatCount() == 0) {
                on = !on;
                dirs = 0;
                lastMove = SystemClock.uptimeMillis();
                kick();
            }
            return true;
        }
        if (!on) {
            return false;
        }
        int d = dirOf(k);
        long now = SystemClock.uptimeMillis();
        if (d != 0) {
            if (down) {
                if (dirs == 0 && now - upAt[d] > 160) {
                    moveStart = now;   // a fresh move; a quick re-press (remote repeat) keeps the speed
                }
                dirs |= d;
            } else {
                dirs &= ~d;
                upAt[d] = now;
            }
            lastMove = now;
            kick();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (down && e.getRepeatCount() == 0) {
                okDown = now;
                if (view != null) {
                    view.press = now;
                }
                kick();
            } else if (!down && okDown >= 0) {
                long held = now - okDown;
                okDown = -1;
                tap(x, y, held > 550 ? 650 : 40);
            }
            lastMove = now;
            return true;
        }
        return false;   // BACK, HOME, volume, media: as usual
    }

    private void tap(float px, float py, long ms) {
        Path p = new Path();
        p.moveTo(px, py);
        p.lineTo(px + .5f, py + .5f);
        try {
            dispatchGesture(new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(p, 0, ms)).build(), null, null);
        } catch (Exception ignored) {
        }
    }

    private void scroll(float dxs, float dys) {
        Path p = new Path();
        float cx = Math.max(sw * .2f, Math.min(sw * .8f, x)), cy = Math.max(sh * .2f, Math.min(sh * .8f, y));
        p.moveTo(cx, cy);
        p.lineTo(cx + dxs, cy + dys);
        try {
            dispatchGesture(new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(p, 0, 260)).build(), null, null);
        } catch (Exception ignored) {
        }
    }

    private void kick() {
        if (!ticking) {
            ticking = true;
            lastFrame = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    @Override
    public void doFrame(long nanos) {
        long now = SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 1 / 60f : Math.min(.05f, (nanos - lastFrame) / 1e9f);
        lastFrame = nanos;
        // a remote that sends separate presses instead of a held key: keep gliding through the gaps
        int active = dirs;
        for (int b : new int[]{L_, R_, U_, D_}) {
            if ((dirs & b) == 0 && now - upAt[b] < 140) {
                active |= b;
            }
        }
        boolean moving = on && active != 0;
        if (moving) {
            float held = Math.min(1f, (now - moveStart) / 900f);
            float v = 260 + 1500 * held * held;   // px/s
            float vx = ((active & R_) != 0 ? 1 : 0) - ((active & L_) != 0 ? 1 : 0);
            float vy = ((active & D_) != 0 ? 1 : 0) - ((active & U_) != 0 ? 1 : 0);
            if (vx != 0 && vy != 0) {
                vx *= .7071f;
                vy *= .7071f;
            }
            float nx = x + vx * v * dt, ny = y + vy * v * dt;
            // pushing past an edge scrolls the page that way
            if (now - lastScroll > 420 && now - moveStart > 250) {
                if (nx < 0 && vx < 0) { scroll(sw * .4f, 0); lastScroll = now; }
                if (nx > sw - 1 && vx > 0) { scroll(-sw * .4f, 0); lastScroll = now; }
                if (ny < 0 && vy < 0) { scroll(0, sh * .35f); lastScroll = now; }
                if (ny > sh - 1 && vy > 0) { scroll(0, -sh * .35f); lastScroll = now; }
            }
            x = Math.max(0, Math.min(sw - 1, nx));
            y = Math.max(0, Math.min(sh - 1, ny));
            lastMove = now;
        }
        float target = on && now - lastMove < 6000 ? 1f : 0f;
        shown += (target - shown) * Math.min(1f, dt * (target > shown ? 14f : 4f));
        if (Math.abs(target - shown) < .01f) {
            shown = target;
        }
        if (view != null) {
            view.invalidate();
        }
        boolean pressing = view != null && now - view.press < 260;
        if (moving || shown != target || pressing || (on && target == 1f)) {
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            ticking = false;
        }
    }

    /** The pointer: a soft white arrow with a dark rim and a small ring when OK is pressed. */
    final class Pointer extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        long press = -1000;

        Pointer(Context c) {
            super(c);
            fill.setColor(0xFFFFFFFF);
            fill.setShadowLayer(10, 0, 3, 0x80000000);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(2.2f);
            rim.setStrokeJoin(Paint.Join.ROUND);
            rim.setColor(0xFF15181F);
            arrow.moveTo(0, 0);
            arrow.lineTo(0, 30);
            arrow.lineTo(8, 23);
            arrow.lineTo(13.5f, 35);
            arrow.lineTo(19, 32.5f);
            arrow.lineTo(13.5f, 21);
            arrow.lineTo(23, 21);
            arrow.close();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (shown <= .01f) {
                return;
            }
            float t = (SystemClock.uptimeMillis() - press) / 260f;
            if (t < 1f) {
                Paint ring = rim;
                int a = (int) (200 * (1 - t) * shown);
                ring.setColor((a << 24) | 0xFFFFFF);
                c.drawCircle(x, y, 10 + 26 * t, ring);
                ring.setColor(0xFF15181F);
            }
            c.save();
            c.translate(x, y);
            float s = 1f - (t < 1f ? .12f * (float) Math.sin(Math.PI * t) : 0f);
            c.scale(s, s);
            fill.setAlpha((int) (255 * shown));
            rim.setAlpha((int) (255 * shown));
            c.drawPath(arrow, fill);
            c.drawPath(arrow, rim);
            c.restore();
        }
    }
}
