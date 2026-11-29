package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class DetectVideoPlayAction extends com.cvte.server.performance.handle.BaseHandle implements com.cvte.server.performance.handle.IHandleAction, com.cvte.server.ICtvGetDataDefine {
    private boolean mWorked = false;

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        if (map.get("start_detect_video_decod") == null) {
            if (this.mWorked) {
                this.mWorked = false;
                com.cvte.os.CtvManager.reportEvent(com.cvte.server.ICtvGetDataDefine.WHAT_REPORT_STOP_DETECT_VIDEO_PLAY, (android.os.IBinder) null, (android.os.Bundle) null);
                return;
            }
            return;
        }
        if (this.mWorked) {
            return;
        }
        this.mWorked = true;
        com.cvte.os.CtvManager.reportEvent(com.cvte.server.ICtvGetDataDefine.WHAT_REPORT_START_DETECT_VIDEO_PLAY, (android.os.IBinder) null, (android.os.Bundle) null);
    }
}
