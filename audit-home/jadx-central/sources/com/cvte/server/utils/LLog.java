package com.cvte.server.utils;

/* JADX INFO: loaded from: classes.dex */
public class LLog {
    private static final boolean DEBUG = android.os.SystemProperties.getBoolean("persist.sys.centralcontrol.debug", false);
    private static final java.lang.String LOG_TAG = "CentralControl";

    public static void v(java.lang.String str, java.lang.String str2) {
        if (DEBUG) {
            android.util.Slog.v(LOG_TAG, createMessage(str, str2));
        }
    }

    public static void d(java.lang.String str, java.lang.String str2) {
        if (DEBUG) {
            android.util.Slog.d(LOG_TAG, createMessage(str, str2));
        }
    }

    public static void i(java.lang.String str, java.lang.String str2) {
        if (DEBUG) {
            android.util.Slog.i(LOG_TAG, createMessage(str, str2));
        }
    }

    public static void i(java.lang.String str, java.lang.String str2, java.lang.Throwable th) {
        if (DEBUG) {
            android.util.Slog.i(LOG_TAG, createMessage(str, str2), th);
        }
    }

    public static void w(java.lang.String str, java.lang.String str2) {
        if (DEBUG) {
            android.util.Slog.w(LOG_TAG, createMessage(str, str2));
        }
    }

    public static void w(java.lang.String str, java.lang.String str2, java.lang.Throwable th) {
        if (DEBUG) {
            android.util.Slog.w(LOG_TAG, createMessage(str, str2), th);
        }
    }

    public static void e(java.lang.String str, java.lang.String str2) {
        if (DEBUG) {
            android.util.Slog.e(LOG_TAG, createMessage(str, str2));
        }
    }

    public static void e(java.lang.String str, java.lang.String str2, java.lang.Throwable th) {
        if (DEBUG) {
            android.util.Slog.e(LOG_TAG, createMessage(str, str2), th);
        }
    }

    private static java.lang.String createMessage(java.lang.String str, java.lang.String str2) {
        return "[" + str + "]" + str2;
    }
}
