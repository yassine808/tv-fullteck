package com.cvte.server.manager;

/* JADX INFO: loaded from: classes.dex */
public class ProcessManagerService implements com.cvte.server.ICtvGetDataDefine, com.cvte.server.IEventNotify {
    private static final android.util.ArrayMap<java.lang.Integer, java.lang.Class<? extends com.cvte.server.manager.BaseManager>> CACHE_CLASS;
    private android.content.Context mContext;
    private com.cvte.server.CtvManagerService mCtvManagerService;
    private final java.lang.String TAG = "ProcessManager";
    private final android.util.ArrayMap<java.lang.String, java.lang.Object> instantMap = new android.util.ArrayMap<>();
    private final android.util.ArrayMap<java.lang.String, java.lang.reflect.Method> methodMap = new android.util.ArrayMap<>();

    static {
        android.util.ArrayMap<java.lang.Integer, java.lang.Class<? extends com.cvte.server.manager.BaseManager>> arrayMap = new android.util.ArrayMap<>();
        CACHE_CLASS = arrayMap;
        arrayMap.put(11, com.cvte.server.manager.CvteHomeManager.class);
        arrayMap.put(12, com.cvte.server.manager.CvteScreenSaverManager.class);
        arrayMap.put(13, com.cvte.server.manager.CvteHotkeyManager.class);
        arrayMap.put(14, com.cvte.server.manager.CvteBlackWhiteListManager.class);
        arrayMap.put(18, com.cvte.server.manager.CvteToastManager.class);
    }

    public ProcessManagerService(android.content.Context context, com.cvte.server.CtvManagerService ctvManagerService) {
        this.mContext = context;
        this.mCtvManagerService = ctvManagerService;
        initCacheClass();
    }

    private void initCacheClass() {
        com.cvte.server.provider.xml.Config systemConfig = this.mCtvManagerService.getConfigProvider().getSystemConfig();
        if (systemConfig == null) {
            return;
        }
        for (com.cvte.server.provider.xml.Item item : systemConfig.getItems()) {
            if ("gms_manager".equals(item.getAttributeValue(com.cvte.server.provider.xml.XmlBase.ATTR_ITEM_NAME, "")) && item.getBooleanAttributeValue("enable", false)) {
                com.cvte.server.utils.LLog.d("ProcessManager", "CvteGmsManager can work");
                CACHE_CLASS.put(17, com.cvte.server.manager.CvteGmsManager.class);
            }
        }
    }

    public java.lang.Object call(int i, java.lang.String str, java.lang.Object... objArr) {
        return executeMethod(i, str, objArr);
    }

    public java.lang.Object callBundle(int i, java.lang.String str, android.os.Bundle bundle) {
        if (bundle != null && bundle.size() != 0) {
            java.lang.Object[] objArr = new java.lang.Object[bundle.size()];
            for (int i2 = 0; i2 < bundle.size(); i2++) {
                objArr[i2] = bundle.get("arg" + i2);
            }
            return executeMethod(i, str, objArr);
        }
        return executeMethod(i, str, new java.lang.Object[0]);
    }

    public java.lang.Object executeMethod(int i, java.lang.String str, java.lang.Object... objArr) {
        java.lang.reflect.Method declaredMethod;
        java.lang.Object objNewInstance;
        java.lang.Object objInvoke;
        try {
            android.util.ArrayMap<java.lang.Integer, java.lang.Class<? extends com.cvte.server.manager.BaseManager>> arrayMap = CACHE_CLASS;
            java.lang.Class<? extends com.cvte.server.manager.BaseManager> cls = arrayMap.get(java.lang.Integer.valueOf(i));
            if (cls == null) {
                com.cvte.server.utils.LLog.w("ProcessManager", "what#" + i + " not find class.");
                return null;
            }
            synchronized (this.methodMap) {
                try {
                    declaredMethod = this.methodMap.get(i + "#" + str);
                    if (declaredMethod == null) {
                        if (objArr == null || objArr.length == 0) {
                            java.lang.Class[] clsArr = new java.lang.Class[0];
                            declaredMethod = cls.getDeclaredMethod(str, null);
                        } else {
                            declaredMethod = cls.getDeclaredMethod(str, java.lang.Object[].class);
                        }
                        this.methodMap.put(i + "#" + str, declaredMethod);
                    }
                } catch (java.lang.Throwable th) {
                    throw th;
                }
            }
            synchronized (this.instantMap) {
                try {
                    objNewInstance = this.instantMap.get(arrayMap.get(java.lang.Integer.valueOf(i)).getName());
                    if (objNewInstance == null) {
                        objNewInstance = cls.getConstructor(android.content.Context.class).newInstance(this.mContext);
                        this.instantMap.put(arrayMap.get(java.lang.Integer.valueOf(i)).getName(), objNewInstance);
                    }
                } catch (java.lang.Throwable th2) {
                    throw th2;
                }
            }
            if (objArr == null || objArr.length == 0) {
                objInvoke = declaredMethod.invoke(objNewInstance, null);
            } else {
                objInvoke = declaredMethod.invoke(objNewInstance, objArr);
            }
            return objInvoke;
        } catch (java.lang.IllegalAccessException e) {
            e.printStackTrace();
            return null;
        } catch (java.lang.InstantiationException e2) {
            e2.printStackTrace();
            return null;
        } catch (java.lang.NoSuchMethodException e3) {
            e3.printStackTrace();
            return null;
        } catch (java.lang.reflect.InvocationTargetException e4) {
            e4.printStackTrace();
            return null;
        }
    }

    @Override // com.cvte.server.IEventNotify
    public void onBootPhase(int i) {
        com.cvte.server.manager.BaseManager baseManager;
        for (java.lang.Class<? extends com.cvte.server.manager.BaseManager> cls : CACHE_CLASS.values()) {
            synchronized (this.instantMap) {
                baseManager = (com.cvte.server.manager.BaseManager) this.instantMap.get(cls.getName());
                if (baseManager == null) {
                    try {
                        com.cvte.server.manager.BaseManager baseManagerNewInstance = cls.getConstructor(android.content.Context.class).newInstance(this.mContext);
                        try {
                            this.instantMap.put(cls.getName(), baseManagerNewInstance);
                        } catch (java.lang.Exception unused) {
                        }
                        baseManager = baseManagerNewInstance;
                    } catch (java.lang.Exception unused2) {
                    }
                }
            }
            if (baseManager != null) {
                baseManager.onBootPhase(i);
            }
        }
    }

    @Override // com.cvte.server.IEventNotify
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        com.cvte.server.manager.BaseManager baseManager;
        for (java.lang.Class<? extends com.cvte.server.manager.BaseManager> cls : CACHE_CLASS.values()) {
            synchronized (this.instantMap) {
                baseManager = (com.cvte.server.manager.BaseManager) this.instantMap.get(cls.getName());
                if (baseManager == null) {
                    try {
                        com.cvte.server.manager.BaseManager baseManagerNewInstance = cls.getConstructor(android.content.Context.class).newInstance(this.mContext);
                        try {
                            this.instantMap.put(cls.getName(), baseManagerNewInstance);
                        } catch (java.lang.Exception unused) {
                        }
                        baseManager = baseManagerNewInstance;
                    } catch (java.lang.Exception unused2) {
                    }
                }
            }
            if (baseManager != null) {
                baseManager.reportEvent(i, iBinder, bundle);
            }
        }
    }
}
