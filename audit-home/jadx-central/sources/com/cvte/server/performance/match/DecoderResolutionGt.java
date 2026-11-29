package com.cvte.server.performance.match;

/* JADX INFO: loaded from: classes.dex */
public class DecoderResolutionGt extends com.cvte.server.performance.match.IMatch {
    public static final java.lang.String KEY = "decoder_resolution_gt";
    private final java.lang.String TAG;

    public DecoderResolutionGt(com.cvte.server.provider.xml.Condition condition) {
        super(condition);
        this.TAG = "DecoderResolutionGt";
    }

    @Override // com.cvte.server.performance.match.IMatch
    public boolean match() {
        int[] iArr;
        com.cvte.server.provider.xml.Condition condition = this.mCondition;
        int[] iArr2 = com.cvte.server.ICtvGetDataDefine.DEFAULT_TWO_INT;
        int[] intArrayAttributeValue = condition.getIntArrayAttributeValue(KEY, iArr2);
        if (intArrayAttributeValue == iArr2) {
            return true;
        }
        java.lang.Object data = getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_DECODER_FRAME_RESOLUTION, new java.lang.String[0]);
        return (data == null || (iArr = com.cvte.server.provider.xml.XmlUtil.parserIntArray((java.lang.String) data, iArr2)) == iArr2 || iArr[0] * iArr[1] < intArrayAttributeValue[0] * intArrayAttributeValue[1]) ? false : true;
    }
}
