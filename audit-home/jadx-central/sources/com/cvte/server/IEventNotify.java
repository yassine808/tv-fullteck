package com.cvte.server;

/* JADX INFO: loaded from: classes.dex */
public interface IEventNotify extends com.cvte.server.ICtvGetDataDefine {
    void onBootPhase(int i);

    void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle);
}
