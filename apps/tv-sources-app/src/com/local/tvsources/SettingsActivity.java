package com.local.tvsources;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

/**
 * "Paramètres": one clean screen that opens each vendor settings page directly.
 * TV pages open the TV app on the right menu (TvSettingActivity reads PAGE_ID).
 */
public class SettingsActivity extends Activity {

    static final String TV_PKG = "com.cvte.tv.setting", TV_CLS = "com.cvte.tv.setting.TvSettingActivity";
    static final String SYS = "com.cvte.settings";

    private android.view.View first;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = Ui.page(this, "Paramètres", "Réglez l'image, le son, les chaînes et le réseau");

        GridLayout tv = Ui.section(this, col, "Téléviseur");
        first = Ui.card(this, tv, R.drawable.ic_picture, "Image", "Mode, luminosité, couleurs", v -> tvPage("GridPicture"));
        Ui.card(this, tv, R.drawable.ic_sound, "Son", "Mode, égaliseur, sortie audio", v -> tvPage("GridSound"));
        Ui.card(this, tv, R.drawable.ic_channels, "Chaînes", "Liste, recherche, antenne", v -> tvPage("GridChannel"));
        Ui.card(this, tv, R.drawable.ic_tune, "Options TV", "Minuterie, CEC, verrouillage", v -> tvPage("GridCommon"));

        GridLayout net = Ui.section(this, col, "Réseau et appareils");
        Ui.card(this, net, R.drawable.ic_wifi, "Wi-Fi", "Réseaux sans fil", v -> sys(".Settings$WifiSettings"));
        Ui.card(this, net, R.drawable.ic_ethernet, "Ethernet", "Réseau filaire", v -> sys(".Settings$WiredNetworkSettings"));
        Ui.card(this, net, R.drawable.ic_bluetooth, "Bluetooth", "Télécommande, casque, enceinte", v -> sys(".Settings$BluetoothSettings"));
        Ui.card(this, net, R.drawable.ic_sources, "Entrées", "HDMI, AV, TV, USB", v ->
                startActivity(new Intent(this, MainActivity.class)));

        GridLayout sys = Ui.section(this, col, "Système");
        Ui.card(this, sys, R.drawable.ic_language, "Langue", "Langue de l'interface", v -> sys(".Settings$LocaleSettings"));
        Ui.card(this, sys, R.drawable.ic_time, "Date et heure", "Fuseau horaire, format", v -> sys(".Settings$DateSettings"));
        Ui.card(this, sys, R.drawable.ic_keyboard, "Clavier", "Saisie et langues", v -> sys(".InputMethodLanguageActivity"));
        Ui.card(this, sys, R.drawable.ic_accessibility, "Accessibilité", "Texte, sous-titres, aides", v -> sys(".Settings$AccessibilitySettings"));
        Ui.card(this, sys, R.drawable.ic_apps, "Général", "Stockage, applications", v -> sys(".Settings$GeneralSettings"));
        Ui.card(this, sys, R.drawable.ic_info, "À propos", "Modèle, version, mises à jour", v -> sys(".Settings$DeviceInfoSettings"));
        Ui.card(this, sys, R.drawable.ic_settings, "Tous les paramètres", "Paramètres complets", v -> sys(".Settings"));

        // open at the top, on "Image"
        col.post(() -> {
            first.requestFocus();
            ((android.view.View) col.getParent()).scrollTo(0, 0);
        });
    }

    private void tvPage(String page) {
        Intent i = new Intent(Intent.ACTION_MAIN)
                .setComponent(new ComponentName(TV_PKG, TV_CLS))
                .putExtra("PAGE_ID", page)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        launch(i);
    }

    private void sys(String cls) {
        launch(new Intent(Intent.ACTION_MAIN)
                .setComponent(new ComponentName(SYS, cls.startsWith(".") ? SYS + cls : cls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void launch(Intent i) {
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Indisponible sur ce téléviseur", Toast.LENGTH_SHORT).show();
        }
    }
}
