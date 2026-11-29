package com.cvte.server.performance.datacenter;

/* JADX INFO: loaded from: classes.dex */
public class CollectInputSourceInfo extends com.cvte.server.performance.datacenter.BaseData {
    private android.content.Context mContext;

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter) {
        return false;
    }

    public CollectInputSourceInfo(android.content.Context context) {
        super(context);
        this.mContext = context;
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public java.lang.Object getData(int i, java.lang.String... strArr) {
        return this.collectData.getData(i);
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public void onBootPhase(int i) {
        if (1000 == i) {
            this.mContext.getContentResolver().registerContentObserver(android.provider.Settings.System.getUriFor("tv_current_device_id"), true, new com.cvte.server.performance.datacenter.observer.SettingsObserver(this.mContext));
        }
    }
}
