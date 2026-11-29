package com.cvte.server.utils;

/* JADX INFO: loaded from: classes.dex */
public class BroadcastUtil {
    public static final java.lang.String ACTION_APP_EXIT = "android.intent.action.APP.EXIT";
    public static final java.lang.String ACTION_APP_SUSPEND = "android.intent.action.focus.APP.SUSPEND";
    public static final java.lang.String ACTION_FOCUS_EXIT = "android.intent.action.focus.APP.EXIT";
    public static final java.lang.String ACTION_KEYEVENT_BACK = "android.intent.action.focus.KEYEVENT.BACK";
    public static final java.lang.String ACTION_KEYEVENT_DOWN = "android.intent.action.focus.KEYEVENT.DOWN";
    public static final java.lang.String ACTION_KEYEVENT_ENTER = "android.intent.action.focus.KEYEVENT.ENTER";
    public static final java.lang.String ACTION_KEYEVENT_LEFT = "android.intent.action.focus.KEYEVENT.LEFT";
    public static final java.lang.String ACTION_KEYEVENT_RIGHT = "android.intent.action.focus.KEYEVENT.RIGHT";
    public static final java.lang.String ACTION_KEYEVENT_UP = "android.intent.action.focus.KEYEVENT.UP";
    public static final java.lang.String PKG_FOCUS_HELPER = "com.cvte.tv.focushelper";
    private static final java.lang.String TAG = "BroadcastUtil";

    public static void sendBroadcast(final android.content.Context context, final java.lang.String str, final java.lang.String str2) {
        com.cvte.server.utils.AsyncHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.utils.BroadcastUtil.1
            @Override // java.lang.Runnable
            public void run() {
                if (context == null) {
                    com.cvte.server.utils.LLog.e(com.cvte.server.utils.BroadcastUtil.TAG, "context not init yet");
                    return;
                }
                android.content.Intent intent = new android.content.Intent(str);
                intent.setPackage(str2);
                context.sendBroadcast(intent);
            }
        }, 200L);
    }
}
