package com.tvhome.modern;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;

/**
 * The launcher's one type family: Manrope (SIL Open Font License, assets/fonts/Manrope-OFL.txt), a variable
 * font cut at four weights. Call init() before any view is built; until then get() answers with the system face.
 *   "sans-serif-light"  -> 300 (display, clock, titles)
 *   "sans-serif"        -> 400 (body, values)
 *   "sans-serif-medium" -> 600 (labels, tile titles: one step heavier, light text on a dark ground)
 *   "semibold"          -> 700 (the focused, selected label)
 */
public final class Fonts {
    private static Typeface light, regular, medium, bold;

    private Fonts() {
    }

    public static synchronized void init(Context c) {
        if (light != null) {
            return;
        }
        AssetManager am = c.getApplicationContext().getAssets();
        light = cut(am, 300);
        regular = cut(am, 400);
        medium = cut(am, 600);
        bold = cut(am, 700);
    }

    private static Typeface cut(AssetManager am, int weight) {
        try {
            Typeface t = new Typeface.Builder(am, "fonts/Manrope.ttf")
                    .setFontVariationSettings("'wght' " + weight)
                    .build();
            return t != null ? t : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static Typeface get(String face) {
        Typeface t = "sans-serif-light".equals(face) ? light
                : "sans-serif-medium".equals(face) ? medium
                : "semibold".equals(face) ? bold
                : regular;
        if (t != null) {
            return t;
        }
        return Typeface.create("semibold".equals(face) ? "sans-serif-medium" : face, Typeface.NORMAL);
    }
}
