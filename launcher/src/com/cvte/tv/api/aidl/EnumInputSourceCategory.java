package com.cvte.tv.api.aidl;

import android.os.Parcel;
import android.os.Parcelable;

/**
 * Mirror of the vendor enum shipped in /system/framework/cn.cvte.tv.api.jar.
 * See EnumInputStatus for why this exists in our APK.
 */
public enum EnumInputSourceCategory implements Parcelable {
    INPUTSOURCE_TV,
    INPUTSOURCE_ATV,
    INPUTSOURCE_DVBT,
    INPUTSOURCE_DTMB,
    INPUTSOURCE_DVBC,
    INPUTSOURCE_DVBS,
    INPUTSOURCE_ATSC,
    INPUTSOURCE_ISDB,
    INPUTSOURCE_HDMI,
    INPUTSOURCE_AV,
    INPUTSOURCE_SVIDEO,
    INPUTSOURCE_YPBPR,
    INPUTSOURCE_PC,
    INPUTSOURCE_SCART,
    INPUTSOURCE_APP,
    INPUTSOURCE_CI;

    public static final Parcelable.Creator<EnumInputSourceCategory> CREATOR =
            new Parcelable.Creator<EnumInputSourceCategory>() {
                @Override
                public EnumInputSourceCategory createFromParcel(Parcel source) {
                    return EnumInputSourceCategory.values()[source.readInt()];
                }

                @Override
                public EnumInputSourceCategory[] newArray(int size) {
                    return new EnumInputSourceCategory[size];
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
