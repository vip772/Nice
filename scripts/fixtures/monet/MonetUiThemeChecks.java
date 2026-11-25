package com.nice.mm.runtime.host.monet;

import android.app.Application;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.view.View;
import android.os.Build;
import android.os.Looper;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class MonetUiThemeChecks {
    private static final String EXTRA = "com.nice.mm.MONET_UI";
    private static final int FALLBACK = 0xfff8f8f8;
    private static final int[] ALPHAS = {0, 1, 0x33, 0x7f, 0x80, 0x81, 0xcc, 0xfe, 0xff};
    private static final int[] SURFACE_RGB = {
            0xffffff, 0xfefefe, 0x191919, 0x1a1a1a, 0x1e1e1e, 0x202020, 0x000000,
            0x1f2021, 0xf8f8f8, 0xf8f9fa
    };
    private static final int[] BACKGROUND_RGB = {0xededed, 0xe5e5e5, 0x111111, 0xd8d8d8, 0xf6f7f8};
    private static final int[] VARIANT_RGB = {
            0x232323, 0x242424, 0x303030, 0x2c2c2c, 0x2e2e2e, 0x333333, 0x404040,
            0xf7f7f7, 0xf5f5f5, 0x353535, 0x666666, 0x777777, 0x7f7f7f, 0x808080,
            0x888888, 0x999999, 0xb2b2b2, 0xbfbfbf, 0x212121, 0xd7d7d7, 0x616b66
    };
    private static final int[] NATIVE_GREEN_RGB = {0x07c160, 0x06ae56, 0x1aad19, 0x1aad16};
    private static final int[] OUTGOING_RGB = {0x95ec69, 0x97ec6a, 0xa9e97a, 0x98e165};
    private static final int[] PRESERVED_RGB = {
            0xfa5151, 0xff0000, 0xff9800, 0xffc107, 0x576b95, 0x7d90a9,
            0x4c6590, 0x2196f3, 0x123456, 0x00ff00, 0x112233, 0x616c66
    };

    public static void main(String[] args) throws Exception {
        Looper.getMainLooper();
        TestApplication app = new TestApplication();
        Map<String, Object> settings = new HashMap<>();
        for (var key : MonetSettings.ALL_SETTINGS) settings.put(key.id(), key.defaultValue());
        apply(app, settings);
        check(MonetUiTheme.snapshot() == null, "default-off keeps module theme");
        check(MonetUiTheme.color(app, Role.SURFACE, FALLBACK) == FALLBACK, "original color while off");
        settings.put(MonetSettings.ENABLED.id(), true);
        settings.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        settings.put(MonetSettings.SEED.id(), "#007F6E");
        apply(app, settings);
        var first = MonetUiTheme.snapshot();
        var light = first.colorsFor(false);
        var dark = first.colorsFor(true);
        check(!light.isDark() && dark.isDark(), "AUTO resolves each uiMode");
        check(light.color(Role.SURFACE, FALLBACK) == MonetPalette.custom(0xff007f6e, false).color(Role.SURFACE),
                "custom seed resolves the same palette as host");
        int translucent = 0x33777777;
        check((light.color(Role.SURFACE, translucent) >>> 24) == 0x33, "preserves effective alpha");
        check(light.color(Role.SURFACE, 0x00ffffff) == 0x00ffffff, "transparent RGB identity");
        check(MonetPalette.contrast(light.color(Role.ON_PRIMARY, FALLBACK), light.color(Role.PRIMARY, FALLBACK)) >= 4.5,
                "paired foreground stays readable");
        Intent intent = MonetUiTheme.attach(new Intent());
        var fromIntent = MonetUiTheme.fromIntent(intent);
        check(first.equals(fromIntent) && first != fromIntent, "same generation crosses via copy");
        intent.getIntArrayExtra(EXTRA)[0] = 0;
        check(MonetUiTheme.fromIntent(intent) == null && first.equals(fromIntent), "invalid protocol and immutable copy");
        check(MonetUiTheme.fromIntent(new Intent().putExtra(EXTRA, new int[100])) == null, "reject extra size");
        apply(app, settings);
        check(MonetUiTheme.snapshot() == first, "identical refresh retains identity");
        settings.put(MonetSettings.MODE.id(), MonetSettings.DARK);
        settings.put(MonetSettings.TEXT.id(), false);
        settings.put(MonetSettings.ACCENTS.id(), false);
        settings.put(MonetSettings.SYSTEM_BARS.id(), false);
        apply(app, settings);
        var gated = MonetUiTheme.current(app);
        check(gated.isDark() && !gated.surfaces() && !gated.bubbles() && !gated.accents() && !gated.systemBars(),
                "forced mode and grouped gates");
        check(gated.color(Role.ON_PRIMARY, FALLBACK) == FALLBACK && gated.color(Role.ON_SURFACE, FALLBACK) == FALLBACK,
                "gated foreground stays original");
        check(MonetPalette.contrast(MonetUiTheme.readable(0xff000000, 0xff000000, 0xff101010, 0xffffffff),
                0xff101010) >= 4.5, "changed background rechecks retained foreground");
        settings.put(MonetSettings.SOURCE.id(), MonetSettings.SYSTEM);
        settings.put(MonetSettings.MODE.id(), MonetSettings.AUTO);
        settings.put(MonetSettings.TEXT.id(), true);
        app.getResources().color("system_neutral1_900", 0xff18191a);
        app.getResources().color("system_accent1_200", 0xffbabae8);
        app.getResources().getConfiguration().uiMode = Configuration.UI_MODE_NIGHT_YES;
        apply(app, settings);
        check(MonetUiTheme.current(app).color(Role.SURFACE, FALLBACK) == 0xff18191a, "system resources used in dark");
        var refresh = task(() -> MonetUiTheme.refresh(app), "theme-resource-refresh");
        check(app.entered.await(2, TimeUnit.SECONDS), "system refresh captures previous configuration");
        try {
            settings.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            apply(app, settings);
        } finally { app.release.countDown(); }
        refresh.get(2, TimeUnit.SECONDS);
        check(MonetUiTheme.current(app).color(Role.SURFACE, FALLBACK)
                == MonetPalette.custom(0xff007f6e, true).color(Role.SURFACE), "late system refresh never replaces new custom configuration");
        settings.put(MonetSettings.SOURCE.id(), MonetSettings.SYSTEM);
        apply(app, settings);
        app.getResources().color("system_neutral1_900", 0xff2a2b2c);
        task(() -> MonetUiTheme.refresh(app), "theme-resource-next").get(2, TimeUnit.SECONDS);
        check(MonetUiTheme.current(app).color(Role.SURFACE, FALLBACK) == 0xff2a2b2c, "wallpaper resource update publishes new colors");
        View label = new View(app);
        check(!MonetUiTheme.isForegroundProtected(label), "ordinary view defaults to normal foreground");
        MonetUiTheme.protectForeground(label, true);
        check(MonetUiTheme.isForegroundProtected(label), "view owner can preserve custom foreground");
        MonetUiTheme.protectForeground(label, false);
        check(!MonetUiTheme.isForegroundProtected(label), "owner can opt back into adaptive foreground");
        Build.VERSION.SDK_INT = 29;
        apply(app, settings);
        check(MonetUiTheme.current(app).color(Role.SURFACE, FALLBACK)
                == MonetPalette.custom(0xff007f6e, true).color(Role.SURFACE), "old SDK uses saved seed");
        try {
            MonetUiTheme.resolve(app, settings);
            throw new AssertionError("main resolution accepted");
        } catch (IllegalStateException expected) { }
        checkNativeBackgroundPolicy(app);
        MonetUiTheme.clear();
        check(MonetUiTheme.snapshot() == null && MonetUiTheme.fromIntent(MonetUiTheme.attach(new Intent())) == null,
                "clear stops module writes and new transport");
        System.out.println("PASS module theme snapshot, source, mode, gates, alpha, contrast and launch transport");
    }

    private static void checkNativeBackgroundPolicy(Application app) throws Exception {
        Map<String, Object> settings = new HashMap<>();
        for (var key : MonetSettings.ALL_SETTINGS) settings.put(key.id(), key.defaultValue());
        settings.put(MonetSettings.ENABLED.id(), true);
        settings.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        int cases = 0;
        for (String seed : new String[] {"#007F6E", "#A13F72"}) {
            settings.put(MonetSettings.SEED.id(), seed);
            var light = MonetPalette.custom(MonetPalette.parseSeed(seed), false);
            var dark = MonetPalette.custom(MonetPalette.parseSeed(seed), true);
            for (String mode : new String[] {MonetSettings.AUTO, MonetSettings.LIGHT, MonetSettings.DARK}) {
                settings.put(MonetSettings.MODE.id(), mode);
                for (int flags = 0; flags < 16; flags++) {
                    boolean text = (flags & 4) != 0;
                    boolean surfaces = (flags & 1) != 0 && text;
                    boolean accents = (flags & 2) != 0;
                    boolean bubbles = (flags & 8) != 0 && text;
                    settings.put(MonetSettings.SURFACES.id(), (flags & 1) != 0);
                    settings.put(MonetSettings.ACCENTS.id(), accents);
                    settings.put(MonetSettings.TEXT.id(), text);
                    settings.put(MonetSettings.BUBBLES.id(), (flags & 8) != 0);
                    apply(app, settings);
                    var snapshot = MonetUiTheme.snapshot();
                    var transported = MonetUiTheme.fromIntent(MonetUiTheme.attach(new Intent()));
                    check(snapshot != null && snapshot.equals(transported), "native background snapshot transport");
                    for (boolean systemDark : new boolean[] {false, true}) {
                        app.getResources().getConfiguration().uiMode = systemDark
                                ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
                        var colors = MonetUiTheme.current(app);
                        var copy = transported.colorsFor(systemDark);
                        boolean expectedDark = MonetSettings.DARK.equals(mode)
                                || MonetSettings.AUTO.equals(mode) && systemDark;
                        String detail = "native background seed=" + seed + " mode=" + mode
                                + " systemDark=" + systemDark + " flags=" + flags;
                        check(colors == snapshot.colorsFor(systemDark) && colors.isDark() == expectedDark
                                && copy.isDark() == expectedDark, detail + " AUTO/forced mode");
                        check(colors.surfaces() == surfaces && colors.accents() == accents
                                && colors.text() == text && colors.bubbles() == bubbles,
                                detail + " effective Colors gates");
                        MonetPalette palette = expectedDark ? dark : light;
                        // Explicit role groups also catch a shared classifier returning the same wrong role.
                        cases += checkNativeBackgrounds(colors, copy, palette, surfaces ? Role.SURFACE : null,
                                true, SURFACE_RGB, detail);
                        cases += checkNativeBackgrounds(colors, copy, palette, surfaces ? Role.BACKGROUND : null,
                                true, BACKGROUND_RGB, detail);
                        cases += checkNativeBackgrounds(colors, copy, palette, surfaces ? Role.SURFACE_VARIANT : null,
                                true, VARIANT_RGB, detail);
                        cases += checkNativeBackgrounds(colors, copy, palette, accents ? Role.PRIMARY : null,
                                false, NATIVE_GREEN_RGB, detail);
                        cases += checkNativeBackgrounds(colors, copy, palette, bubbles ? Role.BUBBLE_OUTGOING : null,
                                false, OUTGOING_RGB, detail);
                        cases += checkNativeBackgrounds(colors, copy, palette, null, false, PRESERVED_RGB, detail);
                    }
                }
            }
        }
        System.out.println("PASS module native background/policy parity: " + cases
                + " cases; 2 seeds, AUTO/LIGHT/DARK x light/dark uiMode, 16 gates, 56 RGBs, 9 alphas and transport");
    }

    private static int checkNativeBackgrounds(MonetUiTheme.Colors colors, MonetUiTheme.Colors transported,
                                              MonetPalette palette, Role role, boolean neutral,
                                              int[] originals, String detail) {
        for (int rgb : originals) {
            for (int alpha : ALPHAS) {
                int original = alpha << 24 | rgb;
                int actual = colors.nativeBackgroundColor(original);
                int policy = MonetColorPolicy.map(original, MonetColorPolicy.Use.BACKGROUND, palette,
                        colors.surfaces(), colors.accents(), colors.text(), colors.bubbles());
                int expected = role == null || alpha == 0 || neutral && alpha < 128 ? original
                        : alpha << 24 | palette.color(role) & 0x00ffffff;
                int copy = transported.nativeBackgroundColor(original);
                if (actual != policy || actual != expected || actual != copy || (actual >>> 24) != alpha) {
                    throw new AssertionError(detail + " original=#" + Integer.toHexString(original)
                            + " actual=#" + Integer.toHexString(actual) + " policy=#" + Integer.toHexString(policy)
                            + " expected=#" + Integer.toHexString(expected) + " transported=#" + Integer.toHexString(copy));
                }
            }
        }
        return originals.length * ALPHAS.length;
    }

    private static final class TestApplication extends Application {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        @Override public Resources getResources() {
            if (Thread.currentThread().getName().equals("theme-resource-refresh")) {
                entered.countDown();
                try { check(release.await(2, TimeUnit.SECONDS), "blocked system color lookup released"); }
                catch (InterruptedException failure) { throw new AssertionError(failure); }
            }
            return super.getResources();
        }
    }

    private static void apply(Application app, Map<String, Object> settings) throws Exception {
        task(() -> MonetUiTheme.configure(app, settings), "module-theme-fixture").get(2, TimeUnit.SECONDS);
    }

    private static FutureTask<Void> task(Runnable action, String name) {
        FutureTask<Void> task = new FutureTask<>(() -> { action.run(); return null; });
        new Thread(task, name).start();
        return task;
    }

    private static void check(boolean value, String detail) { if (!value) throw new AssertionError(detail); }
}
