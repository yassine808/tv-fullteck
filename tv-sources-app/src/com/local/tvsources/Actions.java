package com.local.tvsources;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/** Everything the tiles can do. */
final class Actions {
    private Actions() {}

    static final String PORT_HOST = "127.0.0.1";
    static final int PORT = 47011;

    /** Inputs this TV reports (HisiInputSourceManager: ATV, AV1, HDMI1-3, DVBT). */
    static final String[][] INPUTS = {
        // cmd,    title,     subtitle,            vendor source name
        {"hdmi1", "HDMI 1",  "Entrée HDMI",        "HDMI1"},
        {"hdmi2", "HDMI 2",  "Entrée HDMI",        "HDMI2"},
        {"hdmi3", "HDMI 3",  "Entrée HDMI",        "HDMI3"},
        {"av",    "AV",      "Entrée composite",   "AV1"},
        {"dtv",   "TV",      "Antenne numérique",  "DVBT"},
        {"atv",   "TV analogique", "Antenne analogique", "ATV"},
    };

    static final String CVTE_SETTINGS = "com.cvte.settings";

    /** Settings tiles: title, subtitle, package, class. */
    static final String[][] SETTINGS = {
        {"Picture & Sound", "TV settings",   "com.cvte.tv.setting", "com.cvte.tv.setting.TvSettingActivity"},
        {"Wi-Fi",           "Network",       CVTE_SETTINGS, CVTE_SETTINGS + ".Settings$WifiSettings"},
        {"Bluetooth",       "Remote, audio", CVTE_SETTINGS, CVTE_SETTINGS + ".Settings$BluetoothSettings"},
        {"Network",         "Ethernet, IP",  CVTE_SETTINGS, CVTE_SETTINGS + ".Settings$NetworkSettings"},
        {"General",         "Language, time", CVTE_SETTINGS, CVTE_SETTINGS + ".Settings$GeneralSettings"},
        {"All settings",    "System",        CVTE_SETTINGS, CVTE_SETTINGS + ".Settings"},
        {"Source menu",     "Vendor list",   "com.cvte.tv.globalui", "com.cvte.tv.globalui.InputSourceActivity"},
    };

    /** Asks the root helper to switch input. Runs off the UI thread. */
    static void switchInput(final Activity a, final String cmd, final Runnable after) {
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            boolean ok = false;
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(PORT_HOST, PORT), 800);
                s.setSoTimeout(3000);
                OutputStream out = s.getOutputStream();
                out.write((cmd + "\n").getBytes("US-ASCII"));
                out.flush();
                String reply = new BufferedReader(new InputStreamReader(s.getInputStream())).readLine();
                ok = "ok".equals(reply);
            } catch (Exception ignored) {
            }
            final boolean done = ok;
            ui.post(() -> {
                if (!done) {
                    // helper not running: fall back to the vendor source list
                    Toast.makeText(a, "Ouverture de la liste des sources", Toast.LENGTH_SHORT).show();
                    open(a, "com.cvte.tv.globalui", "com.cvte.tv.globalui.InputSourceActivity");
                }
                if (after != null) after.run();
            });
        }, "switch-" + cmd).start();
    }

    static boolean open(Context c, String pkg, String cls) {
        Intent i = new Intent(Intent.ACTION_MAIN)
                .setComponent(new ComponentName(pkg, cls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return true;
        } catch (Exception e) {
            Intent l = c.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
            if (l == null) l = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (l != null) {
                try {
                    c.startActivity(l.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                } catch (Exception ignored) {
                }
            }
            Toast.makeText(c, "Indisponible sur ce téléviseur", Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    /** Opens the vendor media browser (USB photos, videos, music). */
    static void openUsb(Context c) {
        open(c, "com.cvte.tv.media", "com.cvte.tv.media.BrowserActivity");
    }

    /** Vendor name of the current input (e.g. HDMI1), or "" if unknown. */
    static String currentSource() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", "sys.current.source.name"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String v = r.readLine();
            p.destroy();
            return v == null ? "" : v.trim();
        } catch (Exception e) {
            return "";
        }
    }
}
