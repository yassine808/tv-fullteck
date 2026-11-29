package com.cvte.server.manager;

/* JADX INFO: loaded from: classes.dex */
class BaseManager implements com.cvte.server.IEventNotify {
    @Override // com.cvte.server.IEventNotify
    public void onBootPhase(int i) {
    }

    @Override // com.cvte.server.IEventNotify
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
    }

    BaseManager() {
    }

    public java.lang.Object getData(int i, java.lang.String... strArr) {
        com.cvte.os.CtvManagerInternal ctvManagerInternal = (com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class);
        if (ctvManagerInternal != null) {
            return ctvManagerInternal.getData(i, strArr);
        }
        return null;
    }
}
