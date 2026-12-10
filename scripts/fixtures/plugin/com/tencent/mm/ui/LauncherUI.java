package com.tencent.mm.ui;

public class LauncherUI extends android.app.Activity {
    public MMFragment fragment;
    public MMFragment getCurrentFragmet() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) throw new AssertionError("off-main launcher read");
        return fragment;
    }
}
