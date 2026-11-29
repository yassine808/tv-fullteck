package com.cvte.server.performance;

/* JADX INFO: loaded from: classes.dex */
public class AdjusterScenes {
    private static java.util.Map<java.lang.String, java.lang.Class<? extends com.cvte.server.performance.match.IMatch>> CONDITION_MATCH = null;
    private static final java.lang.String TAG = "AdjusterScenes";
    private java.util.List<com.cvte.server.performance.handle.IHandleAction> mHandleActions = new java.util.ArrayList();
    private java.util.List<com.cvte.server.provider.xml.Scene> mLastScenes = new java.util.ArrayList();
    private java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> mLastResultActions = new java.util.HashMap();

    static {
        java.util.HashMap map = new java.util.HashMap();
        CONDITION_MATCH = map;
        map.put(com.cvte.server.performance.match.DecoderRate.KEY, com.cvte.server.performance.match.DecoderRate.class);
        CONDITION_MATCH.put(com.cvte.server.performance.match.DecoderResolution.KEY, com.cvte.server.performance.match.DecoderResolution.class);
        CONDITION_MATCH.put(com.cvte.server.performance.match.DecoderRateGt.KEY, com.cvte.server.performance.match.DecoderRateGt.class);
        CONDITION_MATCH.put(com.cvte.server.performance.match.DecoderResolutionGt.KEY, com.cvte.server.performance.match.DecoderResolutionGt.class);
        CONDITION_MATCH.put(com.cvte.server.performance.match.InputSouce.KEY, com.cvte.server.performance.match.InputSouce.class);
        CONDITION_MATCH.put(com.cvte.server.performance.match.PackageInfo.KEY, com.cvte.server.performance.match.PackageInfo.class);
    }

    public AdjusterScenes(android.content.Context context, android.os.Looper looper) {
        this.mHandleActions.add(new com.cvte.server.performance.handle.KillHandle());
        this.mHandleActions.add(new com.cvte.server.performance.handle.ForceStopHandle(context));
        this.mHandleActions.add(new com.cvte.server.performance.handle.DisableAppHandle(context));
        this.mHandleActions.add(new com.cvte.server.performance.handle.DetectVideoPlayAction());
        this.mHandleActions.add(new com.cvte.server.performance.handle.CpuGovernorHandle(context));
        this.mHandleActions.add(new com.cvte.server.performance.handle.CpuSetHandle(context));
        this.mHandleActions.add(new com.cvte.server.performance.handle.GpuScaleModeHandle(context));
        this.mHandleActions.add(new com.cvte.server.performance.handle.SetUiRTSchedHandle(context));
        this.mHandleActions.add(new com.cvte.server.performance.handle.SetUiSchedOtherHighestPRHandle(context));
        this.mHandleActions.add(new com.cvte.server.performance.handle.CpuRestrictedHandle(context));
        this.mHandleActions.add(new com.cvte.server.performance.handle.KeyOptimizationHandle(context));
        this.mHandleActions.add(new com.cvte.server.performance.handle.AmlCloseDIHandle());
        this.mHandleActions.add(new com.cvte.server.performance.handle.ImmediatelyDropCachesHandle());
    }

    public boolean onCommand(java.lang.String str, java.io.PrintWriter printWriter) {
        if (!"current_scene".equals(str)) {
            return false;
        }
        synchronized (this.mLastScenes) {
            try {
                printWriter.println("------------Scene Start------------");
                java.util.Iterator<com.cvte.server.provider.xml.Scene> it = this.mLastScenes.iterator();
                while (it.hasNext()) {
                    printWriter.println("    scene#" + it.next().getAttributes());
                }
                printWriter.println("------------Scene   End------------");
                printWriter.println("------------Action Start------------");
                for (com.cvte.server.provider.xml.Action action : this.mLastResultActions.values()) {
                    printWriter.println("    Action#" + action.getAttributes() + " " + action.getValue());
                    for (com.cvte.server.provider.xml.Item item : action.getItems()) {
                        printWriter.println("        Item#" + item.getAttributes() + " " + item.getValue());
                    }
                }
                printWriter.println("------------Action   End------------");
            } catch (java.lang.Throwable th) {
                throw th;
            }
        }
        return true;
    }

    public void adjuster(java.util.List<com.cvte.server.provider.xml.Scene> list) {
        java.util.HashMap map = new java.util.HashMap();
        java.util.Iterator<com.cvte.server.provider.xml.Scene> it = list.iterator();
        while (it.hasNext()) {
            for (com.cvte.server.provider.xml.Action action : chooseBestActions(it.next())) {
                com.cvte.server.provider.xml.Action action2 = (com.cvte.server.provider.xml.Action) map.get(action.getName());
                if (action2 == null) {
                    map.put(action.getName(), action);
                } else {
                    map.put(action.getName(), com.cvte.server.performance.actionmerge.ActionMergeManagerService.getInstance().getActionMerge(action.getName()).merge(action2, action));
                }
            }
        }
        if (map.size() == 0) {
            com.cvte.server.utils.LLog.i(TAG, "result is empty.");
        }
        for (com.cvte.server.provider.xml.Action action3 : map.values()) {
            com.cvte.server.utils.LLog.d(TAG, "name : " + action3.getName() + ":" + action3.getText());
            for (com.cvte.server.provider.xml.Item item : action3.getItems()) {
                com.cvte.server.utils.LLog.d(TAG, "    Item#" + item.getAttributes() + " " + item.getValue());
            }
        }
        com.cvte.server.utils.AsyncHandler.post(new com.cvte.server.performance.AdjusterScenes.DispatchActions(map));
        synchronized (this.mLastScenes) {
            this.mLastScenes.clear();
            this.mLastScenes.addAll(list);
            this.mLastResultActions.clear();
            this.mLastResultActions.putAll(map);
        }
    }

    private class DispatchActions implements java.lang.Runnable {
        final java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> mResults;

        public DispatchActions(java.util.Map<java.lang.String, com.cvte.server.provider.xml.Action> map) {
            this.mResults = map;
        }

        @Override // java.lang.Runnable
        public void run() {
            java.util.Iterator it = com.cvte.server.performance.AdjusterScenes.this.mHandleActions.iterator();
            while (it.hasNext()) {
                ((com.cvte.server.performance.handle.IHandleAction) it.next()).handle(this.mResults);
            }
        }
    }

    private java.util.List<com.cvte.server.provider.xml.Action> chooseBestActions(com.cvte.server.provider.xml.Scene scene) {
        com.cvte.server.provider.xml.Condition condition = null;
        com.cvte.server.provider.xml.Condition condition2 = null;
        for (com.cvte.server.provider.xml.Condition condition3 : scene.getConditions()) {
            if (!condition3.isDefault()) {
                java.util.Set<java.lang.String> setKeySet = condition3.getAttributes().keySet();
                if (setKeySet.size() != 0) {
                    java.util.Iterator<java.lang.String> it = setKeySet.iterator();
                    boolean z = false;
                    boolean zMatch = false;
                    while (true) {
                        if (it.hasNext()) {
                            java.lang.String next = it.next();
                            if (!"default".equals(next)) {
                                java.lang.Class<? extends com.cvte.server.performance.match.IMatch> cls = CONDITION_MATCH.get(next);
                                if (cls == null) {
                                    com.cvte.server.utils.LLog.w(TAG, next + " not find IMatch class.");
                                    break;
                                }
                                try {
                                    zMatch = cls.getDeclaredConstructor(com.cvte.server.provider.xml.Condition.class).newInstance(condition3).match();
                                    if (!zMatch) {
                                    }
                                } catch (java.lang.Exception e) {
                                    com.cvte.server.utils.LLog.w(TAG, next + " match exception.", e);
                                }
                            }
                        }
                        z = zMatch;
                        break;
                    }
                    if (z) {
                        condition = condition3;
                        break;
                    }
                } else {
                    continue;
                }
            } else {
                condition2 = condition3;
            }
        }
        if (condition2 == null && condition == null) {
            com.cvte.server.utils.LLog.w(TAG, "default and choose was null scene : " + scene.getAttributes());
            return new java.util.ArrayList();
        }
        if (condition != null) {
            condition2 = condition;
        }
        com.cvte.server.utils.LLog.i(TAG, "Candidate " + scene.getAttributes() + ":" + condition2.getAttributes());
        return condition2.getActions();
    }

    public void onBootPhase(final int i) {
        com.cvte.server.utils.AsyncHandler.post(new java.lang.Runnable() { // from class: com.cvte.server.performance.AdjusterScenes$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$onBootPhase$0(i);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$onBootPhase$0(int i) {
        java.util.Iterator<com.cvte.server.performance.handle.IHandleAction> it = this.mHandleActions.iterator();
        while (it.hasNext()) {
            it.next().onBootPhase(i);
        }
    }
}
