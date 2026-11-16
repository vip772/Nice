package com.nice.mm.runtime;

import static com.nice.mm.runtime.ImmersiveRuntimeRegressionChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.app.*;
import android.os.Handler;
import android.view.*;
import com.nice.mm.core.feature.*;
import java.lang.reflect.*;
import java.util.*;

/** Real installers, dynamic discovery and rendering; JVM Android/host bodies remain boundaries. */
public final class ImmersiveBackgroundResumeChecks {
  static void associated(SideOwnerChecks.Session s) {
    for (var def : FeatureDefinitions.all())
      switch (def.id()) {
        case "message_details" ->
            s.registry.register(
                def,
                c -> com.nice.mm.runtime.features.message.MessageDetailsFeature.install(c, s.app));
        case "home_side_panel" ->
            s.registry.register(
                def, c -> com.nice.mm.runtime.features.home.HomeSidePanelFeature.install(c, s.app));
        case "swipe_quote" ->
            s.registry.register(
                def, c -> com.nice.mm.runtime.features.swipe.SwipeQuoteFeature.install(c, s.app));
        case "mention_extension" ->
            s.registry.register(
                def,
                c ->
                    com.nice.mm.runtime.features.mention.MentionExtensionFeature.install(c, s.app));
        case "anti_recall" ->
            s.registry.register(
                def,
                c -> com.nice.mm.runtime.features.antirecall.AntiRecallFeature.install(c, s.app));
        default -> {}
      }
  }

  static void onMain(Object target, String name, Object... args) throws Exception {
    Throwable[] error = {null};
    android.os.Looper.onMain(
        () -> {
          try {
            call(target, name, args);
          } catch (Throwable failure) {
            error[0] = failure;
          }
        });
    if (error[0] != null) throw new AssertionError(error[0]);
  }

  static void binding(Object runtime, View view) throws Exception {
    onMain(runtime, "installRecyclerBinding", view);
    Handler.drain();
  }

  static void conflict(boolean messageFirst, boolean messageClosesFirst) throws Exception {
    try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
      associated(s);
      s.values.put("home_side_panel.enable", true);
      s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(), true);
      s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(), true);
      s.values.put(MentionExtensionSettings.ENABLED.id(), true);
      s.values.put(AntiRecallSettings.ENABLED.id(), true);
      if (messageFirst) {
        s.values.put(MessageDetailsSettings.ENABLED.id(), true);
        s.registry.apply(s.values, 3180);
        Handler.drain();
      }
      s.values.put("four_page_immersive.wechat", image(71));
      s.enable(true);
      awaitWorker(s.owner);
      var launcher = new com.tencent.mm.ui.LauncherUI();
      launcher.application = s.app;
      launcher.window.decor.setId(android.R.id.content);
      var list = new com.tencent.mm.view.recyclerview.WxRecyclerView(launcher);
      Object runtime = runtime(s);
      binding(runtime, list);
      if (!messageFirst) {
        s.values.put(MessageDetailsSettings.ENABLED.id(), true);
        s.registry.apply(s.values, 3180);
        Handler.drain();
      }
      check(
          s.registry.states().values().stream().allMatch("ENABLED"::equals),
          "Full associated graph healthy after native dynamic discovery: "
              + s.registry.states()
              + s.errors);
      Method dispatch = ViewGroup.class.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
      var handle = nativeHooks.get(dispatch);
      check(handle != null, "One shared inherited dispatch");
      if (messageClosesFirst) {
        s.values.put(MessageDetailsSettings.ENABLED.id(), false);
        s.enable(true);
      } else s.enable(false);
      check(
          nativeHooks.get(dispatch) == handle,
          "Closing one feature retains remaining native handle");
      if (!messageClosesFirst) quoteGesture();
      s.values.put(MessageDetailsSettings.ENABLED.id(), false);
      s.enable(false);
      for (var entry :
          Map.of(
                  "home_side_panel.enable",
                  false,
                  SwipeQuoteSettings.QUOTE_ENABLED.id(),
                  false,
                  SwipeQuoteSettings.REPEAT_ENABLED.id(),
                  false,
                  MentionExtensionSettings.ENABLED.id(),
                  false,
                  AntiRecallSettings.ENABLED.id(),
                  false)
              .entrySet()) s.values.put(entry.getKey(), entry.getValue());
      s.enable(false);
      check(
          nativeHooks.isEmpty() && s.errors.isEmpty(),
          "Combined resources close independently: " + s.errors);
    }
  }

  static final class Page {
    final com.tencent.mm.ui.LauncherUI activity;
    final android.widget.FrameLayout decor;
    final List<android.widget.FrameLayout> roots = new ArrayList<>();
    final List<ViewGroup> lists = new ArrayList<>();
    final List<Object> fragments = new ArrayList<>();

    Page(Application app) {
      activity = new com.tencent.mm.ui.LauncherUI();
      activity.application = app;
      decor = new android.widget.FrameLayout(activity);
      decor.setId(android.R.id.content);
      activity.window.decor = decor;
      for (int slot = 0; slot < 4; slot++) {
        var root = new android.widget.FrameLayout(activity);
        decor.addView(root);
        roots.add(root);
        ViewGroup list =
            switch (slot) {
              case 0 ->
                  new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(activity);
              case 1 -> new com.tencent.mm.view.recyclerview.WxRecyclerView(activity);
              default -> new com.tencent.mm.ui.widget.listview.PullDownListView(activity);
            };
        list.setLayoutParams(new ViewGroup.LayoutParams(300, 80));
        root.addView(list);
        list.addView(new View(activity));
        lists.add(list);
        Object fragment =
            switch (slot) {
              case 0 -> new com.tencent.mm.ui.conversation.MainUI();
              case 1 -> new com.tencent.mm.ui.contact.address.MvvmAddressUIFragment();
              case 2 -> new com.tencent.mm.ui.FindMoreFriendsUI();
              default -> new com.tencent.mm.ui.MoreTabUI();
            };
        try {
          fragment.getClass().getField("root").set(fragment, root);
          fragment.getClass().getField("activity").set(fragment, activity);
        } catch (ReflectiveOperationException error) {
          throw new AssertionError(error);
        }
        fragments.add(fragment);
      }
    }

    void resume(Application app) {
      android.os.Looper.onMain(() -> app.lifecycle.forEach(l -> l.onActivityResumed(activity)));
    }

    void pause(Application app) {
      android.os.Looper.onMain(
          () -> {
            app.lifecycle.forEach(l -> l.onActivityPaused(activity));
            app.lifecycle.forEach(l -> l.onActivityStopped(activity));
          });
    }
  }

  static void backgroundSurfaces() throws Exception {
    try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
      associated(s);
      s.values.put(MessageDetailsSettings.ENABLED.id(), true);
      String[] slots = {"wechat", "contacts", "discover", "me"};
      for (int i = 0; i < slots.length; i++)
        s.values.put("four_page_immersive." + slots[i], image(81 + i));
      s.enable(true);
      awaitWorker(s.owner);
      Object owner = s.owner;
      Object runtime = runtime(s);
      Page p = new Page(s.app);
      for (int slot = 0; slot < 4; slot++)
        onMain(runtime, "rememberFragmentRoot", p.fragments.get(slot), p.roots.get(slot));
      p.resume(s.app);
      awaitWorker(owner);
      for (int round = 0; round < 40; round++) {
        p.activity.tab = 0;
        p.resume(s.app);
        awaitWorker(owner);
        check(shown(p.activity) == 81, "Selected home bitmap before background");
        p.pause(s.app);
        var nativeOpaque = new android.graphics.drawable.ColorDrawable(0xff223344);
        p.lists.forEach(list -> list.setBackground(nativeOpaque));
        if (round % 2 == 0) p.resume(s.app);
        else
          hook(
              p.activity.getClass().getMethod("onWindowFocusChanged", boolean.class),
              p.activity,
              new Object[] {true},
              null);
        awaitWorker(owner);
        check(
            p.lists.stream().allMatch(list -> list.getBackground() != nativeOpaque),
            "Actual resume re-prepares opaque inner page without row bind, round " + round);
        check(shown(p.activity) == 81, "Background return retains image");
        if (round == 0) {
          Method touch = ViewGroup.class.getMethod("dispatchTouchEvent", MotionEvent.class);
          hook(touch, p.lists.get(1), new Object[] {new MotionEvent(0, 1, 10, 10)}, false);
          var unrelated = new android.widget.FrameLayout(p.activity);
          var original = new android.graphics.drawable.ColorDrawable(0xff112233);
          unrelated.setBackground(original);
          hook(touch, unrelated, new Object[] {new MotionEvent(0, 2, 10, 10)}, true);
          check(unrelated.getBackground() == original, "Untracked dialog surface untouched");
        }
        for (int tab = 1; tab < 4; tab++) {
          p.activity.tab = tab;
          p.resume(s.app);
          awaitWorker(owner);
          check(shown(p.activity) == 81 + tab, "All four selected images survive return");
        }
        check(
            s.owner == owner && runtime(s) == runtime,
            "No owner reinstall for foreground recovery");
        check(
            "ENABLED".equals(s.registry.states().get("message_details"))
                && "ENABLED".equals(s.registry.states().get("four_page_immersive"))
                && s.errors.isEmpty(),
            "Message/immersive remain healthy after background " + s.registry.states() + s.errors);
      }
      // An invalid cached bitmap must not permanently block the existing worker reload path.
      p.activity.tab = 0;
      p.resume(s.app);
      awaitWorker(owner);
      Object surface = p.activity.window.decor.getBackground();
      var bitmap =
          (android.graphics.Bitmap)
              ((java.lang.ref.WeakReference<?>) field(surface, surface.getClass(), "bitmapRef"))
                  .get();
      bitmap.recycle();
      int reads = android.content.ContentResolver.reads.get();
      p.resume(s.app);
      awaitWorker(owner);
      Object replacement = p.activity.window.decor.getBackground();
      var live =
          (android.graphics.Bitmap)
              ((java.lang.ref.WeakReference<?>)
                      field(replacement, replacement.getClass(), "bitmapRef"))
                  .get();
      check(
          shown(p.activity) == 81
              && !live.isRecycled()
              && live != bitmap
              && android.content.ContentResolver.reads.get() > reads,
          "Resume reloads recycled bitmap on the existing worker without reinstalling");
      onMain(runtime, "activityDestroyed", p.activity);
      s.enable(false);
      check(s.errors.isEmpty(), "Background cleanup errors " + s.errors);
    }
    System.out.println(
        "PASS 40 background/return cycles with four native-named page/list opaque rewrites,"
            + " recycled bitmap reload, images on all four tabs, unchanged owner and"
            + " message-details state; Android elapsed time/pixels remain device-only");
  }

  static void callbackAndResourceSemantics() throws Exception {
    Method dispatch = ViewGroup.class.getMethod("dispatchTouchEvent", MotionEvent.class);
    check(
        SharedViewGroupTouchTargets.accepts(dispatch, "message_details")
            && SharedViewGroupTouchTargets.accepts(dispatch, "four_page_immersive"),
        "Exact two-owner contract");
    for (String owner :
        List.of("swipe_quote", "mention_extension", "script_plugins", "home_side_panel"))
      check(!SharedViewGroupTouchTargets.accepts(dispatch, owner), "Unreviewed owner denied");
    check(
        !SharedViewGroupTouchTargets.accepts(
            androidx.recyclerview.widget.RecyclerView.class.getMethod(
                "onTouchEvent", MotionEvent.class),
            "message_details"),
        "Other methods denied");
    System.out.println(
        "PASS touch sharing limited to exact ViewGroup dispatch and two reviewed owners");
  }

  public static void main(String[] args) throws Exception {
    for (boolean first : new boolean[] {false, true})
      for (boolean closeFirst : new boolean[] {false, true})
        for (int round = 0; round < 20; round++) conflict(first, closeFirst);
    System.out.println(
        "PASS actual immersive/message/side/swipe/mention/recall installers with inherited native"
            + " dispatch: both install/close orders, 80 cycles and zero managed residue");
    callbackAndResourceSemantics();
    backgroundSurfaces();
  }
}
