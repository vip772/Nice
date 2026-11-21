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
        MonetUiTheme.clear();
        check(MonetUiTheme.snapshot() == null && MonetUiTheme.fromIntent(MonetUiTheme.attach(new Intent())) == null,
                "clear stops module writes and new transport");
        System.out.println("PASS module theme snapshot, source, mode, gates, alpha, contrast and launch transport");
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
