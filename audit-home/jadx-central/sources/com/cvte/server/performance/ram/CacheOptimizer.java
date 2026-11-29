package com.cvte.server.performance.ram;

/* JADX INFO: loaded from: classes.dex */
public class CacheOptimizer {
    private int FREE_RAM_SLEEP_TIME;
    private java.lang.Runnable mRunnable;
    private final java.lang.String FILE_PROC_MEMINFO = "/proc/meminfo";
    private final java.lang.String TAG = "CacheOptimizer";
    private long sTotalRam = 0;
    private long sAvailRam = 0;
    private long sFreeRam = 0;
    private long sCachedRam = 0;
    private int sRamStatusLevel = 0;
    private final java.lang.String PROP_FREE_RAM_CRITICAL = "ro.CVT_LR_FREERAM_CRITICAL";
    private final java.lang.String PROP_FREE_RAM_LOW = "ro.CVT_LR_FREERAM_LOW";
    private final java.lang.String PROP_FREE_RAM_NORMAL = "ro.CVT_LR_FREERAM_NORMAL";
    private final java.lang.String PROP_FREE_RAM_SLEEP = "ro.CVT_LR_FREERAM_SLEEP";
    private int FREE_RAM_CRITICAL = android.os.SystemProperties.getInt("ro.CVT_LR_FREERAM_CRITICAL", 46080);
    private int FREE_RAM_LOW = android.os.SystemProperties.getInt("ro.CVT_LR_FREERAM_LOW", 69120);
    private int FREE_RAM_NORMAL = android.os.SystemProperties.getInt("ro.CVT_LR_FREERAM_NORMAL", 92160);

    public CacheOptimizer() {
        this.FREE_RAM_SLEEP_TIME = android.os.SystemProperties.getInt("ro.CVT_LR_FREERAM_SLEEP", android.os.SystemProperties.get("ro.cvte.ddr", "unkown").equals("1G") ? 5000 : 10000);
        this.mRunnable = new java.lang.Runnable() { // from class: com.cvte.server.performance.ram.CacheOptimizer.1
            @Override // java.lang.Runnable
            public void run() {
                com.cvte.server.performance.ram.CacheOptimizer.this.updateRamStatusLevel();
                com.cvte.server.utils.LLog.i("CacheOptimizer", "sCachedRam = " + com.cvte.server.performance.ram.CacheOptimizer.this.sCachedRam + " sRamStatusLevel = " + com.cvte.server.performance.ram.CacheOptimizer.this.sRamStatusLevel);
                if (com.cvte.server.performance.ram.CacheOptimizer.this.sRamStatusLevel > 0) {
                    com.cvte.os.CtvNativeManager.writeFile("/proc/sys/vm/drop_caches", java.lang.String.valueOf(com.cvte.server.performance.ram.CacheOptimizer.this.sRamStatusLevel));
                }
                com.cvte.server.utils.AsyncHandler.getHandler("io_async").postDelayed(com.cvte.server.performance.ram.CacheOptimizer.this.mRunnable, com.cvte.server.performance.ram.CacheOptimizer.this.FREE_RAM_SLEEP_TIME);
            }
        };
    }

    private void updateRamStatus() {
        java.util.StringTokenizer stringTokenizer = new java.util.StringTokenizer(com.cvte.os.CtvNativeManager.readFile("/proc/meminfo"), "\n");
        while (stringTokenizer.hasMoreTokens()) {
            java.util.StringTokenizer stringTokenizer2 = new java.util.StringTokenizer(stringTokenizer.nextToken(), ":");
            java.lang.String strTrim = stringTokenizer2.nextToken().trim();
            long j = java.lang.Long.parseLong(stringTokenizer2.nextToken().trim().replace(" kB", ""));
            if (strTrim.startsWith("MemTotal")) {
                this.sTotalRam = j;
            } else if (strTrim.startsWith("MemFree")) {
                this.sFreeRam = j;
            } else if (strTrim.startsWith("MemAvailable")) {
                this.sAvailRam = j;
            } else if (!strTrim.startsWith("Buffers") && !strTrim.startsWith("Cached")) {
                strTrim.startsWith("Mapped");
            }
        }
        com.cvte.server.utils.LLog.i("CacheOptimizer", "updateRamStatus MemTotal : " + this.sTotalRam + "kB, MemFree : " + this.sFreeRam + "kB, MemAvailable : " + this.sAvailRam + "kB");
    }

    private long getTotalRam() {
        return this.sTotalRam;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void updateRamStatusLevel() {
        updateRamStatus();
        this.sRamStatusLevel = 0;
        long j = this.sFreeRam;
        int i = this.FREE_RAM_CRITICAL;
        if (j < i) {
            this.sRamStatusLevel = 3;
            return;
        }
        if (j > i && j < this.FREE_RAM_LOW) {
            this.sRamStatusLevel = 2;
        } else {
            if (j <= this.FREE_RAM_LOW || j >= this.FREE_RAM_NORMAL) {
                return;
            }
            this.sRamStatusLevel = 1;
        }
    }

    public void doDropCache() {
        com.cvte.server.utils.AsyncHandler.getHandler("io_async").removeCallbacks(this.mRunnable);
        com.cvte.server.utils.AsyncHandler.postIo(this.mRunnable, 1500L);
    }
}
