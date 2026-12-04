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
import android.view.MotionEvent;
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
    /** setprop debug.tvhome.flags N: 1 = freeze background, 2 = no focus ring, 4 = no tile redraws, 8 = hide background,
     *  16 = background only (everything else hidden: for comparing the stage with a reference). */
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
    private static final int TILE_FW = 440, TILE_FH = 248, TILE_IW = 336;   // one row: focused 16:9, idle width
    private static final int ROW_Y = 640;
    private static final int HERO_Y = 236;
    /** The lines the top panel switches between; each has its own light (LightStage palettes). */
    private static final int RECENT = 0, ALL = 1, INPUTS = 2, LINES = 3;
    private static final int[] HDMI_IDS = {9, 10, 11};   // CVTE ids for HDMI 1..3 (see TvApi)

    /** Applications grid: sections, most useful first. */
    static final int G_FAV = -1, G_VIDEO = 0, G_MUSIC = 1, G_GAMES = 2, G_TOOLS = 3, G_SYSTEM = 4;
    private static final int GRID_COLS = 5, GRID_W = 300, GRID_GAP = 36, GRID_ROW = 169 + 64, GRID_HEAD = 64, GRID_Y = 168;
    private static final String[] VIDEO_HINTS = {"youtube.tv", "smarttube", "videomanager", "stremio", "netflix", "amazonvideo",
            "disney", "shahid", "iptv", "tivimate", "kodi", "vlc", "plex", "mxtech", "bein", "osn", "starz", "twitch",
            "dailymotion", "molotov", "canal", "primevideo", "hbo", "max.", "crunchyroll", "tv.media", "jellyfin"};
    private static final String[] MUSIC_HINTS = {"spotify", "deezer", "anghami", "soundcloud", "youtube.music", "apps.youtube.music",
            "tidal", "audible", "tunein", "radio", "podcast", "music"};
    private static final String[] TOOL_HINTS = {"vending", "browser", "chrome", "firefox", "file", "vpn", "speedtest", "downloader",
            "screenshare", "miracast", "x-plore", "stark", "aptoide", "send", "cast"};

    private static final String[] FAVOURITES = {
            "com.google.android.youtube.tv", "com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta",
            "org.smarttube.stable", "com.stremio.one", "com.spotify.tv.android", "com.android.vending"};
    private static final String[] HIDDEN = {
            "com.tvhome.modern", "com.spocky.projengmenu", "com.cvte.tv.launcher.haumea", "com.halah.homebridge",
            "com.android.inputmethod.latin", "com.android.tv.settings", "com.android.settings"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Sfx sfx = new Sfx();
    private FrameLayout root;
    private LightStage stage;
    private TextView heroTitle, heroSub, nowLine;
    private LineTabs tabs;
    private StatusView status;
    private ActionView actionBtn;
    private HintView hints;

    private final List<Tile> recents = new ArrayList<>();   // last used first
    private final List<Tile> apps = new ArrayList<>();      // every app, A to Z
    private final List<Tile> sys = new ArrayList<>();       // inputs and TV features
    @SuppressWarnings("unchecked")
    private final List<Tile>[] lines = new List[]{recents, apps, sys};
    private final Tile[] hdmi = new Tile[3];
    private Tile netTile;
    private final int[] sel = new int[LINES];
    private int line = RECENT;
    private boolean onPanel;   // focus on the top panel instead of the row
    /** On the top panel: 0 the line tabs, 1 the now-playing island, 2 the network button, 3 the settings button. */
    private int topSel;
    private int islandSel = Island.PLAY;
    private Island island;
    private boolean islandShown;
    private final Beat beat = new Beat();
    private boolean beatFailed;
    private Bitmap tintArt;
    private int tintColor;
    private final Map<String, Bitmap> icons = new HashMap<>();
    /** Apps whose music should not keep playing under another app opened from the home. */
    private static final String[] MUSIC_APPS = {"com.spotify.tv.android", "com.spotify.music",
            "com.google.android.apps.youtube.music", "com.google.android.youtube.tvmusic", "com.deezer.android.tv",
            "deezer.android.app", "com.anghami", "com.soundcloud.android", "com.aspiro.tidal", "com.amazon.mp3"};
    private final List<TextView> heads = new ArrayList<>();   // Applications grid: section titles
    private final List<Float> headY = new ArrayList<>();
    private NetPanel netPanel;
    private final float[] rowAlpha = {1f, 0f, 0f};
    private final float[] scroll = new float[LINES];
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
        Fonts.init(this);
        L.load(this);
        langLoaded = Prefs.get(this, Prefs.LANG);
        root = new FrameLayout(this);
        root.setClipChildren(false);
        stage = new LightStage(this);
        root.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        if ((DBG & 8) != 0) {
            stage.setVisibility(View.GONE);
        }


        tabs = new LineTabs(this);
        root.addView(tabs);
        place(tabs, ANCHOR - 22, 44, 1300, 72);
        nowLine = text(26, 0xFFF2C66A, "sans-serif", 0);
        place(nowLine, ANCHOR, 150, 1200, 40);
        nowLine.setVisibility(View.GONE);   // replaced by the island; kept for the intro list
        island = new Island(this, 1f, false);
        root.addView(island);
        place(island, (W - Island.width(1f)) / 2, 28, Island.width(1f), Island.height(1f));
        island.setAlpha(0f);
        island.setVisibility(View.INVISIBLE);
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


        hints = new HintView(this);
        root.addView(hints);
        place(hints, ANCHOR, 1028, 1700, 40);

        buildSystemRow();
        netPanel = new NetPanel(this, new NetPanel.Host() {
            @Override
            public void playSound(int which) {
                sfx.play(which);
            }

            @Override
            public void openNetworkSettings() {
                start("com.cvte.settings", "com.cvte.settings.Settings$NetworkSettings", "android.settings.NETWORK_SETTINGS");
            }

            @Override
            public void onPanelClosed() {
                focusChanged(false);
            }
        });
        root.addView(netPanel, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        if ((DBG & 16) != 0) {
            root.post(() -> {
                for (int i = 0; i < root.getChildCount(); i++) {
                    View v = root.getChildAt(i);
                    if (v != stage) {
                        v.setVisibility(View.INVISIBLE);
                    }
                }
            });
        }
        // start-up: the stage lights first, then the text, then the tiles cascade in
        stage.intro();
        for (View v : new View[]{tabs, nowLine, status, heroTitle, heroSub, actionBtn, hints}) {
            v.setAlpha(0f);
            v.setTranslationY(14);
            v.animate().alpha(1f).translationY(0).setStartDelay(200).setDuration(450)
                    .setInterpolator(new DecelerateInterpolator(2f)).start();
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
            stage.start();
        }
        startNetwork();
        updateClock();
        TvApi.connect(this, inputsReady);
        kick();
        if (Prefs.on(this, Prefs.AUTO_UPDATE)) {
            handler.postDelayed(() -> Updater.auto(getApplicationContext()), 8000);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stage.stop();
        if (netPanel.isOpen()) {
            netPanel.hide();
        }
        stopNetwork();
        handler.removeCallbacks(clockTick);
        handler.removeCallbacks(nowPlayingTick);
        beat.stop();
    }

    /** What is playing, refreshed every 4 s while the home is visible. */
    private final Runnable nowPlayingTick = new Runnable() {
        @Override
        public void run() {
            Usage.Playing np = Usage.nowPlaying(HomeActivity.this);
            boolean changed = (np == null) != (playing == null)
                    || (np != null && !np.key().equals(playing.key()));
            playing = np;
            showNowPlaying();
            if (changed && heroTile != null) {
                applyHero(heroTile);
            }
            handler.postDelayed(this, 1000);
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

    /** The island shows whatever has a media session (playing, or paused and resumable). */
    private void showNowPlaying() {
        boolean show = playing != null && playing.controller != null
                && playing.title != null && !playing.title.isEmpty() && (DBG & 16) == 0;
        if (show) {
            island.set(playing, appLabel(playing.pkg), appIcon(playing.pkg));
        }
        musicLook(show);
        if (show != islandShown) {
            islandShown = show;
            island.animate().cancel();
            if (show) {
                island.setVisibility(View.VISIBLE);
                island.setScaleX(.86f);
                island.setScaleY(.86f);
                island.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
            } else {
                island.animate().alpha(0f).scaleX(.9f).scaleY(.9f).setDuration(260)
                        .withEndAction(() -> island.setVisibility(View.INVISIBLE)).start();
                if (topSel == 1) {
                    topSel = 2;
                    focusChanged(false);
                }
            }
            status.setCompact(show);
        }
    }

    /** The light takes the cover's colour and the motes follow the beat while music plays. */
    private void musicLook(boolean show) {
        boolean color = show && Prefs.on(this, Prefs.MUSIC_COLOR) && playing.art != null;
        if (color) {
            if (playing.art != tintArt) {
                tintArt = playing.art;
                tintColor = Island.average(playing.art);
            }
            stage.setTint(tintColor, playing.playing ? .9f : .5f);
        } else {
            stage.setTint(tintColor, 0f);
        }
        int lvl = Prefs.get(this, Prefs.MUSIC_BEAT);
        boolean pulse = show && playing.playing && lvl > 0 && !beatFailed;
        if (pulse && !beat.running()) {
            final float gain = lvl == 1 ? .55f : lvl == 2 ? 1f : 1.5f;
            beatFailed = !beat.start(l -> stage.beat(l, gain));
        } else if (!pulse && beat.running()) {
            beat.stop();
        }
    }

    private Bitmap appIcon(String pkg) {
        if (pkg == null) {
            return null;
        }
        Bitmap b = icons.get(pkg);
        if (b == null && !icons.containsKey(pkg)) {
            try {
                b = render(getPackageManager().getApplicationIcon(pkg), 96, 96);
            } catch (Exception ignored) {
            }
            icons.put(pkg, b);
        }
        return b;
    }

    private static boolean isMusicApp(String pkg) {
        return pkg != null && Arrays.asList(MUSIC_APPS).contains(pkg);
    }

    /** Opening another app from the home ends the music app (Réglages > Musique). */
    private void stopMusicFor(String launching) {
        if (!Prefs.on(this, Prefs.MUSIC_STOP) || playing == null || playing.controller == null
                || !isMusicApp(playing.pkg) || playing.pkg.equals(launching)) {
            return;
        }
        try {
            playing.controller.getTransportControls().stop();
        } catch (Exception ignored) {
        }
        final String music = playing.pkg;
        handler.postDelayed(() -> Bye.request(this, "stop " + music), 600);
    }

    private void islandAction() {
        if (playing == null || playing.controller == null) {
            return;
        }
        android.media.session.MediaController.TransportControls tc = playing.controller.getTransportControls();
        island.press(islandSel);
        if (islandSel == Island.OPEN) {
            launch(playing.pkg);
            return;
        }
        try {
            if (islandSel == Island.PREV) {
                tc.skipToPrevious();
            } else if (islandSel == Island.NEXT) {
                tc.skipToNext();
            } else if (playing.playing) {
                tc.pause();
            } else {
                tc.play();
            }
        } catch (Exception ignored) {
        }
        handler.removeCallbacks(nowPlayingTick);
        handler.postDelayed(nowPlayingTick, 350);
    }

    /** Re-reads Settings: they may have changed while the settings screen was open. */
    private void applyPrefs() {
        sfx.configure(Prefs.on(this, Prefs.SFX), Prefs.get(this, Prefs.SFX_LEVEL), Prefs.on(this, Prefs.SFX_INTRO));
        stage.setMotion(Prefs.on(this, Prefs.MOTION));
        stage.setParticles(Prefs.on(this, Prefs.PARTICLES));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // HOME pressed while already home: back to the first recent app
        if (line != RECENT || sel[RECENT] != 0 || onPanel) {
            onPanel = false;
            sel[RECENT] = 0;
            line = RECENT;
            stage.setPalette(RECENT);
            heroTile = null;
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
        t.setTypeface(Fonts.get(face));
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
        t.setTag(SystemClock.uptimeMillis() + 250 + index * 30L);   // appear time: right away, a quick cascade
    }

    private Tile feature(String title, String sub, int glyph, int tint, String kind) {
        Tile t = Tile.system(this, TILE_FW, TILE_FH, title, sub, glyph, tint);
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
        Tile prefs = feature(L.t("Réglages", "Settings"), L.t("Image, son, Bluetooth, veille", "Picture, sound, Bluetooth, idle"),
                Glyphs.SLIDERS, 0xFF3A6FD8, L.t("Réglages du téléviseur", "TV settings"));
        prefs.action = () -> openSettings(null);
        Tile lang = feature(L.t("Langue", "Language"), L.NAMES[L.en() ? 1 : 0], Glyphs.LANG, 0xFF4E7FA8,
                L.t("Langue de l'accueil", "Home language"));
        lang.action = () -> openSettings("lang");
        for (int i = 0; i < sys.size(); i++) {
            addTile(sys.get(i), i, ROW_Y);
        }
    }

    private static void hdmiInfo(Tile t, int i, String signal) {
        t.info = new String[]{"SIGNAL", signal, "SOURCE", "HDMI " + (i + 1), "TOUCHE", "OK pour afficher"};
    }

    // ---------------------------------------------------------------- apps

    private static final class AppInfo {
        String label, pkg, category, version, updated;
        long lastUsed;
        int group;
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
                src = render(ban, TILE_FW, TILE_FH);   // the tile's focused size: sampled 1:1
                a.tint = dominant(src);
                a.art = src;
            } else {
                Bitmap icon = render(ri.loadIcon(pm), 192, 192);
                a.tint = dominant(icon);
                a.art = composeIconWide(icon, a.tint, TILE_FW, TILE_FH);
                src = a.art;
            }
            a.hero = blur(src);
            a.category = category(ri.activityInfo.applicationInfo);
            a.group = group(a.pkg, ri.activityInfo.applicationInfo);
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
        for (AppInfo a : out) {
            Long u = used.get(a.pkg);
            a.lastUsed = u == null ? 0 : u;
        }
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

    private Tile appTile(AppInfo a) {
        Tile t = Tile.app(this, TILE_FW, TILE_FH, a.label, a.pkg, a.art, a.hero, a.tint);
        t.kind = a.category;
        t.verb = L.t("Ouvrir", "Open");
        t.info = new String[]{"VERSION", a.version, "MISE À JOUR", a.updated};
        t.group = a.group;
        final String pkg = a.pkg;
        t.action = () -> launch(pkg);
        return t;
    }

    private static String pkgAt(List<Tile> row, int i) {
        return i >= 0 && i < row.size() ? row.get(i).pkg : null;
    }

    private static int indexOf(List<Tile> row, String pkg) {
        for (int i = 0; i < row.size(); i++) {
            if (row.get(i).pkg != null && row.get(i).pkg.equals(pkg)) {
                return i;
            }
        }
        return 0;
    }

    /** list: last used first, then favourites, then A to Z (see queryApps). */
    private void showApps(List<AppInfo> list) {
        String keepR = pkgAt(recents, sel[RECENT]), keepA = pkgAt(apps, sel[ALL]);
        boolean first = apps.isEmpty();
        for (Tile t : recents) {
            root.removeView(t);
        }
        for (Tile t : apps) {
            root.removeView(t);
        }
        recents.clear();
        apps.clear();
        // Récents: what was used, most recent first (at most 12), topped up with favourites to 6
        for (AppInfo a : list) {
            if (recents.size() >= 12) {
                break;
            }
            if (a.group == G_SYSTEM) {
                continue;   // vendor screens are reachable from Applications and Réglages
            }
            if (a.lastUsed > 0 || recents.size() < 6) {
                recents.add(appTile(a));
            }
        }
        // Applications: everything, by section (most useful first); inside a section the order of
        // queryApps (last used, favourites, A to Z)
        List<AppInfo> byGroup = new ArrayList<>(list);
        Collections.sort(byGroup, (x, y) -> x.group - y.group);   // stable: keeps the usage order
        for (AppInfo a : byGroup) {
            apps.add(appTile(a));
        }
        layoutGrid();
        for (int i = 0; i < recents.size(); i++) {
            addTile(recents.get(i), first ? i : 0, ROW_Y);
        }
        for (int i = 0; i < apps.size(); i++) {
            addTile(apps.get(i), first ? i : 0, ROW_Y);
        }
        sel[RECENT] = keepR == null ? 0 : indexOf(recents, keepR);
        sel[ALL] = keepA == null ? 0 : indexOf(apps, keepA);
        heroTile = null;
        if (first) {
            for (int l = 0; l < LINES; l++) {
                scroll[l] = target(l);
            }
            focusChanged(false);
            sfx.play(Sfx.INTRO);
        } else {
            focusChanged(false);
        }
    }

    /** Places every Applications tile and section title on the grid (resting positions). */
    private void layoutGrid() {
        for (TextView h : heads) {
            root.removeView(h);
        }
        heads.clear();
        headY.clear();
        float y = GRID_Y;
        int g = Integer.MIN_VALUE, col = 0;
        for (Tile t : apps) {
            if (t.group != g) {
                if (g != Integer.MIN_VALUE) {
                    y += GRID_ROW;   // close the previous section's last row
                }
                g = t.group;
                col = 0;
                TextView h = text(22, 0x99F4F6FA, "semibold", .16f);
                h.setText(groupName(g).toUpperCase(L.locale()));
                h.setShadowLayer(0, 0, 0, 0);
                place(h, ANCHOR + 2, 0, 900, 34);
                h.setAlpha(0f);
                heads.add(h);
                headY.add(y);
                y += GRID_HEAD;
            } else if (col == GRID_COLS) {
                col = 0;
                y += GRID_ROW;
            }
            t.gx = ANCHOR + col * (GRID_W + GRID_GAP);
            t.gy = y;
            col++;
        }
    }

    /** Moves the grid focus to the nearest tile one visual row up (-1) or down (+1); false at the edge. */
    private boolean gridVertical(int d) {
        if (apps.isEmpty()) {
            return false;
        }
        Tile cur = apps.get(sel[ALL]);
        int best = -1;
        float bestRow = 0, bestDx = 0;
        for (int i = 0; i < apps.size(); i++) {
            Tile t = apps.get(i);
            float dy = t.gy - cur.gy;
            if (d < 0 ? dy >= -1 : dy <= 1) {
                continue;
            }
            float row = Math.abs(dy), dx = Math.abs(t.gx - cur.gx);
            if (best < 0 || row < bestRow - 1 || (Math.abs(row - bestRow) <= 1 && dx < bestDx)) {
                best = i;
                bestRow = row;
                bestDx = dx;
            }
        }
        if (best < 0) {
            return false;
        }
        sel[ALL] = best;
        return true;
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

    private static boolean hasAny(String pkg, String[] hints) {
        for (String h : hints) {
            if (pkg.contains(h)) {
                return true;
            }
        }
        return false;
    }

    /** Which section of the Applications grid an app belongs to (useful first). */
    private static int group(String pkg, ApplicationInfo ai) {
        if (Arrays.asList(FAVOURITES).contains(pkg)) {
            return G_FAV;   // pinned first: Play Store, YouTube, Spotify must not need a scroll
        }
        String p = pkg.toLowerCase(Locale.ROOT);
        int cat = Build.VERSION.SDK_INT >= 26 && ai != null ? ai.category : -1;
        if (hasAny(p, MUSIC_HINTS) || cat == ApplicationInfo.CATEGORY_AUDIO) {
            return G_MUSIC;
        }
        if (hasAny(p, VIDEO_HINTS) || cat == ApplicationInfo.CATEGORY_VIDEO) {
            return G_VIDEO;
        }
        if (cat == ApplicationInfo.CATEGORY_GAME || p.contains("game")) {
            return G_GAMES;
        }
        if (hasAny(p, TOOL_HINTS) || cat == ApplicationInfo.CATEGORY_PRODUCTIVITY || cat == ApplicationInfo.CATEGORY_SOCIAL
                || cat == ApplicationInfo.CATEGORY_NEWS || cat == ApplicationInfo.CATEGORY_IMAGE) {
            return G_TOOLS;
        }
        boolean system = ai != null && (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        boolean vendor = p.startsWith("com.cvte.") || p.startsWith("com.local.") || p.startsWith("com.huanglong.")
                || p.startsWith("com.android.") || p.startsWith("com.google.android.tv");
        return system || vendor ? G_SYSTEM : G_TOOLS;
    }

    private static String groupName(int g) {
        switch (g) {
            case G_FAV: return L.t("Favoris", "Favourites");
            case G_VIDEO: return L.t("Vidéo et streaming", "Video and streaming");
            case G_MUSIC: return L.t("Musique", "Music");
            case G_GAMES: return L.t("Jeux", "Games");
            case G_TOOLS: return L.t("Outils", "Tools");
            default: return L.t("Système", "System");
        }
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

    private float downX, downY;

    /** Taps (the remote's pointer, a touch screen, a phone app) do what OK would on what they hit. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (netPanel != null && netPanel.isOpen()) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.hypot(e.getX() - downX, e.getY() - downY) < 40) {
                netPanel.tap(e.getX(), e.getY());
            } else if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getX();
                downY = e.getY();
            }
            return netPanel.isEditing() ? super.dispatchTouchEvent(e) : true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                return true;
            case MotionEvent.ACTION_UP: {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.hypot(dx, dy) < 40) {
                    tap(e.getX(), e.getY());
                } else if (Math.abs(dx) > Math.abs(dy)) {   // a swipe across the row: move along it
                    onKey(dx < 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT, 0);
                } else {
                    onKey(dy < 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP, 0);
                }
                return true;
            }
            default:
                return true;
        }
    }

    private static boolean in(View v, float x, float y) {
        if (v == null || v.getVisibility() != View.VISIBLE || v.getAlpha() < .05f) {
            return false;
        }
        float l = v.getLeft() + v.getTranslationX(), t = v.getTop() + v.getTranslationY();
        return x >= l && y >= t && x <= l + v.getWidth() * v.getScaleX() && y <= t + v.getHeight() * v.getScaleY();
    }

    private void tap(float x, float y) {
        // the island's buttons
        if (islandShown && in(island, x, y)) {
            int h = island.hit(x - island.getLeft(), y - island.getTop());
            if (h >= 0) {
                onPanel = true;
                topSel = 1;
                islandSel = h;
                focusChanged(false);
                sfx.play(Sfx.SELECT);
                islandAction();
                return;
            }
        }
        // network and settings buttons
        if (in(status, x, y)) {
            int h = status.hit(x - status.getLeft(), y - status.getTop());
            if (h != 0) {
                onPanel = true;
                topSel = h == 1 ? 2 : 3;
                focusChanged(false);
                onKey(KeyEvent.KEYCODE_DPAD_CENTER, 0);
                return;
            }
        }
        // line tabs
        if (in(tabs, x, y)) {
            int n = tabs.hit(x - tabs.getLeft());
            if (n >= 0) {
                if (n != line) {
                    switchLine(n, n > line ? 1 : -1);
                }
                onPanel = false;
                topSel = 0;
                focusChanged(true);
                return;
            }
        }
        // the hero's button
        if (line != ALL && in(actionBtn, x, y)) {
            onPanel = false;
            onKey(KeyEvent.KEYCODE_DPAD_CENTER, 0);
            return;
        }
        // a tile of the line on screen: focus it and open it
        List<Tile> row = lines[line];
        for (int i = row.size() - 1; i >= 0; i--) {
            Tile t = row.get(i);
            if (in(t, x, y)) {
                onPanel = false;
                topSel = 0;
                if (sel[line] != i) {
                    sel[line] = i;
                    focusChanged(true);
                }
                onKey(KeyEvent.KEYCODE_DPAD_CENTER, 0);
                return;
            }
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (netPanel != null && netPanel.isOpen()) {
            if (netPanel.onKey(e)) {
                return true;
            }
            return super.dispatchKeyEvent(e);   // typing a password: the field and its keyboard get the keys
        }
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
        List<Tile> row = lines[line];
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                int d = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                if (onPanel) {   // the top panel: tabs | island | network | settings
                    if (topSel != 0) {
                        int to = topSel;
                        if (topSel == 1) {
                            int n = islandSel + d;
                            if (n < Island.PREV) {
                                to = 0;
                            } else if (n > Island.OPEN) {
                                to = 2;
                            } else {
                                islandSel = n;
                            }
                        } else if (topSel == 2) {
                            to = d < 0 ? (islandShown ? 1 : 0) : 3;
                            if (to == 1) {
                                islandSel = Island.OPEN;
                            }
                        } else if (d < 0) {
                            to = 2;
                        } else {
                            if (repeat == 0) {
                                sfx.play(Sfx.BUMP);
                            }
                            return;
                        }
                        topSel = to;
                        sfx.play(Sfx.MOVE);
                        focusChanged(false);
                        return;
                    }
                    int n = line + d;
                    if (n >= LINES) {
                        topSel = islandShown ? 1 : 2;
                        islandSel = Island.PREV;
                        sfx.play(Sfx.MOVE);
                        focusChanged(false);
                        return;
                    }
                    if (n < 0) {
                        if (repeat == 0) {
                            sfx.play(Sfx.BUMP);
                        }
                        return;
                    }
                    switchLine(n, d);
                    return;
                }
                int n = sel[line] + d;
                if (n < 0 || n >= row.size()) {
                    if (repeat == 0) {
                        sfx.play(Sfx.BUMP);
                    }
                    return;
                }
                sel[line] = n;
                stage.nudge(d);
                sfx.play(Sfx.MOVE);
                focusChanged(true);
                return;
            }
            case KeyEvent.KEYCODE_DPAD_UP:
                if (!onPanel && line == ALL && gridVertical(-1)) {
                    sfx.play(Sfx.MOVE);
                    focusChanged(true);
                } else if (!onPanel) {
                    onPanel = true;
                    sfx.play(Sfx.ROW);
                    focusChanged(true);
                } else if (repeat == 0) {
                    sfx.play(Sfx.BUMP);
                }
                return;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (!onPanel && line == ALL) {
                    if (gridVertical(1)) {
                        sfx.play(Sfx.MOVE);
                        focusChanged(true);
                    } else if (repeat == 0) {
                        sfx.play(Sfx.BUMP);
                    }
                } else if (onPanel) {
                    onPanel = false;
                    topSel = 0;
                    sfx.play(Sfx.ROW);
                    focusChanged(true);
                } else if (repeat == 0) {
                    sfx.play(Sfx.BUMP);
                }
                return;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO: {
                Tile t = current();
                if (!onPanel && t != null && t.pkg != null && repeat == 0) {
                    sfx.play(Sfx.SELECT);
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + t.pkg));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(i);
                    } catch (Exception ignored) {
                    }
                }
                return;
            }
            case KeyEvent.KEYCODE_BACK:
                if (repeat != 0) {
                    return;
                }
                if (onPanel) {
                    onPanel = false;
                    topSel = 0;
                    sfx.play(Sfx.BACK);
                    focusChanged(true);
                } else if (sel[line] != 0) {
                    sel[line] = 0;
                    sfx.play(Sfx.BACK);
                    focusChanged(true);
                } else if (line != RECENT) {
                    switchLine(RECENT, -1);
                }
                return;
            default:   // OK
                if (repeat != 0) {
                    return;
                }
                if (onPanel && topSel == 1) {   // OK on the island: previous / play-pause / next
                    sfx.play(Sfx.SELECT);
                    islandAction();
                    return;
                }
                if (onPanel && topSel == 2) {   // OK on the network button: open the drawer
                    sfx.play(Sfx.SELECT);
                    netPanel.show();
                    return;
                }
                if (onPanel && topSel == 3) {   // OK on the settings button
                    sfx.play(Sfx.SELECT);
                    openSettings(null);
                    return;
                }
                if (onPanel) {   // OK on a line card: go down into its row
                    onPanel = false;
                    sfx.play(Sfx.ROW);
                    focusChanged(true);
                    return;
                }
                if (row.isEmpty()) {
                    return;
                }
                final Tile t = row.get(sel[line]);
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

    /** Shows another line: the old row sinks away, the new one rises, and the light changes colour. */
    private void switchLine(int n, int d) {
        line = n;
        stage.setPalette(n);
        stage.nudge(d);
        sfx.play(Sfx.MOVE);
        heroTile = null;
        focusChanged(true);
    }

    private Tile current() {
        List<Tile> row = lines[line];
        return row.isEmpty() ? null : row.get(Math.min(sel[line], row.size() - 1));
    }

    private void focusChanged(boolean animate) {
        Tile cur = current();
        if (cur == null) {
            return;
        }
        if (animate && !onPanel) {
            cur.shine();
        }
        if (cur != heroTile) {
            heroTile = cur;
            swapHero(cur, animate);
        }
        hints.setZone(onPanel ? 1 : 0);
        tabs.setFocused(onPanel && topSel == 0);
        status.setFocus(!onPanel ? 0 : topSel == 2 ? 1 : topSel == 3 ? 2 : 0);
        island.setFocus(onPanel && topSel == 1 ? islandSel : -1);
        kick();
    }

    private void applyHero(Tile t) {
        heroTitle.setText(t.title);
        boolean isPlaying = playing != null && t.pkg != null && t.pkg.equals(playing.pkg);
        String sub;
        if (isPlaying) {
            sub = playing.playing ? L.t("En cours", "Playing") : L.t("En pause", "Paused");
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
        if (r == ALL) {   // the grid scrolls vertically: keep the focused row (and its title) on screen
            if (apps.isEmpty()) {
                return 0;
            }
            Tile t = apps.get(Math.min(sel[ALL], apps.size() - 1));
            float top = t.gy - GRID_HEAD - 20, bottom = t.gy + 169 + 90;
            float cur = scroll[ALL];
            if (top - cur < GRID_Y) {
                cur = top - GRID_Y + (t.gy - GRID_HEAD - 20 <= GRID_Y ? 0 : 0);
            }
            if (bottom - cur > 1010) {
                cur = bottom - 1010;
            }
            return Math.max(0, cur);
        }
        return sel[r] * (float) (TILE_IW + GAP);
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

        for (int r = 0; r < LINES; r++) {
            float ta = line == r ? 1f : 0f;   // one row on screen; the top panel picks which
            float d = ta - rowAlpha[r];
            rowAlpha[r] = Math.abs(d) < .002f ? ta : rowAlpha[r] + d * ks;
            moving |= rowAlpha[r] != ta;
            float ts = target(r);
            scroll[r] = Math.abs(ts - scroll[r]) < .3f ? ts : scroll[r] + (ts - scroll[r]) * ks;
            moving |= scroll[r] != ts;
        }

        boolean appearing = false;
        tabs.setWeights(rowAlpha);
        // the hero belongs to the rows; the Applications grid takes the whole screen
        float heroA = 1f - rowAlpha[ALL];
        heroTitle.setAlpha(heroA);
        heroSub.setAlpha(heroA);
        actionBtn.setAlpha(heroA);
        for (int i = 0; i < heads.size(); i++) {
            TextView h = heads.get(i);
            float hy = headY.get(i) - scroll[ALL] + 14 + (1f - rowAlpha[ALL]) * 30f;
            h.setTranslationY(hy);
            float edge = Math.max(0f, Math.min(1f, (hy - (GRID_Y - 60)) / 50f))
                    * Math.max(0f, Math.min(1f, (990f - hy) / 60f));
            h.setAlpha(rowAlpha[ALL] * edge);
        }
        for (int r = 0; r < LINES; r++) {
            List<Tile> row = lines[r];
            if (r == ALL) {
                for (int i = 0; i < row.size(); i++) {
                    Tile t = row.get(i);
                    float tf = i == sel[r] ? 1f : 0f;
                    float tr = (i == sel[r] && line == r && !onPanel) ? 1f : 0f;
                    float of = t.f, or = t.ring;
                    t.f = Math.abs(tf - t.f) < .002f ? tf : t.f + (tf - t.f) * kf;
                    t.ring = Math.abs(tr - t.ring) < .004f ? tr : t.ring + (tr - t.ring) * kf;
                    moving |= t.f != tf || t.ring != tr || t.animating();
                    float w = GRID_W + 34f * t.f;
                    float s = (w / t.fw) * t.pressScale();
                    float hgt = t.fh * s;
                    t.setScaleX(s);
                    t.setScaleY(s);
                    t.setTranslationX(t.gx - (w * t.pressScale() - GRID_W) / 2f);
                    float y = t.gy - scroll[r] - (hgt - 169) / 2f + (1f - rowAlpha[r]) * 40f;
                    t.setTranslationY(y);
                    long at = t.getTag() instanceof Long ? (Long) t.getTag() : 0L;
                    float a = Math.max(0f, Math.min(1f, (now - at) / 480f));
                    if (a < 1f) {
                        appearing = true;
                    }
                    float edge = Math.max(0f, Math.min(1f, (y - (GRID_Y - 90)) / 70f))
                            * Math.max(0f, Math.min(1f, (1040f - (y + hgt + 40)) / 90f));   // above the hints
                    float va = a * rowAlpha[r] * edge;
                    float cap = rowAlpha[r];
                    if (Math.abs(cap - t.caption) > .004f) {
                        t.caption = cap;
                        t.invalidate();
                    }
                    t.setAlpha(va);
                    t.setVisibility(va < .004f || y > 1090 || (DBG & 16) != 0 ? View.INVISIBLE : View.VISIBLE);
                    if (of != t.f || or != t.ring) {
                        if ((DBG & 4) == 0) {
                            t.invalidate();
                        }
                    }
                }
                continue;
            }
            float x = ANCHOR - scroll[r];
            float iw = TILE_IW;
            // the row being left sinks and fades; the row being shown rises into place
            float lift = (1f - rowAlpha[r]) * (r == line ? 44f : -30f);
            int rowY = ROW_Y;
            for (int i = 0; i < row.size(); i++) {
                Tile t = row.get(i);
                float tf = i == sel[r] ? 1f : 0f;
                float tr = (i == sel[r] && line == r && !onPanel) ? 1f : 0f;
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
                t.setTranslationY(rowY + (1f - e) * 40f + lift);
                float past = i < sel[r] ? .22f : 1f;   // tiles that scrolled past the anchor
                float va = e * past * rowAlpha[r];
                t.setAlpha(va);
                t.setVisibility(va < .004f || (DBG & 16) != 0 ? View.INVISIBLE : View.VISIBLE);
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
        stopMusicFor(pkg);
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

    /**
     * Top-right: the network button (icon + name, or icon only while the island is shown), the
     * settings button, then the clock with the date under it. focus: 0 none, 1 network, 2 settings.
     */
    static final class StatusView extends View {
        private final TextPaint clock = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private final TextPaint small = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private String time = "", date = "", net = "";
        private int state = Glyphs.NET_OFFLINE;
        private int focus;
        private boolean compact;
        private final float[] ring = new float[3];
        private final Paint ringP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF ringR = new RectF(), netR = new RectF(), gearR = new RectF();

        /** 1 network button, 2 settings button, 0 neither (view coordinates). */
        int hit(float x, float y) {
            if (netR.contains(x, y)) {
                return 1;
            }
            return gearR.contains(x, y) ? 2 : 0;
        }

        StatusView(Context c) {
            super(c);
            clock.setTypeface(Fonts.get("sans-serif-light"));
            clock.setTextSize(52);
            clock.setColor(0xFFF4F6FA);
            clock.setShadowLayer(16, 0, 2, 0x55000000);
            small.setTypeface(Fonts.get("sans-serif"));
            small.setTextSize(23);
            small.setColor(0xA6F4F6FA);
        }

        void setClock(String t, String d) {
            time = t;
            date = d.isEmpty() ? "" : d.substring(0, 1).toUpperCase(Locale.FRENCH) + d.substring(1);
            invalidate();
        }

        void setFocus(int f) {
            if (f != focus) {
                focus = f;
                invalidate();
            }
        }

        void setCompact(boolean c) {
            if (c != compact) {
                compact = c;
                invalidate();
            }
        }

        void setNet(int s, String n) {
            state = s;
            net = n;
            invalidate();
        }

        private void button(Canvas c, RectF r, float on) {
            ringP.setStyle(Paint.Style.FILL);
            ringP.setColor(Tile.blend(0x14FFFFFF, 0x40FFFFFF, on));
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, ringP);
            if (on > .01f) {
                ringP.setStyle(Paint.Style.STROKE);
                ringP.setStrokeWidth(3.5f);
                ringP.setColor(((int) (255 * on) << 24) | 0xFFFFFF);
                c.drawRoundRect(r, r.height() / 2, r.height() / 2, ringP);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            boolean anim = false;
            for (int i = 1; i < 3; i++) {
                float t = focus == i ? 1f : 0f;
                ring[i] += (t - ring[i]) * .35f;
                if (Math.abs(t - ring[i]) > .01f) {
                    anim = true;
                } else {
                    ring[i] = t;
                }
            }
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
            // settings button
            ringR.set(x - 58, base - 46, x, base + 12);
            gearR.set(ringR);
            button(c, ringR, ring[2]);
            Glyphs.draw(c, Glyphs.GEAR, x - 29, base - 17, 32, 0xFFF4F6FA);
            x -= 58 + 14;
            // network button
            String name = compact ? "" : TextUtils.ellipsize(net, small, 260, TextUtils.TruncateAt.END).toString();
            float nw = name.isEmpty() ? 0 : small.measureText(name) + 12;
            float pw = 58 + nw + (name.isEmpty() ? 0 : 14);
            ringR.set(x - pw, base - 46, x, base + 12);
            netR.set(ringR);
            button(c, ringR, ring[1]);
            Glyphs.drawNet(c, state, x - pw + 29, base - 16, 32, 0xFFF4F6FA, 0x40F4F6FA);
            if (!name.isEmpty()) {
                c.drawText(name, x - pw + 54, base - 8, small);
            }
            if (anim) {
                postInvalidateOnAnimation();
            }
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
            p.setTypeface(Fonts.get("sans-serif-medium"));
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

    /**
     * The top panel: one card per line (Récents, Applications, Entrées et fonctions). A glass pill
     * slides under the line on screen (its position follows the rows' cross-fade); when the panel
     * has focus the pill takes the white focus ring.
     */
    static final class LineTabs extends View {
        private final String[] names = {L.t("Récents", "Recent"), L.t("Applis", "Apps"),
                L.t("Entrées", "Inputs")};
        private final TextPaint p = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float[] x = new float[3], w = new float[3], weight = {1f, 0f, 0f};
        private boolean focused;
        private float ring;

        LineTabs(Context c) {
            super(c);
            p.setTypeface(Fonts.get("sans-serif-medium"));
            p.setTextSize(30);
            float cx = 22;
            for (int i = 0; i < 3; i++) {
                w[i] = p.measureText(names[i]) + 60;
                x[i] = cx;
                cx += w[i] + 12;
            }
        }

        int hit(float px) {
            for (int i = 0; i < 3; i++) {
                if (px >= x[i] && px <= x[i] + w[i]) {
                    return i;
                }
            }
            return -1;
        }

        void setWeights(float[] a) {
            System.arraycopy(a, 0, weight, 0, 3);
            invalidate();
        }

        void setFocused(boolean f) {
            focused = f;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float sum = weight[0] + weight[1] + weight[2];
            if (sum < .001f) {
                sum = 1f;
            }
            float px = 0, pw = 0;
            for (int i = 0; i < 3; i++) {
                px += x[i] * weight[i] / sum;
                pw += w[i] * weight[i] / sum;
            }
            ring += ((focused ? 1f : 0f) - ring) * .35f;
            if (Math.abs((focused ? 1f : 0f) - ring) > .01f) {
                postInvalidateOnAnimation();
            }
            r.set(px, 8, px + pw, 64);
            pill.setStyle(Paint.Style.FILL);
            pill.setColor(Tile.blend(0x26FFFFFF, 0x40FFFFFF, ring));
            c.drawRoundRect(r, 28, 28, pill);
            if (ring > .01f) {
                pill.setStyle(Paint.Style.STROKE);
                pill.setStrokeWidth(10f);
                pill.setColor(((int) (40 * ring) << 24) | 0xFFFFFF);
                r.inset(-6, -6);
                c.drawRoundRect(r, 34, 34, pill);
                pill.setStrokeWidth(3.5f);
                pill.setColor(((int) (255 * ring) << 24) | 0xFFFFFF);
                c.drawRoundRect(r, 34, 34, pill);
            }
            for (int i = 0; i < 3; i++) {
                float on = weight[i] / sum;
                p.setColor(Tile.blend(0x8CF4F6FA, 0xFFFFFFFF, on));
                c.drawText(names[i], x[i] + 30, 47, p);
            }
        }
    }

    /** Bottom hints: painted remote-button glyphs with their action. */
    static final class HintView extends View {
        private final TextPaint p = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private int zone;

        HintView(Context c) {
            super(c);
            p.setTypeface(Fonts.get("sans-serif"));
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
                    : new int[]{Glyphs.BTN_LR, Glyphs.BTN_OK, Glyphs.BTN_BACK};
            String[] s = zone == 0
                    ? new String[]{L.t("Ouvrir", "Open"), L.t("Infos de l'appli", "App info"), L.t("Naviguer", "Move"), L.t("Changer de ligne", "Change line")}
                    : new String[]{L.t("Changer de ligne", "Change line"), L.t("Afficher la ligne", "Show the line"), L.t("Retour", "Back")};
            for (int i = 0; i < g.length; i++) {
                Glyphs.draw(c, g[i], x + 15, 22, 28, 0x80F4F6FA);
                c.drawText(s[i], x + 42, 30, p);
                x += 42 + p.measureText(s[i]) + 44;
            }
        }
    }
}
