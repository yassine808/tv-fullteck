package com.cvte.server.provider.xml;

/* JADX INFO: loaded from: classes.dex */
public class Scene extends com.cvte.server.provider.xml.XmlBase {
    private java.util.List<com.cvte.server.provider.xml.Condition> mConditions = new java.util.ArrayList();

    public java.lang.String getType() {
        return getAttributeValue("type", null);
    }

    public java.util.List<com.cvte.server.provider.xml.Condition> getConditions() {
        return this.mConditions;
    }

    @Override // com.cvte.server.provider.xml.XmlBase
    public java.lang.String getName() {
        return getAttributeValue(com.cvte.server.provider.xml.XmlBase.ATTR_ITEM_NAME);
    }

    public boolean equals(java.lang.Object obj) {
        if (obj == null) {
            return false;
        }
        if (this == obj) {
            return true;
        }
        if (obj.getClass() == com.cvte.server.provider.xml.Scene.class) {
            return ((com.cvte.server.provider.xml.Scene) obj).getAttributes().equals(getAttributes());
        }
        return false;
    }

    public java.lang.String getPackageName() {
        return getAttributeValue("package_name", "");
    }

    public java.lang.String getActivityName() {
        return getAttributeValue("activity_name", "");
    }

    @Override // com.cvte.server.provider.xml.XmlBase
    protected void parseNewItem(org.xmlpull.v1.XmlPullParser xmlPullParser, java.lang.String str, com.cvte.server.provider.xml.Project project) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException {
        com.cvte.server.provider.xml.Condition condition;
        if (!"condition".equals(str) || (condition = (com.cvte.server.provider.xml.Condition) com.cvte.server.provider.xml.XmlUtil.parser(xmlPullParser, com.cvte.server.provider.xml.Condition.class, project)) == null) {
            return;
        }
        this.mConditions.add(condition);
    }
}
