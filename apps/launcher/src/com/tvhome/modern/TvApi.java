package com.tvhome.modern;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Bridge to the CVTE TV middleware.
 *
 * The vendor exposes a binder service ("com.cvte.tv.api.TV_API_SERVICE") implemented by
 * com.cvte.tv.api.impl. Its ITvApiManager interface hands out sub-APIs; transaction 27
 * returns the ITVApiSystemInputSourceAidl binder, whose transaction 3 switches the
 * active hardware input source.
 *
 * Everything here is best-effort: if the vendor service refuses to bind we simply report
 * failure and the UI falls back to opening the OEM TV input view.
 */
public final class TvApi {

    private static final String TAG = "TvHome";
    private static final String ACTION = "com.cvte.tv.api.TV_API_SERVICE";
    private static final String PKG = "com.cvte.tv.api.impl";

    private static final String DESC_MANAGER = "com.cvte.tv.api.aidl.ITvApiManager";
    private static final String DESC_INPUT = "com.cvte.tv.api.aidl.ITVApiSystemInputSourceAidl";

    /*
     * Transaction codes come from the on-device shared library /system/framework/cn.cvte.tv.api.jar
     * (ITvApiManager: getTVApiSystemInputSource = 28). The copy of the AIDL bundled inside the OEM
     * launcher is stale and claims 27, which resolves to getTVApiSystemDateTime and yields a binder
     * that rejects our interface token. Always trust the jar, not the app.
     */
    private static final int TX_GET_INPUT_SOURCE = 28;   // ITvApiManager.getTVApiSystemInputSource()
    private static final int TX_LIST = 1;                // ITVApiSystemInputSource.getList()
    private static final int TX_CURRENT = 2;             // ITVApiSystemInputSource.getInputSource()
    private static final int TX_SET = 3;                 // ITVApiSystemInputSource.setInputSource(int)

    private static IBinder managerBinder;
    private static IBinder inputBinder;
    private static boolean connecting;   // bindService() call in flight
    private static boolean bound;        // live connection to the vendor service
    private static boolean connected;    // the input-source sub-API resolved
    private static final List<Runnable> PENDING = new ArrayList<>();

    private TvApi() {
    }

    /** One connection for the whole process: connect() must not leak one per call. */
    private static final ServiceConnection CONN = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            managerBinder = service;
            inputBinder = resolveInputBinder(service);
            connected = inputBinder != null;
            bound = true;
            connecting = false;
            Log.i(TAG, "TvApi connected, inputSource=" + (inputBinder != null));
            flush();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            managerBinder = null;
            inputBinder = null;
            connected = false;
            bound = false;
            connecting = false;
            Log.w(TAG, "TvApi disconnected");
        }
    };

    public static synchronized void connect(Context ctx, Runnable onReady) {
        if (onReady != null) {
            if (connected && inputBinder != null) {
                onReady.run();
                return;
            }
            if (!PENDING.contains(onReady)) {
                PENDING.add(onReady);
            }
        }
        if (connecting) {
            return;
        }
        if (bound) {
            if (!connected) {
                flush(); // bound but input sub-API unavailable: unblock waiters, don't accumulate
            }
            return;
        }
        connecting = true;
        Intent intent = new Intent(ACTION);
        intent.setPackage(PKG);
        boolean ok;
        try {
            ok = ctx.getApplicationContext().bindService(intent, CONN, Context.BIND_AUTO_CREATE);
        } catch (Throwable t) {
            ok = false;
            Log.w(TAG, "TvApi bind threw: " + t);
        }
        if (!ok) {
            connecting = false;
            Log.w(TAG, "TvApi bindService returned false");
            flush();
        }
    }

    /** Drops an onReady callback that has not run yet (its activity is going away). */
    static synchronized void drop(Runnable onReady) {
        PENDING.remove(onReady);
    }

    private static void flush() {
        List<Runnable> run = new ArrayList<>(PENDING);
        PENDING.clear();
        for (Runnable r : run) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    private static IBinder resolveInputBinder(IBinder manager) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_MANAGER);
            if (!manager.transact(TX_GET_INPUT_SOURCE, data, reply, 0)) {
                return null;
            }
            reply.readException();
            return reply.readStrongBinder();
        } catch (Throwable t) {
            Log.w(TAG, "resolveInputBinder failed: " + t);
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    public static boolean isReady() {
        return inputBinder != null;
    }

    /** Switches the active hardware input. Returns false if the vendor API is unavailable. */
    public static boolean setInputSource(int id) {
        IBinder b = inputBinder;
        if (b == null || id < 0) {
            return false;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_INPUT);
            data.writeInt(id);
            if (!b.transact(TX_SET, data, reply, 0)) {
                return false;
            }
            reply.readException();
            boolean ok = reply.readInt() != 0;
            Log.i(TAG, "setInputSource(" + id + ") -> " + ok);
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "setInputSource failed: " + t);
            return false;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /** Reads the id of the currently active input, or -1 when unavailable. */
    public static int currentSourceId() {
        IBinder b = inputBinder;
        if (b == null) {
            return -1;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_INPUT);
            if (!b.transact(TX_CURRENT, data, reply, 0)) {
                return -1;
            }
            reply.readException();
            reply.readInt();      // writeTypedObject presence flag
            return reply.readInt(); // EntityInputSource.id
        } catch (Throwable t) {
            return -1;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /**
     * Reads the full input-source list: id, display name, connection status and category.
     * Returns null when the vendor service is not reachable.
     */
    public static List<com.cvte.tv.api.aidl.EntityInputSource> listSources() {
        IBinder b = inputBinder;
        if (b == null) {
            return null;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_INPUT);
            if (!b.transact(TX_LIST, data, reply, 0)) {
                return null;
            }
            reply.readException();
            return reply.createTypedArrayList(com.cvte.tv.api.aidl.EntityInputSource.CREATOR);
        } catch (Throwable t) {
            Log.w(TAG, "listSources failed: " + t);
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /**
     * Raw hex of the input-source list reply. Used once during development to recover the
     * source ids; the list itself carries vendor-only Parcelable classes we cannot unparcel.
     */
    public static String dumpListHex() {
        IBinder b = inputBinder;
        if (b == null) {
            return "NO_BINDER";
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_INPUT);
            if (!b.transact(TX_LIST, data, reply, 0)) {
                return "TRANSACT_FALSE";
            }
            reply.readException();
            byte[] raw = reply.marshall();
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte x : raw) {
                int v = x & 0xFF;
                if (v < 16) {
                    sb.append('0');
                }
                sb.append(Integer.toHexString(v));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "ERR " + t;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
