package com.android.server.wm;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.ActivityTaskManager;
import android.app.AppGlobals;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.UserProperties;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.DisplayManagerInternal;
import android.net.Uri;
import android.os.Binder;
import android.os.Debug;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.Trace;
import android.os.UserHandle;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.service.voice.IVoiceInteractionSession;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.IntArray;
import android.util.Pair;
import android.util.Slog;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.util.TimeUtils;
import android.util.proto.ProtoOutputStream;
import android.view.Display;
import android.view.DisplayInfo;
import android.view.SurfaceControl;
import android.window.TaskFragmentAnimationParams;
import android.window.WindowContainerToken;
import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.app.ResolverActivity;
import com.android.internal.protolog.ProtoLogGroup;
import com.android.internal.protolog.ProtoLogImpl_55917890;
import com.android.internal.util.ToBooleanFunction;
import com.android.internal.util.function.QuintPredicate;
import com.android.internal.util.function.pooled.PooledLambda;
import com.android.internal.util.function.pooled.PooledPredicate;
import com.android.server.LocalServices;
import com.android.server.am.AppTimeTracker;
import com.android.server.am.UserState;
import com.android.server.pm.UserManagerInternal;
import com.android.server.policy.PermissionPolicyInternal;
import com.android.server.policy.PhoneWindowManager;
import com.android.server.utils.Slogf;
import com.android.server.wm.ActivityTaskManagerService.SleepTokenAcquirerImpl;
import com.android.window.flags.Flags;
import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/* JADX INFO: loaded from: classes3.dex */
class RootWindowContainer extends WindowContainer<DisplayContent> implements DisplayManager.DisplayListener {
    private static final String DISPLAY_OFF_SLEEP_TOKEN_TAG = "Display-off";
    static final int MATCH_ATTACHED_TASK_ONLY = 0;
    static final int MATCH_ATTACHED_TASK_OR_RECENT_TASKS = 1;
    static final int MATCH_ATTACHED_TASK_OR_RECENT_TASKS_AND_RESTORE = 2;
    private static final int MSG_SEND_SLEEP_TRANSITION = 3;
    private static final int PINNED_TASK_ABORT_TIMEOUT = 1000;
    private static final int SET_SCREEN_BRIGHTNESS_OVERRIDE = 1;
    private static final int SET_USER_ACTIVITY_TIMEOUT = 2;
    private static final long SLEEP_TRANSITION_WAIT_MILLIS = 1000;
    private static final String TAG = "WindowManager";
    private static final String TAG_RECENTS = "WindowManager";
    static final String TAG_STATES = "WindowManager";
    static final String TAG_TASKS = "WindowManager";
    private final Consumer<WindowState> mCloseSystemDialogsConsumer;
    private String mCloseSystemDialogsReason;
    int mCurrentUser;
    private DisplayContent mDefaultDisplay;
    private String mDestroyAllActivitiesReason;
    private final Runnable mDestroyAllActivitiesRunnable;

    @NonNull
    private final DeviceStateController mDeviceStateController;
    private final SparseArray<IntArray> mDisplayAccessUIDs;
    DisplayManager mDisplayManager;
    private DisplayManagerInternal mDisplayManagerInternal;
    final ActivityTaskManagerInternal.SleepTokenAcquirer mDisplayOffTokenAcquirer;

    @NonNull
    private final DisplayRotationCoordinator mDisplayRotationCoordinator;
    private final SparseArray<SurfaceControl.Transaction> mDisplayTransactions;
    FinishDisabledPackageActivitiesHelper mFinishDisabledPackageActivitiesHelper;
    private final Handler mHandler;
    private Object mLastWindowFreezeSource;

    @Nullable
    private Runnable mMaybeAbortPipEnterRunnable;
    private boolean mObscureApplicationContentOnSecondaryDisplays;
    boolean mOrientationChangeComplete;
    private final RankTaskLayersRunnable mRankTaskLayersRunnable;
    private float mScreenBrightnessOverride;
    ActivityTaskManagerService mService;
    final SparseArray<SleepToken> mSleepTokens;
    private boolean mSustainedPerformanceModeCurrent;
    private boolean mSustainedPerformanceModeEnabled;
    private boolean mTaskLayersChanged;
    ActivityTaskSupervisor mTaskSupervisor;
    private final FindTaskResult mTmpFindTaskResult;
    private int mTmpTaskLayerRank;
    final ArrayMap<Integer, ActivityRecord> mTopFocusedAppByProcess;
    private int mTopFocusedDisplayId;
    private boolean mUpdateRotation;
    private long mUserActivityTimeout;
    SparseIntArray mUserRootTaskInFront;
    boolean mWallpaperActionPending;
    WindowManagerService mWindowManager;

    @Retention(RetentionPolicy.SOURCE)
    public @interface AnyTaskForIdMatchTaskMode {
    }

    /* JADX INFO: renamed from: com.android.server.wm.RootWindowContainer$1, reason: invalid class name */
    class AnonymousClass1 implements Runnable {
        AnonymousClass1() {
        }

        @Override // java.lang.Runnable
        public void run() {
            WindowManagerGlobalLock windowManagerGlobalLock = RootWindowContainer.this.mService.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    try {
                        RootWindowContainer.this.mTaskSupervisor.beginDeferResume();
                        RootWindowContainer.this.forAllActivities(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$1$$ExternalSyntheticLambda0
                            @Override // java.util.function.Consumer
                            public final void accept(Object obj) {
                                this.f$0.lambda$run$0((ActivityRecord) obj);
                            }
                        });
                        RootWindowContainer.this.mTaskSupervisor.endDeferResume();
                        RootWindowContainer.this.resumeFocusedTasksTopActivities();
                    } catch (Throwable th) {
                        RootWindowContainer.this.mTaskSupervisor.endDeferResume();
                        RootWindowContainer.this.resumeFocusedTasksTopActivities();
                        throw th;
                    }
                } catch (Throwable th2) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th2;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$run$0(ActivityRecord activityRecord) {
            if (activityRecord.finishing || !activityRecord.isDestroyable()) {
                return;
            }
            activityRecord.destroyImmediately(RootWindowContainer.this.mDestroyAllActivitiesReason);
        }
    }

    static class FindTaskResult implements Predicate<Task> {
        private ComponentName cls;
        private Uri documentData;
        private boolean isDocument;
        private int mActivityType;
        ActivityRecord mCandidateRecord;
        ActivityRecord mIdealRecord;
        private boolean mIncludeLaunchedFromBubble = true;
        private ActivityInfo mInfo;
        private Intent mIntent;
        private String mTaskAffinity;
        private int userId;

        FindTaskResult() {
        }

        void init(int i, String str, Intent intent, ActivityInfo activityInfo, boolean z) {
            this.mActivityType = i;
            this.mTaskAffinity = str;
            this.mIntent = intent;
            this.mInfo = activityInfo;
            this.mIdealRecord = null;
            this.mCandidateRecord = null;
            this.mIncludeLaunchedFromBubble = z;
        }

        void process(WindowContainer windowContainer) {
            this.cls = this.mIntent.getComponent();
            if (this.mInfo.targetActivity != null) {
                this.cls = new ComponentName(this.mInfo.packageName, this.mInfo.targetActivity);
            }
            this.userId = UserHandle.getUserId(this.mInfo.applicationInfo.uid);
            this.isDocument = (this.mIntent != null) & this.mIntent.isDocument();
            this.documentData = this.isDocument ? this.mIntent.getData() : null;
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, -8961882615747561040L, 0, null, String.valueOf(this.mInfo), String.valueOf(windowContainer));
            }
            windowContainer.forAllLeafTasks(this);
        }

        @Override // java.util.function.Predicate
        public boolean test(Task task) {
            Uri data;
            boolean z;
            if (!ConfigurationContainer.isCompatibleActivityType(this.mActivityType, task.getActivityType())) {
                if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                    ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 8899721161806265460L, 0, null, String.valueOf(task));
                }
                return false;
            }
            if (task.voiceSession == null) {
                if (task.mUserId != this.userId) {
                    if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                        ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 4468520936943270392L, 0, null, String.valueOf(task));
                    }
                    return false;
                }
                ActivityRecord topNonFinishingActivity = task.getTopNonFinishingActivity(false, this.mIncludeLaunchedFromBubble);
                if (topNonFinishingActivity != null && !topNonFinishingActivity.finishing && topNonFinishingActivity.mUserId == this.userId && topNonFinishingActivity.launchMode != 3) {
                    if (!ConfigurationContainer.isCompatibleActivityType(topNonFinishingActivity.getActivityType(), this.mActivityType)) {
                        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 9031436623838917667L, 0, null, String.valueOf(task));
                        }
                        return false;
                    }
                    Intent intent = task.intent;
                    Intent intent2 = task.affinityIntent;
                    if (intent != null && intent.isDocument()) {
                        data = intent.getData();
                        z = true;
                    } else if (intent2 != null && intent2.isDocument()) {
                        data = intent2.getData();
                        z = true;
                    } else {
                        data = null;
                        z = false;
                    }
                    if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                        ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 6022828946761399284L, 0, null, String.valueOf(task.realActivity != null ? task.realActivity.flattenToShortString() : ""), String.valueOf(task.rootAffinity), String.valueOf(this.mIntent.getComponent().flattenToShortString()), String.valueOf(this.mTaskAffinity));
                    }
                    if (task.realActivity != null && task.realActivity.compareTo(this.cls) == 0 && Objects.equals(this.documentData, data)) {
                        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, -3413620974545388702L, 0, null, null);
                        }
                        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, -2649361982747625232L, 0, null, String.valueOf(this.mIntent), String.valueOf(topNonFinishingActivity.intent));
                        }
                        this.mIdealRecord = topNonFinishingActivity;
                        return true;
                    }
                    if (intent2 != null && intent2.getComponent() != null && intent2.getComponent().compareTo(this.cls) == 0 && Objects.equals(this.documentData, data)) {
                        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, -3413620974545388702L, 0, null, null);
                        }
                        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, -2649361982747625232L, 0, null, String.valueOf(this.mIntent), String.valueOf(topNonFinishingActivity.intent));
                        }
                        this.mIdealRecord = topNonFinishingActivity;
                        return true;
                    }
                    if (!this.isDocument && !z && this.mIdealRecord == null && this.mCandidateRecord == null && task.rootAffinity != null) {
                        if (task.rootAffinity.equals(this.mTaskAffinity) && task.isSameRequiredDisplayCategory(this.mInfo)) {
                            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                                ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 7046266138098744790L, 0, null, null);
                            }
                            this.mCandidateRecord = topNonFinishingActivity;
                        }
                    } else if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                        ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 6481733556290926693L, 0, null, String.valueOf(task));
                    }
                    return false;
                }
                if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                    ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, -4764624740388751268L, 0, null, String.valueOf(task), String.valueOf(topNonFinishingActivity));
                }
                return false;
            }
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 6841550641928224256L, 0, null, String.valueOf(task));
            }
            return false;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$new$0(WindowState windowState) {
        if (windowState.mHasSurface) {
            try {
                windowState.mClient.closeSystemDialogs(this.mCloseSystemDialogsReason);
            } catch (RemoteException e) {
            }
        }
    }

    RootWindowContainer(WindowManagerService windowManagerService) {
        super(windowManagerService);
        this.mLastWindowFreezeSource = null;
        this.mScreenBrightnessOverride = Float.NaN;
        this.mUserActivityTimeout = -1L;
        this.mUpdateRotation = false;
        this.mObscureApplicationContentOnSecondaryDisplays = false;
        this.mSustainedPerformanceModeEnabled = false;
        this.mSustainedPerformanceModeCurrent = false;
        this.mOrientationChangeComplete = true;
        this.mWallpaperActionPending = false;
        this.mTopFocusedDisplayId = -1;
        this.mTopFocusedAppByProcess = new ArrayMap<>();
        this.mDisplayAccessUIDs = new SparseArray<>();
        this.mDisplayTransactions = new SparseArray<>();
        this.mUserRootTaskInFront = new SparseIntArray(2);
        this.mSleepTokens = new SparseArray<>();
        this.mTaskLayersChanged = true;
        this.mRankTaskLayersRunnable = new RankTaskLayersRunnable();
        this.mDestroyAllActivitiesRunnable = new AnonymousClass1();
        this.mMaybeAbortPipEnterRunnable = null;
        this.mTmpFindTaskResult = new FindTaskResult();
        this.mCloseSystemDialogsConsumer = new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda46
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                this.f$0.lambda$new$0((WindowState) obj);
            }
        };
        this.mFinishDisabledPackageActivitiesHelper = new FinishDisabledPackageActivitiesHelper();
        this.mHandler = new MyHandler(windowManagerService.mH.getLooper());
        this.mService = windowManagerService.mAtmService;
        this.mTaskSupervisor = this.mService.mTaskSupervisor;
        this.mTaskSupervisor.mRootWindowContainer = this;
        ActivityTaskManagerService activityTaskManagerService = this.mService;
        Objects.requireNonNull(activityTaskManagerService);
        this.mDisplayOffTokenAcquirer = activityTaskManagerService.new SleepTokenAcquirerImpl(DISPLAY_OFF_SLEEP_TOKEN_TAG);
        this.mDeviceStateController = new DeviceStateController(windowManagerService.mContext, windowManagerService.mGlobalLock);
        this.mDisplayRotationCoordinator = new DisplayRotationCoordinator();
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    boolean updateFocusedWindowLocked(int i, boolean z) {
        this.mTopFocusedAppByProcess.clear();
        boolean zUpdateFocusedWindowLocked = false;
        int displayId = -1;
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            DisplayContent displayContent = (DisplayContent) this.mChildren.get(size);
            zUpdateFocusedWindowLocked |= displayContent.updateFocusedWindowLocked(i, z, displayId);
            WindowState windowState = displayContent.mCurrentFocus;
            if (windowState != null) {
                int i2 = windowState.mSession.mPid;
                if (this.mTopFocusedAppByProcess.get(Integer.valueOf(i2)) == null) {
                    this.mTopFocusedAppByProcess.put(Integer.valueOf(i2), windowState.mActivityRecord);
                }
                if (displayId == -1) {
                    displayId = displayContent.getDisplayId();
                }
            } else if (displayId == -1 && displayContent.mFocusedApp != null) {
                displayId = displayContent.getDisplayId();
            }
        }
        if (displayId == -1) {
            displayId = 0;
        }
        if (this.mTopFocusedDisplayId != displayId) {
            this.mTopFocusedDisplayId = displayId;
            this.mWmService.mInputManager.setFocusedDisplay(displayId);
            this.mWmService.mPolicy.setTopFocusedDisplay(displayId);
            this.mWmService.mAccessibilityController.setFocusedDisplay(displayId);
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_FOCUS_LIGHT_enabled[0]) {
                ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_FOCUS_LIGHT, 3331249072840061049L, 1, null, Long.valueOf(displayId));
            }
        }
        return zUpdateFocusedWindowLocked;
    }

    DisplayContent getTopFocusedDisplayContent() {
        DisplayContent displayContent = getDisplayContent(this.mTopFocusedDisplayId);
        return displayContent != null ? displayContent : getDisplayContent(0);
    }

    @Override // com.android.server.wm.WindowContainer
    boolean isOnTop() {
        return true;
    }

    @Override // com.android.server.wm.WindowContainer
    void onChildPositionChanged(WindowContainer windowContainer) {
        this.mWmService.updateFocusedWindowLocked(0, !this.mWmService.mPerDisplayFocusEnabled);
        this.mTaskSupervisor.updateTopResumedActivityIfNeeded("onChildPositionChanged");
    }

    @Override // com.android.server.wm.WindowContainer
    boolean isAttached() {
        return true;
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    void onSettingsRetrieved() {
        int size = this.mChildren.size();
        for (int i = 0; i < size; i++) {
            DisplayContent displayContent = (DisplayContent) this.mChildren.get(i);
            if (this.mWmService.mDisplayWindowSettings.updateSettingsForDisplay(displayContent)) {
                displayContent.reconfigureDisplayLocked();
                if (displayContent.isDefaultDisplay) {
                    this.mWmService.mAtmService.updateConfigurationLocked(this.mWmService.computeNewConfiguration(displayContent.getDisplayId()), null, false);
                }
            }
        }
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    boolean isLayoutNeeded() {
        int size = this.mChildren.size();
        for (int i = 0; i < size; i++) {
            if (((DisplayContent) this.mChildren.get(i)).isLayoutNeeded()) {
                return true;
            }
        }
        return false;
    }

    void getWindowsByName(ArrayList<WindowState> arrayList, String str) {
        int i;
        try {
            i = Integer.parseInt(str, 16);
            str = null;
        } catch (RuntimeException e) {
            i = 0;
        }
        getWindowsByName(arrayList, str, i);
    }

    private void getWindowsByName(final ArrayList<WindowState> arrayList, final String str, final int i) {
        forAllWindows(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda36
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$getWindowsByName$1(str, arrayList, i, (WindowState) obj);
            }
        }, true);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$getWindowsByName$1(String str, ArrayList arrayList, int i, WindowState windowState) {
        if (str != null) {
            if (windowState.mAttrs.getTitle().toString().contains(str)) {
                arrayList.add(windowState);
            }
        } else if (System.identityHashCode(windowState) == i) {
            arrayList.add(windowState);
        }
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    WindowToken getWindowToken(IBinder iBinder) {
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            WindowToken windowToken = ((DisplayContent) this.mChildren.get(size)).getWindowToken(iBinder);
            if (windowToken != null) {
                return windowToken;
            }
        }
        return null;
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    DisplayContent getWindowTokenDisplay(WindowToken windowToken) {
        if (windowToken == null) {
            return null;
        }
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            DisplayContent displayContent = (DisplayContent) this.mChildren.get(size);
            if (displayContent.getWindowToken(windowToken.token) == windowToken) {
                return displayContent;
            }
        }
        return null;
    }

    /* JADX INFO: Access modifiers changed from: package-private */
    @Override // com.android.server.wm.ConfigurationContainer
    public void dispatchConfigurationToChild(DisplayContent displayContent, Configuration configuration) {
        if (displayContent.isDefaultDisplay) {
            displayContent.performDisplayOverrideConfigUpdate(configuration);
        } else {
            displayContent.onConfigurationChanged(configuration);
        }
    }

    void refreshSecureSurfaceState() {
        forAllWindows(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda41
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$refreshSecureSurfaceState$2((WindowState) obj);
            }
        }, true);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$refreshSecureSurfaceState$2(WindowState windowState) {
        windowState.setSecureLocked(windowState.isSecureLocked());
    }

    void updateHiddenWhileSuspendedState(final ArraySet<String> arraySet, final boolean z) {
        forAllWindows(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda25
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$updateHiddenWhileSuspendedState$3(arraySet, z, (WindowState) obj);
            }
        }, false);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$updateHiddenWhileSuspendedState$3(ArraySet arraySet, boolean z, WindowState windowState) {
        if (arraySet.contains(windowState.getOwningPackage())) {
            windowState.setHiddenWhileSuspended(z);
        }
    }

    void updateAppOpsState() {
        forAllWindows(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda9
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                ((WindowState) obj).updateAppOpsState();
            }
        }, false);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$canShowStrictModeViolation$5(int i, WindowState windowState) {
        return windowState.mSession.mPid == i && windowState.isVisible();
    }

    boolean canShowStrictModeViolation(final int i) {
        return getWindow(new Predicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda47
            @Override // java.util.function.Predicate
            public final boolean test(Object obj) {
                return RootWindowContainer.lambda$canShowStrictModeViolation$5(i, (WindowState) obj);
            }
        }) != null;
    }

    void closeSystemDialogs(String str) {
        this.mCloseSystemDialogsReason = str;
        forAllWindows(this.mCloseSystemDialogsConsumer, false);
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    boolean hasPendingLayoutChanges(WindowAnimator windowAnimator) {
        int size = this.mChildren.size();
        boolean z = false;
        for (int i = 0; i < size; i++) {
            int i2 = ((DisplayContent) this.mChildren.get(i)).pendingLayoutChanges;
            if ((i2 & 4) != 0) {
                windowAnimator.mBulkUpdateParams |= 2;
            }
            if (i2 != 0) {
                z = true;
            }
        }
        return z;
    }

    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r11v0, types: [android.util.SparseIntArray] */
    /* JADX WARN: Type inference failed for: r15v1 */
    /* JADX WARN: Type inference failed for: r15v2, types: [int] */
    /* JADX WARN: Type inference failed for: r15v5 */
    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    boolean reclaimSomeSurfaceMemory(WindowStateAnimator windowStateAnimator, String str, boolean z) {
        boolean z2;
        WindowSurfaceController windowSurfaceController = windowStateAnimator.mSurfaceController;
        EventLogTags.writeWmNoSurfaceMemory(windowStateAnimator.mWin.toString(), windowStateAnimator.mSession.mPid, str);
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            Slog.i("WindowManager", "Out of memory for surface!  Looking for leaks...");
            int size = this.mChildren.size();
            boolean z3 = false;
            boolean zDestroyLeakedSurfaces = false;
            for (int i = 0; i < size; i++) {
                zDestroyLeakedSurfaces |= ((DisplayContent) this.mChildren.get(i)).destroyLeakedSurfaces();
            }
            if (zDestroyLeakedSurfaces) {
                z2 = false;
            } else {
                Slog.w("WindowManager", "No leaked surfaces; killing applications!");
                final ?? sparseIntArray = new SparseIntArray();
                int i2 = 0;
                z2 = false;
                while (i2 < size) {
                    ((DisplayContent) this.mChildren.get(i2)).forAllWindows(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda40
                        @Override // java.util.function.Consumer
                        public final void accept(Object obj) {
                            this.f$0.lambda$reclaimSomeSurfaceMemory$6(sparseIntArray, (WindowState) obj);
                        }
                    }, z3);
                    if (sparseIntArray.size() > 0) {
                        int size2 = sparseIntArray.size();
                        int[] iArr = new int[size2];
                        for (?? r15 = z3; r15 < size2; r15++) {
                            iArr[r15] = sparseIntArray.keyAt(r15);
                        }
                        try {
                            try {
                                if (this.mWmService.mActivityManager.killPids(iArr, "Free memory", z)) {
                                    z2 = true;
                                }
                            } catch (RemoteException e) {
                            }
                        } catch (RemoteException e2) {
                        }
                    }
                    i2++;
                    z3 = false;
                }
            }
            if (zDestroyLeakedSurfaces || z2) {
                Slog.w("WindowManager", "Looks like we have reclaimed some memory, clearing surface for retry.");
                if (windowSurfaceController != null) {
                    if (ProtoLogImpl_55917890.Cache.WM_SHOW_SURFACE_ALLOC_enabled[2]) {
                        ProtoLogImpl_55917890.i(ProtoLogGroup.WM_SHOW_SURFACE_ALLOC, 865845626039449679L, 0, null, String.valueOf(windowStateAnimator.mWin));
                    }
                    SurfaceControl.Transaction transaction = this.mWmService.mTransactionFactory.get();
                    windowStateAnimator.destroySurface(transaction);
                    transaction.apply();
                    if (windowStateAnimator.mWin.mActivityRecord != null) {
                        windowStateAnimator.mWin.mActivityRecord.removeStartingWindow();
                    }
                }
                try {
                    windowStateAnimator.mWin.mClient.dispatchGetNewSurface();
                } catch (RemoteException e3) {
                }
            }
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            return zDestroyLeakedSurfaces || z2;
        } catch (Throwable th) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$reclaimSomeSurfaceMemory$6(SparseIntArray sparseIntArray, WindowState windowState) {
        if (this.mWmService.mForceRemoves.contains(windowState)) {
            return;
        }
        WindowStateAnimator windowStateAnimator = windowState.mWinAnimator;
        if (windowStateAnimator.mSurfaceController != null) {
            sparseIntArray.append(windowStateAnimator.mSession.mPid, windowStateAnimator.mSession.mPid);
        }
    }

    void performSurfacePlacement() {
        Trace.traceBegin(32L, "performSurfacePlacement");
        try {
            performSurfacePlacementNoTrace();
        } finally {
            Trace.traceEnd(32L);
        }
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    void performSurfacePlacementNoTrace() {
        if (this.mWmService.mFocusMayChange) {
            this.mWmService.mFocusMayChange = false;
            this.mWmService.updateFocusedWindowLocked(3, false);
        }
        float f = Float.NaN;
        this.mScreenBrightnessOverride = Float.NaN;
        this.mUserActivityTimeout = -1L;
        this.mObscureApplicationContentOnSecondaryDisplays = false;
        this.mSustainedPerformanceModeCurrent = false;
        this.mWmService.mTransactionSequence++;
        DisplayContent defaultDisplayContentLocked = this.mWmService.getDefaultDisplayContentLocked();
        WindowSurfacePlacer windowSurfacePlacer = this.mWmService.mWindowPlacerLocked;
        Trace.traceBegin(32L, "applySurfaceChanges");
        try {
            try {
                applySurfaceChangesTransaction();
            } catch (RuntimeException e) {
                Slog.wtf("WindowManager", "Unhandled exception in Window Manager", e);
            }
            Trace.traceEnd(32L);
            if (Flags.bundleClientTransactionFlag()) {
                handleResizingWindows();
                this.mWmService.mAtmService.getLifecycleManager().dispatchPendingTransactions();
            }
            this.mWmService.mAtmService.mTaskOrganizerController.dispatchPendingEvents();
            this.mWmService.mAtmService.mTaskFragmentOrganizerController.dispatchPendingEvents();
            this.mWmService.mSyncEngine.onSurfacePlacement();
            checkAppTransitionReady(windowSurfacePlacer);
            RecentsAnimationController recentsAnimationController = this.mWmService.getRecentsAnimationController();
            if (recentsAnimationController != null) {
                recentsAnimationController.checkAnimationReady(defaultDisplayContentLocked.mWallpaperController);
            }
            this.mWmService.mAtmService.mBackNavigationController.checkAnimationReady(defaultDisplayContentLocked.mWallpaperController);
            for (int i = 0; i < this.mChildren.size(); i++) {
                DisplayContent displayContent = (DisplayContent) this.mChildren.get(i);
                if (displayContent.mWallpaperMayChange) {
                    if (ProtoLogImpl_55917890.Cache.WM_DEBUG_WALLPAPER_enabled[1]) {
                        ProtoLogImpl_55917890.v(ProtoLogGroup.WM_DEBUG_WALLPAPER, -4150611780753674023L, 0, null, null);
                    }
                    displayContent.pendingLayoutChanges |= 4;
                }
            }
            if (this.mWmService.mFocusMayChange) {
                this.mWmService.mFocusMayChange = false;
                this.mWmService.updateFocusedWindowLocked(2, false);
            }
            if (isLayoutNeeded()) {
                defaultDisplayContentLocked.pendingLayoutChanges |= 1;
            }
            if (!Flags.bundleClientTransactionFlag()) {
                handleResizingWindows();
            }
            clearFrameChangingWindows();
            if (this.mWmService.mDisplayFrozen && ProtoLogImpl_55917890.Cache.WM_DEBUG_ORIENTATION_enabled[1]) {
                ProtoLogImpl_55917890.v(ProtoLogGroup.WM_DEBUG_ORIENTATION, 4177291132772627699L, 3, null, Boolean.valueOf(this.mOrientationChangeComplete));
            }
            if (this.mOrientationChangeComplete) {
                if (this.mWmService.mWindowsFreezingScreen != 0) {
                    this.mWmService.mWindowsFreezingScreen = 0;
                    this.mWmService.mLastFinishedFreezeSource = this.mLastWindowFreezeSource;
                    this.mWmService.mH.removeMessages(11);
                }
                this.mWmService.stopFreezingDisplayLocked();
            }
            int size = this.mWmService.mDestroySurface.size();
            if (size > 0) {
                do {
                    size--;
                    WindowState windowState = this.mWmService.mDestroySurface.get(size);
                    windowState.mDestroying = false;
                    DisplayContent displayContent2 = windowState.getDisplayContent();
                    if (displayContent2.mInputMethodWindow == windowState) {
                        displayContent2.setInputMethodWindowLocked(null);
                    }
                    if (displayContent2.mWallpaperController.isWallpaperTarget(windowState)) {
                        displayContent2.pendingLayoutChanges |= 4;
                    }
                    windowState.destroySurfaceUnchecked();
                } while (size > 0);
                this.mWmService.mDestroySurface.clear();
            }
            for (int i2 = 0; i2 < this.mChildren.size(); i2++) {
                DisplayContent displayContent3 = (DisplayContent) this.mChildren.get(i2);
                if (displayContent3.pendingLayoutChanges != 0) {
                    displayContent3.setLayoutNeeded();
                }
            }
            if (!this.mWmService.mDisplayFrozen) {
                if (this.mScreenBrightnessOverride >= 0.0f && this.mScreenBrightnessOverride <= 1.0f) {
                    f = this.mScreenBrightnessOverride;
                }
                this.mHandler.obtainMessage(1, Float.floatToIntBits(f), 0).sendToTarget();
                this.mHandler.obtainMessage(2, Long.valueOf(this.mUserActivityTimeout)).sendToTarget();
            }
            if (this.mSustainedPerformanceModeCurrent != this.mSustainedPerformanceModeEnabled) {
                this.mSustainedPerformanceModeEnabled = this.mSustainedPerformanceModeCurrent;
                this.mWmService.mPowerManagerInternal.setPowerMode(2, this.mSustainedPerformanceModeEnabled);
            }
            if (this.mUpdateRotation) {
                if (ProtoLogImpl_55917890.Cache.WM_DEBUG_ORIENTATION_enabled[0]) {
                    ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_ORIENTATION, -5513616928833586179L, 0, null, null);
                }
                this.mUpdateRotation = updateRotationUnchecked();
            }
            if (!this.mWmService.mWaitingForDrawnCallbacks.isEmpty() || (this.mOrientationChangeComplete && !isLayoutNeeded() && !this.mUpdateRotation)) {
                this.mWmService.checkDrawnWindowsLocked();
            }
            forAllDisplays(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda37
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    RootWindowContainer.lambda$performSurfacePlacementNoTrace$7((DisplayContent) obj);
                }
            });
            this.mWmService.enableScreenIfNeededLocked();
            this.mWmService.scheduleAnimationLocked();
        } catch (Throwable th) {
            Trace.traceEnd(32L);
            throw th;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$performSurfacePlacementNoTrace$7(DisplayContent displayContent) {
        displayContent.getInputMonitor().updateInputWindowsLw(true);
        displayContent.updateSystemGestureExclusion();
        displayContent.updateKeepClearAreas();
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    private void checkAppTransitionReady(WindowSurfacePlacer windowSurfacePlacer) {
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            DisplayContent displayContent = (DisplayContent) this.mChildren.get(size);
            if (displayContent.mAppTransition.isReady()) {
                displayContent.mAppTransitionController.handleAppTransitionReady();
            }
            if (displayContent.mAppTransition.isRunning() && !displayContent.isAppTransitioning()) {
                displayContent.handleAnimatingStoppedAndTransition();
            }
        }
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    private void applySurfaceChangesTransaction() {
        DisplayContent displayContent = this.mDefaultDisplay;
        DisplayInfo displayInfo = displayContent.getDisplayInfo();
        int i = displayInfo.logicalWidth;
        int i2 = displayInfo.logicalHeight;
        SurfaceControl.Transaction syncTransaction = displayContent.getSyncTransaction();
        if (this.mWmService.mWatermark != null) {
            this.mWmService.mWatermark.positionSurface(i, i2, syncTransaction);
        }
        if (this.mWmService.mStrictModeFlash != null) {
            this.mWmService.mStrictModeFlash.positionSurface(i, i2, syncTransaction);
        }
        if (this.mWmService.mEmulatorDisplayOverlay != null) {
            this.mWmService.mEmulatorDisplayOverlay.positionSurface(i, i2, displayContent.getRotation(), syncTransaction);
        }
        int size = this.mChildren.size();
        for (int i3 = 0; i3 < size; i3++) {
            DisplayContent displayContent2 = (DisplayContent) this.mChildren.get(i3);
            displayContent2.applySurfaceChangesTransaction();
            this.mDisplayTransactions.append(displayContent2.mDisplayId, displayContent2.getSyncTransaction());
        }
        this.mWmService.mDisplayManagerInternal.performTraversal(syncTransaction, this.mDisplayTransactions);
        this.mDisplayTransactions.clear();
    }

    private void handleResizingWindows() {
        for (int size = this.mWmService.mResizingWindows.size() - 1; size >= 0; size--) {
            WindowState windowState = this.mWmService.mResizingWindows.get(size);
            if (!windowState.mAppFreezing && !windowState.getDisplayContent().mWaitingForConfig) {
                windowState.reportResized();
                this.mWmService.mResizingWindows.remove(size);
            }
        }
    }

    private void clearFrameChangingWindows() {
        ArrayList<WindowState> arrayList = this.mWmService.mFrameChangingWindows;
        for (int size = arrayList.size() - 1; size >= 0; size--) {
            arrayList.get(size).updateLastFrames();
        }
        arrayList.clear();
    }

    boolean handleNotObscuredLocked(WindowState windowState, boolean z, boolean z2) {
        boolean zIsOnScreen = windowState.isOnScreen();
        boolean z3 = false;
        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_KEEP_SCREEN_ON_enabled[0]) {
            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_KEEP_SCREEN_ON, -7698723716637247994L, 508, null, String.valueOf(windowState), Boolean.valueOf(windowState.mHasSurface), Boolean.valueOf(zIsOnScreen), Boolean.valueOf(windowState.isDisplayed()), Long.valueOf(windowState.mAttrs.userActivityTimeout));
        }
        if (!zIsOnScreen) {
            return false;
        }
        if (!z2 && windowState.mAttrs.userActivityTimeout >= 0 && this.mUserActivityTimeout < 0) {
            this.mUserActivityTimeout = windowState.mAttrs.userActivityTimeout;
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_KEEP_SCREEN_ON_enabled[0]) {
                ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_KEEP_SCREEN_ON, 8621291657500572364L, 1, null, Long.valueOf(this.mUserActivityTimeout));
            }
        }
        if (windowState.isDrawn() || (windowState.mActivityRecord != null && windowState.mActivityRecord.firstWindowDrawn && windowState.mActivityRecord.isVisibleRequested())) {
            if (!z2 && windowState.mAttrs.screenBrightness >= 0.0f && Float.isNaN(this.mScreenBrightnessOverride)) {
                this.mScreenBrightnessOverride = windowState.mAttrs.screenBrightness;
            }
            DisplayContent displayContent = windowState.getDisplayContent();
            if (displayContent == null || !displayContent.isDefaultDisplay) {
                if (displayContent != null && (!this.mObscureApplicationContentOnSecondaryDisplays || displayContent.isKeyguardAlwaysUnlocked() || (z && windowState.mAttrs.type == 2009))) {
                    z3 = true;
                }
            } else {
                if (windowState.isDreamWindow() || this.mWmService.mPolicy.isKeyguardShowing()) {
                    this.mObscureApplicationContentOnSecondaryDisplays = true;
                }
                z3 = true;
            }
            if ((windowState.mAttrs.privateFlags & 65536) != 0) {
                this.mSustainedPerformanceModeCurrent = true;
            }
        }
        return z3;
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    boolean updateRotationUnchecked() {
        boolean z = false;
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            if (((DisplayContent) this.mChildren.get(size)).getDisplayRotation().updateRotationAndSendNewConfigIfChanged()) {
                z = true;
            }
        }
        return z;
    }

    boolean copyAnimToLayoutParams() {
        boolean z;
        int i = this.mWmService.mAnimator.mBulkUpdateParams;
        if ((i & 1) == 0) {
            z = false;
        } else {
            this.mUpdateRotation = true;
            z = true;
        }
        if (this.mOrientationChangeComplete) {
            this.mLastWindowFreezeSource = this.mWmService.mAnimator.mLastWindowFreezeSource;
            if (this.mWmService.mWindowsFreezingScreen != 0) {
                z = true;
            }
        }
        if ((i & 2) != 0) {
            this.mWallpaperActionPending = true;
        }
        return z;
    }

    private final class MyHandler extends Handler {
        public MyHandler(Looper looper) {
            super(looper);
        }

        @Override // android.os.Handler
        public void handleMessage(Message message) {
            switch (message.what) {
                case 1:
                    RootWindowContainer.this.mWmService.mPowerManagerInternal.setScreenBrightnessOverrideFromWindowManager(Float.intBitsToFloat(message.arg1));
                    return;
                case 2:
                    RootWindowContainer.this.mWmService.mPowerManagerInternal.setUserActivityTimeoutOverrideFromWindowManager(((Long) message.obj).longValue());
                    return;
                case 3:
                    WindowManagerGlobalLock windowManagerGlobalLock = RootWindowContainer.this.mService.mGlobalLock;
                    WindowManagerService.boostPriorityForLockedSection();
                    synchronized (windowManagerGlobalLock) {
                        try {
                            RootWindowContainer.this.sendSleepTransition((DisplayContent) message.obj);
                        } finally {
                            WindowManagerService.resetPriorityAfterLockedSection();
                        }
                        break;
                    }
                    return;
                default:
                    return;
            }
        }
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    void dumpDisplayContents(PrintWriter printWriter) {
        printWriter.println("WINDOW MANAGER DISPLAY CONTENTS (dumpsys window displays)");
        if (this.mWmService.mDisplayReady) {
            int size = this.mChildren.size();
            for (int i = 0; i < size; i++) {
                ((DisplayContent) this.mChildren.get(i)).dump(printWriter, "  ", true);
            }
            return;
        }
        printWriter.println("  NO DISPLAY");
    }

    void dumpTopFocusedDisplayId(PrintWriter printWriter) {
        printWriter.print("  mTopFocusedDisplayId=");
        printWriter.println(this.mTopFocusedDisplayId);
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    void dumpLayoutNeededDisplayIds(PrintWriter printWriter) {
        if (!isLayoutNeeded()) {
            return;
        }
        printWriter.print("  mLayoutNeeded on displays=");
        int size = this.mChildren.size();
        for (int i = 0; i < size; i++) {
            DisplayContent displayContent = (DisplayContent) this.mChildren.get(i);
            if (displayContent.isLayoutNeeded()) {
                printWriter.print(displayContent.getDisplayId());
            }
        }
        printWriter.println();
    }

    void dumpWindowsNoHeader(final PrintWriter printWriter, final boolean z, final ArrayList<WindowState> arrayList) {
        final int[] iArr = new int[1];
        forAllWindows(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda30
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$dumpWindowsNoHeader$8(arrayList, printWriter, iArr, z, (WindowState) obj);
            }
        }, true);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$dumpWindowsNoHeader$8(ArrayList arrayList, PrintWriter printWriter, int[] iArr, boolean z, WindowState windowState) {
        if (arrayList == null || arrayList.contains(windowState)) {
            printWriter.println("  Window #" + iArr[0] + " " + windowState + ":");
            windowState.dump(printWriter, "    ", z || arrayList != null);
            iArr[0] = iArr[0] + 1;
        }
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    void dumpTokens(PrintWriter printWriter, boolean z) {
        printWriter.println("  All tokens:");
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            ((DisplayContent) this.mChildren.get(size)).dumpTokens(printWriter, z);
        }
    }

    @Override // com.android.server.wm.WindowContainer, com.android.server.wm.ConfigurationContainer
    public void dumpDebug(ProtoOutputStream protoOutputStream, long j, int i) {
        if (i == 2 && !isVisible()) {
            return;
        }
        long jStart = protoOutputStream.start(j);
        super.dumpDebug(protoOutputStream, 1146756268033L, i);
        this.mTaskSupervisor.getKeyguardController().dumpDebug(protoOutputStream, 1146756268037L);
        protoOutputStream.write(1133871366150L, this.mTaskSupervisor.mRecentTasks.isRecentsComponentHomeActivity(this.mCurrentUser));
        protoOutputStream.end(jStart);
    }

    @Override // com.android.server.wm.ConfigurationContainer
    String getName() {
        return "ROOT";
    }

    /* JADX INFO: Access modifiers changed from: protected */
    @Override // com.android.server.wm.WindowContainer
    public void removeChild(DisplayContent displayContent) {
        super.removeChild(displayContent);
        if (this.mTopFocusedDisplayId == displayContent.getDisplayId()) {
            this.mWmService.updateFocusedWindowLocked(0, true);
        }
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    void forAllDisplays(Consumer<DisplayContent> consumer) {
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            consumer.accept((DisplayContent) this.mChildren.get(size));
        }
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    void forAllDisplayPolicies(Consumer<DisplayPolicy> consumer) {
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            consumer.accept(((DisplayContent) this.mChildren.get(size)).getDisplayPolicy());
        }
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    WindowState getCurrentInputMethodWindow() {
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            DisplayContent displayContent = (DisplayContent) this.mChildren.get(size);
            if (displayContent.mInputMethodWindow != null) {
                return displayContent.mInputMethodWindow;
            }
        }
        return null;
    }

    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$PrimitiveArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:596)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    void getDisplayContextsWithNonToastVisibleWindows(final int i, List<Context> list) {
        if (list == null) {
            return;
        }
        for (int size = this.mChildren.size() - 1; size >= 0; size--) {
            DisplayContent displayContent = (DisplayContent) this.mChildren.get(size);
            if (displayContent.getWindow(new Predicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda24
                @Override // java.util.function.Predicate
                public final boolean test(Object obj) {
                    return RootWindowContainer.lambda$getDisplayContextsWithNonToastVisibleWindows$9(i, (WindowState) obj);
                }
            }) != null) {
                list.add(displayContent.getDisplayUiContext());
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$getDisplayContextsWithNonToastVisibleWindows$9(int i, WindowState windowState) {
        return i == windowState.mSession.mPid && windowState.isVisibleNow() && windowState.mAttrs.type != 2005;
    }

    @Nullable
    Context getDisplayUiContext(int i) {
        if (getDisplayContent(i) != null) {
            return getDisplayContent(i).getDisplayUiContext();
        }
        return null;
    }

    void setWindowManager(WindowManagerService windowManagerService) {
        this.mWindowManager = windowManagerService;
        this.mDisplayManager = (DisplayManager) this.mService.mContext.getSystemService(DisplayManager.class);
        this.mDisplayManager.registerDisplayListener(this, this.mService.mUiHandler);
        this.mDisplayManagerInternal = (DisplayManagerInternal) LocalServices.getService(DisplayManagerInternal.class);
        for (Display display : this.mDisplayManager.getDisplays()) {
            DisplayContent displayContent = new DisplayContent(display, this, this.mDeviceStateController);
            addChild(displayContent, Integer.MIN_VALUE);
            if (displayContent.mDisplayId == 0) {
                this.mDefaultDisplay = displayContent;
            }
        }
        TaskDisplayArea defaultTaskDisplayArea = getDefaultTaskDisplayArea();
        defaultTaskDisplayArea.getOrCreateRootHomeTask(true);
        positionChildAt(Integer.MAX_VALUE, defaultTaskDisplayArea.mDisplayContent, false);
    }

    void onDisplayManagerReceivedDeviceState(int i) {
        this.mDeviceStateController.onDeviceStateReceivedByDisplayManager(i);
    }

    DisplayContent getDefaultDisplay() {
        return this.mDefaultDisplay;
    }

    @NonNull
    DisplayRotationCoordinator getDisplayRotationCoordinator() {
        return this.mDisplayRotationCoordinator;
    }

    TaskDisplayArea getDefaultTaskDisplayArea() {
        return this.mDefaultDisplay.getDefaultTaskDisplayArea();
    }

    DisplayContent getDisplayContent(String str) {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            DisplayContent childAt = getChildAt(childCount);
            if (childAt.mDisplay.isValid() && childAt.mDisplay.getUniqueId().equals(str)) {
                return childAt;
            }
        }
        return null;
    }

    DisplayContent getDisplayContent(int i) {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            DisplayContent childAt = getChildAt(childCount);
            if (childAt.mDisplayId == i) {
                return childAt;
            }
        }
        return null;
    }

    @Nullable
    DisplayContent getDisplayContentOrCreate(int i) {
        Display display;
        DisplayContent displayContent = getDisplayContent(i);
        if (displayContent != null) {
            return displayContent;
        }
        if (this.mDisplayManager == null || (display = this.mDisplayManager.getDisplay(i)) == null) {
            return null;
        }
        DisplayContent displayContent2 = new DisplayContent(display, this, this.mDeviceStateController);
        addChild(displayContent2, Integer.MIN_VALUE);
        return displayContent2;
    }

    ActivityRecord getDefaultDisplayHomeActivityForUser(int i) {
        return getDefaultTaskDisplayArea().getHomeActivityForUser(i);
    }

    boolean startHomeOnAllDisplays(int i, String str) {
        boolean zStartHomeOnDisplay = false;
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            zStartHomeOnDisplay |= startHomeOnDisplay(i, str, getChildAt(childCount).mDisplayId);
        }
        return zStartHomeOnDisplay;
    }

    void startHomeOnEmptyDisplays(final String str) {
        forAllTaskDisplayAreas(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda29
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                this.f$0.lambda$startHomeOnEmptyDisplays$10(str, (TaskDisplayArea) obj);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$startHomeOnEmptyDisplays$10(String str, TaskDisplayArea taskDisplayArea) {
        if (taskDisplayArea.topRunningActivity() == null) {
            startHomeOnTaskDisplayArea(this.mWmService.getUserAssignedToDisplay(taskDisplayArea.getDisplayId()), str, taskDisplayArea, false, false);
        }
    }

    boolean startHomeOnDisplay(int i, String str, int i2) {
        return startHomeOnDisplay(i, str, i2, false, false);
    }

    boolean startHomeOnDisplay(final int i, final String str, int i2, final boolean z, final boolean z2) {
        if (i2 == -1) {
            Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
            i2 = topDisplayFocusedRootTask != null ? topDisplayFocusedRootTask.getDisplayId() : 0;
        }
        return ((Boolean) getDisplayContent(i2).reduceOnAllTaskDisplayAreas(new BiFunction() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda48
            @Override // java.util.function.BiFunction
            public final Object apply(Object obj, Object obj2) {
                return this.f$0.lambda$startHomeOnDisplay$11(i, str, z, z2, (TaskDisplayArea) obj, (Boolean) obj2);
            }
        }, false)).booleanValue();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ Boolean lambda$startHomeOnDisplay$11(int i, String str, boolean z, boolean z2, TaskDisplayArea taskDisplayArea, Boolean bool) {
        return Boolean.valueOf(startHomeOnTaskDisplayArea(i, str, taskDisplayArea, z, z2) | bool.booleanValue());
    }

    boolean startHomeOnTaskDisplayArea(int i, String str, TaskDisplayArea taskDisplayArea, boolean z, boolean z2) {
        Intent homeIntent;
        ActivityInfo activityInfoResolveHomeActivity;
        if (taskDisplayArea == null) {
            Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
            taskDisplayArea = topDisplayFocusedRootTask != null ? topDisplayFocusedRootTask.getDisplayArea() : getDefaultTaskDisplayArea();
        }
        if (taskDisplayArea == getDefaultTaskDisplayArea() || this.mWmService.shouldPlacePrimaryHomeOnDisplay(taskDisplayArea.getDisplayId(), i)) {
            homeIntent = this.mService.getHomeIntent();
            activityInfoResolveHomeActivity = resolveHomeActivity(i, homeIntent);
        } else if (!shouldPlaceSecondaryHomeOnDisplayArea(taskDisplayArea)) {
            activityInfoResolveHomeActivity = null;
            homeIntent = null;
        } else {
            Pair<ActivityInfo, Intent> pairResolveSecondaryHomeActivity = resolveSecondaryHomeActivity(i, taskDisplayArea);
            activityInfoResolveHomeActivity = (ActivityInfo) pairResolveSecondaryHomeActivity.first;
            homeIntent = (Intent) pairResolveSecondaryHomeActivity.second;
        }
        if (activityInfoResolveHomeActivity == null || homeIntent == null || !canStartHomeOnDisplayArea(activityInfoResolveHomeActivity, taskDisplayArea, z)) {
            return false;
        }
        if (this.mService.mAmInternal.shouldDelayHomeLaunch(i)) {
            Slog.d("WindowManager", "ThemeHomeDelay: Home launch was deferred with user " + i);
            return false;
        }
        homeIntent.setComponent(new ComponentName(activityInfoResolveHomeActivity.applicationInfo.packageName, activityInfoResolveHomeActivity.name));
        homeIntent.setFlags(homeIntent.getFlags() | 268435456);
        if (z2) {
            homeIntent.putExtra("android.intent.extra.FROM_HOME_KEY", true);
            if (this.mWindowManager.getRecentsAnimationController() != null) {
                this.mWindowManager.getRecentsAnimationController().cancelAnimationForHomeStart();
            }
        }
        homeIntent.putExtra("android.intent.extra.EXTRA_START_REASON", str);
        this.mService.getActivityStartController().startHomeActivity(homeIntent, activityInfoResolveHomeActivity, str + ":" + i + ":" + UserHandle.getUserId(activityInfoResolveHomeActivity.applicationInfo.uid) + ":" + taskDisplayArea.getDisplayId(), taskDisplayArea);
        return true;
    }

    @VisibleForTesting
    ActivityInfo resolveHomeActivity(int i, Intent intent) {
        ActivityInfo activityInfo;
        ComponentName component = intent.getComponent();
        try {
            if (component != null) {
                activityInfo = AppGlobals.getPackageManager().getActivityInfo(component, 1024L, i);
            } else {
                ResolveInfo resolveInfoResolveIntent = this.mTaskSupervisor.resolveIntent(intent, intent.resolveTypeIfNeeded(this.mService.mContext.getContentResolver()), i, 1024, Binder.getCallingUid(), Binder.getCallingPid());
                if (resolveInfoResolveIntent == null) {
                    activityInfo = null;
                } else {
                    activityInfo = resolveInfoResolveIntent.activityInfo;
                }
            }
        } catch (RemoteException e) {
            activityInfo = null;
        }
        if (activityInfo == null) {
            Slogf.wtf("WindowManager", new Exception(), "No home screen found for %s and user %d", intent, Integer.valueOf(i));
            return null;
        }
        ActivityInfo activityInfo2 = new ActivityInfo(activityInfo);
        activityInfo2.applicationInfo = this.mService.getAppInfoForUser(activityInfo2.applicationInfo, i);
        return activityInfo2;
    }

    @VisibleForTesting
    Pair<ActivityInfo, Intent> resolveSecondaryHomeActivity(int i, @NonNull TaskDisplayArea taskDisplayArea) {
        ComponentName customHomeComponent;
        if (taskDisplayArea == getDefaultTaskDisplayArea()) {
            throw new IllegalArgumentException("resolveSecondaryHomeActivity: Should not be default task container");
        }
        Intent homeIntent = this.mService.getHomeIntent();
        ActivityInfo activityInfoResolveHomeActivity = resolveHomeActivity(i, homeIntent);
        boolean z = activityInfoResolveHomeActivity != null;
        if (android.companion.virtual.flags.Flags.vdmCustomHome()) {
            if (taskDisplayArea.getDisplayContent() != null) {
                customHomeComponent = taskDisplayArea.getDisplayContent().getCustomHomeComponent();
            } else {
                customHomeComponent = null;
            }
            if (customHomeComponent != null) {
                homeIntent.setComponent(customHomeComponent);
                ActivityInfo activityInfoResolveHomeActivity2 = resolveHomeActivity(i, homeIntent);
                if (activityInfoResolveHomeActivity2 != null) {
                    z = false;
                    activityInfoResolveHomeActivity = activityInfoResolveHomeActivity2;
                }
            }
        }
        if (z) {
            if (ResolverActivity.class.getName().equals(activityInfoResolveHomeActivity.name)) {
                activityInfoResolveHomeActivity = null;
            } else {
                homeIntent = this.mService.getSecondaryHomeIntent(activityInfoResolveHomeActivity.applicationInfo.packageName);
                List<ResolveInfo> listResolveActivities = resolveActivities(i, homeIntent);
                int size = listResolveActivities.size();
                String str = activityInfoResolveHomeActivity.name;
                int i2 = 0;
                while (true) {
                    if (i2 >= size) {
                        activityInfoResolveHomeActivity = null;
                        break;
                    }
                    ResolveInfo resolveInfo = listResolveActivities.get(i2);
                    if (!resolveInfo.activityInfo.name.equals(str)) {
                        i2++;
                    } else {
                        activityInfoResolveHomeActivity = resolveInfo.activityInfo;
                        break;
                    }
                }
                if (activityInfoResolveHomeActivity == null && size > 0) {
                    activityInfoResolveHomeActivity = listResolveActivities.get(0).activityInfo;
                }
            }
        }
        if (activityInfoResolveHomeActivity != null && !canStartHomeOnDisplayArea(activityInfoResolveHomeActivity, taskDisplayArea, false)) {
            activityInfoResolveHomeActivity = null;
        }
        if (activityInfoResolveHomeActivity == null) {
            homeIntent = this.mService.getSecondaryHomeIntent(null);
            activityInfoResolveHomeActivity = resolveHomeActivity(i, homeIntent);
        }
        return Pair.create(activityInfoResolveHomeActivity, homeIntent);
    }

    @VisibleForTesting
    List<ResolveInfo> resolveActivities(int i, Intent intent) {
        try {
            return AppGlobals.getPackageManager().queryIntentActivities(intent, intent.resolveTypeIfNeeded(this.mService.mContext.getContentResolver()), 1024L, i).getList();
        } catch (RemoteException e) {
            return new ArrayList();
        }
    }

    boolean resumeHomeActivity(ActivityRecord activityRecord, String str, TaskDisplayArea taskDisplayArea) {
        TaskDisplayArea defaultTaskDisplayArea;
        if (!this.mService.isBooting() && !this.mService.isBooted()) {
            return false;
        }
        if (taskDisplayArea != null) {
            defaultTaskDisplayArea = taskDisplayArea;
        } else {
            defaultTaskDisplayArea = getDefaultTaskDisplayArea();
        }
        ActivityRecord homeActivity = defaultTaskDisplayArea.getHomeActivity();
        String str2 = str + " resumeHomeActivity";
        if (homeActivity != null && !homeActivity.finishing) {
            homeActivity.moveFocusableActivityToTop(str2);
            return resumeFocusedTasksTopActivities(homeActivity.getRootTask(), activityRecord, null);
        }
        return startHomeOnTaskDisplayArea(this.mWmService.getUserAssignedToDisplay(defaultTaskDisplayArea.getDisplayId()), str2, defaultTaskDisplayArea, false, false);
    }

    boolean shouldPlacePrimaryHomeOnDisplay(int i) {
        return i == 0 || (i != -1 && (i == this.mService.mVr2dDisplayId || this.mWmService.shouldPlacePrimaryHomeOnDisplay(i)));
    }

    boolean shouldPlaceSecondaryHomeOnDisplayArea(TaskDisplayArea taskDisplayArea) {
        DisplayContent displayContent;
        if (getDefaultTaskDisplayArea() == taskDisplayArea) {
            throw new IllegalArgumentException("shouldPlaceSecondaryHomeOnDisplay: Should not be on default task container");
        }
        if (taskDisplayArea == null || !taskDisplayArea.canHostHomeTask()) {
            return false;
        }
        if (taskDisplayArea.getDisplayId() == 0 || this.mService.mSupportsMultiDisplay) {
            return (Settings.Global.getInt(this.mService.mContext.getContentResolver(), "device_provisioned", 0) != 0) && StorageManager.isCeStorageUnlocked(this.mCurrentUser) && (displayContent = taskDisplayArea.getDisplayContent()) != null && !displayContent.isRemoved() && displayContent.isHomeSupported();
        }
        return false;
    }

    boolean canStartHomeOnDisplayArea(ActivityInfo activityInfo, TaskDisplayArea taskDisplayArea, boolean z) {
        if (this.mService.mFactoryTest == 1 && this.mService.mTopAction == null) {
            return false;
        }
        WindowProcessController processController = this.mService.getProcessController(activityInfo.processName, activityInfo.applicationInfo.uid);
        if (!z && processController != null && processController.isInstrumenting()) {
            return false;
        }
        if (taskDisplayArea != null && !taskDisplayArea.canHostHomeTask()) {
            return false;
        }
        if (shouldPlacePrimaryHomeOnDisplay(taskDisplayArea != null ? taskDisplayArea.getDisplayId() : -1)) {
            return true;
        }
        if (shouldPlaceSecondaryHomeOnDisplayArea(taskDisplayArea)) {
            return activityInfo.launchMode != 2 && activityInfo.launchMode != 3;
        }
        return false;
    }

    void ensureVisibilityAndConfig(@Nullable ActivityRecord activityRecord, @NonNull DisplayContent displayContent, boolean z) {
        ensureActivitiesVisible(null, false);
        Configuration configurationUpdateOrientation = displayContent.updateOrientation(activityRecord, true);
        if (activityRecord != null) {
            activityRecord.reportDescendantOrientationChangeIfNeeded();
        }
        displayContent.updateDisplayOverrideConfigurationLocked(configurationUpdateOrientation, activityRecord, z);
    }

    List<ActivityAssistInfo> getTopVisibleActivities() {
        final ArrayList arrayList = new ArrayList();
        final ArrayList arrayList2 = new ArrayList();
        final Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
        forAllRootTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda5
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$getTopVisibleActivities$12(arrayList2, topDisplayFocusedRootTask, arrayList, (Task) obj);
            }
        });
        return arrayList;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$getTopVisibleActivities$12(ArrayList arrayList, Task task, ArrayList arrayList2, Task task2) {
        ActivityRecord topNonFinishingActivity;
        ActivityRecord topNonFinishingActivity2;
        if (task2.shouldBeVisible(null) && (topNonFinishingActivity = task2.getTopNonFinishingActivity()) != null) {
            arrayList.clear();
            arrayList.add(new ActivityAssistInfo(topNonFinishingActivity));
            Task adjacentTask = topNonFinishingActivity.getTask().getAdjacentTask();
            if (adjacentTask != null && (topNonFinishingActivity2 = adjacentTask.getTopNonFinishingActivity()) != null) {
                arrayList.add(new ActivityAssistInfo(topNonFinishingActivity2));
            }
            if (task2 == task) {
                arrayList2.addAll(0, arrayList);
            } else {
                arrayList2.addAll(arrayList);
            }
        }
    }

    @Nullable
    Task getTopDisplayFocusedRootTask() {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            Task focusedRootTask = getChildAt(childCount).getFocusedRootTask();
            if (focusedRootTask != null) {
                return focusedRootTask;
            }
        }
        return null;
    }

    @Nullable
    ActivityRecord getTopResumedActivity() {
        Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
        if (topDisplayFocusedRootTask == null) {
            return null;
        }
        ActivityRecord topResumedActivity = topDisplayFocusedRootTask.getTopResumedActivity();
        if (topResumedActivity != null && topResumedActivity.app != null) {
            return topResumedActivity;
        }
        return (ActivityRecord) getItemFromTaskDisplayAreas(new Function() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda26
            @Override // java.util.function.Function
            public final Object apply(Object obj) {
                return ((TaskDisplayArea) obj).getFocusedActivity();
            }
        });
    }

    boolean isTopDisplayFocusedRootTask(Task task) {
        return task != null && task == getTopDisplayFocusedRootTask();
    }

    boolean attachApplication(WindowProcessController windowProcessController) throws RemoteException {
        ArrayList<ActivityRecord> arrayList = this.mService.mStartingProcessActivities;
        RemoteException e = null;
        boolean z = false;
        for (int size = arrayList.size() - 1; size >= 0; size--) {
            ActivityRecord activityRecord = arrayList.get(size);
            if (windowProcessController.mUid == activityRecord.info.applicationInfo.uid && windowProcessController.mName.equals(activityRecord.processName)) {
                arrayList.remove(size);
                TaskFragment taskFragment = activityRecord.getTaskFragment();
                if (taskFragment != null && !activityRecord.finishing && activityRecord.app == null && activityRecord.shouldBeVisible(true) && activityRecord.showToCurrentUser()) {
                    try {
                        if (this.mTaskSupervisor.realStartActivityLocked(activityRecord, windowProcessController, activityRecord.isFocusable() && activityRecord == taskFragment.topRunningActivity(), true)) {
                            z = true;
                        }
                    } catch (RemoteException e2) {
                        e = e2;
                        Slog.w("WindowManager", "Exception in new process when starting " + activityRecord, e);
                    }
                }
            }
        }
        if (e != null) {
            throw e;
        }
        return z;
    }

    void ensureActivitiesVisible() {
        ensureActivitiesVisible(null);
    }

    void ensureActivitiesVisible(ActivityRecord activityRecord) {
        ensureActivitiesVisible(activityRecord, true);
    }

    void ensureActivitiesVisible(ActivityRecord activityRecord, boolean z) {
        if (this.mTaskSupervisor.inActivityVisibilityUpdate() || this.mTaskSupervisor.isRootVisibilityUpdateDeferred()) {
            return;
        }
        this.mTaskSupervisor.beginActivityVisibilityUpdate();
        try {
            for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
                getChildAt(childCount).ensureActivitiesVisible(activityRecord, z);
            }
            this.mTaskSupervisor.endActivityVisibilityUpdate();
        } catch (Throwable th) {
            this.mTaskSupervisor.endActivityVisibilityUpdate();
            throw th;
        }
    }

    boolean switchUser(final int i, UserState userState) {
        Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
        int rootTaskId = topDisplayFocusedRootTask != null ? topDisplayFocusedRootTask.getRootTaskId() : -1;
        removeRootTasksInWindowingModes(2);
        this.mUserRootTaskInFront.put(this.mCurrentUser, rootTaskId);
        this.mCurrentUser = i;
        this.mTaskSupervisor.mStartingUsers.add(userState);
        forAllRootTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda18
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                ((Task) obj).switchUser(i);
            }
        });
        if (topDisplayFocusedRootTask != null && isAlwaysVisibleUser(topDisplayFocusedRootTask.mUserId)) {
            Slog.i("WindowManager", "Persisting top task because it belongs to an always-visible user");
            this.mUserRootTaskInFront.put(this.mCurrentUser, rootTaskId);
        }
        Task rootTask = getRootTask(this.mUserRootTaskInFront.get(i));
        if (rootTask == null) {
            rootTask = getDefaultTaskDisplayArea().getOrCreateRootHomeTask();
        }
        boolean zIsActivityTypeHome = rootTask.isActivityTypeHome();
        if (rootTask.isOnHomeDisplay()) {
            rootTask.moveToFront("switchUserOnHomeDisplay");
        } else {
            resumeHomeActivity(null, "switchUserOnOtherDisplay", getDefaultTaskDisplayArea());
        }
        return zIsActivityTypeHome;
    }

    private boolean isAlwaysVisibleUser(int i) {
        UserProperties userProperties = ((UserManagerInternal) LocalServices.getService(UserManagerInternal.class)).getUserProperties(i);
        return userProperties != null && userProperties.getAlwaysVisible();
    }

    void removeUser(int i) {
        this.mUserRootTaskInFront.delete(i);
    }

    void updateUserRootTask(int i, Task task) {
        if (i != this.mCurrentUser) {
            if (task == null) {
                task = getDefaultTaskDisplayArea().getOrCreateRootHomeTask();
            }
            this.mUserRootTaskInFront.put(i, task.getRootTaskId());
        }
    }

    void moveRootTaskToTaskDisplayArea(int i, TaskDisplayArea taskDisplayArea, boolean z) {
        Task rootTask = getRootTask(i);
        if (rootTask == null) {
            throw new IllegalArgumentException("moveRootTaskToTaskDisplayArea: Unknown rootTaskId=" + i);
        }
        TaskDisplayArea displayArea = rootTask.getDisplayArea();
        if (displayArea == null) {
            throw new IllegalStateException("moveRootTaskToTaskDisplayArea: rootTask=" + rootTask + " is not attached to any task display area.");
        }
        if (taskDisplayArea == null) {
            throw new IllegalArgumentException("moveRootTaskToTaskDisplayArea: Unknown taskDisplayArea=" + taskDisplayArea);
        }
        if (displayArea == taskDisplayArea) {
            throw new IllegalArgumentException("Trying to move rootTask=" + rootTask + " to its current taskDisplayArea=" + taskDisplayArea);
        }
        rootTask.reparent(taskDisplayArea, z);
        rootTask.resumeNextFocusAfterReparent();
    }

    void moveRootTaskToDisplay(int i, int i2, boolean z) {
        DisplayContent displayContentOrCreate = getDisplayContentOrCreate(i2);
        if (displayContentOrCreate == null) {
            throw new IllegalArgumentException("moveRootTaskToDisplay: Unknown displayId=" + i2);
        }
        moveRootTaskToTaskDisplayArea(i, displayContentOrCreate.getDefaultTaskDisplayArea(), z);
    }

    void moveActivityToPinnedRootTask(@NonNull ActivityRecord activityRecord, @Nullable ActivityRecord activityRecord2, String str) {
        moveActivityToPinnedRootTask(activityRecord, activityRecord2, str, null);
    }

    void moveActivityToPinnedRootTask(@NonNull ActivityRecord activityRecord, @Nullable ActivityRecord activityRecord2, String str, @Nullable Transition transition) {
        moveActivityToPinnedRootTask(activityRecord, activityRecord2, str, transition, null);
    }

    void moveActivityToPinnedRootTask(@NonNull ActivityRecord activityRecord, @Nullable ActivityRecord activityRecord2, String str, @Nullable Transition transition, @Nullable Rect rect) {
        boolean z;
        Task taskBuild;
        TaskDisplayArea displayArea = activityRecord.getDisplayArea();
        Task task = activityRecord.getTask();
        TransitionController transitionController = task.mTransitionController;
        Transition transitionCreateTransition = (transition != null || transitionController.isCollecting() || transitionController.getTransitionPlayer() == null) ? transition : transitionController.createTransition(10);
        transitionController.deferTransitionReady();
        Transition.ReadyCondition readyCondition = new Transition.ReadyCondition("movedToPip");
        transitionController.waitFor(readyCondition);
        this.mService.deferWindowLayout();
        if (this.mTaskSupervisor.isRootVisibilityUpdateDeferred()) {
            z = false;
        } else {
            this.mTaskSupervisor.setDeferRootVisibilityUpdate(true);
            z = true;
        }
        try {
            Task rootPinnedTask = displayArea.getRootPinnedTask();
            if (rootPinnedTask != null) {
                transitionController.collect(rootPinnedTask);
                removeRootTasksInWindowingModes(2);
            }
            activityRecord.getDisplayContent().prepareAppTransition(0);
            transitionController.collect(task);
            if (!ActivityTaskManagerService.isPip2ExperimentEnabled()) {
                activityRecord.setWindowingMode(activityRecord.getWindowingMode());
            }
            TaskFragment organizedTaskFragment = activityRecord.getOrganizedTaskFragment();
            TaskFragment taskFragment = activityRecord.getTaskFragment();
            if (task.getNonFinishingActivityCount() == 1) {
                task.maybeApplyLastRecentsAnimationTransaction();
                if (task.getParent() != displayArea) {
                    task.reparent(displayArea, true);
                }
                task.forAllTaskFragments(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda44
                    @Override // java.util.function.Consumer
                    public final void accept(Object obj) {
                        RootWindowContainer.lambda$moveActivityToPinnedRootTask$14((TaskFragment) obj);
                    }
                });
                taskBuild = task;
            } else {
                taskBuild = new Task.Builder(this.mService).setActivityType(activityRecord.getActivityType()).setOnTop(true).setActivityInfo(activityRecord.info).setParent(displayArea).setIntent(activityRecord.intent).setDeferTaskAppear(true).setHasBeenVisible(true).setWindowingMode(taskFragment.getWindowingMode()).build();
                activityRecord.setLastParentBeforePip(activityRecord2);
                taskBuild.setLastNonFullscreenBounds(task.mLastNonFullscreenBounds);
                taskBuild.setBoundsUnchecked(taskFragment.getBounds());
                taskBuild.autoRemoveRecents = true;
                if (task.mLastRecentsAnimationTransaction != null) {
                    taskBuild.setLastRecentsAnimationTransaction(task.mLastRecentsAnimationTransaction, task.mLastRecentsAnimationOverlay);
                    task.clearLastRecentsAnimationTransaction(false);
                } else {
                    task.resetSurfaceControlTransforms();
                }
                if (organizedTaskFragment != null && organizedTaskFragment.getNonFinishingActivityCount() == 1 && organizedTaskFragment.getTopNonFinishingActivity() == activityRecord) {
                    organizedTaskFragment.mClearedTaskFragmentForPip = true;
                }
                if (ActivityTaskManagerService.isPip2ExperimentEnabled()) {
                    transitionController.collectExistenceChange(taskBuild);
                } else {
                    transitionController.collect(taskBuild);
                }
                if (transitionController.isShellTransitionsEnabled()) {
                    taskBuild.setWindowingMode(2);
                }
                taskBuild.setFocusable(false);
                activityRecord.reparent(taskBuild, Integer.MAX_VALUE, str);
                taskBuild.setFocusable(true);
                taskBuild.maybeApplyLastRecentsAnimationTransaction();
                ActivityRecord topMostActivity = task.getTopMostActivity();
                if (topMostActivity != null && topMostActivity.isState(ActivityRecord.State.STOPPED) && task.getDisplayContent().mAppTransition.containsTransitRequest(4)) {
                    task.getDisplayContent().mClosingApps.add(topMostActivity);
                    topMostActivity.mRequestForceTransition = true;
                }
            }
            taskBuild.setWindowingMode(2);
            if (ActivityTaskManagerService.isPip2ExperimentEnabled() && rect != null) {
                taskBuild.setBounds(rect);
            }
            if (activityRecord.getOptions() != null && activityRecord.getOptions().isLaunchIntoPip()) {
                this.mWindowManager.mTaskSnapshotController.recordSnapshot(task);
                taskBuild.setBounds(activityRecord.pictureInPictureArgs.getSourceRectHint());
            }
            taskBuild.setDeferTaskAppear(false);
            if (!ActivityTaskManagerService.isPip2ExperimentEnabled()) {
                activityRecord.mWaitForEnteringPinnedMode = true;
            }
            activityRecord.supportsEnterPipOnTaskSwitch = false;
            if (organizedTaskFragment != null && organizedTaskFragment.mClearedTaskFragmentForPip && organizedTaskFragment.isTaskVisibleRequested()) {
                this.mService.mTaskFragmentOrganizerController.dispatchPendingInfoChangedEvent(organizedTaskFragment);
            }
            this.mService.continueWindowLayout();
            if (z) {
                try {
                    this.mTaskSupervisor.setDeferRootVisibilityUpdate(false);
                    ensureActivitiesVisible();
                } catch (Throwable th) {
                    transitionController.continueTransitionReady();
                    readyCondition.meet();
                    throw th;
                }
            }
            transitionController.continueTransitionReady();
            readyCondition.meet();
            if (transitionCreateTransition != null) {
                transitionController.requestStartTransition(transitionCreateTransition, taskBuild, null, null);
                transitionCreateTransition.setReady(taskBuild, true);
            }
            resumeFocusedTasksTopActivities();
            notifyActivityPipModeChanged(activityRecord.getTask(), activityRecord);
            if (ActivityTaskManagerService.isPip2ExperimentEnabled()) {
                return;
            }
            scheduleTimeoutAbortPipEnter(taskBuild);
        } catch (Throwable th2) {
            this.mService.continueWindowLayout();
            if (z) {
                try {
                    this.mTaskSupervisor.setDeferRootVisibilityUpdate(false);
                    ensureActivitiesVisible();
                } finally {
                    transitionController.continueTransitionReady();
                    readyCondition.meet();
                }
            }
            throw th2;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$moveActivityToPinnedRootTask$14(TaskFragment taskFragment) {
        if (!taskFragment.isOrganizedTaskFragment()) {
            return;
        }
        taskFragment.resetAdjacentTaskFragment();
        taskFragment.setCompanionTaskFragment(null);
        taskFragment.setAnimationParams(TaskFragmentAnimationParams.DEFAULT);
        if (taskFragment.getTopNonFinishingActivity() != null) {
            taskFragment.setRelativeEmbeddedBounds(new Rect());
            taskFragment.updateRequestedOverrideConfiguration(Configuration.EMPTY);
        }
    }

    private void scheduleTimeoutAbortPipEnter(Task task) {
        if (this.mMaybeAbortPipEnterRunnable != null) {
            this.mHandler.removeCallbacks(this.mMaybeAbortPipEnterRunnable);
            this.mMaybeAbortPipEnterRunnable.run();
        }
        this.mMaybeAbortPipEnterRunnable = new AnonymousClass2(task, new Throwable());
        this.mHandler.postDelayed(this.mMaybeAbortPipEnterRunnable, 1000L);
        Slog.d("WindowManager", "a delayed check for potentially aborting PiP if in a wrong state is scheduled.");
    }

    /* JADX INFO: renamed from: com.android.server.wm.RootWindowContainer$2, reason: invalid class name */
    class AnonymousClass2 implements Runnable {
        final /* synthetic */ Throwable val$enterPipThrowable;
        final /* synthetic */ Task val$rootTask;

        AnonymousClass2(Task task, Throwable th) {
            this.val$rootTask = task;
            this.val$enterPipThrowable = th;
        }

        @Override // java.lang.Runnable
        public void run() {
            WindowManagerGlobalLock windowManagerGlobalLock = RootWindowContainer.this.mService.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (RootWindowContainer.this.mTransitionController.inTransition()) {
                        final Runnable runnable = RootWindowContainer.this.mMaybeAbortPipEnterRunnable;
                        RootWindowContainer.this.mTransitionController.mStateValidators.add(new Runnable() { // from class: com.android.server.wm.RootWindowContainer$2$$ExternalSyntheticLambda0
                            @Override // java.lang.Runnable
                            public final void run() {
                                this.f$0.lambda$run$0(runnable);
                            }
                        });
                        return;
                    }
                    RootWindowContainer.this.mMaybeAbortPipEnterRunnable = null;
                    RootWindowContainer.this.mService.deferWindowLayout();
                    ActivityRecord topMostActivity = this.val$rootTask.getTopMostActivity();
                    ActivityManager.RunningTaskInfo taskInfo = this.val$rootTask.getTaskInfo();
                    if (topMostActivity != null && !topMostActivity.inPinnedWindowingMode() && this.val$rootTask.abortPipEnter(topMostActivity)) {
                        Slog.wtf("WindowManager", "Enter PiP was aborted via a scheduled timeouttask_state_before=" + taskInfo + "task_state_after=" + this.val$rootTask.getTaskInfo(), this.val$enterPipThrowable);
                    }
                    RootWindowContainer.this.mService.continueWindowLayout();
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$run$0(Runnable runnable) {
            if (runnable != RootWindowContainer.this.mMaybeAbortPipEnterRunnable) {
                return;
            }
            RootWindowContainer.this.mMaybeAbortPipEnterRunnable = null;
            run();
        }
    }

    void notifyActivityPipModeChanged(@NonNull Task task, @Nullable ActivityRecord activityRecord) {
        boolean z = activityRecord != null;
        if (z) {
            this.mService.getTaskChangeNotificationController().notifyActivityPinned(activityRecord);
        } else {
            this.mService.getTaskChangeNotificationController().notifyActivityUnpinned();
        }
        this.mWindowManager.mPolicy.setPipVisibilityLw(z);
        if (task.getSurfaceControl() != null) {
            this.mWmService.mTransactionFactory.get().setTrustedOverlay(task.getSurfaceControl(), z).apply();
        }
    }

    void executeAppTransitionForAllDisplay() {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            getChildAt(childCount).mDisplayContent.executeAppTransition();
        }
    }

    @Nullable
    ActivityRecord findTask(ActivityRecord activityRecord, TaskDisplayArea taskDisplayArea, boolean z) {
        return findTask(activityRecord.getActivityType(), activityRecord.taskAffinity, activityRecord.intent, activityRecord.info, taskDisplayArea, z);
    }

    /* JADX WARN: Code duplicated, block: B:14:0x0061  */
    @Nullable
    ActivityRecord findTask(int i, String str, Intent intent, ActivityInfo activityInfo, final TaskDisplayArea taskDisplayArea, boolean z) {
        ActivityRecord activityRecord;
        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 3955186263169120253L, 3072, null, String.valueOf(i), String.valueOf(str), String.valueOf(intent), String.valueOf(activityInfo), String.valueOf(taskDisplayArea), Boolean.valueOf(z));
        }
        this.mTmpFindTaskResult.init(i, str, intent, activityInfo, z);
        if (taskDisplayArea != null) {
            this.mTmpFindTaskResult.process(taskDisplayArea);
            if (this.mTmpFindTaskResult.mIdealRecord != null) {
                return this.mTmpFindTaskResult.mIdealRecord;
            }
            if (this.mTmpFindTaskResult.mCandidateRecord != null) {
                activityRecord = this.mTmpFindTaskResult.mCandidateRecord;
            } else {
                activityRecord = null;
            }
        } else {
            activityRecord = null;
        }
        ActivityRecord activityRecord2 = (ActivityRecord) getItemFromTaskDisplayAreas(new Function() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda19
            @Override // java.util.function.Function
            public final Object apply(Object obj) {
                return this.f$0.lambda$findTask$15(taskDisplayArea, (TaskDisplayArea) obj);
            }
        });
        if (activityRecord2 != null) {
            return activityRecord2;
        }
        if (ProtoLogGroup.WM_DEBUG_TASKS.isEnabled() && activityRecord == null && ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 2828976699481734755L, 0, null, null);
        }
        return activityRecord;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ ActivityRecord lambda$findTask$15(TaskDisplayArea taskDisplayArea, TaskDisplayArea taskDisplayArea2) {
        if (taskDisplayArea2 == taskDisplayArea) {
            return null;
        }
        this.mTmpFindTaskResult.process(taskDisplayArea2);
        if (this.mTmpFindTaskResult.mIdealRecord == null) {
            return null;
        }
        return this.mTmpFindTaskResult.mIdealRecord;
    }

    @Nullable
    Task finishTopCrashedActivities(final WindowProcessController windowProcessController, final String str) {
        final Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
        final Task[] taskArr = new Task[1];
        forAllLeafTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda0
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$finishTopCrashedActivities$16(taskArr, topDisplayFocusedRootTask, windowProcessController, str, (Task) obj);
            }
        }, true);
        return taskArr[0];
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$finishTopCrashedActivities$16(Task[] taskArr, Task task, WindowProcessController windowProcessController, String str, Task task2) {
        boolean z = taskArr[0] == null && (task == task2.getRootTask() || task2.isVisibleRequested());
        Task taskFinishTopCrashedActivityLocked = task2.finishTopCrashedActivityLocked(windowProcessController, str);
        if (z) {
            taskArr[0] = taskFinishTopCrashedActivityLocked;
        }
    }

    void ensureVisibilityOnVisibleActivityDiedOrCrashed(String str) {
        Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
        if (topDisplayFocusedRootTask != null && topDisplayFocusedRootTask.topRunningActivity(true) == null) {
            topDisplayFocusedRootTask.adjustFocusToNextFocusableTask(str);
        }
        if (!resumeFocusedTasksTopActivities()) {
            ensureActivitiesVisible();
        }
    }

    boolean resumeFocusedTasksTopActivities() {
        return resumeFocusedTasksTopActivities(null, null, null);
    }

    boolean resumeFocusedTasksTopActivities(Task task, ActivityRecord activityRecord, ActivityOptions activityOptions) {
        return resumeFocusedTasksTopActivities(task, activityRecord, activityOptions, false);
    }

    boolean resumeFocusedTasksTopActivities(final Task task, final ActivityRecord activityRecord, final ActivityOptions activityOptions, boolean z) {
        boolean zResumeTopActivityUncheckedLocked;
        if (!this.mTaskSupervisor.readyToResume()) {
            return false;
        }
        if (task != null && (task.isTopRootTaskInDisplayArea() || getTopDisplayFocusedRootTask() == task)) {
            zResumeTopActivityUncheckedLocked = task.resumeTopActivityUncheckedLocked(activityRecord, activityOptions, z);
        } else {
            zResumeTopActivityUncheckedLocked = false;
        }
        boolean z2 = zResumeTopActivityUncheckedLocked;
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            DisplayContent childAt = getChildAt(childCount);
            final boolean[] zArr = new boolean[1];
            final ActivityRecord activityRecord2 = childAt.topRunningActivity();
            final boolean z3 = z2;
            childAt.forAllRootTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda38
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    RootWindowContainer.lambda$resumeFocusedTasksTopActivities$17(task, zArr, z3, activityRecord2, activityOptions, activityRecord, (Task) obj);
                }
            });
            boolean zResumeHomeActivity = zArr[0] | z2;
            if (!zArr[0]) {
                Task focusedRootTask = childAt.getFocusedRootTask();
                if (focusedRootTask != null) {
                    zResumeHomeActivity |= focusedRootTask.resumeTopActivityUncheckedLocked(activityRecord, activityOptions);
                } else if (task == null) {
                    zResumeHomeActivity |= resumeHomeActivity(null, "no-focusable-task", childAt.getDefaultTaskDisplayArea());
                }
            }
            z2 = zResumeHomeActivity;
        }
        return z2;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$resumeFocusedTasksTopActivities$17(Task task, boolean[] zArr, boolean z, ActivityRecord activityRecord, ActivityOptions activityOptions, ActivityRecord activityRecord2, Task task2) {
        ActivityRecord activityRecord3 = task2.topRunningActivity();
        if (!task2.isFocusableAndVisible() || activityRecord3 == null) {
            return;
        }
        if (task2 == task) {
            zArr[0] = zArr[0] | z;
        } else if (!activityRecord3.isState(ActivityRecord.State.RESUMED) || activityRecord3 != activityRecord) {
            zArr[0] = zArr[0] | activityRecord3.makeActiveIfNeeded(activityRecord2);
        } else {
            task2.executeAppTransition(activityOptions);
        }
    }

    void sendSleepTransition(final DisplayContent displayContent) {
        final Transition transition = new Transition(12, 0, displayContent.mTransitionController, this.mWmService.mSyncEngine);
        TransitionController.OnStartCollect onStartCollect = new TransitionController.OnStartCollect() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda27
            @Override // com.android.server.wm.TransitionController.OnStartCollect
            public final void onCollectStarted(boolean z) {
                RootWindowContainer.lambda$sendSleepTransition$18(displayContent, transition, z);
            }
        };
        if (!displayContent.mTransitionController.isCollecting()) {
            if (this.mWindowManager.mSyncEngine.hasActiveSync()) {
                Slog.w("WindowManager", "Ongoing sync outside of a transition.");
            }
            displayContent.mTransitionController.moveToCollecting(transition);
            onStartCollect.onCollectStarted(false);
            return;
        }
        displayContent.mTransitionController.startCollectOrQueue(transition, onStartCollect);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$sendSleepTransition$18(DisplayContent displayContent, Transition transition, boolean z) {
        if (z && !displayContent.shouldSleep()) {
            transition.abort();
        } else {
            displayContent.mTransitionController.requestStartTransition(transition, null, null, null);
            transition.playNow();
        }
    }

    void applySleepTokens(boolean z) {
        int i;
        int i2;
        Task taskOccludingKeyguard;
        boolean z2 = false;
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            final DisplayContent childAt = getChildAt(childCount);
            final boolean zShouldSleep = childAt.shouldSleep();
            if (zShouldSleep != childAt.isSleeping()) {
                boolean zIsSleeping = childAt.isSleeping();
                childAt.setIsSleeping(zShouldSleep);
                if (childAt.mTransitionController.isShellTransitionsEnabled() && !z2 && zShouldSleep && !childAt.mAllSleepTokens.isEmpty()) {
                    if (!this.mHandler.hasMessages(3)) {
                        this.mHandler.sendMessageDelayed(this.mHandler.obtainMessage(3, childAt), 1000L);
                    }
                    z2 = true;
                }
                if (z) {
                    if (!zShouldSleep && childAt.mTransitionController.isShellTransitionsEnabled() && !childAt.mTransitionController.isCollecting()) {
                        if (!childAt.isKeyguardOccluded()) {
                            i = 0;
                            i2 = 0;
                            taskOccludingKeyguard = null;
                        } else {
                            taskOccludingKeyguard = childAt.getTaskOccludingKeyguard();
                            i = 4096;
                            i2 = 8;
                        }
                        if (zIsSleeping) {
                            i2 = 11;
                        }
                        childAt.mTransitionController.requestStartTransition(childAt.mTransitionController.createTransition(i2, i), taskOccludingKeyguard, null, null);
                    }
                    childAt.forAllRootTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda12
                        @Override // java.util.function.Consumer
                        public final void accept(Object obj) {
                            this.f$0.lambda$applySleepTokens$20(zShouldSleep, childAt, (Task) obj);
                        }
                    });
                }
            }
        }
        if (!z2) {
            this.mHandler.removeMessages(3);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$applySleepTokens$20(boolean z, DisplayContent displayContent, Task task) {
        if (z) {
            task.goToSleepIfPossible(false);
            return;
        }
        task.forAllLeafTasksAndLeafTaskFragments(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda10
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                ((TaskFragment) obj).awakeFromSleeping();
            }
        }, true);
        if (task.isFocusedRootTaskOnDisplay() && !this.mTaskSupervisor.getKeyguardController().isKeyguardOrAodShowing(displayContent.mDisplayId)) {
            task.resumeTopActivityUncheckedLocked(null, null);
        }
        task.ensureActivitiesVisible(null);
    }

    protected Task getRootTask(int i) {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            Task rootTask = getChildAt(childCount).getRootTask(i);
            if (rootTask != null) {
                return rootTask;
            }
        }
        return null;
    }

    Task getRootTask(int i, int i2) {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            Task rootTask = getChildAt(childCount).getRootTask(i, i2);
            if (rootTask != null) {
                return rootTask;
            }
        }
        return null;
    }

    private Task getRootTask(int i, int i2, int i3) {
        DisplayContent displayContent = getDisplayContent(i3);
        if (displayContent == null) {
            return null;
        }
        return displayContent.getRootTask(i, i2);
    }

    private ActivityTaskManager.RootTaskInfo getRootTaskInfo(final Task task) {
        final ActivityTaskManager.RootTaskInfo rootTaskInfo = new ActivityTaskManager.RootTaskInfo();
        task.fillTaskInfo(rootTaskInfo);
        DisplayContent displayContent = task.getDisplayContent();
        if (displayContent == null) {
            rootTaskInfo.position = -1;
        } else {
            final int[] iArr = new int[1];
            final boolean[] zArr = new boolean[1];
            displayContent.forAllRootTasks(new Predicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda20
                @Override // java.util.function.Predicate
                public final boolean test(Object obj) {
                    return RootWindowContainer.lambda$getRootTaskInfo$21(task, zArr, iArr, (Task) obj);
                }
            }, false);
            rootTaskInfo.position = zArr[0] ? iArr[0] : -1;
        }
        rootTaskInfo.visible = task.shouldBeVisible(null);
        task.getBounds(rootTaskInfo.bounds);
        int descendantTaskCount = task.getDescendantTaskCount();
        rootTaskInfo.childTaskIds = new int[descendantTaskCount];
        rootTaskInfo.childTaskNames = new String[descendantTaskCount];
        rootTaskInfo.childTaskBounds = new Rect[descendantTaskCount];
        rootTaskInfo.childTaskUserIds = new int[descendantTaskCount];
        final int[] iArr2 = {0};
        task.forAllLeafTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda21
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$getRootTaskInfo$22(iArr2, rootTaskInfo, (Task) obj);
            }
        }, false);
        ActivityRecord activityRecord = task.topRunningActivity();
        rootTaskInfo.topActivity = activityRecord != null ? activityRecord.intent.getComponent() : null;
        return rootTaskInfo;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$getRootTaskInfo$21(Task task, boolean[] zArr, int[] iArr, Task task2) {
        if (task != task2) {
            iArr[0] = iArr[0] + 1;
            return false;
        }
        zArr[0] = true;
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$getRootTaskInfo$22(int[] iArr, ActivityTaskManager.RootTaskInfo rootTaskInfo, Task task) {
        String strFlattenToString;
        int i = iArr[0];
        rootTaskInfo.childTaskIds[i] = task.mTaskId;
        String[] strArr = rootTaskInfo.childTaskNames;
        if (task.origActivity != null) {
            strFlattenToString = task.origActivity.flattenToString();
        } else if (task.realActivity != null) {
            strFlattenToString = task.realActivity.flattenToString();
        } else {
            strFlattenToString = task.getTopNonFinishingActivity() != null ? task.getTopNonFinishingActivity().packageName : "unknown";
        }
        strArr[i] = strFlattenToString;
        rootTaskInfo.childTaskBounds[i] = task.mAtmService.getTaskBounds(task.mTaskId);
        rootTaskInfo.childTaskUserIds[i] = task.mUserId;
        iArr[0] = i + 1;
    }

    ActivityTaskManager.RootTaskInfo getRootTaskInfo(int i) {
        Task rootTask = getRootTask(i);
        if (rootTask != null) {
            return getRootTaskInfo(rootTask);
        }
        return null;
    }

    ActivityTaskManager.RootTaskInfo getRootTaskInfo(int i, int i2) {
        Task rootTask = getRootTask(i, i2);
        if (rootTask != null) {
            return getRootTaskInfo(rootTask);
        }
        return null;
    }

    ActivityTaskManager.RootTaskInfo getRootTaskInfo(int i, int i2, int i3) {
        Task rootTask = getRootTask(i, i2, i3);
        if (rootTask != null) {
            return getRootTaskInfo(rootTask);
        }
        return null;
    }

    ArrayList<ActivityTaskManager.RootTaskInfo> getAllRootTaskInfos(int i) {
        final ArrayList<ActivityTaskManager.RootTaskInfo> arrayList = new ArrayList<>();
        if (i == -1) {
            forAllRootTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda7
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    this.f$0.lambda$getAllRootTaskInfos$23(arrayList, (Task) obj);
                }
            });
            return arrayList;
        }
        DisplayContent displayContent = getDisplayContent(i);
        if (displayContent == null) {
            return arrayList;
        }
        displayContent.forAllRootTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda8
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                this.f$0.lambda$getAllRootTaskInfos$24(arrayList, (Task) obj);
            }
        });
        return arrayList;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$getAllRootTaskInfos$23(ArrayList arrayList, Task task) {
        arrayList.add(getRootTaskInfo(task));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$getAllRootTaskInfos$24(ArrayList arrayList, Task task) {
        arrayList.add(getRootTaskInfo(task));
    }

    @Override // android.hardware.display.DisplayManager.DisplayListener
    public void onDisplayAdded(int i) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mService.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                DisplayContent displayContentOrCreate = getDisplayContentOrCreate(i);
                if (displayContentOrCreate == null) {
                    return;
                }
                if (this.mService.isBooted() || this.mService.isBooting()) {
                    startSystemDecorations(displayContentOrCreate);
                }
                this.mWmService.mPossibleDisplayInfoMapper.removePossibleDisplayInfos(i);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    private void startSystemDecorations(DisplayContent displayContent) {
        startHomeOnDisplay(this.mCurrentUser, "displayAdded", displayContent.getDisplayId());
        displayContent.getDisplayPolicy().notifyDisplayReady();
    }

    @Override // android.hardware.display.DisplayManager.DisplayListener
    public void onDisplayRemoved(int i) {
        if (i == 0) {
            throw new IllegalArgumentException("Can't remove the primary display.");
        }
        WindowManagerGlobalLock windowManagerGlobalLock = this.mService.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                DisplayContent displayContent = getDisplayContent(i);
                if (displayContent == null) {
                    return;
                }
                displayContent.remove();
                this.mWmService.mPossibleDisplayInfoMapper.removePossibleDisplayInfos(i);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    @Override // android.hardware.display.DisplayManager.DisplayListener
    public void onDisplayChanged(final int i) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mService.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                DisplayContent displayContent = getDisplayContent(i);
                if (displayContent != null) {
                    displayContent.requestDisplayUpdate(new Runnable() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda42
                        @Override // java.lang.Runnable
                        public final void run() {
                            this.f$0.lambda$onDisplayChanged$25(i);
                        }
                    });
                } else {
                    lambda$onDisplayChanged$25(i);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* JADX INFO: renamed from: clearDisplayInfoCaches, reason: merged with bridge method [inline-methods] */
    public void lambda$onDisplayChanged$25(int i) {
        this.mWmService.mPossibleDisplayInfoMapper.removePossibleDisplayInfos(i);
        updateDisplayImePolicyCache();
    }

    void updateDisplayImePolicyCache() {
        final ArrayMap arrayMap = new ArrayMap();
        forAllDisplays(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda6
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$updateDisplayImePolicyCache$26(arrayMap, (DisplayContent) obj);
            }
        });
        this.mWmService.mDisplayImePolicyCache = Collections.unmodifiableMap(arrayMap);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$updateDisplayImePolicyCache$26(ArrayMap arrayMap, DisplayContent displayContent) {
        arrayMap.put(Integer.valueOf(displayContent.getDisplayId()), Integer.valueOf(displayContent.getImePolicy()));
    }

    void updateUIDsPresentOnDisplay() {
        this.mDisplayAccessUIDs.clear();
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            DisplayContent childAt = getChildAt(childCount);
            if (childAt.isPrivate()) {
                this.mDisplayAccessUIDs.append(childAt.mDisplayId, childAt.getPresentUIDs());
            }
        }
        this.mDisplayManagerInternal.setDisplayAccessUIDs(this.mDisplayAccessUIDs);
    }

    void prepareForShutdown() {
        for (int i = 0; i < getChildCount(); i++) {
            createSleepToken("shutdown", getChildAt(i).mDisplayId);
        }
    }

    SleepToken createSleepToken(String str, int i) {
        return createSleepToken(str, i, false);
    }

    SleepToken createSleepToken(String str, int i, boolean z) {
        DisplayContent displayContent = getDisplayContent(i);
        if (displayContent == null) {
            throw new IllegalArgumentException("Invalid display: " + i);
        }
        int iMakeSleepTokenKey = makeSleepTokenKey(str, i);
        SleepToken sleepToken = this.mSleepTokens.get(iMakeSleepTokenKey);
        if (sleepToken == null) {
            SleepToken sleepToken2 = new SleepToken(str, i, z);
            this.mSleepTokens.put(iMakeSleepTokenKey, sleepToken2);
            displayContent.mAllSleepTokens.add(sleepToken2);
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_STATES_enabled[0]) {
                ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_STATES, -4405347314716558580L, 4, null, String.valueOf(str), Long.valueOf(i));
            }
            if (z) {
                displayContent.mWallpaperController.onDisplaySwitchStarted();
            }
            return sleepToken2;
        }
        throw new RuntimeException("Create the same sleep token twice: " + sleepToken);
    }

    void removeSleepToken(SleepToken sleepToken) {
        if (!this.mSleepTokens.contains(sleepToken.mHashKey)) {
            Slog.d("WindowManager", "Remove non-exist sleep token: " + sleepToken + " from " + Debug.getCallers(6));
        }
        this.mSleepTokens.remove(sleepToken.mHashKey);
        DisplayContent displayContent = getDisplayContent(sleepToken.mDisplayId);
        if (displayContent == null) {
            Slog.d("WindowManager", "Remove sleep token for non-existing display: " + sleepToken + " from " + Debug.getCallers(6));
            return;
        }
        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_STATES_enabled[0]) {
            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_STATES, 1329131651776855609L, 4, null, String.valueOf(sleepToken.mTag), Long.valueOf(sleepToken.mDisplayId));
        }
        displayContent.mAllSleepTokens.remove(sleepToken);
        if (displayContent.mAllSleepTokens.isEmpty()) {
            this.mService.updateSleepIfNeededLocked();
            if ((!this.mTaskSupervisor.getKeyguardController().isKeyguardOccluded(displayContent.mDisplayId) && sleepToken.mTag.equals("keyguard")) || sleepToken.mTag.equals(DISPLAY_OFF_SLEEP_TOKEN_TAG)) {
                displayContent.mSkipAppTransitionAnimation = true;
            }
        }
    }

    void addStartingWindowsForVisibleActivities() {
        final ArrayList arrayList = new ArrayList();
        forAllActivities(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda23
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$addStartingWindowsForVisibleActivities$27(arrayList, (ActivityRecord) obj);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$addStartingWindowsForVisibleActivities$27(ArrayList arrayList, ActivityRecord activityRecord) {
        Task task = activityRecord.getTask();
        if (activityRecord.isVisibleRequested() && activityRecord.mStartingData == null && !arrayList.contains(task)) {
            activityRecord.showStartingWindow(true);
            arrayList.add(task);
        }
    }

    void invalidateTaskLayers() {
        if (!this.mTaskLayersChanged) {
            this.mTaskLayersChanged = true;
            this.mService.mH.post(this.mRankTaskLayersRunnable);
        }
    }

    void rankTaskLayers() {
        if (this.mTaskLayersChanged) {
            this.mTaskLayersChanged = false;
            this.mService.mH.removeCallbacks(this.mRankTaskLayersRunnable);
        }
        this.mTmpTaskLayerRank = 0;
        forAllLeafTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda15
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                this.f$0.lambda$rankTaskLayers$29((Task) obj);
            }
        }, true);
        if (!this.mTaskSupervisor.inActivityVisibilityUpdate()) {
            this.mTaskSupervisor.computeProcessActivityStateBatch();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$rankTaskLayers$29(Task task) {
        int i = task.mLayerRank;
        ActivityRecord activityRecord = task.topRunningActivityLocked();
        if (activityRecord != null && activityRecord.isVisibleRequested()) {
            int i2 = this.mTmpTaskLayerRank + 1;
            this.mTmpTaskLayerRank = i2;
            task.mLayerRank = i2;
        } else {
            task.mLayerRank = -1;
        }
        if (task.mLayerRank != i) {
            task.forAllActivities(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda17
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    this.f$0.lambda$rankTaskLayers$28((ActivityRecord) obj);
                }
            });
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$rankTaskLayers$28(ActivityRecord activityRecord) {
        if (activityRecord.hasProcess()) {
            this.mTaskSupervisor.onProcessActivityStateChanged(activityRecord.app, true);
        }
    }

    void clearOtherAppTimeTrackers(final AppTimeTracker appTimeTracker) {
        forAllActivities(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda13
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$clearOtherAppTimeTrackers$30(appTimeTracker, (ActivityRecord) obj);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$clearOtherAppTimeTrackers$30(AppTimeTracker appTimeTracker, ActivityRecord activityRecord) {
        if (activityRecord.appTimeTracker != appTimeTracker) {
            activityRecord.appTimeTracker = null;
        }
    }

    void scheduleDestroyAllActivities(String str) {
        this.mDestroyAllActivitiesReason = str;
        this.mService.mH.post(this.mDestroyAllActivitiesRunnable);
    }

    void removeAllMaybeAbortPipEnterRunnable() {
        if (this.mMaybeAbortPipEnterRunnable == null) {
            return;
        }
        this.mHandler.removeCallbacks(this.mMaybeAbortPipEnterRunnable);
        this.mMaybeAbortPipEnterRunnable = null;
    }

    boolean putTasksToSleep(final boolean z, final boolean z2) {
        final boolean[] zArr = {true};
        forAllRootTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda39
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$putTasksToSleep$31(z, zArr, z2, (Task) obj);
            }
        });
        return zArr[0];
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$putTasksToSleep$31(boolean z, boolean[] zArr, boolean z2, Task task) {
        if (z) {
            zArr[0] = task.goToSleepIfPossible(z2) & zArr[0];
        } else {
            task.ensureActivitiesVisible(null);
        }
    }

    ActivityRecord findActivity(Intent intent, ActivityInfo activityInfo, boolean z) {
        ComponentName componentName;
        ComponentName component = intent.getComponent();
        if (activityInfo.targetActivity == null) {
            componentName = component;
        } else {
            componentName = new ComponentName(activityInfo.packageName, activityInfo.targetActivity);
        }
        PooledPredicate pooledPredicateObtainPredicate = PooledLambda.obtainPredicate(new QuintPredicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda11
            public final boolean test(Object obj, Object obj2, Object obj3, Object obj4, Object obj5) {
                return RootWindowContainer.matchesActivity((ActivityRecord) obj, ((Integer) obj2).intValue(), ((Boolean) obj3).booleanValue(), (Intent) obj4, (ComponentName) obj5);
            }
        }, PooledLambda.__(ActivityRecord.class), Integer.valueOf(UserHandle.getUserId(activityInfo.applicationInfo.uid)), Boolean.valueOf(z), intent, componentName);
        ActivityRecord activity = getActivity(pooledPredicateObtainPredicate);
        pooledPredicateObtainPredicate.recycle();
        return activity;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static boolean matchesActivity(ActivityRecord activityRecord, int i, boolean z, Intent intent, ComponentName componentName) {
        if (!activityRecord.canBeTopRunning() || activityRecord.mUserId != i) {
            return false;
        }
        if (z) {
            if (activityRecord.intent.filterEquals(intent)) {
                return true;
            }
        } else if (activityRecord.mActivityComponent.equals(componentName)) {
            return true;
        }
        return false;
    }

    boolean hasAwakeDisplay() {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            if (!getChildAt(childCount).shouldSleep()) {
                return true;
            }
        }
        return false;
    }

    Task getOrCreateRootTask(@Nullable ActivityRecord activityRecord, @Nullable ActivityOptions activityOptions, @Nullable Task task, boolean z) {
        return getOrCreateRootTask(activityRecord, activityOptions, task, null, z, null, 0);
    }

    Task getOrCreateRootTask(@Nullable ActivityRecord activityRecord, @Nullable ActivityOptions activityOptions, @Nullable Task task, @Nullable Task task2, boolean z, @Nullable LaunchParamsController.LaunchParams launchParams, int i) {
        TaskDisplayArea defaultTaskDisplayArea;
        TaskDisplayArea taskDisplayArea;
        int launchDisplayId;
        DisplayContent displayContent;
        Task rootTask;
        TaskDisplayArea defaultTaskDisplayArea2;
        int launchTaskId;
        Task taskFromWindowContainerToken;
        if (activityOptions != null && (taskFromWindowContainerToken = Task.fromWindowContainerToken(activityOptions.getLaunchRootTask())) != null && canLaunchOnDisplay(activityRecord, taskFromWindowContainerToken)) {
            return taskFromWindowContainerToken;
        }
        if (activityOptions != null && (launchTaskId = activityOptions.getLaunchTaskId()) != -1) {
            activityOptions.setLaunchTaskId(-1);
            Task taskAnyTaskForId = anyTaskForId(launchTaskId, 2, activityOptions, z);
            activityOptions.setLaunchTaskId(launchTaskId);
            if (canLaunchOnDisplay(activityRecord, taskAnyTaskForId)) {
                return taskAnyTaskForId.getRootTask();
            }
        }
        TaskDisplayArea taskDisplayArea2 = null;
        if (launchParams != null && launchParams.mPreferredTaskDisplayArea != null) {
            defaultTaskDisplayArea = launchParams.mPreferredTaskDisplayArea;
        } else if (activityOptions == null) {
            defaultTaskDisplayArea = null;
        } else {
            WindowContainerToken launchTaskDisplayArea = activityOptions.getLaunchTaskDisplayArea();
            if (launchTaskDisplayArea == null) {
                taskDisplayArea = null;
            } else {
                taskDisplayArea = (TaskDisplayArea) WindowContainer.fromBinder(launchTaskDisplayArea.asBinder());
            }
            if (taskDisplayArea == null && (launchDisplayId = activityOptions.getLaunchDisplayId()) != -1 && (displayContent = getDisplayContent(launchDisplayId)) != null) {
                defaultTaskDisplayArea = displayContent.getDefaultTaskDisplayArea();
            } else {
                defaultTaskDisplayArea = taskDisplayArea;
            }
        }
        int iResolveActivityType = resolveActivityType(activityRecord, activityOptions, task);
        if (defaultTaskDisplayArea != null) {
            if (canLaunchOnDisplay(activityRecord, defaultTaskDisplayArea.getDisplayId())) {
                return defaultTaskDisplayArea.getOrCreateRootTask(activityRecord, activityOptions, task, task2, launchParams, i, iResolveActivityType, z);
            }
            defaultTaskDisplayArea = null;
        }
        if (task == null) {
            rootTask = null;
        } else {
            rootTask = task.getRootTask();
        }
        if (rootTask == null && activityRecord != null) {
            rootTask = activityRecord.getRootTask();
        }
        int iResolveWindowingMode = launchParams != null ? launchParams.mWindowingMode : 0;
        if (rootTask == null) {
            taskDisplayArea2 = defaultTaskDisplayArea;
        } else {
            TaskDisplayArea displayArea = rootTask.getDisplayArea();
            if (displayArea != null && canLaunchOnDisplay(activityRecord, displayArea.mDisplayContent.mDisplayId)) {
                if (iResolveWindowingMode == 0) {
                    iResolveWindowingMode = displayArea.resolveWindowingMode(activityRecord, activityOptions, task);
                }
                if (rootTask.isCompatible(iResolveWindowingMode, iResolveActivityType) || rootTask.mCreatedByOrganizer) {
                    return rootTask;
                }
                taskDisplayArea2 = displayArea;
            }
        }
        if (taskDisplayArea2 != null) {
            defaultTaskDisplayArea2 = taskDisplayArea2;
        } else {
            defaultTaskDisplayArea2 = getDefaultTaskDisplayArea();
        }
        return defaultTaskDisplayArea2.getOrCreateRootTask(activityRecord, activityOptions, task, task2, launchParams, i, iResolveActivityType, z);
    }

    private boolean canLaunchOnDisplay(ActivityRecord activityRecord, Task task) {
        if (task == null) {
            Slog.w("WindowManager", "canLaunchOnDisplay(), invalid task: " + task);
            return false;
        }
        if (!task.isAttached()) {
            Slog.w("WindowManager", "canLaunchOnDisplay(), Task is not attached: " + task);
            return false;
        }
        return canLaunchOnDisplay(activityRecord, task.getTaskDisplayArea().getDisplayId());
    }

    private boolean canLaunchOnDisplay(ActivityRecord activityRecord, int i) {
        if (activityRecord == null || activityRecord.canBeLaunchedOnDisplay(i)) {
            return true;
        }
        Slog.w("WindowManager", "Not allow to launch " + activityRecord + " on display " + i);
        return false;
    }

    int resolveActivityType(@Nullable ActivityRecord activityRecord, @Nullable ActivityOptions activityOptions, @Nullable Task task) {
        int activityType = activityRecord != null ? activityRecord.getActivityType() : 0;
        if (activityType == 0 && task != null) {
            activityType = task.getActivityType();
        }
        if (activityType != 0) {
            return activityType;
        }
        if (activityOptions != null) {
            activityType = activityOptions.getLaunchActivityType();
        }
        if (activityType != 0) {
            return activityType;
        }
        return 1;
    }

    Task getNextFocusableRootTask(@NonNull Task task, boolean z) {
        Task nextFocusableRootTask;
        TaskDisplayArea displayArea = task.getDisplayArea();
        if (displayArea == null) {
            displayArea = getDisplayContent(task.mPrevDisplayId).getDefaultTaskDisplayArea();
        }
        Task nextFocusableRootTask2 = displayArea.getNextFocusableRootTask(task, z);
        if (nextFocusableRootTask2 != null) {
            return nextFocusableRootTask2;
        }
        if (displayArea.mDisplayContent.isHomeSupported()) {
            return null;
        }
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            DisplayContent childAt = getChildAt(childCount);
            if (childAt != displayArea.mDisplayContent && (nextFocusableRootTask = childAt.getDefaultTaskDisplayArea().getNextFocusableRootTask(task, z)) != null) {
                return nextFocusableRootTask;
            }
        }
        return null;
    }

    void closeSystemDialogActivities(final String str) {
        forAllActivities(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda34
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                this.f$0.lambda$closeSystemDialogActivities$32(str, (ActivityRecord) obj);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$closeSystemDialogActivities$32(String str, ActivityRecord activityRecord) {
        if ((activityRecord.info.flags & 256) != 0 || shouldCloseAssistant(activityRecord, str)) {
            activityRecord.finishIfPossible(str, true);
        }
    }

    boolean hasVisibleWindowAboveButDoesNotOwnNotificationShade(final int i) {
        final boolean[] zArr = {false};
        return forAllWindows(new ToBooleanFunction() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda43
            public final boolean apply(Object obj) {
                return RootWindowContainer.lambda$hasVisibleWindowAboveButDoesNotOwnNotificationShade$33(i, zArr, (WindowState) obj);
            }
        }, true);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$hasVisibleWindowAboveButDoesNotOwnNotificationShade$33(int i, boolean[] zArr, WindowState windowState) {
        if (windowState.mOwnerUid == i && windowState.isVisible()) {
            zArr[0] = true;
        }
        if (windowState.mAttrs.type == 2040) {
            return zArr[0] && windowState.mOwnerUid != i;
        }
        return false;
    }

    private boolean shouldCloseAssistant(ActivityRecord activityRecord, String str) {
        if (activityRecord.isActivityTypeAssistant() && str != PhoneWindowManager.SYSTEM_DIALOG_REASON_ASSIST) {
            return this.mWmService.mAssistantOnTopOfDream;
        }
        return false;
    }

    class FinishDisabledPackageActivitiesHelper implements Predicate<ActivityRecord> {
        private final ArrayList<ActivityRecord> mCollectedActivities = new ArrayList<>();
        private boolean mDoit;
        private boolean mEvenPersistent;
        private Set<String> mFilterByClasses;
        private Task mLastTask;
        private boolean mOnlyRemoveNoProcess;
        private String mPackageName;
        private int mUserId;

        FinishDisabledPackageActivitiesHelper() {
        }

        private void reset(String str, Set<String> set, boolean z, boolean z2, int i, boolean z3) {
            this.mPackageName = str;
            this.mFilterByClasses = set;
            this.mDoit = z;
            this.mEvenPersistent = z2;
            this.mUserId = i;
            this.mOnlyRemoveNoProcess = z3;
            this.mLastTask = null;
        }

        boolean process(String str, Set<String> set, boolean z, boolean z2, int i, boolean z3) {
            reset(str, set, z, z2, i, z3);
            RootWindowContainer.this.forAllActivities(this);
            int size = this.mCollectedActivities.size();
            boolean z4 = false;
            for (int i2 = 0; i2 < size; i2++) {
                ActivityRecord activityRecord = this.mCollectedActivities.get(i2);
                if (this.mOnlyRemoveNoProcess) {
                    if (!activityRecord.hasProcess()) {
                        Slog.i("WindowManager", "  Force removing " + activityRecord);
                        activityRecord.cleanUp(false, false);
                        activityRecord.removeFromHistory("force-stop");
                        z4 = true;
                    }
                } else {
                    Slog.i("WindowManager", "  Force finishing " + activityRecord);
                    activityRecord.finishIfPossible("force-stop", true);
                    z4 = true;
                }
            }
            this.mCollectedActivities.clear();
            return z4;
        }

        @Override // java.util.function.Predicate
        public boolean test(ActivityRecord activityRecord) {
            boolean z = (activityRecord.packageName.equals(this.mPackageName) && (this.mFilterByClasses == null || this.mFilterByClasses.contains(activityRecord.mActivityComponent.getClassName()))) || (this.mPackageName == null && activityRecord.mUserId == this.mUserId);
            boolean z2 = !activityRecord.hasProcess();
            if ((this.mUserId == -1 || activityRecord.mUserId == this.mUserId) && ((z || activityRecord.getTask() == this.mLastTask) && (z2 || this.mEvenPersistent || !activityRecord.app.isPersistent()))) {
                if (!this.mDoit) {
                    return !activityRecord.finishing;
                }
                this.mCollectedActivities.add(activityRecord);
                this.mLastTask = activityRecord.getTask();
            }
            return false;
        }
    }

    boolean finishDisabledPackageActivities(String str, Set<String> set, boolean z, boolean z2, int i, boolean z3) {
        return this.mFinishDisabledPackageActivitiesHelper.process(str, set, z, z2, i, z3);
    }

    void updateActivityApplicationInfo(final ApplicationInfo applicationInfo) {
        final String str = applicationInfo.packageName;
        final int userId = UserHandle.getUserId(applicationInfo.uid);
        forAllActivities(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda16
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$updateActivityApplicationInfo$34(userId, str, applicationInfo, (ActivityRecord) obj);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$updateActivityApplicationInfo$34(int i, String str, ApplicationInfo applicationInfo, ActivityRecord activityRecord) {
        if (activityRecord.mUserId == i && str.equals(activityRecord.packageName)) {
            activityRecord.updateApplicationInfo(applicationInfo);
        }
    }

    void updateActivityApplicationInfo(final int i, final ArrayMap<String, ApplicationInfo> arrayMap) {
        forAllActivities(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda51
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                RootWindowContainer.lambda$updateActivityApplicationInfo$35(i, arrayMap, (ActivityRecord) obj);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$updateActivityApplicationInfo$35(int i, ArrayMap arrayMap, ActivityRecord activityRecord) {
        ApplicationInfo applicationInfo;
        if (activityRecord.mUserId == i && (applicationInfo = (ApplicationInfo) arrayMap.get(activityRecord.packageName)) != null) {
            activityRecord.updateApplicationInfo(applicationInfo);
        }
    }

    void finishVoiceTask(IVoiceInteractionSession iVoiceInteractionSession) {
        final IBinder iBinderAsBinder = iVoiceInteractionSession.asBinder();
        forAllLeafTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda31
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                ((Task) obj).finishIfVoiceTask(iBinderAsBinder);
            }
        }, true);
    }

    void removeRootTasksInWindowingModes(int... iArr) {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            getChildAt(childCount).removeRootTasksInWindowingModes(iArr);
        }
    }

    void removeRootTasksWithActivityTypes(int... iArr) {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            getChildAt(childCount).removeRootTasksWithActivityTypes(iArr);
        }
    }

    ActivityRecord topRunningActivity() {
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            ActivityRecord activityRecord = getChildAt(childCount).topRunningActivity();
            if (activityRecord != null) {
                return activityRecord;
            }
        }
        return null;
    }

    boolean allResumedActivitiesIdle() {
        Task focusedRootTask;
        for (int childCount = getChildCount() - 1; childCount >= 0; childCount--) {
            DisplayContent childAt = getChildAt(childCount);
            if (!childAt.isSleeping() && (focusedRootTask = childAt.getFocusedRootTask()) != null && focusedRootTask.hasActivity()) {
                ActivityRecord topResumedActivity = focusedRootTask.getTopResumedActivity();
                if (topResumedActivity == null || !topResumedActivity.idle) {
                    if (ProtoLogImpl_55917890.Cache.WM_DEBUG_STATES_enabled[0]) {
                        ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_STATES, 1653728842643223887L, 1, null, Long.valueOf(focusedRootTask.getRootTaskId()), String.valueOf(topResumedActivity));
                    }
                    return false;
                }
                if (this.mTransitionController.isTransientLaunch(topResumedActivity)) {
                    return false;
                }
            }
        }
        this.mService.endPowerMode(1);
        return true;
    }

    boolean allResumedActivitiesVisible() {
        final boolean[] zArr = {false};
        if (forAllRootTasks(new Predicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda28
            @Override // java.util.function.Predicate
            public final boolean test(Object obj) {
                return RootWindowContainer.lambda$allResumedActivitiesVisible$37(zArr, (Task) obj);
            }
        })) {
            return false;
        }
        return zArr[0];
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$allResumedActivitiesVisible$37(boolean[] zArr, Task task) {
        ActivityRecord topResumedActivity = task.getTopResumedActivity();
        if (topResumedActivity != null) {
            if (!topResumedActivity.nowVisible) {
                return true;
            }
            zArr[0] = true;
        }
        return false;
    }

    boolean allPausedActivitiesComplete() {
        final boolean[] zArr = {true};
        if (forAllLeafTasks(new Predicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda22
            @Override // java.util.function.Predicate
            public final boolean test(Object obj) {
                return RootWindowContainer.lambda$allPausedActivitiesComplete$38(zArr, (Task) obj);
            }
        })) {
            return false;
        }
        return zArr[0];
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$allPausedActivitiesComplete$38(boolean[] zArr, Task task) {
        ActivityRecord topPausingActivity = task.getTopPausingActivity();
        if (topPausingActivity != null && !topPausingActivity.isState(ActivityRecord.State.PAUSED, ActivityRecord.State.STOPPED, ActivityRecord.State.STOPPING, ActivityRecord.State.FINISHING)) {
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_STATES_enabled[0]) {
                ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_STATES, 3785779399471740019L, 0, null, String.valueOf(topPausingActivity), String.valueOf(topPausingActivity.getState()));
            }
            if (ProtoLogGroup.WM_DEBUG_STATES.isEnabled()) {
                zArr[0] = false;
            } else {
                return true;
            }
        }
        return false;
    }

    void lockAllProfileTasks(final int i) {
        forAllLeafTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda45
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                this.f$0.lambda$lockAllProfileTasks$40(i, (Task) obj);
            }
        }, true);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$lockAllProfileTasks$40(final int i, Task task) {
        ActivityRecord activityRecord = task.topRunningActivity();
        if ((activityRecord == null || activityRecord.finishing || !"android.app.action.CONFIRM_DEVICE_CREDENTIAL_WITH_USER".equals(activityRecord.intent.getAction()) || !activityRecord.packageName.equals(this.mService.getSysUiServiceComponentLocked().getPackageName())) && task.getActivity(new Predicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda35
            @Override // java.util.function.Predicate
            public final boolean test(Object obj) {
                return RootWindowContainer.lambda$lockAllProfileTasks$39(i, (ActivityRecord) obj);
            }
        }) != null) {
            this.mService.getTaskChangeNotificationController().notifyTaskProfileLocked(task.getTaskInfo(), i);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$lockAllProfileTasks$39(int i, ActivityRecord activityRecord) {
        return !activityRecord.finishing && activityRecord.mUserId == i;
    }

    Task anyTaskForId(int i) {
        return anyTaskForId(i, 2);
    }

    Task anyTaskForId(int i, int i2) {
        return anyTaskForId(i, i2, null, false);
    }

    Task anyTaskForId(int i, int i2, @Nullable ActivityOptions activityOptions, boolean z) {
        Task task;
        Task orCreateRootTask;
        int i3 = 2;
        if (i2 != 2 && activityOptions != null) {
            throw new IllegalArgumentException("Should not specify activity options for non-restore lookup");
        }
        PooledPredicate pooledPredicateObtainPredicate = PooledLambda.obtainPredicate(new AppTransition$$ExternalSyntheticLambda1(), PooledLambda.__(Task.class), Integer.valueOf(i));
        Task task2 = getTask(pooledPredicateObtainPredicate);
        pooledPredicateObtainPredicate.recycle();
        if (task2 != null) {
            if (activityOptions != null && (orCreateRootTask = getOrCreateRootTask(null, activityOptions, task2, z)) != null && task2.getRootTask() != orCreateRootTask && task2.getParent() != orCreateRootTask) {
                if (z) {
                    i3 = 0;
                }
                task2.reparent(orCreateRootTask, z, i3, true, true, "anyTaskForId");
            }
            return task2;
        }
        if (i2 == 0 || (task = this.mTaskSupervisor.mRecentTasks.getTask(i)) == null) {
            return null;
        }
        if (i2 != 1 && !this.mTaskSupervisor.restoreRecentTaskLocked(task, activityOptions, z)) {
            return null;
        }
        return task;
    }

    @VisibleForTesting
    void getRunningTasks(int i, List<ActivityManager.RunningTaskInfo> list, int i2, int i3, ArraySet<Integer> arraySet, int i4) {
        DisplayContent displayContent;
        if (i4 == -1) {
            displayContent = this;
        } else {
            DisplayContent displayContent2 = getDisplayContent(i4);
            if (displayContent2 != null) {
                displayContent = displayContent2;
            } else {
                return;
            }
        }
        this.mTaskSupervisor.getRunningTasks().getTasks(i, list, i2, this.mService.getRecentTasks(), displayContent, i3, arraySet);
    }

    void startPowerModeLaunchIfNeeded(boolean z, final ActivityRecord activityRecord) {
        ActivityOptions options;
        int i = 1;
        if (!z && activityRecord != null && activityRecord.app != null) {
            final boolean[] zArr = {true};
            final boolean[] zArr2 = {true};
            forAllTaskDisplayAreas(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda14
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    RootWindowContainer.lambda$startPowerModeLaunchIfNeeded$41(zArr, zArr2, activityRecord, (TaskDisplayArea) obj);
                }
            });
            if (!zArr[0] && !zArr2[0]) {
                return;
            }
        }
        if ((activityRecord != null ? activityRecord.isKeyguardLocked() : this.mDefaultDisplay.isKeyguardLocked()) && activityRecord != null && !activityRecord.isLaunchSourceType(3) && ((options = activityRecord.getOptions()) == null || options.getSourceInfo() == null || options.getSourceInfo().type != 3)) {
            i = 5;
        }
        this.mService.startPowerMode(i);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$startPowerModeLaunchIfNeeded$41(boolean[] zArr, boolean[] zArr2, ActivityRecord activityRecord, TaskDisplayArea taskDisplayArea) {
        ActivityRecord focusedActivity = taskDisplayArea.getFocusedActivity();
        WindowProcessController windowProcessController = focusedActivity == null ? null : focusedActivity.app;
        zArr[0] = zArr[0] & (windowProcessController == null);
        if (windowProcessController != null) {
            zArr2[0] = zArr2[0] & (!windowProcessController.equals(activityRecord.app));
        }
    }

    public int getTaskToShowPermissionDialogOn(final String str, final int i) {
        final PermissionPolicyInternal permissionPolicyInternal = this.mService.getPermissionPolicyInternal();
        if (permissionPolicyInternal == null) {
            return -1;
        }
        final int[] iArr = {-1};
        forAllLeafTaskFragments(new Predicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda32
            @Override // java.util.function.Predicate
            public final boolean test(Object obj) {
                return RootWindowContainer.lambda$getTaskToShowPermissionDialogOn$43(permissionPolicyInternal, i, str, iArr, (TaskFragment) obj);
            }
        });
        return iArr[0];
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$getTaskToShowPermissionDialogOn$43(final PermissionPolicyInternal permissionPolicyInternal, int i, String str, int[] iArr, TaskFragment taskFragment) {
        ActivityRecord activity = taskFragment.getActivity(new Predicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda50
            @Override // java.util.function.Predicate
            public final boolean test(Object obj) {
                return RootWindowContainer.lambda$getTaskToShowPermissionDialogOn$42(permissionPolicyInternal, (ActivityRecord) obj);
            }
        });
        if (activity == null || !activity.isUid(i) || !Objects.equals(str, activity.packageName) || !permissionPolicyInternal.shouldShowNotificationDialogForTask(activity.getTask().getTaskInfo(), str, activity.launchedFromPackage, activity.intent, activity.getName())) {
            return false;
        }
        iArr[0] = activity.getTask().mTaskId;
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$getTaskToShowPermissionDialogOn$42(PermissionPolicyInternal permissionPolicyInternal, ActivityRecord activityRecord) {
        return activityRecord.canBeTopRunning() && activityRecord.isVisibleRequested() && !permissionPolicyInternal.isIntentToPermissionDialog(activityRecord.intent);
    }

    ArrayList<ActivityRecord> getDumpActivities(final String str, final boolean z, boolean z2, final int i) {
        final int recentsComponentUid;
        if (z2) {
            Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
            if (topDisplayFocusedRootTask != null) {
                return topDisplayFocusedRootTask.getDumpActivitiesLocked(str, i);
            }
            return new ArrayList<>();
        }
        RecentTasks recentTasks = this.mWindowManager.mAtmService.getRecentTasks();
        if (recentTasks != null) {
            recentsComponentUid = recentTasks.getRecentsComponentUid();
        } else {
            recentsComponentUid = -1;
        }
        final ArrayList<ActivityRecord> arrayList = new ArrayList<>();
        forAllLeafTasks(new Predicate() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda49
            @Override // java.util.function.Predicate
            public final boolean test(Object obj) {
                return RootWindowContainer.lambda$getDumpActivities$44(recentsComponentUid, z, arrayList, str, i, (Task) obj);
            }
        });
        return arrayList;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$getDumpActivities$44(int i, boolean z, ArrayList arrayList, String str, int i2, Task task) {
        boolean z2 = task.effectiveUid == i;
        if (!z || task.shouldBeVisible(null) || z2) {
            arrayList.addAll(task.getDumpActivitiesLocked(str, i2));
        }
        return false;
    }

    @Override // com.android.server.wm.WindowContainer
    public void dump(PrintWriter printWriter, String str, boolean z) {
        super.dump(printWriter, str, z);
        printWriter.print(str);
        printWriter.println("topDisplayFocusedRootTask=" + getTopDisplayFocusedRootTask());
        for (int childCount = getChildCount() + (-1); childCount >= 0; childCount--) {
            getChildAt(childCount).dump(printWriter, str, z);
        }
    }

    void dumpDisplayConfigs(PrintWriter printWriter, String str) {
        printWriter.print(str);
        printWriter.println("Display override configurations:");
        int childCount = getChildCount();
        for (int i = 0; i < childCount; i++) {
            DisplayContent childAt = getChildAt(i);
            printWriter.print(str);
            printWriter.print("  ");
            printWriter.print(childAt.mDisplayId);
            printWriter.print(": ");
            printWriter.println(childAt.getRequestedOverrideConfiguration());
        }
    }

    boolean dumpActivities(final FileDescriptor fileDescriptor, final PrintWriter printWriter, final boolean z, final boolean z2, final String str, int i) {
        int i2 = -1;
        final boolean[] zArr = {false};
        final boolean[] zArr2 = {false};
        int childCount = getChildCount() - 1;
        while (childCount >= 0) {
            DisplayContent childAt = getChildAt(childCount);
            if (zArr[0]) {
                printWriter.println();
            }
            if (i == i2 || childAt.mDisplayId == i) {
                printWriter.print("Display #");
                printWriter.print(childAt.mDisplayId);
                printWriter.println(" (activities from top to bottom):");
                childAt.forAllRootTasks(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda1
                    @Override // java.util.function.Consumer
                    public final void accept(Object obj) {
                        RootWindowContainer.lambda$dumpActivities$45(zArr2, printWriter, fileDescriptor, z, z2, str, zArr, (Task) obj);
                    }
                });
                childAt.forAllTaskDisplayAreas(new Consumer() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda2
                    @Override // java.util.function.Consumer
                    public final void accept(Object obj) {
                        RootWindowContainer.lambda$dumpActivities$47(zArr, printWriter, str, zArr2, (TaskDisplayArea) obj);
                    }
                });
            }
            childCount--;
            i2 = -1;
        }
        zArr[0] = zArr[0] | ActivityTaskSupervisor.dumpHistoryList(fileDescriptor, printWriter, this.mTaskSupervisor.mFinishingActivities, "  ", "Fin", false, !z, false, str, true, new Runnable() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda3
            @Override // java.lang.Runnable
            public final void run() {
                printWriter.println("  Activities waiting to finish:");
            }
        }, null);
        zArr[0] = ActivityTaskSupervisor.dumpHistoryList(fileDescriptor, printWriter, this.mTaskSupervisor.mStoppingActivities, "  ", "Stop", false, !z, false, str, true, new Runnable() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda4
            @Override // java.lang.Runnable
            public final void run() {
                printWriter.println("  Activities waiting to stop:");
            }
        }, null) | zArr[0];
        return zArr[0];
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$dumpActivities$45(boolean[] zArr, PrintWriter printWriter, FileDescriptor fileDescriptor, boolean z, boolean z2, String str, boolean[] zArr2, Task task) {
        if (zArr[0]) {
            printWriter.println();
        }
        zArr[0] = task.dump(fileDescriptor, printWriter, z, z2, str, false);
        zArr2[0] = zArr2[0] | zArr[0];
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$dumpActivities$47(boolean[] zArr, final PrintWriter printWriter, String str, boolean[] zArr2, TaskDisplayArea taskDisplayArea) {
        zArr[0] = ActivityTaskSupervisor.printThisActivity(printWriter, taskDisplayArea.getFocusedActivity(), str, zArr2[0], "    Resumed: ", new Runnable() { // from class: com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda33
            @Override // java.lang.Runnable
            public final void run() {
                printWriter.println("  Resumed activities in task display areas (from top to bottom):");
            }
        }) | zArr[0];
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static int makeSleepTokenKey(String str, int i) {
        return (str + i).hashCode();
    }

    static final class SleepToken {
        private static final long DISPLAY_SWAP_TIMEOUT = 1000;
        private final long mAcquireTime = SystemClock.uptimeMillis();
        private final int mDisplayId;
        final int mHashKey;
        private final boolean mIsSwappingDisplay;
        private final String mTag;

        SleepToken(String str, int i, boolean z) {
            this.mTag = str;
            this.mDisplayId = i;
            this.mIsSwappingDisplay = z;
            this.mHashKey = RootWindowContainer.makeSleepTokenKey(this.mTag, this.mDisplayId);
        }

        public boolean isDisplaySwapping() {
            if (SystemClock.uptimeMillis() - this.mAcquireTime > 1000) {
                return false;
            }
            return this.mIsSwappingDisplay;
        }

        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append("{\"");
            sb.append(this.mTag);
            sb.append("\", display ");
            sb.append(this.mDisplayId);
            sb.append(this.mIsSwappingDisplay ? " is swapping " : "");
            sb.append(", acquire at ");
            sb.append(TimeUtils.formatUptime(this.mAcquireTime));
            sb.append("}");
            return sb.toString();
        }

        void writeTagToProto(ProtoOutputStream protoOutputStream, long j) {
            protoOutputStream.write(j, this.mTag);
        }
    }

    private class RankTaskLayersRunnable implements Runnable {
        private RankTaskLayersRunnable() {
        }

        @Override // java.lang.Runnable
        public void run() {
            WindowManagerGlobalLock windowManagerGlobalLock = RootWindowContainer.this.mService.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (RootWindowContainer.this.mTaskLayersChanged) {
                        RootWindowContainer.this.mTaskLayersChanged = false;
                        RootWindowContainer.this.rankTaskLayers();
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }
    }
}
