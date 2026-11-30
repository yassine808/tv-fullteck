package com.tvhome.modern;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.cvte.tv.api.aidl.EntityInputSource;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The TV's home screen (1920x1080, absolute px), the category standard built at the craft of a
 * console home: a featured area about whatever is focused, then two rows always on screen:
 * "Récents" (installed apps, last used first, 16:9 banners) and "Entrées et fonctions" (HDMI
 * inputs with live signal, screen sharing, network, Réglages, language, TV settings). Focus is
 * handled here, not by the Android focus system, so every move is one smooth, interruptible
 * animation with a sound. Labels follow Réglages > Langue (see {@link L}).
 */
public class HomeActivity extends Activity implements Choreographer.FrameCallback {

    private static final int W = 1920;
    /** setprop debug.tvhome.flags N: 1 = freeze background, 2 = no focus ring, 4 = no tile redraws, 8 = hide background. */
    static final int DBG = sysInt("debug.tvhome.flags");

    static int sysInt(String k) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return (Integer) sp.getMethod("getInt", String.class, int.class).invoke(null, k, 0);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static final int ANCHOR = 120, GAP = 26;
    private static final int APP_FW = 400, APP_FH = 225, APP_IW = 304;   // app tile: focused 16:9, idle width
    private static final int SYS_FW = 300, SYS_FH = 169, SYS_IW = 248;   // feature tile
    private static final int APPS_Y = 540, SYS_Y = 836;                  // row tops
    private static final int HERO_Y = 196;
    private static final int[] HDMI_IDS = {9, 10, 11};   // CVTE ids for HDMI 1..3 (see TvApi)

    private static final String[] FAVOURITES = {
            "com.google.android.youtube.tv", "com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta",
            "org.smarttube.stable", "com.stremio.one", "com.spotify.tv.android", "com.android.vending"};
    private static final String[] HIDDEN = {
            "com.tvhome.modern", "com.spocky.projengmenu", "com.cvte.tv.launcher.haumea", "com.halah.homebridge",
            "com.android.inputmethod.latin", "com.android.tv.settings", "com.android.settings"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Sfx sfx = new Sfx();
    private FrameLayout root;
    private AuroraView aurora;
    private TextView heroTitle, heroSub, homeTitle, nowLine, appsLabel, sysLabel;
    private StatusView status;
    private ActionView actionBtn;
    private ParticleView particles;
    private HintView hints;

    private final List<Tile> apps = new ArrayList<>();
    private final List<Tile> sys = new ArrayList<>();
    private final Tile[] hdmi = new Tile[3];
    private Tile netTile;
    private final int[] sel = {0, 0};
    private int zone = 0;
    private final float[] rowAlpha = {1f, .62f};
    private final float[] scroll = {0f, 0f};
    private boolean ticking;
    private long lastNanos;
    private boolean introDone;
    private Tile heroTile;
    private Usage.Playing playing;
    private int langLoaded = -1;

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        langLoaded = Prefs.get(this, Prefs.LANG);
        root = new FrameLayout(this);
        root.setClipChildren(false);
        aurora = new AuroraView(this);
        root.addView(aurora, new FrameLayout.LayoutParams(-1, -1));
        if ((DBG & 8) != 0) {
            aurora.setVisibility(View.GONE);
        }

        particles = new ParticleView(this);
        root.addView(particles, new FrameLayout.LayoutParams(-1, -1));

        homeTitle = text(34, 0xFFFFFFFF, "sans-serif-medium", 0);
        homeTitle.setText(L.t("Accueil", "Home"));
        place(homeTitle, ANCHOR, 62, 400, 48);
        nowLine = text(26, 0xFFF2C66A, "sans-serif", 0);
        place(nowLine, ANCHOR + 260, 70, 900, 40);
        status = new StatusView(this);
        root.addView(status);
        place(status, W - 120 - 900, 44, 900, 90);

        heroTitle = text(76, 0xFFFFFFFF, "sans-serif-light", -.02f);
        place(heroTitle, ANCHOR - 4, HERO_Y, 1500, 96);
        heroSub = text(26, 0xB3F4F6FA, "sans-serif", .04f);
        place(heroSub, ANCHOR, HERO_Y + 104, 1500, 40);
        actionBtn = new ActionView(this);
        root.addView(actionBtn);
        place(actionBtn, ANCHOR, HERO_Y + 160, 900, 76);

        appsLabel = text(28, 0xCCF4F6FA, "sans-serif-medium", 0);
        appsLabel.setText(L.t("Récents", "Recent"));
        place(appsLabel, ANCHOR, APPS_Y - 48, 900, 40);
        sysLabel = text(28, 0xCCF4F6FA, "sans-serif-medium", 0);
        sysLabel.setText(L.t("Entrées et fonctions", "Inputs and features"));
        place(sysLabel, ANCHOR, SYS_Y - 48, 900, 40);

        hints = new HintView(this);
        root.addView(hints);
        place(hints, ANCHOR, 1028, 1700, 40);

        buildSystemRow();
        setContentView(root);
        for (View v : new View[]{homeTitle, nowLine, status, heroTitle, heroSub, actionBtn, appsLabel, sysLabel, hints}) {
            v.setAlpha(0f);
            v.animate().alpha(1f).setStartDelay(150).setDuration(900).start();
        }

        sfx.init(this);
        loadApps();
        TvApi.connect(this, inputsReady);

        IntentFilter pf = new IntentFilter();
        pf.addAction(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addDataScheme("package");
        registerReceiver(packages, pf);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Prefs.get(this, Prefs.LANG) != langLoaded) {
            recreate();   // every label is built in onCreate
            return;
        }
        applyPrefs();
        handler.post(nowPlayingTick);
        if ((DBG & 1) == 0) {
            aurora.start();
        }
        startNetwork();
        updateClock();
        TvApi.connect(this, inputsReady);
        kick();
    }

    @Override
    protected void onPause() {
        super.onPause();
        aurora.stop();
        particles.stop();
        stopNetwork();
        handler.removeCallbacks(clockTick);
        handler.removeCallbacks(nowPlayingTick);
    }

    /** What is playing, refreshed every 4 s while the home is visible. */
    private final Runnable nowPlayingTick = new Runnable() {
        @Override
        public void run() {
            Usage.Playing np = Usage.nowPlaying(HomeActivity.this);
            boolean changed = (np == null) != (playing == null)
                    || (np != null && !(String.valueOf(np.pkg) + np.title).equals(String.valueOf(playing.pkg) + playing.title));
            playing = np;
            if (changed) {
                showNowPlaying();
                if (heroTile != null) {
                    applyHero(heroTile);
                }
            }
            handler.postDelayed(this, 4000);
        }
    };

    private String appLabel(String pkg) {
        for (Tile t : apps) {
            if (t.pkg != null && t.pkg.equals(pkg)) {
                return t.title;
            }
        }
        return null;
    }

    private void showNowPlaying() {
        String app = playing != null && playing.pkg != null ? appLabel(playing.pkg) : null;
        if (app == null) {
            nowLine.setText("");   // "something plays" with no name helps nobody: say nothing
            return;
        }
        StringBuilder b = new StringBuilder(L.t("En cours", "Now playing"));
        if (app != null) {
            b.append("  ·  ").append(app);
        }
        if (playing.title != null && !playing.title.isEmpty()) {
            b.append("  ·  ").append(playing.title);
            if (playing.artist != null && !playing.artist.isEmpty()) {
                b.append(" - ").append(playing.artist);
            }
        }
        nowLine.setText(b.toString());
    }

    /** Re-reads Settings: they may have changed while the settings screen was open. */
    private void applyPrefs() {
        sfx.configure(Prefs.on(this, Prefs.SFX), Prefs.get(this, Prefs.SFX_LEVEL), Prefs.on(this, Prefs.SFX_INTRO));
        aurora.motion = Prefs.on(this, Prefs.MOTION);
        aurora.artEnabled = Prefs.on(this, Prefs.ART);
        if (Prefs.on(this, Prefs.PARTICLES) && (DBG & 8) == 0) {
            particles.setVisibility(View.VISIBLE);
            particles.start();
        } else {
            particles.stop();
            particles.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // HOME pressed while already home: glide back to the first app.
        if (zone != 0 || sel[0] != 0) {
            zone = 0;
            sel[0] = 0;
            focusChanged(false);
        }
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(packages);
        } catch (Exception ignored) {
        }
        TvApi.drop(inputsReady);
        sfx.release();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- building

    private TextView text(float px, int color, String face, float tracking) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(face, Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setLetterSpacing(tracking);
        t.setShadowLayer(22, 0, 2, 0x66000000);
        root.addView(t);
        return t;
    }

    private void place(View v, int x, int y, int w, int h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.leftMargin = x;
        lp.topMargin = y;
        lp.gravity = Gravity.TOP | Gravity.START;
        v.setLayoutParams(lp);
    }

    private void addTile(Tile t, int index, int y) {
        root.addView(t, new FrameLayout.LayoutParams(t.fw, t.fh, Gravity.TOP | Gravity.START));
        t.setTranslationY(y);
        t.setAlpha(0f);
        t.setTag(SystemClock.uptimeMillis() + 260 + index * 45L);   // appear time: cascade
    }

    private Tile feature(String title, String sub, int glyph, int tint, String kind) {
        Tile t = Tile.system(this, SYS_FW, SYS_FH, title, sub, glyph, tint);
        t.kind = kind;
        t.verb = L.t("Ouvrir", "Open");
        sys.add(t);
        return t;
    }

    private void openSettings(String section) {
        Intent i = new Intent(this, SettingsActivity.class);
        if (section != null) {
            i.putExtra("section", section);
        }
        startActivity(i);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void buildSystemRow() {
        int[] tints = {0xFF4B5BD6, 0xFF6A4BD6, 0xFF8A4BC8};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Tile t = feature("HDMI " + (i + 1), "…", Glyphs.HDMI, tints[i], L.t("Entrée HDMI", "HDMI input"));
            t.action = () -> openInput(idx);
            t.verb = L.t("Afficher", "Show");
            hdmiInfo(t, i, "…");
            hdmi[i] = t;
        }
        Tile share = feature(L.t("Partage d'écran", "Screen sharing"), L.t("Téléphone, PC", "Phone, PC"),
                Glyphs.SHARE, 0xFF2E9C9A, L.t("Partage d'écran sans fil", "Wireless screen sharing"));
        share.action = () -> start("com.maxhub.screenshare.server.tv",
                "com.maxhub.screenshare.server.ui.TVMainActivity", null);
        netTile = feature(L.t("Réseau", "Network"), "…", Glyphs.GLOBE, 0xFF2F7FD0, L.t("Connexion", "Connection"));
        netTile.action = () -> start("com.cvte.settings", "com.cvte.settings.Settings$NetworkSettings",
                "android.settings.NETWORK_SETTINGS");
        Tile prefs = feature(L.t("Réglages", "Settings"), L.t("Accueil, veille, sons", "Home, idle, sounds"),
                Glyphs.SLIDERS, 0xFF3A6FD8, L.t("Réglages de l'accueil", "Home settings"));
        prefs.action = () -> openSettings(null);
        Tile lang = feature(L.t("Langue", "Language"), L.NAMES[L.en() ? 1 : 0], Glyphs.LANG, 0xFF4E7FA8,
                L.t("Langue de l'accueil", "Home language"));
        lang.action = () -> openSettings("lang");
        Tile set = feature(L.t("Téléviseur", "TV settings"), L.t("Image, son, sources", "Picture, sound, sources"),
                Glyphs.GEAR, 0xFF5D6B82, L.t("Paramètres du téléviseur", "TV settings"));
        set.action = () -> start("com.cvte.settings", "com.cvte.settings.Settings", "android.settings.SETTINGS");
        for (int i = 0; i < sys.size(); i++) {
            addTile(sys.get(i), i, SYS_Y);
        }
    }

    private static void hdmiInfo(Tile t, int i, String signal) {
        t.info = new String[]{"SIGNAL", signal, "SOURCE", "HDMI " + (i + 1), "TOUCHE", "OK pour afficher"};
    }

    // ---------------------------------------------------------------- apps

    private static final class AppInfo {
        String label, pkg, category, version, updated;
        Bitmap art, hero;
        int tint;
    }

    private void loadApps() {
        new Thread(() -> {
            final List<AppInfo> list = queryApps();
            handler.post(() -> showApps(list));
        }, "apps").start();
    }

    private List<AppInfo> queryApps() {
        PackageManager pm = getPackageManager();
        Map<String, ResolveInfo> byPkg = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String p = ri.activityInfo.packageName;
                if (!byPkg.containsKey(p) && !Arrays.asList(HIDDEN).contains(p)
                        && !p.startsWith("com.local.hdmi")) {   // HDMI shortcut apps: the system tab has these
                    byPkg.put(p, ri);
                }
            }
        }
        SimpleDateFormat df = new SimpleDateFormat("d MMM yyyy", Locale.FRENCH);
        List<AppInfo> out = new ArrayList<>();
        for (ResolveInfo ri : byPkg.values()) {
            AppInfo a = new AppInfo();
            a.pkg = ri.activityInfo.packageName;
            a.label = String.valueOf(ri.loadLabel(pm));
            Drawable ban = null;
            try {
                ban = ri.activityInfo.loadBanner(pm);
                if (ban == null) {
                    ban = pm.getApplicationBanner(a.pkg);
                }
            } catch (Exception ignored) {
            }
            Bitmap src;
            if (ban != null) {
                src = render(ban, APP_FW, APP_FH);   // the tile's focused size: sampled 1:1
                a.tint = dominant(src);
                a.art = src;
            } else {
                Bitmap icon = render(ri.loadIcon(pm), 192, 192);
                a.tint = dominant(icon);
                a.art = composeIconWide(icon, a.tint, APP_FW, APP_FH);
                src = a.art;
            }
            a.hero = blur(src);
            a.category = category(ri.activityInfo.applicationInfo);
            try {
                PackageInfo pi = pm.getPackageInfo(a.pkg, 0);
                String v = pi.versionName == null ? "—" : pi.versionName.trim();
                int sp = v.indexOf(' ');
                v = sp > 0 ? v.substring(0, sp) : v;   // "33.9.15-23 [8] [PR] ..." -> "33.9.15-23"
                a.version = v.length() > 16 ? v.substring(0, 16) + "…" : v;
                // system apps report the epoch until their first update
                a.updated = pi.lastUpdateTime < 946684800000L ? L.t("Préinstallée", "Preinstalled") : df.format(new Date(pi.lastUpdateTime));
            } catch (Exception e) {
                a.version = "—";
                a.updated = "—";
            }
            out.add(a);
        }
        final List<String> fav = Arrays.asList(FAVOURITES);
        final Map<String, Long> used = Usage.lastUsed(this);
        Collections.sort(out, new Comparator<AppInfo>() {
            @Override
            public int compare(AppInfo x, AppInfo y) {
                // last used first; never-used apps after them, favourites first, then A to Z
                Long ux = used.get(x.pkg), uy = used.get(y.pkg);
                if (ux != null || uy != null) {
                    if (ux == null) return 1;
                    if (uy == null) return -1;
                    if (!ux.equals(uy)) return uy > ux ? 1 : -1;
                }
                int fx = fav.indexOf(x.pkg), fy = fav.indexOf(y.pkg);
                fx = fx < 0 ? 99 : fx;
                fy = fy < 0 ? 99 : fy;
                return fx != fy ? fx - fy : x.label.compareToIgnoreCase(y.label);
            }
        });
        return out;
    }

    private void showApps(List<AppInfo> list) {
        String keep = sel[0] < apps.size() ? apps.get(sel[0]).pkg : null;
        boolean first = apps.isEmpty();
        for (Tile t : apps) {
            root.removeView(t);
        }
        apps.clear();
        int index = 0;
        for (AppInfo a : list) {
            Tile t = Tile.app(this, APP_FW, APP_FH, a.label, a.pkg, a.art, a.hero, a.tint);
            t.kind = a.category;
            t.verb = L.t("Ouvrir", "Open");
            t.info = new String[]{"VERSION", a.version, "MISE À JOUR", a.updated};
            final String pkg = a.pkg;
            t.action = () -> launch(pkg);
            addTile(t, first ? index : 0, APPS_Y);
            if (pkg.equals(keep)) {
                sel[0] = index;
            }
            apps.add(t);
            index++;
        }
        sel[0] = Math.min(sel[0], Math.max(0, apps.size() - 1));
        heroTile = null;
        if (first) {
            scroll[0] = target(0);
            focusChanged(false);
            sfx.play(Sfx.INTRO);
        } else {
            focusChanged(false);
        }
    }

    private static Bitmap render(Drawable d, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, w, h);
        d.draw(c);
        return b;
    }

    /**
     * Square tile art from a 16:9 banner: the banner itself, full width and centred, over a
     * heavily blurred, stretched copy of itself — so its own colours run to the top and bottom
     * edges instead of a letterbox.
     */
    static Bitmap composeBanner(Bitmap ban, int size) {
        int s2 = size * 2;
        Bitmap out = Bitmap.createBitmap(s2, s2, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        int bh = s2 * ban.getHeight() / ban.getWidth();
        int top = (s2 - bh) / 2;
        // 1) a soft copy, edge-clamped: the banner's own top and bottom colours run to the edges
        Bitmap soft = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(ban, 40, 22, true), s2, bh, true);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        // 0) the banner's average colour, opaque: transparent banner corners show this, not grey
        int avg = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(ban, 8, 4, true), 1, 1, true).getPixel(0, 0);
        c.drawColor(Color.alpha(avg) < 40 ? 0xFF1A1F2E : (avg | 0xFF000000));
        android.graphics.BitmapShader bs = new android.graphics.BitmapShader(soft,
                Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setTranslate(0, top);
        bs.setLocalMatrix(m);
        p.setShader(bs);
        c.drawRect(0, 0, s2, s2, p);
        p.setShader(null);
        // 2) the crisp banner, its top and bottom 10 % feathered into the soft copy
        Bitmap crisp = Bitmap.createBitmap(s2, bh, Bitmap.Config.ARGB_8888);
        Canvas cc = new Canvas(crisp);
        cc.drawBitmap(ban, null, new Rect(0, 0, s2, bh), p);
        Paint mask = new Paint();
        mask.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
        mask.setShader(new LinearGradient(0, 0, 0, bh, new int[]{0, 0xFF000000, 0xFF000000, 0},
                new float[]{0f, .1f, .9f, 1f}, Shader.TileMode.CLAMP));
        cc.drawRect(0, 0, s2, bh, mask);
        c.drawBitmap(crisp, 0, top, p);
        // 3) a whisper of depth towards the bottom
        Paint sh = new Paint();
        sh.setShader(new LinearGradient(0, s2 * .55f, 0, s2, 0x00000000, 0x38000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, s2, s2, sh);
        return out;
    }

    /** 16:9 tile art for an app with no banner: its icon centred on a lit card of its own colour. */
    static Bitmap composeIconWide(Bitmap icon, int tint, int w, int h) {
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float[] hsv = new float[3];
        Color.colorToHSV(tint, hsv);
        int hi = Color.HSVToColor(new float[]{hsv[0], Math.min(hsv[1], .6f), .55f});
        int lo = Color.HSVToColor(new float[]{(hsv[0] + 20) % 360, Math.min(hsv[1], .7f), .2f});
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w * .5f, h, hi, lo, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * .5f, h * .45f, h * .9f, 0x38FFFFFF, 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        float is = h * .56f;
        c.drawBitmap(icon, null, new RectF((w - is) / 2f, (h - is) / 2f, (w + is) / 2f, (h + is) / 2f), p);
        return out;
    }

    /** Square tile art for an app with no banner: its icon on a lit card of its own colour. */
    static Bitmap composeIcon(Bitmap icon, int tint, int size) {
        int s2 = size * 2;
        Bitmap out = Bitmap.createBitmap(s2, s2, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float[] hsv = new float[3];
        Color.colorToHSV(tint, hsv);
        int hi = Color.HSVToColor(new float[]{hsv[0], Math.min(hsv[1], .6f), .62f});
        int lo = Color.HSVToColor(new float[]{(hsv[0] + 20) % 360, Math.min(hsv[1], .7f), .2f});
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, s2 * .4f, s2, hi, lo, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, s2, s2, p);
        p.setShader(new RadialGradient(s2 * .5f, s2 * .44f, s2 * .5f, 0x40FFFFFF, 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, s2, s2, p);
        p.setShader(null);
        float is = s2 * .52f;
        c.drawBitmap(icon, null, new RectF((s2 - is) / 2f, (s2 - is) / 2f, (s2 + is) / 2f, (s2 + is) / 2f), p);
        return out;
    }

    /** Tiny soft copy for the full-screen backdrop; the renderer stretches it with filtering. */
    static Bitmap blur(Bitmap src) {
        Bitmap a = Bitmap.createScaledBitmap(src, 24, 14, true);
        Bitmap b = Bitmap.createScaledBitmap(a, 8, 5, true);
        Bitmap c = Bitmap.createScaledBitmap(b, 24, 14, true);
        return Bitmap.createScaledBitmap(c, 64, 36, true);
    }

    /** Most vivid colour of the artwork, weighted by saturation, for re-tinting the screen. */
    private static int dominant(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 24, 14, true);
        double r = 0, g = 0, bl = 0, wsum = 0;
        float[] hsv = new float[3];
        for (int y = 0; y < s.getHeight(); y++) {
            for (int x = 0; x < s.getWidth(); x++) {
                int c = s.getPixel(x, y);
                if (Color.alpha(c) < 128) {
                    continue;
                }
                Color.colorToHSV(c, hsv);
                double w = hsv[1] * hsv[1] * hsv[2] + .01;
                r += Color.red(c) * w;
                g += Color.green(c) * w;
                bl += Color.blue(c) * w;
                wsum += w;
            }
        }
        if (wsum <= 0) {
            return 0xFF3A4E8C;
        }
        int c = Color.rgb((int) (r / wsum), (int) (g / wsum), (int) (bl / wsum));
        Color.colorToHSV(c, hsv);
        if (hsv[1] < .18f) {
            return 0xFF3A4E8C;   // grey artwork → house indigo
        }
        hsv[1] = Math.min(.8f, Math.max(.45f, hsv[1]));
        hsv[2] = .78f;
        return Color.HSVToColor(hsv);
    }

    private static String category(ApplicationInfo ai) {
        if (Build.VERSION.SDK_INT < 26 || ai == null) {
            return L.t("Application", "App");
        }
        switch (ai.category) {
            case ApplicationInfo.CATEGORY_GAME: return L.t("Jeu", "Game");
            case ApplicationInfo.CATEGORY_AUDIO: return L.t("Musique et audio", "Music and audio");
            case ApplicationInfo.CATEGORY_VIDEO: return L.t("Vidéo", "Video");
            case ApplicationInfo.CATEGORY_IMAGE: return L.t("Photos", "Photos");
            case ApplicationInfo.CATEGORY_SOCIAL: return L.t("Social", "Social");
            case ApplicationInfo.CATEGORY_NEWS: return L.t("Actualités", "News");
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: return L.t("Outils", "Tools");
            default: return L.t("Application", "App");
        }
    }

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            loadApps();
        }
    };

    // ---------------------------------------------------------------- input

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean nav = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_BUTTON_A
                || k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_INFO || k == KeyEvent.KEYCODE_BACK;
        if (!nav) {
            return super.dispatchKeyEvent(e);
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            onKey(k, e.getRepeatCount());
        }
        return true;
    }

    private void onKey(int k, int repeat) {
        List<Tile> row = zone == 0 ? apps : sys;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                int n = sel[zone] + d;
                if (n < 0 || n >= row.size()) {
                    if (repeat == 0) {
                        sfx.play(Sfx.BUMP);
                    }
                    return;
                }
                sel[zone] = n;
                particles.nudge(d);
                sfx.play(Sfx.MOVE);
                focusChanged(true);
                return;
            }
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int z = k == KeyEvent.KEYCODE_DPAD_UP ? 0 : 1;
                if (z == zone || (z == 0 && apps.isEmpty())) {
                    if (repeat == 0) {
                        sfx.play(Sfx.BUMP);
                    }
                    return;
                }
                zone = z;
                sfx.play(Sfx.ROW);
                focusChanged(true);
                return;
            }
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
                if (zone == 0 && !apps.isEmpty() && repeat == 0) {
                    sfx.play(Sfx.SELECT);
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + apps.get(sel[0]).pkg));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(i);
                    } catch (Exception ignored) {
                    }
                }
                return;
            case KeyEvent.KEYCODE_BACK:
                if (repeat == 0 && (zone != 0 || sel[0] != 0)) {
                    zone = 0;
                    sel[0] = 0;
                    sfx.play(Sfx.BACK);
                    focusChanged(true);
                }
                return;
            default:   // OK
                if (repeat != 0 || row.isEmpty()) {
                    return;
                }
                final Tile t = row.get(sel[zone]);
                t.press();
                actionBtn.press();
                sfx.play(Sfx.SELECT);
                kick();
                handler.postDelayed(() -> {
                    if (t.action != null) {
                        t.action.run();
                    }
                }, 170);
        }
    }

    private Tile current() {
        if (zone == 0) {
            return apps.isEmpty() ? null : apps.get(sel[0]);
        }
        return sys.get(sel[1]);
    }

    private void focusChanged(boolean animate) {
        Tile cur = current();
        if (cur == null) {
            return;
        }
        if (animate) {
            cur.shine();
        }
        aurora.setTint(cur.tint, !animate && !introDone);
        aurora.setArt(cur.hero);
        particles.setTint(cur.tint);
        if (cur != heroTile) {
            heroTile = cur;
            swapHero(cur, animate);
        }
        hints.setZone(zone);
        kick();
    }

    private void applyHero(Tile t) {
        heroTitle.setText(t.title);
        boolean isPlaying = playing != null && t.pkg != null && t.pkg.equals(playing.pkg);
        String sub;
        if (isPlaying) {
            sub = L.t("En cours", "Playing");
            if (playing.title != null && !playing.title.isEmpty()) {
                sub += "   ·   " + playing.title;
            }
        } else if (t.pkg == null) {
            sub = t.getSub() != null ? t.kind + "   ·   " + t.getSub() : t.kind;
        } else {
            sub = t.info.length > 1 && !"—".equals(t.info[1]) ? t.kind + "   ·   version " + t.info[1] : t.kind;
        }
        heroSub.setText(sub.toUpperCase(L.locale()));
        actionBtn.set(isPlaying ? L.t("Reprendre", "Resume") : t.verb, t.pkg != null);
    }

    /** Live data changed under the focused tile (HDMI signal, IP): update without a transition. */
    private void refreshHero(Tile t) {
        if (t == heroTile) {
            applyHero(t);
        }
    }

    private void swapHero(final Tile t, boolean animate) {
        final View[] vs = {heroTitle, heroSub, actionBtn};
        if (!animate) {
            applyHero(t);
            return;
        }
        for (int i = 0; i < vs.length; i++) {
            final View v = vs[i];
            final boolean last = i == vs.length - 1;
            final long stagger = i * 30L;
            v.animate().cancel();
            v.animate().alpha(0f).translationX(-16).setStartDelay(0).setDuration(110).withEndAction(() -> {
                if (last || v == heroTitle) {
                    applyHero(heroTile);
                }
                v.setTranslationX(22);
                v.animate().alpha(1f).translationX(0).setStartDelay(stagger).setDuration(380)
                        .setInterpolator(new DecelerateInterpolator(2.2f)).start();
            }).start();
        }
    }

    // ---------------------------------------------------------------- motion

    private float target(int r) {
        return sel[r] * (float) ((r == 0 ? APP_IW : SYS_IW) + GAP);
    }

    private void kick() {
        if (!ticking) {
            ticking = true;
            lastNanos = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    @Override
    public void doFrame(long nanos) {
        float dt = lastNanos == 0 ? 1 / 60f : Math.min(.05f, (nanos - lastNanos) / 1e9f);
        lastNanos = nanos;
        float kf = 1f - (float) Math.exp(-dt / .085f);
        float ks = 1f - (float) Math.exp(-dt / .13f);
        boolean moving = false;
        long now = SystemClock.uptimeMillis();

        for (int r = 0; r < 2; r++) {
            float ta = zone == r ? 1f : .62f;   // both rows stay on screen; the other one rests dimmed
            float d = ta - rowAlpha[r];
            rowAlpha[r] = Math.abs(d) < .002f ? ta : rowAlpha[r] + d * ks;
            moving |= rowAlpha[r] != ta;
            float ts = target(r);
            scroll[r] = Math.abs(ts - scroll[r]) < .3f ? ts : scroll[r] + (ts - scroll[r]) * ks;
            moving |= scroll[r] != ts;
        }

        boolean appearing = false;
        for (int r = 0; r < 2; r++) {
            List<Tile> row = r == 0 ? apps : sys;
            float x = ANCHOR - scroll[r];
            float iw = r == 0 ? APP_IW : SYS_IW;
            int rowY = r == 0 ? APPS_Y : SYS_Y;
            for (int i = 0; i < row.size(); i++) {
                Tile t = row.get(i);
                float tf = i == sel[r] ? 1f : 0f;
                float tr = (i == sel[r] && zone == r) ? 1f : 0f;
                float of = t.f, or = t.ring;
                t.f = Math.abs(tf - t.f) < .002f ? tf : t.f + (tf - t.f) * kf;
                t.ring = Math.abs(tr - t.ring) < .004f ? tr : t.ring + (tr - t.ring) * kf;
                moving |= t.f != tf || t.ring != tr || t.animating();
                float w = iw + (t.fw - iw) * t.f;
                float s = (w / t.fw) * t.pressScale();
                t.setScaleX(s);
                t.setScaleY(s);
                // keep a pressed tile centred while it dips
                t.setTranslationX(x + w * (1 - t.pressScale()) / 2f);
                long at = t.getTag() instanceof Long ? (Long) t.getTag() : 0L;
                float a = Math.max(0f, Math.min(1f, (now - at) / 480f));
                float e = 1f - (1f - a) * (1f - a) * (1f - a);
                if (a < 1f) {
                    appearing = true;
                }
                t.setTranslationY(rowY + (1f - e) * 40f);
                float past = i < sel[r] ? .22f : 1f;   // tiles that scrolled past the anchor
                float va = e * past * rowAlpha[r];
                t.setAlpha(va);
                t.setVisibility(va < .004f ? View.INVISIBLE : View.VISIBLE);
                if (of != t.f || or != t.ring) {
                    if ((DBG & 4) == 0) {
                        t.invalidate();
                    }
                }
                x += w + GAP;
            }
        }
        if (!appearing && !introDone && !apps.isEmpty()) {
            introDone = true;
        }
        if (moving || appearing) {
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            ticking = false;
        }
    }

    // ---------------------------------------------------------------- actions

    private void launch(String pkg) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) {
            i = pm.getLaunchIntentForPackage(pkg);
        }
        if (i == null) {
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        } catch (Exception ignored) {
        }
    }

    private void openInput(int index) {
        TvApi.setInputSource(HDMI_IDS[index]);
        start("com.cvte.tv.setting", "com.cvte.tv.setting.TvSettingActivity", null);
    }

    private void start(String pkg, String cls, String action) {
        try {
            Intent i = new Intent();
            if (action != null) {
                i.setAction(action);
            }
            i.setComponent(new ComponentName(pkg, cls));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) {
        }
        try {
            Intent l = getPackageManager().getLaunchIntentForPackage(pkg);
            if (l != null) {
                l.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(l);
            }
        } catch (Throwable ignored) {
        }
    }

    private final Runnable inputsReady = this::refreshInputs;

    private void refreshInputs() {
        List<EntityInputSource> list = TvApi.listSources();
        if (list == null) {
            return;
        }
        Map<Integer, EntityInputSource> byId = new HashMap<>();
        for (EntityInputSource s : list) {
            byId.put(s.id, s);
        }
        for (int i = 0; i < 3; i++) {
            EntityInputSource s = byId.get(HDMI_IDS[i]);
            if (s != null) {
                String sig = s.isConnected() ? L.t("Signal détecté", "Signal") : L.t("Aucun signal", "No signal");
                hdmi[i].live = s.isConnected();
                hdmi[i].setSub(sig);
                hdmiInfo(hdmi[i], i, sig);
                refreshHero(hdmi[i]);
            }
        }
    }

    // ---------------------------------------------------------------- clock & network

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            updateClock();
        }
    };

    private void updateClock() {
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        String date = new SimpleDateFormat("EEEE d MMMM", L.locale()).format(new Date());
        status.setClock(Prefs.clock(this, now), Prefs.on(this, Prefs.SHOW_DATE) ? date : "");
        handler.removeCallbacks(clockTick);
        handler.postDelayed(clockTick, 60000 - System.currentTimeMillis() % 60000 + 50);
    }

    private ConnectivityManager.NetworkCallback netCb;

    private void startNetwork() {
        final ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        publishNet(cm.getNetworkCapabilities(cm.getActiveNetwork()), cm.getLinkProperties(cm.getActiveNetwork()));
        if (netCb != null) {
            return;
        }
        ConnectivityManager.NetworkCallback cb;
        if (Build.VERSION.SDK_INT >= 31) {
            cb = new ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
                @Override
                public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
                    post(c, cm.getLinkProperties(n));
                }

                @Override
                public void onLost(Network n) {
                    post(null, null);
                }
            };
        } else {
            cb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
                    post(c, cm.getLinkProperties(n));
                }

                @Override
                public void onLost(Network n) {
                    post(null, null);
                }
            };
        }
        try {
            cm.registerDefaultNetworkCallback(cb);
            netCb = cb;
        } catch (Exception ignored) {
        }
    }

    private void post(final NetworkCapabilities c, final LinkProperties lp) {
        handler.post(() -> publishNet(c, lp));
    }

    private void stopNetwork() {
        if (netCb != null) {
            try {
                ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(netCb);
            } catch (Exception ignored) {
            }
            netCb = null;
        }
    }

    private void publishNet(NetworkCapabilities c, LinkProperties lp) {
        int state = Glyphs.NET_OFFLINE;
        String name = "Hors ligne";
        if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            state = Glyphs.NET_ETHERNET;
            name = "Ethernet";
        } else if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            int rssi = c.getSignalStrength();
            state = rssi > -58 ? 4 : rssi > -67 ? 3 : rssi > -76 ? 2 : 1;
            name = "Wi-Fi";
            if (Build.VERSION.SDK_INT >= 29 && c.getTransportInfo() instanceof WifiInfo) {
                String ssid = ((WifiInfo) c.getTransportInfo()).getSSID();
                if (ssid != null && !ssid.contains("unknown ssid") && ssid.length() > 2) {
                    name = ssid.replace("\"", "");
                }
            }
        }
        boolean online = c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        if (c != null && !online) {
            name += " · sans Internet";
        }
        status.setNet(state, name);
        String ip = null;
        if (lp != null) {
            for (LinkAddress la : lp.getLinkAddresses()) {
                String h = la.getAddress().getHostAddress();
                if (h != null && h.indexOf(':') < 0) {
                    ip = h;
                }
            }
        }
        netTile.setSub(state == Glyphs.NET_OFFLINE ? "Non connecté" : (ip != null ? ip : name));
        netTile.info = new String[]{"ÉTAT", state == Glyphs.NET_OFFLINE ? "Hors ligne" : online ? "Connecté à Internet" : "Sans Internet",
                state == Glyphs.NET_ETHERNET ? "CÂBLE" : "WI-FI", name, "ADRESSE IP", ip != null ? ip : "—"};
        refreshHero(netTile);
    }

    // ---------------------------------------------------------------- small painted views

    /** Top-right: network icon + name, a hairline, then the clock with the date under it. */
    static final class StatusView extends View {
        private final TextPaint clock = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private final TextPaint small = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private String time = "", date = "", net = "";
        private int state = Glyphs.NET_OFFLINE;

        StatusView(Context c) {
            super(c);
            clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            clock.setTextSize(52);
            clock.setColor(0xFFF4F6FA);
            clock.setShadowLayer(16, 0, 2, 0x55000000);
            small.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            small.setTextSize(23);
            small.setColor(0xA6F4F6FA);
        }

        void setClock(String t, String d) {
            time = t;
            date = d.isEmpty() ? "" : d.substring(0, 1).toUpperCase(Locale.FRENCH) + d.substring(1);
            invalidate();
        }

        void setNet(int s, String n) {
            state = s;
            net = n;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float right = getWidth();
            boolean hasDate = !date.isEmpty();
            float base = hasDate ? 48 : 58;
            float tw = clock.measureText(time);
            c.drawText(time, right - tw, base, clock);
            float dw = hasDate ? small.measureText(date) : 0;
            if (hasDate) {
                c.drawText(date, right - dw, 82, small);
            }
            float x = right - Math.max(tw, dw) - 30;
            float nw = small.measureText(net);
            c.drawText(net, x - nw, base - 8, small);
            Glyphs.drawNet(c, state, x - nw - 28, base - 16, 32, 0xFFF4F6FA, 0x40F4F6FA);
        }
    }

    /** The hero's primary button (white pill) and, for apps, a round "more" button. */
    static final class ActionView extends View {
        private final TextPaint p = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private String verb = "";
        private boolean more;

        ActionView(Context c) {
            super(c);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextSize(28);
            setPivotX(0);
            setPivotY(38);
        }

        void set(String v, boolean m) {
            verb = v;
            more = m;
            invalidate();
        }

        void press() {
            animate().cancel();
            animate().scaleX(.95f).scaleY(.95f).setDuration(90).withEndAction(() ->
                    animate().scaleX(1f).scaleY(1f).setDuration(240)
                            .setInterpolator(new DecelerateInterpolator(2f)).start()).start();
        }

        @Override
        protected void onDraw(Canvas c) {
            float tw = p.measureText(verb);
            float bw = 30 + 34 + 16 + tw + 40;
            r.set(4, 6, 4 + bw, 70);
            f.setStyle(Paint.Style.FILL);
            f.setShadowLayer(20, 0, 6, 0x55000000);
            f.setColor(0xFFF7F8FB);
            c.drawRoundRect(r, 32, 32, f);
            f.clearShadowLayer();
            Glyphs.draw(c, Glyphs.BTN_OK, 4 + 30 + 17, 38, 34, 0xFF141821);
            p.setColor(0xFF141821);
            c.drawText(verb, 4 + 30 + 34 + 16, 48, p);
            if (more) {
                float cx = 4 + bw + 24 + 32;
                f.setColor(0x2EFFFFFF);
                c.drawCircle(cx, 38, 32, f);
                f.setStyle(Paint.Style.STROKE);
                f.setStrokeWidth(1.5f);
                f.setColor(0x40FFFFFF);
                c.drawCircle(cx, 38, 32, f);
                Glyphs.draw(c, Glyphs.DOTS, cx, 38, 34, 0xFFF4F6FA);
            }
        }
    }

    /** Bottom hints: painted remote-button glyphs with their action. */
    static final class HintView extends View {
        private final TextPaint p = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private int zone;

        HintView(Context c) {
            super(c);
            p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            p.setTextSize(22);
            p.setColor(0x73F4F6FA);
        }

        void setZone(int z) {
            if (z != zone) {
                zone = z;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float x = 0;
            int[] g = zone == 0 ? new int[]{Glyphs.BTN_OK, Glyphs.BTN_MENU, Glyphs.BTN_LR, Glyphs.BTN_UD}
                    : new int[]{Glyphs.BTN_OK, Glyphs.BTN_LR, Glyphs.BTN_UD, Glyphs.BTN_BACK};
            String[] s = zone == 0
                    ? new String[]{L.t("Ouvrir", "Open"), L.t("Infos de l'appli", "App info"), L.t("Naviguer", "Move"), L.t("Entrées et fonctions", "Inputs and features")}
                    : new String[]{L.t("Ouvrir", "Open"), L.t("Naviguer", "Move"), L.t("Applications", "Apps"), L.t("Retour", "Back")};
            for (int i = 0; i < g.length; i++) {
                Glyphs.draw(c, g[i], x + 15, 22, 28, 0x80F4F6FA);
                c.drawText(s[i], x + 42, 30, p);
                x += 42 + p.measureText(s[i]) + 44;
            }
        }
    }
}
