package com.cvte.server.manager;

/* JADX INFO: loaded from: classes.dex */
public class CvteGmsManager extends com.cvte.server.manager.BaseManager implements com.cvte.server.ICtvGetDataDefine {
    private static final long DELAY_TIME = 30000;
    private static final java.lang.String KEY_CLS = "cls";
    private static final java.lang.String KEY_EVENT = "event";
    private static final java.lang.String KEY_PKG = "pkg";
    private static final int MSG_FORCE_STOP_GMS = 111;
    private static final int MSG_SET_ALLOW_START_AND_FORCE_STOP_DELAY = 111;
    private static final int MSG_SET_ALLOW_START_BY_KEY_EVENT = 103;
    private static final int MSG_SET_ALLOW_START_BY_PROCESS = 102;
    private static final int MSG_SET_ALLOW_START_BY_STACK = 101;
    private android.app.ActivityManager mAm;
    private android.content.Context mContext;
    private boolean mIsAllowStart;
    private android.os.Looper mLooper;
    private java.util.List<java.lang.String> mRestrictedPkgList;
    private final java.lang.String TAG = "CvteGmsManager";
    private android.os.Handler mHandler = new com.cvte.server.manager.CvteGmsManager.ProcessHandler(com.cvte.server.utils.AsyncHandler.getThreadLooper("async_gms"));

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

    public CvteGmsManager(android.content.Context context) {
        this.mContext = context;
        java.util.ArrayList arrayList = new java.util.ArrayList();
        this.mRestrictedPkgList = arrayList;
        arrayList.add("com.google.android.gms");
        this.mRestrictedPkgList.add("com.google.android.gsf");
        this.mRestrictedPkgList.add("com.google.android.googlequicksearchbox");
        this.mRestrictedPkgList.add("com.android.vending");
    }

    public void setAllowStartByKeyEvent(java.lang.Object... objArr) {
        android.view.KeyEvent keyEvent = (android.view.KeyEvent) objArr[0];
        this.mHandler.removeMessages(MSG_SET_ALLOW_START_BY_KEY_EVENT);
        android.os.Message messageObtain = android.os.Message.obtain();
        android.os.Bundle bundle = new android.os.Bundle();
        bundle.putParcelable(KEY_EVENT, keyEvent);
        messageObtain.setData(bundle);
        messageObtain.what = MSG_SET_ALLOW_START_BY_KEY_EVENT;
        this.mHandler.sendMessage(messageObtain);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void handleAllowStartByKeyEvent(android.os.Message message) {
        android.view.KeyEvent keyEvent = (android.view.KeyEvent) message.getData().getParcelable(KEY_EVENT);
        com.cvte.server.utils.LLog.d("CvteGmsManager", "handleAllowStartByKeyEvent event=" + keyEvent + " this=" + this);
        if (keyEvent.getAction() == 0) {
            setAllowStartFlag(true, message.what);
            this.mHandler.removeMessages(111);
            this.mHandler.sendEmptyMessageDelayed(111, DELAY_TIME);
        }
    }

    public void setAllowStartByProcess(java.lang.Object... objArr) {
        java.lang.String str = (java.lang.String) objArr[0];
        this.mHandler.removeMessages(MSG_SET_ALLOW_START_BY_PROCESS);
        android.os.Message messageObtain = android.os.Message.obtain();
        android.os.Bundle bundle = new android.os.Bundle();
        bundle.putString(KEY_PKG, str);
        messageObtain.setData(bundle);
        messageObtain.what = MSG_SET_ALLOW_START_BY_PROCESS;
        this.mHandler.sendMessage(messageObtain);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void handleAllowStartByProcess(android.os.Message message) {
        java.lang.String string = message.getData().getString(KEY_PKG);
        com.cvte.server.utils.LLog.d("CvteGmsManager", "handleAllowStartByProcess pkgName=" + string + " this=" + this);
        if ("com.google.android.katniss".equals(string)) {
            setAllowStartFlag(true, message.what);
        }
    }

    public void setAllowStartByStack(java.lang.Object... objArr) {
        java.lang.String str = (java.lang.String) objArr[0];
        java.lang.String str2 = (java.lang.String) objArr[1];
        this.mHandler.removeMessages(MSG_SET_ALLOW_START_BY_STACK);
        android.os.Message messageObtain = android.os.Message.obtain();
        android.os.Bundle bundle = new android.os.Bundle();
        bundle.putString(KEY_PKG, str);
        bundle.putString(KEY_CLS, str2);
        messageObtain.setData(bundle);
        messageObtain.what = MSG_SET_ALLOW_START_BY_STACK;
        this.mHandler.sendMessage(messageObtain);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void handleAllowStartByStack(android.os.Message message) {
        android.os.Bundle data = message.getData();
        java.lang.String string = data.getString(KEY_PKG);
        java.lang.String string2 = data.getString(KEY_CLS);
        com.cvte.server.utils.LLog.d("CvteGmsManager", "handleAllowStartByStack pkgName=" + string + " clsName=" + string2 + " this=" + this);
        if (android.text.TextUtils.isEmpty(string) && android.text.TextUtils.isEmpty(string2)) {
            return;
        }
        if (android.text.TextUtils.isEmpty(string)) {
            if ("com.google.android.apps.tvsearch.setup.AssistantSetupActivity".equals(string2)) {
                setAllowStartFlag(true, message.what);
                return;
            }
            return;
        }
        if (this.mRestrictedPkgList.contains(string)) {
            setAllowStartFlag(true, message.what);
            return;
        }
        if ("com.google.android.youtube.tv".equals(string)) {
            setAllowStartFlag(true, message.what);
            return;
        }
        if ("com.cvte.settings".equals(string)) {
            setAllowStartFlag(true, message.what);
            return;
        }
        if ("com.google.android.katniss".equals(string)) {
            setAllowStartFlag(true, message.what);
            return;
        }
        if ("com.google.android.apps.restore".equals(string)) {
            setAllowStartFlag(true, message.what);
        } else if (this.mIsAllowStart) {
            setAllowStartFlag(false, message.what);
            forceStopPackage();
        }
    }

    public boolean isAllowStart(java.lang.Object... objArr) {
        java.lang.String str = (java.lang.String) objArr[0];
        com.cvte.server.utils.LLog.d("CvteGmsManager", "isAllowStart processName=" + str + " mIsAllowStart=" + this.mIsAllowStart + " this=" + this);
        if (str.contains("com.google.android.gms") || str.contains("com.google.process") || str.contains("com.google.android.googlequicksearchbox") || str.contains("com.android.vending")) {
            return this.mIsAllowStart;
        }
        return true;
    }

    private void setAllowStartFlag(boolean z, int i) {
        com.cvte.server.utils.LLog.d("CvteGmsManager", "setAllowStartFlag isAllowStart=" + z + " what=" + i + " this=" + this);
        if (z) {
            this.mHandler.removeMessages(111);
        }
        setAllowStartFlag(z);
    }

    private void setAllowStartFlag(boolean z) {
        this.mIsAllowStart = z;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void handleSetAllowStartAndForceStop() {
        com.cvte.server.utils.LLog.d("CvteGmsManager", "handleSetAllowStartAndForceStop this=" + this);
        setAllowStartFlag(false);
        forceStopPackage();
    }

    private void forceStopPackage() {
        android.app.ActivityManager am = getAm();
        if (am == null) {
            com.cvte.server.utils.LLog.w("CvteGmsManager", "am null ");
            return;
        }
        for (java.lang.String str : this.mRestrictedPkgList) {
            com.cvte.server.utils.LLog.d("CvteGmsManager", "force Stop pkg=" + str);
            am.forceStopPackage(str);
        }
    }

    private android.app.ActivityManager getAm() {
        if (this.mAm == null) {
            android.content.Context context = this.mContext;
            if (context == null) {
                return null;
            }
            this.mAm = (android.app.ActivityManager) context.getSystemService("activity");
        }
        return this.mAm;
    }

    public boolean shouldKillPackageProcesses(java.lang.Object... objArr) {
        return (((java.lang.Boolean) objArr[0]).booleanValue() && "com.google.android.gms".equals((java.lang.String) objArr[1]) && ((java.lang.String) objArr[2]).contains("com.google.android.katniss")) ? false : true;
    }

    private class ProcessHandler extends android.os.Handler {
        public ProcessHandler(android.os.Looper looper) {
            super(looper);
        }

        @Override // android.os.Handler
        public void handleMessage(android.os.Message message) {
            int i = message.what;
            if (i != 111) {
                switch (i) {
                    case com.cvte.server.manager.CvteGmsManager.MSG_SET_ALLOW_START_BY_STACK /* 101 */:
                        com.cvte.server.manager.CvteGmsManager.this.handleAllowStartByStack(message);
                        break;
                    case com.cvte.server.manager.CvteGmsManager.MSG_SET_ALLOW_START_BY_PROCESS /* 102 */:
                        com.cvte.server.manager.CvteGmsManager.this.handleAllowStartByProcess(message);
                        break;
                    case com.cvte.server.manager.CvteGmsManager.MSG_SET_ALLOW_START_BY_KEY_EVENT /* 103 */:
                        com.cvte.server.manager.CvteGmsManager.this.handleAllowStartByKeyEvent(message);
                        break;
                }
            }
            com.cvte.server.manager.CvteGmsManager.this.handleSetAllowStartAndForceStop();
        }
    }
}
