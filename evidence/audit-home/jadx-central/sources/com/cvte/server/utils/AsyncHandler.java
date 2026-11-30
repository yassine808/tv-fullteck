package com.cvte.server.utils;

/* JADX INFO: loaded from: classes.dex */
public class AsyncHandler {
    private static volatile android.os.Handler IO_HANDLER;
    private static volatile android.os.Handler SERIA_HANDLER;
    private static java.lang.Object HANDLER_THREAD_LOCK = new java.lang.Object();
    private static java.util.Map<java.lang.String, android.os.HandlerThread> HANDLER_THREAD_CACHED = new java.util.HashMap();
    private static java.util.Map<android.os.Looper, android.os.Handler> HANDLER_CACHED = new java.util.HashMap();

    public static android.os.Looper getThreadLooper(java.lang.String str) {
        return getThreadLooper(str, true);
    }

    public static android.os.Looper getThreadLooper(java.lang.String str, boolean z) {
        return getThreadLooper(str, z, 0);
    }

    public static android.os.Looper getThreadLooper(java.lang.String str, boolean z, int i) {
        android.os.HandlerThread handlerThread;
        if (z) {
            synchronized (HANDLER_THREAD_LOCK) {
                try {
                    handlerThread = HANDLER_THREAD_CACHED.get(str);
                    if (handlerThread == null) {
                        handlerThread = new android.os.HandlerThread(str, i);
                        handlerThread.start();
                        HANDLER_THREAD_CACHED.put(str, handlerThread);
                    }
                } catch (java.lang.Throwable th) {
                    throw th;
                }
            }
        } else {
            handlerThread = new android.os.HandlerThread(str, i);
            handlerThread.start();
        }
        return handlerThread.getLooper();
    }

    public static android.os.Handler getHandler(java.lang.String str) {
        return getHandler(str, true);
    }

    public static android.os.Handler getHandler(java.lang.String str, boolean z) {
        return getHandler(str, z, 0);
    }

    public static android.os.Handler getHandler(java.lang.String str, boolean z, int i) {
        android.os.Handler handler;
        if (z) {
            synchronized (HANDLER_THREAD_LOCK) {
                try {
                    android.os.Looper threadLooper = getThreadLooper(str, z, i);
                    handler = HANDLER_CACHED.get(threadLooper);
                    if (handler == null) {
                        handler = new android.os.Handler(threadLooper);
                        HANDLER_CACHED.put(threadLooper, handler);
                    }
                } catch (java.lang.Throwable th) {
                    throw th;
                }
            }
            return handler;
        }
        android.os.HandlerThread handlerThread = new android.os.HandlerThread(str, i);
        handlerThread.start();
        return new android.os.Handler(handlerThread.getLooper());
    }

    public static void post(java.lang.Runnable runnable) {
        post(runnable, 0L);
    }

    public static void post(java.lang.Runnable runnable, long j) {
        if (SERIA_HANDLER == null) {
            SERIA_HANDLER = getHandler("async");
        }
        SERIA_HANDLER.postDelayed(runnable, j);
    }

    public static void postIo(java.lang.Runnable runnable) {
        postIo(runnable, 0L);
    }

    public static void postIo(java.lang.Runnable runnable, long j) {
        if (IO_HANDLER == null) {
            IO_HANDLER = getHandler("io_async");
        }
        IO_HANDLER.postDelayed(runnable, j);
    }
}
