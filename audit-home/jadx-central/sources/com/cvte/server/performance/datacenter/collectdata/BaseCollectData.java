package com.cvte.server.performance.datacenter.collectdata;

/* JADX INFO: loaded from: classes.dex */
public abstract class BaseCollectData implements com.cvte.server.ICtvGetDataDefine {
    public abstract java.lang.Object getData(int i);

    public abstract java.util.Map<java.lang.String, java.lang.String> parseDecoderInfo();

    public void stopDetectionCodec() {
    }
}
