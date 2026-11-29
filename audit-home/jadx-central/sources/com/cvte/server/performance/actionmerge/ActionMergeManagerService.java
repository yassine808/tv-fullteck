package com.cvte.server.performance.actionmerge;

/* JADX INFO: loaded from: classes.dex */
public class ActionMergeManagerService {
    private static final com.cvte.server.performance.actionmerge.ActionMergeManagerService INSTANCE = new com.cvte.server.performance.actionmerge.ActionMergeManagerService();
    private java.util.Map<java.lang.String, com.cvte.server.performance.actionmerge.IActionMerge> mActionMerges = new java.util.HashMap();
    private com.cvte.server.performance.actionmerge.IActionMerge mDefaultActionMerge = new com.cvte.server.performance.actionmerge.DefaultActionMerge();

    public static com.cvte.server.performance.actionmerge.ActionMergeManagerService getInstance() {
        return INSTANCE;
    }

    private ActionMergeManagerService() {
        this.mActionMerges.put("cpu_set", new com.cvte.server.performance.actionmerge.CpuSetActionMerge());
        this.mActionMerges.put("cpu_governor", new com.cvte.server.performance.actionmerge.CpuGovernorActionMerge());
        this.mActionMerges.put("gpu_scale_mode", new com.cvte.server.performance.actionmerge.BiggerBetterActionMerge());
    }

    public com.cvte.server.performance.actionmerge.IActionMerge getActionMerge(java.lang.String str) {
        return this.mActionMerges.getOrDefault(str, this.mDefaultActionMerge);
    }
}
