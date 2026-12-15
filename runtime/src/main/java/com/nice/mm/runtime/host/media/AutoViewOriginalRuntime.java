package com.nice.mm.runtime.host.media;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.View;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/** Four weak page slots, one retry per page and a removable native pager listener. */
public final class AutoViewOriginalRuntime implements DeferredCleanup {
    private static final long[] DELAYS = {80, 160, 320, 640, 1000, 1500};
    private final FeatureContext context;
    private final MediaPageResources resources;
    private final Field pager;
    private final Method current, add, remove;
    private final Class<?> listenerType;
    private final State[] pages = new State[4];
    private final int[] actions;
    private volatile boolean closed, detached;
    private boolean reported;
    private final java.util.concurrent.atomic.AtomicBoolean cleanupQueued = new java.util.concurrent.atomic.AtomicBoolean();
    private static final class State {
        final WeakReference<Activity> activity;
        final WeakReference<Object> pager;
        final Object listener;
        final String key;
        final int[] handled = new int[256];
        int handledCount, handledNext, page, retry;
        boolean detaching;
        State(Activity activity, Object pager, Object listener, int slot) {
            this.activity = new WeakReference<>(activity); this.pager = new WeakReference<>(pager);
            this.listener = listener; key = "original-page-" + slot;
        }
        boolean handled(int position) {
            for (int i = 0; i < handledCount; i++) if (handled[i] == position) return true;
            return false;
        }
        void markHandled(int position) {
            handled[handledNext] = position;
            handledNext = (handledNext + 1) % handled.length;
            if (handledCount < handled.length) handledCount++;
        }
    }
    private AutoViewOriginalRuntime(FeatureContext context, Application application) throws Exception {
        this.context = context;
        ClassLoader loader = application.getClassLoader();
        Class<?> page = MediaBindings.type(loader, "com.tencent.mm.ui.chatting.gallery.ImageGalleryUI");
        pager = MediaBindings.field(page, "n", MediaBindings.type(loader, "com.tencent.mm.ui.base.MMViewPager"));
        listenerType = MediaBindings.type(loader, "androidx.viewpager.widget.ViewPager$OnPageChangeListener");
        Class<?> viewPager = MediaBindings.type(loader, "com.tencent.mm.ui.mogic.WxViewPager");
        if (!viewPager.isAssignableFrom(pager.getType())) throw new NoSuchFieldException("Pager inheritance");
        current = viewPager.getMethod("getCurrentItem");
        add = viewPager.getMethod("addOnPageChangeListener", listenerType);
        remove = viewPager.getMethod("removeOnPageChangeListener", listenerType);
        if (current.getReturnType() != int.class || add.getReturnType() != void.class || remove.getReturnType() != void.class)
            throw new NoSuchMethodException("Pager declaration");
        // Both galleries use cnb/p1o for image/video; the compiled IDs differ across builds.
        actions = new int[]{application.getResources().getIdentifier("cnb", "id", "com.tencent.mm"),
                application.getResources().getIdentifier("p1o", "id", "com.tencent.mm")};
        if (actions[0] == 0 || actions[1] == 0) throw new IllegalStateException("Original action resources absent");
        resources = new MediaPageResources(context);
    }
    public static void install(FeatureContext context, Application application) throws Exception {
        MediaBindings.requireHost(context, HostCapability.AUTO_VIEW_ORIGINAL);
        AutoViewOriginalRuntime runtime = new AutoViewOriginalRuntime(context, application);
        context.own(runtime);
        // A failed native listener removal still retains this generation and its page state.
        context.<String, AutoViewOriginalRuntime>cache(runtime).put("original-page-state", runtime, 64 * 1024);
        Class<?> page = runtime.pager.getDeclaringClass();
        Method resume = MediaBindings.method(page, "onResume", void.class);
        Method destroy = MediaBindings.method(page, "onDestroy", void.class);
        context.modify(resume, call -> {
            Object result = call.proceed();
            try { runtime.resume((Activity) call.receiver()); } catch (Exception failure) { runtime.report(failure); }
            return result;
        });
        context.modify(destroy, call -> {
            try { runtime.destroy((Activity) call.receiver()); } catch (Exception failure) { runtime.report(failure); }
            return call.proceed();
        });
    }
    private void report(Exception failure) { if (!reported) { reported = true; context.report(failure); } }
    private boolean active() { return !closed && context.isActive(); }
    private void resume(Activity activity) throws Exception {
        if (!active() || Looper.myLooper() != Looper.getMainLooper()) return;
        Object nativePager = pager.get(activity);
        if (nativePager == null) return;
        int free = -1;
        for (int i = 0; i < pages.length; i++) {
            State state = pages[i];
            if (state != null && !state.detaching && state.activity.get() == activity && state.pager.get() == nativePager) {
                schedule(state, (Integer) MediaBindings.invoke(current, nativePager), 0); return;
            }
            if (state != null && (state.activity.get() == null || state.activity.get() == activity)) clear(i);
            if (pages[i] == null && free < 0) free = i;
        }
        if (free < 0) { report(new IllegalStateException("Original page capacity")); return; }
        int slot = free;
        Object listener = Proxy.newProxyInstance(listenerType.getClassLoader(), new Class<?>[]{listenerType}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "hashCode": return System.identityHashCode(proxy);
                case "equals": return args != null && args.length == 1 && proxy == args[0];
                case "toString": return "NiceOriginalPageListener";
                case "onPageSelected":
                    State state = pages[slot];
                    if (active() && state != null && !state.detaching && state.listener == proxy && args != null && args[0] instanceof Integer position)
                        schedule(state, position, 80);
                    break;
                default: break;
            }
            return null;
        });
        State state = new State(activity, nativePager, listener, slot);
        pages[slot] = state;
        try { MediaBindings.invoke(add, nativePager, listener); }
        catch (Exception failure) {
            // Registration can fail after retaining the listener. Keep ownership until removal succeeds.
            state.detaching = true;
            try { clear(slot); } catch (Exception cleanupFailure) { failure.addSuppressed(cleanupFailure); }
            throw failure;
        }
        schedule(state, (Integer) MediaBindings.invoke(current, nativePager), 0);
    }
    private void schedule(State state, int page, long delay) {
        resources.cancel(state.key);
        state.page = page; state.retry = 0;
        if (!active() || state.detaching || page < 0 || state.handled(page)) return;
        if (!resources.post(state.key, delay, () -> attempt(state, page))) report(new IllegalStateException("Original retry capacity"));
    }
    private void attempt(State state, int page) {
        Activity activity = state.activity.get();
        if (!active() || state.detaching || state.page != page || activity == null || activity.isFinishing() || activity.isDestroyed() || state.handled(page)) return;
        try {
            Object nativePager = state.pager.get();
            if (nativePager == null || pager.get(activity) != nativePager
                    || !Integer.valueOf(page).equals(MediaBindings.invoke(current, nativePager))) return;
            for (int id : actions) {
                View action = activity.findViewById(id);
                if (action != null && action.isShown() && action.isEnabled() && action.hasOnClickListeners()
                        && action.getWidth() > 0 && action.getHeight() > 0 && action.getAlpha() > 0 && active() && action.performClick()) {
                    state.markHandled(page); return;
                }
            }
            if (state.retry < DELAYS.length && !resources.post(state.key, DELAYS[state.retry++], () -> attempt(state, page)))
                report(new IllegalStateException("Original retry capacity"));
        } catch (Exception failure) { report(failure); }
    }
    private void destroy(Activity activity) throws Exception {
        for (int i = 0; i < pages.length; i++) if (pages[i] != null && pages[i].activity.get() == activity) clear(i);
    }
    private void clear(int slot) throws Exception {
        State state = pages[slot];
        if (state == null) return;
        state.detaching = true;
        resources.cancel(state.key);
        Object nativePager = state.pager.get();
        if (nativePager != null) MediaBindings.invoke(remove, nativePager, state.listener);
        state.activity.clear(); state.pager.clear(); pages[slot] = null;
    }
    @Override public void close() {
        closed = true;
        if (detached || !cleanupQueued.compareAndSet(false, true)) return;
        try {
            resources.cleanup(() -> {
                try {
                    boolean complete = true;
                    for (int i = 0; i < pages.length; i++) try { clear(i); }
                    catch (Exception failure) { complete = false; context.report(failure); }
                    detached = complete;
                } finally { cleanupQueued.set(false); }
            });
        } catch (RuntimeException failure) { cleanupQueued.set(false); throw failure; }
    }
    @Override public boolean cleanupComplete() { return detached && resources.cleanupComplete(); }
}
