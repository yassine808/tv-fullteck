package com.android.server.wm;

import android.R;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.ActivityManager;
import android.app.ActivityManagerInternal;
import android.app.ActivityOptions;
import android.app.ActivityTaskManager;
import android.app.ActivityThread;
import android.app.AppGlobals;
import android.app.AppOpsManager;
import android.app.BackgroundStartPrivileges;
import android.app.Dialog;
import android.app.IActivityClientController;
import android.app.IActivityController;
import android.app.IActivityTaskManager;
import android.app.IAppTask;
import android.app.IApplicationThread;
import android.app.IAssistDataReceiver;
import android.app.IImActivityNotifier;
import android.app.IImActivityTaskManager;
import android.app.INotificationManager;
import android.app.IScreenCaptureObserver;
import android.app.ITaskStackListener;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.PictureInPictureUiState;
import android.app.ProfilerInfo;
import android.app.WaitResult;
import android.app.admin.DevicePolicyCache;
import android.app.admin.DeviceStateCache;
import android.app.assist.ActivityId;
import android.app.assist.AssistContent;
import android.app.assist.AssistStructure;
import android.app.compat.CompatChanges;
import android.app.sdksandbox.sandboxactivity.SdkSandboxActivityAuthority;
import android.app.usage.UsageStatsManagerInternal;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.IIntentSender;
import android.content.Intent;
import android.content.LocusId;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ConfigurationInfo;
import android.content.pm.FeatureInfo;
import android.content.pm.IPackageManager;
import android.content.pm.PackageManager;
import android.content.pm.PackageManagerInternal;
import android.content.pm.ParceledListSlice;
import android.content.pm.ResolveInfo;
import android.content.pm.UserInfo;
import android.content.res.CompatibilityInfo;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.audio.common.V2_0.AudioFormat;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.FactoryTest;
import android.os.Handler;
import android.os.IBinder;
import android.os.IUserManager;
import android.os.InputConstants;
import android.os.LocaleList;
import android.os.Looper;
import android.os.Message;
import android.os.Parcel;
import android.os.PowerManager;
import android.os.PowerManagerInternal;
import android.os.Process;
import android.os.RemoteCallback;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.Trace;
import android.os.UpdateLock;
import android.os.UserHandle;
import android.os.UserManager;
import android.os.WorkSource;
import android.provider.Settings;
import android.service.dreams.DreamActivity;
import android.service.voice.IVoiceInteractionSession;
import android.service.voice.VoiceInteractionManagerInternal;
import android.sysprop.DisplayProperties;
import android.telecom.TelecomManager;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.IntArray;
import android.util.Log;
import android.util.Slog;
import android.util.SparseArray;
import android.util.TimeUtils;
import android.util.proto.ProtoOutputStream;
import android.view.Display;
import android.view.IRecentsAnimationRunner;
import android.view.RemoteAnimationAdapter;
import android.view.RemoteAnimationDefinition;
import android.window.BackAnimationAdapter;
import android.window.BackNavigationInfo;
import android.window.IWindowOrganizerController;
import android.window.SplashScreenView;
import android.window.TaskSnapshot;
import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.app.IVoiceInteractor;
import com.android.internal.app.ProcessMap;
import com.android.internal.notification.SystemNotificationChannels;
import com.android.internal.os.TransferPipe;
import com.android.internal.policy.AttributeCache;
import com.android.internal.policy.KeyguardDismissCallback;
import com.android.internal.protolog.ProtoLogGroup;
import com.android.internal.protolog.ProtoLogImpl_55917890;
import com.android.internal.util.ArrayUtils;
import com.android.internal.util.FastPrintWriter;
import com.android.internal.util.FrameworkStatsLog;
import com.android.internal.util.ToBooleanFunction;
import com.android.internal.util.function.HeptConsumer;
import com.android.internal.util.function.QuadConsumer;
import com.android.internal.util.function.QuintConsumer;
import com.android.internal.util.function.TriConsumer;
import com.android.internal.util.function.pooled.PooledLambda;
import com.android.sdksandbox.flags.Flags;
import com.android.server.ImServiceHookFactory;
import com.android.server.LocalManagerRegistry;
import com.android.server.LocalServices;
import com.android.server.SystemConfig;
import com.android.server.SystemService;
import com.android.server.SystemServiceManager;
import com.android.server.UiThread;
import com.android.server.Watchdog;
import com.android.server.am.ActivityManagerService;
import com.android.server.am.AppTimeTracker;
import com.android.server.am.AssistDataRequester;
import com.android.server.am.BaseErrorDialog;
import com.android.server.am.PendingIntentController;
import com.android.server.am.PendingIntentRecord;
import com.android.server.am.ProcessList;
import com.android.server.am.StackTracesDumpHelper;
import com.android.server.am.UserState;
import com.android.server.firewall.IntentFirewall;
import com.android.server.grammaticalinflection.GrammaticalInflectionManagerInternal;
import com.android.server.pm.PackageManagerService;
import com.android.server.pm.UserManagerService;
import com.android.server.policy.PermissionPolicyInternal;
import com.android.server.policy.PhoneWindowManager;
import com.android.server.sdksandbox.SdkSandboxManagerLocal;
import com.android.server.slice.SliceClientPermissions;
import com.android.server.statusbar.StatusBarManagerInternal;
import com.android.server.uri.NeededUriGrants;
import com.android.server.uri.UriGrantsManagerInternal;
import com.android.server.wallpaper.WallpaperManagerInternal;
import com.cvte.os.CtvManagerInternal;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.ref.WeakReference;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/* JADX INFO: loaded from: classes3.dex */
public class ActivityTaskManagerService extends IActivityTaskManager.Stub {
    static final long ACTIVITY_BG_START_GRACE_PERIOD_MS = 10000;
    static final boolean ANIMATE = true;
    static final int APP_SWITCH_ALLOW = 2;
    static final int APP_SWITCH_DISALLOW = 0;
    static final int APP_SWITCH_FG_ONLY = 1;
    static final int DEMOTE_TOP_REASON_ANIMATING_RECENTS = 2;
    static final int DEMOTE_TOP_REASON_DURING_UNLOCKING = 1;
    private static final long DOZE_ANIMATING_STATE_RETAIN_TIME_MS = 2000;
    public static final String DUMP_ACTIVITIES_CMD = "activities";
    public static final String DUMP_ACTIVITIES_SHORT_CMD = "a";
    public static final String DUMP_CONTAINERS_CMD = "containers";
    public static final String DUMP_LASTANR_CMD = "lastanr";
    public static final String DUMP_LASTANR_TRACES_CMD = "lastanr-traces";
    public static final String DUMP_RECENTS_CMD = "recents";
    public static final String DUMP_RECENTS_SHORT_CMD = "r";
    public static final String DUMP_STARTER_CMD = "starter";
    public static final String DUMP_TOP_RESUMED_ACTIVITY = "top-resumed";
    public static final String DUMP_VISIBLE_ACTIVITIES = "visible";
    static final long INSTRUMENTATION_KEY_DISPATCHING_TIMEOUT_MILLIS = 60000;
    static final int LAYOUT_REASON_CONFIG_CHANGED = 1;
    static final int LAYOUT_REASON_VISIBILITY_CHANGED = 2;
    private static final int PENDING_ASSIST_EXTRAS_LONG_TIMEOUT = 2000;
    private static final int PENDING_ASSIST_EXTRAS_TIMEOUT = 500;
    private static final int PENDING_AUTOFILL_ASSIST_STRUCTURE_TIMEOUT = 2000;
    static final int POWER_MODE_REASON_ALL = 3;
    static final int POWER_MODE_REASON_CHANGE_DISPLAY = 2;
    static final int POWER_MODE_REASON_START_ACTIVITY = 1;
    static final int POWER_MODE_REASON_UNKNOWN_VISIBILITY = 4;
    private static final long POWER_MODE_UNKNOWN_VISIBILITY_TIMEOUT_MS = 1000;
    public static final int RELAUNCH_REASON_FREE_RESIZE = 2;
    public static final int RELAUNCH_REASON_NONE = 0;
    public static final int RELAUNCH_REASON_WINDOWING_MODE_RESIZE = 1;
    private static final long RESUME_FG_APP_SWITCH_MS = 500;
    private static final String TAG = "ActivityTaskManager";
    static final String TAG_ROOT_TASK = "ActivityTaskManager";
    static final String TAG_SWITCH = "ActivityTaskManager";
    private static Boolean sIsPip2ExperimentEnabled = null;

    @Nullable
    private volatile ComponentName mActiveDreamComponent;
    ComponentName mActiveVoiceInteractionServiceComponent;
    ActivityClientController mActivityClientController;
    private ActivityStartController mActivityStartController;
    ActivityManagerInternal mAmInternal;
    private AppOpsManager mAppOpsManager;
    AppWarnings mAppWarnings;

    @Nullable
    private BackgroundActivityStartCallback mBackgroundActivityStartCallback;
    CompatModePackages mCompatModePackages;
    private int mConfigurationSeq;
    Context mContext;
    AppTimeTracker mCurAppTimeTracker;
    volatile int mDemoteTopAppReasons;
    boolean mDevEnableNonResizableMultiWindow;
    boolean mForceResizableActivities;
    private int mGlobalAssetsSeq;
    GrammaticalInflectionManagerInternal mGrammaticalManagerInternal;
    H mH;
    boolean mHasCompanionDeviceSetupFeature;
    boolean mHasHeavyWeightFeature;
    boolean mHasLeanbackFeature;
    volatile WindowProcessController mHeavyWeightProcess;
    volatile WindowProcessController mHomeProcess;
    IntentFirewall mIntentFirewall;
    KeyguardController mKeyguardController;
    String mLastANRState;
    ActivityRecord mLastResumedActivity;
    private volatile long mLastStopAppSwitchesTime;
    private int mLayoutReasons;
    private LockTaskController mLockTaskController;
    float mMinPercentageMultiWindowSupportHeight;
    float mMinPercentageMultiWindowSupportWidth;
    PackageConfigPersister mPackageConfigPersister;
    PendingIntentController mPendingIntentController;
    private PermissionPolicyInternal mPermissionPolicyInternal;
    private PackageManagerInternal mPmInternal;
    private PowerManagerInternal mPowerManagerInternal;
    private int mPowerModeReasons;
    volatile WindowProcessController mPreviousProcess;
    private long mPreviousProcessVisibleTime;
    private RecentTasks mRecentTasks;
    int mRespectsActivityMinWidthHeightMultiWindow;
    private volatile boolean mRetainPowerModeAndTopProcessState;
    RootWindowContainer mRootWindowContainer;
    IVoiceInteractionSession mRunningVoice;
    private SettingObserver mSettingsObserver;
    volatile boolean mShuttingDown;
    private volatile boolean mSleeping;
    private StatusBarManagerInternal mStatusBarManagerInternal;
    boolean mSupportsExpandedPictureInPicture;
    boolean mSupportsFreeformWindowManagement;
    boolean mSupportsMultiDisplay;
    boolean mSupportsMultiWindow;
    int mSupportsNonResizableMultiWindow;
    boolean mSupportsPictureInPicture;
    boolean mSupportsSplitScreenMultiWindow;
    boolean mSuppressResizeConfigChanges;
    private ComponentName mSysUiServiceComponent;
    private TaskChangeNotificationController mTaskChangeNotificationController;
    ActivityTaskSupervisor mTaskSupervisor;
    private int mThumbnailHeight;
    private int mThumbnailWidth;
    volatile WindowProcessController mTopApp;
    ComponentName mTopComponent;
    String mTopData;

    @Nullable
    private ActivityRecord mTracedResumedActivity;
    UriGrantsManagerInternal mUgmInternal;
    UiHandler mUiHandler;
    private UsageStatsManagerInternal mUsageStatsInternal;
    private UserManagerService mUserManager;
    volatile WindowProcessController mVisibleDozeUiProcess;
    PowerManager.WakeLock mVoiceWakeLock;
    VrController mVrController;
    private WallpaperManagerInternal mWallpaperManagerInternal;
    WindowManagerService mWindowManager;
    final ArrayList<ActivityRecord> mStartingProcessActivities = new ArrayList<>();
    final WindowManagerGlobalLock mGlobalLock = new WindowManagerGlobalLock();
    final Object mGlobalLockWithoutBoost = this.mGlobalLock;
    final MirrorActiveUids mActiveUids = new MirrorActiveUids();
    final ProcessMap<WindowProcessController> mProcessNames = new ProcessMap<>();
    final WindowProcessControllerMap mProcessMap = new WindowProcessControllerMap();
    private boolean mKeyguardShown = false;
    private int mViSessionId = 1000;
    private final ArrayList<PendingAssistExtras> mPendingAssistExtras = new ArrayList<>();
    private final Map<Integer, Set<Integer>> mCompanionAppUidsMap = new ArrayMap();
    private SparseArray<ActivityInterceptorCallback> mActivityInterceptorCallbacks = new SparseArray<>();
    final UpdateConfigurationResult mTmpUpdateConfigurationResult = new UpdateConfigurationResult();
    private String[] mSupportedSystemLocales = null;
    private Configuration mTempConfig = new Configuration();
    private volatile int mAppSwitchesState = 2;

    @GuardedBy({"itself"})
    private final List<android.app.AnrController> mAnrController = new ArrayList();
    IActivityController mController = null;
    boolean mControllerIsAMonkey = false;
    String mTopAction = "android.intent.action.MAIN";
    String mProfileApp = null;
    WindowProcessController mProfileProc = null;
    ProfilerInfo mProfilerInfo = null;
    private final UpdateLock mUpdateLock = new UpdateLock("immersive");
    final SparseArray<ArrayMap<String, Integer>> mAllowAppSwitchUids = new SparseArray<>();
    final List<ActivityTaskManagerInternal.ScreenObserver> mScreenObservers = Collections.synchronizedList(new ArrayList());
    int mVr2dDisplayId = -1;
    volatile int mTopProcessState = 2;
    private boolean mShowDialogs = true;
    private int[] mAccessibilityServiceUids = new int[0];
    private int mDeviceOwnerUid = -1;
    private Set<Integer> mProfileOwnerUids = new ArraySet();
    private final Runnable mUpdateOomAdjRunnable = new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService.1
        @Override // java.lang.Runnable
        public void run() {
            ActivityTaskManagerService.this.mAmInternal.updateOomAdj(1);
        }
    };
    final int mFactoryTest = FactoryTest.getMode();
    final ActivityThread mSystemThread = ActivityThread.currentActivityThread();
    private final Context mUiContext = this.mSystemThread.getSystemUiContext();
    private final ClientLifecycleManager mLifecycleManager = new ClientLifecycleManager();
    final VisibleActivityProcessTracker mVisibleActivityProcessTracker = new VisibleActivityProcessTracker(this);

    @VisibleForTesting
    final ActivityTaskManagerInternal mInternal = new LocalService();
    final int GL_ES_VERSION = SystemProperties.getInt("ro.opengles.version", 0);
    WindowOrganizerController mWindowOrganizerController = new WindowOrganizerController(this);
    TaskOrganizerController mTaskOrganizerController = this.mWindowOrganizerController.mTaskOrganizerController;
    TaskFragmentOrganizerController mTaskFragmentOrganizerController = this.mWindowOrganizerController.mTaskFragmentOrganizerController;
    final BackNavigationController mBackNavigationController = new BackNavigationController();
    public ImExtService mImExtService = new ImExtService();

    @Retention(RetentionPolicy.SOURCE)
    @interface AppSwitchState {
    }

    @Retention(RetentionPolicy.SOURCE)
    @interface DemoteTopReason {
    }

    @Target({ElementType.METHOD})
    @Retention(RetentionPolicy.SOURCE)
    @interface HotPath {
        public static final int LRU_UPDATE = 2;
        public static final int NONE = 0;
        public static final int OOM_ADJUSTMENT = 1;
        public static final int PROCESS_CHANGE = 3;
        public static final int START_SERVICE = 4;

        int caller() default 0;
    }

    @Retention(RetentionPolicy.SOURCE)
    @interface LayoutReason {
    }

    @Retention(RetentionPolicy.SOURCE)
    @interface PowerModeReason {
    }

    static final class UpdateConfigurationResult {
        boolean activityRelaunched;
        int changes;
        boolean mIsUpdating;

        UpdateConfigurationResult() {
        }
    }

    private final class SettingObserver extends ContentObserver {
        private final Uri mFontScaleUri;
        private final Uri mFontWeightAdjustmentUri;
        private final Uri mHideErrorDialogsUri;

        SettingObserver() {
            super(ActivityTaskManagerService.this.mH);
            this.mFontScaleUri = Settings.System.getUriFor("font_scale");
            this.mHideErrorDialogsUri = Settings.Global.getUriFor("hide_error_dialogs");
            this.mFontWeightAdjustmentUri = Settings.Secure.getUriFor("font_weight_adjustment");
            ContentResolver contentResolver = ActivityTaskManagerService.this.mContext.getContentResolver();
            contentResolver.registerContentObserver(this.mFontScaleUri, false, this, -1);
            contentResolver.registerContentObserver(this.mHideErrorDialogsUri, false, this, -1);
            contentResolver.registerContentObserver(this.mFontWeightAdjustmentUri, false, this, -1);
        }

        public void onChange(boolean z, Collection<Uri> collection, int i, int i2) {
            for (Uri uri : collection) {
                if (this.mFontScaleUri.equals(uri)) {
                    ActivityTaskManagerService.this.updateFontScaleIfNeeded(i2);
                } else if (this.mHideErrorDialogsUri.equals(uri)) {
                    WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
                    WindowManagerService.boostPriorityForLockedSection();
                    synchronized (windowManagerGlobalLock) {
                        try {
                            ActivityTaskManagerService.this.updateShouldShowDialogsLocked(ActivityTaskManagerService.this.getGlobalConfiguration());
                        } catch (Throwable th) {
                            WindowManagerService.resetPriorityAfterLockedSection();
                            throw th;
                        }
                    }
                    WindowManagerService.resetPriorityAfterLockedSection();
                } else if (this.mFontWeightAdjustmentUri.equals(uri)) {
                    ActivityTaskManagerService.this.updateFontWeightAdjustmentIfNeeded(i2);
                }
            }
        }
    }

    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
    public ActivityTaskManagerService(Context context) {
        this.mContext = context;
    }

    public void onSystemReady() {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                PackageManager packageManager = this.mContext.getPackageManager();
                this.mHasHeavyWeightFeature = packageManager.hasSystemFeature("android.software.cant_save_state");
                this.mHasLeanbackFeature = packageManager.hasSystemFeature("android.software.leanback");
                this.mHasCompanionDeviceSetupFeature = packageManager.hasSystemFeature("android.software.companion_device_setup");
                this.mVrController.onSystemReady();
                this.mRecentTasks.onSystemReadyLocked();
                this.mTaskSupervisor.onSystemReady();
                this.mActivityClientController.onSystemReady();
                this.mAppWarnings.onSystemReady();
                ActivitySecurityModelFeatureFlags.initialize(this.mContext.getMainExecutor());
                this.mGrammaticalManagerInternal = (GrammaticalInflectionManagerInternal) LocalServices.getService(GrammaticalInflectionManagerInternal.class);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void onInitPowerManagement() {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mTaskSupervisor.initPowerManagement();
                PowerManager powerManager = (PowerManager) this.mContext.getSystemService("power");
                this.mPowerManagerInternal = (PowerManagerInternal) LocalServices.getService(PowerManagerInternal.class);
                this.mVoiceWakeLock = powerManager.newWakeLock(1, "*voice*");
                this.mVoiceWakeLock.setReferenceCounted(false);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void installSystemProviders() {
        this.mSettingsObserver = new SettingObserver();
    }

    public void retrieveSettings(ContentResolver contentResolver) {
        boolean z = this.mContext.getPackageManager().hasSystemFeature("android.software.freeform_window_management") || Settings.Global.getInt(contentResolver, "enable_freeform_support", 0) != 0;
        boolean zSupportsMultiWindow = ActivityTaskManager.supportsMultiWindow(this.mContext);
        boolean z2 = zSupportsMultiWindow && this.mContext.getPackageManager().hasSystemFeature("android.software.picture_in_picture");
        boolean z3 = z2 && this.mContext.getPackageManager().hasSystemFeature("android.software.expanded_picture_in_picture");
        boolean zSupportsSplitScreenMultiWindow = ActivityTaskManager.supportsSplitScreenMultiWindow(this.mContext);
        boolean zHasSystemFeature = this.mContext.getPackageManager().hasSystemFeature("android.software.activities_on_secondary_displays");
        boolean z4 = Settings.Global.getInt(contentResolver, "debug.force_rtl", 0) != 0;
        boolean z5 = Settings.Global.getInt(contentResolver, "force_resizable_activities", 0) != 0;
        boolean z6 = Settings.Global.getInt(contentResolver, "enable_non_resizable_multi_window", 0) != 0;
        int integer = this.mContext.getResources().getInteger(R.integer.config_screenBrightnessSettingMaximum);
        int integer2 = this.mContext.getResources().getInteger(R.integer.config_oem_enabled_satellite_location_fresh_duration);
        float f = this.mContext.getResources().getFloat(R.dimen.config_displayWhiteBalanceColorTemperatureFilterIntercept);
        float f2 = this.mContext.getResources().getFloat(R.dimen.config_displayWhiteBalanceHighLightAmbientColorTemperature);
        DisplayProperties.debug_force_rtl(Boolean.valueOf(z4));
        Configuration configuration = new Configuration();
        Settings.System.getConfiguration(contentResolver, configuration);
        if (z4) {
            configuration.setLayoutDirection(configuration.locale);
        }
        configuration.setGrammaticalGender(this.mGrammaticalManagerInternal.mergedFinalSystemGrammaticalGender());
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mForceResizableActivities = z5;
                this.mDevEnableNonResizableMultiWindow = z6;
                this.mSupportsNonResizableMultiWindow = integer;
                this.mRespectsActivityMinWidthHeightMultiWindow = integer2;
                this.mMinPercentageMultiWindowSupportHeight = f;
                this.mMinPercentageMultiWindowSupportWidth = f2;
                boolean z7 = z || zSupportsSplitScreenMultiWindow || z2 || zHasSystemFeature;
                if ((zSupportsMultiWindow || z5) && z7) {
                    this.mSupportsMultiWindow = true;
                    this.mSupportsFreeformWindowManagement = z;
                    this.mSupportsSplitScreenMultiWindow = zSupportsSplitScreenMultiWindow;
                    this.mSupportsPictureInPicture = z2;
                    this.mSupportsExpandedPictureInPicture = z3;
                    this.mSupportsMultiDisplay = zHasSystemFeature;
                } else {
                    this.mSupportsMultiWindow = false;
                    this.mSupportsFreeformWindowManagement = false;
                    this.mSupportsSplitScreenMultiWindow = false;
                    this.mSupportsPictureInPicture = false;
                    this.mSupportsExpandedPictureInPicture = false;
                    this.mSupportsMultiDisplay = false;
                }
                this.mWindowManager.mRoot.onSettingsRetrieved();
                updateConfigurationLocked(configuration, null, true);
                Configuration globalConfiguration = getGlobalConfiguration();
                if (ProtoLogImpl_55917890.Cache.WM_DEBUG_CONFIGURATION_enabled[1]) {
                    ProtoLogImpl_55917890.v(ProtoLogGroup.WM_DEBUG_CONFIGURATION, 5445799252721678675L, 0, null, String.valueOf(globalConfiguration));
                }
                Resources resources = this.mContext.getResources();
                this.mThumbnailWidth = resources.getDimensionPixelSize(R.dimen.thumbnail_width);
                this.mThumbnailHeight = resources.getDimensionPixelSize(R.dimen.thumbnail_height);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public WindowManagerGlobalLock getGlobalLock() {
        return this.mGlobalLock;
    }

    @VisibleForTesting
    public ActivityTaskManagerInternal getAtmInternal() {
        return this.mInternal;
    }

    public void initialize(IntentFirewall intentFirewall, PendingIntentController pendingIntentController, Looper looper) {
        this.mH = new H(looper);
        this.mUiHandler = new UiHandler();
        this.mIntentFirewall = intentFirewall;
        File fileEnsureSystemDir = SystemServiceManager.ensureSystemDir();
        this.mAppWarnings = createAppWarnings(this.mUiContext, this.mH, this.mUiHandler, fileEnsureSystemDir);
        this.mCompatModePackages = new CompatModePackages(this, fileEnsureSystemDir, this.mH);
        this.mPendingIntentController = pendingIntentController;
        this.mTaskSupervisor = createTaskSupervisor();
        this.mActivityClientController = new ActivityClientController(this);
        this.mTaskChangeNotificationController = new TaskChangeNotificationController(this.mTaskSupervisor, this.mH);
        this.mLockTaskController = new LockTaskController(this.mContext, this.mTaskSupervisor, this.mH, this.mTaskChangeNotificationController);
        this.mActivityStartController = new ActivityStartController(this);
        setRecentTasks(new RecentTasks(this, this.mTaskSupervisor));
        this.mVrController = new VrController(this.mGlobalLock);
        this.mKeyguardController = this.mTaskSupervisor.getKeyguardController();
        this.mPackageConfigPersister = new PackageConfigPersister(this.mTaskSupervisor.mPersisterQueue, this);
    }

    public void onActivityManagerInternalAdded() {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mAmInternal = (ActivityManagerInternal) LocalServices.getService(ActivityManagerInternal.class);
                this.mUgmInternal = (UriGrantsManagerInternal) LocalServices.getService(UriGrantsManagerInternal.class);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    int increaseConfigurationSeqLocked() {
        int i = this.mConfigurationSeq + 1;
        this.mConfigurationSeq = i;
        this.mConfigurationSeq = Math.max(i, 1);
        return this.mConfigurationSeq;
    }

    protected ActivityTaskSupervisor createTaskSupervisor() {
        ActivityTaskSupervisor activityTaskSupervisor = new ActivityTaskSupervisor(this, this.mH.getLooper());
        activityTaskSupervisor.initialize();
        return activityTaskSupervisor;
    }

    protected AppWarnings createAppWarnings(Context context, Handler handler, Handler handler2, File file) {
        return new AppWarnings(this, context, handler, handler2, file);
    }

    public void setWindowManager(WindowManagerService windowManagerService) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mWindowManager = windowManagerService;
                this.mRootWindowContainer = windowManagerService.mRoot;
                this.mWindowOrganizerController.mTransitionController.setWindowManager(windowManagerService);
                this.mLifecycleManager.setWindowManager(windowManagerService);
                this.mTempConfig.setToDefaults();
                this.mTempConfig.setLocales(LocaleList.getDefault());
                this.mTempConfig.seq = 1;
                this.mConfigurationSeq = 1;
                this.mRootWindowContainer.onConfigurationChanged(this.mTempConfig);
                this.mLockTaskController.setWindowManager(windowManagerService);
                this.mTaskSupervisor.setWindowManager(windowManagerService);
                this.mRootWindowContainer.setWindowManager(windowManagerService);
                this.mBackNavigationController.setWindowManager(windowManagerService);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void setUsageStatsManager(UsageStatsManagerInternal usageStatsManagerInternal) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mUsageStatsInternal = usageStatsManagerInternal;
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    Context getUiContext() {
        return this.mUiContext;
    }

    UserManagerService getUserManager() {
        if (this.mUserManager == null) {
            this.mUserManager = IUserManager.Stub.asInterface(ServiceManager.getService("user"));
        }
        return this.mUserManager;
    }

    AppOpsManager getAppOpsManager() {
        if (this.mAppOpsManager == null) {
            this.mAppOpsManager = (AppOpsManager) this.mContext.getSystemService(AppOpsManager.class);
        }
        return this.mAppOpsManager;
    }

    boolean hasUserRestriction(String str, int i) {
        return getUserManager().hasUserRestriction(str, i);
    }

    boolean hasSystemAlertWindowPermission(int i, int i2, String str) {
        int iNoteOpNoThrow = getAppOpsManager().noteOpNoThrow(24, i, str, (String) null, "");
        if (iNoteOpNoThrow == 3) {
            return checkPermission("android.permission.SYSTEM_ALERT_WINDOW", i2, i) == 0;
        }
        return iNoteOpNoThrow == 0;
    }

    @VisibleForTesting
    protected void setRecentTasks(RecentTasks recentTasks) {
        this.mRecentTasks = recentTasks;
        this.mTaskSupervisor.setRecentTasks(recentTasks);
    }

    RecentTasks getRecentTasks() {
        return this.mRecentTasks;
    }

    ClientLifecycleManager getLifecycleManager() {
        return this.mLifecycleManager;
    }

    ActivityStartController getActivityStartController() {
        return this.mActivityStartController;
    }

    TaskChangeNotificationController getTaskChangeNotificationController() {
        return this.mTaskChangeNotificationController;
    }

    LockTaskController getLockTaskController() {
        return this.mLockTaskController;
    }

    TransitionController getTransitionController() {
        return this.mWindowOrganizerController.getTransitionController();
    }

    private Configuration getGlobalConfigurationForCallingPid() {
        int callingPid = Binder.getCallingPid();
        if (callingPid == WindowManagerService.MY_PID || callingPid < 0) {
            return getGlobalConfiguration();
        }
        WindowProcessController process = this.mProcessMap.getProcess(callingPid);
        return process != null ? process.getConfiguration() : getGlobalConfiguration();
    }

    public ConfigurationInfo getDeviceConfigurationInfo() {
        ConfigurationInfo configurationInfo = new ConfigurationInfo();
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                Configuration globalConfigurationForCallingPid = getGlobalConfigurationForCallingPid();
                configurationInfo.reqTouchScreen = globalConfigurationForCallingPid.touchscreen;
                configurationInfo.reqKeyboardType = globalConfigurationForCallingPid.keyboard;
                configurationInfo.reqNavigation = globalConfigurationForCallingPid.navigation;
                if (globalConfigurationForCallingPid.navigation == 2 || globalConfigurationForCallingPid.navigation == 3) {
                    configurationInfo.reqInputFeatures |= 2;
                }
                if (globalConfigurationForCallingPid.keyboard != 0 && globalConfigurationForCallingPid.keyboard != 1) {
                    configurationInfo.reqInputFeatures |= 1;
                }
                configurationInfo.reqGlEsVersion = this.GL_ES_VERSION;
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return configurationInfo;
    }

    @Nullable
    public BackgroundActivityStartCallback getBackgroundActivityStartCallback() {
        return this.mBackgroundActivityStartCallback;
    }

    SparseArray<ActivityInterceptorCallback> getActivityInterceptorCallbacks() {
        return this.mActivityInterceptorCallbacks;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void start() {
        LocalServices.addService(ActivityTaskManagerInternal.class, this.mInternal);
    }

    public static final class Lifecycle extends SystemService {
        private final ActivityTaskManagerService mService;

        public Lifecycle(Context context) {
            super(context);
            this.mService = new ActivityTaskManagerService(context);
        }

        @Override // com.android.server.SystemService
        public void onStart() {
            publishBinderService("activity_task", this.mService);
            this.mService.start();
        }

        @Override // com.android.server.SystemService
        public void onUserUnlocked(@NonNull SystemService.TargetUser targetUser) {
            WindowManagerGlobalLock globalLock = this.mService.getGlobalLock();
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (globalLock) {
                try {
                    this.mService.mTaskSupervisor.onUserUnlocked(targetUser.getUserIdentifier());
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.SystemService
        public void onUserStopped(@NonNull SystemService.TargetUser targetUser) {
            WindowManagerGlobalLock globalLock = this.mService.getGlobalLock();
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (globalLock) {
                try {
                    this.mService.mTaskSupervisor.mLaunchParamsPersister.onCleanupUser(targetUser.getUserIdentifier());
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        public ActivityTaskManagerService getService() {
            return this.mService;
        }
    }

    public final int startActivity(IApplicationThread iApplicationThread, String str, String str2, Intent intent, String str3, IBinder iBinder, String str4, int i, int i2, ProfilerInfo profilerInfo, Bundle bundle) {
        return startActivityAsUser(iApplicationThread, str, str2, intent, str3, iBinder, str4, i, i2, profilerInfo, bundle, UserHandle.getCallingUserId());
    }

    public final int startActivities(IApplicationThread iApplicationThread, String str, String str2, Intent[] intentArr, String[] strArr, IBinder iBinder, Bundle bundle, int i) {
        assertPackageMatchesCallingUid(str);
        enforceNotIsolatedCaller("startActivities");
        return getActivityStartController().startActivities(iApplicationThread, -1, 0, -1, str, str2, intentArr, strArr, iBinder, SafeActivityOptions.fromBundle(bundle), handleIncomingUser(Binder.getCallingPid(), Binder.getCallingUid(), i, "startActivities"), "startActivities", null, BackgroundStartPrivileges.NONE);
    }

    public int startActivityAsUser(IApplicationThread iApplicationThread, String str, String str2, Intent intent, String str3, IBinder iBinder, String str4, int i, int i2, ProfilerInfo profilerInfo, Bundle bundle, int i3) {
        return startActivityAsUser(iApplicationThread, str, str2, intent, str3, iBinder, str4, i, i2, profilerInfo, bundle, i3, true);
    }

    static boolean isSdkSandboxActivityIntent(Context context, Intent intent) {
        return intent != null && (!Flags.sandboxActivitySdkBasedContext() ? !intent.isSandboxActivity(context) : !SdkSandboxActivityAuthority.isSdkSandboxActivityIntent(context, intent));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public int startActivityAsUser(IApplicationThread iApplicationThread, String str, @Nullable String str2, Intent intent, String str3, IBinder iBinder, String str4, int i, int i2, ProfilerInfo profilerInfo, Bundle bundle, int i3, boolean z) {
        SafeActivityOptions safeActivityOptionsFromBundle = SafeActivityOptions.fromBundle(bundle);
        assertPackageMatchesCallingUid(str);
        enforceNotIsolatedCaller("startActivityAsUser");
        if (isSdkSandboxActivityIntent(this.mContext, intent)) {
            ((SdkSandboxManagerLocal) LocalManagerRegistry.getManager(SdkSandboxManagerLocal.class)).enforceAllowedToHostSandboxedActivity(intent, Binder.getCallingUid(), str);
        }
        if (Process.isSdkSandboxUid(Binder.getCallingUid())) {
            SdkSandboxManagerLocal sdkSandboxManagerLocal = (SdkSandboxManagerLocal) LocalManagerRegistry.getManager(SdkSandboxManagerLocal.class);
            if (sdkSandboxManagerLocal == null) {
                throw new IllegalStateException("SdkSandboxManagerLocal not found when starting an activity from an SDK sandbox uid.");
            }
            sdkSandboxManagerLocal.enforceAllowedToStartActivity(intent);
        }
        return getActivityStartController().obtainStarter(intent, "startActivityAsUser").setCaller(iApplicationThread).setCallingPackage(str).setCallingFeatureId(str2).setResolvedType(str3).setResultTo(iBinder).setResultWho(str4).setRequestCode(i).setStartFlags(i2).setProfilerInfo(profilerInfo).setActivityOptions(safeActivityOptionsFromBundle).setUserId(getActivityStartController().checkTargetUser(i3, z, Binder.getCallingPid(), Binder.getCallingUid(), "startActivityAsUser")).execute();
    }

    public int startActivityIntentSender(IApplicationThread iApplicationThread, IIntentSender iIntentSender, IBinder iBinder, Intent intent, String str, IBinder iBinder2, String str2, int i, int i2, int i3, Bundle bundle) {
        enforceNotIsolatedCaller("startActivityIntentSender");
        if (intent != null) {
            if (intent.hasFileDescriptors()) {
                throw new IllegalArgumentException("File descriptors passed in Intent");
            }
            intent.removeExtendedFlags(1);
        }
        if (!(iIntentSender instanceof PendingIntentRecord)) {
            throw new IllegalArgumentException("Bad PendingIntent object");
        }
        PendingIntentRecord pendingIntentRecord = (PendingIntentRecord) iIntentSender;
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
                if (topDisplayFocusedRootTask != null && topDisplayFocusedRootTask.getTopResumedActivity() != null && topDisplayFocusedRootTask.getTopResumedActivity().info.applicationInfo.uid == Binder.getCallingUid()) {
                    this.mAppSwitchesState = 2;
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return pendingIntentRecord.sendInner(iApplicationThread, 0, intent, str, iBinder, null, null, iBinder2, str2, i, i2, i3, bundle);
    }

    public boolean startNextMatchingActivity(IBinder iBinder, Intent intent, Bundle bundle) {
        boolean z;
        int i;
        ActivityInfo activityInfo;
        String str;
        if (intent != null && intent.hasFileDescriptors()) {
            throw new IllegalArgumentException("File descriptors passed in Intent");
        }
        SafeActivityOptions safeActivityOptionsFromBundle = SafeActivityOptions.fromBundle(bundle);
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                ActivityRecord activityRecordIsInRootTaskLocked = ActivityRecord.isInRootTaskLocked(iBinder);
                if (activityRecordIsInRootTaskLocked == null) {
                    SafeActivityOptions.abort(safeActivityOptionsFromBundle);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return false;
                }
                if (activityRecordIsInRootTaskLocked.attachedToProcess()) {
                    Intent intent2 = new Intent(intent);
                    intent2.removeExtendedFlags(1);
                    intent2.setDataAndType(activityRecordIsInRootTaskLocked.intent.getData(), activityRecordIsInRootTaskLocked.intent.getType());
                    intent2.setComponent(null);
                    if ((intent2.getFlags() & 8) == 0) {
                        z = false;
                    } else {
                        z = true;
                    }
                    int callingUserId = UserHandle.getCallingUserId();
                    try {
                        i = callingUserId;
                        try {
                            List list = AppGlobals.getPackageManager().queryIntentActivities(intent2, activityRecordIsInRootTaskLocked.resolvedType, 66560L, callingUserId).getList();
                            int size = list != null ? list.size() : 0;
                            int i2 = 0;
                            while (true) {
                                if (i2 >= size) {
                                    activityInfo = null;
                                    break;
                                }
                                ResolveInfo resolveInfo = (ResolveInfo) list.get(i2);
                                if (!resolveInfo.activityInfo.packageName.equals(activityRecordIsInRootTaskLocked.packageName) || !resolveInfo.activityInfo.name.equals(activityRecordIsInRootTaskLocked.info.name)) {
                                    i2++;
                                } else {
                                    int i3 = i2 + 1;
                                    if (i3 >= size) {
                                        activityInfo = null;
                                    } else {
                                        activityInfo = ((ResolveInfo) list.get(i3)).activityInfo;
                                    }
                                    if (!z) {
                                        break;
                                    }
                                    try {
                                        Slog.v("ActivityTaskManager", "Next matching activity: found current " + activityRecordIsInRootTaskLocked.packageName + SliceClientPermissions.SliceAuthority.DELIMITER + activityRecordIsInRootTaskLocked.info.name);
                                        StringBuilder sb = new StringBuilder();
                                        sb.append("Next matching activity: next is ");
                                        if (activityInfo == null) {
                                            str = "null";
                                        } else {
                                            str = activityInfo.packageName + SliceClientPermissions.SliceAuthority.DELIMITER + activityInfo.name;
                                        }
                                        sb.append(str);
                                        Slog.v("ActivityTaskManager", sb.toString());
                                        break;
                                    } catch (RemoteException e) {
                                        break;
                                    }
                                }
                            }
                        } catch (RemoteException e2) {
                            activityInfo = null;
                        }
                    } catch (RemoteException e3) {
                        i = callingUserId;
                    }
                    if (activityInfo == null) {
                        SafeActivityOptions.abort(safeActivityOptionsFromBundle);
                        if (z) {
                            Slog.d("ActivityTaskManager", "Next matching activity: nothing found");
                        }
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return false;
                    }
                    intent2.setComponent(new ComponentName(activityInfo.applicationInfo.packageName, activityInfo.name));
                    intent2.setFlags(intent2.getFlags() & (-503316481));
                    boolean z2 = activityRecordIsInRootTaskLocked.finishing;
                    activityRecordIsInRootTaskLocked.finishing = true;
                    ActivityRecord activityRecord = activityRecordIsInRootTaskLocked.resultTo;
                    String str2 = activityRecordIsInRootTaskLocked.resultWho;
                    int i4 = activityRecordIsInRootTaskLocked.requestCode;
                    activityRecordIsInRootTaskLocked.resultTo = null;
                    if (activityRecord != null) {
                        activityRecord.removeResultsLocked(activityRecordIsInRootTaskLocked, str2, i4);
                    }
                    int callingUid = Binder.getCallingUid();
                    int callingPid = Binder.getCallingPid();
                    long jClearCallingIdentity = Binder.clearCallingIdentity();
                    if (safeActivityOptionsFromBundle == null) {
                        try {
                            safeActivityOptionsFromBundle = new SafeActivityOptions(ActivityOptions.makeBasic());
                        } catch (Throwable th) {
                            Binder.restoreCallingIdentity(jClearCallingIdentity);
                            throw th;
                        }
                    }
                    int iExecute = getActivityStartController().obtainStarter(intent2, "startNextMatchingActivity").setCaller(activityRecordIsInRootTaskLocked.app.getThread()).setResolvedType(activityRecordIsInRootTaskLocked.resolvedType).setActivityInfo(activityInfo).setResultTo(activityRecord != null ? activityRecord.token : null).setResultWho(str2).setRequestCode(i4).setCallingPid(-1).setCallingUid(activityRecordIsInRootTaskLocked.launchedFromUid).setCallingPackage(activityRecordIsInRootTaskLocked.launchedFromPackage).setCallingFeatureId(activityRecordIsInRootTaskLocked.launchedFromFeatureId).setRealCallingPid(callingPid).setRealCallingUid(callingUid).setActivityOptions(safeActivityOptionsFromBundle).setUserId(i).execute();
                    activityRecordIsInRootTaskLocked.finishing = z2;
                    boolean z3 = iExecute == 0;
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return z3;
                }
                SafeActivityOptions.abort(safeActivityOptionsFromBundle);
                WindowManagerService.resetPriorityAfterLockedSection();
                return false;
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
    }

    boolean isDreaming() {
        return this.mActiveDreamComponent != null;
    }

    boolean canLaunchDreamActivity(String str) {
        if (this.mActiveDreamComponent == null || str == null) {
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_DREAM_enabled[4]) {
                ProtoLogImpl_55917890.e(ProtoLogGroup.WM_DEBUG_DREAM, -3811526397232923712L, 0, "Cannot launch dream activity due to invalid state. dream component: %s packageName: %s", String.valueOf(this.mActiveDreamComponent), String.valueOf(str));
            }
            return false;
        }
        if (str.equals(this.mActiveDreamComponent.getPackageName())) {
            return true;
        }
        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_DREAM_enabled[4]) {
            ProtoLogImpl_55917890.e(ProtoLogGroup.WM_DEBUG_DREAM, -6981899770129924827L, 0, "Dream packageName does not match active dream. Package %s does not match %s", String.valueOf(str), String.valueOf(String.valueOf(this.mActiveDreamComponent)));
        }
        return false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public IAppTask startDreamActivityInternal(@NonNull Intent intent, int i, int i2) {
        IAppTask appTaskImpl;
        ActivityInfo activityInfo = new ActivityInfo();
        activityInfo.theme = R.style.Theme.DeviceDefault.Settings.DialogWhenLarge.NoActionBar;
        activityInfo.exported = true;
        activityInfo.name = DreamActivity.class.getName();
        activityInfo.enabled = true;
        activityInfo.persistableMode = 1;
        activityInfo.screenOrientation = -1;
        activityInfo.colorMode = 0;
        activityInfo.flags |= 8388640;
        activityInfo.configChanges = -1;
        if (com.android.internal.hidden_from_bootclasspath.android.service.controls.flags.Flags.homePanelDream()) {
            activityInfo.launchMode = 0;
            activityInfo.documentLaunchMode = 2;
        } else {
            activityInfo.resizeMode = 0;
            activityInfo.launchMode = 3;
        }
        ActivityOptions activityOptionsMakeBasic = ActivityOptions.makeBasic();
        activityOptionsMakeBasic.setLaunchActivityType(5);
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                WindowProcessController process = this.mProcessMap.getProcess(i2);
                activityInfo.packageName = process.mInfo.packageName;
                activityInfo.applicationInfo = process.mInfo;
                activityInfo.processName = process.mName;
                activityInfo.uiOptions = process.mInfo.uiOptions;
                activityInfo.taskAffinity = "android:" + activityInfo.packageName + "/dream";
                ActivityRecord[] activityRecordArr = new ActivityRecord[1];
                getActivityStartController().obtainStarter(intent, "dream").setCallingUid(i).setCallingPid(i2).setCallingPackage(intent.getPackage()).setActivityInfo(activityInfo).setActivityOptions(createSafeActivityOptionsWithBalAllowed(activityOptionsMakeBasic)).setOutActivity(activityRecordArr).setRealCallingUid(Binder.getCallingUid()).setBackgroundStartPrivileges(BackgroundStartPrivileges.ALLOW_BAL).execute();
                ActivityRecord activityRecord = activityRecordArr[0];
                appTaskImpl = activityRecord == null ? null : new AppTaskImpl(this, activityRecord.getTask().mTaskId, i);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return appTaskImpl;
    }

    public final WaitResult startActivityAndWait(IApplicationThread iApplicationThread, String str, String str2, Intent intent, String str3, IBinder iBinder, String str4, int i, int i2, ProfilerInfo profilerInfo, Bundle bundle, int i3) {
        assertPackageMatchesCallingUid(str);
        WaitResult waitResult = new WaitResult();
        enforceNotIsolatedCaller("startActivityAndWait");
        getActivityStartController().obtainStarter(intent, "startActivityAndWait").setCaller(iApplicationThread).setCallingPackage(str).setCallingFeatureId(str2).setResolvedType(str3).setResultTo(iBinder).setResultWho(str4).setRequestCode(i).setStartFlags(i2).setActivityOptions(bundle).setUserId(handleIncomingUser(Binder.getCallingPid(), Binder.getCallingUid(), i3, "startActivityAndWait")).setProfilerInfo(profilerInfo).setWaitResult(waitResult).execute();
        return waitResult;
    }

    public final int startActivityWithConfig(IApplicationThread iApplicationThread, String str, String str2, Intent intent, String str3, IBinder iBinder, String str4, int i, int i2, Configuration configuration, Bundle bundle, int i3) {
        assertPackageMatchesCallingUid(str);
        enforceNotIsolatedCaller("startActivityWithConfig");
        return getActivityStartController().obtainStarter(intent, "startActivityWithConfig").setCaller(iApplicationThread).setCallingPackage(str).setCallingFeatureId(str2).setResolvedType(str3).setResultTo(iBinder).setResultWho(str4).setRequestCode(i).setStartFlags(i2).setGlobalConfiguration(configuration).setActivityOptions(bundle).setUserId(handleIncomingUser(Binder.getCallingPid(), Binder.getCallingUid(), i3, "startActivityWithConfig")).execute();
    }

    public final int startActivityAsCaller(IApplicationThread iApplicationThread, String str, Intent intent, String str2, IBinder iBinder, String str3, int i, int i2, ProfilerInfo profilerInfo, Bundle bundle, boolean z, int i3) {
        ActivityRecord activityRecordIsInAnyTask;
        int i4;
        String str4;
        String str5;
        boolean zIsResolverOrChildActivity;
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (iBinder == null) {
                    throw new SecurityException("Must be called from an activity");
                }
                activityRecordIsInAnyTask = ActivityRecord.isInAnyTask(iBinder);
                if (activityRecordIsInAnyTask == null) {
                    throw new SecurityException("Called with bad activity token: " + iBinder);
                }
                if (activityRecordIsInAnyTask.app == null) {
                    throw new SecurityException("Called without a process attached to activity");
                }
                if (checkCallingPermission("android.permission.START_ACTIVITY_AS_CALLER") != 0) {
                    if (!activityRecordIsInAnyTask.info.packageName.equals(PackageManagerService.PLATFORM_PACKAGE_NAME)) {
                        throw new SecurityException("Must be called from an activity that is declared in the android package");
                    }
                    if (UserHandle.getAppId(activityRecordIsInAnyTask.app.mUid) != 1000 && activityRecordIsInAnyTask.app.mUid != activityRecordIsInAnyTask.launchedFromUid) {
                        throw new SecurityException("Calling activity in uid " + activityRecordIsInAnyTask.app.mUid + " must be system uid or original calling uid " + activityRecordIsInAnyTask.launchedFromUid);
                    }
                }
                if (z) {
                    if (intent.getComponent() == null) {
                        throw new SecurityException("Component must be specified with ignoreTargetSecurity");
                    }
                    if (intent.getSelector() != null) {
                        throw new SecurityException("Selector not allowed with ignoreTargetSecurity");
                    }
                }
                i4 = activityRecordIsInAnyTask.launchedFromUid;
                str4 = activityRecordIsInAnyTask.launchedFromPackage;
                str5 = activityRecordIsInAnyTask.launchedFromFeatureId;
                zIsResolverOrChildActivity = activityRecordIsInAnyTask.isResolverOrChildActivity();
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
        if (i3 == -10000) {
            i3 = UserHandle.getUserId(activityRecordIsInAnyTask.app.mUid);
        }
        try {
            ActivityStarter ignoreTargetSecurity = getActivityStartController().obtainStarter(intent, "startActivityAsCaller").setCallingUid(i4).setCallingPackage(str4).setCallingFeatureId(str5).setResolvedType(str2).setResultTo(iBinder).setResultWho(str3).setRequestCode(i).setStartFlags(i2).setActivityOptions(createSafeActivityOptionsWithBalAllowed(bundle)).setUserId(i3).setIgnoreTargetSecurity(z);
            if (zIsResolverOrChildActivity) {
                i4 = 0;
            }
            return ignoreTargetSecurity.setFilterCallingUid(i4).setBackgroundStartPrivileges(BackgroundStartPrivileges.ALLOW_BAL).execute();
        } catch (SecurityException e) {
            throw e;
        }
    }

    int handleIncomingUser(int i, int i2, int i3, String str) {
        return this.mAmInternal.handleIncomingUser(i, i2, i3, false, 0, str, (String) null);
    }

    public int startVoiceActivity(String str, String str2, int i, int i2, Intent intent, String str3, IVoiceInteractionSession iVoiceInteractionSession, IVoiceInteractor iVoiceInteractor, int i3, ProfilerInfo profilerInfo, Bundle bundle, int i4) {
        assertPackageMatchesCallingUid(str);
        this.mAmInternal.enforceCallingPermission("android.permission.BIND_VOICE_INTERACTION", "startVoiceActivity()");
        if (iVoiceInteractionSession == null || iVoiceInteractor == null) {
            throw new NullPointerException("null session or interactor");
        }
        return getActivityStartController().obtainStarter(intent, "startVoiceActivity").setCallingUid(i2).setCallingPackage(str).setCallingFeatureId(str2).setResolvedType(str3).setVoiceSession(iVoiceInteractionSession).setVoiceInteractor(iVoiceInteractor).setStartFlags(i3).setProfilerInfo(profilerInfo).setActivityOptions(createSafeActivityOptionsWithBalAllowed(bundle)).setUserId(handleIncomingUser(i, i2, i4, "startVoiceActivity")).setBackgroundStartPrivileges(BackgroundStartPrivileges.ALLOW_BAL).execute();
    }

    public String getVoiceInteractorPackageName(IBinder iBinder) {
        return ((VoiceInteractionManagerInternal) LocalServices.getService(VoiceInteractionManagerInternal.class)).getVoiceInteractorPackageName(iBinder);
    }

    public int startAssistantActivity(String str, @NonNull String str2, int i, int i2, Intent intent, String str3, Bundle bundle, int i3) {
        assertPackageMatchesCallingUid(str);
        this.mAmInternal.enforceCallingPermission("android.permission.BIND_VOICE_INTERACTION", "startAssistantActivity()");
        int iHandleIncomingUser = handleIncomingUser(i, i2, i3, "startAssistantActivity");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return getActivityStartController().obtainStarter(intent, "startAssistantActivity").setCallingUid(i2).setCallingPackage(str).setCallingFeatureId(str2).setResolvedType(str3).setActivityOptions(createSafeActivityOptionsWithBalAllowed(bundle)).setUserId(iHandleIncomingUser).setBackgroundStartPrivileges(BackgroundStartPrivileges.ALLOW_BAL).execute();
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    public void startRecentsActivity(Intent intent, long j, @Nullable IRecentsAnimationRunner iRecentsAnimationRunner) {
        enforceTaskPermission("startRecentsActivity()");
        int callingPid = Binder.getCallingPid();
        int callingUid = Binder.getCallingUid();
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    RecentsAnimation recentsAnimation = new RecentsAnimation(this, this.mTaskSupervisor, getActivityStartController(), this.mWindowManager, intent, this.mRecentTasks.getRecentsComponent(), this.mRecentTasks.getRecentsComponentFeatureId(), this.mRecentTasks.getRecentsComponentUid(), getProcessController(callingPid, callingUid));
                    if (iRecentsAnimationRunner == null) {
                        recentsAnimation.preloadRecentsActivity();
                    } else {
                        recentsAnimation.startRecentsActivity(iRecentsAnimationRunner, j);
                    }
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public final int startActivityFromRecents(int i, Bundle bundle) {
        this.mAmInternal.enforceCallingPermission("android.permission.START_TASKS_FROM_RECENTS", "startActivityFromRecents()");
        int callingPid = Binder.getCallingPid();
        int callingUid = Binder.getCallingUid();
        SafeActivityOptions safeActivityOptionsFromBundle = SafeActivityOptions.fromBundle(bundle);
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return this.mTaskSupervisor.startActivityFromRecents(callingPid, callingUid, i, safeActivityOptionsFromBundle);
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    public int startActivityFromGameSession(IApplicationThread iApplicationThread, String str, String str2, int i, int i2, Intent intent, int i3, int i4) {
        if (checkCallingPermission("android.permission.MANAGE_GAME_ACTIVITY") != 0) {
            String str3 = "Permission Denial: startActivityFromGameSession() from pid=" + Binder.getCallingPid() + ", uid=" + Binder.getCallingUid() + " requires android.permission.MANAGE_GAME_ACTIVITY";
            Slog.w("ActivityTaskManager", str3);
            throw new SecurityException(str3);
        }
        assertPackageMatchesCallingUid(str);
        ActivityOptions activityOptionsMakeBasic = ActivityOptions.makeBasic();
        activityOptionsMakeBasic.setLaunchTaskId(i3);
        int iHandleIncomingUser = handleIncomingUser(i, i2, i4, "startActivityFromGameSession");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return getActivityStartController().obtainStarter(intent, "startActivityFromGameSession").setCaller(iApplicationThread).setCallingUid(i2).setCallingPid(i).setCallingPackage(intent.getPackage()).setCallingFeatureId(str2).setUserId(iHandleIncomingUser).setActivityOptions(activityOptionsMakeBasic.toBundle()).setRealCallingUid(Binder.getCallingUid()).execute();
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    public BackNavigationInfo startBackNavigation(RemoteCallback remoteCallback, BackAnimationAdapter backAnimationAdapter) {
        this.mAmInternal.enforceCallingPermission("android.permission.START_TASKS_FROM_RECENTS", "startBackNavigation()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return this.mBackNavigationController.startBackNavigation(remoteCallback, backAnimationAdapter);
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    public final boolean isActivityStartAllowedOnDisplay(int i, Intent intent, String str, int i2) {
        boolean zCanPlaceEntityOnDisplay;
        int callingUid = Binder.getCallingUid();
        int callingPid = Binder.getCallingPid();
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            ActivityInfo activityInfoResolveActivityInfoForIntent = resolveActivityInfoForIntent(intent, str, i2, callingUid, callingPid);
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    zCanPlaceEntityOnDisplay = this.mTaskSupervisor.canPlaceEntityOnDisplay(i, callingPid, callingUid, activityInfoResolveActivityInfoForIntent);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            return zCanPlaceEntityOnDisplay;
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    ActivityInfo resolveActivityInfoForIntent(Intent intent, String str, int i, int i2, int i3) {
        return this.mAmInternal.getActivityInfoForUser(this.mTaskSupervisor.resolveActivity(intent, str, 0, null, i, ActivityStarter.computeResolveFilterUid(i2, i2, ProcessList.INVALID_ADJ), i3), i);
    }

    public IActivityClientController getActivityClientController() {
        return this.mActivityClientController;
    }

    void applyUpdateLockStateLocked(final ActivityRecord activityRecord) {
        final boolean z = activityRecord != null && activityRecord.immersive;
        this.mH.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda23
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$applyUpdateLockStateLocked$0(z, activityRecord);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$applyUpdateLockStateLocked$0(boolean z, ActivityRecord activityRecord) {
        if (this.mUpdateLock.isHeld() != z) {
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_IMMERSIVE_enabled[0]) {
                ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_IMMERSIVE, 6075150529915862250L, 0, null, String.valueOf(z), String.valueOf(activityRecord));
            }
            if (z) {
                this.mUpdateLock.acquire();
            } else {
                this.mUpdateLock.release();
            }
        }
    }

    public boolean isTopActivityImmersive() {
        enforceNotIsolatedCaller("isTopActivityImmersive");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
                boolean z = false;
                if (topDisplayFocusedRootTask == null) {
                    return false;
                }
                ActivityRecord activityRecord = topDisplayFocusedRootTask.topRunningActivity();
                if (activityRecord != null && activityRecord.immersive) {
                    z = true;
                }
                return z;
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public int getFrontActivityScreenCompatMode() {
        enforceNotIsolatedCaller("getFrontActivityScreenCompatMode");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
                ActivityRecord activityRecord = topDisplayFocusedRootTask != null ? topDisplayFocusedRootTask.topRunningActivity() : null;
                if (activityRecord == null) {
                    return -3;
                }
                return this.mCompatModePackages.computeCompatModeLocked(activityRecord.info.applicationInfo);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void setFrontActivityScreenCompatMode(int i) {
        this.mAmInternal.enforceCallingPermission("android.permission.SET_SCREEN_COMPATIBILITY", "setFrontActivityScreenCompatMode");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
                ActivityRecord activityRecord = topDisplayFocusedRootTask != null ? topDisplayFocusedRootTask.topRunningActivity() : null;
                if (activityRecord == null) {
                    Slog.w("ActivityTaskManager", "setFrontActivityScreenCompatMode failed: no top activity");
                } else {
                    this.mCompatModePackages.setPackageScreenCompatModeLocked(activityRecord.info.applicationInfo, i);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public ActivityTaskManager.RootTaskInfo getFocusedRootTaskInfo() throws RemoteException {
        enforceTaskPermission("getFocusedRootTaskInfo()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
                    if (topDisplayFocusedRootTask != null) {
                        ActivityTaskManager.RootTaskInfo rootTaskInfo = this.mRootWindowContainer.getRootTaskInfo(topDisplayFocusedRootTask.mTaskId);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return rootTaskInfo;
                    }
                    WindowManagerService.resetPriorityAfterLockedSection();
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    return null;
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public void setFocusedRootTask(int i) {
        enforceTaskPermission("setFocusedRootTask()");
        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_FOCUS_enabled[0]) {
            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_FOCUS, -4356952232698761083L, 1, null, Long.valueOf(i));
        }
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Task rootTask = this.mRootWindowContainer.getRootTask(i);
                    if (rootTask == null) {
                        Slog.w("ActivityTaskManager", "setFocusedRootTask: No task with id=" + i);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return;
                    }
                    ActivityRecord activityRecord = rootTask.topRunningActivity();
                    if (activityRecord != null && activityRecord.moveFocusableActivityToTop("setFocusedRootTask")) {
                        this.mRootWindowContainer.resumeFocusedTasksTopActivities();
                    }
                    WindowManagerService.resetPriorityAfterLockedSection();
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public void setFocusedTask(int i) {
        enforceTaskPermission("setFocusedTask()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    setFocusedTask(i, null);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public void focusTopTask(int i) {
        enforceTaskPermission("focusTopTask()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    DisplayContent displayContent = this.mRootWindowContainer.getDisplayContent(i);
                    if (displayContent == null) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return;
                    }
                    Task task = displayContent.getTask(new Predicate() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda4
                        @Override // java.util.function.Predicate
                        public final boolean test(Object obj) {
                            return ActivityTaskManagerService.lambda$focusTopTask$1((Task) obj);
                        }
                    }, true);
                    if (task == null) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                    } else {
                        setFocusedTask(task.mTaskId, null);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                    }
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$focusTopTask$1(Task task) {
        return task.isLeafTask() && task.isTopActivityFocusable();
    }

    void setFocusedTask(int i, ActivityRecord activityRecord) {
        ActivityRecord activityRecord2;
        Transition transitionCreateTransition;
        TaskFragment taskFragment;
        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_FOCUS_enabled[0]) {
            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_FOCUS, 301842347780487555L, 1, null, Long.valueOf(i), String.valueOf(activityRecord));
        }
        Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 0);
        if (taskAnyTaskForId == null || (activityRecord2 = taskAnyTaskForId.topRunningActivityLocked()) == null) {
            return;
        }
        if ((activityRecord == null || activityRecord2 == activityRecord) && activityRecord2.isState(ActivityRecord.State.RESUMED) && activityRecord2 == this.mRootWindowContainer.getTopResumedActivity()) {
            setLastResumedActivityUncheckLocked(activityRecord2, "setFocusedTask-alreadyTop");
            return;
        }
        if (getTransitionController().isCollecting() || !getTransitionController().isShellTransitionsEnabled()) {
            transitionCreateTransition = null;
        } else {
            transitionCreateTransition = getTransitionController().createTransition(3);
        }
        if (transitionCreateTransition != null) {
            transitionCreateTransition.setReady(taskAnyTaskForId, true);
        }
        boolean zMoveFocusableActivityToTop = activityRecord2.moveFocusableActivityToTop("setFocusedTask");
        if (zMoveFocusableActivityToTop) {
            if (transitionCreateTransition != null) {
                getTransitionController().requestStartTransition(transitionCreateTransition, null, null, null);
            }
            this.mRootWindowContainer.resumeFocusedTasksTopActivities();
        } else if (activityRecord != null && activityRecord.isFocusable() && (taskFragment = activityRecord.getTaskFragment()) != null && taskFragment.isEmbedded()) {
            activityRecord.getDisplayContent().setFocusedApp(activityRecord);
            this.mWindowManager.updateFocusedWindowLocked(0, true);
        }
        if (transitionCreateTransition != null && !zMoveFocusableActivityToTop) {
            transitionCreateTransition.abort();
        }
    }

    public boolean removeTask(int i) {
        this.mAmInternal.enforceCallingPermission("android.permission.REMOVE_TASKS", "removeTask()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 1);
                    if (taskAnyTaskForId != null) {
                        if (taskAnyTaskForId.isLeafTask()) {
                            this.mTaskSupervisor.removeTask(taskAnyTaskForId, true, true, "remove-task");
                        } else {
                            this.mTaskSupervisor.removeRootTask(taskAnyTaskForId);
                        }
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return true;
                    }
                    Slog.w("ActivityTaskManager", "removeTask: No task remove with id=" + i);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return false;
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
    }

    public void removeAllVisibleRecentTasks() {
        this.mAmInternal.enforceCallingPermission("android.permission.REMOVE_TASKS", "removeAllVisibleRecentTasks()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    getRecentTasks().removeAllVisibleTasks(this.mAmInternal.getCurrentUserId());
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public Rect getTaskBounds(int i) {
        enforceTaskPermission("getTaskBounds()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        Rect rect = new Rect();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 1);
                    if (taskAnyTaskForId != null) {
                        if (taskAnyTaskForId.getParent() != null) {
                            rect.set(taskAnyTaskForId.getBounds());
                        } else if (taskAnyTaskForId.mLastNonFullscreenBounds != null) {
                            rect.set(taskAnyTaskForId.mLastNonFullscreenBounds);
                        }
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return rect;
                    }
                    Slog.w("ActivityTaskManager", "getTaskBounds: taskId=" + i + " not found");
                    WindowManagerService.resetPriorityAfterLockedSection();
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    return rect;
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public void setLocusId(LocusId locusId, IBinder iBinder) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                ActivityRecord activityRecordIsInRootTaskLocked = ActivityRecord.isInRootTaskLocked(iBinder);
                if (activityRecordIsInRootTaskLocked != null) {
                    activityRecordIsInRootTaskLocked.setLocusId(locusId);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    NeededUriGrants collectGrants(Intent intent, ActivityRecord activityRecord) {
        if (activityRecord != null) {
            return this.mUgmInternal.checkGrantUriPermissionFromIntent(intent, Binder.getCallingUid(), activityRecord.packageName, activityRecord.mUserId);
        }
        return null;
    }

    public void unhandledBack() {
        this.mAmInternal.enforceCallingPermission("android.permission.FORCE_BACK", "unhandledBack()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
                    if (topDisplayFocusedRootTask != null) {
                        topDisplayFocusedRootTask.unhandledBackLocked();
                    }
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public void moveTaskToFront(IApplicationThread iApplicationThread, String str, int i, int i2, Bundle bundle) {
        this.mAmInternal.enforceCallingPermission("android.permission.REORDER_TASKS", "moveTaskToFront()");
        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
            ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 7095858131234795548L, 1, null, Long.valueOf(i));
        }
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                moveTaskToFrontLocked(iApplicationThread, str, i, i2, SafeActivityOptions.fromBundle(bundle));
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    void moveTaskToFrontLocked(@Nullable IApplicationThread iApplicationThread, @Nullable String str, int i, int i2, SafeActivityOptions safeActivityOptions) {
        int callingPid = Binder.getCallingPid();
        int callingUid = Binder.getCallingUid();
        assertPackageMatchesCallingUid(str);
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        BackgroundActivityStartController.BalVerdict balVerdictCheckBackgroundActivityStart = this.mTaskSupervisor.getBackgroundActivityLaunchController().checkBackgroundActivityStart(callingUid, callingPid, str, -1, -1, iApplicationThread != null ? getProcessController(iApplicationThread) : null, null, BackgroundStartPrivileges.NONE, null, null, null);
        if (balVerdictCheckBackgroundActivityStart.blocks() && !isBackgroundActivityStartsEnabled()) {
            Slog.w("ActivityTaskManager", "moveTaskToFront blocked: " + balVerdictCheckBackgroundActivityStart);
            return;
        }
        try {
            Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i);
            if (taskAnyTaskForId == null) {
                if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                    ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, -4458288191054594222L, 1, null, Long.valueOf(i));
                }
                SafeActivityOptions.abort(safeActivityOptions);
            } else if (!getLockTaskController().isLockTaskModeViolation(taskAnyTaskForId)) {
                this.mTaskSupervisor.findTaskToMoveToFront(taskAnyTaskForId, i2, safeActivityOptions != null ? safeActivityOptions.getOptions(this.mTaskSupervisor) : null, "moveTaskToFront", false);
            } else {
                Slog.e("ActivityTaskManager", "moveTaskToFront: Attempt to violate Lock Task Mode");
                SafeActivityOptions.abort(safeActivityOptions);
            }
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    private boolean isSameApp(int i, @Nullable String str) {
        if (i != 0 && i != 1000) {
            return this.mPmInternal.isSameApp(str, i, UserHandle.getUserId(i));
        }
        return true;
    }

    void assertPackageMatchesCallingUid(@Nullable String str) {
        int callingUid = Binder.getCallingUid();
        if (isSameApp(callingUid, str)) {
            return;
        }
        String str2 = "Permission Denial: package=" + str + " does not belong to uid=" + callingUid;
        Slog.w("ActivityTaskManager", str2);
        throw new SecurityException(str2);
    }

    int getBalAppSwitchesState() {
        return this.mAppSwitchesState;
    }

    public void registerAnrController(android.app.AnrController anrController) {
        synchronized (this.mAnrController) {
            this.mAnrController.add(anrController);
        }
    }

    public void unregisterAnrController(android.app.AnrController anrController) {
        synchronized (this.mAnrController) {
            this.mAnrController.remove(anrController);
        }
    }

    @Nullable
    public android.app.AnrController getAnrController(ApplicationInfo applicationInfo) {
        ArrayList<android.app.AnrController> arrayList;
        android.app.AnrController anrController = null;
        if (applicationInfo == null || applicationInfo.packageName == null) {
            return null;
        }
        synchronized (this.mAnrController) {
            arrayList = new ArrayList(this.mAnrController);
        }
        String str = applicationInfo.packageName;
        int i = applicationInfo.uid;
        long j = 0;
        for (android.app.AnrController anrController2 : arrayList) {
            long anrDelayMillis = anrController2.getAnrDelayMillis(str, i);
            if (anrDelayMillis > 0 && anrDelayMillis > j) {
                anrController = anrController2;
                j = anrDelayMillis;
            }
        }
        return anrController;
    }

    public void setActivityController(IActivityController iActivityController, boolean z) {
        this.mAmInternal.enforceCallingPermission("android.permission.SET_ACTIVITY_WATCHER", "setActivityController()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mController = iActivityController;
                this.mControllerIsAMonkey = z;
                Watchdog.getInstance().setActivityController(iActivityController);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public boolean isControllerAMonkey() {
        boolean z;
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                z = this.mController != null && this.mControllerIsAMonkey;
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return z;
    }

    public List<ActivityManager.RunningTaskInfo> getTasks(int i) {
        return getTasks(i, false, false, -1);
    }

    public List<ActivityManager.RunningTaskInfo> getTasks(int i, boolean z, boolean z2) {
        return getTasks(i, z, z2, -1);
    }

    public List<ActivityManager.RunningTaskInfo> getTasks(int i, boolean z, boolean z2, int i2) {
        int callingUid = Binder.getCallingUid();
        int callingPid = Binder.getCallingPid();
        int i3 = (z ? 1 : 0) | (z2 ? 8 : 0) | (isCrossUserAllowed(callingPid, callingUid) ? 4 : 0);
        int[] profileIds = getUserManager().getProfileIds(UserHandle.getUserId(callingUid), true);
        ArraySet<Integer> arraySet = new ArraySet<>();
        for (int i4 : profileIds) {
            arraySet.add(Integer.valueOf(i4));
        }
        ArrayList arrayList = new ArrayList();
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mRootWindowContainer.getRunningTasks(i, arrayList, i3 | (isGetTasksAllowed("getTasks", callingPid, callingUid) ? 2 : 0), callingUid, arraySet, i2);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return arrayList;
    }

    public void moveTaskToRootTask(int i, int i2, boolean z) {
        enforceTaskPermission("moveTaskToRootTask()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i);
                    if (taskAnyTaskForId == null) {
                        Slog.w("ActivityTaskManager", "moveTaskToRootTask: No task for id=" + i);
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return;
                    }
                    if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                        ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, -1136891560663761442L, 53, null, Long.valueOf(i), Long.valueOf(i2), Boolean.valueOf(z));
                    }
                    Task rootTask = this.mRootWindowContainer.getRootTask(i2);
                    if (rootTask == null) {
                        throw new IllegalStateException("moveTaskToRootTask: No rootTask for rootTaskId=" + i2);
                    }
                    if (rootTask.isActivityTypeStandardOrUndefined()) {
                        taskAnyTaskForId.reparent(rootTask, z, 1, true, false, "moveTaskToRootTask");
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        WindowManagerService.resetPriorityAfterLockedSection();
                    } else {
                        throw new IllegalArgumentException("moveTaskToRootTask: Attempt to move task " + i + " to rootTask " + i2);
                    }
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
    }

    public void removeRootTasksInWindowingModes(int[] iArr) {
        enforceTaskPermission("removeRootTasksInWindowingModes()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    this.mRootWindowContainer.removeRootTasksInWindowingModes(iArr);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public void removeRootTasksWithActivityTypes(int[] iArr) {
        enforceTaskPermission("removeRootTasksWithActivityTypes()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    this.mRootWindowContainer.removeRootTasksWithActivityTypes(iArr);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public ParceledListSlice<ActivityManager.RecentTaskInfo> getRecentTasks(int i, int i2, int i3) {
        ParceledListSlice<ActivityManager.RecentTaskInfo> recentTasks;
        int callingUid = Binder.getCallingUid();
        int iHandleIncomingUser = handleIncomingUser(Binder.getCallingPid(), callingUid, i3, "getRecentTasks");
        boolean zIsGetTasksAllowed = isGetTasksAllowed("getRecentTasks", Binder.getCallingPid(), callingUid);
        if (!this.mAmInternal.isUserRunning(iHandleIncomingUser, 4)) {
            Slog.i("ActivityTaskManager", "User " + iHandleIncomingUser + " is locked. Cannot load recents");
            return ParceledListSlice.emptyList();
        }
        this.mRecentTasks.loadRecentTasksIfNeeded(iHandleIncomingUser);
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                recentTasks = this.mRecentTasks.getRecentTasks(i, i2, zIsGetTasksAllowed, iHandleIncomingUser, callingUid);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return recentTasks;
    }

    public List<ActivityTaskManager.RootTaskInfo> getAllRootTaskInfos() {
        ArrayList<ActivityTaskManager.RootTaskInfo> allRootTaskInfos;
        enforceTaskPermission("getAllRootTaskInfos()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    allRootTaskInfos = this.mRootWindowContainer.getAllRootTaskInfos(-1);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            return allRootTaskInfos;
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public ActivityTaskManager.RootTaskInfo getRootTaskInfo(int i, int i2) {
        ActivityTaskManager.RootTaskInfo rootTaskInfo;
        enforceTaskPermission("getRootTaskInfo()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    rootTaskInfo = this.mRootWindowContainer.getRootTaskInfo(i, i2);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            return rootTaskInfo;
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public List<ActivityTaskManager.RootTaskInfo> getAllRootTaskInfosOnDisplay(int i) {
        ArrayList<ActivityTaskManager.RootTaskInfo> allRootTaskInfos;
        enforceTaskPermission("getAllRootTaskInfosOnDisplay()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    allRootTaskInfos = this.mRootWindowContainer.getAllRootTaskInfos(i);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            return allRootTaskInfos;
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public ActivityTaskManager.RootTaskInfo getRootTaskInfoOnDisplay(int i, int i2, int i3) {
        ActivityTaskManager.RootTaskInfo rootTaskInfo;
        enforceTaskPermission("getRootTaskInfoOnDisplay()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    rootTaskInfo = this.mRootWindowContainer.getRootTaskInfo(i, i2, i3);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            return rootTaskInfo;
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public void cancelRecentsAnimation(boolean z) {
        int i;
        enforceTaskPermission("cancelRecentsAnimation()");
        long callingUid = Binder.getCallingUid();
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    WindowManagerService windowManagerService = this.mWindowManager;
                    if (z) {
                        i = 2;
                    } else {
                        i = 0;
                    }
                    windowManagerService.cancelRecentsAnimation(i, "cancelRecentsAnimation/uid=" + callingUid);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public void startSystemLockTaskMode(int i) {
        enforceTaskPermission("startSystemLockTaskMode");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 0);
                    if (taskAnyTaskForId == null) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                    } else {
                        taskAnyTaskForId.getRootTask().moveToFront("startSystemLockTaskMode");
                        startLockTaskMode(taskAnyTaskForId, true);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                    }
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public void stopSystemLockTaskMode() throws RemoteException {
        enforceTaskPermission("stopSystemLockTaskMode");
        stopLockTaskModeInternal(null, true);
    }

    void startLockTaskMode(@Nullable Task task, boolean z) {
        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_LOCKTASK_enabled[3]) {
            ProtoLogImpl_55917890.w(ProtoLogGroup.WM_DEBUG_LOCKTASK, 6954122272402912822L, 0, null, String.valueOf(task));
        }
        if (task == null || task.mLockTaskAuth == 0) {
            return;
        }
        Task topDisplayFocusedRootTask = this.mRootWindowContainer.getTopDisplayFocusedRootTask();
        if (topDisplayFocusedRootTask == null || task != topDisplayFocusedRootTask.getTopMostTask()) {
            throw new IllegalArgumentException("Invalid task, not in foreground");
        }
        int callingUid = Binder.getCallingUid();
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            getLockTaskController().startLockTaskMode(task, z, callingUid);
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    void stopLockTaskModeInternal(@Nullable IBinder iBinder, boolean z) {
        Task task;
        int callingUid = Binder.getCallingUid();
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                if (iBinder == null) {
                    task = null;
                } else {
                    try {
                        ActivityRecord activityRecordForTokenLocked = ActivityRecord.forTokenLocked(iBinder);
                        if (activityRecordForTokenLocked != null) {
                            task = activityRecordForTokenLocked.getTask();
                        } else {
                            WindowManagerService.resetPriorityAfterLockedSection();
                            Binder.restoreCallingIdentity(jClearCallingIdentity);
                            return;
                        }
                    } catch (Throwable th) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        throw th;
                    }
                }
                getLockTaskController().stopLockTaskMode(task, z, callingUid);
                WindowManagerService.resetPriorityAfterLockedSection();
                TelecomManager telecomManager = (TelecomManager) this.mContext.getSystemService("telecom");
                if (telecomManager != null) {
                    telecomManager.showInCallScreen(false);
                }
                Binder.restoreCallingIdentity(jClearCallingIdentity);
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public void updateLockTaskPackages(int i, String[] strArr) {
        int callingUid = Binder.getCallingUid();
        if (callingUid != 0 && callingUid != 1000) {
            this.mAmInternal.enforceCallingPermission("android.permission.UPDATE_LOCK_TASK_PACKAGES", "updateLockTaskPackages()");
        }
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ProtoLogImpl_55917890.Cache.WM_DEBUG_LOCKTASK_enabled[3]) {
                        ProtoLogImpl_55917890.w(ProtoLogGroup.WM_DEBUG_LOCKTASK, -829638795650515884L, 1, null, Long.valueOf(i), String.valueOf(Arrays.toString(strArr)));
                    }
                    getLockTaskController().updateLockTaskPackages(i, strArr);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public boolean isInLockTaskMode() {
        return getLockTaskModeState() != 0;
    }

    public int getLockTaskModeState() {
        return getLockTaskController().getLockTaskModeState();
    }

    public List<IBinder> getAppTasks(String str) {
        assertPackageMatchesCallingUid(str);
        return getAppTasks(str, Binder.getCallingUid());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public List<IBinder> getAppTasks(String str, int i) {
        ArrayList<IBinder> appTasksList;
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    appTasksList = this.mRecentTasks.getAppTasksList(i, str);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            return appTasksList;
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public void finishVoiceTask(IVoiceInteractionSession iVoiceInteractionSession) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    this.mRootWindowContainer.finishVoiceTask(iVoiceInteractionSession);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public void reportAssistContextExtras(IBinder iBinder, Bundle bundle, AssistStructure assistStructure, AssistContent assistContent, Uri uri) {
        Bundle bundle2;
        PendingAssistExtras pendingAssistExtras = (PendingAssistExtras) iBinder;
        synchronized (pendingAssistExtras) {
            try {
                pendingAssistExtras.result = bundle;
                pendingAssistExtras.structure = assistStructure;
                pendingAssistExtras.content = assistContent;
                if (uri != null) {
                    pendingAssistExtras.extras.putParcelable("android.intent.extra.REFERRER", uri);
                }
                if (pendingAssistExtras.activity.isAttached()) {
                    if (assistStructure != null) {
                        assistStructure.setTaskId(pendingAssistExtras.activity.getTask().mTaskId);
                        assistStructure.setActivityComponent(pendingAssistExtras.activity.mActivityComponent);
                        assistStructure.setHomeActivity(pendingAssistExtras.isHome);
                    }
                    pendingAssistExtras.haveResult = true;
                    pendingAssistExtras.notifyAll();
                    if (pendingAssistExtras.intent == null && pendingAssistExtras.receiver == null) {
                        return;
                    }
                    WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
                    WindowManagerService.boostPriorityForLockedSection();
                    synchronized (windowManagerGlobalLock) {
                        try {
                            buildAssistBundleLocked(pendingAssistExtras, bundle);
                            boolean zRemove = this.mPendingAssistExtras.remove(pendingAssistExtras);
                            this.mUiHandler.removeCallbacks(pendingAssistExtras);
                            if (!zRemove) {
                                WindowManagerService.resetPriorityAfterLockedSection();
                                return;
                            }
                            IAssistDataReceiver iAssistDataReceiver = pendingAssistExtras.receiver;
                            if (iAssistDataReceiver == null) {
                                bundle2 = null;
                            } else {
                                bundle2 = new Bundle();
                                bundle2.putInt(ActivityTaskManagerInternal.ASSIST_TASK_ID, pendingAssistExtras.activity.getTask().mTaskId);
                                bundle2.putBinder(ActivityTaskManagerInternal.ASSIST_ACTIVITY_ID, pendingAssistExtras.activity.assistToken);
                                bundle2.putBundle("data", pendingAssistExtras.extras);
                                bundle2.putParcelable(ActivityTaskManagerInternal.ASSIST_KEY_STRUCTURE, pendingAssistExtras.structure);
                                bundle2.putParcelable(ActivityTaskManagerInternal.ASSIST_KEY_CONTENT, pendingAssistExtras.content);
                                bundle2.putBundle(ActivityTaskManagerInternal.ASSIST_KEY_RECEIVER_EXTRAS, pendingAssistExtras.receiverExtras);
                            }
                            WindowManagerService.resetPriorityAfterLockedSection();
                            if (iAssistDataReceiver != null) {
                                try {
                                    iAssistDataReceiver.onHandleAssistData(bundle2);
                                    return;
                                } catch (RemoteException e) {
                                    return;
                                }
                            }
                            long jClearCallingIdentity = Binder.clearCallingIdentity();
                            try {
                                pendingAssistExtras.intent.replaceExtras(pendingAssistExtras.extras);
                                pendingAssistExtras.intent.setFlags(872415232);
                                this.mInternal.closeSystemDialogs(PhoneWindowManager.SYSTEM_DIALOG_REASON_ASSIST);
                                try {
                                    this.mContext.startActivityAsUser(pendingAssistExtras.intent, new UserHandle(pendingAssistExtras.userHandle));
                                } catch (ActivityNotFoundException e2) {
                                    Slog.w("ActivityTaskManager", "No activity to handle assist action.", e2);
                                }
                                Binder.restoreCallingIdentity(jClearCallingIdentity);
                            } catch (Throwable th) {
                                Binder.restoreCallingIdentity(jClearCallingIdentity);
                                throw th;
                            }
                        } catch (Throwable th2) {
                            WindowManagerService.resetPriorityAfterLockedSection();
                            throw th2;
                        }
                    }
                }
            } catch (Throwable th3) {
                throw th3;
            }
        }
    }

    public int addAppTask(IBinder iBinder, Intent intent, ActivityManager.TaskDescription taskDescription, Bitmap bitmap) throws RemoteException {
        int callingUid = Binder.getCallingUid();
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityRecord activityRecordIsInRootTaskLocked = ActivityRecord.isInRootTaskLocked(iBinder);
                    if (activityRecordIsInRootTaskLocked == null) {
                        throw new IllegalArgumentException("Activity does not exist; token=" + iBinder);
                    }
                    ComponentName component = intent.getComponent();
                    if (component == null) {
                        throw new IllegalArgumentException("Intent " + intent + " must specify explicit component");
                    }
                    if (bitmap.getWidth() != this.mThumbnailWidth || bitmap.getHeight() != this.mThumbnailHeight) {
                        throw new IllegalArgumentException("Bad thumbnail size: got " + bitmap.getWidth() + "x" + bitmap.getHeight() + ", require " + this.mThumbnailWidth + "x" + this.mThumbnailHeight);
                    }
                    if (intent.getSelector() != null) {
                        intent.setSelector(null);
                    }
                    if (intent.getSourceBounds() != null) {
                        intent.setSourceBounds(null);
                    }
                    if ((intent.getFlags() & 524288) != 0 && (intent.getFlags() & 8192) == 0) {
                        intent.addFlags(8192);
                    }
                    ActivityInfo activityInfo = AppGlobals.getPackageManager().getActivityInfo(component, 1024L, UserHandle.getUserId(callingUid));
                    if (activityInfo == null || activityInfo.applicationInfo.uid != callingUid) {
                        StringBuilder sb = new StringBuilder();
                        sb.append("Can't add task for another application: target uid=");
                        sb.append(activityInfo == null ? -1 : activityInfo.applicationInfo.uid);
                        sb.append(", calling uid=");
                        sb.append(callingUid);
                        Slog.e("ActivityTaskManager", sb.toString());
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return -1;
                    }
                    Task rootTask = activityRecordIsInRootTaskLocked.getRootTask();
                    Task taskBuild = new Task.Builder(this).setWindowingMode(rootTask.getWindowingMode()).setActivityType(rootTask.getActivityType()).setActivityInfo(activityInfo).setIntent(intent).setTaskId(rootTask.getDisplayArea().getNextRootTaskId()).build();
                    if (!this.mRecentTasks.addToBottom(taskBuild)) {
                        rootTask.removeChild(taskBuild, "addAppTask");
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return -1;
                    }
                    taskBuild.getTaskDescription().copyFrom(taskDescription);
                    int i = taskBuild.mTaskId;
                    WindowManagerService.resetPriorityAfterLockedSection();
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    return i;
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public Point getAppTaskThumbnailSize() {
        Point point;
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                point = new Point(this.mThumbnailWidth, this.mThumbnailHeight);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return point;
    }

    public void setTaskResizeable(int i, int i2) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 1);
                if (taskAnyTaskForId == null) {
                    Slog.w("ActivityTaskManager", "setTaskResizeable: taskId=" + i + " not found");
                    return;
                }
                taskAnyTaskForId.setResizeMode(i2);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void resizeTask(int i, final Rect rect, final int i2) {
        enforceTaskPermission("resizeTask()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    final Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 0);
                    if (taskAnyTaskForId == null) {
                        Slog.w("ActivityTaskManager", "resizeTask: taskId=" + i + " not found");
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return;
                    }
                    if (!taskAnyTaskForId.getWindowConfiguration().canResizeTask()) {
                        Slog.w("ActivityTaskManager", "resizeTask not allowed on task=" + taskAnyTaskForId);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return;
                    }
                    final boolean z = (i2 & 1) != 0;
                    if (!getTransitionController().isShellTransitionsEnabled()) {
                        taskAnyTaskForId.resize(rect, i2, z);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                    } else {
                        final Transition transition = new Transition(6, 0, getTransitionController(), this.mWindowManager.mSyncEngine);
                        getTransitionController().startCollectOrQueue(transition, new TransitionController.OnStartCollect() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda5
                            @Override // com.android.server.wm.TransitionController.OnStartCollect
                            public final void onCollectStarted(boolean z2) {
                                this.f$0.lambda$resizeTask$2(taskAnyTaskForId, transition, rect, i2, z, z2);
                            }
                        });
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                    }
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$resizeTask$2(Task task, Transition transition, Rect rect, int i, boolean z, boolean z2) {
        if (z2 && !task.getWindowConfiguration().canResizeTask()) {
            Slog.w("ActivityTaskManager", "resizeTask not allowed on task=" + task);
            transition.abort();
            return;
        }
        getTransitionController().requestStartTransition(transition, task, null, null);
        getTransitionController().collect(task);
        task.resize(rect, i, z);
        transition.setReady(task, true);
    }

    public void releaseSomeActivities(IApplicationThread iApplicationThread) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    getProcessController(iApplicationThread).releaseSomeActivities("low-mem");
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public void setLockScreenShown(final boolean z, final boolean z2) {
        if (checkCallingPermission("android.permission.DEVICE_POWER") != 0) {
            throw new SecurityException("Requires permission android.permission.DEVICE_POWER");
        }
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                if (this.mKeyguardShown != z) {
                    this.mKeyguardShown = z;
                    this.mH.sendMessage(PooledLambda.obtainMessage(new BiConsumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda0
                        @Override // java.util.function.BiConsumer
                        public final void accept(Object obj, Object obj2) {
                            ((ActivityManagerInternal) obj).reportCurKeyguardUsageEvent(((Boolean) obj2).booleanValue());
                        }
                    }, this.mAmInternal, Boolean.valueOf(z)));
                }
                if ((this.mDemoteTopAppReasons & 1) != 0) {
                    this.mDemoteTopAppReasons &= -2;
                    if (this.mTopApp != null) {
                        this.mTopApp.scheduleUpdateOomAdj();
                    }
                }
                try {
                    Trace.traceBegin(32L, "setLockScreenShown");
                    this.mRootWindowContainer.forAllDisplays(new Consumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda1
                        @Override // java.util.function.Consumer
                        public final void accept(Object obj) {
                            this.f$0.lambda$setLockScreenShown$3(z, z2, (DisplayContent) obj);
                        }
                    });
                    maybeHideLockedProfileActivityLocked();
                    Trace.traceEnd(32L);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Trace.traceEnd(32L);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
        this.mH.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda2
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$setLockScreenShown$4(z);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setLockScreenShown$3(boolean z, boolean z2, DisplayContent displayContent) {
        this.mKeyguardController.setKeyguardShown(displayContent.getDisplayId(), z, z2);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setLockScreenShown$4(boolean z) {
        for (int size = this.mScreenObservers.size() - 1; size >= 0; size--) {
            this.mScreenObservers.get(size).onKeyguardStateChanged(z);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    @GuardedBy({"mGlobalLock"})
    public void maybeHideLockedProfileActivityLocked() {
        UserInfo userInfo;
        if (this.mKeyguardController.isKeyguardLocked(0) && this.mLastResumedActivity != null && (userInfo = getUserManager().getUserInfo(this.mLastResumedActivity.mUserId)) != null && userInfo.isManagedProfile() && this.mAmInternal.shouldConfirmCredentials(this.mLastResumedActivity.mUserId)) {
            this.mInternal.startHomeActivity(this.mAmInternal.getCurrentUserId(), "maybeHideLockedProfileActivityLocked");
        }
    }

    public void onScreenAwakeChanged(final boolean z) {
        WindowProcessController process;
        this.mH.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda6
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$onScreenAwakeChanged$5(z);
            }
        });
        if (z) {
            return;
        }
        synchronized (this.mGlobalLockWithoutBoost) {
            try {
                this.mDemoteTopAppReasons &= -2;
                WindowState notificationShade = this.mRootWindowContainer.getDefaultDisplay().getDisplayPolicy().getNotificationShade();
                process = notificationShade != null ? notificationShade.getProcess() : null;
            } catch (Throwable th) {
                throw th;
            }
        }
        setProcessAnimatingWhileDozing(process);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$onScreenAwakeChanged$5(boolean z) {
        for (int size = this.mScreenObservers.size() - 1; size >= 0; size--) {
            this.mScreenObservers.get(size).onAwakeStateChanged(z);
        }
    }

    void setProcessAnimatingWhileDozing(WindowProcessController windowProcessController) {
        if (windowProcessController == null) {
            return;
        }
        windowProcessController.setRunningAnimationUnsafe();
        this.mH.sendMessage(this.mH.obtainMessage(5, windowProcessController));
        this.mH.removeMessages(6, windowProcessController);
        this.mH.sendMessageDelayed(this.mH.obtainMessage(6, windowProcessController), DOZE_ANIMATING_STATE_RETAIN_TIME_MS);
        Trace.instant(32L, "requestWakefulnessAnimating");
    }

    public Bitmap getTaskDescriptionIcon(final String str, int i) {
        int callingUid = Binder.getCallingUid();
        int iHandleIncomingUser = handleIncomingUser(Binder.getCallingPid(), callingUid, i, "getTaskDescriptionIcon");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                ActivityRecord activity = this.mRootWindowContainer.getActivity(new Predicate() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda11
                    @Override // java.util.function.Predicate
                    public final boolean test(Object obj) {
                        return ActivityTaskManagerService.lambda$getTaskDescriptionIcon$6(str, (ActivityRecord) obj);
                    }
                });
                if (activity == null || activity.getUid() != callingUid) {
                    try {
                        enforceActivityTaskPermission("getTaskDescriptionIcon");
                    } catch (SecurityException e) {
                        Slog.w("ActivityTaskManager", "getTaskDescriptionIcon(): request (callingUid=" + callingUid + ", filePath=" + str + ", user=" + iHandleIncomingUser + ") doesn't match any activity");
                        throw e;
                    }
                }
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
        if (!new File(TaskPersister.getUserImagesDir(iHandleIncomingUser), new File(str).getName()).getPath().equals(str) || !str.contains("_activity_icon_")) {
            throw new IllegalArgumentException("Bad file path: " + str + " passed for userId " + iHandleIncomingUser);
        }
        return this.mRecentTasks.getTaskDescriptionIcon(str);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$getTaskDescriptionIcon$6(String str, ActivityRecord activityRecord) {
        if (activityRecord.taskDescription == null || activityRecord.taskDescription.getIconFilename() == null) {
            return false;
        }
        return activityRecord.taskDescription.getIconFilename().equals(str);
    }

    public void moveRootTaskToDisplay(int i, int i2) {
        this.mAmInternal.enforceCallingPermission("android.permission.INTERNAL_SYSTEM_WINDOW", "moveRootTaskToDisplay()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                        ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, 893763316922465955L, 5, null, Long.valueOf(i), Long.valueOf(i2));
                    }
                    this.mRootWindowContainer.moveRootTaskToDisplay(i, i2, true);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public void registerTaskStackListener(ITaskStackListener iTaskStackListener) {
        enforceTaskPermission("registerTaskStackListener()");
        this.mTaskChangeNotificationController.registerTaskStackListener(iTaskStackListener);
    }

    public void unregisterTaskStackListener(ITaskStackListener iTaskStackListener) {
        enforceTaskPermission("unregisterTaskStackListener()");
        this.mTaskChangeNotificationController.unregisterTaskStackListener(iTaskStackListener);
    }

    public boolean requestAssistContextExtras(int i, IAssistDataReceiver iAssistDataReceiver, Bundle bundle, IBinder iBinder, boolean z, boolean z2) {
        return enqueueAssistContext(i, null, null, iAssistDataReceiver, bundle, iBinder, z, z2, UserHandle.getCallingUserId(), null, DOZE_ANIMATING_STATE_RETAIN_TIME_MS, 0) != null;
    }

    public boolean requestAssistDataForTask(IAssistDataReceiver iAssistDataReceiver, int i, String str, @Nullable String str2) {
        this.mAmInternal.enforceCallingPermission("android.permission.GET_TOP_ACTIVITY_INFO", "requestAssistDataForTask()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            ActivityTaskManagerInternal.ActivityTokens attachedNonFinishingActivityForTask = this.mInternal.getAttachedNonFinishingActivityForTask(i, null);
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            if (attachedNonFinishingActivityForTask == null) {
                Log.e("ActivityTaskManager", "Could not find activity for task " + i);
                return false;
            }
            AssistDataRequester assistDataRequester = new AssistDataRequester(this.mContext, this.mWindowManager, getAppOpsManager(), new AssistDataReceiverProxy(iAssistDataReceiver, str), new Object(), 49, -1);
            ArrayList arrayList = new ArrayList();
            arrayList.add(attachedNonFinishingActivityForTask.getActivityToken());
            assistDataRequester.requestAssistData(arrayList, true, false, false, true, false, true, Binder.getCallingUid(), str, str2);
            return true;
        } catch (Throwable th) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th;
        }
    }

    public boolean requestAutofillData(IAssistDataReceiver iAssistDataReceiver, Bundle bundle, IBinder iBinder, int i) {
        return enqueueAssistContext(2, null, null, iAssistDataReceiver, bundle, iBinder, true, true, UserHandle.getCallingUserId(), null, DOZE_ANIMATING_STATE_RETAIN_TIME_MS, i) != null;
    }

    public Bundle getAssistContextExtras(int i) {
        PendingAssistExtras pendingAssistExtrasEnqueueAssistContext = enqueueAssistContext(i, null, null, null, null, null, true, true, UserHandle.getCallingUserId(), null, 500L, 0);
        if (pendingAssistExtrasEnqueueAssistContext == null) {
            return null;
        }
        synchronized (pendingAssistExtrasEnqueueAssistContext) {
            while (!pendingAssistExtrasEnqueueAssistContext.haveResult) {
                try {
                    pendingAssistExtrasEnqueueAssistContext.wait();
                } catch (InterruptedException e) {
                }
            }
        }
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                buildAssistBundleLocked(pendingAssistExtrasEnqueueAssistContext, pendingAssistExtrasEnqueueAssistContext.result);
                this.mPendingAssistExtras.remove(pendingAssistExtrasEnqueueAssistContext);
                this.mUiHandler.removeCallbacks(pendingAssistExtrasEnqueueAssistContext);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return pendingAssistExtrasEnqueueAssistContext.extras;
    }

    private static int checkCallingPermission(String str) {
        return checkPermission(str, Binder.getCallingPid(), Binder.getCallingUid());
    }

    boolean checkCanCloseSystemDialogs(int i, int i2, @Nullable String str) {
        WindowProcessController process;
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                process = this.mProcessMap.getProcess(i);
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
        if (str == null && process != null) {
            str = process.mInfo.packageName;
        }
        String str2 = "(pid=" + i + ", uid=" + i2 + ")";
        if (str != null) {
            str2 = str + " " + str2;
        }
        if (canCloseSystemDialogs(i, i2)) {
            return true;
        }
        if (CompatChanges.isChangeEnabled(174664365L, i2)) {
            throw new SecurityException("Permission Denial: android.intent.action.CLOSE_SYSTEM_DIALOGS broadcast from " + str2 + " requires android.permission.BROADCAST_CLOSE_SYSTEM_DIALOGS.");
        }
        if (CompatChanges.isChangeEnabled(174664120L, i2)) {
            Slog.e("ActivityTaskManager", "Permission Denial: android.intent.action.CLOSE_SYSTEM_DIALOGS broadcast from " + str2 + " requires android.permission.BROADCAST_CLOSE_SYSTEM_DIALOGS, dropping broadcast.");
            return false;
        }
        Slog.w("ActivityTaskManager", "android.intent.action.CLOSE_SYSTEM_DIALOGS broadcast from " + str2 + " will require android.permission.BROADCAST_CLOSE_SYSTEM_DIALOGS in future builds.");
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean canCloseSystemDialogs(int i, int i2) {
        if (checkPermission("android.permission.BROADCAST_CLOSE_SYSTEM_DIALOGS", i, i2) == 0) {
            return true;
        }
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                ArraySet<WindowProcessController> processes = this.mProcessMap.getProcesses(i2);
                if (processes != null) {
                    int size = processes.size();
                    for (int i3 = 0; i3 < size; i3++) {
                        WindowProcessController windowProcessControllerValueAt = processes.valueAt(i3);
                        int instrumentationSourceUid = windowProcessControllerValueAt.getInstrumentationSourceUid();
                        if (windowProcessControllerValueAt.isInstrumenting() && instrumentationSourceUid != -1 && checkPermission("android.permission.BROADCAST_CLOSE_SYSTEM_DIALOGS", -1, instrumentationSourceUid) == 0) {
                            WindowManagerService.resetPriorityAfterLockedSection();
                            return true;
                        }
                        if (windowProcessControllerValueAt.canCloseSystemDialogsByToken()) {
                            WindowManagerService.resetPriorityAfterLockedSection();
                            return true;
                        }
                    }
                }
                if (!CompatChanges.isChangeEnabled(174664365L, i2)) {
                    if (this.mRootWindowContainer.hasVisibleWindowAboveButDoesNotOwnNotificationShade(i2)) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return true;
                    }
                    if (ArrayUtils.contains(this.mAccessibilityServiceUids, i2)) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return true;
                    }
                }
                WindowManagerService.resetPriorityAfterLockedSection();
                return false;
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
    }

    void enforceActivityTaskPermission(String str) {
        enforceTaskPermission(str);
    }

    static void enforceTaskPermission(String str) {
        if (checkCallingPermission("android.permission.MANAGE_ACTIVITY_TASKS") == 0) {
            return;
        }
        if (checkCallingPermission("android.permission.MANAGE_ACTIVITY_STACKS") == 0) {
            Slog.w("ActivityTaskManager", "MANAGE_ACTIVITY_STACKS is deprecated, please use alternative permission: MANAGE_ACTIVITY_TASKS");
            return;
        }
        String str2 = "Permission Denial: " + str + " from pid=" + Binder.getCallingPid() + ", uid=" + Binder.getCallingUid() + " requires android.permission.MANAGE_ACTIVITY_TASKS";
        Slog.w("ActivityTaskManager", str2);
        throw new SecurityException(str2);
    }

    static int checkPermission(String str, int i, int i2) {
        if (str == null) {
            return -1;
        }
        return checkComponentPermission(str, i, i2, -1, true);
    }

    public static int checkComponentPermission(String str, int i, int i2, int i3, boolean z) {
        return ActivityManagerService.checkComponentPermission(str, i, i2, i3, z);
    }

    boolean isCallerRecents(int i) {
        return this.mRecentTasks.isCallerRecents(i);
    }

    boolean isGetTasksAllowed(String str, int i, int i2) {
        boolean z = true;
        if (isCallerRecents(i2)) {
            return true;
        }
        boolean z2 = checkPermission("android.permission.REAL_GET_TASKS", i, i2) == 0;
        if (!z2) {
            if (checkPermission("android.permission.GET_TASKS", i, i2) == 0) {
                try {
                    if (!AppGlobals.getPackageManager().isUidPrivileged(i2)) {
                        z = z2;
                    } else {
                        try {
                            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[3]) {
                                ProtoLogImpl_55917890.w(ProtoLogGroup.WM_DEBUG_TASKS, 8392804603924461448L, 4, null, String.valueOf(str), Long.valueOf(i2));
                            }
                        } catch (RemoteException e) {
                            z2 = z;
                        }
                    }
                    z2 = z;
                } catch (RemoteException e2) {
                    z = z2;
                }
            }
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[3]) {
                ProtoLogImpl_55917890.w(ProtoLogGroup.WM_DEBUG_TASKS, 4303745325174700522L, 4, null, String.valueOf(str), Long.valueOf(i2));
            }
        }
        return z2;
    }

    boolean isCrossUserAllowed(int i, int i2) {
        return checkPermission("android.permission.INTERACT_ACROSS_USERS", i, i2) == 0 || checkPermission("android.permission.INTERACT_ACROSS_USERS_FULL", i, i2) == 0;
    }

    private PendingAssistExtras enqueueAssistContext(int i, Intent intent, String str, IAssistDataReceiver iAssistDataReceiver, Bundle bundle, IBinder iBinder, boolean z, boolean z2, int i2, Bundle bundle2, long j, int i3) {
        ActivityRecord activityRecord;
        ActivityRecord activityRecordForTokenLocked;
        this.mAmInternal.enforceCallingPermission("android.permission.GET_TOP_ACTIVITY_INFO", "enqueueAssistContext()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
                ActivityRecord topNonFinishingActivity = topDisplayFocusedRootTask != null ? topDisplayFocusedRootTask.getTopNonFinishingActivity() : null;
                if (topNonFinishingActivity == null) {
                    Slog.w("ActivityTaskManager", "getAssistContextExtras failed: no top activity");
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return null;
                }
                if (!topNonFinishingActivity.attachedToProcess()) {
                    Slog.w("ActivityTaskManager", "getAssistContextExtras failed: no process for " + topNonFinishingActivity);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return null;
                }
                if (z) {
                    if (iBinder != null && topNonFinishingActivity != (activityRecordForTokenLocked = ActivityRecord.forTokenLocked(iBinder))) {
                        Slog.w("ActivityTaskManager", "enqueueAssistContext failed: caller " + activityRecordForTokenLocked + " is not current top " + topNonFinishingActivity);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return null;
                    }
                    activityRecord = topNonFinishingActivity;
                } else {
                    ActivityRecord activityRecordForTokenLocked2 = ActivityRecord.forTokenLocked(iBinder);
                    if (activityRecordForTokenLocked2 == null) {
                        Slog.w("ActivityTaskManager", "enqueueAssistContext failed: activity for token=" + iBinder + " couldn't be found");
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return null;
                    }
                    if (activityRecordForTokenLocked2.attachedToProcess()) {
                        activityRecord = activityRecordForTokenLocked2;
                    } else {
                        Slog.w("ActivityTaskManager", "enqueueAssistContext failed: no process for " + activityRecordForTokenLocked2);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return null;
                    }
                }
                Bundle bundle3 = new Bundle();
                if (bundle2 != null) {
                    bundle3.putAll(bundle2);
                }
                bundle3.putString("android.intent.extra.ASSIST_PACKAGE", activityRecord.packageName);
                bundle3.putInt("android.intent.extra.ASSIST_UID", activityRecord.app.mUid);
                PendingAssistExtras pendingAssistExtras = new PendingAssistExtras(activityRecord, bundle3, intent, str, iAssistDataReceiver, bundle, i2);
                pendingAssistExtras.isHome = activityRecord.isActivityTypeHome();
                if (z2) {
                    this.mViSessionId++;
                }
                try {
                    activityRecord.app.getThread().requestAssistContextExtras(activityRecord.token, pendingAssistExtras, i, this.mViSessionId, i3);
                    this.mPendingAssistExtras.add(pendingAssistExtras);
                    this.mUiHandler.postDelayed(pendingAssistExtras, j);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return pendingAssistExtras;
                } catch (RemoteException e) {
                    Slog.w("ActivityTaskManager", "getAssistContextExtras failed: crash calling " + activityRecord);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return null;
                }
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
    }

    private void buildAssistBundleLocked(PendingAssistExtras pendingAssistExtras, Bundle bundle) {
        if (bundle != null) {
            pendingAssistExtras.extras.putBundle("android.intent.extra.ASSIST_CONTEXT", bundle);
        }
        if (pendingAssistExtras.hint != null) {
            pendingAssistExtras.extras.putBoolean(pendingAssistExtras.hint, true);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void pendingAssistExtrasTimedOut(PendingAssistExtras pendingAssistExtras) {
        IAssistDataReceiver iAssistDataReceiver;
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mPendingAssistExtras.remove(pendingAssistExtras);
                iAssistDataReceiver = pendingAssistExtras.receiver;
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
        if (iAssistDataReceiver != null) {
            Bundle bundle = new Bundle();
            bundle.putBundle(ActivityTaskManagerInternal.ASSIST_KEY_RECEIVER_EXTRAS, pendingAssistExtras.receiverExtras);
            try {
                pendingAssistExtras.receiver.onHandleAssistData(bundle);
            } catch (RemoteException e) {
            }
        }
    }

    public class PendingAssistExtras extends Binder implements Runnable {
        public final ActivityRecord activity;
        public final Bundle extras;
        public final String hint;
        public final Intent intent;
        public boolean isHome;
        public final IAssistDataReceiver receiver;
        public Bundle receiverExtras;
        public final int userHandle;
        public boolean haveResult = false;
        public Bundle result = null;
        public AssistStructure structure = null;
        public AssistContent content = null;

        public PendingAssistExtras(ActivityRecord activityRecord, Bundle bundle, Intent intent, String str, IAssistDataReceiver iAssistDataReceiver, Bundle bundle2, int i) {
            this.activity = activityRecord;
            this.extras = bundle;
            this.intent = intent;
            this.hint = str;
            this.receiver = iAssistDataReceiver;
            this.receiverExtras = bundle2;
            this.userHandle = i;
        }

        @Override // java.lang.Runnable
        public void run() {
            Slog.w("ActivityTaskManager", "getAssistContextExtras failed: timeout retrieving from " + this.activity);
            synchronized (this) {
                this.haveResult = true;
                notifyAll();
            }
            ActivityTaskManagerService.this.pendingAssistExtrasTimedOut(this);
        }
    }

    public boolean isAssistDataAllowed() {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                Task topDisplayFocusedRootTask = getTopDisplayFocusedRootTask();
                if (topDisplayFocusedRootTask == null || topDisplayFocusedRootTask.isActivityTypeAssistant()) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return false;
                }
                ActivityRecord topNonFinishingActivity = topDisplayFocusedRootTask.getTopNonFinishingActivity();
                if (topNonFinishingActivity == null) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return false;
                }
                int i = topNonFinishingActivity.mUserId;
                DisplayContent displayContent = topNonFinishingActivity.getDisplayContent();
                if (displayContent == null) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return false;
                }
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    boolean zForAllWindows = displayContent.forAllWindows(new ToBooleanFunction() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda22
                        public final boolean apply(Object obj) {
                            return this.f$0.lambda$isAssistDataAllowed$7((WindowState) obj);
                        }
                    }, true);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return DevicePolicyCache.getInstance().isScreenCaptureAllowed(i) && !zForAllWindows;
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ boolean lambda$isAssistDataAllowed$7(WindowState windowState) {
        return windowState.isOnScreen() && (UserManager.isUserTypePrivateProfile(getUserManager().getProfileType(windowState.mShowUserId)) || hasUserRestriction("no_assist_content", windowState.mShowUserId));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void onLocalVoiceInteractionStartedLocked(IBinder iBinder, IVoiceInteractionSession iVoiceInteractionSession, IVoiceInteractor iVoiceInteractor) {
        ActivityRecord activityRecordForTokenLocked = ActivityRecord.forTokenLocked(iBinder);
        if (activityRecordForTokenLocked == null) {
            return;
        }
        activityRecordForTokenLocked.setVoiceSessionLocked(iVoiceInteractionSession);
        try {
            activityRecordForTokenLocked.app.getThread().scheduleLocalVoiceInteractionStarted(iBinder, iVoiceInteractor);
            long jClearCallingIdentity = Binder.clearCallingIdentity();
            try {
                startRunningVoiceLocked(iVoiceInteractionSession, activityRecordForTokenLocked.info.applicationInfo.uid);
            } finally {
                Binder.restoreCallingIdentity(jClearCallingIdentity);
            }
        } catch (RemoteException e) {
            activityRecordForTokenLocked.clearVoiceSessionLocked();
        }
    }

    private void startRunningVoiceLocked(IVoiceInteractionSession iVoiceInteractionSession, int i) {
        Slog.d("ActivityTaskManager", "<<<  startRunningVoiceLocked()");
        this.mVoiceWakeLock.setWorkSource(new WorkSource(i));
        if (this.mRunningVoice == null || this.mRunningVoice.asBinder() != iVoiceInteractionSession.asBinder()) {
            boolean z = this.mRunningVoice != null;
            this.mRunningVoice = iVoiceInteractionSession;
            if (!z) {
                this.mVoiceWakeLock.acquire();
                updateSleepIfNeededLocked();
            }
        }
    }

    void finishRunningVoiceLocked() {
        if (this.mRunningVoice != null) {
            this.mRunningVoice = null;
            this.mVoiceWakeLock.release();
            updateSleepIfNeededLocked();
        }
    }

    public void setVoiceKeepAwake(IVoiceInteractionSession iVoiceInteractionSession, boolean z) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (this.mRunningVoice != null && this.mRunningVoice.asBinder() == iVoiceInteractionSession.asBinder()) {
                    if (z) {
                        this.mVoiceWakeLock.acquire();
                    } else {
                        this.mVoiceWakeLock.release();
                    }
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void keyguardGoingAway(final int i) {
        this.mAmInternal.enforceCallingPermission("android.permission.CONTROL_KEYGUARD", "unlock keyguard");
        enforceNotIsolatedCaller("keyguardGoingAway");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if ((i & 16) != 0) {
                        this.mActivityClientController.invalidateHomeTaskSnapshot(null);
                    } else if (this.mKeyguardShown) {
                        this.mDemoteTopAppReasons |= 1;
                    }
                    this.mRootWindowContainer.forAllDisplays(new Consumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda16
                        @Override // java.util.function.Consumer
                        public final void accept(Object obj) {
                            this.f$0.lambda$keyguardGoingAway$8(i, (DisplayContent) obj);
                        }
                    });
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            WallpaperManagerInternal wallpaperManagerInternal = getWallpaperManagerInternal();
            if (wallpaperManagerInternal != null) {
                wallpaperManagerInternal.onKeyguardGoingAway();
            }
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$keyguardGoingAway$8(int i, DisplayContent displayContent) {
        this.mKeyguardController.keyguardGoingAway(displayContent.getDisplayId(), i);
    }

    public void suppressResizeConfigChanges(boolean z) throws RemoteException {
        this.mAmInternal.enforceCallingPermission("android.permission.MANAGE_ACTIVITY_TASKS", "suppressResizeConfigChanges()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mSuppressResizeConfigChanges = z;
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void onSplashScreenViewCopyFinished(int i, @Nullable SplashScreenView.SplashScreenViewParcelable splashScreenViewParcelable) throws RemoteException {
        ActivityRecord topWaitSplashScreenActivity;
        this.mAmInternal.enforceCallingPermission("android.permission.MANAGE_ACTIVITY_TASKS", "copySplashScreenViewFinish()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 0);
                if (taskAnyTaskForId != null && (topWaitSplashScreenActivity = taskAnyTaskForId.getTopWaitSplashScreenActivity()) != null) {
                    topWaitSplashScreenActivity.onCopySplashScreenFinish(splashScreenViewParcelable);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    boolean prepareAutoEnterPictureAndPictureMode(ActivityRecord activityRecord) {
        if (activityRecord.inPinnedWindowingMode()) {
            return true;
        }
        if (activityRecord.canAutoEnterPip() && getTransitionController().getCollectingTransition() != null) {
            getTransitionController().getCollectingTransition().setPipActivity(activityRecord);
            return true;
        }
        return false;
    }

    boolean enterPictureInPictureMode(@NonNull ActivityRecord activityRecord, @NonNull PictureInPictureParams pictureInPictureParams, boolean z) {
        return enterPictureInPictureMode(activityRecord, pictureInPictureParams, z, false);
    }

    boolean enterPictureInPictureMode(@NonNull final ActivityRecord activityRecord, @NonNull final PictureInPictureParams pictureInPictureParams, boolean z, final boolean z2) {
        Transition transition;
        if (activityRecord.inPinnedWindowingMode()) {
            return true;
        }
        if (!activityRecord.checkEnterPictureInPictureState("enterPictureInPictureMode", false)) {
            return false;
        }
        if (z && activityRecord.isState(ActivityRecord.State.PAUSING) && pictureInPictureParams.isAutoEnterEnabled()) {
            Slog.w("ActivityTaskManager", "Skip client enterPictureInPictureMode request while pausing, auto-enter-pip is enabled");
            return false;
        }
        if (isPip2ExperimentEnabled()) {
            final Transition transition2 = new Transition(10, 0, getTransitionController(), this.mWindowManager.mSyncEngine);
            transition2.setPipActivity(activityRecord);
            activityRecord.mAutoEnteringPip = z2;
            getTransitionController().startCollectOrQueue(transition2, new TransitionController.OnStartCollect() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda7
                @Override // com.android.server.wm.TransitionController.OnStartCollect
                public final void onCollectStarted(boolean z3) {
                    this.f$0.lambda$enterPictureInPictureMode$9(transition2, activityRecord, z3);
                }
            });
            return true;
        }
        boolean z3 = z && (!activityRecord.isState(ActivityRecord.State.PAUSING) || pictureInPictureParams.isAutoEnterEnabled());
        if (getTransitionController().isShellTransitionsEnabled() && z3) {
            transition = new Transition(10, 0, getTransitionController(), this.mWindowManager.mSyncEngine);
        } else {
            transition = null;
        }
        if (activityRecord.getTaskFragment() != null && activityRecord.getTaskFragment().isEmbeddedWithBoundsOverride() && transition != null) {
            transition.addFlag(512);
        }
        final Transition transition3 = transition;
        final Runnable runnable = new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda8
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$enterPictureInPictureMode$10(activityRecord, transition3, z2, pictureInPictureParams);
            }
        };
        if (activityRecord.isKeyguardLocked()) {
            this.mActivityClientController.dismissKeyguard(activityRecord.token, new AnonymousClass2(transition, runnable), null);
        } else if (transition != null) {
            getTransitionController().startCollectOrQueue(transition, new TransitionController.OnStartCollect() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda9
                @Override // com.android.server.wm.TransitionController.OnStartCollect
                public final void onCollectStarted(boolean z4) {
                    runnable.run();
                }
            });
        } else {
            runnable.run();
        }
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$enterPictureInPictureMode$9(Transition transition, ActivityRecord activityRecord, boolean z) {
        getTransitionController().requestStartTransition(transition, activityRecord.getTask(), null, null);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$enterPictureInPictureMode$10(ActivityRecord activityRecord, Transition transition, boolean z, PictureInPictureParams pictureInPictureParams) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (activityRecord.getParent() == null) {
                    Slog.e("ActivityTaskManager", "Skip enterPictureInPictureMode, destroyed " + activityRecord);
                    if (transition != null) {
                        transition.abort();
                    }
                    return;
                }
                EventLogTags.writeWmEnterPip(activityRecord.mUserId, System.identityHashCode(activityRecord), activityRecord.shortComponentName, Boolean.toString(z));
                activityRecord.setPictureInPictureParams(pictureInPictureParams);
                activityRecord.mAutoEnteringPip = z;
                this.mRootWindowContainer.moveActivityToPinnedRootTask(activityRecord, null, "enterPictureInPictureMode", transition);
                if (activityRecord.isState(ActivityRecord.State.PAUSING) && activityRecord.mPauseSchedulePendingForPip) {
                    activityRecord.getTask().schedulePauseActivity(activityRecord, false, false, true, "auto-pip");
                }
                activityRecord.mAutoEnteringPip = false;
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    /* JADX INFO: renamed from: com.android.server.wm.ActivityTaskManagerService$2, reason: invalid class name */
    class AnonymousClass2 extends KeyguardDismissCallback {
        final /* synthetic */ Runnable val$enterPipRunnable;
        final /* synthetic */ Transition val$transition;

        AnonymousClass2(Transition transition, Runnable runnable) {
            this.val$transition = transition;
            this.val$enterPipRunnable = runnable;
        }

        public void onDismissSucceeded() {
            if (this.val$transition == null) {
                ActivityTaskManagerService.this.mH.post(this.val$enterPipRunnable);
                return;
            }
            TransitionController transitionController = ActivityTaskManagerService.this.getTransitionController();
            Transition transition = this.val$transition;
            final Runnable runnable = this.val$enterPipRunnable;
            transitionController.startCollectOrQueue(transition, new TransitionController.OnStartCollect() { // from class: com.android.server.wm.ActivityTaskManagerService$2$$ExternalSyntheticLambda0
                @Override // com.android.server.wm.TransitionController.OnStartCollect
                public final void onCollectStarted(boolean z) {
                    this.f$0.lambda$onDismissSucceeded$0(runnable, z);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$onDismissSucceeded$0(Runnable runnable, boolean z) {
            if (z) {
                runnable.run();
            } else {
                ActivityTaskManagerService.this.mH.post(runnable);
            }
        }
    }

    public IWindowOrganizerController getWindowOrganizerController() {
        return this.mWindowOrganizerController;
    }

    public void enforceSystemHasVrFeature() {
        if (!this.mContext.getPackageManager().hasSystemFeature("android.hardware.vr.high_performance")) {
            throw new UnsupportedOperationException("VR mode not supported on this device!");
        }
    }

    public boolean supportsLocalVoiceInteraction() {
        return ((VoiceInteractionManagerInternal) LocalServices.getService(VoiceInteractionManagerInternal.class)).supportsLocalVoiceInteraction();
    }

    public boolean updateConfiguration(Configuration configuration) {
        Configuration configurationComputeNewConfiguration;
        this.mAmInternal.enforceCallingPermission("android.permission.CHANGE_CONFIGURATION", "updateConfiguration()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (this.mWindowManager == null) {
                    Slog.w("ActivityTaskManager", "Skip updateConfiguration because mWindowManager isn't set");
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return false;
                }
                if (configuration != null) {
                    configurationComputeNewConfiguration = configuration;
                } else {
                    configurationComputeNewConfiguration = this.mWindowManager.computeNewConfiguration(0);
                }
                this.mH.sendMessage(PooledLambda.obtainMessage(new ActivityTaskManagerService$$ExternalSyntheticLambda24(), this.mAmInternal, 0));
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                if (configurationComputeNewConfiguration != null) {
                    try {
                        Settings.System.clearConfiguration(configurationComputeNewConfiguration);
                    } catch (Throwable th) {
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        throw th;
                    }
                }
                updateConfigurationLocked(configurationComputeNewConfiguration, null, false, false, ProcessList.INVALID_ADJ, false);
                boolean z = this.mTmpUpdateConfigurationResult.changes != 0;
                Binder.restoreCallingIdentity(jClearCallingIdentity);
                WindowManagerService.resetPriorityAfterLockedSection();
                return z;
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
    }

    public void cancelTaskWindowTransition(int i) {
        enforceTaskPermission("cancelTaskWindowTransition()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 0);
                    if (taskAnyTaskForId != null) {
                        taskAnyTaskForId.cancelTaskWindowTransition();
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return;
                    }
                    Slog.w("ActivityTaskManager", "cancelTaskWindowTransition: taskId=" + i + " not found");
                    WindowManagerService.resetPriorityAfterLockedSection();
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public TaskSnapshot getTaskSnapshot(int i, boolean z) {
        this.mAmInternal.enforceCallingPermission("android.permission.READ_FRAME_BUFFER", "getTaskSnapshot()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 1);
                    if (taskAnyTaskForId != null) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        TaskSnapshot snapshot = this.mWindowManager.mTaskSnapshotController.getSnapshot(i, taskAnyTaskForId.mUserId, true, z);
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return snapshot;
                    }
                    Slog.w("ActivityTaskManager", "getTaskSnapshot: taskId=" + i + " not found");
                    WindowManagerService.resetPriorityAfterLockedSection();
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    return null;
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public TaskSnapshot takeTaskSnapshot(int i, boolean z) {
        this.mAmInternal.enforceCallingPermission("android.permission.READ_FRAME_BUFFER", "takeTaskSnapshot()");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Task taskAnyTaskForId = this.mRootWindowContainer.anyTaskForId(i, 1);
                    if (taskAnyTaskForId == null || !taskAnyTaskForId.isVisible()) {
                        Slog.w("ActivityTaskManager", "takeTaskSnapshot: taskId=" + i + " not found or not visible");
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return null;
                    }
                    if (z) {
                        TaskSnapshot taskSnapshotRecordSnapshot = this.mWindowManager.mTaskSnapshotController.recordSnapshot(taskAnyTaskForId);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return taskSnapshotRecordSnapshot;
                    }
                    TaskSnapshot taskSnapshotSnapshot = this.mWindowManager.mTaskSnapshotController.snapshot(taskAnyTaskForId);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    return taskSnapshotSnapshot;
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    public int getLastResumedActivityUserId() {
        this.mAmInternal.enforceCallingPermission("android.permission.INTERACT_ACROSS_USERS_FULL", "getLastResumedActivityUserId()");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (this.mLastResumedActivity == null) {
                    return getCurrentUserId();
                }
                return this.mLastResumedActivity.mUserId;
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void updateLockTaskFeatures(int i, int i2) {
        int callingUid = Binder.getCallingUid();
        if (callingUid != 0 && callingUid != 1000) {
            this.mAmInternal.enforceCallingPermission("android.permission.UPDATE_LOCK_TASK_PACKAGES", "updateLockTaskFeatures()");
        }
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (ProtoLogImpl_55917890.Cache.WM_DEBUG_LOCKTASK_enabled[3]) {
                    ProtoLogImpl_55917890.w(ProtoLogGroup.WM_DEBUG_LOCKTASK, -559595900417262876L, 1, null, Long.valueOf(i), String.valueOf(Integer.toHexString(i2)));
                }
                getLockTaskController().updateLockTaskFeatures(i, i2);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void registerRemoteAnimationForNextActivityStart(String str, RemoteAnimationAdapter remoteAnimationAdapter, IBinder iBinder) {
        this.mAmInternal.enforceCallingPermission("android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS", "registerRemoteAnimationForNextActivityStart");
        remoteAnimationAdapter.setCallingPidUid(Binder.getCallingPid(), Binder.getCallingUid());
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    getActivityStartController().registerRemoteAnimationForNextActivityStart(str, remoteAnimationAdapter, iBinder);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public void registerRemoteAnimationsForDisplay(int i, RemoteAnimationDefinition remoteAnimationDefinition) {
        this.mAmInternal.enforceCallingPermission("android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS", "registerRemoteAnimations");
        remoteAnimationDefinition.setCallingPidUid(Binder.getCallingPid(), Binder.getCallingUid());
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                DisplayContent displayContent = this.mRootWindowContainer.getDisplayContent(i);
                if (displayContent == null) {
                    Slog.e("ActivityTaskManager", "Couldn't find display with id: " + i);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return;
                }
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    displayContent.registerRemoteAnimations(remoteAnimationDefinition);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    WindowManagerService.resetPriorityAfterLockedSection();
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
    }

    public void alwaysShowUnsupportedCompileSdkWarning(ComponentName componentName) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    this.mAppWarnings.alwaysShowUnsupportedCompileSdkWarning(componentName);
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                } catch (Throwable th) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th;
                }
            } catch (Throwable th2) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th2;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public void setVrThread(int i) {
        enforceSystemHasVrFeature();
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                int callingPid = Binder.getCallingPid();
                this.mVrController.setVrThreadLocked(i, callingPid, this.mProcessMap.getProcess(callingPid));
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void setPersistentVrThread(int i) {
        if (checkCallingPermission("android.permission.RESTRICTED_VR_ACCESS") != 0) {
            String str = "Permission Denial: setPersistentVrThread() from pid=" + Binder.getCallingPid() + ", uid=" + Binder.getCallingUid() + " requires android.permission.RESTRICTED_VR_ACCESS";
            Slog.w("ActivityTaskManager", str);
            throw new SecurityException(str);
        }
        enforceSystemHasVrFeature();
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                int callingPid = Binder.getCallingPid();
                this.mVrController.setPersistentVrThreadLocked(i, callingPid, this.mProcessMap.getProcess(callingPid));
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void stopAppSwitches() {
        this.mAmInternal.enforceCallingPermission("android.permission.STOP_APP_SWITCHES", "stopAppSwitches");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mAppSwitchesState = 0;
                this.mLastStopAppSwitchesTime = SystemClock.uptimeMillis();
                this.mH.removeMessages(4);
                this.mH.sendEmptyMessageDelayed(4, 500L);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void resumeAppSwitches() {
        this.mAmInternal.enforceCallingPermission("android.permission.STOP_APP_SWITCHES", "resumeAppSwitches");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mAppSwitchesState = 2;
                this.mH.removeMessages(4);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    long getLastStopAppSwitchesTime() {
        return this.mLastStopAppSwitchesTime;
    }

    boolean shouldDisableNonVrUiLocked() {
        return this.mVrController.shouldDisableNonVrUiLocked();
    }

    void applyUpdateVrModeLocked(final ActivityRecord activityRecord) {
        if (activityRecord.requestedVrComponent != null && activityRecord.getDisplayId() != 0) {
            Slog.i("ActivityTaskManager", "Moving " + activityRecord.shortComponentName + " from display " + activityRecord.getDisplayId() + " to main display for VR");
            this.mRootWindowContainer.moveRootTaskToDisplay(activityRecord.getRootTaskId(), 0, true);
        }
        this.mH.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda3
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$applyUpdateVrModeLocked$12(activityRecord);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$applyUpdateVrModeLocked$12(ActivityRecord activityRecord) {
        if (!this.mVrController.onVrModeChanged(activityRecord)) {
            return;
        }
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                boolean zShouldDisableNonVrUiLocked = this.mVrController.shouldDisableNonVrUiLocked();
                this.mWindowManager.disableNonVrUi(zShouldDisableNonVrUiLocked);
                if (zShouldDisableNonVrUiLocked) {
                    this.mRootWindowContainer.removeRootTasksInWindowingModes(2);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public int getPackageScreenCompatMode(String str) {
        int packageScreenCompatModeLocked;
        enforceNotIsolatedCaller("getPackageScreenCompatMode");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                packageScreenCompatModeLocked = this.mCompatModePackages.getPackageScreenCompatModeLocked(str);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return packageScreenCompatModeLocked;
    }

    public void setPackageScreenCompatMode(String str, int i) {
        this.mAmInternal.enforceCallingPermission("android.permission.SET_SCREEN_COMPATIBILITY", "setPackageScreenCompatMode");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mCompatModePackages.setPackageScreenCompatModeLocked(str, i);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public boolean getPackageAskScreenCompat(String str) {
        boolean packageAskCompatModeLocked;
        enforceNotIsolatedCaller("getPackageAskScreenCompat");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                packageAskCompatModeLocked = this.mCompatModePackages.getPackageAskCompatModeLocked(str);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return packageAskCompatModeLocked;
    }

    public void setPackageAskScreenCompat(String str, boolean z) {
        this.mAmInternal.enforceCallingPermission("android.permission.SET_SCREEN_COMPATIBILITY", "setPackageAskScreenCompat");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                this.mCompatModePackages.setPackageAskCompatModeLocked(str, z);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public static String relaunchReasonToString(int i) {
        switch (i) {
            case 1:
                return "window_resize";
            case 2:
                return "free_resize";
            default:
                return null;
        }
    }

    Task getTopDisplayFocusedRootTask() {
        return this.mRootWindowContainer.getTopDisplayFocusedRootTask();
    }

    void notifyTaskPersisterLocked(Task task, boolean z) {
        this.mRecentTasks.notifyTaskPersisterLocked(task, z);
    }

    public void clearLaunchParamsForPackages(List<String> list) {
        enforceTaskPermission("clearLaunchParamsForPackages");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            for (int i = 0; i < list.size(); i++) {
                try {
                    this.mTaskSupervisor.mLaunchParamsPersister.removeRecordForPackage(list.get(i));
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
    }

    public void onPictureInPictureUiStateChanged(PictureInPictureUiState pictureInPictureUiState) {
        Task rootTask;
        enforceTaskPermission("onPictureInPictureUiStateChanged");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (this.mRootWindowContainer.getDefaultTaskDisplayArea().hasPinnedTask()) {
                    rootTask = this.mRootWindowContainer.getDefaultTaskDisplayArea().getRootPinnedTask();
                } else {
                    rootTask = this.mRootWindowContainer.getDefaultTaskDisplayArea().getRootTask(new Predicate() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda13
                        @Override // java.util.function.Predicate
                        public final boolean test(Object obj) {
                            return ((Task) obj).isActivityTypeStandard();
                        }
                    });
                }
                if (rootTask != null && rootTask.getTopMostActivity() != null && !rootTask.getTopMostActivity().isState(ActivityRecord.State.FINISHING, ActivityRecord.State.DESTROYING, ActivityRecord.State.DESTROYED)) {
                    this.mWindowManager.mAtmService.mActivityClientController.onPictureInPictureUiStateChanged(rootTask.getTopMostActivity(), pictureInPictureUiState);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void detachNavigationBarFromApp(@NonNull IBinder iBinder) {
        this.mAmInternal.enforceCallingPermission("android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS", "detachNavigationBarFromApp");
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    getTransitionController().legacyDetachNavigationBarFromApp(iBinder);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    void dumpLastANRLocked(PrintWriter printWriter) {
        printWriter.println("ACTIVITY MANAGER LAST ANR (dumpsys activity lastanr)");
        if (this.mLastANRState == null) {
            printWriter.println("  <no ANR has occurred since boot>");
        } else {
            printWriter.println(this.mLastANRState);
        }
    }

    void dumpLastANRTracesLocked(PrintWriter printWriter) {
        printWriter.println("ACTIVITY MANAGER LAST ANR TRACES (dumpsys activity lastanr-traces)");
        File[] fileArrListFiles = new File(StackTracesDumpHelper.ANR_TRACE_DIR).listFiles();
        if (ArrayUtils.isEmpty(fileArrListFiles)) {
            printWriter.println("  <no ANR has occurred since boot>");
            return;
        }
        File file = null;
        for (File file2 : fileArrListFiles) {
            if (file == null || file.lastModified() < file2.lastModified()) {
                file = file2;
            }
        }
        printWriter.print("File: ");
        printWriter.print(file.getName());
        printWriter.println();
        try {
            BufferedReader bufferedReader = new BufferedReader(new FileReader(file));
            while (true) {
                try {
                    String line = bufferedReader.readLine();
                    if (line != null) {
                        printWriter.println(line);
                    } else {
                        bufferedReader.close();
                        return;
                    }
                } catch (Throwable th) {
                    try {
                        bufferedReader.close();
                    } catch (Throwable th2) {
                        th.addSuppressed(th2);
                    }
                    throw th;
                }
                printWriter.print("Unable to read: ");
                printWriter.print(e);
                printWriter.println();
            }
        } catch (IOException e) {
            printWriter.print("Unable to read: ");
            printWriter.print(e);
            printWriter.println();
        }
    }

    void dumpTopResumedActivityLocked(PrintWriter printWriter) {
        printWriter.println("ACTIVITY MANAGER TOP-RESUMED (dumpsys activity top-resumed)");
        ActivityRecord topResumedActivity = this.mRootWindowContainer.getTopResumedActivity();
        if (topResumedActivity != null) {
            topResumedActivity.dump(printWriter, "", true);
        }
    }

    void dumpVisibleActivitiesLocked(PrintWriter printWriter, int i) {
        printWriter.println("ACTIVITY MANAGER VISIBLE ACTIVITIES (dumpsys activity visible)");
        boolean z = false;
        ArrayList<ActivityRecord> dumpActivities = this.mRootWindowContainer.getDumpActivities("all", true, false, -1);
        boolean z2 = false;
        for (int size = dumpActivities.size() - 1; size >= 0; size--) {
            ActivityRecord activityRecord = dumpActivities.get(size);
            if (activityRecord.isVisible() && (i == -1 || activityRecord.getDisplayId() == i)) {
                if (z2) {
                    printWriter.println();
                }
                activityRecord.dump(printWriter, "", true);
                z = true;
                z2 = true;
            }
        }
        if (!z) {
            printWriter.println("(nothing)");
        }
    }

    void dumpActivitiesLocked(FileDescriptor fileDescriptor, PrintWriter printWriter, String[] strArr, int i, boolean z, boolean z2, String str, int i2) {
        dumpActivitiesLocked(fileDescriptor, printWriter, strArr, i, z, z2, str, i2, "ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)");
    }

    void dumpActivitiesLocked(FileDescriptor fileDescriptor, PrintWriter printWriter, String[] strArr, int i, boolean z, boolean z2, String str, int i2, String str2) {
        boolean z3;
        printWriter.println(str2);
        boolean zDumpActivities = this.mRootWindowContainer.dumpActivities(fileDescriptor, printWriter, z, z2, str, i2);
        boolean z4 = true;
        if (!ActivityTaskSupervisor.printThisActivity(printWriter, this.mRootWindowContainer.getTopResumedActivity(), str, i2, zDumpActivities, "  ResumedActivity: ", null)) {
            z3 = zDumpActivities;
        } else {
            zDumpActivities = false;
            z3 = true;
        }
        if (str != null) {
            z4 = z3;
        } else {
            if (zDumpActivities) {
                printWriter.println();
            }
            this.mTaskSupervisor.dump(printWriter, "  ");
            this.mTaskOrganizerController.dump(printWriter, "  ");
            this.mVisibleActivityProcessTracker.dump(printWriter, "  ");
            this.mActiveUids.dump(printWriter, "  ");
            if (this.mDemoteTopAppReasons != 0) {
                printWriter.println("  mDemoteTopAppReasons=" + this.mDemoteTopAppReasons);
            }
            if (!this.mStartingProcessActivities.isEmpty()) {
                printWriter.println("  mStartingProcessActivities=" + this.mStartingProcessActivities);
            }
        }
        if (!z4) {
            printWriter.println("  (nothing)");
        }
    }

    void dumpActivityContainersLocked(PrintWriter printWriter) {
        printWriter.println("ACTIVITY MANAGER CONTAINERS (dumpsys activity containers)");
        this.mRootWindowContainer.dumpChildrenNames(printWriter, "");
        printWriter.println(" ");
    }

    void dumpActivityStarterLocked(PrintWriter printWriter, String str) {
        printWriter.println("ACTIVITY MANAGER STARTER (dumpsys activity starter)");
        getActivityStartController().dump(printWriter, "", str);
    }

    void dumpInstalledPackagesConfig(PrintWriter printWriter) {
        this.mPackageConfigPersister.dump(printWriter, getCurrentUserId());
    }

    protected boolean dumpActivity(FileDescriptor fileDescriptor, PrintWriter printWriter, String str, String[] strArr, int i, boolean z, boolean z2, boolean z3, int i2, int i3, long j) {
        ArrayList<ActivityRecord> dumpActivities;
        Task task;
        boolean z4;
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                dumpActivities = this.mRootWindowContainer.getDumpActivities(str, z2, z3, i3);
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
        boolean z5 = false;
        if (dumpActivities.size() <= 0) {
            return false;
        }
        String[] strArr2 = new String[strArr.length - i];
        System.arraycopy(strArr, i, strArr2, 0, strArr.length - i);
        Task task2 = null;
        int size = dumpActivities.size() - 1;
        boolean z6 = false;
        while (size >= 0) {
            ActivityRecord activityRecord = dumpActivities.get(size);
            if (z6) {
                printWriter.println();
            }
            WindowManagerGlobalLock windowManagerGlobalLock2 = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock2) {
                try {
                    Task task3 = activityRecord.getTask();
                    int displayId = task3.getDisplayId();
                    if (i2 == -1 || displayId == i2) {
                        if (task2 != task3) {
                            printWriter.print("TASK ");
                            printWriter.print(task3.affinity);
                            printWriter.print(" id=");
                            printWriter.print(task3.mTaskId);
                            printWriter.print(" userId=");
                            printWriter.print(task3.mUserId);
                            printDisplayInfoAndNewLine(printWriter, activityRecord);
                            if (z) {
                                task3.dump(printWriter, "  ");
                            }
                            task = task3;
                            z4 = true;
                        } else {
                            task = task2;
                            z4 = z5;
                        }
                        WindowManagerService.resetPriorityAfterLockedSection();
                        dumpActivity("  ", fileDescriptor, printWriter, dumpActivities.get(size), strArr2, z, j);
                        task2 = task;
                        z5 = z4;
                    } else {
                        WindowManagerService.resetPriorityAfterLockedSection();
                    }
                } catch (Throwable th2) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th2;
                }
            }
            size--;
            z6 = true;
        }
        if (!z5) {
            printWriter.println("(nothing)");
        }
        return true;
    }

    private void dumpActivity(String str, FileDescriptor fileDescriptor, PrintWriter printWriter, ActivityRecord activityRecord, String[] strArr, boolean z, long j) {
        IApplicationThread thread;
        String str2 = str + "  ";
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                printWriter.print(str);
                printWriter.print("ACTIVITY ");
                printWriter.print(activityRecord.shortComponentName);
                printWriter.print(" ");
                printWriter.print(Integer.toHexString(System.identityHashCode(activityRecord)));
                printWriter.print(" pid=");
                if (activityRecord.hasProcess()) {
                    printWriter.print(activityRecord.app.getPid());
                    thread = activityRecord.app.getThread();
                } else {
                    printWriter.print("(not running)");
                    thread = null;
                }
                printWriter.print(" userId=");
                printWriter.print(activityRecord.mUserId);
                printWriter.print(" uid=");
                printWriter.print(activityRecord.getUid());
                printDisplayInfoAndNewLine(printWriter, activityRecord);
                if (z) {
                    activityRecord.dump(printWriter, str2, true);
                }
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
        if (thread != null) {
            printWriter.flush();
            try {
                TransferPipe transferPipe = new TransferPipe();
                try {
                    thread.dumpActivity(transferPipe.getWriteFd(), activityRecord.token, str2, strArr);
                    transferPipe.go(fileDescriptor, j);
                    transferPipe.close();
                } catch (Throwable th2) {
                    try {
                        transferPipe.close();
                    } catch (Throwable th3) {
                        th2.addSuppressed(th3);
                    }
                    throw th2;
                }
            } catch (RemoteException e) {
                printWriter.println(str2 + "Got a RemoteException while dumping the activity");
            } catch (IOException e2) {
                printWriter.println(str2 + "Failure while dumping the activity: " + e2);
            }
        }
    }

    private void printDisplayInfoAndNewLine(PrintWriter printWriter, ActivityRecord activityRecord) {
        printWriter.print(" displayId=");
        DisplayContent displayContent = activityRecord.getDisplayContent();
        if (displayContent == null) {
            printWriter.println("N/A");
            return;
        }
        Display display = displayContent.getDisplay();
        printWriter.print(display.getDisplayId());
        printWriter.print("(type=");
        printWriter.print(Display.typeToString(display.getType()));
        printWriter.println(")");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void writeSleepStateToProto(ProtoOutputStream protoOutputStream, int i, boolean z) {
        long jStart = protoOutputStream.start(1146756268059L);
        protoOutputStream.write(1159641169921L, PowerManagerInternal.wakefulnessToProtoEnum(i));
        int size = this.mRootWindowContainer.mSleepTokens.size();
        for (int i2 = 0; i2 < size; i2++) {
            protoOutputStream.write(2237677961218L, this.mRootWindowContainer.mSleepTokens.valueAt(i2).toString());
        }
        protoOutputStream.write(1133871366147L, this.mSleeping);
        protoOutputStream.write(1133871366148L, this.mShuttingDown);
        protoOutputStream.write(1133871366149L, z);
        protoOutputStream.end(jStart);
    }

    int getCurrentUserId() {
        return this.mAmInternal.getCurrentUserId();
    }

    static void enforceNotIsolatedCaller(String str) {
        if (UserHandle.isIsolated(Binder.getCallingUid())) {
            throw new SecurityException("Isolated process not allowed to call " + str);
        }
    }

    public Configuration getConfiguration() {
        Configuration configuration;
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                configuration = new Configuration(getGlobalConfigurationForCallingPid());
                configuration.userSetLocale = false;
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
        return configuration;
    }

    Configuration getGlobalConfiguration() {
        return this.mRootWindowContainer != null ? this.mRootWindowContainer.getConfiguration() : new Configuration();
    }

    boolean updateConfigurationLocked(Configuration configuration, ActivityRecord activityRecord, boolean z) {
        return updateConfigurationLocked(configuration, activityRecord, z, false);
    }

    boolean updateConfigurationLocked(Configuration configuration, ActivityRecord activityRecord, boolean z, boolean z2) {
        return updateConfigurationLocked(configuration, activityRecord, z, false, ProcessList.INVALID_ADJ, z2);
    }

    public void updatePersistentConfiguration(Configuration configuration, int i) {
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    configuration.windowConfiguration.setToDefaults();
                    updateConfigurationLocked(configuration, null, false, true, i, false);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        } catch (Throwable th2) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th2;
        }
    }

    boolean updateConfigurationLocked(Configuration configuration, ActivityRecord activityRecord, boolean z, boolean z2, int i, boolean z3) {
        int iUpdateGlobalConfigurationLocked;
        deferWindowLayout();
        if (configuration == null) {
            iUpdateGlobalConfigurationLocked = 0;
        } else {
            try {
                iUpdateGlobalConfigurationLocked = updateGlobalConfigurationLocked(configuration, z, z2, i);
                this.mTmpUpdateConfigurationResult.changes = iUpdateGlobalConfigurationLocked;
                this.mTmpUpdateConfigurationResult.mIsUpdating = true;
            } catch (Throwable th) {
                this.mTmpUpdateConfigurationResult.mIsUpdating = false;
                continueWindowLayout();
                throw th;
            }
        }
        boolean zEnsureConfigAndVisibilityAfterUpdate = z3 ? true : ensureConfigAndVisibilityAfterUpdate(activityRecord, iUpdateGlobalConfigurationLocked);
        this.mTmpUpdateConfigurationResult.mIsUpdating = false;
        continueWindowLayout();
        this.mTmpUpdateConfigurationResult.activityRelaunched = !zEnsureConfigAndVisibilityAfterUpdate;
        return zEnsureConfigAndVisibilityAfterUpdate;
    }

    int updateGlobalConfigurationLocked(@NonNull Configuration configuration, boolean z, boolean z2, int i) {
        this.mTempConfig.setTo(getGlobalConfiguration());
        int iUpdateFrom = this.mTempConfig.updateFrom(configuration);
        int iMax = 0;
        if (iUpdateFrom == 0) {
            return 0;
        }
        Trace.traceBegin(32L, "updateGlobalConfiguration");
        if (ProtoLogImpl_55917890.Cache.WM_DEBUG_CONFIGURATION_enabled[2]) {
            ProtoLogImpl_55917890.i(ProtoLogGroup.WM_DEBUG_CONFIGURATION, 2008996027621913637L, 0, null, String.valueOf(configuration));
        }
        com.android.server.am.EventLogTags.writeConfigurationChanged(iUpdateFrom);
        FrameworkStatsLog.write(66, configuration.colorMode, configuration.densityDpi, configuration.fontScale, configuration.hardKeyboardHidden, configuration.keyboard, configuration.keyboardHidden, configuration.mcc, configuration.mnc, configuration.navigation, configuration.navigationHidden, configuration.orientation, configuration.screenHeightDp, configuration.screenLayout, configuration.screenWidthDp, configuration.smallestScreenWidthDp, configuration.touchscreen, configuration.uiMode);
        if (Process.myUid() == 1000) {
            if (configuration.mcc != 0) {
                SystemProperties.set("debug.tracing.mcc", Integer.toString(configuration.mcc));
            }
            if (configuration.mnc != 0) {
                SystemProperties.set("debug.tracing.mnc", Integer.toString(configuration.mnc));
            }
        }
        if (!z && !configuration.getLocales().isEmpty() && configuration.userSetLocale) {
            LocaleList locales = configuration.getLocales();
            if (locales.size() > 1) {
                if (this.mSupportedSystemLocales == null) {
                    this.mSupportedSystemLocales = Resources.getSystem().getAssets().getLocales();
                }
                iMax = Math.max(0, locales.getFirstMatchIndex(this.mSupportedSystemLocales));
            }
            SystemProperties.set("persist.sys.locale", locales.get(iMax).toLanguageTag());
            LocaleList.setDefault(locales, iMax);
        }
        this.mTempConfig.seq = increaseConfigurationSeqLocked();
        Slog.i("ActivityTaskManager", "Config changes=" + Integer.toHexString(iUpdateFrom) + " " + this.mTempConfig);
        this.mUsageStatsInternal.reportConfigurationChange(this.mTempConfig, this.mAmInternal.getCurrentUserId());
        updateShouldShowDialogsLocked(this.mTempConfig);
        AttributeCache attributeCacheInstance = AttributeCache.instance();
        if (attributeCacheInstance != null) {
            attributeCacheInstance.updateConfiguration(this.mTempConfig);
        }
        this.mSystemThread.applyConfigurationToResources(this.mTempConfig);
        if (z2 && Settings.System.hasInterestingConfigurationChanges(iUpdateFrom)) {
            this.mH.sendMessage(PooledLambda.obtainMessage(new TriConsumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda14
                public final void accept(Object obj, Object obj2, Object obj3) {
                    ((ActivityTaskManagerService) obj).sendPutConfigurationForUserMsg(((Integer) obj2).intValue(), (Configuration) obj3);
                }
            }, this, Integer.valueOf(i), new Configuration(this.mTempConfig)));
        }
        SparseArray<WindowProcessController> pidMap = this.mProcessMap.getPidMap();
        for (int size = pidMap.size() - 1; size >= 0; size--) {
            WindowProcessController windowProcessController = pidMap.get(pidMap.keyAt(size));
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_CONFIGURATION_enabled[1]) {
                ProtoLogImpl_55917890.v(ProtoLogGroup.WM_DEBUG_CONFIGURATION, -6404059840638143757L, 0, null, String.valueOf(windowProcessController.mName), String.valueOf(this.mTempConfig));
            }
            windowProcessController.onConfigurationChanged(this.mTempConfig);
        }
        this.mH.sendMessage(PooledLambda.obtainMessage(new TriConsumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda15
            public final void accept(Object obj, Object obj2, Object obj3) {
                ((ActivityManagerInternal) obj).broadcastGlobalConfigurationChanged(((Integer) obj2).intValue(), ((Boolean) obj3).booleanValue());
            }
        }, this.mAmInternal, Integer.valueOf(iUpdateFrom), Boolean.valueOf(z)));
        Trace.traceBegin(32L, "RootConfigChange");
        this.mRootWindowContainer.onConfigurationChanged(this.mTempConfig);
        Trace.traceEnd(32L);
        Trace.traceEnd(32L);
        return iUpdateFrom;
    }

    private int increaseAssetConfigurationSeq() {
        int i = this.mGlobalAssetsSeq + 1;
        this.mGlobalAssetsSeq = i;
        this.mGlobalAssetsSeq = Math.max(i, 1);
        return this.mGlobalAssetsSeq;
    }

    public void updateActivityApplicationInfo(int i, ArrayMap<String, ApplicationInfo> arrayMap) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (this.mRootWindowContainer != null) {
                    this.mRootWindowContainer.updateActivityApplicationInfo(i, arrayMap);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void updateAssetConfiguration(List<WindowProcessController> list, boolean z) {
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                int iIncreaseAssetConfigurationSeq = increaseAssetConfigurationSeq();
                if (z) {
                    Configuration configuration = new Configuration();
                    configuration.assetsSeq = iIncreaseAssetConfigurationSeq;
                    updateConfiguration(configuration);
                }
                for (int size = list.size() - 1; size >= 0; size--) {
                    list.get(size).updateAssetConfiguration(iIncreaseAssetConfigurationSeq);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    void startPowerMode(int i) {
        int i2 = this.mPowerModeReasons;
        this.mPowerModeReasons |= i;
        if ((i & 4) != 0) {
            if (this.mRetainPowerModeAndTopProcessState) {
                this.mH.removeMessages(3);
            }
            this.mRetainPowerModeAndTopProcessState = true;
            this.mH.sendEmptyMessageDelayed(3, 1000L);
            Slog.d("ActivityTaskManager", "Temporarily retain top process state for launching app");
        }
        if (this.mPowerManagerInternal == null) {
            return;
        }
        if ((i & 1) != 0 && (i2 & 1) == 0) {
            Trace.instant(32L, "StartModeLaunch");
            this.mPowerManagerInternal.setPowerMode(5, true);
        } else if (i == 2 && (i2 & 2) == 0) {
            Trace.instant(32L, "StartModeDisplayChange");
            this.mPowerManagerInternal.setPowerMode(17, true);
        }
    }

    void endPowerMode(int i) {
        if (this.mPowerModeReasons == 0) {
            return;
        }
        int i2 = this.mPowerModeReasons;
        this.mPowerModeReasons = (~i) & this.mPowerModeReasons;
        if ((this.mPowerModeReasons & 4) != 0) {
            boolean zAllResolved = true;
            for (int childCount = this.mRootWindowContainer.getChildCount() - 1; childCount >= 0; childCount--) {
                zAllResolved &= this.mRootWindowContainer.getChildAt(childCount).mUnknownAppVisibilityController.allResolved();
            }
            if (zAllResolved) {
                this.mPowerModeReasons &= -5;
                this.mRetainPowerModeAndTopProcessState = false;
                this.mH.removeMessages(3);
            }
        }
        if (this.mPowerManagerInternal == null) {
            return;
        }
        if ((i2 & 5) != 0 && (this.mPowerModeReasons & 5) == 0) {
            Trace.instant(32L, "EndModeLaunch");
            this.mPowerManagerInternal.setPowerMode(5, false);
        }
        if ((i2 & 2) != 0 && (this.mPowerModeReasons & 2) == 0) {
            Trace.instant(32L, "EndModeDisplayChange");
            this.mPowerManagerInternal.setPowerMode(17, false);
        }
    }

    void deferWindowLayout() {
        if (!this.mWindowManager.mWindowPlacerLocked.isLayoutDeferred()) {
            this.mLayoutReasons = 0;
        }
        this.mWindowManager.mWindowPlacerLocked.deferLayout();
    }

    void continueWindowLayout() {
        this.mWindowManager.mWindowPlacerLocked.continueLayout(this.mLayoutReasons != 0);
        this.mLifecycleManager.onLayoutContinued();
    }

    void addWindowLayoutReasons(int i) {
        this.mLayoutReasons = i | this.mLayoutReasons;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void updateEventDispatchingLocked(boolean z) {
        this.mWindowManager.setEventDispatching(z && !this.mShuttingDown);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void sendPutConfigurationForUserMsg(int i, Configuration configuration) {
        Settings.System.putConfigurationForUser(this.mContext.getContentResolver(), configuration, i);
    }

    boolean isActivityStartsLoggingEnabled() {
        return this.mAmInternal.isActivityStartsLoggingEnabled();
    }

    boolean isBackgroundActivityStartsEnabled() {
        return this.mAmInternal.isBackgroundActivityStartsEnabled();
    }

    static long getInputDispatchingTimeoutMillisLocked(ActivityRecord activityRecord) {
        if (activityRecord == null || !activityRecord.hasProcess()) {
            return InputConstants.DEFAULT_DISPATCHING_TIMEOUT_MILLIS;
        }
        return getInputDispatchingTimeoutMillisLocked(activityRecord.app);
    }

    private static long getInputDispatchingTimeoutMillisLocked(WindowProcessController windowProcessController) {
        if (windowProcessController == null) {
            return InputConstants.DEFAULT_DISPATCHING_TIMEOUT_MILLIS;
        }
        return windowProcessController.getInputDispatchingTimeoutMillis();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void updateShouldShowDialogsLocked(Configuration configuration) {
        boolean z = false;
        boolean z2 = (configuration.keyboard == 1 && configuration.touchscreen == 1 && configuration.navigation == 1) ? false : true;
        boolean z3 = Settings.Global.getInt(this.mContext.getContentResolver(), "hide_error_dialogs", 0) != 0;
        if (z2 && ActivityTaskManager.currentUiModeSupportsErrorDialogs(configuration) && !z3) {
            z = true;
        }
        this.mShowDialogs = z;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void updateFontScaleIfNeeded(int i) {
        if (i != getCurrentUserId()) {
            return;
        }
        float floatForUser = Settings.System.getFloatForUser(this.mContext.getContentResolver(), "font_scale", 1.0f, i);
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (getGlobalConfiguration().fontScale == floatForUser) {
                    return;
                }
                Configuration configurationComputeNewConfiguration = this.mWindowManager.computeNewConfiguration(0);
                configurationComputeNewConfiguration.fontScale = floatForUser;
                updatePersistentConfiguration(configurationComputeNewConfiguration, i);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void updateFontWeightAdjustmentIfNeeded(int i) {
        if (i != getCurrentUserId()) {
            return;
        }
        int intForUser = Settings.Secure.getIntForUser(this.mContext.getContentResolver(), "font_weight_adjustment", Integer.MAX_VALUE, i);
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                if (getGlobalConfiguration().fontWeightAdjustment == intForUser) {
                    return;
                }
                Configuration configurationComputeNewConfiguration = this.mWindowManager.computeNewConfiguration(0);
                configurationComputeNewConfiguration.fontWeightAdjustment = intForUser;
                updatePersistentConfiguration(configurationComputeNewConfiguration, i);
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    boolean isSleepingOrShuttingDownLocked() {
        return isSleepingLocked() || this.mShuttingDown;
    }

    boolean isSleepingLocked() {
        return this.mSleeping;
    }

    void setLastResumedActivityUncheckLocked(ActivityRecord activityRecord, String str) {
        IVoiceInteractionSession iVoiceInteractionSession;
        notifyResumedActivity(this.mLastResumedActivity, activityRecord);
        Task task = activityRecord.getTask();
        if (task.isActivityTypeStandard()) {
            if (this.mCurAppTimeTracker != activityRecord.appTimeTracker) {
                if (this.mCurAppTimeTracker != null) {
                    this.mCurAppTimeTracker.stop();
                    this.mH.obtainMessage(1, this.mCurAppTimeTracker).sendToTarget();
                    this.mRootWindowContainer.clearOtherAppTimeTrackers(activityRecord.appTimeTracker);
                    this.mCurAppTimeTracker = null;
                }
                if (activityRecord.appTimeTracker != null) {
                    this.mCurAppTimeTracker = activityRecord.appTimeTracker;
                    startTimeTrackingFocusedActivityLocked();
                }
            } else {
                startTimeTrackingFocusedActivityLocked();
            }
        } else {
            activityRecord.appTimeTracker = null;
        }
        if (task.voiceInteractor != null) {
            startRunningVoiceLocked(task.voiceSession, activityRecord.info.applicationInfo.uid);
        } else {
            finishRunningVoiceLocked();
            if (this.mLastResumedActivity != null) {
                Task task2 = this.mLastResumedActivity.getTask();
                if (task2 != null && task2.voiceSession != null) {
                    iVoiceInteractionSession = task2.voiceSession;
                } else {
                    iVoiceInteractionSession = this.mLastResumedActivity.voiceSession;
                }
                if (iVoiceInteractionSession != null) {
                    finishVoiceTask(iVoiceInteractionSession);
                }
            }
        }
        if (this.mLastResumedActivity != null && activityRecord.mUserId != this.mLastResumedActivity.mUserId) {
            this.mAmInternal.sendForegroundProfileChanged(activityRecord.mUserId);
        }
        Task task3 = this.mLastResumedActivity != null ? this.mLastResumedActivity.getTask() : null;
        updateResumedAppTrace(activityRecord);
        this.mLastResumedActivity = activityRecord;
        boolean z = false;
        if (!getTransitionController().isTransientCollect(activityRecord)) {
            boolean focusedApp = activityRecord.mDisplayContent.setFocusedApp(activityRecord);
            if (focusedApp) {
                this.mWindowManager.updateFocusedWindowLocked(0, true);
            }
            z = focusedApp;
        }
        if (task != task3) {
            this.mTaskSupervisor.mRecentTasks.add(task);
        }
        if (z) {
            applyUpdateLockStateLocked(activityRecord);
        }
        if (this.mVrController.mVrService != null) {
            applyUpdateVrModeLocked(activityRecord);
        }
        EventLogTags.writeWmSetResumedActivity(activityRecord.mUserId, activityRecord.shortComponentName, str);
    }

    final class SleepTokenAcquirerImpl implements ActivityTaskManagerInternal.SleepTokenAcquirer {
        private final SparseArray<RootWindowContainer.SleepToken> mSleepTokens = new SparseArray<>();
        private final String mTag;

        SleepTokenAcquirerImpl(String str) {
            this.mTag = str;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal.SleepTokenAcquirer
        public void acquire(int i) {
            acquire(i, false);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal.SleepTokenAcquirer
        public void acquire(int i, boolean z) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (!this.mSleepTokens.contains(i)) {
                        this.mSleepTokens.append(i, ActivityTaskManagerService.this.mRootWindowContainer.createSleepToken(this.mTag, i, z));
                        ActivityTaskManagerService.this.updateSleepIfNeededLocked();
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal.SleepTokenAcquirer
        public void release(int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    RootWindowContainer.SleepToken sleepToken = this.mSleepTokens.get(i);
                    if (sleepToken != null) {
                        ActivityTaskManagerService.this.mRootWindowContainer.removeSleepToken(sleepToken);
                        this.mSleepTokens.remove(i);
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }
    }

    /* JADX WARN: Code duplicated, block: B:19:0x0061  */
    void updateSleepIfNeededLocked() {
        boolean z = true;
        boolean z2 = !this.mRootWindowContainer.hasAwakeDisplay();
        boolean z3 = this.mSleeping;
        if (!z2) {
            if (z3) {
                this.mSleeping = false;
                FrameworkStatsLog.write(14, 2);
                startTimeTrackingFocusedActivityLocked();
                if (this.mTopApp != null) {
                    this.mTopApp.addToPendingTop();
                }
                this.mTopProcessState = 2;
                Slog.d("ActivityTaskManager", "Top Process State changed to PROCESS_STATE_TOP");
                this.mTaskSupervisor.comeOutOfSleepIfNeededLocked();
            }
            this.mRootWindowContainer.applySleepTokens(true);
            if (!z3) {
                z = false;
            }
        } else if (!this.mSleeping && z2) {
            this.mSleeping = true;
            FrameworkStatsLog.write(14, 1);
            if (this.mCurAppTimeTracker != null) {
                this.mCurAppTimeTracker.stop();
            }
            this.mTopProcessState = 12;
            Slog.d("ActivityTaskManager", "Top Process State changed to PROCESS_STATE_TOP_SLEEPING");
            this.mTaskSupervisor.goingToSleepLocked();
            updateResumedAppTrace(null);
        } else {
            z = false;
        }
        if (z) {
            updateOomAdj();
        }
    }

    void updateOomAdj() {
        this.mH.removeCallbacks(this.mUpdateOomAdjRunnable);
        this.mH.post(this.mUpdateOomAdjRunnable);
    }

    void updateCpuStats() {
        H h = this.mH;
        final ActivityManagerInternal activityManagerInternal = this.mAmInternal;
        Objects.requireNonNull(activityManagerInternal);
        h.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda19
            @Override // java.lang.Runnable
            public final void run() {
                activityManagerInternal.updateCpuStats();
            }
        });
    }

    void updateBatteryStats(ActivityRecord activityRecord, boolean z) {
        this.mH.sendMessage(PooledLambda.obtainMessage(new QuintConsumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda10
            public final void accept(Object obj, Object obj2, Object obj3, Object obj4, Object obj5) {
                ((ActivityManagerInternal) obj).updateBatteryStats((ComponentName) obj2, ((Integer) obj3).intValue(), ((Integer) obj4).intValue(), ((Boolean) obj5).booleanValue());
            }
        }, this.mAmInternal, activityRecord.mActivityComponent, Integer.valueOf(activityRecord.app.mUid), Integer.valueOf(activityRecord.mUserId), Boolean.valueOf(z)));
    }

    void updateTopApp(ActivityRecord activityRecord) {
        if (activityRecord == null) {
            activityRecord = this.mRootWindowContainer.getTopResumedActivity();
        }
        this.mTopApp = activityRecord != null ? activityRecord.app : null;
        if (this.mTopApp == this.mPreviousProcess) {
            this.mPreviousProcess = null;
        }
    }

    void updatePreviousProcess(ActivityRecord activityRecord) {
        if (activityRecord.app != null && this.mTopApp != null && activityRecord.app != this.mTopApp && activityRecord.lastVisibleTime > this.mPreviousProcessVisibleTime && activityRecord.app != this.mHomeProcess) {
            this.mPreviousProcess = activityRecord.app;
            this.mPreviousProcessVisibleTime = activityRecord.lastVisibleTime;
        }
    }

    void updateActivityUsageStats(ActivityRecord activityRecord, int i) {
        int i2;
        ComponentName componentName;
        Task task = activityRecord.getTask();
        ComponentName componentName2 = null;
        if (task == null) {
            i2 = -1;
            componentName = null;
        } else {
            ActivityRecord rootActivity = task.getRootActivity();
            if (rootActivity != null) {
                componentName2 = rootActivity.mActivityComponent;
            }
            i2 = task.mTaskId;
            componentName = componentName2;
        }
        this.mH.sendMessage(PooledLambda.obtainMessage(new HeptConsumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda12
            public final void accept(Object obj, Object obj2, Object obj3, Object obj4, Object obj5, Object obj6, Object obj7) {
                ((ActivityManagerInternal) obj).updateActivityUsageStats((ComponentName) obj2, ((Integer) obj3).intValue(), ((Integer) obj4).intValue(), (IBinder) obj5, (ComponentName) obj6, (ActivityId) obj7);
            }
        }, this.mAmInternal, activityRecord.mActivityComponent, Integer.valueOf(activityRecord.mUserId), Integer.valueOf(i), activityRecord.token, componentName, new ActivityId(i2, activityRecord.shareableActivityToken)));
    }

    void startProcessAsync(ActivityRecord activityRecord, boolean z, boolean z2, String str) {
        if (!this.mStartingProcessActivities.contains(activityRecord)) {
            this.mStartingProcessActivities.add(activityRecord);
        } else if (this.mProcessNames.get(activityRecord.processName, activityRecord.info.applicationInfo.uid) != null) {
            return;
        }
        try {
            if (Trace.isTagEnabled(32L)) {
                Trace.traceBegin(32L, "dispatchingStartProcess:" + activityRecord.processName);
            }
            this.mH.sendMessage(PooledLambda.obtainMessage(new HeptConsumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda21
                public final void accept(Object obj, Object obj2, Object obj3, Object obj4, Object obj5, Object obj6, Object obj7) {
                    ((ActivityManagerInternal) obj).startProcess((String) obj2, (ApplicationInfo) obj3, ((Boolean) obj4).booleanValue(), ((Boolean) obj5).booleanValue(), (String) obj6, (ComponentName) obj7);
                }
            }, this.mAmInternal, activityRecord.processName, activityRecord.info.applicationInfo, Boolean.valueOf(z), Boolean.valueOf(z2), str, activityRecord.intent.getComponent()));
        } finally {
            Trace.traceEnd(32L);
        }
    }

    void setBooting(boolean z) {
        this.mAmInternal.setBooting(z);
    }

    boolean isBooting() {
        return this.mAmInternal.isBooting();
    }

    void setBooted(boolean z) {
        this.mAmInternal.setBooted(z);
    }

    boolean isBooted() {
        return this.mAmInternal.isBooted();
    }

    void postFinishBooting(final boolean z, final boolean z2) {
        this.mH.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda26
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$postFinishBooting$14(z, z2);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$postFinishBooting$14(boolean z, boolean z2) {
        if (z) {
            this.mAmInternal.finishBooting();
        }
        if (z2) {
            this.mInternal.enableScreenAfterBoot(isBooted());
        }
    }

    void setHeavyWeightProcess(ActivityRecord activityRecord) {
        this.mHeavyWeightProcess = activityRecord.app;
        this.mH.sendMessage(PooledLambda.obtainMessage(new QuadConsumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda18
            public final void accept(Object obj, Object obj2, Object obj3, Object obj4) {
                ((ActivityTaskManagerService) obj).postHeavyWeightProcessNotification((WindowProcessController) obj2, (Intent) obj3, ((Integer) obj4).intValue());
            }
        }, this, activityRecord.app, activityRecord.intent, Integer.valueOf(activityRecord.mUserId)));
    }

    void clearHeavyWeightProcessIfEquals(WindowProcessController windowProcessController) {
        if (this.mHeavyWeightProcess == null || this.mHeavyWeightProcess != windowProcessController) {
            return;
        }
        this.mHeavyWeightProcess = null;
        this.mH.sendMessage(PooledLambda.obtainMessage(new BiConsumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda17
            @Override // java.util.function.BiConsumer
            public final void accept(Object obj, Object obj2) {
                ((ActivityTaskManagerService) obj).cancelHeavyWeightProcessNotification(((Integer) obj2).intValue());
            }
        }, this, Integer.valueOf(windowProcessController.mUserId)));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void cancelHeavyWeightProcessNotification(int i) {
        INotificationManager service = NotificationManager.getService();
        if (service == null) {
            return;
        }
        try {
            service.cancelNotificationWithTag(PackageManagerService.PLATFORM_PACKAGE_NAME, PackageManagerService.PLATFORM_PACKAGE_NAME, (String) null, 11, i);
        } catch (RemoteException e) {
        } catch (RuntimeException e2) {
            Slog.w("ActivityTaskManager", "Error canceling notification for service", e2);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void postHeavyWeightProcessNotification(WindowProcessController windowProcessController, Intent intent, int i) {
        INotificationManager service;
        if (windowProcessController == null || (service = NotificationManager.getService()) == null) {
            return;
        }
        try {
            Context contextCreatePackageContext = this.mContext.createPackageContext(windowProcessController.mInfo.packageName, 0);
            String string = this.mContext.getString(R.string.foreground_service_apps_in_background, contextCreatePackageContext.getApplicationInfo().loadLabel(contextCreatePackageContext.getPackageManager()));
            try {
                service.enqueueNotificationWithTag(PackageManagerService.PLATFORM_PACKAGE_NAME, PackageManagerService.PLATFORM_PACKAGE_NAME, (String) null, 11, new Notification.Builder(contextCreatePackageContext, SystemNotificationChannels.HEAVY_WEIGHT_APP).setSmallIcon(R.drawable.scrubber_secondary_holo).setWhen(0L).setOngoing(true).setTicker(string).setColor(this.mContext.getColor(R.color.system_notification_accent_color)).setContentTitle(string).setContentText(this.mContext.getText(R.string.foreground_service_multiple_separator)).setContentIntent(PendingIntent.getActivityAsUser(this.mContext, 0, intent, AudioFormat.AAC_ADIF, null, new UserHandle(i))).build(), i);
            } catch (RemoteException e) {
            } catch (RuntimeException e2) {
                Slog.w("ActivityTaskManager", "Error showing notification for heavy-weight app", e2);
            }
        } catch (PackageManager.NameNotFoundException e3) {
            Slog.w("ActivityTaskManager", "Unable to create context for heavy notification", e3);
        }
    }

    IIntentSender getIntentSenderLocked(int i, String str, String str2, int i2, int i3, IBinder iBinder, String str3, int i4, Intent[] intentArr, String[] strArr, int i5, Bundle bundle) {
        ActivityRecord activityRecord;
        if (i != 3) {
            activityRecord = null;
        } else {
            ActivityRecord activityRecordIsInRootTaskLocked = ActivityRecord.isInRootTaskLocked(iBinder);
            if (activityRecordIsInRootTaskLocked == null) {
                Slog.w("ActivityTaskManager", "Failed createPendingResult: activity " + iBinder + " not in any root task");
                return null;
            }
            if (!activityRecordIsInRootTaskLocked.finishing) {
                activityRecord = activityRecordIsInRootTaskLocked;
            } else {
                Slog.w("ActivityTaskManager", "Failed createPendingResult: activity " + activityRecordIsInRootTaskLocked + " is finishing");
                return null;
            }
        }
        PendingIntentRecord intentSender = this.mPendingIntentController.getIntentSender(i, str, str2, i2, i3, iBinder, str3, i4, intentArr, strArr, i5, bundle);
        if (!((i5 & 536870912) != 0) && i == 3) {
            if (activityRecord.pendingResults == null) {
                activityRecord.pendingResults = new HashSet<>();
            }
            activityRecord.pendingResults.add(intentSender.ref);
        }
        return intentSender;
    }

    private void startTimeTrackingFocusedActivityLocked() {
        ActivityRecord topResumedActivity = this.mRootWindowContainer.getTopResumedActivity();
        if (!this.mSleeping && this.mCurAppTimeTracker != null && topResumedActivity != null) {
            this.mCurAppTimeTracker.start(topResumedActivity.packageName);
        }
    }

    private void updateResumedAppTrace(@Nullable ActivityRecord activityRecord) {
        if (Trace.isTagEnabled(32L)) {
            if (this.mTracedResumedActivity != null) {
                Trace.asyncTraceForTrackEnd(32L, "Focused app", System.identityHashCode(this.mTracedResumedActivity));
            }
            if (activityRecord != null) {
                Trace.asyncTraceForTrackBegin(32L, "Focused app", activityRecord.mActivityComponent.flattenToShortString(), System.identityHashCode(activityRecord));
            }
        }
        this.mTracedResumedActivity = activityRecord;
    }

    boolean ensureConfigAndVisibilityAfterUpdate(ActivityRecord activityRecord, int i) {
        Task topDisplayFocusedRootTask;
        if ((activityRecord == null && this.mTaskSupervisor.isRootVisibilityUpdateDeferred()) || (topDisplayFocusedRootTask = this.mRootWindowContainer.getTopDisplayFocusedRootTask()) == null) {
            return true;
        }
        if (i != 0 && activityRecord == null) {
            activityRecord = topDisplayFocusedRootTask.topRunningActivity();
        }
        if (activityRecord == null) {
            return true;
        }
        boolean zEnsureActivityConfiguration = activityRecord.ensureActivityConfiguration();
        this.mRootWindowContainer.ensureActivitiesVisible(activityRecord);
        return zEnsureActivityConfiguration;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$scheduleAppGcsLocked$15() {
        this.mAmInternal.scheduleAppGcs();
    }

    void scheduleAppGcsLocked() {
        this.mH.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda25
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$scheduleAppGcsLocked$15();
            }
        });
    }

    CompatibilityInfo compatibilityInfoForPackageLocked(ApplicationInfo applicationInfo) {
        return this.mCompatModePackages.compatibilityInfoForPackageLocked(applicationInfo);
    }

    IPackageManager getPackageManager() {
        return AppGlobals.getPackageManager();
    }

    PackageManagerInternal getPackageManagerInternalLocked() {
        if (this.mPmInternal == null) {
            this.mPmInternal = (PackageManagerInternal) LocalServices.getService(PackageManagerInternal.class);
        }
        return this.mPmInternal;
    }

    ComponentName getSysUiServiceComponentLocked() {
        if (this.mSysUiServiceComponent == null) {
            this.mSysUiServiceComponent = getPackageManagerInternalLocked().getSystemUiServiceComponent();
        }
        return this.mSysUiServiceComponent;
    }

    PermissionPolicyInternal getPermissionPolicyInternal() {
        if (this.mPermissionPolicyInternal == null) {
            this.mPermissionPolicyInternal = (PermissionPolicyInternal) LocalServices.getService(PermissionPolicyInternal.class);
        }
        return this.mPermissionPolicyInternal;
    }

    StatusBarManagerInternal getStatusBarManagerInternal() {
        if (this.mStatusBarManagerInternal == null) {
            this.mStatusBarManagerInternal = (StatusBarManagerInternal) LocalServices.getService(StatusBarManagerInternal.class);
        }
        return this.mStatusBarManagerInternal;
    }

    WallpaperManagerInternal getWallpaperManagerInternal() {
        if (this.mWallpaperManagerInternal == null) {
            this.mWallpaperManagerInternal = (WallpaperManagerInternal) LocalServices.getService(WallpaperManagerInternal.class);
        }
        return this.mWallpaperManagerInternal;
    }

    AppWarnings getAppWarningsLocked() {
        return this.mAppWarnings;
    }

    Intent getHomeIntent() {
        Intent intent = new Intent(this.mTopAction, this.mTopData != null ? Uri.parse(this.mTopData) : null);
        intent.setComponent(this.mTopComponent);
        intent.addFlags(256);
        if (this.mFactoryTest != 1) {
            return (Intent) CtvManagerInternal.callGeneric(11, "getHomeIntent", intent, new Object[]{intent});
        }
        return intent;
    }

    Intent getSecondaryHomeIntent(String str) {
        Intent intent = new Intent(this.mTopAction, this.mTopData != null ? Uri.parse(this.mTopData) : null);
        boolean z = this.mContext.getResources().getBoolean(R.bool.config_supportsHardwareCamToggle);
        if (str == null || z) {
            intent.setPackage(this.mContext.getResources().getString(R.string.config_pointing_ui_package));
        } else {
            intent.setPackage(str);
        }
        intent.addFlags(256);
        if (this.mFactoryTest != 1) {
            intent.addCategory("android.intent.category.SECONDARY_HOME");
        }
        return intent;
    }

    ApplicationInfo getAppInfoForUser(ApplicationInfo applicationInfo, int i) {
        if (applicationInfo == null) {
            return null;
        }
        ApplicationInfo applicationInfo2 = new ApplicationInfo(applicationInfo);
        applicationInfo2.initForUser(i);
        return applicationInfo2;
    }

    WindowProcessController getProcessController(String str, int i) {
        if (i == 1000) {
            SparseArray sparseArray = (SparseArray) this.mProcessNames.getMap().get(str);
            if (sparseArray == null) {
                return null;
            }
            int size = sparseArray.size();
            for (int i2 = 0; i2 < size; i2++) {
                int iKeyAt = sparseArray.keyAt(i2);
                if (!UserHandle.isApp(iKeyAt) && UserHandle.isSameUser(iKeyAt, i)) {
                    return (WindowProcessController) sparseArray.valueAt(i2);
                }
            }
        }
        return (WindowProcessController) this.mProcessNames.get(str, i);
    }

    WindowProcessController getProcessController(IApplicationThread iApplicationThread) {
        if (iApplicationThread == null) {
            return null;
        }
        IBinder iBinderAsBinder = iApplicationThread.asBinder();
        ArrayMap map = this.mProcessNames.getMap();
        for (int size = map.size() - 1; size >= 0; size--) {
            SparseArray sparseArray = (SparseArray) map.valueAt(size);
            for (int size2 = sparseArray.size() - 1; size2 >= 0; size2--) {
                WindowProcessController windowProcessController = (WindowProcessController) sparseArray.valueAt(size2);
                if (windowProcessController.hasThread() && windowProcessController.getThread().asBinder() == iBinderAsBinder) {
                    return windowProcessController;
                }
            }
        }
        return null;
    }

    WindowProcessController getProcessController(int i, int i2) {
        WindowProcessController process = this.mProcessMap.getProcess(i);
        if (process == null || !UserHandle.isApp(i2) || process.mUid != i2) {
            return null;
        }
        return process;
    }

    @Nullable
    String getPackageNameIfUnique(int i, int i2) {
        WindowProcessController process = this.mProcessMap.getProcess(i2);
        if (process == null || process.mUid != i) {
            Slog.w("ActivityTaskManager", "callingPackage for (uid=" + i + ", pid=" + i2 + ") has no WPC");
            return null;
        }
        List<String> packageList = process.getPackageList();
        if (packageList.size() != 1) {
            Slog.w("ActivityTaskManager", "callingPackage for (uid=" + i + ", pid=" + i2 + ") is ambiguous: " + packageList);
            return null;
        }
        return packageList.get(0);
    }

    boolean hasActiveVisibleWindow(int i) {
        if (this.mVisibleActivityProcessTracker.hasVisibleActivity(i)) {
            return true;
        }
        return this.mActiveUids.hasNonAppVisibleWindow(i);
    }

    boolean isDeviceOwner(int i) {
        return i >= 0 && this.mDeviceOwnerUid == i;
    }

    void setDeviceOwnerUid(int i) {
        this.mDeviceOwnerUid = i;
    }

    boolean isAffiliatedProfileOwner(int i) {
        return i >= 0 && this.mProfileOwnerUids.contains(Integer.valueOf(i)) && DeviceStateCache.getInstance().hasAffiliationWithDevice(UserHandle.getUserId(i));
    }

    void setProfileOwnerUids(Set<Integer> set) {
        this.mProfileOwnerUids = set;
    }

    void saveANRState(ActivityRecord activityRecord, String str) {
        StringWriter stringWriter = new StringWriter();
        final PrintWriter fastPrintWriter = new FastPrintWriter(stringWriter, false, 1024);
        fastPrintWriter.println("  ANR time: " + DateFormat.getDateTimeInstance().format(new Date()));
        if (str != null) {
            fastPrintWriter.println("  Reason: " + str);
        }
        fastPrintWriter.println();
        if (activityRecord != null) {
            Task rootTask = activityRecord.getRootTask();
            if (rootTask != null) {
                rootTask.forAllTaskFragments(new Consumer() { // from class: com.android.server.wm.ActivityTaskManagerService$$ExternalSyntheticLambda20
                    @Override // java.util.function.Consumer
                    public final void accept(Object obj) {
                        ((TaskFragment) obj).dumpInner("  ", fastPrintWriter, true, null);
                    }
                });
                fastPrintWriter.println();
            }
            this.mActivityStartController.dump(fastPrintWriter, "  ", activityRecord.packageName);
            if (this.mActivityStartController.getLastStartActivity() != activityRecord) {
                activityRecord.dump(fastPrintWriter, "  ", true);
            }
        }
        ActivityTaskSupervisor.printThisActivity(fastPrintWriter, this.mRootWindowContainer.getTopResumedActivity(), null, -1, true, "  ResumedActivity: ", null);
        this.mLockTaskController.dump(fastPrintWriter, "  ");
        this.mKeyguardController.dump(fastPrintWriter, "  ");
        fastPrintWriter.println("-------------------------------------------------------------------------------");
        fastPrintWriter.close();
        this.mLastANRState = stringWriter.toString();
    }

    void logAppTooSlow(WindowProcessController windowProcessController, long j, String str) {
    }

    boolean isAssociatedCompanionApp(int i, int i2) {
        Set<Integer> set = this.mCompanionAppUidsMap.get(Integer.valueOf(i));
        if (set == null) {
            return false;
        }
        return set.contains(Integer.valueOf(i2));
    }

    public boolean onTransact(int i, Parcel parcel, Parcel parcel2, int i2) throws RemoteException {
        try {
            return super.onTransact(i, parcel, parcel2, i2);
        } catch (RuntimeException e) {
            throw logAndRethrowRuntimeExceptionOnTransact("ActivityTaskManager", e);
        }
    }

    static RuntimeException logAndRethrowRuntimeExceptionOnTransact(String str, RuntimeException runtimeException) {
        if (!(runtimeException instanceof SecurityException)) {
            Slog.w("ActivityTaskManager", str + " onTransact aborts UID:" + Binder.getCallingUid() + " PID:" + Binder.getCallingPid(), runtimeException);
            throw runtimeException;
        }
        throw runtimeException;
    }

    public void setRunningRemoteTransitionDelegate(IApplicationThread iApplicationThread) {
        TransitionController transitionController = getTransitionController();
        if (iApplicationThread != null && transitionController.mRemotePlayer.reportRunning(iApplicationThread)) {
            return;
        }
        this.mAmInternal.enforceCallingPermission("android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS", "setRunningRemoteTransition");
        int callingPid = Binder.getCallingPid();
        int callingUid = Binder.getCallingUid();
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                WindowProcessController processController = getProcessController(callingPid, callingUid);
                if (processController == null || !processController.isRunningRemoteTransition()) {
                    String str = "Can't call setRunningRemoteTransition from a process (pid=" + callingPid + " uid=" + callingUid + ") which isn't itself running a remote transition.";
                    Slog.e("ActivityTaskManager", str);
                    throw new SecurityException(str);
                }
                WindowProcessController processController2 = getProcessController(iApplicationThread);
                if (processController2 == null) {
                    Slog.w("ActivityTaskManager", "setRunningRemoteTransition: no process for " + iApplicationThread);
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return;
                }
                transitionController.mRemotePlayer.update(processController2, true, false);
                WindowManagerService.resetPriorityAfterLockedSection();
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
    }

    public void registerScreenCaptureObserver(IBinder iBinder, IScreenCaptureObserver iScreenCaptureObserver) {
        this.mAmInternal.enforceCallingPermission("android.permission.DETECT_SCREEN_CAPTURE", "registerScreenCaptureObserver");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                ActivityRecord activityRecordForTokenLocked = ActivityRecord.forTokenLocked(iBinder);
                if (activityRecordForTokenLocked != null) {
                    activityRecordForTokenLocked.registerCaptureObserver(iScreenCaptureObserver);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    public void unregisterScreenCaptureObserver(IBinder iBinder, IScreenCaptureObserver iScreenCaptureObserver) {
        this.mAmInternal.enforceCallingPermission("android.permission.DETECT_SCREEN_CAPTURE", "unregisterScreenCaptureObserver");
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                ActivityRecord activityRecordForTokenLocked = ActivityRecord.forTokenLocked(iBinder);
                if (activityRecordForTokenLocked != null) {
                    activityRecordForTokenLocked.unregisterCaptureObserver(iScreenCaptureObserver);
                }
            } finally {
                WindowManagerService.resetPriorityAfterLockedSection();
            }
        }
    }

    void registerCompatScaleProvider(int i, @NonNull CompatScaleProvider compatScaleProvider) {
        this.mCompatModePackages.registerCompatScaleProvider(i, compatScaleProvider);
    }

    void unregisterCompatScaleProvider(int i) {
        this.mCompatModePackages.unregisterCompatScaleProvider(i);
    }

    boolean instrumentationSourceHasPermission(int i, String str) {
        WindowProcessController process;
        WindowManagerGlobalLock windowManagerGlobalLock = this.mGlobalLock;
        WindowManagerService.boostPriorityForLockedSection();
        synchronized (windowManagerGlobalLock) {
            try {
                process = this.mProcessMap.getProcess(i);
            } catch (Throwable th) {
                WindowManagerService.resetPriorityAfterLockedSection();
                throw th;
            }
        }
        WindowManagerService.resetPriorityAfterLockedSection();
        return process != null && process.isInstrumenting() && checkPermission(str, -1, process.getInstrumentationSourceUid()) == 0;
    }

    private SafeActivityOptions createSafeActivityOptionsWithBalAllowed(@Nullable ActivityOptions activityOptions) {
        if (activityOptions == null) {
            activityOptions = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(1);
        } else if (activityOptions.getPendingIntentBackgroundActivityStartMode() == 0) {
            activityOptions.setPendingIntentBackgroundActivityStartMode(1);
        }
        return new SafeActivityOptions(activityOptions);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public SafeActivityOptions createSafeActivityOptionsWithBalAllowed(@Nullable Bundle bundle) {
        return createSafeActivityOptionsWithBalAllowed(ActivityOptions.fromBundle(bundle));
    }

    final class H extends Handler {
        static final int ADD_WAKEFULNESS_ANIMATING_REASON = 5;
        static final int END_POWER_MODE_UNKNOWN_VISIBILITY_MSG = 3;
        static final int FIRST_ACTIVITY_TASK_MSG = 100;
        static final int FIRST_SUPERVISOR_TASK_MSG = 200;
        static final int REMOVE_WAKEFULNESS_ANIMATING_REASON = 6;
        static final int REPORT_TIME_TRACKER_MSG = 1;
        static final int RESUME_FG_APP_SWITCH_MSG = 4;

        H(Looper looper) {
            super(looper);
        }

        @Override // android.os.Handler
        public void handleMessage(Message message) {
            switch (message.what) {
                case 1:
                    ((AppTimeTracker) message.obj).deliverResult(ActivityTaskManagerService.this.mContext);
                    return;
                case 2:
                default:
                    return;
                case 3:
                    WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
                    WindowManagerService.boostPriorityForLockedSection();
                    synchronized (windowManagerGlobalLock) {
                        try {
                            ActivityTaskManagerService.this.mRetainPowerModeAndTopProcessState = false;
                            ActivityTaskManagerService.this.endPowerMode(4);
                            if (ActivityTaskManagerService.this.mTopApp != null && ActivityTaskManagerService.this.mTopProcessState == 12) {
                                ActivityTaskManagerService.this.mTopApp.updateProcessInfo(false, false, true, false);
                            }
                        } finally {
                            WindowManagerService.resetPriorityAfterLockedSection();
                        }
                        break;
                    }
                    return;
                case 4:
                    WindowManagerGlobalLock windowManagerGlobalLock2 = ActivityTaskManagerService.this.mGlobalLock;
                    WindowManagerService.boostPriorityForLockedSection();
                    synchronized (windowManagerGlobalLock2) {
                        try {
                            if (ActivityTaskManagerService.this.mAppSwitchesState == 0) {
                                ActivityTaskManagerService.this.mAppSwitchesState = 1;
                            }
                        } finally {
                            WindowManagerService.resetPriorityAfterLockedSection();
                        }
                        break;
                    }
                    return;
                case 5:
                    WindowProcessController windowProcessController = (WindowProcessController) message.obj;
                    WindowManagerGlobalLock windowManagerGlobalLock3 = ActivityTaskManagerService.this.mGlobalLock;
                    WindowManagerService.boostPriorityForLockedSection();
                    synchronized (windowManagerGlobalLock3) {
                        try {
                            windowProcessController.addAnimatingReason(2);
                        } finally {
                            WindowManagerService.resetPriorityAfterLockedSection();
                        }
                        break;
                    }
                    return;
                case 6:
                    WindowProcessController windowProcessController2 = (WindowProcessController) message.obj;
                    WindowManagerGlobalLock windowManagerGlobalLock4 = ActivityTaskManagerService.this.mGlobalLock;
                    WindowManagerService.boostPriorityForLockedSection();
                    synchronized (windowManagerGlobalLock4) {
                        try {
                            windowProcessController2.removeAnimatingReason(2);
                        } catch (Throwable th) {
                            WindowManagerService.resetPriorityAfterLockedSection();
                            throw th;
                        }
                        break;
                    }
                    WindowManagerService.resetPriorityAfterLockedSection();
                    Trace.instant(32L, "finishWakefulnessAnimating");
                    return;
            }
        }
    }

    final class UiHandler extends Handler {
        static final int DISMISS_DIALOG_UI_MSG = 1;

        public UiHandler() {
            super(UiThread.get().getLooper(), null, true);
        }

        @Override // android.os.Handler
        public void handleMessage(Message message) {
            switch (message.what) {
                case 1:
                    ((Dialog) message.obj).dismiss();
                    break;
            }
        }
    }

    final class LocalService extends ActivityTaskManagerInternal {
        LocalService() {
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public ActivityTaskManagerInternal.SleepTokenAcquirer createSleepTokenAcquirer(@NonNull String str) {
            Objects.requireNonNull(str);
            return ActivityTaskManagerService.this.new SleepTokenAcquirerImpl(str);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public ComponentName getHomeActivityForUser(int i) {
            ComponentName componentName;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityRecord defaultDisplayHomeActivityForUser = ActivityTaskManagerService.this.mRootWindowContainer.getDefaultDisplayHomeActivityForUser(i);
                    componentName = defaultDisplayHomeActivityForUser == null ? null : defaultDisplayHomeActivityForUser.mActivityComponent;
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return componentName;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onLocalVoiceInteractionStarted(IBinder iBinder, IVoiceInteractionSession iVoiceInteractionSession, IVoiceInteractor iVoiceInteractor) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.onLocalVoiceInteractionStartedLocked(iBinder, iVoiceInteractionSession, iVoiceInteractor);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public List<ActivityAssistInfo> getTopVisibleActivities() {
            List<ActivityAssistInfo> topVisibleActivities;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    topVisibleActivities = ActivityTaskManagerService.this.mRootWindowContainer.getTopVisibleActivities();
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return topVisibleActivities;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean hasResumedActivity(int i) {
            return ActivityTaskManagerService.this.mVisibleActivityProcessTracker.hasResumedActivity(i);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setBackgroundActivityStartCallback(@Nullable BackgroundActivityStartCallback backgroundActivityStartCallback) {
            ActivityTaskManagerService.this.mBackgroundActivityStartCallback = backgroundActivityStartCallback;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setAccessibilityServiceUids(IntArray intArray) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mAccessibilityServiceUids = intArray.toArray();
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public int startActivitiesAsPackage(String str, @Nullable String str2, int i, Intent[] intentArr, Bundle bundle) {
            int i2;
            Objects.requireNonNull(intentArr, "intents");
            String[] strArr = new String[intentArr.length];
            long jClearCallingIdentity = Binder.clearCallingIdentity();
            for (int i3 = 0; i3 < intentArr.length; i3++) {
                try {
                    try {
                        strArr[i3] = intentArr[i3].resolveTypeIfNeeded(ActivityTaskManagerService.this.mContext.getContentResolver());
                    } catch (Throwable th) {
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        throw th;
                    }
                } catch (RemoteException e) {
                }
            }
            try {
                int packageUid = AppGlobals.getPackageManager().getPackageUid(str, 268435456L, i);
                Binder.restoreCallingIdentity(jClearCallingIdentity);
                i2 = packageUid;
            } catch (RemoteException e2) {
                Binder.restoreCallingIdentity(jClearCallingIdentity);
                i2 = 0;
            }
            return ActivityTaskManagerService.this.getActivityStartController().startActivitiesInPackage(i2, str, str2, intentArr, strArr, null, SafeActivityOptions.fromBundle(bundle), i, false, null, BackgroundStartPrivileges.NONE);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public int startActivitiesInPackage(int i, int i2, int i3, String str, @Nullable String str2, Intent[] intentArr, String[] strArr, IBinder iBinder, SafeActivityOptions safeActivityOptions, int i4, boolean z, PendingIntentRecord pendingIntentRecord, BackgroundStartPrivileges backgroundStartPrivileges) {
            ActivityTaskManagerService.this.assertPackageMatchesCallingUid(str);
            return ActivityTaskManagerService.this.getActivityStartController().startActivitiesInPackage(i, i2, i3, str, str2, intentArr, strArr, iBinder, safeActivityOptions, i4, z, pendingIntentRecord, backgroundStartPrivileges);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public int startActivityInPackage(int i, int i2, int i3, String str, @Nullable String str2, Intent intent, String str3, IBinder iBinder, String str4, int i4, int i5, SafeActivityOptions safeActivityOptions, int i6, Task task, String str5, boolean z, PendingIntentRecord pendingIntentRecord, BackgroundStartPrivileges backgroundStartPrivileges) {
            ActivityTaskManagerService.this.assertPackageMatchesCallingUid(str);
            return ActivityTaskManagerService.this.getActivityStartController().startActivityInPackage(i, i2, i3, str, str2, intent, str3, iBinder, str4, i4, i5, safeActivityOptions, i6, task, str5, z, pendingIntentRecord, backgroundStartPrivileges);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public int startActivityAsUser(IApplicationThread iApplicationThread, String str, @Nullable String str2, Intent intent, @Nullable IBinder iBinder, int i, Bundle bundle, int i2) {
            return ActivityTaskManagerService.this.startActivityAsUser(iApplicationThread, str, str2, intent, intent.resolveTypeIfNeeded(ActivityTaskManagerService.this.mContext.getContentResolver()), iBinder, null, 0, i, null, bundle, i2, false);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public int startActivityWithScreenshot(@NonNull Intent intent, @NonNull String str, int i, int i2, @Nullable IBinder iBinder, @Nullable Bundle bundle, int i3) {
            return ActivityTaskManagerService.this.getActivityStartController().obtainStarter(intent, "startActivityWithScreenshot").setCallingUid(i).setCallingPid(i2).setCallingPackage(str).setResultTo(iBinder).setActivityOptions(ActivityTaskManagerService.this.createSafeActivityOptionsWithBalAllowed(bundle)).setRealCallingUid(Binder.getCallingUid()).setUserId(ActivityTaskManagerService.this.getActivityStartController().checkTargetUser(i3, false, Binder.getCallingPid(), Binder.getCallingUid(), "startActivityWithScreenshot")).setBackgroundStartPrivileges(BackgroundStartPrivileges.ALLOW_BAL).setFreezeScreen(true).execute();
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setVr2dDisplayId(int i) {
            if (ProtoLogImpl_55917890.Cache.WM_DEBUG_TASKS_enabled[0]) {
                ProtoLogImpl_55917890.d(ProtoLogGroup.WM_DEBUG_TASKS, -1123414663662718691L, 1, null, Long.valueOf(i));
            }
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mVr2dDisplayId = i;
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public int getDisplayId(IBinder iBinder) {
            int displayId;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityRecord activityRecordForTokenLocked = ActivityRecord.forTokenLocked(iBinder);
                    if (activityRecordForTokenLocked == null) {
                        throw new IllegalArgumentException("getDisplayId: No activity record matching token=" + iBinder);
                    }
                    displayId = activityRecordForTokenLocked.getDisplayId();
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            return displayId;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void registerScreenObserver(ActivityTaskManagerInternal.ScreenObserver screenObserver) {
            ActivityTaskManagerService.this.mScreenObservers.add(screenObserver);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void unregisterScreenObserver(ActivityTaskManagerInternal.ScreenObserver screenObserver) {
            ActivityTaskManagerService.this.mScreenObservers.remove(screenObserver);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean isCallerRecents(int i) {
            return ActivityTaskManagerService.this.isCallerRecents(i);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean isRecentsComponentHomeActivity(int i) {
            return ActivityTaskManagerService.this.getRecentTasks().isRecentsComponentHomeActivity(i);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean checkCanCloseSystemDialogs(int i, int i2, @Nullable String str) {
            return ActivityTaskManagerService.this.checkCanCloseSystemDialogs(i, i2, str);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean canCloseSystemDialogs(int i, int i2) {
            return ActivityTaskManagerService.this.canCloseSystemDialogs(i, i2);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void notifyActiveVoiceInteractionServiceChanged(ComponentName componentName) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mActiveVoiceInteractionServiceComponent = componentName;
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void notifyActiveDreamChanged(@Nullable ComponentName componentName) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mActiveDreamComponent = componentName;
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public IAppTask startDreamActivity(@NonNull Intent intent, int i, int i2) {
            return ActivityTaskManagerService.this.startDreamActivityInternal(intent, i, i2);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setAllowAppSwitches(@NonNull String str, int i, int i2) {
            if (!ActivityTaskManagerService.this.mAmInternal.isUserRunning(i2, 1)) {
                return;
            }
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ArrayMap<String, Integer> arrayMap = ActivityTaskManagerService.this.mAllowAppSwitchUids.get(i2);
                    if (arrayMap == null) {
                        if (i < 0) {
                            return;
                        }
                        arrayMap = new ArrayMap<>();
                        ActivityTaskManagerService.this.mAllowAppSwitchUids.put(i2, arrayMap);
                    }
                    if (i < 0) {
                        arrayMap.remove(str);
                    } else {
                        arrayMap.put(str, Integer.valueOf(i));
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onUserStopped(int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.getRecentTasks().unloadUserDataFromMemoryLocked(i);
                    ActivityTaskManagerService.this.mAllowAppSwitchUids.remove(i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean isGetTasksAllowed(String str, int i, int i2) {
            return ActivityTaskManagerService.this.isGetTasksAllowed(str, i, i2);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onProcessAdded(WindowProcessController windowProcessController) {
            synchronized (ActivityTaskManagerService.this.mGlobalLockWithoutBoost) {
                ActivityTaskManagerService.this.mProcessNames.put(windowProcessController.mName, windowProcessController.mUid, windowProcessController);
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onProcessRemoved(String str, int i) {
            synchronized (ActivityTaskManagerService.this.mGlobalLockWithoutBoost) {
                try {
                    WindowProcessController windowProcessController = (WindowProcessController) ActivityTaskManagerService.this.mProcessNames.remove(str, i);
                    if (windowProcessController != null && !ActivityTaskManagerService.this.mStartingProcessActivities.isEmpty()) {
                        for (int size = ActivityTaskManagerService.this.mStartingProcessActivities.size() - 1; size >= 0; size--) {
                            ActivityRecord activityRecord = ActivityTaskManagerService.this.mStartingProcessActivities.get(size);
                            if (i == activityRecord.info.applicationInfo.uid && str.equals(activityRecord.processName)) {
                                Slog.w("ActivityTaskManager", windowProcessController + " is removed with pending start " + activityRecord);
                                ActivityTaskManagerService.this.mStartingProcessActivities.remove(size);
                                if (activityRecord.isVisibleRequested()) {
                                    activityRecord.finishIfPossible("starting-proc-removed", false);
                                }
                            }
                        }
                    }
                } catch (Throwable th) {
                    throw th;
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onCleanUpApplicationRecord(WindowProcessController windowProcessController) {
            synchronized (ActivityTaskManagerService.this.mGlobalLockWithoutBoost) {
                try {
                    if (windowProcessController == ActivityTaskManagerService.this.mHomeProcess) {
                        ActivityTaskManagerService.this.mHomeProcess = null;
                    }
                    if (windowProcessController == ActivityTaskManagerService.this.mPreviousProcess) {
                        ActivityTaskManagerService.this.mPreviousProcess = null;
                    }
                } catch (Throwable th) {
                    throw th;
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public int getTopProcessState() {
            if (ActivityTaskManagerService.this.mRetainPowerModeAndTopProcessState) {
                return 2;
            }
            return ActivityTaskManagerService.this.mTopProcessState;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean useTopSchedGroupForTopProcess() {
            return ActivityTaskManagerService.this.mDemoteTopAppReasons == 0;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void clearHeavyWeightProcessIfEquals(WindowProcessController windowProcessController) {
            synchronized (ActivityTaskManagerService.this.mGlobalLockWithoutBoost) {
                ActivityTaskManagerService.this.clearHeavyWeightProcessIfEquals(windowProcessController);
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void finishHeavyWeightApp() {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ActivityTaskManagerService.this.mHeavyWeightProcess != null) {
                        ActivityTaskManagerService.this.mHeavyWeightProcess.finishActivities();
                    }
                    ActivityTaskManagerService.this.clearHeavyWeightProcessIfEquals(ActivityTaskManagerService.this.mHeavyWeightProcess);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean isSleeping() {
            return ActivityTaskManagerService.this.mSleeping;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean isShuttingDown() {
            return ActivityTaskManagerService.this.mShuttingDown;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean shuttingDown(boolean z, int i) {
            boolean zShutdownLocked;
            ActivityTaskManagerService.this.mShuttingDown = true;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mRootWindowContainer.prepareForShutdown();
                    ActivityTaskManagerService.this.updateEventDispatchingLocked(z);
                    ActivityTaskManagerService.this.notifyTaskPersisterLocked(null, true);
                    zShutdownLocked = ActivityTaskManagerService.this.mTaskSupervisor.shutdownLocked(i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return zShutdownLocked;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void enableScreenAfterBoot(boolean z) {
            com.android.server.am.EventLogTags.writeBootProgressEnableScreen(SystemClock.uptimeMillis());
            ActivityTaskManagerService.this.mWindowManager.enableScreenAfterBoot();
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.updateEventDispatchingLocked(z);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean showStrictModeViolationDialog() {
            boolean z;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    z = (!ActivityTaskManagerService.this.mShowDialogs || ActivityTaskManagerService.this.mSleeping || ActivityTaskManagerService.this.mShuttingDown) ? false : true;
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return z;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void showSystemReadyErrorDialogsIfNeeded() {
            if (Trace.isTagEnabled(32L)) {
                Trace.traceBegin(32L, "showSystemReadyErrorDialogs");
            }
            boolean zIsBuildConsistent = Build.isBuildConsistent();
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    try {
                        if (AppGlobals.getPackageManager().hasSystemUidErrors()) {
                            Slog.e("ActivityTaskManager", "UIDs on the system are inconsistent, you need to wipe your data partition or your device will be unstable.");
                            ActivityTaskManagerService.this.mUiHandler.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$LocalService$$ExternalSyntheticLambda1
                                @Override // java.lang.Runnable
                                public final void run() {
                                    this.f$0.lambda$showSystemReadyErrorDialogsIfNeeded$0();
                                }
                            });
                        }
                    } catch (Throwable th) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        throw th;
                    }
                } catch (RemoteException e) {
                }
                if (!zIsBuildConsistent) {
                    Slog.e("ActivityTaskManager", "Build fingerprint is not consistent, warning user");
                    ActivityTaskManagerService.this.mUiHandler.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$LocalService$$ExternalSyntheticLambda2
                        @Override // java.lang.Runnable
                        public final void run() {
                            this.f$0.lambda$showSystemReadyErrorDialogsIfNeeded$1();
                        }
                    });
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
            Trace.traceEnd(32L);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$showSystemReadyErrorDialogsIfNeeded$0() {
            if (ActivityTaskManagerService.this.mShowDialogs) {
                BaseErrorDialog baseErrorDialog = new BaseErrorDialog(ActivityTaskManagerService.this.mUiContext);
                baseErrorDialog.getWindow().setType(2010);
                baseErrorDialog.setCancelable(false);
                baseErrorDialog.setTitle(ActivityTaskManagerService.this.mUiContext.getText(R.string.aerr_process));
                baseErrorDialog.setMessage(ActivityTaskManagerService.this.mUiContext.getText(R.string.sensor_privacy_start_use_camera_notification_content_title));
                baseErrorDialog.setButton(-1, ActivityTaskManagerService.this.mUiContext.getText(R.string.ok), ActivityTaskManagerService.this.mUiHandler.obtainMessage(1, baseErrorDialog));
                baseErrorDialog.show();
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$showSystemReadyErrorDialogsIfNeeded$1() {
            if (ActivityTaskManagerService.this.mShowDialogs) {
                BaseErrorDialog baseErrorDialog = new BaseErrorDialog(ActivityTaskManagerService.this.mUiContext);
                baseErrorDialog.getWindow().setType(2010);
                baseErrorDialog.setCancelable(false);
                baseErrorDialog.setTitle(ActivityTaskManagerService.this.mUiContext.getText(R.string.aerr_process));
                baseErrorDialog.setMessage(ActivityTaskManagerService.this.mUiContext.getText(R.string.sensor_privacy_notification_channel_label));
                baseErrorDialog.setButton(-1, ActivityTaskManagerService.this.mUiContext.getText(R.string.ok), ActivityTaskManagerService.this.mUiHandler.obtainMessage(1, baseErrorDialog));
                baseErrorDialog.show();
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onProcessMapped(int i, WindowProcessController windowProcessController) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mProcessMap.put(i, windowProcessController);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onProcessUnMapped(int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mProcessMap.remove(i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onPackageDataCleared(String str, int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mCompatModePackages.handlePackageDataClearedLocked(str);
                    ActivityTaskManagerService.this.mAppWarnings.onPackageDataCleared(str, i);
                    ActivityTaskManagerService.this.mPackageConfigPersister.onPackageDataCleared(str, i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onPackageUninstalled(String str, int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mAppWarnings.onPackageUninstalled(str, i);
                    ActivityTaskManagerService.this.mCompatModePackages.handlePackageUninstalledLocked(str);
                    ActivityTaskManagerService.this.mPackageConfigPersister.onPackageUninstall(str, i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onPackageAdded(String str, boolean z) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mCompatModePackages.handlePackageAddedLocked(str, z);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onPackageReplaced(ApplicationInfo applicationInfo) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ActivityTaskManagerService.this.mRootWindowContainer == null) {
                        return;
                    }
                    ActivityTaskManagerService.this.mRootWindowContainer.updateActivityApplicationInfo(applicationInfo);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public CompatibilityInfo compatibilityInfoForPackage(ApplicationInfo applicationInfo) {
            CompatibilityInfo compatibilityInfoCompatibilityInfoForPackageLocked;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    compatibilityInfoCompatibilityInfoForPackageLocked = ActivityTaskManagerService.this.compatibilityInfoForPackageLocked(applicationInfo);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return compatibilityInfoCompatibilityInfoForPackageLocked;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void sendActivityResult(int i, IBinder iBinder, String str, int i2, int i3, Intent intent) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityRecord activityRecordIsInRootTaskLocked = ActivityRecord.isInRootTaskLocked(iBinder);
                    if (activityRecordIsInRootTaskLocked == null || activityRecordIsInRootTaskLocked.getRootTask() == null) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return;
                    }
                    WindowManagerService.resetPriorityAfterLockedSection();
                    NeededUriGrants neededUriGrantsCollectGrants = ActivityTaskManagerService.this.collectGrants(intent, activityRecordIsInRootTaskLocked);
                    WindowManagerGlobalLock windowManagerGlobalLock2 = ActivityTaskManagerService.this.mGlobalLock;
                    WindowManagerService.boostPriorityForLockedSection();
                    synchronized (windowManagerGlobalLock2) {
                        try {
                            activityRecordIsInRootTaskLocked.sendResult(i, str, i2, i3, intent, new Binder(), neededUriGrantsCollectGrants);
                        } finally {
                            WindowManagerService.resetPriorityAfterLockedSection();
                        }
                    }
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void clearPendingResultForActivity(IBinder iBinder, WeakReference<PendingIntentRecord> weakReference) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityRecord activityRecordIsInRootTaskLocked = ActivityRecord.isInRootTaskLocked(iBinder);
                    if (activityRecordIsInRootTaskLocked != null && activityRecordIsInRootTaskLocked.pendingResults != null) {
                        activityRecordIsInRootTaskLocked.pendingResults.remove(weakReference);
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public ComponentName getActivityName(IBinder iBinder) {
            ComponentName component;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityRecord activityRecordIsInRootTaskLocked = ActivityRecord.isInRootTaskLocked(iBinder);
                    component = activityRecordIsInRootTaskLocked != null ? activityRecordIsInRootTaskLocked.intent.getComponent() : null;
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return component;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public ActivityTaskManagerInternal.ActivityTokens getAttachedNonFinishingActivityForTask(int i, IBinder iBinder) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Task taskAnyTaskForId = ActivityTaskManagerService.this.mRootWindowContainer.anyTaskForId(i, 0);
                    if (taskAnyTaskForId == null) {
                        Slog.w("ActivityTaskManager", "getApplicationThreadForTopActivity failed: Requested task not found");
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return null;
                    }
                    final ArrayList arrayList = new ArrayList();
                    taskAnyTaskForId.forAllActivities(new Consumer() { // from class: com.android.server.wm.ActivityTaskManagerService$LocalService$$ExternalSyntheticLambda0
                        @Override // java.util.function.Consumer
                        public final void accept(Object obj) {
                            ActivityTaskManagerService.LocalService.lambda$getAttachedNonFinishingActivityForTask$2(arrayList, (ActivityRecord) obj);
                        }
                    });
                    if (arrayList.size() <= 0) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return null;
                    }
                    if (iBinder != null || !((ActivityRecord) arrayList.get(0)).attachedToProcess()) {
                        for (int i2 = 0; i2 < arrayList.size(); i2++) {
                            ActivityRecord activityRecord = (ActivityRecord) arrayList.get(i2);
                            if (activityRecord.shareableActivityToken == iBinder && activityRecord.attachedToProcess()) {
                                ActivityTaskManagerInternal.ActivityTokens activityTokens = new ActivityTaskManagerInternal.ActivityTokens(activityRecord.token, activityRecord.assistToken, activityRecord.app.getThread(), activityRecord.shareableActivityToken, activityRecord.getUid());
                                WindowManagerService.resetPriorityAfterLockedSection();
                                return activityTokens;
                            }
                        }
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return null;
                    }
                    ActivityRecord activityRecord2 = (ActivityRecord) arrayList.get(0);
                    ActivityTaskManagerInternal.ActivityTokens activityTokens2 = new ActivityTaskManagerInternal.ActivityTokens(activityRecord2.token, activityRecord2.assistToken, activityRecord2.app.getThread(), activityRecord2.shareableActivityToken, activityRecord2.getUid());
                    WindowManagerService.resetPriorityAfterLockedSection();
                    return activityTokens2;
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ void lambda$getAttachedNonFinishingActivityForTask$2(List list, ActivityRecord activityRecord) {
            if (!activityRecord.finishing) {
                list.add(activityRecord);
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public IIntentSender getIntentSender(int i, String str, @Nullable String str2, int i2, int i3, IBinder iBinder, String str3, int i4, Intent[] intentArr, String[] strArr, int i5, Bundle bundle) {
            IIntentSender intentSenderLocked;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    intentSenderLocked = ActivityTaskManagerService.this.getIntentSenderLocked(i, str, str2, i2, i3, iBinder, str3, i4, intentArr, strArr, i5, bundle);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return intentSenderLocked;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public ActivityServiceConnectionsHolder getServiceConnectionsHolder(IBinder iBinder) {
            ActivityRecord activityRecordForToken = ActivityRecord.forToken(iBinder);
            if (activityRecordForToken == null || !activityRecordForToken.inHistory) {
                return null;
            }
            return activityRecordForToken.getOrCreateServiceConnectionsHolder();
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public Intent getHomeIntent() {
            Intent homeIntent;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    homeIntent = ActivityTaskManagerService.this.getHomeIntent();
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return homeIntent;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean startHomeActivity(int i, String str) {
            boolean zStartHomeOnDisplay;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    zStartHomeOnDisplay = ActivityTaskManagerService.this.mRootWindowContainer.startHomeOnDisplay(i, str, 0);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return zStartHomeOnDisplay;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean startHomeOnDisplay(int i, String str, int i2, boolean z, boolean z2) {
            boolean zStartHomeOnDisplay;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    zStartHomeOnDisplay = ActivityTaskManagerService.this.mRootWindowContainer.startHomeOnDisplay(i, str, i2, z, z2);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return zStartHomeOnDisplay;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean startHomeOnAllDisplays(int i, String str) {
            boolean zStartHomeOnAllDisplays;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    zStartHomeOnAllDisplays = ActivityTaskManagerService.this.mRootWindowContainer.startHomeOnAllDisplays(i, str);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return zStartHomeOnAllDisplays;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void updateTopComponentForFactoryTest() {
            final CharSequence text;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ActivityTaskManagerService.this.mFactoryTest != 1) {
                        return;
                    }
                    ResolveInfo resolveInfoResolveActivity = ActivityTaskManagerService.this.mContext.getPackageManager().resolveActivity(new Intent("android.intent.action.FACTORY_TEST"), 1024);
                    if (resolveInfoResolveActivity != null) {
                        ActivityInfo activityInfo = resolveInfoResolveActivity.activityInfo;
                        ApplicationInfo applicationInfo = activityInfo.applicationInfo;
                        if ((1 & applicationInfo.flags) != 0) {
                            ActivityTaskManagerService.this.mTopAction = "android.intent.action.FACTORY_TEST";
                            ActivityTaskManagerService.this.mTopData = null;
                            ActivityTaskManagerService.this.mTopComponent = new ComponentName(applicationInfo.packageName, activityInfo.name);
                            text = null;
                        } else {
                            text = ActivityTaskManagerService.this.mContext.getResources().getText(R.string.face_acquired_pan_too_extreme);
                        }
                    } else {
                        text = ActivityTaskManagerService.this.mContext.getResources().getText(R.string.face_acquired_obscured);
                    }
                    if (text == null) {
                        return;
                    }
                    ActivityTaskManagerService.this.mTopAction = null;
                    ActivityTaskManagerService.this.mTopData = null;
                    ActivityTaskManagerService.this.mTopComponent = null;
                    ActivityTaskManagerService.this.mUiHandler.post(new Runnable() { // from class: com.android.server.wm.ActivityTaskManagerService$LocalService$$ExternalSyntheticLambda3
                        @Override // java.lang.Runnable
                        public final void run() {
                            this.f$0.lambda$updateTopComponentForFactoryTest$3(text);
                        }
                    });
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$updateTopComponentForFactoryTest$3(CharSequence charSequence) {
            new FactoryErrorDialog(ActivityTaskManagerService.this.mUiContext, charSequence).show();
            ActivityTaskManagerService.this.mAmInternal.ensureBootCompleted();
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void handleAppDied(WindowProcessController windowProcessController, boolean z, Runnable runnable) {
            synchronized (ActivityTaskManagerService.this.mGlobalLockWithoutBoost) {
                try {
                    ActivityTaskManagerService.this.mTaskSupervisor.beginDeferResume();
                    try {
                        boolean zHandleAppDied = windowProcessController.handleAppDied();
                        ActivityTaskManagerService.this.mTaskSupervisor.endDeferResume();
                        if (!z && zHandleAppDied) {
                            ActivityTaskManagerService.this.deferWindowLayout();
                            try {
                                ActivityTaskManagerService.this.mRootWindowContainer.ensureVisibilityOnVisibleActivityDiedOrCrashed("handleAppDied");
                                ActivityTaskManagerService.this.continueWindowLayout();
                            } catch (Throwable th) {
                                ActivityTaskManagerService.this.continueWindowLayout();
                                throw th;
                            }
                        }
                    } catch (Throwable th2) {
                        ActivityTaskManagerService.this.mTaskSupervisor.endDeferResume();
                        throw th2;
                    }
                } catch (Throwable th3) {
                    throw th3;
                }
            }
            if (windowProcessController.isInstrumenting()) {
                runnable.run();
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void closeSystemDialogs(String str) {
            ActivityTaskManagerService.enforceNotIsolatedCaller("closeSystemDialogs");
            int callingPid = Binder.getCallingPid();
            int callingUid = Binder.getCallingUid();
            if (checkCanCloseSystemDialogs(callingPid, callingUid, null)) {
                long jClearCallingIdentity = Binder.clearCallingIdentity();
                try {
                    WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
                    WindowManagerService.boostPriorityForLockedSection();
                    synchronized (windowManagerGlobalLock) {
                        if (callingUid >= 10000) {
                            try {
                                WindowProcessController process = ActivityTaskManagerService.this.mProcessMap.getProcess(callingPid);
                                if (!process.isPerceptible()) {
                                    Slog.w("ActivityTaskManager", "Ignoring closeSystemDialogs " + str + " from background process " + process);
                                    WindowManagerService.resetPriorityAfterLockedSection();
                                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                                    return;
                                }
                            } catch (Throwable th) {
                                WindowManagerService.resetPriorityAfterLockedSection();
                                throw th;
                            }
                        }
                        ActivityTaskManagerService.this.mWindowManager.closeSystemDialogs(str);
                        ActivityTaskManagerService.this.mRootWindowContainer.closeSystemDialogActivities(str);
                        WindowManagerService.resetPriorityAfterLockedSection();
                        ActivityTaskManagerService.this.mAmInternal.broadcastCloseSystemDialogs(str);
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                    }
                } catch (Throwable th2) {
                    Binder.restoreCallingIdentity(jClearCallingIdentity);
                    throw th2;
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void cleanupDisabledPackageComponents(String str, Set<String> set, int i, boolean z) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ActivityTaskManagerService.this.mRootWindowContainer == null) {
                        return;
                    }
                    if (ActivityTaskManagerService.this.mRootWindowContainer.finishDisabledPackageActivities(str, set, true, false, i, false) && z) {
                        ActivityTaskManagerService.this.mRootWindowContainer.resumeFocusedTasksTopActivities();
                        ActivityTaskManagerService.this.mTaskSupervisor.scheduleIdle();
                    }
                    ActivityTaskManagerService.this.getRecentTasks().cleanupDisabledPackageTasksLocked(str, set, i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean onForceStopPackage(String str, boolean z, boolean z2, int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ActivityTaskManagerService.this.mRootWindowContainer == null) {
                        return false;
                    }
                    return ActivityTaskManagerService.this.mRootWindowContainer.finishDisabledPackageActivities(str, null, z, z2, i, true);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void resumeTopActivities(boolean z) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mRootWindowContainer.resumeFocusedTasksTopActivities();
                    if (z) {
                        ActivityTaskManagerService.this.mTaskSupervisor.scheduleIdle();
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void preBindApplication(WindowProcessController windowProcessController) {
            synchronized (ActivityTaskManagerService.this.mGlobalLockWithoutBoost) {
                ActivityTaskManagerService.this.mTaskSupervisor.getActivityMetricsLogger().notifyBindApplication(windowProcessController.mInfo);
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean attachApplication(WindowProcessController windowProcessController) throws RemoteException {
            boolean zAttachApplication;
            synchronized (ActivityTaskManagerService.this.mGlobalLockWithoutBoost) {
                if (Trace.isTagEnabled(32L)) {
                    Trace.traceBegin(32L, "attachApplication:" + windowProcessController.mName);
                }
                try {
                    zAttachApplication = ActivityTaskManagerService.this.mRootWindowContainer.attachApplication(windowProcessController);
                    Trace.traceEnd(32L);
                } catch (Throwable th) {
                    Trace.traceEnd(32L);
                    throw th;
                }
            }
            return zAttachApplication;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void notifyLockedProfile(int i) {
            try {
                if (!AppGlobals.getPackageManager().isUidPrivileged(Binder.getCallingUid())) {
                    throw new SecurityException("Only privileged app can call notifyLockedProfile");
                }
                WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
                WindowManagerService.boostPriorityForLockedSection();
                synchronized (windowManagerGlobalLock) {
                    try {
                        long jClearCallingIdentity = Binder.clearCallingIdentity();
                        try {
                            if (ActivityTaskManagerService.this.mAmInternal.shouldConfirmCredentials(i)) {
                                ActivityTaskManagerService.this.maybeHideLockedProfileActivityLocked();
                                ActivityTaskManagerService.this.mRootWindowContainer.lockAllProfileTasks(i);
                            }
                            Binder.restoreCallingIdentity(jClearCallingIdentity);
                        } catch (Throwable th) {
                            Binder.restoreCallingIdentity(jClearCallingIdentity);
                            throw th;
                        }
                    } catch (Throwable th2) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        throw th2;
                    }
                }
                WindowManagerService.resetPriorityAfterLockedSection();
            } catch (RemoteException e) {
                throw new SecurityException("Fail to check is caller a privileged app", e);
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void startConfirmDeviceCredentialIntent(Intent intent, Bundle bundle) {
            ActivityTaskManagerService.enforceTaskPermission("startConfirmDeviceCredentialIntent");
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    long jClearCallingIdentity = Binder.clearCallingIdentity();
                    try {
                        intent.addFlags(276824064);
                        ActivityTaskManagerService.this.mContext.startActivityAsUser(intent, (bundle != null ? new ActivityOptions(bundle) : ActivityOptions.makeBasic()).toBundle(), UserHandle.CURRENT);
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                    } catch (Throwable th) {
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        throw th;
                    }
                } catch (Throwable th2) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th2;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void writeActivitiesToProto(ProtoOutputStream protoOutputStream) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mRootWindowContainer.dumpDebug(protoOutputStream, 1146756268034L, 0);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void dump(String str, FileDescriptor fileDescriptor, PrintWriter printWriter, String[] strArr, int i, boolean z, boolean z2, String str2, int i2) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ActivityTaskManagerService.DUMP_ACTIVITIES_CMD.equals(str) || ActivityTaskManagerService.DUMP_ACTIVITIES_SHORT_CMD.equals(str)) {
                        ActivityTaskManagerService.this.dumpActivitiesLocked(fileDescriptor, printWriter, strArr, i, z, z2, str2, i2);
                    } else if (ActivityTaskManagerService.DUMP_LASTANR_CMD.equals(str)) {
                        ActivityTaskManagerService.this.dumpLastANRLocked(printWriter);
                    } else if (ActivityTaskManagerService.DUMP_LASTANR_TRACES_CMD.equals(str)) {
                        ActivityTaskManagerService.this.dumpLastANRTracesLocked(printWriter);
                    } else if (ActivityTaskManagerService.DUMP_STARTER_CMD.equals(str)) {
                        ActivityTaskManagerService.this.dumpActivityStarterLocked(printWriter, str2);
                    } else if (ActivityTaskManagerService.DUMP_CONTAINERS_CMD.equals(str)) {
                        ActivityTaskManagerService.this.dumpActivityContainersLocked(printWriter);
                    } else if (ActivityTaskManagerService.DUMP_RECENTS_CMD.equals(str) || ActivityTaskManagerService.DUMP_RECENTS_SHORT_CMD.equals(str)) {
                        if (ActivityTaskManagerService.this.getRecentTasks() != null) {
                            ActivityTaskManagerService.this.getRecentTasks().dump(printWriter, z, str2);
                        }
                    } else if (ActivityTaskManagerService.DUMP_TOP_RESUMED_ACTIVITY.equals(str)) {
                        ActivityTaskManagerService.this.dumpTopResumedActivityLocked(printWriter);
                    } else if (ActivityTaskManagerService.DUMP_VISIBLE_ACTIVITIES.equals(str)) {
                        ActivityTaskManagerService.this.dumpVisibleActivitiesLocked(printWriter, i2);
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean dumpForProcesses(FileDescriptor fileDescriptor, PrintWriter printWriter, boolean z, String str, int i, boolean z2, boolean z3, int i2) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ActivityTaskManagerService.this.mHomeProcess != null && (str == null || ActivityTaskManagerService.this.mHomeProcess.containsPackage(str))) {
                        if (z2) {
                            printWriter.println();
                            z2 = false;
                        }
                        printWriter.println("  mHomeProcess: " + ActivityTaskManagerService.this.mHomeProcess);
                    }
                    if (ActivityTaskManagerService.this.mPreviousProcess != null && (str == null || ActivityTaskManagerService.this.mPreviousProcess.containsPackage(str))) {
                        if (z2) {
                            printWriter.println();
                            z2 = false;
                        }
                        printWriter.println("  mPreviousProcess: " + ActivityTaskManagerService.this.mPreviousProcess);
                    }
                    if (z && (ActivityTaskManagerService.this.mPreviousProcess == null || str == null || ActivityTaskManagerService.this.mPreviousProcess.containsPackage(str))) {
                        StringBuilder sb = new StringBuilder(128);
                        sb.append("  mPreviousProcessVisibleTime: ");
                        TimeUtils.formatDuration(ActivityTaskManagerService.this.mPreviousProcessVisibleTime, sb);
                        printWriter.println(sb);
                    }
                    if (ActivityTaskManagerService.this.mHeavyWeightProcess != null && (str == null || ActivityTaskManagerService.this.mHeavyWeightProcess.containsPackage(str))) {
                        if (z2) {
                            printWriter.println();
                            z2 = false;
                        }
                        printWriter.println("  mHeavyWeightProcess: " + ActivityTaskManagerService.this.mHeavyWeightProcess);
                    }
                    if (str == null) {
                        printWriter.println("  mGlobalConfiguration: " + ActivityTaskManagerService.this.getGlobalConfiguration());
                        ActivityTaskManagerService.this.mRootWindowContainer.dumpDisplayConfigs(printWriter, "  ");
                    }
                    if (z) {
                        Task topDisplayFocusedRootTask = ActivityTaskManagerService.this.getTopDisplayFocusedRootTask();
                        if (str == null && topDisplayFocusedRootTask != null) {
                            printWriter.println("  mConfigWillChange: " + topDisplayFocusedRootTask.mConfigWillChange);
                        }
                        if (ActivityTaskManagerService.this.mCompatModePackages.getPackages().size() > 0) {
                            boolean z4 = false;
                            for (Map.Entry<String, Integer> entry : ActivityTaskManagerService.this.mCompatModePackages.getPackages().entrySet()) {
                                String key = entry.getKey();
                                int iIntValue = entry.getValue().intValue();
                                if (str == null || str.equals(key)) {
                                    if (!z4) {
                                        printWriter.println("  mScreenCompatPackages:");
                                        z4 = true;
                                    }
                                    printWriter.println("    " + key + ": " + iIntValue);
                                }
                            }
                        }
                    }
                    if (str == null) {
                        printWriter.println("  mWakefulness=" + PowerManagerInternal.wakefulnessToString(i2));
                        printWriter.println("  mSleepTokens=" + ActivityTaskManagerService.this.mRootWindowContainer.mSleepTokens);
                        if (ActivityTaskManagerService.this.mRunningVoice != null) {
                            printWriter.println("  mRunningVoice=" + ActivityTaskManagerService.this.mRunningVoice);
                            printWriter.println("  mVoiceWakeLock" + ActivityTaskManagerService.this.mVoiceWakeLock);
                        }
                        printWriter.println("  mSleeping=" + ActivityTaskManagerService.this.mSleeping);
                        printWriter.println("  mShuttingDown=" + ActivityTaskManagerService.this.mShuttingDown + " mTestPssMode=" + z3);
                        StringBuilder sb2 = new StringBuilder();
                        sb2.append("  mVrController=");
                        sb2.append(ActivityTaskManagerService.this.mVrController);
                        printWriter.println(sb2.toString());
                    }
                    if (ActivityTaskManagerService.this.mCurAppTimeTracker != null) {
                        ActivityTaskManagerService.this.mCurAppTimeTracker.dumpWithHeader(printWriter, "  ", true);
                    }
                    if (ActivityTaskManagerService.this.mAllowAppSwitchUids.size() > 0) {
                        boolean z5 = false;
                        for (int i3 = 0; i3 < ActivityTaskManagerService.this.mAllowAppSwitchUids.size(); i3++) {
                            ArrayMap<String, Integer> arrayMapValueAt = ActivityTaskManagerService.this.mAllowAppSwitchUids.valueAt(i3);
                            for (int i4 = 0; i4 < arrayMapValueAt.size(); i4++) {
                                if (str == null || UserHandle.getAppId(arrayMapValueAt.valueAt(i4).intValue()) == i) {
                                    if (z2) {
                                        printWriter.println();
                                        z2 = false;
                                    }
                                    if (!z5) {
                                        printWriter.println("  mAllowAppSwitchUids:");
                                        z5 = true;
                                    }
                                    printWriter.print("    User ");
                                    printWriter.print(ActivityTaskManagerService.this.mAllowAppSwitchUids.keyAt(i3));
                                    printWriter.print(": Type ");
                                    printWriter.print(arrayMapValueAt.keyAt(i4));
                                    printWriter.print(" = ");
                                    UserHandle.formatUid(printWriter, arrayMapValueAt.valueAt(i4).intValue());
                                    printWriter.println();
                                }
                            }
                        }
                    }
                    if (str == null) {
                        if (ActivityTaskManagerService.this.mController != null) {
                            printWriter.println("  mController=" + ActivityTaskManagerService.this.mController + " mControllerIsAMonkey=" + ActivityTaskManagerService.this.mControllerIsAMonkey);
                        }
                        printWriter.println("  mGoingToSleepWakeLock=" + ActivityTaskManagerService.this.mTaskSupervisor.mGoingToSleepWakeLock);
                        printWriter.println("  mLaunchingActivityWakeLock=" + ActivityTaskManagerService.this.mTaskSupervisor.mLaunchingActivityWakeLock);
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return z2;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void writeProcessesToProto(ProtoOutputStream protoOutputStream, String str, int i, boolean z) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                if (str == null) {
                    try {
                        ActivityTaskManagerService.this.getGlobalConfiguration().dumpDebug(protoOutputStream, 1146756268051L);
                        Task topDisplayFocusedRootTask = ActivityTaskManagerService.this.getTopDisplayFocusedRootTask();
                        if (topDisplayFocusedRootTask != null) {
                            protoOutputStream.write(1133871366165L, topDisplayFocusedRootTask.mConfigWillChange);
                        }
                        ActivityTaskManagerService.this.writeSleepStateToProto(protoOutputStream, i, z);
                        if (ActivityTaskManagerService.this.mRunningVoice != null) {
                            long jStart = protoOutputStream.start(1146756268060L);
                            protoOutputStream.write(1138166333441L, ActivityTaskManagerService.this.mRunningVoice.toString());
                            ActivityTaskManagerService.this.mVoiceWakeLock.dumpDebug(protoOutputStream, 1146756268034L);
                            protoOutputStream.end(jStart);
                        }
                        ActivityTaskManagerService.this.mVrController.dumpDebug(protoOutputStream, 1146756268061L);
                        if (ActivityTaskManagerService.this.mController != null) {
                            long jStart2 = protoOutputStream.start(1146756268069L);
                            protoOutputStream.write(1138166333441L, ActivityTaskManagerService.this.mController.toString());
                            protoOutputStream.write(1133871366146L, ActivityTaskManagerService.this.mControllerIsAMonkey);
                            protoOutputStream.end(jStart2);
                        }
                        ActivityTaskManagerService.this.mTaskSupervisor.mGoingToSleepWakeLock.dumpDebug(protoOutputStream, 1146756268079L);
                        ActivityTaskManagerService.this.mTaskSupervisor.mLaunchingActivityWakeLock.dumpDebug(protoOutputStream, 1146756268080L);
                    } finally {
                        WindowManagerService.resetPriorityAfterLockedSection();
                    }
                }
                if (ActivityTaskManagerService.this.mHomeProcess != null && (str == null || ActivityTaskManagerService.this.mHomeProcess.containsPackage(str))) {
                    ActivityTaskManagerService.this.mHomeProcess.dumpDebug(protoOutputStream, 1146756268047L);
                }
                if (ActivityTaskManagerService.this.mPreviousProcess != null && (str == null || ActivityTaskManagerService.this.mPreviousProcess.containsPackage(str))) {
                    ActivityTaskManagerService.this.mPreviousProcess.dumpDebug(protoOutputStream, 1146756268048L);
                    protoOutputStream.write(1112396529681L, ActivityTaskManagerService.this.mPreviousProcessVisibleTime);
                }
                if (ActivityTaskManagerService.this.mHeavyWeightProcess != null && (str == null || ActivityTaskManagerService.this.mHeavyWeightProcess.containsPackage(str))) {
                    ActivityTaskManagerService.this.mHeavyWeightProcess.dumpDebug(protoOutputStream, 1146756268050L);
                }
                for (Map.Entry<String, Integer> entry : ActivityTaskManagerService.this.mCompatModePackages.getPackages().entrySet()) {
                    String key = entry.getKey();
                    int iIntValue = entry.getValue().intValue();
                    if (str == null || str.equals(key)) {
                        long jStart3 = protoOutputStream.start(2246267895830L);
                        protoOutputStream.write(1138166333441L, key);
                        protoOutputStream.write(1120986464258L, iIntValue);
                        protoOutputStream.end(jStart3);
                    }
                }
                if (ActivityTaskManagerService.this.mCurAppTimeTracker != null) {
                    ActivityTaskManagerService.this.mCurAppTimeTracker.dumpDebug(protoOutputStream, 1146756268063L, true);
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean dumpActivity(FileDescriptor fileDescriptor, PrintWriter printWriter, String str, String[] strArr, int i, boolean z, boolean z2, boolean z3, int i2, int i3) {
            return ActivityTaskManagerService.this.dumpActivity(fileDescriptor, printWriter, str, strArr, i, z, z2, z3, i2, i3, 5000L);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void dumpForOom(PrintWriter printWriter) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    printWriter.println("  mHomeProcess: " + ActivityTaskManagerService.this.mHomeProcess);
                    printWriter.println("  mPreviousProcess: " + ActivityTaskManagerService.this.mPreviousProcess);
                    if (ActivityTaskManagerService.this.mHeavyWeightProcess != null) {
                        printWriter.println("  mHeavyWeightProcess: " + ActivityTaskManagerService.this.mHeavyWeightProcess);
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean canGcNow() {
            boolean z;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    z = isSleeping() || ActivityTaskManagerService.this.mRootWindowContainer.allResumedActivitiesIdle();
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return z;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public WindowProcessController getTopApp() {
            return ActivityTaskManagerService.this.mTopApp;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void scheduleDestroyAllActivities(String str) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mRootWindowContainer.scheduleDestroyAllActivities(str);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void removeUser(int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mRootWindowContainer.removeUser(i);
                    ActivityTaskManagerService.this.mPackageConfigPersister.removeUser(i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean switchUser(int i, UserState userState) {
            boolean zSwitchUser;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    zSwitchUser = ActivityTaskManagerService.this.mRootWindowContainer.switchUser(i, userState);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return zSwitchUser;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onHandleAppCrash(@NonNull WindowProcessController windowProcessController) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    windowProcessController.handleAppCrash();
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public int finishTopCrashedActivities(WindowProcessController windowProcessController, String str) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.deferWindowLayout();
                    try {
                        Task taskFinishTopCrashedActivities = ActivityTaskManagerService.this.mRootWindowContainer.finishTopCrashedActivities(windowProcessController, str);
                        if (taskFinishTopCrashedActivities == null) {
                            ActivityTaskManagerService.this.continueWindowLayout();
                            WindowManagerService.resetPriorityAfterLockedSection();
                            return -1;
                        }
                        ActivityTaskManagerService.this.mRootWindowContainer.ensureVisibilityOnVisibleActivityDiedOrCrashed(str);
                        int i = taskFinishTopCrashedActivities.mTaskId;
                        ActivityTaskManagerService.this.continueWindowLayout();
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return i;
                    } catch (Throwable th) {
                        ActivityTaskManagerService.this.continueWindowLayout();
                        throw th;
                    }
                } catch (Throwable th2) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th2;
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onUidActive(int i, int i2) {
            ActivityTaskManagerService.this.mActiveUids.onUidActive(i, i2);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onUidInactive(int i) {
            ActivityTaskManagerService.this.mActiveUids.onUidInactive(i);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onUidProcStateChanged(int i, int i2) {
            ActivityTaskManagerService.this.mActiveUids.onUidProcStateChanged(i, i2);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean handleAppCrashInActivityController(String str, int i, String str2, String str3, long j, String str4, Runnable runnable) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ActivityTaskManagerService.this.mController == null) {
                        WindowManagerService.resetPriorityAfterLockedSection();
                        return false;
                    }
                    Runnable runnable2 = null;
                    try {
                        if (!ActivityTaskManagerService.this.mController.appCrashed(str, i, str2, str3, j, str4)) {
                            runnable2 = runnable;
                        }
                    } catch (RemoteException e) {
                        ActivityTaskManagerService.this.mController = null;
                        Watchdog.getInstance().setActivityController(null);
                    }
                    WindowManagerService.resetPriorityAfterLockedSection();
                    if (runnable2 == null) {
                        return false;
                    }
                    runnable2.run();
                    return true;
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void removeRecentTasksByPackageName(String str, int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mRecentTasks.removeTasksByPackageName(str, i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void cleanupRecentTasksForUser(int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mRecentTasks.cleanupLocked(i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void loadRecentTasksForUser(int i) {
            ActivityTaskManagerService.this.mRecentTasks.loadRecentTasksIfNeeded(i);
            ActivityTaskManagerService.this.mPackageConfigPersister.loadUserPackages(i);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void onPackagesSuspendedChanged(String[] strArr, boolean z, int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mRecentTasks.onPackagesSuspendedChanged(strArr, z, i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void flushRecentTasks() {
            ActivityTaskManagerService.this.mRecentTasks.flush();
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void clearLockedTasks(String str) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.getLockTaskController().clearLockedTasks(str);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void updateUserConfiguration() {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Configuration configuration = new Configuration(ActivityTaskManagerService.this.getGlobalConfiguration());
                    int currentUserId = ActivityTaskManagerService.this.mAmInternal.getCurrentUserId();
                    Settings.System.adjustConfigurationForUser(ActivityTaskManagerService.this.mContext.getContentResolver(), configuration, currentUserId, Settings.System.canWrite(ActivityTaskManagerService.this.mContext));
                    ActivityTaskManagerService.this.updateConfigurationLocked(configuration, null, false, false, currentUserId, false);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean canShowErrorDialogs() {
            boolean z;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    z = false;
                    if (ActivityTaskManagerService.this.mShowDialogs && !ActivityTaskManagerService.this.mSleeping && !ActivityTaskManagerService.this.mShuttingDown && !ActivityTaskManagerService.this.mKeyguardController.isKeyguardOrAodShowing(0) && !ActivityTaskManagerService.this.hasUserRestriction("no_system_error_dialogs", ActivityTaskManagerService.this.mAmInternal.getCurrentUserId()) && (!UserManager.isDeviceInDemoMode(ActivityTaskManagerService.this.mContext) || !ActivityTaskManagerService.this.mAmInternal.getCurrentUser().isDemo())) {
                        z = true;
                    }
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return z;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setProfileApp(String str) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mProfileApp = str;
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setProfileProc(WindowProcessController windowProcessController) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mProfileProc = windowProcessController;
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setProfilerInfo(ProfilerInfo profilerInfo) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mProfilerInfo = profilerInfo;
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public ActivityMetricsLaunchObserverRegistry getLaunchObserverRegistry() {
            ActivityMetricsLaunchObserverRegistry launchObserverRegistry;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    launchObserverRegistry = ActivityTaskManagerService.this.mTaskSupervisor.getActivityMetricsLogger().getLaunchObserverRegistry();
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return launchObserverRegistry;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        @Nullable
        public IBinder getUriPermissionOwnerForActivity(@NonNull IBinder iBinder) {
            Binder externalToken;
            ActivityTaskManagerService.enforceNotIsolatedCaller("getUriPermissionOwnerForActivity");
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityRecord activityRecordIsInRootTaskLocked = ActivityRecord.isInRootTaskLocked(iBinder);
                    externalToken = activityRecordIsInRootTaskLocked == null ? null : activityRecordIsInRootTaskLocked.getUriPermissionsLocked().getExternalToken();
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return externalToken;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public TaskSnapshot getTaskSnapshotBlocking(int i, boolean z) {
            return ActivityTaskManagerService.this.getTaskSnapshot(i, z);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean isUidForeground(int i) {
            return ActivityTaskManagerService.this.hasActiveVisibleWindow(i);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setDeviceOwnerUid(int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.setDeviceOwnerUid(i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setProfileOwnerUids(Set<Integer> set) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.setProfileOwnerUids(set);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void setCompanionAppUids(int i, Set<Integer> set) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    ActivityTaskManagerService.this.mCompanionAppUidsMap.put(Integer.valueOf(i), set);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean isBaseOfLockedTask(String str) {
            boolean zIsBaseOfLockedTask;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    zIsBaseOfLockedTask = ActivityTaskManagerService.this.getLockTaskController().isBaseOfLockedTask(str);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return zIsBaseOfLockedTask;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public ActivityTaskManagerInternal.PackageConfigurationUpdater createPackageConfigurationUpdater() {
            return new PackageConfigurationUpdaterImpl(Binder.getCallingPid(), ActivityTaskManagerService.this);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public ActivityTaskManagerInternal.PackageConfigurationUpdater createPackageConfigurationUpdater(String str, int i) {
            return new PackageConfigurationUpdaterImpl(str, i, ActivityTaskManagerService.this);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        @Nullable
        public ActivityTaskManagerInternal.PackageConfig getApplicationConfig(String str, int i) {
            return ActivityTaskManagerService.this.mPackageConfigPersister.findPackageConfiguration(str, i);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean hasSystemAlertWindowPermission(int i, int i2, String str) {
            return ActivityTaskManagerService.this.hasSystemAlertWindowPermission(i, i2, str);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void registerActivityStartInterceptor(int i, ActivityInterceptorCallback activityInterceptorCallback) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (ActivityTaskManagerService.this.mActivityInterceptorCallbacks.contains(i)) {
                        throw new IllegalArgumentException("Duplicate id provided: " + i);
                    }
                    if (activityInterceptorCallback == null) {
                        throw new IllegalArgumentException("The passed ActivityInterceptorCallback can not be null");
                    }
                    if (!ActivityInterceptorCallback.isValidOrderId(i)) {
                        throw new IllegalArgumentException("Provided id " + i + " is not in range of valid ids for system services [0,5] nor in range of valid ids for mainline module services [1000,1001]");
                    }
                    ActivityTaskManagerService.this.mActivityInterceptorCallbacks.put(i, activityInterceptorCallback);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void unregisterActivityStartInterceptor(int i) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    if (!ActivityTaskManagerService.this.mActivityInterceptorCallbacks.contains(i)) {
                        throw new IllegalArgumentException("ActivityInterceptorCallback with id (" + i + ") is not registered");
                    }
                    ActivityTaskManagerService.this.mActivityInterceptorCallbacks.remove(i);
                } catch (Throwable th) {
                    WindowManagerService.resetPriorityAfterLockedSection();
                    throw th;
                }
            }
            WindowManagerService.resetPriorityAfterLockedSection();
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public ActivityManager.RecentTaskInfo getMostRecentTaskFromBackground() {
            List<ActivityManager.RunningTaskInfo> tasks = ActivityTaskManagerService.this.getTasks(1);
            if (tasks.size() > 0) {
                ActivityManager.RunningTaskInfo runningTaskInfo = tasks.get(0);
                for (ActivityManager.RecentTaskInfo recentTaskInfo : ActivityTaskManagerService.this.getRecentTasks(2, 2, ActivityTaskManagerService.this.mContext.getUserId()).getList()) {
                    if (recentTaskInfo.id != runningTaskInfo.id) {
                        return recentTaskInfo;
                    }
                }
                return null;
            }
            Slog.i("ActivityTaskManager", "No running task found!");
            return null;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public List<ActivityManager.AppTask> getAppTasks(String str, int i) {
            ArrayList arrayList = new ArrayList();
            List appTasks = ActivityTaskManagerService.this.getAppTasks(str, i);
            int size = appTasks.size();
            for (int i2 = 0; i2 < size; i2++) {
                arrayList.add(new ActivityManager.AppTask(IAppTask.Stub.asInterface((IBinder) appTasks.get(i2))));
            }
            return arrayList;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public int getTaskToShowPermissionDialogOn(String str, int i) {
            int taskToShowPermissionDialogOn;
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    taskToShowPermissionDialogOn = ActivityTaskManagerService.this.mRootWindowContainer.getTaskToShowPermissionDialogOn(str, i);
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
            return taskToShowPermissionDialogOn;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void restartTaskActivityProcessIfVisible(int i, final String str) {
            WindowManagerGlobalLock windowManagerGlobalLock = ActivityTaskManagerService.this.mGlobalLock;
            WindowManagerService.boostPriorityForLockedSection();
            synchronized (windowManagerGlobalLock) {
                try {
                    Task taskAnyTaskForId = ActivityTaskManagerService.this.mRootWindowContainer.anyTaskForId(i, 0);
                    if (taskAnyTaskForId == null) {
                        Slog.w("ActivityTaskManager", "Failed to restart Activity. No task found for id: " + i);
                        return;
                    }
                    ActivityRecord activity = taskAnyTaskForId.getActivity(new Predicate() { // from class: com.android.server.wm.ActivityTaskManagerService$LocalService$$ExternalSyntheticLambda4
                        @Override // java.util.function.Predicate
                        public final boolean test(Object obj) {
                            return ActivityTaskManagerService.LocalService.lambda$restartTaskActivityProcessIfVisible$4(str, (ActivityRecord) obj);
                        }
                    });
                    if (activity == null) {
                        Slog.w("ActivityTaskManager", "Failed to restart Activity. No Activity found for package name: " + str + " in task: " + i);
                        return;
                    }
                    activity.restartProcessIfVisible();
                } finally {
                    WindowManagerService.resetPriorityAfterLockedSection();
                }
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ boolean lambda$restartTaskActivityProcessIfVisible$4(String str, ActivityRecord activityRecord) {
            return str.equals(activityRecord.packageName) && !activityRecord.finishing;
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void registerTaskStackListener(ITaskStackListener iTaskStackListener) {
            ActivityTaskManagerService.this.registerTaskStackListener(iTaskStackListener);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void unregisterTaskStackListener(ITaskStackListener iTaskStackListener) {
            ActivityTaskManagerService.this.unregisterTaskStackListener(iTaskStackListener);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void registerCompatScaleProvider(int i, @NonNull CompatScaleProvider compatScaleProvider) {
            ActivityTaskManagerService.this.registerCompatScaleProvider(i, compatScaleProvider);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public void unregisterCompatScaleProvider(int i) {
            ActivityTaskManagerService.this.unregisterCompatScaleProvider(i);
        }

        @Override // com.android.server.wm.ActivityTaskManagerInternal
        public boolean isAssistDataAllowed() {
            return ActivityTaskManagerService.this.isAssistDataAllowed();
        }
    }

    static boolean isPip2ExperimentEnabled() {
        if (sIsPip2ExperimentEnabled == null) {
            FeatureInfo featureInfo = SystemConfig.getInstance().getAvailableFeatures().get("org.chromium.arc");
            FeatureInfo featureInfo2 = SystemConfig.getInstance().getAvailableFeatures().get("android.software.leanback");
            if (featureInfo != null) {
                int i = featureInfo.version;
            }
            if (featureInfo2 != null) {
                int i2 = featureInfo2.version;
            }
            boolean z = false;
            if (SystemProperties.getBoolean("persist.wm_shell.pip2", false)) {
                z = true;
            } else {
                com.android.wm.shell.Flags.enablePip2Implementation();
            }
            sIsPip2ExperimentEnabled = Boolean.valueOf(z);
        }
        return sIsPip2ExperimentEnabled.booleanValue();
    }

    public IBinder getImExtService() {
        return this.mImExtService;
    }

    public void notifyActivityState(ActivityRecord activityRecord, String str) {
        this.mImExtService.notifyActivityState(activityRecord, str);
    }

    private void notifyResumedActivity(ActivityRecord activityRecord, ActivityRecord activityRecord2) {
        this.mImExtService.notifyResumedActivity(activityRecord, activityRecord2);
    }

    public class ImExtService extends IImActivityTaskManager.Stub {
        IImActivityTaskManagerService mImATMS = ImServiceHookFactory.getImActivityTaskManagerService();

        ImExtService() {
        }

        /* JADX INFO: Access modifiers changed from: private */
        public void notifyResumedActivity(ActivityRecord activityRecord, ActivityRecord activityRecord2) {
            if (this.mImATMS == null) {
                return;
            }
            this.mImATMS.notifyResumedActivity(activityRecord, activityRecord2);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public void notifyActivityState(ActivityRecord activityRecord, String str) {
            if (this.mImATMS == null) {
                return;
            }
            this.mImATMS.notifyActivityState(activityRecord, str);
        }

        public void notifyActivityStart(String str, boolean z) {
            if (this.mImATMS == null) {
                return;
            }
            this.mImATMS.notifyActivityStart(str, z);
        }

        public void registerNotifier(IImActivityNotifier iImActivityNotifier) {
            if (this.mImATMS == null) {
                return;
            }
            this.mImATMS.registerNotifier(iImActivityNotifier);
        }

        public void unregisterNotifier(IImActivityNotifier iImActivityNotifier) {
            if (this.mImATMS == null) {
                return;
            }
            this.mImATMS.unregisterNotifier(iImActivityNotifier);
        }
    }
}
