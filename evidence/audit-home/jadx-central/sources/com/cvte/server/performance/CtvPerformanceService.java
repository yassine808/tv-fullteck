package com.cvte.server.performance;

/* JADX INFO: loaded from: classes.dex */
public class CtvPerformanceService implements com.cvte.server.ICtvGetDataDefine {
    public static final int CVTE_KEYEVENT_BASE = 1000;
    private static final android.os.IBinder KEY_EVENT_BINDER_TOKEN = new android.os.Binder();
    private static final long KEY_EVENT_DELAY_RELEASE_TIMEOUT = 5000;
    private static final java.lang.String KEY_EVENT_TYPE = "key_down";
    private com.cvte.server.performance.AdjusterScenes mAdjusterScenes;
    private com.cvte.server.performance.datacenter.DataCenterManagerService mDataCenterManager;
    private android.os.Handler mHandler;
    private android.util.Pair<java.lang.String, java.lang.String> mLastTopAppInfo;
    private android.util.Pair<java.lang.String, java.lang.String> mTopAppInfo;
    private java.lang.String TAG = "CtvPerformance";
    private android.os.IBinder mTopAppBinderToken = new android.os.Binder();
    private java.util.Map<android.os.IBinder, com.cvte.server.performance.bean.ScenefLock> mLocks = new java.util.HashMap();
    private java.lang.Runnable mRefreshSceneLockTask = new com.cvte.server.performance.CtvPerformanceService.RefreshSceneLockTask();
    private com.cvte.server.performance.ram.RamManager mRamManager = new com.cvte.server.performance.ram.RamManager();

    public CtvPerformanceService(android.content.Context context, android.os.Looper looper) {
        this.mHandler = new android.os.Handler(looper);
        this.mDataCenterManager = new com.cvte.server.performance.datacenter.DataCenterManagerService(context, looper);
        this.mAdjusterScenes = new com.cvte.server.performance.AdjusterScenes(context, looper);
    }

    public boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter) {
        boolean zOnCommand = this.mDataCenterManager.onCommand(str, printWriter);
        return !zOnCommand ? this.mAdjusterScenes.onCommand(str, printWriter) : zOnCommand;
    }

    public java.lang.Object getData(int i, java.lang.String... strArr) {
        return this.mDataCenterManager.getData(i, strArr);
    }

    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        this.mDataCenterManager.reportEvent(i, iBinder, bundle);
        this.mRamManager.reportEvent(i, iBinder, bundle);
        if (i == 0) {
            int i2 = bundle.getInt("extra.PID");
            int i3 = bundle.getInt("extra.UID");
            java.lang.String string = bundle.getString("extra.PACKAGE_NAME");
            java.lang.String string2 = bundle.getString("extra.ACTIVITY_NAME");
            bundle.getString("extra.PROCESS_NAME");
            com.cvte.server.utils.LLog.i(this.TAG, "resumed " + i2 + "#" + i3 + " " + string + "/" + string2);
            this.mLastTopAppInfo = this.mTopAppInfo;
            this.mTopAppInfo = android.util.Pair.create(string, string2);
            this.mHandler.post(new com.cvte.server.performance.CtvPerformanceService.AppMoveForeground(string, string2));
            return;
        }
        if (i != 3) {
            if (i != 4) {
                return;
            }
            int i4 = bundle.getInt("extra.UID");
            if (1 == bundle.getInt("extra.PID")) {
                this.mHandler.post(new com.cvte.server.performance.CtvPerformanceService.KeyEventScene(i4, false));
                return;
            }
            return;
        }
        int i5 = bundle.getInt("extra.UID");
        if (1000 == i5 || i5 == 0) {
            com.cvte.server.utils.LLog.w(this.TAG, "ignore speed up keycode : " + i5);
            return;
        }
        if (bundle.getInt("extra.PID") == 0) {
            this.mHandler.post(new com.cvte.server.performance.CtvPerformanceService.KeyEventScene(i5, true));
        }
    }

    public void acquireSceneLock(android.os.IBinder iBinder, java.lang.String str, java.lang.String str2, java.lang.String str3, java.lang.String str4, long j) {
        if (iBinder == null) {
            return;
        }
        this.mHandler.post(new com.cvte.server.performance.CtvPerformanceService.AcquireSceneLockTask(iBinder, str, str2, str3, str4, j));
    }

    public void releaseSceneLock(android.os.IBinder iBinder) {
        if (iBinder == null) {
            return;
        }
        this.mHandler.post(new com.cvte.server.performance.CtvPerformanceService.ReleaseSceneLockTask(iBinder));
    }

    private class KeyEventScene implements java.lang.Runnable {
        private final boolean mIsEnable;
        private final int mKeyCode;

        public KeyEventScene(int i, boolean z) {
            this.mKeyCode = i;
            this.mIsEnable = z;
        }

        @Override // java.lang.Runnable
        public void run() {
            if (this.mIsEnable) {
                com.cvte.server.performance.CtvPerformanceService.this.mHandler.removeEqualMessages(com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_TYPE.hashCode(), com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_BINDER_TOKEN);
                java.util.List list = (java.util.List) ((com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class)).getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_SCENES_BY_TYPE, new java.lang.String[]{com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_TYPE});
                if (list.size() <= 0 || ((com.cvte.server.performance.bean.ScenefLock) com.cvte.server.performance.CtvPerformanceService.this.mLocks.get(com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_BINDER_TOKEN)) != null) {
                    return;
                }
                com.cvte.server.provider.xml.Scene scene = (com.cvte.server.provider.xml.Scene) list.get(0);
                com.cvte.server.performance.bean.ScenefLock scenefLock = new com.cvte.server.performance.bean.ScenefLock();
                scenefLock.setScene(scene);
                com.cvte.server.performance.CtvPerformanceService.RecipientsInfo recipientsInfo = com.cvte.server.performance.CtvPerformanceService.this.new RecipientsInfo(com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_BINDER_TOKEN);
                scenefLock.setDeathRecipient(recipientsInfo);
                try {
                    com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_BINDER_TOKEN.linkToDeath(recipientsInfo, 0);
                    com.cvte.server.performance.CtvPerformanceService.this.mLocks.put(com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_BINDER_TOKEN, scenefLock);
                    com.cvte.server.utils.LLog.i(com.cvte.server.performance.CtvPerformanceService.this.TAG, "acquire new scene " + scene.getAttributes() + ", keyCode : " + this.mKeyCode);
                    com.cvte.server.performance.CtvPerformanceService.this.refreshScenes();
                    return;
                } catch (java.lang.Exception e) {
                    com.cvte.server.utils.LLog.w(com.cvte.server.performance.CtvPerformanceService.this.TAG, scene.getAttributes() + " linkToDeath error.", e);
                    return;
                }
            }
            android.os.Message messageObtain = android.os.Message.obtain(com.cvte.server.performance.CtvPerformanceService.this.mHandler, com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_TYPE.hashCode(), com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_BINDER_TOKEN);
            messageObtain.setCallback(com.cvte.server.performance.CtvPerformanceService.this.new ReleaseSceneLockTask(com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_BINDER_TOKEN));
            com.cvte.server.performance.CtvPerformanceService.this.mHandler.sendMessageDelayed(messageObtain, com.cvte.server.performance.CtvPerformanceService.KEY_EVENT_DELAY_RELEASE_TIMEOUT);
        }
    }

    private class AppMoveForeground implements java.lang.Runnable {
        private java.lang.String mActivityName;
        private java.lang.String mPackageName;

        public AppMoveForeground(java.lang.String str, java.lang.String str2) {
            this.mPackageName = str;
            this.mActivityName = str2;
        }

        @Override // java.lang.Runnable
        public void run() {
            com.cvte.server.provider.xml.Scene scene = null;
            com.cvte.server.provider.xml.Scene scene2 = null;
            for (com.cvte.server.provider.xml.Scene scene3 : (java.util.List) ((com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class)).getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_SCENES_BY_TYPE, new java.lang.String[]{"foreground_app"})) {
                if (this.mPackageName.equals(scene3.getPackageName()) && this.mActivityName.equals(scene3.getActivityName())) {
                    com.cvte.server.utils.LLog.i(com.cvte.server.performance.CtvPerformanceService.this.TAG, "foundScene : " + scene3.getAttributes());
                    scene = scene3;
                    break;
                }
                if (com.cvte.server.utils.TextUtils.isEmpty(scene3.getActivityName()) && this.mPackageName.equals(scene3.getPackageName())) {
                    com.cvte.server.utils.LLog.i(com.cvte.server.performance.CtvPerformanceService.this.TAG, "globalAppScene : " + scene3.getAttributes());
                    scene2 = scene3;
                }
            }
            if (scene != null) {
                scene2 = scene;
            }
            com.cvte.server.performance.bean.ScenefLock scenefLock = (com.cvte.server.performance.bean.ScenefLock) com.cvte.server.performance.CtvPerformanceService.this.mLocks.get(com.cvte.server.performance.CtvPerformanceService.this.mTopAppBinderToken);
            java.lang.String str = com.cvte.server.performance.CtvPerformanceService.this.TAG;
            java.lang.StringBuilder sb = new java.lang.StringBuilder();
            sb.append("scene : ");
            sb.append(scene2 != null);
            sb.append(", lock : ");
            sb.append(scenefLock != null);
            com.cvte.server.utils.LLog.i(str, sb.toString());
            if (scene2 == null && scenefLock != null) {
                com.cvte.server.performance.CtvPerformanceService.this.mLocks.remove(com.cvte.server.performance.CtvPerformanceService.this.mTopAppBinderToken);
                try {
                    scenefLock.getBinder().unlinkToDeath(scenefLock.getDeathRecipient(), 0);
                } catch (java.lang.Exception unused) {
                }
                com.cvte.server.performance.CtvPerformanceService.this.refreshScenes();
                return;
            }
            if (scene2 == null || scenefLock != null) {
                if (scene2 == null || scenefLock == null) {
                    return;
                }
                if (!scene2.equals(scenefLock.getScene())) {
                    scenefLock.setScene(scene2);
                    com.cvte.server.performance.CtvPerformanceService.this.refreshScenes();
                    return;
                } else {
                    com.cvte.server.utils.LLog.v(com.cvte.server.performance.CtvPerformanceService.this.TAG, "Same scene do nothing.");
                    return;
                }
            }
            com.cvte.server.performance.bean.ScenefLock scenefLock2 = new com.cvte.server.performance.bean.ScenefLock();
            scenefLock2.setScene(scene2);
            com.cvte.server.performance.CtvPerformanceService ctvPerformanceService = com.cvte.server.performance.CtvPerformanceService.this;
            com.cvte.server.performance.CtvPerformanceService.RecipientsInfo recipientsInfo = ctvPerformanceService.new RecipientsInfo(ctvPerformanceService.mTopAppBinderToken);
            scenefLock2.setDeathRecipient(recipientsInfo);
            try {
                com.cvte.server.performance.CtvPerformanceService.this.mTopAppBinderToken.linkToDeath(recipientsInfo, 0);
                com.cvte.server.performance.CtvPerformanceService.this.mLocks.put(com.cvte.server.performance.CtvPerformanceService.this.mTopAppBinderToken, scenefLock2);
                com.cvte.server.utils.LLog.i(com.cvte.server.performance.CtvPerformanceService.this.TAG, "acquire new scene " + scene2.getAttributes());
                com.cvte.server.performance.CtvPerformanceService.this.refreshScenes();
            } catch (java.lang.Exception e) {
                com.cvte.server.utils.LLog.w(com.cvte.server.performance.CtvPerformanceService.this.TAG, scene2.getAttributes() + " linkToDeath error.", e);
            }
        }
    }

    private class AcquireSceneLockTask implements java.lang.Runnable {
        private java.lang.String mActivityName;
        private long mDuration;
        private java.lang.String mName;
        private java.lang.String mPackageName;
        private android.os.IBinder mToken;
        private java.lang.String mType;

        public AcquireSceneLockTask(android.os.IBinder iBinder, java.lang.String str, java.lang.String str2, java.lang.String str3, java.lang.String str4, long j) {
            this.mToken = iBinder;
            this.mType = str;
            this.mPackageName = str2;
            this.mActivityName = str3;
            this.mName = str4;
            this.mDuration = j;
        }

        @Override // java.lang.Runnable
        public void run() {
            com.cvte.server.provider.xml.Scene scene;
            java.util.List<com.cvte.server.provider.xml.Scene> list = (java.util.List) ((com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class)).getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_SCENES_BY_TYPE, new java.lang.String[]{this.mType});
            com.cvte.server.provider.xml.Scene scene2 = null;
            if (!com.cvte.server.utils.TextUtils.isEmpty(this.mPackageName)) {
                com.cvte.server.provider.xml.Scene scene3 = null;
                for (com.cvte.server.provider.xml.Scene scene4 : list) {
                    if (this.mPackageName.equals(scene4.getPackageName()) && !com.cvte.server.utils.TextUtils.isEmpty(this.mActivityName) && this.mActivityName.equals(scene4.getActivityName())) {
                        com.cvte.server.utils.LLog.i(com.cvte.server.performance.CtvPerformanceService.this.TAG, "foundScene : " + scene4.getAttributes());
                        scene2 = scene4;
                        break;
                    }
                    if (com.cvte.server.utils.TextUtils.isEmpty(scene4.getActivityName()) && this.mPackageName.equals(scene4.getPackageName())) {
                        com.cvte.server.utils.LLog.i(com.cvte.server.performance.CtvPerformanceService.this.TAG, "globalAppScene : " + scene4.getAttributes());
                        scene3 = scene4;
                    }
                }
                com.cvte.server.provider.xml.Scene scene5 = scene2;
                scene2 = scene3;
                scene = scene5;
            } else {
                if (com.cvte.server.utils.TextUtils.isEmpty(this.mName)) {
                    scene = null;
                    break;
                }
                java.util.Iterator it = list.iterator();
                do {
                    if (!it.hasNext()) {
                        scene = null;
                        break;
                    }
                    scene = (com.cvte.server.provider.xml.Scene) it.next();
                } while (!this.mName.equals(scene.getName()));
            }
            if (scene2 == null && scene == null) {
                return;
            }
            if (scene != null) {
                scene2 = scene;
            }
            com.cvte.server.performance.bean.ScenefLock scenefLock = new com.cvte.server.performance.bean.ScenefLock();
            scenefLock.setDuration(this.mDuration);
            scenefLock.setScene(scene2);
            com.cvte.server.performance.CtvPerformanceService.RecipientsInfo recipientsInfo = com.cvte.server.performance.CtvPerformanceService.this.new RecipientsInfo(this.mToken);
            scenefLock.setDeathRecipient(recipientsInfo);
            try {
                this.mToken.linkToDeath(recipientsInfo, 0);
                com.cvte.server.utils.LLog.i(com.cvte.server.performance.CtvPerformanceService.this.TAG, "acquire new scene " + scene2.getAttributes());
                com.cvte.server.performance.CtvPerformanceService.this.mLocks.put(this.mToken, scenefLock);
                com.cvte.server.performance.CtvPerformanceService.this.mAdjusterScenes.adjuster(com.cvte.server.performance.CtvPerformanceService.this.calcScenes());
                if (this.mDuration > 0) {
                    android.os.Message messageObtain = android.os.Message.obtain(com.cvte.server.performance.CtvPerformanceService.this.mHandler, scene2.getType().hashCode(), this.mToken);
                    messageObtain.setCallback(com.cvte.server.performance.CtvPerformanceService.this.new ReleaseSceneLockTask(this.mToken));
                    com.cvte.server.performance.CtvPerformanceService.this.mHandler.sendMessageDelayed(messageObtain, this.mDuration);
                }
            } catch (java.lang.Exception e) {
                com.cvte.server.utils.LLog.w(com.cvte.server.performance.CtvPerformanceService.this.TAG, scene2.getAttributes() + " linkToDeath error.", e);
            }
        }
    }

    private class RecipientsInfo implements android.os.IBinder.DeathRecipient {
        boolean mDiedCalled = false;
        final android.os.IBinder mToken;

        RecipientsInfo(android.os.IBinder iBinder) {
            this.mToken = iBinder;
        }

        @Override // android.os.IBinder.DeathRecipient
        public void binderDied() {
            if (this.mDiedCalled) {
                return;
            }
            this.mDiedCalled = true;
            com.cvte.server.performance.CtvPerformanceService.this.mHandler.post(com.cvte.server.performance.CtvPerformanceService.this.new ReleaseSceneLockTask(this.mToken));
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public java.util.List<com.cvte.server.provider.xml.Scene> calcScenes() {
        java.util.ArrayList arrayList = new java.util.ArrayList();
        java.util.Iterator<com.cvte.server.performance.bean.ScenefLock> it = this.mLocks.values().iterator();
        while (it.hasNext()) {
            arrayList.add(it.next().getScene());
        }
        return arrayList;
    }

    private class ReleaseSceneLockTask implements java.lang.Runnable {
        final android.os.IBinder mToken;

        public ReleaseSceneLockTask(android.os.IBinder iBinder) {
            this.mToken = iBinder;
        }

        @Override // java.lang.Runnable
        public void run() {
            com.cvte.server.performance.bean.ScenefLock scenefLock = (com.cvte.server.performance.bean.ScenefLock) com.cvte.server.performance.CtvPerformanceService.this.mLocks.remove(this.mToken);
            if (scenefLock != null) {
                com.cvte.server.utils.LLog.i(com.cvte.server.performance.CtvPerformanceService.this.TAG, "release scene " + scenefLock.getScene().getAttributes());
                try {
                    scenefLock.getBinder().unlinkToDeath(scenefLock.getDeathRecipient(), 0);
                } catch (java.lang.Exception unused) {
                }
                com.cvte.server.performance.CtvPerformanceService.this.mAdjusterScenes.adjuster(com.cvte.server.performance.CtvPerformanceService.this.calcScenes());
            }
        }
    }

    private class RefreshSceneLockTask implements java.lang.Runnable {
        private RefreshSceneLockTask() {
        }

        @Override // java.lang.Runnable
        public void run() {
            com.cvte.server.performance.CtvPerformanceService.this.mAdjusterScenes.adjuster(com.cvte.server.performance.CtvPerformanceService.this.calcScenes());
        }
    }

    public void refreshScenes() {
        refreshScenesNow();
    }

    public void refreshScenesNow() {
        this.mHandler.post(this.mRefreshSceneLockTask);
    }

    public void onBootPhase(int i) {
        this.mDataCenterManager.onBootPhase(i);
        this.mAdjusterScenes.onBootPhase(i);
        this.mRamManager.onBootPhase(i);
    }
}
