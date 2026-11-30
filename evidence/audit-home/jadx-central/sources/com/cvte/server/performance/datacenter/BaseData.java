package com.cvte.server.performance.datacenter;

/* JADX INFO: loaded from: classes.dex */
public class BaseData implements com.cvte.server.performance.datacenter.IDataCallback, com.cvte.server.ICtvGetDataDefine {
    private static com.cvte.os.CtvManagerInternal CTV_MANAGER_INTERNAL;
    public com.cvte.server.performance.datacenter.collectdata.BaseCollectData collectData;

    @Override // com.cvte.server.performance.datacenter.IDataCallback
    public java.lang.Object getData(int i, java.lang.String... strArr) {
        return null;
    }

    @Override // com.cvte.server.performance.datacenter.IDataCallback
    public void onBootPhase(int i) {
    }

    @Override // com.cvte.server.performance.datacenter.IDataCallback
    public boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter) {
        return false;
    }

    @Override // com.cvte.server.performance.datacenter.IDataCallback
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
    }

    public static com.cvte.os.CtvManagerInternal getCtvManagerInternal() {
        if (CTV_MANAGER_INTERNAL == null) {
            CTV_MANAGER_INTERNAL = (com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class);
        }
        return CTV_MANAGER_INTERNAL;
    }

    public BaseData() {
        this.collectData = null;
    }

    /* JADX WARN: Code duplicated, block: B:18:0x003e  */
    public BaseData(android.content.Context context) {
        byte b;
        this.collectData = null;
        java.lang.String platform = getPlatform();
        int iHashCode = platform.hashCode();
        if (iHashCode != 96704) {
            if (iHashCode != 108452) {
                if (iHashCode == 3202839 && platform.equals("hisi")) {
                    b = 2;
                } else {
                    b = -1;
                }
            } else if (platform.equals("mtk")) {
                b = 1;
            } else {
                b = -1;
            }
        } else if (platform.equals("aml")) {
            b = 0;
        } else {
            b = -1;
        }
        if (b == 0) {
            this.collectData = new com.cvte.server.performance.datacenter.collectdata.AmlCollectData(context);
        } else if (b == 1) {
            this.collectData = new com.cvte.server.performance.datacenter.collectdata.MtkCollectData();
        } else {
            if (b != 2) {
                return;
            }
            this.collectData = new com.cvte.server.performance.datacenter.collectdata.HisiCollectData();
        }
    }

    private java.lang.String getPlatform() {
        return android.os.SystemProperties.get("persist.vendor.platform", "aml");
    }
}
