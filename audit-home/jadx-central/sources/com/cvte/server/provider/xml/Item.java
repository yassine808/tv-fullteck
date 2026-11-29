package com.cvte.server.provider.xml;

/* JADX INFO: loaded from: classes.dex */
public class Item extends com.cvte.server.provider.xml.XmlBase {
    @Override // com.cvte.server.provider.xml.XmlBase
    protected void parseNewItem(org.xmlpull.v1.XmlPullParser xmlPullParser, java.lang.String str, com.cvte.server.provider.xml.Project project) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException {
    }

    public boolean equals(java.lang.Object obj) {
        if (obj == null) {
            return false;
        }
        if (this == obj) {
            return true;
        }
        if (obj.getClass() != com.cvte.server.provider.xml.Item.class) {
            return false;
        }
        com.cvte.server.provider.xml.Item item = (com.cvte.server.provider.xml.Item) obj;
        return item.getText().equals(getText()) && item.getAttributes().equals(getAttributes());
    }

    public java.lang.String getValue() {
        return getText();
    }

    public static com.cvte.server.provider.xml.Item create(java.util.Map<java.lang.String, java.lang.String> map, java.lang.String str) {
        com.cvte.server.provider.xml.Item item = new com.cvte.server.provider.xml.Item();
        item.mAttribute = map;
        item.mText = str;
        return item;
    }
}
