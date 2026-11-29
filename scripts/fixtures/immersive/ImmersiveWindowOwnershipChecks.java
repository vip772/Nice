package com.nice.mm.runtime;

import static com.nice.mm.runtime.ImmersiveRuntimeRegressionChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.field;

import android.app.Activity;
import android.os.Looper;
import java.lang.reflect.*;

/** Production handoff reentry, not an ART reconstruction of the user's crash sequence. */
public final class ImmersiveWindowOwnershipChecks {
  public static void run() throws Exception {
    tags();
    frameFailure();
    deferredCleanupFailure();
    try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
      session.enable(true);
      awaitWorker(session.owner);
      Object runtime = field(session.owner, session.owner.getClass(), "runtime");
      Activity activity = new com.tencent.mm.ui.LauncherUI();
      Class<?> handoff = Class.forName("com.nice.mm.runtime.host.monet.MonetSurfaceHandoff");
      Class<?> ownerType = Class.forName(handoff.getName() + "$Owner");
      Method bind = handoff.getDeclaredMethod("bind", android.view.View.class, ownerType);
      bind.setAccessible(true);
      Object[] reentered = {null};
      int[] releases = {0};
      Object owner =
          Proxy.newProxyInstance(
              ownerType.getClassLoader(),
              new Class<?>[] {ownerType},
              (proxy, method, args) -> {
                if (method.getName().equals("releaseBars") && releases[0]++ == 0) {
                  activity.getWindow().setNavigationBarColor(0xff0a0b0c);
                  reentered[0] = call(runtime, "ensureState", activity);
                  call(runtime, "applySystemBars", reentered[0]);
                }
                return null;
              });
      Object[] state = {null};
      Object header = new Object();
      Throwable[] failure = {null};
      Looper.onMain(
          () -> {
            try {
              activity.getWindow().setNavigationBarColor(0xffaabbcc);
              activity.getWindow().setStatusBarColor(0xff123456);
              com.nice.mm.runtime.host.WindowStatusBarHandoff.claim(activity.getWindow(), header);
              bind.invoke(null, activity.getWindow().getDecorView(), owner);
              state[0] = call(runtime, "ensureState", activity);
              // Exercise the real external callback while the bar apply is in progress.
              call(runtime, "applySystemBars", state[0]);
              check(
                  reentered[0] == state[0],
                  "External bar restoration must see the already published HostState");
              check(releases[0] == 1, "Reentry does not recursively restore external bars");
              for (int i = 0; i < 40; i++) {
                check(
                    call(runtime, "ensureState", activity) == state[0],
                    "Stable state identity across settings/return-style applies");
                call(runtime, "applySystemBars", state[0]);
              }
              call(runtime, "clearActivity", activity);
              check(
                  activity.getWindow().getNavigationBarColor() == 0xff0a0b0c,
                  "Navigation baseline captured after Monet handoff, not from its tint or our"
                      + " transparent write");
              check(
                  activity.getWindow().getStatusBarColor() == 0,
                  "Floating owner survives immersive cleanup");
              com.nice.mm.runtime.host.WindowStatusBarHandoff.release(activity.getWindow(), header);
              check(
                  activity.getWindow().getStatusBarColor() == 0xff123456,
                  "Last floating owner restores native baseline");
              check(
                  activity.getWindow().getDecorView().getTag(0x7e0f4e46) == null,
                  "Final restoration releases the only immersive status claim");
              check(
                  activity.getWindow().getDecorView().getTag(0x7e0f4e31) == null,
                  "Restored state anchor is removed only after cleanup");
            } catch (Throwable error) {
              failure[0] = error;
            }
          });
      if (failure[0] != null) throw new AssertionError("Window handoff reentry", failure[0]);
      check(session.errors.isEmpty(), "No production ownership errors: " + session.errors);
    }
    System.out.println(
        "PASS real HostState published before external bar restore; reentry preserves owner"
            + " identity, 40 applies and final zero status claims (JVM callback bodies, not device"
            + " crash-sequence proof)");
  }

  static int tag(String type, String name) throws Exception {
    Field field = Class.forName("com.nice.mm.runtime.host." + type).getDeclaredField(name);
    field.setAccessible(true);
    return field.getInt(null);
  }

  static void tags() throws Exception {
    int surface = tag("monet.MonetSurfaceHandoff", "TAG");
    int adapter = tag("monet.MonetServices", "TAG_ADAPTER_PARENT");
    int layout = tag("WindowLayoutHandoff", "TAG");
    int foreground = tag("monet.MonetUiTheme", "PROTECTED_FOREGROUND");
    var unique = new java.util.HashSet<Integer>();
    for (int key :
        new int[] {
          surface,
          adapter,
          layout,
          foreground,
          tag("monet.MonetServices", "TAG"),
          tag("WindowStatusBarHandoff", "TAG"),
          0x7e0f4e31,
          0x7e0f4e45
        }) check(unique.add(key), "Shared view tags must be distinct: " + Integer.toHexString(key));
    Activity activity = new com.tencent.mm.ui.LauncherUI();
    var decor = activity.getWindow().getDecorView();
    Object parentOwner = new Object(), layoutOwner = new Object();
    var parent = new java.lang.ref.WeakReference<>(parentOwner);
    decor.setTag(adapter, parent);
    Looper.onMain(
        () -> {
          com.nice.mm.runtime.host.WindowLayoutHandoff.claim(decor, layoutOwner, 0x500);
          Object layoutState = decor.getTag(layout);
          com.nice.mm.runtime.host.monet.MonetUiTheme.protectForeground(decor, true);
          check(decor.getTag(layout) == layoutState, "Foreground opt-out preserves layout owner");
          check(
              com.nice.mm.runtime.host.monet.MonetUiTheme.isForegroundProtected(decor),
              "Foreground opt-out remains visible");
          com.nice.mm.runtime.host.monet.MonetUiTheme.protectForeground(decor, false);
          com.nice.mm.runtime.host.WindowLayoutHandoff.release(decor, layoutOwner);
          check(
              decor.getTag(layout) == null && decor.getTag(adapter) == parent,
              "Layout cleanup preserves the adapter-parent index");
        });
    System.out.println(
        "PASS distinct production Monet surface/adapter/foreground/layout/status tags and"
            + " independent foreground/layout restoration");
  }

  static void frameFailure() throws Exception {
    try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
      session.values.put("four_page_immersive.wechat", image(91));
      session.enable(true);
      awaitWorker(session.owner);
      var activity = new com.tencent.mm.ui.LauncherUI();
      activity.application = session.app;
      activity.window.decor.setId(android.R.id.content);
      Object first = new Object(), second = new Object();
      Looper.onMain(
          () -> {
            activity.getWindow().setStatusBarColor(0xff123456);
            com.nice.mm.runtime.host.WindowStatusBarHandoff.claim(activity.getWindow(), first);
            com.nice.mm.runtime.host.WindowStatusBarHandoff.claim(activity.getWindow(), second);
            session.app.lifecycle.forEach(l -> l.onActivityResumed(activity));
          });
      android.os.Handler.drain();
      check(
          !session.context.isActive(), "Rejected renderer is invalidated, not silently continued");
      check(
          session.errors.stream()
              .anyMatch(
                  e ->
                      e instanceof IllegalStateException
                          && "Status bar owner capacity".equals(e.getMessage())),
          "Original posted-frame failure reported: " + session.errors);
      check(
          activity.window.decor.getTag(0x7e0f4e31) == null,
          "Partial renderer state restored on frame failure");
      Looper.onMain(
          () -> {
            check(
                activity.getWindow().getStatusBarColor() == 0,
                "Other owners survive renderer rollback");
            com.nice.mm.runtime.host.WindowStatusBarHandoff.release(activity.getWindow(), first);
            com.nice.mm.runtime.host.WindowStatusBarHandoff.release(activity.getWindow(), second);
            check(
                activity.getWindow().getStatusBarColor() == 0xff123456,
                "Other owners restore native baseline");
          });
    }
    System.out.println(
        "PASS actual posted-frame capacity rejection reports/invalidates/rolls back without"
            + " escaping to host; other owners survive (JVM, not ART/pixels)");
  }

  static void deferredCleanupFailure() throws Exception {
    try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
      session.enable(true);
      awaitWorker(session.owner);
      Object runtime = field(session.owner, session.owner.getClass(), "runtime");
      var activity = new com.tencent.mm.ui.LauncherUI();
      var handoff = Class.forName("com.nice.mm.runtime.host.monet.MonetSurfaceHandoff");
      var ownerType = Class.forName(handoff.getName() + "$Owner");
      var bind = handoff.getDeclaredMethod("bind", android.view.View.class, ownerType);
      bind.setAccessible(true);
      boolean[] fail = {true};
      var original = new IllegalStateException("fixture resume color failure");
      Object monet =
          Proxy.newProxyInstance(
              ownerType.getClassLoader(),
              new Class<?>[] {ownerType},
              (proxy, method, args) -> {
                if (method.getName().equals("refresh") && fail[0]) throw original;
                return null;
              });
      Throwable[] error = {null};
      Looper.onMain(
          () -> {
            try {
              bind.invoke(null, activity.getWindow().getDecorView(), monet);
              Object state = call(runtime, "ensureState", activity);
              call(runtime, "applySystemBars", state);
            } catch (Throwable failure) {
              error[0] = failure;
            }
          });
      if (error[0] != null) throw new AssertionError(error[0]);
      AutoCloseable owner = (AutoCloseable) session.owner;
      Thread worker =
          new Thread(
              () -> {
                try {
                  owner.close();
                } catch (Throwable failure) {
                  error[0] = failure;
                }
              });
      worker.start();
      worker.join();
      check(error[0] == null, "First worker close queues cleanup without waiting for main");
      android.os.Handler.drain(); // Real restore failure must not escape Android's event loop.
      check(
          !(boolean) call(owner, "cleanupComplete"),
          "Failed async cleanup remains owned and charged");
      check(
          activity.getWindow().getDecorView().getTag(0x7e0f4e31) != null,
          "Failed restoration keeps its state anchor for retry");
      check(
          field(owner, owner.getClass(), "cleanupFailure") == original,
          "Async cleanup retains the original cause, not a synthetic success");
      Thread retry =
          new Thread(
              () -> {
                try {
                  owner.close();
                } catch (Throwable failure) {
                  error[0] = failure;
                }
              });
      retry.start();
      retry.join();
      check(
          error[0] == original,
          "Explicit worker retry propagates original error to the resource owner");
      android.os.Handler.drain();
      error[0] = null;
      fail[0] = false;
      Looper.onMain(
          () -> {
            try {
              owner.close();
            } catch (Throwable failure) {
              error[0] = failure;
            }
          });
      check(error[0] == null, "Explicit main retry restores after the fault is removed");
      check(
          (boolean) call(owner, "cleanupComplete"),
          "Successful explicit retry releases retained owner");
      check(
          activity.getWindow().getDecorView().getTag(0x7e0f4e31) == null,
          "Retried cleanup releases final renderer anchor");
    }
    System.out.println(
        "PASS worker-to-main cleanup failure never escapes Handler; original"
            + " cause/state/reservation retained until explicit successful retry (JVM)");
  }
}
