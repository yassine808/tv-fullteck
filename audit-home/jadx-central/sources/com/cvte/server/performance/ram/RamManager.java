package com.cvte.server.performance.ram;

/* JADX INFO: loaded from: classes.dex */
public class RamManager implements com.cvte.server.ICtvGetDataDefine {
    private boolean CVT_EN_DROP_CACHES;
    private com.cvte.server.performance.ram.CacheOptimizer mCacheOptimizer;

    public RamManager() {
        this.CVT_EN_DROP_CACHES = android.os.SystemProperties.get("ro.CVT_EN_DROP_CACHES", "0").equals("1") || android.os.SystemProperties.get("ro.cvte.ddr", "unkown").equals("1G");
        this.mCacheOptimizer = new com.cvte.server.performance.ram.CacheOptimizer();
    }

    public void onBootPhase(int i) {
        if (i == 1000 && this.CVT_EN_DROP_CACHES) {
            this.mCacheOptimizer.doDropCache();
        }
    }

    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        if ((i == 5 || i == 6) && this.CVT_EN_DROP_CACHES) {
            this.mCacheOptimizer.doDropCache();
        }
    }
}
