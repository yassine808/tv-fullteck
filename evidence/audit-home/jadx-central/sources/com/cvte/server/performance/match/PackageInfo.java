package com.cvte.server.performance.match;

/* JADX INFO: loaded from: classes.dex */
public class PackageInfo extends com.cvte.server.performance.match.IMatch {
    public static final java.lang.String KEY = "pre_package_name";

    public PackageInfo(com.cvte.server.provider.xml.Condition condition) {
        super(condition);
    }

    @Override // com.cvte.server.performance.match.IMatch
    public boolean match() {
        java.lang.String attributeValue = this.mCondition.getAttributeValue(KEY, "");
        if ("".equals(attributeValue)) {
            return true;
        }
        java.lang.Object data = getData(com.cvte.server.ICtvGetDataDefine.WHAT_GET_PREV_PACKAGENAME, new java.lang.String[0]);
        if (data == null) {
            return false;
        }
        return attributeValue.equals((java.lang.String) data);
    }
}
