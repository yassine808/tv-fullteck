package com.cvte.server.performance.datacenter.collectdata;

/* JADX INFO: loaded from: classes.dex */
public class AmlCollectData extends com.cvte.server.performance.datacenter.collectdata.BaseCollectData {
    private static final java.lang.String DECODER_PATH = "/sys/class/vdec/vdec_status";
    private final java.lang.String TAG = "AmlCollectData";
    private java.util.Map<java.lang.String, java.lang.String> decoderInfoMap = new java.util.HashMap();
    private android.content.Context mContext;

    public AmlCollectData(android.content.Context context) {
        this.mContext = context;
    }

    @Override // com.cvte.server.performance.datacenter.collectdata.BaseCollectData
    public java.util.Map<java.lang.String, java.lang.String> parseDecoderInfo() {
        java.lang.String file = com.cvte.os.CtvNativeManager.readFile(DECODER_PATH);
        if (com.cvte.server.utils.TextUtils.isEmpty(file)) {
            synchronized (this) {
                try {
                    com.cvte.server.utils.LLog.v("AmlCollectData", "Read decoder empty, path : /sys/class/vdec/vdec_status");
                    if (this.decoderInfoMap.size() > 0) {
                        this.decoderInfoMap.clear();
                        ((com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class)).refreshScenes();
                    }
                } catch (java.lang.Throwable th) {
                    throw th;
                }
            }
        } else {
            java.util.HashMap map = new java.util.HashMap();
            java.util.StringTokenizer stringTokenizer = new java.util.StringTokenizer(file, "\n");
            while (stringTokenizer.hasMoreTokens()) {
                java.lang.String strTrim = stringTokenizer.nextToken().trim();
                if (!com.cvte.server.utils.TextUtils.isEmpty(strTrim)) {
                    if (strTrim.equals("No vdec.")) {
                        break;
                    }
                    if (!strTrim.equals("vdec channel 0 statistics:")) {
                        java.lang.String[] strArrSplit = strTrim.split(" : ");
                        if (2 == strArrSplit.length) {
                            map.put(strArrSplit[0].trim(), strArrSplit[1].trim());
                        }
                    }
                }
            }
            synchronized (this) {
                try {
                    if (map.size() <= 1) {
                        if (this.decoderInfoMap.size() > 0) {
                            com.cvte.server.utils.LLog.v("AmlCollectData", "Empty codec : " + file);
                            this.decoderInfoMap.clear();
                            ((com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class)).refreshScenes();
                        }
                    } else if (this.decoderInfoMap.size() <= 1) {
                        com.cvte.server.utils.LLog.v("AmlCollectData", "New codec coming " + map);
                        this.decoderInfoMap.putAll(map);
                        ((com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class)).refreshScenes();
                    } else if (isNeedRefresh(this.decoderInfoMap, map)) {
                        com.cvte.server.utils.LLog.v("AmlCollectData", "Codec Change " + map);
                        this.decoderInfoMap.putAll(map);
                        ((com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class)).refreshScenes();
                    }
                } catch (java.lang.Throwable th2) {
                    throw th2;
                }
            }
        }
        return this.decoderInfoMap;
    }

    @Override // com.cvte.server.performance.datacenter.collectdata.BaseCollectData
    public synchronized java.lang.Object getData(int i) {
        try {
            if (i == 2001) {
                java.lang.String string = "0:0";
                if (this.decoderInfoMap.size() > 0) {
                    java.lang.StringBuffer stringBuffer = new java.lang.StringBuffer();
                    java.lang.String str = this.decoderInfoMap.get("frame height");
                    stringBuffer.append(this.decoderInfoMap.get("frame width"));
                    stringBuffer.append(":");
                    stringBuffer.append(str);
                    string = stringBuffer.toString();
                }
                com.cvte.server.utils.LLog.v("AmlCollectData", "resolutionResult : " + string);
                return string;
            }
            if (i != 2002) {
                if (i != 2008) {
                    return null;
                }
                return covertDeviceIdToSourceName(android.provider.Settings.System.getInt(this.mContext.getContentResolver(), "tv_current_device_id", 0));
            }
            java.lang.String strTrim = "-1";
            if (this.decoderInfoMap.size() > 0) {
                java.lang.String str2 = this.decoderInfoMap.get("frame rate");
                strTrim = str2.substring(0, str2.indexOf("fps")).trim();
            }
            com.cvte.server.utils.LLog.v("AmlCollectData", "rateResult : " + strTrim);
            return strTrim;
        } catch (java.lang.Throwable th) {
            throw th;
        }
    }

    private java.lang.String trimLeadingSpaces(java.lang.String str) {
        int i = 0;
        while (i < str.length() && str.charAt(i) == ' ') {
            i++;
        }
        return str.substring(i);
    }

    private boolean isNeedRefresh(java.util.Map<java.lang.String, java.lang.String> map, java.util.Map<java.lang.String, java.lang.String> map2) {
        return !(map2.getOrDefault("frame rate", "-1").equals(map.get("frame rate")) & map2.getOrDefault("frame width", "-1").equals(map.get("frame width")) & map2.getOrDefault("frame height", "-1").equals(map.get("frame height")));
    }

    private java.lang.String covertDeviceIdToSourceName(int i) {
        if (i == 1) {
            return com.cvte.server.ICtvGetDataDefine.SOURCE_NAME_AV;
        }
        if (i == 2) {
            return com.cvte.server.ICtvGetDataDefine.SOURCE_NAME_AV2;
        }
        if (i == 5) {
            return com.cvte.server.ICtvGetDataDefine.SOURCE_NAME_HDMI;
        }
        if (i == 6) {
            return com.cvte.server.ICtvGetDataDefine.SOURCE_NAME_HDMI2;
        }
        if (i == 7) {
            return com.cvte.server.ICtvGetDataDefine.SOURCE_NAME_HDMI3;
        }
        if (i == 9) {
            return com.cvte.server.ICtvGetDataDefine.SOURCE_NAME_VGA;
        }
        if (i == 16) {
            return com.cvte.server.ICtvGetDataDefine.SOURCE_NAME_ATV;
        }
        return com.cvte.server.ICtvGetDataDefine.SOURCE_NAME_DTV;
    }

    @Override // com.cvte.server.performance.datacenter.collectdata.BaseCollectData
    public void stopDetectionCodec() {
        synchronized (this) {
            try {
                com.cvte.server.utils.LLog.v("AmlCollectData", "stopDetectionCodec");
                if (this.decoderInfoMap.size() > 0) {
                    this.decoderInfoMap.clear();
                }
            } catch (java.lang.Throwable th) {
                throw th;
            }
        }
    }
}
