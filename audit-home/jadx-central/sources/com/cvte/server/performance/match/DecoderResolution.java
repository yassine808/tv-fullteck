package com.cvte.server.performance.match;

/* JADX INFO: loaded from: classes.dex */
public class DecoderResolution extends com.cvte.server.performance.match.IMatch {
    public static final java.lang.String KEY = "decoder_resolution";

    public DecoderResolution(com.cvte.server.provider.xml.Condition condition) {
        super(condition);
    }

    @Override // com.cvte.server.performance.match.IMatch
    public boolean match() {
        java.lang.String attributeValue = this.mCondition.getAttributeValue(KEY, "");
        if (attributeValue == "") {
            return true;
        }
        java.lang.Object data = getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_DECODER_FRAME_RESOLUTION, new java.lang.String[0]);
        if (data == null) {
            return false;
        }
        return attributeValue.equals((java.lang.String) data);
    }
}
