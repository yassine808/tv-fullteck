package com.local.hdmi;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * One-tap home tile for Projectivy (one small app per tile, since Projectivy shows
 * one tile per package). Two kinds, chosen per build through string resources:
 *  - "launch" = package/class  : opens that screen (TV, Paramètres);
 *  - otherwise "cmd" (hdmi1..3) : asks the root helper on 127.0.0.1:47011 to switch input.
 */
public class Go extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String launch = getString(R.string.launch);
        if (!launch.isEmpty()) {
            open(launch);
            finish();
            return;
        }
        final String cmd = getString(R.string.cmd);
        new Thread(() -> {
            boolean ok = false;
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1", 47011), 800);
                s.setSoTimeout(3000);
                OutputStream out = s.getOutputStream();
                out.write((cmd + "\n").getBytes("US-ASCII"));
                out.flush();
                ok = "ok".equals(new BufferedReader(new InputStreamReader(s.getInputStream())).readLine());
            } catch (Exception ignored) {
            }
            final boolean done = ok;
            runOnUiThread(() -> {
                if (!done) open("com.cvte.tv.globalui/com.cvte.tv.globalui.InputSourceActivity");
                finish();
            });
        }).start();
    }

    private void open(String component) {
        try {
            startActivity(new Intent(Intent.ACTION_MAIN)
                    .setComponent(ComponentName.unflattenFromString(component))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {
        }
    }
}
