package com.nice.mm.runtime.platform;

import android.app.Activity;
import android.os.ResultReceiver;
import android.content.Intent;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import com.nice.mm.runtime.config.EmojiChoiceProtocol;
import com.nice.mm.runtime.config.ReceiverTransport;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import com.nice.mm.core.feature.FeatureContext;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Owned UI adapter: at most four queued callbacks and one dialog, weak Activity only. */
public final class FeatureUi implements AutoCloseable, Application.ActivityLifecycleCallbacks {
    private final FeatureContext context;
    private final Application application;
    private final android.os.IBinder hostSession = new android.os.Binder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    private WeakReference<Activity> resumed = new WeakReference<>(null);
    /** A null selection is only delivered for the explicit all-members action. */
    public record EmojiRoster(String[] labels, String[] aliases, Consumer<int[]> send) { }
    private static final class Choice {
        Callable<EmojiRoster> load;
        Runnable ordinary;
        ResultReceiver page;
        EmojiRoster roster;
        boolean requested, loaded;
        Choice(Callable<EmojiRoster> load, Runnable ordinary) {
            this.load = load;
            this.ordinary = ordinary;
        }
        synchronized ResultReceiver release() {
            ResultReceiver result = page;
            page = null;
            roster = null;
            load = null;
            ordinary = null;
            return result;
        }
    }
    private final ArrayDeque<Choice> choices = new ArrayDeque<>();
    private volatile Choice current;
    private volatile boolean closed;
    private boolean scheduled;
    private final Runnable drain = this::drain;
    private FeatureUi(FeatureContext context, Application application) {
        this.context = context;
        this.application = application;
    }
    public static FeatureUi open(FeatureContext context, Application application) throws Exception {
        FeatureUi ui = new FeatureUi(context, application);
        context.own(ui);
        application.registerActivityLifecycleCallbacks(ui);
        observeResumes(context, call -> {
            if (call.receiver() instanceof Activity activity && activity.getApplication() == application)
                ui.onActivityResumed(activity);
        });
        return ui;
    }
    /** Shared successful-call observation with independently owned subscriptions. */
    public static void observeResumes(FeatureContext context,
            java.util.function.Consumer<com.nice.mm.core.feature.FeatureInvocation> callback) throws Exception {
        context.after(Activity.class.getDeclaredMethod("onResume"), callback);
    }
    public boolean post(Runnable work) {
        synchronized (queue) {
            if (closed || !context.isActive() || queue.size() >= 4) return false;
            queue.addLast(context.guard(work));
            if (scheduled) return true;
            scheduled = main.post(drain);
            if (!scheduled) queue.clear();
            return scheduled;
        }
    }
    private void drain() {
        for (int i = 0; i < 4; i++) {
            Runnable next;
            synchronized (queue) {
                next = queue.pollFirst();
                if (next == null) { scheduled = false; return; }
            }
            if (context.isActive()) {
                try { next.run(); }
                catch (RuntimeException failure) { context.report(failure); }
            }
        }
        synchronized (queue) {
            scheduled = !queue.isEmpty() && main.post(drain);
            if (!scheduled) queue.clear();
        }
    }
    public void cleanup(Runnable work) {
        if (Looper.myLooper() == Looper.getMainLooper()) work.run();
        else new Handler(Looper.getMainLooper()).post(work);
    }
    public Activity activity() { return resumed.get(); }
    public void notice(String text) {
        post(() -> Toast.makeText(application, text, Toast.LENGTH_SHORT).show());
    }
    public boolean emojiChoices(Callable<EmojiRoster> load, Runnable ordinary) {
        if (closed || !context.isActive() || choices.size() + (current == null ? 0 : 1) >= 4) return false;
        choices.addLast(new Choice(load, ordinary));
        showNext();
        return true;
    }
    private boolean current(Choice choice) { return current == choice && !closed && context.isActive(); }

    private void loadRoster(Choice choice) {
        Callable<EmojiRoster> load;
        synchronized (choice) {
            if (choice.page == null) return;
            load = choice.requested ? null : choice.load;
            choice.requested = true;
        }
        if (load == null) { deliverRoster(choice); return; }
        try {
            context.submit(() -> {
                if (!current(choice)) return;
                EmojiRoster result = null;
                try {
                    var roster = load.call();
                    if (EmojiChoiceProtocol.validRoster(roster.labels(), roster.aliases())) result = roster;
                } catch (Exception failure) {
                    if (current(choice)) context.report(failure);
                }
                completeRoster(choice, result);
            });
        } catch (RejectedExecutionException full) { completeRoster(choice, null); }
    }

    private void completeRoster(Choice choice, EmojiRoster roster) {
        synchronized (choice) {
            if (!current(choice)) return;
            choice.roster = roster;
            choice.loaded = true;
        }
        deliverRoster(choice);
    }

    private void deliverRoster(Choice choice) {
        ResultReceiver page;
        EmojiRoster roster;
        synchronized (choice) {
            if (!current(choice) || !choice.loaded) return;
            page = choice.page;
            roster = choice.roster;
        }
        if (page == null) return;
        if (roster == null) { page.send(EmojiChoiceProtocol.LOAD_FAILED, null); return; }
        Bundle rows = new Bundle();
        rows.putStringArray(EmojiChoiceProtocol.LABELS, roster.labels());
        rows.putStringArray(EmojiChoiceProtocol.ALIASES, roster.aliases());
        page.send(EmojiChoiceProtocol.ROSTER, rows);
    }

    private void showNext() {
        Activity activity = resumed.get();
        if (closed || !context.isActive() || current != null || activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Choice choice = choices.pollFirst();
        if (choice == null) return;
        current = choice;
        ResultReceiver reply = new ResultReceiver(main) {
            @Override protected void onReceiveResult(int index, Bundle data) {
                if (index == EmojiChoiceProtocol.ATTACHED && data != null) {
                    ResultReceiver dismiss = data.getParcelable("dismiss");
                    if (current(choice)) {
                        synchronized (choice) { choice.page = dismiss; }
                    } else if (dismiss != null) dismiss.send(EmojiChoiceProtocol.DISMISS, null);
                    return;
                }
                if (!current(choice)) return;
                if (index == EmojiChoiceProtocol.LOAD) { loadRoster(choice); return; }
                current = null;
                EmojiRoster roster;
                Runnable ordinary;
                synchronized (choice) {
                    roster = choice.roster;
                    ordinary = choice.ordinary;
                    choice.release();
                }
                try {
                    if (context.isActive()) {
                        if (index == EmojiChoiceProtocol.ORDINARY) ordinary.run();
                        else if (index == EmojiChoiceProtocol.ALL || index == EmojiChoiceProtocol.SELECTED) {
                            int[] indexes = data == null ? null : data.getIntArray(EmojiChoiceProtocol.INDEXES);
                            if (roster != null && (index == EmojiChoiceProtocol.ALL ? data == null
                                    : indexes != null && indexes.length > 0 && indexes.length <= roster.labels().length))
                                roster.send().accept(indexes);
                            else notice("群成员选择无效，表情未发送，请重试");
                        }
                    }
                } catch (RuntimeException failure) { context.report(failure); notice("发送处理失败，请重试"); }
                showNext();
            }
        };
        try {
            Bundle session = new Bundle();
            session.putBinder("com.nice.mm.HOST_SESSION", hostSession);
            activity.startActivity(MonetUiTheme.attach(new Intent().putExtras(session).setClassName("com.nice.mm", "com.nice.mm.EmojiChoiceActivity")
                    .putExtra("choice", ReceiverTransport.remote(reply))
                    .putExtra(EmojiChoiceProtocol.VERSION_EXTRA, EmojiChoiceProtocol.VERSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)));
        } catch (RuntimeException failure) {
            current = null;
            choice.release();
            context.report(failure);
            notice("无法显示发送选择，表情未发送，请重试");
            if (!choices.isEmpty()) main.post(this::showNext);
        }
    }

    @Override public void close() {
        synchronized (queue) { closed = true; queue.clear(); scheduled = false; main.removeCallbacks(drain); }
        // Let already-posted receiver callbacks run: a late attachment must dismiss its page.
        application.unregisterActivityLifecycleCallbacks(this);
        cleanup(() -> {
            choices.clear();
            Choice choice = current;
            current = null;
            resumed.clear();
            ResultReceiver dismiss = choice == null ? null : choice.release();
            if (dismiss != null) dismiss.send(EmojiChoiceProtocol.DISMISS, null);
        });
    }
    @Override public void onActivityResumed(Activity activity) {
        if (!closed && context.isActive()) { resumed = new WeakReference<>(activity); showNext(); }
    }
    @Override public void onActivityPaused(Activity activity) {
        if (resumed.get() != activity) return;
        resumed.clear();
        // The Nice choice Activity deliberately pauses WeChat. Do not recreate the dialog.
    }
    @Override public void onActivityDestroyed(Activity activity) { onActivityPaused(activity); }
    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
}
