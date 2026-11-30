package com.cvte.server.provider.xml;

/* JADX INFO: loaded from: classes.dex */
public abstract class XmlBase {
    public static final java.lang.String ATTR_ITEM_NAME = "name";
    public static final java.lang.String ATTR_ITEM_VALUE = "value";
    public static final java.lang.String DEFAULT_EMPTY_TEXT_VALUE = "";
    protected java.util.Map<java.lang.String, java.lang.String> mAttribute = new java.util.HashMap();
    protected java.lang.String mText = "";

    protected abstract void parseNewItem(org.xmlpull.v1.XmlPullParser xmlPullParser, java.lang.String str, com.cvte.server.provider.xml.Project project) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException;

    public void parserAttribute(org.xmlpull.v1.XmlPullParser xmlPullParser) {
        int attributeCount = xmlPullParser.getAttributeCount();
        for (int i = 0; i < attributeCount; i++) {
            this.mAttribute.put(xmlPullParser.getAttributeName(i), xmlPullParser.getAttributeValue(i));
        }
    }

    protected void setText(java.lang.String str) {
        this.mText = str;
    }

    public java.lang.String getText() {
        return this.mText;
    }

    public java.util.Map<java.lang.String, java.lang.String> getAttributes() {
        return this.mAttribute;
    }

    public java.lang.String getAttributeValue(java.lang.String str) {
        return getAttributeValue(str, null);
    }

    public java.lang.String getAttributeValue(java.lang.String str, java.lang.String str2) {
        java.lang.String str3 = this.mAttribute.get(str);
        return com.cvte.server.provider.xml.XmlUtil.isEmpty(str3) ? str2 : str3;
    }

    public int getIntAttributeValue(java.lang.String str, int i) {
        return com.cvte.server.provider.xml.XmlUtil.parserInt(getAttributeValue(str, java.lang.String.valueOf(i)), i);
    }

    public boolean getBooleanAttributeValue(java.lang.String str, boolean z) {
        return com.cvte.server.provider.xml.XmlUtil.parserBoolean(getAttributeValue(str, java.lang.String.valueOf(z)), z);
    }

    public long getLongAttributeValue(java.lang.String str, long j) {
        return com.cvte.server.provider.xml.XmlUtil.parserLong(getAttributeValue(str, java.lang.String.valueOf(j)), j);
    }

    public int[] getIntArrayAttributeValue(java.lang.String str, int[] iArr) {
        java.lang.String str2 = this.mAttribute.get(str);
        return com.cvte.server.provider.xml.XmlUtil.isEmpty(str2) ? iArr : com.cvte.server.provider.xml.XmlUtil.parserIntArray(str2, iArr);
    }

    public long[] getLongArrayAttributeValue(java.lang.String str, long[] jArr) {
        java.lang.String str2 = this.mAttribute.get(str);
        return com.cvte.server.provider.xml.XmlUtil.isEmpty(str2) ? jArr : com.cvte.server.provider.xml.XmlUtil.parserLongArray(str2, jArr);
    }

    public int[] getIntArrayAttributeValueForAnyLength(java.lang.String str, int[] iArr) {
        java.lang.String str2 = this.mAttribute.get(str);
        if (com.cvte.server.provider.xml.XmlUtil.isEmpty(str2)) {
            return iArr;
        }
        java.lang.String[] strArrSplit = str2.split(":");
        int length = strArrSplit.length;
        int[] iArr2 = new int[length];
        for (int i = 0; i < length; i++) {
            iArr2[i] = com.cvte.server.provider.xml.XmlUtil.parserInt(strArrSplit[i], -1);
        }
        return iArr2;
    }

    public java.lang.String getName() {
        return getAttributeValue(ATTR_ITEM_NAME, "");
    }

    public java.lang.String toString() {
        java.lang.String name = getName();
        if (!com.cvte.server.provider.xml.XmlUtil.isEmpty(name)) {
            return name + " : " + getAttributeValue(ATTR_ITEM_VALUE, "");
        }
        if (!com.cvte.server.provider.xml.XmlUtil.isEmpty(this.mText)) {
            return this.mText;
        }
        return super.toString();
    }
}
