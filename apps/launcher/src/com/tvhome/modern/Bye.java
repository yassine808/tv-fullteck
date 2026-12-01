package com.tvhome.modern;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Standby, restart, power-off and the other things only root can do (display mode, 4K output size,
 * stopping an app, installing an update), handed to the root service /system/bin/power_key.sh
 * through a request file, {@code files/power_req}, that it polls every second.
 */
final class Bye {

    static final String SLEEP = "sleep", OFF = "off", REBOOT = "reboot";

    private Bye() {
    }

    static void start(Context c, String mode) {
        request(c, mode);
    }

    /** Hands the action to the root service. */
    static void request(Context c, String mode) {
        File f = new File(c.getFilesDir(), "power_req");
        try {
            FileOutputStream o = new FileOutputStream(f);
            o.write((mode + "\n").getBytes("US-ASCII"));
            o.close();
            f.setReadable(true, false);
        } catch (Exception ignored) {
        }
    }

    /** True when the root service answered its heartbeat in the last 10 s. */
    static boolean serviceAlive(Context c) {
        File f = new File(c.getFilesDir(), "power_alive");
        return f.exists() && System.currentTimeMillis() - f.lastModified() < 10_000;
    }
}
