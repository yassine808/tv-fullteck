package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class ImmediatelyDropCachesHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String KEY = "drop_caches";
    private static final java.lang.String TAG = "ImmediatelyDropCachesHandle";

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        if (map.get(KEY) != null) {
            com.cvte.server.utils.LLog.d(TAG, "ImmediatelyDropCaches...");
            com.cvte.os.CtvNativeManager.writeFile("/proc/sys/vm/drop_caches", "3");
        }
    }
}
