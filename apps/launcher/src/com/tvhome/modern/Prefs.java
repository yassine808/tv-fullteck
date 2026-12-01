package com.tvhome.modern;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

/**
 * Every user setting of the console home, in one SharedPreferences file
 * ({@code shared_prefs/settings.xml}, all ints so the root idle script can read them with grep).
 *
 * Readers outside this app:
 *   - /system/bin/tv_idle.sh reads {@link #DREAM_MIN} and {@link #SLEEP_MIN} from the XML (root);
 *   - the ClockDream screensaver (com.local.tvsources) queries {@link SettingsProvider}.
 */
public final class Prefs {

    public static final String FILE = "settings";

    // idle screen
    public static final String DREAM_MIN = "dream_min";         // minutes, 0 = never
    public static final String SLEEP_MIN = "sleep_min";         // minutes, 0 = never
    public static final String DREAM_ANIM = "dream_anim";       // 1 = animated sky
    public static final String DREAM_PRAYERS = "dream_prayers";
    public static final String DREAM_HIJRI = "dream_hijri";
    public static final String DREAM_DIM = "dream_dim";         // 0 normal, 1 soft, 2 very soft
    // sounds
    public static final String SFX = "sfx";
    public static final String SFX_LEVEL = "sfx_level";         // 1..3
    public static final String SFX_INTRO = "sfx_intro";
    // display
    public static final String CLOCK24 = "clock24";
    public static final String PARTICLES = "particles";
    public static final String MOTION = "motion";               // animated background
    public static final String ART = "art";                     // focused app's artwork behind the screen
    public static final String SHOW_DATE = "show_date";
    // language
    public static final String LANG = "lang";                   // 0 French, 1 English (L.NAMES)
    // privacy
    public static final String ADBLOCK = "adblock";             // 1 = system-wide hosts ad block on
    // power button (read by /system/bin/power_key.sh)
    public static final String POWER_SHORT = "power_short";     // one press: 0 standby, 1 power off
    public static final String POWER_LONG = "power_long";       // long press: 0 power off, 1 power menu, 2 nothing
    public static final String POWER_ANIM = "power_anim";       // retired (goodbye animation removed); kept off
    // display (applied by power_key.sh as root)
    public static final String UHD = "uhd";                     // 1 = tell players the panel is 3840x2160
    public static final String DISP_MODE = "disp_mode";         // height * 1000 + Hz, e.g. 1080060
    // music on the home
    public static final String MUSIC_COLOR = "music_color";     // 1 = the light takes the cover's colour
    public static final String MUSIC_BEAT = "music_beat";       // 0 off, 1 soft, 2 lively, 3 strong
    public static final String MUSIC_STOP = "music_stop";       // 1 = opening another app stops the music app
    // updates
    public static final String AUTO_UPDATE = "auto_update";     // 1 = install new releases by itself

    public static final String[] KEYS = {DREAM_MIN, SLEEP_MIN, DREAM_ANIM, DREAM_PRAYERS, DREAM_HIJRI, DREAM_DIM,
            SFX, SFX_LEVEL, SFX_INTRO, CLOCK24, PARTICLES, MOTION, ART, SHOW_DATE, LANG, ADBLOCK,
            POWER_SHORT, POWER_LONG, POWER_ANIM, UHD, DISP_MODE, MUSIC_COLOR, MUSIC_BEAT, MUSIC_STOP, AUTO_UPDATE};

    private Prefs() {
    }

    public static int def(String key) {
        switch (key) {
            case DREAM_MIN: return 3;
            case SLEEP_MIN: return 60;
            case DREAM_DIM: return 1;
            case SFX_LEVEL: return 2;
            case LANG: return 0;
            case ADBLOCK: return 1;
            case POWER_SHORT: return 0;
            case POWER_LONG: return 0;
            case POWER_ANIM: return 0;
            case DISP_MODE: return 1080060;
            case MUSIC_BEAT: return 2;
            default: return 1;
        }
    }

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static int get(Context c, String key) {
        return sp(c).getInt(key, def(key));
    }

    public static boolean on(Context c, String key) {
        return get(c, key) != 0;
    }

    public static void put(Context c, String key, int v) {
        // commit, not apply: the idle script may read the file a moment later
        sp(c).edit().putInt(key, v).commit();
        if (CLOCK24.equals(key)) {
            pushClockFormat(c, v != 0);
        }
        c.getContentResolver().notifyChange(SettingsProvider.URI, null);
    }

    /** Mirrors the hour format into the system setting when this app was granted WRITE_SETTINGS. */
    static void pushClockFormat(Context c, boolean h24) {
        try {
            if (Settings.System.canWrite(c)) {
                Settings.System.putString(c.getContentResolver(), Settings.System.TIME_12_24, h24 ? "24" : "12");
            }
        } catch (Exception ignored) {
        }
    }

    /** "18:05" or "6:05 PM". */
    public static String clock(Context c, java.util.Calendar now) {
        int h = now.get(java.util.Calendar.HOUR_OF_DAY), m = now.get(java.util.Calendar.MINUTE);
        if (on(c, CLOCK24)) {
            return String.format(java.util.Locale.FRANCE, "%02d:%02d", h, m);
        }
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return String.format(java.util.Locale.FRANCE, "%d:%02d %s", h12, m, h < 12 ? "AM" : "PM");
    }
}
