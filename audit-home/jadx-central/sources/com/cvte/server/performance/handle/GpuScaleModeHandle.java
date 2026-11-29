package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class GpuScaleModeHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String GPU_SCALE_PATH = "/sys/class/mpgpu/scale_mode";
    private static final java.lang.String KEY = "gpu_scale_mode";
    private static final java.lang.String LOG_TAG = "GpuScaleModeHandle";
    private java.lang.String mDefaultValue = "1";
    private java.lang.String mLastSetValue = "";

    public GpuScaleModeHandle(android.content.Context context) {
    }

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        com.cvte.server.provider.xml.Action action = map.get(KEY);
        if (action != null) {
            java.lang.String strTrim = action.getText().trim();
            if (com.cvte.server.utils.TextUtils.isEmpty(strTrim)) {
                if (com.cvte.server.utils.TextUtils.isEmpty(this.mLastSetValue)) {
                    return;
                }
                this.mLastSetValue = "";
                resetToDefaultValue();
                return;
            }
            setNewValue(strTrim);
            return;
        }
        if (com.cvte.server.utils.TextUtils.isEmpty(this.mLastSetValue)) {
            return;
        }
        this.mLastSetValue = "";
        resetToDefaultValue();
    }

    private void setNewValue(java.lang.String str) {
        com.cvte.server.utils.LLog.v(LOG_TAG, "setNewValue newValue : " + str);
        if (this.mLastSetValue.equals(str)) {
            return;
        }
        if (com.cvte.server.utils.TextUtils.isEmpty(this.mDefaultValue)) {
            java.lang.String file = com.cvte.os.CtvNativeManager.readFile(GPU_SCALE_PATH);
            if (com.cvte.server.utils.TextUtils.isEmpty(file)) {
                com.cvte.server.utils.LLog.w(LOG_TAG, "Read /sys/class/mpgpu/scale_mode value empty.");
                return;
            }
            this.mDefaultValue = file;
        }
        int iWriteFile = com.cvte.os.CtvNativeManager.writeFile(GPU_SCALE_PATH, str);
        if (iWriteFile != 0) {
            com.cvte.server.utils.LLog.w(LOG_TAG, "Write /sys/class/mpgpu/scale_mode, value : " + this.mDefaultValue + " failed ret : " + iWriteFile);
            return;
        }
        this.mLastSetValue = str;
    }

    private void resetToDefaultValue() {
        int iWriteFile;
        com.cvte.server.utils.LLog.v(LOG_TAG, "resetToDefaultValue defaultValue : " + this.mDefaultValue);
        if (com.cvte.server.utils.TextUtils.isEmpty(this.mDefaultValue) || (iWriteFile = com.cvte.os.CtvNativeManager.writeFile(GPU_SCALE_PATH, this.mDefaultValue)) == 0) {
            return;
        }
        com.cvte.server.utils.LLog.w(LOG_TAG, "Write /sys/class/mpgpu/scale_mode, value : " + this.mDefaultValue + " failed ret : " + iWriteFile);
    }
}
