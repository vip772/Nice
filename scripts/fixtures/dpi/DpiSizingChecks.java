package com.nice.mm.runtime;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.view.Display;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.dpi.DpiFeature;
import fixture.DensityHooks;
import java.lang.reflect.Method;
import java.util.*;
/** Native algorithms/signatures are disassembled; these are boundary doubles, not device pixels. */
public final class DpiSizingChecks {
    private static int checks, failures;
    private static void check(boolean value, String label) {
        checks++;
        if (!value) { failures++; if (failures <= 8) System.out.println("FAIL " + label); }
    }
    private static FeatureDefinition definition() {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(DpiSettings.ID)).findFirst().orElseThrow();
    }
    private static Map<String,Object> values(int target) {
        var values = new TreeMap<String,Object>(ConfigSchema.standard().defaults());
        values.put(DpiSettings.ENABLED.id(), true); values.put(DpiSettings.DPI.id(), target); return values;
    }
    private static void reset(int old) {
        th5.a.g = old / 160f / 3f; th5.a.h = old / 160f;
        th5.a.defaults.clear(); th5.a.scaled.clear(); ke5.a.cache.clear(); uh5.b.nativeMode = false;
    }
    private static void sizing(int old, int target) throws Exception {
        reset(old);
        Application app = new Application();
        app.resources.impl.metrics.densityDpi = old;
        app.resources.impl.metrics.density = old / 160f;
        app.resources.impl.config.densityDpi = old;
        // Populate the real native cache shapes before installing; this is an explicit condition,
        // not a claim that we dynamically observed this device's initialization order.
        int oldDim = ke5.a.f(app, 24);
        for (int id : new int[]{1, 2}) for (float scale : new float[]{0f, 1f, 1.1666666f}) th5.a.e(app.resources, id, scale);
        Float oldG = th5.a.g, oldH = th5.a.h;
        Map<Integer,Integer> oldPictures = new HashMap<>(th5.a.defaults);
        var errors = new ArrayList<Throwable>();
        try (RuntimeServices services = new RuntimeServices(DensityHooks.api(), errors::add)) {
            var registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
            registry.register(definition(), c -> DpiFeature.install(c, app)); registry.apply(values(target), 3180);
            check("ENABLED".equals(registry.states().get(DpiSettings.ID)) && errors.isEmpty(), "sizing installation");
            check(ke5.a.f(app, 24) == Math.round(24 * target / 160f), "cached pixel dimension " + old + " -> " + target);
            check(ke5.a.cache.get(24) == oldDim, "does not overwrite host dimension cache");
            for (boolean nativeMode : new boolean[]{false, true}) {
                uh5.b.nativeMode = nativeMode;
                for (int id : new int[]{1, 2}) for (float scale : new float[]{-1f, 0f, 1f, 1.1666666f, 1.5f}) {
                    Drawable icon = th5.a.e(app.resources, id, scale);
                    float units = id % 2 == 0 ? 1 : 3, base = id % 2 == 0 ? 24 : 72;
                    int expected = (int)(base * ((target / 160f / units) * (scale > 0 ? scale : 1)));
                    check(Math.abs(icon.getIntrinsicWidth() - expected) <= 1,
                            "SVG intrinsic width " + old + " -> " + target + " id=" + id + " scale=" + scale + " native=" + nativeMode);
                }
            }
            uh5.b.nativeMode = false;
            check(th5.a.g.equals(oldG) && th5.a.h.equals(oldH) && th5.a.defaults.equals(oldPictures), "no global SVG field rewrite/cache clear");
            check(th5.a.e(app.resources, 0, 0) == null && ke5.a.f(null, 24) == 0, "native zero/null semantics");
            displayMetricsBaseline();
            Method svg = th5.a.class.getDeclaredMethod("e", android.content.res.Resources.class, int.class, float.class);
            DensityHooks.failTarget = svg; int before = DensityHooks.failedCalls;
            try { th5.a.e(app.resources, 1, 0); check(false, "SVG host exception expected"); }
            catch (RuntimeException e) { check(e == DensityHooks.HOST_FAILURE, "SVG host exception identity"); }
            finally { DensityHooks.failTarget = null; }
            check(DensityHooks.failedCalls == before + 1, "SVG host is not replayed");
            var late = DensityHooks.hooks.get(svg);
            th5.a.g = null; th5.a.h = null; th5.a.defaults.clear(); th5.a.scaled.clear();
            check(th5.a.e(app.resources, 1, 1).getIntrinsicWidth() == (int)(72 * (target / 160f / 3)), "cold SVG factor uses current density");
            registry.close(); check(DensityHooks.hooks.isEmpty(), "sizing close releases all subscriptions");
            try {
                Object unchanged = DensityHooks.invoke(late, svg, null, new Object[]{app.resources, 1, 0f}, arguments -> arguments[2]);
                check(unchanged.equals(0f), "late SVG callback leaves requested scale untouched");
            } catch (Throwable failure) { throw new AssertionError(failure); }
        }
    }
    private static void displayMetricsBaseline() {
        var out = new android.util.DisplayMetrics(); new Display().getMetrics(out);
        check(out.densityDpi == Display.deviceDpi, "physical density still native");
    }
    public static void main(String[] args) throws Exception {
        for (int old : new int[]{160, 400, 600}) for (int target : new int[]{120, 320, 400, 500, 600, 960}) sizing(old, target);
        reset(480);
        if (failures != 0) throw new AssertionError(failures + "/" + checks + " sizing assertions failed");
        System.out.println("PASS DPI native sizing: " + checks + " assertions; cached dimensions, legacy/modern SVG, unscaled/scaled/native branches, 18 density pairs, host cache ownership, exception and physical baseline; explicit doubles, not ART/pixel acceptance");
    }
}
