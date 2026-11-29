package com.cvte.server.utils;

/* JADX INFO: loaded from: classes.dex */
public class HotkeyUtil {
    public static void sendSimulateKeyEvent(final android.view.KeyEvent keyEvent) {
        com.cvte.server.utils.AsyncHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.utils.HotkeyUtil.1
            @Override // java.lang.Runnable
            public void run() {
                try {
                    new android.app.Instrumentation().sendKeySync(keyEvent);
                } catch (java.lang.Exception e) {
                    e.printStackTrace();
                }
            }
        });
    }

    public static void sendSimulateKeyEvent(final int i) {
        com.cvte.server.utils.AsyncHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.utils.HotkeyUtil.2
            @Override // java.lang.Runnable
            public void run() {
                try {
                    new android.app.Instrumentation().sendKeyDownUpSync(i);
                } catch (java.lang.Exception e) {
                    e.printStackTrace();
                }
            }
        });
    }
}
