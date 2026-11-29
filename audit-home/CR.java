package com.android.server.pm.resolution;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.AuxiliaryResolveInfo;
import android.content.pm.InstantAppResolveInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.DebugUtils;
import android.util.Log;
import android.util.Pair;
import android.util.Slog;
import com.android.internal.annotations.GuardedBy;
import com.android.internal.pm.pkg.component.ComponentMutateUtils;
import com.android.internal.pm.pkg.component.ParsedActivity;
import com.android.internal.pm.pkg.component.ParsedComponent;
import com.android.internal.pm.pkg.component.ParsedIntentInfo;
import com.android.internal.pm.pkg.component.ParsedMainComponent;
import com.android.internal.pm.pkg.component.ParsedProvider;
import com.android.internal.pm.pkg.component.ParsedProviderImpl;
import com.android.internal.pm.pkg.component.ParsedService;
import com.android.internal.util.ArrayUtils;
import com.android.server.IntentResolver;
import com.android.server.am.HostingRecord;
import com.android.server.pm.Computer;
import com.android.server.pm.PackageManagerException;
import com.android.server.pm.PackageManagerService;
import com.android.server.pm.PackageManagerTracedLock;
import com.android.server.pm.UserManagerService;
import com.android.server.pm.UserNeedsBadgingCache;
import com.android.server.pm.parsing.PackageInfoUtils;
import com.android.server.pm.pkg.AndroidPackage;
import com.android.server.pm.pkg.PackageStateInternal;
import com.android.server.pm.pkg.PackageStateUtils;
import com.android.server.pm.pkg.PackageUserStateInternal;
import com.android.server.pm.snapshot.PackageDataSnapshot;
import com.android.server.utils.Snappable;
import com.android.server.utils.SnapshotCache;
import com.cvte.os.CtvManagerInternal;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/* JADX INFO: loaded from: classes2.dex */
public class ComponentResolver extends ComponentResolverLocked implements Snappable<ComponentResolverApi> {
    private static final boolean DEBUG = false;
    private static final boolean DEBUG_FILTERS = false;
    private static final boolean DEBUG_SHOW_INFO = false;
    public static final Comparator<ResolveInfo> RESOLVE_PRIORITY_SORTER;
    private static final String TAG = "PackageManager";
    boolean mDeferProtectedFilters;
    List<Pair<ParsedMainComponent, ParsedIntentInfo>> mProtectedFilters;
    final SnapshotCache<ComponentResolverApi> mSnapshot;
    private static final boolean CVT_EN_LAUNCH_HOME_SELECTOR = SystemProperties.getBoolean("ro.CVT_EN_LAUNCH_HOME_SELECTOR", false);
    private static final Set<String> PROTECTED_ACTIONS = new ArraySet();

    static {
        PROTECTED_ACTIONS.add("android.intent.action.SEND");
        PROTECTED_ACTIONS.add("android.intent.action.SENDTO");
        PROTECTED_ACTIONS.add("android.intent.action.SEND_MULTIPLE");
        PROTECTED_ACTIONS.add("android.intent.action.VIEW");
        RESOLVE_PRIORITY_SORTER = new Comparator() { // from class: com.android.server.pm.resolution.ComponentResolver$$ExternalSyntheticLambda4
            @Override // java.util.Comparator
            public final int compare(Object obj, Object obj2) {
                return ComponentResolver.lambda$static$0((ResolveInfo) obj, (ResolveInfo) obj2);
            }
        };
    }

    private void onChanged() {
        dispatchChange(this);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ int lambda$static$0(ResolveInfo resolveInfo, ResolveInfo resolveInfo2) {
        int i = resolveInfo.priority;
        int i2 = resolveInfo2.priority;
        if (i != i2) {
            return i > i2 ? -1 : 1;
        }
        int i3 = resolveInfo.preferredOrder;
        int i4 = resolveInfo2.preferredOrder;
        if (i3 != i4) {
            return i3 > i4 ? -1 : 1;
        }
        if (resolveInfo.isDefault != resolveInfo2.isDefault) {
            return resolveInfo.isDefault ? -1 : 1;
        }
        int i5 = resolveInfo.match;
        int i6 = resolveInfo2.match;
        if (i5 != i6) {
            return i5 > i6 ? -1 : 1;
        }
        if (resolveInfo.system != resolveInfo2.system) {
            return resolveInfo.system ? -1 : 1;
        }
        if (resolveInfo.activityInfo != null) {
            return resolveInfo.activityInfo.packageName.compareTo(resolveInfo2.activityInfo.packageName);
        }
        if (resolveInfo.serviceInfo != null) {
            return resolveInfo.serviceInfo.packageName.compareTo(resolveInfo2.serviceInfo.packageName);
        }
        if (resolveInfo.providerInfo != null) {
            return resolveInfo.providerInfo.packageName.compareTo(resolveInfo2.providerInfo.packageName);
        }
        return 0;
    }

    public ComponentResolver(@NonNull UserManagerService userManagerService, @NonNull final UserNeedsBadgingCache userNeedsBadgingCache) {
        super(userManagerService);
        this.mDeferProtectedFilters = true;
        this.mActivities = new ActivityIntentResolver(userManagerService, userNeedsBadgingCache);
        this.mProviders = new ProviderIntentResolver(userManagerService);
        this.mReceivers = new ReceiverIntentResolver(userManagerService, userNeedsBadgingCache);
        this.mServices = new ServiceIntentResolver(userManagerService);
        this.mProvidersByAuthority = new ArrayMap<>();
        this.mDeferProtectedFilters = true;
        this.mSnapshot = new SnapshotCache<ComponentResolverApi>(this, this) { // from class: com.android.server.pm.resolution.ComponentResolver.1
            /* JADX WARN: Can't rename method to resolve collision */
            @Override // com.android.server.utils.SnapshotCache
            public ComponentResolverApi createSnapshot() {
                ComponentResolverSnapshot componentResolverSnapshot;
                PackageManagerTracedLock packageManagerTracedLock = ComponentResolver.this.mLock;
                PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
                synchronized (packageManagerTracedLock) {
                    try {
                        componentResolverSnapshot = new ComponentResolverSnapshot(ComponentResolver.this, userNeedsBadgingCache);
                    } finally {
                        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                    }
                }
                return componentResolverSnapshot;
            }
        };
    }

    /* JADX WARN: Can't rename method to resolve collision */
    @Override // com.android.server.utils.Snappable
    public ComponentResolverApi snapshot() {
        return this.mSnapshot.snapshot();
    }

    public void addAllComponents(AndroidPackage androidPackage, boolean z, @Nullable String str, @NonNull Computer computer) {
        ArrayList arrayList = new ArrayList();
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                addActivitiesLocked(computer, androidPackage, arrayList, z);
                addReceiversLocked(computer, androidPackage, z);
                addProvidersLocked(computer, androidPackage, z);
                addServicesLocked(computer, androidPackage, z);
                onChanged();
            } catch (Throwable th) {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
        for (int size = arrayList.size() - 1; size >= 0; size--) {
            Pair pair = (Pair) arrayList.get(size);
            PackageStateInternal disabledSystemPackage = computer.getDisabledSystemPackage(((ParsedActivity) pair.first).getPackageName());
            List<ParsedActivity> activities = null;
            AndroidPackage pkg = disabledSystemPackage == null ? null : disabledSystemPackage.getPkg();
            if (pkg != null) {
                activities = pkg.getActivities();
            }
            adjustPriority(computer, activities, (ParsedActivity) pair.first, (ParsedIntentInfo) pair.second, str);
            onChanged();
        }
    }

    public void removeAllComponents(AndroidPackage androidPackage, boolean z) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                removeAllComponentsLocked(androidPackage, z);
                onChanged();
            } finally {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    public void fixProtectedFilterPriorities(@Nullable String str) {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                if (this.mDeferProtectedFilters) {
                    this.mDeferProtectedFilters = false;
                    if (this.mProtectedFilters == null || this.mProtectedFilters.size() == 0) {
                        return;
                    }
                    List<Pair<ParsedMainComponent, ParsedIntentInfo>> list = this.mProtectedFilters;
                    this.mProtectedFilters = null;
                    for (int size = list.size() - 1; size >= 0; size--) {
                        Pair<ParsedMainComponent, ParsedIntentInfo> pair = list.get(size);
                        ParsedMainComponent parsedMainComponent = (ParsedMainComponent) pair.first;
                        IntentFilter intentFilter = ((ParsedIntentInfo) pair.second).getIntentFilter();
                        String packageName = parsedMainComponent.getPackageName();
                        parsedMainComponent.getClassName();
                        if (!packageName.equals(str)) {
                            intentFilter.setPriority(0);
                        }
                    }
                    onChanged();
                }
            } finally {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
    }

    @GuardedBy({"mLock"})
    private void addActivitiesLocked(@NonNull Computer computer, AndroidPackage androidPackage, List<Pair<ParsedActivity, ParsedIntentInfo>> list, boolean z) {
        int size = ArrayUtils.size(androidPackage.getActivities());
        for (int i = 0; i < size; i++) {
            this.mActivities.addActivity(computer, (ParsedActivity) androidPackage.getActivities().get(i), HostingRecord.HOSTING_TYPE_ACTIVITY, list);
        }
    }

    @GuardedBy({"mLock"})
    private void addProvidersLocked(@NonNull Computer computer, AndroidPackage androidPackage, boolean z) {
        ComponentName componentName;
        int size = ArrayUtils.size(androidPackage.getProviders());
        for (int i = 0; i < size; i++) {
            ParsedProvider parsedProvider = (ParsedProvider) androidPackage.getProviders().get(i);
            this.mProviders.addProvider(computer, parsedProvider);
            if (parsedProvider.getAuthority() != null) {
                String[] strArrSplit = parsedProvider.getAuthority().split(";");
                ComponentMutateUtils.setAuthority(parsedProvider, (String) null);
                for (int i2 = 0; i2 < strArrSplit.length; i2++) {
                    if (i2 == 1 && parsedProvider.isSyncable()) {
                        ParsedProvider parsedProviderImpl = new ParsedProviderImpl(parsedProvider);
                        ComponentMutateUtils.setSyncable(parsedProviderImpl, false);
                        parsedProvider = parsedProviderImpl;
                    }
                    if (!this.mProvidersByAuthority.containsKey(strArrSplit[i2])) {
                        this.mProvidersByAuthority.put(strArrSplit[i2], parsedProvider);
                        if (parsedProvider.getAuthority() == null) {
                            ComponentMutateUtils.setAuthority(parsedProvider, strArrSplit[i2]);
                        } else {
                            ComponentMutateUtils.setAuthority(parsedProvider, parsedProvider.getAuthority() + ";" + strArrSplit[i2]);
                        }
                    } else {
                        ParsedProvider parsedProvider2 = this.mProvidersByAuthority.get(strArrSplit[i2]);
                        if (parsedProvider2 == null || parsedProvider2.getComponentName() == null) {
                            componentName = null;
                        } else {
                            componentName = parsedProvider2.getComponentName();
                        }
                        Slog.w(TAG, "Skipping provider name " + strArrSplit[i2] + " (in package " + androidPackage.getPackageName() + "): name already used by " + (componentName != null ? componentName.getPackageName() : "?"));
                    }
                }
            }
        }
    }

    @GuardedBy({"mLock"})
    private void addReceiversLocked(@NonNull Computer computer, AndroidPackage androidPackage, boolean z) {
        int size = ArrayUtils.size(androidPackage.getReceivers());
        for (int i = 0; i < size; i++) {
            this.mReceivers.addActivity(computer, (ParsedActivity) androidPackage.getReceivers().get(i), "receiver", null);
        }
    }

    @GuardedBy({"mLock"})
    private void addServicesLocked(@NonNull Computer computer, AndroidPackage androidPackage, boolean z) {
        int size = ArrayUtils.size(androidPackage.getServices());
        for (int i = 0; i < size; i++) {
            this.mServices.addService(computer, (ParsedService) androidPackage.getServices().get(i));
        }
    }

    private static <T> void getIntentListSubset(List<ParsedIntentInfo> list, Function<IntentFilter, Iterator<T>> function, Iterator<T> it) {
        boolean z;
        while (it.hasNext() && list.size() != 0) {
            T next = it.next();
            Iterator<ParsedIntentInfo> it2 = list.iterator();
            while (it2.hasNext()) {
                Iterator<T> itApply = function.apply(it2.next().getIntentFilter());
                while (true) {
                    if (itApply != null && itApply.hasNext()) {
                        T next2 = itApply.next();
                        if (next2 != null && next2.equals(next)) {
                            z = true;
                            break;
                        }
                    } else {
                        z = false;
                        break;
                    }
                }
                if (!z) {
                    it2.remove();
                }
            }
        }
    }

    private static boolean isProtectedAction(IntentFilter intentFilter) {
        Iterator<String> itActionsIterator = intentFilter.actionsIterator();
        while (itActionsIterator != null && itActionsIterator.hasNext()) {
            if (PROTECTED_ACTIONS.contains(itActionsIterator.next())) {
                return true;
            }
        }
        return false;
    }

    private static ParsedActivity findMatchingActivity(List<ParsedActivity> list, ParsedActivity parsedActivity) {
        for (ParsedActivity parsedActivity2 : list) {
            if (parsedActivity2.getName().equals(parsedActivity.getName())) {
                return parsedActivity2;
            }
            if (parsedActivity2.getName().equals(parsedActivity.getTargetActivity())) {
                return parsedActivity2;
            }
            if (parsedActivity2.getTargetActivity() != null) {
                if (parsedActivity2.getTargetActivity().equals(parsedActivity.getName())) {
                    return parsedActivity2;
                }
                if (parsedActivity2.getTargetActivity().equals(parsedActivity.getTargetActivity())) {
                    return parsedActivity2;
                }
            }
        }
        return null;
    }

    private void adjustPriority(@NonNull Computer computer, List<ParsedActivity> list, ParsedActivity parsedActivity, ParsedIntentInfo parsedIntentInfo, String str) {
        IntentFilter intentFilter = parsedIntentInfo.getIntentFilter();
        if (intentFilter.getPriority() <= 0) {
            return;
        }
        String packageName = parsedActivity.getPackageName();
        boolean zIsPrivileged = computer.getPackageStateInternal(packageName).isPrivileged();
        parsedActivity.getClassName();
        int iMax = 0;
        if (!zIsPrivileged) {
            intentFilter.setPriority(0);
            return;
        }
        if (isProtectedAction(intentFilter)) {
            if (this.mDeferProtectedFilters) {
                if (this.mProtectedFilters == null) {
                    this.mProtectedFilters = new ArrayList();
                }
                this.mProtectedFilters.add(Pair.create(parsedActivity, parsedIntentInfo));
                return;
            } else {
                if (packageName.equals(str)) {
                    return;
                }
                intentFilter.setPriority(0);
                return;
            }
        }
        if (list == null) {
            return;
        }
        ParsedActivity parsedActivityFindMatchingActivity = findMatchingActivity(list, parsedActivity);
        if (parsedActivityFindMatchingActivity == null) {
            intentFilter.setPriority(0);
            return;
        }
        ArrayList arrayList = new ArrayList(parsedActivityFindMatchingActivity.getIntents());
        Iterator<String> itActionsIterator = intentFilter.actionsIterator();
        if (itActionsIterator != null) {
            getIntentListSubset(arrayList, new Function() { // from class: com.android.server.pm.resolution.ComponentResolver$$ExternalSyntheticLambda0
                @Override // java.util.function.Function
                public final Object apply(Object obj) {
                    return ((IntentFilter) obj).actionsIterator();
                }
            }, itActionsIterator);
            if (arrayList.size() == 0) {
                intentFilter.setPriority(0);
                return;
            }
        }
        Iterator<String> itCategoriesIterator = intentFilter.categoriesIterator();
        if (itCategoriesIterator != null) {
            getIntentListSubset(arrayList, new Function() { // from class: com.android.server.pm.resolution.ComponentResolver$$ExternalSyntheticLambda1
                @Override // java.util.function.Function
                public final Object apply(Object obj) {
                    return ((IntentFilter) obj).categoriesIterator();
                }
            }, itCategoriesIterator);
            if (arrayList.size() == 0) {
                intentFilter.setPriority(0);
                return;
            }
        }
        Iterator<String> itSchemesIterator = intentFilter.schemesIterator();
        if (itSchemesIterator != null) {
            getIntentListSubset(arrayList, new Function() { // from class: com.android.server.pm.resolution.ComponentResolver$$ExternalSyntheticLambda2
                @Override // java.util.function.Function
                public final Object apply(Object obj) {
                    return ((IntentFilter) obj).schemesIterator();
                }
            }, itSchemesIterator);
            if (arrayList.size() == 0) {
                intentFilter.setPriority(0);
                return;
            }
        }
        Iterator<IntentFilter.AuthorityEntry> itAuthoritiesIterator = intentFilter.authoritiesIterator();
        if (itAuthoritiesIterator != null) {
            getIntentListSubset(arrayList, new Function() { // from class: com.android.server.pm.resolution.ComponentResolver$$ExternalSyntheticLambda3
                @Override // java.util.function.Function
                public final Object apply(Object obj) {
                    return ((IntentFilter) obj).authoritiesIterator();
                }
            }, itAuthoritiesIterator);
            if (arrayList.size() == 0) {
                intentFilter.setPriority(0);
                return;
            }
        }
        for (int size = arrayList.size() - 1; size >= 0; size--) {
            iMax = Math.max(iMax, ((ParsedIntentInfo) arrayList.get(size)).getIntentFilter().getPriority());
        }
        if (intentFilter.getPriority() > iMax) {
            intentFilter.setPriority(iMax);
        }
    }

    @GuardedBy({"mLock"})
    private void removeAllComponentsLocked(AndroidPackage androidPackage, boolean z) {
        int size = ArrayUtils.size(androidPackage.getActivities());
        for (int i = 0; i < size; i++) {
            this.mActivities.removeActivity((ParsedActivity) androidPackage.getActivities().get(i), HostingRecord.HOSTING_TYPE_ACTIVITY);
        }
        int size2 = ArrayUtils.size(androidPackage.getProviders());
        for (int i2 = 0; i2 < size2; i2++) {
            ParsedProvider parsedProvider = (ParsedProvider) androidPackage.getProviders().get(i2);
            this.mProviders.removeProvider(parsedProvider);
            if (parsedProvider.getAuthority() != null) {
                String[] strArrSplit = parsedProvider.getAuthority().split(";");
                for (int i3 = 0; i3 < strArrSplit.length; i3++) {
                    if (this.mProvidersByAuthority.get(strArrSplit[i3]) == parsedProvider) {
                        this.mProvidersByAuthority.remove(strArrSplit[i3]);
                    }
                }
            }
        }
        int size3 = ArrayUtils.size(androidPackage.getReceivers());
        for (int i4 = 0; i4 < size3; i4++) {
            this.mReceivers.removeActivity((ParsedActivity) androidPackage.getReceivers().get(i4), "receiver");
        }
        int size4 = ArrayUtils.size(androidPackage.getServices());
        for (int i5 = 0; i5 < size4; i5++) {
            this.mServices.removeService((ParsedService) androidPackage.getServices().get(i5));
        }
    }

    public void assertProvidersNotDefined(@NonNull AndroidPackage androidPackage) throws PackageManagerException {
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                int size = ArrayUtils.size(androidPackage.getProviders());
                for (int i = 0; i < size; i++) {
                    ParsedProvider parsedProvider = (ParsedProvider) androidPackage.getProviders().get(i);
                    if (parsedProvider.getAuthority() != null) {
                        String[] strArrSplit = parsedProvider.getAuthority().split(";");
                        for (int i2 = 0; i2 < strArrSplit.length; i2++) {
                            if (this.mProvidersByAuthority.containsKey(strArrSplit[i2])) {
                                ParsedProvider parsedProvider2 = this.mProvidersByAuthority.get(strArrSplit[i2]);
                                String packageName = (parsedProvider2 == null || parsedProvider2.getComponentName() == null) ? "?" : parsedProvider2.getComponentName().getPackageName();
                                if (!packageName.equals(androidPackage.getPackageName())) {
                                    throw new PackageManagerException(-13, "Can't install because provider name " + strArrSplit[i2] + " (in package " + androidPackage.getPackageName() + ") is already used by " + packageName);
                                }
                            }
                        }
                    }
                }
            } catch (Throwable th) {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
    }

    private static abstract class MimeGroupsAwareIntentResolver<F extends Pair<? extends ParsedComponent, ParsedIntentInfo>, R> extends IntentResolver<F, R> {
        private boolean mIsUpdatingMimeGroup;
        private final ArrayMap<String, F[]> mMimeGroupToFilter;

        @NonNull
        protected final UserManagerService mUserManager;

        MimeGroupsAwareIntentResolver(@NonNull UserManagerService userManagerService) {
            this.mMimeGroupToFilter = new ArrayMap<>();
            this.mIsUpdatingMimeGroup = false;
            this.mUserManager = userManagerService;
        }

        MimeGroupsAwareIntentResolver(MimeGroupsAwareIntentResolver<F, R> mimeGroupsAwareIntentResolver, @NonNull UserManagerService userManagerService) {
            this.mMimeGroupToFilter = new ArrayMap<>();
            this.mIsUpdatingMimeGroup = false;
            this.mUserManager = userManagerService;
            copyFrom(mimeGroupsAwareIntentResolver);
            copyInto(this.mMimeGroupToFilter, mimeGroupsAwareIntentResolver.mMimeGroupToFilter);
            this.mIsUpdatingMimeGroup = mimeGroupsAwareIntentResolver.mIsUpdatingMimeGroup;
        }

        @Override // com.android.server.IntentResolver
        public void addFilter(@Nullable PackageDataSnapshot packageDataSnapshot, F f) {
            IntentFilter intentFilter = getIntentFilter(f);
            applyMimeGroups((Computer) packageDataSnapshot, f);
            super.addFilter(packageDataSnapshot, f);
            if (!this.mIsUpdatingMimeGroup) {
                register_intent_filter(f, intentFilter.mimeGroupsIterator(), this.mMimeGroupToFilter, "      MimeGroup: ");
            }
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public void removeFilterInternal(F f) {
            IntentFilter intentFilter = getIntentFilter(f);
            if (!this.mIsUpdatingMimeGroup) {
                unregister_intent_filter(f, intentFilter.mimeGroupsIterator(), this.mMimeGroupToFilter, "      MimeGroup: ");
            }
            super.removeFilterInternal(f);
            intentFilter.clearDynamicDataTypes();
        }

        public boolean updateMimeGroup(@NonNull Computer computer, String str, String str2) {
            F[] fArr = this.mMimeGroupToFilter.get(str2);
            int length = fArr != null ? fArr.length : 0;
            this.mIsUpdatingMimeGroup = true;
            boolean zUpdateFilter = false;
            for (int i = 0; i < length; i++) {
                F f = fArr[i];
                if (f == null) {
                    break;
                }
                if (isPackageForFilter(str, f)) {
                    zUpdateFilter |= updateFilter(computer, f);
                }
            }
            this.mIsUpdatingMimeGroup = false;
            return zUpdateFilter;
        }

        private boolean updateFilter(@NonNull Computer computer, F f) {
            IntentFilter intentFilter = getIntentFilter(f);
            List listDataTypes = intentFilter.dataTypes();
            removeFilter(f);
            addFilter((PackageDataSnapshot) computer, (Pair) f);
            return !equalLists(listDataTypes, intentFilter.dataTypes());
        }

        private boolean equalLists(List<String> list, List<String> list2) {
            if (list == null) {
                return list2 == null;
            }
            if (list2 == null || list.size() != list2.size()) {
                return false;
            }
            Collections.sort(list);
            Collections.sort(list2);
            return list.equals(list2);
        }

        private void applyMimeGroups(@NonNull Computer computer, F f) {
            Set<String> setEmptyList;
            IntentFilter intentFilter = getIntentFilter(f);
            for (int iCountMimeGroups = intentFilter.countMimeGroups() - 1; iCountMimeGroups >= 0; iCountMimeGroups--) {
                PackageStateInternal packageStateInternal = computer.getPackageStateInternal(((ParsedComponent) ((Pair) f).first).getPackageName());
                if (packageStateInternal == null) {
                    setEmptyList = Collections.emptyList();
                } else {
                    setEmptyList = packageStateInternal.getMimeGroups().get(intentFilter.getMimeGroup(iCountMimeGroups));
                }
                Iterator it = setEmptyList.iterator();
                while (it.hasNext()) {
                    try {
                        intentFilter.addDynamicDataType((String) it.next());
                    } catch (IntentFilter.MalformedMimeTypeException e) {
                    }
                }
            }
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public boolean isFilterStopped(@NonNull Computer computer, F f, int i) {
            if (!this.mUserManager.exists(i)) {
                return true;
            }
            PackageStateInternal packageStateInternal = computer.getPackageStateInternal(((ParsedComponent) ((Pair) f).first).getPackageName());
            if (packageStateInternal == null || packageStateInternal.getPkg() == null) {
                return false;
            }
            if (packageStateInternal.isSystem()) {
                return packageStateInternal.isScannedAsStoppedSystemApp() && packageStateInternal.getUserStateOrDefault(i).isStopped();
            }
            return packageStateInternal.getUserStateOrDefault(i).isStopped();
        }
    }

    public static class ActivityIntentResolver extends MimeGroupsAwareIntentResolver<Pair<ParsedActivity, ParsedIntentInfo>, ResolveInfo> {
        protected final ArrayMap<ComponentName, ParsedActivity> mActivities;

        @NonNull
        private final UserNeedsBadgingCache mUserNeedsBadging;

        @Override // com.android.server.pm.resolution.ComponentResolver.MimeGroupsAwareIntentResolver
        public /* bridge */ /* synthetic */ void addFilter(@Nullable PackageDataSnapshot packageDataSnapshot, Pair pair) {
            super.addFilter(packageDataSnapshot, pair);
        }

        @Override // com.android.server.IntentResolver
        protected /* bridge */ /* synthetic */ boolean allowFilterResult(Object obj, List list) {
            return allowFilterResult((Pair<ParsedActivity, ParsedIntentInfo>) obj, (List<ResolveInfo>) list);
        }

        @Override // com.android.server.pm.resolution.ComponentResolver.MimeGroupsAwareIntentResolver
        public /* bridge */ /* synthetic */ boolean updateMimeGroup(@NonNull Computer computer, String str, String str2) {
            return super.updateMimeGroup(computer, str, str2);
        }

        ActivityIntentResolver(@NonNull UserManagerService userManagerService, @NonNull UserNeedsBadgingCache userNeedsBadgingCache) {
            super(userManagerService);
            this.mActivities = new ArrayMap<>();
            this.mUserNeedsBadging = userNeedsBadgingCache;
        }

        ActivityIntentResolver(@NonNull ActivityIntentResolver activityIntentResolver, @NonNull UserManagerService userManagerService, @NonNull UserNeedsBadgingCache userNeedsBadgingCache) {
            super(activityIntentResolver, userManagerService);
            this.mActivities = new ArrayMap<>();
            this.mActivities.putAll((ArrayMap<? extends ComponentName, ? extends ParsedActivity>) activityIntentResolver.mActivities);
            this.mUserNeedsBadging = userNeedsBadgingCache;
        }

        @Override // com.android.server.IntentResolver
        public List<ResolveInfo> queryIntent(@NonNull PackageDataSnapshot packageDataSnapshot, Intent intent, String str, boolean z, int i) {
            if (this.mUserManager.exists(i)) {
                return super.queryIntent(packageDataSnapshot, intent, str, z, i, z ? 65536 : 0);
            }
            return null;
        }

        List<ResolveInfo> queryIntent(@NonNull Computer computer, Intent intent, String str, long j, int i) {
            if (this.mUserManager.exists(i)) {
                return super.queryIntent(computer, intent, str, (65536 & j) != 0, i, j);
            }
            return null;
        }

        List<ResolveInfo> queryIntentForPackage(@NonNull Computer computer, Intent intent, String str, long j, List<ParsedActivity> list, int i) {
            if (!this.mUserManager.exists(i)) {
                return null;
            }
            if (list == null) {
                return Collections.emptyList();
            }
            boolean z = (j & 65536) != 0;
            int size = list.size();
            ArrayList arrayList = new ArrayList(size);
            for (int i2 = 0; i2 < size; i2++) {
                ParsedActivity parsedActivity = list.get(i2);
                List intents = parsedActivity.getIntents();
                if (!intents.isEmpty()) {
                    Pair<ParsedActivity, ParsedIntentInfo>[] pairArrNewArray = newArray(intents.size());
                    for (int i3 = 0; i3 < intents.size(); i3++) {
                        pairArrNewArray[i3] = Pair.create(parsedActivity, (ParsedIntentInfo) intents.get(i3));
                    }
                    arrayList.add(pairArrNewArray);
                }
            }
            return super.queryIntentFromList(computer, intent, str, z, arrayList, i, j);
        }

        protected void addActivity(@NonNull Computer computer, ParsedActivity parsedActivity, String str, List<Pair<ParsedActivity, ParsedIntentInfo>> list) {
            this.mActivities.put(parsedActivity.getComponentName(), parsedActivity);
            int size = parsedActivity.getIntents().size();
            for (int i = 0; i < size; i++) {
                ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) parsedActivity.getIntents().get(i);
                IntentFilter intentFilter = parsedIntentInfo.getIntentFilter();
                if (list != null && HostingRecord.HOSTING_TYPE_ACTIVITY.equals(str)) {
                    list.add(Pair.create(parsedActivity, parsedIntentInfo));
                }
                if (!intentFilter.debugCheck()) {
                    Log.w(ComponentResolver.TAG, "==> For Activity " + parsedActivity.getName());
                }
                addFilter((PackageDataSnapshot) computer, Pair.create(parsedActivity, parsedIntentInfo));
            }
        }

        protected void removeActivity(ParsedActivity parsedActivity, String str) {
            this.mActivities.remove(parsedActivity.getComponentName());
            int size = parsedActivity.getIntents().size();
            for (int i = 0; i < size; i++) {
                ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) parsedActivity.getIntents().get(i);
                parsedIntentInfo.getIntentFilter();
                removeFilter(Pair.create(parsedActivity, parsedIntentInfo));
            }
        }

        protected boolean allowFilterResult(Pair<ParsedActivity, ParsedIntentInfo> pair, List<ResolveInfo> list) {
            for (int size = list.size() - 1; size >= 0; size--) {
                ActivityInfo activityInfo = list.get(size).activityInfo;
                if (Objects.equals(activityInfo.name, ((ParsedActivity) pair.first).getName()) && Objects.equals(activityInfo.packageName, ((ParsedActivity) pair.first).getPackageName())) {
                    return false;
                }
            }
            return true;
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public Pair<ParsedActivity, ParsedIntentInfo>[] newArray(int i) {
            return new Pair[i];
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public boolean isPackageForFilter(String str, Pair<ParsedActivity, ParsedIntentInfo> pair) {
            return str.equals(((ParsedActivity) pair.first).getPackageName());
        }

        private void log(String str, ParsedIntentInfo parsedIntentInfo, int i, int i2) {
            Slog.w(ComponentResolver.TAG, str + "; match: " + DebugUtils.flagsToString(IntentFilter.class, "MATCH_", i) + "; userId: " + i2 + "; intent info: " + parsedIntentInfo);
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public ResolveInfo newResult(@NonNull Computer computer, Pair<ParsedActivity, ParsedIntentInfo> pair, int i, int i2, long j) {
            ParsedActivity parsedActivity = (ParsedActivity) pair.first;
            ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) pair.second;
            IntentFilter intentFilter = parsedIntentInfo.getIntentFilter();
            if (!this.mUserManager.exists(i2)) {
                return null;
            }
            PackageStateInternal packageStateInternal = computer.getPackageStateInternal(parsedActivity.getPackageName());
            if (packageStateInternal == null || packageStateInternal.getPkg() == null || !PackageStateUtils.isEnabledAndMatches(packageStateInternal, (ParsedMainComponent) parsedActivity, j, i2)) {
                if (!ComponentResolver.CVT_EN_LAUNCH_HOME_SELECTOR || !((Boolean) CtvManagerInternal.callGeneric(14, "ContainPackage", true, new Object[]{"thirdPartHome", parsedActivity.getPackageName()})).booleanValue()) {
                    return null;
                }
                Slog.i(ComponentResolver.TAG, "do not skip thirdpart home");
            }
            PackageUserStateInternal userStateOrDefault = packageStateInternal.getUserStateOrDefault(i2);
            ActivityInfo activityInfoGenerateActivityInfo = PackageInfoUtils.generateActivityInfo(packageStateInternal.getPkg(), parsedActivity, j, userStateOrDefault, i2, packageStateInternal);
            if (activityInfoGenerateActivityInfo == null) {
                return null;
            }
            boolean z = (33554432 & j) != 0;
            boolean z2 = (16777216 & j) != 0;
            boolean z3 = z2 && intentFilter.isVisibleToInstantApp() && (!z || intentFilter.isExplicitlyVisibleToInstantApp());
            boolean z4 = (j & 8388608) != 0;
            if (z2 && !z3 && !userStateOrDefault.isInstantApp()) {
                return null;
            }
            if (!z4 && userStateOrDefault.isInstantApp()) {
                return null;
            }
            if (userStateOrDefault.isInstantApp() && packageStateInternal.isUpdateAvailable()) {
                return null;
            }
            ResolveInfo resolveInfo = new ResolveInfo(intentFilter.hasCategory("android.intent.category.BROWSABLE"));
            resolveInfo.activityInfo = activityInfoGenerateActivityInfo;
            if ((64 & j) != 0) {
                resolveInfo.filter = intentFilter;
            }
            resolveInfo.handleAllWebDataURI = intentFilter.handleAllWebDataURI();
            resolveInfo.priority = intentFilter.getPriority();
            resolveInfo.match = i;
            resolveInfo.isDefault = parsedIntentInfo.isHasDefault();
            resolveInfo.labelRes = parsedIntentInfo.getLabelRes();
            resolveInfo.nonLocalizedLabel = parsedIntentInfo.getNonLocalizedLabel();
            if (this.mUserNeedsBadging.get(i2)) {
                resolveInfo.noResourceId = true;
            } else {
                resolveInfo.icon = parsedIntentInfo.getIcon();
            }
            resolveInfo.iconResourceId = parsedIntentInfo.getIcon();
            resolveInfo.system = resolveInfo.activityInfo.applicationInfo.isSystemApp();
            resolveInfo.isInstantAppAvailable = userStateOrDefault.isInstantApp();
            resolveInfo.userHandle = UserHandle.of(i2);
            return resolveInfo;
        }

        @Override // com.android.server.IntentResolver
        protected void sortResults(List<ResolveInfo> list) {
            list.sort(ComponentResolver.RESOLVE_PRIORITY_SORTER);
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public void dumpFilter(PrintWriter printWriter, String str, Pair<ParsedActivity, ParsedIntentInfo> pair) {
            ParsedActivity parsedActivity = (ParsedActivity) pair.first;
            ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) pair.second;
            printWriter.print(str);
            printWriter.print(Integer.toHexString(System.identityHashCode(parsedActivity)));
            printWriter.print(' ');
            ComponentName.printShortString(printWriter, parsedActivity.getPackageName(), parsedActivity.getClassName());
            printWriter.print(" filter ");
            printWriter.println(Integer.toHexString(System.identityHashCode(parsedIntentInfo)));
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public Object filterToLabel(Pair<ParsedActivity, ParsedIntentInfo> pair) {
            return pair;
        }

        @Override // com.android.server.IntentResolver
        protected void dumpFilterLabel(PrintWriter printWriter, String str, Object obj, int i) {
            Pair pair = (Pair) obj;
            printWriter.print(str);
            printWriter.print(Integer.toHexString(System.identityHashCode(pair.first)));
            printWriter.print(' ');
            ComponentName.printShortString(printWriter, ((ParsedActivity) pair.first).getPackageName(), ((ParsedActivity) pair.first).getClassName());
            if (i > 1) {
                printWriter.print(" (");
                printWriter.print(i);
                printWriter.print(" filters)");
            }
            printWriter.println();
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public IntentFilter getIntentFilter(@NonNull Pair<ParsedActivity, ParsedIntentInfo> pair) {
            return ((ParsedIntentInfo) pair.second).getIntentFilter();
        }

        protected List<ParsedActivity> getResolveList(AndroidPackage androidPackage) {
            return androidPackage.getActivities();
        }
    }

    public static final class ReceiverIntentResolver extends ActivityIntentResolver {
        ReceiverIntentResolver(@NonNull UserManagerService userManagerService, @NonNull UserNeedsBadgingCache userNeedsBadgingCache) {
            super(userManagerService, userNeedsBadgingCache);
        }

        ReceiverIntentResolver(@NonNull ReceiverIntentResolver receiverIntentResolver, @NonNull UserManagerService userManagerService, @NonNull UserNeedsBadgingCache userNeedsBadgingCache) {
            super(receiverIntentResolver, userManagerService, userNeedsBadgingCache);
        }

        @Override // com.android.server.pm.resolution.ComponentResolver.ActivityIntentResolver
        protected List<ParsedActivity> getResolveList(AndroidPackage androidPackage) {
            return androidPackage.getReceivers();
        }
    }

    public static final class ProviderIntentResolver extends MimeGroupsAwareIntentResolver<Pair<ParsedProvider, ParsedIntentInfo>, ResolveInfo> {
        final ArrayMap<ComponentName, ParsedProvider> mProviders;

        @Override // com.android.server.pm.resolution.ComponentResolver.MimeGroupsAwareIntentResolver
        public /* bridge */ /* synthetic */ void addFilter(@Nullable PackageDataSnapshot packageDataSnapshot, Pair pair) {
            super.addFilter(packageDataSnapshot, pair);
        }

        @Override // com.android.server.IntentResolver
        protected /* bridge */ /* synthetic */ boolean allowFilterResult(Object obj, List list) {
            return allowFilterResult((Pair<ParsedProvider, ParsedIntentInfo>) obj, (List<ResolveInfo>) list);
        }

        @Override // com.android.server.pm.resolution.ComponentResolver.MimeGroupsAwareIntentResolver
        public /* bridge */ /* synthetic */ boolean updateMimeGroup(@NonNull Computer computer, String str, String str2) {
            return super.updateMimeGroup(computer, str, str2);
        }

        ProviderIntentResolver(@NonNull UserManagerService userManagerService) {
            super(userManagerService);
            this.mProviders = new ArrayMap<>();
        }

        ProviderIntentResolver(@NonNull ProviderIntentResolver providerIntentResolver, @NonNull UserManagerService userManagerService) {
            super(providerIntentResolver, userManagerService);
            this.mProviders = new ArrayMap<>();
            this.mProviders.putAll((ArrayMap<? extends ComponentName, ? extends ParsedProvider>) providerIntentResolver.mProviders);
        }

        @Override // com.android.server.IntentResolver
        public List<ResolveInfo> queryIntent(@NonNull PackageDataSnapshot packageDataSnapshot, Intent intent, String str, boolean z, int i) {
            if (!this.mUserManager.exists(i)) {
                return null;
            }
            return super.queryIntent(packageDataSnapshot, intent, str, z, i, z ? 65536L : 0L);
        }

        @Nullable
        List<ResolveInfo> queryIntent(@NonNull Computer computer, Intent intent, String str, long j, int i) {
            if (this.mUserManager.exists(i)) {
                return super.queryIntent(computer, intent, str, (65536 & j) != 0, i, j);
            }
            return null;
        }

        @Nullable
        List<ResolveInfo> queryIntentForPackage(@NonNull Computer computer, Intent intent, String str, long j, List<ParsedProvider> list, int i) {
            if (!this.mUserManager.exists(i)) {
                return null;
            }
            if (list == null) {
                return Collections.emptyList();
            }
            boolean z = (j & 65536) != 0;
            int size = list.size();
            ArrayList arrayList = new ArrayList(size);
            for (int i2 = 0; i2 < size; i2++) {
                ParsedProvider parsedProvider = list.get(i2);
                List intents = parsedProvider.getIntents();
                if (!intents.isEmpty()) {
                    Pair<ParsedProvider, ParsedIntentInfo>[] pairArrNewArray = newArray(intents.size());
                    for (int i3 = 0; i3 < intents.size(); i3++) {
                        pairArrNewArray[i3] = Pair.create(parsedProvider, (ParsedIntentInfo) intents.get(i3));
                    }
                    arrayList.add(pairArrNewArray);
                }
            }
            return super.queryIntentFromList(computer, intent, str, z, arrayList, i, j);
        }

        void addProvider(@NonNull Computer computer, ParsedProvider parsedProvider) {
            if (this.mProviders.containsKey(parsedProvider.getComponentName())) {
                Slog.w(ComponentResolver.TAG, "Provider " + parsedProvider.getComponentName() + " already defined; ignoring");
                return;
            }
            this.mProviders.put(parsedProvider.getComponentName(), parsedProvider);
            int size = parsedProvider.getIntents().size();
            for (int i = 0; i < size; i++) {
                ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) parsedProvider.getIntents().get(i);
                if (!parsedIntentInfo.getIntentFilter().debugCheck()) {
                    Log.w(ComponentResolver.TAG, "==> For Provider " + parsedProvider.getName());
                }
                addFilter((PackageDataSnapshot) computer, Pair.create(parsedProvider, parsedIntentInfo));
            }
        }

        void removeProvider(ParsedProvider parsedProvider) {
            this.mProviders.remove(parsedProvider.getComponentName());
            int size = parsedProvider.getIntents().size();
            for (int i = 0; i < size; i++) {
                ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) parsedProvider.getIntents().get(i);
                parsedIntentInfo.getIntentFilter();
                removeFilter(Pair.create(parsedProvider, parsedIntentInfo));
            }
        }

        protected boolean allowFilterResult(Pair<ParsedProvider, ParsedIntentInfo> pair, List<ResolveInfo> list) {
            for (int size = list.size() - 1; size >= 0; size--) {
                ProviderInfo providerInfo = list.get(size).providerInfo;
                if (Objects.equals(providerInfo.name, ((ParsedProvider) pair.first).getClassName()) && Objects.equals(providerInfo.packageName, ((ParsedProvider) pair.first).getPackageName())) {
                    return false;
                }
            }
            return true;
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public Pair<ParsedProvider, ParsedIntentInfo>[] newArray(int i) {
            return new Pair[i];
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public boolean isPackageForFilter(String str, Pair<ParsedProvider, ParsedIntentInfo> pair) {
            return str.equals(((ParsedProvider) pair.first).getPackageName());
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public ResolveInfo newResult(@NonNull Computer computer, Pair<ParsedProvider, ParsedIntentInfo> pair, int i, int i2, long j) {
            ApplicationInfo applicationInfoGenerateApplicationInfo;
            ProviderInfo providerInfoGenerateProviderInfo;
            if (!this.mUserManager.exists(i2)) {
                return null;
            }
            ParsedProvider parsedProvider = (ParsedProvider) pair.first;
            ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) pair.second;
            IntentFilter intentFilter = parsedIntentInfo.getIntentFilter();
            PackageStateInternal packageStateInternal = computer.getPackageStateInternal(parsedProvider.getPackageName());
            if (packageStateInternal == null || packageStateInternal.getPkg() == null || !PackageStateUtils.isEnabledAndMatches(packageStateInternal, (ParsedMainComponent) parsedProvider, j, i2)) {
                return null;
            }
            PackageUserStateInternal userStateOrDefault = packageStateInternal.getUserStateOrDefault(i2);
            boolean z = (16777216 & j) != 0;
            boolean z2 = (8388608 & j) != 0;
            if (z && !intentFilter.isVisibleToInstantApp() && !userStateOrDefault.isInstantApp()) {
                return null;
            }
            if (!z2 && userStateOrDefault.isInstantApp()) {
                return null;
            }
            if ((userStateOrDefault.isInstantApp() && packageStateInternal.isUpdateAvailable()) || (applicationInfoGenerateApplicationInfo = PackageInfoUtils.generateApplicationInfo(packageStateInternal.getPkg(), j, userStateOrDefault, i2, packageStateInternal)) == null || (providerInfoGenerateProviderInfo = PackageInfoUtils.generateProviderInfo(packageStateInternal.getPkg(), parsedProvider, j, userStateOrDefault, applicationInfoGenerateApplicationInfo, i2, packageStateInternal)) == null) {
                return null;
            }
            ResolveInfo resolveInfo = new ResolveInfo();
            resolveInfo.providerInfo = providerInfoGenerateProviderInfo;
            if ((64 & j) != 0) {
                resolveInfo.filter = intentFilter;
            }
            resolveInfo.priority = intentFilter.getPriority();
            resolveInfo.match = i;
            resolveInfo.isDefault = parsedIntentInfo.isHasDefault();
            resolveInfo.labelRes = parsedIntentInfo.getLabelRes();
            resolveInfo.nonLocalizedLabel = parsedIntentInfo.getNonLocalizedLabel();
            resolveInfo.icon = parsedIntentInfo.getIcon();
            resolveInfo.system = resolveInfo.providerInfo.applicationInfo.isSystemApp();
            return resolveInfo;
        }

        @Override // com.android.server.IntentResolver
        protected void sortResults(List<ResolveInfo> list) {
            list.sort(ComponentResolver.RESOLVE_PRIORITY_SORTER);
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public void dumpFilter(PrintWriter printWriter, String str, Pair<ParsedProvider, ParsedIntentInfo> pair) {
            ParsedProvider parsedProvider = (ParsedProvider) pair.first;
            ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) pair.second;
            printWriter.print(str);
            printWriter.print(Integer.toHexString(System.identityHashCode(parsedProvider)));
            printWriter.print(' ');
            ComponentName.printShortString(printWriter, parsedProvider.getPackageName(), parsedProvider.getClassName());
            printWriter.print(" filter ");
            printWriter.println(Integer.toHexString(System.identityHashCode(parsedIntentInfo)));
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public Object filterToLabel(Pair<ParsedProvider, ParsedIntentInfo> pair) {
            return pair;
        }

        @Override // com.android.server.IntentResolver
        protected void dumpFilterLabel(PrintWriter printWriter, String str, Object obj, int i) {
            Pair pair = (Pair) obj;
            printWriter.print(str);
            printWriter.print(Integer.toHexString(System.identityHashCode(pair.first)));
            printWriter.print(' ');
            ComponentName.printShortString(printWriter, ((ParsedProvider) pair.first).getPackageName(), ((ParsedProvider) pair.first).getClassName());
            if (i > 1) {
                printWriter.print(" (");
                printWriter.print(i);
                printWriter.print(" filters)");
            }
            printWriter.println();
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public IntentFilter getIntentFilter(@NonNull Pair<ParsedProvider, ParsedIntentInfo> pair) {
            return ((ParsedIntentInfo) pair.second).getIntentFilter();
        }
    }

    public static final class ServiceIntentResolver extends MimeGroupsAwareIntentResolver<Pair<ParsedService, ParsedIntentInfo>, ResolveInfo> {
        final ArrayMap<ComponentName, ParsedService> mServices;

        @Override // com.android.server.pm.resolution.ComponentResolver.MimeGroupsAwareIntentResolver
        public /* bridge */ /* synthetic */ void addFilter(@Nullable PackageDataSnapshot packageDataSnapshot, Pair pair) {
            super.addFilter(packageDataSnapshot, pair);
        }

        @Override // com.android.server.IntentResolver
        protected /* bridge */ /* synthetic */ boolean allowFilterResult(Object obj, List list) {
            return allowFilterResult((Pair<ParsedService, ParsedIntentInfo>) obj, (List<ResolveInfo>) list);
        }

        @Override // com.android.server.pm.resolution.ComponentResolver.MimeGroupsAwareIntentResolver
        public /* bridge */ /* synthetic */ boolean updateMimeGroup(@NonNull Computer computer, String str, String str2) {
            return super.updateMimeGroup(computer, str, str2);
        }

        ServiceIntentResolver(@NonNull UserManagerService userManagerService) {
            super(userManagerService);
            this.mServices = new ArrayMap<>();
        }

        ServiceIntentResolver(@NonNull ServiceIntentResolver serviceIntentResolver, @NonNull UserManagerService userManagerService) {
            super(serviceIntentResolver, userManagerService);
            this.mServices = new ArrayMap<>();
            this.mServices.putAll((ArrayMap<? extends ComponentName, ? extends ParsedService>) serviceIntentResolver.mServices);
        }

        @Override // com.android.server.IntentResolver
        public List<ResolveInfo> queryIntent(@NonNull PackageDataSnapshot packageDataSnapshot, Intent intent, String str, boolean z, int i) {
            if (!this.mUserManager.exists(i)) {
                return null;
            }
            return super.queryIntent(packageDataSnapshot, intent, str, z, i, z ? 65536L : 0L);
        }

        List<ResolveInfo> queryIntent(@NonNull Computer computer, Intent intent, String str, long j, int i) {
            if (this.mUserManager.exists(i)) {
                return super.queryIntent(computer, intent, str, (65536 & j) != 0, i, j);
            }
            return null;
        }

        List<ResolveInfo> queryIntentForPackage(@NonNull Computer computer, Intent intent, String str, long j, List<ParsedService> list, int i) {
            if (!this.mUserManager.exists(i)) {
                return null;
            }
            if (list == null) {
                return Collections.emptyList();
            }
            boolean z = (j & 65536) != 0;
            int size = list.size();
            ArrayList arrayList = new ArrayList(size);
            for (int i2 = 0; i2 < size; i2++) {
                ParsedService parsedService = list.get(i2);
                List intents = parsedService.getIntents();
                if (intents.size() > 0) {
                    Pair<ParsedService, ParsedIntentInfo>[] pairArrNewArray = newArray(intents.size());
                    for (int i3 = 0; i3 < intents.size(); i3++) {
                        pairArrNewArray[i3] = Pair.create(parsedService, (ParsedIntentInfo) intents.get(i3));
                    }
                    arrayList.add(pairArrNewArray);
                }
            }
            return super.queryIntentFromList(computer, intent, str, z, arrayList, i, j);
        }

        void addService(@NonNull Computer computer, ParsedService parsedService) {
            this.mServices.put(parsedService.getComponentName(), parsedService);
            int size = parsedService.getIntents().size();
            for (int i = 0; i < size; i++) {
                ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) parsedService.getIntents().get(i);
                if (!parsedIntentInfo.getIntentFilter().debugCheck()) {
                    Log.w(ComponentResolver.TAG, "==> For Service " + parsedService.getName());
                }
                addFilter((PackageDataSnapshot) computer, Pair.create(parsedService, parsedIntentInfo));
            }
        }

        void removeService(ParsedService parsedService) {
            this.mServices.remove(parsedService.getComponentName());
            int size = parsedService.getIntents().size();
            for (int i = 0; i < size; i++) {
                ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) parsedService.getIntents().get(i);
                parsedIntentInfo.getIntentFilter();
                removeFilter(Pair.create(parsedService, parsedIntentInfo));
            }
        }

        protected boolean allowFilterResult(Pair<ParsedService, ParsedIntentInfo> pair, List<ResolveInfo> list) {
            for (int size = list.size() - 1; size >= 0; size--) {
                ServiceInfo serviceInfo = list.get(size).serviceInfo;
                if (Objects.equals(serviceInfo.name, ((ParsedService) pair.first).getClassName()) && Objects.equals(serviceInfo.packageName, ((ParsedService) pair.first).getPackageName())) {
                    return false;
                }
            }
            return true;
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public Pair<ParsedService, ParsedIntentInfo>[] newArray(int i) {
            return new Pair[i];
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public boolean isPackageForFilter(String str, Pair<ParsedService, ParsedIntentInfo> pair) {
            return str.equals(((ParsedService) pair.first).getPackageName());
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public ResolveInfo newResult(@NonNull Computer computer, Pair<ParsedService, ParsedIntentInfo> pair, int i, int i2, long j) {
            if (!this.mUserManager.exists(i2)) {
                return null;
            }
            ParsedService parsedService = (ParsedService) pair.first;
            ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) pair.second;
            IntentFilter intentFilter = parsedIntentInfo.getIntentFilter();
            PackageStateInternal packageStateInternal = computer.getPackageStateInternal(parsedService.getPackageName());
            if (packageStateInternal == null || packageStateInternal.getPkg() == null || !PackageStateUtils.isEnabledAndMatches(packageStateInternal, (ParsedMainComponent) parsedService, j, i2)) {
                return null;
            }
            PackageUserStateInternal userStateOrDefault = packageStateInternal.getUserStateOrDefault(i2);
            ServiceInfo serviceInfoGenerateServiceInfo = PackageInfoUtils.generateServiceInfo(packageStateInternal.getPkg(), parsedService, j, userStateOrDefault, i2, packageStateInternal);
            if (serviceInfoGenerateServiceInfo == null) {
                return null;
            }
            boolean z = (16777216 & j) != 0;
            boolean z2 = (8388608 & j) != 0;
            if (z && !intentFilter.isVisibleToInstantApp() && !userStateOrDefault.isInstantApp()) {
                return null;
            }
            if (!z2 && userStateOrDefault.isInstantApp()) {
                return null;
            }
            if (userStateOrDefault.isInstantApp() && packageStateInternal.isUpdateAvailable()) {
                return null;
            }
            ResolveInfo resolveInfo = new ResolveInfo();
            resolveInfo.serviceInfo = serviceInfoGenerateServiceInfo;
            if ((64 & j) != 0) {
                resolveInfo.filter = intentFilter;
            }
            resolveInfo.priority = intentFilter.getPriority();
            resolveInfo.match = i;
            resolveInfo.isDefault = parsedIntentInfo.isHasDefault();
            resolveInfo.labelRes = parsedIntentInfo.getLabelRes();
            resolveInfo.nonLocalizedLabel = parsedIntentInfo.getNonLocalizedLabel();
            resolveInfo.icon = parsedIntentInfo.getIcon();
            resolveInfo.system = resolveInfo.serviceInfo.applicationInfo.isSystemApp();
            return resolveInfo;
        }

        @Override // com.android.server.IntentResolver
        protected void sortResults(List<ResolveInfo> list) {
            list.sort(ComponentResolver.RESOLVE_PRIORITY_SORTER);
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public void dumpFilter(PrintWriter printWriter, String str, Pair<ParsedService, ParsedIntentInfo> pair) {
            ParsedService parsedService = (ParsedService) pair.first;
            ParsedIntentInfo parsedIntentInfo = (ParsedIntentInfo) pair.second;
            printWriter.print(str);
            printWriter.print(Integer.toHexString(System.identityHashCode(parsedService)));
            printWriter.print(' ');
            ComponentName.printShortString(printWriter, parsedService.getPackageName(), parsedService.getClassName());
            printWriter.print(" filter ");
            printWriter.print(Integer.toHexString(System.identityHashCode(parsedIntentInfo)));
            if (parsedService.getPermission() != null) {
                printWriter.print(" permission ");
                printWriter.println(parsedService.getPermission());
            } else {
                printWriter.println();
            }
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public Object filterToLabel(Pair<ParsedService, ParsedIntentInfo> pair) {
            return pair;
        }

        @Override // com.android.server.IntentResolver
        protected void dumpFilterLabel(PrintWriter printWriter, String str, Object obj, int i) {
            Pair pair = (Pair) obj;
            printWriter.print(str);
            printWriter.print(Integer.toHexString(System.identityHashCode(pair.first)));
            printWriter.print(' ');
            ComponentName.printShortString(printWriter, ((ParsedService) pair.first).getPackageName(), ((ParsedService) pair.first).getClassName());
            if (i > 1) {
                printWriter.print(" (");
                printWriter.print(i);
                printWriter.print(" filters)");
            }
            printWriter.println();
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public IntentFilter getIntentFilter(@NonNull Pair<ParsedService, ParsedIntentInfo> pair) {
            return ((ParsedIntentInfo) pair.second).getIntentFilter();
        }
    }

    public static final class InstantAppIntentResolver extends IntentResolver<AuxiliaryResolveInfo.AuxiliaryFilter, AuxiliaryResolveInfo.AuxiliaryFilter> {
        final ArrayMap<String, Pair<Integer, InstantAppResolveInfo>> mOrderResult = new ArrayMap<>();

        @NonNull
        private final UserManagerService mUserManager;

        public InstantAppIntentResolver(@NonNull UserManagerService userManagerService) {
            this.mUserManager = userManagerService;
        }

        /* JADX INFO: Access modifiers changed from: protected */
        /* JADX WARN: Can't rename method to resolve collision */
        @Override // com.android.server.IntentResolver
        public AuxiliaryResolveInfo.AuxiliaryFilter[] newArray(int i) {
            return new AuxiliaryResolveInfo.AuxiliaryFilter[i];
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public boolean isPackageForFilter(String str, AuxiliaryResolveInfo.AuxiliaryFilter auxiliaryFilter) {
            return true;
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public AuxiliaryResolveInfo.AuxiliaryFilter newResult(@NonNull Computer computer, AuxiliaryResolveInfo.AuxiliaryFilter auxiliaryFilter, int i, int i2, long j) {
            if (!this.mUserManager.exists(i2)) {
                return null;
            }
            String packageName = auxiliaryFilter.resolveInfo.getPackageName();
            Integer numValueOf = Integer.valueOf(auxiliaryFilter.getOrder());
            Pair<Integer, InstantAppResolveInfo> pair = this.mOrderResult.get(packageName);
            if (pair != null && ((Integer) pair.first).intValue() >= numValueOf.intValue()) {
                return null;
            }
            InstantAppResolveInfo instantAppResolveInfo = auxiliaryFilter.resolveInfo;
            if (numValueOf.intValue() > 0) {
                this.mOrderResult.put(packageName, new Pair<>(numValueOf, instantAppResolveInfo));
            }
            return auxiliaryFilter;
        }

        @Override // com.android.server.IntentResolver
        protected void filterResults(List<AuxiliaryResolveInfo.AuxiliaryFilter> list) {
            if (this.mOrderResult.size() == 0) {
                return;
            }
            int size = list.size();
            int i = 0;
            while (i < size) {
                InstantAppResolveInfo instantAppResolveInfo = list.get(i).resolveInfo;
                String packageName = instantAppResolveInfo.getPackageName();
                Pair<Integer, InstantAppResolveInfo> pair = this.mOrderResult.get(packageName);
                if (pair != null) {
                    if (pair.second == instantAppResolveInfo) {
                        this.mOrderResult.remove(packageName);
                        if (this.mOrderResult.size() == 0) {
                            return;
                        }
                    } else {
                        list.remove(i);
                        size--;
                        i--;
                    }
                }
                i++;
            }
        }

        /* JADX INFO: Access modifiers changed from: protected */
        @Override // com.android.server.IntentResolver
        public IntentFilter getIntentFilter(@NonNull AuxiliaryResolveInfo.AuxiliaryFilter auxiliaryFilter) {
            return auxiliaryFilter;
        }
    }

    public boolean updateMimeGroup(@NonNull Computer computer, String str, String str2) {
        boolean zUpdateMimeGroup;
        PackageManagerTracedLock packageManagerTracedLock = this.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                zUpdateMimeGroup = this.mServices.updateMimeGroup(computer, str, str2) | this.mActivities.updateMimeGroup(computer, str, str2) | false | this.mProviders.updateMimeGroup(computer, str, str2) | this.mReceivers.updateMimeGroup(computer, str, str2);
                if (zUpdateMimeGroup) {
                    onChanged();
                }
            } finally {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
            }
        }
        return zUpdateMimeGroup;
    }
}
