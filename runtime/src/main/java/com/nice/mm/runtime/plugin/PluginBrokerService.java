package com.nice.mm.runtime.plugin;

import android.app.Service;
import android.content.*;
import android.os.*;

import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.plugin.PluginCatalog;

import java.util.*;

/**
 * Authenticated WeChat session in; separately isolated script processes out. Main-loop confined.
 */
public final class PluginBrokerService extends Service {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Messenger input =
            new Messenger(new Handler(Looper.getMainLooper(), this::receive));
    private final Slot[] slots = new Slot[ScriptPluginSettings.MAX_RUNNING];
    private Messenger host, closingHost;
    private IBinder.DeathRecipient hostDeath;
    private int hostUid = -1;

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            hostUid = getPackageManager().getApplicationInfo("com.tencent.mm", 0).uid;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return input.getBinder();
    }

    private boolean receive(Message message) {
        if (hostUid < 0 || message.sendingUid != hostUid || message.replyTo == null) return true;
        if (closingHost != null) {
            if (message.replyTo.getBinder().equals(closingHost.getBinder())) {
                for (Slot slot : slots) if (slot != null) slot.stop();
                checkDrained();
            }
            return true;
        }
        if (host == null) {
            if (message.what == PluginProtocol.STOP
                    && message.getData().getString("id", "").isEmpty()) {
                try {
                    message.replyTo.send(Message.obtain(null, PluginProtocol.DRAINED));
                } catch (RemoteException ignored) {
                }
                return true;
            }
            if (message.what != PluginProtocol.LOAD) return true;
            host = message.replyTo;
            hostDeath = () -> main.post(this::disconnect);
            try {
                host.getBinder().linkToDeath(hostDeath, 0);
            } catch (RemoteException failure) {
                disconnect();
                return true;
            }
        } else if (!host.getBinder().equals(message.replyTo.getBinder())) return true;
        try {
            Bundle data = message.getData();
            String id = data.getString("id", ""), token = data.getString("token", "");
            if (message.what == PluginProtocol.STOP && id.isEmpty()) {
                disconnect();
                return true;
            }
            if (!ScriptPluginSettings.validId(id) || !PluginProtocol.validToken(token)) return true;
            Slot slot = find(id);
            if (message.what == PluginProtocol.LOAD) {
                if (slot != null) return true;
                String source = data.getString("source", "");
                if (source.length() > PluginCatalog.SOURCE_BYTES) {
                    status(id, token, "FAILED");
                    return true;
                }
                int index = -1;
                for (int i = 0; i < slots.length; i++)
                    if (slots[i] == null) {
                        index = i;
                        break;
                    }
                if (index < 0) {
                    status(id, token, "CAPACITY");
                    return true;
                }
                slot = new Slot(index, id, token, source);
                slots[index] = slot;
                slot.bind();
            } else if (slot != null && slot.token.equals(token)) {
                if (message.what == PluginProtocol.READY) slot.start();
                else if (message.what == PluginProtocol.STOP) slot.stop();
                else if (message.what == PluginProtocol.EVENT && slot.started && !slot.stopping)
                    slot.forward(PluginProtocol.EVENT, data);
            }
        } catch (RuntimeException ignored) {
            /* Malformed IPC cannot escape service dispatch. */
        }
        return true;
    }

    private Slot find(String id) {
        for (Slot slot : slots) if (slot != null && slot.id.equals(id)) return slot;
        return null;
    }

    private void status(String id, String token, String state) {
        Bundle data = new Bundle();
        data.putString("id", id);
        data.putString("token", token);
        data.putString("state", state);
        send(PluginProtocol.STATUS, data);
    }

    private void send(int what, Bundle data) {
        Messenger target = host;
        if (target == null) return;
        try {
            Message message = Message.obtain(null, what);
            message.setData(data);
            target.send(message);
        } catch (RemoteException failure) {
            disconnect();
        }
    }

    private final class Slot implements ServiceConnection {
        final int index;
        final String id, token;
        String source;
        Messenger worker;
        IBinder.DeathRecipient death;
        boolean bound, stopping, started, released;
        String terminalState;
        long lastToast;
        final Runnable timeout;
        final Messenger replies;

        Slot(int index, String id, String token, String source) {
            this.index = index;
            this.id = id;
            this.token = token;
            this.source = source;
            timeout =
                    () -> {
                        status(id, token, "TIMEOUT");
                        stop();
                    };
            replies =
                    new Messenger(
                            new Handler(
                                    Looper.getMainLooper(),
                                    message -> {
                                        if (slots[index] != this || stopping || !started)
                                            return true;
                                        Bundle data = message.getData();
                                        if (message.what == PluginProtocol.STATUS) {
                                            String state = data.getString("state", "FAILED");
                                            if (Set.of(
                                                            "RUNNING",
                                                            "TIMEOUT",
                                                            "FAILED",
                                                            "OVERLOADED",
                                                            "STOPPED",
                                                            "CLOSED")
                                                    .contains(state)) status(id, token, state);
                                        } else if (message.what == PluginProtocol.TOAST) {
                                            long now = SystemClock.elapsedRealtime();
                                            String text = data.getString("text", "");
                                            if (text.length() <= 200 && now - lastToast >= 1000) {
                                                lastToast = now;
                                                Bundle result = new Bundle();
                                                result.putString("id", id);
                                                result.putString("token", token);
                                                result.putString("text", text);
                                                send(PluginProtocol.TOAST, result);
                                            }
                                        }
                                        return true;
                                    }));
        }

        void bind() {
            main.postDelayed(timeout, 5000);
            try {
                Intent intent =
                        new Intent()
                                .setClassName(
                                        getPackageName(),
                                        "com.nice.mm.runtime.plugin.PluginSlot" + index);
                // Package ApplicationInfo.uid is not used as the isolated worker's caller identity.
                intent.putExtra(PluginProtocol.OWNER_UID, getApplicationInfo().uid);
                bound = bindService(intent, this, Context.BIND_AUTO_CREATE);
            } catch (RuntimeException failure) {
                bound = false;
            }
            if (!bound) release("FAILED");
            else status(id, token, "STARTING");
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (slots[index] != this || stopping || worker != null) return;
            worker = new Messenger(binder);
            death = () -> main.post(() -> release(stopping ? "STOPPED" : "EXITED"));
            try {
                binder.linkToDeath(death, 0);
                Bundle data = new Bundle();
                data.putString("id", id);
                data.putString("token", token);
                data.putBinder("worker", binder);
                send(PluginProtocol.WORKER, data);
            } catch (RemoteException failure) {
                release("FAILED");
            }
        }

        void start() {
            if (worker == null || stopping || started) return;
            main.removeCallbacks(timeout);
            started = true;
            Bundle data = new Bundle();
            data.putString("id", id);
            data.putString("source", source);
            source = null;
            forward(PluginProtocol.LOAD, data);
        }

        void forward(int what, Bundle data) {
            if (worker == null) return;
            try {
                Message message = Message.obtain(null, what);
                message.replyTo = replies;
                message.setData(data);
                worker.send(message);
            } catch (RemoteException failure) {
                release("EXITED");
            }
        }

        void stop() {
            if (released) {
                release(terminalState);
                return;
            }
            if (stopping) return;
            stopping = true;
            source = null;
            main.removeCallbacks(timeout);
            status(id, token, "STOPPING");
            if (worker != null) forward(PluginProtocol.STOP, new Bundle());
            else release("STOPPED"); // No interpreter has been started before the host READY.
        }

        void release(String state) {
            if (slots[index] != this) return;
            main.removeCallbacks(timeout);
            released = true;
            terminalState = state;
            if (worker != null) PluginProtocol.unlink(worker.getBinder(), death);
            if (bound) {
                try {
                    unbindService(this);
                    bound = false;
                } catch (IllegalArgumentException ignored) {
                    bound = false;
                } catch (RuntimeException failure) {
                    return;
                } // Keep the slot reserved for a cleanup retry.
            }
            slots[index] = null;
            worker = null;
            source = null;
            status(id, token, state);
            checkDrained();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            release(stopping ? "STOPPED" : "EXITED");
        }

        @Override
        public void onBindingDied(ComponentName name) {
            release("EXITED");
        }

        @Override
        public void onNullBinding(ComponentName name) {
            release("FAILED");
        }
    }

    private void disconnect() {
        Messenger previous = host;
        host = null;
        if (previous != null) {
            closingHost = previous;
            PluginProtocol.unlink(previous.getBinder(), hostDeath);
            hostDeath = null;
        }
        for (Slot slot : slots) if (slot != null) slot.stop();
        checkDrained();
    }

    private void checkDrained() {
        if (closingHost == null) return;
        for (Slot slot : slots) if (slot != null) return;
        Messenger target = closingHost;
        closingHost = null;
        try {
            target.send(Message.obtain(null, PluginProtocol.DRAINED));
        } catch (RemoteException ignored) {
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        disconnect();
        return false;
    }

    @Override
    public void onDestroy() {
        disconnect();
        super.onDestroy();
    }
}
