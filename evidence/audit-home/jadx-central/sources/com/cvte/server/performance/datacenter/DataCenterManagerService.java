package com.cvte.server.performance.datacenter;

/* JADX INFO: loaded from: classes.dex */
public class DataCenterManagerService implements com.cvte.os.ICtvDataDefine, com.cvte.server.performance.datacenter.IDataCallback {
    private static final java.lang.String TAG = "DataCenterManager";
    private final android.content.Context mContext;
    private java.util.List<com.cvte.server.performance.datacenter.IDataCallback> mDatas = new java.util.ArrayList();
    private final android.os.Handler mHandler;

    public DataCenterManagerService(android.content.Context context, android.os.Looper looper) {
        this.mContext = context;
        this.mHandler = new android.os.Handler(looper);
        this.mDatas.add(new com.cvte.server.performance.datacenter.CollectDecoderInfo(context));
        this.mDatas.add(new com.cvte.server.performance.datacenter.SystemInformation(context, looper));
        this.mDatas.add(new com.cvte.server.performance.datacenter.CollectInputSourceInfo(context));
        this.mDatas.add(new com.cvte.server.performance.datacenter.ForegroundWindow(context));
        this.mDatas.add(new com.cvte.server.performance.datacenter.ColllectPackageInfo());
    }

    @Override // com.cvte.server.performance.datacenter.IDataCallback
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        java.util.Iterator<com.cvte.server.performance.datacenter.IDataCallback> it = this.mDatas.iterator();
        while (it.hasNext()) {
            it.next().reportEvent(i, iBinder, bundle);
        }
    }

    @Override // com.cvte.server.performance.datacenter.IDataCallback
    public void onBootPhase(int i) {
        java.util.Iterator<com.cvte.server.performance.datacenter.IDataCallback> it = this.mDatas.iterator();
        while (it.hasNext()) {
            it.next().onBootPhase(i);
        }
    }

    @Override // com.cvte.server.performance.datacenter.IDataCallback
    public java.lang.Object getData(int i, java.lang.String... strArr) {
        java.util.Iterator<com.cvte.server.performance.datacenter.IDataCallback> it = this.mDatas.iterator();
        while (it.hasNext()) {
            java.lang.Object data = it.next().getData(i, strArr);
            if (data != null) {
                return data;
            }
        }
        return null;
    }

    @Override // com.cvte.server.performance.datacenter.IDataCallback
    public boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter) {
        java.util.Iterator<com.cvte.server.performance.datacenter.IDataCallback> it = this.mDatas.iterator();
        boolean z = false;
        while (it.hasNext()) {
            boolean zOnCommand = it.next().onCommand(str, printWriter);
            if (zOnCommand) {
                z = zOnCommand;
            }
        }
        return z;
    }
}
