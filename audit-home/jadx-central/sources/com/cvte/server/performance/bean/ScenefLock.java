package com.cvte.server.performance.bean;

/* JADX INFO: loaded from: classes.dex */
public class ScenefLock {
    private final long mAcquireTime = android.os.SystemClock.elapsedRealtime();
    private android.os.IBinder mBinder;
    private android.os.IBinder.DeathRecipient mDeathRecipient;
    private long mDuration;
    private com.cvte.server.provider.xml.Scene mScene;

    public com.cvte.server.provider.xml.Scene getScene() {
        return this.mScene;
    }

    public void setScene(com.cvte.server.provider.xml.Scene scene) {
        this.mScene = scene;
    }

    public long getDuration() {
        return this.mDuration;
    }

    public void setDuration(long j) {
        this.mDuration = j;
    }

    public long getAcquireTime() {
        return this.mAcquireTime;
    }

    public android.os.IBinder getBinder() {
        return this.mBinder;
    }

    public void setBinder(android.os.IBinder iBinder) {
        this.mBinder = iBinder;
    }

    public android.os.IBinder.DeathRecipient getDeathRecipient() {
        return this.mDeathRecipient;
    }

    public void setDeathRecipient(android.os.IBinder.DeathRecipient deathRecipient) {
        this.mDeathRecipient = deathRecipient;
    }
}
