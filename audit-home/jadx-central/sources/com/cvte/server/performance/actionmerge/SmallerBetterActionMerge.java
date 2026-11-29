package com.cvte.server.performance.actionmerge;

/* JADX INFO: loaded from: classes.dex */
public class SmallerBetterActionMerge implements com.cvte.server.performance.actionmerge.IActionMerge {
    @Override // com.cvte.server.performance.actionmerge.IActionMerge
    public com.cvte.server.provider.xml.Action merge(com.cvte.server.provider.xml.Action action, com.cvte.server.provider.xml.Action action2) {
        java.lang.String strTrim = action.getText().trim();
        java.lang.String strTrim2 = action2.getText().trim();
        int i = com.cvte.server.provider.xml.XmlUtil.parserInt(strTrim, -1);
        int i2 = com.cvte.server.provider.xml.XmlUtil.parserInt(strTrim2, -1);
        if (-1 == i || -1 == i2) {
            return -1 == i ? action2 : action;
        }
        return i < i2 ? action : action2;
    }
}
