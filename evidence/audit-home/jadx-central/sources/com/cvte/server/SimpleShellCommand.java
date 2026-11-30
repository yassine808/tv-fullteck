package com.cvte.server;

/* JADX INFO: loaded from: classes.dex */
public class SimpleShellCommand extends android.os.ShellCommand {
    private static final java.lang.String TAG = "SimpleShellCommand";
    private com.cvte.server.CtvManagerService mCtvManagerService;

    public void onHelp() {
    }

    public SimpleShellCommand(com.cvte.server.CtvManagerService ctvManagerService) {
        this.mCtvManagerService = ctvManagerService;
    }

    public int onCommand(java.lang.String str) throws java.lang.Throwable {
        java.io.PrintWriter outPrintWriter = getOutPrintWriter();
        if ("readFile".equals(str)) {
            readFile(outPrintWriter);
            return 0;
        }
        if ("writeFile".equals(str)) {
            writeFile(outPrintWriter);
            return 0;
        }
        if ("rootReadFile".equals(str)) {
            rootReadFile(outPrintWriter);
            return 0;
        }
        if ("rootReadEncryptFile".equals(str)) {
            rootReadEncryptFile(outPrintWriter);
            return 0;
        }
        if ("rootEncryptFile".equals(str)) {
            rootEncryptFile(outPrintWriter);
            return 0;
        }
        if ("rootWriteFile".equals(str)) {
            rootWriteFile(outPrintWriter);
            return 0;
        }
        if ("reloadConfig".equals(str)) {
            this.mCtvManagerService.getConfigProvider().reload();
            return 0;
        }
        if ("globalCache".equals(str)) {
            java.lang.String nextArg = getNextArg();
            java.lang.String nextArg2 = getNextArg();
            if (com.cvte.server.utils.TextUtils.isEmpty(nextArg) || com.cvte.server.utils.TextUtils.isEmpty(nextArg2)) {
                return 0;
            }
            com.cvte.server.utils.GlobalCache.put(nextArg, nextArg2);
            return 0;
        }
        if (this.mCtvManagerService.getCtvPerformanceService().onCommand(str, outPrintWriter)) {
            return 0;
        }
        this.mCtvManagerService.getConfigProvider().onCommand(str, outPrintWriter);
        return 0;
    }

    private void readFile(java.io.PrintWriter printWriter) throws java.lang.Throwable {
        java.lang.String nextArg = getNextArg();
        if (com.cvte.server.utils.TextUtils.isEmpty(nextArg)) {
            printWriter.println("readFile error path was null.");
            return;
        }
        printWriter.println("Try read file " + nextArg);
        long jClearCallingIdentity = android.os.Binder.clearCallingIdentity();
        java.io.BufferedReader bufferedReader = null;
        try {
            try {
                try {
                    java.io.BufferedReader bufferedReader2 = new java.io.BufferedReader(new java.io.FileReader(nextArg));
                    while (true) {
                        try {
                            java.lang.String line = bufferedReader2.readLine();
                            if (line == null) {
                                break;
                            } else {
                                printWriter.println(line);
                            }
                        } catch (java.lang.Exception e) {
                            e = e;
                            bufferedReader = bufferedReader2;
                            e.printStackTrace(printWriter);
                            if (bufferedReader != null) {
                                bufferedReader.close();
                            }
                            android.os.Binder.restoreCallingIdentity(jClearCallingIdentity);
                        } catch (java.lang.Throwable th) {
                            th = th;
                            bufferedReader = bufferedReader2;
                            if (bufferedReader != null) {
                                try {
                                    bufferedReader.close();
                                } catch (java.io.IOException unused) {
                                }
                            }
                            android.os.Binder.restoreCallingIdentity(jClearCallingIdentity);
                            throw th;
                        }
                    }
                    bufferedReader2.close();
                } catch (java.lang.Exception e2) {
                    e = e2;
                }
                android.os.Binder.restoreCallingIdentity(jClearCallingIdentity);
            } catch (java.lang.Throwable th2) {
                th = th2;
            }
        } catch (java.io.IOException unused2) {
        }
    }

    private void writeFile(java.io.PrintWriter printWriter) throws java.lang.Throwable {
        java.lang.String nextArg = getNextArg();
        java.lang.String nextArg2 = getNextArg();
        if (com.cvte.server.utils.TextUtils.isEmpty(nextArg) || com.cvte.server.utils.TextUtils.isEmpty(nextArg2)) {
            printWriter.println("writeFile error path or value was null.");
            return;
        }
        printWriter.println("Try write file " + nextArg + "-" + nextArg2);
        long jClearCallingIdentity = android.os.Binder.clearCallingIdentity();
        java.io.FileOutputStream fileOutputStream = null;
        try {
            try {
                try {
                    java.io.FileOutputStream fileOutputStream2 = new java.io.FileOutputStream(nextArg);
                    try {
                        fileOutputStream2.write(nextArg2.getBytes());
                        fileOutputStream2.flush();
                        fileOutputStream2.close();
                    } catch (java.lang.Exception e) {
                        e = e;
                        fileOutputStream = fileOutputStream2;
                        e.printStackTrace(printWriter);
                        if (fileOutputStream != null) {
                            fileOutputStream.close();
                        }
                    } catch (java.lang.Throwable th) {
                        th = th;
                        fileOutputStream = fileOutputStream2;
                        if (fileOutputStream != null) {
                            try {
                                fileOutputStream.close();
                            } catch (java.io.IOException unused) {
                            }
                        }
                        android.os.Binder.restoreCallingIdentity(jClearCallingIdentity);
                        throw th;
                    }
                } catch (java.lang.Throwable th2) {
                    th = th2;
                }
            } catch (java.lang.Exception e2) {
                e = e2;
            }
        } catch (java.io.IOException unused2) {
        }
        android.os.Binder.restoreCallingIdentity(jClearCallingIdentity);
    }

    private void rootReadFile(java.io.PrintWriter printWriter) {
        java.lang.String nextArg = getNextArg();
        if (com.cvte.server.utils.TextUtils.isEmpty(nextArg)) {
            printWriter.println("rootWeadFile error path was null.");
            return;
        }
        printWriter.println("Try read file " + nextArg);
        java.lang.String file = com.cvte.os.CtvNativeManager.readFile(nextArg);
        if (com.cvte.server.utils.TextUtils.isEmpty(file)) {
            printWriter.println("file content null or empty.");
        } else {
            printWriter.println(file);
        }
    }

    private void rootReadEncryptFile(java.io.PrintWriter printWriter) {
        java.lang.String nextArg = getNextArg();
        if (com.cvte.server.utils.TextUtils.isEmpty(nextArg)) {
            printWriter.println("readEncryptFile error path was null.");
            return;
        }
        printWriter.println("Try read encrypt file " + nextArg);
        java.lang.String encryptFile = com.cvte.os.CtvNativeManager.readEncryptFile(nextArg);
        if (com.cvte.server.utils.TextUtils.isEmpty(encryptFile)) {
            printWriter.println("Read encrypt file content null or empty.");
        } else {
            printWriter.println(encryptFile);
        }
    }

    private void rootWriteFile(java.io.PrintWriter printWriter) {
        java.lang.String nextArg = getNextArg();
        java.lang.String nextArg2 = getNextArg();
        if (com.cvte.server.utils.TextUtils.isEmpty(nextArg) || com.cvte.server.utils.TextUtils.isEmpty(nextArg2)) {
            printWriter.println("writeFile error path or value was null.");
            return;
        }
        printWriter.println("Try write file " + nextArg + "-" + nextArg2);
        int iWriteFile = com.cvte.os.CtvNativeManager.writeFile(nextArg, nextArg2);
        java.lang.StringBuilder sb = new java.lang.StringBuilder();
        sb.append("write result : ");
        sb.append(iWriteFile);
        printWriter.println(sb.toString());
    }

    private void rootEncryptFile(java.io.PrintWriter printWriter) {
        java.lang.String nextArg = getNextArg();
        java.lang.String nextArg2 = getNextArg();
        if (com.cvte.server.utils.TextUtils.isEmpty(nextArg) || com.cvte.server.utils.TextUtils.isEmpty(nextArg2)) {
            printWriter.println("rootEncryptFile error path or value was null.");
            return;
        }
        printWriter.println("Try rootEncryptFile " + nextArg + "-" + nextArg2);
        int iEncryptFile = com.cvte.os.CtvNativeManager.encryptFile(nextArg, nextArg2);
        java.lang.StringBuilder sb = new java.lang.StringBuilder();
        sb.append("rootEncryptFile result : ");
        sb.append(iEncryptFile);
        printWriter.println(sb.toString());
    }
}
