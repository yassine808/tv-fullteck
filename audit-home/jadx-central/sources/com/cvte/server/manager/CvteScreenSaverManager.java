package com.cvte.server.manager;

/* JADX INFO: loaded from: classes.dex */
public class CvteScreenSaverManager extends com.cvte.server.manager.BaseManager {
    private static final java.lang.String PICTORIAL_CLASS_START_NAME = "com.cvte.screensaver.service.ScreenSaverService";
    private static final java.lang.String PICTORIAL_PACKAGE_NAME = "com.cvte.tv.pictorial";
    private static final java.lang.String PICTORIAL_PROPERTY_NAME = "persist.sys.screen.saver";
    private static final java.lang.String PICTORIAL_STOP_ACTION = "com.cvte.tv.pictorial.action_exit_saver";
    private static final java.lang.String SETTING_SYSTEM_SCREEN_SAVER_TIME = "screen_saver_time";
    static final int USER_ACTIVITY_SCREEN_BRIGHT = 1;
    static final int USER_ACTIVITY_SCREEN_DIM = 2;
    private static android.content.Context mContext;
    private final java.lang.String TAG = "CvteScreenSaverManager";
    private static final java.lang.String PICTORIAL_HIDE = "0";
    private static final java.lang.String CVT_DEF_SCREEN_SAVER_TIME = android.os.SystemProperties.get("ro.CVT_DEF_SCREEN_SAVER_TIME", PICTORIAL_HIDE);
    private static final java.lang.String PICTORIAL_SHOW = "1";
    private static final boolean CVT_EN_SCREEN_SAVER = android.os.SystemProperties.get("ro.CVT_EN_SCREEN_SAVER", PICTORIAL_HIDE).equals(PICTORIAL_SHOW);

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

    public CvteScreenSaverManager(android.content.Context context) {
        mContext = context;
    }

    public int getScreenSaverTime() {
        java.lang.String string = android.provider.Settings.System.getString(mContext.getContentResolver(), SETTING_SYSTEM_SCREEN_SAVER_TIME);
        if (string == null || "".equals(string)) {
            return java.lang.Integer.parseInt(CVT_DEF_SCREEN_SAVER_TIME);
        }
        return java.lang.Integer.parseInt(string);
    }

    public long getScreenOffTimeoutTime(java.lang.Object... objArr) {
        if (!CVT_EN_SCREEN_SAVER) {
            return ((java.lang.Long) objArr[0]).longValue();
        }
        int screenSaverTime = getScreenSaverTime();
        return screenSaverTime == 0 ? Integer.MAX_VALUE : screenSaverTime * 1000;
    }

    public int getUserActivitySummary() {
        if (!CVT_EN_SCREEN_SAVER) {
            return USER_ACTIVITY_SCREEN_DIM;
        }
        if (getScreenSaverTime() != 0) {
            return USER_ACTIVITY_SCREEN_BRIGHT;
        }
        return 0;
    }

    public boolean isSaverShow() {
        return android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_APK, "null").equals(PICTORIAL_PACKAGE_NAME);
    }

    public void calculateShowSaver() {
        if (!CVT_EN_SCREEN_SAVER || getScreenSaverTime() == 0 || isSaverShow()) {
            return;
        }
        showSaver();
    }

    public void showSaver() {
        new java.lang.Thread(new java.lang.Runnable() { // from class: com.cvte.server.manager.CvteScreenSaverManager.1
            @Override // java.lang.Runnable
            public void run() {
                try {
                    com.cvte.server.utils.LLog.d("CvteScreenSaverManager", "cvte start screen saver");
                    android.content.Intent intent = new android.content.Intent();
                    intent.setComponent(new android.content.ComponentName(com.cvte.server.manager.CvteScreenSaverManager.PICTORIAL_PACKAGE_NAME, com.cvte.server.manager.CvteScreenSaverManager.PICTORIAL_CLASS_START_NAME));
                    com.cvte.server.manager.CvteScreenSaverManager.mContext.startForegroundService(intent);
                    android.os.SystemProperties.set(com.cvte.server.manager.CvteScreenSaverManager.PICTORIAL_PROPERTY_NAME, com.cvte.server.manager.CvteScreenSaverManager.PICTORIAL_SHOW);
                } catch (java.lang.Exception e) {
                    e.printStackTrace();
                }
            }
        }).start();
    }

    public boolean stopScreenSaver() {
        if (!CVT_EN_SCREEN_SAVER || mContext == null || !isSaverShow()) {
            return false;
        }
        new java.lang.Thread(new java.lang.Runnable() { // from class: com.cvte.server.manager.CvteScreenSaverManager.2
            @Override // java.lang.Runnable
            public void run() {
                try {
                    com.cvte.server.utils.LLog.d("CvteScreenSaverManager", "cvte stop screen saver");
                    com.cvte.server.manager.CvteScreenSaverManager.mContext.sendBroadcastAsUser(new android.content.Intent(com.cvte.server.manager.CvteScreenSaverManager.PICTORIAL_STOP_ACTION), android.os.UserHandle.CURRENT);
                    android.os.SystemProperties.set(com.cvte.server.manager.CvteScreenSaverManager.PICTORIAL_PROPERTY_NAME, com.cvte.server.manager.CvteScreenSaverManager.PICTORIAL_HIDE);
                } catch (java.lang.Exception e) {
                    e.printStackTrace();
                }
            }
        }).start();
        return true;
    }
}
