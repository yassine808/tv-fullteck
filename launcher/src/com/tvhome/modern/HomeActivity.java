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
 * Console-style home screen for the Fulltech TV-E6W (1920x1080, absolute px).
 *
 * Layout follows the console idiom: two tabs (apps, inputs & system) share one row of
 * square tiles near the top; the focused tile grows, stays pinned at the left anchor and
 * shows its name beside it; the rest of the screen is the focused item's world — its
 * artwork blurred full-bleed behind everything, a large title, an action button and a row
 * of glass info cards. Focus is handled here, not by the Android focus system, so every
 * move is one smooth, interruptible animation with a sound.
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

    private static final int ANCHOR = 120, GAP = 24;
    private static final int FS = 208, IS = 136, ROW_Y = 156;   // focused / idle tile size, row top
    private static final int HERO_Y = 520;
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
    private TextView heroTitle, heroSub, focusName;
    private TabsView tabs;
    private StatusView status;
    private ActionView actionBtn;
    private InfoView infoCards;
    private HintView hints;

    private final List<Tile> apps = new ArrayList<>();
    private final List<Tile> sys = new ArrayList<>();
    private final Tile[] hdmi = new Tile[3];
    private Tile netTile;
    private final int[] sel = {0, 0};
    private int zone = 0;
    private final float[] rowAlpha = {1f, 0f};
    private final float[] scroll = {0f, 0f};
    private boolean ticking;
    private long lastNanos;
    private boolean introDone;
    private Tile heroTile;

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = new FrameLayout(this);
        root.setClipChildren(false);
        aurora = new AuroraView(this);
        root.addView(aurora, new FrameLayout.LayoutParams(-1, -1));
        if ((DBG & 8) != 0) {
            aurora.setVisibility(View.GONE);
        }

        tabs = new TabsView(this);
        root.addView(tabs);
        place(tabs, ANCHOR - 4, 52, 1000, 64);
        status = new StatusView(this);
        root.addView(status);
        place(status, W - 120 - 900, 44, 900, 90);

        focusName = text(30, 0xFFFFFFFF, "sans-serif-medium", 0);
        place(focusName, 0, ROW_Y + FS / 2 - 20, 460, 44);

        heroTitle = text(84, 0xFFFFFFFF, "sans-serif-medium", -.015f);
        place(heroTitle, ANCHOR, HERO_Y, 1500, 104);
        heroSub = text(28, 0xB3F4F6FA, "sans-serif", .01f);
        place(heroSub, ANCHOR + 4, HERO_Y + 112, 1500, 40);
        actionBtn = new ActionView(this);
        root.addView(actionBtn);
        place(actionBtn, ANCHOR, HERO_Y + 178, 900, 76);
        infoCards = new InfoView(this);
        root.addView(infoCards);
        place(infoCards, ANCHOR, HERO_Y + 300, 1500, 128);

        hints = new HintView(this);
        root.addView(hints);
        place(hints, ANCHOR, 992, 1700, 44);

        buildSystemRow();
        setContentView(root);
        for (View v : new View[]{tabs, status, heroTitle, heroSub, actionBtn, infoCards, hints}) {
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
        stopNetwork();
        handler.removeCallbacks(clockTick);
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

    private void addTile(Tile t, int index) {
        root.addView(t, new FrameLayout.LayoutParams(t.fw, t.fh, Gravity.TOP | Gravity.START));
        t.setTranslationY(ROW_Y);
        t.setAlpha(0f);
        t.setTag(SystemClock.uptimeMillis() + 260 + index * 45L);   // appear time: cascade
    }

    private void buildSystemRow() {
        int[] tints = {0xFF4B5BD6, 0xFF6A4BD6, 0xFF8A4BC8};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Tile t = Tile.system(this, FS, "HDMI " + (i + 1), "Entrée", Glyphs.HDMI, tints[i]);
            t.action = () -> openInput(idx);
            t.kind = "Entrée HDMI";
            t.verb = "Afficher";
            hdmiInfo(t, i, "…");
            hdmi[i] = t;
            sys.add(t);
        }
        Tile share = Tile.system(this, FS, "Partage", "Code de l'écran", Glyphs.SHARE, 0xFF2E9C9A);
        share.action = () -> start("com.maxhub.screenshare.server.tv",
                "com.maxhub.screenshare.server.ui.TVMainActivity", null);
        share.kind = "Partage d'écran sans fil";
        share.info = new String[]{"MODE", "Recopie d'écran", "CONNEXION", "Code affiché à l'ouverture"};
        sys.add(share);
        netTile = Tile.system(this, FS, "Réseau", "…", Glyphs.GLOBE, 0xFF2F7FD0);
        netTile.action = () -> start("com.cvte.settings", "com.cvte.settings.Settings$NetworkSettings",
                "android.settings.NETWORK_SETTINGS");
        netTile.kind = "Connexion";
        netTile.verb = "Réglages réseau";
        sys.add(netTile);
        Tile set = Tile.system(this, FS, "Paramètres", "Image · Son · Réseau", Glyphs.GEAR, 0xFF5D6B82);
        set.action = () -> start("com.cvte.settings", "com.cvte.settings.Settings", "android.settings.SETTINGS");
        set.kind = "Système";
        set.info = new String[]{"IMAGE", "Mode, rétroéclairage", "SON", "Sortie, égaliseur", "SYSTÈME", "Langue, date"};
        sys.add(set);
        for (int i = 0; i < sys.size(); i++) {
            addTile(sys.get(i), i);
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
                src = render(ban, FS * 2, FS * 9 / 8);   // 2x: crisp when the tile is focused
                a.tint = dominant(src);
                a.art = composeBanner(src, FS);
            } else {
                Bitmap icon = render(ri.loadIcon(pm), 192, 192);
                a.tint = dominant(icon);
                a.art = composeIcon(icon, a.tint, FS);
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
                a.updated = pi.lastUpdateTime < 946684800000L ? "Préinstallée" : df.format(new Date(pi.lastUpdateTime));
            } catch (Exception e) {
                a.version = "—";
                a.updated = "—";
            }
            out.add(a);
        }
        final List<String> fav = Arrays.asList(FAVOURITES);
        Collections.sort(out, new Comparator<AppInfo>() {
            @Override
            public int compare(AppInfo x, AppInfo y) {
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
            Tile t = Tile.app(this, FS, a.label, a.pkg, a.art, a.hero, a.tint);
            t.kind = a.category;
            t.info = new String[]{"VERSION", a.version, "MISE À JOUR", a.updated};
            final String pkg = a.pkg;
            t.action = () -> launch(pkg);
            addTile(t, first ? index : 0);
            if (pkg.equals(keep)) {
                sel[0] = index;
            }
            apps.add(t);
            index++;
        }
        sel[0] = Math.min(sel[0], Math.max(0, apps.size() - 1));
        focusName.bringToFront();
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
            return "Application";
        }
        switch (ai.category) {
            case ApplicationInfo.CATEGORY_GAME: return "Jeu";
            case ApplicationInfo.CATEGORY_AUDIO: return "Musique & audio";
            case ApplicationInfo.CATEGORY_VIDEO: return "Vidéo";
            case ApplicationInfo.CATEGORY_IMAGE: return "Photos";
            case ApplicationInfo.CATEGORY_SOCIAL: return "Social";
            case ApplicationInfo.CATEGORY_NEWS: return "Actualités";
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: return "Outils";
            default: return "Application";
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
        focusName.setText(cur.title);
        if (cur != heroTile) {
            heroTile = cur;
            swapHero(cur, animate);
        }
        hints.setZone(zone);
        kick();
    }

    private void applyHero(Tile t) {
        heroTitle.setText(t.title);
        heroSub.setText(t.pkg == null && t.getSub() != null ? t.kind + "  ·  " + t.getSub() : t.kind);
        actionBtn.set(t.verb, t.pkg != null);
        infoCards.set(t.info);
    }

    /** Live data changed under the focused tile (HDMI signal, IP): update without a transition. */
    private void refreshHero(Tile t) {
        if (t == heroTile) {
            applyHero(t);
        }
    }

    private void swapHero(final Tile t, boolean animate) {
        final View[] vs = {heroTitle, heroSub, actionBtn, infoCards};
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
        return sel[r] * (float) (IS + GAP);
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
            float ta = zone == r ? 1f : 0f;
            float d = ta - rowAlpha[r];
            rowAlpha[r] = Math.abs(d) < .002f ? ta : rowAlpha[r] + d * ks;
            moving |= rowAlpha[r] != ta;
            float ts = target(r);
            scroll[r] = Math.abs(ts - scroll[r]) < .3f ? ts : scroll[r] + (ts - scroll[r]) * ks;
            moving |= scroll[r] != ts;
        }
        tabs.setPos(rowAlpha[1] / Math.max(.001f, rowAlpha[0] + rowAlpha[1]));

        boolean appearing = false;
        Tile focused = current();
        for (int r = 0; r < 2; r++) {
            List<Tile> row = r == 0 ? apps : sys;
            float x = ANCHOR - scroll[r];
            // the inactive tab's row sinks and fades; the active one rises into place
            float lift = (1f - rowAlpha[r]) * (r == zone ? 34f : -22f);
            for (int i = 0; i < row.size(); i++) {
                Tile t = row.get(i);
                float tf = i == sel[r] ? 1f : 0f;
                float tr = (i == sel[r] && zone == r) ? 1f : 0f;
                float of = t.f, or = t.ring;
                t.f = Math.abs(tf - t.f) < .002f ? tf : t.f + (tf - t.f) * kf;
                t.ring = Math.abs(tr - t.ring) < .004f ? tr : t.ring + (tr - t.ring) * kf;
                moving |= t.f != tf || t.ring != tr || t.animating();
                float w = IS + (t.fw - IS) * t.f;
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
                t.setTranslationY(ROW_Y + (1f - e) * 40f + lift);
                float past = i < sel[r] ? .22f : 1f;   // tiles that scrolled past the anchor
                float va = e * past * rowAlpha[r];
                t.setAlpha(va);
                t.setVisibility(va < .004f ? View.INVISIBLE : View.VISIBLE);
                if (of != t.f || or != t.ring) {
                    if ((DBG & 4) == 0) {
                        t.invalidate();
                    }
                }
                if (t == focused) {
                    focusName.setTranslationX(x + w + 26f);
                    focusName.setTranslationY(lift + (w - FS) / 2f);
                    focusName.setAlpha(Math.max(0f, (t.f - .35f) / .65f) * e * rowAlpha[r]);
                }
                // the focused tile opens a gap for its name, like a console's icon row
                x += w + GAP + t.labelW * t.f;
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
                String sig = s.isConnected() ? "Connecté" : "Aucun signal";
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
        String date = new SimpleDateFormat("EEEE d MMMM", Locale.FRENCH).format(new Date());
        status.setClock(String.format(Locale.FRANCE, "%02d:%02d", h, now.get(Calendar.MINUTE)), date);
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
            date = d.substring(0, 1).toUpperCase(Locale.FRENCH) + d.substring(1);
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
            float tw = clock.measureText(time);
            c.drawText(time, right - tw, 48, clock);
            float dw = small.measureText(date);
            c.drawText(date, right - dw, 82, small);
            float x = right - Math.max(tw, dw) - 34;
            c.drawRect(x, 12, x + 1.5f, 78, small);
            x -= 30;
            float nw = small.measureText(net);
            c.drawText(net, x - nw, 42, small);
            Glyphs.drawNet(c, state, x - nw - 30, 34, 34, 0xFFF4F6FA, 0x40F4F6FA);
        }
    }

    /** Two tabs; a glass pill slides under the active one (position follows the row fade). */
    static final class TabsView extends View {
        private static final String[] NAMES = {"Applications", "Entrées & système"};
        private final TextPaint p = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float[] x = new float[2], w = new float[2];
        private float pos;

        TabsView(Context c) {
            super(c);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextSize(28);
            float cx = 0;
            for (int i = 0; i < 2; i++) {
                w[i] = p.measureText(NAMES[i]) + 52;
                x[i] = cx;
                cx += w[i] + 10;
            }
        }

        void setPos(float v) {
            if (Math.abs(v - pos) > .001f) {
                pos = v;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float px = x[0] + (x[1] - x[0]) * pos, pw = w[0] + (w[1] - w[0]) * pos;
            r.set(px, 6, px + pw, 58);
            pill.setStyle(Paint.Style.FILL);
            pill.setColor(0x2EFFFFFF);
            c.drawRoundRect(r, 26, 26, pill);
            pill.setStyle(Paint.Style.STROKE);
            pill.setStrokeWidth(1.5f);
            pill.setColor(0x33FFFFFF);
            c.drawRoundRect(r, 26, 26, pill);
            for (int i = 0; i < 2; i++) {
                float on = i == 0 ? 1f - pos : pos;
                p.setColor(Tile.blend(0x8CF4F6FA, 0xFFFFFFFF, on));
                c.drawText(NAMES[i], x[i] + 26, 42, p);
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

    /** A row of glass cards: small caps label over a value. */
    static final class InfoView extends View {
        private final TextPaint lab = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private final TextPaint val = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private Shader sheen;
        private String[] info = new String[0];

        InfoView(Context c) {
            super(c);
            lab.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            lab.setTextSize(18);
            lab.setLetterSpacing(.16f);
            lab.setColor(0x8CF4F6FA);
            val.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            val.setTextSize(30);
            val.setColor(0xFFF4F6FA);
            sheen = new LinearGradient(0, 0, 0, 124, 0x29FFFFFF, 0x0DFFFFFF, Shader.TileMode.CLAMP);
        }

        void set(String[] i) {
            info = i == null ? new String[0] : i;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float x = 0;
            for (int i = 0; i + 1 < info.length; i += 2) {
                String v = TextUtils.ellipsize(info[i + 1], val, 420, TextUtils.TruncateAt.END).toString();
                float cw = Math.max(250, Math.max(lab.measureText(info[i]), val.measureText(v)) + 64);
                r.set(x, 2, x + cw, 122);
                f.setStyle(Paint.Style.FILL);
                f.setShader(sheen);
                c.drawRoundRect(r, 22, 22, f);
                f.setShader(null);
                f.setStyle(Paint.Style.STROKE);
                f.setStrokeWidth(1.5f);
                f.setColor(0x2EFFFFFF);
                c.drawRoundRect(r, 22, 22, f);
                c.drawText(info[i], x + 32, 48, lab);
                c.drawText(v, x + 32, 94, val);
                x += cw + 18;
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
            p.setTextSize(24);
            p.setColor(0x99F4F6FA);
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
            String[] s = zone == 0 ? new String[]{"Ouvrir", "Infos de l'appli", "Naviguer", "Entrées & système"}
                    : new String[]{"Ouvrir", "Naviguer", "Applications", "Retour"};
            for (int i = 0; i < g.length; i++) {
                Glyphs.draw(c, g[i], x + 16, 22, 32, 0xB3F4F6FA);
                c.drawText(s[i], x + 42, 30, p);
                x += 42 + p.measureText(s[i]) + 44;
            }
        }
    }
}
