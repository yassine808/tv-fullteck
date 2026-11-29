package com.cvte.server.utils;

/* JADX INFO: loaded from: classes.dex */
public class BlackWhiteListAlways {
    private static com.cvte.server.utils.BlackWhiteListAlways INSTANCE;
    private android.util.ArrayMap<java.lang.String, java.util.List<java.lang.String>> mAlwaysMap = new android.util.ArrayMap<>();
    private static final java.util.List<java.lang.String> LIST_BOOT_RECEIVER_WHITE_LIST_PACKAGES = new java.util.ArrayList(java.util.Arrays.asList("com.android.rkpdapp", "com.android.providers.tv"));
    private static final java.util.List<java.lang.String> LIST_BACKGROUD_KILL_WHITE_PACKAGES = new java.util.ArrayList(java.util.Arrays.asList("com.android.rkpdapp", "com.android.providers.tv"));
    private static final java.util.List<java.lang.String> LIST_KEEPLIVE_WHITE_PACKAGES = new java.util.ArrayList(java.util.Arrays.asList("com.android.rkpdapp"));
    private static final java.util.List<java.lang.String> LIST_NOT_FOCUSED_ACTIVITYS = new java.util.ArrayList(java.util.Arrays.asList("com.google.android.apps.tvsearch.app.launch.trampoline.SearchActivityTrampoline"));

    private BlackWhiteListAlways() {
        initList();
        this.mAlwaysMap.put("startup", LIST_BOOT_RECEIVER_WHITE_LIST_PACKAGES);
        this.mAlwaysMap.put("cache", LIST_BACKGROUD_KILL_WHITE_PACKAGES);
        this.mAlwaysMap.put("keeplive", LIST_KEEPLIVE_WHITE_PACKAGES);
        this.mAlwaysMap.put("not_focused_activity", LIST_NOT_FOCUSED_ACTIVITYS);
    }

    public static com.cvte.server.utils.BlackWhiteListAlways getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new com.cvte.server.utils.BlackWhiteListAlways();
        }
        return INSTANCE;
    }

    public synchronized java.util.List<java.lang.String> addBlackWhiteListAlways(java.util.List<java.lang.String> list, java.lang.String str) {
        java.util.List<java.lang.String> list2 = this.mAlwaysMap.get(str);
        if (list2 == null || list2.size() == 0) {
            return list;
        }
        list.addAll(list2);
        return new java.util.ArrayList(new java.util.HashSet(list));
    }

    private void initList() {
        if (com.cvte.server.utils.ConstValues.CVT_EN_YOUTUBE_CERT_CONFIG) {
            java.util.List<java.lang.String> list = LIST_BOOT_RECEIVER_WHITE_LIST_PACKAGES;
            list.add("com.mediatek.dialservice");
            list.add("com.mediatek.network");
            java.util.List<java.lang.String> list2 = LIST_BACKGROUD_KILL_WHITE_PACKAGES;
            list2.add("com.mediatek.dialservice");
            list2.add("com.mediatek.network");
            java.util.List<java.lang.String> list3 = LIST_KEEPLIVE_WHITE_PACKAGES;
            list3.add("com.mediatek.dialservice");
            list3.add("com.mediatek.network");
        }
        if (com.cvte.server.utils.ConstValues.CVT_EN_RKPD_KEEP_LIVE) {
            return;
        }
        LIST_KEEPLIVE_WHITE_PACKAGES.remove("com.android.rkpdapp");
    }
}
