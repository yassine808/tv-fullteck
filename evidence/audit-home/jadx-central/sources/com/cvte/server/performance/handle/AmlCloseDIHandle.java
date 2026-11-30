package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class AmlCloseDIHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String KEY = "aml_close_di";
    private static final java.lang.String TAG = "AmlCloseDIHandle";
    private boolean bperformance2DI = false;

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        if (map.get(KEY) != null) {
            if (this.bperformance2DI) {
                return;
            }
            com.cvte.os.CtvNativeManager.writeFile("/sys/kernel/debug/di_top/mw_di", "45 0x100000");
            this.bperformance2DI = true;
            com.cvte.server.utils.LLog.i(TAG, "top app occur, do performanceDI");
            return;
        }
        if (this.bperformance2DI) {
            com.cvte.os.CtvNativeManager.writeFile("/sys/kernel/debug/di_top/mw_di", "45 0x00000");
            this.bperformance2DI = false;
            com.cvte.server.utils.LLog.i(TAG, "top app has gone, back performanceDI");
        }
    }
}
