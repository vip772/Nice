package com.nice.mm.runtime;

import static com.nice.mm.runtime.ImmersiveRuntimeRegressionChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.app.*;
import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.lang.reflect.*;
import java.util.concurrent.*;

/** Phase assertions use real production renderer. Android/host/interception are explicit doubles. */
public final class ImmersiveFirstChatChecks {
  static final class Page {
    final com.tencent.mm.ui.LauncherUI activity = new com.tencent.mm.ui.LauncherUI();
    final FrameLayout decor = new FrameLayout(activity);
    final com.tencent.mm.ui.tools.TestTimeForChatting root = new com.tencent.mm.ui.tools.TestTimeForChatting(activity);
    final com.tencent.mm.ui.widget.SwipeBackLayout swipe = new com.tencent.mm.ui.widget.SwipeBackLayout(activity, null);
    final FrameLayout moving = new FrameLayout(activity);
    final com.tencent.mm.ui.chatting.ChattingImageBGView image = new com.tencent.mm.ui.chatting.ChattingImageBGView(activity, null);
    final com.tencent.mm.ui.chatting.component.v2 component = new com.tencent.mm.ui.chatting.component.v2();
    Page(Application application) {
      activity.application = application;
      decor.setId(android.R.id.content); activity.window.decor = decor;
      root.setVisibility(View.GONE); root.attached = false;
      root.addView(swipe); swipe.addView(moving); swipe.target = moving; moving.addView(image);
      image.setImageDrawable(new ColorDrawable(0xff123456)); component.f = image;
    }
    void attach() { decor.addView(root); root.attached = true; root.setVisibility(View.VISIBLE); }
  }
  static int visible(View view) throws Exception {
    Object drawable = view.getBackground();
    if (drawable == null || !drawable.getClass().getSimpleName().equals("ScreenAlignedBitmapDrawable")) return -1;
    Bitmap bitmap = (Bitmap)((java.lang.ref.WeakReference<?>)field(drawable, drawable.getClass(), "bitmapRef")).get();
    return bitmap == null || bitmap.isRecycled() ? -1 : bitmap.color & 0xffffff;
  }
  static void warmFirstEntry() throws Exception {
    for (int round = 0; round < 20; round++) {
      try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
        Page page = new Page(s.app);
        com.tencent.mm.ui.LauncherUI.instance = page.activity;
        String home = image(301 + round), chat = image(401 + round);
        s.values.put("four_page_immersive.wechat", home); s.values.put("four_page_immersive.chat", chat);
        int reads = ContentResolver.reads.get();
        s.enable(true); awaitWorker(s.owner);
        check(visible(page.decor) == 301 + round, "Home prepared before first chat");
        check(ContentResolver.reads.get() - reads == 2, "Both different entry images read before first chat exactly once");
        Object worker = call(s.owner, "getWorker");
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        call(worker, "execute", (Runnable)() -> { entered.countDown(); try { release.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } });
        check(entered.await(3, TimeUnit.SECONDS), "Worker occupied before first chat");
        try {
          int readyReads = ContentResolver.reads.get();
          page.attach();
          hook(page.component.getClass().getDeclaredMethod("y0"), page.component, new Object[0], null);
          check(visible(page.moving) == 401 + round, "Warm CHAT mounted synchronously before next queued callback/frame");
          check(visible(page.decor) == 301 + round, "Home retained behind embedded chat");
          check(page.image.getDrawable().getClass().getSimpleName().equals("BackgroundBeautyTransparentDrawable"), "Native image cleared only after moving container has selected pixels");
          check(ContentResolver.reads.get() == readyReads, "No image IO or worker completion needed for first mounted chat");
          for (int i = 0; i < 20; i++) {
            s.values.put("four_page_immersive.chat_opacity", i % 2 == 0 ? "0.8" : "0.9");
            s.registry.apply(s.values, 3180);
            com.nice.mm.runtime.host.immersive.ImmersiveServices.configure(s.values);
          }
          check(ContentResolver.reads.get() == readyReads, "Opacity changes never decode on caller thread");
        } finally { release.countDown(); }
        awaitWorker(s.owner);
        check(ContentResolver.reads.get() - reads == 2, "Opacity/no-op updates reuse same image references");
        // A newly constructed but not attached chat image must retain native pixels.
        Page second = new Page(s.app);
        Object oldNative = second.image.getDrawable();
        hook(second.component.getClass().getDeclaredMethod("y0"), second.component, new Object[0], null);
        check(second.image.getDrawable() == oldNative && visible(second.moving) == -1, "Unattached chat leaves native image until valid host exists");
        second.attach();
        var layout = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(second.activity);
        second.moving.addView(layout);
        Method attached = find(layout.getClass(), "onAttachedToWindow");
        hook(attached, layout, new Object[0], null);
        check(visible(second.moving) == 401 + round, "Existing layout attachment callback prepares newly ready chat synchronously");
        check(s.errors.isEmpty(), "First-entry errors: " + s.errors);
        s.enable(false);
        check(nativeHooks.isEmpty(), "Close releases same original hook set");
      } finally { com.tencent.mm.ui.LauncherUI.instance = null; }
    }
    System.out.println("PASS 20 cold owners preheat distinct home/chat before entry; occupied worker cannot delay synchronous chat component/layout attachment; no native-image blanking before host readiness; opacity/no-op reference reuse and independent close");
  }
  static Method find(Class<?> type, String name) throws Exception {
    while (type != null) { try { return type.getDeclaredMethod(name); } catch (NoSuchMethodException ignored) { type = type.getSuperclass(); } }
    throw new NoSuchMethodException(name);
  }
  static void coldReadRaces() throws Exception {
    for (boolean close : new boolean[]{false, true}) {
      try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
        Page page = new Page(s.app); page.attach();
        com.tencent.mm.ui.LauncherUI.instance = page.activity;
        s.values.put("four_page_immersive.chat", image(close ? 601 : 602));
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        ContentResolver.entered = entered; ContentResolver.release = release;
        try {
          s.enable(true);
          check(entered.await(3, TimeUnit.SECONDS), "Cold CHAT read begins on worker");
          Object owner = s.owner;
          Object original = page.image.getDrawable();
          hook(page.component.getClass().getDeclaredMethod("y0"), page.component, new Object[0], null);
          check(visible(page.moving) == -1 && page.image.getDrawable() == original,
              "Real cold read never blocks caller or blanks native image before pixels exist");
          if (close) {
            s.values.put("four_page_immersive.enable", false);
            s.registry.apply(s.values, 3180); Handler.drain();
          } else {
            s.values.put("four_page_immersive.chat", image(603));
            apply(s, true);
          }
          release.countDown(); awaitWorker(owner);
          if (close) {
            s.enable(false);
            check(visible(page.moving) == -1 && page.image.getDrawable() == original,
                "Closed owner cannot publish late cold image");
          } else {
            check(visible(page.moving) == 603, "Old warmup never overwrites current CHAT selection");
            page.root.setVisibility(View.GONE);
            call(runtime(s), "onChatPageChanged", false); Handler.drain();
            check(visible(page.moving) == -1, "Exit restores cold entry surfaces rather than leaking chat image");
            s.enable(false);
          }
          check(s.errors.isEmpty(), "Cold-read race errors: " + s.errors);
        } finally {
          release.countDown(); ContentResolver.entered = null; ContentResolver.release = null;
        }
      } finally { com.tencent.mm.ui.LauncherUI.instance = null; }
    }
    try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
      Page page = new Page(s.app); com.tencent.mm.ui.LauncherUI.instance = page.activity;
      String reference = image(620);
      s.values.put("four_page_immersive.wechat", reference); s.values.put("four_page_immersive.chat", reference);
      int reads = ContentResolver.reads.get(); s.enable(true); awaitWorker(s.owner);
      check(ContentResolver.reads.get() == reads + 1, "Same image reference across home and CHAT decodes once");
      s.enable(false);
    } finally { com.tencent.mm.ui.LauncherUI.instance = null; }
    System.out.println("PASS CHAT cold-read nonblocking fallback, newer image/close/exit late-result isolation and identical-reference decode deduplication");
  }
  public static void main(String[] args) throws Exception { warmFirstEntry(); coldReadRaces(); }
}
