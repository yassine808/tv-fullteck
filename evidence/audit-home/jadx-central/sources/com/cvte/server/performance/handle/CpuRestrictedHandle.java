package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class CpuRestrictedHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String KEY = "cpuset_restricted";
    private static final java.lang.String TAG = "SetUiRTSchedHandle";

    public CpuRestrictedHandle(android.content.Context context) {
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
            bundle.putStringArrayList("list", arrayList);
            com.cvte.os.CtvManager.reportEvent(com.cvte.server.ICtvGetDataDefine.WHAT_CPUSET_RESTRICTED_APP_NAME_CHANGE, (android.os.IBinder) null, bundle);
            return;
        }
        com.cvte.os.CtvManager.reportEvent(com.cvte.server.ICtvGetDataDefine.WHAT_CPUSET_RESTRICTED_APP_NAME_CHANGE, (android.os.IBinder) null, new android.os.Bundle());
    }
}
