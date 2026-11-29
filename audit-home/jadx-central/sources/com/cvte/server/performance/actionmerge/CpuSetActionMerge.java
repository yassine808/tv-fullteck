package com.cvte.server.performance.actionmerge;

/* JADX INFO: loaded from: classes.dex */
public class CpuSetActionMerge implements com.cvte.server.performance.actionmerge.IActionMerge {
    private static final java.lang.String KEY_PATH = "path";

    @Override // com.cvte.server.performance.actionmerge.IActionMerge
    public com.cvte.server.provider.xml.Action merge(com.cvte.server.provider.xml.Action action, com.cvte.server.provider.xml.Action action2) {
        java.util.List<com.cvte.server.provider.xml.Item> items = action.getItems();
        java.util.List<com.cvte.server.provider.xml.Item> items2 = action2.getItems();
        java.util.ArrayList arrayList = new java.util.ArrayList();
        if (items.size() == 0) {
            arrayList.addAll(items2);
        } else if (items2.size() == 0) {
            arrayList.addAll(items);
        } else {
            for (com.cvte.server.provider.xml.Item item : items) {
                java.lang.String attributeValue = item.getAttributeValue(KEY_PATH, null);
                java.lang.String text = item.getText();
                if (!com.cvte.server.utils.TextUtils.isEmpty(attributeValue) && !com.cvte.server.utils.TextUtils.isEmpty(text)) {
                    com.cvte.server.provider.xml.Item itemFindItemByPath = findItemByPath(attributeValue, items2);
                    if (itemFindItemByPath == null) {
                        arrayList.add(item);
                    } else {
                        java.lang.String text2 = item.getText();
                        java.lang.String text3 = itemFindItemByPath.getText();
                        if (com.cvte.server.utils.TextUtils.isEmpty(text2)) {
                            text2 = text3;
                        } else if (!com.cvte.server.utils.TextUtils.isEmpty(text3)) {
                            text2 = text2 + "," + text3;
                        }
                        arrayList.add(com.cvte.server.provider.xml.Item.create(item.getAttributes(), text2));
                    }
                }
            }
            for (com.cvte.server.provider.xml.Item item2 : items2) {
                java.lang.String attributeValue2 = item2.getAttributeValue(KEY_PATH, null);
                java.lang.String text4 = item2.getText();
                if (!com.cvte.server.utils.TextUtils.isEmpty(attributeValue2) && !com.cvte.server.utils.TextUtils.isEmpty(text4) && findItemByPath(attributeValue2, arrayList) == null) {
                    arrayList.add(item2);
                }
            }
        }
        return com.cvte.server.provider.xml.Action.create(action.getAttributes(), action.getText(), arrayList);
    }

    private com.cvte.server.provider.xml.Item findItemByPath(java.lang.String str, java.util.List<com.cvte.server.provider.xml.Item> list) {
        for (com.cvte.server.provider.xml.Item item : list) {
            if (item.getAttributeValue(KEY_PATH, "").equals(str)) {
                return item;
            }
        }
        return null;
    }
}
