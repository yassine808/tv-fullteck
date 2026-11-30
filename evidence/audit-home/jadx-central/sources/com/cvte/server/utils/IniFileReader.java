package com.cvte.server.utils;

/* JADX INFO: loaded from: classes.dex */
public class IniFileReader {
    private static final java.lang.String TAG = "IniFileReader";

    private static java.lang.String getSectionName(java.lang.String str) {
        if (!isSection(str)) {
            return null;
        }
        return str.substring(str.indexOf(91) + 1, str.indexOf(93)).trim();
    }

    private static boolean isSection(java.lang.String str) {
        if (str.isEmpty()) {
            return false;
        }
        return str.charAt(0) == '[' && str.charAt(str.length() - 1) == ']';
    }

    public java.util.ArrayList<java.lang.String> read(java.lang.String str, java.lang.String str2) {
        java.lang.String sectionName;
        android.util.Log.d(TAG, "read ini file ,sectionName is " + str2);
        java.util.ArrayList<java.lang.String> arrayList = new java.util.ArrayList<>();
        try {
            java.io.BufferedReader bufferedReader = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(new java.io.File(str))));
            while (true) {
                java.lang.String line = bufferedReader.readLine();
                if (line != null) {
                    java.lang.String strTrim = line.trim();
                    if (isSection(strTrim) && (sectionName = getSectionName(strTrim)) != null && sectionName.equals(str2)) {
                        while (true) {
                            java.lang.String line2 = bufferedReader.readLine();
                            if (line2 == null) {
                                break;
                            }
                            if (isSection(line2)) {
                                bufferedReader.close();
                                break;
                            }
                            if (!line2.isEmpty() && !line2.startsWith("#")) {
                                arrayList.add(line2);
                            }
                        }
                        bufferedReader.close();
                        return arrayList;
                    }
                } else {
                    bufferedReader.close();
                    break;
                }
            }
        } catch (java.io.FileNotFoundException e) {
            e.printStackTrace();
        } catch (java.io.IOException e2) {
            e2.printStackTrace();
        }
        return arrayList;
    }

    public static java.util.Map<java.lang.String, java.util.List<java.lang.String>> read(java.lang.String str) {
        android.util.Log.d(TAG, "read ini file ,path is " + str);
        java.io.File file = new java.io.File(str);
        java.util.HashMap map = new java.util.HashMap();
        try {
            java.io.BufferedReader bufferedReader = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(file)));
            java.lang.String sectionName = null;
            java.util.ArrayList arrayList = null;
            while (true) {
                java.lang.String line = bufferedReader.readLine();
                if (line == null) {
                    break;
                }
                java.lang.String strTrim = line.trim();
                if (!strTrim.isEmpty() && !strTrim.startsWith("#")) {
                    if (isSection(strTrim)) {
                        if (!com.cvte.server.utils.TextUtils.isEmpty(sectionName) && arrayList != null && arrayList.size() > 0) {
                            map.put(sectionName, arrayList);
                        }
                        sectionName = getSectionName(strTrim);
                        arrayList = new java.util.ArrayList();
                    } else if (arrayList != null) {
                        arrayList.add(strTrim);
                    }
                }
            }
            if (!com.cvte.server.utils.TextUtils.isEmpty(sectionName) && arrayList != null && arrayList.size() > 0) {
                map.put(sectionName, arrayList);
            }
            bufferedReader.close();
        } catch (java.io.FileNotFoundException e) {
            e.printStackTrace();
        } catch (java.io.IOException e2) {
            e2.printStackTrace();
        }
        return map;
    }
}
