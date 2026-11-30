package com.local.tvsources;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Shared look for the Sources and Paramètres screens (same palette as the screensaver). */
final class Ui {
    private Ui() {}

    static final int BG_TOP = 0xFF12151B, BG_BOTTOM = 0xFF07080A;
    static final int CARD = 0xFF181C23, CARD_FOCUS = 0xFF242A34;
    static final int TEXT = 0xFFF2F3F5, MUTED = 0xFF8E96A3, LABEL = 0xFF6E7581, GOLD = 0xFFC9A86A;
    static final int COLUMNS = 4;

    private static Typeface regular, medium, semibold;

    static Typeface font(Context c, int weight) {
        if (regular == null) {
            regular = build(c, 400);
            medium = build(c, 500);
            semibold = build(c, 600);
        }
        return weight >= 600 ? semibold : weight >= 500 ? medium : regular;
    }

    private static Typeface build(Context c, int w) {
        try {
            Typeface t = new Typeface.Builder(c.getAssets(), "fonts/Inter.ttf")
                    .setFontVariationSettings("'wght' " + w + ", 'opsz' 18").build();
            if (t != null) return t;
        } catch (RuntimeException ignored) {
        }
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, String s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(font(c, weight));
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Page skeleton: background, scrolling column, title on the left, time + date on the right. */
    static LinearLayout page(Activity a, String title, String subtitle) {
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG_TOP, BG_BOTTOM}));

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(a, 56), dp(a, 30), dp(a, 56), dp(a, 24));
        col.setClipChildren(false);
        col.setClipToPadding(false);
        scroll.addView(col);

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.BOTTOM);

        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(text(a, title, 32, TEXT, 600));
        TextView sub = text(a, subtitle, 14, MUTED, 400);
        sub.setPadding(0, dp(a, 8), 0, 0);
        left.addView(sub);
        head.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Date now = new Date();
        LinearLayout right = new LinearLayout(a);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        right.addView(text(a, new SimpleDateFormat("HH:mm", Locale.FRENCH).format(now), 28, TEXT, 400));
        TextView d = text(a, new SimpleDateFormat("EEEE d MMMM", Locale.FRENCH).format(now), 13, MUTED, 400);
        d.setPadding(0, dp(a, 6), 0, 0);
        right.addView(d);
        head.addView(right);

        col.addView(head);
        a.setContentView(scroll);
        return col;
    }

    /** Section label + a grid of cards. */
    static GridLayout section(Context c, LinearLayout col, String label) {
        TextView h = text(c, label.toUpperCase(Locale.FRENCH), 12, LABEL, 600);
        h.setLetterSpacing(0.16f);
        h.setPadding(dp(c, 2), dp(c, 22), 0, dp(c, 10));
        col.addView(h);
        GridLayout g = new GridLayout(c);
        g.setColumnCount(COLUMNS);
        g.setClipChildren(false);
        g.setClipToPadding(false);
        col.addView(g);
        return g;
    }

    /** Card: icon top-left, title and one-line description at the bottom; gold outline when focused. */
    static FrameLayout card(Context c, GridLayout grid, int icon, String title, String sub, View.OnClickListener click) {
        FrameLayout f = new FrameLayout(c);
        // size cards to the screen: COLUMNS across the content width (page padding 56dp each side)
        int gap = dp(c, 16);
        int content = c.getResources().getDisplayMetrics().widthPixels - 2 * dp(c, 56);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = (content - (COLUMNS - 1) * gap) / COLUMNS - 1;
        lp.height = dp(c, 96);
        boolean lastCol = grid.getChildCount() % COLUMNS == COLUMNS - 1;
        lp.setMargins(0, 0, lastCol ? 0 : gap, dp(c, 14));
        f.setLayoutParams(lp);
        f.setFocusable(true);
        f.setClickable(true);
        f.setOnClickListener(click);

        final GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(c, 16));
        f.setBackground(bg);

        ImageView iv = new ImageView(c);
        iv.setImageResource(icon);
        iv.setAlpha(0.92f);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(c, 26), dp(c, 26), Gravity.TOP | Gravity.START);
        ilp.setMargins(dp(c, 18), dp(c, 16), 0, 0);
        f.addView(iv, ilp);

        LinearLayout txt = new LinearLayout(c);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.addView(text(c, title, 16, TEXT, 500));
        TextView s = text(c, sub, 12, MUTED, 400);
        s.setPadding(0, dp(c, 6), 0, 0);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        txt.addView(s);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        tlp.setMargins(dp(c, 18), 0, dp(c, 14), dp(c, 16));
        f.addView(txt, tlp);

        final DecelerateInterpolator ease = new DecelerateInterpolator(2f);
        f.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f)
                    .translationZ(has ? dp(c, 8) : 0).setDuration(150).setInterpolator(ease).start();
            bg.setColor(has ? CARD_FOCUS : CARD);
            if (has) bg.setStroke(dp(c, 2), GOLD); else bg.setStroke(0, Color.TRANSPARENT);
        });
        grid.addView(f);
        return f;
    }

    /** Small gold pill in the top-right corner of a card (e.g. "ACTIF"). */
    static TextView badge(Context c, FrameLayout card, String s) {
        TextView b = text(c, s, 10, 0xFF1A1200, 600);
        b.setLetterSpacing(0.08f);
        GradientDrawable d = new GradientDrawable();
        d.setColor(GOLD);
        d.setCornerRadius(dp(c, 8));
        b.setBackground(d);
        b.setPadding(dp(c, 8), dp(c, 3), dp(c, 8), dp(c, 3));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.setMargins(0, dp(c, 14), dp(c, 14), 0);
        card.addView(b, lp);
        return b;
    }
}
