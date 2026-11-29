package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class KillHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String KEY = "kill_process";
    private static final java.lang.String TAG = "KillHandle";

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        int iIntValue;
        com.cvte.server.provider.xml.Action action = map.get(KEY);
        if (action != null) {
            java.util.Iterator<com.cvte.server.provider.xml.Item> it = action.getItems().iterator();
            while (it.hasNext()) {
                java.lang.String value = it.next().getValue();
                java.lang.Object data = getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_PROCESS_PID_BY_PROCESS_NAME, value);
                if (data != null && -1 != (iIntValue = ((java.lang.Integer) data).intValue())) {
                    com.cvte.server.utils.LLog.i(TAG, "kill " + value + ":" + iIntValue);
                    android.os.Process.killProcessQuiet(iIntValue);
                }
            }
        }
    }
}
