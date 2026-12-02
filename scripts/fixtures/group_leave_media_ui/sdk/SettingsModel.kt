package com.nice.mm

import android.os.Bundle

/** Only the settings-to-host transport boundary is replaced. */
class SettingsModel(val receive: (Bundle) -> Boolean) {
    fun requestGroupLeaveFavorites(data: Bundle): Boolean = receive(data)
}
