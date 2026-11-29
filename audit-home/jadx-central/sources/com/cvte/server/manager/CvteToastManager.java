package com.cvte.server.manager;

/* JADX INFO: loaded from: classes.dex */
public final class CvteToastManager extends com.cvte.server.manager.BaseManager {
    private final java.lang.String TAG = "CvteToastManager";
    private android.content.Context mContext;

    @Override // com.cvte.server.manager.BaseManager
    public /* bridge */ /* synthetic */ java.lang.Object getData(int i, java.lang.String[] strArr) {
        return super.getData(i, strArr);
    }

    @Override // com.cvte.server.manager.BaseManager, com.cvte.server.IEventNotify
    public /* bridge */ /* synthetic */ void onBootPhase(int i) {
        super.onBootPhase(i);
    }

    @Override // com.cvte.server.manager.BaseManager, com.cvte.server.IEventNotify
    public /* bridge */ /* synthetic */ void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        super.reportEvent(i, iBinder, bundle);
    }

    public CvteToastManager(android.content.Context context) {
        this.mContext = context;
    }

    public void showToast(java.lang.Object... objArr) {
        if (objArr == null || objArr.length < 1) {
            com.cvte.server.utils.LLog.e("CvteToastManager", "showToast args is null or length < 1");
            return;
        }
        android.os.Message messageObtain = android.os.Message.obtain();
        messageObtain.what = com.cvte.server.CtvTaskCallbackManager.WHAT_SHOW_TOAST;
        android.os.Bundle bundle = new android.os.Bundle();
        try {
            bundle.putInt("uid", ((java.lang.Integer) objArr[0]).intValue());
            bundle.putString("packageName", (java.lang.String) objArr[1]);
            java.lang.Object obj = objArr[2];
            if (obj instanceof android.os.IBinder) {
                bundle.putBinder("token", (android.os.IBinder) obj);
            } else {
                java.lang.StringBuilder sb = new java.lang.StringBuilder();
                sb.append("Expected IBinder at args[2], but got: ");
                java.lang.Object obj2 = objArr[2];
                sb.append(obj2 != null ? obj2.getClass().getName() : "null");
                com.cvte.server.utils.LLog.e("CvteToastManager", sb.toString());
                bundle.putBinder("token", null);
            }
            java.lang.Object obj3 = objArr[3];
            if (obj3 instanceof java.lang.CharSequence) {
                bundle.putCharSequence("text", (java.lang.CharSequence) obj3);
            } else if (!(obj3 instanceof java.lang.String)) {
                com.cvte.server.utils.LLog.e("CvteToastManager", "Expected CharSequence at args[3]");
                bundle.putCharSequence("text", "");
            } else {
                bundle.putCharSequence("text", (java.lang.String) obj3);
            }
            java.lang.Object obj4 = objArr[4];
            if (!(obj4 instanceof android.os.IBinder)) {
                com.cvte.server.utils.LLog.e("CvteToastManager", "Expected IBinder at args[4]");
                bundle.putBinder("windowToken", null);
            } else {
                bundle.putBinder("windowToken", (android.os.IBinder) obj4);
            }
            bundle.putInt("duration", ((java.lang.Integer) objArr[5]).intValue());
            java.lang.StringBuilder sb2 = new java.lang.StringBuilder();
            sb2.append("Skipping args[6]: ");
            java.lang.Object obj5 = objArr[6];
            sb2.append(obj5 != null ? obj5.getClass().getName() : "null");
            com.cvte.server.utils.LLog.d("CvteToastManager", sb2.toString());
            bundle.putInt("displayId", ((java.lang.Integer) objArr[7]).intValue());
            messageObtain.setData(bundle);
            com.cvte.server.CtvTaskCallbackManager.dispatchMessage(messageObtain);
        } catch (java.lang.ClassCastException e) {
            com.cvte.server.utils.LLog.e("CvteToastManager", "Type conversion error in showToast", e);
        }
    }

    public void hideToast(java.lang.Object... objArr) {
        com.cvte.server.utils.LLog.d("CvteToastManager", "hideToast");
        if (objArr.length < 2) {
            com.cvte.server.utils.LLog.e("CvteToastManager", "Not enough arguments for hideToast");
            return;
        }
        android.os.Message messageObtain = android.os.Message.obtain();
        messageObtain.what = com.cvte.server.CtvTaskCallbackManager.WHAT_HIDE_TOAST;
        android.os.Bundle bundle = new android.os.Bundle();
        try {
            bundle.putString("packageName", (java.lang.String) objArr[0]);
            java.lang.Object obj = objArr[1];
            if (obj instanceof android.os.IBinder) {
                bundle.putBinder("token", (android.os.IBinder) obj);
            } else {
                com.cvte.server.utils.LLog.e("CvteToastManager", "Expected IBinder at args[1]");
                bundle.putBinder("token", null);
            }
            messageObtain.setData(bundle);
            com.cvte.server.CtvTaskCallbackManager.dispatchMessage(messageObtain);
        } catch (java.lang.ClassCastException e) {
            com.cvte.server.utils.LLog.e("CvteToastManager", "Type conversion error in hideToast", e);
        }
    }
}
