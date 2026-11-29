package com.cvte.server.provider.xml;

/* JADX INFO: loaded from: classes.dex */
public class Condition extends com.cvte.server.provider.xml.XmlBase {
    private java.util.List<com.cvte.server.provider.xml.Action> mActions = new java.util.ArrayList();

    public java.util.List<com.cvte.server.provider.xml.Action> getActions() {
        return this.mActions;
    }

    @Override // com.cvte.server.provider.xml.XmlBase
    protected void parseNewItem(org.xmlpull.v1.XmlPullParser xmlPullParser, java.lang.String str, com.cvte.server.provider.xml.Project project) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException {
        com.cvte.server.provider.xml.Action action;
        if (!"action".equals(str) || (action = (com.cvte.server.provider.xml.Action) com.cvte.server.provider.xml.XmlUtil.parser(xmlPullParser, com.cvte.server.provider.xml.Action.class, project)) == null) {
            return;
        }
        this.mActions.add(action);
    }

    public boolean isDefault() {
        return getBooleanAttributeValue("default", false);
    }
}
