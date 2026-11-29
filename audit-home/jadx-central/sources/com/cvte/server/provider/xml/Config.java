package com.cvte.server.provider.xml;

/* JADX INFO: loaded from: classes.dex */
public class Config extends com.cvte.server.provider.xml.XmlBase {
    private java.util.Map<java.lang.String, com.cvte.server.provider.xml.Config> mChildrenConfig = new java.util.HashMap();
    private java.util.List<com.cvte.server.provider.xml.Item> mItems = new java.util.ArrayList();

    public com.cvte.server.provider.xml.Config getChildConfigByName(java.lang.String str) {
        return this.mChildrenConfig.get(str);
    }

    public java.util.Map<java.lang.String, com.cvte.server.provider.xml.Config> getChildConfigs() {
        return this.mChildrenConfig;
    }

    public java.util.List<com.cvte.server.provider.xml.Item> getItems() {
        return this.mItems;
    }

    @Override // com.cvte.server.provider.xml.XmlBase
    protected void parseNewItem(org.xmlpull.v1.XmlPullParser xmlPullParser, java.lang.String str, com.cvte.server.provider.xml.Project project) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException {
        com.cvte.server.provider.xml.Config config;
        if ("item".equals(str)) {
            com.cvte.server.provider.xml.Item item = (com.cvte.server.provider.xml.Item) com.cvte.server.provider.xml.XmlUtil.parser(xmlPullParser, com.cvte.server.provider.xml.Item.class, project);
            if (item == null) {
                return;
            }
            this.mItems.add(item);
            return;
        }
        if (!"config".equals(str) || (config = (com.cvte.server.provider.xml.Config) com.cvte.server.provider.xml.XmlUtil.parser(xmlPullParser, com.cvte.server.provider.xml.Config.class, project)) == null) {
            return;
        }
        this.mChildrenConfig.put(config.getName(), config);
    }
}
