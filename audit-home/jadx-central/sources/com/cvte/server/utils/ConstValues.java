package com.cvte.server.utils;

/* JADX INFO: loaded from: classes.dex */
public final class ConstValues {
    public static final int CVT_DISABLE_APP_DONT_SEND_BROADCAST = 16;
    public static final boolean CVT_EN_YOUTUBE_CERT_CONFIG = android.os.SystemProperties.get("ro.CVT_EN_YOUTUBE_CERT_CONFIG", "0").equals("1");
    public static final boolean CVT_EN_RKPD_KEEP_LIVE = android.os.SystemProperties.get("ro.CVT_EN_RKPD_KEEP_LIVE", "1").equals("1");
    public static final java.lang.String DDR_SIZE = android.os.SystemProperties.get("ro.cvte.ddr", "unknow");
    public static final boolean CVT_EN_FOCUSHELPER_ON = android.os.SystemProperties.get("ro.CVT_EN_FOCUSHELPER", "0").equals("1");
    public static final java.lang.String PLATFORM = android.os.SystemProperties.get("persist.vendor.platform", "aml");
    public static final boolean CVT_EN_FORCE_STOP_AIR_PLAY = android.os.SystemProperties.get("ro.CVT_EN_FORCE_STOP_AIR_PLAY", "0").equals("1");
    public static final boolean CVT_EN_HOTEL_MODE = android.os.SystemProperties.get("ro.CVT_EN_HOTEL_MODE", "0").equals("1");
}
