package com.nice.mm.runtime.features;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.FeatureController;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;

/** Owns only a transparent child view; never clears the host's own window flags. */
public final class KeepScreenOnFeature implements AutoCloseable {
    private static final int MAX_WINDOWS = 8;
    private final FeatureController.Session session;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean closed = new AtomicBoolean();
    // Main-thread only, with no strong reference to windows or activities.
    private final ArrayList<WeakReference<View>> markers = new ArrayList<>();

    private KeepScreenOnFeature(FeatureController.Session session) { this.session = session; }

    public static void install(XposedInterface api, FeatureController.Session session) throws Exception {
        KeepScreenOnFeature owner = new KeepScreenOnFeature(session);
        session.own(owner);
        XposedInterface.HookHandle resume = api.hook(Activity.class.getDeclaredMethod("onResume"))
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                owner.resumed((Activity) chain.getThisObject());
                return result;
            });
        session.own(resume::unhook);
        XposedInterface.HookHandle pause = api.hook(Activity.class.getDeclaredMethod("onPause"))
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                owner.paused((Activity) chain.getThisObject());
                return chain.proceed();
            });
        session.own(pause::unhook);
    }

    private void resumed(Activity activity) {
        if (!session.isActive() || closed.get() || Looper.myLooper() != Looper.getMainLooper()) return;
        try {
            prune(activity);
            if (activity.isFinishing() || activity.isDestroyed() || markers.size() >= MAX_WINDOWS) return;
            View decor = activity.getWindow().getDecorView();
            if (!(decor instanceof ViewGroup)) return;
            View marker = new View(activity);
            marker.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            marker.setClickable(false);
            marker.setFocusable(false);
            marker.setAlpha(0f);
            marker.setKeepScreenOn(true);
            markers.add(new WeakReference<>(marker));
            ((ViewGroup) decor).addView(marker, new ViewGroup.LayoutParams(1, 1));
            if (!session.isActive() || closed.get()) removeAll();
        } catch (RuntimeException failure) { close(); }
    }

    private void paused(Activity activity) {
        if (Looper.myLooper() != Looper.getMainLooper()) return;
        try { prune(activity); } catch (RuntimeException failure) { close(); }
    }

    private void prune(Activity activity) {
        Iterator<WeakReference<View>> iterator = markers.iterator();
        while (iterator.hasNext()) {
            View marker = iterator.next().get();
            if (marker == null) { iterator.remove(); continue; }
            if (marker.getContext() == activity || marker.getParent() == null) {
                remove(marker);
                iterator.remove();
            }
        }
    }

    private static void remove(View marker) {
        marker.setKeepScreenOn(false);
        if (marker.getParent() instanceof ViewGroup) ((ViewGroup) marker.getParent()).removeView(marker);
    }

    private void removeAll() {
        for (WeakReference<View> reference : markers) {
            View marker = reference.get();
            if (marker != null) {
                try { remove(marker); } catch (RuntimeException ignored) { /* isolate each window */ }
            }
        }
        markers.clear();
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        if (Looper.myLooper() == Looper.getMainLooper()) removeAll();
        else main.post(this::removeAll);
    }
}
