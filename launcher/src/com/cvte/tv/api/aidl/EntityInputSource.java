package com.cvte.tv.api.aidl;

import android.os.Parcel;
import android.os.Parcelable;

/**
 * Mirror of the vendor parcelable in /system/framework/cn.cvte.tv.api.jar.
 *
 * Field order in writeToParcel is load-bearing: the middleware writes id, name, status,
 * category, appPackageName, and a mismatch silently shifts every following value.
 */
public class EntityInputSource implements Parcelable {

    public static final Parcelable.Creator<EntityInputSource> CREATOR =
            new Parcelable.Creator<EntityInputSource>() {
                @Override
                public EntityInputSource createFromParcel(Parcel in) {
                    return new EntityInputSource(in);
                }

                @Override
                public EntityInputSource[] newArray(int size) {
                    return new EntityInputSource[size];
                }
            };

    public int id;
    public String name;
    public EnumInputStatus status;
    public EnumInputSourceCategory category;
    public String appPackageName;

    public EntityInputSource() {
    }

    public EntityInputSource(Parcel in) {
        readFromParcel(in);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel out, int flags) {
        out.writeInt(id);
        out.writeString(name);
        out.writeSerializable(status);
        out.writeSerializable(category);
        out.writeString(appPackageName);
    }

    public void readFromParcel(Parcel in) {
        id = in.readInt();
        name = in.readString();
        status = (EnumInputStatus) in.readSerializable();
        category = (EnumInputSourceCategory) in.readSerializable();
        appPackageName = in.readString();
    }

    public boolean isConnected() {
        return status == EnumInputStatus.INPUT_STATUS_CONNECTED;
    }
}
