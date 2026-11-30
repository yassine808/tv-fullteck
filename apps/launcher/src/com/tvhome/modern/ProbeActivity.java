package com.tvhome.modern;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * One-off diagnostic screen.
 *
 * Binds the vendor middleware and logs the raw input-source list plus the currently active
 * source id, which is how the HDMI tile ids are recovered. Safe to leave installed: it does
 * nothing unless explicitly started.
 */
public class ProbeActivity extends Activity {

    private static final String TAG = "TvProbe";

    private final Handler handler = new Handler(Looper.getMainLooper());

    /** Kept as a field so onDestroy can drop it from TvApi's pending list. */
    private final Runnable probe = new Runnable() {
        @Override
        public void run() {
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    dump();
                    finish();
                }
            }, 600);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TvApi.connect(this, probe);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        TvApi.drop(probe);
        super.onDestroy();
    }

    private void dump() {
        Log.i(TAG, "=== PROBE BEGIN ===");
        Log.i(TAG, "ready=" + TvApi.isReady());
        Log.i(TAG, "currentSourceId=" + TvApi.currentSourceId());
        String hex = TvApi.dumpListHex();
        Log.i(TAG, "listHexLen=" + hex.length());
        int chunk = 700;
        for (int i = 0; i < hex.length(); i += chunk) {
            Log.i(TAG, "HEX:" + hex.substring(i, Math.min(hex.length(), i + chunk)));
        }
        Log.i(TAG, "=== PROBE END ===");
    }
}
