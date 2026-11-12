package com.nice.mm.runtime.plugin;

import android.app.Service;
import android.content.Intent;
import android.os.*;

import com.nice.mm.core.plugin.PluginCatalog;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;

/**
 * One service instance owns one OS isolated UID/process. Main-loop watchdog never executes script.
 */
public class IsolatedPluginService extends Service {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor worker =
            new ThreadPoolExecutor(
                    1,
                    1,
                    0,
                    TimeUnit.MILLISECONDS,
                    new ArrayBlockingQueue<>(16),
                    task -> new Thread(task, "NiceScript"),
                    new ThreadPoolExecutor.AbortPolicy());
    private final Messenger input =
            new Messenger(new Handler(Looper.getMainLooper(), this::receive));
    private Messenger reply;
    private IBinder.DeathRecipient ownerDeath;
    private PluginScript script;
    private boolean loaded, destroyed;
    private volatile boolean stopping;
    private int ownerUid = -1;
    private volatile boolean accepting;
    private final Runnable expired = () -> terminate("TIMEOUT");

    @Override
    public IBinder onBind(Intent intent) {
        // This non-exported service can only be bound by Nice; pass the broker UID explicitly.
        ownerUid = intent.getIntExtra(PluginProtocol.OWNER_UID, -1);
        return input.getBinder();
    }

    private boolean receive(Message message) {
        if (destroyed || stopping) return true;
        // Messenger fills sendingUid from Binder before Handler dispatch.
        if (ownerUid < 0 || message.sendingUid != ownerUid) return true;
        try {
            if (message.what == PluginProtocol.LOAD) {
                if (loaded || message.replyTo == null) return true;
                Bundle data = message.getData();
                String id = data.getString("id", ""), source = data.getString("source", "");
                if (!com.nice.mm.core.feature.ScriptPluginSettings.validId(id)
                        || source.length() > PluginCatalog.SOURCE_BYTES) return true;
                reply = message.replyTo;
                ownerDeath = () -> main.post(() -> terminate("CLOSED"));
                reply.getBinder().linkToDeath(ownerDeath, 0);
                loaded = true;
                accepting = true;
                execute(
                        () -> {
                            script = new PluginScript(id, source, this::toast);
                            status("RUNNING");
                        });
            } else if (message.what == PluginProtocol.EVENT && loaded && accepting) {
                Bundle data = message.getData();
                String callback = data.getString("callback", "");
                if (!callback.equals("onHandleMsg") && !callback.equals("onHostResume"))
                    return true;
                Map<String, String> event = new HashMap<>();
                for (String key :
                        new String[] {
                            "talker", "sender", "content", "type", "createTime", "activity"
                        }) {
                    String value = data.getString(key, "");
                    if (value.length() > (key.equals("content") ? 16384 : 512))
                        throw new IllegalArgumentException("Event capacity");
                    event.put(key, value);
                }
                execute(
                        () -> {
                            if (script != null) script.callback(callback, event);
                        });
            } else if (message.what == PluginProtocol.STOP) {
                accepting = false;
                stopping = true;
                worker.getQueue().clear();
                main.postDelayed(expired, 1000);
                try {
                    worker.execute(
                            () -> {
                                try {
                                    if (script != null) script.callback("onUnload", null);
                                } catch (Throwable ignored) {
                                    /* Process exit releases script-only resources. */
                                } finally {
                                    main.post(() -> terminate("STOPPED"));
                                }
                            });
                } catch (RejectedExecutionException rejected) {
                    terminate("STOPPED");
                }
            }
        } catch (Throwable failure) {
            terminate("FAILED");
        }
        return true;
    }

    @FunctionalInterface
    private interface Work {
        void run() throws Exception;
    }

    private void execute(Work work) {
        try {
            worker.execute(
                    () -> {
                        if (!accepting) return;
                        main.postDelayed(expired, 2000);
                        try {
                            work.run();
                        } catch (Throwable failure) {
                            accepting = false;
                            main.post(() -> terminate("FAILED"));
                        } finally {
                            if (!stopping) main.removeCallbacks(expired);
                        }
                    });
        } catch (RejectedExecutionException failure) {
            terminate("OVERLOADED");
        }
    }

    private void toast(String text) {
        if (!accepting) return;
        Bundle data = new Bundle();
        data.putString("text", text);
        send(PluginProtocol.TOAST, data);
    }

    private void status(String state) {
        Bundle data = new Bundle();
        data.putString("state", state);
        send(PluginProtocol.STATUS, data);
    }

    private void send(int what, Bundle data) {
        Messenger target = reply;
        if (target == null) return;
        try {
            Message message = Message.obtain(null, what);
            message.setData(data);
            target.send(message);
        } catch (RemoteException ignored) {
            main.post(() -> terminate("CLOSED"));
        }
    }

    private void terminate(String state) {
        if (destroyed) return;
        destroyed = true;
        accepting = false;
        status(state);
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        if (reply != null && ownerDeath != null)
            PluginProtocol.unlink(reply.getBinder(), ownerDeath);
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    @Override
    public void onDestroy() {
        terminate("CLOSED");
        super.onDestroy();
    }
}
