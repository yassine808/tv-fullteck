package com.cvte.server;

/* JADX INFO: loaded from: classes.dex */
public class CtvTaskCallbackManager {
    private static final java.lang.String TAG = "CtvTaskCallbackManager";
    public static final int WHAT_HIDE_TOAST = 1003;
    public static final int WHAT_SHOW_TOAST = 1002;
    public static final int WHAT_VOLUME_CHANGE = 1000;
    public static final int WHAT_VOLUME_MUTE_CHANGE = 1001;
    private static android.os.RemoteCallbackList<com.cvte.os.ICtvTaskCallback> mCallBacks = new android.os.RemoteCallbackList<>();

    public static void registerCallback(int[] iArr, com.cvte.os.ICtvTaskCallback iCtvTaskCallback) {
        if (iArr == null || iCtvTaskCallback == null || iArr.length == 0) {
            return;
        }
        mCallBacks.register(iCtvTaskCallback, iArr);
    }

    public static void unRegisterCallback(com.cvte.os.ICtvTaskCallback iCtvTaskCallback) {
        if (iCtvTaskCallback == null) {
            return;
        }
        mCallBacks.unregister(iCtvTaskCallback);
    }

    public static void dispatchMessage(android.os.Message message) {
        if (message == null) {
            return;
        }
        try {
            int iBeginBroadcast = mCallBacks.beginBroadcast();
            for (int i = 0; i < iBeginBroadcast; i++) {
                if (contain((int[]) mCallBacks.getBroadcastCookie(i), message.what)) {
                    try {
                        mCallBacks.getBroadcastItem(i).actionPerformed(message);
                    } catch (android.os.RemoteException e) {
                        com.cvte.server.utils.LLog.w(TAG, "actionPerformed error, msg.what : " + message.what, e);
                    }
                }
            }
            mCallBacks.finishBroadcast();
        } catch (java.lang.Exception e2) {
            com.cvte.server.utils.LLog.w(TAG, "dispatchMessage error, msg.what : " + message.what, e2);
        }
    }

    private static boolean contain(int[] iArr, int i) {
        if (iArr != null && iArr.length != 0) {
            for (int i2 : iArr) {
                if (i2 == i) {
                    return true;
                }
            }
        }
        return false;
    }
}
