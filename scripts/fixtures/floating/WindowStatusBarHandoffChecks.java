package com.nice.mm.runtime.host;

import android.view.Window;

/** Production transparent-status coordination with explicit JVM Window setter bodies. */
public final class WindowStatusBarHandoffChecks {
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); }
    private static final class StatusWindow extends Window {
        boolean failBefore, failAfter;
        int writes;
        StatusWindow() { super(new android.content.Context()); }
        @Override public void setStatusBarColor(int value) {
            if (failBefore) throw new IllegalStateException("fixture before write");
            super.setStatusBarColor(value); writes++;
            if (failAfter) throw new IllegalStateException("fixture after write");
        }
    }
    private static void expectFailure(Runnable action) {
        try { action.run(); throw new AssertionError("failed setter swallowed"); }
        catch (IllegalStateException expected) { }
    }
    public static void run() {
        for (boolean headerFirst : new boolean[]{false,true}) for (boolean headerClosesFirst : new boolean[]{false,true}) {
            StatusWindow window = new StatusWindow(); window.setStatusBarColor(0xff123456);
            for (int cycle=0; cycle<20; cycle++) {
                Object header=new Object(), immersive=new Object();
                WindowStatusBarHandoff.claim(window,headerFirst?header:immersive);
                WindowStatusBarHandoff.claim(window,headerFirst?immersive:header);
                int writes=window.writes;
                WindowStatusBarHandoff.claim(window,header);
                check(window.writes==writes,"stable repeated claim skips setter");
                WindowStatusBarHandoff.release(window,headerClosesFirst?header:immersive);
                check(window.getStatusBarColor()==0,"remaining equal owner keeps transparent status");
                WindowStatusBarHandoff.release(window,headerClosesFirst?immersive:header);
                check(window.getStatusBarColor()==0xff123456 && window.getDecorView().getTag(0x7e0f4e46)==null,
                        "last owner restores exact native status and clears claim");
            }
        }
        for (boolean after : new boolean[]{false,true}) {
            StatusWindow window=new StatusWindow();window.setStatusBarColor(33);
            Object first=new Object(),second=new Object();
            window.failBefore=!after;window.failAfter=after;
            expectFailure(()->WindowStatusBarHandoff.claim(window,first));
            window.failBefore=window.failAfter=false;
            WindowStatusBarHandoff.release(window,first);
            check(window.getStatusBarColor()==33,"failed claim before/after write still restores original");
            WindowStatusBarHandoff.claim(window,first);
            window.failBefore=!after;window.failAfter=after;
            expectFailure(()->WindowStatusBarHandoff.release(window,first));
            window.failBefore=window.failAfter=false;
            WindowStatusBarHandoff.claim(window,second);
            WindowStatusBarHandoff.release(window,first);
            check(window.getStatusBarColor()==0,"retry retains other active owner");
            WindowStatusBarHandoff.release(window,second);
            check(window.getStatusBarColor()==33,"failed release never recaptures our own write as native baseline");
            WindowStatusBarHandoff.claim(window,first);
            WindowStatusBarHandoff.rememberNativeColor(window,77);
            WindowStatusBarHandoff.release(window,first);
            check(window.getStatusBarColor()==77,"native color remembered by existing PhoneWindow hook survives transparency");
            WindowStatusBarHandoff.claim(window,first);window.setStatusBarColor(88);
            WindowStatusBarHandoff.release(window,first);
            check(window.getStatusBarColor()==88,"unintercepted native later color also survives");
        }
        System.out.println("PASS production transparent status coordinator: 80 two-owner cycles, stable no-write, native colors and before/after setter failure retries");
    }
}
