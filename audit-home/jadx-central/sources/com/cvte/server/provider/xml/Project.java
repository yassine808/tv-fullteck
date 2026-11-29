package com.cvte.server.provider.xml;

/* JADX INFO: loaded from: classes.dex */
public class Project extends com.cvte.server.provider.xml.XmlBase {
    private java.util.Map<java.lang.String, java.util.List<com.cvte.server.provider.xml.Scene>> mScenes = new java.util.HashMap();
    private java.util.Map<java.lang.String, com.cvte.server.provider.xml.Config> mConfigs = new java.util.HashMap();

    public com.cvte.server.provider.xml.Config getConfigByName(java.lang.String str) {
        return this.mConfigs.get(str);
    }

    public java.util.Map<java.lang.String, java.util.List<com.cvte.server.provider.xml.Scene>> getScenes() {
        return this.mScenes;
    }

    public java.util.Map<java.lang.String, com.cvte.server.provider.xml.Config> getConfigs() {
        return this.mConfigs;
    }

    @Override // com.cvte.server.provider.xml.XmlBase
    protected void parseNewItem(org.xmlpull.v1.XmlPullParser xmlPullParser, java.lang.String str, com.cvte.server.provider.xml.Project project) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException {
        com.cvte.server.provider.xml.Config config;
        if ("scene".equals(str)) {
            com.cvte.server.provider.xml.Scene scene = (com.cvte.server.provider.xml.Scene) com.cvte.server.provider.xml.XmlUtil.parser(xmlPullParser, com.cvte.server.provider.xml.Scene.class, this);
            if (scene == null) {
                return;
            }
            java.lang.String type = scene.getType();
            if (com.cvte.server.provider.xml.XmlUtil.isEmpty(type)) {
                return;
            }
            java.util.List<com.cvte.server.provider.xml.Scene> arrayList = this.mScenes.get(type);
            if (arrayList == null) {
                arrayList = new java.util.ArrayList<>();
                this.mScenes.put(type, arrayList);
            }
            arrayList.add(scene);
            return;
        }
        if (!"config".equals(str) || (config = (com.cvte.server.provider.xml.Config) com.cvte.server.provider.xml.XmlUtil.parser(xmlPullParser, com.cvte.server.provider.xml.Config.class, this)) == null) {
            return;
        }
        this.mConfigs.put(config.getName(), config);
    }
}
