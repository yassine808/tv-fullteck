package com.cvte.server.performance.actionmerge;

/* JADX INFO: loaded from: classes.dex */
public class DefaultActionMerge implements com.cvte.server.performance.actionmerge.IActionMerge {
    @Override // com.cvte.server.performance.actionmerge.IActionMerge
    public com.cvte.server.provider.xml.Action merge(com.cvte.server.provider.xml.Action action, com.cvte.server.provider.xml.Action action2) {
        com.cvte.server.provider.xml.Action action3 = action.getItems().size() > action2.getItems().size() ? action : action2;
        java.util.ArrayList arrayList = new java.util.ArrayList();
        arrayList.addAll(action3.getItems());
        if (action3 == action) {
            action = action2;
        }
        for (com.cvte.server.provider.xml.Item item : action.getItems()) {
            if (!arrayList.contains(item)) {
                arrayList.add(item);
            }
        }
        return com.cvte.server.provider.xml.Action.create(action3.getAttributes(), action3.getText(), arrayList);
    }
}
