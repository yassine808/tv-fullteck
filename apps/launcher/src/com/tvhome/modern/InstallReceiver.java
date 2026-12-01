package com.tvhome.modern;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/**
 * Result of the PackageInstaller session started by {@link Updater}.
 *
 * PENDING_USER_ACTION means the system wants the install confirmation screen:
 * this receiver starts it. Any other status is the final result.
 */
public class InstallReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        L.load(c);
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    c.startActivity(confirm);
                } catch (Exception ignored) {
                }
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(c, L.t("Mise à jour installée", "Update installed"), Toast.LENGTH_LONG).show();
        } else {
            String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Toast.makeText(c, L.t("Installation échouée", "Install failed") + (msg == null ? "" : " : " + msg),
                    Toast.LENGTH_LONG).show();
        }
    }
}
