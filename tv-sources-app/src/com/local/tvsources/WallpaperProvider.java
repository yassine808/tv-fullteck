package com.local.tvsources;

import android.app.Service;
import android.content.ContentResolver;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

/**
 * Projectivy wallpaper-provider plugin (API v1, spocky/projectivy-plugin-wallpaper-provider,
 * Apache-2.0), written by hand against its AIDL so no extra libraries are needed:
 *
 *   interface IWallpaperProviderService {
 *       List<Wallpaper> getWallpapers(in Event event);   // code FIRST_CALL_TRANSACTION + 0
 *       String getPreferences();                         // + 1
 *       void setPreferences(String params);              // + 2
 *   }
 *
 * Serves the bundled black / gray wallpapers. Projectivy cycles them at its own
 * "Fréquence de mise à jour (min)" setting (set to 300 = every 5 hours).
 */
public class WallpaperProvider extends Service {

    static final String DESCRIPTOR = "tv.projectivy.plugin.wallpaperprovider.api.IWallpaperProviderService";
    static final int TYPE_DRAWABLE = 1;     // WallpaperType.DRAWABLE
    static final int MODE_CROP = 1;         // WallpaperDisplayMode.CROP

    static final String[] NAMES = {
        "wp_black", "wp_graphite", "wp_charcoal", "wp_black_to_gray", "wp_slate_diagonal",
        "wp_gray_glow", "wp_cool_glow", "wp_black_line", "wp_steel", "wp_graphite_line",
    };

    private String prefs = "{}";

    private final Binder binder = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            switch (code) {
                case INTERFACE_TRANSACTION:
                    reply.writeString(DESCRIPTOR);
                    return true;
                case FIRST_CALL_TRANSACTION: { // getWallpapers(Event): one list for every event we subscribe to
                    data.enforceInterface(DESCRIPTOR);
                    reply.writeNoException();
                    reply.writeInt(NAMES.length);
                    for (String n : NAMES) {
                        reply.writeInt(1);                 // non-null marker
                        reply.writeString(uri(n));          // uri
                        reply.writeInt(TYPE_DRAWABLE);      // type
                        reply.writeInt(MODE_CROP);          // displayMode
                        reply.writeString(null);            // title
                        reply.writeString(null);            // source
                        reply.writeString(null);            // author
                        reply.writeString(null);            // actionUri
                    }
                    return true;
                }
                case FIRST_CALL_TRANSACTION + 1: // getPreferences()
                    data.enforceInterface(DESCRIPTOR);
                    reply.writeNoException();
                    reply.writeString(prefs);
                    return true;
                case FIRST_CALL_TRANSACTION + 2: // setPreferences(String)
                    data.enforceInterface(DESCRIPTOR);
                    String p = data.readString();
                    if (p != null) prefs = p;
                    reply.writeNoException();
                    return true;
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }
    };

    private String uri(String drawable) {
        return ContentResolver.SCHEME_ANDROID_RESOURCE + "://" + getPackageName() + "/drawable/" + drawable;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }
}
