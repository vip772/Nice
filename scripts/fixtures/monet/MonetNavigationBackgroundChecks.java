package com.nice.mm.runtime.host.monet;

import android.view.View;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Real MonetServices and handoff; Android/native field and setter bodies remain explicit JVM doubles. */
final class MonetNavigationBackgroundChecks {
    private MonetNavigationBackgroundChecks() { }

    static void run() throws Exception {
        int cases = 0;
        for (boolean monetFirst : new boolean[]{true, false}) {
            for (boolean navigationClosesFirst : new boolean[]{true, false}) {
                for (boolean nativeWrites : new boolean[]{true, false}) {
                    try (var c = new MonetRuntimeChecks.Case()) {
                        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
                        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
                        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
                        int original = 0xffededed, nativeAfter = 0xffc9d7e5;
                        int originalFlags = 0x100; // Preserve an unrelated layout bit; this JVM View omits its symbolic constant.
                        c.root.setSystemUiVisibility(originalFlags);
                        var edge = new EdgeToEdgeWrapperLayout(c.activity);
                        edge.T(original, false, true);
                        c.root.addView(edge);
                        Object claimant = new Object();
                        var colorField = EdgeToEdgeWrapperLayout.class.getDeclaredField("C");
                        colorField.setAccessible(true);
                        int paletteStatus = MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.STATUS_BAR);
                        int paletteNavigation = MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.NAVIGATION_BAR);
                        if (monetFirst) {
                            c.enable();
                            int flags = c.root.getSystemUiVisibility();
                            int windowStatus = c.activity.getWindow().getStatusBarColor();
                            int windowNavigation = c.activity.getWindow().getNavigationBarColor();
                            check(edge.navigationColor() == paletteNavigation, "real Monet initially owns C");
                            MonetSurfaceHandoff.claimNavigationBackground(c.activity, claimant);
                            check(edge.backgroundColor() == paletteStatus
                                            && c.activity.getWindow().getStatusBarColor() == windowStatus
                                            && c.activity.getWindow().getNavigationBarColor() == windowNavigation
                                            && c.root.getSystemUiVisibility() == flags,
                                    "claim restores only C, preserving status, Window colors and all flags");
                        } else {
                            MonetSurfaceHandoff.claimNavigationBackground(c.activity, claimant);
                            c.enable();
                        }
                        check(MonetSurfaceHandoff.navigationBackgroundSuspended(c.root)
                                        && !MonetSurfaceHandoff.barsSuspended(c.root)
                                        && edge.navigationColor() == original,
                                "independent navigation claim survives either enable order without suspending bars");
                        check(edge.backgroundColor() == paletteStatus
                                        && c.activity.getWindow().getStatusBarColor() == paletteStatus,
                                "status remains themed while native navigation background is handed off");
                        int statusFlag = c.root.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                        int windowStatus = c.activity.getWindow().getStatusBarColor();
                        edge.setNavigationBarBackgroundColor(0);
                        if (nativeWrites) edge.setNavigationBarBackgroundColor(nativeAfter);
                        c.pump();
                        int expectedNative = nativeWrites ? nativeAfter : original;
                        check(edge.navigationColor() == (nativeWrites ? nativeAfter : 0),
                                "real setter observation and refresh preserve floating/native navigation writes while held");
                        check(edge.backgroundColor() == paletteStatus
                                        && c.activity.getWindow().getStatusBarColor() == windowStatus
                                        && (c.root.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) == statusFlag,
                                "held navigation writes and window refresh do not suspend top status styling");
                        if (navigationClosesFirst) {
                            // Mirror footer's compare restoration, including a newer native writer.
                            if (edge.navigationColor() == 0) colorField.setInt(edge, original);
                            MonetSurfaceHandoff.releaseNavigationBackground(c.activity, claimant);
                            c.pump();
                            check(edge.navigationColor() == paletteNavigation,
                                    "remaining real Monet owner recolors after navigation restoration");
                            c.disable();
                        } else {
                            c.disable();
                            check(edge.navigationColor() == (nativeWrites ? nativeAfter : 0),
                                    "Monet close does not overwrite a navigation claimant or newer host write");
                            if (edge.navigationColor() == 0) colorField.setInt(edge, original);
                            MonetSurfaceHandoff.releaseNavigationBackground(c.activity, claimant);
                            c.pump();
                        }
                        check(!MonetSurfaceHandoff.navigationBackgroundSuspended(c.root)
                                        && edge.navigationColor() == expectedNative,
                                "both close orders retain the actual native baseline after recoloring");
                        check(edge.backgroundColor() == original
                                        && c.activity.getWindow().getStatusBarColor() == original
                                        && c.root.getSystemUiVisibility() == originalFlags,
                                "Monet disable still restores its independently managed status and flags");
                        cases++;
                    }
                }
            }
        }
        System.out.println("PASS" + cases + " real Monet navigation-background handoffs: enable/close orders, C-only claim, status isolation, native later writes and recoloring baseline");
    }
}
