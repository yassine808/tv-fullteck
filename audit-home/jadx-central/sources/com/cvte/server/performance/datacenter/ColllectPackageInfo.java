package com.cvte.server.performance.datacenter;

/* JADX INFO: loaded from: classes.dex */
public class ColllectPackageInfo extends com.cvte.server.performance.datacenter.BaseData {
    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public void onBootPhase(int i) {
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter) {
        return false;
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public java.lang.Object getData(int i, java.lang.String... strArr) {
        switch (i) {
            case com.cvte.server.ICtvGetDataDefine.WHAT_GET_CURRENT_PACKAGENAME /* 2010 */:
                return getCurrentPackageName();
            case com.cvte.server.ICtvGetDataDefine.WHAT_GET_CURRENT_CLASSNAME /* 2011 */:
                return getCurrentClassName();
            case com.cvte.server.ICtvGetDataDefine.WHAT_GET_PREV_PACKAGENAME /* 2012 */:
                return getPrevPackageName();
            case com.cvte.server.ICtvGetDataDefine.WHAT_GET_PREV_CLASSNAME /* 2013 */:
                return getPrevClassName();
            default:
                return null;
        }
    }

    private java.lang.String getCurrentPackageName() {
        return android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, "");
    }

    private java.lang.String getCurrentClassName() {
        return android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "");
    }

    private java.lang.String getPrevPackageName() {
        return android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_PREV_APK, "");
    }

    private java.lang.String getPrevClassName() {
        return android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_PREV_CLASS, "");
    }
}
