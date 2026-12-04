package com.tvhome.modern;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Self-update from GitHub Releases.
 *
 * A release is a tag {@code launcher-v<versionName>} carrying two assets:
 * {@code update.json} (versionCode, versionName, apk name, sha256) and
 * {@code tvhome.apk}, signed with the same key as the installed launcher.
 * The app compares versionCode, downloads the APK into its cache, checks the
 * SHA-256, and hands it to PackageInstaller. The system shows the install
 * confirmation; the user must allow "install unknown apps" for Home once.
 *
 * Nothing here runs on its own: Settings calls checkIfStale() when it opens and
 * action() when the update row is confirmed.
 */
final class Updater {

    private static final String TAG = "TvHomeUpdate";
    private static final String REPO = "yassine808/tv-fullteck";
    private static final String TAG_PREFIX = "launcher-v";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases?per_page=20";
    static final String ACTION_COMMIT = "com.tvhome.modern.INSTALL_COMMIT";

    private static final long CHECK_EVERY_MS = 10 * 60 * 1000L;
    private static final int MAX_APK = 32 * 1024 * 1024;

    static final int IDLE = 0, CHECKING = 1, UPTODATE = 2, READY = 3,
            DOWNLOADING = 4, INSTALLING = 5, ERROR = 6;

    static volatile int state = IDLE;
    private static volatile String detail = "";
    private static volatile int progress = -1;
    private static volatile int latestCode;
    private static volatile String latestName = "";
    private static volatile String apkUrl = "";
    private static volatile String sha256 = "";
    private static volatile long lastCheck;

    private static final Handler UI = new Handler(Looper.getMainLooper());

    private Updater() {
    }

    /** "3.2 (5)". */
    static String installedVersion(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return p.versionName + " (" + p.versionCode + ")";
        } catch (Exception e) {
            return "?";
        }
    }

    private static int installedCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    /** The line under "Mise a jour". Kept short: the row value is ellipsized at 560 px. */
    static String status() {
        switch (state) {
            case CHECKING:
                return L.t("Vérification…", "Checking…");
            case UPTODATE:
                return L.t("À jour", "Up to date");
            case READY:
                return L.t(latestName + " disponible", latestName + " available");
            case DOWNLOADING:
                return L.t("Téléchargement ", "Downloading ") + Math.max(progress, 0) + " %";
            case INSTALLING:
                return L.t("Installation…", "Installing…");
            case ERROR:
                return detail;
            default:
                return L.t("OK pour vérifier", "OK to check");
        }
    }

    static void checkIfStale(Context c, Runnable ui) {
        if (state == CHECKING || state == DOWNLOADING || state == INSTALLING) {
            return;
        }
        // a failed check is retried the next time Settings opens
        if (state != IDLE && state != ERROR && System.currentTimeMillis() - lastCheck < CHECK_EVERY_MS) {
            return;
        }
        check(c, ui);
    }

    /** OK on the update row: check, or install what is already known. */
    static void action(Context c, Runnable ui) {
        if (state == READY) {
            if (!canInstall(c)) {
                openUnknownSources(c);
                return;
            }
            install(c, ui);
        } else if (state != CHECKING && state != DOWNLOADING && state != INSTALLING) {
            check(c, ui);
        }
    }

    static boolean canInstall(Context c) {
        return Build.VERSION.SDK_INT < 26 || c.getPackageManager().canRequestPackageInstalls();
    }

    static void openUnknownSources(Context c) {
        Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + c.getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (Exception e) {
            try {
                c.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {
            }
        }
    }

    private static void check(final Context app, final Runnable ui) {
        state = CHECKING;
        detail = "";
        progress = -1;
        post(ui);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!online(app)) {
                        throw new IOException(L.t("Hors ligne", "Offline"));
                    }
                    Release r = fetchLatest();
                    latestCode = r.code;
                    latestName = r.name;
                    apkUrl = r.url;
                    sha256 = r.sha;
                    state = r.code > installedCode(app) ? READY : UPTODATE;
                } catch (Exception e) {
                    state = ERROR;
                    detail = reason(e);
                    Log.w(TAG, "check failed: " + e);
                } finally {
                    lastCheck = System.currentTimeMillis();
                    post(ui);
                }
            }
        }, "tvhome-update-check").start();
    }

    private static void install(final Context app, final Runnable ui) {
        if (apkUrl.isEmpty()) {
            state = ERROR;
            detail = L.t("Aucune adresse de téléchargement", "No download URL");
            post(ui);
            return;
        }
        state = DOWNLOADING;
        progress = 0;
        post(ui);
        new Thread(new Runnable() {
            @Override
            public void run() {
                File part = null;
                try {
                    File dir = new File(app.getCacheDir(), "update");
                    if (!dir.isDirectory() && !dir.mkdirs()) {
                        throw new IOException("cache dir");
                    }
                    part = new File(dir, "tvhome.apk.part");
                    File apk = new File(dir, "tvhome.apk");
                    download(apkUrl, part);
                    if (!sha256.isEmpty() && !sha256(part).equalsIgnoreCase(sha256)) {
                        throw new IOException(L.t("Empreinte incorrecte", "Bad checksum"));
                    }
                    if (apk.exists() && !apk.delete()) {
                        throw new IOException("old apk");
                    }
                    if (!part.renameTo(apk)) {
                        throw new IOException("rename");
                    }
                    part = null;
                    state = INSTALLING;
                    post(ui);
                    commit(app, apk);
                } catch (Exception e) {
                    state = ERROR;
                    detail = reason(e);
                    Log.w(TAG, "install failed: " + e);
                    post(ui);
                } finally {
                    if (part != null) {
                        part.delete();
                    }
                }
            }
        }, "tvhome-update-download").start();
    }

    private static volatile long lastAuto;

    /**
     * Réglages > À propos > Mises à jour automatiques: at most every 6 h while the home is shown,
     * fetch the newest release; if it is newer, download and check it, then let the root helper
     * (power_key.sh, "install") put it in place without a confirmation screen.
     */
    static void auto(final Context app) {
        if (System.currentTimeMillis() - lastAuto < 6 * 3600_000L
                || state == CHECKING || state == DOWNLOADING || state == INSTALLING) {
            return;
        }
        if (!online(app)) {
            return;   // offline: do not spend the 6 h window, try again at the next start
        }
        lastAuto = System.currentTimeMillis();
        new Thread(() -> {
            try {
                Release r = fetchLatest();
                latestCode = r.code;
                latestName = r.name;
                apkUrl = r.url;
                sha256 = r.sha;
                lastCheck = System.currentTimeMillis();
                if (r.code <= installedCode(app)) {
                    state = UPTODATE;
                    return;
                }
                state = READY;
                if (!Bye.serviceAlive(app)) {
                    return;   // no root helper: Réglages offers the usual install
                }
                state = DOWNLOADING;
                File part = new File(app.getFilesDir(), "update.apk.part");
                download(r.url, part);
                if (!r.sha.isEmpty() && !sha256(part).equalsIgnoreCase(r.sha)) {
                    part.delete();
                    throw new IOException("bad checksum");
                }
                File apk = new File(app.getFilesDir(), "update.apk");
                apk.delete();
                if (!part.renameTo(apk)) {
                    throw new IOException("rename");
                }
                apk.setReadable(true, false);
                state = INSTALLING;
                Log.i(TAG, "auto: installing " + r.name);
                Bye.request(app, "install");
            } catch (Exception e) {
                state = ERROR;
                detail = reason(e);
                Log.w(TAG, "auto update failed: " + e);
            }
        }, "tvhome-update-auto").start();
    }

    // ------------------------------------------------------------------ GitHub

    private static final class Release {
        int code;
        String name = "";
        String url = "";
        String sha = "";
    }

    private static Release fetchLatest() throws Exception {
        JSONArray arr = new JSONArray(get(API, 512 * 1024));
        for (int i = 0; i < arr.length(); i++) {
            JSONObject rel = arr.getJSONObject(i);
            if (rel.optBoolean("draft") || rel.optBoolean("prerelease")) {
                continue;
            }
            String tag = rel.optString("tag_name", "");
            if (!tag.startsWith(TAG_PREFIX)) {
                continue;
            }
            Release r = new Release();
            r.name = tag.substring(TAG_PREFIX.length());
            String metaUrl = null;
            JSONArray assets = rel.optJSONArray("assets");
            if (assets != null) {
                for (int j = 0; j < assets.length(); j++) {
                    JSONObject a = assets.getJSONObject(j);
                    String n = a.optString("name", "");
                    if (n.equals("update.json")) {
                        metaUrl = a.optString("browser_download_url", null);
                    } else if (n.equals("tvhome.apk")) {
                        r.url = a.optString("browser_download_url", "");
                    }
                }
            }
            if (r.url.isEmpty()) {
                continue;
            }
            if (metaUrl == null) {
                throw new IOException(L.t("update.json manquant", "update.json missing"));
            }
            JSONObject m = new JSONObject(get(metaUrl, 64 * 1024));
            r.code = m.optInt("versionCode", 0);
            r.name = m.optString("versionName", r.name);
            r.sha = m.optString("sha256", "");
            if (r.code <= 0) {
                throw new IOException(L.t("versionCode absent", "versionCode missing"));
            }
            return r;
        }
        throw new IOException(L.t("Aucune release launcher", "No launcher release"));
    }

    private static String get(String url, int max) throws Exception {
        HttpURLConnection h = open(url);
        try {
            int code = h.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code);
            }
            InputStream in = new BufferedInputStream(h.getInputStream());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n, total = 0;
            try {
                while ((n = in.read(b)) > 0) {
                    total += n;
                    if (total > max) {
                        throw new IOException("response too large");
                    }
                    out.write(b, 0, n);
                }
            } finally {
                in.close();
            }
            return out.toString("UTF-8");
        } finally {
            h.disconnect();
        }
    }

    private static void download(String url, File out) throws Exception {
        HttpURLConnection h = open(url);
        try {
            int code = h.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code);
            }
            int len = h.getContentLength();
            if (len > MAX_APK) {
                throw new IOException("APK too large");
            }
            InputStream in = new BufferedInputStream(h.getInputStream());
            OutputStream os = new BufferedOutputStream(new FileOutputStream(out));
            long total = 0;
            byte[] b = new byte[16384];
            int n;
            try {
                while ((n = in.read(b)) > 0) {
                    total += n;
                    if (total > MAX_APK) {
                        throw new IOException("APK too large");
                    }
                    os.write(b, 0, n);
                    if (len > 0) {
                        progress = (int) (total * 100 / len);
                    }
                }
            } finally {
                os.close();
                in.close();
            }
            if (len > 0 && total != len) {
                throw new IOException("short read");
            }
        } finally {
            h.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setInstanceFollowRedirects(true);
        h.setRequestProperty("User-Agent", "tvhome-updater");
        h.setRequestProperty("Accept", "application/vnd.github+json");
        return h;
    }

    @SuppressWarnings("deprecation")
    private static boolean online(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    private static String reason(Exception e) {
        String m = e.getMessage();
        if (m == null || m.isEmpty()) {
            return L.t("Échec", "Failed");
        }
        if (m.startsWith("HTTP 403")) {
            return L.t("GitHub : limite atteinte", "GitHub: rate limit");
        }
        return m;
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) {
                md.update(b, 0, n);
            }
        } finally {
            in.close();
        }
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest()) {
            sb.append(String.format(Locale.US, "%02x", x));
        }
        return sb.toString();
    }

    // --------------------------------------------------------------- installer

    private static void commit(Context app, File apk) throws Exception {
        PackageInstaller pi = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(app.getPackageName());
        int id = pi.createSession(p);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            long size = apk.length();
            InputStream in = new FileInputStream(apk);
            OutputStream os = s.openWrite("base.apk", 0, size);
            try {
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) {
                    os.write(b, 0, n);
                }
                s.fsync(os);
            } finally {
                os.close();
                in.close();
            }
            Intent i = new Intent(ACTION_COMMIT).setPackage(app.getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) {
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent cb = PendingIntent.getBroadcast(app, id, i, flags);
            s.commit(cb.getIntentSender());
        } finally {
            s.close();
        }
    }

    private static void post(Runnable ui) {
        if (ui != null) {
            UI.post(ui);
        }
    }
}
