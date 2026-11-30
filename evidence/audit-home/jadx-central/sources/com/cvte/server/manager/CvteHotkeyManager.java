package com.cvte.server.manager;

/* JADX INFO: loaded from: classes.dex */
public class CvteHotkeyManager extends com.cvte.server.manager.BaseManager {
    private static final java.lang.String CURR_FOCUS_PROP = "persist.sys.current.focus";
    private static final java.lang.Boolean CVT_EN_DOUBLE_VOICE;
    private static final java.lang.Boolean CVT_EN_GOOGLE_VOICE;
    private static final boolean CVT_EN_LAUNCH_HOME_SELECTOR;
    private static final java.lang.String CVT_MEDIA_VIDEO_CLASS = "com.cvte.tv.media.player.video.VideoActivity";
    private static final java.lang.String CVT_PROP_SOUND_OUT_DEVICE = "persist.cvte.sound.out.device";
    private static final int CVT_SOUND_OUT_HDMI_ARC = 262144;
    private static final int CVT_SOUND_OUT_SPDIF = 524288;
    private static final int CVT_SOUND_OUT_SPEAKER = 2;
    private static final java.lang.String DEF_DEVICE_TYPE_VIRTUAL = "Virtual";
    private static final java.lang.String GLOBAL_UI_PACKAGE = "com.cvte.tv.globalui";
    private static final java.lang.String GOOGLE_KATNISS_PACKAGE = "com.google.android.katniss";
    private static final java.lang.String PACKAGE_YOUTUBE = "com.google.android.youtube.tv";
    private static final java.lang.String PACKAGE_YOUTUBE_CERT = "dev.cobalt.coat";
    public static final java.lang.String PERSIST_SYS_HOTEL_MAX_VOLUME = "persist.sys.HOTEL_MAX_VOLUME";
    public static final java.lang.String PERSIST_SYS_HOTEL_STATUS = "persist.sys.HOTEL_STATUS";
    private static final java.lang.String PKG_LIVETV_NAME = "com.cvte.tv.setting";
    private static final java.lang.String PREV_FOCUS_PROP = "persist.sys.prev.focus";
    private static final java.lang.String PROPERTY_CURRENT_APK = "persist.sys.current.apk";
    private static final long SET_VOLUME_DELAY_TIME = 300;
    private static final java.lang.String TAG = "CvteHotkeyManager";
    private static final int VOLUME_INTERVAL;
    private static final int VOLUME_INTERVAL_TIME;
    private static final int WHAT_VOULME_KEYEVENT = 1000;
    private com.cvte.server.manager.AudioDeviceMonitor mAudioDeviceMonitor;
    private android.media.AudioManager mAudioManager;
    private android.content.Context mContext;
    private com.cvte.tv.hotkey.IHotkeyService mHotkeyService;
    private android.os.PowerManager mPowerManager;
    private static final java.lang.String DEF_DEVICE_TYPE_KEYPAD = android.os.SystemProperties.get("ro.keypad.device.name", "keypad");
    private static final boolean IS_KERNEL_AT = android.os.SystemProperties.get("ro.boot.AT_K", "0").equals("1");
    private static final boolean KEEP_MUTE_WHEN_VOLUME_DOWN = android.os.SystemProperties.get("ro.volumedown.keepmute.enable", "1").equals("1");
    private static final boolean CVT_EN_YOUTUBE_VOICE_SEARCH = android.os.SystemProperties.get("ro.CVT_EN_YOUTUBE_VOICE_SEARCH", "0").equals("1");
    private static final boolean CVT_EN_YOUTUBE_CERT_CONFIG = android.os.SystemProperties.get("ro.CVT_EN_YOUTUBE_CERT_CONFIG", "0").equals("1");
    private static final boolean CVT_EN_AUDIO_MASTER_MUTE = android.os.SystemProperties.get("ro.CVT_EN_AUDIO_MASTER_MUTE", "0").equals("1");
    private static final boolean CVT_EN_ONEKEY_TO_7KEY = android.os.SystemProperties.get("ro.cvte.onekey.to.7key", "0").equals("1");
    private static long lastCallTime = 0;
    private long mLastSetVolumeTime = 0;
    private java.util.concurrent.atomic.AtomicInteger mVolume = new java.util.concurrent.atomic.AtomicInteger(-1);
    private java.util.concurrent.atomic.AtomicInteger mMute = new java.util.concurrent.atomic.AtomicInteger(-1);
    private int mLastSetVolume = -1;
    private boolean isMonitorAudioDevice = false;
    private volatile java.lang.String mInputFocusPackageName = "";
    private android.util.ArraySet<java.lang.String> mKeyOptimize = new android.util.ArraySet<>();
    private android.util.ArraySet<java.lang.String> mGlobalUiWindowIds = new android.util.ArraySet<>();
    private android.util.SparseArray<java.lang.String> mDeviceNames = new android.util.SparseArray<>();
    private android.util.SparseArray<java.lang.String> mKatnissProcessArrays = new android.util.SparseArray<>();
    private int mKatnissProcessArraysSize = 0;
    private android.util.ArraySet<java.lang.String> mKatnissWindowIds = new android.util.ArraySet<>();
    private boolean mPausedMediaForKatniss = false;
    private android.content.ServiceConnection mConnect = new android.content.ServiceConnection() { // from class: com.cvte.server.manager.CvteHotkeyManager.1
        @Override // android.content.ServiceConnection
        public void onServiceConnected(android.content.ComponentName componentName, android.os.IBinder iBinder) {
            com.cvte.server.manager.CvteHotkeyManager.this.mHotkeyService = com.cvte.tv.hotkey.IHotkeyService.Stub.asInterface(iBinder);
            if (com.cvte.server.manager.CvteHotkeyManager.this.isFirstTimeBoot()) {
                android.os.SystemProperties.set("persist.sys.first_time", "0");
            }
        }

        @Override // android.content.ServiceConnection
        public void onServiceDisconnected(android.content.ComponentName componentName) {
            com.cvte.server.manager.CvteHotkeyManager.this.mHotkeyService = null;
        }
    };
    private java.lang.Runnable mRunnable = new java.lang.Runnable() { // from class: com.cvte.server.manager.CvteHotkeyManager.2
        @Override // java.lang.Runnable
        public void run() {
            if (android.os.SystemProperties.getBoolean("sys.start.gethome", false) || (!com.cvte.server.manager.CvteHotkeyManager.this.isFirstTimeBoot() && com.cvte.server.manager.CvteHotkeyManager.this.isTvInputConnected())) {
                android.os.SystemProperties.set("persist.sys.first_time", "0");
                android.os.Process.setThreadPriority(android.os.Process.myTid(), -10);
                com.cvte.server.manager.CvteHotkeyManager.this.bindService();
                if (com.cvte.server.utils.AsyncHandler.getHandler("async").hasCallbacks(com.cvte.server.manager.CvteHotkeyManager.this.mRunnable)) {
                    com.cvte.server.utils.AsyncHandler.getHandler("async").removeCallbacks(com.cvte.server.manager.CvteHotkeyManager.this.mRunnable);
                    return;
                }
                return;
            }
            com.cvte.server.utils.AsyncHandler.post(com.cvte.server.manager.CvteHotkeyManager.this.mRunnable, 1000L);
        }
    };
    private android.os.Handler mHandler = new com.cvte.server.manager.CvteHotkeyManager.KeyEventHandler(com.cvte.server.utils.AsyncHandler.getThreadLooper("async_keyevent"));

    @Override // com.cvte.server.manager.BaseManager
    public /* bridge */ /* synthetic */ java.lang.Object getData(int i, java.lang.String[] strArr) {
        return super.getData(i, strArr);
    }

    static {
        boolean z = true;
        VOLUME_INTERVAL = android.os.SystemProperties.getInt("persist.volume.interval", android.os.SystemProperties.get("ro.cvte.ddr", "unkown").equals("1G") ? CVT_SOUND_OUT_SPEAKER : 1);
        VOLUME_INTERVAL_TIME = android.os.SystemProperties.getInt("persist.volume.interval_time", 90);
        if (!android.os.SystemProperties.get("ro.CVT_EN_GOOGLE_VOICE", "0").equals("1") && !android.os.SystemProperties.get("ro.cvte.CVT_EN_GOOGLE_VOICE", "0").equals("1")) {
            z = false;
        }
        CVT_EN_GOOGLE_VOICE = java.lang.Boolean.valueOf(z);
        CVT_EN_DOUBLE_VOICE = java.lang.Boolean.valueOf(android.os.SystemProperties.get("ro.CVT_EN_DOUBLE_VOICE", "0").equals("1"));
        CVT_EN_LAUNCH_HOME_SELECTOR = android.os.SystemProperties.getBoolean("ro.CVT_EN_LAUNCH_HOME_SELECTOR", false);
    }

    private boolean isKeyOptimizeEnable() {
        boolean zContains;
        java.lang.String str = this.mInputFocusPackageName;
        if (com.cvte.server.utils.TextUtils.isEmpty(str)) {
            return false;
        }
        synchronized (this.mKeyOptimize) {
            try {
                if (this.mKeyOptimize.size() < 1) {
                    this.mKeyOptimize.addAll(com.cvte.os.CtvManagerInternal.getCtvManagerInternal().getBlackWhiteList("keyOptimization"));
                }
                zContains = this.mKeyOptimize.contains(str);
            } catch (java.lang.Throwable th) {
                throw th;
            }
        }
        return zContains;
    }

    private boolean isCurrntPkgContainsCvte() {
        java.lang.String str = this.mInputFocusPackageName;
        if (str == null || !str.contains("cvte")) {
            return false;
        }
        com.cvte.server.utils.LLog.d(TAG, " currentPkg = " + str);
        return true;
    }

    public CvteHotkeyManager(android.content.Context context) {
        this.mContext = context;
        this.mAudioDeviceMonitor = new com.cvte.server.manager.AudioDeviceMonitor(context);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public android.media.AudioManager getAudioManager() {
        if (this.mAudioManager == null) {
            this.mAudioManager = (android.media.AudioManager) this.mContext.getSystemService("audio");
        }
        return this.mAudioManager;
    }

    private android.os.PowerManager getPowerManager() {
        if (this.mPowerManager == null) {
            this.mPowerManager = (android.os.PowerManager) this.mContext.getSystemService("power");
        }
        return this.mPowerManager;
    }

    public void bindService() {
        long jCurrentTimeMillis = java.lang.System.currentTimeMillis();
        long j = lastCallTime;
        if (jCurrentTimeMillis <= j || jCurrentTimeMillis - j <= 1000 || this.mHotkeyService != null) {
            return;
        }
        android.content.Intent intent = new android.content.Intent("android.intent.action.HOTKEYSERVICE");
        intent.setPackage("com.cvte.tv.api.impl");
        this.mContext.bindService(intent, this.mConnect, 1);
        lastCallTime = java.lang.System.currentTimeMillis();
    }

    private boolean isIntercept(android.view.KeyEvent keyEvent) {
        int keyCode = keyEvent.getKeyCode();
        return (keyCode == 26 || keyCode == 3) ? false : true;
    }

    private boolean isShouldInterceptKeyEvent(android.view.KeyEvent keyEvent) {
        java.lang.String name;
        if (keyEvent == null) {
            return false;
        }
        int deviceId = keyEvent.getDeviceId();
        synchronized (this.mDeviceNames) {
            name = this.mDeviceNames.get(deviceId);
        }
        if (com.cvte.server.utils.TextUtils.isEmpty(name)) {
            android.view.InputDevice device = android.view.InputDevice.getDevice(deviceId);
            if (device == null) {
                return false;
            }
            name = device.getName();
            if (com.cvte.server.utils.TextUtils.isEmpty(name)) {
                return false;
            }
            synchronized (this.mDeviceNames) {
                this.mDeviceNames.put(deviceId, name);
            }
        }
        if (DEF_DEVICE_TYPE_KEYPAD.equals(name)) {
            return false;
        }
        return (CVT_EN_ONEKEY_TO_7KEY && DEF_DEVICE_TYPE_VIRTUAL.equals(name)) ? false : true;
    }

    private void startBindService() {
        com.cvte.server.utils.AsyncHandler.post(this.mRunnable);
    }

    private boolean cvteInterceptKeyForFocusHelper(boolean z, android.view.KeyEvent keyEvent) {
        if (com.cvte.server.utils.ConstValues.CVT_EN_FOCUSHELPER_ON && z && this.mInputFocusPackageName.equals("com.netflix.mediaclient") && keyEvent.getAction() == 0) {
            int keyCode = keyEvent.getKeyCode();
            if (keyCode != 4) {
                switch (keyCode) {
                    case 19:
                        com.cvte.server.utils.BroadcastUtil.sendBroadcast(this.mContext, com.cvte.server.utils.BroadcastUtil.ACTION_KEYEVENT_UP, com.cvte.server.utils.BroadcastUtil.PKG_FOCUS_HELPER);
                        break;
                    case 20:
                        com.cvte.server.utils.BroadcastUtil.sendBroadcast(this.mContext, com.cvte.server.utils.BroadcastUtil.ACTION_KEYEVENT_DOWN, com.cvte.server.utils.BroadcastUtil.PKG_FOCUS_HELPER);
                        break;
                    case 21:
                        com.cvte.server.utils.BroadcastUtil.sendBroadcast(this.mContext, com.cvte.server.utils.BroadcastUtil.ACTION_KEYEVENT_LEFT, com.cvte.server.utils.BroadcastUtil.PKG_FOCUS_HELPER);
                        break;
                    case 22:
                        com.cvte.server.utils.BroadcastUtil.sendBroadcast(this.mContext, com.cvte.server.utils.BroadcastUtil.ACTION_KEYEVENT_RIGHT, com.cvte.server.utils.BroadcastUtil.PKG_FOCUS_HELPER);
                        break;
                    case 23:
                        com.cvte.server.utils.BroadcastUtil.sendBroadcast(this.mContext, com.cvte.server.utils.BroadcastUtil.ACTION_KEYEVENT_ENTER, com.cvte.server.utils.BroadcastUtil.PKG_FOCUS_HELPER);
                        break;
                }
                if (android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "noclass").equals("com.netflix.mediaclient.ui.home.HomeActivity") && (keyEvent.getKeyCode() == 22 || keyEvent.getKeyCode() == 21)) {
                    com.cvte.server.utils.LLog.e(TAG, "do not deliver these keys to app");
                    return true;
                }
                if (android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "noclass").equals("com.netflix.mediaclient.ui.player.PlayerActivity") && (keyEvent.getKeyCode() == 22 || keyEvent.getKeyCode() == 21 || keyEvent.getKeyCode() == 19 || keyEvent.getKeyCode() == 20)) {
                    com.cvte.server.utils.LLog.e(TAG, "do not deliver these keys to app");
                    return true;
                }
                if (!android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "noclass").equals("com.netflix.mediaclient.ui.profiles.MyNetflixActivity") || (keyEvent.getKeyCode() != 22 && keyEvent.getKeyCode() != 21)) {
                    return false;
                }
                com.cvte.server.utils.LLog.e(TAG, "do not deliver these keys to app");
                return true;
            }
            com.cvte.server.utils.BroadcastUtil.sendBroadcast(this.mContext, com.cvte.server.utils.BroadcastUtil.ACTION_KEYEVENT_BACK, com.cvte.server.utils.BroadcastUtil.PKG_FOCUS_HELPER);
        }
        return false;
    }

    public boolean cvteInterceptKeyBeforeQueueing(java.lang.Object... objArr) {
        boolean z;
        android.view.KeyEvent keyEvent = (android.view.KeyEvent) objArr[0];
        boolean zIsBootCompleted = isBootCompleted();
        if (isFirstTimeBoot() && !zIsBootCompleted) {
            com.cvte.server.utils.LLog.e(TAG, "first boot and not completed");
            return IS_KERNEL_AT && isKeyPadEvent(keyEvent);
        }
        com.cvte.os.CtvManager.notify(3, (java.lang.String) null, (java.lang.String) null, keyEvent.getKeyCode(), keyEvent.getAction(), (java.lang.String) null);
        if (CVT_EN_LAUNCH_HOME_SELECTOR && keyEvent.getKeyCode() == 3 && keyEvent.getAction() == 0) {
            return ((java.lang.Boolean) com.cvte.os.CtvManagerInternal.callObject(11, "checkNeedHomeChooseActivity", new java.lang.Object[0])).booleanValue();
        }
        if (keyEvent.getKeyCode() == 3 && android.os.SystemProperties.get("persist.sys.current.apk", "unknown").equals(PACKAGE_YOUTUBE) && android.os.SystemProperties.get("persist.sys.FTI_INIT_FINISH", "0").equals("1")) {
            if (keyEvent.getAction() == 0) {
                com.cvte.os.CtvManager.reportEvent(com.cvte.server.ICtvGetDataDefine.WHAT_REPORT_FORCE_STOP_APP_ON_HOME_PRESS, (android.os.IBinder) null, (android.os.Bundle) null);
            }
            return false;
        }
        if ((keyEvent.getKeyCode() == 24 || keyEvent.getKeyCode() == 25 || keyEvent.getKeyCode() == 164) && !zIsBootCompleted) {
            com.cvte.server.utils.LLog.e(TAG, "boot not completed,do nothing!");
            return true;
        }
        boolean zIsShouldInterceptKeyEvent = isShouldInterceptKeyEvent(keyEvent);
        com.cvte.server.utils.LLog.e(TAG, "mInputFocusPackageName :" + this.mInputFocusPackageName + "--keycode:" + keyEvent.getKeyCode() + "--action:" + keyEvent.getAction());
        if (cvteInterceptKeyForFocusHelper(zIsShouldInterceptKeyEvent, keyEvent)) {
            return true;
        }
        if (zIsShouldInterceptKeyEvent && isKeyOptimizeEnable()) {
            if ((keyEvent.getKeyCode() == 24 || keyEvent.getKeyCode() == 25) && this.mAudioDeviceMonitor.isAudioControlEnable() && getPowerManager().isScreenOn()) {
                return false;
            }
            synchronized (this.mGlobalUiWindowIds) {
                z = this.mGlobalUiWindowIds.size() > 0;
            }
            if (!isCurrntPkgContainsCvte() && !z && (keyEvent.getKeyCode() == 21 || keyEvent.getKeyCode() == 22 || keyEvent.getKeyCode() == 19 || keyEvent.getKeyCode() == 20 || keyEvent.getKeyCode() == 23 || keyEvent.getKeyCode() == 82 || keyEvent.getKeyCode() == 4)) {
                return false;
            }
            if (CVT_EN_YOUTUBE_VOICE_SEARCH) {
                if (CVT_EN_YOUTUBE_CERT_CONFIG) {
                    if (PACKAGE_YOUTUBE_CERT.equals(this.mInputFocusPackageName) && keyEvent.getKeyCode() == 84) {
                        return false;
                    }
                } else if (PACKAGE_YOUTUBE.equals(this.mInputFocusPackageName) && keyEvent.getKeyCode() == 84) {
                    return false;
                }
            }
        }
        if (this.mHotkeyService != null) {
            if (keyEvent.getKeyCode() == 1000) {
                com.cvte.server.utils.LLog.i(TAG, "TvApi cvteInterceptKeyBeforeQueueing CvtKeyEvent.KEYCODE_UNKNOWN no need process");
                return true;
            }
            try {
                long jUptimeMillis = android.os.SystemClock.uptimeMillis();
                boolean z2 = this.mHotkeyService.handleKeyEventsBefore(keyEvent) || (IS_KERNEL_AT && isKeyPadEvent(keyEvent));
                com.cvte.server.utils.LLog.i(TAG, "TvApi cvteInterceptKeyBeforeQueueing " + android.view.KeyEvent.keyCodeToString(keyEvent.getKeyCode()) + " : " + android.view.KeyEvent.actionToString(keyEvent.getAction()) + ", ret:" + z2 + ", cost:" + (android.os.SystemClock.uptimeMillis() - jUptimeMillis) + "ms");
                return z2;
            } catch (java.lang.Exception e) {
                com.cvte.server.utils.LLog.e(TAG, "Unknown Exception", e);
                return IS_KERNEL_AT && isKeyPadEvent(keyEvent);
            }
        }
        bindService();
        return isIntercept(keyEvent) || (IS_KERNEL_AT && isKeyPadEvent(keyEvent));
    }

    private boolean isMute(android.media.AudioManager audioManager) {
        if (CVT_EN_AUDIO_MASTER_MUTE) {
            return audioManager.isMasterMute();
        }
        return audioManager.isStreamMute(3);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public int getVolume(android.media.AudioManager audioManager) {
        int streamVolume;
        int i = this.mVolume.get();
        if (i < 0) {
            if (isMute(audioManager)) {
                streamVolume = audioManager.getLastAudibleStreamVolume(3);
            } else {
                streamVolume = audioManager.getStreamVolume(3);
            }
            i = streamVolume;
            com.cvte.server.utils.LLog.i(TAG, "read volume : " + i);
            this.mVolume.set(i);
        }
        return i;
    }

    private final class KeyEventHandler extends android.os.Handler {
        public KeyEventHandler(android.os.Looper looper) {
            super(looper);
        }

        @Override // android.os.Handler
        public void handleMessage(android.os.Message message) {
            if (1000 == message.what) {
                com.cvte.server.manager.CvteHotkeyManager.this.mHandler.removeMessages(1000);
                android.media.AudioManager audioManager = com.cvte.server.manager.CvteHotkeyManager.this.getAudioManager();
                int volume = com.cvte.server.manager.CvteHotkeyManager.this.getVolume(audioManager);
                com.cvte.server.utils.LLog.i(com.cvte.server.manager.CvteHotkeyManager.TAG, "set volume " + volume);
                audioManager.setStreamVolume(3, volume, 4);
            }
        }
    }

    public boolean applyHotelVolumeLimit() {
        if (!com.cvte.server.utils.ConstValues.CVT_EN_HOTEL_MODE || !"true".equals(android.os.SystemProperties.get(PERSIST_SYS_HOTEL_STATUS, "0"))) {
            return false;
        }
        java.lang.String str = android.os.SystemProperties.get(PERSIST_SYS_HOTEL_MAX_VOLUME, "100");
        try {
            int i = java.lang.Integer.parseInt(str);
            if (i < 1) {
                i = 1;
            }
            if (this.mVolume.get() >= i) {
                this.mVolume.set(i);
                com.cvte.server.utils.LLog.e(TAG, "applyHotelVolumeLimit maximum volume: " + i);
                return true;
            }
        } catch (java.lang.NumberFormatException e) {
            com.cvte.server.utils.LLog.e(TAG, "applyHotelVolumeLimit NumberFormatException! value=" + str);
            e.printStackTrace();
        }
        return false;
    }

    private boolean processVolumeKeyEvent(android.view.KeyEvent keyEvent) {
        android.media.AudioManager audioManager = getAudioManager();
        if (audioManager == null) {
            return false;
        }
        getVolume(audioManager);
        int i = VOLUME_INTERVAL;
        if (i > 1 && keyEvent.getRepeatCount() > 0) {
            if (java.lang.System.currentTimeMillis() - this.mLastSetVolumeTime < VOLUME_INTERVAL_TIME) {
                return true;
            }
            if (keyEvent.getAction() == 0) {
                this.mLastSetVolumeTime = java.lang.System.currentTimeMillis();
            }
        }
        if (keyEvent.getAction() == 0) {
            if (keyEvent.getKeyCode() == 24) {
                if (!applyHotelVolumeLimit() && this.mVolume.incrementAndGet() > 100) {
                    this.mVolume.set(100);
                }
                if (this.mVolume.get() > 0 && isMute(audioManager)) {
                    return false;
                }
            } else {
                if (this.mVolume.decrementAndGet() < 0) {
                    this.mVolume.set(0);
                }
                if ((this.mVolume.get() > 0 && isMute(audioManager) && !KEEP_MUTE_WHEN_VOLUME_DOWN) || this.mVolume.get() == 0) {
                    return false;
                }
            }
            if (i > 1 && keyEvent.getRepeatCount() > 0 && this.mVolume.get() > i) {
                android.os.Message messageObtain = android.os.Message.obtain();
                messageObtain.what = 1000;
                messageObtain.getData().putInt("volume", this.mVolume.get());
                com.cvte.server.CtvTaskCallbackManager.dispatchMessage(messageObtain);
                if ((this.mVolume.get() - this.mLastSetVolume) % i == 0) {
                    this.mLastSetVolume = this.mVolume.get();
                    com.cvte.server.utils.LLog.i(TAG, "set repeat volume " + this.mLastSetVolume);
                    audioManager.setStreamVolume(3, this.mLastSetVolume, 4);
                    return true;
                }
            } else {
                if (this.mLastSetVolume == this.mVolume.get()) {
                    return true;
                }
                this.mLastSetVolume = this.mVolume.get();
                com.cvte.server.utils.LLog.i(TAG, "set volume " + this.mLastSetVolume);
                audioManager.setStreamVolume(3, this.mLastSetVolume, 4);
            }
        } else if (keyEvent.getAction() == 1) {
            if (i > 1 && this.mVolume.get() > i && this.mLastSetVolume != this.mVolume.get()) {
                audioManager.setStreamVolume(3, this.mVolume.get(), 4);
            }
            this.mLastSetVolume = -1;
        }
        android.os.Message messageObtain2 = android.os.Message.obtain();
        messageObtain2.what = 1000;
        messageObtain2.getData().putInt("volume", this.mVolume.get());
        com.cvte.server.CtvTaskCallbackManager.dispatchMessage(messageObtain2);
        return true;
    }

    public void muteChange(java.lang.Object... objArr) {
        if (((java.lang.Integer) objArr[1]).intValue() != android.os.Process.myPid()) {
            this.mMute.set(-1);
            this.mVolume.set(-1);
        }
    }

    public void volumeChange(java.lang.Object... objArr) {
        if (((java.lang.Integer) objArr[1]).intValue() != android.os.Process.myPid()) {
            this.mMute.set(-1);
            this.mVolume.set(-1);
        }
    }

    public boolean cvteInterceptKeyBeforeDispatching(java.lang.Object... objArr) {
        boolean z;
        android.view.KeyEvent keyEvent = (android.view.KeyEvent) objArr[0];
        if (isFirstTimeBoot() && !isBootCompleted()) {
            com.cvte.server.utils.LLog.e(TAG, "first boot and not completed");
            return false;
        }
        if (com.cvte.os.CtvManagerInternal.getCtvManagerInternal().getBlackWhiteList("volumekeyRepeatFreqHalf").contains(this.mInputFocusPackageName)) {
            if ((keyEvent.getKeyCode() == 24 || keyEvent.getKeyCode() == 25) && keyEvent.getRepeatCount() % CVT_SOUND_OUT_SPEAKER == 1) {
                com.cvte.server.utils.LLog.d(TAG, "ignore repeate key " + keyEvent.getRepeatCount());
                return true;
            }
        } else if (com.cvte.os.CtvManagerInternal.getCtvManagerInternal().getBlackWhiteList("volumekeyRepeatFreqThird").contains(this.mInputFocusPackageName) && ((keyEvent.getKeyCode() == 24 || keyEvent.getKeyCode() == 25) && keyEvent.getRepeatCount() > 0 && keyEvent.getRepeatCount() % 3 != CVT_SOUND_OUT_SPEAKER)) {
            com.cvte.server.utils.LLog.d(TAG, "ignore repeate key " + keyEvent.getRepeatCount());
            return true;
        }
        com.cvte.os.CtvManager.notify(4, (java.lang.String) null, (java.lang.String) null, keyEvent.getKeyCode(), keyEvent.getAction(), (java.lang.String) null);
        if (keyEvent.getKeyCode() == 3 && android.os.SystemProperties.get("persist.sys.current.apk", "unknown").equals(PACKAGE_YOUTUBE) && android.os.SystemProperties.get("persist.sys.FTI_INIT_FINISH", "0").equals("1")) {
            return false;
        }
        if (isShouldInterceptKeyEvent(keyEvent) && isKeyOptimizeEnable()) {
            if (keyEvent.getKeyCode() == 0 && keyEvent.getScanCode() == 0) {
                return false;
            }
            java.lang.Integer numValueOf = java.lang.Integer.valueOf(android.os.SystemProperties.getInt(CVT_PROP_SOUND_OUT_DEVICE, CVT_SOUND_OUT_SPEAKER));
            boolean z2 = (numValueOf.equals(java.lang.Integer.valueOf(CVT_SOUND_OUT_HDMI_ARC)) || numValueOf.equals(java.lang.Integer.valueOf(CVT_SOUND_OUT_SPDIF))) ? false : true;
            if ((keyEvent.getKeyCode() == 24 || keyEvent.getKeyCode() == 25) && this.mAudioDeviceMonitor.isAudioControlEnable() && z2 && getPowerManager().isScreenOn() && processVolumeKeyEvent(keyEvent)) {
                com.cvte.server.utils.LedControl.getInstance().keyEvent(keyEvent);
                return true;
            }
            synchronized (this.mGlobalUiWindowIds) {
                z = this.mGlobalUiWindowIds.size() > 0;
            }
            if (!isCurrntPkgContainsCvte() && !z && (keyEvent.getKeyCode() == 21 || keyEvent.getKeyCode() == 22 || keyEvent.getKeyCode() == 19 || keyEvent.getKeyCode() == 20 || keyEvent.getKeyCode() == 23 || keyEvent.getKeyCode() == 82 || keyEvent.getKeyCode() == 4)) {
                com.cvte.server.utils.LedControl.getInstance().keyEvent(keyEvent);
                return false;
            }
            if (CVT_EN_YOUTUBE_VOICE_SEARCH) {
                if (CVT_EN_YOUTUBE_CERT_CONFIG) {
                    if (PACKAGE_YOUTUBE_CERT.equals(this.mInputFocusPackageName) && keyEvent.getKeyCode() == 84) {
                        if (keyEvent.getRepeatCount() == 1 && keyEvent.getAction() == 0) {
                            com.cvte.server.utils.HotkeyUtil.sendSimulateKeyEvent(new android.view.KeyEvent(0L, 0L, 1, 84, 0));
                        }
                        return false;
                    }
                } else if (PACKAGE_YOUTUBE.equals(this.mInputFocusPackageName) && keyEvent.getKeyCode() == 84) {
                    if (keyEvent.getRepeatCount() == 1 && keyEvent.getAction() == 0) {
                        com.cvte.server.utils.HotkeyUtil.sendSimulateKeyEvent(new android.view.KeyEvent(0L, 0L, 1, 84, 0));
                    }
                    return false;
                }
            }
        }
        if (this.mHotkeyService != null) {
            try {
                long jUptimeMillis = android.os.SystemClock.uptimeMillis();
                boolean zHandleKeyEvents = this.mHotkeyService.handleKeyEvents(keyEvent);
                com.cvte.server.utils.LLog.i(TAG, "TvApi KeyBeforeDispatching " + android.view.KeyEvent.keyCodeToString(keyEvent.getKeyCode()) + " : " + android.view.KeyEvent.actionToString(keyEvent.getAction()) + ", ret:" + zHandleKeyEvents + ", cost:" + (android.os.SystemClock.uptimeMillis() - jUptimeMillis) + "ms");
                return zHandleKeyEvents;
            } catch (java.lang.Exception e) {
                com.cvte.server.utils.LLog.e(TAG, "Unknown Exception", e);
                return false;
            }
        }
        bindService();
        return isIntercept(keyEvent);
    }

    private void sendGoogleVoiceIntent() {
        android.content.Intent intent = new android.content.Intent();
        intent.setAction("android.search.action.GLOBAL_SEARCH");
        intent.setPackage(GOOGLE_KATNISS_PACKAGE);
        intent.setFlags(805306368);
        this.mContext.startActivity(intent);
    }

    private boolean tryStartGoogleVoice(android.view.KeyEvent keyEvent) {
        if (android.os.SystemProperties.get("sys.cvte.first_time", "1").equals("1") && keyEvent.getRepeatCount() == 0 && keyEvent.getAction() == 0) {
            synchronized (this.mKatnissProcessArrays) {
                this.mKatnissProcessArraysSize = this.mKatnissProcessArrays.size();
            }
            if (android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "noclass").equals("com.cvte.tv.setting.TvSettingActivity") && (android.os.SystemProperties.get("sys.Option", "none").equals("customer_dialog") || android.os.SystemProperties.get("sys.tv.fragment", "nofragment").equals("AutoScaningFragment"))) {
                return false;
            }
            if (this.mKatnissProcessArraysSize == 0) {
                sendGoogleVoiceIntent();
                com.cvte.server.utils.LLog.i(TAG, "sendGoogleVoiceIntent first time");
            }
            android.os.SystemProperties.set("sys.cvte.first_time", "0");
        }
        if (keyEvent.getKeyCode() == 84 && keyEvent.getAction() == 0) {
            if (android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "noclass").equals("com.cvte.tv.setting.TvSettingActivity")) {
                java.lang.String str = android.os.SystemProperties.get("sys.tv.fragment", "nofragment");
                if (str.equals("AutoScaningFragment") || str.equals("PvrRecordFragment") || str.equals("PvrTimeShiftFragment") || str.equals("PvrRecordPlayerFragment")) {
                    return false;
                }
            }
            if (keyEvent.getRepeatCount() == 0) {
                synchronized (this.mKatnissWindowIds) {
                    try {
                        if (this.mKatnissWindowIds.size() == 0 && CVT_MEDIA_VIDEO_CLASS.equals(android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "noclass"))) {
                            this.mPausedMediaForKatniss = true;
                            com.cvte.server.utils.HotkeyUtil.sendSimulateKeyEvent(127);
                        }
                    } catch (java.lang.Throwable th) {
                        throw th;
                    }
                }
                com.cvte.os.CtvManagerInternal.callObject(17, "setAllowStartByKeyEvent", new java.lang.Object[]{keyEvent});
                sendGoogleVoiceIntent();
                com.cvte.server.utils.LLog.i(TAG, "sendGoogleVoiceIntent");
                return true;
            }
        }
        return false;
    }

    private void cvteBeforePowerShutDown() {
        com.cvte.server.utils.LLog.d(TAG, "disable backlight and set mute, not do anything for 962X2 yeah");
    }

    public boolean isTvInputConnected() {
        if (!"1".equals(android.os.SystemProperties.get("sys.tvinput_connected", ""))) {
            return false;
        }
        com.cvte.server.utils.LLog.w(TAG, "tvinput is connected");
        return true;
    }

    public boolean isFirstTimeBoot() {
        if (!"1".equals(android.os.SystemProperties.get("persist.sys.first_time", "1"))) {
            return false;
        }
        com.cvte.server.utils.LLog.d(TAG, "first time boot");
        return true;
    }

    public boolean isBootCompleted() {
        if ("1".equals(android.os.SystemProperties.get("sys.boot_completed", "0"))) {
            return true;
        }
        com.cvte.server.utils.LLog.d(TAG, "boot not completed yet");
        return false;
    }

    public void updateFocusProperty(java.lang.String str) {
        java.lang.String str2 = android.os.SystemProperties.get(CURR_FOCUS_PROP, "none");
        android.os.SystemProperties.set(CURR_FOCUS_PROP, str);
        android.os.SystemProperties.set(PREV_FOCUS_PROP, str2);
    }

    @Override // com.cvte.server.manager.BaseManager, com.cvte.server.IEventNotify
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        if (i == 1) {
            int i2 = bundle.getInt("extra.PID");
            java.lang.String string = bundle.getString("extra.PACKAGE_NAME");
            java.lang.String string2 = bundle.getString("extra.PROCESS_NAME");
            if (string.equals(GOOGLE_KATNISS_PACKAGE)) {
                synchronized (this.mKatnissProcessArrays) {
                    this.mKatnissProcessArrays.put(i2, string2);
                }
                com.cvte.server.utils.LLog.i(TAG, "mKatnissProcessArrays after put : " + this.mKatnissProcessArrays.size());
                return;
            }
            return;
        }
        if (i == CVT_SOUND_OUT_SPEAKER) {
            int i3 = bundle.getInt("extra.PID");
            if (bundle.getString("extra.PACKAGE_NAME").equals(GOOGLE_KATNISS_PACKAGE)) {
                synchronized (this.mKatnissProcessArrays) {
                    this.mKatnissProcessArrays.remove(i3);
                }
                com.cvte.server.utils.LLog.i(TAG, "mKatnissProcessArrays after remove : " + this.mKatnissProcessArrays.size());
                return;
            }
            return;
        }
        if (i == 5) {
            java.lang.String string3 = bundle.getString("extra.PACKAGE_NAME");
            java.lang.String string4 = bundle.getString("extra.ACTIVITY_NAME");
            if (GLOBAL_UI_PACKAGE.equals(string3)) {
                synchronized (this.mGlobalUiWindowIds) {
                    this.mGlobalUiWindowIds.add(string4);
                }
                com.cvte.server.utils.LLog.i(TAG, "GlobalUiWindow ids : " + this.mGlobalUiWindowIds);
                return;
            }
            if (GOOGLE_KATNISS_PACKAGE.equals(string3)) {
                synchronized (this.mKatnissWindowIds) {
                    this.mKatnissWindowIds.add(string4);
                }
                com.cvte.server.utils.LLog.i(TAG, "mKatnissWindowIds ids : " + this.mKatnissWindowIds);
                return;
            }
            return;
        }
        if (i == 6) {
            java.lang.String string5 = bundle.getString("extra.PACKAGE_NAME");
            java.lang.String string6 = bundle.getString("extra.ACTIVITY_NAME");
            if (GLOBAL_UI_PACKAGE.equals(string5)) {
                synchronized (this.mGlobalUiWindowIds) {
                    this.mGlobalUiWindowIds.remove(string6);
                }
                com.cvte.server.utils.LLog.i(TAG, "GlobalUiWindow ids : " + this.mGlobalUiWindowIds);
                return;
            }
            if (GOOGLE_KATNISS_PACKAGE.equals(string5)) {
                synchronized (this.mKatnissWindowIds) {
                    try {
                        this.mKatnissWindowIds.remove(string6);
                        if (this.mPausedMediaForKatniss && this.mKatnissWindowIds.size() == 0 && CVT_MEDIA_VIDEO_CLASS.equals(android.os.SystemProperties.get(com.cvte.server.ICtvGetDataDefine.PROPERTY_CURRENT_CLASS, "noclass"))) {
                            this.mPausedMediaForKatniss = false;
                            com.cvte.server.utils.HotkeyUtil.sendSimulateKeyEvent(126);
                        }
                    } catch (java.lang.Throwable th) {
                        throw th;
                    }
                }
                com.cvte.server.utils.LLog.i(TAG, "mKatnissWindowIds ids : " + this.mKatnissWindowIds);
                return;
            }
            return;
        }
        if (i == 15) {
            int i4 = bundle.getInt("extra.PID");
            java.lang.Object data = getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_PROC_INFO_BY_PID, new java.lang.String[]{java.lang.String.valueOf(i4)});
            if (data == null) {
                com.cvte.server.utils.LLog.w(TAG, "Warnning not find procInfo pid : " + i4);
                return;
            }
            this.mInputFocusPackageName = ((com.cvte.server.performance.bean.ProcInfo) data).getPackageName();
            com.cvte.server.utils.LLog.i(TAG, "Input new focus window change : " + this.mInputFocusPackageName);
            return;
        }
        if (i == 16) {
            this.mInputFocusPackageName = bundle.getString("extra.PACKAGE_NAME");
            com.cvte.server.utils.LLog.i(TAG, "Input new focus app change : " + this.mInputFocusPackageName);
            updateFocusProperty(this.mInputFocusPackageName);
            return;
        }
        if (i != 2016) {
            return;
        }
        java.util.ArrayList<java.lang.String> stringArrayList = bundle.getStringArrayList("list");
        synchronized (this.mKeyOptimize) {
            try {
                this.mKeyOptimize.clear();
                if (stringArrayList != null && stringArrayList.size() > 0) {
                    this.mKeyOptimize.addAll(stringArrayList);
                }
                this.mKeyOptimize.addAll(com.cvte.os.CtvManagerInternal.getCtvManagerInternal().getBlackWhiteList("keyOptimization"));
                com.cvte.server.utils.LLog.i(TAG, "New OptimizationKey Pkgs : " + this.mKeyOptimize);
            } catch (java.lang.Throwable th2) {
                throw th2;
            }
        }
    }

    private boolean isKeyPadEvent(android.view.KeyEvent keyEvent) {
        if (keyEvent == null) {
            return false;
        }
        return keyEvent.getDevice().getName().equals(DEF_DEVICE_TYPE_KEYPAD);
    }

    @Override // com.cvte.server.manager.BaseManager, com.cvte.server.IEventNotify
    public void onBootPhase(int i) {
        if (500 == i) {
            startBindService();
        } else if (1000 == i) {
            this.mAudioDeviceMonitor.startWork();
        }
        super.onBootPhase(i);
    }
}
