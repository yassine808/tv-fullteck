package com.cvte.server.performance.handle;

/* JADX INFO: loaded from: classes.dex */
public interface IHandleAction {
    void handle(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map);

    void onBootPhase(int i);
}
