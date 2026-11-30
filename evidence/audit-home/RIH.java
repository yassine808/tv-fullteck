package com.android.server.pm;

import android.annotation.NonNull;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.IntentSender;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.AuxiliaryResolveInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.Trace;
import android.os.UserHandle;
import android.text.TextUtils;
import android.util.Slog;
import com.android.internal.app.ResolverActivity;
import com.android.internal.util.ArrayUtils;
import com.android.server.compat.PlatformCompat;
import com.android.server.pm.pkg.AndroidPackage;
import com.android.server.pm.pkg.PackageStateInternal;
import com.android.server.pm.resolution.ComponentResolverApi;
import com.android.server.pm.verify.domain.DomainVerificationManagerInternal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/* JADX INFO: loaded from: classes2.dex */
final class ResolveIntentHelper {

    @NonNull
    private final Context mContext;

    @NonNull
    private final DomainVerificationManagerInternal mDomainVerificationManager;

    @NonNull
    private final Supplier<ActivityInfo> mInstantAppInstallerActivitySupplier;

    @NonNull
    private final PlatformCompat mPlatformCompat;

    @NonNull
    private final PreferredActivityHelper mPreferredActivityHelper;

    @NonNull
    private final Supplier<ResolveInfo> mResolveInfoSupplier;

    @NonNull
    private final UserManagerService mUserManager;

    @NonNull
    private final UserNeedsBadgingCache mUserNeedsBadging;

    ResolveIntentHelper(@NonNull Context context, @NonNull PreferredActivityHelper preferredActivityHelper, @NonNull PlatformCompat platformCompat, @NonNull UserManagerService userManagerService, @NonNull DomainVerificationManagerInternal domainVerificationManagerInternal, @NonNull UserNeedsBadgingCache userNeedsBadgingCache, @NonNull Supplier<ResolveInfo> supplier, @NonNull Supplier<ActivityInfo> supplier2) {
        this.mContext = context;
        this.mPreferredActivityHelper = preferredActivityHelper;
        this.mPlatformCompat = platformCompat;
        this.mUserManager = userManagerService;
        this.mDomainVerificationManager = domainVerificationManagerInternal;
        this.mUserNeedsBadging = userNeedsBadgingCache;
        this.mResolveInfoSupplier = supplier;
        this.mInstantAppInstallerActivitySupplier = supplier2;
    }

    public ResolveInfo resolveIntentInternal(Computer computer, Intent intent, String str, long j, long j2, int i, boolean z, int i2, int i3) {
        try {
            Trace.traceBegin(262144L, "resolveIntent");
            if (!this.mUserManager.exists(i)) {
                return null;
            }
            int callingUid = Binder.getCallingUid();
            long jUpdateFlagsForResolve = computer.updateFlagsForResolve(j, i, i2, z, computer.isImplicitImageCaptureIntentAndNotSetByDpc(intent, i, str, j));
            computer.enforceCrossUserPermission(callingUid, i, false, false, "resolve intent");
            Trace.traceBegin(262144L, "queryIntentActivities");
            List<ResolveInfo> listQueryIntentActivitiesInternal = computer.queryIntentActivitiesInternal(intent, str, jUpdateFlagsForResolve, j2, i2, i3, i, z, true);
            Trace.traceEnd(262144L);
            if (z) {
                SaferIntentUtils.IntentArgs intentArgs = new SaferIntentUtils.IntentArgs(intent, str, false, true, i2, i3);
                intentArgs.platformCompat = this.mPlatformCompat;
                SaferIntentUtils.filterNonExportedComponents(intentArgs, listQueryIntentActivitiesInternal);
            }
            ResolveInfo resolveInfoChooseBestActivity = chooseBestActivity(computer, intent, str, jUpdateFlagsForResolve, j2, listQueryIntentActivitiesInternal, i, UserHandle.getAppId(i2) >= 10000 && !z);
            if (!((j2 & 1) != 0) || resolveInfoChooseBestActivity == null || !resolveInfoChooseBestActivity.handleAllWebDataURI) {
                return resolveInfoChooseBestActivity;
            }
            Trace.traceEnd(262144L);
            return null;
        } finally {
            Trace.traceEnd(262144L);
        }
    }

    private ResolveInfo chooseBestActivity(Computer computer, Intent intent, String str, long j, long j2, List<ResolveInfo> list, int i, boolean z) {
        boolean z2;
        int i2;
        PackageStateInternal packageStateInternal;
        if (list != null) {
            int size = list.size();
            if (size == 1) {
                return list.get(0);
            }
            if (size > 1) {
                boolean z3 = (intent.getFlags() & 8) != 0;
                ResolveInfo resolveInfo = list.get(0);
                ResolveInfo resolveInfo2 = list.get(1);
                if (z3) {
                    Slog.v("PackageManager", resolveInfo.activityInfo.name + "=" + resolveInfo.priority + " vs " + resolveInfo2.activityInfo.name + "=" + resolveInfo2.priority);
                }
                if (resolveInfo.priority != resolveInfo2.priority || resolveInfo.preferredOrder != resolveInfo2.preferredOrder || resolveInfo.isDefault != resolveInfo2.isDefault) {
                    return list.get(0);
                }
                ResolveInfo resolveInfoFindPreferredActivityNotLocked = this.mPreferredActivityHelper.findPreferredActivityNotLocked(computer, intent, str, j, list, true, false, z3, i, z);
                if (resolveInfoFindPreferredActivityNotLocked != null) {
                    return resolveInfoFindPreferredActivityNotLocked;
                }
                int i3 = 0;
                int i4 = 0;
                while (i4 < size) {
                    ResolveInfo resolveInfo3 = list.get(i4);
                    if (!resolveInfo3.handleAllWebDataURI) {
                        i2 = i3;
                    } else {
                        i2 = i3 + 1;
                    }
                    if (resolveInfo3.activityInfo.applicationInfo.isInstantApp() && (packageStateInternal = computer.getPackageStateInternal(resolveInfo3.activityInfo.packageName)) != null && PackageManagerServiceUtils.hasAnyDomainApproval(this.mDomainVerificationManager, packageStateInternal, intent, j, i)) {
                        return resolveInfo3;
                    }
                    i4++;
                    i3 = i2;
                }
                if ((j2 & 2) != 0) {
                    return null;
                }
                ResolveInfo resolveInfo4 = new ResolveInfo(this.mResolveInfoSupplier.get());
                resolveInfo4.handleAllWebDataURI = i3 == size;
                resolveInfo4.activityInfo = new ActivityInfo(resolveInfo4.activityInfo);
                resolveInfo4.activityInfo.labelRes = ResolverActivity.getLabelRes(intent.getAction());
                if (resolveInfo4.userHandle == null) {
                    resolveInfo4.userHandle = UserHandle.of(i);
                }
                String str2 = intent.getPackage();
                if (TextUtils.isEmpty(str2) || !allHavePackage(list, str2)) {
                    z2 = true;
                } else {
                    ApplicationInfo applicationInfo = list.get(0).activityInfo.applicationInfo;
                    resolveInfo4.resolvePackageName = str2;
                    if (this.mUserNeedsBadging.get(i)) {
                        z2 = true;
                        resolveInfo4.noResourceId = true;
                    } else {
                        z2 = true;
                        resolveInfo4.icon = applicationInfo.icon;
                    }
                    resolveInfo4.iconResourceId = applicationInfo.icon;
                    resolveInfo4.labelRes = applicationInfo.labelRes;
                }
                resolveInfo4.activityInfo.applicationInfo = new ApplicationInfo(resolveInfo4.activityInfo.applicationInfo);
                if (i != 0) {
                    resolveInfo4.activityInfo.applicationInfo.uid = UserHandle.getUid(i, UserHandle.getAppId(resolveInfo4.activityInfo.applicationInfo.uid));
                }
                if (resolveInfo4.activityInfo.metaData == null) {
                    resolveInfo4.activityInfo.metaData = new Bundle();
                }
                resolveInfo4.activityInfo.metaData.putBoolean("android.dock_home", z2);
                return resolveInfo4;
            }
            return null;
        }
        return null;
    }

    private boolean allHavePackage(List<ResolveInfo> list, String str) {
        if (ArrayUtils.isEmpty(list)) {
            return false;
        }
        int size = list.size();
        for (int i = 0; i < size; i++) {
            ResolveInfo resolveInfo = list.get(i);
            ActivityInfo activityInfo = resolveInfo != null ? resolveInfo.activityInfo : null;
            if (activityInfo == null || !str.equals(activityInfo.packageName)) {
                return false;
            }
        }
        return true;
    }

    public IntentSender getLaunchIntentSenderForPackage(@NonNull Computer computer, String str, String str2, String str3, int i) throws RemoteException {
        Intent intent;
        Objects.requireNonNull(str);
        int callingUid = Binder.getCallingUid();
        int callingPid = Binder.getCallingPid();
        computer.enforceCrossUserPermission(callingUid, i, false, false, "get launch intent sender for package");
        if (!UserHandle.isSameApp(callingUid, computer.getPackageUid(str2, 0L, i))) {
            throw new SecurityException("getLaunchIntentSenderForPackage() from calling uid: " + callingUid + " does not own package: " + str2);
        }
        Intent intent2 = new Intent("android.intent.action.MAIN");
        intent2.addCategory("android.intent.category.INFO");
        intent2.setPackage(str);
        ContentResolver contentResolver = this.mContext.getContentResolver();
        String strResolveTypeIfNeeded = intent2.resolveTypeIfNeeded(contentResolver);
        List<ResolveInfo> listQueryIntentActivitiesInternal = computer.queryIntentActivitiesInternal(intent2, strResolveTypeIfNeeded, 0L, 0L, callingUid, callingPid, i, true, false);
        if (listQueryIntentActivitiesInternal == null || listQueryIntentActivitiesInternal.size() <= 0) {
            intent2.removeCategory("android.intent.category.INFO");
            intent2.addCategory("android.intent.category.LAUNCHER");
            intent2.setPackage(str);
            strResolveTypeIfNeeded = intent2.resolveTypeIfNeeded(contentResolver);
            intent = intent2;
            listQueryIntentActivitiesInternal = computer.queryIntentActivitiesInternal(intent2, strResolveTypeIfNeeded, 0L, 0L, callingUid, callingPid, i, true, false);
        } else {
            intent = intent2;
        }
        Intent intent3 = new Intent(intent);
        intent3.setFlags(268435456);
        if (listQueryIntentActivitiesInternal != null && !listQueryIntentActivitiesInternal.isEmpty()) {
            intent3.setPackage(null);
            intent3.setClassName(listQueryIntentActivitiesInternal.get(0).activityInfo.packageName, listQueryIntentActivitiesInternal.get(0).activityInfo.name);
        }
        return new IntentSender(ActivityManager.getService().getIntentSenderWithFeature(2, str2, str3, (IBinder) null, (String) null, 1, new Intent[]{intent3}, strResolveTypeIfNeeded != null ? new String[]{strResolveTypeIfNeeded} : null, 67108864, (Bundle) null, i));
    }

    @NonNull
    public List<ResolveInfo> queryIntentReceiversInternal(Computer computer, Intent intent, String str, long j, int i, int i2) {
        return queryIntentReceiversInternal(computer, intent, str, j, i, i2, -1, false);
    }

    /* JADX WARN: Code duplicated, block: B:74:0x014b  */
    @NonNull
    public List<ResolveInfo> queryIntentReceiversInternal(Computer computer, Intent intent, String str, long j, int i, int i2, int i3, boolean z) {
        Intent intent2;
        ComponentName component;
        Intent intent3;
        List<ResolveInfo> listQueryReceivers;
        List<ResolveInfo> list;
        List<ResolveInfo> listQueryReceivers2;
        if (!this.mUserManager.exists(i)) {
            return Collections.emptyList();
        }
        int i4 = z ? 1000 : i2;
        computer.enforceCrossUserPermission(i4, i, false, false, "query intent receivers");
        String instantAppPackageName = computer.getInstantAppPackageName(i4);
        long jUpdateFlagsForResolve = computer.updateFlagsForResolve(j, i, i4, false, computer.isImplicitImageCaptureIntentAndNotSetByDpc(intent, i, str, j));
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
        ComponentResolverApi componentResolver = computer.getComponentResolver();
        List<ResolveInfo> listEmptyList = Collections.emptyList();
        int i5 = i4;
        SaferIntentUtils.IntentArgs intentArgs = new SaferIntentUtils.IntentArgs(intent2, str, true, z, i2, i3);
        intentArgs.platformCompat = this.mPlatformCompat;
        intentArgs.snapshot = computer;
        if (component != null) {
            ActivityInfo receiverInfo = computer.getReceiverInfo(component, jUpdateFlagsForResolve, i);
            if (receiverInfo != null) {
                boolean z2 = false;
                boolean z3 = (8388608 & jUpdateFlagsForResolve) != 0;
                boolean z4 = (16777216 & jUpdateFlagsForResolve) != 0;
                boolean z5 = (jUpdateFlagsForResolve & 33554432) != 0;
                boolean z6 = instantAppPackageName != null;
                boolean zEquals = component.getPackageName().equals(instantAppPackageName);
                boolean z7 = (receiverInfo.applicationInfo.privateFlags & 128) != 0;
                boolean z8 = (receiverInfo.flags & 1048576) != 0;
                boolean z9 = !z8 || (z5 && !(z8 && (receiverInfo.flags & 2097152) == 0));
                if (!zEquals && ((!z3 && !z6 && z7) || (z4 && z6 && z9))) {
                    z2 = true;
                }
                if (!z2) {
                    ResolveInfo resolveInfo = new ResolveInfo();
                    resolveInfo.activityInfo = receiverInfo;
                    ArrayList arrayList = new ArrayList(1);
                    arrayList.add(resolveInfo);
                    SaferIntentUtils.enforceIntentFilterMatching(intentArgs, arrayList);
                    listEmptyList = arrayList;
                }
            }
            list = listEmptyList;
        } else {
            String str2 = intent2.getPackage();
            if (str2 == null && (listQueryReceivers2 = componentResolver.queryReceivers(computer, intent2, str, jUpdateFlagsForResolve, i)) != null) {
                listEmptyList = listQueryReceivers2;
            }
            AndroidPackage androidPackage = computer.getPackage(str2);
            if (androidPackage != null) {
                listQueryReceivers = componentResolver.queryReceivers(computer, intent2, str, jUpdateFlagsForResolve, androidPackage.getReceivers(), i);
                if (listQueryReceivers == null) {
                    listQueryReceivers = listEmptyList;
                }
            } else {
                listQueryReceivers = listEmptyList;
            }
            SaferIntentUtils.blockNullAction(intentArgs, listQueryReceivers);
            list = listQueryReceivers;
        }
        if (intent3 != null) {
            intentArgs.intent = intent3;
            SaferIntentUtils.enforceIntentFilterMatching(intentArgs, list);
        }
        return computer.applyPostResolutionFilter(list, instantAppPackageName, false, i5, false, i, intent2);
    }

    public ResolveInfo resolveServiceInternal(@NonNull Computer computer, Intent intent, String str, long j, int i, int i2, int i3, boolean z) {
        List<ResolveInfo> listQueryIntentServicesInternal;
        if (this.mUserManager.exists(i) && (listQueryIntentServicesInternal = computer.queryIntentServicesInternal(intent, str, computer.updateFlagsForResolve(j, i, i2, false, false), i, i2, i3, false, z)) != null && listQueryIntentServicesInternal.size() >= 1) {
            return listQueryIntentServicesInternal.get(0);
        }
        return null;
    }

    @NonNull
    public List<ResolveInfo> queryIntentContentProvidersInternal(@NonNull Computer computer, Intent intent, String str, long j, int i) {
        Intent intent2;
        if (!this.mUserManager.exists(i)) {
            return Collections.emptyList();
        }
        int callingUid = Binder.getCallingUid();
        String instantAppPackageName = computer.getInstantAppPackageName(callingUid);
        long jUpdateFlagsForResolve = computer.updateFlagsForResolve(j, i, callingUid, false, false);
        ComponentName component = intent.getComponent();
        if (component == null && intent.getSelector() != null) {
            Intent selector = intent.getSelector();
            intent2 = selector;
            component = selector.getComponent();
        } else {
            intent2 = intent;
        }
        if (component != null) {
            ArrayList arrayList = new ArrayList(1);
            ProviderInfo providerInfo = computer.getProviderInfo(component, jUpdateFlagsForResolve, i);
            if (providerInfo != null) {
                boolean z = (8388608 & jUpdateFlagsForResolve) != 0;
                boolean z2 = (jUpdateFlagsForResolve & 16777216) != 0;
                boolean z3 = instantAppPackageName != null;
                boolean zEquals = component.getPackageName().equals(instantAppPackageName);
                boolean z4 = (providerInfo.applicationInfo.privateFlags & 128) != 0;
                boolean z5 = !zEquals && (!(z || z3 || !z4) || (z2 && z3 && ((providerInfo.flags & 1048576) == 0)));
                boolean z6 = (z4 || z3 || !computer.shouldFilterApplication(computer.getPackageStateInternal(providerInfo.applicationInfo.packageName, 1000), callingUid, i)) ? false : true;
                if (!z5 && !z6) {
                    ResolveInfo resolveInfo = new ResolveInfo();
                    resolveInfo.providerInfo = providerInfo;
                    arrayList.add(resolveInfo);
                }
            }
            return arrayList;
        }
        ComponentResolverApi componentResolver = computer.getComponentResolver();
        String str2 = intent2.getPackage();
        if (str2 == null) {
            List<ResolveInfo> listQueryProviders = componentResolver.queryProviders(computer, intent2, str, jUpdateFlagsForResolve, i);
            if (listQueryProviders == null) {
                return Collections.emptyList();
            }
            return applyPostContentProviderResolutionFilter(computer, listQueryProviders, instantAppPackageName, i, callingUid);
        }
        AndroidPackage androidPackage = computer.getPackage(str2);
        if (androidPackage != null) {
            List<ResolveInfo> listQueryProviders2 = componentResolver.queryProviders(computer, intent2, str, jUpdateFlagsForResolve, androidPackage.getProviders(), i);
            if (listQueryProviders2 == null) {
                return Collections.emptyList();
            }
            return applyPostContentProviderResolutionFilter(computer, listQueryProviders2, instantAppPackageName, i, callingUid);
        }
        return Collections.emptyList();
    }

    private List<ResolveInfo> applyPostContentProviderResolutionFilter(@NonNull Computer computer, List<ResolveInfo> list, String str, int i, int i2) {
        for (int size = list.size() - 1; size >= 0; size--) {
            ResolveInfo resolveInfo = list.get(size);
            if (str != null || computer.shouldFilterApplication(computer.getPackageStateInternal(resolveInfo.providerInfo.packageName, 0), i2, i)) {
                boolean zIsInstantApp = resolveInfo.providerInfo.applicationInfo.isInstantApp();
                if (zIsInstantApp && str.equals(resolveInfo.providerInfo.packageName)) {
                    if (resolveInfo.providerInfo.splitName != null && !ArrayUtils.contains(resolveInfo.providerInfo.applicationInfo.splitNames, resolveInfo.providerInfo.splitName)) {
                        if (this.mInstantAppInstallerActivitySupplier.get() == null) {
                            if (PackageManagerService.DEBUG_INSTANT) {
                                Slog.v("PackageManager", "No installer - not adding it to the ResolveInfo list");
                            }
                            list.remove(size);
                        } else {
                            if (PackageManagerService.DEBUG_INSTANT) {
                                Slog.v("PackageManager", "Adding ephemeral installer to the ResolveInfo list");
                            }
                            ResolveInfo resolveInfo2 = new ResolveInfo(computer.getInstantAppInstallerInfo());
                            resolveInfo2.auxiliaryInfo = new AuxiliaryResolveInfo((ComponentName) null, resolveInfo.providerInfo.packageName, resolveInfo.providerInfo.applicationInfo.longVersionCode, resolveInfo.providerInfo.splitName);
                            resolveInfo2.filter = new IntentFilter();
                            resolveInfo2.resolvePackageName = resolveInfo.getComponentInfo().packageName;
                            list.set(size, resolveInfo2);
                        }
                    }
                } else if (zIsInstantApp || (resolveInfo.providerInfo.flags & 1048576) == 0) {
                    list.remove(size);
                }
            }
        }
        return list;
    }

    /* JADX WARN: Code duplicated, block: B:108:0x013d A[ADDED_TO_REGION, REMOVE, SYNTHETIC] */
    /* JADX WARN: Code duplicated, block: B:35:0x00fa  */
    /* JADX WARN: Code duplicated, block: B:41:0x0125  */
    /* JADX WARN: Code duplicated, block: B:43:0x012a  */
    /* JADX WARN: Code duplicated, block: B:52:0x0148  */
    @NonNull
    public List<ResolveInfo> queryIntentActivityOptionsInternal(Computer computer, ComponentName componentName, Intent[] intentArr, String[] strArr, Intent intent, String str, long j, int i) {
        List<ResolveInfo> list;
        long j2;
        int i2;
        Iterator<String> itActionsIterator;
        String str2;
        int i3;
        int i4;
        List<ResolveInfo> list2;
        long j3;
        ResolveInfo resolveInfo;
        ComponentName componentName2;
        ActivityInfo activityInfo;
        int size;
        int i5;
        List<ResolveInfo> list3;
        int i6;
        ResolveInfo resolveInfo2;
        String str3;
        if (!this.mUserManager.exists(i)) {
            return Collections.emptyList();
        }
        int callingUid = Binder.getCallingUid();
        long jUpdateFlagsForResolve = computer.updateFlagsForResolve(j, i, callingUid, false, computer.isImplicitImageCaptureIntentAndNotSetByDpc(intent, i, str, j));
        computer.enforceCrossUserPermission(callingUid, i, false, false, "query intent activity options");
        String action = intent.getAction();
        List<ResolveInfo> listQueryIntentActivitiesInternal = computer.queryIntentActivitiesInternal(intent, str, jUpdateFlagsForResolve | 64, i);
        String str4 = null;
        if (intentArr == null) {
            list = listQueryIntentActivitiesInternal;
            j2 = jUpdateFlagsForResolve;
            i2 = 0;
        } else {
            int i7 = 0;
            i2 = 0;
            while (i7 < intentArr.length) {
                Intent intent2 = intentArr[i7];
                if (intent2 == null) {
                    i3 = i7;
                    i4 = i2;
                    list2 = listQueryIntentActivitiesInternal;
                    j3 = jUpdateFlagsForResolve;
                } else {
                    String action2 = intent2.getAction();
                    if (action != null && action.equals(action2)) {
                        str2 = str4;
                    } else {
                        str2 = action2;
                    }
                    ComponentName component = intent2.getComponent();
                    if (component == null) {
                        i3 = i7;
                        i4 = i2;
                        list2 = listQueryIntentActivitiesInternal;
                        long j4 = jUpdateFlagsForResolve;
                        resolveInfo = resolveIntentInternal(computer, intent2, strArr != null ? strArr[i7] : str4, jUpdateFlagsForResolve, 0L, i, false, Binder.getCallingUid(), Binder.getCallingPid());
                        if (resolveInfo == null) {
                            j3 = j4;
                        } else {
                            this.mResolveInfoSupplier.get();
                            activityInfo = resolveInfo.activityInfo;
                            componentName2 = new ComponentName(activityInfo.applicationInfo.packageName, activityInfo.name);
                            j3 = j4;
                            size = list2.size();
                            i5 = i4;
                            while (i5 < size) {
                                List<ResolveInfo> list4 = list2;
                                resolveInfo2 = list4.get(i5);
                                if (resolveInfo2.activityInfo.name.equals(componentName2.getClassName()) || !resolveInfo2.activityInfo.applicationInfo.packageName.equals(componentName2.getPackageName())) {
                                    str3 = str2;
                                    if (str3 != null || !resolveInfo2.filter.matchAction(str3)) {
                                    }
                                    i5++;
                                    list2 = list4;
                                    str2 = str3;
                                } else {
                                    str3 = str2;
                                }
                                list4.remove(i5);
                                if (resolveInfo == null) {
                                    resolveInfo = resolveInfo2;
                                }
                                i5--;
                                size--;
                                i5++;
                                list2 = list4;
                                str2 = str3;
                            }
                            list3 = list2;
                            if (resolveInfo == null) {
                                resolveInfo = new ResolveInfo();
                                resolveInfo.activityInfo = activityInfo;
                            }
                            int i8 = i4;
                            list3.add(i8, resolveInfo);
                            i6 = i3;
                            resolveInfo.specificIndex = i6;
                            i2 = i8 + 1;
                        }
                    } else {
                        i3 = i7;
                        i4 = i2;
                        list2 = listQueryIntentActivitiesInternal;
                        j3 = jUpdateFlagsForResolve;
                        ActivityInfo activityInfo2 = computer.getActivityInfo(component, j3, i);
                        if (activityInfo2 != null) {
                            resolveInfo = null;
                            componentName2 = component;
                            activityInfo = activityInfo2;
                            size = list2.size();
                            i5 = i4;
                            while (i5 < size) {
                                List<ResolveInfo> list5 = list2;
                                resolveInfo2 = list5.get(i5);
                                if (resolveInfo2.activityInfo.name.equals(componentName2.getClassName())) {
                                    str3 = str2;
                                    if (str3 != null) {
                                    }
                                } else {
                                    str3 = str2;
                                    if (str3 != null) {
                                    }
                                }
                                i5++;
                                list2 = list5;
                                str2 = str3;
                            }
                            list3 = list2;
                            if (resolveInfo == null) {
                                resolveInfo = new ResolveInfo();
                                resolveInfo.activityInfo = activityInfo;
                            }
                            int i9 = i4;
                            list3.add(i9, resolveInfo);
                            i6 = i3;
                            resolveInfo.specificIndex = i6;
                            i2 = i9 + 1;
                        }
                    }
                    jUpdateFlagsForResolve = j3;
                    listQueryIntentActivitiesInternal = list3;
                    str4 = null;
                    i7 = i6 + 1;
                }
                list3 = list2;
                i2 = i4;
                i6 = i3;
                jUpdateFlagsForResolve = j3;
                listQueryIntentActivitiesInternal = list3;
                str4 = null;
                i7 = i6 + 1;
            }
            list = listQueryIntentActivitiesInternal;
            j2 = jUpdateFlagsForResolve;
        }
        int size2 = list.size();
        while (i2 < size2 - 1) {
            ResolveInfo resolveInfo3 = list.get(i2);
            if (resolveInfo3.filter != null && (itActionsIterator = resolveInfo3.filter.actionsIterator()) != null) {
                while (itActionsIterator.hasNext()) {
                    String next = itActionsIterator.next();
                    if (action == null || !action.equals(next)) {
                        int i10 = i2 + 1;
                        while (i10 < size2) {
                            ResolveInfo resolveInfo4 = list.get(i10);
                            if (resolveInfo4.filter != null && resolveInfo4.filter.hasAction(next)) {
                                list.remove(i10);
                                i10--;
                                size2--;
                            }
                            i10++;
                        }
                    }
                }
                if ((j2 & 64) == 0) {
                    resolveInfo3.filter = null;
                }
            }
            i2++;
        }
        if (componentName != null) {
            int size3 = list.size();
            for (int i11 = 0; i11 < size3; i11++) {
                ActivityInfo activityInfo3 = list.get(i11).activityInfo;
                if (componentName.getPackageName().equals(activityInfo3.applicationInfo.packageName) && componentName.getClassName().equals(activityInfo3.name)) {
                    list.remove(i11);
                    break;
                }
            }
        }
        if ((j2 & 64) == 0) {
            int size4 = list.size();
            for (int i12 = 0; i12 < size4; i12++) {
                list.get(i12).filter = null;
            }
        }
        return list;
    }
}
