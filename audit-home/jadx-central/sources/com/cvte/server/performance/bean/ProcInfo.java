package com.cvte.server.performance.bean;

/* JADX INFO: loaded from: classes.dex */
public class ProcInfo {
    private int mCurSchedGroup;
    private final java.lang.String mPackageName;
    private final int mPid;
    private final java.lang.String mProcessName;
    private int mRenderThreadTid;
    private final int mUid;

    private ProcInfo(com.cvte.server.performance.bean.ProcInfo.Builder builder) {
        this.mRenderThreadTid = -1;
        this.mCurSchedGroup = -1;
        this.mPid = builder.mPid;
        this.mUid = builder.mUid;
        this.mPackageName = builder.mPackageName;
        this.mProcessName = builder.mProcessName;
    }

    public int getRenderThreadTid() {
        return this.mRenderThreadTid;
    }

    public void setRenderThreadTid(int i) {
        this.mRenderThreadTid = i;
    }

    public int getCurSchedGroup() {
        return this.mCurSchedGroup;
    }

    public void setCurSchedGroup(int i) {
        this.mCurSchedGroup = i;
    }

    public int getPid() {
        return this.mPid;
    }

    public java.lang.String toString() {
        return this.mPid + "#" + this.mProcessName + "  " + this.mPackageName + "#" + this.mUid;
    }

    public int getUid() {
        return this.mUid;
    }

    public java.lang.String getPackageName() {
        return this.mPackageName;
    }

    public java.lang.String getProcessName() {
        return this.mProcessName;
    }

    public static class Builder {
        private java.lang.String mPackageName;
        private int mPid;
        private java.lang.String mProcessName;
        private int mUid;

        public com.cvte.server.performance.bean.ProcInfo.Builder setPid(int i) {
            this.mPid = i;
            return this;
        }

        public com.cvte.server.performance.bean.ProcInfo.Builder setUid(int i) {
            this.mUid = i;
            return this;
        }

        public com.cvte.server.performance.bean.ProcInfo.Builder setPackageName(java.lang.String str) {
            this.mPackageName = str;
            return this;
        }

        public com.cvte.server.performance.bean.ProcInfo.Builder setProcessName(java.lang.String str) {
            this.mProcessName = str;
            return this;
        }

        public com.cvte.server.performance.bean.ProcInfo build() {
            return new com.cvte.server.performance.bean.ProcInfo(this);
        }
    }
}
