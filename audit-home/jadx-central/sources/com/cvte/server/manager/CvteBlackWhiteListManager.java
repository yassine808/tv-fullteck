package com.cvte.server.manager;

/* JADX INFO: loaded from: classes.dex */
public class CvteBlackWhiteListManager extends com.cvte.server.manager.BaseManager implements com.cvte.server.ICtvGetDataDefine {
    public static final int CVT_DEF_SPECIAL_DENS;
    private static final boolean CVT_EN_GOOGLE_VOICE;
    public static final boolean CVT_EN_GRANT_DEV_PERMISSION = android.os.SystemProperties.get("ro.CVT_EN_GRANT_DEV_PERMISSION", "1").equals("1");
    private static final boolean CVT_EN_NETFILX_MOUSE_REMIND = android.os.SystemProperties.get("ro.CVT_EN_NETFILX_MOUSE_REMIND", "0").equals("1");
    public static final int DEVICE_DEFAULT_DENSITY;
    private static final boolean IS_CVTE_AT;
    private static final boolean IS_OPTIMIZATION_AT;
    private static final java.util.Set<java.lang.String> LOW_MEMORY_DDR_SIZES;
    private static final java.lang.String[] PACKAGE_NAME_CVTE_BROWSER;
    private static final java.lang.String PACKAGE_NAME_CVTE_MEDIA = "com.cvte.tv.media";
    private static final java.lang.String PACKAGE_NAME_CVTE_PRIME_VIDEO = "com.amazon.amazonvideo.livingroom";
    private static final int SCHED_GROUP_RESTRICTED = 1;
    private static final java.lang.String TV_GOOGLEVOIVE_ACTIVITY_CLASS = "com.google.android.apps.tvsearch.app.launch.trampoline.SearchActivityTrampoline";
    private static final java.lang.String TV_GOOGLEVOIVE_PKG = "com.google.android.katniss";
    private static final java.lang.String WATERMARK_SCALE_FACTOR = "/proc/sys/vm/watermark_scale_factor";
    private java.util.List<com.cvte.server.provider.xml.Item> items;
    private android.app.ActivityManager mActivityManager;
    private android.content.Context mContext;
    private android.content.pm.PackageManager mPm;
    private java.lang.String TAG = "CvteBlackWhiteListManager";
    private java.lang.String mTopPackageName = null;
    private java.lang.String mLastPackageName = null;
    private android.util.ArraySet<java.lang.String> mCpuSetRestricted = new android.util.ArraySet<>();
    private boolean mIsDelayBroadcastBootComplete = false;
    private boolean mHasForceStop = false;
    private java.util.Map<java.lang.String, int[]> limitVideoSizeConfigMap = new java.util.HashMap();
    private java.util.Map<java.lang.String, java.lang.String> waterMarkScaleFactorMap = new java.util.HashMap();
    private java.lang.String waterMarkValue = null;
    private int isWatermarkAdjustable = -1;
    private android.view.IWindowManager mWindowManager = android.view.WindowManagerGlobal.getWindowManagerService();
    private com.cvte.os.CtvManagerInternal manager = (com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class);

    @Override // com.cvte.server.manager.BaseManager
    public /* bridge */ /* synthetic */ java.lang.Object getData(int i, java.lang.String[] strArr) {
        return super.getData(i, strArr);
    }

    static {
        IS_CVTE_AT = android.os.SystemProperties.get("ro.boot.AT_F", "0").equals("1") || android.os.SystemProperties.get("ro.boot.AT_K", "0").equals("1");
        IS_OPTIMIZATION_AT = android.os.SystemProperties.get("ro.boot.cus_at_optimization", "0").equals("1");
        PACKAGE_NAME_CVTE_BROWSER = new java.lang.String[]{"com.seraphic.openinet.cvte", "com.metax.browser.cvte"};
        CVT_EN_GOOGLE_VOICE = android.os.SystemProperties.get("ro.cvte.CVT_EN_GOOGLE_VOICE", "0").equals("1");
        LOW_MEMORY_DDR_SIZES = java.util.Set.of("512M", "512MB", "1GB", "1G");
        CVT_DEF_SPECIAL_DENS = android.os.SystemProperties.getInt("ro.CVT_DEF_SPECIAL_DENS", 0);
        DEVICE_DEFAULT_DENSITY = android.os.SystemProperties.getInt("ro.sf.lcd_density", 240);
    }

    @android.annotation.SuppressLint({"ServiceCast"})
    public CvteBlackWhiteListManager(android.content.Context context) {
        this.mActivityManager = (android.app.ActivityManager) context.getSystemService("activity");
        this.mContext = context;
        parseLimitVideoSizeConfig();
        parseWaterMarkScaleFactor();
    }

    private android.content.pm.PackageManager getPm() {
        if (this.mPm == null) {
            this.mPm = this.mContext.getPackageManager();
        }
        return this.mPm;
    }

    public boolean getLowArmLimit(java.lang.Object... objArr) {
        return getPm().getApplicationEnabledSetting((java.lang.String) objArr[SCHED_GROUP_RESTRICTED]) == 3 && ContainPackage(objArr) && (android.os.SystemProperties.getBoolean("ro.CVT_LOW_RAM_LIMIT_ENABLE", false) || LOW_MEMORY_DDR_SIZES.contains(com.cvte.server.utils.ConstValues.DDR_SIZE));
    }

    public boolean ContainPackage(java.lang.Object... objArr) {
        java.lang.String str = (java.lang.String) objArr[0];
        java.lang.String str2 = (java.lang.String) objArr[SCHED_GROUP_RESTRICTED];
        if (str2 == null) {
            return false;
        }
        java.util.Iterator it = this.manager.getBlackWhiteList(str).iterator();
        while (it.hasNext()) {
            if (str2.equals((java.lang.String) it.next())) {
                return true;
            }
        }
        return false;
    }

    public int updateAdj(java.lang.Object... objArr) {
        int iIntValue = ((java.lang.Integer) objArr[2]).intValue();
        if (ContainPackage(objArr)) {
            return -800;
        }
        return iIntValue;
    }

    public int forcedLandscapeByPkg(java.lang.Object... objArr) {
        java.lang.String str = (java.lang.String) objArr[0];
        java.lang.String str2 = (java.lang.String) objArr[SCHED_GROUP_RESTRICTED];
        int iIntValue = ((java.lang.Integer) objArr[2]).intValue();
        if (str2 != null && ContainPackage(str, str2) && iIntValue == SCHED_GROUP_RESTRICTED) {
            return 0;
        }
        return iIntValue;
    }

    public boolean getGrantPermissions(java.lang.Object... objArr) {
        java.lang.String str = (java.lang.String) objArr[SCHED_GROUP_RESTRICTED];
        boolean zBooleanValue = ((java.lang.Boolean) objArr[2]).booleanValue();
        if (CVT_EN_GRANT_DEV_PERMISSION && str != null && ContainPackage(objArr)) {
            return true;
        }
        return zBooleanValue;
    }

    public boolean shouldSendPackageChangeBroadcast(java.lang.Object... objArr) {
        int iIntValue = ((java.lang.Integer) objArr[0]).intValue();
        int iIntValue2 = ((java.lang.Integer) objArr[SCHED_GROUP_RESTRICTED]).intValue();
        final java.lang.String str = (java.lang.String) objArr[2];
        if ((iIntValue & 16) != 16) {
            return true;
        }
        if (iIntValue2 == 3) {
            com.cvte.server.utils.AsyncHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.manager.CvteBlackWhiteListManager.1
                @Override // java.lang.Runnable
                public void run() {
                    java.lang.String str2 = str;
                    if (str2 != null) {
                        if (com.cvte.server.manager.CvteBlackWhiteListManager.this.ContainPackage("low_ram_limit_persistent_app", str2)) {
                            int packagePid = com.cvte.server.manager.CvteBlackWhiteListManager.this.getPackagePid(str);
                            if (packagePid > 0) {
                                android.os.Process.killProcessQuiet(packagePid);
                                com.cvte.server.utils.LLog.d(com.cvte.server.manager.CvteBlackWhiteListManager.this.TAG, "shouldSendPackageChangeBroadcast killProcess: " + str);
                                return;
                            }
                            return;
                        }
                        com.cvte.server.manager.CvteBlackWhiteListManager.this.mActivityManager.forceStopPackage(str);
                        com.cvte.server.utils.LLog.d(com.cvte.server.manager.CvteBlackWhiteListManager.this.TAG, "shouldSendPackageChangeBroadcast forceStopPackage: " + str);
                    }
                }
            });
        }
        return false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public int getPackagePid(java.lang.String str) {
        for (android.app.ActivityManager.RunningAppProcessInfo runningAppProcessInfo : this.mActivityManager.getRunningAppProcesses()) {
            if (runningAppProcessInfo.processName.equals(str)) {
                return runningAppProcessInfo.pid;
            }
        }
        return -1;
    }

    public int checkPermission(java.lang.Object... objArr) {
        java.lang.String str = (java.lang.String) objArr[2];
        if (ContainPackage(objArr) && str.equals("android.permission.INJECT_EVENTS")) {
            return 0;
        }
        return (ContainPackage(objArr) && str.equals("android.permission.SYSTEM_ALERT_WINDOW")) ? 0 : -1;
    }

    public boolean checkPersistent(java.lang.Object... objArr) {
        return ContainPackage(objArr) && !((java.lang.String) objArr[SCHED_GROUP_RESTRICTED]).equals("android");
    }

    public void delayBroadcastBootComplete(java.lang.Object... objArr) {
        int iIntValue = ((java.lang.Integer) objArr[0]).intValue();
        com.cvte.server.utils.LLog.d(this.TAG, "startup: android ACTION_BOOT_COMPLETED send finished");
        final android.content.Intent intent = new android.content.Intent("android.intent.action.BOOT_COMPLETED", (android.net.Uri) null);
        intent.putExtra("android.intent.extra.user_handle", iIntValue);
        intent.addFlags(-1996488704);
        com.cvte.server.utils.AsyncHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.manager.CvteBlackWhiteListManager.2
            @Override // java.lang.Runnable
            public void run() {
                com.cvte.server.utils.LLog.d(com.cvte.server.manager.CvteBlackWhiteListManager.this.TAG, "startup: second ACTION_BOOT_COMPLETED send start");
                com.cvte.server.manager.CvteBlackWhiteListManager.this.mIsDelayBroadcastBootComplete = true;
                com.cvte.server.manager.CvteBlackWhiteListManager.this.mContext.sendOrderedBroadcast(intent, "android.permission.RECEIVE_BOOT_COMPLETED", new android.content.BroadcastReceiver() { // from class: com.cvte.server.manager.CvteBlackWhiteListManager.2.1
                    @Override // android.content.BroadcastReceiver
                    public void onReceive(android.content.Context context, android.content.Intent intent2) {
                        com.cvte.server.utils.LLog.d(com.cvte.server.manager.CvteBlackWhiteListManager.this.TAG, "startup: second ACTION_BOOT_COMPLETED send end");
                        com.cvte.server.manager.CvteBlackWhiteListManager.this.mIsDelayBroadcastBootComplete = false;
                    }
                }, null, 0, null, null);
            }
        }, 30000L);
    }

    public void updateReciver(java.lang.Object... objArr) {
        int i = 0;
        java.lang.String str = (java.lang.String) objArr[0];
        java.util.List list = (java.util.List) objArr[SCHED_GROUP_RESTRICTED];
        java.lang.String action = ((android.content.Intent) objArr[2]).getAction();
        int size = list.size();
        if ("android.intent.action.BOOT_COMPLETED".equals(action)) {
            while (i < size) {
                java.lang.String str2 = ((android.content.pm.ResolveInfo) list.get(i)).activityInfo.packageName;
                if (this.mIsDelayBroadcastBootComplete) {
                    if (str2 == null || !ContainPackage("delay_startup", str2)) {
                        list.remove(i);
                        i--;
                        size--;
                    }
                } else {
                    if (str2 != null && ContainPackage("delay_startup", str2)) {
                        list.remove(i);
                    } else if (!"android".equals(str2) && ((str2 == null || isSystemApp(str2)) && !ContainPackage(str, str2))) {
                        list.remove(i);
                    }
                    i--;
                    size--;
                }
                i += SCHED_GROUP_RESTRICTED;
            }
        }
    }

    private boolean isSystemApp(java.lang.String str) {
        try {
            android.content.pm.ApplicationInfo applicationInfo = this.mContext.getPackageManager().getApplicationInfo(str, 0);
            return (applicationInfo == null || (applicationInfo.flags & 129) == 0) ? false : true;
        } catch (android.content.pm.PackageManager.NameNotFoundException unused) {
            return false;
        }
    }

    public int updateSchedulingGroup(java.lang.Object... objArr) {
        int iIntValue = ((java.lang.Integer) objArr[0]).intValue();
        if (SCHED_GROUP_RESTRICTED == iIntValue) {
            return iIntValue;
        }
        java.lang.String str = objArr[SCHED_GROUP_RESTRICTED] + "/" + objArr[2];
        synchronized (this.mCpuSetRestricted) {
            try {
                return this.mCpuSetRestricted.contains(str) ? SCHED_GROUP_RESTRICTED : iIntValue;
            } catch (java.lang.Throwable th) {
                throw th;
            }
        }
    }

    @Override // com.cvte.server.manager.BaseManager, com.cvte.server.IEventNotify
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        java.lang.String str;
        java.lang.String str2;
        if (i == 0) {
            this.mLastPackageName = this.mTopPackageName;
            this.mTopPackageName = bundle.getString("extra.PACKAGE_NAME");
            if (!this.waterMarkScaleFactorMap.isEmpty() && this.waterMarkScaleFactorMap.get(this.mTopPackageName) != null) {
                this.isWatermarkAdjustable = com.cvte.os.CtvNativeManager.writeFile(WATERMARK_SCALE_FACTOR, this.waterMarkScaleFactorMap.get(this.mTopPackageName));
            } else if (this.isWatermarkAdjustable == 0 && (str = this.waterMarkValue) != null) {
                com.cvte.os.CtvNativeManager.writeFile(WATERMARK_SCALE_FACTOR, str);
                this.isWatermarkAdjustable = -1;
            }
            if (CVT_EN_NETFILX_MOUSE_REMIND && !this.mTopPackageName.equals("com.netflix.mediaclient")) {
                android.os.SystemProperties.set("sys.cvt.netfilxtoast", "false");
            }
            java.lang.String str3 = this.mLastPackageName;
            if (str3 == null || (str2 = this.mTopPackageName) == null) {
                return;
            }
            forceStopPackage(str3, str2);
            setSpecialDensity(this.mLastPackageName, this.mTopPackageName);
            checkSendBroadCast(this.mLastPackageName, this.mTopPackageName);
            return;
        }
        if (i != 2014) {
            if (i == 2018) {
                this.mHasForceStop = true;
                java.lang.String str4 = this.mTopPackageName;
                if (str4 == null || !forceStopPackagePre(str4, null)) {
                    return;
                }
                forceStopPackageByIntent(this.mTopPackageName);
                return;
            }
            return;
        }
        java.util.ArrayList<java.lang.String> stringArrayList = bundle.getStringArrayList("list");
        if (stringArrayList == null || stringArrayList.size() == 0) {
            synchronized (this.mCpuSetRestricted) {
                this.mCpuSetRestricted.clear();
            }
        } else {
            synchronized (this.mCpuSetRestricted) {
                this.mCpuSetRestricted.clear();
                this.mCpuSetRestricted.addAll(stringArrayList);
            }
        }
    }

    private void checkSendBroadCast(java.lang.String str, java.lang.String str2) {
        if (com.cvte.server.utils.ConstValues.CVT_EN_FORCE_STOP_AIR_PLAY && str.equals("com.waxrain.airplaydmr")) {
            com.cvte.server.utils.BroadcastUtil.sendBroadcast(this.mContext, com.cvte.server.utils.BroadcastUtil.ACTION_APP_SUSPEND, "com.cvte.tv.api.impl");
        }
        if (!com.cvte.server.utils.ConstValues.CVT_EN_FOCUSHELPER_ON || str.equals(str2) || !str.equals("com.netflix.mediaclient")) {
            com.cvte.server.utils.LLog.d(this.TAG, "do not sendbroadcast lastPackage=" + str + " topPackage=" + str2);
            return;
        }
        com.cvte.server.utils.BroadcastUtil.sendBroadcast(this.mContext, com.cvte.server.utils.BroadcastUtil.ACTION_APP_SUSPEND, com.cvte.server.utils.BroadcastUtil.PKG_FOCUS_HELPER);
    }

    public void forceStopPackageByIntent(java.lang.Object... objArr) {
        java.lang.Object obj = objArr[0];
        java.lang.String str = obj == null ? null : (java.lang.String) obj;
        java.lang.Object obj2 = objArr[SCHED_GROUP_RESTRICTED];
        android.content.Intent intent = obj2 != null ? (android.content.Intent) obj2 : null;
        com.cvte.server.utils.LLog.d(this.TAG, "forceStopPackageByIntent lastPackage=" + str + " intent=" + intent);
        if (this.mHasForceStop) {
            this.mHasForceStop = false;
            return;
        }
        if (android.text.TextUtils.isEmpty(str) || intent == null || intent.getComponent() == null || android.text.TextUtils.isEmpty(intent.getComponent().getPackageName()) || str.equals(intent.getComponent().getPackageName()) || !forceStopPackagePre(str, intent.getComponent().getPackageName())) {
            return;
        }
        forceStopPackageByIntent(str);
    }

    private boolean forceStopPackagePre(java.lang.String str, java.lang.String str2) {
        com.cvte.server.utils.LLog.d(this.TAG, "forceStopPackagePre lastPackage=" + str + " topPackage=" + str2);
        if (!ContainPackage("vod", str) || str.equals(str2)) {
            return false;
        }
        boolean zContainPackage = (PACKAGE_NAME_CVTE_PRIME_VIDEO.equals(str) && PACKAGE_NAME_CVTE_MEDIA.equals(str2)) ? true : ContainPackage("nextnotkillpackagelist", str2) ^ SCHED_GROUP_RESTRICTED;
        if (java.util.Arrays.asList(PACKAGE_NAME_CVTE_BROWSER).contains(str) && PACKAGE_NAME_CVTE_MEDIA.equals(str2)) {
            return false;
        }
        return zContainPackage;
    }

    private void forceStopPackageByIntent(final java.lang.String str) {
        com.cvte.server.utils.LLog.d(this.TAG, "forceStopPackageByIntent lastPackage=" + str);
        com.cvte.server.utils.AsyncHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.manager.CvteBlackWhiteListManager.3
            @Override // java.lang.Runnable
            public void run() {
                com.cvte.server.manager.CvteBlackWhiteListManager cvteBlackWhiteListManager = com.cvte.server.manager.CvteBlackWhiteListManager.this;
                cvteBlackWhiteListManager.enSureActivityManager(cvteBlackWhiteListManager.mContext);
                if (com.cvte.server.manager.CvteBlackWhiteListManager.this.mActivityManager == null) {
                    return;
                }
                com.cvte.server.manager.CvteBlackWhiteListManager.this.mActivityManager.forceStopPackage(str);
            }
        });
    }

    public void forceStopPackage(java.lang.String str, java.lang.String str2) {
        if (forceStopPackagePre(str, str2)) {
            com.cvte.server.utils.LLog.i(this.TAG, "mKillVodAppList kill corevod , prePackageName =" + str + "  nextpackageName =" + str2);
            forceStopPackage(str);
        }
    }

    private void forceStopPackage(final java.lang.String str) {
        com.cvte.server.utils.AsyncHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.manager.CvteBlackWhiteListManager.4
            @Override // java.lang.Runnable
            public void run() {
                if (android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, "unknown").equals(str)) {
                    return;
                }
                com.cvte.server.utils.LLog.d(com.cvte.server.manager.CvteBlackWhiteListManager.this.TAG, "black_white_list_manager forceStopPackage = " + str);
                com.cvte.server.manager.CvteBlackWhiteListManager cvteBlackWhiteListManager = com.cvte.server.manager.CvteBlackWhiteListManager.this;
                cvteBlackWhiteListManager.enSureActivityManager(cvteBlackWhiteListManager.mContext);
                if (com.cvte.server.manager.CvteBlackWhiteListManager.this.mActivityManager == null) {
                    return;
                }
                com.cvte.server.manager.CvteBlackWhiteListManager.this.mActivityManager.forceStopPackage(str);
            }
        }, 200L);
    }

    private void setSpecialDensity(java.lang.String str, java.lang.String str2) {
        int i;
        int i2 = CVT_DEF_SPECIAL_DENS;
        if ((i2 == 160 || i2 == 200 || i2 == 240 || i2 == 320) && i2 != (i = DEVICE_DEFAULT_DENSITY)) {
            enSureWindowManager();
            if (this.mWindowManager == null) {
                return;
            }
            try {
                if (ContainPackage("specialdensityapp", str2)) {
                    this.mWindowManager.setForcedDisplayDensityForUser(0, i2, -2);
                    com.cvte.server.utils.LLog.i(this.TAG, "next packageName is special app");
                } else {
                    com.cvte.server.utils.LLog.i(this.TAG, "prev and next packageName not equals disney,so set device_default_density");
                    this.mWindowManager.setForcedDisplayDensityForUser(0, i, -2);
                }
            } catch (java.lang.Exception e) {
                e.printStackTrace();
            }
        }
    }

    private void enSureWindowManager() {
        if (this.mWindowManager == null) {
            this.mWindowManager = android.view.WindowManagerGlobal.getWindowManagerService();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void enSureActivityManager(android.content.Context context) {
        if (this.mActivityManager == null) {
            this.mActivityManager = (android.app.ActivityManager) context.getSystemService("activity");
        }
    }

    public void resumeTopActivity(java.lang.Object... objArr) {
        boolean z = false;
        java.lang.Object obj = objArr[0];
        java.lang.String str = obj == null ? null : (java.lang.String) obj;
        java.lang.Object obj2 = objArr[SCHED_GROUP_RESTRICTED];
        android.content.ComponentName componentName = obj2 == null ? null : (android.content.ComponentName) obj2;
        java.lang.Object obj3 = objArr[2];
        java.lang.String str2 = obj3 == null ? null : (java.lang.String) obj3;
        java.lang.Object obj4 = objArr[3];
        android.content.ComponentName componentName2 = obj4 != null ? (android.content.ComponentName) obj4 : null;
        boolean z2 = (componentName != null && TV_GOOGLEVOIVE_PKG.equals(str) && TV_GOOGLEVOIVE_ACTIVITY_CLASS.equals(componentName.getClassName())) ? SCHED_GROUP_RESTRICTED : false;
        if (componentName2 != null && TV_GOOGLEVOIVE_PKG.equals(str2) && TV_GOOGLEVOIVE_ACTIVITY_CLASS.equals(componentName2.getClassName())) {
            z = SCHED_GROUP_RESTRICTED;
        }
        if (CVT_EN_GOOGLE_VOICE && (z2 || z)) {
            com.cvte.server.utils.LLog.w(this.TAG, "Not update current apk, topActivityIsGoogleVoice : " + z2 + ", prevActivityIsGoogleVoice : " + z);
        } else {
            if (str2 == null || componentName2 == null || str == null || componentName == null) {
                if (str2 == null && str != null) {
                    java.lang.String str3 = android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, "noapk");
                    java.lang.String str4 = android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "noclass");
                    if (!str3.equals(str)) {
                        if (str4.length() >= 91) {
                            str4 = "null";
                        }
                        signPrevPackage(str3, str4);
                        signCurrentPackage(str, componentName.getClassName().length() < 91 ? componentName.getClassName() : "null");
                    }
                }
            } else if (!str2.equals(str) || isDiffClass(componentName2, componentName)) {
                signPrevPackage(str2, componentName2.getClassName().length() < 91 ? componentName2.getClassName() : "null");
                signCurrentPackage(str, componentName.getClassName().length() < 91 ? componentName.getClassName() : "null");
            } else {
                java.lang.String str5 = android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, "noapk");
                java.lang.String str6 = android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "noclass");
                if (!str5.equals(str)) {
                    if (str6.length() >= 91) {
                        str6 = "null";
                    }
                    signPrevPackage(str5, str6);
                    signCurrentPackage(str, componentName.getClassName().length() < 91 ? componentName.getClassName() : "null");
                }
            }
        }
        if (str == null || str.equals("com.cvte.tv.api.impl")) {
            return;
        }
        android.os.SystemProperties.set("persist.sys.top.apk", str);
    }

    private void signCvtInLauncherValue(java.lang.String str) {
        android.os.SystemProperties.set(com.cvte.server.ICtvGetDataDefine.PROPERTY_CVT_IN_LAUNCHER, java.lang.String.valueOf(!"com.cvte.tv.setting".equals(str)));
    }

    private void signCurrentPackage(java.lang.String str, java.lang.String str2) {
        android.os.SystemProperties.set(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, str);
        android.provider.Settings.System.putString(this.mContext.getContentResolver(), com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, str);
        signCvtInLauncherValue(str);
        if (!str2.equals("null")) {
            android.os.SystemProperties.set(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, str2);
        }
        com.cvte.os.CtvManagerInternal.callObject(17, "setAllowStartByStack", new java.lang.Object[]{str, str2});
    }

    private void signPrevPackage(java.lang.String str, java.lang.String str2) {
        android.os.SystemProperties.set(com.cvte.server.ICtvGetDataDefine.PROPERTY_PREV_APK, str);
        if (str2.equals("null")) {
            return;
        }
        android.os.SystemProperties.set(com.cvte.server.ICtvGetDataDefine.PROPERTY_PREV_CLASS, str2);
    }

    private java.lang.String getCurrentPackageName() {
        return android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, (java.lang.String) null);
    }

    public boolean ignoreInstallation(java.lang.Object... objArr) {
        java.io.File file = (java.io.File) objArr[0];
        if (IS_CVTE_AT || IS_OPTIMIZATION_AT) {
            java.lang.String name = file.getName();
            if (!this.manager.getBlackWhiteList("atAllowInstallApkFileName").contains(name) && (name.length() <= 8 || !name.substring(0, 8).equals("Launcher"))) {
                java.lang.String str = android.os.SystemProperties.get("persist.cvteat.addfile1", "0");
                java.lang.String str2 = android.os.SystemProperties.get("persist.cvteat.addfile2", "0");
                java.lang.String str3 = android.os.SystemProperties.get("persist.cvteat.addfile3", "0");
                if (!name.equals(str) && !name.equals(str2) && !name.equals(str3)) {
                    return true;
                }
                com.cvte.server.utils.LLog.d(this.TAG, "CVTE AT Add New File:" + name);
            }
            com.cvte.server.utils.LLog.d(this.TAG, "CVTE AT Add File:" + name);
        }
        return false;
    }

    private boolean isDiffClass(android.content.ComponentName componentName, android.content.ComponentName componentName2) {
        if (android.text.TextUtils.isEmpty(componentName.getClassName()) || android.text.TextUtils.isEmpty(componentName2.getClassName())) {
            return false;
        }
        return !componentName.getClassName().equals(componentName2.getClassName());
    }

    public boolean shouldLimitHdrSupported() {
        if (!ContainPackage("limit_hdr_supported", this.mTopPackageName)) {
            return false;
        }
        com.cvte.server.utils.LLog.d(this.TAG, "LimitHdrSupported:" + this.mTopPackageName);
        return true;
    }

    private void parseLimitVideoSizeConfig() {
        java.util.Iterator it = this.manager.getBlackWhiteList("limit_video_size").iterator();
        while (it.hasNext()) {
            java.lang.String[] strArrSplit = ((java.lang.String) it.next()).split("/");
            if (strArrSplit.length == 2) {
                java.lang.String str = strArrSplit[0];
                java.lang.String[] strArrSplit2 = strArrSplit[SCHED_GROUP_RESTRICTED].split("x");
                if (strArrSplit2.length == 2) {
                    try {
                        this.limitVideoSizeConfigMap.put(str, new int[]{java.lang.Integer.parseInt(strArrSplit2[0]), java.lang.Integer.parseInt(strArrSplit2[SCHED_GROUP_RESTRICTED])});
                    } catch (java.lang.NumberFormatException unused) {
                    }
                }
            }
        }
    }

    private boolean isExceedingConfig(java.lang.String str, int i, int i2) {
        int[] iArr = this.limitVideoSizeConfigMap.get(str);
        if (iArr == null) {
            return false;
        }
        return i > iArr[0] || i2 > iArr[SCHED_GROUP_RESTRICTED];
    }

    public boolean shouldLimitVideoSize(java.lang.Object... objArr) {
        if (this.limitVideoSizeConfigMap.isEmpty()) {
            return false;
        }
        java.lang.Object obj = objArr[0];
        java.lang.String str = obj == null ? null : (java.lang.String) obj;
        int iIntValue = ((java.lang.Integer) objArr[SCHED_GROUP_RESTRICTED]).intValue();
        int iIntValue2 = ((java.lang.Integer) objArr[2]).intValue();
        if (android.text.TextUtils.isEmpty(str) || !isExceedingConfig(str, iIntValue, iIntValue2)) {
            return false;
        }
        com.cvte.server.utils.LLog.d(this.TAG, "LimitVideoSize: " + str + " " + iIntValue + " " + iIntValue2);
        return true;
    }

    @Override // com.cvte.server.manager.BaseManager, com.cvte.server.IEventNotify
    public void onBootPhase(int i) {
        if (1000 == i && this.waterMarkValue == null) {
            this.waterMarkValue = com.cvte.os.CtvNativeManager.readFile(WATERMARK_SCALE_FACTOR).trim();
        }
        super.onBootPhase(i);
    }

    private void parseWaterMarkScaleFactor() {
        java.util.Iterator it = this.manager.getBlackWhiteList("adjust_watermark_scale_factor").iterator();
        while (it.hasNext()) {
            java.lang.String[] strArrSplit = ((java.lang.String) it.next()).split("/");
            if (strArrSplit.length == 2) {
                this.waterMarkScaleFactorMap.put(strArrSplit[0], strArrSplit[SCHED_GROUP_RESTRICTED]);
            }
        }
    }
}
