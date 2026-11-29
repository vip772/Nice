package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.view.View;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Actual RuntimeServices and shared chains; platform interception is the existing JVM double. */
public final class HomeSurfaceSharingChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream()
                .filter(d -> d.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    public static void main(String[] args) throws Exception { run(); }

    public static void run() throws Exception {
        HomeVisibilitySharingChecks.main(new String[0]);
        Method visibility = View.class.getDeclaredMethod("setVisibility", int.class);
        Method binding =
                com.tencent.mm.ui.conversation.o2.class.getDeclaredMethod(
                        "getView", int.class, View.class, android.view.ViewGroup.class);
        check(
                SharedHomeSurfaceTargets.accepts(visibility, "home_side_panel")
                        && SharedHomeSurfaceTargets.accepts(visibility, "four_page_immersive"),
                "Two exact visibility owners");
        check(
                !SharedHomeSurfaceTargets.accepts(visibility, "home_extension")
                        && !SharedHomeSurfaceTargets.accepts(visibility, "script_plugins"),
                "Other owners denied");
        check(
                SharedHomeSurfaceTargets.accepts(binding, "home_extension")
                        && SharedHomeSurfaceTargets.accepts(binding, "four_page_immersive"),
                "Verified native binding owners");
        check(SharedHomeSurfaceTargets.accepts(binding, HomeTextColorSettings.ID)
                        && !SharedHomeSurfaceTargets.acceptsAfter(binding, MonetSettings.ID)
                        && !SharedHomeSurfaceTargets.accepts(visibility, MonetSettings.ID),
                "Home text binding preserved; Monet is visibility-success-only");
        for (boolean reverse : new boolean[] {false, true})
            for (int cycle = 0; cycle < 20; cycle++) {
                var errors = new ArrayList<Throwable>();
                try (var services = new RuntimeServices(api(), errors::add)) {
                    var registry =
                            new FeatureRegistry(
                                    ConfigSchema.standard(),
                                    services,
                                    "com.tencent.mm",
                                    errors::add);
                    var values = new HashMap<String, Object>(ConfigSchema.standard().defaults());
                    var observed = new AtomicInteger();
                    registry.register(
                            definition("home_side_panel"),
                            ctx ->
                                    ctx.modify(
                                            visibility,
                                            call -> {
                                                if (call.receiver() instanceof View
                                                        && ((Integer) call.argument(0)) == 4)
                                                    call.argument(0, 8);
                                                return call.proceed();
                                            }));
                    registry.register(
                            definition("four_page_immersive"),
                            ctx -> {
                                ctx.modify(
                                        visibility,
                                        call -> {
                                            if (((Integer) call.argument(0)) == 0)
                                                call.argument(0, 4);
                                            return call.proceed();
                                        });
                                ctx.after(
                                        binding,
                                        call -> {
                                            observed.incrementAndGet();
                                            check(
                                                    call.result() == null,
                                                    "Observer sees native result after"
                                                        + " recycled-header removal");
                                        });
                            });
                    registry.register(
                            definition("home_extension"),
                            ctx ->
                                    ctx.modify(
                                            binding,
                                            call -> {
                                                if (call.argument(1) != null)
                                                    call.argument(1, null);
                                                return call.proceed();
                                            }));
                    registry.register(
                            definition(HomeTextColorSettings.ID),
                            ctx -> ctx.after(binding, call -> observed.incrementAndGet()));
                    String first = reverse ? "four_page_immersive" : "home_side_panel";
                    String second = reverse ? "home_side_panel" : "four_page_immersive";
                    values.put(first + ".enable", true);
                    registry.apply(values, 3180);
                    values.put(second + ".enable", true);
                    values.put("home_extension.enable", true);
                    values.put(HomeTextColorSettings.ENABLED.id(), true);
                    registry.apply(values, 3180);
                    check(
                            registry.states().values().stream().allMatch("ENABLED"::equals),
                            "Both install orders " + registry.states() + errors);
                    check(
                            nativeHooks.size() == 2,
                            "Two physical targets across five subscriptions");
                    var view = new View(new android.content.Context());
                    QuickTerminateChecks.onMain(visibility, view, 4);
                    check(view.getVisibility() == 8, "Side visibility rewrite retained");
                    var adapter = new com.tencent.mm.ui.conversation.o2();
                    QuickTerminateChecks.onMain(
                            binding,
                            adapter,
                            0,
                            view,
                            new android.widget.FrameLayout(new android.content.Context()));
                    check(
                            observed.get() == 2 && adapter.calls == 1,
                            "One native execution and both independent binding observers");
                    values.put(first + ".enable", false);
                    registry.apply(values, 3180);
                    check(
                            registry.states().get(second).equals("ENABLED"),
                            "Independent close leaves other owner active");
                    registry.close();
                    check(nativeHooks.isEmpty(), "No physical handles after close");
                    check(errors.isEmpty(), "No unexpected errors " + errors);
                }
            }
        System.out.println(
                "PASS exact home visibility/binding contracts, denied owners, both install/close"
                    + " orders, host result observation and 40 zero-residual cycles");
    }
}
