package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.app.*;
import android.os.Handler;
import com.nice.mm.core.feature.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Production owners, preferences, renderer and shared Hook managers with explicit JVM platform
 * bodies.
 */
public final class ImmersiveRuntimeRegressionChecks {
  static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }

  static Object call(Object owner, String prefix, Object... args) throws Exception {
    Method method =
        Arrays.stream(owner.getClass().getDeclaredMethods())
            .filter(
                m ->
                    (m.getName().equals(prefix) || m.getName().startsWith(prefix + "$"))
                        && m.getParameterCount() == args.length)
            .findFirst()
            .orElseThrow();
    method.setAccessible(true);
    try {
      return method.invoke(owner, args);
    } catch (InvocationTargetException e) {
      if (e.getCause() instanceof Exception x) throw x;
      throw new AssertionError(e.getCause());
    }
  }

  static void awaitWorker(Object owner) throws Exception {
    Object worker = call(owner, "getWorker");
    Object tasks = field(worker, worker.getClass(), "tasks");
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
    int idle = 0;
    while (idle < 3 && System.nanoTime() < end) {
      Handler.drain();
      if ((int) call(tasks, "size") == 0) idle++;
      else idle = 0;
      Thread.sleep(2);
    }
    check(idle == 3, "Feature worker and main refresh callbacks drain");
  }

  static void apply(SideOwnerChecks.Session s, boolean on) throws Exception {
    s.values.put("four_page_immersive.enable", on);
    s.registry.apply(s.values, 3180);
    com.nice.mm.runtime.host.immersive.ImmersiveServices.configure(s.values);
    Handler.drain();
    for (int i = 0;
        i < 100
            && !s.registry.states().get("four_page_immersive").equals(on ? "ENABLED" : "DISABLED");
        i++) {
      Thread.sleep(2);
      s.registry.apply(s.values, 3180);
      Handler.drain();
    }
    check(
        s.registry.states().get("four_page_immersive").equals(on ? "ENABLED" : "DISABLED"),
        "Feature reaches desired state: " + s.errors);
  }

  static void configuration() throws Exception {
    try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
      s.enable(true);
      Object owner = s.owner;
      Object runtime = field(owner, owner.getClass(), "runtime");
      Object prefs = call(owner, "getPreferences");
      int initial = (int) call(prefs, "getInt", "revision", -1);
      awaitWorker(owner);
      for (int i = 0; i < 40; i++) {
        s.values.put(
            "four_page_immersive.wechat", "nice-media:" + String.format("%064x", i + 1) + ".png");
        apply(s, true);
        check(
            s.owner == owner && field(owner, owner.getClass(), "runtime") == runtime,
            "Image replacement must not reinstall or clear page owner");
        check(
            call(prefs, "getString", "wechat", "")
                .equals(s.values.get("four_page_immersive.wechat")),
            "Current immutable snapshot published");
        check(
            (int) call(prefs, "getInt", "revision", -1) == initial + i + 1,
            "Monotonic revision, not hash collision");
      }
      int revision = (int) call(prefs, "getInt", "revision", -1);
      for (int i = 0; i < 20; i++) apply(s, true);
      check(
          (int) call(prefs, "getInt", "revision", -1) == revision,
          "Identical configuration produces no reload notifications");
      awaitWorker(owner);
      apply(s, false);
      check(nativeHooks.isEmpty(), "Image change cleanup has no hooks");
      check(s.errors.isEmpty(), "No configuration lifecycle errors: " + s.errors);
    }
    System.out.println(
        "PASS 40 production live image configuration changes retain same owner/renderer; monotonic"
            + " revision, 20 no-op snapshots and zero residual resources");
  }

  static void lifecycle() throws Exception {
    try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
      s.enable(true);
      awaitWorker(s.owner);
      Object runtime = field(s.owner, s.owner.getClass(), "runtime");
      var launcher = new com.tencent.mm.ui.LauncherUI();
      launcher.application = s.app;
      check(s.app.lifecycle.size() == 1, "One activity callback");
      android.os.Looper.onMain(() -> s.app.lifecycle.forEach(l -> l.onActivityResumed(launcher)));
      @SuppressWarnings("unchecked")
      Map<Activity, ?> observed =
          (Map<Activity, ?>) field(runtime, runtime.getClass(), "observedActivities");
      check(
          observed.containsKey(launcher),
          "Cold resume is forwarded immediately even before page hooks/image selection");
      android.os.Looper.onMain(() -> s.app.lifecycle.forEach(l -> l.onActivityDestroyed(launcher)));
      check(!observed.containsKey(launcher), "Actual lifecycle destroy releases runtime index");
      Handler.drain();
      s.enable(false);
      check(s.errors.isEmpty(), "Lifecycle errors: " + s.errors);
    }
    System.out.println(
        "PASS actual Application resume/destroy forwards to renderer, independently of cold"
            + " singleton timing");
  }

  static void sharedHooks() throws Exception {
    Method[] targets = {
      Class.forName("com.tencent.mm.ui.chatting.ChattingUIFragment").getMethod("a1"),
      Class.forName("com.tencent.mm.ui.chatting.ChattingUIFragment").getMethod("c1"),
      Class.forName("com.tencent.mm.pluginsdk.ui.chat.ChatFooter").getMethod("onAttachedToWindow"),
      Class.forName("com.tencent.mm.pluginsdk.ui.chat.ChatFooter").getMethod("onDetachedFromWindow")
    };
    for (boolean swipeFirst : new boolean[] {true, false})
      for (boolean closeSwipeFirst : new boolean[] {true, false})
        for (int round = 0; round < 20; round++)
          try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
            FeatureDefinition def =
                FeatureDefinitions.all().stream()
                    .filter(d -> d.id().equals("swipe_quote"))
                    .findFirst()
                    .orElseThrow();
            FeatureController swipe = new FeatureController("swipe_quote", 24, s.errors::add);
            List<Throwable> errors = s.errors;
            Runnable enable =
                () ->
                    check(
                        swipe.enable(
                            session -> {
                              Constructor<?> constructor =
                                  FeatureContext.class.getDeclaredConstructors()[0];
                              constructor.setAccessible(true);
                              FeatureContext c =
                                  (FeatureContext)
                                      constructor.newInstance(
                                          def,
                                          s.values,
                                          session,
                                          s.services,
                                          (java.util.function.Consumer<Throwable>) errors::add);
                              for (Method target : targets) c.after(target, call -> {});
                            }),
                        "Swipe success observations coexist");
            try {
              if (swipeFirst) enable.run();
              s.values.put("four_page_immersive.wechat", "nice-media:" + "a".repeat(64) + ".png");
              s.enable(true);
              awaitWorker(s.owner);
              if (!swipeFirst) enable.run();
              for (Method t : targets)
                check(nativeHooks.containsKey(t), "Exact shared target retained: " + t);
              if (closeSwipeFirst) swipe.close();
              else s.enable(false);
              if (closeSwipeFirst) s.enable(false);
              else swipe.close();
              check(
                  nativeHooks.isEmpty() && s.errors.isEmpty(),
                  "Shared close sequence independent: " + s.errors);
            } finally {
              swipe.close();
            }
          }
    System.out.println(
        "PASS exact native chat/footer observers share with full immersive installer: both"
            + " enable/close orders, 80 cycles, no conflict or owner cleanup interference");
  }

  static void executorCancellation() throws Exception {
    try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
      s.enable(true);
      awaitWorker(s.owner);
      Object worker = call(s.owner, "getWorker");
      CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
      Runnable blocking =
          () -> {
            entered.countDown();
            try {
              release.await();
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          };
      call(worker, "execute", blocking);
      check(entered.await(3, TimeUnit.SECONDS), "Worker starts");
      for (int i = 0; i < 40; i++) {
        FutureTask<Void> pending = new FutureTask<>(() -> {}, null);
        call(worker, "execute", pending);
        call(worker, "remove", pending);
      }
      Object tasks = field(worker, worker.getClass(), "tasks");
      check(
          (int) call(tasks, "size") == 1,
          "Cancelled source tasks also release managed queue envelopes");
      release.countDown();
      awaitWorker(s.owner);
      s.enable(false);
      check(s.errors.isEmpty(), "No saturation during 40 canceled image tasks: " + s.errors);
    }
    System.out.println(
        "PASS 40 queued image cancellations retain only running work and cannot exhaust task"
            + " capacity");
  }

  static Object runtime(SideOwnerChecks.Session s) throws Exception {
    return field(s.owner, s.owner.getClass(), "runtime");
  }

  static String image(int value) throws Exception {
    String ref = "nice-media:" + String.format("%064x", value) + ".png";
    var png = new java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) png.setRGB(x, y, 0xff000000 | value);
    var bytes = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(png, "png", bytes);
    android.content.ContentResolver.images.put(
        com.nice.mm.runtime.config.PaymentMediaStore.uriForReference(ref).toString(),
        bytes.toByteArray());
    return ref;
  }

  static int shown(com.tencent.mm.ui.LauncherUI activity) throws Exception {
    Object drawable = activity.window.decor.getBackground();
    if (drawable == null
        || !drawable.getClass().getSimpleName().equals("ScreenAlignedBitmapDrawable")) return -1;
    var bitmap =
        (android.graphics.Bitmap)
            ((java.lang.ref.WeakReference<?>) field(drawable, drawable.getClass(), "bitmapRef"))
                .get();
    check(bitmap != null && !bitmap.isRecycled(), "Shown background retains live bitmap");
    return bitmap.color & 0xffffff;
  }

  static void renderFlow() throws Exception {
    try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
      var launcher = new com.tencent.mm.ui.LauncherUI();
      launcher.application = s.app;
      launcher.window.decor.setId(android.R.id.content);
      com.tencent.mm.ui.LauncherUI.instance = launcher;
      s.values.put("four_page_immersive.wechat", image(1));
      s.enable(true);
      awaitWorker(s.owner);
      check(
          shown(launcher) == 1,
          "Already-resumed cold launcher bootstraps without a later native event");
      Object original = s.owner;
      for (int i = 2; i <= 21; i++) {
        s.values.put("four_page_immersive.wechat", image(i));
        apply(s, true);
        awaitWorker(s.owner);
        check(
            s.owner == original && shown(launcher) == i,
            "Real PNG replacement applied in place: " + i);
      }
      // Hold an obsolete read while publishing the next configuration.
      android.content.ContentResolver.entered = new CountDownLatch(1);
      android.content.ContentResolver.release = new CountDownLatch(1);
      s.values.put("four_page_immersive.wechat", image(30));
      apply(s, true);
      check(
          android.content.ContentResolver.entered == null
              || android.content.ContentResolver.entered.await(3, TimeUnit.SECONDS),
          "Old image read starts");
      s.values.put("four_page_immersive.wechat", image(31));
      apply(s, true);
      check(shown(launcher) == 21, "Old visible image retained until replacement is ready");
      android.content.ContentResolver.release.countDown();
      awaitWorker(s.owner);
      android.content.ContentResolver.release = null;
      android.content.ContentResolver.entered = null;
      check(shown(launcher) == 31, "Late previous image cannot overwrite latest selection");
      s.values.put("four_page_immersive.contacts", image(41));
      apply(s, true);
      awaitWorker(s.owner);
      android.content.ContentResolver.entered = new CountDownLatch(1);
      android.content.ContentResolver.release = new CountDownLatch(1);
      s.values.put("four_page_immersive.wechat", image(42));
      apply(s, true);
      var entered = android.content.ContentResolver.entered;
      if (entered != null) check(entered.await(3, TimeUnit.SECONDS), "Page load starts");
      launcher.tab = 1; // No extra native page event: completed stale-slot load must reschedule.
      android.content.ContentResolver.release.countDown();
      awaitWorker(s.owner);
      android.content.ContentResolver.release = null;
      android.content.ContentResolver.entered = null;
      check(
          shown(launcher) == 41,
          "Tab changed during decode refreshes new slot instead of going blank");
      for (int i = 0; i < 20; i++) {
        launcher.tab = i % 2;
        android.os.Looper.onMain(() -> s.app.lifecycle.forEach(l -> l.onActivityResumed(launcher)));
        awaitWorker(s.owner);
        check(
            shown(launcher) == (launcher.tab == 0 ? 42 : 41),
            "Repeated page return keeps selected background");
      }
      s.values.put("four_page_immersive.discover", image(51));
      s.values.put("four_page_immersive.me", image(61));
      apply(s, true);
      awaitWorker(s.owner);
      for (int tab = 0; tab < 4; tab++) {
        launcher.tab = tab;
        android.os.Looper.onMain(() -> s.app.lifecycle.forEach(l -> l.onActivityResumed(launcher)));
        awaitWorker(s.owner);
        check(
            shown(launcher) == new int[] {42, 41, 51, 61}[tab],
            "All four launcher pages show selected image");
      }
      s.values.put("four_page_immersive.me_opacity", "0.5");
      apply(s, true);
      awaitWorker(s.owner);
      Object visible = launcher.window.decor.getBackground();
      var paint = (android.graphics.Paint) field(visible, visible.getClass(), "paint");
      check(paint.getAlpha() == 127, "Opacity refresh reuses bitmap with latest setting");
      s.values.put("four_page_immersive.me", "");
      apply(s, true);
      awaitWorker(s.owner);
      check(
          launcher.window.decor.getBackground() == null,
          "Removing selected image restores native surface without restart");
      s.enable(false);
      check(launcher.window.decor.getBackground() == null, "Disable restores original surface");
      check(launcher.window.decor.getTag(0x7e0f4e31) == null, "Disable releases page-owned state");
      check(s.errors.isEmpty(), "Rendering flow errors: " + s.errors);
    } finally {
      if (android.content.ContentResolver.release != null)
        android.content.ContentResolver.release.countDown();
      android.content.ContentResolver.release = null;
      android.content.ContentResolver.entered = null;
      com.tencent.mm.ui.LauncherUI.instance = null;
      android.content.ContentResolver.images.clear();
    }
    System.out.println(
        "PASS production PNG read/decode/drawable path: cold existing launcher, 20 replacements,"
            + " old-frame retention, stale-result rejection, mid-load tab switch, 20 page returns"
            + " and disable restoration; codec/platform bodies are JVM fixtures");
  }

  static void resourceRace() throws Exception {
    var type = Class.forName("com.nice.mm.runtime.host.immersive.ImmersiveResources");
    var ctor = type.getDeclaredConstructor();
    ctor.setAccessible(true);
    Object resources = ctor.newInstance();
    var register = type.getMethod("register", kotlin.jvm.functions.Function0.class);
    register.setAccessible(true);
    var close = type.getMethod("close");
    close.setAccessible(true);
    var releases = new java.util.concurrent.atomic.AtomicInteger();
    kotlin.jvm.functions.Function0<kotlin.Unit> action =
        () -> {
          releases.incrementAndGet();
          return kotlin.Unit.INSTANCE;
        };
    register.invoke(resources, action);
    close.invoke(resources);
    register.invoke(resources, action);
    close.invoke(resources);
    check(
        releases.get() == 2,
        "Late registration immediately releases rather than escaping closed owner");
    var attempts = new java.util.concurrent.atomic.AtomicInteger();
    kotlin.jvm.functions.Function0<kotlin.Unit> failed =
        () -> {
          if (attempts.incrementAndGet() == 1) throw new IllegalStateException("fixture cleanup");
          return kotlin.Unit.INSTANCE;
        };
    try {
      register.invoke(resources, failed);
      throw new AssertionError("Late failed release reported");
    } catch (InvocationTargetException expected) {
    }
    close.invoke(resources);
    check(attempts.get() == 2, "Failed late release retained for explicit retry");
    System.out.println(
        "PASS resources registered after close release immediately; failed cleanup remains"
            + " retryable");
  }

  static Object invoke(
      Method method, Object receiver, Object[] args, java.util.concurrent.Callable<Object> body)
      throws Throwable {
    var hook = nativeHooks.get(method);
    check(hook != null, "Installed exact target " + method);
    int[] calls = {0};
    var chain =
        (io.github.libxposed.api.XposedInterface.Chain)
            Proxy.newProxyInstance(
                ImmersiveRuntimeRegressionChecks.class.getClassLoader(),
                new Class<?>[] {io.github.libxposed.api.XposedInterface.Chain.class},
                (self, event, values) ->
                    switch (event.getName()) {
                      case "getThisObject" -> receiver;
                      case "getArgs" -> Arrays.asList(args);
                      case "proceed", "proceedWith" -> {
                        check(++calls[0] == 1, "Host executes once across observers");
                         if (values != null && values.length > 0 && values[values.length - 1] instanceof Object[] changed) {
                           check(changed.length == args.length, "Native argument arity preserved");
                           System.arraycopy(changed, 0, args, 0, args.length);
                         }
                        yield body.call();
                      }
                      default -> throw new AssertionError(event);
                    });
    return hook.intercept(chain);
  }

  static void hook(Method method, Object receiver, Object[] args, Object result) {
    android.os.Looper.onMain(
        () -> {
          try {
            invoke(method, receiver, args, () -> result);
          } catch (Throwable error) {
            throw new AssertionError(error);
          }
        });
  }

  static void quoteGesture() throws Exception {
    var activity = new android.app.Activity();
    activity.setIntent(new android.content.Intent().putExtra("Chat_User", "room@chatroom"));
    var fragment = new com.tencent.mm.ui.chatting.ChattingUIFragment();
    hook(fragment.getClass().getMethod("a1"), fragment, new Object[0], null);
    var row = new android.view.View(activity);
    var holder = new vv5.s0();
    holder.itemView = row;
    var message = new com.tencent.mm.storage.e9();
    message.field_msgId = 91;
    message.field_talker = "room@chatroom";
    message.field_type = 1;
    message.field_content = "fixture";
    var item = new am5.d();
    item.d = new hn5.a();
    item.d.b = message;
    var adapter = new com.tencent.mm.ui.chatting.adapter.k();
    adapter.data.add(item);
    hook(
        adapter.getClass().getMethod("E0", vv5.s0.class, int.class),
        adapter,
        new Object[] {holder, 0},
        null);
    var recycler = new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(activity);
    recycler.addView(row);
    var footer = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(activity);
    hook(footer.getClass().getMethod("onAttachedToWindow"), footer, new Object[0], null);
    var intercept =
        recycler.getClass().getMethod("onInterceptTouchEvent", android.view.MotionEvent.class);
    var touch = recycler.getClass().getMethod("onTouchEvent", android.view.MotionEvent.class);
    hook(intercept, recycler, new Object[] {new android.view.MotionEvent(0, 1, 200, 10)}, false);
    hook(intercept, recycler, new Object[] {new android.view.MotionEvent(2, 2, 140, 10)}, false);
    hook(touch, recycler, new Object[] {new android.view.MotionEvent(1, 3, 140, 10)}, false);
    check(
        footer.quote == 91, "Actual swipe quote works while immersive and side installers coexist");
    hook(footer.getClass().getMethod("onDetachedFromWindow"), footer, new Object[0], null);
    hook(fragment.getClass().getMethod("c1"), fragment, new Object[0], null);
    Handler.drain();
  }

  static void fullInstallers() throws Exception {
    for (boolean swipeFirst : new boolean[] {false, true})
      for (boolean closeSwipeFirst : new boolean[] {false, true})
        for (int round = 0; round < 20; round++) {
          try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
            for (var def : FeatureDefinitions.all()) {
              if (def.id().equals("swipe_quote"))
                s.registry.register(
                    def,
                    c -> com.nice.mm.runtime.features.swipe.SwipeQuoteFeature.install(c, s.app));
              if (def.id().equals("home_side_panel"))
                s.registry.register(
                    def,
                    c -> com.nice.mm.runtime.features.home.HomeSidePanelFeature.install(c, s.app));
            }
            s.values.put("four_page_immersive.wechat", "nice-media:" + "a".repeat(64) + ".png");
            s.values.put("home_side_panel.enable", true);
            if (swipeFirst) {
              s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(), true);
              s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(), true);
              apply(s, false);
            }
            s.enable(true);
            awaitWorker(s.owner);
            s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(), true);
            s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(), true);
            apply(s, true);
            check(
                s.registry.states().get("swipe_quote").equals("ENABLED"),
                "Full swipe installer enabled " + s.errors);
            check(
                s.registry.states().get("home_side_panel").equals("ENABLED"),
                "Full side installer enabled " + s.errors);
            if (round == 0) quoteGesture();
            if (closeSwipeFirst) {
              s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(), false);
              s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(), false);
              apply(s, true);
            } else {
              s.enable(false);
              check(
                  s.registry.states().get("swipe_quote").equals("ENABLED"),
                  "Swipe survives immersive close");
              if (round == 0) quoteGesture();
            }
            s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(), false);
            s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(), false);
            s.values.put("home_side_panel.enable", false);
            s.enable(false);
            check(
                nativeHooks.isEmpty() && s.errors.isEmpty(),
                "Actual three-owner cleanup " + s.errors);
          }
        }
    System.out.println(
        "PASS actual immersive/side/swipe production installers: both start/close orders, 80"
            + " cycles, real bound-row left quote and footer/chat lifecycle; full right-repeat"
            + " media suite checked separately");
  }

  static void lateInstallFailure() throws Exception {
    try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
      for (var def : FeatureDefinitions.all())
        if (def.id().equals("home_side_panel"))
          s.registry.register(
              def, c -> com.nice.mm.runtime.features.home.HomeSidePanelFeature.install(c, s.app));
      s.values.put("home_side_panel.enable", true);
      s.enable(true);
      awaitWorker(s.owner);

      failTarget =
          android.view.View.class.getDeclaredMethod(
              "setBackgroundDrawable", android.graphics.drawable.Drawable.class);
      s.values.put("four_page_immersive.wechat", "nice-media:" + "a".repeat(64) + ".png");
      try {
        s.registry.apply(s.values, 3180);
        com.nice.mm.runtime.host.immersive.ImmersiveServices.configure(s.values);
      } finally {
        failTarget = null;
      }
      Handler.drain();
      check(
          s.registry.states().get("four_page_immersive").equals("FAILED"),
          "Late hook failure belongs to immersive");
      check(
          s.registry.states().get("home_side_panel").equals("ENABLED"),
          "Companion remains enabled after late failure");
      check(!s.errors.isEmpty(), "Original late failure reported");
      s.errors.clear();
      s.enable(true);
      awaitWorker(s.owner);
      check(
          s.registry.states().get("home_side_panel").equals("ENABLED") && s.errors.isEmpty(),
          "Explicit same-config recovery preserves companion");
      s.values.put("home_side_panel.enable", false);
      s.enable(false);
    }
    System.out.println(
        "PASS first image late-install failure reports original cause, fails only immersive,"
            + " preserves side owner and recovers with same configuration");
  }

  public static void main(String[] args) throws Exception {
    ImmersiveWindowOwnershipChecks.run();
    configuration();
    lifecycle();
    sharedHooks();
    fullInstallers();
    executorCancellation();
    renderFlow();
    resourceRace();
    lateInstallFailure();
    System.out.println(
        "Boundary: production config/lifecycle/ownership logic verified with JVM platform bodies;"
            + " ART/pixel timing and device performance require acceptance");
  }
}
