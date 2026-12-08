package com.tencent.mm.ui;

/** Host-mode test double: WeChat may override the platform's uiMode with its own preference. */
public final class gk {
    public static boolean darkMode;

    private gk() {}

    public static boolean D() {
        return darkMode;
    }
}
