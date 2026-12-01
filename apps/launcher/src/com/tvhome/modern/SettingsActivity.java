package com.tvhome.modern;

import android.app.Activity;
import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Réglages: every setting of the TV in one place, drawn in the home's visual language.
 *
 * The left sidebar holds the sections in three groups (the home, the TV, the system); the right side
 * shows the focused section under a large header, its options on one smoked-glass card. The vendor's
 * own pages (Bluetooth pairing, accounts, date and time, common settings, picture and sound menu) are
 * reached from here, so nothing the old "Paramètres du téléviseur" offered is lost; Bluetooth, date and
 * time, network and power also show their live state natively.
 *
 * Keys: UP/DOWN move, RIGHT or OK enter a section, LEFT/RIGHT change a value, OK toggles or runs,
 * BACK steps out.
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
        final int glyph, tint;
        final String title, sub, id;
        String group;
        final List<Opt> opts = new ArrayList<>();

        Cat(String id, int glyph, int tint, String title, String sub) {
            this.id = id;
            this.glyph = glyph;
            this.tint = tint;
            this.title = title;
            this.sub = sub;
        }
    }

    private final List<Cat> cats = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Sfx sfx = new Sfx();
    private LightStage stage;
    private Panel panel;
    private int col = 0, cat = 0, row = 0;
    private float hlCat, hlRow, colMix;   // animated highlight positions
    private float scroll, catScroll;      // pixels the option list / the sidebar is scrolled up
    private float swap = 1f;              // 0 -> 1 while a new section's header settles in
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
        String section = getIntent().getStringExtra("section");
        if (section != null) {
            for (int i = 0; i < cats.size(); i++) {
                if (section.equals(cats.get(i).id)) {
                    cat = i;
                    col = 1;
                    hlCat = cat;
                    colMix = 1f;
                }
            }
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

    /** Live values (Wi-Fi, IP, Bluetooth, clock) repaint every 2 s while the screen is open. */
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

    private Cat add(String group, Cat c) {
        c.group = group;
        cats.add(c);
        return c;
    }

    private static final String CVTE = "com.cvte.settings", CVS = "com.cvte.settings.Settings";

    private void build() {
        String gHome = L.t("Accueil", "Home"), gTv = L.t("Téléviseur", "TV"), gSys = L.t("Système", "System");

        // ---- home
        Cat idle = add(gHome, new Cat("idle", Glyphs.MOON, 0xFF5B5FD8, L.t("Écran de veille", "Screensaver"),
                L.t("Ce qui s'affiche quand personne ne regarde", "What shows when nobody is watching")));
        idle.opts.add(choice(Prefs.DREAM_MIN, L.t("Démarrer après", "Start after"), L.t("Sans activité sur l'accueil ou une appli, et quand rien ne joue.", "With no activity on the home or in an app, and nothing playing."),
                new int[]{1, 2, 3, 5, 10, 15, 30, 0},
                new String[]{"1 min", "2 min", "3 min", "5 min", "10 min", "15 min", "30 min", L.t("Jamais", "Never")}));
        idle.opts.add(choice(Prefs.SLEEP_MIN, L.t("Mise en veille du téléviseur", "TV standby"), L.t("Éteint l'écran après cette durée sans activité.", "Turns the screen off after this long without activity."),
                new int[]{30, 60, 120, 240, 0}, new String[]{"30 min", "1 h", "2 h", "4 h", L.t("Jamais", "Never")}));
        idle.opts.add(toggle(Prefs.DREAM_PRAYERS, L.t("Heures de prière", "Prayer times"), L.t("Les cinq prières de Rabat-Salé, la prochaine mise en avant.", "The five Rabat-Salé prayer times, the next one highlighted.")));
        idle.opts.add(toggle(Prefs.DREAM_HIJRI, L.t("Date hégirienne", "Hijri date"), L.t("La date du calendrier hégirien sous la date du jour.", "The Hijri calendar date under today's date.")));
        idle.opts.add(choice(Prefs.DREAM_DIM, L.t("Luminosité", "Brightness"), L.t("Plus doux la nuit, et protège la dalle des marques.", "Softer at night, and protects the panel from burn-in."),
                new int[]{0, 1, 2}, new String[]{L.t("Normale", "Normal"), L.t("Douce", "Soft"), L.t("Très douce", "Very soft")}));
        idle.opts.add(action(L.t("Aperçu", "Preview"), L.t("Lance l'écran de veille maintenant. Une touche le ferme.", "Starts the screensaver now. Any key closes it."), this::previewDream));

        Cat disp = add(gHome, new Cat("display", Glyphs.DISPLAY, 0xFF3D7BD9, L.t("Affichage", "Display"),
                L.t("L'horloge, le fond et les lumières de l'accueil", "The home's clock, background and lights")));
        disp.opts.add(choice(Prefs.CLOCK24, L.t("Format de l'heure", "Time format"), L.t("Pour l'accueil et l'écran de veille.", "For the home and the screensaver."),
                new int[]{1, 0}, new String[]{"24 h · 18:30", "12 h · 6:30 PM"}));
        disp.opts.add(toggle(Prefs.SHOW_DATE, L.t("Date sous l'heure", "Date under the time"), L.t("Affiche le jour et la date en haut à droite.", "Shows the day and date at the top right.")));
        disp.opts.add(toggle(Prefs.MOTION, L.t("Fond animé", "Animated background"), L.t("La lumière bouge lentement. Désactivé : fond fixe.", "The light moves slowly. Off: a still background.")));
        disp.opts.add(toggle(Prefs.PARTICLES, L.t("Particules", "Particles"), L.t("Poussière de lumière qui flotte devant le fond.", "Specks of light floating in front of the background.")));
        disp.opts.add(choice(Prefs.DISP_MODE, L.t("Résolution et fréquence", "Resolution and refresh rate"),
                L.t("L'image de l'interface. 120 Hz : plus fluide ; 60 Hz : le plus compatible.", "The interface picture. 120 Hz: smoother; 60 Hz: most compatible."),
                new int[]{1080060, 1080120, 1080030, 720060, 720120},
                new String[]{"1080p · 60 Hz", "1080p · 120 Hz", "1080p · 30 Hz", "720p · 60 Hz", "720p · 120 Hz"}));
        disp.opts.add(toggle(Prefs.UHD, L.t("Vidéo 4K", "4K video"),
                L.t("Indique aux lecteurs (YouTube, Stremio…) que l'écran est 4K, pour qu'ils proposent la 2160p.",
                        "Tells players (YouTube, Stremio…) the panel is 4K, so they offer 2160p.")));
        disp.opts.add(action(L.t("Fond d'écran du système", "System wallpaper"), L.t("Le fond des menus du téléviseur.", "The background of the TV's own menus."),
                () -> start(CVTE, "com.cvte.settings.wallpaper.statical.activity.StaticalWpActivity", null)));

        Cat sound = add(gHome, new Cat("sound", Glyphs.SOUND, 0xFFB0569E, L.t("Sons", "Sounds"),
                L.t("Les effets sonores de l'accueil", "The home's sound effects")));
        sound.opts.add(toggle(Prefs.SFX, L.t("Effets sonores", "Sound effects"), L.t("Les sons doux quand on navigue et qu'on ouvre une appli.", "The soft sounds when you move and open an app.")));
        sound.opts.add(choice(Prefs.SFX_LEVEL, L.t("Volume des effets", "Effects volume"), L.t("Indépendant du volume du téléviseur.", "Separate from the TV volume."),
                new int[]{1, 2, 3}, new String[]{L.t("Doux", "Soft"), L.t("Moyen", "Medium"), L.t("Fort", "Loud")}));
        sound.opts.add(toggle(Prefs.SFX_INTRO, L.t("Son d'accueil", "Welcome sound"), L.t("Un accord lent quand l'accueil s'affiche après le démarrage.", "A slow chord when the home appears after start-up.")));

        Cat music = add(gHome, new Cat("music", Glyphs.MUSIC, 0xFF1DB954, L.t("Musique", "Music"),
                L.t("Ce que fait l'accueil quand la musique joue", "What the home does while music plays")));
        music.opts.add(toggle(Prefs.MUSIC_COLOR, L.t("Couleur de la pochette", "Cover colour"),
                L.t("La lumière de l'accueil prend la couleur principale de la pochette.", "The home's light takes the main colour of the cover.")));
        music.opts.add(choice(Prefs.MUSIC_BEAT, L.t("Particules au rythme", "Particles to the beat"),
                L.t("Les particules battent avec les basses de la musique.", "The particles pulse with the music's bass."),
                new int[]{0, 1, 2, 3}, new String[]{L.t("Non", "Off"), L.t("Doux", "Soft"), L.t("Vif", "Lively"), L.t("Fort", "Strong")}));
        music.opts.add(toggle(Prefs.MUSIC_STOP, L.t("Arrêter en ouvrant une appli", "Stop when opening an app"),
                L.t("Ouvrir une autre appli depuis l'accueil arrête et ferme Spotify ou YouTube Music.", "Opening another app from the home stops and closes Spotify or YouTube Music.")));

        Cat lang = add(gHome, new Cat("lang", Glyphs.LANG, 0xFF4E8FA8, L.t("Langue et saisie", "Language and input"),
                L.t("La langue des menus et le clavier", "The menu language and the keyboard")));
        lang.opts.add(choice(Prefs.LANG, L.t("Langue de l'accueil", "Home language"),
                L.t("Pour l'accueil et ses réglages.", "For the home and its settings."), new int[]{0, 1}, L.NAMES));
        lang.opts.add(action(L.t("Langue du téléviseur", "TV language"), L.t("La langue des menus du téléviseur et des applis.", "The language of the TV menus and the apps."),
                () -> start(CVTE, CVS + "$LocaleSettings", Settings.ACTION_LOCALE_SETTINGS)));
        lang.opts.add(action(L.t("Clavier", "Keyboard"), L.t("La méthode de saisie et ses langues.", "The input method and its languages."),
                () -> start(CVTE, "com.cvte.settings.InputMethodLanguageActivity", Settings.ACTION_INPUT_METHOD_SETTINGS)));

        // ---- TV
        Cat pic = add(gTv, new Cat("picture", Glyphs.PICTURE, 0xFFD08A3C, L.t("Image et son", "Picture and sound"),
                L.t("Modes d'image, son, format et source", "Picture modes, sound, format and source")));
        pic.opts.add(action(L.t("Image", "Picture"), L.t("Mode d'image, rétroéclairage, contraste, couleurs. S'ouvre par-dessus l'écran.", "Picture mode, backlight, contrast, colours. Opens over the screen."),
                () -> tvMenu("com.cvte.intent.action.TV_MENU")));
        pic.opts.add(action(L.t("Son", "Sound"), L.t("Mode audio, égaliseur, sortie audio. Dans le même menu, onglet Son.", "Sound mode, equaliser, audio output. Same menu, Sound tab."),
                () -> tvMenu("com.cvte.intent.action.TV_MENU")));
        pic.opts.add(action(L.t("Format de l'image", "Aspect ratio"), L.t("16:9, 4:3, zoom, automatique.", "16:9, 4:3, zoom, automatic."),
                () -> tvMenu("com.cvte.intent.action.ASPECT_RATIO")));
        pic.opts.add(action(L.t("Source d'entrée", "Input source"), L.t("HDMI 1 à 3, TV, AV.", "HDMI 1 to 3, TV, AV."),
                () -> tvMenu("com.cvte.intent.SHOW_INPUT")));
        pic.opts.add(action(L.t("Réglages avancés de l'image", "Advanced TV settings"), L.t("Le menu complet du téléviseur.", "The TV's full menu."),
                () -> start("com.cvte.tv.setting", "com.cvte.tv.setting.TvSettingActivity", null)));

        Cat power = add(gTv, new Cat("power", Glyphs.POWER, 0xFFD0524B, L.t("Alimentation", "Power"),
                L.t("Ce que fait le bouton marche de la télécommande", "What the remote's power button does")));
        power.opts.add(choice(Prefs.POWER_SHORT, L.t("Un appui", "One press"),
                L.t("Veille : rallumage instantané. Éteindre : arrêt complet, démarrage plus long.", "Standby: wakes instantly. Power off: full shutdown, slower start."),
                new int[]{0, 1}, new String[]{L.t("Veille", "Standby"), L.t("Éteindre", "Power off")}));
        power.opts.add(choice(Prefs.POWER_LONG, L.t("Appui long", "Long press"),
                L.t("Maintenir le bouton une seconde.", "Hold the button for a second."),
                new int[]{0, 1, 2}, new String[]{L.t("Éteindre", "Power off"), L.t("Menu d'arrêt", "Power menu"), L.t("Rien", "Nothing")}));
        power.opts.add(action(L.t("Mettre en veille maintenant", "Standby now"), null, () -> Bye.start(this, Bye.SLEEP)));
        power.opts.add(action(L.t("Redémarrer", "Restart"), L.t("Redémarre le téléviseur.", "Restarts the TV."), () -> Bye.start(this, Bye.REBOOT)));
        power.opts.add(action(L.t("Éteindre", "Power off"), L.t("Arrêt complet. Le bouton marche le rallume.", "Full shutdown. The power button turns it back on."), () -> Bye.start(this, Bye.OFF)));

        Cat bt = add(gTv, new Cat("bt", Glyphs.BT, 0xFF3E8BD9, "Bluetooth",
                L.t("Casques, enceintes, manettes et télécommandes", "Headphones, speakers, gamepads and remotes")));
        bt.opts.add(new Opt(TOGGLE, "#bt", "Bluetooth", L.t("Active ou coupe le Bluetooth.", "Turns Bluetooth on or off.")));
        bt.opts.add(info(L.t("Connecté", "Connected"), () -> btList(true)));
        bt.opts.add(info(L.t("Appareils associés", "Paired devices"), () -> btList(false)));
        bt.opts.add(action(L.t("Associer un appareil", "Pair a device"), L.t("Recherche, association et retrait des appareils.", "Search, pair and remove devices."),
                () -> start(CVTE, CVS + "$BluetoothSettings", Settings.ACTION_BLUETOOTH_SETTINGS)));

        Cat net = add(gTv, new Cat("net", Glyphs.WIFI, 0xFF2F9C8F, L.t("Réseau", "Network"),
                L.t("Wi-Fi, câble Ethernet et adresse", "Wi-Fi, Ethernet cable and address")));
        net.opts.add(new Opt(TOGGLE, "#wifi", "Wi-Fi", L.t("Active ou coupe le Wi-Fi du téléviseur.", "Turns the TV's Wi-Fi on or off.")));
        net.opts.add(info(L.t("Connexion", "Connection"), this::netName));
        net.opts.add(info(L.t("Adresse IP", "IP address"), this::ip));
        net.opts.add(info("Signal", this::signal));
        net.opts.add(action(L.t("Réseaux Wi-Fi", "Wi-Fi networks"), L.t("Choisir un réseau, mot de passe, oublier.", "Choose a network, password, forget."),
                () -> start(CVTE, CVS + "$WifiSettings", Settings.ACTION_WIFI_SETTINGS)));
        net.opts.add(action(L.t("Paramètres réseau avancés", "Advanced network settings"), L.t("Ethernet, adresse IP fixe, proxy.", "Ethernet, static IP, proxy."),
                () -> start(CVTE, CVS + "$NetworkSettings", Settings.ACTION_WIRELESS_SETTINGS)));

        // ---- system
        Cat time = add(gSys, new Cat("time", Glyphs.CLOCK, 0xFF7A63D1, L.t("Date et heure", "Date and time"),
                L.t("L'heure du téléviseur et son fuseau", "The TV's time and time zone")));
        time.opts.add(info(L.t("Heure", "Time"), () -> Prefs.clock(this, java.util.Calendar.getInstance())));
        time.opts.add(info("Date", () -> cap(new SimpleDateFormat("EEEE d MMMM yyyy", L.locale()).format(new Date()))));
        time.opts.add(info(L.t("Fuseau horaire", "Time zone"), this::zone));
        time.opts.add(info(L.t("Réglage", "Set"), () -> autoTime() ? L.t("Automatique, par le réseau", "Automatic, from the network") : L.t("Manuel", "Manual")));
        time.opts.add(choice(Prefs.CLOCK24, L.t("Format de l'heure", "Time format"), L.t("Pour l'accueil, l'écran de veille et le téléviseur.", "For the home, the screensaver and the TV."),
                new int[]{1, 0}, new String[]{"24 h · 18:30", "12 h · 6:30 PM"}));
        time.opts.add(action(L.t("Régler la date et l'heure", "Set date and time"), L.t("Automatique ou manuel, fuseau, minuterie.", "Automatic or manual, zone, timers."),
                () -> start(CVTE, CVS + "$DateSettings", Settings.ACTION_DATE_SETTINGS)));

        Cat acc = add(gSys, new Cat("accounts", Glyphs.USER, 0xFF3F9E5B, L.t("Comptes", "Accounts"),
                L.t("Compte Google et comptes des applis", "Google account and app accounts")));
        acc.opts.add(action(L.t("Comptes et connexion", "Accounts and sign-in"), L.t("Voir, synchroniser ou retirer un compte.", "See, sync or remove an account."),
                () -> start(CVTE, CVS + "$AccountSettings", Settings.ACTION_SYNC_SETTINGS)));
        acc.opts.add(action(L.t("Ajouter un compte", "Add an account"), null, () -> start(null, null, Settings.ACTION_ADD_ACCOUNT)));

        Cat priv = add(gSys, new Cat("privacy", Glyphs.SHIELD, 0xFF2E9C9A, L.t("Confidentialité", "Privacy"),
                L.t("Publicités et traqueurs", "Ads and trackers")));
        priv.opts.add(toggle(Prefs.ADBLOCK, L.t("Bloquer les publicités", "Block ads"),
                L.t("Coupe les régies publicitaires et les traqueurs de toutes les applis. YouTube garde son propre blocage.",
                        "Blocks ad networks and trackers in every app. YouTube keeps its own blocker.")));

        Cat gen = add(gSys, new Cat("general", Glyphs.GEAR, 0xFF6B7890, L.t("Paramètres communs", "General"),
                L.t("Nom de l'appareil, accessibilité, réinitialisation", "Device name, accessibility, reset")));
        gen.opts.add(action(L.t("Paramètres communs", "General settings"), L.t("Nom de l'appareil, fond d'écran, rétablissement du système, licences.", "Device name, wallpaper, system reset, licences."),
                () -> start(CVTE, CVS + "$GeneralSettings", Settings.ACTION_SETTINGS)));
        gen.opts.add(action(L.t("Accessibilité", "Accessibility"), L.t("Sous-titres, texte, contraste.", "Captions, text, contrast."),
                () -> start(CVTE, CVS + "$AccessibilitySettings", Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        gen.opts.add(action(L.t("Toutes les applications", "All apps"), L.t("Forcer l'arrêt, vider le cache, désinstaller.", "Force stop, clear cache, uninstall."),
                () -> start(null, null, Settings.ACTION_APPLICATION_SETTINGS)));
        gen.opts.add(action(L.t("Tous les paramètres du téléviseur", "All TV settings"), L.t("Le menu d'origine du téléviseur, au complet.", "The TV's original menu, in full."),
                () -> start(CVTE, CVS, Settings.ACTION_SETTINGS)));

        Cat sys = add(gSys, new Cat("about", Glyphs.INFO, 0xFF5D6B82, L.t("À propos", "About"),
                L.t("Le téléviseur, sa mémoire et les mises à jour", "The TV, its memory and updates")));
        sys.opts.add(info(L.t("Modèle", "Model"), () -> Build.MANUFACTURER + " " + Build.MODEL));
        sys.opts.add(info("Android", () -> Build.VERSION.RELEASE + " · API " + Build.VERSION.SDK_INT));
        sys.opts.add(info(L.t("Stockage libre", "Free storage"), this::storage));
        sys.opts.add(info(L.t("Mémoire libre", "Free memory"), this::memory));
        sys.opts.add(info(L.t("Allumé depuis", "Up for"), this::uptime));
        sys.opts.add(info(L.t("Accueil", "Home"), () -> Updater.installedVersion(this)));
        sys.opts.add(info(L.t("Mise à jour", "Update"), Updater::status));
        sys.opts.add(toggle(Prefs.AUTO_UPDATE, L.t("Mises à jour automatiques", "Automatic updates"),
                L.t("Installe toute seule la nouvelle version de l'accueil quand elle sort.", "Installs the new version of the home by itself when it comes out.")));
        sys.opts.add(action(L.t("Vérifier les mises à jour", "Check for updates"),
                L.t("Cherche la dernière version sur GitHub. Si elle est prête, OK l'installe.",
                        "Looks for the newest release on GitHub. If one is ready, OK installs it."),
                this::updateAction));
        sys.opts.add(action(L.t("Infos système", "System info"), L.t("Version du logiciel, numéro de série, mentions légales.", "Software version, serial number, legal."),
                () -> start(CVTE, CVS + "$DeviceInfoSettings", Settings.ACTION_DEVICE_INFO_SETTINGS)));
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

    @SuppressWarnings("deprecation")
    private boolean isOn(Opt o) {
        if ("#wifi".equals(o.key)) {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            return wm != null && wm.isWifiEnabled();
        }
        if ("#bt".equals(o.key)) {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            return a != null && a.isEnabled();
        }
        return Prefs.on(this, o.key);
    }

    String valueText(Opt o) {
        switch (o.type) {
            case CHOICE:
                return o.names[index(o)];
            case INFO:
                try {
                    String v = o.info.get();
                    return v == null || v.isEmpty() ? "—" : v;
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
            } else if ("#bt".equals(o.key)) {
                setBt(target);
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
        if (Prefs.DISP_MODE.equals(o.key)) {
            int v = Prefs.get(this, Prefs.DISP_MODE), hh = v / 1000, hz = v % 1000;
            Bye.request(this, "mode " + (hh == 720 ? 1280 : 1920) + " " + hh + " " + hz);
            say(Bye.serviceAlive(this) ? L.t("Affichage : ", "Display: ") + valueText(o) : L.t("Service système absent", "System service missing"));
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

    @SuppressWarnings({"deprecation", "MissingPermission"})
    private void setBt(boolean on) {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        boolean ok = false;
        try {
            ok = a != null && (on ? a.enable() : a.disable());
        } catch (Exception ignored) {
        }
        say(ok ? (on ? L.t("Bluetooth activé", "Bluetooth on") : L.t("Bluetooth coupé", "Bluetooth off"))
                : L.t("Le système a refusé : ouvrez Associer un appareil", "The system refused: open Pair a device"));
        handler.postDelayed(panel::invalidate, 1500);
    }

    @SuppressWarnings("MissingPermission")
    private String btList(boolean connectedOnly) {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) {
            return L.t("Pas de Bluetooth", "No Bluetooth");
        }
        if (!a.isEnabled()) {
            return L.t("Bluetooth coupé", "Bluetooth off");
        }
        Set<BluetoothDevice> set = a.getBondedDevices();
        StringBuilder b = new StringBuilder();
        int n = 0;
        if (set != null) {
            for (BluetoothDevice d : set) {
                boolean conn = false;
                try {
                    conn = (Boolean) d.getClass().getMethod("isConnected").invoke(d);
                } catch (Exception ignored) {
                }
                if (connectedOnly && !conn) {
                    continue;
                }
                if (b.length() > 0) {
                    b.append(", ");
                }
                b.append(d.getName() == null ? d.getAddress() : d.getName());
                n++;
            }
        }
        if (n == 0) {
            return connectedOnly ? L.t("Aucun appareil", "No device") : L.t("Aucun", "None");
        }
        return b.toString();
    }

    private boolean autoTime() {
        try {
            return Settings.Global.getInt(getContentResolver(), Settings.Global.AUTO_TIME, 1) != 0;
        } catch (Exception e) {
            return true;
        }
    }

    private String zone() {
        TimeZone tz = TimeZone.getDefault();
        int off = tz.getOffset(System.currentTimeMillis()) / 60000;
        return tz.getID().replace('_', ' ') + String.format(Locale.US, "  ·  UTC%s%d", off >= 0 ? "+" : "−", Math.abs(off) / 60)
                + (off % 60 != 0 ? String.format(Locale.US, ":%02d", Math.abs(off) % 60) : "");
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(L.locale()) + s.substring(1);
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

    @SuppressWarnings("deprecation")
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

    /** The TV's own overlay menus (picture, sound, aspect, source) live in com.cvte.tv.setting. */
    private void tvMenu(String action) {
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            start("com.cvte.tv.setting", "com.cvte.tv.setting.TvSettingActivity", null);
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
            say(L.t("Indisponible sur ce téléviseur", "Not available on this TV"));
            return false;
        }
    }

    // ------------------------------------------------------------------ input

    private float downX, downY;

    /** Taps: a section in the sidebar opens it; an option is focused and pressed like OK. */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
        } else if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP
                && Math.hypot(e.getX() - downX, e.getY() - downY) < 40) {
            float x = e.getX(), y = e.getY();
            if (x >= SIDE_X && x <= SIDE_X + SIDE_W && y > 196) {
                for (int i = 0; i < cats.size(); i++) {
                    float cy = catYi(i) - catScroll;
                    if (y >= cy && y < cy + CAT_H) {
                        cat = i;
                        row = 0;
                        hlRow = 0;
                        col = 0;
                        swap = 0f;
                        sfx.play(Sfx.MOVE);
                        kick();
                        return true;
                    }
                }
            } else if (x >= OPT_X - 40 && x <= OPT_X + OPT_W) {
                List<Opt> opts = cats.get(cat).opts;
                int i = (int) Math.floor((y - (LIST_Y - scroll)) / OPT_H);
                if (i >= 0 && i < opts.size() && y >= LIST_Y - 14 && y <= LIST_BOTTOM + 14) {
                    col = 1;
                    row = i;
                    onKey(KeyEvent.KEYCODE_DPAD_CENTER, 0);
                    return true;
                }
            }
        }
        return true;
    }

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
                    swap = 0f;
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
        float tc = cat, tr = row, tm = col;
        hlCat = Math.abs(tc - hlCat) < .002f ? tc : hlCat + (tc - hlCat) * k;
        hlRow = Math.abs(tr - hlRow) < .002f ? tr : hlRow + (tr - hlRow) * k;
        colMix = Math.abs(tm - colMix) < .002f ? tm : colMix + (tm - colMix) * k;
        swap = Math.min(1f, swap + dt / .32f);
        // option list: keep the focused row inside the card
        float ft = LIST_Y + hlRow * OPT_H;
        scroll = ft + OPT_H > LIST_BOTTOM ? ft + OPT_H - LIST_BOTTOM : 0f;
        // sidebar: keep the focused section inside the panel
        float cy = catY(hlCat);
        float want = cy + CAT_H + 24 > SIDE_BOTTOM ? cy + CAT_H + 24 - SIDE_BOTTOM : 0f;
        catScroll += (want - catScroll) * k;
        if (Math.abs(want - catScroll) < .3f) {
            catScroll = want;
        }
        boolean moving = hlCat != tc || hlRow != tr || colMix != tm || swap < 1f || catScroll != want
                || (toast != null && SystemClock.uptimeMillis() - toastAt < 2600);
        panel.invalidate();
        if (moving) {
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            ticking = false;
        }
    }

    // ------------------------------------------------------------------ drawing

    private static final int SIDE_X = 72, SIDE_W = 520, SIDE_TOP = 56, SIDE_BOTTOM = 1024;
    private static final int CAT_X = 104, CAT_W = SIDE_W - 64, CAT_H = 62, GROUP_H = 54, CAT_Y0 = 214;
    private static final int OPT_X = 700, OPT_W = 1100, OPT_H = 88, LIST_Y = 268, LIST_BOTTOM = 940;

    /** Top of section i in the sidebar (before scrolling), group headers included. */
    private float catYi(int i) {
        float y = CAT_Y0;
        String g = null;
        for (int j = 0; j <= i && j < cats.size(); j++) {
            if (!cats.get(j).group.equals(g)) {
                g = cats.get(j).group;
                y += GROUP_H;
            }
            if (j < i) {
                y += CAT_H;
            }
        }
        return y;
    }

    private float catY(float f) {
        int i = (int) Math.floor(f);
        float t = f - i;
        float a = catYi(i);
        return t <= 0 ? a : a + (catYi(Math.min(i + 1, cats.size() - 1)) - a) * t;
    }

    final class Panel extends View {
        private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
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
            title.setTextSize(52);
            title.setLetterSpacing(-.01f);
            title.setColor(0xFFFFFFFF);
            big.setTypeface(Fonts.get("sans-serif-light"));
            big.setTextSize(58);
            big.setLetterSpacing(-.015f);
            big.setColor(0xFFFFFFFF);
            label.setTypeface(Fonts.get("sans-serif-medium"));
            label.setTextSize(28);
            value.setTypeface(Fonts.get("sans-serif"));
            value.setTextSize(27);
            small.setTypeface(Fonts.get("sans-serif"));
            small.setTextSize(24);
            head.setTypeface(Fonts.get("semibold"));
            head.setTextSize(17);
            head.setLetterSpacing(.18f);
            head.setColor(0x73F4F6FA);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(1.5f);
        }

        private void tile(Canvas c, float x, float y, float s, int tint, int glyph, float glow, int ink) {
            r.set(x, y, x + s, y + s);
            fill.setColor(0xFFFFFFFF);   // the paint's alpha multiplies the shader
            fill.setShader(new android.graphics.LinearGradient(x, y, x + s, y + s,
                    Tile.blend(tint & 0x00FFFFFF, tint, .55f + .45f * glow) | 0, (tint & 0x00FFFFFF) | ((int) (0x99 + 0x44 * glow) << 24),
                    android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(r, s * .28f, s * .28f, fill);
            fill.setShader(null);
            Glyphs.draw(c, glyph, x + s / 2f, y + s / 2f, s * .56f, ink);
        }

        @Override
        protected void onDraw(Canvas c) {
            // ---------- sidebar
            r.set(SIDE_X, SIDE_TOP, SIDE_X + SIDE_W, SIDE_BOTTOM);
            Glass.card(c, r, 36);
            c.drawText(L.t("Réglages", "Settings"), CAT_X, 138, title);
            small.setColor(0x80F4F6FA);
            c.drawText(L.t("Accueil · téléviseur · système", "Home · TV · system"), CAT_X + 2, 176, small);

            c.save();
            c.clipRect(SIDE_X, 196, SIDE_X + SIDE_W, SIDE_BOTTOM - 14);
            c.translate(0, -catScroll);
            float hy = catY(hlCat);
            r.set(CAT_X - 14, hy + 2, CAT_X - 14 + CAT_W, hy + CAT_H - 4);
            Glass.selected(c, r, (CAT_H - 6) / 2f, 1f);
            Glass.focus(c, r, (CAT_H - 6) / 2f, 1f - colMix);
            String g = null;
            float y = CAT_Y0;
            for (int i = 0; i < cats.size(); i++) {
                Cat ct = cats.get(i);
                if (!ct.group.equals(g)) {
                    g = ct.group;
                    c.drawText(g.toUpperCase(L.locale()), CAT_X + 4, y + 36, head);
                    y += GROUP_H;
                }
                boolean on = i == cat;
                int ink = on ? 0xFFFFFFFF : 0xA6F4F6FA;
                tile(c, CAT_X + 6, y + 13, 36, ct.tint, ct.glyph, on ? 1f : 0f, 0xFFFFFFFF);
                label.setColor(ink);
                label.setTextSize(26);
                c.drawText(ct.title, CAT_X + 62, y + CAT_H / 2f + 9, label);
                y += CAT_H;
            }
            c.restore();
            label.setTextSize(28);

            // ---------- header of the focused section
            Cat cur = cats.get(cat);
            float e = 1f - (1f - swap) * (1f - swap) * (1f - swap);
            float sx = (1f - e) * 26f;
            int a = (int) (255 * e);
            c.save();
            c.translate(sx, 0);
            tile(c, OPT_X - 40, 96, 92, cur.tint, cur.glyph, 1f, (a << 24) | 0xFFFFFF);
            big.setAlpha(a);
            c.drawText(cur.title, OPT_X + 82, 158, big);
            small.setColor(((int) (0x99 * e) << 24) | 0xF4F6FA);
            c.drawText(cur.sub, OPT_X + 86, 200, small);
            c.restore();

            // ---------- options card
            List<Opt> opts = cur.opts;
            float alpha = .55f + .45f * colMix;
            float cardBottom = Math.min(LIST_Y + opts.size() * OPT_H + 2, LIST_BOTTOM + 14);
            r.set(OPT_X - 40, LIST_Y - 14, OPT_X - 40 + OPT_W + 32, cardBottom);
            Glass.card(c, r, 30);
            float top = LIST_Y - scroll;
            c.save();
            c.clipRect(OPT_X - 60, LIST_Y - 16, 1920, cardBottom + 10);
            c.translate(sx * .5f, 0);
            fill.setShader(null);
            fill.setColor(0x12FFFFFF);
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
                float yy = top + i * OPT_H;
                if (yy > cardBottom + 10 || yy + OPT_H < LIST_Y - 20) {
                    continue;
                }
                float mid = yy + (OPT_H - 12) / 2f;
                boolean foc = col == 1 && i == row;
                int ink = foc ? 0xFFFFFFFF : (int) (0xD8 * alpha * e) << 24 | 0xF4F6FA;
                label.setColor(o.type == INFO ? (foc ? 0xFFFFFFFF : (int) (0x99 * alpha * e) << 24 | 0xF4F6FA) : ink);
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
                    } else {
                        dots(c, right - 34 - vw - 22, mid, o.values.length, index(o));
                    }
                } else if (o.type == INFO) {
                    String v = TextUtils.ellipsize(valueText(o), value, 600, TextUtils.TruncateAt.END).toString();
                    value.setColor(foc ? 0xFFFFFFFF : 0xD9F4F6FA);
                    c.drawText(v, right - value.measureText(v), mid + 10, value);
                } else {
                    chevron(c, right - 8, mid, 1, foc);
                }
            }
            c.restore();
            // fade the clipped edge when the list scrolls
            if (scroll > 1) {
                fill.setShader(new android.graphics.LinearGradient(0, LIST_Y - 14, 0, LIST_Y + 30, 0x55080A10, 0, android.graphics.Shader.TileMode.CLAMP));
                c.drawRect(OPT_X - 38, LIST_Y - 13, OPT_X - 42 + OPT_W + 32, LIST_Y + 30, fill);
                fill.setShader(null);
            }

            // ---------- footer: what the focused option does
            String foot;
            if (col == 1) {
                Opt o = opts.get(row);
                foot = o.desc;
            } else {
                foot = L.t("OK ou Droite pour entrer  ·  Retour pour revenir à l'accueil", "OK or Right to enter  ·  Back to return home");
            }
            if (foot != null) {
                Glyphs.draw(c, Glyphs.INFO, OPT_X - 22, 990, 26, 0x80F4F6FA);
                small.setColor(col == 1 ? 0xB3F4F6FA : 0x80F4F6FA);
                c.drawText(TextUtils.ellipsize(foot, small, OPT_W - 40, TextUtils.TruncateAt.END).toString(), OPT_X + 4, 999, small);
            }

            // ---------- transient message
            if (toast != null) {
                float age = (SystemClock.uptimeMillis() - toastAt) / 2600f;
                if (age < 1f) {
                    float ta = Math.min(1f, Math.min(age * 6f, (1f - age) * 5f));
                    float tw = value.measureText(toast) + 64;
                    r.set(1840 - tw, 60, 1840, 124);
                    Glass.pill(c, r, ta);
                    value.setColor(((int) (255 * ta) << 24) | 0xFFFFFF);
                    c.drawText(toast, 1840 - tw + 32, 102, value);
                } else {
                    toast = null;
                }
            }
        }

        /** A choice at rest shows where it sits among its values: one dot per value. */
        private void dots(Canvas c, float right, float cy, int n, int sel) {
            if (n > 8) {
                return;
            }
            fill.setShader(null);
            for (int i = 0; i < n; i++) {
                float x = right - (n - 1 - i) * 12;
                fill.setColor(i == sel ? 0xCCFFFFFF : 0x33FFFFFF);
                c.drawCircle(x, cy, i == sel ? 3.6f : 2.6f, fill);
            }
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
