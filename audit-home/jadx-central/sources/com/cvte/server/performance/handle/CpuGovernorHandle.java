package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class CpuGovernorHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String CPU_GOVERNOR_PATH = "/sys/devices/system/cpu/cpufreq/policy0/scaling_governor";
    private static final java.lang.String KEY = "cpu_governor";
    private static final java.lang.String LOG_TAG = "CpuGovernorHandle";
    private java.lang.String mDefaultValue;
    private java.lang.String mLastSetValue = "";

    public CpuGovernorHandle(android.content.Context context) {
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
            java.lang.String file = com.cvte.os.CtvNativeManager.readFile(CPU_GOVERNOR_PATH);
            if (com.cvte.server.utils.TextUtils.isEmpty(file)) {
                com.cvte.server.utils.LLog.w(LOG_TAG, "Read /sys/devices/system/cpu/cpufreq/policy0/scaling_governor value empty.");
                return;
            }
            this.mDefaultValue = file;
        }
        int iWriteFile = com.cvte.os.CtvNativeManager.writeFile(CPU_GOVERNOR_PATH, str);
        if (iWriteFile != 0) {
            com.cvte.server.utils.LLog.w(LOG_TAG, "Write /sys/devices/system/cpu/cpufreq/policy0/scaling_governor, value : " + this.mDefaultValue + " failed ret : " + iWriteFile);
            return;
        }
        this.mLastSetValue = str;
    }

    private void resetToDefaultValue() {
        int iWriteFile;
        com.cvte.server.utils.LLog.v(LOG_TAG, "resetToDefaultValue defaultValue : " + this.mDefaultValue);
        if (com.cvte.server.utils.TextUtils.isEmpty(this.mDefaultValue) || (iWriteFile = com.cvte.os.CtvNativeManager.writeFile(CPU_GOVERNOR_PATH, this.mDefaultValue)) == 0) {
            return;
        }
        com.cvte.server.utils.LLog.w(LOG_TAG, "Write /sys/devices/system/cpu/cpufreq/policy0/scaling_governor, value : " + this.mDefaultValue + " failed ret : " + iWriteFile);
    }
}
