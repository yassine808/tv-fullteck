package com.cvte.server.utils;

/* JADX INFO: loaded from: classes.dex */
public class LedControl {
    private static final java.lang.String TAG = "LedControl";
    private com.cvte.server.CtvManagerService mCtvManagerService;
    private java.lang.String mPath;
    private static final java.lang.String IR_DEVICE_NAME = android.os.SystemProperties.get("ro.ir.device.name", "MStar Smart TV IR Receiver");
    private static com.cvte.server.utils.LedControl INSTANCE = new com.cvte.server.utils.LedControl();
    private static final boolean CVT_EN_IR_LED_FLICKER = android.os.SystemProperties.get("ro.CVT_EN_IR_LED_FLICKER", "1").equals("1");
    private static final java.lang.String CVT_DEF_PLATFORM = android.os.SystemProperties.get("ro.CVT_DEF_PLATFORM", "");
    private static final java.lang.String PLATFORM = android.os.SystemProperties.get("persist.vendor.platform", "aml");
    private static final boolean CVT_EN_IR_LED_BLINK = android.os.SystemProperties.get("ro.CVT_EN_IR_LED_BLINK", "1").equals("1");
    private static final java.lang.String MODEL = android.os.SystemProperties.get("ro.product.model", "");
    private int mRedValue = -1;
    private int mGreenValue = -1;
    private boolean mInitialization = false;
    private int mLastLedStatus = -1;
    private com.cvte.server.utils.LedControl.WriteLedStatus mWriteLedStatus = new com.cvte.server.utils.LedControl.WriteLedStatus();
    private long mLastSetLedTime = 0;
    private java.util.concurrent.ExecutorService cachedThreadPool = java.util.concurrent.Executors.newCachedThreadPool();

    private LedControl() {
    }

    public void setCtvManagerService(com.cvte.server.CtvManagerService ctvManagerService) {
        this.mCtvManagerService = ctvManagerService;
    }

    public static com.cvte.server.utils.LedControl getInstance() {
        return INSTANCE;
    }

    public void keyEvent(android.view.KeyEvent keyEvent) {
        java.lang.String str = PLATFORM;
        if (!str.equals("hisi")) {
            init();
            if (!this.mInitialization) {
                com.cvte.server.utils.LLog.w(TAG, "initialization failed.");
                return;
            }
        }
        java.lang.String str2 = CVT_DEF_PLATFORM;
        if (("T950S".equals(str2) || "T972".equals(str2)) && !CVT_EN_IR_LED_FLICKER) {
            return;
        }
        java.lang.String str3 = MODEL;
        if (("MT9256_AN14".equals(str3) || str.equals("hisi")) && !CVT_EN_IR_LED_BLINK) {
            return;
        }
        if (!"MT9633".equals(str3) || CVT_EN_IR_LED_FLICKER) {
            if (keyEvent.getDevice() == null || IR_DEVICE_NAME.equals(keyEvent.getDevice().getName())) {
                if (keyEvent.getAction() != 0 || keyEvent.getRepeatCount() <= 2) {
                    if (keyEvent.getAction() == 0) {
                        blinkLed();
                    }
                } else if (java.lang.System.currentTimeMillis() - this.mLastSetLedTime > 300) {
                    this.mLastSetLedTime = java.lang.System.currentTimeMillis();
                    blinkLed();
                }
            }
        }
    }

    private class WriteLedStatus implements java.lang.Runnable {
        private WriteLedStatus() {
        }

        @Override // java.lang.Runnable
        public void run() {
            try {
                if (com.cvte.server.utils.LedControl.PLATFORM.equals("hisi")) {
                    com.cvte.server.utils.LedControl.this.hisiRedLight();
                    java.lang.Thread.sleep(100L);
                    com.cvte.server.utils.LedControl.this.hisiGreenLight();
                } else {
                    com.cvte.server.utils.LedControl.this.redLight();
                    java.lang.Thread.sleep(100L);
                    com.cvte.server.utils.LedControl.this.greenLight();
                }
                java.lang.Thread.sleep(100L);
            } catch (java.lang.InterruptedException e) {
                e.printStackTrace();
            }
        }
    }

    public void blinkLed() {
        com.cvte.server.utils.LedControl.WriteLedStatus writeLedStatus = this.mWriteLedStatus;
        if (writeLedStatus != null) {
            this.cachedThreadPool.execute(writeLedStatus);
        }
    }

    public boolean redLight() {
        init();
        if (this.mInitialization) {
            return com.cvte.os.CtvNativeManager.writeFile(this.mPath, java.lang.String.valueOf(this.mRedValue)) == 0;
        }
        com.cvte.server.utils.LLog.w(TAG, "initialization failed.");
        return false;
    }

    public boolean greenLight() {
        init();
        if (this.mInitialization) {
            return com.cvte.os.CtvNativeManager.writeFile(this.mPath, java.lang.String.valueOf(this.mGreenValue)) == 0;
        }
        com.cvte.server.utils.LLog.w(TAG, "initialization failed.");
        return false;
    }

    public void hisiRedLight() {
        runtimeExec("echo write 18 1 1 > /proc/msp/gpio");
    }

    public void hisiGreenLight() {
        runtimeExec("echo write 18 1 0 > /proc/msp/gpio");
    }

    public boolean runtimeExec(java.lang.String str) {
        try {
            java.lang.Process processExec = java.lang.Runtime.getRuntime().exec(new java.lang.String[]{"sh", "-c", str});
            if (processExec == null) {
                return true;
            }
            processExec.waitFor();
            processExec.destroy();
            return true;
        } catch (java.io.IOException e) {
            e.printStackTrace();
            return true;
        } catch (java.lang.InterruptedException e2) {
            e2.printStackTrace();
            return true;
        }
    }

    private synchronized void init() {
        if (this.mInitialization) {
            return;
        }
        com.cvte.server.provider.xml.Config systemConfig = this.mCtvManagerService.getConfigProvider().getSystemConfig();
        if (systemConfig == null) {
            return;
        }
        for (com.cvte.server.provider.xml.Item item : systemConfig.getItems()) {
            if ("led_ctrl".equals(item.getAttributeValue(com.cvte.server.provider.xml.XmlBase.ATTR_ITEM_NAME, ""))) {
                this.mRedValue = item.getIntAttributeValue("red", -1);
                this.mGreenValue = item.getIntAttributeValue("green", -1);
                java.lang.String attributeValue = item.getAttributeValue("path", "");
                this.mPath = attributeValue;
                if (-1 != this.mRedValue && -1 != this.mGreenValue && !com.cvte.server.utils.TextUtils.isEmpty(attributeValue)) {
                    this.mInitialization = true;
                    return;
                }
            }
        }
    }
}
