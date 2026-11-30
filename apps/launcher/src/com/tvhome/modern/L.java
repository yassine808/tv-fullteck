package com.tvhome.modern;

import android.content.Context;

import java.util.Locale;

/**
 * Interface language of the home and its Settings (Réglages > Langue): 0 French, 1 English.
 * Each label is written inline as {@code L.t("Récents", "Recent")}, so a string can never exist in
 * one language only. Arabic is not offered yet: it needs a right-to-left layout of the rows.
 */
public final class L {

    public static final String[] NAMES = {"Français", "English"};
    private static volatile int lang;

    private L() {
    }

    /** Reads the setting; call on create and whenever Settings may have changed it. */
    public static void load(Context c) {
        lang = Prefs.get(c, Prefs.LANG);
    }

    public static boolean en() {
        return lang == 1;
    }

    public static String t(String fr, String en) {
        return lang == 1 ? en : fr;
    }

    public static Locale locale() {
        return lang == 1 ? Locale.ENGLISH : Locale.FRENCH;
    }
}
