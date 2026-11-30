package com.cvte.server.performance.datacenter;

/* JADX INFO: loaded from: classes.dex */
public class SystemInformation extends com.cvte.server.performance.datacenter.BaseData {
    private static final java.lang.String TYPE_APP_COLD_START = "app_cold_start";
    private final java.lang.String TAG = "SystemInformation";
    private android.util.SparseArray<com.cvte.server.performance.bean.ProcInfo> mProcInfos = new android.util.SparseArray<>(50);
    private android.util.ArrayMap<java.lang.String, com.cvte.server.performance.datacenter.SystemInformation.ColdStartApp> mColdStartApps = new android.util.ArrayMap<>();
    private android.util.ArraySet<java.lang.String> mRealTime = new android.util.ArraySet<>();
    private android.util.ArraySet<java.lang.String> mSchedOtherHighestPR = new android.util.ArraySet<>();

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public void onBootPhase(int i) {
    }

    public SystemInformation(android.content.Context context, android.os.Looper looper) {
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        com.cvte.server.performance.datacenter.SystemInformation.ColdStartApp coldStartApp;
        com.cvte.server.performance.datacenter.SystemInformation.ColdStartApp coldStartAppRemove;
        boolean zIsEmpty;
        boolean zIsEmpty2;
        com.cvte.server.performance.datacenter.SystemInformation.ColdStartApp coldStartAppRemove2;
        com.cvte.server.performance.bean.ProcInfo procInfo;
        boolean zContains;
        boolean zContains2;
        boolean zContains3 = true;
        if (i == 1) {
            int i2 = bundle.getInt("extra.PID");
            int i3 = bundle.getInt("extra.UID");
            java.lang.String string = bundle.getString("extra.PACKAGE_NAME");
            java.lang.String string2 = bundle.getString("extra.PROCESS_NAME");
            com.cvte.server.performance.bean.ProcInfo procInfoBuild = new com.cvte.server.performance.bean.ProcInfo.Builder().setPid(i2).setUid(i3).setPackageName(string).setProcessName(string2).build();
            synchronized (this.mProcInfos) {
                this.mProcInfos.put(i2, procInfoBuild);
            }
            java.lang.String str = string + "/" + string2;
            synchronized (this.mColdStartApps) {
                coldStartApp = this.mColdStartApps.get(str);
            }
            if (coldStartApp != null) {
                com.cvte.server.utils.LLog.i("SystemInformation", "App cold start scene proc start " + coldStartApp.mPackageName + "/" + coldStartApp.mProcessName + "#" + i2);
                return;
            }
            return;
        }
        if (i == 2) {
            int i4 = bundle.getInt("extra.PID");
            synchronized (this.mProcInfos) {
                this.mProcInfos.remove(i4);
            }
            java.lang.String str2 = bundle.getString("extra.PACKAGE_NAME") + "/" + bundle.getString("extra.PROCESS_NAME");
            synchronized (this.mColdStartApps) {
                coldStartAppRemove = this.mColdStartApps.remove(str2);
            }
            if (coldStartAppRemove != null) {
                com.cvte.server.performance.datacenter.BaseData.getCtvManagerInternal().releaseSceneLock(coldStartAppRemove.mToken);
                com.cvte.server.utils.LLog.i("SystemInformation", "App cold start finish cost : " + (android.os.SystemClock.uptimeMillis() - coldStartAppRemove.mStartTime) + " ms, " + coldStartAppRemove.mPackageName + "/" + coldStartAppRemove.mProcessName + ", cause : process died.");
                return;
            }
            return;
        }
        int i5 = 0;
        if (i == 2009) {
            java.util.ArrayList<java.lang.String> stringArrayList = bundle.getStringArrayList("ui_rt_sched");
            if (stringArrayList == null || stringArrayList.size() == 0) {
                android.util.ArraySet arraySet = new android.util.ArraySet();
                synchronized (this.mRealTime) {
                    arraySet.addAll((android.util.ArraySet) this.mRealTime);
                    this.mRealTime.clear();
                }
                if (arraySet.size() > 0) {
                    synchronized (this.mProcInfos) {
                        while (i5 < this.mProcInfos.size()) {
                            try {
                                com.cvte.server.performance.bean.ProcInfo procInfoValueAt = this.mProcInfos.valueAt(i5);
                                if (arraySet.contains(procInfoValueAt.getPackageName() + "/" + procInfoValueAt.getProcessName())) {
                                    resetThreadPriority(procInfoValueAt);
                                }
                                i5++;
                            } catch (java.lang.Throwable th) {
                                throw th;
                            }
                        }
                    }
                    return;
                }
                return;
            }
            synchronized (this.mRealTime) {
                zIsEmpty = this.mRealTime.isEmpty();
            }
            if (zIsEmpty) {
                synchronized (this.mRealTime) {
                    this.mRealTime.addAll(stringArrayList);
                }
                synchronized (this.mProcInfos) {
                    while (i5 < this.mProcInfos.size()) {
                        try {
                            com.cvte.server.performance.bean.ProcInfo procInfoValueAt2 = this.mProcInfos.valueAt(i5);
                            if (stringArrayList.contains(procInfoValueAt2.getPackageName() + "/" + procInfoValueAt2.getProcessName())) {
                                setUiThreadRt(procInfoValueAt2);
                            }
                            i5++;
                        } catch (java.lang.Throwable th2) {
                            throw th2;
                        }
                    }
                }
                return;
            }
            synchronized (this.mRealTime) {
                try {
                    if (this.mRealTime.size() == stringArrayList.size()) {
                        java.util.Iterator<java.lang.String> it = stringArrayList.iterator();
                        while (it.hasNext()) {
                            zContains3 &= this.mRealTime.contains(it.next());
                        }
                        if (zContains3) {
                            com.cvte.server.utils.LLog.i("SystemInformation", "same list : " + stringArrayList + ", rt : " + this.mRealTime);
                            return;
                        }
                    }
                    android.util.ArraySet<? extends java.lang.String> arraySet2 = new android.util.ArraySet<>();
                    synchronized (this.mRealTime) {
                        arraySet2.addAll((android.util.ArraySet<? extends java.lang.Object>) this.mRealTime);
                        arraySet2.removeAll(stringArrayList);
                        this.mRealTime.removeAll(arraySet2);
                    }
                    if (arraySet2.size() > 0) {
                        synchronized (this.mProcInfos) {
                            for (int i6 = 0; i6 < this.mProcInfos.size(); i6++) {
                                try {
                                    com.cvte.server.performance.bean.ProcInfo procInfoValueAt3 = this.mProcInfos.valueAt(i6);
                                    if (arraySet2.contains(procInfoValueAt3.getPackageName() + "/" + procInfoValueAt3.getProcessName())) {
                                        resetThreadPriority(procInfoValueAt3);
                                    }
                                } catch (java.lang.Throwable th3) {
                                    throw th3;
                                }
                            }
                        }
                    }
                    android.util.ArraySet arraySet3 = new android.util.ArraySet();
                    synchronized (this.mRealTime) {
                        try {
                            for (java.lang.String str3 : stringArrayList) {
                                if (!this.mRealTime.contains(str3)) {
                                    this.mRealTime.add(str3);
                                    arraySet3.add(str3);
                                }
                            }
                        } catch (java.lang.Throwable th4) {
                            throw th4;
                        }
                    }
                    if (arraySet3.size() > 0) {
                        synchronized (this.mProcInfos) {
                            while (i5 < this.mProcInfos.size()) {
                                try {
                                    com.cvte.server.performance.bean.ProcInfo procInfoValueAt4 = this.mProcInfos.valueAt(i5);
                                    if (arraySet3.contains(procInfoValueAt4.getPackageName() + "/" + procInfoValueAt4.getProcessName())) {
                                        setUiThreadRt(procInfoValueAt4);
                                    }
                                    i5++;
                                } catch (java.lang.Throwable th5) {
                                    throw th5;
                                }
                            }
                        }
                        return;
                    }
                    return;
                } catch (java.lang.Throwable th6) {
                    throw th6;
                }
            }
        }
        if (i != 2017) {
            switch (i) {
                case 7:
                    java.lang.String string3 = bundle.getString("extra.PACKAGE_NAME");
                    java.lang.String string4 = bundle.getString("extra.PROCESS_NAME");
                    java.lang.String str4 = string3 + "/" + string4;
                    com.cvte.server.utils.LLog.i("SystemInformation", "App cold start " + str4);
                    java.util.List list = (java.util.List) com.cvte.server.performance.datacenter.BaseData.getCtvManagerInternal().getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_SCENES_BY_TYPE, new java.lang.String[]{TYPE_APP_COLD_START});
                    if (list == null || list.size() == 0) {
                        return;
                    }
                    java.util.Iterator it2 = list.iterator();
                    while (it2.hasNext()) {
                        if (string3.equals(((com.cvte.server.provider.xml.Scene) it2.next()).getPackageName())) {
                            synchronized (this.mColdStartApps) {
                                try {
                                    com.cvte.server.performance.datacenter.SystemInformation.ColdStartApp coldStartAppRemove3 = this.mColdStartApps.remove(str4);
                                    if (coldStartAppRemove3 != null) {
                                        com.cvte.server.performance.datacenter.BaseData.getCtvManagerInternal().releaseSceneLock(coldStartAppRemove3.mToken);
                                    }
                                } catch (java.lang.Throwable th7) {
                                    throw th7;
                                }
                                break;
                            }
                            android.os.Binder binder = new android.os.Binder();
                            com.cvte.server.performance.datacenter.BaseData.getCtvManagerInternal().acquireSceneLock(binder, TYPE_APP_COLD_START, string3, (java.lang.String) null, (java.lang.String) null, 0L);
                            com.cvte.server.performance.datacenter.SystemInformation.ColdStartApp coldStartApp2 = new com.cvte.server.performance.datacenter.SystemInformation.ColdStartApp();
                            coldStartApp2.mPackageName = string3;
                            coldStartApp2.mProcessName = string4;
                            coldStartApp2.mToken = binder;
                            synchronized (this.mColdStartApps) {
                                this.mColdStartApps.put(str4, coldStartApp2);
                                break;
                            }
                            com.cvte.server.utils.LLog.i("SystemInformation", "App cold start begin " + string3);
                            return;
                        }
                    }
                    return;
                case 8:
                    java.lang.String str5 = bundle.getString("extra.PACKAGE_NAME") + "/" + bundle.getString("extra.PROCESS_NAME");
                    synchronized (this.mColdStartApps) {
                        coldStartAppRemove2 = this.mColdStartApps.remove(str5);
                        break;
                    }
                    if (coldStartAppRemove2 != null) {
                        com.cvte.server.performance.datacenter.BaseData.getCtvManagerInternal().releaseSceneLock(coldStartAppRemove2.mToken);
                        com.cvte.server.utils.LLog.i("SystemInformation", "App cold start finish cost : " + (android.os.SystemClock.uptimeMillis() - coldStartAppRemove2.mStartTime) + " ms, " + coldStartAppRemove2.mPackageName + "/" + coldStartAppRemove2.mProcessName + ", cause : receive cold end");
                        return;
                    }
                    return;
                case 9:
                    int i7 = bundle.getInt("extra.PID");
                    int i8 = bundle.getInt("extra.UID");
                    com.cvte.server.utils.LLog.i("SystemInformation", "Set app render thread pid " + i7 + ", renderThreadTid : " + i8);
                    synchronized (this.mProcInfos) {
                        try {
                            com.cvte.server.performance.bean.ProcInfo procInfo2 = this.mProcInfos.get(i7);
                            if (procInfo2 != null) {
                                procInfo2.setRenderThreadTid(i8);
                            }
                        } catch (java.lang.Throwable th8) {
                            throw th8;
                        }
                        break;
                    }
                    return;
                case 10:
                    java.lang.String string5 = bundle.getString("extra.PACKAGE_NAME");
                    java.lang.String string6 = bundle.getString("extra.PROCESS_NAME");
                    int i9 = bundle.getInt("extra.UID");
                    int i10 = bundle.getInt("extra.PID");
                    synchronized (this.mProcInfos) {
                        try {
                            procInfo = this.mProcInfos.get(i10);
                            if (procInfo != null) {
                                procInfo.setCurSchedGroup(i9);
                            }
                        } catch (java.lang.Throwable th9) {
                            throw th9;
                        }
                        break;
                    }
                    java.lang.String str6 = string5 + "/" + string6;
                    synchronized (this.mSchedOtherHighestPR) {
                        zContains = this.mSchedOtherHighestPR.contains(str6);
                        break;
                    }
                    if (zContains && procInfo != null) {
                        setSchedOtherHighestPriority(procInfo);
                    }
                    synchronized (this.mRealTime) {
                        zContains2 = this.mRealTime.contains(str6);
                        break;
                    }
                    if (!zContains2 || procInfo == null) {
                        return;
                    }
                    com.cvte.server.utils.LLog.i("SystemInformation", "Set app ui thread key : " + str6 + ", sched : " + i9);
                    setUiThreadRt(procInfo);
                    return;
                default:
                    return;
            }
        }
        java.util.ArrayList<java.lang.String> stringArrayList2 = bundle.getStringArrayList("highest_priority");
        if (stringArrayList2 == null || stringArrayList2.size() == 0) {
            android.util.ArraySet arraySet4 = new android.util.ArraySet();
            synchronized (this.mSchedOtherHighestPR) {
                arraySet4.addAll((android.util.ArraySet) this.mSchedOtherHighestPR);
                this.mSchedOtherHighestPR.clear();
            }
            if (arraySet4.size() > 0) {
                synchronized (this.mProcInfos) {
                    while (i5 < this.mProcInfos.size()) {
                        try {
                            com.cvte.server.performance.bean.ProcInfo procInfoValueAt5 = this.mProcInfos.valueAt(i5);
                            if (arraySet4.contains(procInfoValueAt5.getPackageName() + "/" + procInfoValueAt5.getProcessName())) {
                                resetThreadPriority(procInfoValueAt5);
                            }
                            i5++;
                        } catch (java.lang.Throwable th10) {
                            throw th10;
                        }
                    }
                }
                return;
            }
            return;
        }
        synchronized (this.mSchedOtherHighestPR) {
            zIsEmpty2 = this.mSchedOtherHighestPR.isEmpty();
        }
        if (zIsEmpty2) {
            synchronized (this.mSchedOtherHighestPR) {
                this.mSchedOtherHighestPR.addAll(stringArrayList2);
            }
            synchronized (this.mProcInfos) {
                while (i5 < this.mProcInfos.size()) {
                    try {
                        com.cvte.server.performance.bean.ProcInfo procInfoValueAt6 = this.mProcInfos.valueAt(i5);
                        if (stringArrayList2.contains(procInfoValueAt6.getPackageName() + "/" + procInfoValueAt6.getProcessName())) {
                            setSchedOtherHighestPriority(procInfoValueAt6);
                        }
                        i5++;
                    } catch (java.lang.Throwable th11) {
                        throw th11;
                    }
                }
            }
            return;
        }
        synchronized (this.mSchedOtherHighestPR) {
            try {
                if (this.mSchedOtherHighestPR.size() == stringArrayList2.size()) {
                    java.util.Iterator<java.lang.String> it3 = stringArrayList2.iterator();
                    while (it3.hasNext()) {
                        zContains3 &= this.mSchedOtherHighestPR.contains(it3.next());
                    }
                    if (zContains3) {
                        com.cvte.server.utils.LLog.i("SystemInformation", "same list : " + stringArrayList2 + ", highest priority : " + this.mSchedOtherHighestPR);
                        return;
                    }
                }
                android.util.ArraySet<? extends java.lang.String> arraySet5 = new android.util.ArraySet<>();
                synchronized (this.mSchedOtherHighestPR) {
                    arraySet5.addAll((android.util.ArraySet<? extends java.lang.Object>) this.mSchedOtherHighestPR);
                    arraySet5.removeAll(stringArrayList2);
                    this.mSchedOtherHighestPR.removeAll(arraySet5);
                }
                if (arraySet5.size() > 0) {
                    synchronized (this.mProcInfos) {
                        for (int i11 = 0; i11 < this.mProcInfos.size(); i11++) {
                            try {
                                com.cvte.server.performance.bean.ProcInfo procInfoValueAt7 = this.mProcInfos.valueAt(i11);
                                if (arraySet5.contains(procInfoValueAt7.getPackageName() + "/" + procInfoValueAt7.getProcessName())) {
                                    resetThreadPriority(procInfoValueAt7);
                                }
                            } catch (java.lang.Throwable th12) {
                                throw th12;
                            }
                        }
                    }
                }
                android.util.ArraySet arraySet6 = new android.util.ArraySet();
                synchronized (this.mSchedOtherHighestPR) {
                    try {
                        for (java.lang.String str7 : stringArrayList2) {
                            if (!this.mSchedOtherHighestPR.contains(str7)) {
                                this.mSchedOtherHighestPR.add(str7);
                                arraySet6.add(str7);
                            }
                        }
                    } catch (java.lang.Throwable th13) {
                        throw th13;
                    }
                }
                if (arraySet6.size() > 0) {
                    synchronized (this.mProcInfos) {
                        while (i5 < this.mProcInfos.size()) {
                            try {
                                com.cvte.server.performance.bean.ProcInfo procInfoValueAt8 = this.mProcInfos.valueAt(i5);
                                if (arraySet6.contains(procInfoValueAt8.getPackageName() + "/" + procInfoValueAt8.getProcessName())) {
                                    setSchedOtherHighestPriority(procInfoValueAt8);
                                }
                                i5++;
                            } catch (java.lang.Throwable th14) {
                                throw th14;
                            }
                        }
                    }
                }
            } catch (java.lang.Throwable th15) {
                throw th15;
            }
        }
    }

    private void setSchedOtherHighestPriority(com.cvte.server.performance.bean.ProcInfo procInfo) {
        com.cvte.server.utils.LLog.i("SystemInformation", "setSchedOtherHighestPriority pid : " + procInfo.getPid() + ", rendTid : " + procInfo.getRenderThreadTid() + ", pkg : " + procInfo.getPackageName());
        if (procInfo.getPid() > 0) {
            setThreadScheduler(procInfo.getPid(), 0, 0, false);
            setThreadPriority(procInfo.getPid(), -20, false);
        }
        if (procInfo.getRenderThreadTid() > 0) {
            setThreadScheduler(procInfo.getRenderThreadTid(), 0, 0, false);
            setThreadPriority(procInfo.getRenderThreadTid(), -20, false);
        }
    }

    private void setUiThreadRt(com.cvte.server.performance.bean.ProcInfo procInfo) {
        com.cvte.server.utils.LLog.i("SystemInformation", "setUiThreadRt pid : " + procInfo.getPid() + ", rendTid : " + procInfo.getRenderThreadTid() + ", pkg : " + procInfo.getPackageName());
        if (procInfo.getPid() > 0) {
            scheduleAsFifoPriority(procInfo.getPid(), false);
        }
        if (procInfo.getRenderThreadTid() > 0) {
            scheduleAsFifoPriority(procInfo.getRenderThreadTid(), false);
        }
    }

    private void resetThreadPriority(com.cvte.server.performance.bean.ProcInfo procInfo) {
        com.cvte.server.utils.LLog.i("SystemInformation", "resetThreadPriority pid : " + procInfo.getPid() + ", rendTid : " + procInfo.getRenderThreadTid() + ", pkg : " + procInfo.getPackageName());
        if (procInfo.getCurSchedGroup() == 3) {
            if (procInfo.getPid() > 0) {
                setThreadScheduler(procInfo.getPid(), 0, 0, false);
                setThreadPriority(procInfo.getPid(), -10, false);
            }
            if (procInfo.getRenderThreadTid() > 0) {
                setThreadScheduler(procInfo.getRenderThreadTid(), 0, 0, false);
                setThreadPriority(procInfo.getRenderThreadTid(), -10, false);
                return;
            }
            return;
        }
        if (procInfo.getPid() > 0) {
            setThreadScheduler(procInfo.getPid(), 0, 0, false);
            setThreadPriority(procInfo.getPid(), 0, false);
        }
        if (procInfo.getRenderThreadTid() > 0) {
            setThreadScheduler(procInfo.getRenderThreadTid(), 0, 0, false);
            setThreadPriority(procInfo.getRenderThreadTid(), -4, false);
        }
    }

    private static class ColdStartApp {
        java.lang.String mPackageName;
        java.lang.String mProcessName;
        final long mStartTime;
        android.os.IBinder mToken;

        private ColdStartApp() {
            this.mStartTime = android.os.SystemClock.uptimeMillis();
        }
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public java.lang.Object getData(int i, java.lang.String... strArr) {
        com.cvte.server.performance.bean.ProcInfo procInfo;
        if (i != 2003) {
            if (i != 2015) {
                return null;
            }
            int i2 = java.lang.Integer.parseInt(strArr[0]);
            synchronized (this.mProcInfos) {
                procInfo = this.mProcInfos.get(i2);
            }
            return procInfo;
        }
        java.lang.String str = strArr[0];
        synchronized (this.mProcInfos) {
            for (int i3 = 0; i3 < this.mProcInfos.size(); i3++) {
                try {
                    com.cvte.server.performance.bean.ProcInfo procInfoValueAt = this.mProcInfos.valueAt(i3);
                    if (str.equals(procInfoValueAt.getProcessName())) {
                        return java.lang.Integer.valueOf(procInfoValueAt.getPid());
                    }
                } catch (java.lang.Throwable th) {
                    throw th;
                }
            }
            return -1;
        }
    }

    private boolean setThreadScheduler(int i, int i2, int i3, boolean z) {
        try {
            android.os.Process.setThreadScheduler(i, i2, i3);
            return true;
        } catch (java.lang.IllegalArgumentException e) {
            if (z) {
                return false;
            }
            com.cvte.server.utils.LLog.w("SystemInformation", "Failed to set scheduling policy, thread does not exist:\n", e);
            return false;
        } catch (java.lang.SecurityException e2) {
            if (z) {
                return false;
            }
            com.cvte.server.utils.LLog.w("SystemInformation", "Failed to set scheduling policy, not allowed:\n", e2);
            return false;
        }
    }

    private boolean setThreadPriority(int i, int i2, boolean z) {
        try {
            android.os.Process.setThreadPriority(i, i2);
            return false;
        } catch (java.lang.IllegalArgumentException e) {
            if (z) {
                return false;
            }
            com.cvte.server.utils.LLog.w("SystemInformation", "Failed to set scheduling policy, thread does not exist:\n", e);
            return false;
        } catch (java.lang.SecurityException e2) {
            if (z) {
                return false;
            }
            com.cvte.server.utils.LLog.w("SystemInformation", "Failed to set scheduling policy, not allowed:\n", e2);
            return false;
        }
    }

    public boolean scheduleAsFifoPriority(int i, boolean z) {
        com.cvte.server.utils.LLog.i("SystemInformation", "scheduleAsFifoPriority tid : " + i + ", suppressLogs : " + z);
        return setThreadScheduler(i, 1073741826, 1, z);
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter) {
        if (str.hashCode() != -1100603401 || !str.equals("proc_info")) {
            return false;
        }
        synchronized (this.mProcInfos) {
            for (int i = 0; i < this.mProcInfos.size(); i++) {
                try {
                    printWriter.println(this.mProcInfos.valueAt(i).toString());
                } catch (java.lang.Throwable th) {
                    throw th;
                }
            }
        }
        return true;
    }
}
