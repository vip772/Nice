package com.nice.mm.runtime;

import android.graphics.Bitmap;
import android.os.Handler;
import android.view.View;
import com.nice.mm.runtime.host.home.HomeDownloads;
import com.nice.mm.runtime.host.home.HomeImages;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Production view coordination; bitmap/disk/download bodies are explicit test doubles. */
public final class HomeMusicLoadChecks {
    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
    private static Object read(Object owner, String name) throws Exception {
        return field(owner.getClass(), name).get(owner);
    }
    private static void write(Object owner, String name, Object value) throws Exception {
        field(owner.getClass(), name).set(owner, value);
    }
    private static Object view(Object owner, HomeExtensionChecks.Session test) throws Exception {
        Class<?> type = Class.forName("com.nice.mm.runtime.host.home.HomeMusicPaintedView");
        var unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        // Bypass Android drawing-only construction, execute the unchanged production load methods.
        Object view = ((sun.misc.Unsafe) unsafeField.get(null)).allocateInstance(type);
        field(View.class, "context").set(view, test.app);
        field(View.class, "attached").setBoolean(view, true);
        // Keep animation/drawing inactive; this test exercises loading and completion only.
        field(View.class, "visibility").setInt(view, View.GONE);
        write(view, "services", owner);
        write(view, "worker", read(owner, "worker"));
        write(view, "covers", read(owner, "covers"));
        write(view, "coverKey", "");
        var frameConstructor = field(type, "frame").getType().getDeclaredConstructor(type);
        frameConstructor.setAccessible(true);
        write(view, "frame", frameConstructor.newInstance(view));
        return view;
    }
    private static void awaitWorker(Object owner) throws Exception {
        Object worker = read(owner, "worker");
        HomeExtensionChecks.waitFor(() -> {
            try { return Boolean.TRUE.equals(HomeExtensionChecks.call(worker, "cleanupComplete")); }
            catch (Exception failure) { throw new RuntimeException(failure); }
        });
        Handler.drain();
    }
    static void referenceReuse() throws Exception {
        try (var test = new HomeExtensionChecks.Session()) {
            test.enable(true);
            Object owner = HomeExtensionChecks.active();
            Object view = view(owner, test);
            HomeImages.reference = "same-custom-photo";
            HomeImages.loads.set(0);
            HomeExtensionChecks.call(view, "loadCustomPortrait", 0);
            awaitWorker(owner);
            Object first = read(view, "portrait");
            for (int index = 0; index < 3; index++) {
                HomeExtensionChecks.call(view, "loadCustomPortrait", 0);
                awaitWorker(owner);
            }
            if (HomeImages.loads.get() != 1 || first == null || read(view, "portrait") != first)
                throw new AssertionError("An unchanged custom photo is decoded again on focus return");
            HomeImages.reference = "new-custom-photo";
            HomeExtensionChecks.call(view, "loadCustomPortrait", 0);
            awaitWorker(owner);
            if (HomeImages.loads.get() != 2 || read(view, "portrait") == first)
                throw new AssertionError("A changed custom photo must still load");
            HomeImages.reference = "";
            HomeExtensionChecks.call(view, "loadCustomPortrait", 0);
            awaitWorker(owner);
            if (Boolean.TRUE.equals(read(view, "custom")) || read(view, "portrait") != null)
                throw new AssertionError("Removing a custom photo must release its display");
        } finally { HomeImages.reference = ""; }
        System.out.println("PASS music custom photo reuse, changed-reference reload and removal");
    }
    static void staleCover() throws Exception {
        try (var test = new HomeExtensionChecks.Session()) {
            test.enable(true);
            Object owner = HomeExtensionChecks.active();
            Object view = view(owner, test);
            HomeDownloads.entered = new CountDownLatch(1);
            HomeDownloads.release = new CountDownLatch(1);
            try {
                HomeExtensionChecks.call(view, "loadCover", "slow-cover");
                if (!HomeDownloads.entered.await(3, TimeUnit.SECONDS)) throw new AssertionError("Download did not start");
                Bitmap replacement = new Bitmap(16, 16, 2);
                HomeExtensionChecks.call(read(owner, "covers"), "put", "cached-cover", replacement);
                HomeExtensionChecks.call(view, "loadCover", "cached-cover");
                if (read(view, "portrait") != replacement) throw new AssertionError("Cached cover not visible immediately");
                HomeDownloads.release.countDown();
                awaitWorker(owner);
                if (read(view, "portrait") != replacement)
                    throw new AssertionError("Late old cover overwrites a newer cached cover");
            } finally { HomeDownloads.release.countDown(); }
        } finally { HomeDownloads.entered = null; HomeDownloads.release = null; }
        System.out.println("PASS music cache-hit cover invalidates an older in-flight completion");
    }
    public static void main(String[] arguments) throws Exception {
        if (arguments.length == 0 || arguments[0].equals("reference")) referenceReuse();
        if (arguments.length == 0 || arguments[0].equals("cover")) staleCover();
    }
}
