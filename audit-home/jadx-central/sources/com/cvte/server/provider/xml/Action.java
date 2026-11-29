package com.cvte.server.provider.xml;

/* JADX INFO: loaded from: classes.dex */
public class Action extends com.cvte.server.provider.xml.XmlBase {
    private java.util.List<com.cvte.server.provider.xml.Item> mItems = new java.util.ArrayList();

    @Override // com.cvte.server.provider.xml.XmlBase
    protected void parseNewItem(org.xmlpull.v1.XmlPullParser xmlPullParser, java.lang.String str, com.cvte.server.provider.xml.Project project) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException {
        com.cvte.server.provider.xml.Item item;
        if (!"item".equals(str) || (item = (com.cvte.server.provider.xml.Item) com.cvte.server.provider.xml.XmlUtil.parser(xmlPullParser, com.cvte.server.provider.xml.Item.class, project)) == null) {
            return;
        }
        this.mItems.add(item);
    }

    public java.lang.String getValue() {
        return getText();
    }

    public java.util.List<com.cvte.server.provider.xml.Item> getItems() {
        return this.mItems;
    }

    public static com.cvte.server.provider.xml.Action create(java.util.Map<java.lang.String, java.lang.String> map, java.lang.String str, java.util.List<com.cvte.server.provider.xml.Item> list) {
        com.cvte.server.provider.xml.Action action = new com.cvte.server.provider.xml.Action();
        action.mItems = list;
        action.mAttribute = map;
        action.mText = str;
        return action;
    }
}
