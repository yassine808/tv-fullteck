package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class SetUiRTSchedHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String KEY = "set_ui_rt_sched";
    private static final java.lang.String TAG = "SetUiRTSchedHandle";

    public SetUiRTSchedHandle(android.content.Context context) {
    }

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        com.cvte.server.provider.xml.Action action = map.get(KEY);
        if (action != null) {
            java.util.List<com.cvte.server.provider.xml.Item> items = action.getItems();
            android.os.Bundle bundle = new android.os.Bundle();
            java.util.ArrayList<java.lang.String> arrayList = new java.util.ArrayList<>();
            for (com.cvte.server.provider.xml.Item item : items) {
                java.lang.String attributeValue = item.getAttributeValue("package_name");
                java.lang.String attributeValue2 = item.getAttributeValue("process_name");
                if (!com.cvte.server.utils.TextUtils.isEmpty(attributeValue) && !com.cvte.server.utils.TextUtils.isEmpty(attributeValue2)) {
                    arrayList.add(attributeValue + "/" + attributeValue2);
                }
            }
            bundle.putStringArrayList("ui_rt_sched", arrayList);
            com.cvte.os.CtvManager.reportEvent(com.cvte.server.ICtvGetDataDefine.WHAT_REPORT_UI_REAL_TIME_SCHED_LIST_CHANGE, (android.os.IBinder) null, bundle);
            return;
        }
        com.cvte.os.CtvManager.reportEvent(com.cvte.server.ICtvGetDataDefine.WHAT_REPORT_UI_REAL_TIME_SCHED_LIST_CHANGE, (android.os.IBinder) null, new android.os.Bundle());
    }
}
