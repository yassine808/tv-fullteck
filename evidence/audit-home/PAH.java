package com.android.server.pm;

import android.annotation.NonNull;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.os.Binder;
import android.os.UserHandle;
import android.text.TextUtils;
import android.util.EventLog;
import android.util.Slog;
import android.util.SparseBooleanArray;
import android.util.Xml;
import com.android.internal.util.ArrayUtils;
import com.android.modules.utils.TypedXmlPullParser;
import com.android.modules.utils.TypedXmlSerializer;
import com.android.server.net.NetworkPolicyManagerInternal;
import com.android.server.pm.pkg.PackageStateInternal;
import com.android.server.pm.snapshot.PackageDataSnapshot;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;
import org.xmlpull.v1.XmlPullParserException;

/* JADX INFO: loaded from: classes2.dex */
final class PreferredActivityHelper {
    private static final String TAG_DEFAULT_APPS = "da";
    private static final String TAG_PREFERRED_BACKUP = "pa";
    private final BroadcastHelper mBroadcastHelper;
    private final PackageManagerService mPm;

    /* JADX INFO: Access modifiers changed from: private */
    interface BlobXmlRestorer {
        void apply(TypedXmlPullParser typedXmlPullParser, int i) throws XmlPullParserException, IOException;
    }

    PreferredActivityHelper(PackageManagerService packageManagerService, BroadcastHelper broadcastHelper) {
        this.mPm = packageManagerService;
        this.mBroadcastHelper = broadcastHelper;
    }

    private ResolveInfo findPreferredActivityNotLocked(@NonNull Computer computer, Intent intent, String str, long j, List<ResolveInfo> list, boolean z, boolean z2, boolean z3, int i) {
        return findPreferredActivityNotLocked(computer, intent, str, j, list, z, z2, z3, i, UserHandle.getAppId(Binder.getCallingUid()) >= 10000);
    }

    public ResolveInfo findPreferredActivityNotLocked(@NonNull Computer computer, Intent intent, String str, long j, List<ResolveInfo> list, boolean z, boolean z2, boolean z3, int i, boolean z4) {
        if (Thread.holdsLock(this.mPm.mLock)) {
            Slog.wtf("PackageManager", "Calling thread " + Thread.currentThread().getName() + " is holding mLock", new Throwable());
        }
        if (!this.mPm.mUserManager.exists(i)) {
            return null;
        }
        PackageManagerService.FindPreferredActivityBodyResult findPreferredActivityBodyResultFindPreferredActivityInternal = computer.findPreferredActivityInternal(intent, str, j, list, z, z2, z3, i, z4);
        if (findPreferredActivityBodyResultFindPreferredActivityInternal.mChanged) {
            this.mPm.scheduleWritePackageRestrictions(i);
        }
        if (z3 && findPreferredActivityBodyResultFindPreferredActivityInternal.mPreferredResolveInfo == null) {
            Slog.v("PackageManager", "No preferred activity to return");
        }
        return findPreferredActivityBodyResultFindPreferredActivityInternal.mPreferredResolveInfo;
    }

    public void clearPackagePreferredActivities(String str, int i) {
        SparseBooleanArray sparseBooleanArray = new SparseBooleanArray();
        PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mPm.clearPackagePreferredActivitiesLPw(str, sparseBooleanArray, i);
            } catch (Throwable th) {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
        if (sparseBooleanArray.size() > 0) {
            updateDefaultHomeNotLocked(this.mPm.snapshotComputer(), sparseBooleanArray);
            this.mBroadcastHelper.sendPreferredActivityChangedBroadcast(i);
            this.mPm.scheduleWritePackageRestrictions(i);
        }
    }

    public boolean updateDefaultHomeNotLocked(@NonNull Computer computer, final int i) {
        if (Thread.holdsLock(this.mPm.mLock)) {
            Slog.wtf("PackageManager", "Calling thread " + Thread.currentThread().getName() + " is holding mLock", new Throwable());
        }
        if (!this.mPm.isSystemReady()) {
            return false;
        }
        Intent homeIntent = computer.getHomeIntent();
        ResolveInfo resolveInfoFindPreferredActivityNotLocked = findPreferredActivityNotLocked(computer, homeIntent, null, 0L, computer.queryIntentActivitiesInternal(homeIntent, null, 786432L, i), true, false, false, i);
        String str = (resolveInfoFindPreferredActivityNotLocked == null || resolveInfoFindPreferredActivityNotLocked.activityInfo == null) ? null : resolveInfoFindPreferredActivityNotLocked.activityInfo.packageName;
        if (TextUtils.equals(this.mPm.getActiveLauncherPackageName(i), str)) {
            return false;
        }
        String[] packagesForUid = computer.getPackagesForUid(Binder.getCallingUid());
        if ((packagesForUid == null || !ArrayUtils.contains(packagesForUid, this.mPm.mRequiredPermissionControllerPackage)) && str != null) {
            return this.mPm.setActiveLauncherPackage(str, i, new Consumer() { // from class: com.android.server.pm.PreferredActivityHelper$$ExternalSyntheticLambda0
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    this.f$0.lambda$updateDefaultHomeNotLocked$0(i, (Boolean) obj);
                }
            });
        }
        return false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$updateDefaultHomeNotLocked$0(int i, Boolean bool) {
        if (bool.booleanValue()) {
            this.mBroadcastHelper.sendPreferredActivityChangedBroadcast(i);
        }
    }

    public void addPreferredActivity(@NonNull Computer computer, WatchedIntentFilter watchedIntentFilter, int i, ComponentName[] componentNameArr, ComponentName componentName, boolean z, int i2, String str, boolean z2) {
        int callingUid = Binder.getCallingUid();
        computer.enforceCrossUserPermission(callingUid, i2, true, false, "add preferred activity");
        if (this.mPm.mContext.checkCallingOrSelfPermission("android.permission.SET_PREFERRED_APPLICATIONS") != 0) {
            if (computer.getUidTargetSdkVersion(callingUid) < 8) {
                Slog.w("PackageManager", "Ignoring addPreferredActivity() from uid " + callingUid);
                return;
            }
            this.mPm.mContext.enforceCallingOrSelfPermission("android.permission.SET_PREFERRED_APPLICATIONS", null);
        }
        if (watchedIntentFilter.countActions() == 0) {
            Slog.w("PackageManager", "Cannot set a preferred activity with no filter actions");
            return;
        }
        PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                PreferredIntentResolver preferredIntentResolverEditPreferredActivitiesLPw = this.mPm.mSettings.editPreferredActivitiesLPw(i2);
                ArrayList<PreferredActivity> arrayListFindFilters = preferredIntentResolverEditPreferredActivitiesLPw.findFilters(watchedIntentFilter);
                if (z2 && arrayListFindFilters != null) {
                    Settings.removeFilters(preferredIntentResolverEditPreferredActivitiesLPw, watchedIntentFilter, arrayListFindFilters);
                }
                preferredIntentResolverEditPreferredActivitiesLPw.addFilter((PackageDataSnapshot) this.mPm.snapshotComputer(), new PreferredActivity(watchedIntentFilter, i, componentNameArr, componentName, z));
                this.mPm.scheduleWritePackageRestrictions(i2);
            } catch (Throwable th) {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
        if (!isHomeFilter(watchedIntentFilter) || !updateDefaultHomeNotLocked(this.mPm.snapshotComputer(), i2)) {
            this.mBroadcastHelper.sendPreferredActivityChangedBroadcast(i2);
        }
    }

    public void replacePreferredActivity(@NonNull Computer computer, WatchedIntentFilter watchedIntentFilter, int i, ComponentName[] componentNameArr, ComponentName componentName, int i2) {
        if (watchedIntentFilter.countActions() != 1) {
            throw new IllegalArgumentException("replacePreferredActivity expects filter to have only 1 action.");
        }
        if (watchedIntentFilter.countDataAuthorities() != 0 || watchedIntentFilter.countDataPaths() != 0 || watchedIntentFilter.countDataSchemes() > 1 || watchedIntentFilter.countDataTypes() != 0) {
            throw new IllegalArgumentException("replacePreferredActivity expects filter to have no data authorities, paths, or types; and at most one scheme.");
        }
        int callingUid = Binder.getCallingUid();
        computer.enforceCrossUserPermission(callingUid, i2, true, false, "replace preferred activity");
        if (this.mPm.mContext.checkCallingOrSelfPermission("android.permission.SET_PREFERRED_APPLICATIONS") != 0) {
            PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    if (this.mPm.snapshotComputer().getUidTargetSdkVersion(callingUid) < 8) {
                        Slog.w("PackageManager", "Ignoring replacePreferredActivity() from uid " + Binder.getCallingUid());
                        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                        return;
                    }
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                    this.mPm.mContext.enforceCallingOrSelfPermission("android.permission.SET_PREFERRED_APPLICATIONS", null);
                } catch (Throwable th) {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                    throw th;
                }
            }
        }
        PackageManagerTracedLock packageManagerTracedLock2 = this.mPm.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock2) {
            try {
                PreferredIntentResolver preferredActivities = this.mPm.mSettings.getPreferredActivities(i2);
                if (preferredActivities != null) {
                    ArrayList<PreferredActivity> arrayListFindFilters = preferredActivities.findFilters(watchedIntentFilter);
                    if (arrayListFindFilters != null && arrayListFindFilters.size() == 1) {
                        PreferredActivity preferredActivity = arrayListFindFilters.get(0);
                        if (preferredActivity.mPref.mAlways && preferredActivity.mPref.mComponent.equals(componentName) && preferredActivity.mPref.mMatch == (268369920 & i)) {
                            if (preferredActivity.mPref.sameSet(componentNameArr)) {
                                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                                return;
                            }
                        }
                    }
                    if (arrayListFindFilters != null) {
                        Settings.removeFilters(preferredActivities, watchedIntentFilter, arrayListFindFilters);
                    }
                }
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                addPreferredActivity(this.mPm.snapshotComputer(), watchedIntentFilter, i, componentNameArr, componentName, true, i2, "Replacing preferred", false);
            } catch (Throwable th2) {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                throw th2;
            }
        }
    }

    public void clearPackagePreferredActivities(@NonNull Computer computer, String str) {
        int callingUid = Binder.getCallingUid();
        if (computer.getInstantAppPackageName(callingUid) != null) {
            return;
        }
        PackageStateInternal packageStateInternal = computer.getPackageStateInternal(str);
        if ((packageStateInternal == null || !computer.isCallerSameApp(str, callingUid)) && this.mPm.mContext.checkCallingOrSelfPermission("android.permission.SET_PREFERRED_APPLICATIONS") != 0) {
            if (computer.getUidTargetSdkVersion(callingUid) < 8) {
                Slog.w("PackageManager", "Ignoring clearPackagePreferredActivities() from uid " + callingUid);
                return;
            }
            this.mPm.mContext.enforceCallingOrSelfPermission("android.permission.SET_PREFERRED_APPLICATIONS", null);
        }
        if (packageStateInternal != null && computer.shouldFilterApplication(packageStateInternal, callingUid, UserHandle.getUserId(callingUid))) {
            return;
        }
        clearPackagePreferredActivities(str, UserHandle.getCallingUserId());
    }

    void updateDefaultHomeNotLocked(@NonNull Computer computer, SparseBooleanArray sparseBooleanArray) {
        if (Thread.holdsLock(this.mPm.mLock)) {
            Slog.wtf("PackageManager", "Calling thread " + Thread.currentThread().getName() + " is holding mLock", new Throwable());
        }
        for (int size = sparseBooleanArray.size() - 1; size >= 0; size--) {
            updateDefaultHomeNotLocked(computer, sparseBooleanArray.keyAt(size));
        }
    }

    public void setHomeActivity(@NonNull Computer computer, ComponentName componentName, int i) {
        if (computer.getInstantAppPackageName(Binder.getCallingUid()) != null) {
            return;
        }
        ArrayList arrayList = new ArrayList();
        computer.getHomeActivitiesAsUser(arrayList, i);
        int size = arrayList.size();
        ComponentName[] componentNameArr = new ComponentName[size];
        boolean z = false;
        for (int i2 = 0; i2 < size; i2++) {
            ActivityInfo activityInfo = ((ResolveInfo) arrayList.get(i2)).activityInfo;
            ComponentName componentName2 = new ComponentName(activityInfo.packageName, activityInfo.name);
            componentNameArr[i2] = componentName2;
            if (!z && componentName2.equals(componentName)) {
                z = true;
            }
        }
        if (!z) {
            throw new IllegalArgumentException("Component " + componentName + " cannot be home on user " + i);
        }
        replacePreferredActivity(computer, getHomeFilter(), 1048576, componentNameArr, componentName, i);
    }

    private WatchedIntentFilter getHomeFilter() {
        WatchedIntentFilter watchedIntentFilter = new WatchedIntentFilter("android.intent.action.MAIN");
        watchedIntentFilter.addCategory("android.intent.category.HOME");
        watchedIntentFilter.addCategory("android.intent.category.DEFAULT");
        return watchedIntentFilter;
    }

    public void addPersistentPreferredActivity(WatchedIntentFilter watchedIntentFilter, ComponentName componentName, int i) {
        int callingUid = Binder.getCallingUid();
        if (callingUid != 1000) {
            throw new SecurityException("addPersistentPreferredActivity can only be run by the system");
        }
        if (!watchedIntentFilter.checkDataPathAndSchemeSpecificParts()) {
            EventLog.writeEvent(1397638484, "246749702", Integer.valueOf(callingUid));
            throw new IllegalArgumentException("Invalid intent data paths or scheme specific parts in the filter.");
        }
        if (watchedIntentFilter.countActions() == 0) {
            Slog.w("PackageManager", "Cannot set a preferred activity with no filter actions");
            return;
        }
        PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mPm.mSettings.editPersistentPreferredActivitiesLPw(i).addFilter((PackageDataSnapshot) this.mPm.snapshotComputer(), new PersistentPreferredActivity(watchedIntentFilter, componentName, true));
                this.mPm.scheduleWritePackageRestrictions(i);
            } catch (Throwable th) {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
        if (isHomeFilter(watchedIntentFilter)) {
            updateDefaultHomeNotLocked(this.mPm.snapshotComputer(), i);
        }
        this.mBroadcastHelper.sendPreferredActivityChangedBroadcast(i);
    }

    public void clearPackagePersistentPreferredActivities(String str, int i) {
        boolean zClearPackagePersistentPreferredActivities;
        if (Binder.getCallingUid() != 1000) {
            throw new SecurityException("clearPackagePersistentPreferredActivities can only be run by the system");
        }
        PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                zClearPackagePersistentPreferredActivities = this.mPm.mSettings.clearPackagePersistentPreferredActivities(str, i);
            } catch (Throwable th) {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
        if (zClearPackagePersistentPreferredActivities) {
            updateDefaultHomeNotLocked(this.mPm.snapshotComputer(), i);
            this.mBroadcastHelper.sendPreferredActivityChangedBroadcast(i);
            this.mPm.scheduleWritePackageRestrictions(i);
        }
    }

    public void clearPersistentPreferredActivity(IntentFilter intentFilter, int i) {
        boolean zClearPersistentPreferredActivity;
        if (Binder.getCallingUid() != 1000) {
            throw new SecurityException("clearPersistentPreferredActivity can only be run by the system");
        }
        PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                zClearPersistentPreferredActivity = this.mPm.mSettings.clearPersistentPreferredActivity(intentFilter, i);
            } catch (Throwable th) {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
        if (zClearPersistentPreferredActivity) {
            updateDefaultHomeNotLocked(this.mPm.snapshotComputer(), i);
            this.mBroadcastHelper.sendPreferredActivityChangedBroadcast(i);
            this.mPm.scheduleWritePackageRestrictions(i);
        }
    }

    private boolean isHomeFilter(@NonNull WatchedIntentFilter watchedIntentFilter) {
        return watchedIntentFilter.hasAction("android.intent.action.MAIN") && watchedIntentFilter.hasCategory("android.intent.category.HOME") && watchedIntentFilter.hasCategory("android.intent.category.DEFAULT");
    }

    private void restoreFromXml(TypedXmlPullParser typedXmlPullParser, int i, String str, BlobXmlRestorer blobXmlRestorer) throws XmlPullParserException, IOException {
        int next;
        do {
            next = typedXmlPullParser.next();
            if (next == 2) {
                break;
            }
        } while (next != 1);
        if (next != 2 || !str.equals(typedXmlPullParser.getName())) {
            return;
        }
        while (typedXmlPullParser.next() == 4) {
        }
        blobXmlRestorer.apply(typedXmlPullParser, i);
    }

    public byte[] getPreferredActivityBackup(int i) {
        if (Binder.getCallingUid() != 1000) {
            throw new SecurityException("Only the system may call getPreferredActivityBackup()");
        }
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        try {
            TypedXmlSerializer typedXmlSerializerNewFastSerializer = Xml.newFastSerializer();
            typedXmlSerializerNewFastSerializer.setOutput(byteArrayOutputStream, StandardCharsets.UTF_8.name());
            typedXmlSerializerNewFastSerializer.startDocument((String) null, true);
            typedXmlSerializerNewFastSerializer.startTag((String) null, TAG_PREFERRED_BACKUP);
            PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    this.mPm.mSettings.writePreferredActivitiesLPr(typedXmlSerializerNewFastSerializer, i, true);
                } catch (Throwable th) {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                    throw th;
                }
            }
            PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
            typedXmlSerializerNewFastSerializer.endTag((String) null, TAG_PREFERRED_BACKUP);
            typedXmlSerializerNewFastSerializer.endDocument();
            typedXmlSerializerNewFastSerializer.flush();
            return byteArrayOutputStream.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    public void restorePreferredActivities(byte[] bArr, int i) {
        if (Binder.getCallingUid() != 1000) {
            throw new SecurityException("Only the system may call restorePreferredActivities()");
        }
        try {
            TypedXmlPullParser typedXmlPullParserNewFastPullParser = Xml.newFastPullParser();
            typedXmlPullParserNewFastPullParser.setInput(new ByteArrayInputStream(bArr), StandardCharsets.UTF_8.name());
            restoreFromXml(typedXmlPullParserNewFastPullParser, i, TAG_PREFERRED_BACKUP, new BlobXmlRestorer() { // from class: com.android.server.pm.PreferredActivityHelper$$ExternalSyntheticLambda2
                @Override // com.android.server.pm.PreferredActivityHelper.BlobXmlRestorer
                public final void apply(TypedXmlPullParser typedXmlPullParser, int i2) throws XmlPullParserException, IOException {
                    this.f$0.lambda$restorePreferredActivities$1(typedXmlPullParser, i2);
                }
            });
        } catch (Exception e) {
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$restorePreferredActivities$1(TypedXmlPullParser typedXmlPullParser, int i) throws XmlPullParserException, IOException {
        PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
        PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
        synchronized (packageManagerTracedLock) {
            try {
                this.mPm.mSettings.readPreferredActivitiesLPw(typedXmlPullParser, i);
            } catch (Throwable th) {
                PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                throw th;
            }
        }
        PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
        updateDefaultHomeNotLocked(this.mPm.snapshotComputer(), i);
    }

    public byte[] getDefaultAppsBackup(int i) {
        if (Binder.getCallingUid() != 1000) {
            throw new SecurityException("Only the system may call getDefaultAppsBackup()");
        }
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        try {
            TypedXmlSerializer typedXmlSerializerNewFastSerializer = Xml.newFastSerializer();
            typedXmlSerializerNewFastSerializer.setOutput(byteArrayOutputStream, StandardCharsets.UTF_8.name());
            typedXmlSerializerNewFastSerializer.startDocument((String) null, true);
            typedXmlSerializerNewFastSerializer.startTag((String) null, TAG_DEFAULT_APPS);
            Settings.writeDefaultApps(typedXmlSerializerNewFastSerializer, this.mPm.getDefaultBrowser(i));
            typedXmlSerializerNewFastSerializer.endTag((String) null, TAG_DEFAULT_APPS);
            typedXmlSerializerNewFastSerializer.endDocument();
            typedXmlSerializerNewFastSerializer.flush();
            return byteArrayOutputStream.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    public void restoreDefaultApps(byte[] bArr, int i) {
        if (Binder.getCallingUid() != 1000) {
            throw new SecurityException("Only the system may call restoreDefaultApps()");
        }
        try {
            TypedXmlPullParser typedXmlPullParserNewFastPullParser = Xml.newFastPullParser();
            typedXmlPullParserNewFastPullParser.setInput(new ByteArrayInputStream(bArr), StandardCharsets.UTF_8.name());
            restoreFromXml(typedXmlPullParserNewFastPullParser, i, TAG_DEFAULT_APPS, new BlobXmlRestorer() { // from class: com.android.server.pm.PreferredActivityHelper$$ExternalSyntheticLambda1
                @Override // com.android.server.pm.PreferredActivityHelper.BlobXmlRestorer
                public final void apply(TypedXmlPullParser typedXmlPullParser, int i2) throws XmlPullParserException, IOException {
                    this.f$0.lambda$restoreDefaultApps$2(typedXmlPullParser, i2);
                }
            });
        } catch (Exception e) {
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$restoreDefaultApps$2(TypedXmlPullParser typedXmlPullParser, int i) throws XmlPullParserException, IOException {
        String defaultApps = Settings.readDefaultApps(typedXmlPullParser);
        if (defaultApps != null) {
            PackageStateInternal packageStateInternal = this.mPm.snapshotComputer().getPackageStateInternal(defaultApps);
            if (packageStateInternal != null && packageStateInternal.getUserStateOrDefault(i).isInstalled()) {
                this.mPm.setDefaultBrowser(defaultApps, i);
                return;
            }
            PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    this.mPm.mSettings.setPendingDefaultBrowserLPw(defaultApps, i);
                } finally {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                }
            }
        }
    }

    public void resetApplicationPreferences(int i) {
        this.mPm.mContext.enforceCallingOrSelfPermission("android.permission.SET_PREFERRED_APPLICATIONS", null);
        long jClearCallingIdentity = Binder.clearCallingIdentity();
        try {
            SparseBooleanArray sparseBooleanArray = new SparseBooleanArray();
            PackageManagerTracedLock packageManagerTracedLock = this.mPm.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock) {
                try {
                    this.mPm.clearPackagePreferredActivitiesLPw(null, sparseBooleanArray, i);
                } catch (Throwable th) {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                    throw th;
                }
            }
            PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
            if (sparseBooleanArray.size() > 0) {
                this.mBroadcastHelper.sendPreferredActivityChangedBroadcast(i);
            }
            PackageManagerTracedLock packageManagerTracedLock2 = this.mPm.mLock;
            PackageManagerService.boostPriorityForPackageManagerTracedLockedSection();
            synchronized (packageManagerTracedLock2) {
                try {
                    this.mPm.mSettings.applyDefaultPreferredAppsLPw(i);
                    this.mPm.mDomainVerificationManager.clearUser(i);
                    this.mPm.mPermissionManager.resetRuntimePermissionsForUser(i);
                } catch (Throwable th2) {
                    PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
                    throw th2;
                }
            }
            PackageManagerService.resetPriorityAfterPackageManagerTracedLockedSection();
            updateDefaultHomeNotLocked(this.mPm.snapshotComputer(), i);
            resetNetworkPolicies(i);
            this.mPm.scheduleWritePackageRestrictions(i);
            Binder.restoreCallingIdentity(jClearCallingIdentity);
        } catch (Throwable th3) {
            Binder.restoreCallingIdentity(jClearCallingIdentity);
            throw th3;
        }
    }

    private void resetNetworkPolicies(int i) {
        ((NetworkPolicyManagerInternal) this.mPm.mInjector.getLocalService(NetworkPolicyManagerInternal.class)).resetUserState(i);
    }

    public int getPreferredActivities(@NonNull Computer computer, List<IntentFilter> list, List<ComponentName> list2, String str) {
        List<WatchedIntentFilter> watchedIntentFilterList = WatchedIntentFilter.toWatchedIntentFilterList(list);
        int preferredActivitiesInternal = getPreferredActivitiesInternal(computer, watchedIntentFilterList, list2, str);
        list.clear();
        for (int i = 0; i < watchedIntentFilterList.size(); i++) {
            list.add(watchedIntentFilterList.get(i).getIntentFilter());
        }
        return preferredActivitiesInternal;
    }

    private int getPreferredActivitiesInternal(@NonNull Computer computer, List<WatchedIntentFilter> list, List<ComponentName> list2, String str) {
        int callingUserId;
        PreferredIntentResolver preferredActivities;
        int callingUid = Binder.getCallingUid();
        if (computer.getInstantAppPackageName(callingUid) == null && (preferredActivities = computer.getPreferredActivities((callingUserId = UserHandle.getCallingUserId()))) != null) {
            Iterator<F> itFilterIterator = preferredActivities.filterIterator();
            while (itFilterIterator.hasNext()) {
                PreferredActivity preferredActivity = (PreferredActivity) itFilterIterator.next();
                if (preferredActivity != null) {
                    String packageName = preferredActivity.mPref.mComponent.getPackageName();
                    if (str == null || (packageName.equals(str) && preferredActivity.mPref.mAlways)) {
                        if (!computer.shouldFilterApplication(computer.getPackageStateInternal(packageName), callingUid, callingUserId)) {
                            if (list != null) {
                                list.add(new WatchedIntentFilter(preferredActivity.getIntentFilter()));
                            }
                            if (list2 != null) {
                                list2.add(preferredActivity.mPref.mComponent);
                            }
                        }
                    }
                }
            }
        }
        return 0;
    }

    public ResolveInfo findPersistentPreferredActivity(@NonNull Computer computer, Intent intent, int i) {
        if (!UserHandle.isSameApp(Binder.getCallingUid(), 1000)) {
            throw new SecurityException("findPersistentPreferredActivity can only be run by the system");
        }
        if (!this.mPm.mUserManager.exists(i)) {
            return null;
        }
        int callingUid = Binder.getCallingUid();
        Intent intentUpdateIntentForResolve = PackageManagerServiceUtils.updateIntentForResolve(intent);
        String strResolveTypeIfNeeded = intentUpdateIntentForResolve.resolveTypeIfNeeded(this.mPm.mContext.getContentResolver());
        long jUpdateFlagsForResolve = computer.updateFlagsForResolve(0L, i, callingUid, false, computer.isImplicitImageCaptureIntentAndNotSetByDpc(intentUpdateIntentForResolve, i, strResolveTypeIfNeeded, 0L));
        return computer.findPersistentPreferredActivity(intentUpdateIntentForResolve, strResolveTypeIfNeeded, jUpdateFlagsForResolve, computer.queryIntentActivitiesInternal(intentUpdateIntentForResolve, strResolveTypeIfNeeded, jUpdateFlagsForResolve, i), false, i);
    }

    public void setLastChosenActivity(@NonNull Computer computer, Intent intent, String str, int i, WatchedIntentFilter watchedIntentFilter, int i2, ComponentName componentName) {
        if (computer.getInstantAppPackageName(Binder.getCallingUid()) != null) {
            return;
        }
        int callingUserId = UserHandle.getCallingUserId();
        intent.setComponent(null);
        long j = i;
        findPreferredActivityNotLocked(computer, intent, str, j, computer.queryIntentActivitiesInternal(intent, str, j, callingUserId), false, true, false, callingUserId);
        addPreferredActivity(computer, watchedIntentFilter, i2, null, componentName, false, callingUserId, "Setting last chosen", false);
    }

    public ResolveInfo getLastChosenActivity(@NonNull Computer computer, Intent intent, String str, int i) {
        if (computer.getInstantAppPackageName(Binder.getCallingUid()) != null) {
            return null;
        }
        int callingUserId = UserHandle.getCallingUserId();
        long j = i;
        return findPreferredActivityNotLocked(computer, intent, str, j, computer.queryIntentActivitiesInternal(intent, str, j, callingUserId), false, false, false, callingUserId);
    }
}
