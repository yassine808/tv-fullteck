package com.halah.homebridge;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.util.Log;
import android.view.WindowManager;

import java.util.List;

/**
 * Direct-boot-aware placeholder HOME.
 *
 * The platform starts the home activity a few seconds before user 0 is unlocked,
 * and only direct-boot-aware components are eligible at that point. Projectivy is
 * not direct-boot aware, so without this component the vendor launcher wins that
 * early resolution and paints the first frame of the boot.
 *
 * This activity wins it instead (privileged system app, intent-filter priority
 * 1000, direct-boot aware). Its window is transparent and non-focusable, so it is
 * never actually seen: while the user is locked it simply holds the home task, and
 * as soon as the user is unlocked it forwards to the real launcher (the console home
 * com.tvhome.modern if installed, else Projectivy, else any other HOME app). Because it also
 * wins the post-unlock resolution (strictly higher priority than every other HOME
 * candidate, which makes the platform skip the stored preference), it forwards
 * again on every HOME press. The round trip is a few milliseconds and invisible,
 * and because the window is not focusable the keys keep going to the launcher
 * underneath.
 */
public class BootHomeActivity extends Activity {
    private static final String TAG = "HomeBridge";
    /** Console home (launcher\ in this repo): the preferred target since v1.4. */
    private static final ComponentName CONSOLE = new ComponentName(
            "com.tvhome.modern", "com.tvhome.modern.HomeActivity");
    private static final ComponentName PROJECTIVY = new ComponentName(
            "com.spocky.projengmenu", "com.spocky.projengmenu.ui.home.MainActivity");
    private static final long POLL_MS = 500;
    /** Guards against a tight forward loop if the launcher bounces straight back. */
    private static final long FORWARD_DEBOUNCE_MS = 300;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver unlockReceiver;
    private long lastForwardAt = -FORWARD_DEBOUNCE_MS;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (isUnlocked()) {
                forward();
            } else {
                handler.postDelayed(this, POLL_MS);
            }
        }
    };

    /** Same instance every time so a pending retry can be cancelled reliably. */
    private final Runnable forwardRunnable = new Runnable() {
        @Override
        public void run() {
            forward();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Transparent and invisible to input: the launcher underneath keeps focus.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        Log.i(TAG, "onCreate unlocked=" + isUnlocked());
        if (!isUnlocked()) {
            unlockReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (Intent.ACTION_USER_UNLOCKED.equals(intent.getAction())) {
                        Log.i(TAG, "user unlocked");
                        forward();
                    }
                }
            };
            registerReceiver(unlockReceiver, new IntentFilter(Intent.ACTION_USER_UNLOCKED));
            handler.postDelayed(poll, POLL_MS);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Log.i(TAG, "onNewIntent");
        if (isUnlocked()) {
            forward();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isUnlocked()) {
            forward();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        unregisterUnlockReceiver();
        super.onDestroy();
    }

    private boolean isUnlocked() {
        UserManager um = (UserManager) getSystemService(Context.USER_SERVICE);
        return um == null || um.isUserUnlocked();
    }

    private void forward() {
        long now = SystemClock.uptimeMillis();
        long since = now - lastForwardAt;
        if (since < FORWARD_DEBOUNCE_MS) {
            // A HOME press arrived inside the debounce window. Do not drop it:
            // retry once the window closes so the launcher still comes forward.
            handler.removeCallbacks(forwardRunnable);
            handler.postDelayed(forwardRunnable, FORWARD_DEBOUNCE_MS - since + 20);
            return;
        }
        lastForwardAt = now;

        if (startTarget(CONSOLE) || startTarget(PROJECTIVY)) {
            finishForward();
            return;
        }
        // Both launchers are gone or broken: fall back to whatever else can be home
        // (the vendor launcher stays installed for exactly this reason).
        ComponentName other = otherHome();
        if (other != null && startTarget(other)) {
            finishForward();
            return;
        }
        // Nothing to forward to yet. Keep the unlock poll armed: tearing it down here
        // would leave the bridge resident with no retry until the next reboot.
        handler.removeCallbacks(poll);
        handler.postDelayed(poll, POLL_MS);
        Log.w(TAG, "no home target available, staying resident");
    }

    /** Stops the unlock watch once the launcher is actually on screen. */
    private void finishForward() {
        handler.removeCallbacksAndMessages(null);
        unregisterUnlockReceiver();
    }

    private void unregisterUnlockReceiver() {
        if (unlockReceiver == null) {
            return;
        }
        try {
            unregisterReceiver(unlockReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        unlockReceiver = null;
    }

    private boolean startTarget(ComponentName target) {
        try {
            getPackageManager().getActivityInfo(target, 0);
        } catch (PackageManager.NameNotFoundException e) {
            Log.w(TAG, target.flattenToShortString() + " not installed");
            return false;
        }
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.setComponent(target);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(intent);
            Log.i(TAG, "forwarded to " + target.flattenToShortString());
            return true;
        } catch (Exception e) {
            Log.e(TAG, "forward to " + target.flattenToShortString() + " failed", e);
            return false;
        }
    }

    /** First HOME candidate that is neither this bridge nor the framework stub. */
    private ComponentName otherHome() {
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> candidates =
                getPackageManager().queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY);
        for (ResolveInfo ri : candidates) {
            ActivityInfo ai = ri.activityInfo;
            if (ai == null || ai.packageName == null) {
                continue;
            }
            if (getPackageName().equals(ai.packageName) || "android".equals(ai.packageName)) {
                continue;
            }
            return new ComponentName(ai.packageName, ai.name);
        }
        return null;
    }
}
