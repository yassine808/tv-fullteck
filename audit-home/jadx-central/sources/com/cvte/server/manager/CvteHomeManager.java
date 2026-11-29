package com.cvte.server.manager;

/* JADX INFO: loaded from: classes.dex */
public final class CvteHomeManager extends com.cvte.server.manager.BaseManager {
    private static final java.lang.String ARCELIK_HOTEL_ACTIVITY_CLASS = "com.arcelik.arguest.MainActivity";
    private static final java.lang.String ARCELIK_HOTEL_LAUNCHER_NAME = "com.arcelik.arguest";
    private static final java.lang.String CURRENT_PACKAGE_NAME_PROP = "persist.sys.current.apk";
    private static final java.lang.String CUR_CLASS_NAME_PROP = "persist.sys.current.class";
    private static final java.lang.String CVTE_AT_CATEGORY_HOME = "android.intent.category.CVTE_AT_HOME";
    private static final java.lang.String CVTE_LAUNCHER_PKG_NAME = "com.cvte.tv.launcher";
    private static final java.lang.String CVT_FTI_ACTIVITY_CLASS = "com.cvte.tv.provision.InspireActivity";
    private static final java.lang.String CVT_FTI_ACTIVITY_PKG = "com.cvte.tv.provision";
    private static final java.lang.String CVT_INTENT_COMMON_HOME = "android.intent.category.COMMON_HOME";
    private static final java.lang.String CVT_PVR_ACTIVITY_CLASS = "com.cvte.tv.setting.PvrRecordPlayerActivity";
    private static final java.lang.String CVT_TVAPI_TIF_CATEGORY = "android.intent.category.CVTE_TV";
    private static final java.lang.String CVT_TV_SETTINGS_CATEGORY = "android.intent.category.TV_HOME";
    private static final java.lang.String EXTRA_BOOL_KEEPMODE = "EXTRA_BOOL_KEEPMODE";
    private static final java.lang.String GOING_TO_LAUNCHER_HOME_PAGE_ACTION = "com.cvte.tv.launcher.home";
    private static final java.lang.String PKG_LIVETV_NAME = "com.cvte.tv.setting";
    private static final java.lang.String PKG_MIRACAST_NAME = "com.mediatek.androidbox";
    private static final java.lang.String PKG_NAME_GLOBAL_UI = "com.cvte.tv.globalui";
    private static final java.lang.String PKG_TV_VIEW_NAME = "com.cvte.tv.api.impl";
    private static final java.lang.String PROPERTY_CURRENT_APK = "persist.sys.current.apk";
    private static final java.lang.String PROPERTY_EN_ALWAYS_SKIP_FTI = "persist.en.always.skip.fti";
    private static final java.lang.String PROP_FIT_INIT_FINISH = "persist.sys.FTI_INIT_FINISH";
    private final java.lang.String TAG = "CvteHomeManager";
    private java.util.List<java.lang.String> homePackageClassNames = new java.util.ArrayList();
    private java.util.List<java.lang.String> homePackageNames = new java.util.ArrayList();
    private android.content.Context mContext;
    private static final int CVT_DEF_POWER_ON_TV_STATUS = android.os.SystemProperties.getInt("persist.cvte.power.on.tv_status", 2);
    private static final boolean ENABLE_CVTE_LAUNCHER = android.os.SystemProperties.getBoolean("ro.CVT_EN_APP_CVTE_LAUNCHER", false);
    private static final boolean CVT_EN_HOME_KEY_ENTER_TV = android.os.SystemProperties.getBoolean("ro.CVT_EN_HOME_KEY_ENTER_TV", false);
    private static final boolean CVT_EN_TVPROVISION = android.os.SystemProperties.getBoolean("ro.CVT_EN_TVPROVISION", false);
    private static final boolean CVT_EN_COMMON_HOME_INTENT = android.os.SystemProperties.getBoolean("ro.CVT_EN_COMMON_HOME_INTENT", true);
    private static final boolean CVT_EN_YOUTUBE_CERT_CONFIG = android.os.SystemProperties.get("ro.CVT_EN_YOUTUBE_CERT_CONFIG", "0").equals("1");
    private static final boolean CVT_EN_AC_TO_TV_AT_GLOBALUI = android.os.SystemProperties.get("ro.CVT_EN_AC_TO_TV_AT_GLOBALUI", "0").equals("1");
    private static final boolean CVT_EN_UPGRADE_STATUS = android.os.SystemProperties.getBoolean("persist.first.upgrade", false);
    private static final boolean CVT_EN_ARCELIK_HOTEL_MODE = android.os.SystemProperties.getBoolean("ro.CVT_EN_ARCELIK_HOTEL_MODE", false);
    private static final boolean CVT_EN_APP_CVTE_LAUNCHER = android.os.SystemProperties.getBoolean("ro.CVT_EN_APP_CVTE_LAUNCHER", false);
    private static final boolean CVT_EN_TIF = android.os.SystemProperties.getBoolean("ro.CVT_EN_TIF", true);
    public static final boolean CVT_EN_HOTEL = android.os.SystemProperties.getBoolean("ro.CVT_EN_HOTEL_MODE", false);
    public static final boolean CVT_HOTEL_STATUS = android.os.SystemProperties.getBoolean(com.cvte.server.manager.CvteHotkeyManager.PERSIST_SYS_HOTEL_STATUS, false);
    public static final int CVT_HOTEL_DEFAULT_SOURCE = android.os.SystemProperties.getInt("persist.sys.HOTEL_DEFAULT_SOURCE", -1);
    private static final java.lang.String MODEL = android.os.SystemProperties.get("ro.product.model", "");
    private static final boolean CVT_EN_CHAOYE_FUNC = android.os.SystemProperties.get("ro.CVT_EN_CHAOYE_FUNC", "0").equals("1");
    private static final boolean CVT_EN_DTMB_REGION = android.os.SystemProperties.get("ro.CVT_DEF_MARKET_REGION", "none").equals("cn");
    private static final boolean CVT_EN_LAUNCH_HOME_SELECTOR = android.os.SystemProperties.getBoolean("ro.CVT_EN_LAUNCH_HOME_SELECTOR", false);

    @Override // com.cvte.server.manager.BaseManager
    public /* bridge */ /* synthetic */ java.lang.Object getData(int i, java.lang.String[] strArr) {
        return super.getData(i, strArr);
    }

    @Override // com.cvte.server.manager.BaseManager, com.cvte.server.IEventNotify
    public /* bridge */ /* synthetic */ void onBootPhase(int i) {
        super.onBootPhase(i);
    }

    @Override // com.cvte.server.manager.BaseManager, com.cvte.server.IEventNotify
    public /* bridge */ /* synthetic */ void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        super.reportEvent(i, iBinder, bundle);
    }

    public CvteHomeManager(android.content.Context context) {
        this.mContext = context;
    }

    public android.content.Intent getHomeIntent(java.lang.Object... objArr) {
        int componentEnabledSetting;
        boolean zEquals;
        int i;
        android.os.SystemProperties.set("sys.start.gethome", "true");
        android.content.Intent intent = (android.content.Intent) objArr[0];
        if (android.os.SystemProperties.get("ro.boot.AT_F", "0").equals("1") || android.os.SystemProperties.get("ro.boot.AT_K", "0").equals("1")) {
            android.os.SystemProperties.set(PROP_FIT_INIT_FINISH, "1");
            if (CVT_EN_TIF) {
                intent.addCategory(CVT_TVAPI_TIF_CATEGORY);
            } else {
                intent.addCategory(CVT_TV_SETTINGS_CATEGORY);
            }
            return intent;
        }
        if (android.os.SystemProperties.get("ro.boot.IDX_CUS_FAC_MODE", "0").equals("1") || android.os.SystemProperties.get("ro.boot.IDX_CUS_AT_OPTIMIZATION", "0").equals("1") || android.os.SystemProperties.get("persist.sys.CVT_EN_F1_RESET_FTI_CHANNEL", "0").equals("1")) {
            com.cvte.server.utils.LLog.d("CvteHomeManager", "cus at is enable, skip fti.");
            android.os.SystemProperties.set(PROP_FIT_INIT_FINISH, "1");
            if (CVT_EN_TIF) {
                intent.addCategory(CVT_TVAPI_TIF_CATEGORY);
            } else {
                intent.addCategory(CVT_TV_SETTINGS_CATEGORY);
            }
            return intent;
        }
        if (CVT_EN_TVPROVISION) {
            componentEnabledSetting = this.mContext.getPackageManager().getComponentEnabledSetting(new android.content.ComponentName(CVT_FTI_ACTIVITY_PKG, CVT_FTI_ACTIVITY_CLASS));
            zEquals = android.os.SystemProperties.get(PROP_FIT_INIT_FINISH, "0").equals("1");
        } else {
            componentEnabledSetting = 1;
            zEquals = true;
        }
        com.cvte.server.utils.LLog.d("CvteHomeManager", "getHomeIntent ftiEnableState: " + componentEnabledSetting);
        if (CVT_EN_HOTEL && CVT_HOTEL_STATUS && (i = CVT_HOTEL_DEFAULT_SOURCE) != 255 && i != -1) {
            com.cvte.server.utils.LLog.d("CvteHomeManager", "TV sources have top priority in hotel mode");
            if (CVT_EN_TIF) {
                intent.addCategory(CVT_TVAPI_TIF_CATEGORY);
            } else {
                intent.addCategory(CVT_TV_SETTINGS_CATEGORY);
            }
        } else {
            int i2 = CVT_DEF_POWER_ON_TV_STATUS;
            if (i2 != 1) {
                if (i2 == 2) {
                    android.os.SystemProperties.set("persist.sys.boot.to.launcher", "true");
                    intent.addCategory("android.intent.category.HOME");
                    if (CVT_EN_COMMON_HOME_INTENT) {
                        intent.addCategory(CVT_INTENT_COMMON_HOME);
                    }
                } else if (i2 == 3) {
                    if (CVT_EN_ARCELIK_HOTEL_MODE && android.os.SystemProperties.getBoolean("persist.sys.ARCELIK_HOTELMODE", false)) {
                        intent.setComponent(new android.content.ComponentName(ARCELIK_HOTEL_LAUNCHER_NAME, ARCELIK_HOTEL_ACTIVITY_CLASS));
                        intent.addCategory("android.intent.category.HOME");
                    } else {
                        java.lang.String str = android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, "unknown");
                        com.cvte.server.utils.LLog.d("CvteHomeManager", "getHomeIntent currentApk: " + str);
                        if ((!str.equals(PKG_LIVETV_NAME) && !str.equals(PKG_TV_VIEW_NAME) && (!CVT_EN_AC_TO_TV_AT_GLOBALUI || !str.equals(PKG_NAME_GLOBAL_UI))) || ((componentEnabledSetting == 0 || 1 == componentEnabledSetting) && !zEquals)) {
                            android.os.SystemProperties.set("persist.sys.boot.to.launcher", "true");
                            intent.addCategory("android.intent.category.HOME");
                            if (CVT_EN_COMMON_HOME_INTENT) {
                                intent.addCategory(CVT_INTENT_COMMON_HOME);
                            }
                        } else {
                            android.os.SystemProperties.set("persist.sys.boot.to.launcher", "false");
                            if (CVT_EN_TIF) {
                                intent.addCategory(CVT_TVAPI_TIF_CATEGORY);
                            } else {
                                intent.addCategory(CVT_TV_SETTINGS_CATEGORY);
                            }
                        }
                    }
                } else {
                    intent.addCategory("android.intent.category.HOME");
                    if (CVT_EN_COMMON_HOME_INTENT) {
                        intent.addCategory(CVT_INTENT_COMMON_HOME);
                    }
                }
            } else if ((componentEnabledSetting == 0 || 1 == componentEnabledSetting) && !zEquals) {
                com.cvte.server.utils.LLog.d("CvteHomeManager", "FTI is enable,start by android.intent.category.TV_HOME");
                intent.addCategory("android.intent.category.HOME");
                if (CVT_EN_COMMON_HOME_INTENT) {
                    intent.addCategory(CVT_INTENT_COMMON_HOME);
                }
            } else if (CVT_EN_TIF) {
                intent.addCategory(CVT_TVAPI_TIF_CATEGORY);
            } else {
                intent.addCategory(CVT_TV_SETTINGS_CATEGORY);
            }
        }
        return intent;
    }

    private android.content.Intent getRealHomeIntent() {
        android.content.Intent intent = new android.content.Intent("android.intent.action.MAIN", (android.net.Uri) null);
        intent.addCategory("android.intent.category.HOME");
        if (CVT_EN_COMMON_HOME_INTENT) {
            intent.addCategory(CVT_INTENT_COMMON_HOME);
        }
        intent.addFlags(270532608);
        return intent;
    }

    private android.content.Intent getRealTvIntent() {
        android.content.Intent intent = new android.content.Intent("android.intent.action.MAIN", (android.net.Uri) null);
        if (CVT_EN_TIF) {
            intent.addCategory(CVT_TVAPI_TIF_CATEGORY);
        } else {
            intent.addCategory(CVT_TV_SETTINGS_CATEGORY);
        }
        intent.addFlags(270532608);
        return intent;
    }

    public void startTVOrHome() {
        if (CVT_EN_ARCELIK_HOTEL_MODE && android.os.SystemProperties.getBoolean("persist.sys.ARCELIK_HOTELMODE", false)) {
            startArcelikHotelHome();
            return;
        }
        if (!CVT_EN_APP_CVTE_LAUNCHER || CVT_EN_LAUNCH_HOME_SELECTOR) {
            startHome();
            return;
        }
        if (CVT_EN_HOME_KEY_ENTER_TV) {
            android.content.Intent intent = new android.content.Intent();
            intent.setAction(GOING_TO_LAUNCHER_HOME_PAGE_ACTION);
            this.mContext.sendBroadcastAsUser(intent, android.os.UserHandle.CURRENT);
        }
        java.util.List<android.app.ActivityManager.RunningTaskInfo> runningTasks = ((android.app.ActivityManager) this.mContext.getSystemService("activity")).getRunningTasks(1);
        if (runningTasks != null && runningTasks.get(0).topActivity.getPackageName().startsWith(CVTE_LAUNCHER_PKG_NAME)) {
            com.cvte.server.utils.LLog.d("CvteHomeManager", "topActivity : " + runningTasks.get(0).topActivity.toString());
            return;
        }
        startHome();
    }

    public void startArcelikHotelHome() {
        java.lang.String str = android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK);
        if (CVT_EN_HOME_KEY_ENTER_TV && ARCELIK_HOTEL_LAUNCHER_NAME.equals(str)) {
            com.cvte.server.utils.LLog.d("CvteHomeManager", "start tv");
            this.mContext.startActivityAsUser(getRealTvIntent(), android.os.UserHandle.CURRENT);
            return;
        }
        com.cvte.server.utils.LLog.d("CvteHomeManager", "startArcelikHotelHome");
        com.android.internal.policy.PhoneWindow.sendCloseSystemWindows(this.mContext, "homekey");
        android.content.Intent intent = new android.content.Intent();
        intent.setComponent(new android.content.ComponentName(ARCELIK_HOTEL_LAUNCHER_NAME, ARCELIK_HOTEL_ACTIVITY_CLASS));
        intent.addCategory("android.intent.category.HOME");
        intent.addCategory("android.intent.category.LEANBACK_LAUNCHER");
        intent.addFlags(270532608);
        this.mContext.startActivityAsUser(intent, android.os.UserHandle.CURRENT);
    }

    private java.util.List<java.lang.String> getHomes() {
        java.util.ArrayList arrayList = new java.util.ArrayList();
        android.content.pm.PackageManager packageManager = this.mContext.getPackageManager();
        android.content.Intent intent = new android.content.Intent("android.intent.action.MAIN");
        intent.addCategory("android.intent.category.HOME");
        for (android.content.pm.ResolveInfo resolveInfo : packageManager.queryIntentActivities(intent, 65536)) {
            if (!resolveInfo.activityInfo.packageName.equals("com.android.tv.settings")) {
                arrayList.add(resolveInfo.activityInfo.packageName);
                com.cvte.server.utils.LLog.d("CvteHomeManager", "getHomes : " + resolveInfo.activityInfo.packageName);
            }
        }
        return arrayList;
    }

    private java.util.List<java.lang.String> getHomesClass() {
        java.util.ArrayList arrayList = new java.util.ArrayList();
        android.content.pm.PackageManager packageManager = this.mContext.getPackageManager();
        android.content.Intent intent = new android.content.Intent("android.intent.action.MAIN");
        intent.addCategory("android.intent.category.HOME");
        for (android.content.pm.ResolveInfo resolveInfo : packageManager.queryIntentActivities(intent, 65536)) {
            if (!resolveInfo.activityInfo.packageName.equals("com.android.tv.settings")) {
                arrayList.add(resolveInfo.activityInfo.name);
                com.cvte.server.utils.LLog.d("CvteHomeManager", "getHomesClass : " + resolveInfo.activityInfo.name);
            }
        }
        return arrayList;
    }

    private boolean isHomeClass() {
        if (this.homePackageClassNames.size() == 0) {
            this.homePackageClassNames = getHomesClass();
        }
        return this.homePackageClassNames.contains(android.os.SystemProperties.get("persist.sys.current.class", (java.lang.String) null));
    }

    private boolean isHome() {
        if (this.homePackageNames.size() == 0) {
            this.homePackageNames = getHomes();
        }
        return this.homePackageNames.contains(android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, (java.lang.String) null));
    }

    public java.lang.Object addHomeCategory(java.lang.Object... objArr) {
        android.content.Intent intent = (android.content.Intent) objArr[0];
        if (CVT_EN_COMMON_HOME_INTENT) {
            intent.addCategory(CVT_INTENT_COMMON_HOME);
        }
        return intent;
    }

    private void startHome() {
        if (CVT_EN_HOME_KEY_ENTER_TV && isHome()) {
            this.mContext.startActivityAsUser(getRealTvIntent(), android.os.UserHandle.CURRENT);
            return;
        }
        com.android.internal.policy.PhoneWindow.sendCloseSystemWindows(this.mContext, "homekey");
        try {
            this.mContext.startActivityAsUser(getRealHomeIntent(), android.os.UserHandle.CURRENT);
        } catch (java.lang.Exception unused) {
        }
    }

    public boolean checkNeedHomeChooseActivity() {
        com.cvte.server.utils.LLog.d("CvteHomeManager", "checkNeedHomeChooseActivity ");
        if (!CVT_EN_LAUNCH_HOME_SELECTOR) {
            return false;
        }
        android.content.pm.PackageManager packageManager = this.mContext.getPackageManager();
        final android.content.Intent intent = new android.content.Intent("android.intent.action.MAIN");
        intent.addCategory("android.intent.category.HOME");
        java.util.List<android.content.pm.ResolveInfo> listQueryIntentActivities = packageManager.queryIntentActivities(intent, 65536);
        if (listQueryIntentActivities.size() < 2) {
            return false;
        }
        try {
            packageManager.clearPackagePreferredActivities(listQueryIntentActivities.get(0).activityInfo.packageName);
        } catch (java.lang.Exception unused) {
        }
        intent.addFlags(270533632);
        intent.putExtra("android.intent.extra.ROLE_NAME", "android.app.role.HOME");
        com.cvte.server.utils.LLog.i("CvteHomeManager", "Multi-home detected " + listQueryIntentActivities.size());
        android.app.role.RoleManager roleManager = (android.app.role.RoleManager) this.mContext.getSystemService(android.app.role.RoleManager.class);
        final android.os.UserHandle userHandle = android.os.UserHandle.CURRENT;
        roleManager.clearRoleHoldersAsUser("android.app.role.HOME", 0, userHandle, new java.util.concurrent.Executor() { // from class: com.cvte.server.manager.CvteHomeManager$$ExternalSyntheticLambda0
            @Override // java.util.concurrent.Executor
            public final void execute(java.lang.Runnable runnable) {
                runnable.run();
            }
        }, new java.util.function.Consumer() { // from class: com.cvte.server.manager.CvteHomeManager$$ExternalSyntheticLambda1
            @Override // java.util.function.Consumer
            public final void accept(java.lang.Object obj) {
                this.f$0.lambda$checkNeedHomeChooseActivity$0(userHandle, intent, (java.lang.Boolean) obj);
            }
        });
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$checkNeedHomeChooseActivity$0(android.os.UserHandle userHandle, android.content.Intent intent, java.lang.Boolean bool) {
        if (bool.booleanValue()) {
            com.cvte.server.utils.LLog.i("CvteHomeManager", "Cleared home role holders for user " + userHandle);
            this.mContext.startActivityAsUser(intent, userHandle);
        }
    }

    public void backToHome() {
        int componentEnabledSetting;
        android.content.pm.PackageManager packageManager = this.mContext.getPackageManager();
        android.app.ActivityManager activityManager = (android.app.ActivityManager) this.mContext.getSystemService("activity");
        java.lang.String str = android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK);
        boolean zIsTv = isTv(str);
        boolean zIsHome = isHome();
        boolean zIsHomeClass = isHomeClass();
        boolean zEquals = str.equals(PKG_MIRACAST_NAME);
        com.cvte.server.utils.LLog.d("CvteHomeManager", "currentPackageName = " + str);
        if (zIsHome && CVT_EN_DTMB_REGION && !zIsHomeClass) {
            this.mContext.startActivity(getRealHomeIntent());
        }
        if (zIsTv || zIsHome || CVT_EN_YOUTUBE_CERT_CONFIG) {
            com.cvte.server.utils.LLog.d("CvteHomeManager", "not to go home!");
            return;
        }
        try {
            componentEnabledSetting = packageManager.getComponentEnabledSetting(new android.content.ComponentName(CVT_FTI_ACTIVITY_PKG, CVT_FTI_ACTIVITY_CLASS));
        } catch (java.lang.Exception unused) {
            com.cvte.server.utils.LLog.d("CvteHomeManager", "no package fti");
            componentEnabledSetting = -1;
        }
        com.cvte.server.utils.LLog.d("CvteHomeManager", "backToHome ftiCompState" + componentEnabledSetting);
        if (!CVT_EN_TVPROVISION || componentEnabledSetting == 2 || componentEnabledSetting == 3) {
            this.mContext.startActivity(getRealHomeIntent());
        }
        if (zEquals) {
            return;
        }
        killApp(activityManager, str);
    }

    private void killApp(android.app.ActivityManager activityManager, java.lang.String str) {
        try {
            activityManager.forceStopPackage(str);
        } catch (java.lang.Exception unused) {
            com.cvte.server.utils.LLog.e("CvteHomeManager", " fail to forceStopPackage ");
        }
    }

    private boolean isTv(java.lang.String str) {
        return PKG_LIVETV_NAME.equals(str) && !android.os.SystemProperties.get("persist.sys.current.class").equals(CVT_PVR_ACTIVITY_CLASS);
    }

    private boolean isTvView(java.lang.String str) {
        return PKG_TV_VIEW_NAME.equals(str) && !android.os.SystemProperties.get("persist.sys.current.class").equals(CVT_PVR_ACTIVITY_CLASS);
    }

    private class CvteBootMode {
        private static final int ID_TV_STATUS_ANDROID = 2;
        private static final int ID_TV_STATUS_MEMORY = 3;
        private static final int ID_TV_STATUS_TV = 1;

        private CvteBootMode() {
        }
    }
}
