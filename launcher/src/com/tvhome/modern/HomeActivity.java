package com.tvhome.modern;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.cvte.tv.api.aidl.EntityInputSource;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Modern replacement home screen for the Fulltech TV-E6W.
 *
 * Layout is authored in absolute pixels for the panel's native 1920x1080 raster, which keeps
 * the composition identical at the device's 240 dpi and avoids any dp rounding.
 */
public class HomeActivity extends Activity implements Card.Listener {

    private static final int SCREEN_W = 1920;

    private static final int MARGIN = 88;
    private static final int GAP = 24;

    private static final int INPUT_Y = 292;
    private static final int INPUT_H = 132;
    private static final int INPUT_W = 565;

    private static final int MAIN_Y = 460;
    private static final int MAIN_H = 400;
    private static final int MAIN_WIDE_W = 470;
    private static final int MAIN_W = 282;

    /**
     * Hardware input-source ids for HDMI 1..3, as reported by the vendor middleware's own list.
     * These are NOT the EnumVendorInputSource values: HisiInputSourceManager maps HDMI 1..4 to
     * 9..12 (confirmed by its "i >= 9 && i <= 12" CEC branch and by a live getList() dump).
     */
    private static final int[] HDMI_IDS = {9, 10, 11};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Card> cards = new ArrayList<>();
    private final Card[] hdmiCards = new Card[3];

    private TextView clockView;
    private TextView meridiemView;
    private TextView dateView;
    private TextView networkView;
    private Card networkCard;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateClock();
            handler.postDelayed(this, 15000);
        }
    };

    /** Kept as a field so onDestroy can drop it from TvApi's pending list. */
    private final Runnable onTvApiReady = new Runnable() {
        @Override
        public void run() {
            refreshInputs();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawableResource(android.R.color.black);

        FrameLayout root = new FrameLayout(this);
        root.addView(new BackdropView(this), matchParent());

        buildClock(root);
        buildNetworkBadge(root);
        buildCards(root);
        buildFooter(root);

        setContentView(root);

        TvApi.connect(this, null);
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private void place(View view, int x, int y, int w, int h) {
        ViewGroup.LayoutParams current = view.getLayoutParams();
        FrameLayout.LayoutParams lp = current instanceof FrameLayout.LayoutParams
                ? (FrameLayout.LayoutParams) current
                : new FrameLayout.LayoutParams(w, h);
        lp.width = w;
        lp.height = h;
        lp.leftMargin = x;
        lp.topMargin = y;
        view.setLayoutParams(lp);
    }

    private void buildClock(FrameLayout root) {
        FrameLayout holder = new FrameLayout(this);
        clockView = new TextView(this);
        clockView.setTextColor(0xFFFFFFFF);
        clockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clockView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 118f);
        clockView.setIncludeFontPadding(false);
        clockView.setLetterSpacing(-0.02f);

        meridiemView = new TextView(this);
        meridiemView.setTextColor(0xFF93A6BE);
        meridiemView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        meridiemView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 38f);
        meridiemView.setIncludeFontPadding(false);

        dateView = new TextView(this);
        dateView.setTextColor(0xFF7B8CA3);
        dateView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        dateView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 32f);
        dateView.setIncludeFontPadding(false);

        FrameLayout.LayoutParams clockLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        holder.addView(clockView, clockLp);

        FrameLayout.LayoutParams merLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        merLp.leftMargin = 250;
        merLp.topMargin = 18;
        holder.addView(meridiemView, merLp);

        FrameLayout.LayoutParams dateLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dateLp.topMargin = 140;
        holder.addView(dateView, dateLp);

        root.addView(holder);
        place(holder, MARGIN, 96, 620, 210);
    }

    private void buildNetworkBadge(FrameLayout root) {
        TextView badge = new TextView(this);
        badge.setTextColor(0xFF8FA2B8);
        badge.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        badge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 28f);
        badge.setGravity(Gravity.END);
        badge.setIncludeFontPadding(false);
        networkView = badge;

        root.addView(badge);
        place(badge, SCREEN_W - MARGIN - 640, 108, 640, 40);
    }

    private void buildFooter(FrameLayout root) {
        TextView hint = new TextView(this);
        hint.setText("Flèches pour naviguer  ·  OK pour ouvrir");
        hint.setTextColor(0xFF4E5C70);
        hint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        hint.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 26f);
        hint.setIncludeFontPadding(false);
        root.addView(hint);
        place(hint, MARGIN, 940, 900, 40);
    }

    private void buildCards(FrameLayout root) {
        List<Card> inputs = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            final int index = i;
            Card c = new Card(this, "HDMI " + (i + 1), "Entrée", R.drawable.ic_hdmi, 34, true);
            c.setListener(new Card.Listener() {
                @Override
                public void onCardClicked(Card card) {
                    openInput(index);
                }
            });
            hdmiCards[i] = c;
            inputs.add(c);
        }

        List<Card> mains = new ArrayList<>();
        mains.add(mainCard("Code de l'écran", "Partage d'écran", R.drawable.ic_qr, new Runnable() {
            @Override
            public void run() {
                openScreenShare();
            }
        }));
        mains.add(mainCard("Mes applications", "Toutes les applis", R.drawable.ic_apps, new Runnable() {
            @Override
            public void run() {
                openAppList();
            }
        }));
        networkCard = mainCard("Réseau", "", R.drawable.ic_wifi, new Runnable() {
            @Override
            public void run() {
                openNetwork();
            }
        });
        mains.add(networkCard);
        mains.add(mainCard("App Store", "Boutique", R.drawable.ic_store, new Runnable() {
            @Override
            public void run() {
                openStore();
            }
        }));
        mains.add(mainCard("Réglages", "Paramètres", R.drawable.ic_settings, new Runnable() {
            @Override
            public void run() {
                openSettings();
            }
        }));

        int x = MARGIN;
        for (int i = 0; i < inputs.size(); i++) {
            Card c = inputs.get(i);
            root.addView(c);
            place(c, x, INPUT_Y, INPUT_W, INPUT_H);
            x += INPUT_W + GAP;
            cards.add(c);
        }

        x = MARGIN;
        int[] widths = {470, 330, 282, 282, 284};
        for (int i = 0; i < mains.size(); i++) {
            Card c = mains.get(i);
            int w = widths[Math.min(i, widths.length - 1)];
            root.addView(c);
            place(c, x, MAIN_Y, w, MAIN_H);
            x += w + GAP;
            cards.add(c);
        }

        wireNavigation(inputs, mains);
        inputs.get(0).requestFocus();
    }

    private Card mainCard(String title, String subtitle, int icon, Runnable action) {
        final Card c = new Card(this, title, subtitle, icon, 38, false);
        final Runnable r = action;
        c.setListener(new Card.Listener() {
            @Override
            public void onCardClicked(Card card) {
                r.run();
            }
        });
        return c;
    }

    private void wireNavigation(List<Card> inputs, List<Card> mains) {
        for (int i = 0; i < inputs.size(); i++) {
            Card c = inputs.get(i);
            c.setNextFocusLeftId(inputs.get((i + inputs.size() - 1) % inputs.size()).getId());
            c.setNextFocusRightId(inputs.get((i + 1) % inputs.size()).getId());
            c.setNextFocusDownId(mains.get(i).getId());
        }
        for (int i = 0; i < mains.size(); i++) {
            Card c = mains.get(i);
            c.setNextFocusLeftId(mains.get((i + mains.size() - 1) % mains.size()).getId());
            c.setNextFocusRightId(mains.get((i + 1) % mains.size()).getId());
            c.setNextFocusUpId(inputs.get(Math.min(i, inputs.size() - 1)).getId());
        }
    }

    @Override
    public void onCardClicked(Card card) {
        card.performClick();
    }

    // ---------------------------------------------------------------- actions

    private void openInput(int index) {
        int id = HDMI_IDS[index];
        TvApi.setInputSource(id);
        // The OEM input view renders the switched signal full-screen; without it the launcher
        // would stay on top of a black surface.
        launchTvHome();
    }

    private void launchTvHome() {
        startComponent("com.cvte.tv.setting", "com.cvte.tv.setting.TvSettingActivity", null);
    }

    private void openScreenShare() {
        startComponent("com.maxhub.screenshare.server.tv",
                "com.maxhub.screenshare.server.ui.TVMainActivity", null);
    }

    private void openAppList() {
        startComponent("com.stark.store", "com.stark.store.applist.ui.AppListActivity", "com.stark.store.AppList");
    }

    private void openNetwork() {
        startComponent("com.cvte.settings", "com.cvte.settings.Settings$NetworkSettings",
                "android.settings.NETWORK_SETTINGS");
    }

    private void openStore() {
        startComponent("com.stark.store", "com.stark.store.ui.home.HomeActivity", "com.stark.store.HOME");
    }

    private void openSettings() {
        startComponent("com.cvte.settings", "com.cvte.settings.Settings", "android.settings.SETTINGS");
    }

    private void startComponent(String pkg, String cls, String action) {
        try {
            Intent intent = new Intent();
            if (action != null) {
                intent.setAction(action);
            }
            intent.setComponent(new ComponentName(pkg, cls));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return;
        } catch (Throwable ignored) {
        }
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
            }
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- state

    @Override
    protected void onResume() {
        super.onResume();
        updateClock();
        updateNetwork();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        TvApi.connect(this, onTvApiReady);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(ticker);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        TvApi.drop(onTvApiReady);
        super.onDestroy();
    }

    /** Marks each HDMI tile with the live plug state reported by the middleware. */
    private void refreshInputs() {
        List<EntityInputSource> list = TvApi.listSources();
        if (list == null) {
            return;
        }
        Map<Integer, EntityInputSource> byId = new HashMap<>();
        for (EntityInputSource source : list) {
            byId.put(source.id, source);
        }
        for (int i = 0; i < HDMI_IDS.length; i++) {
            EntityInputSource source = byId.get(HDMI_IDS[i]);
            if (source == null) {
                continue;
            }
            hdmiCards[i].setSubtitle(source.isConnected() ? "Connecté" : "Déconnecté");
        }
    }

    private void updateClock() {
        Calendar now = Calendar.getInstance();
        boolean is24 = DateFormat.is24HourFormat(this);
        String time;
        String suffix;
        if (is24) {
            time = String.format(Locale.FRANCE, "%02d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
            suffix = "";
        } else {
            int hour = now.get(Calendar.HOUR);
            if (hour == 0) {
                hour = 12;
            }
            time = String.format(Locale.US, "%d:%02d", hour, now.get(Calendar.MINUTE));
            suffix = now.get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM";
        }
        clockView.setText(time);
        meridiemView.setText(suffix);
        meridiemView.setVisibility(suffix.isEmpty() ? View.GONE : View.VISIBLE);

        SimpleDateFormat df = new SimpleDateFormat("EEEE d MMMM", Locale.FRENCH);
        String text = df.format(new Date());
        dateView.setText(text.substring(0, 1).toUpperCase(Locale.FRENCH) + text.substring(1));
    }

    private void updateNetwork() {
        String label = "";
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network active = cm.getActiveNetwork();
            if (active != null) {
                LinkProperties lp = cm.getLinkProperties(active);
                if (lp != null) {
                    for (LinkAddress la : lp.getLinkAddresses()) {
                        String host = la.getAddress().getHostAddress();
                        if (host != null && host.indexOf(':') < 0 && !host.startsWith("127.")) {
                            label = host;
                            break;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        final String value = label;
        networkView.setText(value);
        if (networkCard != null) {
            networkCard.setSubtitle(value.isEmpty() ? "Non connecté" : value);
        }
    }
}
