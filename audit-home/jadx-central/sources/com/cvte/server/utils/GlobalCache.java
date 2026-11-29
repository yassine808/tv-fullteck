package com.cvte.server.utils;

/* JADX INFO: loaded from: classes.dex */
public class GlobalCache {
    private static android.util.ArrayMap<java.lang.String, java.lang.String> CACHE = new android.util.ArrayMap<>();

    public static void put(java.lang.String str, java.lang.String str2) {
        CACHE.put(str, str2);
    }

    public static <T> T get(java.lang.String str, T t) {
        T t2 = (T) CACHE.get(str);
        return t2 != null ? t2 : t;
    }
}
