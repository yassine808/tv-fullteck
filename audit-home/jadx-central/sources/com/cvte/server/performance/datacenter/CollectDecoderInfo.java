package com.cvte.server.performance.datacenter;

/* JADX INFO: loaded from: classes.dex */
public class CollectDecoderInfo extends com.cvte.server.performance.datacenter.BaseData {
    private static final long DELAY_DETECT_TIME = 2000;
    private java.util.concurrent.atomic.AtomicBoolean mIsStopDetectVideo;
    private java.lang.Runnable mRunnable;

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public void onBootPhase(int i) {
    }

    public CollectDecoderInfo(android.content.Context context) {
        super(context);
        this.mIsStopDetectVideo = new java.util.concurrent.atomic.AtomicBoolean(true);
        this.mRunnable = new java.lang.Runnable() { // from class: com.cvte.server.performance.datacenter.CollectDecoderInfo.1
            @Override // java.lang.Runnable
            public void run() {
                com.cvte.server.performance.datacenter.CollectDecoderInfo.this.collectData.parseDecoderInfo();
                if (!com.cvte.server.performance.datacenter.CollectDecoderInfo.this.mIsStopDetectVideo.get()) {
                    com.cvte.server.utils.AsyncHandler.postIo(com.cvte.server.performance.datacenter.CollectDecoderInfo.this.mRunnable, com.cvte.server.performance.datacenter.CollectDecoderInfo.DELAY_DETECT_TIME);
                } else {
                    com.cvte.server.utils.AsyncHandler.getHandler("io_async").removeCallbacks(com.cvte.server.performance.datacenter.CollectDecoderInfo.this.mRunnable);
                    com.cvte.server.performance.datacenter.CollectDecoderInfo.this.collectData.stopDetectionCodec();
                }
            }
        };
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public void reportEvent(int i, android.os.IBinder iBinder, android.os.Bundle bundle) {
        if (i != 2004) {
            if (i != 2005) {
                return;
            }
            this.mIsStopDetectVideo.set(true);
        } else if (this.mIsStopDetectVideo.get()) {
            this.mIsStopDetectVideo.set(false);
            com.cvte.server.utils.AsyncHandler.getHandler("io_async").removeCallbacks(this.mRunnable);
            com.cvte.server.utils.AsyncHandler.postIo(this.mRunnable, DELAY_DETECT_TIME);
        }
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public java.lang.Object getData(int i, java.lang.String... strArr) {
        return this.collectData.getData(i);
    }

    @Override // com.cvte.server.performance.datacenter.BaseData, com.cvte.server.performance.datacenter.IDataCallback
    public boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter) {
        if ("start_detect_video_play".equals(str)) {
            return false;
        }
        "".equals(str);
        return false;
    }
}
