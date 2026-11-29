package com.cvte.tv.api.aidl;

import android.os.Parcel;
import android.os.Parcelable;

/**
 * Mirror of the vendor enum shipped in /system/framework/cn.cvte.tv.api.jar.
 *
 * The middleware serialises this with Parcel.writeSerializable, which resolves the class by
 * name through the local classloader. Declaring it here lets Parcel rebuild the value; without
 * it, reading an input-source list throws ClassNotFoundException.
 */
public enum EnumInputStatus implements Parcelable {
    INPUT_STATUS_CONNECTED,
    INPUT_STATUS_DISCONNECT,
    INPUT_STATUS_LOCKED,
    INPUT_STATUS_HIDE;

    public static final Parcelable.Creator<EnumInputStatus> CREATOR = new Parcelable.Creator<EnumInputStatus>() {
        @Override
        public EnumInputStatus createFromParcel(Parcel source) {
            return EnumInputStatus.values()[source.readInt()];
        }

        @Override
        public EnumInputStatus[] newArray(int size) {
            return new EnumInputStatus[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(ordinal());
    }
}
