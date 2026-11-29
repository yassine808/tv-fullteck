package com.cvte.server.performance.match;

/* JADX INFO: loaded from: classes.dex */
public class DecoderRate extends com.cvte.server.performance.match.IMatch {
    public static final java.lang.String KEY = "decoder_frame_rate";

    public DecoderRate(com.cvte.server.provider.xml.Condition condition) {
        super(condition);
    }

    @Override // com.cvte.server.performance.match.IMatch
    public boolean match() {
        int intAttributeValue = this.mCondition.getIntAttributeValue(KEY, -1);
        if (-1 == intAttributeValue) {
            return true;
        }
        java.lang.Object data = getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_DECODER_FRAME_RATE, new java.lang.String[0]);
        return data != null && intAttributeValue == java.lang.Integer.parseInt(java.lang.String.valueOf(data));
    }
}
