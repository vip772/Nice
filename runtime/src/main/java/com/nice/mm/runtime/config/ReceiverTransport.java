package com.nice.mm.runtime.config;

import android.os.Parcel;
import android.os.ResultReceiver;

/** Send the framework Parcelable type, never a module/UI subclass name across class loaders. */
public final class ReceiverTransport {
    private ReceiverTransport() { }
    public static ResultReceiver remote(ResultReceiver local) {
        Parcel parcel = Parcel.obtain();
        try {
            local.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            return ResultReceiver.CREATOR.createFromParcel(parcel);
        } finally { parcel.recycle(); }
    }
}
