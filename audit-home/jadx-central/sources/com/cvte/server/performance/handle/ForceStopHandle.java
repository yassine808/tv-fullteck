package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class ForceStopHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String KEY = "forcestop_application";
    private java.lang.String TAG = "ForceStopHandle";
    private android.app.ActivityManager mAm;
    private android.content.Context mContext;

    private android.app.ActivityManager getAm() {
        if (this.mAm == null) {
            this.mAm = (android.app.ActivityManager) this.mContext.getSystemService("activity");
        }
        return this.mAm;
    }

    public ForceStopHandle(android.content.Context context) {
        this.mContext = context;
    }

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        android.app.ActivityManager am = getAm();
        if (am == null) {
            com.cvte.server.utils.LLog.w(this.TAG, "handle do nothing, am was null.");
            return;
        }
        com.cvte.server.provider.xml.Action action = map.get(KEY);
        if (action != null) {
            for (com.cvte.server.provider.xml.Item item : action.getItems()) {
                java.lang.String text = item.getText();
                if (!com.cvte.server.utils.TextUtils.isEmpty(text)) {
                    com.cvte.server.utils.LLog.i(this.TAG, "force-stop : " + text);
                    am.forceStopPackage(item.getText());
                }
            }
        }
    }
}
