package com.cvte.server.provider;

/* JADX INFO: loaded from: classes.dex */
public class ConfigProvider implements com.cvte.server.ICtvGetDataDefine {
    private static final java.lang.String CONFIG_FILE_PATH;
    private static final java.lang.String CONFIG_FILE_PATH_ENCRYPTION;
    private static final java.lang.String DEFAULT_CONFIG_FILE_PATH = "/system/etc/central_control/performance_config.xml";
    private static final java.lang.String DEFAULT_CONFIG_FILE_PATH_ENCRYPTION = "/system/etc/central_control/performance_config.xml.enc";
    private static final java.lang.String KEY_SYSTEM_CONFIGURATION = "system_configuration";
    private static final java.lang.String MENU_CONFIG_DIR_PATH;
    private static final java.lang.String TAG = "ConfigProvider";
    private static final boolean USE_ENCRYPTION = false;
    private volatile com.cvte.server.provider.xml.Project mProject;

    static {
        java.lang.String str = android.os.SystemProperties.get("ro.cvte.config.path", "/system/etc/menu_config_xml");
        MENU_CONFIG_DIR_PATH = str;
        CONFIG_FILE_PATH = str + "/performance_config.xml";
        CONFIG_FILE_PATH_ENCRYPTION = str + "/performance_config.xml.enc";
    }

    public java.lang.Object getData(int i, java.lang.String... strArr) {
        com.cvte.server.provider.xml.Project project;
        if (i == 2006) {
            java.lang.String str = strArr[0];
            com.cvte.server.provider.xml.Project project2 = getProject();
            if (project2 == null) {
                return new java.util.ArrayList();
            }
            return project2.getScenes().getOrDefault(str, new java.util.ArrayList());
        }
        if (i != 2007 || (project = getProject()) == null || project.getConfigByName(strArr[0]) == null || project.getConfigByName(strArr[0]).getChildConfigByName(strArr[1]) == null) {
            return null;
        }
        return project.getConfigByName(strArr[0]).getChildConfigByName(strArr[1]);
    }

    public synchronized com.cvte.server.provider.xml.Project getProject() {
        try {
            if (this.mProject == null) {
                tryLoadProjectXml();
            }
        } catch (java.lang.Throwable th) {
            throw th;
        }
        return this.mProject;
    }

    public com.cvte.server.provider.xml.Config getSystemConfig() {
        com.cvte.server.provider.xml.Project project = getProject();
        if (project == null) {
            return null;
        }
        return project.getConfigByName(KEY_SYSTEM_CONFIGURATION);
    }

    private void tryLoadProjectXml() {
        if (this.mProject != null) {
            return;
        }
        this.mProject = loadProjectXml();
        if (this.mProject != null) {
            com.cvte.server.utils.LLog.i(TAG, "LoadProjectXml Success, attribute : " + this.mProject.getAttributes());
        }
    }

    private boolean isFileExists(java.lang.String str) {
        if (str == null || str.isEmpty()) {
            return USE_ENCRYPTION;
        }
        java.io.File file = new java.io.File(str);
        if (file.exists() && file.isFile()) {
            return true;
        }
        return USE_ENCRYPTION;
    }

    private com.cvte.server.provider.xml.Project loadProjectXml() {
        android.os.Trace.traceBegin(64L, "loadProjectXml");
        java.lang.String str = CONFIG_FILE_PATH;
        if (!isFileExists(str)) {
            str = DEFAULT_CONFIG_FILE_PATH;
        }
        isFileExists(CONFIG_FILE_PATH_ENCRYPTION);
        try {
            return com.cvte.server.provider.xml.XmlUtil.parser(new java.io.FileInputStream(str));
        } catch (java.io.FileNotFoundException e) {
            com.cvte.server.utils.LLog.w(TAG, "loadProjectXml", e);
            return null;
        } finally {
            android.os.Trace.traceEnd(64L);
        }
    }

    public java.util.List<java.lang.String> getBlackWhiteList(java.lang.String str) {
        java.util.ArrayList arrayList = new java.util.ArrayList();
        com.cvte.server.provider.xml.Project project = getProject();
        if (project == null) {
            com.cvte.server.utils.LLog.w(TAG, "getList project was null.");
            return arrayList;
        }
        com.cvte.server.provider.xml.Config configByName = project.getConfigByName("cvte_white_black_list");
        if (configByName == null) {
            com.cvte.server.utils.LLog.w(TAG, "getList cvte_white_black_list not find config.");
            return arrayList;
        }
        com.cvte.server.provider.xml.Config childConfigByName = configByName.getChildConfigByName(str);
        if (childConfigByName == null) {
            com.cvte.server.utils.LLog.w(TAG, "getList " + str + " not find config.");
            return arrayList;
        }
        java.util.Iterator<com.cvte.server.provider.xml.Item> it = childConfigByName.getItems().iterator();
        while (it.hasNext()) {
            arrayList.add(it.next().getText());
        }
        return arrayList;
    }

    public boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter) {
        if (!"print_config".equals(str)) {
            return USE_ENCRYPTION;
        }
        com.cvte.server.provider.xml.Project project = getProject();
        if (project == null) {
            printWriter.println("Project was null.");
            return true;
        }
        printWriter.println("Project Attribute : " + project.getAttributes());
        java.util.Map<java.lang.String, com.cvte.server.provider.xml.Config> configs = project.getConfigs();
        printWriter.println("------------Config Start------------");
        for (java.util.Map.Entry<java.lang.String, com.cvte.server.provider.xml.Config> entry : configs.entrySet()) {
            printWriter.println("name : " + entry.getKey());
            com.cvte.server.provider.xml.Config value = entry.getValue();
            for (com.cvte.server.provider.xml.Item item : value.getItems()) {
                printWriter.println("    item#" + item.getAttributes() + " " + item.getValue());
            }
            for (java.util.Map.Entry<java.lang.String, com.cvte.server.provider.xml.Config> entry2 : value.getChildConfigs().entrySet()) {
                printWriter.println("    name : " + entry2.getKey());
                for (com.cvte.server.provider.xml.Item item2 : entry2.getValue().getItems()) {
                    printWriter.println("        item#" + item2.getAttributes() + " " + item2.getValue());
                }
            }
        }
        printWriter.println("------------Config   End------------");
        printWriter.println("------------Scene Start------------");
        for (java.util.Map.Entry<java.lang.String, java.util.List<com.cvte.server.provider.xml.Scene>> entry3 : project.getScenes().entrySet()) {
            printWriter.println("name : " + entry3.getKey());
            for (com.cvte.server.provider.xml.Scene scene : entry3.getValue()) {
                printWriter.println("    scene#" + scene.getAttributes());
                for (com.cvte.server.provider.xml.Condition condition : scene.getConditions()) {
                    printWriter.println("        Condition#" + condition.getAttributes());
                    for (com.cvte.server.provider.xml.Action action : condition.getActions()) {
                        printWriter.println("            Action#" + action.getAttributes() + " " + action.getValue());
                        for (com.cvte.server.provider.xml.Item item3 : action.getItems()) {
                            printWriter.println("                Item#" + item3.getAttributes() + " " + item3.getValue());
                        }
                    }
                }
            }
        }
        printWriter.println("------------Scene   End------------");
        return true;
    }

    public void reload() {
        synchronized (this) {
            this.mProject = null;
            tryLoadProjectXml();
        }
    }
}
