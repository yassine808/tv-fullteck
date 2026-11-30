package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public abstract class BaseHandle implements com.cvte.server.performance.handle.IHandleAction, com.cvte.server.ICtvGetDataDefine {
    @Override // com.cvte.server.performance.handle.IHandleAction
    public void onBootPhase(int i) {
    }

    public java.lang.Object getData(int i, java.lang.String... strArr) {
        com.cvte.os.CtvManagerInternal ctvManagerInternal = (com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class);
        if (ctvManagerInternal != null) {
            return ctvManagerInternal.getData(i, strArr);
        }
        return null;
    }
}
