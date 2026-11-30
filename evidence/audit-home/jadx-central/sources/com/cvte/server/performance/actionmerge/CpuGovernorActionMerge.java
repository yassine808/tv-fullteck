package com.cvte.server.performance.actionmerge;

/* JADX INFO: loaded from: classes.dex */
public class CpuGovernorActionMerge implements com.cvte.server.performance.actionmerge.IActionMerge {
    @Override // com.cvte.server.performance.actionmerge.IActionMerge
    public com.cvte.server.provider.xml.Action merge(com.cvte.server.provider.xml.Action action, com.cvte.server.provider.xml.Action action2) {
        java.lang.String text = action.getText();
        java.lang.String text2 = action2.getText();
        if (com.cvte.server.utils.TextUtils.isEmpty(text)) {
            return action2;
        }
        return (com.cvte.server.utils.TextUtils.isEmpty(text2) || text.equals("performance")) ? action : action2;
    }
}
