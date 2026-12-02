package com.nice.mm.runtime.config

import android.os.ResultReceiver

/** No Parcel or Binder in this JVM fixture; responses use the real loader receiver. */
object ReceiverTransport {
    @JvmStatic fun remote(receiver: ResultReceiver): ResultReceiver = receiver
}
