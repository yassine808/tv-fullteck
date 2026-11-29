package com.cvte.server.performance.datacenter;

/* JADX INFO: loaded from: classes.dex */
public interface IDataCallback {
    java.lang.Object getData(int i, java.lang.String... strArr);

    void onBootPhase(int i);

    boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter);

    void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle);
}
