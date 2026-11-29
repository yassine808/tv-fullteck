package com.android.server.pm;

import android.R;
import android.annotation.EnforcePermission;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.ActivityManager;
import android.app.ActivityManagerInternal;
import android.app.AppOpsManager;
import android.app.ApplicationPackageManager;
import android.app.BroadcastOptions;
import android.app.IActivityManager;
import android.app.admin.IDevicePolicyManager;
import android.app.admin.SecurityLog;
import android.app.backup.IBackupManager;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.IntentSender;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ArchivedPackageParcel;
import android.content.pm.AuxiliaryResolveInfo;
import android.content.pm.ChangedPackages;
import android.content.pm.ComponentInfo;
import android.content.pm.FallbackCategoryProvider;
import android.content.pm.FeatureInfo;
import android.content.pm.IDexModuleRegisterCallback;
import android.content.pm.IOnChecksumsReadyListener;
import android.content.pm.IPackageDataObserver;
import android.content.pm.IPackageDeleteObserver;
import android.content.pm.IPackageDeleteObserver2;
import android.content.pm.IPackageMoveObserver;
import android.content.pm.IncrementalStatesInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.InstantAppInfo;
import android.content.pm.InstantAppRequest;
import android.content.pm.ModuleInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInfoLite;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.PackageManagerInternal;
import android.content.pm.PackagePartitions;
import android.content.pm.ParceledListSlice;
import android.content.pm.PermissionGroupInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.SharedLibraryInfo;
import android.content.pm.Signature;
import android.content.pm.SigningDetails;
import android.content.pm.SuspendDialogInfo;
import android.content.pm.TestUtilityService;
import android.content.pm.UserInfo;
import android.content.pm.UserPackage;
import android.content.pm.VerifierDeviceIdentity;
import android.content.pm.VerifierInfo;
import android.content.pm.VersionedPackage;
import android.content.pm.overlay.OverlayPaths;
import android.content.pm.parsing.PackageLite;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.hardware.audio.common.V2_0.AudioFormat;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.FileUtils;
import android.os.Handler;
import android.os.IBinder;
import android.os.IRemoteCallback;
import android.os.Message;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.ParcelableException;
import android.os.PersistableBundle;
import android.os.Process;
import android.os.ReconcileSdkDataArgs;
import android.os.RemoteException;
import android.os.ResultReceiver;
import android.os.ServiceManager;
import android.os.ShellCallback;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.Trace;
import android.os.UserHandle;
import android.os.incremental.IncrementalManager;
import android.os.incremental.PerUidReadTimeouts;
import android.os.storage.StorageManager;
import android.os.storage.StorageManagerInternal;
import android.permission.PermissionManager;
import android.provider.DeviceConfig;
import android.text.TextUtils;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.DisplayMetrics;
import android.util.EventLog;
import android.util.ExceptionUtils;
import android.util.Log;
import android.util.Pair;
import android.util.Slog;
import android.util.SparseArray;
import android.util.SparseBooleanArray;
import android.util.Xml;
import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.app.ResolverActivity;
import com.android.internal.content.F2fsUtils;
import com.android.internal.content.om.OverlayConfig;
import com.android.internal.hidden_from_bootclasspath.android.content.pm.Flags;
import com.android.internal.pm.parsing.IPackageCacher;
import com.android.internal.pm.parsing.PackageParser2;
import com.android.internal.pm.parsing.pkg.AndroidPackageInternal;
import com.android.internal.pm.parsing.pkg.ParsedPackage;
import com.android.internal.pm.pkg.component.ParsedInstrumentation;
import com.android.internal.pm.pkg.component.ParsedMainComponent;
import com.android.internal.pm.pkg.parsing.ParsingPackageUtils;
import com.android.internal.telephony.CarrierAppUtils;
import com.android.internal.util.ArrayUtils;
import com.android.internal.util.CollectionUtils;
import com.android.internal.util.ConcurrentUtils;
import com.android.internal.util.DumpUtils;
import com.android.internal.util.FrameworkStatsLog;
import com.android.internal.util.FunctionalUtils;
import com.android.internal.util.Preconditions;
import com.android.permission.persistence.RuntimePermissionsPersistence;
import com.android.permission.persistence.RuntimePermissionsState;
import com.android.server.EventLogTags;
import com.android.server.FgThread;
import com.android.server.LocalManagerRegistry;
import com.android.server.LocalServices;
import com.android.server.LockGuard;
import com.android.server.PackageWatchdog;
import com.android.server.ServiceThread;
import com.android.server.SystemConfig;
import com.android.server.ThreadPriorityBooster;
import com.android.server.Watchdog;
import com.android.server.am.HostingRecord;
import com.android.server.am.SettingsToPropertiesMapper;
import com.android.server.apphibernation.AppHibernationManagerInternal;
import com.android.server.art.DexUseManagerLocal;
import com.android.server.backup.BackupAgentTimeoutParameters;
import com.android.server.compat.CompatChange;
import com.android.server.compat.PlatformCompat;
import com.android.server.job.controllers.JobStatus;
import com.android.server.location.settings.SettingsStore$$ExternalSyntheticLambda0;
import com.android.server.pm.dex.ArtManagerService;
import com.android.server.pm.dex.DexManager;
import com.android.server.pm.dex.DynamicCodeLogger;
import com.android.server.pm.local.PackageManagerLocalImpl;
import com.android.server.pm.parsing.PackageCacher;
import com.android.server.pm.parsing.PackageInfoUtils;
import com.android.server.pm.parsing.pkg.AndroidPackageUtils;
import com.android.server.pm.permission.LegacyPermissionManagerInternal;
import com.android.server.pm.permission.LegacyPermissionManagerService;
import com.android.server.pm.permission.LegacyPermissionSettings;
import com.android.server.pm.permission.PermissionManagerService;
import com.android.server.pm.permission.PermissionManagerServiceInternal;
import com.android.server.pm.pkg.AndroidPackage;
import com.android.server.pm.pkg.ArchiveState;
import com.android.server.pm.pkg.PackageState;
import com.android.server.pm.pkg.PackageStateInternal;
import com.android.server.pm.pkg.PackageUserStateInternal;
import com.android.server.pm.pkg.SharedUserApi;
import com.android.server.pm.pkg.mutate.PackageStateMutator;
import com.android.server.pm.pkg.mutate.PackageStateWrite;
import com.android.server.pm.pkg.mutate.PackageUserStateWrite;
import com.android.server.pm.resolution.ComponentResolver;
import com.android.server.pm.resolution.ComponentResolverApi;
import com.android.server.pm.snapshot.PackageDataSnapshot;
import com.android.server.pm.verify.domain.DomainVerificationManagerInternal;
import com.android.server.pm.verify.domain.DomainVerificationService;
import com.android.server.pm.verify.domain.proxy.DomainVerificationProxy;
import com.android.server.slice.SliceClientPermissions;
import com.android.server.storage.DeviceStorageMonitorInternal;
import com.android.server.utils.SnapshotCache;
import com.android.server.utils.TimingsTraceAndSlog;
import com.android.server.utils.Watchable;
import com.android.server.utils.Watched;
import com.android.server.utils.WatchedArrayMap;
import com.android.server.utils.WatchedArraySet;
import com.android.server.utils.WatchedSparseBooleanArray;
import com.android.server.utils.WatchedSparseIntArray;
import com.android.server.utils.Watcher;
import com.cvte.os.CtvManagerInternal;
import dalvik.system.VMRuntime;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import libcore.util.EmptyArray;
import libcore.util.HexEncoding;

/* JADX INFO: loaded from: classes2.dex */
public class PackageManagerService implements PackageSender, TestUtilityService {
    public static final String APP_METADATA_FILE_NAME = "app.metadata";
    private static final Handler.Callback BACKGROUND_HANDLER_CALLBACK;
    private static final int BLUETOOTH_UID = 1002;
    private static final long BROADCAST_DELAY = 1000;
    private static final long BROADCAST_DELAY_DURING_STARTUP = 10000;
    static final int CHECK_PENDING_INTEGRITY_VERIFICATION = 26;
    static final int CHECK_PENDING_VERIFICATION = 16;
    private static final String COMPANION_PACKAGE_NAME = "com.android.companiondevicemanager";
    public static final String COMPRESSED_EXTENSION = ".gz";
    static final boolean DEBUG_ABI_SELECTION = false;
    static final boolean DEBUG_BACKUP = false;
    public static final boolean DEBUG_DEXOPT = false;
    static final boolean DEBUG_DOMAIN_VERIFICATION = false;
    public static final boolean DEBUG_INSTALL = false;
    static final boolean DEBUG_INTENT_MATCHING = false;
    static final boolean DEBUG_PACKAGE_INFO = false;
    public static final boolean DEBUG_PACKAGE_SCANNING = false;
    public static final boolean DEBUG_PERMISSIONS = false;
    private static final boolean DEBUG_PER_UID_READ_TIMEOUTS = false;
    static final boolean DEBUG_PREFERRED = false;
    public static final boolean DEBUG_REMOVE = false;
    public static final boolean DEBUG_SETTINGS = false;
    static final boolean DEBUG_UPGRADE = false;
    static final boolean DEBUG_VERIFY = false;
    static final int DEFAULT_FILE_ACCESS_MODE = 420;
    static final int DEFAULT_NATIVE_LIBRARY_FILE_ACCESS_MODE = 493;
    static final long DEFAULT_UNUSED_STATIC_SHARED_LIB_MIN_CACHE_PERIOD;
    static final int DEFAULT_VERIFICATION_RESPONSE = 1;
    static final int DEFERRED_NO_KILL_INSTALL_OBSERVER = 24;
    private static final int DEFERRED_NO_KILL_INSTALL_OBSERVER_DELAY_MS = 500;
    static final int DEFERRED_NO_KILL_POST_DELETE = 23;
    private static final int DEFERRED_NO_KILL_POST_DELETE_DELAY_MS = 3000;
    private static final long DEFERRED_NO_KILL_POST_DELETE_DELAY_MS_EXTENDED;
    static final int DEFERRED_PENDING_KILL_INSTALL_OBSERVER = 29;
    private static final int DEFERRED_PENDING_KILL_INSTALL_OBSERVER_DELAY_MS = 1000;
    static final int DOMAIN_VERIFICATION = 27;
    private static final PerUidReadTimeouts[] EMPTY_PER_UID_READ_TIMEOUTS_ARRAY;
    private static final boolean ENABLE_BOOST = false;
    static final int ENABLE_ROLLBACK_STATUS = 21;
    static final int ENABLE_ROLLBACK_TIMEOUT = 22;
    static final boolean HIDE_EPHEMERAL_APIS = false;
    static final int INSTANT_APP_RESOLUTION_PHASE_TWO = 20;
    static final int INTEGRITY_VERIFICATION_COMPLETE = 25;
    private static final int LOG_UID = 1007;
    public static final int MIN_INSTALLABLE_TARGET_SDK;
    private static final int NETWORKSTACK_UID = 1073;
    private static final int NFC_UID = 1027;
    static final String PACKAGE_MIME_TYPE = "application/vnd.android.package-archive";
    static final String PACKAGE_SCHEME = "package";
    public static final int PACKAGE_STARTABILITY_DIRECT_BOOT_UNSUPPORTED = 4;
    public static final int PACKAGE_STARTABILITY_FROZEN = 3;
    public static final int PACKAGE_STARTABILITY_NOT_FOUND = 1;
    public static final int PACKAGE_STARTABILITY_NOT_SYSTEM = 2;
    public static final int PACKAGE_STARTABILITY_OK = 0;
    static final int PACKAGE_VERIFIED = 15;
    public static final String PLATFORM_PACKAGE_NAME = "android";
    static final int POST_INSTALL = 9;
    static final String PRECOMPILE_LAYOUTS = "pm.precompile_layouts";
    private static final String PROPERTY_DEFERRED_NO_KILL_POST_DELETE_DELAY_MS_EXTENDED = "deferred_no_kill_post_delete_delay_ms_extended";
    private static final String PROPERTY_INCFS_DEFAULT_TIMEOUTS = "incfs_default_timeouts";
    private static final String PROPERTY_IS_PRE_APPROVAL_REQUEST_AVAILABLE = "is_preapproval_available";
    private static final String PROPERTY_IS_UPDATE_OWNERSHIP_ENFORCEMENT_AVAILABLE = "is_update_ownership_enforcement_available";
    private static final String PROPERTY_KNOWN_DIGESTERS_LIST = "known_digesters_list";
    private static final long PRUNE_UNUSED_SHARED_LIBRARIES_DELAY;
    static final int PRUNE_UNUSED_STATIC_SHARED_LIBRARIES = 28;
    private static final int RADIO_UID = 1001;
    static final char RANDOM_CODEPATH_PREFIX = '-';
    static final String RANDOM_DIR_PREFIX = "~~";
    public static final int REASON_AB_OTA = 10;
    public static final int REASON_BACKGROUND_DEXOPT = 9;
    public static final int REASON_BOOT_AFTER_MAINLINE_UPDATE = 13;
    public static final int REASON_BOOT_AFTER_OTA = 1;
    public static final int REASON_CMDLINE = 12;
    public static final int REASON_FIRST_BOOT = 0;
    public static final int REASON_INACTIVE_PACKAGE_DOWNGRADE = 11;
    public static final int REASON_INSTALL = 3;
    public static final int REASON_INSTALL_BULK = 5;
    public static final int REASON_INSTALL_BULK_DOWNGRADED = 7;
    public static final int REASON_INSTALL_BULK_SECONDARY = 6;
    public static final int REASON_INSTALL_BULK_SECONDARY_DOWNGRADED = 8;
    public static final int REASON_INSTALL_FAST = 4;
    public static final int REASON_LAST = 14;
    public static final int REASON_POST_BOOT = 2;
    public static final int REASON_SHARED = 14;
    private static final int REQUIRED_VERIFIERS_MAX_COUNT = 2;
    static final int SCAN_AS_APEX = 67108864;
    static final int SCAN_AS_APK_IN_APEX = 8388608;
    static final int SCAN_AS_FACTORY = 33554432;
    static final int SCAN_AS_FULL_APP = 16384;
    static final int SCAN_AS_INSTANT_APP = 8192;
    static final int SCAN_AS_ODM = 4194304;
    static final int SCAN_AS_OEM = 262144;
    static final int SCAN_AS_PRIVILEGED = 131072;
    static final int SCAN_AS_PRODUCT = 1048576;
    static final int SCAN_AS_STOPPED_SYSTEM_APP = 134217728;
    static final int SCAN_AS_SYSTEM = 65536;
    static final int SCAN_AS_SYSTEM_EXT = 2097152;
    static final int SCAN_AS_VENDOR = 524288;
    static final int SCAN_AS_VIRTUAL_PRELOAD = 32768;
    static final int SCAN_BOOTING = 16;
    static final int SCAN_DONT_KILL_APP = 1024;
    static final int SCAN_DROP_CACHE = 16777216;
    static final int SCAN_FIRST_BOOT_OR_UPGRADE = 4096;
    static final int SCAN_IGNORE_FROZEN = 2048;
    static final int SCAN_INITIAL = 512;
    static final int SCAN_MOVE = 256;
    static final int SCAN_NEW_INSTALL = 4;
    static final int SCAN_NO_DEX = 1;
    static final int SCAN_REQUIRE_KNOWN = 128;
    static final int SCAN_UPDATE_SIGNATURE = 2;
    static final int SCAN_UPDATE_TIME = 8;
    static final int SEND_PENDING_BROADCAST = 1;
    private static final int SE_UID = 1068;
    static final String SHELL_PACKAGE_NAME = "com.android.shell";
    private static final int SHELL_UID = 2000;
    private static final String STATIC_SHARED_LIB_DELIMITER = "_";
    public static final String STUB_SUFFIX = "-Stub";

    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
    public static final List<ScanPartition> SYSTEM_PARTITIONS;
    static final String TAG = "PackageManager";
    private static final long THROW_EXCEPTION_ON_REQUIRE_INSTALL_PACKAGES_TO_ADD_INSTALLER_PACKAGE = 150857253;
    public static final boolean TRACE_SNAPSHOTS = false;
    private static final int UWB_UID = 1083;
    static final long WATCHDOG_TIMEOUT = 600000;
    static final int WRITE_DIRTY_PACKAGE_RESTRICTIONS = 14;
    static final int WRITE_PACKAGE_LIST = 19;
    static final int WRITE_SETTINGS = 13;
    static final int WRITE_SETTINGS_DELAY = 10000;
    static final int WRITE_USER_PACKAGE_RESTRICTIONS = 30;
    private static final AtomicReference<Computer> sSnapshot;
    private static final AtomicInteger sSnapshotPendingVersion;
    private static ThreadPriorityBooster sThreadPriorityBooster;

    @Nullable
    final String mAmbientContextDetectionPackage;

    @Watched(manual = true)
    private ApplicationInfo mAndroidApplication;
    final ApexManager mApexManager;
    private final AppDataHelper mAppDataHelper;
    private final File mAppInstallDir;

    @Nullable
    final String mAppPredictionServicePackage;

    @Watched
    final AppsFilterImpl mAppsFilter;
    final ArtManagerService mArtManagerService;
    private final ArrayMap<String, FeatureInfo> mAvailableFeatures;
    final Handler mBackgroundHandler;
    private final BroadcastHelper mBroadcastHelper;
    private File mCacheDir;

    @NonNull
    final ChangedPackagesTracker mChangedPackagesTracker;
    final CompilerStats mCompilerStats;

    @Watched
    final ComponentResolver mComponentResolver;

    @Nullable
    final String mConfiguratorPackage;
    final Context mContext;
    ComponentName mCustomResolverComponentName;
    private final int mDefParseFlags;
    private final DefaultAppProvider mDefaultAppProvider;

    @Nullable
    final String mDefaultTextClassifierPackage;
    private final DeletePackageHelper mDeletePackageHelper;
    private IDevicePolicyManager mDevicePolicyManager;
    private final DexManager mDexManager;
    private final DexOptHelper mDexOptHelper;
    final ArraySet<Integer> mDirtyUsers;
    private final DistractingPackageHelper mDistractingPackageHelper;
    private final DomainVerificationConnection mDomainVerificationConnection;

    @NonNull
    final DomainVerificationManagerInternal mDomainVerificationManager;
    private final DynamicCodeLogger mDynamicCodeLogger;

    @Nullable
    private ArraySet<String> mExistingPackages;
    PackageManagerInternal.ExternalSourcesPolicy mExternalSourcesPolicy;
    final boolean mFactoryTest;
    private boolean mFirstBoot;
    private final FreeStorageHelper mFreeStorageHelper;

    @GuardedBy({"mLock"})
    final WatchedArrayMap<String, Integer> mFrozenPackages;
    private final SnapshotCache<WatchedArrayMap<String, Integer>> mFrozenPackagesSnapshot;
    final Handler mHandler;

    @Nullable
    final String mIncidentReportApproverPackage;
    final IncrementalManager mIncrementalManager;
    private final String mIncrementalVersion;
    private final InitAppsHelper mInitAppsHelper;

    @NonNull
    final Set<String> mInitialNonStoppedSystemPackages;
    final PackageManagerServiceInjector mInjector;
    final PackageManagerTracedLock mInstallLock;

    @NonNull
    private final InstallPackageHelper mInstallPackageHelper;

    @GuardedBy({"mInstallLock"})
    final Installer mInstaller;
    final PackageInstallerService mInstallerService;

    @Watched(manual = true)
    ActivityInfo mInstantAppInstallerActivity;

    @Watched(manual = true)
    private final ResolveInfo mInstantAppInstallerInfo;

    @Watched
    final InstantAppRegistry mInstantAppRegistry;
    final InstantAppResolverConnection mInstantAppResolverConnection;
    final ComponentName mInstantAppResolverSettingsComponent;

    @Watched
    private final WatchedArrayMap<ComponentName, ParsedInstrumentation> mInstrumentation;
    private final SnapshotCache<WatchedArrayMap<ComponentName, ParsedInstrumentation>> mInstrumentationSnapshot;
    final boolean mIsEngBuild;
    private final boolean mIsPreNMR1Upgrade;
    private final boolean mIsPreQUpgrade;
    private final boolean mIsUpgrade;
    private final boolean mIsUserDebugBuild;

    @Watched
    @GuardedBy({"mLock"})
    final WatchedSparseIntArray mIsolatedOwners;
    private final SnapshotCache<WatchedSparseIntArray> mIsolatedOwnersSnapshot;

    @NonNull
    @GuardedBy({"mKeepUninstalledPackages"})
    private final ArraySet<String> mKeepUninstalledPackages;
    private final LegacyPermissionManagerInternal mLegacyPermissionManager;
    private ComputerLocked mLiveComputer;
    final PackageManagerTracedLock mLock;
    final DisplayMetrics mMetrics;
    private final ModuleInfoProvider mModuleInfoProvider;
    final MovePackageHelper.MoveCallbacks mMoveCallbacks;
    int mNextInstallToken;
    private final AtomicInteger mNextMoveId;
    private final Map<String, InstallRequest> mNoKillInstallObservers;

    @NonNull
    private final OverlayConfig mOverlayConfig;

    @Nullable
    final String mOverlayConfigSignaturePackage;
    private final PackageManagerTracedLock mOverlayPathsLock;
    final PackageDexOptimizer mPackageDexOptimizer;

    @NonNull
    private final PackageMonitorCallbackHelper mPackageMonitorCallbackHelper;

    @NonNull
    private final PackageObserverHelper mPackageObserverHelper;
    final PackageParser2.Callback mPackageParserCallback;
    private final PackageProperty mPackageProperty;
    private final PackageStateMutator mPackageStateMutator;
    private final PackageManagerTracedLock mPackageStateWriteLock;

    @GuardedBy({"mLock"})
    private final PackageUsage mPackageUsage;

    @Watched
    @GuardedBy({"mLock"})
    final WatchedArrayMap<String, AndroidPackage> mPackages;
    private final SnapshotCache<WatchedArrayMap<String, AndroidPackage>> mPackagesSnapshot;
    final PendingPackageBroadcasts mPendingBroadcasts;
    final SparseArray<VerifyingSession> mPendingEnableRollback;
    int mPendingEnableRollbackToken;
    private final Map<String, InstallRequest> mPendingKillInstallObservers;
    final SparseArray<PackageVerificationState> mPendingVerification;
    int mPendingVerificationToken;
    PerUidReadTimeouts[] mPerUidReadTimeoutsCache;
    final PermissionManagerServiceInternal mPermissionManager;
    private AndroidPackage mPlatformPackage;
    private String[] mPlatformPackageOverlayPaths;
    private String[] mPlatformPackageOverlayResourceDirs;
    private final PreferredActivityHelper mPreferredActivityHelper;
    private Future<?> mPrepareAppDataFuture;
    private final int mPriorSdkVersion;
    final ProcessLoggingHandler mProcessLoggingHandler;
    boolean mPromoteSystemApps;

    @GuardedBy({"mProtectedBroadcasts"})
    final ArraySet<String> mProtectedBroadcasts;
    final ProtectedPackages mProtectedPackages;

    @Nullable
    final String mRecentsPackage;

    @Nullable
    List<File> mReleaseOnSystemReady;
    private final RemovePackageHelper mRemovePackageHelper;
    private String[] mReplacedResolverPackageOverlayPaths;
    private String[] mReplacedResolverPackageOverlayResourceDirs;

    @NonNull
    final String mRequiredInstallerPackage;

    @NonNull
    final String mRequiredPermissionControllerPackage;

    @NonNull
    private final String mRequiredSdkSandboxPackage;

    @NonNull
    final String mRequiredUninstallerPackage;

    @NonNull
    final String[] mRequiredVerifierPackages;

    @Watched(manual = true)
    private final ActivityInfo mResolveActivity;

    @Watched(manual = true)
    ComponentName mResolveComponentName;
    private final ResolveInfo mResolveInfo;
    private final ResolveIntentHelper mResolveIntentHelper;
    private boolean mResolverReplaced;

    @Nullable
    final String mRetailDemoPackage;
    final SparseArray<InstallRequest> mRunningInstalls;

    @Watched(manual = true)
    private volatile boolean mSafeMode;
    private final int mSdkVersion;
    private final String[] mSeparateProcesses;
    private long mServiceStartWithDelay;

    @Nullable
    final String mServicesExtensionPackageName;

    @Watched
    @GuardedBy({"mLock"})
    final Settings mSettings;

    @Nullable
    final String mSetupWizardPackage;

    @Watched
    private final SharedLibrariesImpl mSharedLibraries;

    @Nullable
    final String mSharedSystemSharedLibraryPackageName;
    final boolean mShouldStopSystemPackagesByDefault;
    private final Object mSnapshotLock;

    @Nullable
    private final SnapshotStatistics mSnapshotStatistics;
    private final StorageEventHelper mStorageEventHelper;

    @Nullable
    final String mStorageManagerPackage;
    private final SuspendPackageHelper mSuspendPackageHelper;

    @Watched(manual = true)
    private volatile boolean mSystemReady;

    @Nullable
    final String mSystemTextClassifierPackageName;
    private final TestUtilityService mTestUtilityService;
    final ArraySet<String> mTransferredPackages;
    final UserManagerService mUserManager;
    final UserNeedsBadgingCache mUserNeedsBadging;
    private final Watcher mWatcher;

    @Nullable
    final String mWearableSensingPackage;

    @Watched
    private final WatchedSparseBooleanArray mWebInstantAppsDisabled;
    public static final boolean DEBUG_COMPRESSION = Build.IS_DEBUGGABLE;
    public static final boolean DEBUG_INSTANT = Build.IS_DEBUGGABLE;
    static final int[] EMPTY_INT_ARRAY = new int[0];

    static class FindPreferredActivityBodyResult {
        boolean mChanged;
        ResolveInfo mPreferredResolveInfo;

        FindPreferredActivityBodyResult() {
        }
    }

    @Retention(RetentionPolicy.SOURCE)
    public @interface PackageStartability {
    }

    @Retention(RetentionPolicy.SOURCE)
    public @interface ScanFlags {
    }

    static {
        MIN_INSTALLABLE_TARGET_SDK = Flags.minTargetSdk24() ? 24 : 23;
        SYSTEM_PARTITIONS = Collections.unmodifiableList(PackagePartitions.getOrderedPartitions(new Function() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda21
            @Override // java.util.function.Function
            public final Object apply(Object obj) {
                return new ScanPartition((PackagePartitions.SystemPartition) obj);
            }
        }));
        EMPTY_PER_UID_READ_TIMEOUTS_ARRAY = new PerUidReadTimeouts[0];
        DEFERRED_NO_KILL_POST_DELETE_DELAY_MS_EXTENDED = TimeUnit.DAYS.toMillis(1L);
        PRUNE_UNUSED_SHARED_LIBRARIES_DELAY = TimeUnit.MINUTES.toMillis(3L);
        DEFAULT_UNUSED_STATIC_SHARED_LIB_MIN_CACHE_PERIOD = TimeUnit.DAYS.toMillis(7L);
        sThreadPriorityBooster = new ThreadPriorityBooster(-2, 3);
        sSnapshot = new AtomicReference<>();
        sSnapshotPendingVersion = new AtomicInteger(1);
        BACKGROUND_HANDLER_CALLBACK = new Handler.Callback() { // from class: com.android.server.pm.PackageManagerService.2
            @Override // android.os.Handler.Callback
            public boolean handleMessage(@NonNull Message message) {
                switch (message.what) {
                    case 14:
                        ((PackageManagerService) message.obj).writePendingRestrictions();
                        return true;
                    case 30:
                        ((Runnable) message.obj).run();
                        return true;
                    default:
                        return false;
                }
            }
        };
    }

    private static class DefaultSystemWrapper implements PackageManagerServiceInjector.SystemWrapper {
        private DefaultSystemWrapper() {
        }

        @Override // com.android.server.pm.PackageManagerServiceInjector.SystemWrapper
        public void disablePackageCaches() {
            PackageManager.disableApplicationInfoCache();
            PackageManager.disablePackageInfoCache();
            ApplicationPackageManager.invalidateGetPackagesForUidCache();
            ApplicationPackageManager.disableGetPackagesForUidCache();
            ApplicationPackageManager.invalidateHasSystemFeatureCache();
            PackageManager.corkPackageInfoCache();
        }

        @Override // com.android.server.pm.PackageManagerServiceInjector.SystemWrapper
        public void enablePackageCaches() {
            PackageManager.uncorkPackageInfoCache();
        }
    }

    public static void boostPriorityForPackageManagerTracedLockedSection() {
    }

    public static void resetPriorityAfterPackageManagerTracedLockedSection() {
    }

    public static void invalidatePackageInfoCache() {
        PackageManager.invalidatePackageInfoCache();
        onChanged();
    }

    class Snapshot {
        public static final int LIVE = 1;
        public static final int SNAPPED = 2;
        public final ApplicationInfo androidApplication;
        public final String appPredictionServicePackage;
        public final AppsFilterSnapshot appsFilter;
        public final ComponentResolverApi componentResolver;
        public final WatchedArrayMap<String, Integer> frozenPackages;
        public final ActivityInfo instantAppInstallerActivity;
        public final ResolveInfo instantAppInstallerInfo;
        public final InstantAppRegistry instantAppRegistry;
        public final WatchedArrayMap<ComponentName, ParsedInstrumentation> instrumentation;
        public final WatchedSparseIntArray isolatedOwners;
        public final WatchedArrayMap<String, AndroidPackage> packages;
        public final ActivityInfo resolveActivity;
        public final ComponentName resolveComponentName;
        public final PackageManagerService service;
        public final Settings settings;
        public final SharedLibrariesRead sharedLibraries;
        public final WatchedSparseBooleanArray webInstantAppsDisabled;

        Snapshot(int i) {
            ActivityInfo activityInfo;
            if (i == 2) {
                this.settings = PackageManagerService.this.mSettings.snapshot();
                this.isolatedOwners = (WatchedSparseIntArray) PackageManagerService.this.mIsolatedOwnersSnapshot.snapshot();
                this.packages = (WatchedArrayMap) PackageManagerService.this.mPackagesSnapshot.snapshot();
                this.instrumentation = (WatchedArrayMap) PackageManagerService.this.mInstrumentationSnapshot.snapshot();
                this.resolveComponentName = PackageManagerService.this.mResolveComponentName == null ? null : PackageManagerService.this.mResolveComponentName.clone();
                this.resolveActivity = new ActivityInfo(PackageManagerService.this.mResolveActivity);
                if (PackageManagerService.this.mInstantAppInstallerActivity == null) {
                    activityInfo = null;
                } else {
                    activityInfo = new ActivityInfo(PackageManagerService.this.mInstantAppInstallerActivity);
                }
                this.instantAppInstallerActivity = activityInfo;
                this.instantAppInstallerInfo = new ResolveInfo(PackageManagerService.this.mInstantAppInstallerInfo);
                this.webInstantAppsDisabled = PackageManagerService.this.mWebInstantAppsDisabled.snapshot();
                this.instantAppRegistry = PackageManagerService.this.mInstantAppRegistry.snapshot();
                this.androidApplication = PackageManagerService.this.mAndroidApplication != null ? new ApplicationInfo(PackageManagerService.this.mAndroidApplication) : null;
                this.appPredictionServicePackage = PackageManagerService.this.mAppPredictionServicePackage;
                this.appsFilter = PackageManagerService.this.mAppsFilter.snapshot();
                this.componentResolver = PackageManagerService.this.mComponentResolver.snapshot();
                this.frozenPackages = (WatchedArrayMap) PackageManagerService.this.mFrozenPackagesSnapshot.snapshot();
                this.sharedLibraries = PackageManagerService.this.mSharedLibraries.snapshot();
            } else if (i == 1) {
                this.settings = PackageManagerService.this.mSettings;
                this.isolatedOwners = PackageManagerService.this.mIsolatedOwners;
                this.packages = PackageManagerService.this.mPackages;
                this.instrumentation = PackageManagerService.this.mInstrumentation;
                this.resolveComponentName = PackageManagerService.this.mResolveComponentName;
                this.resolveActivity = PackageManagerService.this.mResolveActivity;
                this.instantAppInstallerActivity = PackageManagerService.this.mInstantAppInstallerActivity;
                this.instantAppInstallerInfo = PackageManagerService.this.mInstantAppInstallerInfo;
                this.webInstantAppsDisabled = PackageManagerService.this.mWebInstantAppsDisabled;
                this.instantAppRegistry = PackageManagerService.this.mInstantAppRegistry;
                this.androidApplication = PackageManagerService.this.mAndroidApplication;
                this.appPredictionServicePackage = PackageManagerService.this.mAppPredictionServicePackage;
                this.appsFilter = PackageManagerService.this.mAppsFilter;
                this.componentResolver = PackageManagerService.this.mComponentResolver;
                this.frozenPackages = PackageManagerService.this.mFrozenPackages;
                this.sharedLibraries = PackageManagerService.this.mSharedLibraries;
            } else {
                throw new IllegalArgumentException();
            }
            this.service = PackageManagerService.this;
        }
    }

    @NonNull
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
    public Computer snapshotComputer() {
        return snapshotComputer(true);
    }

    @NonNull
    @Deprecated
    public Computer snapshotComputer(boolean z) {
        boolean zHoldsLock = Thread.holdsLock(this.mLock);
        if (z && zHoldsLock) {
            return this.mLiveComputer;
        }
        Computer computer = sSnapshot.get();
        int i = sSnapshotPendingVersion.get();
        if (computer != null && computer.getVersion() == i) {
            return computer.use();
        }
        if (zHoldsLock) {
            Computer computerRebuildSnapshot = rebuildSnapshot(computer, i);
            sSnapshot.set(computerRebuildSnapshot);
            return computerRebuildSnapshot.use();
        }
        synchronized (this.mSnapshotLock) {
            try {
                Computer computer2 = sSnapshot.get();
                int i2 = sSnapshotPendingVersion.get();
                if (computer2 != null && computer2.getVersion() == i2) {
                    return computer2.use();
                }
                PackageManagerTracedLock packageManagerTracedLock = this.mLock;
                boostPriorityForPackageManagerTracedLockedSection();
                synchronized (packageManagerTracedLock) {
                    try {
                        Computer computer3 = sSnapshot.get();
                        int i3 = sSnapshotPendingVersion.get();
                        if (computer3 != null && computer3.getVersion() == i3) {
                            Computer computerUse = computer3.use();
                            resetPriorityAfterPackageManagerTracedLockedSection();
                            return computerUse;
                        }
                        Computer computerRebuildSnapshot2 = rebuildSnapshot(computer3, i3);
                        sSnapshot.set(computerRebuildSnapshot2);
                        Computer computerUse2 = computerRebuildSnapshot2.use();
                        resetPriorityAfterPackageManagerTracedLockedSection();
                        return computerUse2;
                    } catch (Throwable th) {
                        resetPriorityAfterPackageManagerTracedLockedSection();
                        throw th;
                    }
                }
            } catch (Throwable th2) {
                throw th2;
            }
        }
    }

    @GuardedBy({"mLock"})
    private Computer rebuildSnapshot(@Nullable Computer computer, int i) {
        long jCurrentTimeMicro = SystemClock.currentTimeMicro();
        int used = computer == null ? -1 : computer.getUsed();
        ComputerEngine computerEngine = new ComputerEngine(new Snapshot(2), i);
        long jCurrentTimeMicro2 = SystemClock.currentTimeMicro();
        if (this.mSnapshotStatistics != null) {
            this.mSnapshotStatistics.rebuild(jCurrentTimeMicro, jCurrentTimeMicro2, used, computerEngine.getPackageStates().size());
        }
        return computerEngine;
    }

    private ComputerLocked createLiveComputer() {
        return new ComputerLocked(new Snapshot(1));
    }

    public static void onChange(@Nullable Watchable watchable) {
        sSnapshotPendingVersion.incrementAndGet();
    }

    static void onChanged() {
        onChange(null);
    }

    void notifyInstallObserver(String str, boolean z) {
        InstallRequest installRequestRemove = z ? this.mPendingKillInstallObservers.remove(str) : this.mNoKillInstallObservers.remove(str);
        if (installRequestRemove != null) {
            notifyInstallObserver(installRequestRemove);
        }
    }

    void notifyInstallObserver(InstallRequest installRequest) {
        if (installRequest.getObserver() != null) {
            try {
                installRequest.getObserver().onPackageInstalled(installRequest.getName(), installRequest.getReturnCode(), installRequest.getReturnMsg(), extrasForInstallResult(installRequest));
            } catch (RemoteException e) {
                Slog.i(TAG, "Observer no longer exists.");
            }
        }
    }

    void scheduleDeferredNoKillInstallObserver(InstallRequest installRequest) {
        String packageName = installRequest.getPkg().getPackageName();
        this.mNoKillInstallObservers.put(packageName, installRequest);
        this.mHandler.sendMessageDelayed(this.mHandler.obtainMessage(24, packageName), 500L);
    }

    void scheduleDeferredNoKillPostDelete(CleanUpArgs cleanUpArgs) {
        long jLongValue;
        Message messageObtainMessage = this.mHandler.obtainMessage(23, cleanUpArgs);
        if (!Flags.improveInstallDontKill()) {
            jLongValue = BackupAgentTimeoutParameters.DEFAULT_QUOTA_EXCEEDED_TIMEOUT_MILLIS;
        } else {
            jLongValue = ((Long) Binder.withCleanCallingIdentity(new FunctionalUtils.ThrowingSupplier() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda4
                public final Object getOrThrow() {
                    return PackageManagerService.lambda$scheduleDeferredNoKillPostDelete$0();
                }
            })).longValue();
            Slog.w(TAG, "Delaying the deletion of <" + cleanUpArgs.getCodePath() + "> by " + jLongValue + "ms or till the next reboot");
        }
        this.mHandler.sendMessageDelayed(messageObtainMessage, jLongValue);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ Long lambda$scheduleDeferredNoKillPostDelete$0() throws Exception {
        return Long.valueOf(DeviceConfig.getLong("package_manager_service", PROPERTY_DEFERRED_NO_KILL_POST_DELETE_DELAY_MS_EXTENDED, DEFERRED_NO_KILL_POST_DELETE_DELAY_MS_EXTENDED));
    }

    void schedulePruneUnusedStaticSharedLibraries(boolean z) {
        this.mHandler.removeMessages(28);
        this.mHandler.sendEmptyMessageDelayed(28, z ? getPruneUnusedSharedLibrariesDelay() : 0L);
    }

    void scheduleDeferredPendingKillInstallObserver(InstallRequest installRequest) {
        String packageName = installRequest.getPkg().getPackageName();
        this.mPendingKillInstallObservers.put(packageName, installRequest);
        this.mHandler.sendMessageDelayed(this.mHandler.obtainMessage(29, packageName), 1000L);
    }

    private static long getPruneUnusedSharedLibrariesDelay() {
        return SystemProperties.getLong("debug.pm.prune_unused_shared_libraries_delay", PRUNE_UNUSED_SHARED_LIBRARIES_DELAY);
    }

    public void requestFileChecksums(@NonNull File file, @NonNull final String str, final int i, final int i2, @Nullable List list, @NonNull final IOnChecksumsReadyListener iOnChecksumsReadyListener) throws FileNotFoundException {
        if (!file.exists()) {
            throw new FileNotFoundException(file.getAbsolutePath());
        }
        Executor backgroundExecutor = this.mInjector.getBackgroundExecutor();
        final Handler backgroundHandler = this.mInjector.getBackgroundHandler();
        final Certificate[] certificateArrDecodeCertificates = list != null ? decodeCertificates(list) : null;
        final ArrayList arrayList = new ArrayList(1);
        arrayList.add(Pair.create(null, file));
        backgroundExecutor.execute(new Runnable() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda10
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$requestFileChecksums$4(backgroundHandler, arrayList, i, i2, str, certificateArrDecodeCertificates, iOnChecksumsReadyListener);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$requestFileChecksums$4(final Handler handler, List list, int i, int i2, String str, Certificate[] certificateArr, IOnChecksumsReadyListener iOnChecksumsReadyListener) {
        ApkChecksums.Injector.Producer producer = new ApkChecksums.Injector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda24
            @Override // com.android.server.pm.ApkChecksums.Injector.Producer
            public final Object produce() {
                return this.f$0.lambda$requestFileChecksums$1();
            }
        };
        ApkChecksums.Injector.Producer producer2 = new ApkChecksums.Injector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda25
            @Override // com.android.server.pm.ApkChecksums.Injector.Producer
            public final Object produce() {
                return PackageManagerService.lambda$requestFileChecksums$2(handler);
            }
        };
        PackageManagerServiceInjector packageManagerServiceInjector = this.mInjector;
        Objects.requireNonNull(packageManagerServiceInjector);
        ApkChecksums.getChecksums(list, i, i2, str, certificateArr, iOnChecksumsReadyListener, new ApkChecksums.Injector(producer, producer2, new PackageManagerService$$ExternalSyntheticLambda14(packageManagerServiceInjector), new ApkChecksums.Injector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda26
            @Override // com.android.server.pm.ApkChecksums.Injector.Producer
            public final Object produce() {
                return this.f$0.lambda$requestFileChecksums$3();
            }
        }));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ Context lambda$requestFileChecksums$1() {
        return this.mContext;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ Handler lambda$requestFileChecksums$2(Handler handler) {
        return handler;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ PackageManagerInternal lambda$requestFileChecksums$3() {
        return (PackageManagerInternal) this.mInjector.getLocalService(PackageManagerInternal.class);
    }

    void requestChecksumsInternal(@NonNull Computer computer, @NonNull String str, boolean z, final int i, final int i2, @Nullable List list, @NonNull final IOnChecksumsReadyListener iOnChecksumsReadyListener, int i3, @NonNull Executor executor, @NonNull final Handler handler) {
        final String str2;
        Objects.requireNonNull(str);
        Objects.requireNonNull(iOnChecksumsReadyListener);
        Objects.requireNonNull(executor);
        Objects.requireNonNull(handler);
        ApplicationInfo applicationInfoInternal = computer.getApplicationInfoInternal(str, 0L, Binder.getCallingUid(), i3);
        if (applicationInfoInternal == null) {
            throw new ParcelableException(new PackageManager.NameNotFoundException(str));
        }
        InstallSourceInfo installSourceInfo = computer.getInstallSourceInfo(str, i3);
        if (installSourceInfo != null) {
            String initiatingPackageName = installSourceInfo.getInitiatingPackageName();
            if (PackageManagerServiceUtils.isInstalledByAdb(initiatingPackageName)) {
                initiatingPackageName = installSourceInfo.getInstallingPackageName();
            }
            str2 = initiatingPackageName;
        } else {
            str2 = null;
        }
        final ArrayList arrayList = new ArrayList();
        arrayList.add(Pair.create(null, new File(applicationInfoInternal.sourceDir)));
        if (z && applicationInfoInternal.splitNames != null) {
            int length = applicationInfoInternal.splitNames.length;
            for (int i4 = 0; i4 < length; i4++) {
                arrayList.add(Pair.create(applicationInfoInternal.splitNames[i4], new File(applicationInfoInternal.splitSourceDirs[i4])));
            }
        }
        final Certificate[] certificateArrDecodeCertificates = list != null ? decodeCertificates(list) : null;
        executor.execute(new Runnable() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda64
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$requestChecksumsInternal$8(handler, arrayList, i, i2, str2, certificateArrDecodeCertificates, iOnChecksumsReadyListener);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$requestChecksumsInternal$8(final Handler handler, List list, int i, int i2, String str, Certificate[] certificateArr, IOnChecksumsReadyListener iOnChecksumsReadyListener) {
        ApkChecksums.Injector.Producer producer = new ApkChecksums.Injector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda12
            @Override // com.android.server.pm.ApkChecksums.Injector.Producer
            public final Object produce() {
                return this.f$0.lambda$requestChecksumsInternal$5();
            }
        };
        ApkChecksums.Injector.Producer producer2 = new ApkChecksums.Injector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda13
            @Override // com.android.server.pm.ApkChecksums.Injector.Producer
            public final Object produce() {
                return PackageManagerService.lambda$requestChecksumsInternal$6(handler);
            }
        };
        PackageManagerServiceInjector packageManagerServiceInjector = this.mInjector;
        Objects.requireNonNull(packageManagerServiceInjector);
        ApkChecksums.getChecksums(list, i, i2, str, certificateArr, iOnChecksumsReadyListener, new ApkChecksums.Injector(producer, producer2, new PackageManagerService$$ExternalSyntheticLambda14(packageManagerServiceInjector), new ApkChecksums.Injector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda15
            @Override // com.android.server.pm.ApkChecksums.Injector.Producer
            public final Object produce() {
                return this.f$0.lambda$requestChecksumsInternal$7();
            }
        }));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ Context lambda$requestChecksumsInternal$5() {
        return this.mContext;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ Handler lambda$requestChecksumsInternal$6(Handler handler) {
        return handler;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ PackageManagerInternal lambda$requestChecksumsInternal$7() {
        return (PackageManagerInternal) this.mInjector.getLocalService(PackageManagerInternal.class);
    }

    @NonNull
    private static Certificate[] decodeCertificates(@NonNull List list) {
        try {
            CertificateFactory certificateFactory = CertificateFactory.getInstance("X.509");
            Certificate[] certificateArr = new Certificate[list.size()];
            int size = list.size();
            for (int i = 0; i < size; i++) {
                certificateArr[i] = (X509Certificate) certificateFactory.generateCertificate(new ByteArrayInputStream((byte[]) list.get(i)));
            }
            return certificateArr;
        } catch (CertificateException e) {
            throw ExceptionUtils.propagate(e);
        }
    }

    private static Bundle extrasForInstallResult(InstallRequest installRequest) {
        Bundle bundle;
        switch (installRequest.getReturnCode()) {
            case -112:
                bundle = new Bundle();
                bundle.putString("android.content.pm.extra.FAILURE_EXISTING_PERMISSION", installRequest.getOrigPermission());
                bundle.putString("android.content.pm.extra.FAILURE_EXISTING_PACKAGE", installRequest.getOrigPackage());
                break;
            case 1:
                bundle = new Bundle();
                bundle.putBoolean("android.intent.extra.REPLACING", (installRequest.getRemovedInfo() == null || installRequest.getRemovedInfo().mRemovedPackage == null) ? false : true);
                break;
            default:
                bundle = null;
                break;
        }
        if (!installRequest.getWarnings().isEmpty()) {
            bundle.putStringArrayList("android.content.pm.extra.WARNINGS", installRequest.getWarnings());
        }
        return bundle;
    }

    ArchivedPackageParcel getArchivedPackageInternal(@NonNull String str, int i) {
        Objects.requireNonNull(str);
        snapshotComputer().enforceCrossUserPermission(Binder.getCallingUid(), i, true, true, "getArchivedPackage");
        ArchivedPackageParcel archivedPackageParcel = new ArchivedPackageParcel();
        archivedPackageParcel.packageName = str;
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                PackageSetting packageLPr = this.mSettings.getPackageLPr(str);
                if (packageLPr == null) {
                    resetPriorityAfterPackageManagerTracedLockedSection();
                    return null;
                }
                PackageUserStateInternal userStateOrDefault = packageLPr.getUserStateOrDefault(i);
                ArchiveState archiveState = userStateOrDefault.getArchiveState();
                if (archiveState == null && !userStateOrDefault.isInstalled()) {
                    resetPriorityAfterPackageManagerTracedLockedSection();
                    return null;
                }
                archivedPackageParcel.signingDetails = packageLPr.getSigningDetails();
                long versionCode = packageLPr.getVersionCode();
                archivedPackageParcel.versionCodeMajor = (int) (versionCode >> 32);
                archivedPackageParcel.versionCode = (int) versionCode;
                archivedPackageParcel.targetSdkVersion = packageLPr.getTargetSdkVersion();
                archivedPackageParcel.defaultToDeviceProtectedStorage = String.valueOf(packageLPr.isDefaultToDeviceProtectedStorage());
                archivedPackageParcel.requestLegacyExternalStorage = String.valueOf(packageLPr.isRequestLegacyExternalStorage());
                archivedPackageParcel.userDataFragile = String.valueOf(packageLPr.isUserDataFragile());
                resetPriorityAfterPackageManagerTracedLockedSection();
                try {
                    if (archiveState != null) {
                        archivedPackageParcel.archivedActivities = PackageArchiver.createArchivedActivities(archiveState);
                    } else {
                        archivedPackageParcel.archivedActivities = PackageArchiver.createArchivedActivities(this.mInstallerService.mPackageArchiver.getLauncherActivityInfos(str, i), ((ActivityManager) this.mContext.getSystemService(ActivityManager.class)).getLauncherLargeIconSize());
                    }
                    return archivedPackageParcel;
                } catch (Exception e) {
                    throw new IllegalArgumentException("Package does not have a main activity", e);
                }
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
    }

    void markPackageAsArchivedIfNeeded(PackageSetting packageSetting, ArchivedPackageParcel archivedPackageParcel, SparseArray<String> sparseArray, int[] iArr) {
        if (packageSetting == null || archivedPackageParcel == null || archivedPackageParcel.archivedActivities == null || sparseArray == null || iArr == null || iArr.length == 0) {
            return;
        }
        packageSetting.setPkg(null).setPendingRestore(true);
        for (int i : iArr) {
            packageSetting.modifyUserState(i).setInstalled(false);
        }
        String responsibleInstallerPackage = PackageArchiver.getResponsibleInstallerPackage(packageSetting);
        if (TextUtils.isEmpty(responsibleInstallerPackage)) {
            Slog.e(TAG, "Can't create archive state: responsible installer is empty");
            return;
        }
        for (int i2 : iArr) {
            ArchiveState archiveStateCreateArchiveState = this.mInstallerService.mPackageArchiver.createArchiveState(archivedPackageParcel, i2, responsibleInstallerPackage, sparseArray.get(i2));
            if (archiveStateCreateArchiveState != null) {
                packageSetting.modifyUserState(i2).setArchiveState(archiveStateCreateArchiveState);
            }
        }
    }

    void scheduleWriteSettings() {
        invalidatePackageInfoCache();
        if (!this.mHandler.hasMessages(13)) {
            this.mHandler.sendEmptyMessageDelayed(13, 10000L);
        }
    }

    void scheduleWritePackageListLocked(int i) {
        invalidatePackageInfoCache();
        if (!this.mHandler.hasMessages(19)) {
            Message messageObtainMessage = this.mHandler.obtainMessage(19);
            messageObtainMessage.arg1 = i;
            this.mHandler.sendMessageDelayed(messageObtainMessage, 10000L);
        }
    }

    void scheduleWritePackageRestrictions(UserHandle userHandle) {
        scheduleWritePackageRestrictions(userHandle == null ? -1 : userHandle.getIdentifier());
    }

    void scheduleWritePackageRestrictions(int i) {
        invalidatePackageInfoCache();
        if (i == -1) {
            synchronized (this.mDirtyUsers) {
                try {
                    for (int i2 : this.mUserManager.getUserIds()) {
                        this.mDirtyUsers.add(Integer.valueOf(i2));
                    }
                } catch (Throwable th) {
                    throw th;
                }
            }
        } else {
            if (!this.mUserManager.exists(i)) {
                return;
            }
            synchronized (this.mDirtyUsers) {
                this.mDirtyUsers.add(Integer.valueOf(i));
            }
        }
        if (!this.mBackgroundHandler.hasMessages(14)) {
            this.mBackgroundHandler.sendMessageDelayed(this.mBackgroundHandler.obtainMessage(14, this), 10000L);
        }
    }

    void writePendingRestrictions() {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mBackgroundHandler.removeMessages(14);
                synchronized (this.mDirtyUsers) {
                    if (this.mDirtyUsers.isEmpty()) {
                        resetPriorityAfterPackageManagerTracedLockedSection();
                        return;
                    }
                    Integer[] numArr = (Integer[]) this.mDirtyUsers.toArray(new IntFunction() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda66
                        @Override // java.util.function.IntFunction
                        public final Object apply(int i) {
                            return PackageManagerService.lambda$writePendingRestrictions$9(i);
                        }
                    });
                    this.mDirtyUsers.clear();
                    resetPriorityAfterPackageManagerTracedLockedSection();
                    this.mSettings.writePackageRestrictions(numArr);
                }
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ Integer[] lambda$writePendingRestrictions$9(int i) {
        return new Integer[i];
    }

    void writeSettings(boolean z) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mHandler.removeMessages(13);
                this.mBackgroundHandler.removeMessages(14);
                writeSettingsLPrTEMP(z);
                synchronized (this.mDirtyUsers) {
                    this.mDirtyUsers.clear();
                }
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        resetPriorityAfterPackageManagerTracedLockedSection();
    }

    void writePackageList(int i) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mHandler.removeMessages(19);
                this.mSettings.writePackageListLPr(i);
            } finally {
                resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    public static PackageManagerService main(final Context context, final Installer installer, @NonNull final DomainVerificationService domainVerificationService, boolean z) {
        PackageManagerServiceCompilerMapping.checkProperties();
        TimingsTraceAndSlog timingsTraceAndSlog = new TimingsTraceAndSlog("PackageManagerTiming", 262144L);
        timingsTraceAndSlog.traceBegin("create package manager");
        final PackageManagerTracedLock packageManagerTracedLock = new PackageManagerTracedLock("mLock");
        final PackageManagerTracedLock packageManagerTracedLock2 = new PackageManagerTracedLock("mInstallLock");
        ServiceThread serviceThread = new ServiceThread("PackageManagerBg", 10, true);
        serviceThread.start();
        final Handler handler = new Handler(serviceThread.getLooper(), BACKGROUND_HANDLER_CALLBACK);
        PackageAbiHelperImpl packageAbiHelperImpl = new PackageAbiHelperImpl();
        List<ScanPartition> list = SYSTEM_PARTITIONS;
        PackageManagerServiceInjector.Producer producer = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda28
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$10(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer2 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda39
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$11(context, packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer3 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda50
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$12(context, installer, packageManagerTracedLock2, packageManagerTracedLock, packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer4 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda53
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$13(domainVerificationService, handler, packageManagerTracedLock, packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer5 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda54
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$14(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer6 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda55
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$15(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer7 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda56
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$16(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer8 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda57
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$17(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer9 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda58
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$18(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer10 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda59
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$19(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer11 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda29
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$20(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer12 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda30
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$21(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer13 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda31
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$22(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer14 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda32
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$25(context, packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer15 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda33
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$26(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer16 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda34
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$27(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer17 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda35
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$28(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer18 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda36
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$29(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer19 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda37
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$30(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.ProducerWithArgument producerWithArgument = new PackageManagerServiceInjector.ProducerWithArgument() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda38
            @Override // com.android.server.pm.PackageManagerServiceInjector.ProducerWithArgument
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService, Object obj) {
                return PackageManagerService.lambda$main$31(packageManagerServiceInjector, packageManagerService, (ComponentName) obj);
            }
        };
        PackageManagerServiceInjector.Producer producer20 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda40
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$32(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer21 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda41
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$33(packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer22 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda42
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$34(domainVerificationService, packageManagerServiceInjector, packageManagerService);
            }
        };
        PackageManagerServiceInjector.Producer producer23 = new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda43
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$35(packageManagerServiceInjector, packageManagerService);
            }
        };
        DefaultSystemWrapper defaultSystemWrapper = new DefaultSystemWrapper();
        PackageManagerServiceInjector.ServiceProducer serviceProducer = new PackageManagerServiceInjector.ServiceProducer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda44
            @Override // com.android.server.pm.PackageManagerServiceInjector.ServiceProducer
            public final Object produce(Class cls) {
                return LocalServices.getService(cls);
            }
        };
        Objects.requireNonNull(context);
        PackageManagerServiceInjector packageManagerServiceInjector = new PackageManagerServiceInjector(context, packageManagerTracedLock, installer, packageManagerTracedLock2, packageAbiHelperImpl, handler, list, producer, producer2, producer3, producer4, producer5, producer6, producer7, producer8, producer9, producer10, producer11, producer12, producer13, producer14, producer15, producer16, producer17, producer18, producer19, producerWithArgument, producer20, producer21, producer22, producer23, defaultSystemWrapper, serviceProducer, new PackageManagerServiceInjector.ServiceProducer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda45
            @Override // com.android.server.pm.PackageManagerServiceInjector.ServiceProducer
            public final Object produce(Class cls) {
                return context.getSystemService(cls);
            }
        }, new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda46
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector2, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$36(packageManagerServiceInjector2, packageManagerService);
            }
        }, new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda47
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector2, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$37(packageManagerServiceInjector2, packageManagerService);
            }
        }, new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda48
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector2, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$38(context, packageManagerServiceInjector2, packageManagerService);
            }
        }, new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda49
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector2, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$39(packageManagerServiceInjector2, packageManagerService);
            }
        }, new PackageManagerServiceInjector.Producer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda51
            @Override // com.android.server.pm.PackageManagerServiceInjector.Producer
            public final Object produce(PackageManagerServiceInjector packageManagerServiceInjector2, PackageManagerService packageManagerService) {
                return PackageManagerService.lambda$main$40(packageManagerServiceInjector2, packageManagerService);
            }
        });
        final PackageManagerService packageManagerService = new PackageManagerService(packageManagerServiceInjector, z, PackagePartitions.FINGERPRINT, Build.IS_ENG, Build.IS_USERDEBUG, Build.VERSION.SDK_INT, Build.VERSION.INCREMENTAL);
        timingsTraceAndSlog.traceEnd();
        CompatChange.ChangeListener changeListener = new CompatChange.ChangeListener() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda52
            @Override // com.android.server.compat.CompatChange.ChangeListener
            public final void onCompatChange(String str) {
                PackageManagerService.lambda$main$42(this.f$0, str);
            }
        };
        packageManagerServiceInjector.getCompatibility().registerListener(143539591L, changeListener);
        packageManagerServiceInjector.getCompatibility().registerListener(168782947L, changeListener);
        packageManagerService.installAllowlistedSystemPackages();
        Objects.requireNonNull(packageManagerService);
        ServiceManager.addService("package", packageManagerService.new IPackageManagerImpl());
        ServiceManager.addService("package_native", new PackageManagerNative(packageManagerService));
        return packageManagerService;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ ComponentResolver lambda$main$10(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new ComponentResolver(packageManagerServiceInjector.getUserManagerService(), packageManagerService.mUserNeedsBadging);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ PermissionManagerServiceInternal lambda$main$11(Context context, PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return PermissionManagerService.create(context, packageManagerServiceInjector.getSystemConfig().getAvailableFeatures());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ UserManagerService lambda$main$12(Context context, Installer installer, PackageManagerTracedLock packageManagerTracedLock, PackageManagerTracedLock packageManagerTracedLock2, PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new UserManagerService(context, packageManagerService, new UserDataPreparer(installer, packageManagerTracedLock, context), packageManagerTracedLock2);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ Settings lambda$main$13(DomainVerificationService domainVerificationService, Handler handler, PackageManagerTracedLock packageManagerTracedLock, PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new Settings(Environment.getDataDirectory(), RuntimePermissionsPersistence.createInstance(), packageManagerServiceInjector.getPermissionManagerServiceInternal(), domainVerificationService, handler, packageManagerTracedLock);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ AppsFilterImpl lambda$main$14(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return AppsFilterImpl.create(packageManagerServiceInjector, (PackageManagerInternal) packageManagerServiceInjector.getLocalService(PackageManagerInternal.class));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ PlatformCompat lambda$main$15(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return (PlatformCompat) ServiceManager.getService("platform_compat");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ SystemConfig lambda$main$16(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return SystemConfig.getInstance();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ PackageDexOptimizer lambda$main$17(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new PackageDexOptimizer(packageManagerServiceInjector.getInstaller(), packageManagerServiceInjector.getInstallLock(), packageManagerServiceInjector.getContext(), "*dexopt*");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ DexManager lambda$main$18(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new DexManager(packageManagerServiceInjector.getContext(), packageManagerServiceInjector.getPackageDexOptimizer(), packageManagerServiceInjector.getDynamicCodeLogger());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ DynamicCodeLogger lambda$main$19(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new DynamicCodeLogger(packageManagerServiceInjector.getInstaller());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ ArtManagerService lambda$main$20(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new ArtManagerService(packageManagerServiceInjector.getContext(), packageManagerServiceInjector.getInstaller(), packageManagerServiceInjector.getInstallLock());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ ApexManager lambda$main$21(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return ApexManager.getInstance();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ IncrementalManager lambda$main$22(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return (IncrementalManager) packageManagerServiceInjector.getContext().getSystemService("incremental");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ RoleManager lambda$main$23(Context context) {
        return (RoleManager) context.getSystemService(RoleManager.class);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ DefaultAppProvider lambda$main$25(final Context context, PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new DefaultAppProvider(new Supplier() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda61
            @Override // java.util.function.Supplier
            public final Object get() {
                return PackageManagerService.lambda$main$23(context);
            }
        }, new Supplier() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda62
            @Override // java.util.function.Supplier
            public final Object get() {
                return PackageManagerService.lambda$main$24();
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ UserManagerInternal lambda$main$24() {
        return (UserManagerInternal) LocalServices.getService(UserManagerInternal.class);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ DisplayMetrics lambda$main$26(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new DisplayMetrics();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ PackageParser2 lambda$main$27(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new PackageParser2(packageManagerService.mSeparateProcesses, packageManagerServiceInjector.getDisplayMetrics(), new PackageCacher(packageManagerService.mCacheDir, packageManagerService.mPackageParserCallback), packageManagerService.mPackageParserCallback);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ PackageParser2 lambda$main$28(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new PackageParser2(packageManagerService.mSeparateProcesses, packageManagerServiceInjector.getDisplayMetrics(), (IPackageCacher) null, packageManagerService.mPackageParserCallback);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ PackageParser2 lambda$main$29(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new PackageParser2(packageManagerService.mSeparateProcesses, packageManagerServiceInjector.getDisplayMetrics(), (IPackageCacher) null, packageManagerService.mPackageParserCallback);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ PackageInstallerService lambda$main$30(final PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        Context context = packageManagerServiceInjector.getContext();
        Objects.requireNonNull(packageManagerServiceInjector);
        return new PackageInstallerService(context, packageManagerService, new Supplier() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda16
            @Override // java.util.function.Supplier
            public final Object get() {
                return packageManagerServiceInjector.getScanningPackageParser();
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ InstantAppResolverConnection lambda$main$31(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService, ComponentName componentName) {
        return new InstantAppResolverConnection(packageManagerServiceInjector.getContext(), componentName, "android.intent.action.RESOLVE_INSTANT_APP_PACKAGE");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ ModuleInfoProvider lambda$main$32(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new ModuleInfoProvider(packageManagerServiceInjector.getContext());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ LegacyPermissionManagerInternal lambda$main$33(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return LegacyPermissionManagerService.create(packageManagerServiceInjector.getContext());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ DomainVerificationManagerInternal lambda$main$34(DomainVerificationService domainVerificationService, PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return domainVerificationService;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ Handler lambda$main$35(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        ServiceThread serviceThread = new ServiceThread(TAG, 0, true);
        serviceThread.start();
        return new PackageHandler(serviceThread.getLooper(), packageManagerService);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ IBackupManager lambda$main$36(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return IBackupManager.Stub.asInterface(ServiceManager.getService(HostingRecord.HOSTING_TYPE_BACKUP));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ SharedLibrariesImpl lambda$main$37(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new SharedLibrariesImpl(packageManagerService, packageManagerServiceInjector);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ CrossProfileIntentFilterHelper lambda$main$38(Context context, PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new CrossProfileIntentFilterHelper(packageManagerServiceInjector.getSettings(), packageManagerServiceInjector.getUserManagerService(), packageManagerServiceInjector.getLock(), packageManagerServiceInjector.getUserManagerInternal(), context);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ UpdateOwnershipHelper lambda$main$39(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new UpdateOwnershipHelper();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ PackageMonitorCallbackHelper lambda$main$40(PackageManagerServiceInjector packageManagerServiceInjector, PackageManagerService packageManagerService) {
        return new PackageMonitorCallbackHelper();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$main$42(PackageManagerService packageManagerService, String str) {
        PackageManagerTracedLock packageManagerTracedLock = packageManagerService.mInstallLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                Computer computerSnapshotComputer = packageManagerService.snapshotComputer();
                PackageStateInternal packageStateInternal = computerSnapshotComputer.getPackageStateInternal(str);
                if (packageStateInternal == null) {
                    Slog.e(TAG, "Failed to find package setting " + str);
                    return;
                }
                AndroidPackage pkg = packageStateInternal.getPkg();
                SharedUserApi sharedUser = computerSnapshotComputer.getSharedUser(packageStateInternal.getSharedUserAppId());
                String seInfo = packageStateInternal.getSeInfo();
                if (pkg == null) {
                    Slog.e(TAG, "Failed to find package " + str);
                    return;
                }
                final String seInfo2 = SELinuxMMAC.getSeInfo(packageStateInternal, pkg, sharedUser, packageManagerService.mInjector.getCompatibility());
                if (!seInfo2.equals(seInfo)) {
                    Slog.i(TAG, "Updating seInfo for package " + str + " from: " + seInfo + " to: " + seInfo2);
                    packageManagerService.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda17
                        @Override // java.util.function.Consumer
                        public final void accept(Object obj) {
                            ((PackageStateWrite) obj).setOverrideSeInfo(seInfo2);
                        }
                    });
                    packageManagerService.mAppDataHelper.prepareAppDataAfterInstallLIF(pkg);
                }
            } finally {
                resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    private void installAllowlistedSystemPackages() {
        if (this.mUserManager.installWhitelistedSystemPackages(isFirstBoot(), isDeviceUpgrading(), this.mExistingPackages)) {
            scheduleWritePackageRestrictions(-1);
            scheduleWriteSettings();
        }
    }

    private void registerObservers(boolean z) {
        if (this.mPackages != null) {
            this.mPackages.registerObserver(this.mWatcher);
        }
        if (this.mSharedLibraries != null) {
            this.mSharedLibraries.registerObserver(this.mWatcher);
        }
        if (this.mInstrumentation != null) {
            this.mInstrumentation.registerObserver(this.mWatcher);
        }
        if (this.mWebInstantAppsDisabled != null) {
            this.mWebInstantAppsDisabled.registerObserver(this.mWatcher);
        }
        if (this.mAppsFilter != null) {
            this.mAppsFilter.registerObserver(this.mWatcher);
        }
        if (this.mInstantAppRegistry != null) {
            this.mInstantAppRegistry.registerObserver(this.mWatcher);
        }
        if (this.mSettings != null) {
            this.mSettings.registerObserver(this.mWatcher);
        }
        if (this.mIsolatedOwners != null) {
            this.mIsolatedOwners.registerObserver(this.mWatcher);
        }
        if (this.mComponentResolver != null) {
            this.mComponentResolver.registerObserver(this.mWatcher);
        }
        if (this.mFrozenPackages != null) {
            this.mFrozenPackages.registerObserver(this.mWatcher);
        }
        if (z) {
            Watchable.verifyWatchedAttributes(this, this.mWatcher, (this.mIsEngBuild || this.mIsUserDebugBuild) ? false : true);
        }
    }

    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
    public PackageManagerService(@NonNull PackageManagerServiceInjector packageManagerServiceInjector, @NonNull PackageManagerServiceTestParams packageManagerServiceTestParams) {
        this.mOverlayPathsLock = new PackageManagerTracedLock();
        this.mPackageStateMutator = new PackageStateMutator(new Function() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda5
            @Override // java.util.function.Function
            public final Object apply(Object obj) {
                return this.f$0.getPackageSettingForMutation((String) obj);
            }
        }, new Function() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda6
            @Override // java.util.function.Function
            public final Object apply(Object obj) {
                return this.f$0.getDisabledPackageSettingForMutation((String) obj);
            }
        });
        this.mPackages = new WatchedArrayMap<>();
        this.mPackagesSnapshot = new SnapshotCache.Auto(this.mPackages, this.mPackages, "PackageManagerService.mPackages");
        this.mIsolatedOwners = new WatchedSparseIntArray();
        this.mIsolatedOwnersSnapshot = new SnapshotCache.Auto(this.mIsolatedOwners, this.mIsolatedOwners, "PackageManagerService.mIsolatedOwners");
        this.mExistingPackages = null;
        this.mFrozenPackages = new WatchedArrayMap<>();
        this.mFrozenPackagesSnapshot = new SnapshotCache.Auto(this.mFrozenPackages, this.mFrozenPackages, "PackageManagerService.mFrozenPackages");
        this.mPackageObserverHelper = new PackageObserverHelper();
        this.mInstrumentation = new WatchedArrayMap<>();
        this.mInstrumentationSnapshot = new SnapshotCache.Auto(this.mInstrumentation, this.mInstrumentation, "PackageManagerService.mInstrumentation");
        this.mTransferredPackages = new ArraySet<>();
        this.mProtectedBroadcasts = new ArraySet<>();
        this.mPendingVerification = new SparseArray<>();
        this.mPendingEnableRollback = new SparseArray<>();
        this.mNextMoveId = new AtomicInteger();
        this.mPendingVerificationToken = 0;
        this.mPendingEnableRollbackToken = 0;
        this.mWebInstantAppsDisabled = new WatchedSparseBooleanArray();
        this.mResolveActivity = new ActivityInfo();
        this.mResolveInfo = new ResolveInfo();
        this.mPlatformPackageOverlayPaths = null;
        this.mPlatformPackageOverlayResourceDirs = null;
        this.mReplacedResolverPackageOverlayPaths = null;
        this.mReplacedResolverPackageOverlayResourceDirs = null;
        this.mResolverReplaced = false;
        this.mInstantAppInstallerInfo = new ResolveInfo();
        this.mNoKillInstallObservers = Collections.synchronizedMap(new HashMap());
        this.mPendingKillInstallObservers = Collections.synchronizedMap(new HashMap());
        this.mKeepUninstalledPackages = new ArraySet<>();
        this.mDevicePolicyManager = null;
        this.mPackageProperty = new PackageProperty();
        this.mDirtyUsers = new ArraySet<>();
        this.mRunningInstalls = new SparseArray<>();
        this.mNextInstallToken = 1;
        this.mPackageUsage = new PackageUsage();
        this.mCompilerStats = new CompilerStats();
        this.mWatcher = new Watcher() { // from class: com.android.server.pm.PackageManagerService.1
            @Override // com.android.server.utils.Watcher
            public void onChange(@Nullable Watchable watchable) {
                PackageManagerService.onChange(watchable);
            }
        };
        this.mSnapshotLock = new Object();
        this.mInjector = packageManagerServiceInjector;
        this.mInjector.bootstrap(this);
        this.mAppsFilter = packageManagerServiceInjector.getAppsFilter();
        this.mComponentResolver = packageManagerServiceInjector.getComponentResolver();
        this.mContext = packageManagerServiceInjector.getContext();
        this.mInstaller = packageManagerServiceInjector.getInstaller();
        this.mInstallLock = packageManagerServiceInjector.getInstallLock();
        this.mLock = packageManagerServiceInjector.getLock();
        this.mPackageStateWriteLock = this.mLock;
        this.mPermissionManager = packageManagerServiceInjector.getPermissionManagerServiceInternal();
        this.mSettings = packageManagerServiceInjector.getSettings();
        this.mUserManager = packageManagerServiceInjector.getUserManagerService();
        this.mUserNeedsBadging = new UserNeedsBadgingCache(this.mUserManager);
        this.mDomainVerificationManager = packageManagerServiceInjector.getDomainVerificationManagerInternal();
        this.mHandler = packageManagerServiceInjector.getHandler();
        this.mBackgroundHandler = packageManagerServiceInjector.getBackgroundHandler();
        this.mSharedLibraries = packageManagerServiceInjector.getSharedLibrariesImpl();
        this.mApexManager = packageManagerServiceTestParams.apexManager;
        this.mArtManagerService = packageManagerServiceTestParams.artManagerService;
        this.mAvailableFeatures = packageManagerServiceTestParams.availableFeatures;
        this.mDefParseFlags = packageManagerServiceTestParams.defParseFlags;
        this.mDefaultAppProvider = packageManagerServiceTestParams.defaultAppProvider;
        this.mLegacyPermissionManager = packageManagerServiceTestParams.legacyPermissionManagerInternal;
        this.mDexManager = packageManagerServiceTestParams.dexManager;
        this.mDynamicCodeLogger = packageManagerServiceTestParams.dynamicCodeLogger;
        this.mFactoryTest = packageManagerServiceTestParams.factoryTest;
        this.mIncrementalManager = packageManagerServiceTestParams.incrementalManager;
        this.mInstallerService = packageManagerServiceTestParams.installerService;
        this.mInstantAppRegistry = packageManagerServiceTestParams.instantAppRegistry;
        this.mChangedPackagesTracker = packageManagerServiceTestParams.changedPackagesTracker;
        this.mInstantAppResolverConnection = packageManagerServiceTestParams.instantAppResolverConnection;
        this.mInstantAppResolverSettingsComponent = packageManagerServiceTestParams.instantAppResolverSettingsComponent;
        this.mIsPreNMR1Upgrade = packageManagerServiceTestParams.isPreNmr1Upgrade;
        this.mIsPreQUpgrade = packageManagerServiceTestParams.isPreQupgrade;
        this.mPriorSdkVersion = packageManagerServiceTestParams.priorSdkVersion;
        this.mIsUpgrade = packageManagerServiceTestParams.isUpgrade;
        this.mMetrics = packageManagerServiceTestParams.Metrics;
        this.mModuleInfoProvider = packageManagerServiceTestParams.moduleInfoProvider;
        this.mMoveCallbacks = packageManagerServiceTestParams.moveCallbacks;
        this.mOverlayConfig = packageManagerServiceTestParams.overlayConfig;
        this.mPackageDexOptimizer = packageManagerServiceTestParams.packageDexOptimizer;
        this.mPackageParserCallback = packageManagerServiceTestParams.packageParserCallback;
        this.mPendingBroadcasts = packageManagerServiceTestParams.pendingPackageBroadcasts;
        this.mTestUtilityService = packageManagerServiceTestParams.testUtilityService;
        this.mProcessLoggingHandler = packageManagerServiceTestParams.processLoggingHandler;
        this.mProtectedPackages = packageManagerServiceTestParams.protectedPackages;
        this.mSeparateProcesses = packageManagerServiceTestParams.separateProcesses;
        this.mRequiredVerifierPackages = packageManagerServiceTestParams.requiredVerifierPackages;
        this.mRequiredInstallerPackage = packageManagerServiceTestParams.requiredInstallerPackage;
        this.mRequiredUninstallerPackage = packageManagerServiceTestParams.requiredUninstallerPackage;
        this.mRequiredPermissionControllerPackage = packageManagerServiceTestParams.requiredPermissionControllerPackage;
        this.mSetupWizardPackage = packageManagerServiceTestParams.setupWizardPackage;
        this.mStorageManagerPackage = packageManagerServiceTestParams.storageManagerPackage;
        this.mDefaultTextClassifierPackage = packageManagerServiceTestParams.defaultTextClassifierPackage;
        this.mSystemTextClassifierPackageName = packageManagerServiceTestParams.systemTextClassifierPackage;
        this.mRetailDemoPackage = packageManagerServiceTestParams.retailDemoPackage;
        this.mRecentsPackage = packageManagerServiceTestParams.recentsPackage;
        this.mAmbientContextDetectionPackage = packageManagerServiceTestParams.ambientContextDetectionPackage;
        this.mWearableSensingPackage = packageManagerServiceTestParams.wearableSensingPackage;
        this.mConfiguratorPackage = packageManagerServiceTestParams.configuratorPackage;
        this.mAppPredictionServicePackage = packageManagerServiceTestParams.appPredictionServicePackage;
        this.mIncidentReportApproverPackage = packageManagerServiceTestParams.incidentReportApproverPackage;
        this.mServicesExtensionPackageName = packageManagerServiceTestParams.servicesExtensionPackageName;
        this.mSharedSystemSharedLibraryPackageName = packageManagerServiceTestParams.sharedSystemSharedLibraryPackageName;
        this.mOverlayConfigSignaturePackage = packageManagerServiceTestParams.overlayConfigSignaturePackage;
        this.mResolveComponentName = packageManagerServiceTestParams.resolveComponentName;
        this.mRequiredSdkSandboxPackage = packageManagerServiceTestParams.requiredSdkSandboxPackage;
        this.mInitialNonStoppedSystemPackages = packageManagerServiceTestParams.initialNonStoppedSystemPackages;
        this.mShouldStopSystemPackagesByDefault = packageManagerServiceTestParams.shouldStopSystemPackagesByDefault;
        this.mLiveComputer = createLiveComputer();
        this.mSnapshotStatistics = null;
        this.mPackages.putAll(packageManagerServiceTestParams.packages);
        this.mFreeStorageHelper = packageManagerServiceTestParams.freeStorageHelper;
        this.mSdkVersion = packageManagerServiceTestParams.sdkVersion;
        this.mAppInstallDir = packageManagerServiceTestParams.appInstallDir;
        this.mIsEngBuild = packageManagerServiceTestParams.isEngBuild;
        this.mIsUserDebugBuild = packageManagerServiceTestParams.isUserDebugBuild;
        this.mIncrementalVersion = packageManagerServiceTestParams.incrementalVersion;
        this.mDomainVerificationConnection = new DomainVerificationConnection(this);
        this.mBroadcastHelper = packageManagerServiceTestParams.broadcastHelper;
        this.mAppDataHelper = packageManagerServiceTestParams.appDataHelper;
        this.mInstallPackageHelper = packageManagerServiceTestParams.installPackageHelper;
        this.mRemovePackageHelper = packageManagerServiceTestParams.removePackageHelper;
        this.mInitAppsHelper = packageManagerServiceTestParams.initAndSystemPackageHelper;
        this.mDeletePackageHelper = packageManagerServiceTestParams.deletePackageHelper;
        this.mPreferredActivityHelper = packageManagerServiceTestParams.preferredActivityHelper;
        this.mResolveIntentHelper = packageManagerServiceTestParams.resolveIntentHelper;
        this.mDexOptHelper = packageManagerServiceTestParams.dexOptHelper;
        this.mSuspendPackageHelper = packageManagerServiceTestParams.suspendPackageHelper;
        this.mDistractingPackageHelper = packageManagerServiceTestParams.distractingPackageHelper;
        this.mSharedLibraries.setDeletePackageHelper(this.mDeletePackageHelper);
        this.mStorageEventHelper = packageManagerServiceTestParams.storageEventHelper;
        this.mPackageMonitorCallbackHelper = packageManagerServiceTestParams.packageMonitorCallbackHelper;
        registerObservers(false);
        invalidatePackageInfoCache();
    }

    public PackageManagerService(PackageManagerServiceInjector packageManagerServiceInjector, boolean z, String str, boolean z2, boolean z3, int i, String str2) {
        String str3;
        this.mOverlayPathsLock = new PackageManagerTracedLock();
        this.mPackageStateMutator = new PackageStateMutator(new Function() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda5
            @Override // java.util.function.Function
            public final Object apply(Object obj) {
                return this.f$0.getPackageSettingForMutation((String) obj);
            }
        }, new Function() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda6
            @Override // java.util.function.Function
            public final Object apply(Object obj) {
                return this.f$0.getDisabledPackageSettingForMutation((String) obj);
            }
        });
        this.mPackages = new WatchedArrayMap<>();
        this.mPackagesSnapshot = new SnapshotCache.Auto(this.mPackages, this.mPackages, "PackageManagerService.mPackages");
        this.mIsolatedOwners = new WatchedSparseIntArray();
        this.mIsolatedOwnersSnapshot = new SnapshotCache.Auto(this.mIsolatedOwners, this.mIsolatedOwners, "PackageManagerService.mIsolatedOwners");
        this.mExistingPackages = null;
        this.mFrozenPackages = new WatchedArrayMap<>();
        this.mFrozenPackagesSnapshot = new SnapshotCache.Auto(this.mFrozenPackages, this.mFrozenPackages, "PackageManagerService.mFrozenPackages");
        this.mPackageObserverHelper = new PackageObserverHelper();
        this.mInstrumentation = new WatchedArrayMap<>();
        this.mInstrumentationSnapshot = new SnapshotCache.Auto(this.mInstrumentation, this.mInstrumentation, "PackageManagerService.mInstrumentation");
        this.mTransferredPackages = new ArraySet<>();
        this.mProtectedBroadcasts = new ArraySet<>();
        this.mPendingVerification = new SparseArray<>();
        this.mPendingEnableRollback = new SparseArray<>();
        this.mNextMoveId = new AtomicInteger();
        int i2 = 0;
        this.mPendingVerificationToken = 0;
        this.mPendingEnableRollbackToken = 0;
        this.mWebInstantAppsDisabled = new WatchedSparseBooleanArray();
        this.mResolveActivity = new ActivityInfo();
        this.mResolveInfo = new ResolveInfo();
        this.mPlatformPackageOverlayPaths = null;
        this.mPlatformPackageOverlayResourceDirs = null;
        this.mReplacedResolverPackageOverlayPaths = null;
        this.mReplacedResolverPackageOverlayResourceDirs = null;
        this.mResolverReplaced = false;
        this.mInstantAppInstallerInfo = new ResolveInfo();
        this.mNoKillInstallObservers = Collections.synchronizedMap(new HashMap());
        this.mPendingKillInstallObservers = Collections.synchronizedMap(new HashMap());
        this.mKeepUninstalledPackages = new ArraySet<>();
        this.mDevicePolicyManager = null;
        this.mPackageProperty = new PackageProperty();
        this.mDirtyUsers = new ArraySet<>();
        this.mRunningInstalls = new SparseArray<>();
        this.mNextInstallToken = 1;
        this.mPackageUsage = new PackageUsage();
        this.mCompilerStats = new CompilerStats();
        this.mWatcher = new Watcher() { // from class: com.android.server.pm.PackageManagerService.1
            @Override // com.android.server.utils.Watcher
            public void onChange(@Nullable Watchable watchable) {
                PackageManagerService.onChange(watchable);
            }
        };
        this.mSnapshotLock = new Object();
        this.mIsEngBuild = false;
        this.mIsUserDebugBuild = false;
        this.mSdkVersion = i;
        this.mIncrementalVersion = str2;
        this.mInjector = packageManagerServiceInjector;
        this.mInjector.getSystemWrapper().disablePackageCaches();
        TimingsTraceAndSlog timingsTraceAndSlog = new TimingsTraceAndSlog("PackageManagerTiming", 262144L);
        this.mPendingBroadcasts = new PendingPackageBroadcasts();
        this.mInjector.bootstrap(this);
        this.mLock = packageManagerServiceInjector.getLock();
        this.mPackageStateWriteLock = this.mLock;
        this.mInstallLock = packageManagerServiceInjector.getInstallLock();
        LockGuard.installLock(this.mLock, 3);
        EventLog.writeEvent(EventLogTags.BOOT_PROGRESS_PMS_START, SystemClock.uptimeMillis());
        this.mContext = packageManagerServiceInjector.getContext();
        this.mFactoryTest = z;
        this.mMetrics = packageManagerServiceInjector.getDisplayMetrics();
        this.mInstaller = packageManagerServiceInjector.getInstaller();
        this.mFreeStorageHelper = new FreeStorageHelper(this);
        timingsTraceAndSlog.traceBegin("createSubComponents");
        LocalServices.addService(PackageManagerInternal.class, new PackageManagerInternalImpl());
        LocalManagerRegistry.addManager(PackageManagerLocal.class, new PackageManagerLocalImpl(this));
        LocalServices.addService(TestUtilityService.class, this);
        this.mTestUtilityService = (TestUtilityService) LocalServices.getService(TestUtilityService.class);
        this.mUserManager = packageManagerServiceInjector.getUserManagerService();
        this.mUserNeedsBadging = new UserNeedsBadgingCache(this.mUserManager);
        this.mComponentResolver = packageManagerServiceInjector.getComponentResolver();
        this.mPermissionManager = packageManagerServiceInjector.getPermissionManagerServiceInternal();
        this.mSettings = packageManagerServiceInjector.getSettings();
        this.mIncrementalManager = this.mInjector.getIncrementalManager();
        this.mDefaultAppProvider = this.mInjector.getDefaultAppProvider();
        this.mLegacyPermissionManager = this.mInjector.getLegacyPermissionManagerInternal();
        final PlatformCompat compatibility = this.mInjector.getCompatibility();
        this.mPackageParserCallback = new PackageParser2.Callback() { // from class: com.android.server.pm.PackageManagerService.3
            public boolean isChangeEnabled(long j, @NonNull ApplicationInfo applicationInfo) {
                return compatibility.isChangeEnabled(j, applicationInfo);
            }

            public boolean hasFeature(String str4) {
                return PackageManagerService.this.hasSystemFeature(str4, 0);
            }

            public Set<String> getHiddenApiWhitelistedApps() {
                return SystemConfig.getInstance().getHiddenApiWhitelistedApps();
            }

            public Set<String> getInstallConstraintsAllowlist() {
                return SystemConfig.getInstance().getInstallConstraintsAllowlist();
            }
        };
        timingsTraceAndSlog.traceEnd();
        timingsTraceAndSlog.traceBegin("addSharedUsers");
        this.mSettings.addSharedUserLPw("android.uid.system", 1000, 1, 8);
        this.mSettings.addSharedUserLPw("android.uid.phone", 1001, 1, 8);
        this.mSettings.addSharedUserLPw("android.uid.log", 1007, 1, 8);
        this.mSettings.addSharedUserLPw("android.uid.nfc", 1027, 1, 8);
        this.mSettings.addSharedUserLPw("android.uid.bluetooth", 1002, 1, 8);
        this.mSettings.addSharedUserLPw("android.uid.shell", 2000, 1, 8);
        this.mSettings.addSharedUserLPw("android.uid.se", SE_UID, 1, 8);
        this.mSettings.addSharedUserLPw("android.uid.networkstack", NETWORKSTACK_UID, 1, 8);
        this.mSettings.addSharedUserLPw("android.uid.uwb", UWB_UID, 1, 8);
        timingsTraceAndSlog.traceEnd();
        String str4 = SystemProperties.get("debug.separate_processes");
        if (str4 != null && str4.length() > 0) {
            if (SettingsToPropertiesMapper.NAMESPACE_REBOOT_STAGING_DELIMITER.equals(str4)) {
                this.mDefParseFlags = 2;
                this.mSeparateProcesses = null;
                Slog.w(TAG, "Running with debug.separate_processes: * (ALL)");
            } else {
                this.mDefParseFlags = 0;
                this.mSeparateProcesses = str4.split(",");
                Slog.w(TAG, "Running with debug.separate_processes: " + str4);
            }
        } else {
            this.mDefParseFlags = 0;
            this.mSeparateProcesses = null;
        }
        this.mPackageDexOptimizer = packageManagerServiceInjector.getPackageDexOptimizer();
        this.mDexManager = packageManagerServiceInjector.getDexManager();
        this.mDynamicCodeLogger = packageManagerServiceInjector.getDynamicCodeLogger();
        this.mArtManagerService = packageManagerServiceInjector.getArtManagerService();
        this.mMoveCallbacks = new MovePackageHelper.MoveCallbacks(FgThread.get().getLooper());
        this.mSharedLibraries = this.mInjector.getSharedLibrariesImpl();
        this.mBackgroundHandler = packageManagerServiceInjector.getBackgroundHandler();
        ((DisplayManager) this.mContext.getSystemService(DisplayManager.class)).getDisplay(0).getMetrics(this.mMetrics);
        timingsTraceAndSlog.traceBegin("get system config");
        SystemConfig systemConfig = packageManagerServiceInjector.getSystemConfig();
        this.mAvailableFeatures = systemConfig.getAvailableFeatures();
        timingsTraceAndSlog.traceEnd();
        this.mProtectedPackages = new ProtectedPackages(this.mContext);
        this.mApexManager = packageManagerServiceInjector.getApexManager();
        this.mAppsFilter = this.mInjector.getAppsFilter();
        this.mChangedPackagesTracker = new ChangedPackagesTracker();
        this.mAppInstallDir = new File(Environment.getDataDirectory(), "app");
        this.mDomainVerificationConnection = new DomainVerificationConnection(this);
        this.mDomainVerificationManager = packageManagerServiceInjector.getDomainVerificationManagerInternal();
        this.mDomainVerificationManager.setConnection(this.mDomainVerificationConnection);
        this.mBroadcastHelper = new BroadcastHelper(this.mInjector);
        this.mPackageMonitorCallbackHelper = packageManagerServiceInjector.getPackageMonitorCallbackHelper();
        this.mAppDataHelper = new AppDataHelper(this);
        this.mRemovePackageHelper = new RemovePackageHelper(this, this.mAppDataHelper, this.mBroadcastHelper);
        this.mDeletePackageHelper = new DeletePackageHelper(this, this.mRemovePackageHelper, this.mBroadcastHelper);
        this.mInstallPackageHelper = new InstallPackageHelper(this, this.mAppDataHelper, this.mRemovePackageHelper, this.mDeletePackageHelper, this.mBroadcastHelper);
        this.mInstantAppRegistry = new InstantAppRegistry(this.mContext, this.mPermissionManager, this.mInjector.getUserManagerInternal(), this.mDeletePackageHelper);
        this.mSharedLibraries.setDeletePackageHelper(this.mDeletePackageHelper);
        this.mPreferredActivityHelper = new PreferredActivityHelper(this, this.mBroadcastHelper);
        this.mResolveIntentHelper = new ResolveIntentHelper(this.mContext, this.mPreferredActivityHelper, packageManagerServiceInjector.getCompatibility(), this.mUserManager, this.mDomainVerificationManager, this.mUserNeedsBadging, new Supplier() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda7
            @Override // java.util.function.Supplier
            public final Object get() {
                return this.f$0.lambda$new$43();
            }
        }, new Supplier() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda8
            @Override // java.util.function.Supplier
            public final Object get() {
                return this.f$0.lambda$new$44();
            }
        });
        this.mDexOptHelper = new DexOptHelper(this);
        this.mSuspendPackageHelper = new SuspendPackageHelper(this, this.mInjector, this.mBroadcastHelper, this.mProtectedPackages);
        this.mDistractingPackageHelper = new DistractingPackageHelper(this, this.mBroadcastHelper, this.mSuspendPackageHelper);
        this.mStorageEventHelper = new StorageEventHelper(this, this.mDeletePackageHelper, this.mRemovePackageHelper);
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mSnapshotStatistics = new SnapshotStatistics();
                sSnapshotPendingVersion.incrementAndGet();
                this.mLiveComputer = createLiveComputer();
                registerObservers(true);
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        resetPriorityAfterPackageManagerTracedLockedSection();
        ComputerLocked computerLocked = this.mLiveComputer;
        PackageManagerTracedLock packageManagerTracedLockAcquireLock = this.mInstallLock.acquireLock();
        try {
            PackageManagerTracedLock packageManagerTracedLock2 = this.mLock;
            boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock2) {
                try {
                    this.mHandler = packageManagerServiceInjector.getHandler();
                    this.mProcessLoggingHandler = new ProcessLoggingHandler();
                    Watchdog.getInstance().addThread(this.mHandler, 600000L);
                    ArrayMap<String, SystemConfig.SharedLibraryEntry> sharedLibraries = systemConfig.getSharedLibraries();
                    int size = sharedLibraries.size();
                    for (int i3 = 0; i3 < size; i3++) {
                        this.mSharedLibraries.addBuiltInSharedLibraryLPw(sharedLibraries.valueAt(i3));
                    }
                    int i4 = 0;
                    while (i4 < size) {
                        String strKeyAt = sharedLibraries.keyAt(i4);
                        SystemConfig.SharedLibraryEntry sharedLibraryEntryValueAt = sharedLibraries.valueAt(i4);
                        int length = sharedLibraryEntryValueAt.dependencies.length;
                        for (int i5 = i2; i5 < length; i5++) {
                            SharedLibraryInfo sharedLibraryInfo = computerLocked.getSharedLibraryInfo(sharedLibraryEntryValueAt.dependencies[i5], -1L);
                            if (sharedLibraryInfo != null) {
                                computerLocked.getSharedLibraryInfo(strKeyAt, -1L).addDependency(sharedLibraryInfo);
                            }
                        }
                        i4++;
                        i2 = 0;
                    }
                    SELinuxMMAC.readInstallPolicy();
                    timingsTraceAndSlog.traceBegin("loadFallbacks");
                    FallbackCategoryProvider.loadFallbacks();
                    timingsTraceAndSlog.traceEnd();
                    timingsTraceAndSlog.traceBegin("read user settings");
                    this.mFirstBoot = !this.mSettings.readLPw(computerLocked, this.mInjector.getUserManagerInternal().getUsers(true, false, false));
                    timingsTraceAndSlog.traceEnd();
                    if (this.mFirstBoot) {
                        timingsTraceAndSlog.traceBegin("setFirstBoot: ");
                        try {
                            this.mInstaller.setFirstBoot();
                        } catch (Installer.InstallerException e) {
                            Slog.w(TAG, "Could not set First Boot: ", e);
                        }
                        timingsTraceAndSlog.traceEnd();
                    }
                    this.mPermissionManager.readLegacyPermissionsTEMP(this.mSettings.mPermissions);
                    this.mPermissionManager.readLegacyPermissionStateTEMP();
                    if (this.mFirstBoot) {
                        DexOptHelper.requestCopyPreoptedFiles();
                    }
                    String string = Resources.getSystem().getString(R.string.config_batterymeterErrorPerimeterPath);
                    if (!TextUtils.isEmpty(string)) {
                        this.mCustomResolverComponentName = ComponentName.unflattenFromString(string);
                    }
                    long jUptimeMillis = SystemClock.uptimeMillis();
                    EventLog.writeEvent(EventLogTags.BOOT_PROGRESS_PMS_SYSTEM_SCAN_START, jUptimeMillis);
                    String str5 = System.getenv("BOOTCLASSPATH");
                    String str6 = System.getenv("SYSTEMSERVERCLASSPATH");
                    if (str5 == null) {
                        Slog.w(TAG, "No BOOTCLASSPATH found!");
                    }
                    if (str6 == null) {
                        Slog.w(TAG, "No SYSTEMSERVERCLASSPATH found!");
                    }
                    Settings.VersionInfo internalVersion = this.mSettings.getInternalVersion();
                    this.mIsUpgrade = !str.equals(internalVersion.fingerprint);
                    if (this.mIsUpgrade) {
                        PackageManagerServiceUtils.logCriticalInfo(4, "Upgrading from " + internalVersion.fingerprint + " (" + internalVersion.buildFingerprint + ") to " + PackagePartitions.FINGERPRINT + " (" + Build.FINGERPRINT + ")");
                    }
                    this.mPriorSdkVersion = this.mIsUpgrade ? internalVersion.sdkVersion : -1;
                    this.mInitAppsHelper = new InitAppsHelper(this, this.mApexManager, this.mInstallPackageHelper, this.mInjector.getSystemPartitions());
                    this.mPromoteSystemApps = this.mIsUpgrade && internalVersion.sdkVersion <= 22;
                    this.mIsPreNMR1Upgrade = this.mIsUpgrade && internalVersion.sdkVersion < 25;
                    this.mIsPreQUpgrade = this.mIsUpgrade && internalVersion.sdkVersion < 29;
                    WatchedArrayMap<String, PackageSetting> packagesLocked = this.mSettings.getPackagesLocked();
                    if (isDeviceUpgrading()) {
                        this.mExistingPackages = new ArraySet<>(packagesLocked.size());
                        for (int i6 = 0; i6 < packagesLocked.size(); i6++) {
                            this.mExistingPackages.add(packagesLocked.valueAt(i6).getPackageName());
                        }
                        timingsTraceAndSlog.traceBegin("cross profile intent filter update");
                        this.mInjector.getCrossProfileIntentFilterHelper().updateDefaultCrossProfileIntentFilter();
                        timingsTraceAndSlog.traceEnd();
                    }
                    this.mCacheDir = PackageManagerServiceUtils.preparePackageParserCache(this.mIsEngBuild, this.mIsUserDebugBuild, this.mIncrementalVersion);
                    this.mInitialNonStoppedSystemPackages = this.mInjector.getSystemConfig().getInitialNonStoppedSystemPackages();
                    this.mShouldStopSystemPackagesByDefault = this.mContext.getResources().getBoolean(R.bool.config_setColorTransformAccelerated);
                    final int[] userIds = this.mUserManager.getUserIds();
                    PackageParser2 scanningCachingPackageParser = this.mInjector.getScanningCachingPackageParser();
                    this.mOverlayConfig = this.mInitAppsHelper.initSystemApps(scanningCachingPackageParser, packagesLocked, userIds, jUptimeMillis);
                    this.mInitAppsHelper.initNonSystemApps(scanningCachingPackageParser, userIds, jUptimeMillis);
                    scanningCachingPackageParser.close();
                    this.mRequiredVerifierPackages = getRequiredButNotReallyRequiredVerifiersLPr(computerLocked);
                    this.mRequiredInstallerPackage = getRequiredInstallerLPr(computerLocked);
                    this.mRequiredUninstallerPackage = getRequiredUninstallerLPr(computerLocked);
                    this.mRequiredPermissionControllerPackage = getRequiredPermissionControllerLPr(computerLocked);
                    this.mStorageManagerPackage = getStorageManagerPackageName(computerLocked);
                    this.mSetupWizardPackage = getSetupWizardPackageNameImpl(computerLocked);
                    this.mComponentResolver.fixProtectedFilterPriorities(this.mSetupWizardPackage);
                    this.mDefaultTextClassifierPackage = ensureSystemPackageName(computerLocked, this.mContext.getString(R.string.config_primaryShortPressTargetActivity));
                    this.mSystemTextClassifierPackageName = ensureSystemPackageName(computerLocked, this.mContext.getString(R.string.config_defaultLaunchOnPrivateDisplayRouterActivity));
                    this.mConfiguratorPackage = ensureSystemPackageName(computerLocked, this.mContext.getString(R.string.config_defaultNetworkScorerPackageName));
                    this.mAppPredictionServicePackage = ensureSystemPackageName(computerLocked, getPackageFromComponentString(R.string.config_cameraShutterSound));
                    this.mIncidentReportApproverPackage = ensureSystemPackageName(computerLocked, this.mContext.getString(R.string.config_extensionFallbackPackageName));
                    this.mRetailDemoPackage = getRetailDemoPackageName();
                    this.mOverlayConfigSignaturePackage = ensureSystemPackageName(computerLocked, this.mInjector.getSystemConfig().getOverlayConfigSignaturePackage());
                    this.mRecentsPackage = ensureSystemPackageName(computerLocked, getPackageFromComponentString(R.string.config_oemCredentialManagerDialogComponent));
                    this.mAmbientContextDetectionPackage = ensureSystemPackageName(computerLocked, getPackageFromComponentString(R.string.config_cameraLiftTriggerSensorStringType));
                    this.mWearableSensingPackage = ensureSystemPackageName(computerLocked, getPackageFromComponentString(R.string.config_defaultNearbySharingComponent));
                    this.mSharedLibraries.updateAllSharedLibrariesLPw(null, null, Collections.unmodifiableMap(this.mPackages));
                    for (SharedUserSetting sharedUserSetting : this.mSettings.getAllSharedUsersLPw()) {
                        ScanPackageUtils.applyAdjustedAbiToSharedUser(sharedUserSetting, null, this.mInjector.getAbiHelper().getAdjustedAbiForSharedUser(sharedUserSetting.getPackageStates(), null));
                        sharedUserSetting.fixSeInfoLocked();
                        sharedUserSetting.updateProcesses();
                    }
                    this.mPackageUsage.read(packagesLocked);
                    this.mCompilerStats.read();
                    EventLog.writeEvent(EventLogTags.BOOT_PROGRESS_PMS_SCAN_END, SystemClock.uptimeMillis());
                    Slog.i(TAG, "Time to scan packages: " + ((SystemClock.uptimeMillis() - jUptimeMillis) / 1000.0f) + " seconds");
                    if (this.mIsUpgrade) {
                        Slog.i(TAG, "Partitions fingerprint changed from " + internalVersion.fingerprint + " to " + PackagePartitions.FINGERPRINT + "; regranting permissions for internal storage");
                    }
                    this.mPermissionManager.onStorageVolumeMounted(StorageManager.UUID_PRIVATE_INTERNAL, this.mIsUpgrade);
                    internalVersion.sdkVersion = this.mSdkVersion;
                    if (this.mPromoteSystemApps || this.mFirstBoot) {
                        List<UserInfo> users = this.mInjector.getUserManagerInternal().getUsers(true);
                        for (int i7 = 0; i7 < users.size(); i7++) {
                            this.mSettings.applyDefaultPreferredAppsLPw(users.get(i7).id);
                        }
                    }
                    if (this.mIsUpgrade) {
                        Slog.i(TAG, "Build fingerprint changed; clearing code caches");
                        for (int i8 = 0; i8 < packagesLocked.size(); i8++) {
                            PackageSetting packageSettingValueAt = packagesLocked.valueAt(i8);
                            if (Objects.equals(StorageManager.UUID_PRIVATE_INTERNAL, packageSettingValueAt.getVolumeUuid())) {
                                this.mAppDataHelper.clearAppDataLIF(packageSettingValueAt.getPkg(), -1, 131111);
                            }
                        }
                        internalVersion.buildFingerprint = Build.FINGERPRINT;
                        internalVersion.fingerprint = PackagePartitions.FINGERPRINT;
                    }
                    this.mPrepareAppDataFuture = this.mAppDataHelper.fixAppsDataOnBoot();
                    if (this.mIsPreQUpgrade) {
                        Slog.i(TAG, "Allowlisting all existing apps to hide their icons");
                        int size2 = packagesLocked.size();
                        for (int i9 = 0; i9 < size2; i9++) {
                            PackageSetting packageSettingValueAt2 = packagesLocked.valueAt(i9);
                            if ((packageSettingValueAt2.getFlags() & 1) == 0) {
                                packageSettingValueAt2.disableComponentLPw(PackageManager.APP_DETAILS_ACTIVITY_CLASS_NAME, 0);
                            }
                        }
                    }
                    this.mPromoteSystemApps = false;
                    internalVersion.databaseVersion = 3;
                    timingsTraceAndSlog.traceBegin("write settings");
                    writeSettingsLPrTEMP();
                    timingsTraceAndSlog.traceEnd();
                    EventLog.writeEvent(EventLogTags.BOOT_PROGRESS_PMS_READY, SystemClock.uptimeMillis());
                    this.mDomainVerificationManager.setProxy(DomainVerificationProxy.makeProxy(getIntentFilterVerifierComponentNameLPr(computerLocked), getDomainVerificationAgentComponentNameLPr(computerLocked, 0), this.mContext, this.mDomainVerificationManager, this.mDomainVerificationManager.getCollector(), this.mDomainVerificationConnection));
                    this.mServicesExtensionPackageName = getRequiredServicesExtensionPackageLPr(computerLocked);
                    this.mSharedSystemSharedLibraryPackageName = getRequiredSharedLibrary(computerLocked, "android.ext.shared", -1);
                    this.mSettings.setPermissionControllerVersion(computerLocked.getPackageInfo(this.mRequiredPermissionControllerPackage, 0L, 0).getLongVersionCode());
                    this.mRequiredSdkSandboxPackage = getRequiredSdkSandboxPackageName(computerLocked);
                    forEachPackageState(computerLocked, new Consumer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda9
                        @Override // java.util.function.Consumer
                        public final void accept(Object obj) {
                            this.f$0.lambda$new$45(userIds, (PackageStateInternal) obj);
                        }
                    });
                    this.mInstallerService = this.mInjector.getPackageInstallerService();
                    ComponentName instantAppResolver = getInstantAppResolver(computerLocked);
                    if (instantAppResolver != null) {
                        if (DEBUG_INSTANT) {
                            Slog.d(TAG, "Set ephemeral resolver: " + instantAppResolver);
                        }
                        this.mInstantAppResolverConnection = this.mInjector.getInstantAppResolverConnection(instantAppResolver);
                        this.mInstantAppResolverSettingsComponent = getInstantAppResolverSettingsLPr(computerLocked, instantAppResolver);
                        str3 = null;
                    } else {
                        str3 = null;
                        this.mInstantAppResolverConnection = null;
                        this.mInstantAppResolverSettingsComponent = null;
                    }
                    updateInstantAppInstallerLocked(str3);
                    HashMap map = new HashMap();
                    for (int i10 : userIds) {
                        map.put(Integer.valueOf(i10), computerLocked.getInstalledPackages(0L, i10).getList());
                    }
                    this.mDexManager.load(map);
                    this.mDynamicCodeLogger.load(map);
                    if (this.mIsUpgrade) {
                        FrameworkStatsLog.write(239, 13, SystemClock.uptimeMillis() - jUptimeMillis);
                    }
                    if (this.mFirstBoot || isDeviceUpgrading()) {
                        for (Map.Entry<String, String> entry : systemConfig.getAppMetadataFilePaths().entrySet()) {
                            String key = entry.getKey();
                            String value = entry.getValue();
                            value = new File(value).exists() ? value : str3;
                            PackageSetting disabledSystemPkgLPr = this.mSettings.getDisabledSystemPkgLPr(key);
                            if (disabledSystemPkgLPr == null) {
                                PackageSetting packageLPr = this.mSettings.getPackageLPr(key);
                                if (packageLPr != null) {
                                    packageLPr.setAppMetadataFilePath(value);
                                    if (Flags.aslInApkAppMetadataSource()) {
                                        packageLPr.setAppMetadataSource(3);
                                    }
                                } else {
                                    Slog.w(TAG, "Cannot set app metadata file for nonexistent package " + key);
                                }
                            } else {
                                disabledSystemPkgLPr.setAppMetadataFilePath(value);
                                if (Flags.aslInApkAppMetadataSource()) {
                                    disabledSystemPkgLPr.setAppMetadataSource(3);
                                }
                            }
                        }
                    }
                    this.mLiveComputer = createLiveComputer();
                } catch (Throwable th2) {
                    resetPriorityAfterPackageManagerTracedLockedSection();
                    throw th2;
                }
            }
            resetPriorityAfterPackageManagerTracedLockedSection();
            if (packageManagerTracedLockAcquireLock != null) {
                packageManagerTracedLockAcquireLock.close();
            }
            this.mModuleInfoProvider = this.mInjector.getModuleInfoProvider();
            this.mInjector.getSystemWrapper().enablePackageCaches();
            this.mInstaller.setWarnIfHeld(this.mLock);
            ParsingPackageUtils.readConfigUseRoundIcon(this.mContext.getResources());
            this.mServiceStartWithDelay = SystemClock.uptimeMillis() + 60000;
            Slog.i(TAG, "Fix for b/169414761 is applied");
        } catch (Throwable th3) {
            if (packageManagerTracedLockAcquireLock == null) {
                throw th3;
            }
            try {
                packageManagerTracedLockAcquireLock.close();
                throw th3;
            } catch (Throwable th4) {
                th3.addSuppressed(th4);
                throw th3;
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ ResolveInfo lambda$new$43() {
        return this.mResolveInfo;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ ActivityInfo lambda$new$44() {
        return this.mInstantAppInstallerActivity;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$new$45(int[] iArr, PackageStateInternal packageStateInternal) {
        if (packageStateInternal.getAndroidPackage() == null || packageStateInternal.isSystem()) {
            return;
        }
        for (int i : iArr) {
            if (packageStateInternal.getUserStateOrDefault(i).isInstantApp() && packageStateInternal.getUserStateOrDefault(i).isInstalled()) {
                this.mInstantAppRegistry.addInstantApp(i, packageStateInternal.getAppId());
            }
        }
    }

    @GuardedBy({"mLock"})
    void updateInstantAppInstallerLocked(String str) {
        if (this.mInstantAppInstallerActivity != null && !this.mInstantAppInstallerActivity.getComponentName().getPackageName().equals(str)) {
            return;
        }
        setUpInstantAppInstallerActivityLP(getInstantAppInstallerLPr());
    }

    public boolean isFirstBoot() {
        return this.mFirstBoot;
    }

    public boolean isDeviceUpgrading() {
        return this.mIsUpgrade || SystemProperties.getBoolean("persist.pm.mock-upgrade", false);
    }

    @NonNull
    private String[] getRequiredButNotReallyRequiredVerifiersLPr(@NonNull Computer computer) {
        List<ResolveInfo> listQueryIntentReceiversInternal = this.mResolveIntentHelper.queryIntentReceiversInternal(computer, new Intent("android.intent.action.PACKAGE_NEEDS_VERIFICATION"), PACKAGE_MIME_TYPE, 1835008L, 0, Binder.getCallingUid());
        int size = listQueryIntentReceiversInternal.size();
        if (size == 0) {
            Log.w(TAG, "There should probably be a verifier, but, none were found");
            return EmptyArray.STRING;
        }
        if (size <= 2) {
            String[] strArr = new String[size];
            for (int i = 0; i < size; i++) {
                strArr[i] = listQueryIntentReceiversInternal.get(i).getComponentInfo().packageName;
                if (TextUtils.isEmpty(strArr[i])) {
                    throw new RuntimeException("Invalid verifier: " + listQueryIntentReceiversInternal);
                }
            }
            return strArr;
        }
        throw new RuntimeException("There must be no more than 2 verifiers; found " + listQueryIntentReceiversInternal);
    }

    @NonNull
    private String getRequiredSharedLibrary(@NonNull Computer computer, @NonNull String str, int i) {
        SharedLibraryInfo sharedLibraryInfo = computer.getSharedLibraryInfo(str, i);
        if (sharedLibraryInfo == null) {
            throw new IllegalStateException("Missing required shared library:" + str);
        }
        String packageName = sharedLibraryInfo.getPackageName();
        if (packageName == null) {
            throw new IllegalStateException("Expected a package for shared library " + str);
        }
        return packageName;
    }

    @NonNull
    private String getRequiredServicesExtensionPackageLPr(@NonNull Computer computer) {
        String string = this.mContext.getString(R.string.config_primaryShortPressTargetActivity);
        if (TextUtils.isEmpty(string)) {
            return "empty";
        }
        String strEnsureSystemPackageName = ensureSystemPackageName(computer, string);
        if (TextUtils.isEmpty(strEnsureSystemPackageName)) {
            throw new RuntimeException("Required services extension package is missing, config_servicesExtensionPackage had defined with " + string + ", but can not find the package info on the system image, check if the package has a problem.");
        }
        return strEnsureSystemPackageName;
    }

    @NonNull
    private String getRequiredInstallerLPr(@NonNull Computer computer) {
        Intent intent = new Intent("android.intent.action.INSTALL_PACKAGE");
        intent.addCategory("android.intent.category.DEFAULT");
        intent.setDataAndType(Uri.parse("content://com.example/foo.apk"), PACKAGE_MIME_TYPE);
        List<ResolveInfo> listQueryIntentActivitiesInternal = computer.queryIntentActivitiesInternal(intent, PACKAGE_MIME_TYPE, 1835008L, 0);
        if (listQueryIntentActivitiesInternal.size() == 1) {
            if (!listQueryIntentActivitiesInternal.get(0).activityInfo.applicationInfo.isPrivilegedApp()) {
                throw new RuntimeException("The installer must be a privileged app");
            }
            return listQueryIntentActivitiesInternal.get(0).getComponentInfo().packageName;
        }
        throw new RuntimeException("There must be exactly one installer; found " + listQueryIntentActivitiesInternal);
    }

    @NonNull
    private String getRequiredUninstallerLPr(@NonNull Computer computer) {
        Intent intent = new Intent("android.intent.action.UNINSTALL_PACKAGE");
        intent.addCategory("android.intent.category.DEFAULT");
        intent.setData(Uri.fromParts("package", "foo.bar", null));
        ResolveInfo resolveInfoResolveIntentInternal = this.mResolveIntentHelper.resolveIntentInternal(computer, intent, null, 1835008L, 0L, 0, false, Binder.getCallingUid(), Binder.getCallingPid());
        if (resolveInfoResolveIntentInternal == null || this.mResolveActivity.name.equals(resolveInfoResolveIntentInternal.getComponentInfo().name)) {
            throw new RuntimeException("There must be exactly one uninstaller; found " + resolveInfoResolveIntentInternal);
        }
        return resolveInfoResolveIntentInternal.getComponentInfo().packageName;
    }

    @NonNull
    private String getRequiredPermissionControllerLPr(@NonNull Computer computer) {
        Intent intent = new Intent("android.intent.action.MANAGE_PERMISSIONS");
        intent.addCategory("android.intent.category.DEFAULT");
        List<ResolveInfo> listQueryIntentActivitiesInternal = computer.queryIntentActivitiesInternal(intent, null, 1835008L, 0);
        if (listQueryIntentActivitiesInternal.size() == 1) {
            if (!listQueryIntentActivitiesInternal.get(0).activityInfo.applicationInfo.isPrivilegedApp()) {
                throw new RuntimeException("The permissions manager must be a privileged app");
            }
            return listQueryIntentActivitiesInternal.get(0).getComponentInfo().packageName;
        }
        throw new RuntimeException("There must be exactly one permissions manager; found " + listQueryIntentActivitiesInternal);
    }

    @NonNull
    private ComponentName getIntentFilterVerifierComponentNameLPr(@NonNull Computer computer) {
        List<ResolveInfo> listQueryIntentReceiversInternal = this.mResolveIntentHelper.queryIntentReceiversInternal(computer, new Intent("android.intent.action.INTENT_FILTER_NEEDS_VERIFICATION"), PACKAGE_MIME_TYPE, 1835008L, 0, Binder.getCallingUid());
        int size = listQueryIntentReceiversInternal.size();
        ResolveInfo resolveInfo = null;
        for (int i = 0; i < size; i++) {
            ResolveInfo resolveInfo2 = listQueryIntentReceiversInternal.get(i);
            if (checkPermission("android.permission.INTENT_FILTER_VERIFICATION_AGENT", resolveInfo2.getComponentInfo().packageName, 0) == 0 && (resolveInfo == null || resolveInfo2.priority > resolveInfo.priority)) {
                resolveInfo = resolveInfo2;
            }
        }
        if (resolveInfo != null) {
            return resolveInfo.getComponentInfo().getComponentName();
        }
        Slog.w(TAG, "Intent filter verifier not found");
        return null;
    }

    @Nullable
    private ComponentName getDomainVerificationAgentComponentNameLPr(@NonNull Computer computer, int i) {
        List<ResolveInfo> listQueryIntentReceiversInternal = this.mResolveIntentHelper.queryIntentReceiversInternal(computer, new Intent("android.intent.action.DOMAINS_NEED_VERIFICATION"), null, 1835008L, i, Binder.getCallingUid());
        int size = listQueryIntentReceiversInternal.size();
        ResolveInfo resolveInfo = null;
        for (int i2 = 0; i2 < size; i2++) {
            ResolveInfo resolveInfo2 = listQueryIntentReceiversInternal.get(i2);
            String str = resolveInfo2.getComponentInfo().packageName;
            if (checkPermission("android.permission.DOMAIN_VERIFICATION_AGENT", str, i) != 0) {
                Slog.w(TAG, "Domain verification agent found but does not hold permission: " + str);
            } else if (resolveInfo == null || resolveInfo2.priority > resolveInfo.priority) {
                if (computer.isComponentEffectivelyEnabled(resolveInfo2.getComponentInfo(), UserHandle.of(i))) {
                    resolveInfo = resolveInfo2;
                } else {
                    Slog.w(TAG, "Domain verification agent found but not enabled");
                }
            }
        }
        if (resolveInfo != null) {
            return resolveInfo.getComponentInfo().getComponentName();
        }
        Slog.w(TAG, "Domain verification agent not found");
        return null;
    }

    @Nullable
    ComponentName getInstantAppResolver(@NonNull Computer computer) {
        String[] stringArray = this.mContext.getResources().getStringArray(R.array.config_emergency_iso_country_codes);
        if (stringArray.length == 0 && !Build.IS_DEBUGGABLE) {
            if (DEBUG_INSTANT) {
                Slog.d(TAG, "Ephemeral resolver NOT found; empty package list");
            }
            return null;
        }
        List<ResolveInfo> listQueryIntentServicesInternal = computer.queryIntentServicesInternal(new Intent("android.intent.action.RESOLVE_INSTANT_APP_PACKAGE"), null, (!Build.IS_DEBUGGABLE ? 1048576 : 0) | 786432, 0, Binder.getCallingUid(), -1, false, false);
        int size = listQueryIntentServicesInternal.size();
        if (size == 0) {
            if (DEBUG_INSTANT) {
                Slog.d(TAG, "Ephemeral resolver NOT found; no matching intent filters");
            }
            return null;
        }
        ArraySet arraySet = new ArraySet(Arrays.asList(stringArray));
        for (int i = 0; i < size; i++) {
            ResolveInfo resolveInfo = listQueryIntentServicesInternal.get(i);
            if (resolveInfo.serviceInfo != null) {
                String str = resolveInfo.serviceInfo.packageName;
                if (!arraySet.contains(str) && !Build.IS_DEBUGGABLE) {
                    if (DEBUG_INSTANT) {
                        Slog.d(TAG, "Ephemeral resolver not in allowed package list; pkg: " + str + ", info:" + resolveInfo);
                    }
                } else {
                    if (DEBUG_INSTANT) {
                        Slog.v(TAG, "Ephemeral resolver found; pkg: " + str + ", info:" + resolveInfo);
                    }
                    return new ComponentName(str, resolveInfo.serviceInfo.name);
                }
            }
        }
        if (DEBUG_INSTANT) {
            Slog.v(TAG, "Ephemeral resolver NOT found");
        }
        return null;
    }

    @GuardedBy({"mLock"})
    @Nullable
    private ActivityInfo getInstantAppInstallerLPr() {
        String[] strArr;
        if (this.mIsEngBuild) {
            strArr = new String[]{"android.intent.action.INSTALL_INSTANT_APP_PACKAGE_TEST", "android.intent.action.INSTALL_INSTANT_APP_PACKAGE"};
        } else {
            strArr = new String[]{"android.intent.action.INSTALL_INSTANT_APP_PACKAGE"};
        }
        int i = (this.mIsEngBuild ? 0 : 1048576) | (-2146697216);
        Computer computerSnapshotComputer = snapshotComputer();
        Intent intent = new Intent();
        intent.addCategory("android.intent.category.DEFAULT");
        intent.setDataAndType(Uri.fromFile(new File("foo.apk")), PACKAGE_MIME_TYPE);
        List<ResolveInfo> listQueryIntentActivitiesInternal = null;
        for (String str : strArr) {
            intent.setAction(str);
            listQueryIntentActivitiesInternal = computerSnapshotComputer.queryIntentActivitiesInternal(intent, PACKAGE_MIME_TYPE, i, 0);
            if (!listQueryIntentActivitiesInternal.isEmpty()) {
                break;
            }
            if (DEBUG_INSTANT) {
                Slog.d(TAG, "Instant App installer not found with " + str);
            }
        }
        Iterator<ResolveInfo> it = listQueryIntentActivitiesInternal.iterator();
        while (it.hasNext()) {
            if (checkPermission("android.permission.INSTALL_PACKAGES", it.next().activityInfo.packageName, 0) != 0 && !this.mIsEngBuild) {
                it.remove();
            }
        }
        if (listQueryIntentActivitiesInternal.size() == 0) {
            return null;
        }
        if (listQueryIntentActivitiesInternal.size() == 1) {
            return (ActivityInfo) listQueryIntentActivitiesInternal.get(0).getComponentInfo();
        }
        throw new RuntimeException("There must be at most one ephemeral installer; found " + listQueryIntentActivitiesInternal);
    }

    @Nullable
    private ComponentName getInstantAppResolverSettingsLPr(@NonNull Computer computer, @NonNull ComponentName componentName) {
        List<ResolveInfo> listQueryIntentActivitiesInternal = computer.queryIntentActivitiesInternal(new Intent("android.intent.action.INSTANT_APP_RESOLVER_SETTINGS").addCategory("android.intent.category.DEFAULT").setPackage(componentName.getPackageName()), null, 786432L, 0);
        if (listQueryIntentActivitiesInternal.isEmpty()) {
            return null;
        }
        return listQueryIntentActivitiesInternal.get(0).getComponentInfo().getComponentName();
    }

    public PermissionGroupInfo getPermissionGroupInfo(String str, int i) {
        return ((PermissionManager) this.mContext.getSystemService(PermissionManager.class)).getPermissionGroupInfo(str, i);
    }

    public void freeAllAppCacheAboveQuota(String str) throws IOException {
        try {
            PackageManagerTracedLock packageManagerTracedLockAcquireLock = this.mInstallLock.acquireLock();
            try {
                this.mInstaller.freeCache(str, JobStatus.NO_LATEST_RUNTIME, 2304);
                if (packageManagerTracedLockAcquireLock != null) {
                    packageManagerTracedLockAcquireLock.close();
                }
            } catch (Throwable th) {
                if (packageManagerTracedLockAcquireLock != null) {
                    try {
                        packageManagerTracedLockAcquireLock.close();
                    } catch (Throwable th2) {
                        th.addSuppressed(th2);
                    }
                }
                throw th;
            }
        } catch (Installer.InstallerException e) {
        }
    }

    public void freeStorage(String str, long j, int i) throws IOException {
        this.mFreeStorageHelper.freeStorage(str, j, i);
    }

    int freeCacheForInstallation(int i, PackageLite packageLite, String str, String str2, int i2) {
        return this.mFreeStorageHelper.freeCacheForInstallation(i, packageLite, str, str2, i2);
    }

    public ModuleInfo getModuleInfo(String str, int i) {
        return this.mModuleInfoProvider.getModuleInfo(str, i);
    }

    void updateSequenceNumberLP(PackageSetting packageSetting, int[] iArr) {
        this.mChangedPackagesTracker.updateSequenceNumber(packageSetting.getPackageName(), iArr);
    }

    public boolean hasSystemFeature(String str, int i) {
        FeatureInfo featureInfo = this.mAvailableFeatures.get(str);
        return featureInfo != null && featureInfo.version >= i;
    }

    public int checkPermission(String str, String str2, int i) {
        return this.mPermissionManager.checkPermission(str2, str, "default:0", i);
    }

    public String getSdkSandboxPackageName() {
        return this.mRequiredSdkSandboxPackage;
    }

    String getPackageInstallerPackageName() {
        return this.mRequiredInstallerPackage;
    }

    void requestInstantAppResolutionPhaseTwo(AuxiliaryResolveInfo auxiliaryResolveInfo, Intent intent, String str, String str2, @Nullable String str3, boolean z, Bundle bundle, int i) {
        this.mHandler.sendMessage(this.mHandler.obtainMessage(20, new InstantAppRequest(auxiliaryResolveInfo, intent, str, str2, str3, z, i, bundle, false, auxiliaryResolveInfo.hostDigestPrefixSecure, auxiliaryResolveInfo.token)));
    }

    @NonNull
    public ParceledListSlice<ResolveInfo> queryIntentReceivers(@NonNull Computer computer, Intent intent, String str, long j, int i) {
        return new ParceledListSlice<>(this.mResolveIntentHelper.queryIntentReceiversInternal(computer, intent, str, j, i, Binder.getCallingUid()));
    }

    public static void reportSettingsProblem(int i, String str) {
        PackageManagerServiceUtils.logCriticalInfo(i, str);
    }

    static void renameStaticSharedLibraryPackage(ParsedPackage parsedPackage) {
        parsedPackage.setPackageName(toStaticSharedLibraryPackageName(parsedPackage.getPackageName(), parsedPackage.getStaticSharedLibraryVersion()));
    }

    private static String toStaticSharedLibraryPackageName(String str, long j) {
        return str + STATIC_SHARED_LIB_DELIMITER + j;
    }

    public void performFstrimIfNeeded() {
        this.mFreeStorageHelper.performFstrimIfNeeded();
    }

    public void updatePackagesIfNeeded() {
        this.mDexOptHelper.performPackageDexOptUpgradeIfNeeded();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void notifyPackageUseInternal(String str, int i) {
        long jCurrentTimeMillis = System.currentTimeMillis();
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                PackageSetting packageLPr = this.mSettings.getPackageLPr(str);
                if (packageLPr == null) {
                    return;
                }
                packageLPr.getPkgState().setLastPackageUsageTimeInMills(i, jCurrentTimeMillis);
            } finally {
                resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    DexManager getDexManager() {
        return this.mDexManager;
    }

    DexOptHelper getDexOptHelper() {
        return this.mDexOptHelper;
    }

    DynamicCodeLogger getDynamicCodeLogger() {
        return this.mDynamicCodeLogger;
    }

    public void shutdown() {
        this.mCompilerStats.writeNow();
        this.mDexManager.writePackageDexUsageNow();
        this.mDynamicCodeLogger.writeNow();
        PackageWatchdog.getInstance(this.mContext).writeNow();
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mPackageUsage.writeNow(this.mSettings.getPackagesLocked());
                if (this.mHandler.hasMessages(13) || this.mBackgroundHandler.hasMessages(14) || this.mHandler.hasMessages(19)) {
                    writeSettings(true);
                }
            } finally {
                resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    @NonNull
    int[] resolveUserIds(int i) {
        return i == -1 ? this.mUserManager.getUserIds() : new int[]{i};
    }

    private void setUpInstantAppInstallerActivityLP(ActivityInfo activityInfo) {
        if (activityInfo == null) {
            if (DEBUG_INSTANT) {
                Slog.d(TAG, "Clear ephemeral installer activity");
            }
            this.mInstantAppInstallerActivity = null;
            onChanged();
            return;
        }
        if (DEBUG_INSTANT) {
            Slog.d(TAG, "Set ephemeral installer activity: " + activityInfo.getComponentName());
        }
        this.mInstantAppInstallerActivity = activityInfo;
        this.mInstantAppInstallerActivity.flags |= 288;
        this.mInstantAppInstallerActivity.exported = true;
        this.mInstantAppInstallerActivity.enabled = true;
        this.mInstantAppInstallerInfo.activityInfo = this.mInstantAppInstallerActivity;
        this.mInstantAppInstallerInfo.priority = 1;
        this.mInstantAppInstallerInfo.preferredOrder = 1;
        this.mInstantAppInstallerInfo.isDefault = true;
        this.mInstantAppInstallerInfo.match = 5799936;
        onChanged();
    }

    void killApplication(String str, int i, String str2, int i2) {
        killApplication(str, i, -1, str2, i2);
    }

    void killApplication(String str, int i, int i2, String str2, int i3) {
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            IActivityManager service = ActivityManager.getService();
            if (service != null) {
                try {
                    service.killApplication(str, i, i2, str2, i3);
                } catch (RemoteException e) {
                }
            }
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    void killApplicationSync(String str, int i, int i2, String str2, int i3) {
        ActivityManagerInternal activityManagerInternal = (ActivityManagerInternal) LocalServices.getService(ActivityManagerInternal.class);
        if (Thread.holdsLock(this.mLock) || activityManagerInternal == null) {
            Slog.e(TAG, "Holds PM's lock, unable kill application synchronized");
            killApplication(str, i, i2, str2, i3);
            return;
        }
        KillAppBlocker killAppBlocker = new KillAppBlocker();
        try {
            killAppBlocker.register();
            activityManagerInternal.killApplicationSync(str, i, i2, str2, i3);
            killAppBlocker.waitAppProcessGone(activityManagerInternal, snapshotComputer(), this.mUserManager, str);
        } finally {
            killAppBlocker.unregister();
        }
    }

    @Override // com.android.server.pm.PackageSender
    public void notifyPackageAdded(String str, int i) {
        this.mPackageObserverHelper.notifyAdded(str, i);
    }

    @Override // com.android.server.pm.PackageSender
    public void notifyPackageChanged(String str, int i) {
        this.mPackageObserverHelper.notifyChanged(str, i);
    }

    @Override // com.android.server.pm.PackageSender
    public void notifyPackageRemoved(String str, int i) {
        this.mPackageObserverHelper.notifyRemoved(str, i);
        UserPackage.removeFromCache(UserHandle.getUserId(i), str);
    }

    boolean isUserRestricted(int i, String str) {
        if (!this.mUserManager.getUserRestrictions(i).getBoolean(str, false)) {
            return false;
        }
        Log.w(TAG, "User is restricted: " + str);
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void enforceCanSetPackagesSuspendedAsUser(@NonNull Computer computer, boolean z, UserPackage userPackage, int i, int i2, String str) {
        if (i == 0 || UserHandle.getAppId(i) == 1000) {
            return;
        }
        String deviceOwnerOrProfileOwnerPackage = this.mProtectedPackages.getDeviceOwnerOrProfileOwnerPackage(i2);
        if (deviceOwnerOrProfileOwnerPackage != null && computer.getPackageUid(deviceOwnerOrProfileOwnerPackage, 0L, i2) == i) {
            return;
        }
        if (z) {
            this.mContext.enforceCallingOrSelfPermission("android.permission.QUARANTINE_APPS", str);
        } else {
            this.mContext.enforceCallingOrSelfPermission("android.permission.SUSPEND_APPS", str);
        }
        if (android.app.admin.flags.Flags.crossUserSuspensionEnabledRo()) {
            if (computer.getPackageUid(userPackage.packageName, 0L, userPackage.userId) != i) {
                throw new SecurityException("Suspender package %s doesn't match calling uid %d".formatted(userPackage.packageName, Integer.valueOf(i)));
            }
            if (i2 != userPackage.userId) {
                this.mContext.enforceCallingOrSelfPermission("android.permission.INTERACT_ACROSS_USERS_FULL", str);
                return;
            }
            return;
        }
        int packageUid = computer.getPackageUid(userPackage.packageName, 0L, i2);
        boolean z2 = false;
        boolean z3 = packageUid == i;
        if (i == 2000 && UserHandle.isSameApp(packageUid, i)) {
            z2 = true;
        }
        if (!z2 && !z3) {
            throw new SecurityException("Suspending package " + userPackage.packageName + " in user " + i2 + " does not belong to calling uid " + i);
        }
    }

    void unsuspendForSuspendingPackage(@NonNull Computer computer, String str, int i, boolean z) {
        String[] strArr = (String[]) computer.getPackageStates().keySet().toArray(new String[0]);
        final UserPackage userPackageOf = UserPackage.of(i, str);
        Objects.requireNonNull(userPackageOf);
        Predicate<UserPackage> predicate = new Predicate() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda60
            @Override // java.util.function.Predicate
            public final boolean test(Object obj) {
                return userPackageOf.equals((UserPackage) obj);
            }
        };
        if (!android.app.admin.flags.Flags.crossUserSuspensionEnabledRo() || !z) {
            this.mSuspendPackageHelper.removeSuspensionsBySuspendingPackage(computer, strArr, predicate, i);
            return;
        }
        for (int i2 : this.mUserManager.getUserIds()) {
            this.mSuspendPackageHelper.removeSuspensionsBySuspendingPackage(computer, strArr, predicate, i2);
        }
    }

    void removeAllDistractingPackageRestrictions(@NonNull Computer computer, int i) {
        this.mDistractingPackageHelper.removeDistractingPackageRestrictions(computer, computer.getAllAvailablePackageNames(), i);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void enforceCanSetDistractingPackageRestrictionsAsUser(int i, int i2, String str) {
        this.mContext.enforceCallingOrSelfPermission("android.permission.SUSPEND_APPS", str);
        if (!PackageManagerServiceUtils.isSystemOrRoot(i) && UserHandle.getUserId(i) != i2) {
            throw new SecurityException("Calling uid " + i + " cannot call for user " + i2);
        }
    }

    void setEnableRollbackCode(int i, int i2) {
        Message messageObtainMessage = this.mHandler.obtainMessage(21);
        messageObtainMessage.arg1 = i;
        messageObtainMessage.arg2 = i2;
        this.mHandler.sendMessage(messageObtainMessage);
    }

    void notifyFirstLaunch(final String str, final String str2, final int i) {
        this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda23
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$notifyFirstLaunch$46(str, i, str2);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$notifyFirstLaunch$46(String str, int i, String str2) {
        for (int i2 = 0; i2 < this.mRunningInstalls.size(); i2++) {
            InstallRequest installRequestValueAt = this.mRunningInstalls.valueAt(i2);
            if (installRequestValueAt.getReturnCode() == 1 && str.equals(installRequestValueAt.getPkg().getPackageName())) {
                for (int i3 = 0; i3 < installRequestValueAt.getNewUsers().length; i3++) {
                    if (i == installRequestValueAt.getNewUsers()[i3]) {
                        return;
                    }
                }
            }
        }
        boolean zIsInstantAppInternal = snapshotComputer().isInstantAppInternal(str, i, 1000);
        this.mBroadcastHelper.sendFirstLaunchBroadcast(str, str2, zIsInstantAppInternal ? EMPTY_INT_ARRAY : new int[]{i}, zIsInstantAppInternal ? new int[]{i} : EMPTY_INT_ARRAY);
    }

    Settings.VersionInfo getSettingsVersionForPackage(AndroidPackage androidPackage) {
        if (androidPackage.isExternalStorage()) {
            if (TextUtils.isEmpty(androidPackage.getVolumeUuid())) {
                return this.mSettings.getExternalVersion();
            }
            return this.mSettings.findOrCreateVersion(androidPackage.getVolumeUuid());
        }
        return this.mSettings.getInternalVersion();
    }

    public void deleteExistingPackageAsUser(VersionedPackage versionedPackage, IPackageDeleteObserver2 iPackageDeleteObserver2, int i) {
        this.mDeletePackageHelper.deleteExistingPackageAsUser(versionedPackage, iPackageDeleteObserver2, i);
    }

    public void deletePackageVersioned(VersionedPackage versionedPackage, IPackageDeleteObserver2 iPackageDeleteObserver2, int i, int i2) {
        this.mDeletePackageHelper.deletePackageVersionedInternal(versionedPackage, iPackageDeleteObserver2, i, i2, false);
    }

    boolean isCallerVerifier(@NonNull Computer computer, int i) {
        int userId = UserHandle.getUserId(i);
        for (String str : this.mRequiredVerifierPackages) {
            if (i == computer.getPackageUid(str, 0L, userId)) {
                return true;
            }
        }
        return false;
    }

    public boolean isPackageDeviceAdminOnAnyUser(@NonNull Computer computer, String str) {
        int callingUid = Binder.getCallingUid();
        if (computer.checkUidPermission("android.permission.MANAGE_USERS", callingUid) != 0) {
            EventLog.writeEvent(1397638484, "128599183", -1, "");
            throw new SecurityException("android.permission.MANAGE_USERS permission is required to call this API");
        }
        if (computer.getInstantAppPackageName(callingUid) != null && !computer.isCallerSameApp(str, callingUid)) {
            return false;
        }
        return isPackageDeviceAdmin(str, -1);
    }

    boolean isPackageDeviceAdmin(String str, int i) {
        int[] userIds;
        IDevicePolicyManager devicePolicyManager = getDevicePolicyManager();
        if (devicePolicyManager != null) {
            try {
                ComponentName deviceOwnerComponent = devicePolicyManager.getDeviceOwnerComponent(false);
                if (str.equals(deviceOwnerComponent == null ? null : deviceOwnerComponent.getPackageName())) {
                    return true;
                }
                if (i == -1) {
                    userIds = this.mUserManager.getUserIds();
                } else {
                    userIds = new int[]{i};
                }
                for (int i2 = 0; i2 < userIds.length; i2++) {
                    if (devicePolicyManager.packageHasActiveAdmins(str, userIds[i2]) || isDeviceManagementRoleHolder(str, userIds[i2])) {
                        return true;
                    }
                }
            } catch (RemoteException e) {
            }
        }
        return false;
    }

    private boolean isDeviceManagementRoleHolder(String str, int i) {
        return Objects.equals(str, getDevicePolicyManagementRoleHolderPackageName(i));
    }

    @Nullable
    public String getDevicePolicyManagementRoleHolderPackageName(final int i) {
        return (String) Binder.withCleanCallingIdentity(new FunctionalUtils.ThrowingSupplier() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda22
            public final Object getOrThrow() {
                return this.f$0.lambda$getDevicePolicyManagementRoleHolderPackageName$47(i);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ String lambda$getDevicePolicyManagementRoleHolderPackageName$47(int i) throws Exception {
        List roleHoldersAsUser = ((RoleManager) this.mContext.getSystemService(RoleManager.class)).getRoleHoldersAsUser("android.app.role.DEVICE_POLICY_MANAGEMENT", UserHandle.of(i));
        if (roleHoldersAsUser.isEmpty()) {
            return null;
        }
        return (String) roleHoldersAsUser.get(0);
    }

    private IDevicePolicyManager getDevicePolicyManager() {
        if (this.mDevicePolicyManager == null) {
            this.mDevicePolicyManager = IDevicePolicyManager.Stub.asInterface(ServiceManager.getService("device_policy"));
        }
        return this.mDevicePolicyManager;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean clearApplicationUserDataLIF(@NonNull Computer computer, String str, int i) {
        int i2 = 0;
        if (str == null) {
            Slog.w(TAG, "Attempt to delete null packageName.");
            return false;
        }
        AndroidPackage androidPackage = computer.getPackage(str);
        if (androidPackage == null) {
            Slog.w(TAG, "Package named '" + str + "' doesn't exist.");
            return false;
        }
        this.mPermissionManager.resetRuntimePermissions(androidPackage, i);
        this.mAppDataHelper.clearAppDataLIF(androidPackage, i, 7);
        this.mAppDataHelper.clearKeystoreData(i, UserHandle.getAppId(androidPackage.getUid()));
        UserManagerInternal userManagerInternal = this.mInjector.getUserManagerInternal();
        StorageManagerInternal storageManagerInternal = (StorageManagerInternal) this.mInjector.getLocalService(StorageManagerInternal.class);
        if (StorageManager.isCeStorageUnlocked(i) && storageManagerInternal.isCeStoragePrepared(i)) {
            i2 = 3;
        } else if (userManagerInternal.isUserRunning(i)) {
            i2 = 1;
        }
        this.mAppDataHelper.prepareAppDataContentsLIF(androidPackage, computer.getPackageStateInternal(str), i, i2);
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    @GuardedBy({"mLock"})
    public void resetComponentEnabledSettingsIfNeededLPw(String str, final int i) {
        final PackageSetting packageLPr;
        AndroidPackage androidPackage = str != null ? this.mPackages.get(str) : null;
        if (androidPackage == null || !androidPackage.isResetEnabledSettingsOnAppDataCleared() || (packageLPr = this.mSettings.getPackageLPr(str)) == null) {
            return;
        }
        final ArrayList arrayList = new ArrayList();
        Consumer consumer = new Consumer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda63
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                PackageManagerService.lambda$resetComponentEnabledSettingsIfNeededLPw$48(packageLPr, i, arrayList, (ParsedMainComponent) obj);
            }
        };
        for (int i2 = 0; i2 < androidPackage.getActivities().size(); i2++) {
            consumer.accept(androidPackage.getActivities().get(i2));
        }
        for (int i3 = 0; i3 < androidPackage.getReceivers().size(); i3++) {
            consumer.accept(androidPackage.getReceivers().get(i3));
        }
        for (int i4 = 0; i4 < androidPackage.getServices().size(); i4++) {
            consumer.accept(androidPackage.getServices().get(i4));
        }
        for (int i5 = 0; i5 < androidPackage.getProviders().size(); i5++) {
            consumer.accept(androidPackage.getProviders().get(i5));
        }
        if (ArrayUtils.isEmpty(arrayList)) {
            return;
        }
        updateSequenceNumberLP(packageLPr, new int[]{i});
        updateInstantAppInstallerLocked(str);
        scheduleWritePackageRestrictions(i);
        this.mPendingBroadcasts.addComponents(i, str, arrayList);
        if (!this.mHandler.hasMessages(1)) {
            this.mHandler.sendEmptyMessageDelayed(1, 1000L);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$resetComponentEnabledSettingsIfNeededLPw$48(PackageSetting packageSetting, int i, ArrayList arrayList, ParsedMainComponent parsedMainComponent) {
        if (packageSetting.restoreComponentLPw(parsedMainComponent.getClassName(), i)) {
            arrayList.add(parsedMainComponent.getClassName());
        }
    }

    @GuardedBy({"mLock"})
    void clearPackagePreferredActivitiesLPw(String str, @NonNull SparseBooleanArray sparseBooleanArray, int i) {
        this.mSettings.clearPackagePreferredActivities(str, sparseBooleanArray, i);
    }

    void restorePermissionsAndUpdateRolesForNewUserInstall(String str, int i) {
        String pendingDefaultBrowserLPr;
        this.mPermissionManager.restoreDelayedRuntimePermissions(str, i);
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                pendingDefaultBrowserLPr = this.mSettings.getPendingDefaultBrowserLPr(i);
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        resetPriorityAfterPackageManagerTracedLockedSection();
        if (Objects.equals(str, pendingDefaultBrowserLPr)) {
            this.mDefaultAppProvider.setDefaultBrowser(str, i);
            PackageManagerTracedLock packageManagerTracedLock2 = this.mLock;
            boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock2) {
                try {
                    this.mSettings.removePendingDefaultBrowserLPw(i);
                } catch (Throwable th2) {
                    resetPriorityAfterPackageManagerTracedLockedSection();
                    throw th2;
                }
            }
            resetPriorityAfterPackageManagerTracedLockedSection();
        }
        this.mPreferredActivityHelper.updateDefaultHomeNotLocked(snapshotComputer(), i);
    }

    public void addCrossProfileIntentFilter(@NonNull Computer computer, WatchedIntentFilter watchedIntentFilter, String str, int i, int i2, int i3) {
        this.mContext.enforceCallingOrSelfPermission("android.permission.INTERACT_ACROSS_USERS_FULL", null);
        int callingUid = Binder.getCallingUid();
        enforceOwnerRights(computer, str, callingUid);
        this.mUserManager.enforceCrossProfileIntentFilterAccess(i, i2, callingUid, true);
        PackageManagerServiceUtils.enforceShellRestriction(this.mInjector.getUserManagerInternal(), "no_debugging_features", callingUid, i);
        if (!watchedIntentFilter.checkDataPathAndSchemeSpecificParts()) {
            EventLog.writeEvent(1397638484, "246749936", Integer.valueOf(callingUid));
            throw new IllegalArgumentException("Invalid intent data paths or scheme specific parts in the filter.");
        }
        if (watchedIntentFilter.countActions() == 0) {
            Slog.w(TAG, "Cannot set a crossProfile intent filter with no filter actions");
            return;
        }
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                CrossProfileIntentFilter crossProfileIntentFilter = new CrossProfileIntentFilter(watchedIntentFilter, str, i2, i3, this.mUserManager.getCrossProfileIntentFilterAccessControl(i, i2));
                CrossProfileIntentResolver crossProfileIntentResolverEditCrossProfileIntentResolverLPw = this.mSettings.editCrossProfileIntentResolverLPw(i);
                ArrayList<CrossProfileIntentFilter> arrayListFindFilters = crossProfileIntentResolverEditCrossProfileIntentResolverLPw.findFilters(watchedIntentFilter);
                if (arrayListFindFilters != null) {
                    int size = arrayListFindFilters.size();
                    for (int i4 = 0; i4 < size; i4++) {
                        if (crossProfileIntentFilter.equalsIgnoreFilter(arrayListFindFilters.get(i4))) {
                            resetPriorityAfterPackageManagerTracedLockedSection();
                            return;
                        }
                    }
                }
                crossProfileIntentResolverEditCrossProfileIntentResolverLPw.addFilter((PackageDataSnapshot) snapshotComputer(), crossProfileIntentFilter);
                resetPriorityAfterPackageManagerTracedLockedSection();
                scheduleWritePackageRestrictions(i);
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void enforceOwnerRights(@NonNull Computer computer, String str, int i) {
        if (UserHandle.getAppId(i) == 1000) {
            return;
        }
        if (!ArrayUtils.contains(computer.getPackagesForUid(i), str)) {
            throw new SecurityException("Calling uid " + i + " does not own package " + str);
        }
        int userId = UserHandle.getUserId(i);
        if (computer.getPackageInfo(str, 0L, userId) == null) {
            throw new IllegalArgumentException("Unknown package " + str + " on user " + userId);
        }
    }

    public void sendSessionCommitBroadcast(PackageInstaller.SessionInfo sessionInfo, int i) {
        this.mBroadcastHelper.sendSessionCommitBroadcast(snapshotComputer(), sessionInfo, i, this.mAppPredictionServicePackage);
    }

    @Nullable
    private String getSetupWizardPackageNameImpl(@NonNull Computer computer) {
        Intent intent = new Intent("android.intent.action.MAIN");
        intent.addCategory("android.intent.category.SETUP_WIZARD");
        List<ResolveInfo> listQueryIntentActivitiesInternal = computer.queryIntentActivitiesInternal(intent, null, 1835520L, UserHandle.myUserId());
        if (listQueryIntentActivitiesInternal.size() == 1) {
            return listQueryIntentActivitiesInternal.get(0).getComponentInfo().packageName;
        }
        Slog.e(TAG, "There should probably be exactly one setup wizard; found " + listQueryIntentActivitiesInternal.size() + ": matches=" + listQueryIntentActivitiesInternal);
        return null;
    }

    @Nullable
    private String getStorageManagerPackageName(@NonNull Computer computer) {
        List<ResolveInfo> listQueryIntentActivitiesInternal = computer.queryIntentActivitiesInternal(new Intent("android.os.storage.action.MANAGE_STORAGE"), null, 1835520L, UserHandle.myUserId());
        if (listQueryIntentActivitiesInternal.size() == 1) {
            return listQueryIntentActivitiesInternal.get(0).getComponentInfo().packageName;
        }
        Slog.w(TAG, "There should probably be exactly one storage manager; found " + listQueryIntentActivitiesInternal.size() + ": matches=" + listQueryIntentActivitiesInternal);
        return null;
    }

    @NonNull
    private static String getRequiredSdkSandboxPackageName(@NonNull Computer computer) {
        List<ResolveInfo> listQueryIntentServicesInternal = computer.queryIntentServicesInternal(new Intent("com.android.sdksandbox.SdkSandboxService"), null, 1835008L, 0, Process.myUid(), -1, false, false);
        if (listQueryIntentServicesInternal.size() == 1) {
            return listQueryIntentServicesInternal.get(0).getComponentInfo().packageName;
        }
        throw new RuntimeException("There should exactly one sdk sandbox package; found " + listQueryIntentServicesInternal.size() + ": matches=" + listQueryIntentServicesInternal);
    }

    @Nullable
    private String getRetailDemoPackageName() {
        AndroidPackage androidPackage;
        SigningDetails signingDetails;
        String string = this.mContext.getString(R.string.config_oem_enabled_satellite_s2cell_file);
        String string2 = this.mContext.getString(R.string.config_oem_enabled_satellite_sos_handover_app);
        if (!TextUtils.isEmpty(string) && !TextUtils.isEmpty(string2) && (androidPackage = this.mPackages.get(string)) != null && (signingDetails = androidPackage.getSigningDetails()) != null && signingDetails.getSignatures() != null) {
            try {
                MessageDigest messageDigest = MessageDigest.getInstance("SHA-256");
                for (Signature signature : signingDetails.getSignatures()) {
                    if (TextUtils.equals(string2, HexEncoding.encodeToString(messageDigest.digest(signature.toByteArray()), false))) {
                        return string;
                    }
                }
            } catch (NoSuchAlgorithmException e) {
                Slog.e(TAG, "Unable to verify signatures as getting the retail demo package name", e);
            }
        }
        return null;
    }

    @Nullable
    String getPackageFromComponentString(int i) {
        ComponentName componentNameUnflattenFromString;
        String string = this.mContext.getString(i);
        if (TextUtils.isEmpty(string) || (componentNameUnflattenFromString = ComponentName.unflattenFromString(string)) == null) {
            return null;
        }
        return componentNameUnflattenFromString.getPackageName();
    }

    @Nullable
    String ensureSystemPackageName(@NonNull Computer computer, @Nullable String str) {
        if (str == null) {
            return null;
        }
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            if (computer.getPackageInfo(str, 2097152L, 0) != null) {
                return str;
            }
            PackageInfo packageInfo = computer.getPackageInfo(str, 0L, 0);
            if (packageInfo != null) {
                EventLog.writeEvent(1397638484, "145981139", Integer.valueOf(packageInfo.applicationInfo.uid), "");
            }
            StringBuilder sb = new StringBuilder();
            sb.append("Missing required system package: ");
            sb.append(str);
            sb.append(packageInfo != null ? ", but found with extended search." : ".");
            Log.w(TAG, sb.toString());
            return null;
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
    public void updateComponentLabelIcon(final ComponentName componentName, @Nullable final String str, @Nullable final Integer num, final int i) {
        if (componentName == null) {
            throw new IllegalArgumentException("Must specify a component");
        }
        int callingUid = Binder.getCallingUid();
        String packageName = componentName.getPackageName();
        Computer computerSnapshotComputer = snapshotComputer();
        if (!UserHandle.isSameApp(callingUid, computerSnapshotComputer.getPackageUid(packageName, 0L, i))) {
            throw new SecurityException("The calling UID (" + callingUid + ") does not match the target UID");
        }
        String string = this.mContext.getString(R.string.config_incidentReportApproverPackage);
        if (TextUtils.isEmpty(string)) {
            throw new SecurityException("There is no package defined as allowed to change a component's label or icon");
        }
        int packageUid = computerSnapshotComputer.getPackageUid(string, 1048576L, i);
        if (packageUid == -1 || !UserHandle.isSameApp(callingUid, packageUid)) {
            throw new SecurityException("The calling UID (" + callingUid + ") is not allowed to change a component's label or icon");
        }
        PackageStateInternal packageStateInternal = computerSnapshotComputer.getPackageStateInternal(packageName);
        if (packageStateInternal == null || packageStateInternal.getPkg() == null || (!packageStateInternal.isSystem() && !packageStateInternal.isUpdatedSystemApp())) {
            throw new SecurityException("Changing the label is not allowed for " + componentName);
        }
        if (!computerSnapshotComputer.getComponentResolver().componentExists(componentName)) {
            throw new IllegalArgumentException("Component " + componentName + " not found");
        }
        Pair<String, Integer> overrideLabelIconForComponent = packageStateInternal.getUserStateOrDefault(i).getOverrideLabelIconForComponent(componentName);
        String str2 = overrideLabelIconForComponent == null ? null : (String) overrideLabelIconForComponent.first;
        Integer num2 = overrideLabelIconForComponent == null ? null : (Integer) overrideLabelIconForComponent.second;
        if (!TextUtils.equals(str2, str) || !Objects.equals(num2, num)) {
            commitPackageStateMutation(null, packageName, new Consumer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda2
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    PackageManagerService.lambda$updateComponentLabelIcon$49(i, componentName, str, num, (PackageStateWrite) obj);
                }
            });
            this.mPendingBroadcasts.addComponent(i, packageName, componentName.getClassName());
            if (!this.mHandler.hasMessages(1)) {
                this.mHandler.sendEmptyMessageDelayed(1, 1000L);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$updateComponentLabelIcon$49(int i, ComponentName componentName, String str, Integer num, PackageStateWrite packageStateWrite) {
        packageStateWrite.userState(i).setComponentLabelIcon(componentName, str, num);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void setEnabledSettings(List<PackageManager.ComponentEnabledSetting> list, int i, @NonNull String str) throws Throwable {
        PackageManagerTracedLock packageManagerTracedLock;
        Computer computer;
        char c;
        List<PackageManager.ComponentEnabledSetting> list2 = list;
        int callingUid = Binder.getCallingUid();
        snapshotComputer().enforceCrossUserPermission(callingUid, i, false, true, "set enabled");
        int size = list.size();
        int i2 = 0;
        while (true) {
            char c2 = 3;
            if (i2 < size) {
                int enabledState = list2.get(i2).getEnabledState();
                if (enabledState != 0 && enabledState != 1 && enabledState != 2 && enabledState != 3 && enabledState != 4) {
                    throw new IllegalArgumentException("Invalid new component state: " + enabledState);
                }
                i2++;
            } else {
                if (size > 1) {
                    ArraySet arraySet = new ArraySet();
                    ArraySet arraySet2 = new ArraySet();
                    ArrayMap arrayMap = new ArrayMap();
                    for (int i3 = 0; i3 < size; i3++) {
                        PackageManager.ComponentEnabledSetting componentEnabledSetting = list2.get(i3);
                        String packageName = componentEnabledSetting.getPackageName();
                        if (componentEnabledSetting.isComponent()) {
                            ComponentName componentName = componentEnabledSetting.getComponentName();
                            if (arraySet2.contains(componentName)) {
                                throw new IllegalArgumentException("The component " + componentName + " is duplicated");
                            }
                            arraySet2.add(componentName);
                            Integer num = (Integer) arrayMap.get(packageName);
                            if (num == null) {
                                arrayMap.put(packageName, Integer.valueOf(componentEnabledSetting.getEnabledFlags()));
                            } else if ((num.intValue() & 1) != (componentEnabledSetting.getEnabledFlags() & 1)) {
                                throw new IllegalArgumentException("A conflict of the DONT_KILL_APP flag between components in the package " + packageName);
                            }
                        } else {
                            if (arraySet.contains(packageName)) {
                                throw new IllegalArgumentException("The package " + packageName + " is duplicated");
                            }
                            arraySet.add(packageName);
                        }
                    }
                }
                boolean z = this.mContext.checkCallingOrSelfPermission("android.permission.CHANGE_COMPONENT_ENABLED_STATE") == 0;
                boolean[] zArr = new boolean[size];
                Arrays.fill(zArr, true);
                ArrayMap arrayMap2 = new ArrayMap(size);
                PackageManagerTracedLock packageManagerTracedLock2 = this.mLock;
                boostPriorityForPackageManagerTracedLockedSection();
                synchronized (packageManagerTracedLock2) {
                    try {
                        Computer computerSnapshotComputer = snapshotComputer();
                        int i4 = 0;
                        while (i4 < size) {
                            PackageManager.ComponentEnabledSetting componentEnabledSetting2 = list2.get(i4);
                            String packageName2 = componentEnabledSetting2.getPackageName();
                            if (arrayMap2.containsKey(packageName2)) {
                                computerSnapshotComputer = computerSnapshotComputer;
                                c = c2;
                            } else {
                                boolean zContains = ArrayUtils.contains(computerSnapshotComputer.getPackagesForUid(callingUid), packageName2);
                                PackageSetting packageLPr = this.mSettings.getPackageLPr(packageName2);
                                if (!zContains && !z) {
                                    StringBuilder sb = new StringBuilder();
                                    sb.append("Attempt to change component state; pid=");
                                    sb.append(Binder.getCallingPid());
                                    sb.append(", uid=");
                                    sb.append(callingUid);
                                    sb.append(componentEnabledSetting2.isComponent() ? ", component=" + componentEnabledSetting2.getComponentName() : ", package=" + packageName2);
                                    throw new SecurityException(sb.toString());
                                }
                                if (packageLPr == null || computerSnapshotComputer.shouldFilterApplicationIncludingUninstalled(packageLPr, callingUid, i)) {
                                    throw new IllegalArgumentException(componentEnabledSetting2.isComponent() ? "Unknown component: " + componentEnabledSetting2.getComponentName() : "Unknown package: " + packageName2);
                                }
                                if (!zContains && this.mProtectedPackages.isPackageStateProtected(i, packageName2)) {
                                    throw new SecurityException("Cannot disable a protected package: " + packageName2);
                                }
                                if (callingUid == 2000 && (packageLPr.getFlags() & 256) == 0) {
                                    int enabled = packageLPr.getEnabled(i);
                                    int enabledState2 = componentEnabledSetting2.getEnabledState();
                                    if (!componentEnabledSetting2.isComponent() && (enabled == 3 || enabled == 0 || enabled == 1)) {
                                        c = 3;
                                        if (enabledState2 == 3 || enabledState2 == 0 || enabledState2 == 1) {
                                        }
                                    }
                                    throw new SecurityException("Shell cannot change component state for " + componentEnabledSetting2.getComponentName() + " to " + enabledState2);
                                }
                                c = c2;
                                arrayMap2.put(packageName2, packageLPr);
                            }
                            i4++;
                            c2 = c;
                            computerSnapshotComputer = computerSnapshotComputer;
                        }
                        for (int i5 = 0; i5 < size; i5++) {
                            PackageManager.ComponentEnabledSetting componentEnabledSetting3 = list2.get(i5);
                            if (componentEnabledSetting3.isComponent()) {
                                String packageName3 = componentEnabledSetting3.getPackageName();
                                String className = componentEnabledSetting3.getClassName();
                                if (!z && PackageManager.APP_DETAILS_ACTIVITY_CLASS_NAME.equals(className)) {
                                    throw new SecurityException("Cannot disable a system-generated component");
                                }
                                AndroidPackageInternal pkg = ((PackageSetting) arrayMap2.get(packageName3)).getPkg();
                                if (pkg == null || !AndroidPackageUtils.hasComponentClassName(pkg, className)) {
                                    if (pkg != null && pkg.getTargetSdkVersion() >= 16) {
                                        throw new IllegalArgumentException("Component class " + className + " does not exist in " + packageName3);
                                    }
                                    Slog.w(TAG, "Failed setComponentEnabledSetting: component class " + className + " does not exist in " + packageName3);
                                    zArr[i5] = false;
                                }
                            }
                        }
                    } catch (Throwable th) {
                        resetPriorityAfterPackageManagerTracedLockedSection();
                        throw th;
                    }
                }
                resetPriorityAfterPackageManagerTracedLockedSection();
                for (int i6 = 0; i6 < size; i6++) {
                    PackageManager.ComponentEnabledSetting componentEnabledSetting4 = list2.get(i6);
                    if (!componentEnabledSetting4.isComponent()) {
                        PackageSetting packageSetting = (PackageSetting) arrayMap2.get(componentEnabledSetting4.getPackageName());
                        int enabledState3 = componentEnabledSetting4.getEnabledState();
                        PackageManagerTracedLock packageManagerTracedLock3 = this.mLock;
                        boostPriorityForPackageManagerTracedLockedSection();
                        synchronized (packageManagerTracedLock3) {
                            try {
                                if (packageSetting.getEnabled(i) == enabledState3) {
                                    zArr[i6] = false;
                                    resetPriorityAfterPackageManagerTracedLockedSection();
                                } else {
                                    resetPriorityAfterPackageManagerTracedLockedSection();
                                    AndroidPackageInternal pkg2 = packageSetting.getPkg();
                                    if ((pkg2 != null && pkg2.isStub() && packageSetting.isSystem()) && ((enabledState3 == 0 || enabledState3 == 1) && !enableCompressedPackage(pkg2, packageSetting))) {
                                        Slog.w(TAG, "Failed setApplicationEnabledSetting: failed to enable commpressed package " + componentEnabledSetting4.getPackageName());
                                        zArr[i6] = false;
                                    }
                                }
                            } catch (Throwable th2) {
                                resetPriorityAfterPackageManagerTracedLockedSection();
                                throw th2;
                            }
                        }
                    }
                }
                ArrayMap arrayMap3 = new ArrayMap(size);
                ArrayList arrayList = new ArrayList();
                PackageManagerTracedLock packageManagerTracedLock4 = this.mLock;
                boostPriorityForPackageManagerTracedLockedSection();
                synchronized (packageManagerTracedLock4) {
                    try {
                        Computer computerSnapshotComputer2 = snapshotComputer();
                        int i7 = 0;
                        boolean z2 = false;
                        boolean z3 = false;
                        boolean z4 = false;
                        while (i7 < size) {
                            try {
                                if (zArr[i7]) {
                                    PackageManager.ComponentEnabledSetting componentEnabledSetting5 = list2.get(i7);
                                    String packageName4 = componentEnabledSetting5.getPackageName();
                                    PackageSetting packageSetting2 = (PackageSetting) arrayMap2.get(packageName4);
                                    PackageMetrics.ComponentStateMetrics componentStateMetrics = new PackageMetrics.ComponentStateMetrics(componentEnabledSetting5, UserHandle.getUid(i, packageSetting2.getAppId()), componentEnabledSetting5.isComponent() ? computerSnapshotComputer2.getComponentEnabledSettingInternal(componentEnabledSetting5.getComponentName(), callingUid, i) : packageSetting2.getEnabled(i), callingUid);
                                    computer = computerSnapshotComputer2;
                                    packageManagerTracedLock = packageManagerTracedLock4;
                                    if (setEnabledSettingInternalLocked(computerSnapshotComputer2, packageSetting2, componentEnabledSetting5, i, str)) {
                                        arrayList.add(componentStateMetrics);
                                        if ((componentEnabledSetting5.getEnabledFlags() & 2) != 0) {
                                            z3 = true;
                                        }
                                        String className2 = componentEnabledSetting5.isComponent() ? componentEnabledSetting5.getClassName() : packageName4;
                                        if (((Boolean) CtvManagerInternal.callGeneric(14, "shouldSendPackageChangeBroadcast", true, new Object[]{Integer.valueOf(componentEnabledSetting5.getEnabledFlags()), Integer.valueOf(componentEnabledSetting5.getEnabledState()), packageName4})).booleanValue()) {
                                            if ((componentEnabledSetting5.getEnabledFlags() & 1) == 0) {
                                                ArrayList arrayList2 = (ArrayList) arrayMap3.get(packageName4);
                                                if (arrayList2 == null) {
                                                    arrayList2 = new ArrayList();
                                                }
                                                if (!arrayList2.contains(className2)) {
                                                    arrayList2.add(className2);
                                                }
                                                arrayMap3.put(packageName4, arrayList2);
                                                this.mPendingBroadcasts.remove(i, packageName4);
                                            } else {
                                                this.mPendingBroadcasts.addComponent(i, packageName4, className2);
                                                z2 = true;
                                                z4 = true;
                                            }
                                        }
                                        z2 = true;
                                    }
                                    i7++;
                                    list2 = list;
                                    computerSnapshotComputer2 = computer;
                                    packageManagerTracedLock4 = packageManagerTracedLock;
                                } else {
                                    i7 = i7;
                                    computer = computerSnapshotComputer2;
                                    packageManagerTracedLock = packageManagerTracedLock4;
                                }
                                i7++;
                                list2 = list;
                                computerSnapshotComputer2 = computer;
                                packageManagerTracedLock4 = packageManagerTracedLock;
                            } catch (Throwable th3) {
                                th = th3;
                                resetPriorityAfterPackageManagerTracedLockedSection();
                                throw th;
                            }
                        }
                        PackageManagerTracedLock packageManagerTracedLock5 = packageManagerTracedLock4;
                        if (!z2) {
                            resetPriorityAfterPackageManagerTracedLockedSection();
                            return;
                        }
                        if (z3) {
                            flushPackageRestrictionsAsUserInternalLocked(i);
                        } else {
                            scheduleWritePackageRestrictions(i);
                        }
                        if (z4 && !this.mHandler.hasMessages(1)) {
                            this.mHandler.sendEmptyMessageDelayed(1, SystemClock.uptimeMillis() > this.mServiceStartWithDelay ? 1000L : 10000L);
                        }
                        resetPriorityAfterPackageManagerTracedLockedSection();
                        PackageMetrics.reportComponentStateChanged(snapshotComputer(), arrayList, i);
                        long jClearCallingIdentity = Binder.clearCallingIdentity();
                        try {
                            Computer computerSnapshotComputer3 = snapshotComputer();
                            for (int i8 = 0; i8 < arrayMap3.size(); i8++) {
                                String str2 = (String) arrayMap3.keyAt(i8);
                                this.mBroadcastHelper.sendPackageChangedBroadcast(computerSnapshotComputer3, str2, false, (ArrayList) arrayMap3.valueAt(i8), UserHandle.getUid(i, ((PackageSetting) arrayMap2.get(str2)).getAppId()), null);
                            }
                            Binder.restoreCallingIdentity(jClearCallingIdentity);
                            return;
                        } catch (Throwable th4) {
                            Binder.restoreCallingIdentity(jClearCallingIdentity);
                            throw th4;
                        }
                    } catch (Throwable th5) {
                        th = th5;
                        packageManagerTracedLock = packageManagerTracedLock4;
                    }
                }
            }
        }
    }

    @GuardedBy({"mLock"})
    private boolean setEnabledSettingInternalLocked(@NonNull Computer computer, PackageSetting packageSetting, PackageManager.ComponentEnabledSetting componentEnabledSetting, int i, String str) {
        boolean zRestoreComponentLPw;
        int enabledState = componentEnabledSetting.getEnabledState();
        String packageName = componentEnabledSetting.getPackageName();
        if (!componentEnabledSetting.isComponent()) {
            packageSetting.setEnabled(enabledState, i, str);
            if ((enabledState == 3 || enabledState == 2) && checkPermission("android.permission.SUSPEND_APPS", packageName, i) == 0) {
                unsuspendForSuspendingPackage(computer, packageName, i, true);
                removeAllDistractingPackageRestrictions(computer, i);
            }
            zRestoreComponentLPw = true;
        } else {
            String className = componentEnabledSetting.getClassName();
            switch (enabledState) {
                case 0:
                    zRestoreComponentLPw = packageSetting.restoreComponentLPw(className, i);
                    break;
                case 1:
                    zRestoreComponentLPw = packageSetting.enableComponentLPw(className, i);
                    break;
                case 2:
                    zRestoreComponentLPw = packageSetting.disableComponentLPw(className, i);
                    break;
                default:
                    Slog.e(TAG, "Failed setComponentEnabledSetting: component " + packageName + SliceClientPermissions.SliceAuthority.DELIMITER + className + " requested an invalid new component state: " + enabledState);
                    zRestoreComponentLPw = false;
                    break;
            }
        }
        if (!zRestoreComponentLPw) {
            return false;
        }
        updateSequenceNumberLP(packageSetting, new int[]{i});
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            updateInstantAppInstallerLocked(packageName);
            return true;
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    @GuardedBy({"mLock"})
    public void flushPackageRestrictionsAsUserInternalLocked(int i) {
        this.mSettings.writePackageRestrictionsLPr(i);
        synchronized (this.mDirtyUsers) {
            try {
                this.mDirtyUsers.remove(Integer.valueOf(i));
                if (this.mDirtyUsers.isEmpty()) {
                    this.mBackgroundHandler.removeMessages(14);
                }
            } catch (Throwable th) {
                throw th;
            }
        }
    }

    public void waitForAppDataPrepared() {
        if (this.mPrepareAppDataFuture == null) {
            return;
        }
        ConcurrentUtils.waitForFutureNoInterrupt(this.mPrepareAppDataFuture, "wait for prepareAppData");
        this.mPrepareAppDataFuture = null;
    }

    public void systemReady() {
        PackageManagerServiceUtils.enforceSystemOrRoot("Only the system can claim the system is ready");
        final ContentResolver contentResolver = this.mContext.getContentResolver();
        if (this.mReleaseOnSystemReady != null) {
            for (int size = this.mReleaseOnSystemReady.size() - 1; size >= 0; size--) {
                F2fsUtils.releaseCompressedBlocks(contentResolver, this.mReleaseOnSystemReady.get(size));
            }
            this.mReleaseOnSystemReady = null;
        }
        this.mSystemReady = true;
        ContentObserver contentObserver = new ContentObserver(this.mHandler) { // from class: com.android.server.pm.PackageManagerService.4
            @Override // android.database.ContentObserver
            public void onChange(boolean z) {
                boolean z2 = android.provider.Settings.Global.getInt(contentResolver, "enable_ephemeral_feature", 1) == 0;
                for (int i : UserManagerService.getInstance().getUserIds()) {
                    PackageManagerService.this.mWebInstantAppsDisabled.put(i, z2 || android.provider.Settings.Secure.getIntForUser(contentResolver, "instant_apps_enabled", 1, i) == 0);
                }
            }
        };
        this.mContext.getContentResolver().registerContentObserver(android.provider.Settings.Global.getUriFor("enable_ephemeral_feature"), false, contentObserver, -1);
        this.mContext.getContentResolver().registerContentObserver(android.provider.Settings.Secure.getUriFor("instant_apps_enabled"), false, contentObserver, -1);
        contentObserver.onChange(true);
        this.mAppsFilter.onSystemReady((PackageManagerInternal) LocalServices.getService(PackageManagerInternal.class));
        CarrierAppUtils.disableCarrierAppsUntilPrivileged(this.mContext.getOpPackageName(), 0, this.mContext);
        disableSkuSpecificApps();
        ParsingPackageUtils.setCompatibilityModeEnabled(android.provider.Settings.Global.getInt(this.mContext.getContentResolver(), "compatibility_mode", 1) == 1);
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                ArrayList<Integer> arrayListSystemReady = this.mSettings.systemReady(this.mComponentResolver);
                for (int i = 0; i < arrayListSystemReady.size(); i++) {
                    this.mSettings.writePackageRestrictionsLPr(arrayListSystemReady.get(i).intValue());
                }
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        resetPriorityAfterPackageManagerTracedLockedSection();
        this.mUserManager.systemReady();
        ((StorageManager) this.mInjector.getSystemService(StorageManager.class)).registerListener(this.mStorageEventHelper);
        this.mInstallerService.systemReady();
        this.mPackageDexOptimizer.systemReady();
        this.mUserManager.reconcileUsers(StorageManager.UUID_PRIVATE_INTERNAL);
        this.mStorageEventHelper.reconcileApps(snapshotComputer(), StorageManager.UUID_PRIVATE_INTERNAL);
        this.mPermissionManager.onSystemReady();
        int[] iArrAppendInt = EMPTY_INT_ARRAY;
        List<UserInfo> users = this.mInjector.getUserManagerInternal().getUsers(true, true, false);
        int size2 = users.size();
        for (int i2 = 0; i2 < size2; i2++) {
            int i3 = users.get(i2).id;
            if (!Objects.equals(this.mPermissionManager.getDefaultPermissionGrantFingerprint(i3), Build.FINGERPRINT)) {
                iArrAppendInt = ArrayUtils.appendInt(iArrAppendInt, i3);
            }
        }
        for (int i4 : iArrAppendInt) {
            this.mLegacyPermissionManager.grantDefaultPermissions(i4);
            this.mPermissionManager.setDefaultPermissionGrantFingerprint(Build.FINGERPRINT, i4);
        }
        if (iArrAppendInt == EMPTY_INT_ARRAY) {
            this.mLegacyPermissionManager.scheduleReadDefaultPermissionExceptions();
        }
        if (this.mInstantAppResolverConnection != null) {
            this.mContext.registerReceiver(new BroadcastReceiver() { // from class: com.android.server.pm.PackageManagerService.5
                @Override // android.content.BroadcastReceiver
                public void onReceive(Context context, Intent intent) {
                    PackageManagerService.this.mInstantAppResolverConnection.optimisticBind();
                    PackageManagerService.this.mContext.unregisterReceiver(this);
                }
            }, new IntentFilter("android.intent.action.BOOT_COMPLETED"));
        }
        IntentFilter intentFilter = new IntentFilter("android.intent.action.OVERLAY_CHANGED");
        intentFilter.addDataScheme("package");
        this.mContext.registerReceiver(new BroadcastReceiver() { // from class: com.android.server.pm.PackageManagerService.6
            @Override // android.content.BroadcastReceiver
            public void onReceive(Context context, Intent intent) {
                Uri data;
                String schemeSpecificPart;
                Computer computerSnapshotComputer;
                AndroidPackage androidPackage;
                if (intent == null || (data = intent.getData()) == null || (schemeSpecificPart = data.getSchemeSpecificPart()) == null || (androidPackage = (computerSnapshotComputer = PackageManagerService.this.snapshotComputer()).getPackage(schemeSpecificPart)) == null) {
                    return;
                }
                PackageManagerService.this.mBroadcastHelper.sendPackageChangedBroadcast(computerSnapshotComputer, androidPackage.getPackageName(), true, new ArrayList<>(Collections.singletonList(androidPackage.getPackageName())), androidPackage.getUid(), "android.intent.action.OVERLAY_CHANGED");
            }
        }, intentFilter);
        this.mModuleInfoProvider.systemReady();
        this.mInstallerService.restoreAndApplyStagedSessionIfNeeded();
        this.mExistingPackages = null;
        DeviceConfig.addOnPropertiesChangedListener("package_manager_service", this.mInjector.getBackgroundExecutor(), new DeviceConfig.OnPropertiesChangedListener() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda11
            public final void onPropertiesChanged(DeviceConfig.Properties properties) {
                this.f$0.lambda$systemReady$50(properties);
            }
        });
        schedulePruneUnusedStaticSharedLibraries(false);
        DexUseManagerLocal dexUseManagerLocal = DexOptHelper.getDexUseManagerLocal();
        if (dexUseManagerLocal != null) {
            dexUseManagerLocal.systemReady();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$systemReady$50(DeviceConfig.Properties properties) {
        Set keyset = properties.getKeyset();
        if (keyset.contains(PROPERTY_INCFS_DEFAULT_TIMEOUTS) || keyset.contains(PROPERTY_KNOWN_DIGESTERS_LIST)) {
            this.mPerUidReadTimeoutsCache = null;
        }
    }

    private void disableSkuSpecificApps() {
        String[] stringArray = this.mContext.getResources().getStringArray(R.array.config_deviceStatesToReverseDefaultDisplayRotationAroundZAxis);
        String[] stringArray2 = this.mContext.getResources().getStringArray(R.array.config_deviceStatesOnWhichToWakeUp);
        if (ArrayUtils.isEmpty(stringArray)) {
            return;
        }
        String str = SystemProperties.get("ro.boot.hardware.sku");
        if (!TextUtils.isEmpty(str) && ArrayUtils.contains(stringArray2, str)) {
            return;
        }
        Computer computerSnapshotComputer = snapshotComputer();
        for (String str2 : stringArray) {
            setSystemAppHiddenUntilInstalled(computerSnapshotComputer, str2, true);
            List<UserInfo> users = this.mInjector.getUserManagerInternal().getUsers(false);
            for (int i = 0; i < users.size(); i++) {
                setSystemAppInstallState(computerSnapshotComputer, str2, false, users.get(i).id);
            }
        }
    }

    public PackageFreezer freezePackage(String str, int i, String str2, int i2, InstallRequest installRequest) {
        return freezePackage(str, i, str2, i2, installRequest, false);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public PackageFreezer freezePackage(String str, int i, String str2, int i2, InstallRequest installRequest, boolean z) {
        return new PackageFreezer(str, i, str2, this, i2, installRequest, z);
    }

    public PackageFreezer freezePackageForDelete(String str, int i, int i2, String str2, int i3) {
        if ((i2 & 8) != 0) {
            return new PackageFreezer(this, null);
        }
        return freezePackage(str, i, str2, i3, null);
    }

    void cleanUpUser(UserManagerService userManagerService, int i) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                synchronized (this.mDirtyUsers) {
                    this.mDirtyUsers.remove(Integer.valueOf(i));
                }
                this.mUserNeedsBadging.delete(i);
                this.mDeletePackageHelper.removeUnusedPackagesLPw(userManagerService, i);
                this.mSettings.removeUserLPw(i);
                this.mPendingBroadcasts.remove(i);
                this.mAppsFilter.onUserDeleted(snapshotComputer(), i);
                this.mPermissionManager.onUserRemoved(i);
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        resetPriorityAfterPackageManagerTracedLockedSection();
        this.mInstantAppRegistry.onUserRemoved(i);
        this.mPackageMonitorCallbackHelper.onUserRemoved(i);
        if (android.app.admin.flags.Flags.crossUserSuspensionEnabledRo()) {
            cleanUpCrossUserSuspension(i);
        }
    }

    private void cleanUpCrossUserSuspension(final int i) {
        Computer computerSnapshotComputer = snapshotComputer();
        String[] allAvailablePackageNames = computerSnapshotComputer.getAllAvailablePackageNames();
        for (int i2 : this.mUserManager.getUserIds()) {
            if (i2 != i) {
                this.mSuspendPackageHelper.removeSuspensionsBySuspendingPackage(computerSnapshotComputer, allAvailablePackageNames, new Predicate() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda3
                    @Override // java.util.function.Predicate
                    public final boolean test(Object obj) {
                        return PackageManagerService.lambda$cleanUpCrossUserSuspension$51(i, (UserPackage) obj);
                    }
                }, i2);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean lambda$cleanUpCrossUserSuspension$51(int i, UserPackage userPackage) {
        return userPackage.userId == i;
    }

    void createNewUser(int i, @Nullable Set<String> set, String[] strArr) {
        PackageManagerTracedLock packageManagerTracedLockAcquireLock = this.mInstallLock.acquireLock();
        try {
            this.mSettings.createNewUserLI(this, this.mInstaller, i, set, strArr);
            if (packageManagerTracedLockAcquireLock != null) {
                packageManagerTracedLockAcquireLock.close();
            }
            PackageManagerTracedLock packageManagerTracedLock = this.mLock;
            boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    scheduleWritePackageRestrictions(i);
                    scheduleWritePackageListLocked(i);
                    this.mAppsFilter.onUserCreated(snapshotComputer(), i);
                } finally {
                    resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
        } catch (Throwable th) {
            if (packageManagerTracedLockAcquireLock != null) {
                try {
                    packageManagerTracedLockAcquireLock.close();
                } catch (Throwable th2) {
                    th.addSuppressed(th2);
                }
            }
            throw th;
        }
    }

    void onNewUserCreated(int i, boolean z) {
        if (!z || !readPermissionStateForUser(i)) {
            this.mPermissionManager.onUserCreated(i);
            this.mLegacyPermissionManager.grantDefaultPermissions(i);
            this.mPermissionManager.setDefaultPermissionGrantFingerprint(Build.FINGERPRINT, i);
            this.mDomainVerificationManager.clearUser(i);
        }
    }

    private boolean readPermissionStateForUser(int i) {
        boolean z;
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mPermissionManager.writeLegacyPermissionStateTEMP();
                this.mSettings.readPermissionStateForUserSyncLPr(i);
                this.mPermissionManager.readLegacyPermissionStateTEMP();
                z = !Objects.equals(this.mPermissionManager.getDefaultPermissionGrantFingerprint(i), Build.FINGERPRINT);
            } finally {
                resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
        return z;
    }

    public boolean isStorageLow() {
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            DeviceStorageMonitorInternal deviceStorageMonitorInternal = (DeviceStorageMonitorInternal) this.mInjector.getLocalService(DeviceStorageMonitorInternal.class);
            if (deviceStorageMonitorInternal != null) {
                return deviceStorageMonitorInternal.isMemoryLow();
            }
            return false;
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    private void deletePackageIfUnused(@NonNull Computer computer, final String str) {
        PackageStateInternal packageStateInternal = computer.getPackageStateInternal(str);
        if (packageStateInternal == null) {
            return;
        }
        SparseArray<? extends PackageUserStateInternal> userStates = packageStateInternal.getUserStates();
        for (int i = 0; i < userStates.size(); i++) {
            if (userStates.valueAt(i).isInstalled()) {
                return;
            }
        }
        this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda27
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$deletePackageIfUnused$52(str);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$deletePackageIfUnused$52(String str) {
        this.mDeletePackageHelper.deletePackageX(str, -1L, 0, 2, true);
    }

    void deletePreloadsFileCache() {
        this.mContext.enforceCallingOrSelfPermission("android.permission.CLEAR_APP_CACHE", "deletePreloadsFileCache");
        File dataPreloadsFileCacheDirectory = Environment.getDataPreloadsFileCacheDirectory();
        Slog.i(TAG, "Deleting preloaded file cache " + dataPreloadsFileCacheDirectory);
        FileUtils.deleteContents(dataPreloadsFileCacheDirectory);
    }

    void setSystemAppHiddenUntilInstalled(@NonNull Computer computer, final String str, final boolean z) {
        int callingUid = Binder.getCallingUid();
        boolean z2 = callingUid == 1001 || callingUid == 1000;
        if (!z2) {
            this.mContext.enforceCallingOrSelfPermission("android.permission.SUSPEND_APPS", "setSystemAppHiddenUntilInstalled");
        }
        PackageStateInternal packageStateInternal = computer.getPackageStateInternal(str);
        if (packageStateInternal == null || !packageStateInternal.isSystem() || packageStateInternal.getPkg() == null) {
            return;
        }
        if (packageStateInternal.getPkg().isCoreApp() && !z2) {
            throw new SecurityException("Only system or phone callers can modify core apps");
        }
        commitPackageStateMutation(null, new Consumer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda65
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                PackageManagerService.lambda$setSystemAppHiddenUntilInstalled$53(str, z, (PackageStateMutator) obj);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$setSystemAppHiddenUntilInstalled$53(String str, boolean z, PackageStateMutator packageStateMutator) {
        packageStateMutator.forPackage(str).setHiddenUntilInstalled(z);
        packageStateMutator.forDisabledSystemPackage(str).setHiddenUntilInstalled(z);
    }

    boolean setSystemAppInstallState(@NonNull Computer computer, String str, boolean z, int i) {
        int callingUid = Binder.getCallingUid();
        boolean z2 = callingUid == 1001 || callingUid == 1000;
        if (!z2) {
            this.mContext.enforceCallingOrSelfPermission("android.permission.SUSPEND_APPS", "setSystemAppHiddenUntilInstalled");
        }
        PackageStateInternal packageStateInternal = computer.getPackageStateInternal(str);
        if (packageStateInternal == null || !packageStateInternal.isSystem() || packageStateInternal.getPkg() == null) {
            return false;
        }
        if (packageStateInternal.getPkg().isCoreApp() && !z2) {
            throw new SecurityException("Only system or phone callers can modify core apps");
        }
        if (packageStateInternal.getUserStateOrDefault(i).isInstalled() == z) {
            return false;
        }
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            if (z) {
                this.mInstallPackageHelper.installExistingPackageAsUser(str, i, 4194304, 3, null, null);
                Binder.restoreCallingIdentity(jClearCallingIdentity);
                return true;
            }
            deletePackageVersioned(new VersionedPackage(str, -1), new PackageManager.LegacyPackageDeleteObserver((IPackageDeleteObserver) null).getBinder(), i, 4);
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            return true;
        } catch (Throwable th) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th;
        }
    }

    void finishPackageInstall(int i, boolean z) {
        PackageManagerServiceUtils.enforceSystemOrRoot("Only the system is allowed to finish installs");
        Trace.asyncTraceEnd(262144L, "restore", i);
        this.mHandler.sendMessage(this.mHandler.obtainMessage(9, i, z ? 1 : 0));
    }

    void checkPackageStartable(@NonNull Computer computer, @NonNull String str, int i) {
        int callingUid = Binder.getCallingUid();
        if (computer.getInstantAppPackageName(callingUid) != null) {
            throw new SecurityException("Instant applications don't have access to this method");
        }
        if (!this.mUserManager.exists(i)) {
            throw new SecurityException("User doesn't exist");
        }
        computer.enforceCrossUserPermission(callingUid, i, false, false, "checkPackageStartable");
        switch (computer.getPackageStartability(this.mSafeMode, str, callingUid, i)) {
            case 1:
                throw new SecurityException("Package " + str + " was not found!");
            case 2:
                throw new SecurityException("Package " + str + " not a system app!");
            case 3:
                throw new SecurityException("Package " + str + " is currently frozen!");
            case 4:
                throw new SecurityException("Package " + str + " is not encryption aware!");
            default:
                return;
        }
    }

    void setPackageStoppedState(@NonNull Computer computer, @NonNull final String str, final boolean z, final int i) {
        String str2;
        if (this.mUserManager.exists(i)) {
            int callingUid = Binder.getCallingUid();
            boolean zIsStopped = false;
            if (computer.getInstantAppPackageName(callingUid) == null) {
                if (!(this.mContext.checkCallingOrSelfPermission("android.permission.CHANGE_COMPONENT_ENABLED_STATE") == 0) && !ArrayUtils.contains(computer.getPackagesForUid(callingUid), str)) {
                    throw new SecurityException("Permission Denial: attempt to change stopped state from pid=" + Binder.getCallingPid() + ", uid=" + callingUid + ", package=" + str);
                }
                computer.enforceCrossUserPermission(callingUid, i, true, true, "stop package");
                PackageStateInternal packageStateForInstalledAndFiltered = computer.getPackageStateForInstalledAndFiltered(str, callingUid, i);
                PackageUserStateInternal userStateOrDefault = packageStateForInstalledAndFiltered == null ? null : packageStateForInstalledAndFiltered.getUserStateOrDefault(i);
                if (packageStateForInstalledAndFiltered != null && userStateOrDefault.isStopped() != z) {
                    final boolean zIsNotLaunched = userStateOrDefault.isNotLaunched();
                    zIsStopped = userStateOrDefault.isStopped();
                    commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda18
                        @Override // java.util.function.Consumer
                        public final void accept(Object obj) {
                            PackageManagerService.lambda$setPackageStoppedState$54(i, z, zIsNotLaunched, (PackageStateWrite) obj);
                        }
                    });
                    if (zIsNotLaunched && (str2 = packageStateForInstalledAndFiltered.getInstallSource().mInstallerPackageName) != null) {
                        notifyFirstLaunch(str, str2, i);
                    }
                    scheduleWritePackageRestrictions(i);
                }
            }
            if (!z) {
                this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda19
                    @Override // java.lang.Runnable
                    public final void run() {
                        this.f$0.lambda$setPackageStoppedState$55(str, i);
                    }
                });
                if (zIsStopped && Flags.stayStopped()) {
                    Trace.traceBegin(262144L, "unstoppedBroadcast");
                    PackageManagerInternal packageManagerInternal = (PackageManagerInternal) this.mInjector.getLocalService(PackageManagerInternal.class);
                    final int[] iArrResolveUserIds = resolveUserIds(i);
                    final SparseArray<int[]> visibilityAllowLists = snapshotComputer().getVisibilityAllowLists(str, iArrResolveUserIds);
                    final Bundle bundle = new Bundle();
                    bundle.putInt("android.intent.extra.UID", packageManagerInternal.getPackageUid(str, 0L, i));
                    bundle.putInt("android.intent.extra.user_handle", i);
                    bundle.putLong("android.intent.extra.TIME", SystemClock.elapsedRealtime());
                    this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda20
                        @Override // java.lang.Runnable
                        public final void run() {
                            this.f$0.lambda$setPackageStoppedState$56(str, bundle, iArrResolveUserIds, visibilityAllowLists);
                        }
                    });
                    this.mPackageMonitorCallbackHelper.notifyPackageMonitor("android.intent.action.PACKAGE_UNSTOPPED", str, bundle, iArrResolveUserIds, null, visibilityAllowLists, this.mHandler, null);
                    Trace.traceEnd(262144L);
                }
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$setPackageStoppedState$54(int i, boolean z, boolean z2, PackageStateWrite packageStateWrite) {
        PackageUserStateWrite packageUserStateWriteUserState = packageStateWrite.userState(i);
        packageUserStateWriteUserState.setStopped(z);
        if (z2) {
            packageUserStateWriteUserState.setNotLaunched(false);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setPackageStoppedState$55(String str, int i) {
        AppHibernationManagerInternal appHibernationManagerInternal = (AppHibernationManagerInternal) this.mInjector.getLocalService(AppHibernationManagerInternal.class);
        if (appHibernationManagerInternal != null && appHibernationManagerInternal.isHibernatingForUser(str, i)) {
            appHibernationManagerInternal.setHibernatingForUser(str, i, false);
            appHibernationManagerInternal.setHibernatingGlobally(str, false);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setPackageStoppedState$56(String str, Bundle bundle, int[] iArr, SparseArray sparseArray) {
        this.mBroadcastHelper.sendPackageBroadcast("android.intent.action.PACKAGE_UNSTOPPED", str, bundle, 1073741824, null, null, iArr, null, sparseArray, null, null);
    }

    void notifyComponentUsed(@NonNull Computer computer, @NonNull String str, int i, @Nullable String str2, @NonNull String str3) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                PackageSetting packageLPr = this.mSettings.getPackageLPr(str);
                if (packageLPr == null) {
                    resetPriorityAfterPackageManagerTracedLockedSection();
                    return;
                }
                if (packageLPr.getUserStateOrDefault(i).isQuarantined()) {
                    Slog.i(TAG, "Component is quarantined+suspended but being used: " + str + " by " + str2 + ", debugInfo: " + str3);
                }
                resetPriorityAfterPackageManagerTracedLockedSection();
                setPackageStoppedState(computer, str, false, i);
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
    }

    public class IPackageManagerImpl extends IPackageManagerBase {
        public IPackageManagerImpl() {
            super(PackageManagerService.this, PackageManagerService.this.mContext, PackageManagerService.this.mDexOptHelper, PackageManagerService.this.mModuleInfoProvider, PackageManagerService.this.mPreferredActivityHelper, PackageManagerService.this.mResolveIntentHelper, PackageManagerService.this.mDomainVerificationManager, PackageManagerService.this.mDomainVerificationConnection, PackageManagerService.this.mInstallerService, PackageManagerService.this.mPackageProperty, PackageManagerService.this.mResolveComponentName, PackageManagerService.this.mInstantAppResolverSettingsComponent, PackageManagerService.this.mServicesExtensionPackageName, PackageManagerService.this.mSharedSystemSharedLibraryPackageName);
        }

        public void checkPackageStartable(String str, int i) {
            PackageManagerService.this.checkPackageStartable(PackageManagerService.this.snapshotComputer(), str, i);
        }

        public void clearApplicationProfileData(String str) {
            PackageManagerServiceUtils.enforceSystemOrRootOrShell("Only the system or shell can clear all profile data");
            AndroidPackage androidPackage = PackageManagerService.this.snapshotComputer().getPackage(str);
            PackageFreezer packageFreezerFreezePackage = PackageManagerService.this.freezePackage(str, -1, "clearApplicationProfileData", 13, null);
            try {
                PackageManagerTracedLock packageManagerTracedLockAcquireLock = PackageManagerService.this.mInstallLock.acquireLock();
                try {
                    PackageManagerService.this.mAppDataHelper.clearAppProfilesLIF(androidPackage);
                    if (packageManagerTracedLockAcquireLock != null) {
                        packageManagerTracedLockAcquireLock.close();
                    }
                    if (packageFreezerFreezePackage != null) {
                        packageFreezerFreezePackage.close();
                    }
                } catch (Throwable th) {
                    if (packageManagerTracedLockAcquireLock != null) {
                        try {
                            packageManagerTracedLockAcquireLock.close();
                        } catch (Throwable th2) {
                            th.addSuppressed(th2);
                        }
                    }
                    throw th;
                }
            } catch (Throwable th3) {
                if (packageFreezerFreezePackage != null) {
                    try {
                        packageFreezerFreezePackage.close();
                    } catch (Throwable th4) {
                        th3.addSuppressed(th4);
                    }
                }
                throw th3;
            }
        }

        @EnforcePermission("android.permission.CLEAR_APP_USER_DATA")
        public void clearApplicationUserData(final String str, final IPackageDataObserver iPackageDataObserver, final int i) {
            clearApplicationUserData_enforcePermission();
            int callingUid = Binder.getCallingUid();
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, i, true, false, "clear application data");
            if (computerSnapshotComputer.getPackageStateForInstalledAndFiltered(str, callingUid, i) == null) {
                if (iPackageDataObserver != null) {
                    PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda21
                        @Override // java.lang.Runnable
                        public final void run() {
                            PackageManagerService.IPackageManagerImpl.lambda$clearApplicationUserData$0(iPackageDataObserver, str);
                        }
                    });
                }
            } else {
                if (PackageManagerService.this.mProtectedPackages.isPackageDataProtected(i, str)) {
                    throw new SecurityException("Cannot clear data for a protected package: " + str);
                }
                EventLog.writeEvent(EventLogTags.PM_CLEAR_APP_DATA_CALLER, Integer.valueOf(Binder.getCallingPid()), Integer.valueOf(callingUid), str);
                PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService.IPackageManagerImpl.1
                    @Override // java.lang.Runnable
                    public void run() {
                        PackageManagerService.this.mHandler.removeCallbacks(this);
                        PackageFreezer packageFreezerFreezePackage = PackageManagerService.this.freezePackage(str, -1, "clearApplicationUserData", 10, null, true);
                        try {
                            PackageManagerTracedLock packageManagerTracedLockAcquireLock = PackageManagerService.this.mInstallLock.acquireLock();
                            try {
                                boolean zClearApplicationUserDataLIF = PackageManagerService.this.clearApplicationUserDataLIF(PackageManagerService.this.snapshotComputer(), str, i);
                                if (packageManagerTracedLockAcquireLock != null) {
                                    packageManagerTracedLockAcquireLock.close();
                                }
                                PackageManagerService.this.mInstantAppRegistry.deleteInstantApplicationMetadata(str, i);
                                PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
                                PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
                                synchronized (packageManagerTracedLock) {
                                    if (zClearApplicationUserDataLIF) {
                                        try {
                                            PackageManagerService.this.resetComponentEnabledSettingsIfNeededLPw(str, i);
                                        } catch (Throwable th) {
                                            PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                                            throw th;
                                        }
                                    }
                                }
                                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                                if (packageFreezerFreezePackage != null) {
                                    packageFreezerFreezePackage.close();
                                }
                                if (zClearApplicationUserDataLIF) {
                                    DeviceStorageMonitorInternal deviceStorageMonitorInternal = (DeviceStorageMonitorInternal) LocalServices.getService(DeviceStorageMonitorInternal.class);
                                    if (deviceStorageMonitorInternal != null) {
                                        deviceStorageMonitorInternal.checkMemory();
                                    }
                                    if (IPackageManagerImpl.this.checkPermission("android.permission.SUSPEND_APPS", str, i) == 0) {
                                        Computer computerSnapshotComputer2 = PackageManagerService.this.snapshotComputer();
                                        PackageManagerService.this.unsuspendForSuspendingPackage(computerSnapshotComputer2, str, i, true);
                                        PackageManagerService.this.removeAllDistractingPackageRestrictions(computerSnapshotComputer2, i);
                                        PackageManagerTracedLock packageManagerTracedLock2 = PackageManagerService.this.mLock;
                                        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
                                        synchronized (packageManagerTracedLock2) {
                                            try {
                                                PackageManagerService.this.flushPackageRestrictionsAsUserInternalLocked(i);
                                            } catch (Throwable th2) {
                                                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                                                throw th2;
                                            }
                                        }
                                        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                                    }
                                }
                                if (iPackageDataObserver != null) {
                                    try {
                                        iPackageDataObserver.onRemoveCompleted(str, zClearApplicationUserDataLIF);
                                    } catch (RemoteException e) {
                                        Log.i(PackageManagerService.TAG, "Observer no longer exists.");
                                    }
                                }
                            } catch (Throwable th3) {
                                if (packageManagerTracedLockAcquireLock != null) {
                                    try {
                                        packageManagerTracedLockAcquireLock.close();
                                    } catch (Throwable th4) {
                                        th3.addSuppressed(th4);
                                    }
                                }
                                throw th3;
                            }
                        } catch (Throwable th5) {
                            if (packageFreezerFreezePackage != null) {
                                try {
                                    packageFreezerFreezePackage.close();
                                } catch (Throwable th6) {
                                    th5.addSuppressed(th6);
                                }
                            }
                            throw th5;
                        }
                    }
                });
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ void lambda$clearApplicationUserData$0(IPackageDataObserver iPackageDataObserver, String str) {
            try {
                iPackageDataObserver.onRemoveCompleted(str, false);
            } catch (RemoteException e) {
                Log.i(PackageManagerService.TAG, "Observer no longer exists.");
            }
        }

        @EnforcePermission("android.permission.INTERACT_ACROSS_USERS_FULL")
        public void clearCrossProfileIntentFilters(int i, String str) {
            clearCrossProfileIntentFilters_enforcePermission();
            int callingUid = Binder.getCallingUid();
            PackageManagerService.this.enforceOwnerRights(PackageManagerService.this.snapshotComputer(), str, callingUid);
            PackageManagerServiceUtils.enforceShellRestriction(PackageManagerService.this.mInjector.getUserManagerInternal(), "no_debugging_features", callingUid, i);
            PackageManagerService.this.mInjector.getCrossProfileIntentFilterHelper().clearCrossProfileIntentFilters(i, str, null);
            PackageManagerService.this.scheduleWritePackageRestrictions(i);
        }

        @EnforcePermission("android.permission.INTERACT_ACROSS_USERS_FULL")
        public boolean removeCrossProfileIntentFilter(IntentFilter intentFilter, String str, int i, int i2, int i3) {
            removeCrossProfileIntentFilter_enforcePermission();
            int callingUid = Binder.getCallingUid();
            PackageManagerService.this.enforceOwnerRights(PackageManagerService.this.snapshotComputer(), str, callingUid);
            boolean z = false;
            PackageManagerService.this.mUserManager.enforceCrossProfileIntentFilterAccess(i, i2, callingUid, false);
            PackageManagerServiceUtils.enforceShellRestriction(PackageManagerService.this.mInjector.getUserManagerInternal(), "no_debugging_features", callingUid, i);
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    CrossProfileIntentResolver crossProfileIntentResolverEditCrossProfileIntentResolverLPw = PackageManagerService.this.mSettings.editCrossProfileIntentResolverLPw(i);
                    ArraySet arraySet = new ArraySet(crossProfileIntentResolverEditCrossProfileIntentResolverLPw.filterSet());
                    for (int i4 = 0; i4 < arraySet.size(); i4++) {
                        CrossProfileIntentFilter crossProfileIntentFilter = (CrossProfileIntentFilter) arraySet.valueAt(i4);
                        if (IntentFilter.filterEquals(crossProfileIntentFilter.mFilter, intentFilter) && crossProfileIntentFilter.getOwnerPackage().equals(str) && crossProfileIntentFilter.getTargetUserId() == i2 && crossProfileIntentFilter.getFlags() == i3) {
                            crossProfileIntentResolverEditCrossProfileIntentResolverLPw.removeFilter(crossProfileIntentFilter);
                            z = true;
                            break;
                        }
                    }
                } catch (Throwable th) {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                    throw th;
                }
            }
            PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
            if (z) {
                PackageManagerService.this.scheduleWritePackageRestrictions(i);
            }
            return z;
        }

        public final void deleteApplicationCacheFiles(String str, IPackageDataObserver iPackageDataObserver) {
            deleteApplicationCacheFilesAsUser(str, UserHandle.getCallingUserId(), iPackageDataObserver);
        }

        public void deleteApplicationCacheFilesAsUser(final String str, final int i, final IPackageDataObserver iPackageDataObserver) {
            final int callingUid = Binder.getCallingUid();
            if (PackageManagerService.this.mContext.checkCallingOrSelfPermission("android.permission.INTERNAL_DELETE_CACHE_FILES") != 0) {
                if (PackageManagerService.this.mContext.checkCallingOrSelfPermission("android.permission.DELETE_CACHE_FILES") == 0) {
                    Slog.w(PackageManagerService.TAG, "Calling uid " + callingUid + " does not have android.permission.INTERNAL_DELETE_CACHE_FILES, silently ignoring");
                    return;
                }
                PackageManagerService.this.mContext.enforceCallingOrSelfPermission("android.permission.INTERNAL_DELETE_CACHE_FILES", null);
            }
            PackageManagerService.this.snapshotComputer().enforceCrossUserPermission(callingUid, i, true, false, "delete application cache files");
            final int iCheckCallingOrSelfPermission = PackageManagerService.this.mContext.checkCallingOrSelfPermission("android.permission.ACCESS_INSTANT_APPS");
            EventLog.writeEvent(EventLogTags.PM_CLEAR_APP_DATA_CALLER, Integer.valueOf(Binder.getCallingPid()), Integer.valueOf(callingUid), str);
            PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda18
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$deleteApplicationCacheFilesAsUser$1(str, callingUid, iCheckCallingOrSelfPermission, i, iPackageDataObserver);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$deleteApplicationCacheFilesAsUser$1(String str, int i, int i2, int i3, IPackageDataObserver iPackageDataObserver) {
            PackageStateInternal packageStateInternal = PackageManagerService.this.snapshotComputer().getPackageStateInternal(str);
            boolean z = packageStateInternal == null || !packageStateInternal.getUserStateOrDefault(UserHandle.getUserId(i)).isInstantApp() || i2 == 0;
            if (z) {
                PackageManagerTracedLock packageManagerTracedLockAcquireLock = PackageManagerService.this.mInstallLock.acquireLock();
                try {
                    AndroidPackage androidPackage = PackageManagerService.this.snapshotComputer().getPackage(str);
                    PackageManagerService.this.mAppDataHelper.clearAppDataLIF(androidPackage, i3, 23);
                    PackageManagerService.this.mAppDataHelper.clearAppDataLIF(androidPackage, i3, 39);
                    if (packageManagerTracedLockAcquireLock != null) {
                        packageManagerTracedLockAcquireLock.close();
                    }
                } catch (Throwable th) {
                    if (packageManagerTracedLockAcquireLock != null) {
                        try {
                            packageManagerTracedLockAcquireLock.close();
                        } catch (Throwable th2) {
                            th.addSuppressed(th2);
                        }
                    }
                    throw th;
                }
            }
            if (iPackageDataObserver != null) {
                try {
                    iPackageDataObserver.onRemoveCompleted(str, true);
                } catch (RemoteException e) {
                    Log.i(PackageManagerService.TAG, "Observer no longer exists.");
                }
            }
        }

        public void enterSafeMode() {
            PackageManagerServiceUtils.enforceSystemOrRoot("Only the system can request entering safe mode");
            if (!PackageManagerService.this.mSystemReady) {
                PackageManagerService.this.mSafeMode = true;
            }
        }

        public void extendVerificationTimeout(final int i, final int i2, final long j) {
            if (i >= 0) {
                PackageManagerService.this.mContext.enforceCallingOrSelfPermission("android.permission.PACKAGE_VERIFICATION_AGENT", "Only package verification agents can extend verification timeouts");
            }
            final int callingUid = Binder.getCallingUid();
            PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda13
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$extendVerificationTimeout$2(i, callingUid, i2, j);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$extendVerificationTimeout$2(int i, int i2, int i3, long j) {
            if (i < 0) {
                i = -i;
            }
            PackageVerificationState packageVerificationState = PackageManagerService.this.mPendingVerification.get(i);
            if (packageVerificationState == null || !packageVerificationState.extendTimeout(i2)) {
                return;
            }
            PackageVerificationResponse packageVerificationResponse = new PackageVerificationResponse(i3, i2);
            if (j > 3600000) {
                j = 3600000;
            }
            if (j < 0) {
                j = 0;
            }
            Message messageObtainMessage = PackageManagerService.this.mHandler.obtainMessage(15);
            messageObtainMessage.arg1 = i;
            messageObtainMessage.obj = packageVerificationResponse;
            PackageManagerService.this.mHandler.sendMessageDelayed(messageObtainMessage, j);
        }

        public void flushPackageRestrictionsAsUser(int i) {
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            int callingUid = Binder.getCallingUid();
            if (computerSnapshotComputer.getInstantAppPackageName(callingUid) != null || !PackageManagerService.this.mUserManager.exists(i)) {
                return;
            }
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, i, false, false, "flushPackageRestrictions");
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    PackageManagerService.this.flushPackageRestrictionsAsUserInternalLocked(i);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
        }

        @EnforcePermission("android.permission.CLEAR_APP_CACHE")
        public void freeStorage(final String str, final long j, final int i, final IntentSender intentSender) {
            freeStorage_enforcePermission();
            PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda19
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$freeStorage$3(str, j, i, intentSender);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$freeStorage$3(String str, long j, int i, IntentSender intentSender) {
            boolean z;
            try {
                PackageManagerService.this.freeStorage(str, j, i);
                z = true;
            } catch (IOException e) {
                Slog.w(PackageManagerService.TAG, e);
                z = false;
            }
            if (intentSender != null) {
                try {
                    BroadcastOptions broadcastOptionsMakeBasic = BroadcastOptions.makeBasic();
                    broadcastOptionsMakeBasic.setPendingIntentBackgroundActivityLaunchAllowed(false);
                    intentSender.sendIntent(null, z ? 1 : 0, null, null, null, null, broadcastOptionsMakeBasic.toBundle());
                } catch (IntentSender.SendIntentException e2) {
                    Slog.w(PackageManagerService.TAG, e2);
                }
            }
        }

        @EnforcePermission("android.permission.CLEAR_APP_CACHE")
        public void freeStorageAndNotify(final String str, final long j, final int i, final IPackageDataObserver iPackageDataObserver) {
            freeStorageAndNotify_enforcePermission();
            PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda10
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$freeStorageAndNotify$4(str, j, i, iPackageDataObserver);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$freeStorageAndNotify$4(String str, long j, int i, IPackageDataObserver iPackageDataObserver) {
            boolean z;
            try {
                PackageManagerService.this.freeStorage(str, j, i);
                z = true;
            } catch (IOException e) {
                Slog.w(PackageManagerService.TAG, e);
                z = false;
            }
            if (iPackageDataObserver != null) {
                try {
                    iPackageDataObserver.onRemoveCompleted((String) null, z);
                } catch (RemoteException e2) {
                    Slog.w(PackageManagerService.TAG, e2);
                }
            }
        }

        public ChangedPackages getChangedPackages(int i, int i2) {
            int callingUid = Binder.getCallingUid();
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            if (computerSnapshotComputer.getInstantAppPackageName(callingUid) != null || !PackageManagerService.this.mUserManager.exists(i2)) {
                return null;
            }
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, i2, false, false, "getChangedPackages");
            ChangedPackages changedPackages = PackageManagerService.this.mChangedPackagesTracker.getChangedPackages(i, i2);
            if (changedPackages != null) {
                List<String> packageNames = changedPackages.getPackageNames();
                for (int size = packageNames.size() - 1; size >= 0; size--) {
                    if (computerSnapshotComputer.shouldFilterApplication(computerSnapshotComputer.getPackageStateInternal(packageNames.get(size)), callingUid, i2)) {
                        packageNames.remove(size);
                    }
                }
            }
            return changedPackages;
        }

        public byte[] getDomainVerificationBackup(int i) {
            if (Binder.getCallingUid() != 1000) {
                throw new SecurityException("Only the system may call getDomainVerificationBackup()");
            }
            try {
                ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
                try {
                    PackageManagerService.this.mDomainVerificationManager.writeSettings(PackageManagerService.this.snapshotComputer(), Xml.resolveSerializer(byteArrayOutputStream), true, i);
                    byte[] byteArray = byteArrayOutputStream.toByteArray();
                    byteArrayOutputStream.close();
                    return byteArray;
                } catch (Throwable th) {
                    try {
                        byteArrayOutputStream.close();
                    } catch (Throwable th2) {
                        th.addSuppressed(th2);
                    }
                    throw th;
                }
            } catch (Exception e) {
                return null;
            }
        }

        /* JADX WARN: Multi-variable type inference failed */
        public IBinder getHoldLockToken() {
            if (!Build.IS_DEBUGGABLE) {
                throw new SecurityException("getHoldLockToken requires a debuggable build");
            }
            PackageManagerService.this.mContext.enforceCallingPermission("android.permission.INJECT_EVENTS", "getHoldLockToken requires INJECT_EVENTS permission");
            Binder binder = new Binder();
            binder.attachInterface(this, "holdLock:" + Binder.getCallingUid());
            return binder;
        }

        @EnforcePermission("android.permission.ACCESS_INSTANT_APPS")
        public String getInstantAppAndroidId(String str, int i) {
            getInstantAppAndroidId_enforcePermission();
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(Binder.getCallingUid(), i, true, false, "getInstantAppAndroidId");
            if (!computerSnapshotComputer.isInstantApp(str, i)) {
                return null;
            }
            return PackageManagerService.this.mInstantAppRegistry.getInstantAppAndroidId(str, i);
        }

        public byte[] getInstantAppCookie(String str, int i) {
            PackageStateInternal packageStateInternal;
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(Binder.getCallingUid(), i, true, false, "getInstantAppCookie");
            if (!computerSnapshotComputer.isCallerSameApp(str, Binder.getCallingUid()) || (packageStateInternal = computerSnapshotComputer.getPackageStateInternal(str)) == null || packageStateInternal.getPkg() == null) {
                return null;
            }
            return PackageManagerService.this.mInstantAppRegistry.getInstantAppCookie(packageStateInternal.getPkg(), i);
        }

        public Bitmap getInstantAppIcon(String str, int i) {
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            if (!computerSnapshotComputer.canViewInstantApps(Binder.getCallingUid(), i)) {
                PackageManagerService.this.mContext.enforceCallingOrSelfPermission("android.permission.ACCESS_INSTANT_APPS", "getInstantAppIcon");
            }
            computerSnapshotComputer.enforceCrossUserPermission(Binder.getCallingUid(), i, true, false, "getInstantAppIcon");
            return PackageManagerService.this.mInstantAppRegistry.getInstantAppIcon(str, i);
        }

        public ParceledListSlice<InstantAppInfo> getInstantApps(int i) {
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            if (!computerSnapshotComputer.canViewInstantApps(Binder.getCallingUid(), i)) {
                PackageManagerService.this.mContext.enforceCallingOrSelfPermission("android.permission.ACCESS_INSTANT_APPS", "getEphemeralApplications");
            }
            computerSnapshotComputer.enforceCrossUserPermission(Binder.getCallingUid(), i, true, false, "getEphemeralApplications");
            List<InstantAppInfo> instantApps = PackageManagerService.this.mInstantAppRegistry.getInstantApps(computerSnapshotComputer, i);
            if (instantApps != null) {
                return new ParceledListSlice<>(instantApps);
            }
            return null;
        }

        public ResolveInfo getLastChosenActivity(Intent intent, String str, int i) {
            return PackageManagerService.this.mPreferredActivityHelper.getLastChosenActivity(PackageManagerService.this.snapshotComputer(), intent, str, i);
        }

        public IntentSender getLaunchIntentSenderForPackage(String str, String str2, String str3, int i) throws RemoteException {
            return PackageManagerService.this.mResolveIntentHelper.getLaunchIntentSenderForPackage(PackageManagerService.this.snapshotComputer(), str, str2, str3, i);
        }

        public List<String> getMimeGroup(String str, String str2) {
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            PackageManagerService.this.enforceOwnerRights(computerSnapshotComputer, str, Binder.getCallingUid());
            return PackageManagerService.this.getMimeGroupInternal(computerSnapshotComputer, str, str2);
        }

        @EnforcePermission("android.permission.MOUNT_UNMOUNT_FILESYSTEMS")
        public int getMoveStatus(int i) {
            getMoveStatus_enforcePermission();
            return PackageManagerService.this.mMoveCallbacks.mLastStatus.get(i);
        }

        /* JADX INFO: Thrown type has an unknown type hierarchy: android.os.ParcelableException */
        @EnforcePermission("android.permission.GET_APP_METADATA")
        public ParcelFileDescriptor getAppMetadataFd(String str, int i) throws ParcelableException {
            getAppMetadataFd_enforcePermission();
            PackageStateInternal packageStateForInstalledAndFiltered = PackageManagerService.this.snapshotComputer().getPackageStateForInstalledAndFiltered(str, Binder.getCallingUid(), i);
            if (packageStateForInstalledAndFiltered == null) {
                throw new ParcelableException(new PackageManager.NameNotFoundException(str));
            }
            String appMetadataFilePath = packageStateForInstalledAndFiltered.getAppMetadataFilePath();
            if (appMetadataFilePath == null) {
                return null;
            }
            try {
                return ParcelFileDescriptor.open(new File(appMetadataFilePath), 268435456);
            } catch (FileNotFoundException e) {
                return null;
            }
        }

        /* JADX INFO: Thrown type has an unknown type hierarchy: android.os.ParcelableException */
        @EnforcePermission("android.permission.GET_APP_METADATA")
        public int getAppMetadataSource(String str, int i) throws ParcelableException {
            getAppMetadataSource_enforcePermission();
            PackageStateInternal packageStateForInstalledAndFiltered = PackageManagerService.this.snapshotComputer().getPackageStateForInstalledAndFiltered(str, Binder.getCallingUid(), i);
            if (packageStateForInstalledAndFiltered == null) {
                throw new ParcelableException(new PackageManager.NameNotFoundException(str));
            }
            return packageStateForInstalledAndFiltered.getAppMetadataSource();
        }

        public String getPermissionControllerPackageName() {
            int callingUid = Binder.getCallingUid();
            if (PackageManagerService.this.snapshotComputer().getPackageStateForInstalledAndFiltered(PackageManagerService.this.mRequiredPermissionControllerPackage, callingUid, UserHandle.getUserId(callingUid)) != null) {
                return PackageManagerService.this.mRequiredPermissionControllerPackage;
            }
            throw new IllegalStateException("PermissionController is not found");
        }

        public int getRuntimePermissionsVersion(int i) {
            Preconditions.checkArgumentNonnegative(i);
            PackageManagerService.this.enforceAdjustRuntimePermissionsPolicyOrUpgradeRuntimePermissions("getRuntimePermissionVersion");
            return PackageManagerService.this.mSettings.getDefaultRuntimePermissionsVersion(i);
        }

        public String getSplashScreenTheme(@NonNull String str, int i) {
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            int callingUid = Binder.getCallingUid();
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, i, false, false, "getSplashScreenTheme");
            PackageStateInternal packageStateForInstalledAndFiltered = computerSnapshotComputer.getPackageStateForInstalledAndFiltered(str, callingUid, i);
            if (packageStateForInstalledAndFiltered == null) {
                return null;
            }
            return packageStateForInstalledAndFiltered.getUserStateOrDefault(i).getSplashScreenTheme();
        }

        public int getUserMinAspectRatio(@NonNull String str, int i) {
            PackageStateInternal packageStateForInstalledAndFiltered = PackageManagerService.this.snapshotComputer().getPackageStateForInstalledAndFiltered(str, Binder.getCallingUid(), i);
            if (packageStateForInstalledAndFiltered == null) {
                return 0;
            }
            return packageStateForInstalledAndFiltered.getUserStateOrDefault(i).getMinAspectRatio();
        }

        public Bundle getSuspendedPackageAppExtras(String str, int i) {
            int callingUid = Binder.getCallingUid();
            Computer computerSnapshot = snapshot();
            if (computerSnapshot.getPackageUid(str, 0L, i) != callingUid) {
                throw new SecurityException("Calling package " + str + " does not belong to calling uid " + callingUid);
            }
            return SuspendPackageHelper.getSuspendedPackageAppExtras(computerSnapshot, str, i, callingUid);
        }

        public String getSuspendingPackage(String str, int i) {
            UserPackage suspendingPackage;
            try {
                int callingUid = Binder.getCallingUid();
                Computer computerSnapshot = snapshot();
                if (computerSnapshot.isPackageSuspendedForUser(str, i) && (suspendingPackage = PackageManagerService.this.mSuspendPackageHelper.getSuspendingPackage(computerSnapshot, str, i, callingUid)) != null) {
                    return suspendingPackage.packageName;
                }
                return null;
            } catch (PackageManager.NameNotFoundException e) {
                return null;
            }
        }

        @NonNull
        public ParceledListSlice<FeatureInfo> getSystemAvailableFeatures() {
            ArrayList arrayList = new ArrayList(PackageManagerService.this.mAvailableFeatures.size() + 1);
            arrayList.addAll(PackageManagerService.this.mAvailableFeatures.values());
            FeatureInfo featureInfo = new FeatureInfo();
            featureInfo.reqGlEsVersion = SystemProperties.getInt("ro.opengles.version", 0);
            arrayList.add(featureInfo);
            return new ParceledListSlice<>(arrayList);
        }

        @NonNull
        public List<String> getInitialNonStoppedSystemPackages() {
            return PackageManagerService.this.mInitialNonStoppedSystemPackages != null ? new ArrayList(PackageManagerService.this.mInitialNonStoppedSystemPackages) : new ArrayList();
        }

        public String[] getUnsuspendablePackagesForUser(String[] strArr, int i) {
            Objects.requireNonNull(strArr, "packageNames cannot be null");
            PackageManagerService.this.mContext.enforceCallingOrSelfPermission("android.permission.SUSPEND_APPS", "getUnsuspendablePackagesForUser");
            int callingUid = Binder.getCallingUid();
            if (UserHandle.getUserId(callingUid) != i) {
                PackageManagerService.this.mContext.enforceCallingOrSelfPermission("android.permission.INTERACT_ACROSS_USERS_FULL", "Calling uid " + callingUid + " cannot query getUnsuspendablePackagesForUser for user " + i);
            }
            return PackageManagerService.this.mSuspendPackageHelper.getUnsuspendablePackagesForUser(PackageManagerService.this.snapshotComputer(), strArr, i, callingUid);
        }

        @EnforcePermission("android.permission.PACKAGE_VERIFICATION_AGENT")
        public VerifierDeviceIdentity getVerifierDeviceIdentity() throws RemoteException {
            VerifierDeviceIdentity verifierDeviceIdentityLPw;
            getVerifierDeviceIdentity_enforcePermission();
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    verifierDeviceIdentityLPw = PackageManagerService.this.mSettings.getVerifierDeviceIdentityLPw(PackageManagerService.this.mLiveComputer);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
            return verifierDeviceIdentityLPw;
        }

        public void makeProviderVisible(int i, @NonNull String str) {
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            int userId = UserHandle.getUserId(i);
            ProviderInfo grantImplicitAccessProviderInfo = computerSnapshotComputer.getGrantImplicitAccessProviderInfo(i, str);
            if (grantImplicitAccessProviderInfo == null) {
                return;
            }
            PackageManagerService.this.grantImplicitAccess(computerSnapshotComputer, userId, null, UserHandle.getAppId(i), grantImplicitAccessProviderInfo.applicationInfo.uid, false, false);
        }

        @EnforcePermission("android.permission.MAKE_UID_VISIBLE")
        public void makeUidVisible(int i, int i2) {
            makeUidVisible_enforcePermission();
            int callingUid = Binder.getCallingUid();
            int userId = UserHandle.getUserId(i);
            int userId2 = UserHandle.getUserId(i2);
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, userId, false, false, "makeUidVisible");
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, userId2, false, false, "makeUidVisible");
            computerSnapshotComputer.enforceCrossUserPermission(i, userId2, false, false, "makeUidVisible");
            PackageManagerService.this.grantImplicitAccess(computerSnapshotComputer, userId, null, UserHandle.getAppId(i), i2, false, false);
        }

        public void holdLock(IBinder iBinder, int i) {
            PackageManagerService.this.mTestUtilityService.verifyHoldLockToken(iBinder);
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    SystemClock.sleep(i);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
        }

        public int installExistingPackageAsUser(String str, int i, int i2, int i3, List<String> list) {
            return ((Integer) PackageManagerService.this.mInstallPackageHelper.installExistingPackageAsUser(str, i, i2, i3, list, null).first).intValue();
        }

        public boolean isAutoRevokeWhitelisted(String str) {
            return ((AppOpsManager) PackageManagerService.this.mInjector.getSystemService(AppOpsManager.class)).checkOpNoThrow(97, Binder.getCallingUid(), str) == 1;
        }

        public boolean isPackageStateProtected(@NonNull String str, int i) {
            int callingUid = Binder.getCallingUid();
            int appId = UserHandle.getAppId(callingUid);
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, i, false, true, "isPackageStateProtected");
            if (!PackageManagerServiceUtils.isSystemOrRoot(appId) && computerSnapshotComputer.checkUidPermission("android.permission.MANAGE_DEVICE_ADMINS", callingUid) != 0) {
                throw new SecurityException("Caller must have the android.permission.MANAGE_DEVICE_ADMINS permission.");
            }
            return PackageManagerService.this.mProtectedPackages.isPackageStateProtected(i, str);
        }

        public boolean isProtectedBroadcast(String str) {
            boolean zContains;
            if (str != null && (str.startsWith("android.net.netmon.lingerExpired") || str.startsWith("com.android.server.sip.SipWakeupTimer") || str.startsWith("com.android.internal.telephony.data-reconnect") || str.startsWith("android.net.netmon.launchCaptivePortalApp"))) {
                return true;
            }
            synchronized (PackageManagerService.this.mProtectedBroadcasts) {
                zContains = PackageManagerService.this.mProtectedBroadcasts.contains(str);
            }
            return zContains;
        }

        public void logAppProcessStartIfNeeded(String str, String str2, int i, String str3, String str4, int i2) {
            if (PackageManagerService.this.snapshotComputer().getInstantAppPackageName(Binder.getCallingUid()) != null || !SecurityLog.isLoggingEnabled()) {
                return;
            }
            PackageManagerService.this.mProcessLoggingHandler.logAppProcessStart(PackageManagerService.this.mContext, (PackageManagerInternal) LocalServices.getService(PackageManagerInternal.class), str4, str, str2, i, str3, i2);
        }

        @EnforcePermission("android.permission.MOVE_PACKAGE")
        public int movePackage(final String str, final String str2) {
            movePackage_enforcePermission();
            final int callingUid = Binder.getCallingUid();
            final UserHandle userHandle = new UserHandle(UserHandle.getUserId(callingUid));
            final int andIncrement = PackageManagerService.this.mNextMoveId.getAndIncrement();
            PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda6
                @Override // java.lang.Runnable
                public final void run() throws Throwable {
                    this.f$0.lambda$movePackage$5(str, str2, andIncrement, callingUid, userHandle);
                }
            });
            return andIncrement;
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$movePackage$5(String str, String str2, int i, int i2, UserHandle userHandle) throws Throwable {
            try {
                new MovePackageHelper(PackageManagerService.this).movePackageInternal(str, str2, i, i2, userHandle);
            } catch (PackageManagerException e) {
                Slog.w(PackageManagerService.TAG, "Failed to move " + str, e);
                PackageManagerService.this.mMoveCallbacks.notifyStatusChanged(i, e.error);
            }
        }

        @EnforcePermission("android.permission.MOVE_PACKAGE")
        public int movePrimaryStorage(String str) throws RemoteException {
            movePrimaryStorage_enforcePermission();
            final int andIncrement = PackageManagerService.this.mNextMoveId.getAndIncrement();
            Bundle bundle = new Bundle();
            bundle.putString("android.os.storage.extra.FS_UUID", str);
            PackageManagerService.this.mMoveCallbacks.notifyCreated(andIncrement, bundle);
            ((StorageManager) PackageManagerService.this.mInjector.getSystemService(StorageManager.class)).setPrimaryStorageUuid(str, new IPackageMoveObserver.Stub() { // from class: com.android.server.pm.PackageManagerService.IPackageManagerImpl.2
                public void onCreated(int i, Bundle bundle2) {
                }

                public void onStatusChanged(int i, int i2, long j) {
                    PackageManagerService.this.mMoveCallbacks.notifyStatusChanged(andIncrement, i2, j);
                }
            });
            return andIncrement;
        }

        public void notifyDexLoad(String str, Map<String, String> map, String str2) {
            int callingUid = Binder.getCallingUid();
            Computer computerSnapshot = snapshot();
            if (!PackageManagerServiceUtils.isSystemOrRoot() && !computerSnapshot.isCallerSameApp(str, callingUid, true)) {
                Slog.w(PackageManagerService.TAG, TextUtils.formatSimple("Invalid dex load report. loadingPackageName=%s, uid=%d", new Object[]{str, Integer.valueOf(callingUid)}));
                return;
            }
            UserHandle callingUserHandle = Binder.getCallingUserHandle();
            int identifier = callingUserHandle.getIdentifier();
            DexUseManagerLocal dexUseManagerLocal = DexOptHelper.getDexUseManagerLocal();
            if (dexUseManagerLocal != null) {
                PackageManagerLocal.FilteredSnapshot filteredSnapshotWithFilteredSnapshot = ((PackageManagerLocal) LocalManagerRegistry.getManager(PackageManagerLocal.class)).withFilteredSnapshot(callingUid, callingUserHandle);
                if (str2 != null) {
                    try {
                        PackageState packageState = filteredSnapshotWithFilteredSnapshot.getPackageState(str);
                        if (packageState != null) {
                            String primaryCpuAbi = packageState.getPrimaryCpuAbi();
                            if (primaryCpuAbi == null) {
                                primaryCpuAbi = Build.SUPPORTED_ABIS[0];
                            }
                            String dexCodeInstructionSet = InstructionSets.getDexCodeInstructionSet(VMRuntime.getInstructionSet(primaryCpuAbi));
                            if (!str2.equals(dexCodeInstructionSet)) {
                                Log.wtf(PackageManagerService.TAG, "Invalid loaderIsa in notifyDexLoad call from " + str + ", uid " + callingUid + ": expected " + dexCodeInstructionSet + ", got " + str2);
                                filteredSnapshotWithFilteredSnapshot.close();
                                return;
                            }
                        }
                    } catch (Throwable th) {
                        if (filteredSnapshotWithFilteredSnapshot != null) {
                            try {
                                filteredSnapshotWithFilteredSnapshot.close();
                            } catch (Throwable th2) {
                                th.addSuppressed(th2);
                            }
                        }
                        throw th;
                    }
                }
                dexUseManagerLocal.notifyDexContainersLoaded(filteredSnapshotWithFilteredSnapshot, str, map);
                if (filteredSnapshotWithFilteredSnapshot != null) {
                    filteredSnapshotWithFilteredSnapshot.close();
                    return;
                }
                return;
            }
            ApplicationInfo applicationInfo = computerSnapshot.getApplicationInfo(str, 0L, identifier);
            if (applicationInfo == null) {
                Slog.w(PackageManagerService.TAG, "Loading a package that does not exist for the calling user. package=" + str + ", user=" + identifier);
                return;
            }
            PackageManagerService.this.mDexManager.notifyDexLoad(applicationInfo, map, str2, identifier, Process.isIsolated(callingUid));
        }

        public void notifyPackageUse(String str, int i) {
            boolean zIsCallerSameApp;
            int callingUid = Binder.getCallingUid();
            int userId = UserHandle.getUserId(callingUid);
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            if (computerSnapshotComputer.getInstantAppPackageName(callingUid) != null) {
                zIsCallerSameApp = computerSnapshotComputer.isCallerSameApp(str, callingUid);
            } else {
                zIsCallerSameApp = !computerSnapshotComputer.isInstantAppInternal(str, userId, 1000);
            }
            if (!zIsCallerSameApp) {
                return;
            }
            PackageManagerService.this.notifyPackageUseInternal(str, i);
        }

        public void overrideLabelAndIcon(@NonNull ComponentName componentName, @NonNull String str, int i, int i2) {
            if (TextUtils.isEmpty(str)) {
                throw new IllegalArgumentException("Override label should be a valid String");
            }
            PackageManagerService.this.updateComponentLabelIcon(componentName, str, Integer.valueOf(i), i2);
        }

        public ParceledListSlice<PackageManager.Property> queryProperty(String str, int i) {
            Objects.requireNonNull(str);
            final int callingUid = Binder.getCallingUid();
            final int callingUserId = UserHandle.getCallingUserId();
            final Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            List<PackageManager.Property> listQueryProperty = PackageManagerService.this.mPackageProperty.queryProperty(str, i, new Predicate() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda4
                @Override // java.util.function.Predicate
                public final boolean test(Object obj) {
                    return PackageManagerService.IPackageManagerImpl.lambda$queryProperty$6(computerSnapshotComputer, callingUid, callingUserId, (String) obj);
                }
            });
            if (listQueryProperty == null) {
                return ParceledListSlice.emptyList();
            }
            return new ParceledListSlice<>(listQueryProperty);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ boolean lambda$queryProperty$6(Computer computer, int i, int i2, String str) {
            return computer.getPackageStateForInstalledAndFiltered(str, i, i2) == null;
        }

        public void registerDexModule(String str, final String str2, boolean z, final IDexModuleRegisterCallback iDexModuleRegisterCallback) {
            Slog.i(PackageManagerService.TAG, "Ignored unsupported registerDexModule call for " + str2 + " in " + str);
            final DexManager.RegisterDexModuleResult registerDexModuleResult = new DexManager.RegisterDexModuleResult(false, "registerDexModule call not supported since Android U");
            if (iDexModuleRegisterCallback != null) {
                PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda11
                    @Override // java.lang.Runnable
                    public final void run() {
                        PackageManagerService.IPackageManagerImpl.lambda$registerDexModule$7(iDexModuleRegisterCallback, str2, registerDexModuleResult);
                    }
                });
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ void lambda$registerDexModule$7(IDexModuleRegisterCallback iDexModuleRegisterCallback, String str, DexManager.RegisterDexModuleResult registerDexModuleResult) {
            try {
                iDexModuleRegisterCallback.onDexModuleRegistered(str, registerDexModuleResult.success, registerDexModuleResult.message);
            } catch (RemoteException e) {
                Slog.w(PackageManagerService.TAG, "Failed to callback after module registration " + str, e);
            }
        }

        @EnforcePermission("android.permission.MOUNT_UNMOUNT_FILESYSTEMS")
        public void registerMoveCallback(IPackageMoveObserver iPackageMoveObserver) {
            registerMoveCallback_enforcePermission();
            PackageManagerService.this.mMoveCallbacks.register(iPackageMoveObserver);
        }

        public void restoreDomainVerification(byte[] bArr, int i) {
            if (Binder.getCallingUid() != 1000) {
                throw new SecurityException("Only the system may call restorePreferredActivities()");
            }
            try {
                ByteArrayInputStream byteArrayInputStream = new ByteArrayInputStream(bArr);
                PackageManagerService.this.mDomainVerificationManager.restoreSettings(PackageManagerService.this.snapshotComputer(), Xml.resolvePullParser(byteArrayInputStream));
                byteArrayInputStream.close();
            } catch (Exception e) {
            }
        }

        public void restoreLabelAndIcon(@NonNull ComponentName componentName, int i) {
            PackageManagerService.this.updateComponentLabelIcon(componentName, null, null, i);
        }

        public void sendDeviceCustomizationReadyBroadcast() {
            PackageManagerService.this.mContext.enforceCallingPermission("android.permission.SEND_DEVICE_CUSTOMIZATION_READY", "sendDeviceCustomizationReadyBroadcast");
            long jClearCallingIdentity = Binder.clearCallingIdentity();
            try {
                BroadcastHelper.sendDeviceCustomizationReadyBroadcast();
            } finally {
                Binder.restoreCallingIdentity(jClearCallingIdentity);
            }
        }

        public void setApplicationCategoryHint(final String str, final int i, final String str2) {
            final int callingUid = Binder.getCallingUid();
            final int callingUserId = UserHandle.getCallingUserId();
            FunctionalUtils.ThrowingBiFunction throwingBiFunction = new FunctionalUtils.ThrowingBiFunction() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda20
                public final Object applyOrThrow(Object obj, Object obj2) {
                    return this.f$0.lambda$setApplicationCategoryHint$9(callingUid, str2, callingUserId, str, i, (PackageStateMutator.InitialState) obj, (Computer) obj2);
                }
            };
            PackageStateMutator.Result result = (PackageStateMutator.Result) throwingBiFunction.apply(PackageManagerService.this.recordInitialState(), PackageManagerService.this.snapshotComputer());
            if (result != null && result.isStateChanged() && !result.isSpecificPackageNull()) {
                PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mPackageStateWriteLock;
                PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
                synchronized (packageManagerTracedLock) {
                    try {
                        result = (PackageStateMutator.Result) throwingBiFunction.apply(PackageManagerService.this.recordInitialState(), PackageManagerService.this.snapshotComputer());
                    } catch (Throwable th) {
                        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                        throw th;
                    }
                }
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
            }
            if (result != null && result.isCommitted()) {
                PackageManagerService.this.scheduleWriteSettings();
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ PackageStateMutator.Result lambda$setApplicationCategoryHint$9(int i, String str, int i2, String str2, final int i3, PackageStateMutator.InitialState initialState, Computer computer) throws Exception {
            if (computer.getInstantAppPackageName(i) != null) {
                throw new SecurityException("Instant applications don't have access to this method");
            }
            if (computer.getPackageUid(str, 0L, i2) != i) {
                throw new SecurityException("Package " + str + " does not belong to " + i);
            }
            PackageStateInternal packageStateForInstalledAndFiltered = computer.getPackageStateForInstalledAndFiltered(str2, i, i2);
            if (packageStateForInstalledAndFiltered == null) {
                throw new IllegalArgumentException("Unknown target package " + str2);
            }
            if (!Objects.equals(str, packageStateForInstalledAndFiltered.getInstallSource().mInstallerPackageName)) {
                throw new IllegalArgumentException("Calling package " + str + " is not installer for " + str2);
            }
            if (packageStateForInstalledAndFiltered.getCategoryOverride() != i3) {
                return PackageManagerService.this.commitPackageStateMutation(initialState, str2, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda17
                    @Override // java.util.function.Consumer
                    public final void accept(Object obj) {
                        ((PackageStateWrite) obj).setCategoryOverride(i3);
                    }
                });
            }
            return null;
        }

        public void setApplicationEnabledSetting(String str, int i, int i2, int i3, String str2) throws Throwable {
            if (PackageManagerService.this.mUserManager.exists(i3)) {
                if (str2 == null) {
                    str2 = Integer.toString(Binder.getCallingUid());
                }
                PackageManagerService.this.setEnabledSettings(List.of(new PackageManager.ComponentEnabledSetting(str, i, i2)), i3, str2);
            }
        }

        @EnforcePermission("android.permission.MANAGE_USERS")
        public boolean setApplicationHiddenSettingAsUser(String str, final boolean z, final int i) {
            setApplicationHiddenSettingAsUser_enforcePermission();
            int callingUid = Binder.getCallingUid();
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, i, true, true, "setApplicationHiddenSetting for user " + i);
            if (z && PackageManagerService.this.isPackageDeviceAdmin(str, i)) {
                Slog.w(PackageManagerService.TAG, "Not hiding package " + str + ": has active device admin");
                return false;
            }
            if (PackageManagerService.PLATFORM_PACKAGE_NAME.equals(str)) {
                Slog.w(PackageManagerService.TAG, "Cannot hide package: android");
                return false;
            }
            long jClearCallingIdentity = Binder.clearCallingIdentity();
            try {
                PackageStateInternal packageStateInternal = computerSnapshotComputer.getPackageStateInternal(str);
                if (packageStateInternal == null) {
                    return false;
                }
                PackageUserStateInternal userStateOrDefault = packageStateInternal.getUserStateOrDefault(i);
                if (userStateOrDefault.isHidden() != z && userStateOrDefault.isInstalled() && !computerSnapshotComputer.shouldFilterApplication(packageStateInternal, callingUid, i)) {
                    AndroidPackageInternal pkg = packageStateInternal.getPkg();
                    if (pkg != null) {
                        if (pkg.getSdkLibraryName() != null) {
                            Slog.w(PackageManagerService.TAG, "Cannot hide package: " + str + " providing SDK library: " + pkg.getSdkLibraryName());
                            return false;
                        }
                        if (pkg.getStaticSharedLibraryName() != null) {
                            Slog.w(PackageManagerService.TAG, "Cannot hide package: " + str + " providing static shared library: " + pkg.getStaticSharedLibraryName());
                            return false;
                        }
                    }
                    if (z && !UserHandle.isSameApp(callingUid, packageStateInternal.getAppId()) && PackageManagerService.this.mProtectedPackages.isPackageStateProtected(i, str)) {
                        Slog.w(PackageManagerService.TAG, "Not hiding protected package: " + str);
                        return false;
                    }
                    PackageManagerService.this.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda8
                        @Override // java.util.function.Consumer
                        public final void accept(Object obj) {
                            PackageManagerService.IPackageManagerImpl.lambda$setApplicationHiddenSettingAsUser$10(i, z, (PackageStateWrite) obj);
                        }
                    });
                    Computer computerSnapshotComputer2 = PackageManagerService.this.snapshotComputer();
                    PackageStateInternal packageStateInternal2 = computerSnapshotComputer2.getPackageStateInternal(str);
                    if (z) {
                        PackageManagerService.this.killApplication(str, packageStateInternal2.getAppId(), i, "hiding pkg", 13);
                        PackageManagerService.this.mBroadcastHelper.sendApplicationHiddenForUser(str, packageStateInternal2, i, PackageManagerService.this);
                    } else {
                        PackageManagerService.this.mBroadcastHelper.sendPackageAddedForUser(computerSnapshotComputer2, str, packageStateInternal2, i, false, 0, PackageManagerService.this.mAppPredictionServicePackage);
                    }
                    PackageManagerService.this.scheduleWritePackageRestrictions(i);
                    return true;
                }
                return false;
            } finally {
                Binder.restoreCallingIdentity(jClearCallingIdentity);
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ void lambda$setApplicationHiddenSettingAsUser$10(int i, boolean z, PackageStateWrite packageStateWrite) {
            packageStateWrite.userState(i).setHidden(z);
        }

        @EnforcePermission("android.permission.DELETE_PACKAGES")
        public boolean setBlockUninstallForUser(String str, boolean z, int i) {
            setBlockUninstallForUser_enforcePermission();
            PackageStateInternal packageStateInternal = PackageManagerService.this.snapshotComputer().getPackageStateInternal(str);
            if (packageStateInternal != null && packageStateInternal.getPkg() != null) {
                AndroidPackageInternal pkg = packageStateInternal.getPkg();
                if (pkg.getSdkLibraryName() != null) {
                    Slog.w(PackageManagerService.TAG, "Cannot block uninstall of package: " + str + " providing SDK library: " + pkg.getSdkLibraryName());
                    return false;
                }
                if (pkg.getStaticSharedLibraryName() != null) {
                    Slog.w(PackageManagerService.TAG, "Cannot block uninstall of package: " + str + " providing static shared library: " + pkg.getStaticSharedLibraryName());
                    return false;
                }
            }
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    PackageManagerService.this.mSettings.setBlockUninstallLPw(i, str, z);
                } catch (Throwable th) {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                    throw th;
                }
            }
            PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
            PackageManagerService.this.scheduleWritePackageRestrictions(i);
            return true;
        }

        public void setComponentEnabledSetting(ComponentName componentName, int i, int i2, int i3, String str) throws Throwable {
            if (PackageManagerService.this.mUserManager.exists(i3)) {
                if (str == null) {
                    str = Integer.toString(Binder.getCallingUid());
                }
                PackageManagerService.this.setEnabledSettings(List.of(new PackageManager.ComponentEnabledSetting(componentName, i, i2)), i3, str);
            }
        }

        public void setComponentEnabledSettings(List<PackageManager.ComponentEnabledSetting> list, int i, String str) throws Throwable {
            if (PackageManagerService.this.mUserManager.exists(i)) {
                if (list == null || list.isEmpty()) {
                    throw new IllegalArgumentException("The list of enabled settings is empty");
                }
                if (str == null) {
                    str = Integer.toString(Binder.getCallingUid());
                }
                PackageManagerService.this.setEnabledSettings(list, i, str);
            }
        }

        public String[] setDistractingPackageRestrictionsAsUser(String[] strArr, int i, int i2) {
            int callingUid = Binder.getCallingUid();
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            PackageManagerService.this.enforceCanSetDistractingPackageRestrictionsAsUser(callingUid, i2, "setDistractingPackageRestrictionsAsUser");
            Objects.requireNonNull(strArr, "packageNames cannot be null");
            return PackageManagerService.this.mDistractingPackageHelper.setDistractingPackageRestrictionsAsUser(computerSnapshotComputer, strArr, i, i2, callingUid);
        }

        public void setHarmfulAppWarning(@NonNull String str, @Nullable final CharSequence charSequence, final int i) {
            int callingUid = Binder.getCallingUid();
            int appId = UserHandle.getAppId(callingUid);
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, i, true, true, "setHarmfulAppInfo");
            if (!PackageManagerServiceUtils.isSystemOrRoot(appId) && computerSnapshotComputer.checkUidPermission("android.permission.SET_HARMFUL_APP_WARNINGS", callingUid) != 0) {
                throw new SecurityException("Caller must have the android.permission.SET_HARMFUL_APP_WARNINGS permission.");
            }
            if (PackageManagerService.this.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda12
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    PackageManagerService.IPackageManagerImpl.lambda$setHarmfulAppWarning$11(i, charSequence, (PackageStateWrite) obj);
                }
            }).isSpecificPackageNull()) {
                throw new IllegalArgumentException("Unknown package: " + str);
            }
            PackageManagerService.this.scheduleWritePackageRestrictions(i);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ void lambda$setHarmfulAppWarning$11(int i, CharSequence charSequence, PackageStateWrite packageStateWrite) {
            packageStateWrite.userState(i).setHarmfulAppWarning(charSequence == null ? null : charSequence.toString());
        }

        @EnforcePermission("android.permission.WRITE_SECURE_SETTINGS")
        public boolean setInstallLocation(int i) {
            setInstallLocation_enforcePermission();
            if (getInstallLocation() == i) {
                return true;
            }
            if (i == 0 || i == 1 || i == 2) {
                android.provider.Settings.Global.putInt(PackageManagerService.this.mContext.getContentResolver(), "default_install_location", i);
                return true;
            }
            return false;
        }

        public void setInstallerPackageName(final String str, @Nullable final String str2) {
            final int callingUid = Binder.getCallingUid();
            final int userId = UserHandle.getUserId(callingUid);
            FunctionalUtils.ThrowingCheckedFunction throwingCheckedFunction = new FunctionalUtils.ThrowingCheckedFunction() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda1
                public final Object apply(Object obj) {
                    return this.f$0.lambda$setInstallerPackageName$12(callingUid, str, userId, str2, (Computer) obj);
                }
            };
            PackageStateMutator.InitialState initialStateRecordInitialState = PackageManagerService.this.recordInitialState();
            if (((Boolean) throwingCheckedFunction.apply(PackageManagerService.this.snapshotComputer())).booleanValue()) {
                final int packageUid = str2 == null ? -1 : PackageManagerService.this.snapshotComputer().getPackageUid(str2, 0L, userId);
                PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
                PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
                synchronized (packageManagerTracedLock) {
                    try {
                        PackageStateMutator.Result resultCommitPackageStateMutation = PackageManagerService.this.commitPackageStateMutation(initialStateRecordInitialState, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda2
                            @Override // java.util.function.Consumer
                            public final void accept(Object obj) {
                                ((PackageStateWrite) obj).setInstaller(str2, packageUid);
                            }
                        });
                        if (resultCommitPackageStateMutation.isPackagesChanged() || resultCommitPackageStateMutation.isStateChanged()) {
                            PackageManagerTracedLock packageManagerTracedLock2 = PackageManagerService.this.mPackageStateWriteLock;
                            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
                            synchronized (packageManagerTracedLock2) {
                                try {
                                    if (!((Boolean) throwingCheckedFunction.apply(PackageManagerService.this.snapshotComputer())).booleanValue()) {
                                        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                                        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                                        return;
                                    } else {
                                        PackageManagerService.this.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda3
                                            @Override // java.util.function.Consumer
                                            public final void accept(Object obj) {
                                                ((PackageStateWrite) obj).setInstaller(str2, packageUid);
                                            }
                                        });
                                        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                                    }
                                } catch (Throwable th) {
                                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                                    throw th;
                                }
                            }
                        }
                        PackageStateInternal packageStateInternal = PackageManagerService.this.snapshotComputer().getPackageStateInternal(str);
                        PackageManagerService.this.mSettings.addInstallerPackageNames(packageStateInternal.getInstallSource());
                        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                        PackageManagerService.this.mAppsFilter.addPackage(PackageManagerService.this.snapshotComputer(), packageStateInternal);
                        PackageManagerService.this.scheduleWriteSettings();
                    } catch (Throwable th2) {
                        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                        throw th2;
                    }
                }
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ Boolean lambda$setInstallerPackageName$12(int i, String str, int i2, String str2, Computer computer) throws RuntimeException {
            PackageStateInternal packageStateForInstalledAndFiltered;
            SigningDetails signingDetails;
            if (computer.getInstantAppPackageName(i) != null) {
                return false;
            }
            PackageStateInternal packageStateForInstalledAndFiltered2 = computer.getPackageStateForInstalledAndFiltered(str, i, i2);
            if (packageStateForInstalledAndFiltered2 == null) {
                throw new IllegalArgumentException("Unknown target package: " + str);
            }
            if (str2 == null) {
                packageStateForInstalledAndFiltered = null;
            } else {
                packageStateForInstalledAndFiltered = computer.getPackageStateForInstalledAndFiltered(str2, i, i2);
                if (packageStateForInstalledAndFiltered == null) {
                    throw new IllegalArgumentException("Unknown installer package: " + str2);
                }
            }
            Pair<PackageStateInternal, SharedUserApi> packageOrSharedUser = computer.getPackageOrSharedUser(UserHandle.getAppId(i));
            if (packageOrSharedUser != null) {
                if (packageOrSharedUser.first != null) {
                    signingDetails = ((PackageStateInternal) packageOrSharedUser.first).getSigningDetails();
                } else {
                    signingDetails = ((SharedUserApi) packageOrSharedUser.second).getSigningDetails();
                }
                if (packageStateForInstalledAndFiltered != null && PackageManagerServiceUtils.compareSignatures(signingDetails, packageStateForInstalledAndFiltered.getSigningDetails()) != 0) {
                    throw new SecurityException("Caller does not have same cert as new installer package " + str2);
                }
                String str3 = packageStateForInstalledAndFiltered2.getInstallSource().mInstallerPackageName;
                PackageStateInternal packageStateInternal = str3 != null ? computer.getPackageStateInternal(str3) : null;
                if (packageStateInternal != null) {
                    if (PackageManagerServiceUtils.compareSignatures(signingDetails, packageStateInternal.getSigningDetails()) != 0) {
                        throw new SecurityException("Caller does not have same cert as old installer package " + str3);
                    }
                } else if (PackageManagerService.this.mContext.checkCallingOrSelfPermission("android.permission.INSTALL_PACKAGES") != 0) {
                    EventLog.writeEvent(1397638484, "150857253", Integer.valueOf(i), "");
                    long jClearCallingIdentity = Binder.clearCallingIdentity();
                    try {
                        if (PackageManagerService.this.mInjector.getCompatibility().isChangeEnabledByUid(PackageManagerService.THROW_EXCEPTION_ON_REQUIRE_INSTALL_PACKAGES_TO_ADD_INSTALLER_PACKAGE, i)) {
                            throw new SecurityException("Neither user " + i + " nor current process has android.permission.INSTALL_PACKAGES");
                        }
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        return false;
                    } catch (Throwable th) {
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        throw th;
                    }
                }
                return true;
            }
            throw new SecurityException("Unknown calling UID: " + i);
        }

        public void relinquishUpdateOwnership(String str) {
            PackageStateInternal packageStateInternal;
            int callingUid = Binder.getCallingUid();
            int userId = UserHandle.getUserId(callingUid);
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            PackageStateInternal packageStateForInstalledAndFiltered = computerSnapshotComputer.getPackageStateForInstalledAndFiltered(str, callingUid, userId);
            if (packageStateForInstalledAndFiltered == null) {
                throw new IllegalArgumentException("Unknown target package: " + str);
            }
            String str2 = packageStateForInstalledAndFiltered.getInstallSource().mUpdateOwnerPackageName;
            if (str2 == null) {
                packageStateInternal = null;
            } else {
                packageStateInternal = computerSnapshotComputer.getPackageStateInternal(str2);
            }
            if (packageStateInternal == null) {
                return;
            }
            int appId = UserHandle.getAppId(callingUid);
            int appId2 = packageStateInternal.getAppId();
            if (appId == 1000 || appId == 2000 || appId == appId2) {
                PackageManagerService.this.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda22
                    @Override // java.util.function.Consumer
                    public final void accept(Object obj) {
                        ((PackageStateWrite) obj).setUpdateOwner(null);
                    }
                });
                PackageManagerService.this.scheduleWriteSettings();
                return;
            }
            throw new SecurityException("Caller is not the current update owner.");
        }

        public boolean setInstantAppCookie(String str, byte[] bArr, int i) {
            PackageStateInternal packageStateInternal;
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(Binder.getCallingUid(), i, true, true, "setInstantAppCookie");
            if (!computerSnapshotComputer.isCallerSameApp(str, Binder.getCallingUid()) || (packageStateInternal = computerSnapshotComputer.getPackageStateInternal(str)) == null || packageStateInternal.getPkg() == null) {
                return false;
            }
            return PackageManagerService.this.mInstantAppRegistry.setInstantAppCookie(packageStateInternal.getPkg(), bArr, PackageManagerService.this.mContext.getPackageManager().getInstantAppCookieMaxBytes(), i);
        }

        public void setKeepUninstalledPackages(List<String> list) {
            PackageManagerService.this.mContext.enforceCallingPermission("android.permission.KEEP_UNINSTALLED_PACKAGES", "setKeepUninstalledPackages requires KEEP_UNINSTALLED_PACKAGES permission");
            Objects.requireNonNull(list);
            PackageManagerService.this.setKeepUninstalledPackagesInternal(snapshot(), list);
        }

        public void setMimeGroup(final String str, final String str2, List<String> list) {
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            PackageManagerService.this.enforceOwnerRights(computerSnapshotComputer, str, Binder.getCallingUid());
            List listEmptyIfNull = CollectionUtils.emptyIfNull(list);
            for (int i = 0; i < listEmptyIfNull.size(); i++) {
                if (((String) listEmptyIfNull.get(i)).length() > 255) {
                    throw new IllegalArgumentException("MIME type length exceeds 255 characters");
                }
            }
            final PackageStateInternal packageStateInternal = computerSnapshotComputer.getPackageStateInternal(str);
            Set<String> set = packageStateInternal.getMimeGroups().get(str2);
            if (set == null) {
                throw new IllegalArgumentException("Unknown MIME group " + str2 + " for package " + str);
            }
            if (set.size() == listEmptyIfNull.size() && set.containsAll(listEmptyIfNull)) {
                return;
            }
            if (listEmptyIfNull.size() > 500) {
                throw new IllegalStateException("Max limit on MIME types for MIME group " + str2 + " exceeded for package " + str);
            }
            final ArraySet arraySet = new ArraySet(listEmptyIfNull);
            PackageManagerService.this.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda15
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    ((PackageStateWrite) obj).setMimeGroup(str2, arraySet);
                }
            });
            if (PackageManagerService.this.mComponentResolver.updateMimeGroup(PackageManagerService.this.snapshotComputer(), str, str2)) {
                Binder.withCleanCallingIdentity(new FunctionalUtils.ThrowingRunnable() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda16
                    public final void runOrThrow() throws Exception {
                        this.f$0.lambda$setMimeGroup$17(str, packageStateInternal);
                    }
                });
            }
            PackageManagerService.this.scheduleWriteSettings();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$setMimeGroup$17(String str, PackageStateInternal packageStateInternal) throws Exception {
            PackageManagerService.this.mPreferredActivityHelper.clearPackagePreferredActivities(str, -1);
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            ArrayList<String> arrayList = new ArrayList<>(Collections.singletonList(str));
            int appId = packageStateInternal.getAppId();
            int[] iArrResolveUserIds = PackageManagerService.this.resolveUserIds(-1);
            for (int i = 0; i < iArrResolveUserIds.length; i++) {
                PackageUserStateInternal packageUserStateInternal = packageStateInternal.getUserStates().get(iArrResolveUserIds[i]);
                if (packageUserStateInternal != null && packageUserStateInternal.isInstalled()) {
                    PackageManagerService.this.mBroadcastHelper.sendPackageChangedBroadcast(computerSnapshotComputer, str, true, arrayList, UserHandle.getUid(iArrResolveUserIds[i], appId), "The mimeGroup is changed");
                }
            }
        }

        public void setPackageStoppedState(String str, boolean z, int i) {
            PackageManagerService.this.setPackageStoppedState(PackageManagerService.this.snapshotComputer(), str, z, i);
        }

        public String[] setPackagesSuspendedAsUser(String[] strArr, boolean z, PersistableBundle persistableBundle, PersistableBundle persistableBundle2, SuspendDialogInfo suspendDialogInfo, int i, String str, int i2, int i3) {
            UserPackage userPackageOf;
            int callingUid = Binder.getCallingUid();
            boolean z2 = (i & 1) != 0 && Flags.quarantinedEnabled();
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            if (android.app.admin.flags.Flags.crossUserSuspensionEnabledRo()) {
                userPackageOf = UserPackage.of(i2, str);
            } else {
                userPackageOf = UserPackage.of(i3, str);
            }
            PackageManagerService.this.enforceCanSetPackagesSuspendedAsUser(computerSnapshotComputer, z2, userPackageOf, callingUid, i3, "setPackagesSuspendedAsUser");
            return PackageManagerService.this.mSuspendPackageHelper.setPackagesSuspended(computerSnapshotComputer, strArr, z, persistableBundle, persistableBundle2, suspendDialogInfo, userPackageOf, i3, callingUid, z2);
        }

        public boolean setRequiredForSystemUser(String str, final boolean z) {
            PackageManagerServiceUtils.enforceSystemOrRoot("setRequiredForSystemUser can only be run by the system or root");
            if (!PackageManagerService.this.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda14
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    ((PackageStateWrite) obj).setRequiredForSystemUser(z);
                }
            }).isCommitted()) {
                return false;
            }
            PackageManagerService.this.scheduleWriteSettings();
            return true;
        }

        @EnforcePermission("android.permission.INSTALL_PACKAGES")
        public void setUserMinAspectRatio(@NonNull String str, final int i, final int i2) {
            setUserMinAspectRatio_enforcePermission();
            int callingUid = Binder.getCallingUid();
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, i, false, false, "setUserMinAspectRatio");
            PackageManagerService.this.enforceOwnerRights(computerSnapshotComputer, str, callingUid);
            PackageStateInternal packageStateForInstalledAndFiltered = computerSnapshotComputer.getPackageStateForInstalledAndFiltered(str, callingUid, i);
            if (packageStateForInstalledAndFiltered == null || packageStateForInstalledAndFiltered.getUserStateOrDefault(i).getMinAspectRatio() == i2) {
                return;
            }
            PackageManagerService.this.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda5
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    PackageManagerService.IPackageManagerImpl.lambda$setUserMinAspectRatio$19(i, i2, (PackageStateWrite) obj);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ void lambda$setUserMinAspectRatio$19(int i, int i2, PackageStateWrite packageStateWrite) {
            packageStateWrite.userState(i).setMinAspectRatio(i2);
        }

        public void setRuntimePermissionsVersion(int i, int i2) {
            Preconditions.checkArgumentNonnegative(i);
            Preconditions.checkArgumentNonnegative(i2);
            PackageManagerService.this.enforceAdjustRuntimePermissionsPolicyOrUpgradeRuntimePermissions("setRuntimePermissionVersion");
            PackageManagerService.this.mSettings.setDefaultRuntimePermissionsVersion(i, i2);
        }

        public void setSplashScreenTheme(@NonNull String str, @Nullable final String str2, final int i) {
            int callingUid = Binder.getCallingUid();
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            computerSnapshotComputer.enforceCrossUserPermission(callingUid, i, false, false, "setSplashScreenTheme");
            PackageManagerService.this.enforceOwnerRights(computerSnapshotComputer, str, callingUid);
            if (computerSnapshotComputer.getPackageStateForInstalledAndFiltered(str, callingUid, i) == null) {
                return;
            }
            PackageManagerService.this.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda9
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    PackageManagerService.IPackageManagerImpl.lambda$setSplashScreenTheme$20(i, str2, (PackageStateWrite) obj);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ void lambda$setSplashScreenTheme$20(int i, String str, PackageStateWrite packageStateWrite) {
            packageStateWrite.userState(i).setSplashScreenTheme(str);
        }

        @EnforcePermission("android.permission.INSTALL_PACKAGES")
        public void setUpdateAvailable(String str, final boolean z) {
            setUpdateAvailable_enforcePermission();
            PackageManagerService.this.commitPackageStateMutation(null, str, new Consumer() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda0
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    ((PackageStateWrite) obj).setUpdateAvailable(z);
                }
            });
        }

        @EnforcePermission("android.permission.MOUNT_UNMOUNT_FILESYSTEMS")
        public void unregisterMoveCallback(IPackageMoveObserver iPackageMoveObserver) {
            unregisterMoveCallback_enforcePermission();
            PackageManagerService.this.mMoveCallbacks.unregister(iPackageMoveObserver);
        }

        public void verifyPendingInstall(final int i, final int i2) throws RemoteException {
            if (i >= 0) {
                PackageManagerService.this.mContext.enforceCallingOrSelfPermission("android.permission.PACKAGE_VERIFICATION_AGENT", "Only package verification agents can verify applications");
            }
            final int callingUid = Binder.getCallingUid();
            PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$IPackageManagerImpl$$ExternalSyntheticLambda7
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$verifyPendingInstall$22(i, callingUid, i2);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$verifyPendingInstall$22(int i, int i2, int i3) {
            if (i < 0) {
                i = -i;
            }
            PackageVerificationState packageVerificationState = PackageManagerService.this.mPendingVerification.get(i);
            if (packageVerificationState == null) {
                return;
            }
            if (!packageVerificationState.checkRequiredVerifierUid(i2) && !packageVerificationState.checkSufficientVerifierUid(i2)) {
                return;
            }
            Message messageObtainMessage = PackageManagerService.this.mHandler.obtainMessage(15);
            PackageVerificationResponse packageVerificationResponse = new PackageVerificationResponse(i3, i2);
            messageObtainMessage.arg1 = i;
            messageObtainMessage.obj = packageVerificationResponse;
            PackageManagerService.this.mHandler.sendMessage(messageObtainMessage);
        }

        public void registerPackageMonitorCallback(@NonNull IRemoteCallback iRemoteCallback, int i) {
            int callingUid = Binder.getCallingUid();
            PackageManagerService.this.mPackageMonitorCallbackHelper.registerPackageMonitorCallback(iRemoteCallback, ActivityManager.handleIncomingUser(Binder.getCallingPid(), callingUid, i, true, true, "registerPackageMonitorCallback", PackageManagerService.this.mContext.getPackageName()), callingUid);
        }

        public void unregisterPackageMonitorCallback(@NonNull IRemoteCallback iRemoteCallback) {
            PackageManagerService.this.mPackageMonitorCallbackHelper.unregisterPackageMonitorCallback(iRemoteCallback);
        }

        public void requestPackageChecksums(@NonNull String str, boolean z, int i, int i2, @Nullable List list, @NonNull IOnChecksumsReadyListener iOnChecksumsReadyListener, int i3) {
            PackageManagerService.this.requestChecksumsInternal(PackageManagerService.this.snapshotComputer(), str, z, i, i2, list, iOnChecksumsReadyListener, i3, PackageManagerService.this.mInjector.getBackgroundExecutor(), PackageManagerService.this.mInjector.getBackgroundHandler());
        }

        public void notifyPackagesReplacedReceived(String[] strArr) {
            ArraySet<String> notifyPackagesForReplacedReceived = PackageManagerService.this.snapshotComputer().getNotifyPackagesForReplacedReceived(strArr);
            for (int i = 0; i < notifyPackagesForReplacedReceived.size(); i++) {
                PackageManagerService.this.notifyInstallObserver(notifyPackagesForReplacedReceived.valueAt(i), false);
            }
        }

        public ArchivedPackageParcel getArchivedPackage(@NonNull String str, int i) {
            return PackageManagerService.this.getArchivedPackageInternal(str, i);
        }

        public Bitmap getArchivedAppIcon(@NonNull String str, @NonNull UserHandle userHandle, @NonNull String str2) {
            return PackageManagerService.this.mInstallerService.mPackageArchiver.getArchivedAppIcon(str, userHandle, str2);
        }

        public boolean isAppArchivable(@NonNull String str, @NonNull UserHandle userHandle) {
            return PackageManagerService.this.mInstallerService.mPackageArchiver.isAppArchivable(str, userHandle);
        }

        public boolean waitForHandler(long j, boolean z) {
            CountDownLatch countDownLatch = new CountDownLatch(1);
            if (z) {
                Handler handler = PackageManagerService.this.mBackgroundHandler;
                Objects.requireNonNull(countDownLatch);
                handler.post(new SettingsStore$$ExternalSyntheticLambda0(countDownLatch));
            } else {
                Handler handler2 = PackageManagerService.this.mHandler;
                Objects.requireNonNull(countDownLatch);
                handler2.post(new SettingsStore$$ExternalSyntheticLambda0(countDownLatch));
            }
            long jCurrentTimeMillis = System.currentTimeMillis() + j;
            while (countDownLatch.getCount() > 0) {
                try {
                    long jCurrentTimeMillis2 = jCurrentTimeMillis - System.currentTimeMillis();
                    if (jCurrentTimeMillis2 <= 0) {
                        return false;
                    }
                    return countDownLatch.await(jCurrentTimeMillis2, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                }
            }
            return true;
        }

        @Nullable
        public ComponentName getDomainVerificationAgent(int i) {
            int callingUid = Binder.getCallingUid();
            if (!PackageManagerServiceUtils.isRootOrShell(callingUid)) {
                throw new SecurityException("Not allowed to query domain verification agent");
            }
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            ComponentName componentName = PackageManagerService.this.mDomainVerificationManager.getProxy().getComponentName();
            PackageStateInternal packageStateForInstalledAndFiltered = computerSnapshotComputer.getPackageStateForInstalledAndFiltered(componentName.getPackageName(), callingUid, i);
            if (packageStateForInstalledAndFiltered == null) {
                return null;
            }
            WatchedArraySet<String> disabledComponentsNoCopy = packageStateForInstalledAndFiltered.getUserStateOrDefault(i).getDisabledComponentsNoCopy();
            if (disabledComponentsNoCopy != null && disabledComponentsNoCopy.contains(componentName.getClassName())) {
                return null;
            }
            return componentName;
        }

        public boolean onTransact(int i, Parcel parcel, Parcel parcel2, int i2) throws RemoteException {
            try {
                return super.onTransact(i, parcel, parcel2, i2);
            } catch (RuntimeException e) {
                if (!(e instanceof SecurityException) && !(e instanceof IllegalArgumentException) && !(e instanceof ParcelableException)) {
                    Slog.wtf(PackageManagerService.TAG, "Package Manager Unexpected Exception", e);
                }
                throw e;
            }
        }

        /* JADX WARN: Multi-variable type inference failed */
        public void onShellCommand(FileDescriptor fileDescriptor, FileDescriptor fileDescriptor2, FileDescriptor fileDescriptor3, String[] strArr, ShellCallback shellCallback, ResultReceiver resultReceiver) {
            new PackageManagerShellCommand(this, PackageManagerService.this.mContext, PackageManagerService.this.mDomainVerificationManager.getShell()).exec(this, fileDescriptor, fileDescriptor2, fileDescriptor3, strArr, shellCallback, resultReceiver);
        }

        protected void dump(FileDescriptor fileDescriptor, PrintWriter printWriter, String[] strArr) {
            ArraySet arraySet;
            if (DumpUtils.checkDumpAndUsageStatsPermission(PackageManagerService.this.mContext, PackageManagerService.TAG, printWriter)) {
                Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
                KnownPackages knownPackages = new KnownPackages(PackageManagerService.this.mDefaultAppProvider, PackageManagerService.this.mRequiredInstallerPackage, PackageManagerService.this.mRequiredUninstallerPackage, PackageManagerService.this.mSetupWizardPackage, PackageManagerService.this.mRequiredVerifierPackages, PackageManagerService.this.mDefaultTextClassifierPackage, PackageManagerService.this.mSystemTextClassifierPackageName, PackageManagerService.this.mRequiredPermissionControllerPackage, PackageManagerService.this.mConfiguratorPackage, PackageManagerService.this.mIncidentReportApproverPackage, PackageManagerService.this.mAmbientContextDetectionPackage, PackageManagerService.this.mWearableSensingPackage, PackageManagerService.this.mAppPredictionServicePackage, PackageManagerService.COMPANION_PACKAGE_NAME, PackageManagerService.this.mRetailDemoPackage, PackageManagerService.this.mOverlayConfigSignaturePackage, PackageManagerService.this.mRecentsPackage);
                ArrayMap arrayMap = new ArrayMap(PackageManagerService.this.mAvailableFeatures);
                synchronized (PackageManagerService.this.mProtectedBroadcasts) {
                    arraySet = new ArraySet((ArraySet) PackageManagerService.this.mProtectedBroadcasts);
                }
                new DumpHelper(PackageManagerService.this.mPermissionManager, PackageManagerService.this.mStorageEventHelper, PackageManagerService.this.mDomainVerificationManager, PackageManagerService.this.mInstallerService, PackageManagerService.this.mRequiredVerifierPackages, knownPackages, PackageManagerService.this.mChangedPackagesTracker, arrayMap, arraySet, PackageManagerService.this.getPerUidReadTimeouts(computerSnapshotComputer), PackageManagerService.this.mSnapshotStatistics).doDump(computerSnapshotComputer, fileDescriptor, printWriter, strArr);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    class PackageManagerInternalImpl extends PackageManagerInternalBase {
        public PackageManagerInternalImpl() {
            super(PackageManagerService.this);
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected Context getContext() {
            return PackageManagerService.this.mContext;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected PermissionManagerServiceInternal getPermissionManager() {
            return PackageManagerService.this.mPermissionManager;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected AppDataHelper getAppDataHelper() {
            return PackageManagerService.this.mAppDataHelper;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected PackageObserverHelper getPackageObserverHelper() {
            return PackageManagerService.this.mPackageObserverHelper;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected ResolveIntentHelper getResolveIntentHelper() {
            return PackageManagerService.this.mResolveIntentHelper;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected SuspendPackageHelper getSuspendPackageHelper() {
            return PackageManagerService.this.mSuspendPackageHelper;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected DistractingPackageHelper getDistractingPackageHelper() {
            return PackageManagerService.this.mDistractingPackageHelper;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected ProtectedPackages getProtectedPackages() {
            return PackageManagerService.this.mProtectedPackages;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected UserNeedsBadgingCache getUserNeedsBadging() {
            return PackageManagerService.this.mUserNeedsBadging;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected InstantAppRegistry getInstantAppRegistry() {
            return PackageManagerService.this.mInstantAppRegistry;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected ApexManager getApexManager() {
            return PackageManagerService.this.mApexManager;
        }

        @Override // com.android.server.pm.PackageManagerInternalBase
        @NonNull
        protected DexManager getDexManager() {
            return PackageManagerService.this.mDexManager;
        }

        @Override // android.content.pm.PackageManagerInternal
        @NonNull
        public DynamicCodeLogger getDynamicCodeLogger() {
            return PackageManagerService.this.mDynamicCodeLogger;
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean isPlatformSigned(String str) {
            PackageStateInternal packageStateInternal = snapshot().getPackageStateInternal(str);
            if (packageStateInternal == null) {
                return false;
            }
            SigningDetails signingDetails = packageStateInternal.getSigningDetails();
            return signingDetails.hasAncestorOrSelf(PackageManagerService.this.mPlatformPackage.getSigningDetails()) || PackageManagerService.this.mPlatformPackage.getSigningDetails().checkCapability(signingDetails, 4);
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean isDataRestoreSafe(byte[] bArr, String str) {
            SigningDetails signingDetails = snapshot().getSigningDetails(str);
            if (signingDetails == null) {
                return false;
            }
            return signingDetails.hasSha256Certificate(bArr, 1);
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean isDataRestoreSafe(Signature signature, String str) {
            SigningDetails signingDetails = snapshot().getSigningDetails(str);
            if (signingDetails == null) {
                return false;
            }
            return signingDetails.hasCertificate(signature, 1);
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean hasSignatureCapability(int i, int i2, @SigningDetails.CertCapabilities int i3) {
            Computer computerSnapshot = snapshot();
            SigningDetails signingDetails = computerSnapshot.getSigningDetails(i);
            SigningDetails signingDetails2 = computerSnapshot.getSigningDetails(i2);
            return signingDetails.checkCapability(signingDetails2, i3) || signingDetails2.hasAncestorOrSelf(signingDetails);
        }

        @Override // android.content.pm.PackageManagerInternal
        public PackageList getPackageList(@Nullable PackageManagerInternal.PackageListObserver packageListObserver) {
            final ArrayList arrayList = new ArrayList();
            PackageManagerService.this.forEachPackageState(snapshot(), new Consumer() { // from class: com.android.server.pm.PackageManagerService$PackageManagerInternalImpl$$ExternalSyntheticLambda4
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    PackageManagerService.PackageManagerInternalImpl.lambda$getPackageList$0(arrayList, (PackageStateInternal) obj);
                }
            });
            PackageList packageList = new PackageList(arrayList, packageListObserver);
            if (packageListObserver != null) {
                PackageManagerService.this.mPackageObserverHelper.addObserver(packageList);
            }
            return packageList;
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ void lambda$getPackageList$0(ArrayList arrayList, PackageStateInternal packageStateInternal) {
            AndroidPackageInternal pkg = packageStateInternal.getPkg();
            if (pkg != null) {
                arrayList.add(pkg.getPackageName());
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        @Nullable
        public String getDisabledSystemPackageName(@NonNull String str) {
            PackageStateInternal disabledSystemPackage = snapshot().getDisabledSystemPackage(str);
            AndroidPackage pkg = disabledSystemPackage == null ? null : disabledSystemPackage.getPkg();
            if (pkg == null) {
                return null;
            }
            return pkg.getPackageName();
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean isResolveActivityComponent(ComponentInfo componentInfo) {
            return PackageManagerService.this.mResolveActivity.packageName.equals(componentInfo.packageName) && PackageManagerService.this.mResolveActivity.name.equals(componentInfo.name);
        }

        @Override // android.content.pm.PackageManagerInternal
        public long getCeDataInode(String str, int i) {
            PackageStateInternal packageStateInternal = snapshot().getPackageStateInternal(str);
            if (packageStateInternal == null) {
                return 0L;
            }
            return packageStateInternal.getUserStateOrDefault(i).getCeDataInode();
        }

        @Override // android.content.pm.PackageManagerInternal
        public void removeAllNonSystemPackageSuspensions(int i) {
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            PackageManagerService.this.mSuspendPackageHelper.removeSuspensionsBySuspendingPackage(computerSnapshotComputer, computerSnapshotComputer.getAllAvailablePackageNames(), new Predicate() { // from class: com.android.server.pm.PackageManagerService$PackageManagerInternalImpl$$ExternalSyntheticLambda0
                @Override // java.util.function.Predicate
                public final boolean test(Object obj) {
                    return PackageManagerService.PackageManagerInternalImpl.lambda$removeAllNonSystemPackageSuspensions$1((UserPackage) obj);
                }
            }, i);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ boolean lambda$removeAllNonSystemPackageSuspensions$1(UserPackage userPackage) {
            return !PackageManagerService.PLATFORM_PACKAGE_NAME.equals(userPackage.packageName);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void flushPackageRestrictions(int i) {
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    PackageManagerService.this.flushPackageRestrictionsAsUserInternalLocked(i);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        public String[] setPackagesSuspendedByAdmin(int i, @NonNull String[] strArr, boolean z) {
            return PackageManagerService.this.mSuspendPackageHelper.setPackagesSuspended(PackageManagerService.this.snapshotComputer(), strArr, z, null, null, null, UserPackage.of(android.app.admin.flags.Flags.crossUserSuspensionEnabledRo() ? 0 : i, PackageManagerService.PLATFORM_PACKAGE_NAME), i, 1000, false);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void setDeviceAndProfileOwnerPackages(int i, String str, SparseArray<String> sparseArray) {
            PackageManagerService.this.mProtectedPackages.setDeviceAndProfileOwnerPackages(i, str, sparseArray);
            ArraySet arraySet = new ArraySet();
            if (str != null) {
                arraySet.add(Integer.valueOf(i));
            }
            int size = sparseArray.size();
            for (int i2 = 0; i2 < size; i2++) {
                if (sparseArray.valueAt(i2) != null) {
                    removeAllNonSystemPackageSuspensions(sparseArray.keyAt(i2));
                }
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        public void setExternalSourcesPolicy(PackageManagerInternal.ExternalSourcesPolicy externalSourcesPolicy) {
            if (externalSourcesPolicy != null) {
                PackageManagerService.this.mExternalSourcesPolicy = externalSourcesPolicy;
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean isPackagePersistent(String str) {
            AndroidPackageInternal pkg;
            PackageStateInternal packageStateInternal = snapshot().getPackageStateInternal(str);
            return packageStateInternal != null && (pkg = packageStateInternal.getPkg()) != null && packageStateInternal.isSystem() && pkg.isPersistent();
        }

        @Override // android.content.pm.PackageManagerInternal
        public List<PackageInfo> getOverlayPackages(int i) {
            PackageInfo packageInfoGeneratePackageInfo;
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            ArrayList arrayList = new ArrayList();
            ArrayMap<String, ? extends PackageStateInternal> packageStates = computerSnapshotComputer.getPackageStates();
            for (int i2 = 0; i2 < packageStates.size(); i2++) {
                PackageStateInternal packageStateInternalValueAt = packageStates.valueAt(i2);
                AndroidPackageInternal pkg = packageStateInternalValueAt.getPkg();
                if (pkg != null && pkg.getOverlayTarget() != null && (packageInfoGeneratePackageInfo = computerSnapshotComputer.generatePackageInfo(packageStateInternalValueAt, 0L, i)) != null) {
                    arrayList.add(packageInfoGeneratePackageInfo);
                }
            }
            return arrayList;
        }

        @Override // android.content.pm.PackageManagerInternal
        public List<String> getTargetPackageNames(int i) {
            final ArrayList arrayList = new ArrayList();
            PackageManagerService.this.forEachPackageState(snapshot(), new Consumer() { // from class: com.android.server.pm.PackageManagerService$PackageManagerInternalImpl$$ExternalSyntheticLambda3
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    PackageManagerService.PackageManagerInternalImpl.lambda$getTargetPackageNames$2(arrayList, (PackageStateInternal) obj);
                }
            });
            return arrayList;
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static /* synthetic */ void lambda$getTargetPackageNames$2(List list, PackageStateInternal packageStateInternal) {
            AndroidPackageInternal pkg = packageStateInternal.getPkg();
            if (pkg != null && !pkg.isResourceOverlay()) {
                list.add(pkg.getPackageName());
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        public void setEnabledOverlayPackages(int i, @NonNull ArrayMap<String, OverlayPaths> arrayMap, @NonNull Set<String> set, @NonNull Set<String> set2) {
            PackageManagerService.this.setEnabledOverlayPackages(i, arrayMap, set, set2);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void addIsolatedUid(int i, int i2) {
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    PackageManagerService.this.mIsolatedOwners.put(i, i2);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        public void removeIsolatedUid(int i) {
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    PackageManagerService.this.mIsolatedOwners.delete(i);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        public void notifyPackageUse(String str, int i) {
            PackageManagerService.this.notifyPackageUseInternal(str, i);
        }

        @Override // android.content.pm.PackageManagerInternal
        @Nullable
        public String removeLegacyDefaultBrowserPackageName(int i) {
            String strRemovePendingDefaultBrowserLPw;
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    strRemovePendingDefaultBrowserLPw = PackageManagerService.this.mSettings.removePendingDefaultBrowserLPw(i);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
            return strRemovePendingDefaultBrowserLPw;
        }

        @Override // android.content.pm.PackageManagerInternal
        public void uninstallApex(String str, long j, int i, IntentSender intentSender, int i2) {
            if (!PackageManagerServiceUtils.isRootOrShell(Binder.getCallingUid())) {
                throw new SecurityException("Not allowed to uninstall apexes");
            }
            PackageInstallerService.PackageDeleteObserverAdapter packageDeleteObserverAdapter = new PackageInstallerService.PackageDeleteObserverAdapter(PackageManagerService.this.mContext, intentSender, str, false, i);
            if ((i2 & 2) == 0) {
                packageDeleteObserverAdapter.onPackageDeleted(str, -5, "Can't uninstall an apex for a single user");
                return;
            }
            ApexManager apexManager = PackageManagerService.this.mApexManager;
            PackageInfo packageInfo = snapshot().getPackageInfo(str, 1073741824L, 0);
            if (packageInfo == null) {
                packageDeleteObserverAdapter.onPackageDeleted(str, -5, str + " is not an apex package");
                return;
            }
            if (j != -1 && packageInfo.getLongVersionCode() != j) {
                packageDeleteObserverAdapter.onPackageDeleted(str, -5, "Active version " + packageInfo.getLongVersionCode() + " is not equal to " + j + "]");
                return;
            }
            if (!apexManager.uninstallApex(packageInfo.applicationInfo.sourceDir)) {
                packageDeleteObserverAdapter.onPackageDeleted(str, -5, "Failed to uninstall apex " + str);
                return;
            }
            packageDeleteObserverAdapter.onPackageDeleted(str, 1, null);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void updateRuntimePermissionsFingerprint(int i) {
            PackageManagerService.this.mSettings.updateRuntimePermissionsFingerprint(i);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void migrateLegacyObbData() {
            try {
                PackageManagerService.this.mInstaller.migrateLegacyObbData();
            } catch (Exception e) {
                Slog.wtf(PackageManagerService.TAG, e);
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        public void writeSettings(boolean z) {
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    if (z) {
                        PackageManagerService.this.scheduleWriteSettings();
                    } else {
                        PackageManagerService.this.writeSettingsLPrTEMP();
                    }
                } catch (Throwable th) {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                    throw th;
                }
            }
            PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
        }

        @Override // android.content.pm.PackageManagerInternal
        public void writePermissionSettings(int[] iArr, boolean z) {
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    for (int i : iArr) {
                        PackageManagerService.this.mSettings.writePermissionStateForUserLPr(i, !z);
                    }
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        public LegacyPermissionSettings getLegacyPermissions() {
            LegacyPermissionSettings legacyPermissionSettings;
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    legacyPermissionSettings = PackageManagerService.this.mSettings.mPermissions;
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
            return legacyPermissionSettings;
        }

        @Override // android.content.pm.PackageManagerInternal
        public RuntimePermissionsState getLegacyPermissionsState(int i) {
            RuntimePermissionsState legacyPermissionsState;
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    legacyPermissionsState = PackageManagerService.this.mSettings.getLegacyPermissionsState(i);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
            return legacyPermissionsState;
        }

        @Override // android.content.pm.PackageManagerInternal
        public int getLegacyPermissionsVersion(int i) {
            int defaultRuntimePermissionsVersion;
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    defaultRuntimePermissionsVersion = PackageManagerService.this.mSettings.getDefaultRuntimePermissionsVersion(i);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
            return defaultRuntimePermissionsVersion;
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean isPermissionUpgradeNeeded(int i) {
            return PackageManagerService.this.mSettings.isPermissionUpgradeNeeded(i);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void setIntegrityVerificationResult(int i, int i2) {
            Message messageObtainMessage = PackageManagerService.this.mHandler.obtainMessage(25);
            messageObtainMessage.arg1 = i;
            messageObtainMessage.obj = Integer.valueOf(i2);
            PackageManagerService.this.mHandler.sendMessage(messageObtainMessage);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void setVisibilityLogging(String str, boolean z) {
            PackageManagerServiceUtils.enforceSystemOrRootOrShell("Only the system or shell can set visibility logging.");
            PackageStateInternal packageStateInternal = snapshot().getPackageStateInternal(str);
            if (packageStateInternal == null) {
                throw new IllegalStateException("No package found for " + str);
            }
            PackageManagerService.this.mAppsFilter.getFeatureConfig().enableLogging(packageStateInternal.getAppId(), z);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void clearBlockUninstallForUser(int i) {
            PackageManagerTracedLock packageManagerTracedLock = PackageManagerService.this.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    PackageManagerService.this.mSettings.clearBlockUninstallLPw(i);
                    PackageManagerService.this.mSettings.writePackageRestrictionsLPr(i);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean registerInstalledLoadingProgressCallback(String str, PackageManagerInternal.InstalledLoadingProgressCallback installedLoadingProgressCallback, int i) {
            PackageStateInternal packageStateForInstalledAndFiltered = PackageManagerService.this.snapshotComputer().getPackageStateForInstalledAndFiltered(str, Binder.getCallingUid(), i);
            if (packageStateForInstalledAndFiltered == null) {
                return false;
            }
            if (!packageStateForInstalledAndFiltered.isLoading()) {
                Slog.w(PackageManagerService.TAG, "Failed registering loading progress callback. Package is fully loaded.");
                return false;
            }
            if (PackageManagerService.this.mIncrementalManager == null) {
                Slog.w(PackageManagerService.TAG, "Failed registering loading progress callback. Incremental is not enabled");
                return false;
            }
            return PackageManagerService.this.mIncrementalManager.registerLoadingProgressCallback(packageStateForInstalledAndFiltered.getPathString(), installedLoadingProgressCallback.getBinder());
        }

        @Override // android.content.pm.PackageManagerInternal
        public IncrementalStatesInfo getIncrementalStatesInfo(@NonNull String str, int i, int i2) {
            PackageStateInternal packageStateForInstalledAndFiltered = PackageManagerService.this.snapshotComputer().getPackageStateForInstalledAndFiltered(str, i, i2);
            if (packageStateForInstalledAndFiltered == null) {
                return null;
            }
            return new IncrementalStatesInfo(packageStateForInstalledAndFiltered.isLoading(), packageStateForInstalledAndFiltered.getLoadingProgress(), packageStateForInstalledAndFiltered.getLoadingCompletedTime());
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean isSameApp(@Nullable String str, int i, int i2) {
            return isSameApp(str, 0L, i, i2);
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean isSameApp(@Nullable String str, long j, int i, int i2) {
            if (str == null) {
                return false;
            }
            if (Process.isSdkSandboxUid(i)) {
                return str.equals(PackageManagerService.this.mRequiredSdkSandboxPackage);
            }
            return UserHandle.isSameApp(snapshot().getPackageUid(str, j, i2), i);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$onPackageProcessKilledForUninstall$3(String str) {
            PackageManagerService.this.notifyInstallObserver(str, true);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void onPackageProcessKilledForUninstall(final String str) {
            PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$PackageManagerInternalImpl$$ExternalSyntheticLambda1
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$onPackageProcessKilledForUninstall$3(str);
                }
            });
        }

        @Override // android.content.pm.PackageManagerInternal
        public int[] getDistractingPackageRestrictionsAsUser(@NonNull String[] strArr, int i) {
            int callingUid = Binder.getCallingUid();
            Computer computerSnapshotComputer = PackageManagerService.this.snapshotComputer();
            Objects.requireNonNull(strArr, "packageNames cannot be null");
            return PackageManagerService.this.mDistractingPackageHelper.getDistractingPackageRestrictionsAsUser(computerSnapshotComputer, strArr, i, callingUid);
        }

        @Override // android.content.pm.PackageManagerInternal
        public ParceledListSlice<PackageInstaller.SessionInfo> getHistoricalSessions(int i) {
            return PackageManagerService.this.mInstallerService.getHistoricalSessions(i);
        }

        @Override // android.content.pm.PackageManagerInternal
        public PackageArchiver getPackageArchiver() {
            return PackageManagerService.this.mInstallerService.mPackageArchiver;
        }

        @Override // android.content.pm.PackageManagerInternal
        public void sendPackageRestartedBroadcast(@NonNull final String str, int i, final int i2) {
            int userId = UserHandle.getUserId(i);
            final int[] iArrResolveUserIds = PackageManagerService.this.resolveUserIds(userId);
            final SparseArray<int[]> visibilityAllowLists = PackageManagerService.this.snapshotComputer().getVisibilityAllowLists(str, iArrResolveUserIds);
            final Bundle bundle = new Bundle();
            bundle.putInt("android.intent.extra.UID", i);
            bundle.putInt("android.intent.extra.user_handle", userId);
            if (Flags.stayStopped()) {
                bundle.putLong("android.intent.extra.TIME", SystemClock.elapsedRealtime());
                PackageManagerService.this.mHandler.post(new Runnable() { // from class: com.android.server.pm.PackageManagerService$PackageManagerInternalImpl$$ExternalSyntheticLambda2
                    @Override // java.lang.Runnable
                    public final void run() {
                        this.f$0.lambda$sendPackageRestartedBroadcast$4(str, bundle, i2, iArrResolveUserIds, visibilityAllowLists);
                    }
                });
            } else {
                PackageManagerService.this.mBroadcastHelper.sendPackageBroadcast("android.intent.action.PACKAGE_RESTARTED", str, bundle, i2, null, null, iArrResolveUserIds, null, visibilityAllowLists, null, null);
            }
            PackageManagerService.this.mPackageMonitorCallbackHelper.notifyPackageMonitor("android.intent.action.PACKAGE_RESTARTED", str, bundle, iArrResolveUserIds, null, visibilityAllowLists, PackageManagerService.this.mHandler, null);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$sendPackageRestartedBroadcast$4(String str, Bundle bundle, int i, int[] iArr, SparseArray sparseArray) {
            PackageManagerService.this.mBroadcastHelper.sendPackageBroadcast("android.intent.action.PACKAGE_RESTARTED", str, bundle, i, null, null, iArr, null, sparseArray, null, null);
        }

        @Override // android.content.pm.PackageManagerInternal
        public void sendPackageDataClearedBroadcast(@NonNull String str, int i, int i2, boolean z, boolean z2) {
            int[] visibilityAllowList = PackageManagerService.this.snapshotComputer().getVisibilityAllowList(str, i2);
            Intent intent = new Intent("android.intent.action.PACKAGE_DATA_CLEARED", Uri.fromParts("package", str, null));
            intent.addFlags(AudioFormat.HE_AAC_V1);
            intent.putExtra("android.intent.extra.UID", i);
            intent.putExtra("android.intent.extra.user_handle", i2);
            if (z) {
                intent.putExtra("android.intent.extra.IS_RESTORE", true);
            }
            if (z2) {
                intent.putExtra("android.intent.extra.PACKAGE_NAME", str);
            }
            PackageManagerService.this.mBroadcastHelper.sendPackageBroadcastWithIntent(intent, i2, z2, 0, visibilityAllowList, null, null, null);
            PackageManagerService.this.mPackageMonitorCallbackHelper.notifyPackageMonitorWithIntent(intent, i2, visibilityAllowList, PackageManagerService.this.mHandler);
        }

        @Override // android.content.pm.PackageManagerInternal
        public boolean isUpgradingFromLowerThan(int i) {
            return (PackageManagerService.this.mPriorSdkVersion != -1) && PackageManagerService.this.mPriorSdkVersion < i;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void setEnabledOverlayPackages(final int i, @NonNull final ArrayMap<String, OverlayPaths> arrayMap, @NonNull final Set<String> set, @NonNull Set<String> set2) {
        OverlayPaths overlayPaths;
        PackageStateInternal packageStateInternal;
        String str;
        int i2;
        List list;
        OverlayPaths overlayPaths2;
        PackageStateInternal packageStateInternal2;
        String str2;
        final ArrayMap arrayMap2 = new ArrayMap();
        final int size = arrayMap.size();
        PackageManagerTracedLock packageManagerTracedLock = this.mOverlayPathsLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                Computer computerSnapshotComputer = snapshotComputer();
                int i3 = 0;
                while (i3 < size) {
                    String strKeyAt = arrayMap.keyAt(i3);
                    OverlayPaths overlayPathsValueAt = arrayMap.valueAt(i3);
                    PackageStateInternal packageStateInternal3 = computerSnapshotComputer.getPackageStateInternal(strKeyAt);
                    AndroidPackage pkg = packageStateInternal3 == null ? null : packageStateInternal3.getPkg();
                    if (strKeyAt == null || pkg == null) {
                        Slog.e(TAG, "failed to find package " + strKeyAt);
                        set2.add(strKeyAt);
                    } else if (Objects.equals(packageStateInternal3.getUserStateOrDefault(i).getOverlayPaths(), overlayPathsValueAt)) {
                        i3 = i3;
                    } else {
                        if (pkg.getLibraryNames() == null) {
                            overlayPaths = overlayPathsValueAt;
                            packageStateInternal = packageStateInternal3;
                            str = strKeyAt;
                            i3 = i3;
                        } else {
                            List libraryNames = pkg.getLibraryNames();
                            int i4 = 0;
                            while (i4 < libraryNames.size()) {
                                String str3 = (String) libraryNames.get(i4);
                                int i5 = i3;
                                SharedLibraryInfo sharedLibraryInfo = computerSnapshotComputer.getSharedLibraryInfo(str3, -1L);
                                if (sharedLibraryInfo == null) {
                                    i2 = i4;
                                    list = libraryNames;
                                    overlayPaths2 = overlayPathsValueAt;
                                    packageStateInternal2 = packageStateInternal3;
                                    str2 = strKeyAt;
                                } else {
                                    i2 = i4;
                                    list = libraryNames;
                                    overlayPaths2 = overlayPathsValueAt;
                                    packageStateInternal2 = packageStateInternal3;
                                    String str4 = strKeyAt;
                                    List list2 = (List) computerSnapshotComputer.getPackagesUsingSharedLibrary(sharedLibraryInfo, 0L, 1000, i).first;
                                    if (list2 == null) {
                                        str2 = str4;
                                    } else {
                                        ArraySet arraySet = null;
                                        for (int i6 = 0; i6 < list2.size(); i6++) {
                                            VersionedPackage versionedPackage = (VersionedPackage) list2.get(i6);
                                            PackageStateInternal packageStateInternal4 = computerSnapshotComputer.getPackageStateInternal(versionedPackage.getPackageName());
                                            if (packageStateInternal4 != null && canSetOverlayPaths(packageStateInternal4.getUserStateOrDefault(i).getSharedLibraryOverlayPaths().get(str3), overlayPaths2)) {
                                                String packageName = versionedPackage.getPackageName();
                                                ArraySet arraySetAdd = ArrayUtils.add(arraySet, packageName);
                                                set.add(packageName);
                                                arraySet = arraySetAdd;
                                            }
                                        }
                                        if (arraySet == null) {
                                            str2 = str4;
                                        } else {
                                            str2 = str4;
                                            ArrayMap arrayMap3 = (ArrayMap) arrayMap2.get(str2);
                                            if (arrayMap3 == null) {
                                                arrayMap3 = new ArrayMap();
                                                arrayMap2.put(str2, arrayMap3);
                                            }
                                            arrayMap3.put(str3, arraySet);
                                        }
                                    }
                                }
                                strKeyAt = str2;
                                i4 = i2 + 1;
                                packageStateInternal3 = packageStateInternal2;
                                overlayPathsValueAt = overlayPaths2;
                                i3 = i5;
                                libraryNames = list;
                            }
                            overlayPaths = overlayPathsValueAt;
                            packageStateInternal = packageStateInternal3;
                            str = strKeyAt;
                            i3 = i3;
                        }
                        if (canSetOverlayPaths(packageStateInternal.getUserStateOrDefault(i).getOverlayPaths(), overlayPaths)) {
                            set.add(str);
                        }
                    }
                    i3++;
                }
                commitPackageStateMutation(null, new Consumer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda0
                    @Override // java.util.function.Consumer
                    public final void accept(Object obj) {
                        PackageManagerService.lambda$setEnabledOverlayPackages$57(size, arrayMap, set, i, arrayMap2, (PackageStateMutator) obj);
                    }
                });
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        resetPriorityAfterPackageManagerTracedLockedSection();
        if (i == 0) {
            for (int i7 = 0; i7 < size; i7++) {
                maybeUpdateSystemOverlays(arrayMap.keyAt(i7), arrayMap.valueAt(i7));
            }
        }
        invalidatePackageInfoCache();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$setEnabledOverlayPackages$57(int i, ArrayMap arrayMap, Set set, int i2, ArrayMap arrayMap2, PackageStateMutator packageStateMutator) {
        for (int i3 = 0; i3 < i; i3++) {
            String str = (String) arrayMap.keyAt(i3);
            OverlayPaths overlayPaths = (OverlayPaths) arrayMap.valueAt(i3);
            if (set.contains(str)) {
                packageStateMutator.forPackage(str).userState(i2).setOverlayPaths(overlayPaths);
                ArrayMap arrayMap3 = (ArrayMap) arrayMap2.get(str);
                if (arrayMap3 != null) {
                    for (int i4 = 0; i4 < arrayMap3.size(); i4++) {
                        String str2 = (String) arrayMap3.keyAt(i4);
                        ArraySet arraySet = (ArraySet) arrayMap3.valueAt(i4);
                        for (int i5 = 0; i5 < arraySet.size(); i5++) {
                            packageStateMutator.forPackage((String) arraySet.valueAt(i5)).userState(i2).setOverlayPathsForLibrary(str2, overlayPaths);
                        }
                    }
                }
            }
        }
    }

    private boolean canSetOverlayPaths(OverlayPaths overlayPaths, OverlayPaths overlayPaths2) {
        if (Objects.equals(overlayPaths, overlayPaths2)) {
            return false;
        }
        return ((overlayPaths == null && overlayPaths2.isEmpty()) || (overlayPaths2 == null && overlayPaths.isEmpty())) ? false : true;
    }

    private void maybeUpdateSystemOverlays(String str, OverlayPaths overlayPaths) {
        if (!this.mResolverReplaced) {
            if (str.equals(PLATFORM_PACKAGE_NAME)) {
                if (overlayPaths == null) {
                    this.mPlatformPackageOverlayPaths = null;
                    this.mPlatformPackageOverlayResourceDirs = null;
                } else {
                    this.mPlatformPackageOverlayPaths = (String[]) overlayPaths.getOverlayPaths().toArray(new String[0]);
                    this.mPlatformPackageOverlayResourceDirs = (String[]) overlayPaths.getResourceDirs().toArray(new String[0]);
                }
                applyUpdatedSystemOverlayPaths();
                return;
            }
            return;
        }
        if (str.equals(this.mResolveActivity.applicationInfo.packageName)) {
            if (overlayPaths == null) {
                this.mReplacedResolverPackageOverlayPaths = null;
                this.mReplacedResolverPackageOverlayResourceDirs = null;
            } else {
                this.mReplacedResolverPackageOverlayPaths = (String[]) overlayPaths.getOverlayPaths().toArray(new String[0]);
                this.mReplacedResolverPackageOverlayResourceDirs = (String[]) overlayPaths.getResourceDirs().toArray(new String[0]);
            }
            applyUpdatedSystemOverlayPaths();
        }
    }

    private void applyUpdatedSystemOverlayPaths() {
        if (this.mAndroidApplication == null) {
            Slog.i(TAG, "Skipped the AndroidApplication overlay paths update - no app yet");
        } else {
            this.mAndroidApplication.overlayPaths = this.mPlatformPackageOverlayPaths;
            this.mAndroidApplication.resourceDirs = this.mPlatformPackageOverlayResourceDirs;
        }
        if (this.mResolverReplaced) {
            this.mResolveActivity.applicationInfo.overlayPaths = this.mReplacedResolverPackageOverlayPaths;
            this.mResolveActivity.applicationInfo.resourceDirs = this.mReplacedResolverPackageOverlayResourceDirs;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void enforceAdjustRuntimePermissionsPolicyOrUpgradeRuntimePermissions(@NonNull String str) {
        if (this.mContext.checkCallingOrSelfPermission("android.permission.ADJUST_RUNTIME_PERMISSIONS_POLICY") != 0 && this.mContext.checkCallingOrSelfPermission("android.permission.UPGRADE_RUNTIME_PERMISSIONS") != 0) {
            throw new SecurityException(str + " requires android.permission.ADJUST_RUNTIME_PERMISSIONS_POLICY or android.permission.UPGRADE_RUNTIME_PERMISSIONS");
        }
    }

    @GuardedBy({"mLock"})
    @Nullable
    @Deprecated
    PackageSetting getPackageSettingForMutation(String str) {
        return this.mSettings.getPackageLPr(str);
    }

    @GuardedBy({"mLock"})
    @Nullable
    @Deprecated
    PackageSetting getDisabledPackageSettingForMutation(String str) {
        return this.mSettings.getDisabledSystemPkgLPr(str);
    }

    @Deprecated
    void forEachPackageSetting(Consumer<PackageSetting> consumer) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                int size = this.mSettings.getPackagesLocked().size();
                for (int i = 0; i < size; i++) {
                    consumer.accept(this.mSettings.getPackagesLocked().valueAt(i));
                }
            } finally {
                resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    void forEachPackageState(@NonNull Computer computer, Consumer<PackageStateInternal> consumer) {
        forEachPackageState(computer.getPackageStates(), consumer);
    }

    void forEachPackage(@NonNull Computer computer, Consumer<AndroidPackage> consumer) {
        ArrayMap<String, ? extends PackageStateInternal> packageStates = computer.getPackageStates();
        int size = packageStates.size();
        for (int i = 0; i < size; i++) {
            PackageStateInternal packageStateInternalValueAt = packageStates.valueAt(i);
            if (packageStateInternalValueAt.getPkg() != null) {
                consumer.accept(packageStateInternalValueAt.getPkg());
            }
        }
    }

    void forEachPackageInternal(@NonNull Computer computer, @NonNull Consumer<AndroidPackageInternal> consumer) {
        ArrayMap<String, ? extends PackageStateInternal> packageStates = computer.getPackageStates();
        int size = packageStates.size();
        for (int i = 0; i < size; i++) {
            PackageStateInternal packageStateInternalValueAt = packageStates.valueAt(i);
            if (packageStateInternalValueAt.getPkg() != null) {
                consumer.accept(packageStateInternalValueAt.getPkg());
            }
        }
    }

    private void forEachPackageState(@NonNull ArrayMap<String, ? extends PackageStateInternal> arrayMap, @NonNull Consumer<PackageStateInternal> consumer) {
        int size = arrayMap.size();
        for (int i = 0; i < size; i++) {
            consumer.accept(arrayMap.valueAt(i));
        }
    }

    void forEachInstalledPackage(@NonNull Computer computer, @NonNull final Consumer<AndroidPackage> consumer, final int i) {
        forEachPackageState(computer.getPackageStates(), new Consumer() { // from class: com.android.server.pm.PackageManagerService$$ExternalSyntheticLambda1
            @Override // java.util.function.Consumer
            public final void accept(Object obj) {
                PackageManagerService.lambda$forEachInstalledPackage$58(i, consumer, (PackageStateInternal) obj);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ void lambda$forEachInstalledPackage$58(int i, Consumer consumer, PackageStateInternal packageStateInternal) {
        if (packageStateInternal.getPkg() != null && packageStateInternal.getUserStateOrDefault(i).isInstalled()) {
            consumer.accept(packageStateInternal.getPkg());
        }
    }

    boolean isHistoricalPackageUsageAvailable() {
        return this.mPackageUsage.isHistoricalPackageUsageAvailable();
    }

    public CompilerStats.PackageStats getOrCreateCompilerPackageStats(AndroidPackage androidPackage) {
        return getOrCreateCompilerPackageStats(androidPackage.getPackageName());
    }

    public CompilerStats.PackageStats getOrCreateCompilerPackageStats(String str) {
        return this.mCompilerStats.getOrCreatePackageStats(str);
    }

    void grantImplicitAccess(@NonNull Computer computer, int i, Intent intent, int i2, int i3, boolean z, boolean z2) {
        boolean zGrantImplicitAccess;
        AndroidPackage androidPackage = computer.getPackage(i3);
        int uid = UserHandle.getUid(i, i2);
        if (androidPackage == null || computer.getPackage(uid) == null) {
            return;
        }
        if (computer.isInstantAppInternal(androidPackage.getPackageName(), i, i3)) {
            if (!z) {
                return;
            } else {
                zGrantImplicitAccess = this.mInstantAppRegistry.grantInstantAccess(i, intent, i2, UserHandle.getAppId(i3));
            }
        } else {
            zGrantImplicitAccess = this.mAppsFilter.grantImplicitAccess(uid, i3, z2);
        }
        if (zGrantImplicitAccess) {
            ApplicationPackageManager.invalidateGetPackagesForUidCache();
        }
    }

    boolean canHaveOatDir(@NonNull Computer computer, String str) {
        PackageStateInternal packageStateInternal = computer.getPackageStateInternal(str);
        if (packageStateInternal == null || packageStateInternal.getPkg() == null) {
            return false;
        }
        return AndroidPackageUtils.canHaveOatDir(packageStateInternal, packageStateInternal.getPkg());
    }

    long deleteOatArtifactsOfPackage(@NonNull Computer computer, String str) {
        PackageManagerServiceUtils.enforceSystemOrRootOrShell("Only the system or shell can delete oat artifacts");
        PackageManagerLocal.FilteredSnapshot filteredSnapshotWithFilteredSnapshot = PackageManagerServiceUtils.getPackageManagerLocal().withFilteredSnapshot();
        try {
            try {
                try {
                    long freedBytes = DexOptHelper.getArtManagerLocal().deleteDexoptArtifacts(filteredSnapshotWithFilteredSnapshot, str).getFreedBytes();
                    if (filteredSnapshotWithFilteredSnapshot != null) {
                        filteredSnapshotWithFilteredSnapshot.close();
                    }
                    return freedBytes;
                } catch (IllegalStateException e) {
                    Slog.wtfStack(TAG, e.toString());
                    if (filteredSnapshotWithFilteredSnapshot != null) {
                        filteredSnapshotWithFilteredSnapshot.close();
                    }
                    return -1L;
                }
            } catch (IllegalArgumentException e2) {
                Log.e(TAG, e2.toString());
                if (filteredSnapshotWithFilteredSnapshot != null) {
                    filteredSnapshotWithFilteredSnapshot.close();
                }
                return -1L;
            }
        } catch (Throwable th) {
            if (filteredSnapshotWithFilteredSnapshot != null) {
                try {
                    filteredSnapshotWithFilteredSnapshot.close();
                } catch (Throwable th2) {
                    th.addSuppressed(th2);
                }
            }
            throw th;
        }
    }

    List<String> getMimeGroupInternal(@NonNull Computer computer, String str, String str2) {
        PackageStateInternal packageStateInternal = computer.getPackageStateInternal(str);
        if (packageStateInternal == null) {
            return Collections.emptyList();
        }
        Map<String, Set<String>> mimeGroups = packageStateInternal.getMimeGroups();
        Set<String> set = mimeGroups != null ? mimeGroups.get(str2) : null;
        if (set == null) {
            throw new IllegalArgumentException("Unknown MIME group " + str2 + " for package " + str);
        }
        return new ArrayList(set);
    }

    void writeSettingsLPrTEMP(boolean z) throws Throwable {
        snapshotComputer(false);
        this.mPermissionManager.writeLegacyPermissionsTEMP(this.mSettings.mPermissions);
        this.mSettings.writeLPr(this.mLiveComputer, z);
    }

    void writeSettingsLPrTEMP() throws Throwable {
        writeSettingsLPrTEMP(false);
    }

    @Override // android.content.pm.TestUtilityService
    public void verifyHoldLockToken(IBinder iBinder) {
        if (!Build.IS_DEBUGGABLE) {
            throw new SecurityException("holdLock requires a debuggable build");
        }
        if (iBinder == null) {
            throw new SecurityException("null holdLockToken");
        }
        if (iBinder.queryLocalInterface("holdLock:" + Binder.getCallingUid()) != this) {
            throw new SecurityException("Invalid holdLock() token");
        }
    }

    static String getDefaultTimeouts() {
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return DeviceConfig.getString("package_manager_service", PROPERTY_INCFS_DEFAULT_TIMEOUTS, "");
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    static String getKnownDigestersList() {
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return DeviceConfig.getString("package_manager_service", PROPERTY_KNOWN_DIGESTERS_LIST, "");
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    static boolean isPreapprovalRequestAvailable() {
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            if (Resources.getSystem().getBoolean(R.bool.config_glanceableHubEnabled)) {
                return DeviceConfig.getBoolean("package_manager_service", PROPERTY_IS_PRE_APPROVAL_REQUEST_AVAILABLE, true);
            }
            return false;
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    static boolean isUpdateOwnershipEnforcementAvailable() {
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return DeviceConfig.getBoolean("package_manager_service", PROPERTY_IS_UPDATE_OWNERSHIP_ENFORCEMENT_AVAILABLE, true);
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    @NonNull
    public PerUidReadTimeouts[] getPerUidReadTimeouts(@NonNull Computer computer) {
        PerUidReadTimeouts[] perUidReadTimeoutsArr = this.mPerUidReadTimeoutsCache;
        if (perUidReadTimeoutsArr == null) {
            PerUidReadTimeouts[] perUidReadTimeouts = parsePerUidReadTimeouts(computer);
            this.mPerUidReadTimeoutsCache = perUidReadTimeouts;
            return perUidReadTimeouts;
        }
        return perUidReadTimeoutsArr;
    }

    @NonNull
    private PerUidReadTimeouts[] parsePerUidReadTimeouts(@NonNull Computer computer) {
        List<PerPackageReadTimeouts> digestersList = PerPackageReadTimeouts.parseDigestersList(getDefaultTimeouts(), getKnownDigestersList());
        if (digestersList.size() == 0) {
            return EMPTY_PER_UID_READ_TIMEOUTS_ARRAY;
        }
        int[] userIds = this.mInjector.getUserManagerService().getUserIds();
        ArrayList arrayList = new ArrayList(digestersList.size());
        int size = digestersList.size();
        for (int i = 0; i < size; i++) {
            PerPackageReadTimeouts perPackageReadTimeouts = digestersList.get(i);
            PackageStateInternal packageStateInternal = computer.getPackageStateInternal(perPackageReadTimeouts.packageName);
            if (packageStateInternal != null && packageStateInternal.getAppId() >= 10000) {
                AndroidPackageInternal pkg = packageStateInternal.getPkg();
                if (pkg.getLongVersionCode() >= perPackageReadTimeouts.versionCodes.minVersionCode && pkg.getLongVersionCode() <= perPackageReadTimeouts.versionCodes.maxVersionCode && (perPackageReadTimeouts.sha256certificate == null || pkg.getSigningDetails().hasSha256Certificate(perPackageReadTimeouts.sha256certificate))) {
                    for (int i2 : userIds) {
                        if (packageStateInternal.getUserStateOrDefault(i2).isInstalled()) {
                            int uid = UserHandle.getUid(i2, packageStateInternal.getAppId());
                            PerUidReadTimeouts perUidReadTimeouts = new PerUidReadTimeouts();
                            perUidReadTimeouts.uid = uid;
                            perUidReadTimeouts.minTimeUs = perPackageReadTimeouts.timeouts.minTimeUs;
                            perUidReadTimeouts.minPendingTimeUs = perPackageReadTimeouts.timeouts.minPendingTimeUs;
                            perUidReadTimeouts.maxPendingTimeUs = perPackageReadTimeouts.timeouts.maxPendingTimeUs;
                            arrayList.add(perUidReadTimeouts);
                        }
                    }
                }
            }
        }
        return (PerUidReadTimeouts[]) arrayList.toArray(new PerUidReadTimeouts[arrayList.size()]);
    }

    void setKeepUninstalledPackagesInternal(@NonNull Computer computer, List<String> list) {
        Preconditions.checkNotNull(list);
        synchronized (this.mKeepUninstalledPackages) {
            try {
                ArrayList arrayList = new ArrayList(this.mKeepUninstalledPackages);
                arrayList.removeAll(list);
                this.mKeepUninstalledPackages.clear();
                this.mKeepUninstalledPackages.addAll(list);
                for (int i = 0; i < arrayList.size(); i++) {
                    deletePackageIfUnused(computer, (String) arrayList.get(i));
                }
            } catch (Throwable th) {
                throw th;
            }
        }
    }

    boolean shouldKeepUninstalledPackageLPr(String str) {
        boolean zContains;
        synchronized (this.mKeepUninstalledPackages) {
            zContains = this.mKeepUninstalledPackages.contains(str);
        }
        return zContains;
    }

    boolean getSafeMode() {
        return this.mSafeMode;
    }

    ComponentName getResolveComponentName() {
        return this.mResolveComponentName;
    }

    DefaultAppProvider getDefaultAppProvider() {
        return this.mDefaultAppProvider;
    }

    File getCacheDir() {
        return this.mCacheDir;
    }

    PackageProperty getPackageProperty() {
        return this.mPackageProperty;
    }

    WatchedArrayMap<ComponentName, ParsedInstrumentation> getInstrumentation() {
        return this.mInstrumentation;
    }

    int getSdkVersion() {
        return this.mSdkVersion;
    }

    void addAllPackageProperties(@NonNull AndroidPackage androidPackage) {
        this.mPackageProperty.addAllProperties(androidPackage);
    }

    void addInstrumentation(ComponentName componentName, ParsedInstrumentation parsedInstrumentation) {
        this.mInstrumentation.put(componentName, parsedInstrumentation);
    }

    String[] getKnownPackageNamesInternal(@NonNull Computer computer, int i, int i2) {
        return new KnownPackages(this.mDefaultAppProvider, this.mRequiredInstallerPackage, this.mRequiredUninstallerPackage, this.mSetupWizardPackage, this.mRequiredVerifierPackages, this.mDefaultTextClassifierPackage, this.mSystemTextClassifierPackageName, this.mRequiredPermissionControllerPackage, this.mConfiguratorPackage, this.mIncidentReportApproverPackage, this.mAmbientContextDetectionPackage, this.mWearableSensingPackage, this.mAppPredictionServicePackage, COMPANION_PACKAGE_NAME, this.mRetailDemoPackage, this.mOverlayConfigSignaturePackage, this.mRecentsPackage).getKnownPackageNames(computer, i, i2);
    }

    String getActiveLauncherPackageName(int i) {
        return this.mDefaultAppProvider.getDefaultHome(i);
    }

    boolean setActiveLauncherPackage(@NonNull String str, int i, @NonNull Consumer<Boolean> consumer) {
        return this.mDefaultAppProvider.setDefaultHome(str, i, this.mContext.getMainExecutor(), consumer);
    }

    @Nullable
    String getDefaultBrowser(int i) {
        return this.mDefaultAppProvider.getDefaultBrowser(i);
    }

    void setDefaultBrowser(@Nullable String str, int i) {
        this.mDefaultAppProvider.setDefaultBrowser(str, i);
    }

    PackageUsage getPackageUsage() {
        return this.mPackageUsage;
    }

    String getModuleMetadataPackageName() {
        return this.mModuleInfoProvider.getPackageName();
    }

    File getAppInstallDir() {
        return this.mAppInstallDir;
    }

    boolean isExpectingBetter(String str) {
        return this.mInitAppsHelper.isExpectingBetter(str);
    }

    int getDefParseFlags() {
        return this.mDefParseFlags;
    }

    void setUpCustomResolverActivity(AndroidPackage androidPackage, PackageSetting packageSetting) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mResolverReplaced = true;
                this.mResolveActivity.applicationInfo = PackageInfoUtils.generateApplicationInfo(androidPackage, 0L, PackageUserStateInternal.DEFAULT, 0, packageSetting);
                this.mResolveActivity.name = this.mCustomResolverComponentName.getClassName();
                this.mResolveActivity.packageName = androidPackage.getPackageName();
                this.mResolveActivity.processName = androidPackage.getProcessName();
                this.mResolveActivity.launchMode = 0;
                this.mResolveActivity.flags = 66336;
                this.mResolveActivity.theme = 0;
                this.mResolveActivity.exported = true;
                this.mResolveActivity.enabled = true;
                this.mResolveInfo.activityInfo = this.mResolveActivity;
                this.mResolveInfo.priority = 0;
                this.mResolveInfo.preferredOrder = 0;
                this.mResolveInfo.match = 0;
                this.mResolveComponentName = this.mCustomResolverComponentName;
                onChanged();
                Slog.i(TAG, "Replacing default ResolverActivity with custom activity: " + this.mResolveComponentName);
            } finally {
                resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    void setPlatformPackage(AndroidPackage androidPackage, PackageSetting packageSetting) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mPlatformPackage = androidPackage;
                this.mAndroidApplication = PackageInfoUtils.generateApplicationInfo(androidPackage, 0L, PackageUserStateInternal.DEFAULT, 0, packageSetting);
                if (!this.mResolverReplaced) {
                    this.mResolveActivity.applicationInfo = this.mAndroidApplication;
                    this.mResolveActivity.name = ResolverActivity.class.getName();
                    this.mResolveActivity.packageName = this.mAndroidApplication.packageName;
                    this.mResolveActivity.processName = "system:ui";
                    this.mResolveActivity.launchMode = 0;
                    this.mResolveActivity.documentLaunchMode = 3;
                    this.mResolveActivity.flags = 70176;
                    this.mResolveActivity.theme = R.style.Theme.Material.Dialog.Alert;
                    this.mResolveActivity.exported = true;
                    this.mResolveActivity.enabled = true;
                    this.mResolveActivity.resizeMode = 2;
                    this.mResolveActivity.configChanges = 3504;
                    this.mResolveInfo.activityInfo = this.mResolveActivity;
                    this.mResolveInfo.priority = 0;
                    this.mResolveInfo.preferredOrder = 0;
                    this.mResolveInfo.match = 0;
                    this.mResolveComponentName = new ComponentName(this.mAndroidApplication.packageName, this.mResolveActivity.name);
                }
                onChanged();
            } catch (Throwable th) {
                resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        resetPriorityAfterPackageManagerTracedLockedSection();
        applyUpdatedSystemOverlayPaths();
    }

    ApplicationInfo getCoreAndroidApplication() {
        return this.mAndroidApplication;
    }

    boolean isSystemReady() {
        return this.mSystemReady;
    }

    AndroidPackage getPlatformPackage() {
        return this.mPlatformPackage;
    }

    boolean isPreNMR1Upgrade() {
        return this.mIsPreNMR1Upgrade;
    }

    boolean isOverlayMutable(String str) {
        return this.mOverlayConfig.isMutable(str);
    }

    int getSystemPackageScanFlags(File file) {
        ScanPartition scanPartition;
        List<ScanPartition> dirsToScanAsSystem = this.mInitAppsHelper.getDirsToScanAsSystem();
        int size = dirsToScanAsSystem.size();
        do {
            size--;
            if (size < 0) {
                return 65536;
            }
            scanPartition = dirsToScanAsSystem.get(size);
        } while (!scanPartition.containsFile(file));
        int i = 65536 | scanPartition.scanFlag;
        if (scanPartition.containsPrivApp(file)) {
            return i | 131072;
        }
        return i;
    }

    Pair<Integer, Integer> getSystemPackageRescanFlagsAndReparseFlags(File file, int i, int i2) {
        int i3;
        List<ScanPartition> dirsToScanAsSystem = this.mInitAppsHelper.getDirsToScanAsSystem();
        for (int size = dirsToScanAsSystem.size() - 1; size >= 0; size--) {
            ScanPartition scanPartition = dirsToScanAsSystem.get(size);
            if (scanPartition.containsPrivApp(file)) {
                i3 = 131072 | i | scanPartition.scanFlag;
            } else if (scanPartition.containsApp(file)) {
                i3 = scanPartition.scanFlag | i;
            }
            return new Pair<>(Integer.valueOf(i3), Integer.valueOf(i2));
        }
        i2 = 0;
        i3 = 0;
        return new Pair<>(Integer.valueOf(i3), Integer.valueOf(i2));
    }

    @NonNull
    public PackageStateMutator.InitialState recordInitialState() {
        return this.mPackageStateMutator.initialState(this.mChangedPackagesTracker.getSequenceNumber());
    }

    @NonNull
    public PackageStateMutator.Result commitPackageStateMutation(@Nullable PackageStateMutator.InitialState initialState, @NonNull Consumer<PackageStateMutator> consumer) {
        PackageManagerTracedLock packageManagerTracedLock = this.mPackageStateWriteLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                PackageStateMutator.Result resultGenerateResult = this.mPackageStateMutator.generateResult(initialState, this.mChangedPackagesTracker.getSequenceNumber());
                if (resultGenerateResult != PackageStateMutator.Result.SUCCESS) {
                    return resultGenerateResult;
                }
                consumer.accept(this.mPackageStateMutator);
                this.mPackageStateMutator.onFinished();
                return PackageStateMutator.Result.SUCCESS;
            } finally {
                resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    @NonNull
    public PackageStateMutator.Result commitPackageStateMutation(@Nullable PackageStateMutator.InitialState initialState, @NonNull String str, @NonNull Consumer<PackageStateWrite> consumer) {
        PackageStateMutator.Result resultGenerateResult;
        if (!Thread.holdsLock(this.mPackageStateWriteLock)) {
            resultGenerateResult = null;
        } else {
            resultGenerateResult = PackageStateMutator.Result.SUCCESS;
        }
        PackageManagerTracedLock packageManagerTracedLock = this.mPackageStateWriteLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            if (resultGenerateResult == null) {
                try {
                    resultGenerateResult = this.mPackageStateMutator.generateResult(initialState, this.mChangedPackagesTracker.getSequenceNumber());
                } finally {
                    resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
            if (resultGenerateResult != PackageStateMutator.Result.SUCCESS) {
                return resultGenerateResult;
            }
            PackageStateWrite packageStateWriteForPackage = this.mPackageStateMutator.forPackage(str);
            if (packageStateWriteForPackage == null) {
                return PackageStateMutator.Result.SPECIFIC_PACKAGE_NULL;
            }
            consumer.accept(packageStateWriteForPackage);
            packageStateWriteForPackage.onChanged();
            return PackageStateMutator.Result.SUCCESS;
        }
    }

    void notifyInstantAppPackageInstalled(String str, int[] iArr) {
        this.mInstantAppRegistry.onPackageInstalled(snapshotComputer(), str, iArr);
    }

    void addInstallerPackageName(InstallSource installSource) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mSettings.addInstallerPackageNames(installSource);
            } finally {
                resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    public void reconcileSdkData(@Nullable String str, @NonNull String str2, @NonNull List<String> list, int i, int i2, int i3, @NonNull String str3, int i4) throws IOException {
        ReconcileSdkDataArgs reconcileSdkDataArgsBuildReconcileSdkDataArgs = Installer.buildReconcileSdkDataArgs(str, str2, list, i, i2, str3, i4);
        reconcileSdkDataArgsBuildReconcileSdkDataArgs.previousAppId = i3;
        try {
            PackageManagerTracedLock packageManagerTracedLockAcquireLock = this.mInstallLock.acquireLock();
            try {
                this.mInstaller.reconcileSdkData(reconcileSdkDataArgsBuildReconcileSdkDataArgs);
                if (packageManagerTracedLockAcquireLock != null) {
                    packageManagerTracedLockAcquireLock.close();
                }
            } catch (Throwable th) {
                if (packageManagerTracedLockAcquireLock != null) {
                    try {
                        packageManagerTracedLockAcquireLock.close();
                    } catch (Throwable th2) {
                        th.addSuppressed(th2);
                    }
                }
                throw th;
            }
        } catch (Installer.InstallerException e) {
            throw new IOException(e.getMessage());
        }
    }

    void removeCodePath(@Nullable File file) {
        this.mRemovePackageHelper.removeCodePath(file);
    }

    void cleanUpResources(@NonNull String str, @NonNull File file, @NonNull String[] strArr) {
        this.mRemovePackageHelper.cleanUpResources(str, file, strArr);
    }

    void cleanUpForMoveInstall(String str, String str2, String str3) {
        this.mRemovePackageHelper.cleanUpForMoveInstall(str, str2, str3);
    }

    void sendPendingBroadcasts() {
        this.mInstallPackageHelper.sendPendingBroadcasts();
    }

    void handlePackagePostInstall(@NonNull InstallRequest installRequest, boolean z) {
        this.mInstallPackageHelper.handlePackagePostInstall(installRequest, z);
    }

    Pair<Integer, IntentSender> installExistingPackageAsUser(@Nullable String str, int i, int i2, int i3, @Nullable List<String> list, @Nullable IntentSender intentSender) {
        return this.mInstallPackageHelper.installExistingPackageAsUser(str, i, i2, i3, list, intentSender);
    }

    AndroidPackage initPackageTracedLI(File file, int i, int i2) throws PackageManagerException {
        return this.mInstallPackageHelper.initPackageTracedLI(file, i, i2);
    }

    void restoreDisabledSystemPackageLIF(@NonNull DeletePackageAction deletePackageAction, @NonNull int[] iArr, boolean z) throws SystemDeleteException {
        this.mInstallPackageHelper.restoreDisabledSystemPackageLIF(deletePackageAction, iArr, z);
    }

    boolean enableCompressedPackage(@NonNull AndroidPackage androidPackage, @NonNull PackageSetting packageSetting) {
        return this.mInstallPackageHelper.enableCompressedPackage(androidPackage, packageSetting);
    }

    void installPackagesTraced(List<InstallRequest> list) {
        this.mInstallPackageHelper.installPackagesTraced(list);
    }

    void restoreAndPostInstall(InstallRequest installRequest) {
        this.mInstallPackageHelper.restoreAndPostInstall(installRequest);
    }

    Pair<Integer, String> verifyReplacingVersionCode(@NonNull PackageInfoLite packageInfoLite, long j, int i) {
        return this.mInstallPackageHelper.verifyReplacingVersionCode(packageInfoLite, j, i);
    }

    int getUidForVerifier(VerifierInfo verifierInfo) {
        return this.mInstallPackageHelper.getUidForVerifier(verifierInfo);
    }

    int deletePackageX(String str, long j, int i, int i2, boolean z) {
        return this.mDeletePackageHelper.deletePackageX(str, -1L, 0, 2, true);
    }
}
