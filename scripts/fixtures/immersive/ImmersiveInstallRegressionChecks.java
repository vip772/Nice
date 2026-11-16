package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.*;
import java.util.*;

/**
 * Real installer/quotas and cleanup; retained native signatures with explicit JVM method bodies.
 */
public final class ImmersiveInstallRegressionChecks {
  private static final String ID = "four_page_immersive";

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }

  private static SideOwnerChecks.Session configured() throws Exception {
    var session = new SideOwnerChecks.Session(ID);
    for (String slot : List.of("wechat", "contacts", "discover", "me", "chat"))
      session.values.put(ID + "." + slot, "nice-media:" + "a".repeat(64) + ".png");
    return session;
  }

  private static void apply(SideOwnerChecks.Session session, boolean enabled) throws Exception {
    session.values.put(ID + ".enable", enabled);
    session.registry.apply(session.values, 3180);
    android.os.Handler.drain();
  }

  private static FeatureDefinition definition(String id) {
    return FeatureDefinitions.all().stream()
        .filter(d -> d.id().equals(id))
        .findFirst()
        .orElseThrow();
  }

  private static void oldQuota() throws Exception {
    try (var session = configured()) {
      var partitions =
          new HashMap<>(
              new FeatureResourcePlan(FeatureDefinitions.all())
                  .partitions(FeatureBudget::afterTargets));
      partitions.put(ID, 64L);
      Field quota = RuntimeServices.class.getDeclaredField("afterSubscriptions");
      quota.setAccessible(true);
      quota.set(session.services, new ResourceBudget(partitions));
      apply(session, true);
      check("FAILED".equals(session.registry.states().get(ID)), "Old 64 quota must fail");
      check(
          session.errors.stream()
              .anyMatch(e -> e instanceof java.util.concurrent.RejectedExecutionException),
          "Original quota failure must survive rollback: " + session.errors);
      check(
          session.errors.stream()
              .noneMatch(e -> "Background installation aborted".equals(e.getMessage())),
          "Quota rejection must not be replaced by generic alive() error");
    }
    System.out.println(
        "PASS old 64-observer partition fails actual production install; original quota exception"
            + " survives and all resources release");
  }

  private static void completeInstall() throws Exception {
    long maximum = 0;
    for (int iteration = 0; iteration < 20; iteration++) {
      try (var session = configured()) {
        session.enable(true);
        check(
            !Boolean.TRUE.equals(session.values.get("home_side_panel.enable")), "Side switch off");
        long used = budget(session.services, RuntimeServices.class, "afterSubscriptions");
        check(used > 64 && used <= 96, "Full native install quota: " + used);
        maximum = Math.max(maximum, used);
        Object hooks = field(session.owner, session.owner.getClass(), "hooks");
        @SuppressWarnings("unchecked")
        Map<Executable, ?> targets = (Map<Executable, ?>) field(hooks, hooks.getClass(), "targets");
        check(
            targets.keySet().stream()
                .anyMatch(
                    m ->
                        m instanceof Constructor<?>
                            && m.getDeclaringClass()
                                .getName()
                                .equals("com.tencent.mm.plugin.taskbar.ui.b0")),
            "Real taskbar constructor cannot disappear from fixture");
        check(
            targets.keySet().stream()
                .anyMatch(
                    m ->
                        m.getName().equals("getLayoutView")
                            && m.getDeclaringClass().getName().contains("address")),
            "Native contacts root entry");
        session.enable(false);
        check(nativeHooks.isEmpty(), "All native targets released");
        check(session.errors.isEmpty(), "Unexpected installation errors: " + session.errors);
      }
    }
    System.out.println(
        "PASS complete native-declaration install independently with side disabled: 20 cycles, "
            + maximum
            + "/96 success observers, zero residual handles/listeners");
  }

  private static void sharedOwners() throws Exception {
    Method visibility = android.view.View.class.getDeclaredMethod("setVisibility", int.class);
    Method binding =
        Class.forName("jo5.y0")
            .getDeclaredMethod(
                "getView", int.class, android.view.View.class, android.view.ViewGroup.class);
    for (boolean companionFirst : new boolean[] {true, false})
      for (boolean companionCloseFirst : new boolean[] {true, false})
        for (int iteration = 0; iteration < 20; iteration++) {
          try (var session = configured()) {
            FeatureController side =
                new FeatureController("home_side_panel", 32, session.errors::add);
            FeatureController home =
                new FeatureController("home_extension", 24, session.errors::add);
            try {
              Runnable companions =
                  () -> {
                    check(
                        side.enable(
                            s -> {
                              var context =
                                  context(
                                      definition("home_side_panel"),
                                      session.values,
                                      s,
                                      session.services,
                                      session.errors);
                              context.modify(visibility, call -> call.proceed());
                            }),
                        "Side target acquisition");
                    check(
                        home.enable(
                            s -> {
                              var context =
                                  context(
                                      definition("home_extension"),
                                      session.values,
                                      s,
                                      session.services,
                                      session.errors);
                              context.modify(binding, call -> call.proceed());
                            }),
                        "Header target acquisition");
                  };
              if (companionFirst) companions.run();
              session.enable(true);
              // Native row binding is dynamic, so exercise the actual adapter after install.
              Object hooks = field(session.owner, session.owner.getClass(), "hooks");
              Method after =
                  hooks
                      .getClass()
                      .getDeclaredMethod(
                          "after", Member.class, kotlin.jvm.functions.Function1.class);
              after.setAccessible(true);
              AutoCloseable row =
                  (AutoCloseable)
                      after.invoke(
                          hooks,
                          binding,
                          (kotlin.jvm.functions.Function1<Object, kotlin.Unit>)
                              call -> kotlin.Unit.INSTANCE);
              if (!companionFirst) companions.run();
              check(
                  nativeHooks.containsKey(visibility) && nativeHooks.containsKey(binding),
                  "Shared targets retained");
              if (companionCloseFirst) {
                side.close();
                home.close();
              } else {
                row.close();
                session.enable(false);
              }
              if (companionCloseFirst) {
                row.close();
                session.enable(false);
              } else {
                side.close();
                home.close();
              }
              check(
                  nativeHooks.isEmpty() && session.errors.isEmpty(),
                  "Independent close order " + session.errors);
            } finally {
              side.close();
              home.close();
            }
          }
        }
    System.out.println(
        "PASS complete immersive install with exact side/header targets: both enable/close orders,"
            + " 80 cycles and no cross-owner cleanup");
  }

  private static void nativeFailure() throws Exception {
    try (var session = configured()) {
      failTarget = Class.forName("com.tencent.mm.ui.LauncherUI").getDeclaredMethod("onResume");
      apply(session, true);
      check(
          "FAILED".equals(session.registry.states().get(ID)),
          "Native refusal must fail generation");
      check(
          session.errors.stream()
              .anyMatch(e -> "Installation failure fixture".equals(e.getMessage())),
          "Original native failure retained");
      failTarget = null;
      session.errors.clear();
      session.enable(true);
      session.enable(false);
      check(session.errors.isEmpty(), "Recovery without toggle");
    } finally {
      failTarget = null;
    }
    System.out.println(
        "PASS exact native install refusal, original exception/rollback and same-configuration"
            + " recovery");
  }

  private static void dynamicFailure() throws Exception {
    try (var session = configured()) {
      session.enable(true);
      Object runtime = field(session.owner, session.owner.getClass(), "runtime");
      Method hook =
          runtime
              .getClass()
              .getDeclaredMethod(
                  "hookOnce",
                  String.class,
                  Member.class,
                  kotlin.jvm.functions.Function1.class,
                  kotlin.jvm.functions.Function1.class);
      hook.setAccessible(true);
      Method target = SideOwnerChecks.Chat.class.getDeclaredMethod("value", int.class);
      failTarget = target;
      Object result =
          hook.invoke(
              runtime,
              "regression-dynamic",
              target,
              null,
              (kotlin.jvm.functions.Function1<Object, kotlin.Unit>) call -> kotlin.Unit.INSTANCE);
      check(
          Boolean.FALSE.equals(result), "Dynamic binding refuses without throwing on UI callback");
      check(!session.context.isActive(), "Failed dynamic generation invalidated");
      android.os.Handler.drain();
      check(
          session.errors.stream()
              .anyMatch(e -> "Installation failure fixture".equals(e.getMessage())),
          "Dynamic original exception reported before invalidation");
      failTarget = null;
      session.errors.clear();
      session.enable(true);
      session.enable(false);
      check(session.errors.isEmpty(), "Dynamic failure recovers without changing configuration");
    } finally {
      failTarget = null;
    }
    System.out.println(
        "PASS dynamic list-hook failure: no UI-thread throw, original error reported, generation"
            + " cleanup and same-setting recovery");
  }

  private static FeatureContext context(
      FeatureDefinition definition,
      Map<String, Object> values,
      FeatureController.Session session,
      RuntimeServices services,
      List<Throwable> errors)
      throws Exception {
    var constructor = FeatureContext.class.getDeclaredConstructors()[0];
    constructor.setAccessible(true);
    return (FeatureContext)
        constructor.newInstance(
            definition,
            values,
            session,
            services,
            (java.util.function.Consumer<Throwable>) errors::add);
  }

  public static void main(String[] args) throws Exception {
    oldQuota();
    completeInstall();
    sharedOwners();
    nativeFailure();
    dynamicFailure();
    System.out.println(
        "Boundary: native signatures and real resource logic verified; ART interception, image"
            + " pixels and performance need device acceptance");
  }
}
