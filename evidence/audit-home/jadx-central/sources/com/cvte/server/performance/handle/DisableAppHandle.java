package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class DisableAppHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final long APP_RESUME_TIMEOUT = 2000;
    private static final java.lang.String CLASS_SCREENSHARE_KEEPLIVE = "com.cvte.screenshare.support.keeplive.KeepLiveServer";
    private static final java.lang.String KEY = "disable_application";
    private static final java.lang.String PACKAGE_INDUSTRY = "com.cvte.industries";
    private static final java.lang.String PACKAGE_SCREENSHARE_PLATFORM = "com.screenshare.platform";
    private static final java.lang.String PACKATE_UCSERVICE = "com.cvte.tv.ucservice";
    private static final java.lang.String TAG = "DisableAppHandle";
    private com.cvte.server.performance.handle.DisableAppHandle.MyContentObserver mContentObserver;
    private android.content.Context mContext;
    private int mMaxhubRemoteControlValue;
    private java.util.concurrent.atomic.AtomicBoolean isDoRecover = new java.util.concurrent.atomic.AtomicBoolean(false);
    private android.content.pm.PackageManager mPm = null;
    private java.util.Set<java.lang.String> disabledPackageList = new java.util.HashSet();
    private java.util.concurrent.locks.ReentrantLock mylock = new java.util.concurrent.locks.ReentrantLock();
    private java.lang.Runnable enableUcService = new java.lang.Runnable() { // from class: com.cvte.server.performance.handle.DisableAppHandle.1
        @Override // java.lang.Runnable
        public void run() {
            com.cvte.server.utils.AsyncHandler.getHandler("async").removeCallbacks(com.cvte.server.performance.handle.DisableAppHandle.this.enableUcService);
            if (com.cvte.server.performance.handle.DisableAppHandle.this.disabledPackageList.contains(com.cvte.server.performance.handle.DisableAppHandle.PACKATE_UCSERVICE)) {
                return;
            }
            android.content.Intent intent = new android.content.Intent();
            intent.setComponent(new android.content.ComponentName(com.cvte.server.performance.handle.DisableAppHandle.PACKATE_UCSERVICE, "com.cvte.tv.ucservice.TvUcBlockService"));
            try {
                com.cvte.server.performance.handle.DisableAppHandle.this.mContext.startService(intent);
            } catch (java.lang.Exception unused) {
            }
        }
    };
    private java.lang.Runnable enableIndustyService = new java.lang.Runnable() { // from class: com.cvte.server.performance.handle.DisableAppHandle.2
        @Override // java.lang.Runnable
        public void run() {
            com.cvte.server.utils.AsyncHandler.getHandler("async").removeCallbacks(com.cvte.server.performance.handle.DisableAppHandle.this.enableUcService);
            if (com.cvte.server.performance.handle.DisableAppHandle.this.disabledPackageList.contains(com.cvte.server.performance.handle.DisableAppHandle.PACKAGE_INDUSTRY)) {
                return;
            }
            android.content.Intent intent = new android.content.Intent();
            intent.setComponent(new android.content.ComponentName(com.cvte.server.performance.handle.DisableAppHandle.PACKAGE_INDUSTRY, "com.cvte.industries.contents.MessengerService"));
            try {
                com.cvte.server.performance.handle.DisableAppHandle.this.mContext.startService(intent);
            } catch (java.lang.Exception unused) {
            }
        }
    };
    private java.lang.Runnable enableMaxHub = new java.lang.Runnable() { // from class: com.cvte.server.performance.handle.DisableAppHandle.3
        @Override // java.lang.Runnable
        public void run() {
            com.cvte.server.utils.AsyncHandler.getHandler("async").removeCallbacks(com.cvte.server.performance.handle.DisableAppHandle.this.enableMaxHub);
            if (com.cvte.server.performance.handle.DisableAppHandle.this.disabledPackageList.contains(com.cvte.server.performance.handle.DisableAppHandle.PACKAGE_SCREENSHARE_PLATFORM)) {
                return;
            }
            com.cvte.server.utils.LLog.i(com.cvte.server.performance.handle.DisableAppHandle.TAG, "enable maxhub.");
            android.content.Intent intent = new android.content.Intent();
            intent.setComponent(new android.content.ComponentName(com.cvte.server.performance.handle.DisableAppHandle.PACKAGE_SCREENSHARE_PLATFORM, com.cvte.server.performance.handle.DisableAppHandle.CLASS_SCREENSHARE_KEEPLIVE));
            try {
                com.cvte.server.performance.handle.DisableAppHandle.this.mContext.startService(intent);
            } catch (java.lang.Exception unused) {
            }
        }
    };

    private android.content.pm.PackageManager getPm() {
        if (this.mPm == null) {
            this.mPm = this.mContext.getPackageManager();
        }
        return this.mPm;
    }

    public DisableAppHandle(android.content.Context context) {
        this.mContext = context;
    }

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        if (getPm() == null) {
            com.cvte.server.utils.LLog.w(TAG, "handle do nothing, pm was null.");
            return;
        }
        if (!this.isDoRecover.get()) {
            recoverDiableApplication();
        }
        com.cvte.server.provider.xml.Action action = map.get(KEY);
        if (action == null) {
            cleanAllDisableApplication();
            return;
        }
        java.util.List<com.cvte.server.provider.xml.Item> items = action.getItems();
        java.util.HashSet<java.lang.String> hashSet = new java.util.HashSet();
        for (com.cvte.server.provider.xml.Item item : items) {
            if (!com.cvte.server.utils.TextUtils.isEmpty(item.getText())) {
                hashSet.add(item.getText());
            }
        }
        this.mylock.lock();
        int i = this.mMaxhubRemoteControlValue;
        if (i == 1 || i == 2) {
            com.cvte.server.utils.LLog.i(TAG, "MaxhubRemoteControlValue=" + this.mMaxhubRemoteControlValue);
            hashSet.remove("com,maxhub.screenshare.server,tv");
            hashSet.remove(PACKAGE_SCREENSHARE_PLATFORM);
            hashSet.remove("com.cvte.dssshare.dlna");
        }
        this.mylock.unlock();
        if (hashSet.size() == 0) {
            cleanAllDisableApplication();
            return;
        }
        java.util.HashSet<java.lang.String> hashSet2 = new java.util.HashSet(this.disabledPackageList);
        hashSet2.removeAll(hashSet);
        if (hashSet2.size() > 0) {
            for (java.lang.String str : hashSet2) {
                setApplicationEnabledState(str, true);
                this.disabledPackageList.remove(str);
            }
        }
        for (java.lang.String str2 : hashSet) {
            if (!this.disabledPackageList.contains(str2) && setApplicationEnabledState(str2, false)) {
                this.disabledPackageList.add(str2);
            }
        }
    }

    private void cleanAllDisableApplication() {
        java.util.Iterator<java.lang.String> it = this.disabledPackageList.iterator();
        while (it.hasNext()) {
            setApplicationEnabledState(it.next(), true);
        }
        this.disabledPackageList.clear();
    }

    private void tryToRestartDisableApplication(java.lang.String str) {
        if (PACKAGE_SCREENSHARE_PLATFORM.equals(str)) {
            com.cvte.server.utils.AsyncHandler.post(this.enableMaxHub, APP_RESUME_TIMEOUT);
        } else if (PACKATE_UCSERVICE.equals(str)) {
            com.cvte.server.utils.AsyncHandler.post(this.enableUcService, APP_RESUME_TIMEOUT);
        } else if (PACKAGE_INDUSTRY.equals(str)) {
            com.cvte.server.utils.AsyncHandler.post(this.enableIndustyService, APP_RESUME_TIMEOUT);
        }
    }

    private void recoverDiableApplication() {
        android.content.pm.PackageManager pm = getPm();
        if (pm == null) {
            com.cvte.server.utils.LLog.w(TAG, "recoverDiableApplication do nothing, pm was null.");
            return;
        }
        java.util.HashSet hashSet = new java.util.HashSet();
        for (android.content.pm.PackageInfo packageInfo : pm.getInstalledPackages(0)) {
            if (pm.getApplicationEnabledSetting(packageInfo.packageName) == 3) {
                com.cvte.server.utils.LLog.i(TAG, "recoverDiableApplication disabled app : " + packageInfo.packageName);
                if (this.disabledPackageList.size() > 0 && this.disabledPackageList.contains(packageInfo.packageName)) {
                    com.cvte.server.utils.LLog.i(TAG, "recoverDiableApplication skip: " + packageInfo.packageName);
                } else {
                    hashSet.add(packageInfo.packageName);
                }
            }
        }
        java.util.Iterator it = hashSet.iterator();
        while (it.hasNext()) {
            setApplicationEnabledState((java.lang.String) it.next(), true);
        }
        this.isDoRecover.set(true);
    }

    private boolean setApplicationEnabledState(java.lang.String str, boolean z) {
        com.cvte.server.utils.LLog.d(TAG, "setApplicationEnabledState " + str + ":" + z);
        try {
            if (z) {
                getPm().setApplicationEnabledSetting(str, 0, 16);
                tryToRestartDisableApplication(str);
                return true;
            }
            getPm().setApplicationEnabledSetting(str, 3, 16);
            return true;
        } catch (java.lang.Exception e) {
            com.cvte.server.utils.LLog.w(TAG, "setApplicationEnabledState " + str + ":" + z, e);
            return false;
        }
    }

    @Override // com.cvte.server.performance.handle.BaseHandle, com.cvte.server.performance.handle.IHandleAction
    public void onBootPhase(int i) {
        if (1000 == i) {
            recoverDiableApplication();
            if (this.mContentObserver == null) {
                this.mContentObserver = new com.cvte.server.performance.handle.DisableAppHandle.MyContentObserver(this.mContext);
                this.mContext.getContentResolver().registerContentObserver(android.provider.Settings.Global.getUriFor("maxhub_remote_control"), false, this.mContentObserver);
            }
        }
    }

    public class MyContentObserver extends android.database.ContentObserver {
        public MyContentObserver(android.content.Context context) {
            super(com.cvte.server.utils.AsyncHandler.getHandler("async"));
            com.cvte.server.performance.handle.DisableAppHandle.this.mContext = context;
        }

        @Override // android.database.ContentObserver
        public void onChange(boolean z) {
            com.cvte.server.performance.handle.DisableAppHandle.this.mylock.lock();
            try {
                com.cvte.server.performance.handle.DisableAppHandle disableAppHandle = com.cvte.server.performance.handle.DisableAppHandle.this;
                disableAppHandle.mMaxhubRemoteControlValue = android.provider.Settings.Global.getInt(disableAppHandle.mContext.getContentResolver(), "maxhub_remote_control", -1);
                com.cvte.server.utils.LLog.i(com.cvte.server.performance.handle.DisableAppHandle.TAG, "ONCHANGE:MaxhubRemoteControlValue=" + com.cvte.server.performance.handle.DisableAppHandle.this.mMaxhubRemoteControlValue);
            } finally {
                com.cvte.server.performance.handle.DisableAppHandle.this.mylock.unlock();
            }
        }
    }
}
