package com.cvte.server.manager;

/* JADX INFO: loaded from: classes.dex */
public class AudioDeviceMonitor {
    private static java.lang.String TAG = "AudioDeviceMonitor";
    private android.content.Context mContext;
    private com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode mSoundOutMode = com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode.OPTION_SOUND_OUT_SPEAKER;
    private boolean initialization = false;
    private android.media.AudioDeviceCallback mAudioDeviceCallback = new android.media.AudioDeviceCallback() { // from class: com.cvte.server.manager.AudioDeviceMonitor.1
        @Override // android.media.AudioDeviceCallback
        public void onAudioDevicesAdded(android.media.AudioDeviceInfo[] audioDeviceInfoArr) {
            java.lang.String outputDeviceName;
            com.cvte.server.utils.LLog.i(com.cvte.server.manager.AudioDeviceMonitor.TAG, "onAudioDevicesAdded");
            for (int length = audioDeviceInfoArr.length - 1; length >= 0; length += -1) {
                int iConvertDeviceTypeToInternalDevice = android.media.AudioDeviceInfo.convertDeviceTypeToInternalDevice(audioDeviceInfoArr[length].getType());
                if ((iConvertDeviceTypeToInternalDevice & Integer.MIN_VALUE) == Integer.MIN_VALUE) {
                    outputDeviceName = android.media.AudioSystem.getInputDeviceName(iConvertDeviceTypeToInternalDevice);
                } else {
                    outputDeviceName = android.media.AudioSystem.getOutputDeviceName(iConvertDeviceTypeToInternalDevice);
                }
                com.cvte.server.utils.LLog.i(com.cvte.server.manager.AudioDeviceMonitor.TAG, "New device: " + audioDeviceInfoArr[length].getType() + " devicetype " + outputDeviceName);
            }
            com.cvte.server.manager.AudioDeviceMonitor.this.notifyOutAudioviceChange();
        }

        @Override // android.media.AudioDeviceCallback
        public void onAudioDevicesRemoved(android.media.AudioDeviceInfo[] audioDeviceInfoArr) {
            java.lang.String outputDeviceName;
            com.cvte.server.utils.LLog.i(com.cvte.server.manager.AudioDeviceMonitor.TAG, "onAudioDevicesRemoved");
            for (int length = audioDeviceInfoArr.length - 1; length >= 0; length += -1) {
                int iConvertDeviceTypeToInternalDevice = android.media.AudioDeviceInfo.convertDeviceTypeToInternalDevice(audioDeviceInfoArr[length].getType());
                if ((iConvertDeviceTypeToInternalDevice & Integer.MIN_VALUE) == Integer.MIN_VALUE) {
                    outputDeviceName = android.media.AudioSystem.getInputDeviceName(iConvertDeviceTypeToInternalDevice);
                } else {
                    outputDeviceName = android.media.AudioSystem.getOutputDeviceName(iConvertDeviceTypeToInternalDevice);
                }
                com.cvte.server.utils.LLog.i(com.cvte.server.manager.AudioDeviceMonitor.TAG, "Removed device: " + audioDeviceInfoArr[length].getType() + " devicetype " + outputDeviceName);
                com.cvte.server.manager.AudioDeviceMonitor.this.notifyOutAudioviceChange();
            }
        }
    };
    private android.os.Handler mHandler = com.cvte.server.utils.AsyncHandler.getHandler("async_keyevent");

    private enum EnumSoundOutMode {
        OPTION_SOUND_OUT_SPEAKER,
        OPTION_SOUND_OUT_SPDIF,
        OPTION_SOUND_OUT_ARC,
        OPTION_SOUND_OUT_BLUETOOTH,
        OPTION_SOUND_OUT_HEADPHONES
    }

    public AudioDeviceMonitor(android.content.Context context) {
        this.mContext = context;
    }

    public boolean isAudioControlEnable() {
        synchronized (this) {
            try {
                int iOrdinal = this.mSoundOutMode.ordinal();
                return iOrdinal == 0 || iOrdinal == 3 || iOrdinal == 4;
            } catch (java.lang.Throwable th) {
                throw th;
            }
        }
    }

    public void startWork() {
        this.mHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.manager.AudioDeviceMonitor$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$startWork$0();
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$startWork$0() {
        android.media.AudioManager audioManager;
        if (this.initialization || (audioManager = (android.media.AudioManager) this.mContext.getSystemService("audio")) == null) {
            return;
        }
        audioManager.registerAudioDeviceCallback(this.mAudioDeviceCallback, this.mHandler);
        this.mSoundOutMode = getSoundOutMode();
        com.cvte.server.utils.LLog.i(TAG, "initialization soundOutMode : " + this.mSoundOutMode);
        this.initialization = true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void notifyOutAudioviceChange() {
        com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode soundOutMode = getSoundOutMode();
        synchronized (this) {
            try {
                if (soundOutMode == this.mSoundOutMode) {
                    return;
                }
                this.mSoundOutMode = soundOutMode;
                com.cvte.server.utils.LLog.i(TAG, "New soundOutMode " + this.mSoundOutMode);
            } catch (java.lang.Throwable th) {
                throw th;
            }
        }
    }

    private com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode getSoundOutMode() {
        byte b;
        com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode enumSoundOutMode = com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode.OPTION_SOUND_OUT_SPEAKER;
        byte[] outputDevices = getOutputDevices();
        if (outputDevices == null || outputDevices.length <= 0 || (b = outputDevices[0]) == 2) {
            return enumSoundOutMode;
        }
        if (b != 4) {
            if (b == 6) {
                return com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode.OPTION_SOUND_OUT_SPDIF;
            }
            if (b == 8) {
                return com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode.OPTION_SOUND_OUT_BLUETOOTH;
            }
            if (b == 10) {
                return com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode.OPTION_SOUND_OUT_ARC;
            }
            if (b != 22) {
                return enumSoundOutMode;
            }
        }
        return com.cvte.server.manager.AudioDeviceMonitor.EnumSoundOutMode.OPTION_SOUND_OUT_HEADPHONES;
    }

    private byte[] getOutputDevices() {
        java.util.HashSet hashSet = new java.util.HashSet();
        int devicesForStream = android.media.AudioSystem.getDevicesForStream(3);
        if ((devicesForStream & 1) != 0) {
            devicesForStream = 2;
        }
        int i = 0;
        int i2 = 0;
        while (true) {
            int i3 = 1 << i2;
            if (i3 == 1073741824) {
                break;
            }
            if ((devicesForStream & i3) != 0) {
                hashSet.add(java.lang.Byte.valueOf((byte) android.media.AudioDeviceInfo.convertInternalDeviceToDeviceType(i3)));
            }
            i2++;
        }
        byte[] bArr = new byte[hashSet.size()];
        java.util.Iterator it = hashSet.iterator();
        while (it.hasNext()) {
            bArr[i] = ((java.lang.Byte) it.next()).byteValue();
            i++;
        }
        return bArr;
    }
}
