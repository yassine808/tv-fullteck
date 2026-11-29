package com.cvte.server;

/* JADX INFO: loaded from: classes.dex */
public interface ICtvGetDataDefine extends com.cvte.os.ICtvDataDefine {
    public static final java.lang.String DEFAULT_EMPTY_TEXT_VALUE = "";
    public static final int DEFAULT_ONE_VALUE = -1;
    public static final int[] DEFAULT_TWO_INT = {-1, -1};
    public static final java.lang.String PROPERTY_CURRENT_APK = "persist.sys.current.apk";
    public static final java.lang.String PROPERTY_CURRENT_CLASS = "persist.sys.current.class";
    public static final java.lang.String PROPERTY_CVT_IN_LAUNCHER = "persist.sys.CVT_IN_LAUNCHER";
    public static final java.lang.String PROPERTY_PREV_APK = "persist.sys.prev.apk";
    public static final java.lang.String PROPERTY_PREV_CLASS = "persist.sys.prev.class";
    public static final java.lang.String SOURCE_NAME_ATV = "ATV";
    public static final java.lang.String SOURCE_NAME_AV = "AV";
    public static final java.lang.String SOURCE_NAME_AV2 = "AV2";
    public static final java.lang.String SOURCE_NAME_DTV = "DTV";
    public static final java.lang.String SOURCE_NAME_HDMI = "HDMI";
    public static final java.lang.String SOURCE_NAME_HDMI2 = "HDMI2";
    public static final java.lang.String SOURCE_NAME_HDMI3 = "HDMI3";
    public static final java.lang.String SOURCE_NAME_VGA = "VGA";
    public static final int WHAT_CPUSET_RESTRICTED_APP_NAME_CHANGE = 2014;
    public static final int WHAT_GET_CONFIG_BY_TYPE = 2007;
    public static final int WHAT_GET_CURRENT_CLASSNAME = 2011;
    public static final int WHAT_GET_CURRENT_INPUTSOURCE_NAME = 2008;
    public static final int WHAT_GET_CURRENT_PACKAGENAME = 2010;
    public static final int WHAT_GET_DECODER_FRAME_RATE = 2002;
    public static final int WHAT_GET_DECODER_FRAME_RESOLUTION = 2001;
    public static final int WHAT_GET_PREV_CLASSNAME = 2013;
    public static final int WHAT_GET_PREV_PACKAGENAME = 2012;
    public static final int WHAT_GET_PROCESS_PID_BY_PROCESS_NAME = 2003;
    public static final int WHAT_GET_PROC_INFO_BY_PID = 2015;
    public static final int WHAT_GET_SCENES_BY_TYPE = 2006;
    public static final int WHAT_REPORT_FORCE_STOP_APP_ON_HOME_PRESS = 2018;
    public static final int WHAT_REPORT_KEY_OPTIMIZATION_CHANGE = 2016;
    public static final int WHAT_REPORT_SCHED_OTHER_HIGHEST_PRIORITY_LIST_CHANGE = 2017;
    public static final int WHAT_REPORT_START_DETECT_VIDEO_PLAY = 2004;
    public static final int WHAT_REPORT_STOP_DETECT_VIDEO_PLAY = 2005;
    public static final int WHAT_REPORT_UI_REAL_TIME_SCHED_LIST_CHANGE = 2009;
}
