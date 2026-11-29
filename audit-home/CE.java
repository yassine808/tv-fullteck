package com.android.server.pm;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.ActivityManager;
import android.app.admin.DevicePolicyManagerInternal;
import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.PermissionChecker;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.AuxiliaryResolveInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.InstantAppRequest;
import android.content.pm.InstrumentationInfo;
import android.content.pm.KeySet;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageManagerInternal;
import android.content.pm.ParceledListSlice;
import android.content.pm.ProcessInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.content.pm.SharedLibraryInfo;
import android.content.pm.Signature;
import android.content.pm.SigningDetails;
import android.content.pm.SigningInfo;
import android.content.pm.UserInfo;
import android.content.pm.UserPackage;
import android.content.pm.VersionedPackage;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.ParcelableException;
import android.os.Process;
import android.os.SystemProperties;
import android.os.Trace;
import android.os.UserHandle;
import android.os.storage.StorageManager;
import android.text.TextUtils;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Log;
import android.util.LogPrinter;
import android.util.LongSparseLongArray;
import android.util.MathUtils;
import android.util.Pair;
import android.util.PrintWriterPrinter;
import android.util.Slog;
import android.util.SparseArray;
import android.util.Xml;
import android.util.proto.ProtoOutputStream;
import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.app.IntentForwarderActivity;
import com.android.internal.hidden_from_bootclasspath.android.content.pm.Flags;
import com.android.internal.pm.parsing.pkg.AndroidPackageInternal;
import com.android.internal.pm.pkg.component.ParsedActivity;
import com.android.internal.pm.pkg.component.ParsedInstrumentation;
import com.android.internal.pm.pkg.component.ParsedIntentInfo;
import com.android.internal.pm.pkg.component.ParsedMainComponent;
import com.android.internal.pm.pkg.component.ParsedProvider;
import com.android.internal.pm.pkg.component.ParsedService;
import com.android.internal.util.ArrayUtils;
import com.android.internal.util.CollectionUtils;
import com.android.internal.util.IndentingPrintWriter;
import com.android.internal.util.Preconditions;
import com.android.internal.util.function.QuadFunction;
import com.android.modules.utils.TypedXmlSerializer;
import com.android.server.ondeviceintelligence.OnDeviceIntelligenceManagerInternal;
import com.android.server.pm.dex.DexManager;
import com.android.server.pm.parsing.PackageInfoUtils;
import com.android.server.pm.parsing.pkg.AndroidPackageUtils;
import com.android.server.pm.permission.PermissionManagerServiceInternal;
import com.android.server.pm.pkg.AndroidPackage;
import com.android.server.pm.pkg.PackageStateInternal;
import com.android.server.pm.pkg.PackageStateUtils;
import com.android.server.pm.pkg.PackageUserStateInternal;
import com.android.server.pm.pkg.PackageUserStateUtils;
import com.android.server.pm.pkg.SharedUserApi;
import com.android.server.pm.resolution.ComponentResolver;
import com.android.server.pm.resolution.ComponentResolverApi;
import com.android.server.pm.snapshot.PackageDataSnapshot;
import com.android.server.pm.verify.domain.DomainVerificationManagerInternal;
import com.android.server.slice.SliceClientPermissions;
import com.android.server.uri.UriGrantsManagerInternal;
import com.android.server.utils.Watchable;
import com.android.server.utils.WatchedArrayMap;
import com.android.server.utils.WatchedLongSparseArray;
import com.android.server.utils.WatchedSparseBooleanArray;
import com.android.server.utils.WatchedSparseIntArray;
import com.android.server.wm.ActivityTaskManagerInternal;
import com.cvte.os.CtvManagerInternal;
import java.io.BufferedOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import libcore.util.EmptyArray;

/* JADX INFO: loaded from: classes2.dex */
@VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
public class ComputerEngine implements Computer {
    private final ApexManager mApexManager;
    private final String mAppPredictionServicePackage;
    private final AppsFilterSnapshot mAppsFilter;
    private final CompilerStats mCompilerStats;
    private final ComponentResolverApi mComponentResolver;
    private final Context mContext;
    private final CrossProfileIntentResolverEngine mCrossProfileIntentResolverEngine;
    private final DefaultAppProvider mDefaultAppProvider;
    private final DexManager mDexManager;
    private final DomainVerificationManagerInternal mDomainVerificationManager;
    private final PackageManagerInternal.ExternalSourcesPolicy mExternalSourcesPolicy;
    private final WatchedArrayMap<String, Integer> mFrozenPackages;
    private final PackageManagerServiceInjector mInjector;
    private final ResolveInfo mInstantAppInstallerInfo;
    private final InstantAppRegistry mInstantAppRegistry;
    private final InstantAppResolverConnection mInstantAppResolverConnection;
    private final WatchedArrayMap<ComponentName, ParsedInstrumentation> mInstrumentation;
    private final WatchedSparseIntArray mIsolatedOwners;
    private final ApplicationInfo mLocalAndroidApplication;
    private final ActivityInfo mLocalInstantAppInstallerActivity;
    private final ComponentName mLocalResolveComponentName;
    private final PackageDexOptimizer mPackageDexOptimizer;
    private final WatchedArrayMap<String, AndroidPackage> mPackages;
    private final PermissionManagerServiceInternal mPermissionManager;
    private final ActivityInfo mResolveActivity;
    protected final PackageManagerService mService;
    protected final Settings mSettings;
    private final SharedLibrariesRead mSharedLibraries;
    private int mUsed = 0;
    private final UserManagerService mUserManager;
    private final int mVersion;
    private final WatchedSparseBooleanArray mWebInstantAppsDisabled;
    private static final Comparator<ProviderInfo> sProviderInitOrderSorter = new Comparator() { // from class: com.android.server.pm.ComputerEngine$$ExternalSyntheticLambda1
        @Override // java.util.Comparator
        public final int compare(Object obj, Object obj2) {
            return ComputerEngine.lambda$static$0((ProviderInfo) obj, (ProviderInfo) obj2);
        }
    };
    private static final boolean CVT_EN_LAUNCH_HOME_SELECTOR = SystemProperties.getBoolean("ro.CVT_EN_LAUNCH_HOME_SELECTOR", false);

    protected class Settings {

        @NonNull
        private final com.android.server.pm.Settings mSettings;

        public ArrayMap<String, ? extends PackageStateInternal> getPackages() {
            return this.mSettings.getPackagesLocked().untrackedStorage();
        }

        public ArrayMap<String, ? extends PackageStateInternal> getDisabledSystemPackages() {
            return this.mSettings.getDisabledSystemPackagesLocked().untrackedStorage();
        }

        public Settings(com.android.server.pm.Settings settings) {
            this.mSettings = settings;
        }

        @Nullable
        public PackageStateInternal getPackage(@NonNull String str) {
            return this.mSettings.getPackageLPr(str);
        }

        @Nullable
        public PackageStateInternal getDisabledSystemPkg(@NonNull String str) {
            return this.mSettings.getDisabledSystemPkgLPr(str);
        }

        public boolean isEnabledAndMatch(ComponentInfo componentInfo, int i, int i2) {
            PackageStateInternal packageStateInternal = getPackage(componentInfo.packageName);
            if (packageStateInternal == null) {
                return false;
            }
            return PackageUserStateUtils.isMatch(packageStateInternal.getUserStateOrDefault(i2), componentInfo, i);
        }

        @VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
        public boolean isEnabledAndMatch(AndroidPackage androidPackage, ParsedMainComponent parsedMainComponent, long j, int i) {
            PackageStateInternal packageStateInternal = getPackage(parsedMainComponent.getPackageName());
            if (packageStateInternal == null) {
                return false;
            }
            return PackageUserStateUtils.isMatch(packageStateInternal.getUserStateOrDefault(i), packageStateInternal.isSystem(), androidPackage.isEnabled(), parsedMainComponent, j);
        }

        @Nullable
        public CrossProfileIntentResolver getCrossProfileIntentResolver(int i) {
            return this.mSettings.getCrossProfileIntentResolver(i);
        }

        @Nullable
        public SettingBase getSettingBase(int i) {
            return this.mSettings.getSettingLPr(i);
        }

        @Nullable
        public String getRenamedPackageLPr(String str) {
            return this.mSettings.getRenamedPackageLPr(str);
        }

        @Nullable
        public PersistentPreferredIntentResolver getPersistentPreferredActivities(int i) {
            return this.mSettings.getPersistentPreferredActivities(i);
        }

        public void dumpVersionLPr(@NonNull IndentingPrintWriter indentingPrintWriter) {
            this.mSettings.dumpVersionLPr(indentingPrintWriter);
        }

        public void dumpPreferred(PrintWriter printWriter, DumpState dumpState, String str) {
            this.mSettings.dumpPreferred(printWriter, dumpState, str);
        }

        public void writePreferredActivitiesLPr(@NonNull TypedXmlSerializer typedXmlSerializer, int i, boolean z) throws IllegalStateException, IOException, IllegalArgumentException {
            this.mSettings.writePreferredActivitiesLPr(typedXmlSerializer, i, z);
        }

        public PreferredIntentResolver getPreferredActivities(int i) {
            return this.mSettings.getPreferredActivities(i);
        }

        @Nullable
        public SharedUserSetting getSharedUserFromId(String str) {
            try {
                return this.mSettings.getSharedUserLPw(str, 0, 0, false);
            } catch (PackageManagerException e) {
                throw new RuntimeException(e);
            }
        }

        public boolean getBlockUninstall(int i, @NonNull String str) {
            return this.mSettings.getBlockUninstallLPr(i, str);
        }

        public int getApplicationEnabledSetting(@NonNull String str, int i) throws PackageManager.NameNotFoundException {
            return this.mSettings.getApplicationEnabledSettingLPr(str, i);
        }

        public int getComponentEnabledSetting(@NonNull ComponentName componentName, int i) throws PackageManager.NameNotFoundException {
            return this.mSettings.getComponentEnabledSettingLPr(componentName, i);
        }

        @NonNull
        public KeySetManagerService getKeySetManagerService() {
            return this.mSettings.getKeySetManagerService();
        }

        @NonNull
        ArrayMap<String, ? extends SharedUserApi> getSharedUsers() {
            return this.mSettings.getSharedUsersLocked().untrackedStorage();
        }

        @Nullable
        public SharedUserApi getSharedUserFromPackageName(String str) {
            return this.mSettings.getSharedUserSettingLPr(str);
        }

        @Nullable
        public SharedUserApi getSharedUserFromAppId(int i) {
            return (SharedUserSetting) this.mSettings.getSettingLPr(i);
        }

        @NonNull
        public ArraySet<PackageStateInternal> getSharedUserPackages(int i) {
            ArraySet<PackageStateInternal> arraySet = new ArraySet<>();
            SharedUserSetting sharedUserSetting = (SharedUserSetting) this.mSettings.getSettingLPr(i);
            if (sharedUserSetting != null) {
                Iterator<? extends PackageStateInternal> it = sharedUserSetting.getPackageStates().iterator();
                while (it.hasNext()) {
                    arraySet.add(it.next());
                }
            }
            return arraySet;
        }

        public void dumpPackagesProto(ProtoOutputStream protoOutputStream) {
            this.mSettings.dumpPackagesProto(protoOutputStream);
        }

        public void dumpPermissions(PrintWriter printWriter, String str, ArraySet<String> arraySet, DumpState dumpState) {
            this.mSettings.dumpPermissions(printWriter, str, arraySet, dumpState);
        }

        public void dumpPackages(PrintWriter printWriter, String str, ArraySet<String> arraySet, DumpState dumpState, boolean z) {
            this.mSettings.dumpPackagesLPr(printWriter, str, arraySet, dumpState, z);
        }

        public void dumpKeySet(PrintWriter printWriter, String str, DumpState dumpState) {
            this.mSettings.getKeySetManagerService().dumpLPr(printWriter, str, dumpState);
        }

        public void dumpSharedUsers(PrintWriter printWriter, String str, ArraySet<String> arraySet, DumpState dumpState, boolean z) {
            this.mSettings.dumpSharedUsersLPr(printWriter, str, arraySet, dumpState, z);
        }

        public void dumpReadMessages(PrintWriter printWriter, DumpState dumpState) {
            this.mSettings.dumpReadMessages(printWriter, dumpState);
        }

        public void dumpSharedUsersProto(ProtoOutputStream protoOutputStream) {
            this.mSettings.dumpSharedUsersProto(protoOutputStream);
        }

        public List<? extends PackageStateInternal> getVolumePackages(@NonNull String str) {
            return this.mSettings.getVolumePackagesLPr(str);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ int lambda$static$0(ProviderInfo providerInfo, ProviderInfo providerInfo2) {
        int i = providerInfo.initOrder;
        int i2 = providerInfo2.initOrder;
        if (i > i2) {
            return -1;
        }
        return i < i2 ? 1 : 0;
    }

    private boolean safeMode() {
        return this.mService.getSafeMode();
    }

    protected ComponentName resolveComponentName() {
        return this.mLocalResolveComponentName;
    }

    protected ActivityInfo instantAppInstallerActivity() {
        return this.mLocalInstantAppInstallerActivity;
    }

    protected ApplicationInfo androidApplication() {
        return this.mLocalAndroidApplication;
    }

    ComputerEngine(PackageManagerService.Snapshot snapshot, int i) {
        this.mVersion = i;
        this.mSettings = new Settings(snapshot.settings);
        this.mIsolatedOwners = snapshot.isolatedOwners;
        this.mPackages = snapshot.packages;
        this.mSharedLibraries = snapshot.sharedLibraries;
        this.mInstrumentation = snapshot.instrumentation;
        this.mWebInstantAppsDisabled = snapshot.webInstantAppsDisabled;
        this.mLocalResolveComponentName = snapshot.resolveComponentName;
        this.mResolveActivity = snapshot.resolveActivity;
        this.mLocalInstantAppInstallerActivity = snapshot.instantAppInstallerActivity;
        this.mInstantAppInstallerInfo = snapshot.instantAppInstallerInfo;
        this.mInstantAppRegistry = snapshot.instantAppRegistry;
        this.mLocalAndroidApplication = snapshot.androidApplication;
        this.mAppsFilter = snapshot.appsFilter;
        this.mFrozenPackages = snapshot.frozenPackages;
        this.mComponentResolver = snapshot.componentResolver;
        this.mAppPredictionServicePackage = snapshot.appPredictionServicePackage;
        this.mPermissionManager = snapshot.service.mPermissionManager;
        this.mUserManager = snapshot.service.mUserManager;
        this.mContext = snapshot.service.mContext;
        this.mInjector = snapshot.service.mInjector;
        this.mApexManager = snapshot.service.mApexManager;
        this.mInstantAppResolverConnection = snapshot.service.mInstantAppResolverConnection;
        this.mDefaultAppProvider = snapshot.service.getDefaultAppProvider();
        this.mDomainVerificationManager = snapshot.service.mDomainVerificationManager;
        this.mPackageDexOptimizer = snapshot.service.mPackageDexOptimizer;
        this.mDexManager = snapshot.service.getDexManager();
        this.mCompilerStats = snapshot.service.mCompilerStats;
        this.mExternalSourcesPolicy = snapshot.service.mExternalSourcesPolicy;
        this.mCrossProfileIntentResolverEngine = new CrossProfileIntentResolverEngine(this.mUserManager, this.mDomainVerificationManager, this.mDefaultAppProvider, this.mContext);
        this.mService = snapshot.service;
    }

    @Override // com.android.server.pm.Computer
    public int getVersion() {
        return this.mVersion;
    }

    @Override // com.android.server.pm.Computer
    public final Computer use() {
        this.mUsed++;
        return this;
    }

    @Override // com.android.server.pm.Computer
    public final int getUsed() {
        return this.mUsed;
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public final List<ResolveInfo> queryIntentActivitiesInternal(Intent intent, String str, long j, long j2, int i, int i2, int i3, boolean z, boolean z2) {
        Intent intent2;
        ComponentName component;
        Intent intent3;
        String str2;
        List<ResolveInfo> list;
        SaferIntentUtils.IntentArgs intentArgs;
        List<ResolveInfo> list2;
        String str3;
        if (!this.mUserManager.exists(i3)) {
            return Collections.emptyList();
        }
        long j3 = j | 8589934592L;
        String instantAppPackageName = getInstantAppPackageName(i);
        enforceCrossUserPermission(Binder.getCallingUid(), i3, false, false, "query intent activities");
        String str4 = intent.getPackage();
        ComponentName component2 = intent.getComponent();
        if (component2 == null && intent.getSelector() != null) {
            Intent selector = intent.getSelector();
            intent3 = intent;
            intent2 = selector;
            component = selector.getComponent();
        } else {
            intent2 = intent;
            component = component2;
            intent3 = null;
        }
        boolean z3 = false;
        long jUpdateFlagsForResolve = updateFlagsForResolve(j3, i3, i, z, (component == null && str4 == null) ? false : true, isImplicitImageCaptureIntentAndNotSetByDpc(intent2, i3, str, j3));
        Intent intent4 = intent3;
        SaferIntentUtils.IntentArgs intentArgs2 = new SaferIntentUtils.IntentArgs(intent2, str, false, z, i, i2);
        intentArgs2.platformCompat = this.mInjector.getCompatibility();
        intentArgs2.snapshot = this;
        List<ResolveInfo> listEmptyList = Collections.emptyList();
        if (component != null) {
            ActivityInfo activityInfo = getActivityInfo(component, jUpdateFlagsForResolve, i3);
            if (activityInfo == null) {
                str3 = instantAppPackageName;
            } else {
                boolean z4 = (8388608 & jUpdateFlagsForResolve) != 0;
                boolean z5 = (16777216 & jUpdateFlagsForResolve) != 0;
                boolean z6 = (33554432 & jUpdateFlagsForResolve) != 0;
                boolean z7 = instantAppPackageName != null;
                String packageName = component.getPackageName();
                str3 = instantAppPackageName;
                boolean zEquals = packageName.equals(str3);
                boolean z8 = (activityInfo.applicationInfo.privateFlags & 128) != 0;
                boolean z9 = (activityInfo.flags & 1048576) != 0;
                boolean z10 = !zEquals && (!(z4 || z7 || !z8) || (z5 && z7 && (!z9 || (z6 && !(z9 && (activityInfo.flags & 2097152) == 0)))));
                boolean z11 = (!z || (z && !activityInfo.exported && !isCallerSameApp(str4, i))) && !z8 && !z7 && shouldFilterApplication(getPackageStateInternal(activityInfo.applicationInfo.packageName, 1000), i, i3);
                if (!z10 && !z11) {
                    ResolveInfo resolveInfo = new ResolveInfo();
                    resolveInfo.activityInfo = activityInfo;
                    resolveInfo.userHandle = UserHandle.of(i3);
                    ArrayList arrayList = new ArrayList(1);
                    arrayList.add(resolveInfo);
                    SaferIntentUtils.enforceIntentFilterMatching(intentArgs2, arrayList);
                    listEmptyList = arrayList;
                }
            }
            list2 = listEmptyList;
            str2 = str3;
            intentArgs = intentArgs2;
        } else {
            str2 = instantAppPackageName;
            QueryIntentActivitiesResult queryIntentActivitiesResultQueryIntentActivitiesInternalBody = queryIntentActivitiesInternalBody(intent2, str, jUpdateFlagsForResolve, i, i3, z, z2, str4, str2);
            if (queryIntentActivitiesResultQueryIntentActivitiesInternalBody.answer != null) {
                list = queryIntentActivitiesResultQueryIntentActivitiesInternalBody.answer;
                z3 = true;
            } else {
                if (queryIntentActivitiesResultQueryIntentActivitiesInternalBody.addInstant) {
                    queryIntentActivitiesResultQueryIntentActivitiesInternalBody.result = maybeAddInstantAppInstaller(queryIntentActivitiesResultQueryIntentActivitiesInternalBody.result, intent2, str, jUpdateFlagsForResolve, i3, z, isInstantApp(getInstantAppPackageName(i), i3));
                }
                if (queryIntentActivitiesResultQueryIntentActivitiesInternalBody.sortResult) {
                    queryIntentActivitiesResultQueryIntentActivitiesInternalBody.result.sort(ComponentResolver.RESOLVE_PRIORITY_SORTER);
                }
                list = queryIntentActivitiesResultQueryIntentActivitiesInternalBody.result;
            }
            intentArgs = intentArgs2;
            SaferIntentUtils.blockNullAction(intentArgs, list);
            list2 = list;
        }
        if (intent4 != null) {
            intentArgs.intent = intent4;
            SaferIntentUtils.enforceIntentFilterMatching(intentArgs, list2);
        }
        return z3 ? list2 : applyPostResolutionFilter(list2, str2, z2, i, z, i3, intent2);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public final List<ResolveInfo> queryIntentActivitiesInternal(Intent intent, String str, long j, int i, int i2) {
        return queryIntentActivitiesInternal(intent, str, j, 0L, i, -1, i2, false, true);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public final List<ResolveInfo> queryIntentActivitiesInternal(Intent intent, String str, long j, int i) {
        return queryIntentActivitiesInternal(intent, str, j, 0L, Binder.getCallingUid(), -1, i, false, true);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public final List<ResolveInfo> queryIntentServicesInternal(Intent intent, String str, long j, int i, int i2, int i3, boolean z, boolean z2) {
        Intent intent2;
        Intent intent3;
        if (!this.mUserManager.exists(i)) {
            return Collections.emptyList();
        }
        enforceCrossUserOrProfilePermission(i2, i, false, false, "query intent receivers");
        String instantAppPackageName = getInstantAppPackageName(i2);
        long jUpdateFlagsForResolve = updateFlagsForResolve(j, i, i2, z, false);
        SaferIntentUtils.IntentArgs intentArgs = new SaferIntentUtils.IntentArgs(intent, str, false, z2, i2, i3);
        intentArgs.platformCompat = this.mInjector.getCompatibility();
        intentArgs.snapshot = this;
        ComponentName component = intent.getComponent();
        if (component == null && intent.getSelector() != null) {
            Intent selector = intent.getSelector();
            intent2 = intent;
            intent3 = selector;
            component = selector.getComponent();
        } else {
            intent2 = null;
            intent3 = intent;
        }
        List<ResolveInfo> listEmptyList = Collections.emptyList();
        if (component != null) {
            ServiceInfo serviceInfo = getServiceInfo(component, jUpdateFlagsForResolve, i);
            if (serviceInfo != null) {
                boolean z3 = false;
                boolean z4 = (8388608 & jUpdateFlagsForResolve) != 0;
                boolean z5 = (jUpdateFlagsForResolve & 16777216) != 0;
                boolean z6 = instantAppPackageName != null;
                boolean zEquals = component.getPackageName().equals(instantAppPackageName);
                boolean z7 = (serviceInfo.applicationInfo.privateFlags & 128) != 0;
                boolean z8 = !zEquals && (!(z4 || z6 || !z7) || (z5 && z6 && ((serviceInfo.flags & 1048576) == 0)));
                if (!z7 && !z6 && shouldFilterApplication(getPackageStateInternal(serviceInfo.applicationInfo.packageName, 1000), i2, i)) {
                    z3 = true;
                }
                if (!z8 && !z3) {
                    ResolveInfo resolveInfo = new ResolveInfo();
                    resolveInfo.serviceInfo = serviceInfo;
                    listEmptyList = new ArrayList<>(1);
                    listEmptyList.add(resolveInfo);
                    SaferIntentUtils.enforceIntentFilterMatching(intentArgs, listEmptyList);
                }
            }
        } else {
            listEmptyList = queryIntentServicesInternalBody(intent3, str, jUpdateFlagsForResolve, i, i2, instantAppPackageName);
            SaferIntentUtils.blockNullAction(intentArgs, listEmptyList);
        }
        if (intent2 != null) {
            intentArgs.intent = intent2;
            SaferIntentUtils.enforceIntentFilterMatching(intentArgs, listEmptyList);
        }
        return listEmptyList;
    }

    @NonNull
    protected List<ResolveInfo> queryIntentServicesInternalBody(Intent intent, String str, long j, int i, int i2, String str2) {
        String str3 = intent.getPackage();
        if (str3 == null) {
            List<ResolveInfo> listQueryServices = this.mComponentResolver.queryServices(this, intent, str, j, i);
            if (listQueryServices == null) {
                return Collections.emptyList();
            }
            return applyPostServiceResolutionFilter(listQueryServices, str2, i, i2);
        }
        AndroidPackage androidPackage = this.mPackages.get(str3);
        if (androidPackage != null) {
            List<ResolveInfo> listQueryServices2 = this.mComponentResolver.queryServices(this, intent, str, j, androidPackage.getServices(), i);
            if (listQueryServices2 == null) {
                return Collections.emptyList();
            }
            return applyPostServiceResolutionFilter(listQueryServices2, str2, i, i2);
        }
        return Collections.emptyList();
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public QueryIntentActivitiesResult queryIntentActivitiesInternalBody(Intent intent, String str, long j, int i, int i2, boolean z, boolean z2, String str2, String str3) {
        boolean zIsInstantAppResolutionAllowed;
        boolean z3;
        boolean z4;
        List<CrossProfileDomainInfo> listResolveIntent;
        List<ResolveInfo> listQueryActivities;
        ArrayList arrayList = new ArrayList();
        new ArrayList();
        if (str2 == null) {
            if (!this.mCrossProfileIntentResolverEngine.shouldSkipCurrentProfile(this, intent, str, i2) && (listQueryActivities = this.mComponentResolver.queryActivities(this, intent, str, j, i2)) != null) {
                arrayList.addAll(filterIfNotSystemUser(listQueryActivities, i2));
            }
            boolean zIsInstantAppResolutionAllowed2 = isInstantAppResolutionAllowed(intent, arrayList, i2, false, j);
            boolean zHasNonNegativePriority = hasNonNegativePriority(arrayList);
            CrossProfileIntentResolverEngine crossProfileIntentResolverEngine = this.mCrossProfileIntentResolverEngine;
            final Settings settings = this.mSettings;
            Objects.requireNonNull(settings);
            List<CrossProfileDomainInfo> listResolveIntent2 = crossProfileIntentResolverEngine.resolveIntent(this, intent, str, i2, j, str2, zHasNonNegativePriority, z, new Function() { // from class: com.android.server.pm.ComputerEngine$$ExternalSyntheticLambda0
                @Override // java.util.function.Function
                public final Object apply(Object obj) {
                    return settings.getPackage((String) obj);
                }
            });
            z3 = intent.hasWebURI() || !listResolveIntent2.isEmpty();
            z4 = zIsInstantAppResolutionAllowed2;
            listResolveIntent = listResolveIntent2;
        } else {
            PackageStateInternal packageStateInternal = getPackageStateInternal(str2, 1000);
            if (packageStateInternal != null && packageStateInternal.getAndroidPackage() != null) {
                if (z || !shouldFilterApplication(packageStateInternal, i, i2)) {
                    List<ResolveInfo> listQueryActivities2 = this.mComponentResolver.queryActivities(this, intent, str, j, packageStateInternal.getAndroidPackage().getActivities(), i2);
                    if (listQueryActivities2 != null) {
                        arrayList.addAll(filterIfNotSystemUser(listQueryActivities2, i2));
                    }
                }
            }
            if (arrayList.size() != 0) {
                zIsInstantAppResolutionAllowed = false;
            } else {
                zIsInstantAppResolutionAllowed = isInstantAppResolutionAllowed(intent, null, i2, true, j);
            }
            CrossProfileIntentResolverEngine crossProfileIntentResolverEngine2 = this.mCrossProfileIntentResolverEngine;
            final Settings settings2 = this.mSettings;
            Objects.requireNonNull(settings2);
            z3 = false;
            z4 = zIsInstantAppResolutionAllowed;
            listResolveIntent = crossProfileIntentResolverEngine2.resolveIntent(this, intent, str, i2, j, str2, false, z, new Function() { // from class: com.android.server.pm.ComputerEngine$$ExternalSyntheticLambda0
                @Override // java.util.function.Function
                public final Object apply(Object obj) {
                    return settings2.getPackage((String) obj);
                }
            });
        }
        CrossProfileIntentResolverEngine crossProfileIntentResolverEngine3 = this.mCrossProfileIntentResolverEngine;
        boolean zAreWebInstantAppsDisabled = areWebInstantAppsDisabled(i2);
        final Settings settings3 = this.mSettings;
        Objects.requireNonNull(settings3);
        return crossProfileIntentResolverEngine3.combineFilterAndCreateQueryActivitiesResponse(this, intent, str, str3, str2, z2, j, i2, i, z, arrayList, listResolveIntent, zAreWebInstantAppsDisabled, z4, z3, new Function() { // from class: com.android.server.pm.ComputerEngine$$ExternalSyntheticLambda0
            @Override // java.util.function.Function
            public final Object apply(Object obj) {
                return settings3.getPackage((String) obj);
            }
        });
    }

    @Nullable
    private ComponentName findInstallFailureActivity(String str, int i, int i2) {
        Intent intent = new Intent("android.intent.action.INSTALL_FAILURE");
        intent.setPackage(str);
        List<ResolveInfo> listQueryIntentActivitiesInternal = queryIntentActivitiesInternal(intent, null, 0L, 0L, i, -1, i2, false, false);
        int size = listQueryIntentActivitiesInternal.size();
        if (size > 0) {
            for (int i3 = 0; i3 < size; i3++) {
                ResolveInfo resolveInfo = listQueryIntentActivitiesInternal.get(i3);
                if (resolveInfo.activityInfo.splitName == null) {
                    return new ComponentName(str, resolveInfo.activityInfo.name);
                }
            }
            return null;
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    public final ActivityInfo getActivityInfo(ComponentName componentName, long j, int i) {
        return getActivityInfoInternal(componentName, j, Binder.getCallingUid(), i);
    }

    @Override // com.android.server.pm.Computer
    public final ActivityInfo getActivityInfoCrossProfile(ComponentName componentName, long j, int i) {
        if (this.mUserManager.exists(i)) {
            return getActivityInfoInternalBody(componentName, updateFlagsForComponent(j, i), Binder.getCallingUid(), i);
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    public final ActivityInfo getActivityInfoInternal(ComponentName componentName, long j, int i, int i2) {
        if (!this.mUserManager.exists(i2)) {
            return null;
        }
        long jUpdateFlagsForComponent = updateFlagsForComponent(j, i2);
        if (!isRecentsAccessingChildProfiles(Binder.getCallingUid(), i2)) {
            enforceCrossUserPermission(Binder.getCallingUid(), i2, false, false, "get activity info");
        }
        return getActivityInfoInternalBody(componentName, jUpdateFlagsForComponent, i, i2);
    }

    protected ActivityInfo getActivityInfoInternalBody(ComponentName componentName, long j, int i, int i2) {
        AndroidPackage androidPackage;
        ParsedMainComponent activity = this.mComponentResolver.getActivity(componentName);
        long j2 = j | 8589934592L;
        if (activity != null) {
            androidPackage = this.mPackages.get(activity.getPackageName());
        } else {
            androidPackage = null;
        }
        if (androidPackage != null && this.mSettings.isEnabledAndMatch(androidPackage, activity, j2, i2)) {
            PackageStateInternal packageStateInternal = this.mSettings.getPackage(componentName.getPackageName());
            if (packageStateInternal == null || shouldFilterApplication(packageStateInternal, i, componentName, 1, i2)) {
                return null;
            }
            return PackageInfoUtils.generateActivityInfo(androidPackage, activity, j2, packageStateInternal.getUserStateOrDefault(i2), i2, packageStateInternal);
        }
        if (!resolveComponentName().equals(componentName)) {
            return null;
        }
        return PackageInfoUtils.generateDelegateActivityInfo(this.mResolveActivity, j2, PackageUserStateInternal.DEFAULT, i2);
    }

    @Override // com.android.server.pm.Computer
    public AndroidPackage getPackage(String str) {
        return this.mPackages.get(resolveInternalPackageName(str, -1L));
    }

    @Override // com.android.server.pm.Computer
    public AndroidPackage getPackage(int i) {
        String[] packagesForUidInternal = getPackagesForUidInternal(i, 1000);
        int length = packagesForUidInternal == null ? 0 : packagesForUidInternal.length;
        AndroidPackage androidPackage = null;
        for (int i2 = 0; androidPackage == null && i2 < length; i2++) {
            androidPackage = this.mPackages.get(packagesForUidInternal[i2]);
        }
        return androidPackage;
    }

    @Override // com.android.server.pm.Computer
    public final ApplicationInfo generateApplicationInfoFromSettings(String str, long j, int i, int i2) {
        PackageStateInternal packageStateInternal;
        if (!this.mUserManager.exists(i2) || (packageStateInternal = this.mSettings.getPackage(str)) == null || filterSharedLibPackage(packageStateInternal, i, i2, j) || shouldFilterApplication(packageStateInternal, i, i2)) {
            return null;
        }
        if (packageStateInternal.getAndroidPackage() == null) {
            PackageInfo packageInfoGeneratePackageInfo = generatePackageInfo(packageStateInternal, j, i2);
            if (packageInfoGeneratePackageInfo != null) {
                return packageInfoGeneratePackageInfo.applicationInfo;
            }
            return null;
        }
        ApplicationInfo applicationInfoGenerateApplicationInfo = PackageInfoUtils.generateApplicationInfo(packageStateInternal.getPkg(), j, packageStateInternal.getUserStateOrDefault(i2), i2, packageStateInternal);
        if (applicationInfoGenerateApplicationInfo != null) {
            applicationInfoGenerateApplicationInfo.packageName = resolveExternalPackageName(packageStateInternal.getPkg());
        }
        return applicationInfoGenerateApplicationInfo;
    }

    @Override // com.android.server.pm.Computer
    public final ApplicationInfo getApplicationInfo(String str, long j, int i) {
        return getApplicationInfoInternal(str, j, Binder.getCallingUid(), i);
    }

    @Override // com.android.server.pm.Computer
    public final ApplicationInfo getApplicationInfoInternal(String str, long j, int i, int i2) {
        if (!this.mUserManager.exists(i2)) {
            return null;
        }
        long jUpdateFlagsForApplication = updateFlagsForApplication(j, i2);
        if (!isRecentsAccessingChildProfiles(Binder.getCallingUid(), i2)) {
            enforceCrossUserPermission(Binder.getCallingUid(), i2, false, false, "get application info");
        }
        return getApplicationInfoInternalBody(str, jUpdateFlagsForApplication, i, i2);
    }

    protected ApplicationInfo getApplicationInfoInternalBody(String str, long j, int i, int i2) {
        String strResolveInternalPackageName = resolveInternalPackageName(str, -1L);
        AndroidPackage androidPackage = this.mPackages.get(strResolveInternalPackageName);
        boolean z = (1073741824 & j) != 0;
        if (androidPackage != null) {
            PackageStateInternal packageStateInternal = this.mSettings.getPackage(strResolveInternalPackageName);
            if (packageStateInternal == null) {
                return null;
            }
            if ((!z && androidPackage.isApex()) || filterSharedLibPackage(packageStateInternal, i, i2, j) || shouldFilterApplication(packageStateInternal, i, i2)) {
                return null;
            }
            ApplicationInfo applicationInfoGenerateApplicationInfo = PackageInfoUtils.generateApplicationInfo(androidPackage, j, packageStateInternal.getUserStateOrDefault(i2), i2, packageStateInternal);
            if (applicationInfoGenerateApplicationInfo != null) {
                applicationInfoGenerateApplicationInfo.packageName = resolveExternalPackageName(androidPackage);
            }
            return applicationInfoGenerateApplicationInfo;
        }
        if (PackageManagerService.PLATFORM_PACKAGE_NAME.equals(strResolveInternalPackageName) || "system".equals(strResolveInternalPackageName)) {
            return androidApplication();
        }
        if ((4299169792L & j) == 0) {
            return null;
        }
        return generateApplicationInfoFromSettings(strResolveInternalPackageName, j, i, i2);
    }

    @Override // com.android.server.pm.Computer
    public final ComponentName getDefaultHomeActivity(int i) {
        ArrayList arrayList = new ArrayList();
        ComponentName homeActivitiesAsUser = getHomeActivitiesAsUser(arrayList, i);
        if (homeActivitiesAsUser != null) {
            return homeActivitiesAsUser;
        }
        Slog.w("PackageManager", "Default package for ROLE_HOME is not set in RoleManager");
        int size = arrayList.size();
        int i2 = Integer.MIN_VALUE;
        ComponentName componentName = null;
        for (int i3 = 0; i3 < size; i3++) {
            ResolveInfo resolveInfo = arrayList.get(i3);
            if (resolveInfo.priority > i2) {
                componentName = resolveInfo.activityInfo.getComponentName();
                i2 = resolveInfo.priority;
            } else if (resolveInfo.priority == i2) {
                componentName = null;
            }
        }
        return componentName;
    }

    @Override // com.android.server.pm.Computer
    public final ComponentName getHomeActivitiesAsUser(List<ResolveInfo> list, int i) {
        Intent homeIntent = getHomeIntent();
        List<ResolveInfo> listQueryIntentActivitiesInternal = queryIntentActivitiesInternal(homeIntent, null, 128L, i);
        list.clear();
        if (listQueryIntentActivitiesInternal == null) {
            return null;
        }
        list.addAll(listQueryIntentActivitiesInternal);
        String defaultHome = this.mDefaultAppProvider.getDefaultHome(i);
        if (defaultHome == null) {
            ResolveInfo resolveInfo = findPreferredActivityInternal(homeIntent, null, 0L, listQueryIntentActivitiesInternal, true, false, false, i, UserHandle.getAppId(Binder.getCallingUid()) >= 10000).mPreferredResolveInfo;
            if (resolveInfo != null && resolveInfo.activityInfo != null) {
                defaultHome = resolveInfo.activityInfo.packageName;
            }
        }
        if (defaultHome == null) {
            return null;
        }
        int size = listQueryIntentActivitiesInternal.size();
        for (int i2 = 0; i2 < size; i2++) {
            ResolveInfo resolveInfo2 = listQueryIntentActivitiesInternal.get(i2);
            if (resolveInfo2.activityInfo != null && TextUtils.equals(resolveInfo2.activityInfo.packageName, defaultHome)) {
                return new ComponentName(resolveInfo2.activityInfo.packageName, resolveInfo2.activityInfo.name);
            }
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    public final CrossProfileDomainInfo getCrossProfileDomainPreferredLpr(Intent intent, String str, long j, int i, int i2) {
        List<ResolveInfo> listQueryActivities;
        if (!this.mUserManager.hasUserRestriction("allow_parent_profile_app_linking", i) || (listQueryActivities = this.mComponentResolver.queryActivities(this, intent, str, j, i2)) == null || listQueryActivities.isEmpty()) {
            return null;
        }
        int size = listQueryActivities.size();
        CrossProfileDomainInfo crossProfileDomainInfo = null;
        for (int i3 = 0; i3 < size; i3++) {
            ResolveInfo resolveInfo = listQueryActivities.get(i3);
            if (!resolveInfo.handleAllWebDataURI) {
                PackageStateInternal packageStateInternal = this.mSettings.getPackage(resolveInfo.activityInfo.packageName);
                if (packageStateInternal != null) {
                    int iApprovalLevelForDomain = this.mDomainVerificationManager.approvalLevelForDomain(packageStateInternal, intent, j, i2);
                    if (crossProfileDomainInfo == null) {
                        crossProfileDomainInfo = new CrossProfileDomainInfo(createForwardingResolveInfoUnchecked(new WatchedIntentFilter(), i, i2), iApprovalLevelForDomain, i2);
                    } else {
                        crossProfileDomainInfo.mHighestApprovalLevel = Math.max(iApprovalLevelForDomain, crossProfileDomainInfo.mHighestApprovalLevel);
                    }
                }
            }
        }
        if (crossProfileDomainInfo == null || crossProfileDomainInfo.mHighestApprovalLevel > 0) {
            return crossProfileDomainInfo;
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    public final Intent getHomeIntent() {
        Intent intent = new Intent("android.intent.action.MAIN");
        intent.addCategory("android.intent.category.HOME");
        intent.addCategory("android.intent.category.DEFAULT");
        return intent;
    }

    @Override // com.android.server.pm.Computer
    public final List<CrossProfileIntentFilter> getMatchingCrossProfileIntentFilters(Intent intent, String str, int i) {
        CrossProfileIntentResolver crossProfileIntentResolver = this.mSettings.getCrossProfileIntentResolver(i);
        if (crossProfileIntentResolver != null) {
            return crossProfileIntentResolver.queryIntent(this, intent, str, false, i);
        }
        return null;
    }

    /* JADX WARN: Code duplicated, block: B:56:0x012b  */
    @Override // com.android.server.pm.Computer
    public final List<ResolveInfo> applyPostResolutionFilter(@NonNull List<ResolveInfo> list, String str, boolean z, int i, boolean z2, int i2, Intent intent) {
        boolean z3 = intent.isWebIntent() && areWebInstantAppsDisabled(i2);
        for (int size = list.size() - 1; size >= 0; size--) {
            ResolveInfo resolveInfo = list.get(size);
            if (resolveInfo.isInstantAppAvailable && z3) {
                list.remove(size);
            } else if (z && resolveInfo.activityInfo != null && resolveInfo.activityInfo.splitName != null && !ArrayUtils.contains(resolveInfo.activityInfo.applicationInfo.splitNames, resolveInfo.activityInfo.splitName)) {
                if (instantAppInstallerActivity() == null) {
                    list.remove(size);
                } else if (z3 && isInstantAppInternal(resolveInfo.activityInfo.packageName, i2, 1000)) {
                    list.remove(size);
                } else {
                    ResolveInfo resolveInfo2 = new ResolveInfo(this.mInstantAppInstallerInfo);
                    resolveInfo2.auxiliaryInfo = new AuxiliaryResolveInfo(findInstallFailureActivity(resolveInfo.activityInfo.packageName, i, i2), resolveInfo.activityInfo.packageName, resolveInfo.activityInfo.applicationInfo.longVersionCode, resolveInfo.activityInfo.splitName);
                    resolveInfo2.filter = new IntentFilter();
                    resolveInfo2.resolvePackageName = resolveInfo.getComponentInfo().packageName;
                    resolveInfo2.labelRes = resolveInfo.resolveLabelResId();
                    resolveInfo2.icon = resolveInfo.resolveIconResId();
                    resolveInfo2.isInstantAppAvailable = true;
                    list.set(size, resolveInfo2);
                }
            } else if (str == null) {
                SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
                PackageStateInternal packageStateInternal = getPackageStateInternal(resolveInfo.activityInfo.packageName, 0);
                if (!z2 && this.mAppsFilter.shouldFilterApplication(this, i, settingBase, packageStateInternal, i2)) {
                    list.remove(size);
                }
            } else if (!str.equals(resolveInfo.activityInfo.packageName) && ((!z2 || ((!intent.isWebIntent() && (intent.getFlags() & 2048) == 0) || intent.getPackage() != null || intent.getComponent() != null)) && ((resolveInfo.activityInfo.flags & 1048576) == 0 || resolveInfo.activityInfo.applicationInfo.isInstantApp()))) {
                list.remove(size);
            }
        }
        return list;
    }

    /* JADX WARN: Code duplicated, block: B:27:0x00aa A[DONT_INVERT] */
    /* JADX WARN: Code duplicated, block: B:28:0x00ac  */
    /* JADX WARN: Code duplicated, block: B:31:0x00b6  */
    /* JADX WARN: Code duplicated, block: B:9:0x0030  */
    private List<ResolveInfo> applyPostServiceResolutionFilter(List<ResolveInfo> list, String str, int i, int i2) {
        boolean zIsInstantApp;
        for (int size = list.size() - 1; size >= 0; size--) {
            ResolveInfo resolveInfo = list.get(size);
            if (str == null) {
                if (this.mAppsFilter.shouldFilterApplication(this, i2, this.mSettings.getSettingBase(UserHandle.getAppId(i2)), getPackageStateInternal(resolveInfo.serviceInfo.packageName, 0), i)) {
                    zIsInstantApp = resolveInfo.serviceInfo.applicationInfo.isInstantApp();
                    if (!zIsInstantApp && str.equals(resolveInfo.serviceInfo.packageName)) {
                        if (resolveInfo.serviceInfo.splitName != null && !ArrayUtils.contains(resolveInfo.serviceInfo.applicationInfo.splitNames, resolveInfo.serviceInfo.splitName)) {
                            if (instantAppInstallerActivity() == null) {
                                if (PackageManagerService.DEBUG_INSTANT) {
                                    Slog.v("PackageManager", "No installer - not adding it to the ResolveInfolist");
                                }
                                list.remove(size);
                            } else {
                                if (PackageManagerService.DEBUG_INSTANT) {
                                    Slog.v("PackageManager", "Adding ephemeral installer to the ResolveInfo list");
                                }
                                ResolveInfo resolveInfo2 = new ResolveInfo(this.mInstantAppInstallerInfo);
                                resolveInfo2.auxiliaryInfo = new AuxiliaryResolveInfo((ComponentName) null, resolveInfo.serviceInfo.packageName, resolveInfo.serviceInfo.applicationInfo.longVersionCode, resolveInfo.serviceInfo.splitName);
                                resolveInfo2.filter = new IntentFilter();
                                resolveInfo2.resolvePackageName = resolveInfo.getComponentInfo().packageName;
                                list.set(size, resolveInfo2);
                            }
                        }
                    } else if (!zIsInstantApp || (resolveInfo.serviceInfo.flags & 1048576) == 0) {
                        list.remove(size);
                    }
                }
            } else {
                zIsInstantApp = resolveInfo.serviceInfo.applicationInfo.isInstantApp();
                if (!zIsInstantApp) {
                    if (!zIsInstantApp) {
                        list.remove(size);
                    } else {
                        list.remove(size);
                    }
                } else if (!zIsInstantApp) {
                    list.remove(size);
                } else {
                    list.remove(size);
                }
            }
        }
        return list;
    }

    private List<ResolveInfo> filterIfNotSystemUser(List<ResolveInfo> list, int i) {
        if (i == 0) {
            return list;
        }
        for (int size = CollectionUtils.size(list) - 1; size >= 0; size--) {
            if ((list.get(size).activityInfo.flags & 536870912) != 0) {
                list.remove(size);
            }
        }
        return list;
    }

    private List<ResolveInfo> maybeAddInstantAppInstaller(List<ResolveInfo> list, Intent intent, String str, long j, int i, boolean z, boolean z2) {
        boolean z3;
        ResolveInfo resolveInfo;
        String str2;
        AuxiliaryResolveInfo auxiliaryResolveInfo;
        PackageStateInternal packageStateInternal;
        if (!((j & 8388608) != 0)) {
            List<ResolveInfo> listQueryActivities = this.mComponentResolver.queryActivities(this, intent, str, 8388608 | j | 64 | 16777216, i);
            int size = listQueryActivities.size() - 1;
            while (true) {
                if (size >= 0) {
                    resolveInfo = listQueryActivities.get(size);
                    String str3 = resolveInfo.activityInfo.packageName;
                    PackageStateInternal packageStateInternal2 = this.mSettings.getPackage(str3);
                    if (!packageStateInternal2.getUserStateOrDefault(i).isInstantApp()) {
                        size--;
                    } else {
                        if (PackageManagerServiceUtils.hasAnyDomainApproval(this.mDomainVerificationManager, packageStateInternal2, intent, j, i)) {
                            if (PackageManagerService.DEBUG_INSTANT) {
                                Slog.v("PackageManager", "Instant app approved for intent; pkg: " + str3);
                            }
                            z3 = false;
                            break;
                        }
                        if (PackageManagerService.DEBUG_INSTANT) {
                            Slog.v("PackageManager", "Instant app not approved for intent; pkg: " + str3);
                        }
                        z3 = true;
                        resolveInfo = null;
                        break;
                    }
                } else {
                    z3 = false;
                    resolveInfo = null;
                    break;
                }
            }
        } else {
            z3 = false;
            resolveInfo = null;
            break;
        }
        if (z3) {
            str2 = "PackageManager";
            auxiliaryResolveInfo = null;
        } else if (resolveInfo != null) {
            str2 = "PackageManager";
            ApplicationInfo applicationInfo = resolveInfo.activityInfo.applicationInfo;
            auxiliaryResolveInfo = new AuxiliaryResolveInfo((ComponentName) null, applicationInfo.packageName, applicationInfo.longVersionCode, (String) null);
        } else {
            Trace.traceBegin(262144L, "resolveEphemeral");
            auxiliaryResolveInfo = InstantAppResolver.doInstantAppResolutionPhaseOne(this, this.mUserManager, this.mInstantAppResolverConnection, new InstantAppRequest((AuxiliaryResolveInfo) null, intent, str, (String) null, (String) null, z2, i, (Bundle) null, z, InstantAppResolver.parseDigest(intent).getDigestPrefixSecure(), UUID.randomUUID().toString()));
            Trace.traceEnd(262144L);
            str2 = "PackageManager";
        }
        if ((intent.isWebIntent() && auxiliaryResolveInfo == null) || (packageStateInternal = this.mSettings.getPackage(instantAppInstallerActivity().packageName)) == null || !PackageUserStateUtils.isEnabled(packageStateInternal.getUserStateOrDefault(r15), instantAppInstallerActivity(), 0L)) {
            return list;
        }
        ResolveInfo resolveInfo2 = new ResolveInfo(this.mInstantAppInstallerInfo);
        resolveInfo2.activityInfo = PackageInfoUtils.generateDelegateActivityInfo(instantAppInstallerActivity(), 0L, packageStateInternal.getUserStateOrDefault(r15), i);
        resolveInfo2.match = 5799936;
        resolveInfo2.filter = new IntentFilter();
        if (intent.getAction() != null) {
            resolveInfo2.filter.addAction(intent.getAction());
        }
        if (intent.getData() != null && intent.getData().getPath() != null) {
            resolveInfo2.filter.addDataPath(intent.getData().getPath(), 0);
        }
        resolveInfo2.isInstantAppAvailable = true;
        resolveInfo2.isDefault = true;
        resolveInfo2.auxiliaryInfo = auxiliaryResolveInfo;
        if (PackageManagerService.DEBUG_INSTANT) {
            Slog.v(str2, "Adding ephemeral installer to the ResolveInfo list");
        }
        list.add(resolveInfo2);
        return list;
    }

    @Override // com.android.server.pm.Computer
    public final PackageInfo generatePackageInfo(PackageStateInternal packageStateInternal, long j, int i) {
        long j2;
        Set<String> setEmptySet;
        Set<String> setEmptySet2;
        String apexModuleName;
        if (!this.mUserManager.exists(i) || packageStateInternal == null || shouldFilterApplication(packageStateInternal, Binder.getCallingUid(), i)) {
            return null;
        }
        if ((j & 8192) != 0 && packageStateInternal.isSystem()) {
            j2 = j | 4194304;
        } else {
            j2 = j;
        }
        PackageUserStateInternal userStateOrDefault = packageStateInternal.getUserStateOrDefault(i);
        AndroidPackageInternal pkg = packageStateInternal.getPkg();
        if (pkg != null) {
            int[] gidsForUid = (256 & j2) == 0 ? PackageManagerService.EMPTY_INT_ARRAY : this.mPermissionManager.getGidsForUid(UserHandle.getUid(i, packageStateInternal.getAppId()));
            long j3 = 4096 & j2;
            if (j3 == 0 || ArrayUtils.isEmpty(pkg.getPermissions())) {
                setEmptySet = Collections.emptySet();
            } else {
                setEmptySet = this.mPermissionManager.getInstalledPermissions(packageStateInternal.getPackageName());
            }
            if (j3 == 0 || ArrayUtils.isEmpty(pkg.getRequestedPermissions())) {
                setEmptySet2 = Collections.emptySet();
            } else {
                setEmptySet2 = this.mPermissionManager.getGrantedPermissions(packageStateInternal.getPackageName(), i);
            }
            PackageInfo packageInfoGenerate = PackageInfoUtils.generate(pkg, gidsForUid, j2, userStateOrDefault.getFirstInstallTimeMillis(), packageStateInternal.getLastUpdateTime(), setEmptySet, setEmptySet2, userStateOrDefault, i, packageStateInternal);
            if (packageInfoGenerate == null) {
                return null;
            }
            ApplicationInfo applicationInfo = packageInfoGenerate.applicationInfo;
            String strResolveExternalPackageName = resolveExternalPackageName(pkg);
            applicationInfo.packageName = strResolveExternalPackageName;
            packageInfoGenerate.packageName = strResolveExternalPackageName;
            if (Flags.provideInfoOfApkInApex() && (apexModuleName = packageStateInternal.getApexModuleName()) != null) {
                packageInfoGenerate.setApexPackageName(this.mApexManager.getActivePackageNameForApexModuleName(apexModuleName));
            }
            return packageInfoGenerate;
        }
        if ((4294975488L & j2) == 0 || !PackageUserStateUtils.isAvailable(userStateOrDefault, j2)) {
            return null;
        }
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = packageStateInternal.getPackageName();
        packageInfo.setLongVersionCode(packageStateInternal.getVersionCode());
        SharedUserApi sharedUserFromPackageName = this.mSettings.getSharedUserFromPackageName(packageInfo.packageName);
        packageInfo.sharedUserId = sharedUserFromPackageName != null ? sharedUserFromPackageName.getName() : null;
        packageInfo.firstInstallTime = userStateOrDefault.getFirstInstallTimeMillis();
        packageInfo.lastUpdateTime = packageStateInternal.getLastUpdateTime();
        ApplicationInfo applicationInfo2 = new ApplicationInfo();
        applicationInfo2.packageName = packageStateInternal.getPackageName();
        applicationInfo2.uid = UserHandle.getUid(i, packageStateInternal.getAppId());
        applicationInfo2.primaryCpuAbi = packageStateInternal.getPrimaryCpuAbiLegacy();
        applicationInfo2.secondaryCpuAbi = packageStateInternal.getSecondaryCpuAbiLegacy();
        applicationInfo2.volumeUuid = packageStateInternal.getVolumeUuid();
        applicationInfo2.storageUuid = StorageManager.convert(applicationInfo2.volumeUuid);
        applicationInfo2.setVersionCode(packageStateInternal.getVersionCode());
        applicationInfo2.targetSdkVersion = packageStateInternal.getTargetSdkVersion();
        applicationInfo2.flags = packageStateInternal.getFlags();
        applicationInfo2.privateFlags = packageStateInternal.getPrivateFlags();
        packageInfo.applicationInfo = PackageInfoUtils.generateDelegateApplicationInfo(applicationInfo2, j2, userStateOrDefault, i);
        packageInfo.signingInfo = packageStateInternal.getSigningInfo();
        packageInfo.signatures = PackageInfoUtils.getDeprecatedSignatures(packageInfo.signingInfo.getSigningDetails(), j2);
        if (userStateOrDefault.getArchiveState() != null) {
            packageInfo.setArchiveTimeMillis(userStateOrDefault.getArchiveState().getArchiveTimeMillis());
        }
        return packageInfo;
    }

    @Override // com.android.server.pm.Computer
    public final PackageInfo getPackageInfo(String str, long j, int i) {
        return getPackageInfoInternal(str, -1L, j, Binder.getCallingUid(), i);
    }

    @Override // com.android.server.pm.Computer
    public final PackageInfo getPackageInfoInternal(String str, long j, long j2, int i, int i2) {
        if (!this.mUserManager.exists(i2)) {
            return null;
        }
        long jUpdateFlagsForPackage = updateFlagsForPackage(j2, i2);
        enforceCrossUserPermission(Binder.getCallingUid(), i2, false, false, "get package info");
        return getPackageInfoInternalBody(str, j, jUpdateFlagsForPackage, i, i2);
    }

    protected PackageInfo getPackageInfoInternalBody(String str, long j, long j2, int i, int i2) {
        PackageStateInternal packageStateInternal;
        PackageStateInternal disabledSystemPkg;
        String strResolveInternalPackageName = resolveInternalPackageName(str, j);
        boolean z = (2097152 & j2) != 0;
        boolean z2 = (1073741824 & j2) != 0;
        if (z && (disabledSystemPkg = this.mSettings.getDisabledSystemPkg(strResolveInternalPackageName)) != null) {
            if ((!z2 && disabledSystemPkg.getPkg() != null && disabledSystemPkg.getPkg().isApex()) || filterSharedLibPackage(disabledSystemPkg, i, i2, j2) || shouldFilterApplication(disabledSystemPkg, i, i2)) {
                return null;
            }
            return generatePackageInfo(disabledSystemPkg, j2, i2);
        }
        AndroidPackage androidPackage = this.mPackages.get(strResolveInternalPackageName);
        PackageStateInternal packageStateInternal2 = this.mSettings.getPackage(strResolveInternalPackageName);
        if (z && androidPackage != null && !packageStateInternal2.isSystem()) {
            return null;
        }
        if (androidPackage != null) {
            PackageStateInternal packageStateInternal3 = getPackageStateInternal(androidPackage.getPackageName());
            if ((!z2 && androidPackage.isApex()) || filterSharedLibPackage(packageStateInternal3, i, i2, j2)) {
                return null;
            }
            if (packageStateInternal3 != null && shouldFilterApplication(packageStateInternal3, i, i2)) {
                return null;
            }
            return generatePackageInfo(packageStateInternal3, j2, i2);
        }
        if (z || (4299169792L & j2) == 0 || (packageStateInternal = this.mSettings.getPackage(strResolveInternalPackageName)) == null || filterSharedLibPackage(packageStateInternal, i, i2, j2) || shouldFilterApplication(packageStateInternal, i, i2)) {
            return null;
        }
        return generatePackageInfo(packageStateInternal, j2, i2);
    }

    @Override // com.android.server.pm.Computer
    public String[] getAllAvailablePackageNames() {
        return (String[]) this.mPackages.keySet().toArray(new String[0]);
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public final PackageStateInternal getPackageStateInternal(String str) {
        return getPackageStateInternal(str, Binder.getCallingUid());
    }

    @Override // com.android.server.pm.Computer
    public PackageStateInternal getPackageStateInternal(String str, int i) {
        return this.mSettings.getPackage(resolveInternalPackageNameInternalLocked(str, -1L, i));
    }

    @Override // com.android.server.pm.Computer
    public PackageStateInternal getPackageStateFiltered(@NonNull String str, int i, int i2) {
        PackageStateInternal packageStateInternal = this.mSettings.getPackage(resolveInternalPackageNameInternalLocked(str, -1L, i));
        if (shouldFilterApplication(packageStateInternal, i, i2)) {
            return null;
        }
        return packageStateInternal;
    }

    @Override // com.android.server.pm.Computer
    public final ParceledListSlice<PackageInfo> getInstalledPackages(long j, int i) {
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null) {
            return ParceledListSlice.emptyList();
        }
        if (!this.mUserManager.exists(i)) {
            return ParceledListSlice.emptyList();
        }
        long jUpdateFlagsForPackage = updateFlagsForPackage(j, i);
        enforceCrossUserPermission(callingUid, i, false, false, "get installed packages");
        return getInstalledPackagesBody(jUpdateFlagsForPackage, i, callingUid);
    }

    /* JADX WARN: Code duplicated, block: B:110:0x012a A[SYNTHETIC] */
    /* JADX WARN: Code duplicated, block: B:111:0x0127 A[SYNTHETIC] */
    /* JADX WARN: Code duplicated, block: B:112:0x0133 A[SYNTHETIC] */
    /* JADX WARN: Code duplicated, block: B:113:0x0130 A[SYNTHETIC] */
    /* JADX WARN: Code duplicated, block: B:81:0x0139  */
    protected ParceledListSlice<PackageInfo> getInstalledPackagesBody(long j, int i, int i2) {
        ArrayList arrayList;
        PackageStateInternal packageStateInternal;
        boolean z;
        PackageStateInternal packageStateInternal2;
        PackageInfo packageInfoGeneratePackageInfo;
        PackageStateInternal packageStateInternal3;
        PackageInfo packageInfoGeneratePackageInfo2;
        boolean z2 = (4202496 & j) != 0;
        boolean z3 = (1073741824 & j) != 0;
        boolean z4 = (2097152 & j) != 0;
        boolean z5 = (z2 || (4294967296L & j) == 0) ? false : true;
        if (z2 || z5) {
            ArrayList arrayList2 = new ArrayList(this.mSettings.getPackages().size());
            for (PackageStateInternal packageStateInternal4 : this.mSettings.getPackages().values()) {
                if (z4) {
                    if (packageStateInternal4.isSystem()) {
                        PackageStateInternal disabledSystemPkg = this.mSettings.getDisabledSystemPkg(packageStateInternal4.getPackageName());
                        if (disabledSystemPkg != null) {
                            packageStateInternal = disabledSystemPkg;
                        }
                        if (!z3 || packageStateInternal.getPkg() == null || !packageStateInternal.getPkg().isApex()) {
                            PackageUserStateInternal userStateOrDefault = packageStateInternal.getUserStateOrDefault(i);
                            if (z5 || userStateOrDefault.isInstalled() || userStateOrDefault.getArchiveState() != null) {
                                z = z3;
                                packageStateInternal2 = packageStateInternal;
                                if (filterSharedLibPackage(packageStateInternal, i2, i, j)) {
                                    z3 = z;
                                } else if (shouldFilterApplication(packageStateInternal2, i2, i)) {
                                    z3 = z;
                                } else {
                                    packageInfoGeneratePackageInfo = generatePackageInfo(packageStateInternal2, j, i);
                                    if (packageInfoGeneratePackageInfo != null) {
                                        arrayList2.add(packageInfoGeneratePackageInfo);
                                    }
                                    z3 = z;
                                }
                            }
                        }
                    }
                }
                packageStateInternal = packageStateInternal4;
                if (!z3) {
                }
                PackageUserStateInternal userStateOrDefault2 = packageStateInternal.getUserStateOrDefault(i);
                if (z5) {
                }
                z = z3;
                packageStateInternal2 = packageStateInternal;
                if (filterSharedLibPackage(packageStateInternal, i2, i, j)) {
                    z3 = z;
                } else if (shouldFilterApplication(packageStateInternal2, i2, i)) {
                    z3 = z;
                } else {
                    packageInfoGeneratePackageInfo = generatePackageInfo(packageStateInternal2, j, i);
                    if (packageInfoGeneratePackageInfo != null) {
                        arrayList2.add(packageInfoGeneratePackageInfo);
                    }
                    z3 = z;
                }
            }
            arrayList = arrayList2;
        } else {
            arrayList = new ArrayList(this.mPackages.size());
            for (AndroidPackage androidPackage : this.mPackages.values()) {
                PackageStateInternal packageStateInternal5 = getPackageStateInternal(androidPackage.getPackageName());
                if (z4) {
                    if (packageStateInternal5.isSystem()) {
                        PackageStateInternal disabledSystemPkg2 = this.mSettings.getDisabledSystemPkg(packageStateInternal5.getPackageName());
                        if (disabledSystemPkg2 != null) {
                            packageStateInternal3 = disabledSystemPkg2;
                        }
                        if (!z3 || !androidPackage.isApex()) {
                            if (!filterSharedLibPackage(packageStateInternal3, i2, i, j) && !shouldFilterApplication(packageStateInternal3, i2, i) && (packageInfoGeneratePackageInfo2 = generatePackageInfo(packageStateInternal3, j, i)) != null) {
                                arrayList.add(packageInfoGeneratePackageInfo2);
                            }
                        }
                    }
                }
                packageStateInternal3 = packageStateInternal5;
                if (!z3) {
                }
                if (!filterSharedLibPackage(packageStateInternal3, i2, i, j)) {
                    arrayList.add(packageInfoGeneratePackageInfo2);
                }
            }
        }
        return new ParceledListSlice<>(arrayList);
    }

    @Override // com.android.server.pm.Computer
    public final ResolveInfo createForwardingResolveInfoUnchecked(WatchedIntentFilter watchedIntentFilter, int i, int i2) {
        String str;
        ResolveInfo resolveInfo = new ResolveInfo();
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            boolean zIsManagedProfile = this.mUserManager.getUserInfo(i2).isManagedProfile();
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            if (zIsManagedProfile) {
                str = IntentForwarderActivity.FORWARD_INTENT_TO_MANAGED_PROFILE;
            } else {
                str = IntentForwarderActivity.FORWARD_INTENT_TO_PARENT;
            }
            ActivityInfo activityInfoCrossProfile = getActivityInfoCrossProfile(new ComponentName(androidApplication().packageName, str), 0L, i);
            if (!zIsManagedProfile) {
                activityInfoCrossProfile.showUserIcon = i2;
                resolveInfo.noResourceId = true;
            }
            resolveInfo.activityInfo = activityInfoCrossProfile;
            resolveInfo.priority = 0;
            resolveInfo.preferredOrder = 0;
            resolveInfo.match = 0;
            resolveInfo.isDefault = true;
            resolveInfo.filter = new IntentFilter(watchedIntentFilter.getIntentFilter());
            resolveInfo.targetUserId = i2;
            resolveInfo.userHandle = UserHandle.of(i);
            return resolveInfo;
        } catch (Throwable th) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th;
        }
    }

    @Override // com.android.server.pm.Computer
    public final ServiceInfo getServiceInfo(ComponentName componentName, long j, int i) {
        if (!this.mUserManager.exists(i)) {
            return null;
        }
        int callingUid = Binder.getCallingUid();
        long jUpdateFlagsForComponent = updateFlagsForComponent(j, i);
        enforceCrossUserOrProfilePermission(callingUid, i, false, false, "get service info");
        return getServiceInfoBody(componentName, jUpdateFlagsForComponent, i, callingUid);
    }

    protected ServiceInfo getServiceInfoBody(ComponentName componentName, long j, int i, int i2) {
        PackageStateInternal packageStateInternal;
        ParsedMainComponent service = this.mComponentResolver.getService(componentName);
        if (service == null) {
            return null;
        }
        AndroidPackage androidPackage = this.mPackages.get(service.getPackageName());
        if (!this.mSettings.isEnabledAndMatch(androidPackage, service, j, i) || (packageStateInternal = this.mSettings.getPackage(componentName.getPackageName())) == null || shouldFilterApplication(packageStateInternal, i2, componentName, 3, i)) {
            return null;
        }
        return PackageInfoUtils.generateServiceInfo(androidPackage, service, j, packageStateInternal.getUserStateOrDefault(i), i, packageStateInternal);
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public final SharedLibraryInfo getSharedLibraryInfo(String str, long j) {
        return this.mSharedLibraries.getSharedLibraryInfo(str, j);
    }

    @Override // com.android.server.pm.Computer
    public String getInstantAppPackageName(int i) {
        if (Process.isIsolated(i)) {
            i = getIsolatedOwner(i);
        }
        Watchable settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (!(settingBase instanceof PackageStateInternal)) {
            return null;
        }
        PackageStateInternal packageStateInternal = (PackageStateInternal) settingBase;
        if (packageStateInternal.getUserStateOrDefault(UserHandle.getUserId(i)).isInstantApp()) {
            return packageStateInternal.getPkg().getPackageName();
        }
        return null;
    }

    private int getIsolatedOwner(int i) {
        int i2 = this.mIsolatedOwners.get(i, -1);
        if (i2 == -1) {
            throw new IllegalStateException("No owner UID found for isolated UID " + i);
        }
        return i2;
    }

    @Override // com.android.server.pm.Computer
    public final String resolveExternalPackageName(AndroidPackage androidPackage) {
        if (androidPackage.getStaticSharedLibraryName() != null) {
            return androidPackage.getManifestPackageName();
        }
        return androidPackage.getPackageName();
    }

    private String resolveInternalPackageNameInternalLocked(String str, long j, int i) {
        LongSparseLongArray longSparseLongArray;
        String renamedPackageLPr = this.mSettings.getRenamedPackageLPr(str);
        if (renamedPackageLPr != null) {
            str = renamedPackageLPr;
        }
        WatchedLongSparseArray<SharedLibraryInfo> staticLibraryInfos = this.mSharedLibraries.getStaticLibraryInfos(str);
        if (staticLibraryInfos == null || staticLibraryInfos.size() <= 0) {
            return str;
        }
        SharedLibraryInfo sharedLibraryInfo = null;
        if (PackageManagerServiceUtils.isSystemOrRootOrShell(UserHandle.getAppId(i))) {
            longSparseLongArray = null;
        } else {
            longSparseLongArray = new LongSparseLongArray();
            String name = staticLibraryInfos.valueAt(0).getName();
            String[] packagesForUidInternal = getPackagesForUidInternal(i, i);
            if (packagesForUidInternal != null) {
                for (String str2 : packagesForUidInternal) {
                    PackageStateInternal packageStateInternal = this.mSettings.getPackage(str2);
                    int iIndexOf = ArrayUtils.indexOf(packageStateInternal.getUsesStaticLibraries(), name);
                    if (iIndexOf >= 0) {
                        long j2 = packageStateInternal.getUsesStaticLibrariesVersions()[iIndexOf];
                        longSparseLongArray.append(j2, j2);
                    }
                }
            }
        }
        if (longSparseLongArray != null && longSparseLongArray.size() <= 0) {
            return str;
        }
        int size = staticLibraryInfos.size();
        for (int i2 = 0; i2 < size; i2++) {
            SharedLibraryInfo sharedLibraryInfoValueAt = staticLibraryInfos.valueAt(i2);
            if (longSparseLongArray == null || longSparseLongArray.indexOfKey(sharedLibraryInfoValueAt.getLongVersion()) >= 0) {
                long longVersionCode = sharedLibraryInfoValueAt.getDeclaringPackage().getLongVersionCode();
                if (j != -1) {
                    if (longVersionCode == j) {
                        return sharedLibraryInfoValueAt.getPackageName();
                    }
                } else if (sharedLibraryInfo == null || longVersionCode > sharedLibraryInfo.getDeclaringPackage().getLongVersionCode()) {
                    sharedLibraryInfo = sharedLibraryInfoValueAt;
                }
            }
        }
        if (sharedLibraryInfo != null) {
            return sharedLibraryInfo.getPackageName();
        }
        return str;
    }

    @Override // com.android.server.pm.Computer
    public final String resolveInternalPackageName(String str, long j) {
        return resolveInternalPackageNameInternalLocked(str, j, Binder.getCallingUid());
    }

    @Override // com.android.server.pm.Computer
    public final String[] getPackagesForUid(int i) {
        return getPackagesForUidInternal(i, Binder.getCallingUid());
    }

    private String[] getPackagesForUidInternal(int i, int i2) {
        boolean z = getInstantAppPackageName(i2) != null;
        int userId = UserHandle.getUserId(i);
        if (Process.isSdkSandboxUid(i)) {
            i = getBaseSdkSandboxUid();
        }
        return getPackagesForUidInternalBody(i2, userId, UserHandle.getAppId(i), z);
    }

    protected String[] getPackagesForUidInternalBody(int i, int i2, int i3, boolean z) {
        Watchable settingBase = this.mSettings.getSettingBase(i3);
        if (settingBase instanceof SharedUserSetting) {
            if (z) {
                return null;
            }
            ArraySet<? extends PackageStateInternal> packageStates = ((SharedUserSetting) settingBase).getPackageStates();
            int size = packageStates.size();
            String[] strArr = new String[size];
            int i4 = 0;
            for (int i5 = 0; i5 < size; i5++) {
                PackageStateInternal packageStateInternalValueAt = packageStates.valueAt(i5);
                if (packageStateInternalValueAt.getUserStateOrDefault(i2).isInstalled() && !shouldFilterApplication(packageStateInternalValueAt, i, i2)) {
                    strArr[i4] = packageStateInternalValueAt.getPackageName();
                    i4++;
                }
            }
            return (String[]) ArrayUtils.trimToSize(strArr, i4);
        }
        if (settingBase instanceof PackageStateInternal) {
            PackageStateInternal packageStateInternal = (PackageStateInternal) settingBase;
            if (packageStateInternal.getUserStateOrDefault(i2).isInstalled() && !shouldFilterApplication(packageStateInternal, i, i2)) {
                return new String[]{packageStateInternal.getPackageName()};
            }
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    public final UserInfo getProfileParent(int i) {
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return this.mUserManager.getProfileParent(i);
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    private boolean areWebInstantAppsDisabled(int i) {
        return this.mWebInstantAppsDisabled.get(i);
    }

    @Override // com.android.server.pm.Computer
    public final boolean canViewInstantApps(int i, int i2) {
        if (i < 10000 || this.mContext.checkCallingOrSelfPermission("android.permission.ACCESS_INSTANT_APPS") == 0) {
            return true;
        }
        if (this.mContext.checkCallingOrSelfPermission("android.permission.VIEW_INSTANT_APPS") != 0) {
            return false;
        }
        ComponentName defaultHomeActivity = getDefaultHomeActivity(i2);
        if (defaultHomeActivity == null || !isCallerSameApp(defaultHomeActivity.getPackageName(), i)) {
            return this.mAppPredictionServicePackage != null && isCallerSameApp(this.mAppPredictionServicePackage, i);
        }
        return true;
    }

    private boolean filterStaticSharedLibPackage(@Nullable PackageStateInternal packageStateInternal, int i, int i2, long j) {
        SharedLibraryInfo sharedLibraryInfo;
        int iIndexOf;
        if (((j & 67108864) != 0 && (PackageManagerServiceUtils.isSystemOrRootOrShell(UserHandle.getAppId(i)) || checkUidPermission("android.permission.INSTALL_PACKAGES", i) == 0)) || packageStateInternal == null || packageStateInternal.getPkg() == null || !packageStateInternal.getPkg().isStaticSharedLibrary() || (sharedLibraryInfo = getSharedLibraryInfo(packageStateInternal.getPkg().getStaticSharedLibraryName(), packageStateInternal.getPkg().getStaticSharedLibraryVersion())) == null) {
            return false;
        }
        String[] packagesForUid = getPackagesForUid(UserHandle.getUid(i2, UserHandle.getAppId(i)));
        if (packagesForUid == null) {
            return true;
        }
        for (String str : packagesForUid) {
            if (packageStateInternal.getPackageName().equals(str)) {
                return false;
            }
            PackageStateInternal packageStateInternal2 = this.mSettings.getPackage(str);
            if (packageStateInternal2 != null && (iIndexOf = ArrayUtils.indexOf(packageStateInternal2.getUsesStaticLibraries(), sharedLibraryInfo.getName())) >= 0 && packageStateInternal2.getPkg().getUsesStaticLibrariesVersions()[iIndexOf] == sharedLibraryInfo.getLongVersion()) {
                return false;
            }
        }
        return true;
    }

    private boolean filterSdkLibPackage(@Nullable PackageStateInternal packageStateInternal, int i, int i2, long j) {
        SharedLibraryInfo sharedLibraryInfo;
        int iIndexOf;
        if (((j & 67108864) != 0 && (PackageManagerServiceUtils.isSystemOrRootOrShell(UserHandle.getAppId(i)) || checkUidPermission("android.permission.INSTALL_PACKAGES", i) == 0)) || packageStateInternal == null || packageStateInternal.getPkg() == null || !packageStateInternal.getPkg().isSdkLibrary() || (sharedLibraryInfo = getSharedLibraryInfo(packageStateInternal.getPkg().getSdkLibraryName(), packageStateInternal.getPkg().getSdkLibVersionMajor())) == null) {
            return false;
        }
        String[] packagesForUid = getPackagesForUid(UserHandle.getUid(i2, UserHandle.getAppId(i)));
        if (packagesForUid == null) {
            return true;
        }
        for (String str : packagesForUid) {
            if (packageStateInternal.getPackageName().equals(str)) {
                return false;
            }
            PackageStateInternal packageStateInternal2 = this.mSettings.getPackage(str);
            if (packageStateInternal2 != null && (iIndexOf = ArrayUtils.indexOf(packageStateInternal2.getUsesSdkLibraries(), sharedLibraryInfo.getName())) >= 0 && packageStateInternal2.getPkg().getUsesSdkLibrariesVersionsMajor()[iIndexOf] == sharedLibraryInfo.getLongVersion()) {
                return false;
            }
        }
        return true;
    }

    @Override // com.android.server.pm.Computer
    public final boolean filterSharedLibPackage(@Nullable PackageStateInternal packageStateInternal, int i, int i2, long j) {
        return filterStaticSharedLibPackage(packageStateInternal, i, i2, j) || filterSdkLibPackage(packageStateInternal, i, i2, j);
    }

    private boolean hasCrossUserPermission(int i, int i2, int i3, boolean z, boolean z2) {
        boolean zHasPermission = true;
        if ((!z2 && i3 == i2) || PackageManagerServiceUtils.isSystemOrRoot(i)) {
            return true;
        }
        if (z) {
            zHasPermission = hasPermission("android.permission.INTERACT_ACROSS_USERS_FULL");
        } else if (!hasPermission("android.permission.INTERACT_ACROSS_USERS_FULL") && !hasPermission("android.permission.INTERACT_ACROSS_USERS")) {
            zHasPermission = false;
        }
        if (!zHasPermission && Process.isIsolatedUid(i) && isKnownIsolatedComputeApp(i)) {
            return checkIsolatedOwnerHasPermission(i, z);
        }
        return zHasPermission;
    }

    private boolean hasNonNegativePriority(List<ResolveInfo> list) {
        return list.size() > 0 && list.get(0).priority >= 0;
    }

    private boolean hasPermission(String str) {
        return this.mContext.checkCallingOrSelfPermission(str) == 0;
    }

    private boolean hasPermission(String str, int i) {
        return this.mContext.checkPermission(str, -1, i) == 0;
    }

    private boolean checkIsolatedOwnerHasPermission(int i, boolean z) {
        int isolatedOwner = getIsolatedOwner(i);
        if (z) {
            return hasPermission("android.permission.INTERACT_ACROSS_USERS_FULL", isolatedOwner);
        }
        return hasPermission("android.permission.INTERACT_ACROSS_USERS_FULL", isolatedOwner) || hasPermission("android.permission.INTERACT_ACROSS_USERS", isolatedOwner);
    }

    @Override // com.android.server.pm.Computer
    public final boolean isCallerSameApp(String str, int i) {
        return isCallerSameApp(str, i, false);
    }

    @Override // com.android.server.pm.Computer
    public final boolean isCallerSameApp(String str, int i, boolean z) {
        if (Process.isSdkSandboxUid(i)) {
            return str != null && str.equals(this.mService.getSdkSandboxPackageName());
        }
        AndroidPackage androidPackage = this.mPackages.get(str);
        if (z && Process.isIsolated(i)) {
            i = getIsolatedOwner(i);
        }
        return androidPackage != null && UserHandle.getAppId(i) == androidPackage.getUid();
    }

    private boolean isCallerFromManagedUserOrProfile(int i) {
        DevicePolicyManagerInternal devicePolicyManagerInternal = (DevicePolicyManagerInternal) this.mInjector.getLocalService(DevicePolicyManagerInternal.class);
        return devicePolicyManagerInternal != null && devicePolicyManagerInternal.isUserOrganizationManaged(i);
    }

    @Override // com.android.server.pm.Computer
    public final boolean isComponentVisibleToInstantApp(@Nullable ComponentName componentName) {
        if (isComponentVisibleToInstantApp(componentName, 1) || isComponentVisibleToInstantApp(componentName, 3)) {
            return true;
        }
        return isComponentVisibleToInstantApp(componentName, 4);
    }

    @Override // com.android.server.pm.Computer
    public final boolean isComponentVisibleToInstantApp(@Nullable ComponentName componentName, int i) {
        if (i == 1) {
            ParsedActivity activity = this.mComponentResolver.getActivity(componentName);
            if (activity == null) {
                return false;
            }
            return ((activity.getFlags() & 1048576) != 0) && ((activity.getFlags() & 2097152) == 0);
        }
        if (i == 2) {
            ParsedActivity receiver = this.mComponentResolver.getReceiver(componentName);
            if (receiver == null) {
                return false;
            }
            return ((receiver.getFlags() & 1048576) != 0) && !((receiver.getFlags() & 2097152) == 0);
        }
        if (i == 3) {
            ParsedService service = this.mComponentResolver.getService(componentName);
            return (service == null || (service.getFlags() & 1048576) == 0) ? false : true;
        }
        if (i == 4) {
            ParsedProvider provider = this.mComponentResolver.getProvider(componentName);
            return (provider == null || (provider.getFlags() & 1048576) == 0) ? false : true;
        }
        if (i == 0) {
            return isComponentVisibleToInstantApp(componentName);
        }
        return false;
    }

    @Override // com.android.server.pm.Computer
    public final boolean isImplicitImageCaptureIntentAndNotSetByDpc(Intent intent, int i, String str, long j) {
        return intent.isImplicitImageCaptureIntent() && !isPersistentPreferredActivitySetByDpm(intent, i, str, j);
    }

    @Override // com.android.server.pm.Computer
    public final boolean isInstantApp(String str, int i) {
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, true, false, "isInstantApp");
        return isInstantAppInternal(str, i, callingUid);
    }

    @Override // com.android.server.pm.Computer
    public final boolean isInstantAppInternal(String str, int i, int i2) {
        return isInstantAppInternalBody(str, i, i2);
    }

    protected boolean isInstantAppInternalBody(String str, int i, int i2) {
        if (Process.isIsolated(i2)) {
            i2 = getIsolatedOwner(i2);
        }
        PackageStateInternal packageStateInternal = this.mSettings.getPackage(str);
        if (!(packageStateInternal != null && (isCallerSameApp(str, i2) || canViewInstantApps(i2, i) || this.mInstantAppRegistry.isInstantAccessGranted(i, UserHandle.getAppId(i2), packageStateInternal.getAppId())))) {
            return false;
        }
        return packageStateInternal.getUserStateOrDefault(i).isInstantApp();
    }

    private boolean isInstantAppResolutionAllowed(Intent intent, List<ResolveInfo> list, int i, boolean z, long j) {
        if (this.mInstantAppResolverConnection == null || instantAppInstallerActivity() == null || intent.getComponent() != null || (intent.getFlags() & Integer.MIN_VALUE) != 0 || (intent.getFlags() & 1024) != 0) {
            return false;
        }
        if (!z && intent.getPackage() != null) {
            return false;
        }
        if (!intent.isWebIntent()) {
            if ((list != null && list.size() != 0) || (intent.getFlags() & 2048) == 0) {
                return false;
            }
        } else if (intent.getData() == null || TextUtils.isEmpty(intent.getData().getHost()) || areWebInstantAppsDisabled(i)) {
            return false;
        }
        return isInstantAppResolutionAllowedBody(intent, list, i, z, j);
    }

    protected boolean isInstantAppResolutionAllowedBody(Intent intent, List<ResolveInfo> list, int i, boolean z, long j) {
        int size = list == null ? 0 : list.size();
        boolean z2 = (intent.getFlags() & 8) != 0;
        if (z2) {
            Slog.d("PackageManager", "Checking if instant app resolution allowed, resolvedActivities = " + list);
        }
        for (int i2 = 0; i2 < size; i2++) {
            ResolveInfo resolveInfo = list.get(i2);
            String str = resolveInfo.activityInfo.packageName;
            PackageStateInternal packageStateInternal = this.mSettings.getPackage(str);
            if (packageStateInternal != null) {
                if (!resolveInfo.handleAllWebDataURI && PackageManagerServiceUtils.hasAnyDomainApproval(this.mDomainVerificationManager, packageStateInternal, intent, j, i)) {
                    if (PackageManagerService.DEBUG_INSTANT) {
                        Slog.v("PackageManager", "DENY instant app; pkg: " + str + ", approved");
                    }
                    return false;
                }
                if (packageStateInternal.getUserStateOrDefault(i).isInstantApp()) {
                    if (PackageManagerService.DEBUG_INSTANT) {
                        Slog.v("PackageManager", "DENY instant app installed; pkg: " + str);
                    }
                    return false;
                }
            } else if (z2) {
                Slog.d("PackageManager", "Could not find package " + str);
            }
        }
        return true;
    }

    private boolean isPersistentPreferredActivitySetByDpm(Intent intent, int i, String str, long j) {
        List arrayList;
        PersistentPreferredIntentResolver persistentPreferredActivities = this.mSettings.getPersistentPreferredActivities(i);
        if (persistentPreferredActivities != null) {
            arrayList = persistentPreferredActivities.queryIntent(this, intent, str, (j & 65536) != 0, i);
        } else {
            arrayList = new ArrayList();
        }
        Iterator it = arrayList.iterator();
        while (it.hasNext()) {
            if (((PersistentPreferredActivity) it.next()).mIsSetByDpm) {
                return true;
            }
        }
        return false;
    }

    private boolean isRecentsAccessingChildProfiles(int i, int i2) {
        if (!((ActivityTaskManagerInternal) this.mInjector.getLocalService(ActivityTaskManagerInternal.class)).isCallerRecents(i)) {
            return false;
        }
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            int userId = UserHandle.getUserId(i);
            if (ActivityManager.getCurrentUser() != userId) {
                return false;
            }
            return this.mUserManager.isSameProfileGroup(userId, i2);
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    @Override // com.android.server.pm.Computer
    public final boolean isSameProfileGroup(int i, int i2) {
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return UserManagerService.getInstance().isSameProfileGroup(i, i2);
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    public final boolean shouldFilterApplication(@Nullable PackageStateInternal packageStateInternal, int i, @Nullable ComponentName componentName, int i2, int i3, boolean z, boolean z2) {
        int isolatedOwner;
        if (Process.isSdkSandboxUid(i)) {
            int appUidForSdkSandboxUid = Process.getAppUidForSdkSandboxUid(i);
            if (packageStateInternal != null && appUidForSdkSandboxUid == UserHandle.getUid(i3, packageStateInternal.getAppId())) {
                return false;
            }
        }
        if (!Process.isIsolated(i)) {
            isolatedOwner = i;
        } else {
            isolatedOwner = getIsolatedOwner(i);
        }
        boolean z3 = getInstantAppPackageName(isolatedOwner) != null;
        boolean z4 = packageStateInternal != null && PackageArchiver.isArchived(packageStateInternal.getUserStateOrDefault(i3));
        if (packageStateInternal == null || !(!z || PackageManagerServiceUtils.isSystemOrRootOrShell(isolatedOwner) || packageStateInternal.isHiddenUntilInstalled() || packageStateInternal.getUserStateOrDefault(i3).isInstalled() || (z4 && !z2))) {
            return z3 || z || Process.isSdkSandboxUid(isolatedOwner);
        }
        if (isCallerSameApp(packageStateInternal.getPackageName(), isolatedOwner)) {
            return false;
        }
        if (z3) {
            if (packageStateInternal.getUserStateOrDefault(i3).isInstantApp()) {
                return true;
            }
            if (componentName == null) {
                return !packageStateInternal.getPkg().isVisibleToInstantApps();
            }
            ParsedInstrumentation parsedInstrumentation = this.mInstrumentation.get(componentName);
            if (parsedInstrumentation == null || !isCallerSameApp(parsedInstrumentation.getTargetPackage(), isolatedOwner)) {
                return !isComponentVisibleToInstantApp(componentName, i2);
            }
            return false;
        }
        if (packageStateInternal.getUserStateOrDefault(i3).isInstantApp()) {
            if (canViewInstantApps(isolatedOwner, i3)) {
                return false;
            }
            if (componentName != null) {
                return true;
            }
            return !this.mInstantAppRegistry.isInstantAccessGranted(i3, UserHandle.getAppId(isolatedOwner), packageStateInternal.getAppId());
        }
        return this.mAppsFilter.shouldFilterApplication(this, isolatedOwner, this.mSettings.getSettingBase(UserHandle.getAppId(isolatedOwner)), packageStateInternal, i3);
    }

    @Override // com.android.server.pm.Computer
    public final boolean shouldFilterApplication(@Nullable PackageStateInternal packageStateInternal, int i, @Nullable ComponentName componentName, int i2, int i3, boolean z) {
        return shouldFilterApplication(packageStateInternal, i, componentName, i2, i3, z, true);
    }

    @Override // com.android.server.pm.Computer
    public final boolean shouldFilterApplication(@Nullable PackageStateInternal packageStateInternal, int i, @Nullable ComponentName componentName, int i2, int i3) {
        return shouldFilterApplication(packageStateInternal, i, componentName, i2, i3, false);
    }

    @Override // com.android.server.pm.Computer
    public final boolean shouldFilterApplication(@Nullable PackageStateInternal packageStateInternal, int i, int i2) {
        return shouldFilterApplication(packageStateInternal, i, null, 0, i2, false);
    }

    @Override // com.android.server.pm.Computer
    public final boolean shouldFilterApplication(@NonNull SharedUserSetting sharedUserSetting, int i, int i2) {
        ArraySet<? extends PackageStateInternal> packageStates = sharedUserSetting.getPackageStates();
        boolean zShouldFilterApplication = true;
        for (int size = packageStates.size() - 1; size >= 0 && zShouldFilterApplication; size--) {
            zShouldFilterApplication &= shouldFilterApplication(packageStates.valueAt(size), i, null, 0, i2, false);
        }
        return zShouldFilterApplication;
    }

    @Override // com.android.server.pm.Computer
    public final boolean shouldFilterApplicationIncludingUninstalled(@Nullable PackageStateInternal packageStateInternal, int i, int i2) {
        return shouldFilterApplication(packageStateInternal, i, null, 0, i2, true);
    }

    @Override // com.android.server.pm.Computer
    public final boolean shouldFilterApplicationIncludingUninstalledNotArchived(@Nullable PackageStateInternal packageStateInternal, int i, int i2) {
        return shouldFilterApplication(packageStateInternal, i, null, 0, i2, true, false);
    }

    @Override // com.android.server.pm.Computer
    public final boolean shouldFilterApplicationIncludingUninstalled(@NonNull SharedUserSetting sharedUserSetting, int i, int i2) {
        if (shouldFilterApplication(sharedUserSetting, i, i2)) {
            return true;
        }
        if (PackageManagerServiceUtils.isSystemOrRootOrShell(i)) {
            return false;
        }
        ArraySet<? extends PackageStateInternal> packageStates = sharedUserSetting.getPackageStates();
        for (int i3 = 0; i3 < packageStates.size(); i3++) {
            PackageStateInternal packageStateInternalValueAt = packageStates.valueAt(i3);
            if (packageStateInternalValueAt.getUserStateOrDefault(i2).isInstalled() || packageStateInternalValueAt.isHiddenUntilInstalled()) {
                return false;
            }
        }
        return true;
    }

    private int bestDomainVerificationStatus(int i, int i2) {
        if (i == 3) {
            return i2;
        }
        if (i2 == 3) {
            return i;
        }
        return (int) MathUtils.max(i, i2);
    }

    @Override // com.android.server.pm.Computer
    public final int checkUidPermission(String str, int i) {
        return this.mPermissionManager.checkUidPermission(i, str, 0);
    }

    @Override // com.android.server.pm.Computer
    public int getPackageUidInternal(String str, long j, int i, int i2) {
        PackageStateInternal packageStateInternal;
        PackageStateInternal packageStateInternal2;
        PackageStateInternal packageStateInternal3 = this.mSettings.getPackage(str);
        AndroidPackage androidPackage = this.mPackages.get(str);
        if (androidPackage != null && AndroidPackageUtils.isMatchForSystemOnly(packageStateInternal3, j) && (packageStateInternal2 = getPackageStateInternal(androidPackage.getPackageName(), i2)) != null && packageStateInternal2.getUserStateOrDefault(i).isInstalled() && !shouldFilterApplication(packageStateInternal2, i2, i)) {
            return UserHandle.getUid(i, androidPackage.getUid());
        }
        if ((4299169792L & j) != 0 && (packageStateInternal = this.mSettings.getPackage(str)) != null && PackageStateUtils.isMatch(packageStateInternal, j) && !shouldFilterApplication(packageStateInternal, i2, i)) {
            return UserHandle.getUid(i, packageStateInternal.getAppId());
        }
        return -1;
    }

    private long updateFlags(long j, int i) {
        if ((j & 786432) == 0) {
            if (this.mInjector.getUserManagerInternal().isUserUnlockingOrUnlocked(i)) {
                return j | 786432;
            }
            return j | 524288;
        }
        return j;
    }

    @Override // com.android.server.pm.Computer
    public final long updateFlagsForApplication(long j, int i) {
        return updateFlagsForPackage(j, i);
    }

    @Override // com.android.server.pm.Computer
    public final long updateFlagsForComponent(long j, int i) {
        return updateFlags(j, i);
    }

    @Override // com.android.server.pm.Computer
    public final long updateFlagsForPackage(long j, int i) {
        long j2;
        boolean z = UserHandle.getCallingUserId() == 0;
        if ((j & 4194304) != 0) {
            enforceCrossUserPermission(Binder.getCallingUid(), i, false, false, !isRecentsAccessingChildProfiles(Binder.getCallingUid(), i), "MATCH_ANY_USER flag requires INTERACT_ACROSS_USERS permission");
        } else {
            if ((8192 & j) != 0 && z && this.mUserManager.hasProfile(0)) {
                j2 = j | 4194304;
            }
            return updateFlags(j2, i);
        }
        j2 = j;
        return updateFlags(j2, i);
    }

    @Override // com.android.server.pm.Computer
    public final long updateFlagsForResolve(long j, int i, int i2, boolean z, boolean z2) {
        return updateFlagsForResolve(j, i, i2, z, false, z2);
    }

    @Override // com.android.server.pm.Computer
    public final long updateFlagsForResolve(long j, int i, int i2, boolean z, boolean z2, boolean z3) {
        long j2;
        if (safeMode() || z3) {
            j |= 1048576;
        }
        if (getInstantAppPackageName(i2) != null) {
            if (z2) {
                j |= 33554432;
            }
            j2 = j | 16777216 | 8388608;
        } else {
            boolean z4 = false;
            boolean z5 = (j & 8388608) != 0;
            if (z || (z5 && canViewInstantApps(i2, i))) {
                z4 = true;
            }
            j2 = j & (-50331649);
            if (!z4) {
                j2 &= -8388609;
            }
        }
        return updateFlagsForComponent(j2, i);
    }

    @Override // com.android.server.pm.Computer
    public final void enforceCrossUserOrProfilePermission(int i, int i2, boolean z, boolean z2, String str) {
        if (i2 < 0) {
            throw new IllegalArgumentException("Invalid userId " + i2);
        }
        if (z2) {
            PackageManagerServiceUtils.enforceShellRestriction(this.mInjector.getUserManagerInternal(), "no_debugging_features", i, i2);
        }
        int userId = UserHandle.getUserId(i);
        if (hasCrossUserPermission(i, userId, i2, z, false)) {
            return;
        }
        boolean zIsSameProfileGroup = isSameProfileGroup(userId, i2);
        if (zIsSameProfileGroup && PermissionChecker.checkPermissionForPreflight(this.mContext, "android.permission.INTERACT_ACROSS_PROFILES", -1, i, getPackage(i).getPackageName()) == 0) {
            return;
        }
        String strBuildInvalidCrossUserOrProfilePermissionMessage = buildInvalidCrossUserOrProfilePermissionMessage(i, i2, str, z, zIsSameProfileGroup);
        Slog.w("PackageManager", strBuildInvalidCrossUserOrProfilePermissionMessage);
        throw new SecurityException(strBuildInvalidCrossUserOrProfilePermissionMessage);
    }

    private static String buildInvalidCrossUserOrProfilePermissionMessage(int i, int i2, String str, boolean z, boolean z2) {
        StringBuilder sb = new StringBuilder();
        if (str != null) {
            sb.append(str);
            sb.append(": ");
        }
        sb.append("UID ");
        sb.append(i);
        sb.append(" requires ");
        sb.append("android.permission.INTERACT_ACROSS_USERS_FULL");
        if (!z) {
            sb.append(" or ");
            sb.append("android.permission.INTERACT_ACROSS_USERS");
            if (z2) {
                sb.append(" or ");
                sb.append("android.permission.INTERACT_ACROSS_PROFILES");
            }
        }
        sb.append(" to access user ");
        sb.append(i2);
        sb.append(".");
        return sb.toString();
    }

    @Override // com.android.server.pm.Computer
    public final void enforceCrossUserPermission(int i, int i2, boolean z, boolean z2, String str) {
        enforceCrossUserPermission(i, i2, z, z2, false, str);
    }

    @Override // com.android.server.pm.Computer
    public final void enforceCrossUserPermission(int i, int i2, boolean z, boolean z2, boolean z3, String str) {
        if (i2 < 0) {
            throw new IllegalArgumentException("Invalid userId " + i2);
        }
        if (z2) {
            PackageManagerServiceUtils.enforceShellRestriction(this.mInjector.getUserManagerInternal(), "no_debugging_features", i, i2);
        }
        if (hasCrossUserPermission(i, UserHandle.getUserId(i), i2, z, z3)) {
            return;
        }
        String strBuildInvalidCrossUserPermissionMessage = buildInvalidCrossUserPermissionMessage(i, i2, str, z);
        Slog.w("PackageManager", strBuildInvalidCrossUserPermissionMessage);
        throw new SecurityException(strBuildInvalidCrossUserPermissionMessage);
    }

    private static String buildInvalidCrossUserPermissionMessage(int i, int i2, String str, boolean z) {
        StringBuilder sb = new StringBuilder();
        if (str != null) {
            sb.append(str);
            sb.append(": ");
        }
        sb.append("UID ");
        sb.append(i);
        sb.append(" requires ");
        sb.append("android.permission.INTERACT_ACROSS_USERS_FULL");
        if (!z) {
            sb.append(" or ");
            sb.append("android.permission.INTERACT_ACROSS_USERS");
        }
        sb.append(" to access user ");
        sb.append(i2);
        sb.append(".");
        return sb.toString();
    }

    @Override // com.android.server.pm.Computer
    public SigningDetails getSigningDetails(@NonNull String str) {
        AndroidPackage androidPackage = this.mPackages.get(str);
        if (androidPackage == null) {
            return null;
        }
        return androidPackage.getSigningDetails();
    }

    @Override // com.android.server.pm.Computer
    public SigningDetails getSigningDetails(int i) {
        Watchable settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (settingBase != null) {
            if (settingBase instanceof SharedUserSetting) {
                return ((SharedUserSetting) settingBase).signatures.mSigningDetails;
            }
            if (settingBase instanceof PackageStateInternal) {
                return ((PackageStateInternal) settingBase).getSigningDetails();
            }
        }
        return SigningDetails.UNKNOWN;
    }

    @Override // com.android.server.pm.Computer
    public boolean filterAppAccess(AndroidPackage androidPackage, int i, int i2) {
        return shouldFilterApplicationIncludingUninstalled(getPackageStateInternal(androidPackage.getPackageName()), i, i2);
    }

    @Override // com.android.server.pm.Computer
    public boolean filterAppAccess(String str, int i, int i2, boolean z) {
        return shouldFilterApplication(getPackageStateInternal(str), i, null, 0, i2, z);
    }

    @Override // com.android.server.pm.Computer
    public boolean filterAppAccess(int i, int i2) {
        if (Process.isSdkSandboxUid(i)) {
            return (i2 == i || Process.getAppUidForSdkSandboxUid(i) == i) ? false : true;
        }
        int userId = UserHandle.getUserId(i);
        Watchable settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (settingBase == null) {
            return true;
        }
        if (settingBase instanceof SharedUserSetting) {
            return shouldFilterApplicationIncludingUninstalled((SharedUserSetting) settingBase, i2, userId);
        }
        if (settingBase instanceof PackageStateInternal) {
            return shouldFilterApplicationIncludingUninstalled((PackageStateInternal) settingBase, i2, userId);
        }
        return true;
    }

    @Override // com.android.server.pm.Computer
    public void dump(int i, FileDescriptor fileDescriptor, PrintWriter printWriter, DumpState dumpState) {
        Collection<? extends PackageStateInternal> collectionValues;
        String targetPackageName = dumpState.getTargetPackageName();
        PackageStateInternal packageStateInternal = this.mSettings.getPackage(targetPackageName);
        dumpState.isCheckIn();
        if (targetPackageName != null && packageStateInternal == null && !isApexPackage(targetPackageName)) {
        }
        switch (i) {
            case 1:
                this.mSharedLibraries.dump(printWriter, dumpState);
                break;
            case 512:
                this.mSettings.dumpReadMessages(printWriter, dumpState);
                break;
            case 4096:
                this.mSettings.dumpPreferred(printWriter, dumpState, targetPackageName);
                break;
            case 8192:
                printWriter.flush();
                BufferedOutputStream bufferedOutputStream = new BufferedOutputStream(new FileOutputStream(fileDescriptor));
                TypedXmlSerializer typedXmlSerializerNewFastSerializer = Xml.newFastSerializer();
                try {
                    typedXmlSerializerNewFastSerializer.setOutput(bufferedOutputStream, StandardCharsets.UTF_8.name());
                    typedXmlSerializerNewFastSerializer.startDocument((String) null, true);
                    typedXmlSerializerNewFastSerializer.setFeature("http://xmlpull.org/v1/doc/features.html#indent-output", true);
                    this.mSettings.writePreferredActivitiesLPr(typedXmlSerializerNewFastSerializer, 0, dumpState.isFullPreferred());
                    typedXmlSerializerNewFastSerializer.endDocument();
                    typedXmlSerializerNewFastSerializer.flush();
                } catch (IOException e) {
                    printWriter.println("Failed writing: " + e);
                    return;
                } catch (IllegalArgumentException e2) {
                    printWriter.println("Failed writing: " + e2);
                    return;
                } catch (IllegalStateException e3) {
                    printWriter.println("Failed writing: " + e3);
                    return;
                }
                break;
            case 32768:
                if (dumpState.onTitlePrinted()) {
                    printWriter.println();
                }
                printWriter.println("Database versions:");
                this.mSettings.dumpVersionLPr(new IndentingPrintWriter(printWriter, "  "));
                break;
            case 262144:
                android.util.IndentingPrintWriter indentingPrintWriter = new android.util.IndentingPrintWriter(printWriter);
                if (dumpState.onTitlePrinted()) {
                    printWriter.println();
                }
                indentingPrintWriter.println("Domain verification status:");
                indentingPrintWriter.increaseIndent();
                try {
                    this.mDomainVerificationManager.printState(this, indentingPrintWriter, targetPackageName, -1);
                } catch (Exception e4) {
                    printWriter.println("Failure printing domain verification information");
                    Slog.e("PackageManager", "Failure printing domain verification information", e4);
                }
                indentingPrintWriter.decreaseIndent();
                break;
            case 524288:
                if (dumpState.onTitlePrinted()) {
                    printWriter.println();
                }
                IndentingPrintWriter indentingPrintWriter2 = new IndentingPrintWriter(printWriter, "  ", 120);
                indentingPrintWriter2.println();
                indentingPrintWriter2.println("Frozen packages:");
                indentingPrintWriter2.increaseIndent();
                if (this.mFrozenPackages.size() == 0) {
                    indentingPrintWriter2.println("(none)");
                } else {
                    for (int i2 = 0; i2 < this.mFrozenPackages.size(); i2++) {
                        indentingPrintWriter2.print("package=");
                        indentingPrintWriter2.print(this.mFrozenPackages.keyAt(i2));
                        indentingPrintWriter2.print(", refCounts=");
                        indentingPrintWriter2.println(this.mFrozenPackages.valueAt(i2));
                    }
                }
                indentingPrintWriter2.decreaseIndent();
                break;
            case 1048576:
                IndentingPrintWriter indentingPrintWriter3 = new IndentingPrintWriter(printWriter, "  ");
                if (dumpState.onTitlePrinted()) {
                    printWriter.println();
                }
                indentingPrintWriter3.println("Dexopt state:");
                indentingPrintWriter3.increaseIndent();
                DexOptHelper.dumpDexoptState(indentingPrintWriter3, targetPackageName);
                indentingPrintWriter3.decreaseIndent();
                break;
            case 2097152:
                IndentingPrintWriter indentingPrintWriter4 = new IndentingPrintWriter(printWriter, "  ");
                if (dumpState.onTitlePrinted()) {
                    printWriter.println();
                }
                indentingPrintWriter4.println("Compiler stats:");
                indentingPrintWriter4.increaseIndent();
                if (packageStateInternal != null) {
                    collectionValues = Collections.singletonList(packageStateInternal);
                } else {
                    collectionValues = this.mSettings.getPackages().values();
                }
                Iterator<? extends PackageStateInternal> it = collectionValues.iterator();
                while (it.hasNext()) {
                    AndroidPackageInternal pkg = it.next().getPkg();
                    if (pkg != null) {
                        String packageName = pkg.getPackageName();
                        indentingPrintWriter4.println("[" + packageName + "]");
                        indentingPrintWriter4.increaseIndent();
                        CompilerStats.PackageStats packageStats = this.mCompilerStats.getPackageStats(packageName);
                        if (packageStats == null) {
                            indentingPrintWriter4.println("(No recorded stats)");
                        } else {
                            packageStats.dump(indentingPrintWriter4);
                        }
                        indentingPrintWriter4.decreaseIndent();
                    }
                }
                break;
            case 33554432:
                if (targetPackageName == null || isApexPackage(targetPackageName)) {
                    this.mApexManager.dump(printWriter);
                    dumpApex(printWriter, targetPackageName);
                }
                break;
            case 67108864:
                this.mAppsFilter.dumpQueries(printWriter, packageStateInternal != null ? Integer.valueOf(packageStateInternal.getAppId()) : null, dumpState, this.mUserManager.getUserIds(), new QuadFunction() { // from class: com.android.server.pm.ComputerEngine$$ExternalSyntheticLambda2
                    public final Object apply(Object obj, Object obj2, Object obj3, Object obj4) {
                        return this.f$0.getPackagesForUidInternalBody(((Integer) obj).intValue(), ((Integer) obj2).intValue(), ((Integer) obj3).intValue(), ((Boolean) obj4).booleanValue());
                    }
                });
                break;
        }
    }

    private void generateApexPackageInfo(@NonNull List<PackageStateInternal> list, @NonNull List<PackageStateInternal> list2, @NonNull List<PackageStateInternal> list3, @NonNull List<PackageStateInternal> list4) {
        for (AndroidPackage androidPackage : this.mPackages.values()) {
            String packageName = androidPackage.getPackageName();
            PackageStateInternal packageStateInternal = this.mSettings.getPackage(packageName);
            if (androidPackage.isApex() && packageStateInternal != null) {
                list.add(packageStateInternal);
                if (!packageStateInternal.isUpdatedSystemApp()) {
                    list3.add(packageStateInternal);
                } else {
                    PackageStateInternal disabledSystemPkg = this.mSettings.getDisabledSystemPkg(packageName);
                    list4.add(disabledSystemPkg);
                    list2.add(disabledSystemPkg);
                }
            }
        }
    }

    private void dumpApex(PrintWriter printWriter, String str) {
        IndentingPrintWriter indentingPrintWriter = new IndentingPrintWriter(printWriter, "  ", 120);
        ArrayList arrayList = new ArrayList();
        ArrayList arrayList2 = new ArrayList();
        ArrayList arrayList3 = new ArrayList();
        ArrayList arrayList4 = new ArrayList();
        generateApexPackageInfo(arrayList, arrayList2, arrayList3, arrayList4);
        indentingPrintWriter.println("Active APEX packages:");
        dumpApexPackageStates(arrayList, true, str, indentingPrintWriter);
        indentingPrintWriter.println("Inactive APEX packages:");
        dumpApexPackageStates(arrayList2, false, str, indentingPrintWriter);
        indentingPrintWriter.println("Factory APEX packages:");
        dumpApexPackageStates(arrayList3, true, str, indentingPrintWriter);
        dumpApexPackageStates(arrayList4, false, str, indentingPrintWriter);
    }

    private static void dumpApexPackageStates(List<PackageStateInternal> list, boolean z, @Nullable String str, IndentingPrintWriter indentingPrintWriter) {
        indentingPrintWriter.println();
        indentingPrintWriter.increaseIndent();
        int size = list.size();
        for (int i = 0; i < size; i++) {
            PackageStateInternal packageStateInternal = list.get(i);
            AndroidPackageInternal pkg = packageStateInternal.getPkg();
            if (str == null || str.equals(pkg.getPackageName())) {
                indentingPrintWriter.println(pkg.getPackageName());
                indentingPrintWriter.increaseIndent();
                indentingPrintWriter.println("Version: " + pkg.getLongVersionCode());
                indentingPrintWriter.println("Path: " + pkg.getBaseApkPath());
                indentingPrintWriter.println("IsActive: " + z);
                indentingPrintWriter.println("IsFactory: " + (packageStateInternal.isUpdatedSystemApp() ^ true));
                indentingPrintWriter.println("ApplicationInfo: ");
                indentingPrintWriter.increaseIndent();
                AndroidPackageUtils.generateAppInfoWithoutState(pkg).dump(new PrintWriterPrinter(indentingPrintWriter), "");
                indentingPrintWriter.decreaseIndent();
                indentingPrintWriter.decreaseIndent();
            }
        }
        indentingPrintWriter.decreaseIndent();
        indentingPrintWriter.println();
    }

    /* JADX WARN: Not found block with instruction: 0x019d: MOVE (r2v5 ?? I:??[int, float, boolean, short, byte, char, OBJECT, ARRAY]) A[DONT_GENERATE, REMOVE] */
    protected PackageManagerService.FindPreferredActivityBodyResult findPreferredActivityBody(Intent intent, String str, long j, List<ResolveInfo> list, boolean z, boolean z2, boolean z3, int i, boolean z4, int i2, boolean z5) {
        List listQueryIntent;
        int i3;
        long j2;
        PackageManagerService.FindPreferredActivityBodyResult findPreferredActivityBodyResult = new PackageManagerService.FindPreferredActivityBodyResult();
        long jUpdateFlagsForResolve = updateFlagsForResolve(j, i, i2, false, isImplicitImageCaptureIntentAndNotSetByDpc(intent, i, str, j));
        Intent intentUpdateIntentForResolve = PackageManagerServiceUtils.updateIntentForResolve(intent);
        findPreferredActivityBodyResult.mPreferredResolveInfo = findPersistentPreferredActivity(intentUpdateIntentForResolve, str, jUpdateFlagsForResolve, list, z3, i);
        if (findPreferredActivityBodyResult.mPreferredResolveInfo != null) {
            return findPreferredActivityBodyResult;
        }
        PreferredIntentResolver preferredActivities = this.mSettings.getPreferredActivities(i);
        if (z3) {
            Slog.v("PackageManager", "Looking for preferred activities...");
        }
        if (preferredActivities != null) {
            listQueryIntent = preferredActivities.queryIntent(this, intentUpdateIntentForResolve, str, (65536 & jUpdateFlagsForResolve) != 0, i);
        } else {
            listQueryIntent = null;
        }
        if (listQueryIntent != null && listQueryIntent.size() > 0) {
            if (z3) {
                Slog.v("PackageManager", "Figuring out best match...");
            }
            int size = list.size();
            int i4 = 0;
            for (int i5 = 0; i5 < size; i5++) {
                ResolveInfo resolveInfo = list.get(i5);
                if (z3) {
                    Slog.v("PackageManager", "Match for " + resolveInfo.activityInfo + ": 0x" + Integer.toHexString(resolveInfo.match));
                }
                if (resolveInfo.match > i4) {
                    i4 = resolveInfo.match;
                }
            }
            if (z3) {
                Slog.v("PackageManager", "Best match: 0x" + Integer.toHexString(i4));
            }
            int i6 = i4 & 268369920;
            int size2 = listQueryIntent.size();
            int i7 = 0;
            while (i7 < size2) {
                PreferredActivity preferredActivity = (PreferredActivity) listQueryIntent.get(i7);
                List list2 = listQueryIntent;
                if (z3) {
                    StringBuilder sb = new StringBuilder();
                    sb.append("Checking PreferredActivity ds=");
                    sb.append(preferredActivity.countDataSchemes() > 0 ? preferredActivity.getDataScheme(0) : "<none>");
                    sb.append("\n  component=");
                    sb.append(preferredActivity.mPref.mComponent);
                    Slog.v("PackageManager", sb.toString());
                    preferredActivity.dump(new LogPrinter(2, "PackageManager", 3), "  ");
                }
                if (preferredActivity.mPref.mMatch != i6) {
                    if (!z3) {
                        i3 = size;
                        j2 = jUpdateFlagsForResolve;
                    } else {
                        Slog.v("PackageManager", "Skipping bad match " + Integer.toHexString(preferredActivity.mPref.mMatch));
                        i3 = size;
                        j2 = jUpdateFlagsForResolve;
                    }
                } else if (!z || preferredActivity.mPref.mAlways) {
                    ActivityInfo activityInfo = getActivityInfo(preferredActivity.mPref.mComponent, jUpdateFlagsForResolve | 512 | 524288 | 262144, i);
                    if (z3) {
                        Slog.v("PackageManager", "Found preferred activity:");
                        if (activityInfo == null) {
                            Slog.v("PackageManager", "  null");
                        } else {
                            activityInfo.dump(new LogPrinter(2, "PackageManager", 3), "  ");
                        }
                    }
                    boolean z6 = isHomeIntent(intentUpdateIntentForResolve) && !z5;
                    boolean z7 = (z6 || z4) ? false : true;
                    if (activityInfo == null) {
                        if (z7) {
                            Slog.w("PackageManager", "Removing dangling preferred activity: " + preferredActivity.mPref.mComponent);
                            preferredActivities.removeFilter(preferredActivity);
                            findPreferredActivityBodyResult.mChanged = true;
                            i3 = size;
                            j2 = jUpdateFlagsForResolve;
                        } else {
                            i3 = size;
                            j2 = jUpdateFlagsForResolve;
                        }
                    } else {
                        int i8 = 0;
                        while (true) {
                            if (i8 >= size) {
                                i3 = size;
                                j2 = jUpdateFlagsForResolve;
                                break;
                            }
                            ResolveInfo resolveInfo2 = list.get(i8);
                            i3 = size;
                            j2 = jUpdateFlagsForResolve;
                            if (!resolveInfo2.activityInfo.applicationInfo.packageName.equals(activityInfo.applicationInfo.packageName) || !resolveInfo2.activityInfo.name.equals(activityInfo.name)) {
                                i8++;
                                size = i3;
                                jUpdateFlagsForResolve = j2;
                            } else {
                                if (z2 && z7) {
                                    preferredActivities.removeFilter(preferredActivity);
                                    findPreferredActivityBodyResult.mChanged = true;
                                    break;
                                }
                                if (z && !preferredActivity.mPref.sameSet(list, z6, i)) {
                                    if (preferredActivity.mPref.isSuperset(list, z6)) {
                                        if (z7) {
                                            PreferredActivity preferredActivity2 = new PreferredActivity(preferredActivity, preferredActivity.mPref.mMatch, preferredActivity.mPref.discardObsoleteComponents(list), preferredActivity.mPref.mComponent, preferredActivity.mPref.mAlways);
                                            preferredActivities.removeFilter(preferredActivity);
                                            preferredActivities.addFilter((PackageDataSnapshot) this, preferredActivity2);
                                            findPreferredActivityBodyResult.mChanged = true;
                                        }
                                    } else {
                                        boolean z8 = "android.intent.action.MAIN".equals(intentUpdateIntentForResolve.getAction()) && intentUpdateIntentForResolve.hasCategory("android.intent.category.HOME");
                                        if (!Flags.improveHomeAppBehavior() || !z8) {
                                            if (z7) {
                                                Slog.i("PackageManager", "Result set changed, dropping preferred activity for " + intentUpdateIntentForResolve + " type " + str);
                                                preferredActivities.removeFilter(preferredActivity);
                                                preferredActivities.addFilter((PackageDataSnapshot) this, new PreferredActivity((WatchedIntentFilter) preferredActivity, preferredActivity.mPref.mMatch, (ComponentName[]) null, preferredActivity.mPref.mComponent, false));
                                                findPreferredActivityBodyResult.mChanged = true;
                                            }
                                            findPreferredActivityBodyResult.mPreferredResolveInfo = null;
                                            return findPreferredActivityBodyResult;
                                        }
                                    }
                                }
                                if (z3) {
                                    Slog.v("PackageManager", "Returning preferred activity: " + resolveInfo2.activityInfo.packageName + SliceClientPermissions.SliceAuthority.DELIMITER + resolveInfo2.activityInfo.name);
                                }
                                findPreferredActivityBodyResult.mPreferredResolveInfo = resolveInfo2;
                                return findPreferredActivityBodyResult;
                            }
                        }
                    }
                } else {
                    if (z3) {
                        Slog.v("PackageManager", "Skipping mAlways=false entry");
                    }
                    i3 = size;
                    j2 = jUpdateFlagsForResolve;
                }
                i7++;
                listQueryIntent = list2;
                i6 = i6;
                size = i3;
                size2 = size2;
                jUpdateFlagsForResolve = j2;
            }
        }
        return findPreferredActivityBodyResult;
    }

    private static boolean isHomeIntent(Intent intent) {
        return "android.intent.action.MAIN".equals(intent.getAction()) && intent.hasCategory("android.intent.category.HOME") && intent.hasCategory("android.intent.category.DEFAULT");
    }

    @Override // com.android.server.pm.Computer
    public final PackageManagerService.FindPreferredActivityBodyResult findPreferredActivityInternal(Intent intent, String str, long j, List<ResolveInfo> list, boolean z, boolean z2, boolean z3, int i, boolean z4) {
        return findPreferredActivityBody(intent, str, j, list, z, z2, z3, i, z4, Binder.getCallingUid(), android.provider.Settings.Global.getInt(this.mContext.getContentResolver(), "device_provisioned", 0) == 1);
    }

    @Override // com.android.server.pm.Computer
    public final ResolveInfo findPersistentPreferredActivity(Intent intent, String str, long j, List<ResolveInfo> list, boolean z, int i) {
        List listQueryIntent;
        int size = list.size();
        PersistentPreferredIntentResolver persistentPreferredActivities = this.mSettings.getPersistentPreferredActivities(i);
        if (z) {
            Slog.v("PackageManager", "Looking for persistent preferred activities...");
        }
        if (persistentPreferredActivities != null) {
            listQueryIntent = persistentPreferredActivities.queryIntent(this, intent, str, (j & 65536) != 0, i);
        } else {
            listQueryIntent = null;
        }
        if (listQueryIntent != null && listQueryIntent.size() > 0) {
            int size2 = listQueryIntent.size();
            for (int i2 = 0; i2 < size2; i2++) {
                PersistentPreferredActivity persistentPreferredActivity = (PersistentPreferredActivity) listQueryIntent.get(i2);
                if (z) {
                    StringBuilder sb = new StringBuilder();
                    sb.append("Checking PersistentPreferredActivity ds=");
                    sb.append(persistentPreferredActivity.countDataSchemes() > 0 ? persistentPreferredActivity.getDataScheme(0) : "<none>");
                    sb.append("\n  component=");
                    sb.append(persistentPreferredActivity.mComponent);
                    Slog.v("PackageManager", sb.toString());
                    persistentPreferredActivity.dump(new LogPrinter(2, "PackageManager", 3), "  ");
                }
                ActivityInfo activityInfo = getActivityInfo(persistentPreferredActivity.mComponent, j | 512, i);
                if (z) {
                    Slog.v("PackageManager", "Found persistent preferred activity:");
                    if (activityInfo == null) {
                        Slog.v("PackageManager", "  null");
                    } else {
                        activityInfo.dump(new LogPrinter(2, "PackageManager", 3), "  ");
                    }
                }
                if (activityInfo != null) {
                    for (int i3 = 0; i3 < size; i3++) {
                        ResolveInfo resolveInfo = list.get(i3);
                        if (resolveInfo.activityInfo.applicationInfo.packageName.equals(activityInfo.applicationInfo.packageName) && resolveInfo.activityInfo.name.equals(activityInfo.name)) {
                            if (z) {
                                Slog.v("PackageManager", "Returning persistent preferred activity: " + resolveInfo.activityInfo.packageName + SliceClientPermissions.SliceAuthority.DELIMITER + resolveInfo.activityInfo.name);
                            }
                            return resolveInfo;
                        }
                    }
                }
            }
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    public PreferredIntentResolver getPreferredActivities(int i) {
        return this.mSettings.getPreferredActivities(i);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ArrayMap<String, ? extends PackageStateInternal> getPackageStates() {
        return this.mSettings.getPackages();
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ArrayMap<String, ? extends PackageStateInternal> getDisabledSystemPackageStates() {
        return this.mSettings.getDisabledSystemPackages();
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public String getRenamedPackage(@NonNull String str) {
        return this.mSettings.getRenamedPackageLPr(str);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public WatchedArrayMap<String, WatchedLongSparseArray<SharedLibraryInfo>> getSharedLibraries() {
        return this.mSharedLibraries.getAll();
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ArraySet<String> getNotifyPackagesForReplacedReceived(@NonNull String[] strArr) {
        int callingUid = Binder.getCallingUid();
        int userId = UserHandle.getUserId(callingUid);
        ArraySet<String> arraySet = new ArraySet<>();
        for (String str : strArr) {
            if (!shouldFilterApplication(getPackageStateInternal(str), callingUid, userId)) {
                arraySet.add(str);
            }
        }
        return arraySet;
    }

    @Override // com.android.server.pm.Computer
    public int getPackageStartability(boolean z, @NonNull String str, int i, int i2) {
        boolean zIsCeStorageUnlocked = StorageManager.isCeStorageUnlocked(i2);
        PackageStateInternal packageStateInternal = getPackageStateInternal(str);
        if (packageStateInternal == null || shouldFilterApplication(packageStateInternal, i, i2) || !packageStateInternal.getUserStateOrDefault(i2).isInstalled()) {
            return 1;
        }
        if (z && !packageStateInternal.isSystem()) {
            return 2;
        }
        if (this.mFrozenPackages.containsKey(str)) {
            return 3;
        }
        if (zIsCeStorageUnlocked || AndroidPackageUtils.isEncryptionAware(packageStateInternal.getPkg())) {
            return 0;
        }
        if (CVT_EN_LAUNCH_HOME_SELECTOR && ((Boolean) CtvManagerInternal.callGeneric(14, "ContainPackage", true, new Object[]{"thirdPartHome", str})).booleanValue()) {
            Slog.i("PackageManager", "enforce return PACKAGE_STARTABILITY_OK");
            return 0;
        }
        return 4;
    }

    @Override // com.android.server.pm.Computer
    public boolean isPackageAvailable(String str, int i) {
        PackageUserStateInternal userStateOrDefault;
        if (!this.mUserManager.exists(i)) {
            return false;
        }
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, false, false, "is package available");
        PackageStateInternal packageStateInternal = getPackageStateInternal(str);
        if (packageStateInternal == null || packageStateInternal.getPkg() == null || shouldFilterApplication(packageStateInternal, callingUid, i) || (userStateOrDefault = packageStateInternal.getUserStateOrDefault(i)) == null) {
            return false;
        }
        return PackageUserStateUtils.isAvailable(userStateOrDefault, 0L);
    }

    @Override // com.android.server.pm.Computer
    public boolean isApexPackage(String str) {
        AndroidPackage androidPackage = this.mPackages.get(str);
        return androidPackage != null && androidPackage.isApex();
    }

    @Override // com.android.server.pm.Computer
    public String[] currentToCanonicalPackageNames(String[] strArr) {
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null) {
            return strArr;
        }
        String[] strArr2 = new String[strArr.length];
        int userId = UserHandle.getUserId(callingUid);
        boolean zCanViewInstantApps = canViewInstantApps(callingUid, userId);
        for (int length = strArr.length - 1; length >= 0; length--) {
            PackageStateInternal packageStateInternal = getPackageStateInternal(strArr[length]);
            boolean z = false;
            if (packageStateInternal != null && packageStateInternal.getRealName() != null && (!packageStateInternal.getUserStateOrDefault(userId).isInstantApp() || zCanViewInstantApps || this.mInstantAppRegistry.isInstantAccessGranted(userId, UserHandle.getAppId(callingUid), packageStateInternal.getAppId()))) {
                z = true;
            }
            strArr2[length] = z ? packageStateInternal.getRealName() : strArr[length];
        }
        return strArr2;
    }

    @Override // com.android.server.pm.Computer
    public String[] canonicalToCurrentPackageNames(String[] strArr) {
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null) {
            return strArr;
        }
        String[] strArr2 = new String[strArr.length];
        int userId = UserHandle.getUserId(callingUid);
        boolean zCanViewInstantApps = canViewInstantApps(callingUid, userId);
        for (int length = strArr.length - 1; length >= 0; length--) {
            String renamedPackage = getRenamedPackage(strArr[length]);
            boolean z = false;
            if (renamedPackage != null) {
                PackageStateInternal packageStateInternal = getPackageStateInternal(strArr[length]);
                if (!(packageStateInternal != null && packageStateInternal.getUserStateOrDefault(userId).isInstantApp()) || zCanViewInstantApps || this.mInstantAppRegistry.isInstantAccessGranted(userId, UserHandle.getAppId(callingUid), packageStateInternal.getAppId())) {
                    z = true;
                }
            }
            if (!z) {
                renamedPackage = strArr[length];
            }
            strArr2[length] = renamedPackage;
        }
        return strArr2;
    }

    @Override // com.android.server.pm.Computer
    public int[] getPackageGids(@NonNull String str, long j, int i) {
        if (!this.mUserManager.exists(i)) {
            return null;
        }
        int callingUid = Binder.getCallingUid();
        long jUpdateFlagsForPackage = updateFlagsForPackage(j, i);
        enforceCrossUserPermission(callingUid, i, false, false, "getPackageGids");
        PackageStateInternal packageStateInternal = getPackageStateInternal(str);
        if (packageStateInternal == null) {
            return null;
        }
        if (packageStateInternal.getPkg() != null && AndroidPackageUtils.isMatchForSystemOnly(packageStateInternal, jUpdateFlagsForPackage) && packageStateInternal.getUserStateOrDefault(i).isInstalled() && !shouldFilterApplication(packageStateInternal, callingUid, i)) {
            return this.mPermissionManager.getGidsForUid(UserHandle.getUid(i, packageStateInternal.getAppId()));
        }
        if ((4299169792L & jUpdateFlagsForPackage) == 0 || !PackageStateUtils.isMatch(packageStateInternal, jUpdateFlagsForPackage) || shouldFilterApplication(packageStateInternal, callingUid, i)) {
            return null;
        }
        return this.mPermissionManager.getGidsForUid(UserHandle.getUid(i, packageStateInternal.getAppId()));
    }

    @Override // com.android.server.pm.Computer
    public int getTargetSdkVersion(@NonNull String str) {
        PackageStateInternal packageStateInternal = getPackageStateInternal(str);
        if (packageStateInternal == null || packageStateInternal.getPkg() == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal, Binder.getCallingUid(), UserHandle.getCallingUserId())) {
            return -1;
        }
        return packageStateInternal.getPkg().getTargetSdkVersion();
    }

    @Override // com.android.server.pm.Computer
    public boolean activitySupportsIntentAsUser(@NonNull ComponentName componentName, @NonNull ComponentName componentName2, @NonNull Intent intent, String str, int i) {
        PackageStateInternal packageStateInternal;
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, false, false, "activitySupportsIntentAsUser");
        if (componentName2.equals(componentName)) {
            return true;
        }
        ParsedActivity activity = this.mComponentResolver.getActivity(componentName2);
        if (activity == null || (packageStateInternal = getPackageStateInternal(componentName2.getPackageName())) == null || shouldFilterApplication(packageStateInternal, callingUid, componentName2, 1, i, true)) {
            return false;
        }
        for (int i2 = 0; i2 < activity.getIntents().size(); i2++) {
            if (((ParsedIntentInfo) activity.getIntents().get(i2)).getIntentFilter().match(intent.getAction(), str, intent.getScheme(), intent.getData(), intent.getCategories(), "PackageManager") >= 0) {
                return true;
            }
        }
        return false;
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public ActivityInfo getReceiverInfo(@NonNull ComponentName componentName, long j, int i) {
        PackageStateInternal packageStateInternal;
        if (!this.mUserManager.exists(i)) {
            return null;
        }
        int callingUid = Binder.getCallingUid();
        long jUpdateFlagsForComponent = updateFlagsForComponent(j, i);
        enforceCrossUserPermission(callingUid, i, false, false, "get receiver info");
        ParsedActivity receiver = this.mComponentResolver.getReceiver(componentName);
        if (receiver == null || (packageStateInternal = getPackageStateInternal(receiver.getPackageName())) == null || packageStateInternal.getPkg() == null || !PackageStateUtils.isEnabledAndMatches(packageStateInternal, (ParsedMainComponent) receiver, jUpdateFlagsForComponent, i) || shouldFilterApplication(packageStateInternal, callingUid, componentName, 2, i)) {
            return null;
        }
        return PackageInfoUtils.generateActivityInfo(packageStateInternal.getPkg(), receiver, jUpdateFlagsForComponent, packageStateInternal.getUserStateOrDefault(i), i, packageStateInternal);
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public ParceledListSlice<SharedLibraryInfo> getSharedLibraries(@NonNull String str, long j, int i) {
        ArrayList arrayList;
        ArrayList arrayList2;
        if (!this.mUserManager.exists(i)) {
            return null;
        }
        Preconditions.checkArgumentNonnegative(i, "userId must be >= 0");
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null) {
            return null;
        }
        long jUpdateFlagsForPackage = updateFlagsForPackage(j, i);
        boolean z = this.mContext.checkCallingOrSelfPermission("android.permission.INSTALL_PACKAGES") == 0 || this.mContext.checkCallingOrSelfPermission("android.permission.DELETE_PACKAGES") == 0 || canRequestPackageInstalls(str, callingUid, i, false) || this.mContext.checkCallingOrSelfPermission("android.permission.REQUEST_DELETE_PACKAGES") == 0 || this.mContext.checkCallingOrSelfPermission("android.permission.ACCESS_SHARED_LIBRARIES") == 0;
        WatchedArrayMap<String, WatchedLongSparseArray<SharedLibraryInfo>> sharedLibraries = getSharedLibraries();
        int size = sharedLibraries.size();
        ArrayList arrayList3 = null;
        int i2 = 0;
        while (i2 < size) {
            WatchedLongSparseArray<SharedLibraryInfo> watchedLongSparseArrayValueAt = sharedLibraries.valueAt(i2);
            if (watchedLongSparseArrayValueAt == null) {
                i2 = i2;
                size = size;
                sharedLibraries = sharedLibraries;
            } else {
                int size2 = watchedLongSparseArrayValueAt.size();
                ArrayList arrayList4 = arrayList3;
                int i3 = 0;
                while (i3 < size2) {
                    SharedLibraryInfo sharedLibraryInfoValueAt = watchedLongSparseArrayValueAt.valueAt(i3);
                    if (!z && (sharedLibraryInfoValueAt.isStatic() || sharedLibraryInfoValueAt.isSdk())) {
                        break;
                        break;
                    }
                    long jClearCallingIdentity = Binder.clearCallingIdentity();
                    VersionedPackage declaringPackage = sharedLibraryInfoValueAt.getDeclaringPackage();
                    try {
                        int i4 = size2;
                        int i5 = i3;
                        int i6 = i2;
                        WatchedLongSparseArray<SharedLibraryInfo> watchedLongSparseArray = watchedLongSparseArrayValueAt;
                        int i7 = size;
                        WatchedArrayMap<String, WatchedLongSparseArray<SharedLibraryInfo>> watchedArrayMap = sharedLibraries;
                        if (getPackageInfoInternal(declaringPackage.getPackageName(), declaringPackage.getLongVersionCode(), jUpdateFlagsForPackage | 67108864, Binder.getCallingUid(), i) == null) {
                            Binder.restoreCallingIdentity(jClearCallingIdentity);
                        } else {
                            Binder.restoreCallingIdentity(jClearCallingIdentity);
                            String path = sharedLibraryInfoValueAt.getPath();
                            String packageName = sharedLibraryInfoValueAt.getPackageName();
                            List allCodePaths = sharedLibraryInfoValueAt.getAllCodePaths();
                            String name = sharedLibraryInfoValueAt.getName();
                            long longVersion = sharedLibraryInfoValueAt.getLongVersion();
                            int type = sharedLibraryInfoValueAt.getType();
                            if (sharedLibraryInfoValueAt.getDependencies() == null) {
                                arrayList = null;
                            } else {
                                arrayList = new ArrayList(sharedLibraryInfoValueAt.getDependencies());
                            }
                            SharedLibraryInfo sharedLibraryInfo = new SharedLibraryInfo(path, packageName, allCodePaths, name, longVersion, type, declaringPackage, arrayList, sharedLibraryInfoValueAt.isNative(), getPackagesUsingSharedLibrary(sharedLibraryInfoValueAt, jUpdateFlagsForPackage, callingUid, i));
                            if (arrayList4 != null) {
                                arrayList2 = arrayList4;
                            } else {
                                arrayList2 = new ArrayList();
                            }
                            arrayList2.add(sharedLibraryInfo);
                            arrayList4 = arrayList2;
                        }
                        i3 = i5 + 1;
                        size2 = i4;
                        i2 = i6;
                        watchedLongSparseArrayValueAt = watchedLongSparseArray;
                        size = i7;
                        sharedLibraries = watchedArrayMap;
                    } catch (Throwable th) {
                        Binder.restoreCallingIdentity(jClearCallingIdentity);
                        throw th;
                    }
                }
                arrayList3 = arrayList4;
            }
            i2++;
            size = size;
            sharedLibraries = sharedLibraries;
        }
        if (arrayList3 != null) {
            return new ParceledListSlice<>(arrayList3);
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    public boolean canRequestPackageInstalls(@NonNull String str, int i, int i2, boolean z) {
        AndroidPackage androidPackage;
        int packageUidInternal = getPackageUidInternal(str, 0L, i2, i);
        if (i != packageUidInternal && !PackageManagerServiceUtils.isSystemOrRoot(i)) {
            throw new SecurityException("Caller uid " + i + " does not own package " + str);
        }
        if (isInstantAppInternal(str, i2, 1000) || (androidPackage = this.mPackages.get(str)) == null || androidPackage.getTargetSdkVersion() < 26) {
            return false;
        }
        if (androidPackage.getRequestedPermissions().contains("android.permission.REQUEST_INSTALL_PACKAGES")) {
            return !isInstallDisabledForPackage(str, packageUidInternal, i2);
        }
        if (!z) {
            Slog.e("PackageManager", "Need to declare android.permission.REQUEST_INSTALL_PACKAGES to call this api");
            return false;
        }
        throw new SecurityException("Need to declare android.permission.REQUEST_INSTALL_PACKAGES to call this api");
    }

    @Override // com.android.server.pm.Computer
    public final boolean isInstallDisabledForPackage(@NonNull String str, int i, int i2) {
        if (this.mUserManager.hasUserRestriction("no_install_unknown_sources", i2) || this.mUserManager.hasUserRestriction("no_install_unknown_sources_globally", i2)) {
            return true;
        }
        return (this.mExternalSourcesPolicy == null || this.mExternalSourcesPolicy.getPackageTrustedToInstallApps(str, i) == 0) ? false : true;
    }

    @Override // com.android.server.pm.Computer
    public Pair<List<VersionedPackage>, List<Boolean>> getPackagesUsingSharedLibrary(@NonNull SharedLibraryInfo sharedLibraryInfo, long j, int i, int i2) {
        ArrayMap<String, ? extends PackageStateInternal> packageStates = getPackageStates();
        int size = packageStates.size();
        ArrayList arrayList = null;
        ArrayList arrayList2 = null;
        for (int i3 = 0; i3 < size; i3++) {
            PackageStateInternal packageStateInternalValueAt = packageStates.valueAt(i3);
            if (packageStateInternalValueAt != null && PackageUserStateUtils.isAvailable(packageStateInternalValueAt.getUserStateOrDefault(i2), j)) {
                String name = sharedLibraryInfo.getName();
                if (sharedLibraryInfo.isStatic() || sharedLibraryInfo.isSdk()) {
                    String[] usesStaticLibraries = sharedLibraryInfo.isStatic() ? packageStateInternalValueAt.getUsesStaticLibraries() : packageStateInternalValueAt.getUsesSdkLibraries();
                    long[] usesStaticLibrariesVersions = sharedLibraryInfo.isStatic() ? packageStateInternalValueAt.getUsesStaticLibrariesVersions() : packageStateInternalValueAt.getUsesSdkLibrariesVersionsMajor();
                    boolean[] usesSdkLibrariesOptional = sharedLibraryInfo.isSdk() ? packageStateInternalValueAt.getUsesSdkLibrariesOptional() : null;
                    int iIndexOf = ArrayUtils.indexOf(usesStaticLibraries, name);
                    if (iIndexOf >= 0 && usesStaticLibrariesVersions[iIndexOf] == sharedLibraryInfo.getLongVersion() && !shouldFilterApplication(packageStateInternalValueAt, i, i2)) {
                        if (arrayList == null) {
                            arrayList = new ArrayList();
                        }
                        if (arrayList2 == null) {
                            arrayList2 = new ArrayList();
                        }
                        String packageName = packageStateInternalValueAt.getPackageName();
                        if (packageStateInternalValueAt.getPkg() != null && packageStateInternalValueAt.getPkg().isStaticSharedLibrary()) {
                            packageName = packageStateInternalValueAt.getPkg().getManifestPackageName();
                        }
                        arrayList.add(new VersionedPackage(packageName, packageStateInternalValueAt.getVersionCode()));
                        arrayList2.add(Boolean.valueOf(usesSdkLibrariesOptional != null && usesSdkLibrariesOptional[iIndexOf]));
                    }
                } else if (packageStateInternalValueAt.getPkg() != null && ((ArrayUtils.contains(packageStateInternalValueAt.getPkg().getUsesLibraries(), name) || ArrayUtils.contains(packageStateInternalValueAt.getPkg().getUsesOptionalLibraries(), name)) && !shouldFilterApplication(packageStateInternalValueAt, i, i2))) {
                    if (arrayList == null) {
                        arrayList = new ArrayList();
                    }
                    arrayList.add(new VersionedPackage(packageStateInternalValueAt.getPackageName(), packageStateInternalValueAt.getVersionCode()));
                }
            }
        }
        return new Pair<>(arrayList, arrayList2);
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public ParceledListSlice<SharedLibraryInfo> getDeclaredSharedLibraries(@NonNull String str, long j, int i) {
        int i2;
        int i3;
        int i4;
        WatchedLongSparseArray<SharedLibraryInfo> watchedLongSparseArray;
        int i5;
        ArrayList arrayList;
        this.mContext.enforceCallingOrSelfPermission("android.permission.ACCESS_SHARED_LIBRARIES", "getDeclaredSharedLibraries");
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, true, false, "getDeclaredSharedLibraries");
        Preconditions.checkNotNull(str, "packageName cannot be null");
        Preconditions.checkArgumentNonnegative(i, "userId must be >= 0");
        if (!this.mUserManager.exists(i) || getInstantAppPackageName(callingUid) != null) {
            return null;
        }
        WatchedArrayMap<String, WatchedLongSparseArray<SharedLibraryInfo>> sharedLibraries = getSharedLibraries();
        int size = sharedLibraries.size();
        ArrayList arrayList2 = null;
        int i6 = 0;
        while (i6 < size) {
            WatchedLongSparseArray<SharedLibraryInfo> watchedLongSparseArrayValueAt = sharedLibraries.valueAt(i6);
            if (watchedLongSparseArrayValueAt == null) {
                i2 = i6;
            } else {
                int size2 = watchedLongSparseArrayValueAt.size();
                ArrayList arrayList3 = arrayList2;
                int i7 = 0;
                while (i7 < size2) {
                    SharedLibraryInfo sharedLibraryInfoValueAt = watchedLongSparseArrayValueAt.valueAt(i7);
                    VersionedPackage declaringPackage = sharedLibraryInfoValueAt.getDeclaringPackage();
                    if (!Objects.equals(declaringPackage.getPackageName(), str)) {
                        i3 = size2;
                        i4 = i7;
                        watchedLongSparseArray = watchedLongSparseArrayValueAt;
                        i5 = i6;
                    } else {
                        long jClearCallingIdentity = Binder.clearCallingIdentity();
                        try {
                            i3 = size2;
                            i4 = i7;
                            watchedLongSparseArray = watchedLongSparseArrayValueAt;
                            i5 = i6;
                            if (getPackageInfoInternal(declaringPackage.getPackageName(), declaringPackage.getLongVersionCode(), j | 67108864, Binder.getCallingUid(), i) == null) {
                                Binder.restoreCallingIdentity(jClearCallingIdentity);
                            } else {
                                Binder.restoreCallingIdentity(jClearCallingIdentity);
                                SharedLibraryInfo sharedLibraryInfo = new SharedLibraryInfo(sharedLibraryInfoValueAt.getPath(), sharedLibraryInfoValueAt.getPackageName(), sharedLibraryInfoValueAt.getAllCodePaths(), sharedLibraryInfoValueAt.getName(), sharedLibraryInfoValueAt.getLongVersion(), sharedLibraryInfoValueAt.getType(), sharedLibraryInfoValueAt.getDeclaringPackage(), (List) getPackagesUsingSharedLibrary(sharedLibraryInfoValueAt, j, callingUid, i).first, sharedLibraryInfoValueAt.getDependencies() == null ? null : new ArrayList(sharedLibraryInfoValueAt.getDependencies()), sharedLibraryInfoValueAt.isNative());
                                if (arrayList3 != null) {
                                    arrayList = arrayList3;
                                } else {
                                    arrayList = new ArrayList();
                                }
                                arrayList.add(sharedLibraryInfo);
                                arrayList3 = arrayList;
                            }
                        } catch (Throwable th) {
                            Binder.restoreCallingIdentity(jClearCallingIdentity);
                            throw th;
                        }
                    }
                    i7 = i4 + 1;
                    watchedLongSparseArrayValueAt = watchedLongSparseArray;
                    i6 = i5;
                    size2 = i3;
                }
                i2 = i6;
                arrayList2 = arrayList3;
            }
            i6 = i2 + 1;
        }
        if (arrayList2 != null) {
            return new ParceledListSlice<>(arrayList2);
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public ProviderInfo getProviderInfo(@NonNull ComponentName componentName, long j, int i) {
        PackageStateInternal packageStateInternal;
        PackageUserStateInternal userStateOrDefault;
        ApplicationInfo applicationInfoGenerateApplicationInfo;
        if (!this.mUserManager.exists(i)) {
            return null;
        }
        int callingUid = Binder.getCallingUid();
        long jUpdateFlagsForComponent = updateFlagsForComponent(j, i);
        enforceCrossUserPermission(callingUid, i, false, false, "get provider info");
        ParsedProvider provider = this.mComponentResolver.getProvider(componentName);
        if (provider == null || (packageStateInternal = getPackageStateInternal(provider.getPackageName())) == null || packageStateInternal.getPkg() == null || !PackageStateUtils.isEnabledAndMatches(packageStateInternal, (ParsedMainComponent) provider, jUpdateFlagsForComponent, i) || shouldFilterApplication(packageStateInternal, callingUid, componentName, 4, i) || (applicationInfoGenerateApplicationInfo = PackageInfoUtils.generateApplicationInfo(packageStateInternal.getPkg(), jUpdateFlagsForComponent, (userStateOrDefault = packageStateInternal.getUserStateOrDefault(i)), i, packageStateInternal)) == null) {
            return null;
        }
        return PackageInfoUtils.generateProviderInfo(packageStateInternal.getPkg(), provider, jUpdateFlagsForComponent, userStateOrDefault, applicationInfoGenerateApplicationInfo, i, packageStateInternal);
    }

    @Override // com.android.server.pm.Computer
    public ArrayMap<String, String> getSystemSharedLibraryNamesAndPaths() {
        WatchedArrayMap<String, WatchedLongSparseArray<SharedLibraryInfo>> sharedLibraries = getSharedLibraries();
        ArrayMap<String, String> arrayMap = new ArrayMap<>();
        int size = sharedLibraries.size();
        for (int i = 0; i < size; i++) {
            WatchedLongSparseArray<SharedLibraryInfo> watchedLongSparseArrayValueAt = sharedLibraries.valueAt(i);
            if (watchedLongSparseArrayValueAt != null) {
                int size2 = watchedLongSparseArrayValueAt.size();
                for (int i2 = 0; i2 < size2; i2++) {
                    SharedLibraryInfo sharedLibraryInfoValueAt = watchedLongSparseArrayValueAt.valueAt(i2);
                    if (!sharedLibraryInfoValueAt.isStatic()) {
                        arrayMap.put(sharedLibraryInfoValueAt.getName(), sharedLibraryInfoValueAt.getPath());
                        break;
                    }
                    PackageStateInternal packageStateInternal = getPackageStateInternal(sharedLibraryInfoValueAt.getPackageName());
                    if (packageStateInternal != null && !filterSharedLibPackage(packageStateInternal, Binder.getCallingUid(), UserHandle.getUserId(Binder.getCallingUid()), 67108864L)) {
                        arrayMap.put(sharedLibraryInfoValueAt.getName(), sharedLibraryInfoValueAt.getPath());
                        break;
                    }
                }
            }
        }
        return arrayMap;
    }

    @Override // com.android.server.pm.Computer
    public PackageStateInternal getPackageStateForInstalledAndFiltered(@NonNull String str, int i, int i2) {
        PackageStateInternal packageStateInternal = getPackageStateInternal(str);
        if (packageStateInternal == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal, i, i2)) {
            return null;
        }
        return packageStateInternal;
    }

    @Override // com.android.server.pm.Computer
    public int checkSignatures(@NonNull String str, @NonNull String str2, int i) {
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, false, false, "checkSignatures");
        AndroidPackage androidPackage = this.mPackages.get(str);
        AndroidPackage androidPackage2 = this.mPackages.get(str2);
        PackageStateInternal packageStateInternal = androidPackage == null ? null : getPackageStateInternal(androidPackage.getPackageName());
        PackageStateInternal packageStateInternal2 = androidPackage2 != null ? getPackageStateInternal(androidPackage2.getPackageName()) : null;
        if (androidPackage == null || packageStateInternal == null || androidPackage2 == null || packageStateInternal2 == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal, callingUid, i) || shouldFilterApplicationIncludingUninstalled(packageStateInternal2, callingUid, i)) {
            return -4;
        }
        return checkSignaturesInternal(androidPackage.getSigningDetails(), androidPackage2.getSigningDetails());
    }

    @Override // com.android.server.pm.Computer
    public int checkUidSignatures(int i, int i2) {
        int callingUid = Binder.getCallingUid();
        int userId = UserHandle.getUserId(callingUid);
        SigningDetails signingDetailsAndFilterAccess = getSigningDetailsAndFilterAccess(i, callingUid, userId);
        SigningDetails signingDetailsAndFilterAccess2 = getSigningDetailsAndFilterAccess(i2, callingUid, userId);
        if (signingDetailsAndFilterAccess == null || signingDetailsAndFilterAccess2 == null) {
            return -4;
        }
        return checkSignaturesInternal(signingDetailsAndFilterAccess, signingDetailsAndFilterAccess2);
    }

    @Override // com.android.server.pm.Computer
    public int checkUidSignaturesForAllUsers(int i, int i2) {
        int callingUid = Binder.getCallingUid();
        int userId = UserHandle.getUserId(i);
        int userId2 = UserHandle.getUserId(i2);
        enforceCrossUserPermission(callingUid, userId, false, false, "checkUidSignaturesForAllUsers");
        enforceCrossUserPermission(callingUid, userId2, false, false, "checkUidSignaturesForAllUsers");
        SigningDetails signingDetailsAndFilterAccess = getSigningDetailsAndFilterAccess(i, callingUid, userId);
        SigningDetails signingDetailsAndFilterAccess2 = getSigningDetailsAndFilterAccess(i2, callingUid, userId2);
        if (signingDetailsAndFilterAccess == null || signingDetailsAndFilterAccess2 == null) {
            return -4;
        }
        return checkSignaturesInternal(signingDetailsAndFilterAccess, signingDetailsAndFilterAccess2);
    }

    private SigningDetails getSigningDetailsAndFilterAccess(int i, int i2, int i3) {
        SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (settingBase == null) {
            return null;
        }
        if (settingBase instanceof SharedUserSetting) {
            SharedUserSetting sharedUserSetting = (SharedUserSetting) settingBase;
            if (shouldFilterApplicationIncludingUninstalled(sharedUserSetting, i2, i3)) {
                return null;
            }
            return sharedUserSetting.signatures.mSigningDetails;
        }
        if (!(settingBase instanceof PackageSetting)) {
            return null;
        }
        PackageSetting packageSetting = (PackageSetting) settingBase;
        if (shouldFilterApplicationIncludingUninstalled(packageSetting, i2, i3)) {
            return null;
        }
        return packageSetting.getSigningDetails();
    }

    private int checkSignaturesInternal(SigningDetails signingDetails, SigningDetails signingDetails2) {
        Signature[] signatures;
        Signature[] signatures2;
        if (signingDetails == null) {
            if (signingDetails2 == null) {
                return 1;
            }
            return -1;
        }
        if (signingDetails2 == null) {
            return -2;
        }
        int iCompareSignatures = PackageManagerServiceUtils.compareSignatures(signingDetails, signingDetails2);
        if (iCompareSignatures == 0) {
            return iCompareSignatures;
        }
        if (signingDetails.hasPastSigningCertificates() || signingDetails2.hasPastSigningCertificates()) {
            if (signingDetails.hasPastSigningCertificates()) {
                signatures = new Signature[]{signingDetails.getPastSigningCertificates()[0]};
            } else {
                signatures = signingDetails.getSignatures();
            }
            if (signingDetails2.hasPastSigningCertificates()) {
                signatures2 = new Signature[]{signingDetails2.getPastSigningCertificates()[0]};
            } else {
                signatures2 = signingDetails2.getSignatures();
            }
            return PackageManagerServiceUtils.compareSignatureArrays(signatures, signatures2);
        }
        return iCompareSignatures;
    }

    @Override // com.android.server.pm.Computer
    public boolean hasSigningCertificate(@NonNull String str, @NonNull byte[] bArr, int i) {
        AndroidPackage androidPackage = this.mPackages.get(str);
        if (androidPackage == null) {
            return false;
        }
        int callingUid = Binder.getCallingUid();
        int userId = UserHandle.getUserId(callingUid);
        PackageStateInternal packageStateInternal = getPackageStateInternal(androidPackage.getPackageName());
        if (packageStateInternal == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal, callingUid, userId)) {
            return false;
        }
        switch (i) {
            case 0:
                return androidPackage.getSigningDetails().hasCertificate(bArr);
            case 1:
                return androidPackage.getSigningDetails().hasSha256Certificate(bArr);
            default:
                return false;
        }
    }

    @Override // com.android.server.pm.Computer
    public boolean hasUidSigningCertificate(int i, @NonNull byte[] bArr, int i2) {
        int callingUid = Binder.getCallingUid();
        SigningDetails signingDetailsAndFilterAccess = getSigningDetailsAndFilterAccess(i, callingUid, UserHandle.getUserId(callingUid));
        if (signingDetailsAndFilterAccess == null) {
            return false;
        }
        switch (i2) {
            case 0:
                return signingDetailsAndFilterAccess.hasCertificate(bArr);
            case 1:
                return signingDetailsAndFilterAccess.hasSha256Certificate(bArr);
            default:
                return false;
        }
    }

    @Override // com.android.server.pm.Computer
    public List<String> getAllPackages() {
        PackageManagerServiceUtils.enforceSystemOrRootOrShell("getAllPackages is limited to privileged callers");
        int callingUid = Binder.getCallingUid();
        int userId = UserHandle.getUserId(callingUid);
        if (canViewInstantApps(callingUid, userId)) {
            return new ArrayList(this.mPackages.keySet());
        }
        String instantAppPackageName = getInstantAppPackageName(callingUid);
        ArrayList arrayList = new ArrayList();
        if (instantAppPackageName != null) {
            for (AndroidPackage androidPackage : this.mPackages.values()) {
                if (androidPackage.isVisibleToInstantApps()) {
                    arrayList.add(androidPackage.getPackageName());
                }
            }
        } else {
            for (AndroidPackage androidPackage2 : this.mPackages.values()) {
                PackageStateInternal packageStateInternal = getPackageStateInternal(androidPackage2.getPackageName());
                if (packageStateInternal == null || !packageStateInternal.getUserStateOrDefault(userId).isInstantApp() || this.mInstantAppRegistry.isInstantAccessGranted(userId, UserHandle.getAppId(callingUid), packageStateInternal.getAppId())) {
                    arrayList.add(androidPackage2.getPackageName());
                }
            }
        }
        return arrayList;
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public String getNameForUid(int i) {
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null) {
            return null;
        }
        if (Process.isSdkSandboxUid(i)) {
            i = getBaseSdkSandboxUid();
        }
        int userId = UserHandle.getUserId(callingUid);
        if (isKnownIsolatedComputeApp(i)) {
            try {
                i = getIsolatedOwner(i);
            } catch (IllegalStateException e) {
                Slog.wtf("PackageManager", "Expected isolated uid " + i + " to have an owner", e);
            }
        }
        SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (settingBase instanceof SharedUserSetting) {
            SharedUserSetting sharedUserSetting = (SharedUserSetting) settingBase;
            if (shouldFilterApplicationIncludingUninstalled(sharedUserSetting, callingUid, userId)) {
                return null;
            }
            return sharedUserSetting.name + ":" + sharedUserSetting.mAppId;
        }
        if (!(settingBase instanceof PackageSetting)) {
            return null;
        }
        PackageSetting packageSetting = (PackageSetting) settingBase;
        if (shouldFilterApplicationIncludingUninstalled(packageSetting, callingUid, userId)) {
            return null;
        }
        return packageSetting.getPackageName();
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public String[] getNamesForUids(int[] iArr) {
        if (iArr == null || iArr.length == 0) {
            return null;
        }
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null) {
            return null;
        }
        int userId = UserHandle.getUserId(callingUid);
        String[] strArr = new String[iArr.length];
        for (int length = iArr.length - 1; length >= 0; length--) {
            int isolatedOwner = iArr[length];
            if (Process.isSdkSandboxUid(isolatedOwner)) {
                isolatedOwner = getBaseSdkSandboxUid();
            }
            if (isKnownIsolatedComputeApp(isolatedOwner)) {
                try {
                    isolatedOwner = getIsolatedOwner(isolatedOwner);
                } catch (IllegalStateException e) {
                    Slog.wtf("PackageManager", "Expected isolated uid " + isolatedOwner + " to have an owner", e);
                }
            }
            SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(isolatedOwner));
            if (settingBase instanceof SharedUserSetting) {
                SharedUserSetting sharedUserSetting = (SharedUserSetting) settingBase;
                if (shouldFilterApplicationIncludingUninstalled(sharedUserSetting, callingUid, userId)) {
                    strArr[length] = null;
                } else {
                    strArr[length] = "shared:" + sharedUserSetting.name;
                }
            } else if (settingBase instanceof PackageSetting) {
                PackageSetting packageSetting = (PackageSetting) settingBase;
                if (shouldFilterApplicationIncludingUninstalled(packageSetting, callingUid, userId)) {
                    strArr[length] = null;
                } else {
                    strArr[length] = packageSetting.getPackageName();
                }
            } else {
                strArr[length] = null;
            }
        }
        return strArr;
    }

    @Override // com.android.server.pm.Computer
    public int getUidForSharedUser(@NonNull String str) {
        SharedUserSetting sharedUserFromId;
        if (str == null) {
            return -1;
        }
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null || (sharedUserFromId = this.mSettings.getSharedUserFromId(str)) == null || shouldFilterApplicationIncludingUninstalled(sharedUserFromId, callingUid, UserHandle.getUserId(callingUid))) {
            return -1;
        }
        return sharedUserFromId.mAppId;
    }

    @Override // com.android.server.pm.Computer
    public int getFlagsForUid(int i) {
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null) {
            return 0;
        }
        if (Process.isSdkSandboxUid(i)) {
            i = getBaseSdkSandboxUid();
        }
        int userId = UserHandle.getUserId(callingUid);
        SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (settingBase instanceof SharedUserSetting) {
            SharedUserSetting sharedUserSetting = (SharedUserSetting) settingBase;
            if (shouldFilterApplicationIncludingUninstalled(sharedUserSetting, callingUid, userId)) {
                return 0;
            }
            return sharedUserSetting.getFlags();
        }
        if (!(settingBase instanceof PackageSetting)) {
            return 0;
        }
        PackageSetting packageSetting = (PackageSetting) settingBase;
        if (shouldFilterApplicationIncludingUninstalled(packageSetting, callingUid, userId)) {
            return 0;
        }
        return packageSetting.getFlags();
    }

    @Override // com.android.server.pm.Computer
    public int getPrivateFlagsForUid(int i) {
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null) {
            return 0;
        }
        if (Process.isSdkSandboxUid(i)) {
            i = getBaseSdkSandboxUid();
        }
        int userId = UserHandle.getUserId(callingUid);
        SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (settingBase instanceof SharedUserSetting) {
            SharedUserSetting sharedUserSetting = (SharedUserSetting) settingBase;
            if (shouldFilterApplicationIncludingUninstalled(sharedUserSetting, callingUid, userId)) {
                return 0;
            }
            return sharedUserSetting.getPrivateFlags();
        }
        if (!(settingBase instanceof PackageSetting)) {
            return 0;
        }
        PackageSetting packageSetting = (PackageSetting) settingBase;
        if (shouldFilterApplicationIncludingUninstalled(packageSetting, callingUid, userId)) {
            return 0;
        }
        return packageSetting.getPrivateFlags();
    }

    @Override // com.android.server.pm.Computer
    public boolean isUidPrivileged(int i) {
        if (getInstantAppPackageName(Binder.getCallingUid()) != null) {
            return false;
        }
        if (Process.isSdkSandboxUid(i)) {
            i = getBaseSdkSandboxUid();
        }
        SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (settingBase instanceof SharedUserSetting) {
            ArraySet<? extends PackageStateInternal> packageStates = ((SharedUserSetting) settingBase).getPackageStates();
            int size = packageStates.size();
            for (int i2 = 0; i2 < size; i2++) {
                if (packageStates.valueAt(i2).isPrivileged()) {
                    return true;
                }
            }
        } else if (settingBase instanceof PackageSetting) {
            return ((PackageSetting) settingBase).isPrivileged();
        }
        return false;
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public String[] getAppOpPermissionPackages(@NonNull String str, int i) {
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, false, false, "getAppOpPermissionPackages");
        if (str == null || getInstantAppPackageName(callingUid) != null || !this.mUserManager.exists(i)) {
            return EmptyArray.STRING;
        }
        ArraySet arraySet = new ArraySet(this.mPermissionManager.getAppOpPermissionPackages(str));
        for (int size = arraySet.size() - 1; size >= 0; size--) {
            if (shouldFilterApplicationIncludingUninstalled(this.mSettings.getPackage((String) arraySet.valueAt(size)), callingUid, i)) {
                arraySet.removeAt(size);
            }
        }
        return (String[]) arraySet.toArray(new String[arraySet.size()]);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ParceledListSlice<PackageInfo> getPackagesHoldingPermissions(@NonNull String[] strArr, long j, int i) {
        if (!this.mUserManager.exists(i)) {
            return ParceledListSlice.emptyList();
        }
        long jUpdateFlagsForPackage = updateFlagsForPackage(j, i);
        enforceCrossUserPermission(Binder.getCallingUid(), i, true, false, "get packages holding permissions");
        boolean z = (4299169792L & jUpdateFlagsForPackage) != 0;
        ArrayList<PackageInfo> arrayList = new ArrayList<>();
        boolean[] zArr = new boolean[strArr.length];
        for (PackageStateInternal packageStateInternal : getPackageStates().values()) {
            if (packageStateInternal.getPkg() != null || z) {
                addPackageHoldingPermissions(arrayList, packageStateInternal, strArr, zArr, jUpdateFlagsForPackage, i);
            }
        }
        return new ParceledListSlice<>(arrayList);
    }

    private void addPackageHoldingPermissions(ArrayList<PackageInfo> arrayList, PackageStateInternal packageStateInternal, String[] strArr, boolean[] zArr, long j, int i) {
        PackageInfo packageInfoGeneratePackageInfo;
        int i2 = 0;
        for (int i3 = 0; i3 < strArr.length; i3++) {
            if (this.mPermissionManager.checkPermission(packageStateInternal.getPackageName(), strArr[i3], "default:0", i) == 0) {
                zArr[i3] = true;
                i2++;
            } else {
                zArr[i3] = false;
            }
        }
        if (i2 != 0 && (packageInfoGeneratePackageInfo = generatePackageInfo(packageStateInternal, j, i)) != null) {
            if ((j & 4096) == 0) {
                if (i2 == strArr.length) {
                    packageInfoGeneratePackageInfo.requestedPermissions = strArr;
                } else {
                    packageInfoGeneratePackageInfo.requestedPermissions = new String[i2];
                    int i4 = 0;
                    for (int i5 = 0; i5 < strArr.length; i5++) {
                        if (zArr[i5]) {
                            packageInfoGeneratePackageInfo.requestedPermissions[i4] = strArr[i5];
                            i4++;
                        }
                    }
                }
            }
            arrayList.add(packageInfoGeneratePackageInfo);
        }
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public List<ApplicationInfo> getInstalledApplications(long j, int i, int i2, boolean z) {
        ArrayList arrayList;
        long j2;
        ApplicationInfo applicationInfoGenerateApplicationInfoFromSettings;
        ApplicationInfo applicationInfoGenerateApplicationInfo;
        if (getInstantAppPackageName(i2) != null) {
            return Collections.emptyList();
        }
        if (!this.mUserManager.exists(i)) {
            return Collections.emptyList();
        }
        long jUpdateFlagsForApplication = updateFlagsForApplication(j, i);
        boolean z2 = (4202496 & jUpdateFlagsForApplication) != 0;
        boolean z3 = (1073741824 & jUpdateFlagsForApplication) != 0;
        boolean z4 = (z2 || (4294967296L & jUpdateFlagsForApplication) == 0) ? false : true;
        if (!z) {
            enforceCrossUserPermission(i2, i, false, false, "get installed application info");
        }
        ArrayMap<String, ? extends PackageStateInternal> packageStates = getPackageStates();
        if (z2 || z4) {
            arrayList = new ArrayList(packageStates.size());
            for (PackageStateInternal packageStateInternal : packageStates.values()) {
                if (!packageStateInternal.isSystem()) {
                    j2 = jUpdateFlagsForApplication;
                } else {
                    j2 = 4194304 | jUpdateFlagsForApplication;
                }
                if (packageStateInternal.getPkg() != null) {
                    if (z3 || !packageStateInternal.getPkg().isApex()) {
                        PackageUserStateInternal userStateOrDefault = packageStateInternal.getUserStateOrDefault(i);
                        if (!z4 || userStateOrDefault.isInstalled() || userStateOrDefault.getArchiveState() != null) {
                            if (!filterSharedLibPackage(packageStateInternal, i2, i, jUpdateFlagsForApplication) && !shouldFilterApplication(packageStateInternal, i2, i)) {
                                applicationInfoGenerateApplicationInfoFromSettings = PackageInfoUtils.generateApplicationInfo(packageStateInternal.getPkg(), j2, packageStateInternal.getUserStateOrDefault(i), i, packageStateInternal);
                                if (applicationInfoGenerateApplicationInfoFromSettings != null) {
                                    applicationInfoGenerateApplicationInfoFromSettings.packageName = resolveExternalPackageName(packageStateInternal.getPkg());
                                }
                            }
                        }
                    }
                } else {
                    applicationInfoGenerateApplicationInfoFromSettings = generateApplicationInfoFromSettings(packageStateInternal.getPackageName(), j2, i2, i);
                }
                if (applicationInfoGenerateApplicationInfoFromSettings != null) {
                    arrayList.add(applicationInfoGenerateApplicationInfoFromSettings);
                }
            }
        } else {
            arrayList = new ArrayList(this.mPackages.size());
            for (PackageStateInternal packageStateInternal2 : packageStates.values()) {
                AndroidPackageInternal pkg = packageStateInternal2.getPkg();
                if (pkg != null && (z3 || !pkg.isApex())) {
                    if (!filterSharedLibPackage(packageStateInternal2, Binder.getCallingUid(), i, jUpdateFlagsForApplication) && !shouldFilterApplication(packageStateInternal2, i2, i) && (applicationInfoGenerateApplicationInfo = PackageInfoUtils.generateApplicationInfo(pkg, jUpdateFlagsForApplication, packageStateInternal2.getUserStateOrDefault(i), i, packageStateInternal2)) != null) {
                        applicationInfoGenerateApplicationInfo.packageName = resolveExternalPackageName(pkg);
                        arrayList.add(applicationInfoGenerateApplicationInfo);
                    }
                }
            }
        }
        return arrayList;
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public ProviderInfo resolveContentProvider(@NonNull String str, long j, int i, int i2) {
        boolean zCheckAuthorityGrants;
        UserInfo userInfo;
        if (!this.mUserManager.exists(i)) {
            return null;
        }
        long jUpdateFlagsForComponent = updateFlagsForComponent(j, i);
        ProviderInfo providerInfoQueryProvider = this.mComponentResolver.queryProvider(this, str, jUpdateFlagsForComponent, i);
        boolean z = true;
        if (providerInfoQueryProvider != null && i != UserHandle.getUserId(i2)) {
            zCheckAuthorityGrants = ((UriGrantsManagerInternal) this.mInjector.getLocalService(UriGrantsManagerInternal.class)).checkAuthorityGrants(i2, providerInfoQueryProvider, i, true);
        } else {
            zCheckAuthorityGrants = false;
        }
        if (!zCheckAuthorityGrants) {
            if (ContentProvider.isAuthorityRedirectedForCloneProfile(str) && (userInfo = this.mInjector.getUserManagerInternal().getUserInfo(UserHandle.getUserId(i2))) != null && userInfo.isCloneProfile() && userInfo.profileGroupId == i) {
                z = false;
            }
            if (z) {
                enforceCrossUserPermission(i2, i, false, false, "resolveContentProvider");
            }
        }
        if (providerInfoQueryProvider == null) {
            return null;
        }
        PackageStateInternal packageStateInternal = getPackageStateInternal(providerInfoQueryProvider.packageName);
        if (PackageStateUtils.isEnabledAndMatches(packageStateInternal, providerInfoQueryProvider, jUpdateFlagsForComponent, i) && !shouldFilterApplication(packageStateInternal, i2, new ComponentName(providerInfoQueryProvider.packageName, providerInfoQueryProvider.name), 4, i)) {
            return providerInfoQueryProvider;
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public ProviderInfo getGrantImplicitAccessProviderInfo(int i, @NonNull String str) {
        int callingUid = Binder.getCallingUid();
        int userId = UserHandle.getUserId(i);
        ProviderInfo providerInfoResolveContentProvider = resolveContentProvider("com.android.contacts", 0L, UserHandle.getUserId(callingUid), callingUid);
        if (providerInfoResolveContentProvider == null || providerInfoResolveContentProvider.applicationInfo == null || !UserHandle.isSameApp(providerInfoResolveContentProvider.applicationInfo.uid, callingUid)) {
            throw new SecurityException(callingUid + " is not allow to call grantImplicitAccess");
        }
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            return resolveContentProvider(str, 0L, userId, callingUid);
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    @Override // com.android.server.pm.Computer
    @Deprecated
    public void querySyncProviders(boolean z, @NonNull List<String> list, @NonNull List<ProviderInfo> list2) {
        if (getInstantAppPackageName(Binder.getCallingUid()) != null) {
            return;
        }
        ArrayList arrayList = new ArrayList();
        ArrayList arrayList2 = new ArrayList();
        int callingUserId = UserHandle.getCallingUserId();
        this.mComponentResolver.querySyncProviders(this, arrayList, arrayList2, z, callingUserId);
        for (int size = arrayList2.size() - 1; size >= 0; size--) {
            ProviderInfo providerInfo = (ProviderInfo) arrayList2.get(size);
            if (shouldFilterApplication(this.mSettings.getPackage(providerInfo.packageName), Binder.getCallingUid(), new ComponentName(providerInfo.packageName, providerInfo.name), 4, callingUserId)) {
                arrayList2.remove(size);
                arrayList.remove(size);
            }
        }
        if (!arrayList.isEmpty()) {
            list.addAll(arrayList);
        }
        if (!arrayList2.isEmpty()) {
            list2.addAll(arrayList2);
        }
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ParceledListSlice<ProviderInfo> queryContentProviders(@Nullable String str, int i, long j, @Nullable String str2) {
        int callingUid = Binder.getCallingUid();
        int userId = str != null ? UserHandle.getUserId(i) : UserHandle.getCallingUserId();
        enforceCrossUserPermission(callingUid, userId, false, false, "queryContentProviders");
        if (!this.mUserManager.exists(userId)) {
            return ParceledListSlice.emptyList();
        }
        long jUpdateFlagsForComponent = updateFlagsForComponent(j, userId);
        List<ProviderInfo> listQueryProviders = this.mComponentResolver.queryProviders(this, str, str2, i, jUpdateFlagsForComponent, userId);
        int size = listQueryProviders == null ? 0 : listQueryProviders.size();
        ArrayList arrayList = null;
        for (int i2 = 0; i2 < size; i2++) {
            ProviderInfo providerInfo = listQueryProviders.get(i2);
            if (PackageStateUtils.isEnabledAndMatches(this.mSettings.getPackage(providerInfo.packageName), providerInfo, jUpdateFlagsForComponent, userId) && !shouldFilterApplication(this.mSettings.getPackage(providerInfo.packageName), callingUid, new ComponentName(providerInfo.packageName, providerInfo.name), 4, userId)) {
                if (arrayList == null) {
                    arrayList = new ArrayList(size - i2);
                }
                arrayList.add(providerInfo);
            }
        }
        if (arrayList != null) {
            arrayList.sort(sProviderInitOrderSorter);
            return new ParceledListSlice<>(arrayList);
        }
        return ParceledListSlice.emptyList();
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public InstrumentationInfo getInstrumentationInfoAsUser(@NonNull ComponentName componentName, int i, int i2) {
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i2, false, false, "getInstrumentationInfoAsUser");
        if (!this.mUserManager.exists(i2)) {
            return null;
        }
        String packageName = componentName.getPackageName();
        PackageStateInternal packageStateInternal = this.mSettings.getPackage(packageName);
        AndroidPackage androidPackage = this.mPackages.get(packageName);
        if (packageStateInternal == null || androidPackage == null || shouldFilterApplication(packageStateInternal, callingUid, componentName, 0, i2)) {
            return null;
        }
        return PackageInfoUtils.generateInstrumentationInfo(this.mInstrumentation.get(componentName), androidPackage, i, packageStateInternal.getUserStateOrDefault(i2), i2, packageStateInternal);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ParceledListSlice<InstrumentationInfo> queryInstrumentationAsUser(@NonNull String str, int i, int i2) {
        int i3;
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i2, false, false, "queryInstrumentationAsUser");
        if (!this.mUserManager.exists(i2)) {
            return ParceledListSlice.emptyList();
        }
        ArrayList arrayList = new ArrayList();
        int size = this.mInstrumentation.size();
        int i4 = 0;
        while (i4 < size) {
            ParsedInstrumentation parsedInstrumentationValueAt = this.mInstrumentation.valueAt(i4);
            if (str == null || str.equals(parsedInstrumentationValueAt.getTargetPackage())) {
                String packageName = parsedInstrumentationValueAt.getPackageName();
                AndroidPackage androidPackage = this.mPackages.get(packageName);
                PackageStateInternal packageStateInternal = getPackageStateInternal(packageName);
                if (androidPackage == null || packageStateInternal == null) {
                    i3 = callingUid;
                } else if (shouldFilterApplication(packageStateInternal, callingUid, i2)) {
                    i3 = callingUid;
                } else {
                    i3 = callingUid;
                    InstrumentationInfo instrumentationInfoGenerateInstrumentationInfo = PackageInfoUtils.generateInstrumentationInfo(parsedInstrumentationValueAt, androidPackage, i, packageStateInternal.getUserStateOrDefault(i2), i2, packageStateInternal);
                    if (instrumentationInfoGenerateInstrumentationInfo != null) {
                        arrayList.add(instrumentationInfoGenerateInstrumentationInfo);
                    }
                }
            } else {
                i3 = callingUid;
            }
            i4++;
            callingUid = i3;
        }
        return new ParceledListSlice<>(arrayList);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public List<PackageStateInternal> findSharedNonSystemLibraries(@NonNull PackageStateInternal packageStateInternal) {
        List<SharedLibraryInfo> listFindSharedLibraries = SharedLibraryUtils.findSharedLibraries(packageStateInternal);
        if (!listFindSharedLibraries.isEmpty()) {
            ArrayList arrayList = new ArrayList();
            Iterator<SharedLibraryInfo> it = listFindSharedLibraries.iterator();
            while (it.hasNext()) {
                PackageStateInternal packageStateInternal2 = getPackageStateInternal(it.next().getPackageName());
                if (packageStateInternal2 != null && packageStateInternal2.getPkg() != null) {
                    arrayList.add(packageStateInternal2);
                }
            }
            return arrayList;
        }
        return Collections.emptyList();
    }

    @Override // com.android.server.pm.Computer
    public boolean getApplicationHiddenSettingAsUser(@NonNull String str, int i) {
        this.mContext.enforceCallingOrSelfPermission("android.permission.MANAGE_USERS", null);
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, true, false, "getApplicationHidden for user " + i);
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            PackageStateInternal packageStateInternal = this.mSettings.getPackage(str);
            if (packageStateInternal == null) {
                return true;
            }
            if (shouldFilterApplicationIncludingUninstalled(packageStateInternal, callingUid, i)) {
                return true;
            }
            return packageStateInternal.getUserStateOrDefault(i).isHidden();
        } finally {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        }
    }

    private PackageUserStateInternal getUserStateOrDefaultForUser(@NonNull String str, int i) throws PackageManager.NameNotFoundException {
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, true, false, "when asking about packages for user " + i);
        PackageStateInternal packageStateInternal = this.mSettings.getPackage(str);
        if (packageStateInternal == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal, callingUid, i)) {
            throw new PackageManager.NameNotFoundException(str);
        }
        return packageStateInternal.getUserStateOrDefault(i);
    }

    @Override // com.android.server.pm.Computer
    public boolean isPackageSuspendedForUser(@NonNull String str, int i) throws PackageManager.NameNotFoundException {
        return getUserStateOrDefaultForUser(str, i).isSuspended();
    }

    @Override // com.android.server.pm.Computer
    public boolean isPackageQuarantinedForUser(@NonNull String str, int i) throws PackageManager.NameNotFoundException {
        return getUserStateOrDefaultForUser(str, i).isQuarantined();
    }

    @Override // com.android.server.pm.Computer
    public boolean isPackageStoppedForUser(@NonNull String str, int i) throws PackageManager.NameNotFoundException {
        return getUserStateOrDefaultForUser(str, i).isStopped();
    }

    @Override // com.android.server.pm.Computer
    public boolean isSuspendingAnyPackages(@NonNull String str, int i, int i2) {
        UserPackage userPackageOf = UserPackage.of(i, str);
        Iterator<? extends PackageStateInternal> it = getPackageStates().values().iterator();
        while (it.hasNext()) {
            PackageUserStateInternal userStateOrDefault = it.next().getUserStateOrDefault(i2);
            if (userStateOrDefault.getSuspendParams() != null && userStateOrDefault.getSuspendParams().containsKey(userPackageOf)) {
                return true;
            }
        }
        return false;
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ParceledListSlice<IntentFilter> getAllIntentFilters(@NonNull String str) {
        if (TextUtils.isEmpty(str)) {
            return ParceledListSlice.emptyList();
        }
        int callingUid = Binder.getCallingUid();
        int userId = UserHandle.getUserId(callingUid);
        PackageStateInternal packageStateInternal = getPackageStateInternal(str);
        AndroidPackage pkg = packageStateInternal == null ? null : packageStateInternal.getPkg();
        if (pkg == null || ArrayUtils.isEmpty(pkg.getActivities())) {
            return ParceledListSlice.emptyList();
        }
        if (shouldFilterApplicationIncludingUninstalled(packageStateInternal, callingUid, userId)) {
            return ParceledListSlice.emptyList();
        }
        int size = ArrayUtils.size(pkg.getActivities());
        ArrayList arrayList = new ArrayList();
        for (int i = 0; i < size; i++) {
            List intents = ((ParsedActivity) pkg.getActivities().get(i)).getIntents();
            for (int i2 = 0; i2 < intents.size(); i2++) {
                arrayList.add(new IntentFilter(((ParsedIntentInfo) intents.get(i2)).getIntentFilter()));
            }
        }
        return new ParceledListSlice<>(arrayList);
    }

    @Override // com.android.server.pm.Computer
    public boolean getBlockUninstallForUser(@NonNull String str, int i) {
        PackageStateInternal packageStateInternal = this.mSettings.getPackage(str);
        int callingUid = Binder.getCallingUid();
        if (packageStateInternal == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal, callingUid, i)) {
            return false;
        }
        return this.mSettings.getBlockUninstall(i, str);
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public String getInstallerPackageName(@NonNull String str, int i) {
        int callingUid = Binder.getCallingUid();
        InstallSource installSource = getInstallSource(str, callingUid, i);
        if (installSource == null) {
            throw new IllegalArgumentException("Unknown package: " + str);
        }
        String str2 = installSource.mInstallerPackageName;
        if (str2 != null) {
            PackageStateInternal packageStateInternal = this.mSettings.getPackage(str2);
            if (packageStateInternal == null || shouldFilterApplicationIncludingUninstalledNotArchived(packageStateInternal, callingUid, UserHandle.getUserId(callingUid))) {
                return null;
            }
            return str2;
        }
        return str2;
    }

    @Nullable
    private InstallSource getInstallSource(@NonNull String str, int i, int i2) {
        PackageStateInternal packageStateInternal = this.mSettings.getPackage(str);
        if (isApexPackage(str)) {
            return InstallSource.EMPTY;
        }
        if (packageStateInternal == null || shouldFilterApplicationIncludingUninstalledNotArchived(packageStateInternal, i, i2)) {
            return null;
        }
        return packageStateInternal.getInstallSource();
    }

    /* JADX WARN: Code duplicated, block: B:29:0x0060  */
    @Override // com.android.server.pm.Computer
    @Nullable
    public InstallSourceInfo getInstallSourceInfo(@NonNull String str, int i) {
        String str2;
        String str3;
        String str4;
        String str5;
        SigningInfo signingInfo;
        PackageStateInternal packageStateInternal;
        String str6;
        PackageStateInternal packageStateInternal2;
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, false, false, "getInstallSourceInfo");
        InstallSource installSource = getInstallSource(str, callingUid, i);
        if (installSource == null) {
            return null;
        }
        String str7 = installSource.mInstallerPackageName;
        if (str7 != null && ((packageStateInternal2 = this.mSettings.getPackage(str7)) == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal2, callingUid, i))) {
            str2 = null;
        } else {
            str2 = str7;
        }
        String str8 = installSource.mUpdateOwnerPackageName;
        if (str8 != null) {
            PackageStateInternal packageStateInternal3 = this.mSettings.getPackage(str8);
            boolean z = callingUid == 1000 || isCallerSameApp(str8, callingUid);
            if (packageStateInternal3 == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal3, callingUid, i) || (!z && isCallerFromManagedUserOrProfile(i))) {
                str3 = null;
            } else {
                str3 = str8;
            }
        } else {
            str3 = str8;
        }
        if (installSource.mIsInitiatingPackageUninstalled) {
            if (!(getInstantAppPackageName(callingUid) != null) && isCallerSameApp(str, callingUid)) {
                str6 = installSource.mInitiatingPackageName;
            } else {
                str6 = null;
            }
            str4 = str6;
        } else if (Objects.equals(installSource.mInitiatingPackageName, installSource.mInstallerPackageName)) {
            str4 = str2;
        } else {
            String str9 = installSource.mInitiatingPackageName;
            PackageStateInternal packageStateInternal4 = this.mSettings.getPackage(str9);
            str4 = (packageStateInternal4 == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal4, callingUid, i)) ? null : str9;
        }
        String str10 = installSource.mOriginatingPackageName;
        if (str10 != null && ((packageStateInternal = this.mSettings.getPackage(str10)) == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal, callingUid, i))) {
            str10 = null;
        }
        if (str10 != null && this.mContext.checkCallingOrSelfPermission("android.permission.INSTALL_PACKAGES") != 0) {
            str5 = null;
        } else {
            str5 = str10;
        }
        PackageSignatures packageSignatures = installSource.mInitiatingPackageSignatures;
        if (str4 != null && packageSignatures != null && packageSignatures.mSigningDetails != SigningDetails.UNKNOWN) {
            signingInfo = new SigningInfo(packageSignatures.mSigningDetails);
        } else {
            signingInfo = null;
        }
        return new InstallSourceInfo(str4, signingInfo, str5, str2, str3, installSource.mPackageSource);
    }

    @Override // com.android.server.pm.Computer
    public int getApplicationEnabledSetting(@NonNull String str, int i) {
        if (!this.mUserManager.exists(i)) {
            return 2;
        }
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, false, false, "get enabled");
        try {
            if (shouldFilterApplicationIncludingUninstalled(this.mSettings.getPackage(str), callingUid, i)) {
                throw new PackageManager.NameNotFoundException(str);
            }
            return this.mSettings.getApplicationEnabledSetting(str, i);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalArgumentException("Unknown package: " + str);
        }
    }

    @Override // com.android.server.pm.Computer
    public int getComponentEnabledSetting(@NonNull ComponentName componentName, int i, int i2) {
        enforceCrossUserPermission(i, i2, false, false, "getComponentEnabled");
        return getComponentEnabledSettingInternal(componentName, i, i2);
    }

    @Override // com.android.server.pm.Computer
    public int getComponentEnabledSettingInternal(@NonNull ComponentName componentName, int i, int i2) {
        if (componentName == null) {
            return 0;
        }
        if (!this.mUserManager.exists(i2)) {
            return 2;
        }
        try {
            if (shouldFilterApplication(this.mSettings.getPackage(componentName.getPackageName()), i, componentName, 0, i2, true)) {
                throw new PackageManager.NameNotFoundException(componentName.getPackageName());
            }
            return this.mSettings.getComponentEnabledSetting(componentName, i2);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalArgumentException("Unknown component: " + componentName);
        }
    }

    @Override // com.android.server.pm.Computer
    public boolean isComponentEffectivelyEnabled(@NonNull ComponentInfo componentInfo, @NonNull UserHandle userHandle) {
        try {
            String str = componentInfo.packageName;
            int identifier = userHandle.getIdentifier();
            int applicationEnabledSetting = this.mSettings.getApplicationEnabledSetting(str, identifier);
            if (applicationEnabledSetting == 0) {
                if (!componentInfo.applicationInfo.enabled) {
                    return false;
                }
            } else if (applicationEnabledSetting != 1) {
                return false;
            }
            int componentEnabledSetting = this.mSettings.getComponentEnabledSetting(componentInfo.getComponentName(), identifier);
            if (componentEnabledSetting == 0) {
                return componentInfo.isEnabled();
            }
            if (componentEnabledSetting != 1) {
                return false;
            }
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @Override // com.android.server.pm.Computer
    public boolean isApplicationEffectivelyEnabled(@NonNull String str, @NonNull UserHandle userHandle) {
        try {
            int applicationEnabledSetting = this.mSettings.getApplicationEnabledSetting(str, userHandle.getIdentifier());
            if (applicationEnabledSetting == 0) {
                AndroidPackage androidPackage = getPackage(str);
                if (androidPackage == null) {
                    return false;
                }
                return androidPackage.isEnabled();
            }
            if (applicationEnabledSetting != 1) {
                return false;
            }
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public KeySet getKeySetByAlias(@NonNull String str, @NonNull String str2) {
        if (str == null || str2 == null) {
            return null;
        }
        int callingUid = Binder.getCallingUid();
        int userId = UserHandle.getUserId(callingUid);
        AndroidPackage androidPackage = this.mPackages.get(str);
        if (androidPackage == null || shouldFilterApplicationIncludingUninstalled(getPackageStateInternal(androidPackage.getPackageName()), callingUid, userId)) {
            Slog.w("PackageManager", "KeySet requested for unknown package: " + str);
            throw new IllegalArgumentException("Unknown package: " + str);
        }
        return new KeySet(this.mSettings.getKeySetManagerService().getKeySetByAliasAndPackageNameLPr(str, str2));
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public KeySet getSigningKeySet(@NonNull String str) {
        if (str == null) {
            return null;
        }
        int callingUid = Binder.getCallingUid();
        int userId = UserHandle.getUserId(callingUid);
        AndroidPackage androidPackage = this.mPackages.get(str);
        if (androidPackage == null || shouldFilterApplicationIncludingUninstalled(getPackageStateInternal(androidPackage.getPackageName()), callingUid, userId)) {
            Slog.w("PackageManager", "KeySet requested for unknown package: " + str + ", uid:" + callingUid);
            throw new IllegalArgumentException("Unknown package: " + str);
        }
        if (androidPackage.getUid() != callingUid && 1000 != callingUid) {
            throw new SecurityException("May not access signing KeySet of other apps.");
        }
        return new KeySet(this.mSettings.getKeySetManagerService().getSigningKeySetByPackageNameLPr(str));
    }

    @Override // com.android.server.pm.Computer
    public boolean isPackageSignedByKeySet(@NonNull String str, @NonNull KeySet keySet) {
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null || str == null || keySet == null) {
            return false;
        }
        AndroidPackage androidPackage = this.mPackages.get(str);
        int userId = UserHandle.getUserId(callingUid);
        if (androidPackage == null || shouldFilterApplicationIncludingUninstalled(getPackageStateInternal(androidPackage.getPackageName()), callingUid, userId)) {
            Slog.w("PackageManager", "KeySet requested for unknown package: " + str);
            throw new IllegalArgumentException("Unknown package: " + str);
        }
        IBinder token = keySet.getToken();
        if (token instanceof KeySetHandle) {
            return this.mSettings.getKeySetManagerService().packageIsSignedByLPr(str, (KeySetHandle) token);
        }
        return false;
    }

    @Override // com.android.server.pm.Computer
    public boolean isPackageSignedByKeySetExactly(@NonNull String str, @NonNull KeySet keySet) {
        int callingUid = Binder.getCallingUid();
        if (getInstantAppPackageName(callingUid) != null || str == null || keySet == null) {
            return false;
        }
        AndroidPackage androidPackage = this.mPackages.get(str);
        int userId = UserHandle.getUserId(callingUid);
        if (androidPackage == null || shouldFilterApplicationIncludingUninstalled(getPackageStateInternal(androidPackage.getPackageName()), callingUid, userId)) {
            Slog.w("PackageManager", "KeySet requested for unknown package: " + str);
            throw new IllegalArgumentException("Unknown package: " + str);
        }
        IBinder token = keySet.getToken();
        if (token instanceof KeySetHandle) {
            return this.mSettings.getKeySetManagerService().packageIsSignedByExactlyLPr(str, (KeySetHandle) token);
        }
        return false;
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public SparseArray<int[]> getVisibilityAllowLists(@NonNull String str, int[] iArr) {
        PackageStateInternal packageStateInternal = getPackageStateInternal(str, 1000);
        if (packageStateInternal == null) {
            return null;
        }
        return this.mAppsFilter.getVisibilityAllowList(this, packageStateInternal, iArr, getPackageStates());
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public int[] getVisibilityAllowList(@NonNull String str, int i) {
        SparseArray<int[]> visibilityAllowLists = getVisibilityAllowLists(str, new int[]{i});
        if (visibilityAllowLists != null) {
            return visibilityAllowLists.get(i);
        }
        return null;
    }

    @Override // com.android.server.pm.Computer
    public boolean canQueryPackage(int i, @Nullable String str) {
        if (i == 0 || str == null) {
            return true;
        }
        SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (settingBase == null) {
            return false;
        }
        int userId = UserHandle.getUserId(i);
        int appId = UserHandle.getAppId(getPackageUid(str, 0L, userId));
        if (appId != -1) {
            SettingBase settingBase2 = this.mSettings.getSettingBase(appId);
            return settingBase2 instanceof PackageSetting ? !shouldFilterApplication((PackageSetting) settingBase2, i, userId) : !shouldFilterApplication((SharedUserSetting) settingBase2, i, userId);
        }
        if (settingBase instanceof PackageSetting) {
            AndroidPackage pkg = ((PackageSetting) settingBase).getPkg();
            if (pkg != null && this.mAppsFilter.canQueryPackage(pkg, str)) {
                return true;
            }
            return false;
        }
        ArraySet<? extends PackageStateInternal> packageStates = ((SharedUserSetting) settingBase).getPackageStates();
        for (int size = packageStates.size() - 1; size >= 0; size--) {
            AndroidPackage pkg2 = packageStates.valueAt(size).getPkg();
            if (pkg2 != null && this.mAppsFilter.canQueryPackage(pkg2, str)) {
                return true;
            }
        }
        return false;
    }

    @Override // com.android.server.pm.Computer
    public int getPackageUid(@NonNull String str, long j, int i) {
        if (!this.mUserManager.exists(i)) {
            return -1;
        }
        int callingUid = Binder.getCallingUid();
        long jUpdateFlagsForPackage = updateFlagsForPackage(j, i);
        enforceCrossUserPermission(callingUid, i, false, false, "getPackageUid");
        return getPackageUidInternal(str, jUpdateFlagsForPackage, i, callingUid);
    }

    @Override // com.android.server.pm.Computer
    public boolean canAccessComponent(int i, @NonNull ComponentName componentName, int i2) {
        PackageStateInternal packageStateInternal = getPackageStateInternal(componentName.getPackageName());
        return (packageStateInternal == null || shouldFilterApplication(packageStateInternal, i, componentName, 0, i2, true)) ? false : true;
    }

    @Override // com.android.server.pm.Computer
    public boolean isCallerInstallerOfRecord(@NonNull AndroidPackage androidPackage, int i) {
        PackageStateInternal packageStateInternal;
        PackageStateInternal packageStateInternal2;
        return (androidPackage == null || (packageStateInternal = getPackageStateInternal(androidPackage.getPackageName())) == null || (packageStateInternal2 = getPackageStateInternal(packageStateInternal.getInstallSource().mInstallerPackageName)) == null || !UserHandle.isSameApp(packageStateInternal2.getAppId(), i)) ? false : true;
    }

    @Override // com.android.server.pm.Computer
    public int getInstallReason(@NonNull String str, int i) {
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, true, false, "get install reason");
        PackageStateInternal packageStateInternal = this.mSettings.getPackage(str);
        if (packageStateInternal == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal, callingUid, i)) {
            return 0;
        }
        return packageStateInternal.getUserStateOrDefault(i).getInstallReason();
    }

    /* JADX INFO: Thrown type has an unknown type hierarchy: android.os.ParcelableException */
    @Override // com.android.server.pm.Computer
    @NonNull
    public boolean[] canPackageQuery(@NonNull String str, @NonNull String[] strArr, int i) throws ParcelableException {
        int length = strArr.length;
        boolean[] zArr = new boolean[length];
        if (!this.mUserManager.exists(i)) {
            return zArr;
        }
        int callingUid = Binder.getCallingUid();
        enforceCrossUserPermission(callingUid, i, false, false, "can package query");
        PackageStateInternal packageStateInternal = getPackageStateInternal(str);
        PackageStateInternal[] packageStateInternalArr = new PackageStateInternal[length];
        boolean z = packageStateInternal == null || shouldFilterApplicationIncludingUninstalled(packageStateInternal, callingUid, i);
        for (int i2 = 0; !z && i2 < length; i2++) {
            packageStateInternalArr[i2] = getPackageStateInternal(strArr[i2]);
            z = packageStateInternalArr[i2] == null || shouldFilterApplicationIncludingUninstalled(packageStateInternalArr[i2], callingUid, i);
        }
        if (z) {
            throw new ParcelableException(new PackageManager.NameNotFoundException("Package(s) " + str + " and/or " + Arrays.toString(strArr) + " not found."));
        }
        int uid = UserHandle.getUid(i, packageStateInternal.getAppId());
        for (int i3 = 0; i3 < length; i3++) {
            zArr[i3] = !shouldFilterApplication(packageStateInternalArr[i3], uid, i);
        }
        return zArr;
    }

    @Override // com.android.server.pm.Computer
    public boolean canForwardTo(@NonNull Intent intent, @Nullable String str, int i, int i2) {
        this.mContext.enforceCallingOrSelfPermission("android.permission.INTERACT_ACROSS_USERS_FULL", null);
        if (this.mCrossProfileIntentResolverEngine.canReachTo(this, intent, str, i, i2)) {
            return true;
        }
        if (!intent.hasWebURI()) {
            return false;
        }
        int callingUid = Binder.getCallingUid();
        UserInfo profileParent = getProfileParent(i);
        return (profileParent == null || getCrossProfileDomainPreferredLpr(intent, str, updateFlagsForResolve(0L, profileParent.id, callingUid, false, isImplicitImageCaptureIntentAndNotSetByDpc(intent, profileParent.id, str, 0L)) | 65536, i, profileParent.id) == null) ? false : true;
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public List<ApplicationInfo> getPersistentApplications(boolean z, int i) {
        PackageStateInternal packageStateInternal;
        ApplicationInfo applicationInfoGenerateApplicationInfo;
        ArrayList arrayList = new ArrayList();
        int size = this.mPackages.size();
        int callingUserId = UserHandle.getCallingUserId();
        for (int i2 = 0; i2 < size; i2++) {
            AndroidPackage androidPackageValueAt = this.mPackages.valueAt(i2);
            PackageStateInternal packageStateInternal2 = this.mSettings.getPackage(androidPackageValueAt.getPackageName());
            boolean z2 = ((262144 & i) == 0 || androidPackageValueAt.isDirectBootAware()) ? false : true;
            boolean z3 = (524288 & i) != 0 && androidPackageValueAt.isDirectBootAware();
            if (androidPackageValueAt.isPersistent() && ((!z || packageStateInternal2.isSystem()) && ((z2 || z3) && (packageStateInternal = this.mSettings.getPackage(androidPackageValueAt.getPackageName())) != null && (applicationInfoGenerateApplicationInfo = PackageInfoUtils.generateApplicationInfo(androidPackageValueAt, i, packageStateInternal.getUserStateOrDefault(callingUserId), callingUserId, packageStateInternal)) != null))) {
                arrayList.add(applicationInfoGenerateApplicationInfo);
            }
        }
        return arrayList;
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public SparseArray<String> getAppsWithSharedUserIds() {
        SparseArray<String> sparseArray = new SparseArray<>();
        for (SharedUserApi sharedUserApi : this.mSettings.getSharedUsers().values()) {
            sparseArray.put(UserHandle.getAppId(sharedUserApi.getAppId()), sharedUserApi.getName());
        }
        return sparseArray;
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public String[] getSharedUserPackagesForPackage(@NonNull String str, int i) {
        if (this.mSettings.getPackage(str) == null || this.mSettings.getSharedUserFromPackageName(str) == null) {
            return EmptyArray.STRING;
        }
        ArraySet<? extends PackageStateInternal> packageStates = this.mSettings.getSharedUserFromPackageName(str).getPackageStates();
        int size = packageStates.size();
        String[] strArr = new String[size];
        int i2 = 0;
        for (int i3 = 0; i3 < size; i3++) {
            PackageStateInternal packageStateInternalValueAt = packageStates.valueAt(i3);
            if (packageStateInternalValueAt.getUserStateOrDefault(i).isInstalled()) {
                strArr[i2] = packageStateInternalValueAt.getPackageName();
                i2++;
            }
        }
        String[] strArr2 = (String[]) ArrayUtils.trimToSize(strArr, i2);
        return strArr2 != null ? strArr2 : EmptyArray.STRING;
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public Set<String> getUnusedPackages(long j) {
        int i;
        ArraySet arraySet = new ArraySet();
        long jCurrentTimeMillis = System.currentTimeMillis();
        ArrayMap<String, ? extends PackageStateInternal> packages = this.mSettings.getPackages();
        int i2 = 0;
        while (i2 < packages.size()) {
            PackageStateInternal packageStateInternalValueAt = packages.valueAt(i2);
            if (packageStateInternalValueAt.getPkg() == null) {
                i = i2;
            } else {
                i = i2;
                if (PackageManagerServiceUtils.isUnusedSinceTimeInMillis(PackageStateUtils.getEarliestFirstInstallTime(packageStateInternalValueAt.getUserStates()), jCurrentTimeMillis, j, this.mDexManager.getPackageUseInfoOrDefault(packageStateInternalValueAt.getPackageName()), packageStateInternalValueAt.getTransientState().getLatestPackageUseTimeInMills(), packageStateInternalValueAt.getTransientState().getLatestForegroundPackageUseTimeInMills())) {
                    arraySet.add(packageStateInternalValueAt.getPackageName());
                }
            }
            i2 = i + 1;
        }
        return arraySet;
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public CharSequence getHarmfulAppWarning(@NonNull String str, int i) {
        int callingUid = Binder.getCallingUid();
        int appId = UserHandle.getAppId(callingUid);
        enforceCrossUserPermission(callingUid, i, true, true, "getHarmfulAppInfo");
        if (!PackageManagerServiceUtils.isSystemOrRoot(appId) && checkUidPermission("android.permission.SET_HARMFUL_APP_WARNINGS", callingUid) != 0) {
            throw new SecurityException("Caller must have the android.permission.SET_HARMFUL_APP_WARNINGS permission.");
        }
        PackageStateInternal packageStateInternal = getPackageStateInternal(str);
        if (packageStateInternal == null) {
            throw new IllegalArgumentException("Unknown package: " + str);
        }
        return packageStateInternal.getUserStateOrDefault(i).getHarmfulAppWarning();
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public String[] filterOnlySystemPackages(@Nullable String... strArr) {
        if (strArr == null) {
            return (String[]) ArrayUtils.emptyArray(String.class);
        }
        ArrayList arrayList = new ArrayList(strArr.length);
        for (String str : strArr) {
            if (str != null) {
                PackageStateInternal packageStateInternal = getPackageStateInternal(str);
                if (packageStateInternal == null || packageStateInternal.getAndroidPackage() == null) {
                    Log.w("PackageManager", "Could not find package " + str);
                } else if (!packageStateInternal.isSystem()) {
                    Log.w("PackageManager", str + " is not system");
                } else {
                    arrayList.add(str);
                }
            }
        }
        return (String[]) arrayList.toArray(new String[0]);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public List<AndroidPackage> getPackagesForAppId(int i) {
        SettingBase settingBase = this.mSettings.getSettingBase(i);
        if (settingBase instanceof SharedUserSetting) {
            return ((SharedUserSetting) settingBase).getPackages();
        }
        if (settingBase instanceof PackageSetting) {
            AndroidPackageInternal pkg = ((PackageSetting) settingBase).getPkg();
            if (pkg != null) {
                return Collections.singletonList(pkg);
            }
            return Collections.emptyList();
        }
        return Collections.emptyList();
    }

    @Override // com.android.server.pm.Computer
    public int getUidTargetSdkVersion(int i) {
        int targetSdkVersion;
        if (Process.isSdkSandboxUid(i)) {
            i = getBaseSdkSandboxUid();
        }
        SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        int i2 = 10000;
        if (settingBase instanceof SharedUserSetting) {
            ArraySet<? extends PackageStateInternal> packageStates = ((SharedUserSetting) settingBase).getPackageStates();
            int size = packageStates.size();
            for (int i3 = 0; i3 < size; i3++) {
                PackageStateInternal packageStateInternalValueAt = packageStates.valueAt(i3);
                if (packageStateInternalValueAt.getPkg() != null && (targetSdkVersion = packageStateInternalValueAt.getPkg().getTargetSdkVersion()) < i2) {
                    i2 = targetSdkVersion;
                }
            }
            return i2;
        }
        if (settingBase instanceof PackageSetting) {
            PackageSetting packageSetting = (PackageSetting) settingBase;
            if (packageSetting.getPkg() != null) {
                return packageSetting.getPkg().getTargetSdkVersion();
            }
        }
        return 10000;
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public ArrayMap<String, ProcessInfo> getProcessesForUid(int i) {
        AndroidPackageInternal pkg;
        if (Process.isSdkSandboxUid(i)) {
            i = getBaseSdkSandboxUid();
        }
        SettingBase settingBase = this.mSettings.getSettingBase(UserHandle.getAppId(i));
        if (settingBase instanceof SharedUserSetting) {
            return PackageInfoUtils.generateProcessInfo(((SharedUserSetting) settingBase).processes, 0L);
        }
        if (!(settingBase instanceof PackageSetting) || (pkg = ((PackageSetting) settingBase).getPkg()) == null) {
            return null;
        }
        return PackageInfoUtils.generateProcessInfo(pkg.getProcesses(), 0L);
    }

    @Override // com.android.server.pm.Computer
    public boolean getBlockUninstall(int i, @NonNull String str) {
        return this.mSettings.getBlockUninstall(i, str);
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public Pair<PackageStateInternal, SharedUserApi> getPackageOrSharedUser(int i) {
        Watchable settingBase = this.mSettings.getSettingBase(i);
        if (settingBase instanceof SharedUserSetting) {
            return Pair.create(null, (SharedUserApi) settingBase);
        }
        if (settingBase instanceof PackageSetting) {
            return Pair.create((PackageStateInternal) settingBase, null);
        }
        return null;
    }

    private int getBaseSdkSandboxUid() {
        return getPackage(this.mService.getSdkSandboxPackageName()).getUid();
    }

    private boolean isKnownIsolatedComputeApp(int i) {
        if (!Process.isIsolatedUid(i)) {
            return false;
        }
        if (this.mPermissionManager.getHotwordDetectionServiceProvider() != null && i == this.mPermissionManager.getHotwordDetectionServiceProvider().getUid()) {
            return true;
        }
        OnDeviceIntelligenceManagerInternal onDeviceIntelligenceManagerInternal = (OnDeviceIntelligenceManagerInternal) this.mInjector.getLocalService(OnDeviceIntelligenceManagerInternal.class);
        return onDeviceIntelligenceManagerInternal != null && i == onDeviceIntelligenceManagerInternal.getInferenceServiceUid();
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public SharedUserApi getSharedUser(int i) {
        return this.mSettings.getSharedUserFromAppId(i);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ArraySet<PackageStateInternal> getSharedUserPackages(int i) {
        return this.mSettings.getSharedUserPackages(i);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ComponentResolverApi getComponentResolver() {
        return this.mComponentResolver;
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public PackageStateInternal getDisabledSystemPackage(@NonNull String str) {
        return this.mSettings.getDisabledSystemPkg(str);
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public ResolveInfo getInstantAppInstallerInfo() {
        return this.mInstantAppInstallerInfo;
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public WatchedArrayMap<String, Integer> getFrozenPackages() {
        return this.mFrozenPackages;
    }

    @Override // com.android.server.pm.Computer
    public void checkPackageFrozen(@NonNull String str) {
        if (!this.mFrozenPackages.containsKey(str)) {
            Slog.wtf("PackageManager", "Expected " + str + " to be frozen!", new Throwable());
        }
    }

    @Override // com.android.server.pm.Computer
    @Nullable
    public ComponentName getInstantAppInstallerComponent() {
        if (this.mLocalInstantAppInstallerActivity == null) {
            return null;
        }
        return this.mLocalInstantAppInstallerActivity.getComponentName();
    }

    @Override // com.android.server.pm.Computer
    public void dumpPermissions(@NonNull PrintWriter printWriter, @NonNull String str, @NonNull ArraySet<String> arraySet, @NonNull DumpState dumpState) {
        this.mSettings.dumpPermissions(printWriter, str, arraySet, dumpState);
    }

    @Override // com.android.server.pm.Computer
    public void dumpPackages(@NonNull PrintWriter printWriter, @NonNull String str, @NonNull ArraySet<String> arraySet, @NonNull DumpState dumpState, boolean z) {
        this.mSettings.dumpPackages(printWriter, str, arraySet, dumpState, z);
    }

    @Override // com.android.server.pm.Computer
    public void dumpKeySet(@NonNull PrintWriter printWriter, @NonNull String str, @NonNull DumpState dumpState) {
        this.mSettings.dumpKeySet(printWriter, str, dumpState);
    }

    @Override // com.android.server.pm.Computer
    public void dumpSharedUsers(@NonNull PrintWriter printWriter, @NonNull String str, @NonNull ArraySet<String> arraySet, @NonNull DumpState dumpState, boolean z) {
        this.mSettings.dumpSharedUsers(printWriter, str, arraySet, dumpState, z);
    }

    @Override // com.android.server.pm.Computer
    public void dumpSharedUsersProto(@NonNull ProtoOutputStream protoOutputStream) {
        this.mSettings.dumpSharedUsersProto(protoOutputStream);
    }

    @Override // com.android.server.pm.Computer
    public void dumpPackagesProto(@NonNull ProtoOutputStream protoOutputStream) {
        this.mSettings.dumpPackagesProto(protoOutputStream);
    }

    @Override // com.android.server.pm.Computer
    public void dumpSharedLibrariesProto(@NonNull ProtoOutputStream protoOutputStream) {
        this.mSharedLibraries.dumpProto(protoOutputStream);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public List<? extends PackageStateInternal> getVolumePackages(@NonNull String str) {
        return this.mSettings.getVolumePackages(str);
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public ArrayMap<String, ? extends SharedUserApi> getSharedUsers() {
        return this.mSettings.getSharedUsers();
    }

    @Override // com.android.server.pm.Computer
    @NonNull
    public UserInfo[] getUserInfos() {
        return this.mInjector.getUserManagerInternal().getUserInfos();
    }
}
