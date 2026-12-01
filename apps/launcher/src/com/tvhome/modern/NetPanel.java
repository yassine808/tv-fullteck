package com.tvhome.modern;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Network drawer, opened from the network button at the top right of the home. Slides in from
 * the left over a dimmed home and shows, from top to bottom:
 *   - the cable: plugged in or not (eth0 carrier), and whether it carries the connection;
 *   - a Wi-Fi switch;
 *   - every network in range, strongest first: signal bars, lock when protected, "Connecté" /
 *     "Enregistré"; OK connects (a protected network asks for its password with the TV keyboard);
 *   - the full network settings of the TV.
 * The launcher targets API 28, the last level whose apps may add and join Wi-Fi networks
 * themselves (WifiManager.addNetwork / enableNetwork); see apps/launcher/build.ps1.
 */
public class NetPanel extends FrameLayout {

    public static final int W = 780;
    private static final int TOGGLE = 1, NET = 2, ADVANCED = 3;

    /** One line of the list. */
    static final class Row {
        int type;
        String ssid, sub;
        int bars, level;
        boolean lock, current, saved;
        int netId = -1;
    }

    interface Host {
        void playSound(int sfx);

        void openNetworkSettings();

        void onPanelClosed();
    }

    private final Host host;
    private final WifiManager wm;
    private final ConnectivityManager cm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ListView list;
    private final View scrim;
    private final FrameLayout sheet;
    private final EditText password;
    private final List<Row> rows = new ArrayList<>();
    private int focus;
    private boolean open, editing;
    private Row pending;
    private String message;
    private long messageAt;

    // cable / current state, refreshed on every update
    private boolean cablePlugged, cableActive, wifiOn;
    private String currentSsid, ip;
    private boolean online;
    private int curRssi, curMhz, curMbps;

    public NetPanel(Context c, Host host) {
        super(c);
        this.host = host;
        wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        setVisibility(GONE);

        scrim = new View(c);
        scrim.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xD9000000, 0x99000000, 0x66000000}));
        addView(scrim, new LayoutParams(-1, -1));

        sheet = new FrameLayout(c) {
            private final Paint p = new Paint();

            {
                setWillNotDraw(false);
            }

            private final RectF rr = new RectF();

            @Override
            protected void onDraw(Canvas cv) {
                // a floating sheet of dark glass: deep navy, warm where the stage light enters, hairline rim
                float w = getWidth(), h = getHeight();
                rr.set(28, 28, w - 8, h - 28);
                p.setAntiAlias(true);
                p.setShader(null);
                p.setColor(0x66000000);
                cv.drawRoundRect(rr.left + 6, rr.top + 10, rr.right + 14, rr.bottom + 14, 44, 44, p);
                p.setColor(0xFFFFFFFF);   // the paint's alpha would multiply the gradients
                p.setShader(new LinearGradient(0, rr.top, 0, rr.bottom, 0xFF19181E, 0xFF0C0E15, Shader.TileMode.CLAMP));
                cv.drawRoundRect(rr, 40, 40, p);
                p.setShader(new android.graphics.RadialGradient(w * .25f, rr.top - 60, w * 1.0f,
                        new int[]{0x33F2BCA6, 0x0EF2BCA6, 0}, new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
                cv.drawRoundRect(rr, 40, 40, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.5f);
                p.setColor(0x2BFFFFFF);
                cv.drawRoundRect(rr, 40, 40, p);
                p.setStyle(Paint.Style.FILL);
            }
        };
        addView(sheet, new LayoutParams(W, -1, Gravity.START));
        list = new ListView(c);
        sheet.addView(list, new LayoutParams(-1, -1));

        password = new EditText(c);
        password.setTextSize(TypedValue.COMPLEX_UNIT_PX, 30);
        password.setTextColor(0xFFFFFFFF);
        password.setHintTextColor(0x80FFFFFF);
        password.setSingleLine(true);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        password.setBackgroundColor(0x33FFFFFF);
        password.setPadding(28, 0, 28, 0);
        password.setVisibility(GONE);
        password.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_DONE || id == EditorInfo.IME_ACTION_GO) {
                submitPassword();
                return true;
            }
            return false;
        });
        LayoutParams pl = new LayoutParams(W - 170, 84);
        pl.leftMargin = 84;
        pl.topMargin = 360;
        sheet.addView(password, pl);
    }

    // ------------------------------------------------------------------ open / close

    public boolean isOpen() {
        return open;
    }

    public boolean isEditing() {
        return editing;
    }

    public void show() {
        if (open) {
            return;
        }
        open = true;
        focus = -1;
        setVisibility(VISIBLE);
        bringToFront();
        sheet.setTranslationX(-W);
        scrim.setAlpha(0f);
        sheet.animate().translationX(0).setDuration(300).setInterpolator(new DecelerateInterpolator(2.2f)).start();
        scrim.animate().alpha(1f).setDuration(300).start();
        IntentFilter f = new IntentFilter();
        f.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        f.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        getContext().registerReceiver(updates, f);
        scan();
        refresh();
        handler.post(tick);
    }

    public void hide() {
        if (!open) {
            return;
        }
        open = false;
        stopEditing();
        try {
            getContext().unregisterReceiver(updates);
        } catch (Exception ignored) {
        }
        handler.removeCallbacks(tick);
        sheet.animate().translationX(-W).setDuration(240).setInterpolator(new DecelerateInterpolator(1.5f)).start();
        scrim.animate().alpha(0f).setDuration(240).withEndAction(() -> {
            setVisibility(GONE);
            host.onPanelClosed();
        }).start();
    }

    private final BroadcastReceiver updates = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            refresh();
        }
    };

    /** Rescans every 8 s while open; state refreshes come from the broadcasts. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            scan();
            refresh();
            handler.postDelayed(this, 8000);
        }
    };

    @SuppressWarnings("deprecation")
    private void scan() {
        try {
            if (wm != null && wm.isWifiEnabled()) {
                wm.startScan();
            }
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ model

    private static boolean readCarrier() {
        try (BufferedReader r = new BufferedReader(new FileReader("/sys/class/net/eth0/carrier"))) {
            return "1".equals(r.readLine());
        } catch (Exception e) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private void refresh() {
        cablePlugged = readCarrier();
        cableActive = false;
        ip = null;
        currentSsid = null;
        Network active = cm.getActiveNetwork();
        NetworkCapabilities nc = active == null ? null : cm.getNetworkCapabilities(active);
        if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            cableActive = true;
        }
        LinkProperties lp = active == null ? null : cm.getLinkProperties(active);
        if (lp != null) {
            for (LinkAddress la : lp.getLinkAddresses()) {
                String h = la.getAddress().getHostAddress();
                if (h != null && h.indexOf(':') < 0) {
                    ip = h;
                }
            }
        }
        wifiOn = wm != null && wm.isWifiEnabled();
        WifiInfo wi = wm == null ? null : wm.getConnectionInfo();
        if (wi != null && wi.getNetworkId() != -1 && wi.getSSID() != null && !wi.getSSID().contains("unknown ssid")) {
            currentSsid = wi.getSSID().replace("\"", "");
            curRssi = wi.getRssi();
            curMhz = wi.getFrequency();
            curMbps = wi.getLinkSpeed();
        }
        online = nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);

        Map<String, Integer> saved = new HashMap<>();
        try {
            List<WifiConfiguration> cfg = wm.getConfiguredNetworks();
            if (cfg != null) {
                for (WifiConfiguration wc : cfg) {
                    if (wc.SSID != null) {
                        saved.put(wc.SSID.replace("\"", ""), wc.networkId);
                    }
                }
            }
        } catch (Exception ignored) {
        }

        String keep = focus >= 0 && focus < rows.size() ? key(rows.get(focus)) : null;
        rows.clear();
        Row t = new Row();
        t.type = TOGGLE;
        rows.add(t);
        if (wifiOn) {
            Map<String, ScanResult> best = new HashMap<>();
            List<ScanResult> res = null;
            try {
                res = wm.getScanResults();
            } catch (Exception ignored) {
            }
            if (res != null) {
                for (ScanResult s : res) {
                    if (s.SSID == null || s.SSID.isEmpty()) {
                        continue;   // hidden networks: through the TV settings
                    }
                    ScanResult b = best.get(s.SSID);
                    if (b == null || s.level > b.level) {
                        best.put(s.SSID, s);
                    }
                }
            }
            List<Row> nets = new ArrayList<>();
            for (ScanResult s : best.values()) {
                Row r = new Row();
                r.type = NET;
                r.ssid = s.SSID;
                r.level = s.level;
                r.bars = s.level > -58 ? 4 : s.level > -67 ? 3 : s.level > -76 ? 2 : 1;
                String caps = s.capabilities == null ? "" : s.capabilities;
                r.lock = caps.contains("WPA") || caps.contains("WEP") || caps.contains("SAE") || caps.contains("EAP");
                r.current = s.SSID.equals(currentSsid);
                Integer id = saved.get(s.SSID);
                r.saved = id != null;
                r.netId = id == null ? -1 : id;
                r.sub = r.current ? L.t("Connecté", "Connected") + (ip != null && !cableActive ? "  ·  " + ip : "")
                        : r.saved ? L.t("Enregistré", "Saved")
                        : r.lock ? L.t("Protégé par mot de passe", "Password protected") : L.t("Ouvert", "Open");
                nets.add(r);
            }
            Collections.sort(nets, (a, b) -> a.current != b.current ? (a.current ? -1 : 1) : b.level - a.level);
            rows.addAll(nets);
        }
        Row adv = new Row();
        adv.type = ADVANCED;
        rows.add(adv);

        focus = 0;
        if (keep != null) {
            for (int i = 0; i < rows.size(); i++) {
                if (keep.equals(key(rows.get(i)))) {
                    focus = i;
                }
            }
        }
        list.invalidate();
    }

    private static String key(Row r) {
        return r.type + ":" + r.ssid;
    }

    // ------------------------------------------------------------------ actions

    @SuppressWarnings("deprecation")
    private void activate(Row r) {
        if (r.type == TOGGLE) {
            boolean targetOn = wm == null ? !wifiOn : !wm.isWifiEnabled();
            boolean ok = wm != null && wm.setWifiEnabled(targetOn);
            say(ok ? (targetOn ? L.t("Wi-Fi activé", "Wi-Fi on") : L.t("Wi-Fi coupé", "Wi-Fi off"))
                    : L.t("Le système a refusé", "The system refused"));
            handler.postDelayed(this::refresh, 1200);
            return;
        }
        if (r.type == ADVANCED) {
            host.openNetworkSettings();
            return;
        }
        if (r.current) {
            say(L.t("Déjà connecté à ", "Already connected to ") + r.ssid);
            return;
        }
        if (r.saved && r.netId != -1) {
            join(r.netId, r.ssid);
            return;
        }
        if (!r.lock) {
            if (wm == null) {
                say(L.t("Wi-Fi indisponible", "Wi-Fi unavailable"));
                return;
            }
            WifiConfiguration wc = new WifiConfiguration();
            wc.SSID = "\"" + r.ssid + "\"";
            wc.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
            join(wm.addNetwork(wc), r.ssid);
            return;
        }
        startEditing(r);
    }

    @SuppressWarnings("deprecation")
    private void join(int id, String ssid) {
        if (id == -1) {
            say(L.t("Impossible d'ajouter ce réseau", "This network could not be added"));
            return;
        }
        if (wm == null) {
            say(L.t("Wi-Fi indisponible", "Wi-Fi unavailable"));
            return;
        }
        wm.disconnect();
        boolean ok = wm.enableNetwork(id, true);
        wm.reconnect();
        say(ok ? L.t("Connexion à ", "Connecting to ") + ssid + "…" : L.t("Le système a refusé", "The system refused"));
        handler.postDelayed(this::refresh, 2500);
        handler.postDelayed(this::refresh, 6000);
    }

    /** MENU on a saved network: forget it (Android 9 only lets an app remove networks it added itself). */
    @SuppressWarnings("deprecation")
    private void forget(Row r) {
        if (r.type != NET || !r.saved || r.netId == -1) {
            host.playSound(Sfx.BUMP);
            return;
        }
        if (r.current && !cableActive) {   // would leave the TV with no connection at all
            host.playSound(Sfx.BUMP);
            say(L.t("Connectez-vous d'abord à un autre réseau", "Connect to another network first"));
            return;
        }
        host.playSound(Sfx.SELECT);
        boolean ok = wm.removeNetwork(r.netId);
        if (ok) {
            wm.saveConfiguration();
        }
        say(ok ? L.t("Réseau oublié : ", "Forgot ") + r.ssid
                : L.t("Le système a refusé : utilisez les paramètres avancés", "The system refused: use advanced settings"));
        handler.postDelayed(this::refresh, 800);
    }

    private void startEditing(Row r) {
        pending = r;
        editing = true;
        password.setText("");
        password.setHint(L.t("Mot de passe de ", "Password for ") + r.ssid);
        password.setVisibility(VISIBLE);
        password.requestFocus();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        handler.postDelayed(() -> imm.showSoftInput(password, InputMethodManager.SHOW_IMPLICIT), 120);
        list.invalidate();
    }

    private void stopEditing() {
        if (!editing) {
            return;
        }
        editing = false;
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(password.getWindowToken(), 0);
        password.clearFocus();
        password.setVisibility(GONE);
        list.invalidate();
    }

    @SuppressWarnings("deprecation")
    private void submitPassword() {
        String pass = password.getText().toString();
        Row r = pending;
        stopEditing();
        if (r == null) {
            return;
        }
        if (pass.length() < 8) {
            say(L.t("Mot de passe trop court (8 caractères minimum)", "Password too short (8 characters minimum)"));
            return;
        }
        if (wm == null) {
            say(L.t("Wi-Fi indisponible", "Wi-Fi unavailable"));
            return;
        }
        WifiConfiguration wc = new WifiConfiguration();
        wc.SSID = "\"" + r.ssid + "\"";
        wc.preSharedKey = "\"" + pass + "\"";
        join(wm.addNetwork(wc), r.ssid);
    }

    private void say(String s) {
        message = s;
        messageAt = SystemClock.uptimeMillis();
        list.invalidate();
    }

    /** A tap at screen (x, y): outside the sheet closes it; on a row, it is chosen. */
    public void tap(float x, float y) {
        if (editing) {
            return;
        }
        if (x > W) {
            host.playSound(Sfx.BACK);
            hide();
            return;
        }
        int i = list.rowAt(y);
        if (i >= 0 && i < rows.size()) {
            focus = i;
            host.playSound(Sfx.SELECT);
            list.invalidate();
            activate(rows.get(i));
        }
    }

    // ------------------------------------------------------------------ keys

    /** Keys while the panel is open. Returns true when consumed. */
    public boolean onKey(KeyEvent e) {
        int k = e.getKeyCode();
        if (editing) {
            if (k == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_UP) {
                    stopEditing();
                    host.playSound(Sfx.BACK);
                }
                return true;
            }
            return false;   // typing goes to the password field and its keyboard
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN) {
            return true;
        }
        int repeat = e.getRepeatCount();
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int d = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1;
                int n = Math.max(0, focus) + (focus < 0 ? 0 : d);
                if (n < 0 || n >= rows.size()) {
                    if (repeat == 0) {
                        host.playSound(Sfx.BUMP);
                    }
                    return true;
                }
                focus = n;
                host.playSound(Sfx.MOVE);
                list.invalidate();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (repeat == 0 && focus >= 0 && focus < rows.size()) {
                    host.playSound(Sfx.SELECT);
                    activate(rows.get(focus));
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
                if (repeat == 0 && focus >= 0 && focus < rows.size()) {
                    forget(rows.get(focus));
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (repeat == 0) {
                    host.playSound(Sfx.BACK);
                    hide();
                }
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ drawing

    private final class ListView extends View {
        private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint head = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private static final int X = 60, ROW_H = 92;
        private final float[] rowTop = new float[64];
        private int rowFirst, rowCount;

        int rowAt(float y) {
            for (int k = 0; k < rowCount; k++) {
                if (y >= rowTop[k] && y < rowTop[k] + ROW_H - 12) {
                    return rowFirst + k;
                }
            }
            return -1;
        }

        ListView(Context c) {
            super(c);
            title.setTypeface(Fonts.get("sans-serif-light"));
            title.setTextSize(58);
            title.setLetterSpacing(-.01f);
            title.setColor(0xFFFFFFFF);
            label.setTypeface(Fonts.get("sans-serif-medium"));
            label.setTextSize(29);
            small.setTypeface(Fonts.get("sans-serif"));
            small.setTextSize(23);
            head.setTypeface(Fonts.get("semibold"));
            head.setTextSize(18);
            head.setLetterSpacing(.16f);
            head.setColor(0x8CF4F6FA);
        }

        private void hint(Canvas c, float x, float y, int glyph, String t) {
            Glyphs.draw(c, glyph, x + 14, y - 8, 28, 0x99F4F6FA);
            small.setColor(0x8CF4F6FA);
            c.drawText(t, x + 40, y, small);
        }

        private float hintW(String t) {
            return 40 + small.measureText(t) + 34;
        }

        /** Four signal segments, filled up to `bars`. */
        private void meter(Canvas c, float x, float y, int bars, int on) {
            for (int i = 0; i < 4; i++) {
                fill.setColor(i < bars ? on : 0x26FFFFFF);
                c.drawRoundRect(x + i * 30, y, x + i * 30 + 24, y + 6, 3, 3, fill);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth() - 36;   // inside the floating sheet
            float L0 = X + 24, R0 = w - 34;
            c.drawText(L.t("Réseau", "Network"), L0, 132, title);
            small.setColor(0x8CF4F6FA);
            String state = cableActive ? L.t("Connecté par câble", "Connected by cable")
                    : currentSsid != null ? (online ? L.t("Connecté à Internet", "Connected to the Internet") : L.t("Connecté, sans Internet", "Connected, no Internet"))
                    : wifiOn ? L.t("Non connecté", "Not connected") : L.t("Wi-Fi coupé", "Wi-Fi off");
            c.drawText(state, L0 + 2, 172, small);

            // ---- the connection card: what the TV is on now, and the cable underneath
            float y = 204;
            r.set(L0 - 22, y, R0 + 6, y + 190);
            Glass.card(c, r, 30);
            boolean onCable = cableActive;
            boolean on = onCable || currentSsid != null;
            int tint = onCable ? 0xFFD08A3C : 0xFF2F9C8F;
            float cx = L0 + 38, cy = y + 66;
            fill.setShader(new android.graphics.RadialGradient(cx, cy, 44,
                    on ? ((tint & 0x00FFFFFF) | 0xCC000000) : 0x33FFFFFF, on ? ((tint & 0x00FFFFFF) | 0x55000000) : 0x14FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, 40, fill);
            fill.setShader(null);
            int bars = curRssi > -58 ? 4 : curRssi > -67 ? 3 : curRssi > -76 ? 2 : 1;
            Glyphs.drawNet(c, onCable ? Glyphs.NET_ETHERNET : on ? bars : Glyphs.NET_OFFLINE, cx, cy - 2, 42, 0xFFFFFFFF, 0x55FFFFFF);
            label.setColor(0xFFFFFFFF);
            label.setTextSize(31);
            String name = onCable ? L.t("Câble Ethernet", "Ethernet cable") : currentSsid != null ? currentSsid : L.t("Aucune connexion", "No connection");
            c.drawText(TextUtils.ellipsize(name, label, R0 - L0 - 120, TextUtils.TruncateAt.END).toString(), L0 + 100, y + 58, label);
            label.setTextSize(29);
            small.setColor(on ? (online ? 0xFFF2C66A : 0xFFF4F6FA) : 0x99F4F6FA);
            String sub = on ? (ip != null ? ip : "—") : (wifiOn ? L.t("Choisissez un réseau ci-dessous", "Choose a network below") : L.t("Activez le Wi-Fi ou branchez le câble", "Turn Wi-Fi on or plug the cable in"));
            if (on && !onCable && curMhz > 0) {
                sub += "  ·  " + (curMhz > 4900 ? "5 GHz" : "2,4 GHz") + (curMbps > 0 ? "  ·  " + curMbps + " Mb/s" : "");
            }
            c.drawText(sub, L0 + 100, y + 94, small);
            if (on && !onCable) {
                meter(c, L0 + 100, y + 112, bars, 0xFFF2C66A);
            }
            // cable line at the bottom of the card
            fill.setColor(0x14FFFFFF);
            c.drawRect(L0 - 2, y + 142, R0 - 14, y + 143.5f, fill);
            Glyphs.drawNet(c, Glyphs.NET_ETHERNET, L0 + 14, y + 166, 26, cablePlugged ? 0xFFFFFFFF : 0x80F4F6FA, 0x40F4F6FA);
            small.setColor(cablePlugged ? 0xFFF4F6FA : 0x80F4F6FA);
            String cs = !cablePlugged ? L.t("Câble : non branché", "Cable: not plugged in")
                    : cableActive ? L.t("Câble : branché, utilisé", "Cable: plugged in, in use")
                    : L.t("Câble : branché, pas de connexion", "Cable: plugged in, no connection");
            c.drawText(cs, L0 + 44, y + 174, small);
            if (cablePlugged) {
                fill.setColor(cableActive ? 0xFFF2B233 : 0xFFE0675C);
                c.drawCircle(R0 - 24, y + 166, 6, fill);
            }

            if (editing && pending != null) {
                label.setColor(0xFFFFFFFF);
                c.drawText(L.t("Mot de passe pour ", "Password for ") + pending.ssid, L0, 340, label);
                small.setColor(0x99F4F6FA);
                c.drawText(L.t("Au moins 8 caractères. OK pour se connecter, RETOUR pour annuler.", "At least 8 characters. OK to connect, BACK to cancel."), L0, 486, small);
                drawMessage(c, w);
                return;
            }

            // ---- rows (scroll so the focused one stays visible)
            float top = 420, bottom = getHeight() - 132;
            int visible = (int) ((bottom - top - 50) / ROW_H);
            int first = Math.max(0, Math.min(focus - visible + 2, rows.size() - visible));
            first = Math.max(0, first);
            boolean headed = false;
            float ry = top;
            int nNets = 0;
            for (Row row : rows) {
                if (row.type == NET) {
                    nNets++;
                }
            }
            rowFirst = first;
            rowCount = 0;
            for (int i = first; i < rows.size() && ry + ROW_H <= bottom + 4; i++) {
                Row row = rows.get(i);
                if (row.type == NET && !headed) {
                    c.drawText(L.t("RÉSEAUX DISPONIBLES", "AVAILABLE NETWORKS") + "  ·  " + nNets, L0, ry + 30, head);
                    ry += 50;
                    headed = true;
                } else if (row.type == ADVANCED && !headed) {
                    ry += 12;
                    headed = true;
                }
                boolean f = i == focus;
                if (rowCount < rowTop.length && i - first == rowCount) {
                    rowTop[rowCount++] = ry;
                }
                r.set(L0 - 22, ry, R0 + 6, ry + ROW_H - 12);
                if (f) {
                    Glass.focus(c, r, 24, 1f);
                } else if (row.type == TOGGLE) {
                    Glass.card(c, r, 24);
                }
                float mid = ry + (ROW_H - 12) / 2f;
                label.setColor(f ? 0xFFFFFFFF : 0xE0F4F6FA);
                if (row.type == TOGGLE) {
                    Glyphs.draw(c, Glyphs.WIFI, L0 + 18, mid, 38, 0xFFF4F6FA);
                    c.drawText("Wi-Fi", L0 + 64, mid + 10, label);
                    Glass.toggle(c, R0 - 86, mid - 20, wifiOn, f);
                } else if (row.type == NET) {
                    Glyphs.drawNet(c, row.bars, L0 + 18, mid - 2, 38, 0xFFF4F6FA, 0x40F4F6FA);
                    String nm = TextUtils.ellipsize(row.ssid, label, R0 - L0 - 190, TextUtils.TruncateAt.END).toString();
                    c.drawText(nm, L0 + 64, mid - 3, label);
                    small.setColor(row.current ? 0xFFF2C66A : 0x99F4F6FA);
                    c.drawText(row.sub, L0 + 64, mid + 28, small);
                    float rx = R0 - 30;
                    if (row.current) {
                        fill.setColor(0xFFF2C66A);
                        c.drawCircle(rx, mid, 17, fill);
                        Glyphs.draw(c, Glyphs.CHECK, rx, mid, 24, 0xFF1A1508);
                        rx -= 50;
                    }
                    if (row.lock) {
                        drawLock(c, rx, mid, f ? 0xFFFFFFFF : 0x99F4F6FA);
                    }
                } else {
                    Glyphs.draw(c, Glyphs.GEAR, L0 + 18, mid, 36, 0xCCF4F6FA);
                    c.drawText(L.t("Paramètres réseau avancés", "Advanced network settings"), L0 + 64, mid + 10, label);
                }
                ry += ROW_H;
            }
            if (!wifiOn) {
                small.setColor(0x99F4F6FA);
                c.drawText(L.t("Activez le Wi-Fi pour voir les réseaux.", "Turn Wi-Fi on to see networks."), L0, top + ROW_H + 40, small);
            }
            // ---- hints
            float hx = L0 - 6, hy = getHeight() - 74;
            String a1 = L.t("Choisir", "Choose"), a2 = L.t("Oublier", "Forget"), a3 = L.t("Fermer", "Close");
            hint(c, hx, hy, Glyphs.BTN_OK, a1);
            hx += hintW(a1);
            hint(c, hx, hy, Glyphs.BTN_MENU, a2);
            hx += hintW(a2);
            hint(c, hx, hy, Glyphs.BTN_BACK, a3);
            drawMessage(c, w);
        }

        private void drawMessage(Canvas c, float w) {
            if (message == null) {
                return;
            }
            float age = (SystemClock.uptimeMillis() - messageAt) / 3200f;
            if (age >= 1f) {
                message = null;
                return;
            }
            float a = Math.min(1f, Math.min(age * 8f, (1f - age) * 5f));
            r.set(X + 2, getHeight() - 210, w - 34, getHeight() - 140);
            Glass.pill(c, r, a);
            label.setColor(((int) (255 * a) << 24) | 0xFFFFFF);
            c.drawText(TextUtils.ellipsize(message, label, w - 180, TextUtils.TruncateAt.END).toString(),
                    X + 34, getHeight() - 164, label);
            postInvalidateOnAnimation();
        }

        /** Padlock in the icon family's stroke (24-unit grid). */
        private void drawLock(Canvas c, float cx, float cy, int color) {
            float u = 30 / 24f;
            c.save();
            c.translate(cx - 15, cy - 15);
            c.scale(u, u);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(1.8f);
            fill.setStrokeCap(Paint.Cap.ROUND);
            fill.setColor(color);
            r.set(5, 10.5f, 19, 20.5f);
            c.drawRoundRect(r, 2, 2, fill);
            r.set(8, 4, 16, 14);
            c.drawArc(r, 180, 180, false, fill);
            c.drawLine(8, 9, 8, 10.5f, fill);
            c.drawLine(16, 9, 16, 10.5f, fill);
            fill.setStyle(Paint.Style.FILL);
            c.restore();
        }
    }
}
