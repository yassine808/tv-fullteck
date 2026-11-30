package com.cvte.server.provider.xml;

/* JADX INFO: loaded from: classes.dex */
public class XmlUtil {
    private static final java.lang.String TAG = "XmlUtil";

    public static <E extends com.cvte.server.provider.xml.XmlBase> E parser(org.xmlpull.v1.XmlPullParser xmlPullParser, java.lang.Class<? extends com.cvte.server.provider.xml.XmlBase> cls, com.cvte.server.provider.xml.Project project) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException {
        E e;
        try {
            java.lang.Class[] clsArr = new java.lang.Class[0];
            e = (E) cls.getDeclaredConstructor(null).newInstance(null);
        } catch (java.lang.Exception e2) {
            e2.printStackTrace();
            e = null;
        }
        if (e == null) {
            return null;
        }
        if (cls == com.cvte.server.provider.xml.Project.class) {
            project = (com.cvte.server.provider.xml.Project) e;
        }
        int depth = xmlPullParser.getDepth();
        e.parserAttribute(xmlPullParser);
        while (true) {
            int next = xmlPullParser.next();
            if (next == 1 || (next == 3 && xmlPullParser.getDepth() <= depth)) {
                break;
            }
            if (next != 3) {
                if (next == 4) {
                    java.lang.String text = xmlPullParser.getText();
                    if (!isEmpty(text)) {
                        e.setText(text.trim());
                    }
                } else {
                    e.parseNewItem(xmlPullParser, xmlPullParser.getName(), project);
                }
            }
        }
        return e;
    }

    public static com.cvte.server.provider.xml.Project parser(java.io.InputStream inputStream) {
        int next;
        try {
            try {
                try {
                    org.xmlpull.v1.XmlPullParser xmlPullParserNewPullParser = org.xmlpull.v1.XmlPullParserFactory.newInstance().newPullParser();
                    xmlPullParserNewPullParser.setInput(inputStream, java.nio.charset.StandardCharsets.UTF_8.name());
                    do {
                        next = xmlPullParserNewPullParser.next();
                        if (next == 1) {
                            break;
                        }
                    } while (next != 2);
                    if (next != 2) {
                        com.cvte.server.utils.LLog.w(TAG, "parser No start tag found in xml.");
                        if (inputStream != null) {
                            try {
                                inputStream.close();
                            } catch (java.io.IOException e) {
                                e.printStackTrace();
                            }
                        }
                        return null;
                    }
                    int depth = xmlPullParserNewPullParser.getDepth();
                    while (true) {
                        int next2 = xmlPullParserNewPullParser.next();
                        if (next2 == 1 || (next2 == 3 && xmlPullParserNewPullParser.getDepth() <= depth)) {
                            if (inputStream != null) {
                                inputStream.close();
                            }
                            return null;
                        }
                        if (next2 != 3 && next2 != 4 && "project".equals(xmlPullParserNewPullParser.getName())) {
                            com.cvte.server.provider.xml.Project project = (com.cvte.server.provider.xml.Project) parser(xmlPullParserNewPullParser, com.cvte.server.provider.xml.Project.class, null);
                            if (inputStream != null) {
                                try {
                                    inputStream.close();
                                } catch (java.io.IOException e2) {
                                    e2.printStackTrace();
                                }
                            }
                            return project;
                        }
                    }
                } catch (java.lang.Throwable th) {
                    if (inputStream != null) {
                        try {
                            inputStream.close();
                        } catch (java.io.IOException e3) {
                            e3.printStackTrace();
                        }
                    }
                    throw th;
                }
            } catch (java.lang.Exception e4) {
                e4.printStackTrace();
                if (inputStream != null) {
                    inputStream.close();
                }
            }
        } catch (java.io.IOException e5) {
            e5.printStackTrace();
        }
    }

    public static com.cvte.server.provider.xml.Project parser(java.lang.String str) {
        int next;
        java.io.StringReader stringReader = new java.io.StringReader(str);
        try {
            try {
                org.xmlpull.v1.XmlPullParser xmlPullParserNewPullParser = org.xmlpull.v1.XmlPullParserFactory.newInstance().newPullParser();
                xmlPullParserNewPullParser.setInput(stringReader);
                do {
                    next = xmlPullParserNewPullParser.next();
                    if (next == 1) {
                        break;
                    }
                } while (next != 2);
                if (next != 2) {
                    com.cvte.server.utils.LLog.w(TAG, "parser No start tag found in xml.");
                    stringReader.close();
                    return null;
                }
                int depth = xmlPullParserNewPullParser.getDepth();
                while (true) {
                    int next2 = xmlPullParserNewPullParser.next();
                    if (next2 == 1 || (next2 == 3 && xmlPullParserNewPullParser.getDepth() <= depth)) {
                        break;
                    }
                    if (next2 != 3 && next2 != 4 && "project".equals(xmlPullParserNewPullParser.getName())) {
                        com.cvte.server.provider.xml.Project project = (com.cvte.server.provider.xml.Project) parser(xmlPullParserNewPullParser, com.cvte.server.provider.xml.Project.class, null);
                        stringReader.close();
                        return project;
                    }
                }
                stringReader.close();
                return null;
            } catch (java.lang.Exception e) {
                e.printStackTrace();
            }
        } catch (java.lang.Throwable th) {
            stringReader.close();
            throw th;
        }
    }

    public static boolean isEmpty(java.lang.String str) {
        return str == null || str.trim().length() == 0;
    }

    public static java.lang.String getBlack(int i) {
        java.lang.StringBuilder sb = new java.lang.StringBuilder();
        for (int i2 = 0; i2 < i; i2++) {
            sb.append(" ");
        }
        return sb.toString();
    }

    public static boolean parserBoolean(java.lang.String str, boolean z) {
        return com.cvte.server.utils.TextUtils.isEmpty(str) ? z : java.lang.Boolean.parseBoolean(str);
    }

    public static int parserInt(java.lang.String str, int i) {
        if (com.cvte.server.utils.TextUtils.isEmpty(str)) {
            return i;
        }
        try {
            return java.lang.Integer.parseInt(str.trim());
        } catch (java.lang.NumberFormatException e) {
            e.printStackTrace();
            return i;
        }
    }

    public static long parserLong(java.lang.String str, long j) {
        if (com.cvte.server.utils.TextUtils.isEmpty(str)) {
            return j;
        }
        try {
            return java.lang.Long.parseLong(str.trim());
        } catch (java.lang.NumberFormatException e) {
            e.printStackTrace();
            return j;
        }
    }

    public static int[] parserIntArray(java.lang.String str, int[] iArr) {
        if (com.cvte.server.utils.TextUtils.isEmpty(str)) {
            return iArr;
        }
        java.lang.String[] strArrSplit = str.split(":");
        if (strArrSplit.length != iArr.length) {
            return iArr;
        }
        int length = strArrSplit.length;
        int[] iArr2 = new int[length];
        for (int i = 0; i < length; i++) {
            iArr2[i] = parserInt(strArrSplit[i], iArr[i]);
        }
        return iArr2;
    }

    public static int[] parserIntArray(java.lang.String str) {
        if (com.cvte.server.utils.TextUtils.isEmpty(str)) {
            return null;
        }
        java.lang.String[] strArrSplit = str.split(":");
        int length = strArrSplit.length;
        int[] iArr = new int[length];
        for (int i = 0; i < length; i++) {
            iArr[i] = parserInt(strArrSplit[i], -1);
        }
        return iArr;
    }

    public static long[] parserLongArray(java.lang.String str, long[] jArr) {
        if (com.cvte.server.utils.TextUtils.isEmpty(str)) {
            return jArr;
        }
        java.lang.String[] strArrSplit = str.split(":");
        if (strArrSplit.length != jArr.length) {
            return jArr;
        }
        int length = strArrSplit.length;
        long[] jArr2 = new long[length];
        for (int i = 0; i < length; i++) {
            jArr2[i] = parserLong(strArrSplit[i], jArr[i]);
        }
        return jArr2;
    }

    public static int parserFloat(java.lang.String str, int i) {
        if (com.cvte.server.utils.TextUtils.isEmpty(str)) {
            return i;
        }
        try {
            return (int) java.lang.Float.parseFloat(str);
        } catch (java.lang.NumberFormatException e) {
            e.printStackTrace();
            return i;
        }
    }

    public static int parserInt(java.lang.String str, int i, int i2) {
        if (com.cvte.server.utils.TextUtils.isEmpty(str)) {
            return i2;
        }
        try {
            return java.lang.Integer.parseInt(str, i);
        } catch (java.lang.NumberFormatException e) {
            e.printStackTrace();
            return i2;
        }
    }
}
