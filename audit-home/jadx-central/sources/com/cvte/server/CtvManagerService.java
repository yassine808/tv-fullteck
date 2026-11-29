package com.cvte.server;

/* JADX INFO: loaded from: classes.dex */
public class CtvManagerService extends com.android.server.SystemService {
    private static final java.lang.String TAG = "CtvManagerService";
    private com.cvte.server.CtvManagerService.BinderProxy mBinderProxy;
    private com.cvte.server.provider.ConfigProvider mConfigProvider;
    private com.cvte.server.performance.CtvPerformanceService mCtvPerformanceService;
    private android.os.Handler mHandler;
    private android.os.Looper mLooper;
    private com.cvte.server.manager.ProcessManagerService mProcessManager;

    public CtvManagerService(android.content.Context context) {
        super(context);
        this.mBinderProxy = new com.cvte.server.CtvManagerService.BinderProxy();
        android.os.HandlerThread handlerThread = new android.os.HandlerThread("cvte_manager");
        handlerThread.start();
        this.mLooper = handlerThread.getLooper();
        this.mHandler = new android.os.Handler(this.mLooper);
        this.mConfigProvider = new com.cvte.server.provider.ConfigProvider();
        this.mCtvPerformanceService = new com.cvte.server.performance.CtvPerformanceService(context, this.mLooper);
        this.mProcessManager = new com.cvte.server.manager.ProcessManagerService(context, this);
        com.cvte.server.utils.LedControl.getInstance().setCtvManagerService(this);
    }

    public com.cvte.server.provider.ConfigProvider getConfigProvider() {
        return this.mConfigProvider;
    }

    public com.cvte.server.performance.CtvPerformanceService getCtvPerformanceService() {
        return this.mCtvPerformanceService;
    }

    public void onStart() {
        com.cvte.server.utils.LLog.i(TAG, "--onStart--");
        publishBinderService("ctv.central.control", this.mBinderProxy);
        com.android.server.LocalServices.addService(com.cvte.os.CtvManagerInternal.class, new com.cvte.server.CtvManagerService.DataManagerImpl());
    }

    private class DataManagerImpl extends com.cvte.os.CtvManagerInternal {
        private DataManagerImpl() {
        }

        public java.lang.Object getData(int i, java.lang.String... strArr) {
            java.lang.Object data = com.cvte.server.CtvManagerService.this.mConfigProvider.getData(i, strArr);
            return data == null ? com.cvte.server.CtvManagerService.this.mCtvPerformanceService.getData(i, strArr) : data;
        }

        public void refreshScenes() {
            com.cvte.server.CtvManagerService.this.mCtvPerformanceService.refreshScenes();
        }

        public void refreshScenesNow() {
            com.cvte.server.CtvManagerService.this.mCtvPerformanceService.refreshScenesNow();
        }

        public void acquireSceneLock(android.os.IBinder iBinder, java.lang.String str, java.lang.String str2, java.lang.String str3, java.lang.String str4, long j) {
            com.cvte.server.CtvManagerService.this.mCtvPerformanceService.acquireSceneLock(iBinder, str, str2, str3, str4, j);
        }

        public void releaseSceneLock(android.os.IBinder iBinder) {
            com.cvte.server.CtvManagerService.this.mCtvPerformanceService.releaseSceneLock(iBinder);
        }

        public java.lang.Object call(int i, java.lang.String str, java.lang.Object... objArr) {
            return com.cvte.server.CtvManagerService.this.mProcessManager.call(i, str, objArr);
        }

        public java.util.List<java.lang.String> getBlackWhiteList(java.lang.String str) {
            return com.cvte.server.CtvManagerService.this.getBlackWhiteList(str);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    class BinderProxy extends com.cvte.os.ICtvManager.Stub {
        private BinderProxy() {
        }

        /* JADX WARN: Multi-variable type inference failed */
        public void onShellCommand(java.io.FileDescriptor fileDescriptor, java.io.FileDescriptor fileDescriptor2, java.io.FileDescriptor fileDescriptor3, java.lang.String[] strArr, android.os.ShellCallback shellCallback, android.os.ResultReceiver resultReceiver) throws android.os.RemoteException {
            new com.cvte.server.SimpleShellCommand(com.cvte.server.CtvManagerService.this).exec(this, fileDescriptor, fileDescriptor2, fileDescriptor3, strArr, shellCallback, resultReceiver);
        }

        public void dump(java.io.FileDescriptor fileDescriptor, java.lang.String[] strArr) {
            super.dump(fileDescriptor, strArr);
        }

        public java.util.List<java.lang.String> getBlackWhiteList(java.lang.String str) throws android.os.RemoteException {
            return com.cvte.server.CtvManagerService.this.getBlackWhiteList(str);
        }

        public void reportEvent(final int i, final android.os.IBinder iBinder, final android.os.Bundle bundle) throws android.os.RemoteException {
            com.cvte.server.CtvManagerService.this.mHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.CtvManagerService$BinderProxy$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$reportEvent$0(i, iBinder, bundle);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$reportEvent$0(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
            if (com.cvte.server.CtvManagerService.this.mCtvPerformanceService != null) {
                com.cvte.server.CtvManagerService.this.mCtvPerformanceService.reportEvent(i, iBinder, bundle);
            }
            if (com.cvte.server.CtvManagerService.this.mProcessManager != null) {
                com.cvte.server.CtvManagerService.this.mProcessManager.reportEvent(i, iBinder, bundle);
            }
        }

        public android.os.Bundle callBundle(int i, java.lang.String str, android.os.Bundle bundle) throws android.os.RemoteException {
            com.cvte.server.utils.LLog.v(com.cvte.server.CtvManagerService.TAG, "callMethod   start");
            java.lang.Object objCallBundle = com.cvte.server.CtvManagerService.this.mProcessManager.callBundle(i, str, bundle);
            com.cvte.server.utils.LLog.v(com.cvte.server.CtvManagerService.TAG, "objobj   start" + objCallBundle);
            android.os.Bundle bundle2 = new android.os.Bundle();
            if (objCallBundle instanceof java.lang.Boolean) {
                bundle2.putBoolean("extra.METHOD_RETURN", ((java.lang.Boolean) objCallBundle).booleanValue());
            } else if (objCallBundle instanceof java.lang.String) {
                bundle2.putString("extra.METHOD_RETURN", (java.lang.String) objCallBundle);
            } else if (objCallBundle instanceof java.lang.Integer) {
                bundle2.putInt("extra.METHOD_RETURN", ((java.lang.Integer) objCallBundle).intValue());
            }
            return bundle2;
        }

        public void registerTaskCallback(int[] iArr, com.cvte.os.ICtvTaskCallback iCtvTaskCallback) throws android.os.RemoteException {
            com.cvte.server.CtvTaskCallbackManager.registerCallback(iArr, iCtvTaskCallback);
        }

        public void unRegisterTaskCallback(com.cvte.os.ICtvTaskCallback iCtvTaskCallback) throws android.os.RemoteException {
            com.cvte.server.CtvTaskCallbackManager.unRegisterCallback(iCtvTaskCallback);
        }
    }

    public void onBootPhase(int i) {
        com.cvte.server.utils.LLog.v(TAG, "onBootPhase phase : " + i);
        com.cvte.server.performance.CtvPerformanceService ctvPerformanceService = this.mCtvPerformanceService;
        if (ctvPerformanceService != null) {
            ctvPerformanceService.onBootPhase(i);
        }
        com.cvte.server.manager.ProcessManagerService processManagerService = this.mProcessManager;
        if (processManagerService != null) {
            processManagerService.onBootPhase(i);
        }
    }

    private boolean isSystemApp(java.lang.String str) {
        try {
            android.content.pm.ApplicationInfo applicationInfo = getContext().getPackageManager().getApplicationInfo(str, 131072);
            return (applicationInfo == null || (applicationInfo.flags & 129) == 0) ? false : true;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            e.printStackTrace();
            return false;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public java.util.List<java.lang.String> getBlackWhiteList(java.lang.String str) {
        return com.cvte.server.utils.BlackWhiteListAlways.getInstance().addBlackWhiteListAlways(this.mConfigProvider.getBlackWhiteList(str), str);
    }
}
