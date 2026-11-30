package com.local.tvsources;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** "Sources": inputs, USB drives (only while plugged in) and a shortcut to Paramètres. */
public class MainActivity extends Activity {

    private GridLayout usbGrid;
    private final List<FrameLayout> inputCards = new ArrayList<>();
    private final List<TextView> badges = new ArrayList<>();

    private final BroadcastReceiver mediaReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { fillUsb(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = Ui.page(this, "Sources", "Choisissez une entrée. Les clés USB apparaissent ici une fois branchées.");

        GridLayout in = Ui.section(this, col, "Entrées");
        for (String[] s : Actions.INPUTS) {
            final String cmd = s[0];
            int icon = cmd.startsWith("hdmi") ? R.drawable.ic_hdmi : cmd.equals("av") ? R.drawable.ic_sources : R.drawable.ic_tv;
            FrameLayout card = Ui.card(this, in, icon, s[1], s[2], v -> Actions.switchInput(this, cmd, null));
            card.setTag(s[3]);
            TextView badge = Ui.badge(this, card, "ACTIF");
            badge.setVisibility(View.GONE);
            inputCards.add(card);
            badges.add(badge);
        }

        usbGrid = Ui.section(this, col, "USB");

        GridLayout more = Ui.section(this, col, "Réglages");
        Ui.card(this, more, R.drawable.ic_settings, "Paramètres", "Image, son, réseau, système", v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        Ui.card(this, more, R.drawable.ic_picture, "Image", "Réglages de l'image", v ->
                startActivity(new Intent(Intent.ACTION_MAIN).setClassName(SettingsActivity.TV_PKG, SettingsActivity.TV_CLS)
                        .putExtra("PAGE_ID", "GridPicture").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));

        col.post(() -> {
            inputCards.get(0).requestFocus();
            ((View) col.getParent()).scrollTo(0, 0);
        });
        PrayerReminder.scheduleNext(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_MEDIA_MOUNTED);
        f.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        f.addAction(Intent.ACTION_MEDIA_REMOVED);
        f.addAction(Intent.ACTION_MEDIA_BAD_REMOVAL);
        f.addAction(Intent.ACTION_MEDIA_EJECT);
        f.addDataScheme("file");
        registerReceiver(mediaReceiver, f);
        fillUsb();
        markCurrent();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(mediaReceiver); } catch (IllegalArgumentException ignored) {}
    }

    /** Rebuilds the USB section from the mounted removable volumes. */
    private void fillUsb() {
        usbGrid.removeAllViews();
        StorageManager sm = getSystemService(StorageManager.class);
        int n = 0;
        if (sm != null) {
            for (StorageVolume v : sm.getStorageVolumes()) {
                if (!v.isRemovable() || !Environment.MEDIA_MOUNTED.equals(v.getState())) continue;
                String name = v.getDescription(this);
                Ui.card(this, usbGrid, R.drawable.ic_usb, name == null ? "Clé USB" : name,
                        "Photos, vidéos, musique", x -> Actions.openUsb(this));
                n++;
            }
        }
        if (n == 0) {
            TextView t = Ui.text(this, "Aucune clé USB branchée", 14, Ui.LABEL, 400);
            t.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), 0, Ui.dp(this, 8));
            usbGrid.addView(t);
        }
    }

    /** Gold "ACTIF" badge on the input currently on screen. */
    private void markCurrent() {
        new Thread(() -> {
            final String cur = Actions.currentSource();
            runOnUiThread(() -> {
                // The getprop lookup can outlive the activity (rotation, back).
                if (isFinishing() || isDestroyed()) return;
                for (int i = 0; i < inputCards.size(); i++) {
                    String tag = (String) inputCards.get(i).getTag();
                    boolean on = cur.equalsIgnoreCase(tag) || (cur.equalsIgnoreCase("DTV") && tag.equals("DVBT"));
                    badges.get(i).setVisibility(on ? View.VISIBLE : View.GONE);
                }
            });
        }).start();
    }
}
