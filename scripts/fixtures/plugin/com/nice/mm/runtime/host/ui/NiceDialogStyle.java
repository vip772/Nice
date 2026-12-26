package com.nice.mm.runtime.host.ui;

import android.app.AlertDialog;

/** Plugin dialog doubles have no Android window or rendering surface. */
public final class NiceDialogStyle {
    public static void alert(AlertDialog dialog) {
        if (dialog == null) throw new AssertionError("Missing plugin dialog");
    }
}
