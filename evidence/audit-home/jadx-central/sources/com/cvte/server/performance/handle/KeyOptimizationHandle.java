package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class KeyOptimizationHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String KEY = "key_optimization";
    private static final java.lang.String TAG = "KeyOptimizationHandle";
    private boolean empty = true;

    public KeyOptimizationHandle(android.content.Context context) {
    }

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        com.cvte.server.provider.xml.Action action = map.get(KEY);
        if (action == null) {
            if (this.empty) {
                return;
            }
            this.empty = true;
            com.cvte.os.CtvManager.reportEvent(com.cvte.server.ICtvGetDataDefine.WHAT_REPORT_KEY_OPTIMIZATION_CHANGE, (android.os.IBinder) null, new android.os.Bundle());
            return;
        }
        java.util.List<com.cvte.server.provider.xml.Item> items = action.getItems();
        java.util.ArrayList<java.lang.String> arrayList = new java.util.ArrayList<>();
        for (com.cvte.server.provider.xml.Item item : items) {
            if (!com.cvte.server.utils.TextUtils.isEmpty(item.getText())) {
                arrayList.add(item.getText());
            }
        }
        if (arrayList.size() > 0) {
            this.empty = false;
            android.os.Bundle bundle = new android.os.Bundle();
            bundle.putStringArrayList("list", arrayList);
            com.cvte.os.CtvManager.reportEvent(com.cvte.server.ICtvGetDataDefine.WHAT_REPORT_KEY_OPTIMIZATION_CHANGE, (android.os.IBinder) null, bundle);
        }
    }
}
