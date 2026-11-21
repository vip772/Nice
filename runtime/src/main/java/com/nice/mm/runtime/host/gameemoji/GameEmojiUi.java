package com.nice.mm.runtime.host.gameemoji;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.config.ReceiverTransport;
import com.nice.mm.runtime.platform.FeatureUi;
import java.lang.ref.WeakReference;
import java.util.function.IntConsumer;

/** One owned result window and one posted open; no polling, retained Activity or unbounded queue. */
public final class GameEmojiUi implements AutoCloseable, Application.ActivityLifecycleCallbacks {
    private final FeatureContext context;
    private final Application application;
    private final Binder session = new Binder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile WeakReference<Activity> resumed = new WeakReference<>(null);
    private volatile boolean closed;
    private Request current;
    private ResultReceiver closingDismiss;

    private static final class Request {
        final int type;
        IntConsumer selected;
        Runnable cancelled, fallback;
        ResultReceiver dismiss;
        Request(int type, IntConsumer selected, Runnable cancelled, Runnable fallback) {
            this.type = type; this.selected = selected; this.cancelled = cancelled; this.fallback = fallback;
        }
        void clear() { selected = null; cancelled = null; fallback = null; dismiss = null; }
    }

    private GameEmojiUi(FeatureContext context, Application application) {
        this.context = context; this.application = application;
    }

    public static GameEmojiUi open(FeatureContext context, Application application) throws Exception {
        GameEmojiUi ui = new GameEmojiUi(context, application);
        context.own(ui);
        context.listen(() -> {
            application.registerActivityLifecycleCallbacks(ui);
            return () -> application.unregisterActivityLifecycleCallbacks(ui);
        });
        FeatureUi.observeResumes(context, call -> {
            if (call.receiver() instanceof Activity activity && activity.getApplication() == application)
                ui.onActivityResumed(activity);
        });
        return ui;
    }

    public boolean available() {
        Activity activity = resumed.get();
        return !closed && context.isActive() && activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    public boolean show(int type, IntConsumer selected, Runnable cancelled, Runnable fallback) {
        Request request = new Request(type, selected, cancelled, fallback);
        synchronized (this) {
            if (!available() || current != null) return false;
            current = request;
            if (main.post(() -> open(request))) return true;
            current = null;
            request.clear();
            return false;
        }
    }

    private void open(Request request) {
        synchronized (this) { if (closed || !context.isActive() || current != request) return; }
        Activity activity = resumed.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            complete(request, -2);
            return;
        }
        ResultReceiver reply = new Reply(this, request);
        try {
            Bundle extras = new Bundle();
            extras.putBinder("com.nice.mm.HOST_SESSION", session);
            activity.startActivity(MonetUiTheme.attach(new Intent().setClassName("com.nice.mm", "com.nice.mm.GameEmojiActivity")
                    .putExtras(extras).putExtra("game_type", request.type)
                    .putExtra("game_reply", ReceiverTransport.remote(reply)).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)));
        } catch (RuntimeException failure) {
            context.report(failure);
            complete(request, -1);
        }
    }

    // A remote result window must not keep an old feature context alive through an implicit
    // enclosing-instance reference. Request callbacks are cleared on every terminal path.
    private static final class Reply extends ResultReceiver {
        private final WeakReference<GameEmojiUi> owner;
        private final Request request;

        Reply(GameEmojiUi ui, Request request) {
            super(ui.main);
            owner = new WeakReference<>(ui);
            this.request = request;
        }

        @Override protected void onReceiveResult(int code, Bundle data) {
            GameEmojiUi ui = owner.get();
            if (code == 100) {
                @SuppressWarnings("deprecation")
                ResultReceiver dismiss = data == null ? null : data.getParcelable("dismiss");
                if (ui == null || !ui.attach(request, dismiss)) {
                    if (dismiss != null) dismiss.send(0, null);
                }
            } else if (ui != null && (code == -1 || code >= 1 && code <= (request.type == 2 ? 6 : 3))) {
                ui.complete(request, code);
            }
        }
    }

    private synchronized boolean attach(Request request, ResultReceiver dismiss) {
        if (closed || !context.isActive() || current != request) return false;
        request.dismiss = dismiss;
        return true;
    }

    private void complete(Request request, int result) {
        IntConsumer selected;
        Runnable action;
        synchronized (this) {
            if (closed || !context.isActive() || current != request) return;
            current = null;
            selected = request.selected;
            action = result == -2 ? request.fallback : request.cancelled;
            request.clear();
        }
        // Never invoke business callbacks or host code under the UI monitor.
        if (result > 0) selected.accept(result); else action.run();
    }

    @Override public void close() throws Exception {
        Request request;
        synchronized (this) {
            closed = true;
            main.removeCallbacksAndMessages(null);
            resumed.clear();
            request = current;
            current = null;
            if (request != null) closingDismiss = request.dismiss;
        }
        ResultReceiver dismiss = closingDismiss;
        if (request != null) request.clear();
        Exception failure = null;
        if (dismiss != null) {
            try { dismiss.send(0, null); closingDismiss = null; }
            catch (RuntimeException error) { if (failure == null) failure = error; }
        }
        if (failure != null) throw failure;
    }

    @Override public void onActivityResumed(Activity activity) {
        if (!closed && context.isActive()) resumed = new WeakReference<>(activity);
    }
    @Override public void onActivityPaused(Activity activity) { if (resumed.get() == activity) resumed.clear(); }
    @Override public void onActivityDestroyed(Activity activity) { onActivityPaused(activity); }
    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
}
