package com.cvte.server.performance.datacenter;

/* JADX INFO: loaded from: classes.dex */
public class ForegroundWindow extends com.cvte.server.performance.datacenter.BaseData {
    private static final java.lang.String TYPE_APP_FOREGROUND_WINDOW = "foreground_window";
    private java.lang.String TAG = "ForegroundWindow";
    private android.util.ArrayMap<java.lang.String, java.util.List<com.cvte.server.performance.datacenter.ForegroundWindow.WinData>> mWins = new android.util.ArrayMap<>();
    private android.util.ArrayMap<java.lang.String, android.os.IBinder> mTokens = new android.util.ArrayMap<>();

    public ForegroundWindow(android.content.Context context) {
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        boolean z = false;
        boolean z2 = true;
        if (i != 5) {
            if (i != 6) {
                return;
            }
            java.lang.String string = bundle.getString("extra.PACKAGE_NAME");
            java.lang.String string2 = bundle.getString("extra.ACTIVITY_NAME");
            int i2 = bundle.getInt("extra.PID");
            int i3 = bundle.getInt("extra.UID");
            java.lang.String string3 = bundle.getString("extra.PROCESS_NAME");
            com.cvte.server.utils.LLog.i(this.TAG, "remove window : " + string + "/" + string2 + ", " + i3 + "/" + i2 + ", " + string3);
            if (this.mTokens.get(string) == null) {
                return;
            }
            java.util.List<com.cvte.server.performance.datacenter.ForegroundWindow.WinData> list = this.mWins.get(string);
            if (list == null || list.size() == 0) {
                z = true;
            } else {
                java.util.Iterator<com.cvte.server.performance.datacenter.ForegroundWindow.WinData> it = list.iterator();
                while (it.hasNext()) {
                    if (it.next().mId.equals(string2)) {
                        it.remove();
                        break;
                    }
                }
            }
            if (list == null || list.size() != 0) {
                z2 = z;
            } else {
                this.mWins.remove(string);
            }
            if (z2) {
                com.cvte.server.utils.LLog.i(this.TAG, "release : " + string + "/" + string2);
                com.cvte.server.performance.datacenter.BaseData.getCtvManagerInternal().releaseSceneLock(this.mTokens.get(string));
                return;
            }
            return;
        }
        java.lang.String string4 = bundle.getString("extra.PACKAGE_NAME");
        java.lang.String string5 = bundle.getString("extra.ACTIVITY_NAME");
        int i4 = bundle.getInt("extra.PID");
        int i5 = bundle.getInt("extra.UID");
        java.lang.String string6 = bundle.getString("extra.PROCESS_NAME");
        com.cvte.server.utils.LLog.i(this.TAG, "add window : " + string4 + "/" + string5 + ", " + i5 + "/" + i4 + ", " + string6);
        java.util.List<com.cvte.server.performance.datacenter.ForegroundWindow.WinData> list2 = this.mWins.get(string4);
        if (list2 != null && list2.size() > 0) {
            com.cvte.server.performance.datacenter.ForegroundWindow.WinData winData = new com.cvte.server.performance.datacenter.ForegroundWindow.WinData();
            winData.mId = string5;
            winData.mPackageName = string4;
            winData.mPid = i4;
            winData.mUid = i5;
            winData.mWinName = string6;
            list2.add(winData);
            return;
        }
        java.util.List list3 = (java.util.List) com.cvte.server.performance.datacenter.BaseData.getCtvManagerInternal().getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_SCENES_BY_TYPE, new java.lang.String[]{TYPE_APP_FOREGROUND_WINDOW});
        if (list3 == null || list3.size() == 0) {
            return;
        }
        java.util.Iterator it2 = list3.iterator();
        while (it2.hasNext()) {
            if (string4.equals(((com.cvte.server.provider.xml.Scene) it2.next()).getPackageName())) {
                java.util.List<com.cvte.server.performance.datacenter.ForegroundWindow.WinData> arrayList = this.mWins.get(string4);
                if (arrayList == null || arrayList.size() == 0) {
                    arrayList = new java.util.ArrayList<>();
                    this.mWins.put(string4, arrayList);
                    z = true;
                }
                com.cvte.server.performance.datacenter.ForegroundWindow.WinData winData2 = new com.cvte.server.performance.datacenter.ForegroundWindow.WinData();
                winData2.mId = string5;
                winData2.mPackageName = string4;
                winData2.mPid = i4;
                winData2.mUid = i5;
                winData2.mWinName = string6;
                arrayList.add(winData2);
                if (z) {
                    com.cvte.server.utils.LLog.i(this.TAG, "acquire : " + winData2.toString());
                    android.os.Binder binder = new android.os.Binder();
                    com.cvte.server.performance.datacenter.BaseData.getCtvManagerInternal().acquireSceneLock(binder, TYPE_APP_FOREGROUND_WINDOW, string4, (java.lang.String) null, (java.lang.String) null, 0L);
                    this.mTokens.put(string4, binder);
                    return;
                }
                return;
            }
        }
    }

    private static class WinData {
        java.lang.String mId;
        java.lang.String mPackageName;
        int mPid;
        int mUid;
        java.lang.String mWinName;

        private WinData() {
        }

        public java.lang.String toString() {
            return this.mPackageName + "/" + this.mId;
        }
    }
}
