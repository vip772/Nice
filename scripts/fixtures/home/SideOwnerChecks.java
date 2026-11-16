package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.app.Application;
import android.os.Handler;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.runtime.features.home.HomeSidePanelFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/** Production side installer/owner; UI is absent and retained DEX lookup has explicit doubles. */
public final class SideOwnerChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream()
                .filter(d -> d.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    public static final class Chat {
        public void enter() {}

        public void exit() {}

        public void background() {}

        public int calls;

        public int value(int value) {
            calls++;
            if (value == -1) throw FAILURE;
            return value;
        }

        public static final RuntimeException FAILURE = new IllegalStateException("host fixture");
    }

    static final class Session implements AutoCloseable {
        final String id;
        FeatureContext context;
        Object owner;
        final Application app = new Application();
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry registry =
                new FeatureRegistry(
                        ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());

        Session(String id) throws Exception {
            this.id = id;
            var capabilities =
                    (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
            capabilities.register(
                    HostDomains.DIRECTORY,
                    () -> HostDirectory.class.getDeclaredConstructor().newInstance());
            capabilities.register(
                    HostDomains.DEX,
                    () ->
                            new DexLocator(
                                    new HostIdentity(
                                            "com.tencent.mm",
                                            "com.tencent.mm",
                                            3180,
                                            1,
                                            getClass().getClassLoader(),
                                            List.of(new HostIdentity.Source("fixture.dex", 1, 1))),
                                    source ->
                                            new DexLocator.Backend() {
                                                public List<String> methods(DexQuery query) {
                                                    if (query.id().equals("immersive.chat.background"))
                                                        return List.of("Lcom/tencent/mm/ui/chatting/component/v2;->y0()V");
                                                    if (query.id().equals("side.chat.enter"))
                                                        return List.of("Lcom/tencent/mm/ui/chatting/ChattingUIFragment;->a1()V");
                                                    if (query.id().equals("side.chat.exit"))
                                                        return List.of("Lcom/tencent/mm/ui/chatting/ChattingUIFragment;->c1()V");
                                                    return List.of(
                                                            "Lcom/nice/mm/runtime/SideOwnerChecks$Chat;->"
                                                                    + (query.id().contains("enter")
                                                                            ? "enter"
                                                                            : query.id()
                                                                                            .contains(
                                                                                                    "exit")
                                                                                    ? "exit"
                                                                                    : "background")
                                                                    + "()V");
                                                }

                                                public void close() {}
                                            },
                                    () -> {},
                                    16));
            registry.register(
                    definition(id),
                    ctx -> {
                        context = ctx;
                        if (id.equals("home_side_panel")) HomeSidePanelFeature.install(ctx, app);
                        else com.nice.mm.runtime.features.home.ImmersiveFeature.install(ctx, app);
                        owner =
                                field(
                                        null,
                                        Class.forName(
                                                "com.nice.mm.runtime.host."
                                                        + (id.equals("home_side_panel")
                                                                ? "sidepanel.PanelServices"
                                                                : "immersive.ImmersiveServices")),
                                        "active");
                    });
        }

        void enable(boolean enabled) throws Exception {
            values.put(id + ".enable", enabled);
            for (int i = 0; i < 200; i++) {
                registry.apply(values, 3180);
                if (id.equals("four_page_immersive"))
                    com.nice.mm.runtime.host.immersive.ImmersiveServices.configure(values);
                Handler.drain();
                String state = registry.states().get(id);
                if (state.equals(enabled ? "ENABLED" : "DISABLED")) return;
                if (enabled && state.equals("FAILED")) throw new AssertionError(errors.toString());
                Thread.sleep(2);
            }
            throw new AssertionError(registry.states() + " " + errors);
        }

        public void close() throws Exception {
            failAt = -1;
            for (int i = 0; i < 200; i++) {
                registry.close();
                Handler.drain();
                if (registry.states().values().stream().allMatch("DISABLED"::equals)) break;
                Thread.sleep(2);
            }
            check(
                    registry.states().values().stream().allMatch("DISABLED"::equals),
                    "Side cleanup complete " + errors);
            services.close();
            released(services);
            check(
                    nativeHooks.isEmpty() && app.callbacks() == 0,
                    "No side Hook or platform callback remains");
        }
    }

    public static void run() throws Exception {
        for (int cycle = 0; cycle < 20; cycle++)
            try (var session = new Session("home_side_panel")) {
                session.enable(false);
                session.enable(true);
                check(
                        nativeHooks.size() == 8,
                        "One modify and seven lifecycle/fragment observations " + nativeHooks);
                session.enable(false);
                check(nativeHooks.isEmpty(), "Production side closes all targets");
            }
        for (int cycle = 0; cycle < 20; cycle++)
            try (var session = new Session("four_page_immersive")) {
                session.enable(false);
                session.enable(true);
                check(
                        nativeHooks.size() == 2,
                        "Two shared fragment observations with no selected image");
                session.enable(false);
                check(nativeHooks.isEmpty(), "Immersive owner closes independently");
            }
        HomeSideRepairChecks.run();
        System.out.println(
                "PASS actual side installer/owner: default off, native visibility + seven"
                    + " observations, asynchronous empty media prepare, 20 full reopen cycles and"
                    + " no residual resources; no UI rendering asserted");
    }
}
