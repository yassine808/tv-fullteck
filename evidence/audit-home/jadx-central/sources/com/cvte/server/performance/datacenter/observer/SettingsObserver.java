package com.cvte.server.performance.datacenter.observer;

/* JADX INFO: loaded from: classes.dex */
public class SettingsObserver extends android.database.ContentObserver {
    private int current_device_id;
    private android.content.Context mContext;

    public SettingsObserver(android.content.Context context) {
        super(null);
        this.current_device_id = -1;
        this.mContext = context;
        this.current_device_id = android.provider.Settings.System.getInt(context.getContentResolver(), "tv_current_device_id", -1);
    }

    @Override // android.database.ContentObserver
    public void onChange(boolean z) {
        super.onChange(z);
        int i = android.provider.Settings.System.getInt(this.mContext.getContentResolver(), "tv_current_device_id", -1);
        if (this.current_device_id != i) {
            this.current_device_id = i;
            ((com.cvte.os.CtvManagerInternal) com.android.server.LocalServices.getService(com.cvte.os.CtvManagerInternal.class)).refreshScenes();
        }
    }
}
