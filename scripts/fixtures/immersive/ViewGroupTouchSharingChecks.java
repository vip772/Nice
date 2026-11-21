package com.nice.mm.runtime;

import static com.nice.mm.runtime.ImmersiveRuntimeRegressionChecks.check;
import static com.nice.mm.runtime.ImmersiveRuntimeRegressionChecks.invoke;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.view.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Production touch adapter and quotas. Native interception is explicitly an API102 JVM proxy. */
public final class ViewGroupTouchSharingChecks {
  static final String DETAILS = "message_details", IMMERSIVE = "four_page_immersive";
  static final Method TARGET;

  static {
    try {
      TARGET = ViewGroup.class.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  @FunctionalInterface
  interface Work {
    void run() throws Throwable;
  }

  static void refuses(Work work) throws Throwable {
    try {
      work.run();
      throw new AssertionError("Expected capacity or target refusal");
    } catch (RejectedExecutionException expected) {
    }
  }

  static RuntimeServices.ModificationTargets targets(RuntimeServices services) throws Exception {
    return (RuntimeServices.ModificationTargets)
        field(services, RuntimeServices.class, "modifying");
  }

  static void empty(RuntimeServices services) throws Exception {
    released(services);
    check(
        targets(services).size() == 0 && targets(services).observationSize() == 0,
        "Physical touch and cross-entry reservations released");
  }

  static void orderedCallbacks() throws Throwable {
    for (boolean detailsFirst : new boolean[] {false, true})
      for (boolean detailsClosesFirst : new boolean[] {false, true})
        for (int cycle = 0; cycle < 20; cycle++) {
          var errors = new ArrayList<Throwable>();
          try (var services = new RuntimeServices(api(), errors::add)) {
            var events = new ArrayList<String>();
            var receiver = new android.widget.FrameLayout(new android.content.Context());
            var event = new MotionEvent(0, 1, 10, 10);
            FeatureInterceptor details =
                call -> {
                  check(
                      call.receiver() == receiver && call.argument(0) == event,
                      "Original touch identity");
                  events.add("details-before");
                  Object result = call.proceed();
                  events.add("details-after");
                  return result;
                };
            FeatureInterceptor immersive =
                call -> {
                  check(call.argument(0) == event, "Immersive receives original event");
                  events.add("immersive-before");
                  Object result = call.proceed();
                  events.add("immersive-after");
                  return result;
                };
            AutoCloseable a, b;
            if (detailsFirst) {
              a = services.modify(TARGET, DETAILS, details);
              b = services.exclusiveModification(TARGET, IMMERSIVE, immersive);
            } else {
              b = services.exclusiveModification(TARGET, IMMERSIVE, immersive);
              a = services.modify(TARGET, DETAILS, details);
            }
            check(
                nativeHooks.size() == 1 && targets(services).used("view_group_touch_sharing") == 1,
                "Two callers use one reserved physical touch partition");
            boolean expected = cycle % 2 == 0;
            Object result =
                invoke(
                    TARGET,
                    receiver,
                    new Object[] {event},
                    () -> {
                      events.add("host");
                      return expected;
                    });
            check(
                result.equals(expected)
                    && events.equals(
                        List.of(
                            "details-before",
                            "immersive-before",
                            "host",
                            "immersive-after",
                            "details-after")),
                "Stable order, original boolean result and one host dispatch");
            var physical = nativeHooks.get(TARGET);
            (detailsClosesFirst ? a : b).close();
            check(nativeHooks.get(TARGET) == physical, "Survivor retains native handle identity");
            events.clear();
            check(
                invoke(TARGET, receiver, new Object[] {event}, () -> false).equals(false),
                "Survivor preserves false result");
            check(events.size() == 2, "Only surviving owner executes");
            (detailsClosesFirst ? b : a).close();
            empty(services);
            check(errors.isEmpty(), "Normal dispatch has no errors");
          }
        }
    var errors = new ArrayList<Throwable>();
    try (var services = new RuntimeServices(api(), errors::add)) {
      var b = services.modify(TARGET, IMMERSIVE, FeatureInvocation::proceed);
      var a = services.modify(TARGET, DETAILS, FeatureInvocation::proceed);
      var hostFailure = new IllegalStateException("host fixture");
      try {
        invoke(
            TARGET,
            new android.widget.FrameLayout(new android.content.Context()),
            new Object[] {new MotionEvent(0, 1, 1, 1)},
            () -> {
              throw hostFailure;
            });
        throw new AssertionError("Original host exception required");
      } catch (IllegalStateException expected) {
        check(expected == hostFailure, "Host exception identity");
      }
      check(errors.isEmpty(), "Host error is not a module error");
      a.close();
      a =
          services.modify(
              TARGET,
              DETAILS,
              call -> {
                throw new IllegalArgumentException("module pre fixture");
              });
      check(
          invoke(TARGET, null, new Object[] {null}, () -> true).equals(true) && errors.size() == 1,
          "Pre callback failure falls through once");
      a.close();
      a =
          services.modify(
              TARGET,
              DETAILS,
              call -> {
                call.proceed();
                throw new IllegalArgumentException("module post fixture");
              });
      check(
          invoke(TARGET, null, new Object[] {null}, () -> false).equals(false)
              && errors.size() == 2,
          "Post callback failure preserves false result without repeating dispatch");
      a.close();
      b.close();
      empty(services);
    }
    System.out.println(
        "PASS exact touch order/event/result/host exception identity, module pre/post isolation, 80"
            + " reopen cycles and independent handle-preserving closes");
  }

  static XposedInterface controlled(
      CountDownLatch entered, CountDownLatch release, AtomicBoolean failUnhook) {
    var delegate = api();
    return (XposedInterface)
        Proxy.newProxyInstance(
            ViewGroupTouchSharingChecks.class.getClassLoader(),
            new Class<?>[] {XposedInterface.class},
            (self, operation, args) -> {
              Object builder = operation.invoke(delegate, args);
              return Proxy.newProxyInstance(
                  ViewGroupTouchSharingChecks.class.getClassLoader(),
                  new Class<?>[] {XposedInterface.HookBuilder.class},
                  (proxy, method, values) -> {
                    if (!method.getName().equals("intercept")) {
                      method.invoke(builder, values);
                      return proxy;
                    }
                    if (entered != null) {
                      entered.countDown();
                      check(release.await(3, TimeUnit.SECONDS), "Installation released");
                    }
                    Object handle = method.invoke(builder, values);
                    return Proxy.newProxyInstance(
                        ViewGroupTouchSharingChecks.class.getClassLoader(),
                        new Class<?>[] {XposedInterface.HookHandle.class},
                        (h, event, parameters) -> {
                          if (event.getName().equals("unhook")
                              && failUnhook.compareAndSet(true, false))
                            throw new IllegalStateException("unhook fixture");
                          return event.invoke(handle, parameters);
                        });
                  });
            });
  }

  static void refusalsAndFailures() throws Throwable {
    try (var services = new RuntimeServices(api(), ignored -> {})) {
      var a = services.modify(TARGET, DETAILS, FeatureInvocation::proceed);
      refuses(() -> services.modify(TARGET, DETAILS, FeatureInvocation::proceed));
      refuses(() -> services.modify(TARGET, "script_plugins", FeatureInvocation::proceed));
      refuses(
          () -> services.exclusiveModification(TARGET, "swipe_quote", FeatureInvocation::proceed));
      refuses(() -> services.observe(TARGET, "mention_extension", ignored -> {}));
      refuses(() -> services.after(TARGET, IMMERSIVE, ignored -> {}));
      refuses(() -> services.scoped(TARGET, "script_plugins"));
      a.close();
      empty(services);
      var observation = services.observe(TARGET, "mention_extension", ignored -> {});
      refuses(() -> services.modify(TARGET, DETAILS, FeatureInvocation::proceed));
      observation.close();
      empty(services);
      var handles = (ResourceBudget) field(services, RuntimeServices.class, "handles");
      var plan = new FeatureResourcePlan(FeatureDefinitions.all());
      long limit = plan.handlePartitions().get(DETAILS);
      var full = handles.reserve(DETAILS, limit);
      refuses(() -> services.modify(TARGET, DETAILS, FeatureInvocation::proceed));
      check(
          nativeHooks.isEmpty() && targets(services).size() == 0,
          "Caller quota rejects before physical install");
      full.close();
      empty(services);
      String adapter = "view_group_touch_sharing";
      full = handles.reserve(adapter, plan.handlePartitions().get(adapter));
      refuses(() -> services.modify(TARGET, DETAILS, FeatureInvocation::proceed));
      check(targets(services).size() == 0, "Adapter handle refusal rolls back physical slot");
      full.close();
      empty(services);
      attempts = 0;
      failAt = 1;
      try {
        services.modify(TARGET, DETAILS, FeatureInvocation::proceed);
        throw new AssertionError("Expected native installation failure");
      } catch (IllegalStateException expected) {
      } finally {
        failAt = -1;
      }
      empty(services);
      var recovered = services.modify(TARGET, IMMERSIVE, FeatureInvocation::proceed);
      recovered.close();
      empty(services);
    }
    try (var services =
        new RuntimeServices(controlled(null, null, new AtomicBoolean(true)), ignored -> {})) {
      var a = services.modify(TARGET, DETAILS, call -> false);
      try {
        a.close();
        throw new AssertionError("Expected unhook failure");
      } catch (IllegalStateException expected) {
      }
      check(
          nativeHooks.size() == 1
              && budget(services, RuntimeServices.class, "handles") == 2
              && targets(services).used("view_group_touch_sharing") == 1,
          "Failed cleanup retains caller plus physical handle and physical partition");
      refuses(() -> services.modify(TARGET, IMMERSIVE, FeatureInvocation::proceed));
      check(
          invoke(TARGET, null, new Object[] {null}, () -> true).equals(true),
          "Retired callback inert during quarantine");
      a.close();
      a.close();
      empty(services);
      var b = services.modify(TARGET, IMMERSIVE, FeatureInvocation::proceed);
      b.close();
      empty(services);
    }
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var result = new AtomicReference<AutoCloseable>();
    var failure = new AtomicReference<Throwable>();
    try (var services =
        new RuntimeServices(controlled(entered, release, new AtomicBoolean()), ignored -> {})) {
      var installer =
          new Thread(
              () -> {
                try {
                  result.set(services.modify(TARGET, DETAILS, FeatureInvocation::proceed));
                } catch (Throwable error) {
                  failure.set(error);
                }
              });
      installer.start();
      try {
        check(entered.await(3, TimeUnit.SECONDS), "Concurrent native installation entered");
        refuses(() -> services.modify(TARGET, IMMERSIVE, FeatureInvocation::proceed));
        check(
            targets(services).used("view_group_touch_sharing") == 1,
            "In-flight physical target reserved");
      } finally {
        release.countDown();
        installer.join(3000);
      }
      check(!installer.isAlive() && failure.get() == null, "Concurrent installation completes");
      var second = services.modify(TARGET, IMMERSIVE, FeatureInvocation::proceed);
      result.get().close();
      second.close();
      empty(services);
    }
    System.out.println(
        "PASS touch cross-entry/unknown/duplicate refusal, caller/physical quota rollback, native"
            + " install failure, concurrent install exclusion and failed-unhook quarantine/charged"
            + " retry");
  }

  public static void main(String[] args) throws Throwable {
    orderedCallbacks();
    refusalsAndFailures();
  }
}
