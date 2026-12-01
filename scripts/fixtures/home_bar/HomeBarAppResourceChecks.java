package com.nice.mm.runtime;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.util.DisplayMetrics;
import android.view.View;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.host.homebar.RenderResources;
import com.nice.mm.host.homebar.NativeIconBitmaps;
import com.nice.mm.runtime.host.homebar.HomeBarRenderResources;
import com.nice.mm.runtime.host.homebar.HomeBarUi;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** Actual app allocator with actual central permits; Android bitmap/view bodies are explicit JVM doubles. */
public final class HomeBarAppResourceChecks {
    private static final String OWNER = FloatingHomeBarSettings.ID;
    private static final long MIB = 1024L * 1024L;
    private static final FeatureBudget BUDGET = FeatureDefinitions.all().stream()
            .filter(definition -> definition.id().equals(OWNER)).findFirst().orElseThrow().budget();
    @FunctionalInterface private interface Action { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        if (args.length == 1) {
            if (!args[0].equals("source-resize")) throw new IllegalArgumentException("Unknown suite: " + args[0]);
            sourceResizeRequiresReadmission();
            return;
        }
        check(BUDGET.cacheBytes() == 136 * MIB, "graphics byte partition stays 136 MiB");
        // Optional override supplies a real old-32 negative run through this same production allocator.
        long entryLimit = Long.getLong("nice.homebar.app.entryLimit", BUDGET.cacheEntries());
        jointIconRecomposition(entryLimit);
        byteRefusalReturnsEntry();
        partialIconFailureReleasesEarlierBitmaps();
        largeViewportRefusesBeforeAllocation();
        coldWindowAdmission();
        sourceResizeRequiresReadmission();
        legacyAndMultiWindowAdmission();
        configureDoesNotChargeAgain();
        System.out.println("PASS actual app RenderResources + HomeBarRenderResources/ResourceBudget: "
                + "two graphics plus both windows' old/new icon groups peak at 34 entries, "
                + "partial icon rollback, entry/byte refusal, 136 MiB viewport rejection, "
                + "configuration reuse and zero-residue bitmap/permit disposal; no Compose or native pixels");
    }

    private static void jointIconRecomposition(long entryLimit) throws Exception {
        Harness harness = new Harness(BUDGET.cacheBytes(), entryLimit);
        RenderResources first = harness.renderer(), second = harness.renderer();
        try {
            View source = viewport(1080, 2400, 3f);
            first.ensureGraphics(source, harness.activity, 4);
            second.ensureGraphics(source, harness.activity, 4);
            check(harness.entries.used() == 2, "both real app graphics estimates reserve one entry each");
            long graphicsBytes = harness.bytes.used();
            List<Bitmap> firstOld = nativeIconGroup(first, harness);
            List<Bitmap> secondOld = nativeIconGroup(second, harness);
            check(harness.entries.used() == 18, "two stable windows hold graphics2 + icon16");
            // Recompose both windows before either old DisposableEffect is applied/disposed.
            List<Bitmap> firstNew = nativeIconGroup(first, harness);
            List<Bitmap> secondNew = nativeIconGroup(second, harness);
            check(harness.entries.used() == 34 && harness.peakEntries == 34,
                    "legitimate two-window recompose reaches graphics2 + old16 + new16");
            long peakBytes = harness.bytes.used();
            rejected(() -> first.bitmap(1, 1));
            check(harness.entries.used() == 34 && harness.bytes.used() == peakBytes
                            && harness.central.outstanding() == 34,
                    "35th rejected app bitmap returns no other live reservation");
            recycle(first, firstOld); recycle(second, secondOld);
            check(harness.entries.used() == 18, "applying both effects releases exactly the two old groups");
            Bitmap retry = first.bitmap(1, 1);
            first.recycle(retry);
            recycle(first, firstNew); recycle(second, secondNew);
            check(harness.entries.used() == 2 && harness.bytes.used() == graphicsBytes,
                    "recycling all icons returns exactly the held graphics estimates");
        } finally {
            first.close(); second.close(); harness.close();
        }
        harness.empty("two-window icon recomposition");
    }

    /** Same allocation order as readNativeIcons: outlined and filled; the Monet swatch is recycled inline. */
    private static List<Bitmap> nativeIconGroup(RenderResources renderer, Harness harness) {
        long beforeEntries = harness.entries.used();
        long beforeBytes = harness.bytes.used();
        List<Bitmap> result = new ArrayList<>();
        try (NativeIconBitmaps owned = new NativeIconBitmaps(renderer)) {
            for (int tab = 0; tab < 4; tab++) {
                Bitmap outlined = owned.bitmap(72, 72);
                result.add(outlined);
                Bitmap swatch = owned.bitmap(1, 1);
                check(harness.entries.used() == beforeEntries + result.size() + 1,
                        "native color swatch is admitted while the outlined icon remains held");
                owned.recycle(swatch);
                result.add(owned.bitmap(72, 72));
                check(harness.entries.used() == beforeEntries + result.size(),
                        "only outlined/filled survive the inline swatch");
            }
            owned.commit();
        }
        check(result.size() == 8 && harness.entries.used() == beforeEntries + 8
                        && harness.bytes.used() == beforeBytes + 8L * 72 * 72 * 4,
                "real app bitmaps charge their actual dimensions");
        return result;
    }

    private static void partialIconFailureReleasesEarlierBitmaps() throws Exception {
        Harness harness = new Harness(4096, 8);
        RenderResources renderer = harness.renderer();
        List<Bitmap> constructed = new ArrayList<>();
        try {
            // Exercise the production group transaction, including earlier tabs and a live swatch.
            try (NativeIconBitmaps owned = new NativeIconBitmaps(renderer)) {
                constructed.add(owned.bitmap(8, 8));
                constructed.add(owned.bitmap(8, 8));
                constructed.add(owned.bitmap(8, 8));
                constructed.add(owned.bitmap(1, 1));
                throw new IllegalStateException("injected later-tab draw failure");
            } catch (IllegalStateException expected) {
                check(constructed.size() == 4, "failure occurs after earlier tab and current swatch");
            }
            check(constructed.stream().allMatch(Bitmap::isRecycled) && harness.entries.used() == 0
                            && harness.bytes.used() == 0 && harness.central.outstanding() == 0,
                    "production rollback returns every earlier-tab and partial-tab permit");
            try (NativeIconBitmaps owned = new NativeIconBitmaps(renderer)) {
                Bitmap retained = owned.bitmap(8, 8);
                Bitmap swatch = owned.bitmap(1, 1);
                owned.recycle(swatch);
                owned.commit();
                check(swatch.isRecycled() && !retained.isRecycled(), "only installed icon transfers");
                renderer.recycle(retained);
            }
            try (NativeIconBitmaps owned = new NativeIconBitmaps(renderer)) {
                for (int i = 0; i < 8; i++) owned.bitmap(1, 1);
                rejected(() -> owned.bitmap(1, 1));
            }
            check(harness.entries.used() == 0 && harness.bytes.used() == 0,
                    "capacity refusal does not strand a partial icon group");
        } finally {
            renderer.close(); harness.close();
        }
        harness.empty("partial native icon rollback");
    }
    private static void byteRefusalReturnsEntry() throws Exception {
        Harness harness = new Harness(32, 2);
        RenderResources renderer = harness.renderer();
        try {
            Bitmap accepted = renderer.bitmap(2, 2);
            rejected(() -> renderer.bitmap(3, 3));
            check(!accepted.isRecycled() && harness.bytes.used() == 16 && harness.entries.used() == 1
                            && harness.central.outstanding() == 1,
                    "byte refusal rolls back its just-reserved entry without recycling an accepted icon");
            Bitmap retry = renderer.bitmap(2, 2);
            check(harness.bytes.used() == 32 && harness.entries.used() == 2,
                    "refused entry was really returned and is immediately reusable");
            renderer.recycle(accepted); renderer.recycle(accepted); renderer.recycle(retry);
            check(accepted.isRecycled() && retry.isRecycled(), "actual bitmap disposal accompanies permit release");
        } finally {
            renderer.close(); harness.close();
        }
        harness.empty("app bitmap byte rejection");
    }

    private static void largeViewportRefusesBeforeAllocation() throws Exception {
        Harness harness = new Harness(BUDGET.cacheBytes(), BUDGET.cacheEntries());
        RenderResources renderer = harness.renderer();
        try {
            // The source plane alone exceeds 136 MiB; ensureGraphics reserves before creating any layer.
            rejected(() -> renderer.ensureGraphics(viewport(8192, 8192, 3f),
                    harness.activity, 4));
            harness.empty("oversized source rejection rolls back the temporary entry");
            renderer.ensureGraphics(viewport(1080, 2400, 3f), harness.activity, 4);
            check(harness.entries.used() == 1 && harness.bytes.used() > 0,
                    "a refused graphics estimate leaves the same real renderer able to admit a valid viewport");
        } finally {
            renderer.close(); harness.close();
        }
        harness.empty("large viewport rejection");
    }

    /** Same Activity allocation must survive its first edge-to-edge layout, without a resume/reinstall. */
    private static void coldWindowAdmission() throws Exception {
        long settledCharge = 0;
        for (int initialHeight : new int[] {3120, 0, 2872}) {
            Harness harness = new Harness(BUDGET.cacheBytes(), BUDGET.cacheEntries());
            harness.activity.metrics.bounds = new Rect(0, 0, 1440, 3120);
            RenderResources cold = harness.renderer();
            View source = viewport(1440, 2992, 3.75f);
            source.layout(0, 0, initialHeight == 0 ? 0 : 1440, initialHeight);
            try {
                cold.ensureGraphics(source, harness.activity, 4);
                long admitted = harness.bytes.used();
                source.layout(0, 0, 1440, 3120);
                check(cold.checkSource(source.getWidth(), source.getHeight()) && harness.failures.isEmpty(),
                        "First full-window layout rejected after early app-bounds admission; no menu/resume");
                if (initialHeight == 3120) settledCharge = admitted;
                check(admitted == settledCharge && harness.entries.used() == 1 && harness.bytes.used() == admitted,
                        "First frame uses the original charged graphics reservation");
            } finally { cold.close(); harness.close(); }
            harness.empty("cold full-window close");
        }
    }

    private static void configureDoesNotChargeAgain() throws Exception {
        Harness harness = new Harness(BUDGET.cacheBytes(), BUDGET.cacheEntries());
        RenderResources renderer = harness.renderer();
        try {
            View source = viewport(1080, 2400, 3f);
            renderer.ensureGraphics(source, harness.activity, 4);
            long bytes = harness.bytes.used();
            for (int update = 0; update < 20; update++) renderer.ensureGraphics(source, harness.activity, 4);
            source.layout(0, 0, 2400, 1080);
            renderer.ensureGraphics(source, harness.activity, 4);
            check(harness.entries.used() == 1 && harness.bytes.used() == bytes
                            && harness.central.outstanding() == 1 && harness.activity.windowReads == 1,
                    "configuration updates and rotation reuse the window estimate without querying bounds again");
            check(!renderer.checkSource(8192, 8192) && !renderer.checkSource(8192, 8192)
                            && harness.failures.size() == 1
                            && harness.failures.get(0) instanceof RejectedExecutionException,
                    "source growth is refused before recording and reported only once");
            check(harness.entries.used() == 1 && harness.bytes.used() == bytes,
                    "source capacity refusal cannot resize or silently grow the estimate");
        } finally {
            renderer.close(); renderer.close(); harness.close();
        }
        check(!renderer.checkSource(1, 1), "closed renderer rejects late source work");
        harness.empty("configuration reuse and late-source refusal");
    }

    /** A valid larger window needs a new complete reservation, after the old renderer really closes. */
    private static void sourceResizeRequiresReadmission() throws Exception {
        Harness harness = new Harness(BUDGET.cacheBytes(), BUDGET.cacheEntries());
        RenderResources original = harness.renderer(), replacement = harness.renderer();
        try {
            harness.activity.metrics.bounds = new Rect(0, 0, 720, 1560);
            View source = viewport(720, 1560, 3.75f);
            original.ensureGraphics(source, harness.activity, 4);
            long admitted = harness.bytes.used();
            check(admitted > 0 && harness.entries.used() == 1 && harness.central.outstanding() == 1,
                    "Split window owns its actual graphics estimate before enlargement");
            harness.activity.metrics.bounds = new Rect(0, 0, 1440, 3120);
            source.layout(0, 0, 1440, 3120);
            check(!original.checkSource(1440, 3120) && !original.checkSource(1440, 3120)
                            && harness.failures.size() == 1
                            && harness.failures.get(0) instanceof RejectedExecutionException
                            && harness.failures.get(0).getClass().getSimpleName().equals("SourceViewportChanged"),
                    "A legitimate larger viewport emits one typed readmission signal before recording");
            original.ensureGraphics(source, harness.activity, 4);
            check(harness.bytes.used() == admitted && harness.entries.used() == 1
                            && harness.central.outstanding() == 1 && harness.failures.size() == 1,
                    "Resize neither releases the old graphics early nor silently grows its reservation");
            original.close();
            harness.empty("completed old-renderer close before readmission");
            replacement.ensureGraphics(source, harness.activity, 4);
            check(replacement.checkSource(1440, 3120) && harness.bytes.used() > admitted
                            && harness.bytes.used() <= BUDGET.cacheBytes() && harness.entries.used() == 1
                            && harness.central.outstanding() == 1 && harness.failures.size() == 1,
                    "A fresh renderer admits the real full window inside the unchanged 136 MiB partition");
        } finally {
            original.close(); replacement.close(); harness.close();
        }
        harness.empty("source resize readmission");
        System.out.println("PASS actual app source resize: one typed signal, old graphics retained until close, fresh full-window admission and zero charge; platform dimensions are explicit doubles");
    }

    private static void legacyAndMultiWindowAdmission() throws Exception {
        int sdk = Build.VERSION.SDK_INT;
        try {
            for (int api : new int[] {29, 36}) for (boolean multi : new boolean[] {false, true})
                for (boolean measured : new boolean[] {false, true}) {
                Build.VERSION.SDK_INT = api;
                Harness harness = new Harness(BUDGET.cacheBytes(), BUDGET.cacheEntries());
                Activity host = harness.activity;
                host.multiWindow = multi;
                host.metrics.bounds = multi ? new Rect(100, 200, 820, 1760) : new Rect(0, 0, 1440, 3120);
                int w = multi ? 720 : 1440, h = multi ? 1560 : 3120;
                host.getWindow().getDecorView().layout(0, 0, measured ? w : 0, measured ? h : 0);
                View source = viewport(multi ? 720 : 1440, multi ? 1560 : 2992, 3.75f);
                source.layout(0, 0, 0, 0);
                try (RenderResources renderer = harness.renderer()) {
                    renderer.ensureGraphics(source, host, 4);
                    check(renderer.checkSource(multi ? 720 : 1440, multi ? 1560 : 3120), "first window frame");
                    if (multi) check(!renderer.checkSource(1440, 3120), "split window must not reserve a physical display");
                    check(host.windowReads == (api >= 30 ? 1 : 0) && host.display.reads == (api < 30 && !multi && !measured ? 1 : 0),
                            "window API floor and pre-R split-window isolation");
                } finally { harness.close(); }
                harness.empty("window bounds release");
            }
        } finally { Build.VERSION.SDK_INT = sdk; }
        System.out.println("PASS cold and settled pager admission, exact window charge, legacy and split-window bounds");
    }

    /** Only platform metrics and dimensions are faked; the production allocator computes every byte. */
    private static View viewport(int width, int height, float density) {
        DisplayMetrics metrics = new DisplayMetrics();
        metrics.widthPixels = width; metrics.heightPixels = height; metrics.density = density;
        Resources resources = new Resources() {
            @Override public DisplayMetrics getDisplayMetrics() { return metrics; }
        };
        View view = new View(new Application()) {
            @Override public Resources getResources() { return resources; }
        };
        view.layout(0, 0, width, height);
        return view;
    }

    private static void recycle(RenderResources renderer, List<Bitmap> bitmaps) {
        for (Bitmap bitmap : bitmaps) {
            renderer.recycle(bitmap);
            check(bitmap.isRecycled(), "accepted icon is actually recycled");
        }
    }

    private static final class Harness implements HomeBarUi.Callbacks, AutoCloseable {
        final Activity activity = new Activity();
        final ResourceBudget bytes, entries;
        final HomeBarRenderResources central;
        final List<Throwable> failures = new ArrayList<>();
        long peakEntries;
        Harness(long byteLimit, long entryLimit) {
            bytes = new ResourceBudget(Map.of(OWNER, byteLimit));
            entries = new ResourceBudget(Map.of(OWNER, entryLimit));
            central = new HomeBarRenderResources(bytes, entries);
        }
        RenderResources renderer() { return new RenderResources(this); }
        @Override public boolean active() { return true; }
        @Override public void select(int index) { throw new AssertionError("No navigation in allocator check"); }
        @Override public void tapSelected(int index) { throw new AssertionError("No navigation in allocator check"); }
        @Override public boolean longPress(int index) { throw new AssertionError("No navigation in allocator check"); }
        @Override public AutoCloseable reserve(long weight) throws Exception {
            AutoCloseable lease = central.reserve(weight);
            peakEntries = Math.max(peakEntries, entries.used());
            return lease;
        }
        @Override public void failure(Throwable failure) { failures.add(failure); }
        @Override public void close() { central.close(); }
        void empty(String reason) {
            check(bytes.used() == 0 && entries.used() == 0 && central.outstanding() == 0, reason + " leaves zero charge");
        }
    }

    private static void rejected(Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("app allocator unexpectedly admitted an over-limit resource");
        } catch (RejectedExecutionException expected) { }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private HomeBarAppResourceChecks() { }
}
