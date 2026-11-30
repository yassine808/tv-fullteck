package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public class CpuSetHandle extends com.cvte.server.performance.handle.BaseHandle {
    private static final java.lang.String KEY = "cpu_set";
    private static final java.lang.String KEY_PATH = "path";
    private static final java.lang.String TAG = "CpuSetHandle";
    private java.util.Map<java.lang.String, java.lang.String> mDefaultValues = new android.util.ArrayMap();
    private java.util.List<com.cvte.server.provider.xml.Item> mSettedItemList = new java.util.ArrayList();

    public CpuSetHandle(android.content.Context context) {
    }

    @Override // com.cvte.server.performance.handle.IHandleAction
    public void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
        com.cvte.server.provider.xml.Action action = map.get(KEY);
        if (action != null) {
            java.util.List<com.cvte.server.provider.xml.Item> items = action.getItems();
            if (items == null || items.size() == 0) {
                resetToDefault();
                return;
            } else {
                setNewValue(items);
                return;
            }
        }
        resetToDefault();
    }

    private void resetToDefault() {
        if (this.mSettedItemList.size() == 0) {
            return;
        }
        com.cvte.server.utils.LLog.v(TAG, "resetToDefault size : " + this.mSettedItemList.size());
        java.util.Iterator<com.cvte.server.provider.xml.Item> it = this.mSettedItemList.iterator();
        while (it.hasNext()) {
            java.lang.String attributeValue = it.next().getAttributeValue(KEY_PATH);
            java.lang.String str = this.mDefaultValues.get(attributeValue);
            com.cvte.server.utils.LLog.v(TAG, "writeDefaultValue " + attributeValue + ":" + str);
            com.cvte.os.CtvNativeManager.writeFile(attributeValue, str);
        }
        this.mSettedItemList.clear();
    }

    private void setNewValue(java.util.List<com.cvte.server.provider.xml.Item> list) {
        if (this.mSettedItemList.size() == 0) {
            java.util.Iterator<com.cvte.server.provider.xml.Item> it = list.iterator();
            while (it.hasNext()) {
                writeItem(it.next());
            }
            return;
        }
        java.util.ArrayList arrayList = new java.util.ArrayList(this.mSettedItemList);
        arrayList.removeAll(list);
        if (arrayList.size() > 0) {
            java.util.Iterator it2 = arrayList.iterator();
            while (it2.hasNext()) {
                java.lang.String attributeValue = ((com.cvte.server.provider.xml.Item) it2.next()).getAttributeValue(KEY_PATH);
                java.lang.String str = this.mDefaultValues.get(attributeValue);
                com.cvte.server.utils.LLog.v(TAG, "writeDefaultValue " + attributeValue + ":" + str);
                com.cvte.os.CtvNativeManager.writeFile(attributeValue, str);
            }
            this.mSettedItemList.removeAll(arrayList);
        }
        for (com.cvte.server.provider.xml.Item item : list) {
            java.lang.String attributeValue2 = item.getAttributeValue(KEY_PATH, null);
            java.lang.String text = item.getText();
            if (!com.cvte.server.utils.TextUtils.isEmpty(attributeValue2) && !com.cvte.server.utils.TextUtils.isEmpty(text) && !this.mSettedItemList.contains(item)) {
                writeItem(item);
            }
        }
    }

    private void writeItem(com.cvte.server.provider.xml.Item item) {
        java.lang.String attributeValue = item.getAttributeValue(KEY_PATH, null);
        java.lang.String text = item.getText();
        if (com.cvte.server.utils.TextUtils.isEmpty(attributeValue) || com.cvte.server.utils.TextUtils.isEmpty(text)) {
            return;
        }
        com.cvte.server.utils.LLog.v(TAG, "writeItem " + attributeValue + ":" + text);
        if (com.cvte.server.utils.TextUtils.isEmpty(this.mDefaultValues.getOrDefault(attributeValue, null))) {
            java.lang.String file = com.cvte.os.CtvNativeManager.readFile(attributeValue);
            if (com.cvte.server.utils.TextUtils.isEmpty(file)) {
                com.cvte.server.utils.LLog.w(TAG, "Read default value empty, path : " + attributeValue);
                return;
            }
            this.mDefaultValues.put(attributeValue, file);
        }
        if (com.cvte.os.CtvNativeManager.writeFile(attributeValue, text) == 0) {
            this.mSettedItemList.add(item);
            return;
        }
        com.cvte.server.utils.LLog.w(TAG, "Write " + attributeValue + ", value : " + text + " failed.");
    }
}
