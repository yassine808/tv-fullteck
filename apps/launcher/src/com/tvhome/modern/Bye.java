package com.tvhome.modern;

import android.content.Context;
import android.content.Intent;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Standby, restart and power-off, with the goodbye animation in front.
 *
 * An app cannot put the TV to sleep or shut it down itself, so the last step is a request file,
 * {@code files/power_req} ("sleep", "off" or "reboot"), that the root service
 * /system/bin/power_key.sh polls every second and carries out. The same service watches the
 * remote's power button and starts {@link ByeActivity} when Réglages > Alimentation asks for it.
 */
final class Bye {

    static final String SLEEP = "sleep", OFF = "off", REBOOT = "reboot";

    private Bye() {
    }

    static void start(Context c, String mode) {
        Intent i = new Intent(c, ByeActivity.class).putExtra("mode", mode);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        c.startActivity(i);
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
