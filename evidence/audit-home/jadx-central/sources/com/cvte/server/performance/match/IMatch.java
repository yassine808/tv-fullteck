package com.cvte.server.performance.match;

/* JADX INFO: loaded from: classes.dex */
public abstract class IMatch implements com.cvte.server.ICtvGetDataDefine {
    protected final com.cvte.server.provider.xml.Condition mCondition;

    public abstract boolean match();

    public IMatch(com.cvte.server.provider.xml.Condition condition) {
        this.mCondition = condition;
    }

    public java.lang.Object getData(int i, java.lang.String... strArr) {
        com.cvte.os.CtvManagerInternal ctvManagerInternal = (com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class);
        if (ctvManagerInternal != null) {
            return ctvManagerInternal.getData(i, strArr);
        }
        return null;
    }
}
