package com.tvhome.modern;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Settings for the console home, its idle screen and the TV basics, drawn in the home's
 * visual language: categories on the left, options on the right, one glass highlight that
 * glides to the focused line. LEFT/RIGHT change a value, OK toggles or runs, BACK steps out.
 */
public class SettingsActivity extends Activity implements Choreographer.FrameCallback {

    static final int TOGGLE = 0, CHOICE = 1, ACTION = 2, INFO = 3;

    /** One line in the options list. */
    static final class Opt {
        final int type;
        final String key, label, desc;
        int[] values;
        String[] names;
        Runnable action;
        Value info;

        Opt(int type, String key, String label, String desc) {
            this.type = type;
            this.key = key;
            this.label = label;
            this.desc = desc;
        }
    }

    interface Value {
        String get();
    }

    static final class Cat {
        final int glyph;
        final String title;
        final List<Opt> opts = new ArrayList<>();

        Cat(int glyph, String title) {
            this.glyph = glyph;
            this.title = title;
        }
    }

    private final List<Cat> cats = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Sfx sfx = new Sfx();
    private LightStage stage;
    private Panel panel;
    private int col = 0, cat = 0, row = 0;
    private float hlCat, hlRow, colMix;   // animated highlight positions
    private float scroll;                 // pixels the option list is scrolled up
    private boolean ticking;
    private long lastNanos;
    private String toast;
    private long toastAt;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fonts.init(this);
        FrameLayout root = new FrameLayout(this);
        stage = new LightStage(this);
        root.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        panel = new Panel(this);
        root.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        L.load(this);
        build();
        if ("lang".equals(getIntent().getStringExtra("section"))) {
            cat = cats.size() - 1;
            col = 1;
            hlCat = cat;
            colMix = 1f;
        }
        sfx.init(this);
        applySound();
        panel.setAlpha(0f);
        panel.setTranslationX(30);
        panel.animate().alpha(1f).translationX(0).setDuration(420)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        stage.setMotion(Prefs.on(this, Prefs.MOTION));
        stage.setParticles(Prefs.on(this, Prefs.PARTICLES));
        stage.start();
        handler.post(refresh);
        Updater.checkIfStale(this, panel::invalidate);
    }

    @Override
    protected void onPause() {
        super.onPause();
        stage.stop();
        handler.removeCallbacks(refresh);
    }

    @Override
    protected void onDestroy() {
        sfx.release();
        super.onDestroy();
    }

    private void applySound() {
        sfx.configure(Prefs.on(this, Prefs.SFX), Prefs.get(this, Prefs.SFX_LEVEL), false);
    }

    /** Live values (Wi-Fi, IP, uptime) repaint every 2 s while the screen is open. */
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            panel.invalidate();
            handler.postDelayed(this, 2000);
        }
    };

    // ------------------------------------------------------------------ model

    private Opt choice(String key, String label, String desc, int[] values, String[] names) {
        Opt o = new Opt(CHOICE, key, label, desc);
        o.values = values;
        o.names = names;
        return o;
    }

    private Opt toggle(String key, String label, String desc) {
        return new Opt(TOGGLE, key, label, desc);
    }

    private Opt action(String label, String desc, Runnable r) {
        Opt o = new Opt(ACTION, null, label, desc);
        o.action = r;
        return o;
    }

    private Opt info(String label, Value v) {
        Opt o = new Opt(INFO, null, label, null);
        o.info = v;
        return o;
    }

    private void build() {
        Cat idle = new Cat(Glyphs.MOON, L.t("Écran de veille", "Screensaver"));
        idle.opts.add(choice(Prefs.DREAM_MIN, L.t("Démarrer après", "Start after"), L.t("Sans activité sur l'accueil ou une appli, et quand rien ne joue.", "With no activity on the home or in an app, and nothing playing."),
                new int[]{1, 2, 3, 5, 10, 15, 30, 0},
                new String[]{"1 min", "2 min", "3 min", "5 min", "10 min", "15 min", "30 min", L.t("Jamais", "Never")}));
        idle.opts.add(choice(Prefs.SLEEP_MIN, L.t("Mise en veille du téléviseur", "TV standby"), L.t("Éteint l'écran après cette durée sans activité.", "Turns the screen off after this long without activity."),
                new int[]{30, 60, 120, 240, 0}, new String[]{"30 min", "1 h", "2 h", "4 h", L.t("Jamais", "Never")}));
        idle.opts.add(toggle(Prefs.DREAM_ANIM, L.t("Ciel animé", "Animated sky"), L.t("Un ciel qui suit l'heure du jour et dérive lentement derrière l'horloge.", "A sky that follows the time of day and drifts slowly behind the clock.")));
        idle.opts.add(toggle(Prefs.DREAM_PRAYERS, L.t("Heures de prière", "Prayer times"), L.t("Les cinq prières de Rabat-Salé sous la date.", "The five Rabat-Salé prayer times under the date.")));
        idle.opts.add(toggle(Prefs.DREAM_HIJRI, L.t("Date hégirienne", "Hijri date"), L.t("La date du calendrier hégirien sous la date du jour.", "The Hijri calendar date under today's date.")));
        idle.opts.add(choice(Prefs.DREAM_DIM, L.t("Luminosité", "Brightness"), L.t("Plus doux la nuit, et protège la dalle des marques.", "Softer at night, and protects the panel from burn-in."),
                new int[]{0, 1, 2}, new String[]{L.t("Normale", "Normal"), L.t("Douce", "Soft"), L.t("Très douce", "Very soft")}));
        idle.opts.add(action(L.t("Aperçu", "Preview"), L.t("Lance l'écran de veille maintenant. Une touche le ferme.", "Starts the screensaver now. Any key closes it."), this::previewDream));
        cats.add(idle);

        Cat sound = new Cat(Glyphs.SOUND, L.t("Sons", "Sounds"));
        sound.opts.add(toggle(Prefs.SFX, L.t("Effets sonores", "Sound effects"), L.t("Les sons doux quand on navigue et qu'on ouvre une appli.", "The soft sounds when you move and open an app.")));
        sound.opts.add(choice(Prefs.SFX_LEVEL, L.t("Volume des effets", "Effects volume"), L.t("Indépendant du volume du téléviseur.", "Separate from the TV volume."),
                new int[]{1, 2, 3}, new String[]{L.t("Doux", "Soft"), L.t("Moyen", "Medium"), L.t("Fort", "Loud")}));
        sound.opts.add(toggle(Prefs.SFX_INTRO, L.t("Son d'accueil", "Welcome sound"), L.t("Un accord lent quand l'accueil s'affiche après le démarrage.", "A slow chord when the home appears after start-up.")));
        cats.add(sound);

        Cat disp = new Cat(Glyphs.DISPLAY, L.t("Affichage", "Display"));
        disp.opts.add(choice(Prefs.CLOCK24, L.t("Format de l'heure", "Time format"), L.t("Pour l'accueil et l'écran de veille.", "For the home and the screensaver."),
                new int[]{1, 0}, new String[]{"24 h · 18:30", "12 h · 6:30 PM"}));
        disp.opts.add(toggle(Prefs.SHOW_DATE, L.t("Date sous l'heure", "Date under the time"), L.t("Affiche le jour et la date en haut à droite.", "Shows the day and date at the top right.")));
        disp.opts.add(toggle(Prefs.MOTION, L.t("Fond animé", "Animated background"), L.t("Lumières et vagues qui bougent lentement. Désactivé : fond fixe.", "Lights and waves that move slowly. Off: a still background.")));
        disp.opts.add(toggle(Prefs.PARTICLES, L.t("Particules", "Particles"), L.t("Poussière de lumière qui flotte devant le fond.", "Specks of light floating in front of the background.")));
        cats.add(disp);

        Cat net = new Cat(Glyphs.WIFI, L.t("Réseau", "Network"));
        Opt wifi = new Opt(TOGGLE, "#wifi", "Wi-Fi", L.t("Active ou coupe le Wi-Fi du téléviseur.", "Turns the TV's Wi-Fi on or off."));
        net.opts.add(wifi);
        net.opts.add(info(L.t("Connexion", "Connection"), this::netName));
        net.opts.add(info(L.t("Adresse IP", "IP address"), this::ip));
        net.opts.add(info("Signal", this::signal));
        net.opts.add(action(L.t("Paramètres réseau", "Network settings"), L.t("Réseaux, mots de passe, Ethernet, proxy.", "Networks, passwords, Ethernet, proxy."), () -> start(
                "com.cvte.settings", "com.cvte.settings.Settings$NetworkSettings", Settings.ACTION_WIFI_SETTINGS)));
        cats.add(net);

        Cat priv = new Cat(Glyphs.SHIELD, L.t("Confidentialité", "Privacy"));
        priv.opts.add(toggle(Prefs.ADBLOCK, L.t("Bloquer les publicités", "Block ads"),
                L.t("Coupe les régies publicitaires et les traqueurs de toutes les applis. YouTube garde son propre blocage.",
                        "Blocks ad networks and trackers in every app. YouTube keeps its own blocker.")));
        cats.add(priv);

        Cat sys = new Cat(Glyphs.INFO, L.t("Système", "System"));
        sys.opts.add(info(L.t("Modèle", "Model"), () -> Build.MANUFACTURER + " " + Build.MODEL));
        sys.opts.add(info("Android", () -> Build.VERSION.RELEASE + " · API " + Build.VERSION.SDK_INT));
        sys.opts.add(info(L.t("Stockage libre", "Free storage"), this::storage));
        sys.opts.add(info(L.t("Mémoire libre", "Free memory"), this::memory));
        sys.opts.add(info(L.t("Allumé depuis", "Up for"), this::uptime));
        sys.opts.add(info(L.t("Version", "Version"), () -> Updater.installedVersion(this)));
        sys.opts.add(info(L.t("Mise à jour", "Update"), Updater::status));
        sys.opts.add(action(L.t("Vérifier les mises à jour", "Check for updates"),
                L.t("Cherche la dernière version sur GitHub. Si elle est prête, OK l'installe.",
                        "Looks for the newest release on GitHub. If one is ready, OK installs it."),
                this::updateAction));
        sys.opts.add(action(L.t("Paramètres du téléviseur", "TV settings"), L.t("Image, son, sources, langue, date et heure.", "Picture, sound, sources, language, date and time."),
                () -> start("com.cvte.settings", "com.cvte.settings.Settings", Settings.ACTION_SETTINGS)));
        sys.opts.add(action(L.t("Toutes les applications", "All apps"), L.t("Forcer l'arrêt, vider le cache, désinstaller.", "Force stop, clear cache, uninstall."),
                () -> start(null, null, Settings.ACTION_APPLICATION_SETTINGS)));
        cats.add(sys);

        Cat lang = new Cat(Glyphs.LANG, L.t("Langue", "Language"));
        lang.opts.add(choice(Prefs.LANG, L.t("Langue de l'accueil", "Home language"),
                L.t("Pour l'accueil et ses réglages. L'arabe viendra avec une mise en page de droite à gauche.",
                        "For the home and its settings. Arabic will come with a right-to-left layout."),
                new int[]{0, 1}, L.NAMES));
        lang.opts.add(action(L.t("Langue du téléviseur", "TV language"),
                L.t("La langue des menus du téléviseur et des applis.", "The language of the TV menus and the apps."),
                () -> start(null, null, Settings.ACTION_LOCALE_SETTINGS)));
        cats.add(lang);
    }

    // ------------------------------------------------------------------ values

    private int index(Opt o) {
        int v = Prefs.get(this, o.key);
        for (int i = 0; i < o.values.length; i++) {
            if (o.values[i] == v) {
                return i;
            }
        }
        return 0;
    }

    private boolean isOn(Opt o) {
        if ("#wifi".equals(o.key)) {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            return wm != null && wm.isWifiEnabled();
        }
        return Prefs.on(this, o.key);
    }

    String valueText(Opt o) {
        switch (o.type) {
            case CHOICE:
                return o.names[index(o)];
            case INFO:
                try {
                    return o.info.get();
                } catch (Exception e) {
                    return "—";
                }
            default:
                return "";
        }
    }

    private void change(Opt o, int d) {
        if (o.type == CHOICE) {
            int i = index(o) + d;
            if (i < 0 || i >= o.values.length) {
                sfx.play(Sfx.BUMP);
                return;
            }
            Prefs.put(this, o.key, o.values[i]);
            sfx.play(Sfx.MOVE);
        } else if (o.type == TOGGLE) {
            boolean target = d == 0 ? !isOn(o) : d > 0;
            if (target == isOn(o)) {
                sfx.play(Sfx.BUMP);
                return;
            }
            if ("#wifi".equals(o.key)) {
                setWifi(target);
            } else {
                Prefs.put(this, o.key, target ? 1 : 0);
                if (Prefs.ADBLOCK.equals(o.key)) {
                    say(target ? L.t("Publicités bloquées", "Ads blocked") : L.t("Publicités autorisées", "Ads allowed"));
                }
            }
            if (Prefs.SFX.equals(o.key) || Prefs.SFX_LEVEL.equals(o.key)) {
                applySound();
            }
            sfx.play(Sfx.SELECT);
        }
        if (Prefs.LANG.equals(o.key)) {
            L.load(this);
            Intent again = new Intent(this, SettingsActivity.class).putExtra("section", "lang");
            finish();
            startActivity(again);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            return;
        }
        if (Prefs.SFX_LEVEL.equals(o.key)) {
            applySound();
            sfx.play(Sfx.SELECT);   // let the new level be heard
        }
        if (Prefs.PARTICLES.equals(o.key) || Prefs.MOTION.equals(o.key)) {
            onResume();
        }
        panel.invalidate();
    }

    @SuppressWarnings("deprecation")
    private void setWifi(boolean on) {
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        boolean ok = wm != null && wm.setWifiEnabled(on);
        say(ok ? (on ? L.t("Wi-Fi activé", "Wi-Fi on") : L.t("Wi-Fi coupé", "Wi-Fi off")) : L.t("Le système a refusé : ouvrez Paramètres réseau", "The system refused: open Network settings"));
        handler.postDelayed(panel::invalidate, 1500);
    }

    private void say(String s) {
        toast = s;
        toastAt = SystemClock.uptimeMillis();
        kick();
    }

    private NetworkCapabilities caps() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        return cm.getNetworkCapabilities(cm.getActiveNetwork());
    }

    private String netName() {
        NetworkCapabilities c = caps();
        if (c == null) {
            return L.t("Hors ligne", "Offline");
        }
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            return L.t("Câble Ethernet", "Ethernet cable");
        }
        if (Build.VERSION.SDK_INT >= 29 && c.getTransportInfo() instanceof WifiInfo) {
            String s = ((WifiInfo) c.getTransportInfo()).getSSID();
            if (s != null && !s.contains("unknown ssid")) {
                return s.replace("\"", "");
            }
        }
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        String s = wm == null ? null : wm.getConnectionInfo().getSSID();
        return s == null || s.contains("unknown ssid") ? "Wi-Fi" : s.replace("\"", "");
    }

    private String ip() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        LinkProperties lp = cm.getLinkProperties(cm.getActiveNetwork());
        if (lp != null) {
            for (LinkAddress la : lp.getLinkAddresses()) {
                String h = la.getAddress().getHostAddress();
                if (h != null && h.indexOf(':') < 0) {
                    return h;
                }
            }
        }
        return "—";
    }

    private String signal() {
        NetworkCapabilities c = caps();
        if (c == null) {
            return "—";
        }
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            return L.t("Câble", "Cable");
        }
        int rssi = c.getSignalStrength();
        String q = rssi > -58 ? L.t("Excellent", "Excellent") : rssi > -67 ? L.t("Bon", "Good") : rssi > -76 ? L.t("Moyen", "Medium") : L.t("Faible", "Weak");
        return q + " · " + rssi + " dBm";
    }

    private String storage() {
        StatFs s = new StatFs(Environment.getDataDirectory().getPath());
        return gb(s.getAvailableBytes()) + L.t(" sur ", " of ") + gb(s.getTotalBytes());
    }

    private String memory() {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
        return gb(mi.availMem) + L.t(" sur ", " of ") + gb(mi.totalMem);
    }

    private static String gb(long b) {
        return String.format(Locale.FRANCE, "%.1f Go", b / 1e9);
    }

    private String uptime() {
        long m = SystemClock.elapsedRealtime() / 60000;
        return m < 60 ? m + " min" : (m / 60) + " h " + String.format(Locale.FRANCE, "%02d", m % 60);
    }

    private void updateAction() {
        if (Updater.state == Updater.READY && !Updater.canInstall(this)) {
            say(L.t("Autorisez l'installation pour l'accueil", "Allow installs for Home"));
            Updater.openUnknownSources(this);
            return;
        }
        Updater.action(this, panel::invalidate);
    }

    private void previewDream() {
        // SystemUI's Somnambulator starts the configured dream; fall back to the dream settings
        if (!start("com.android.systemui", "com.android.systemui.Somnambulator", null)) {
            start(null, null, Settings.ACTION_DREAM_SETTINGS);
        }
    }

    private boolean start(String pkg, String cls, String action) {
        try {
            Intent i = new Intent();
            if (action != null) {
                i.setAction(action);
            }
            if (pkg != null) {
                i.setComponent(new ComponentName(pkg, cls));
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (Throwable t) {
            if (pkg != null && action != null) {
                return start(null, null, action);
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean ours = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_BACK;
        if (!ours) {
            return super.dispatchKeyEvent(e);
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            onKey(k, e.getRepeatCount());
        }
        return true;
    }

    private void onKey(int k, int repeat) {
        List<Opt> opts = cats.get(cat).opts;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int d = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1;
                if (col == 0) {
                    int n = cat + d;
                    if (n < 0 || n >= cats.size()) {
                        if (repeat == 0) sfx.play(Sfx.BUMP);
                        return;
                    }
                    cat = n;
                    row = 0;
                    hlRow = 0;
                } else {
                    int n = row + d;
                    if (n < 0 || n >= opts.size()) {
                        if (repeat == 0) sfx.play(Sfx.BUMP);
                        return;
                    }
                    row = n;
                }
                stage.nudge(d);
                sfx.play(Sfx.MOVE);
                break;
            }
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (col == 0) {
                    col = 1;
                    sfx.play(Sfx.ROW);
                } else {
                    change(opts.get(row), +1);
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (col == 1) {
                    Opt o = opts.get(row);
                    if (o.type == CHOICE || o.type == TOGGLE) {
                        change(o, -1);
                    } else {
                        col = 0;
                        sfx.play(Sfx.BACK);
                    }
                } else if (repeat == 0) {
                    sfx.play(Sfx.BUMP);
                }
                break;
            case KeyEvent.KEYCODE_BACK:
                if (repeat != 0) {
                    return;
                }
                if (col == 1) {
                    col = 0;
                    sfx.play(Sfx.BACK);
                } else {
                    sfx.play(Sfx.BACK);
                    finish();
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                }
                break;
            default:   // OK
                if (repeat != 0) {
                    return;
                }
                if (col == 0) {
                    col = 1;
                    sfx.play(Sfx.ROW);
                    break;
                }
                Opt o = opts.get(row);
                if (o.type == TOGGLE) {
                    change(o, 0);
                } else if (o.type == CHOICE) {
                    int i = index(o);
                    change(o, i + 1 < o.values.length ? 1 : -i);   // OK cycles round
                } else if (o.type == ACTION) {
                    sfx.play(Sfx.SELECT);
                    handler.postDelayed(o.action, 150);
                }
        }
        kick();
    }

    // ------------------------------------------------------------------ motion

    private void kick() {
        panel.invalidate();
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
        float k = 1f - (float) Math.exp(-dt / .07f);
        boolean moving = false;
        float tc = cat, tr = row, tm = col;
        hlCat = Math.abs(tc - hlCat) < .002f ? tc : hlCat + (tc - hlCat) * k;
        hlRow = Math.abs(tr - hlRow) < .002f ? tr : hlRow + (tr - hlRow) * k;
        colMix = Math.abs(tm - colMix) < .002f ? tm : colMix + (tm - colMix) * k;
        float ft = LIST_Y + hlRow * OPT_H;
        scroll = ft + OPT_H > 960 ? ft + OPT_H - 960 : (ft < LIST_Y ? ft - LIST_Y : 0f);
        moving = hlCat != tc || hlRow != tr || colMix != tm
                || (toast != null && SystemClock.uptimeMillis() - toastAt < 2600);
        panel.invalidate();
        if (moving) {
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            ticking = false;
        }
    }

    // ------------------------------------------------------------------ drawing

    private static final int LEFT_X = 120, LIST_Y = 250, CAT_H = 84, CAT_W = 470;
    private static final int OPT_X = 680, OPT_W = 1120, OPT_H = 92;

    final class Panel extends View {
        private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint value = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint head = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Panel(Context c) {
            super(c);
            title.setTypeface(Fonts.get("sans-serif-light"));
            title.setTextSize(64);
            title.setLetterSpacing(-.01f);
            title.setColor(0xFFFFFFFF);
            label.setTypeface(Fonts.get("sans-serif-medium"));
            label.setTextSize(29);
            value.setTypeface(Fonts.get("sans-serif"));
            value.setTextSize(28);
            small.setTypeface(Fonts.get("sans-serif"));
            small.setTextSize(24);
            head.setTypeface(Fonts.get("sans-serif-medium"));
            head.setTextSize(20);
            head.setLetterSpacing(.14f);
            head.setColor(0x80F4F6FA);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(1.5f);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawText(L.t("Réglages", "Settings"), LEFT_X, 150, title);
            small.setColor(0x8CF4F6FA);
            c.drawText(L.t("Accueil · écran de veille · téléviseur", "Home · screensaver · TV"), LEFT_X + 2, 192, small);

            // left: categories
            float hy = LIST_Y + hlCat * CAT_H;
            r.set(LEFT_X - 18, hy, LEFT_X - 18 + CAT_W, hy + CAT_H - 12);
            Glass.selected(c, r, (CAT_H - 12) / 2f, 1f);
            Glass.focus(c, r, (CAT_H - 12) / 2f, 1f - colMix);
            for (int i = 0; i < cats.size(); i++) {
                Cat ct = cats.get(i);
                float y = LIST_Y + i * CAT_H;
                boolean on = i == cat;
                int ink = on ? 0xFFFFFFFF : 0x99F4F6FA;
                Glyphs.draw(c, ct.glyph, LEFT_X + 24, y + (CAT_H - 12) / 2f, 34, ink);
                label.setColor(ink);
                c.drawText(ct.title, LEFT_X + 70, y + (CAT_H - 12) / 2f + 10, label);
            }

            // right: options of the current category, on one smoked-glass card
            List<Opt> opts = cats.get(cat).opts;
            float alpha = .55f + .45f * colMix;
            c.drawText(cats.get(cat).title.toUpperCase(), OPT_X - 4, LIST_Y - 34, head);
            // the card stays put; a long list scrolls inside it
            float cardBottom = Math.min(LIST_Y + opts.size() * OPT_H + 2, 962);
            r.set(OPT_X - 40, LIST_Y - 12, OPT_X - 40 + OPT_W + 32, cardBottom);
            Glass.card(c, r, 30);
            float top = LIST_Y - scroll;
            c.save();
            c.clipRect(OPT_X - 60, LIST_Y - 14, 1920, 970);
            fill.setShader(null);
            fill.setColor(0x14FFFFFF);
            for (int i = 1; i < opts.size(); i++) {
                float yy = top + i * OPT_H - 7;
                c.drawRect(OPT_X - 4, yy, OPT_X - 24 + OPT_W - 24, yy + 1.5f, fill);
            }
            if (col == 1 || colMix > .01f) {
                float ry = top + hlRow * OPT_H;
                r.set(OPT_X - 28, ry - 2, OPT_X - 28 + OPT_W + 8, ry + OPT_H - 12);
                Glass.focus(c, r, 20, colMix);
            }
            for (int i = 0; i < opts.size(); i++) {
                Opt o = opts.get(i);
                float y = top + i * OPT_H;
                float mid = y + (OPT_H - 12) / 2f;
                boolean foc = col == 1 && i == row;
                int ink = foc ? 0xFFFFFFFF : (int) (0xD0 * alpha) << 24 | 0xF4F6FA;
                label.setColor(o.type == INFO ? (foc ? 0xFFFFFFFF : (int) (0x99 * alpha) << 24 | 0xF4F6FA) : ink);
                c.drawText(o.label, OPT_X, mid + 10, label);
                float right = OPT_X - 24 + OPT_W - 32;
                if (o.type == TOGGLE) {
                    Glass.toggle(c, right - 76, mid - 20, isOn(o), foc);
                } else if (o.type == CHOICE) {
                    String v = valueText(o);
                    value.setColor(foc ? 0xFFFFFFFF : 0xB3F4F6FA);
                    float vw = value.measureText(v);
                    c.drawText(v, right - 34 - vw, mid + 10, value);
                    if (foc) {
                        int idx = index(o);
                        chevron(c, right - 46 - vw - 26, mid, -1, idx > 0);
                        chevron(c, right - 12, mid, 1, idx < o.values.length - 1);
                    }
                } else if (o.type == INFO) {
                    String v = TextUtils.ellipsize(valueText(o), value, 560, TextUtils.TruncateAt.END).toString();
                    value.setColor(foc ? 0xFFFFFFFF : 0xD9F4F6FA);
                    c.drawText(v, right - value.measureText(v), mid + 10, value);
                } else {
                    chevron(c, right - 8, mid, 1, foc);
                }
            }
            c.restore();

            // description of the focused option
            if (col == 1) {
                Opt o = opts.get(row);
                if (o.desc != null) {
                    small.setColor(0xB3F4F6FA);
                    c.drawText(o.desc, OPT_X, 1000, small);
                }
            } else {
                small.setColor(0x80F4F6FA);
                c.drawText(L.t("OK ou Droite pour entrer  ·  Retour pour revenir à l'accueil", "OK or Right to enter  ·  Back to return home"), OPT_X, 1000, small);
            }

            // transient message
            if (toast != null) {
                float age = (SystemClock.uptimeMillis() - toastAt) / 2600f;
                if (age < 1f) {
                    float a = Math.min(1f, Math.min(age * 6f, (1f - age) * 5f));
                    float tw = value.measureText(toast) + 64;
                    r.set(1800 - tw, 72, 1800, 136);
                    Glass.pill(c, r, a);
                    value.setColor(((int) (255 * a) << 24) | 0xFFFFFF);
                    c.drawText(toast, 1800 - tw + 32, 114, value);
                } else {
                    toast = null;
                }
            }
        }

        private void drawSwitch(Canvas c, float x, float y, boolean on, boolean foc) {
            r.set(x, y, x + 76, y + 40);
            fill.setColor(on ? 0xFFF4F6FA : 0x33FFFFFF);
            c.drawRoundRect(r, 20, 20, fill);
            fill.setColor(on ? 0xFF1A2030 : (foc ? 0xFFFFFFFF : 0xB3FFFFFF));
            c.drawCircle(on ? x + 56 : x + 20, y + 20, 14, fill);
        }

        private void chevron(Canvas c, float cx, float cy, int dir, boolean enabled) {
            line.setColor(enabled ? 0xE6FFFFFF : 0x40FFFFFF);
            line.setStrokeWidth(3f);
            line.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(cx - 5 * dir, cy - 9, cx + 4 * dir, cy, line);
            c.drawLine(cx + 4 * dir, cy, cx - 5 * dir, cy + 9, line);
            line.setStrokeWidth(1.5f);
        }
    }
}
