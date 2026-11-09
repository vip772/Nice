package com.nice.mm;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
/** One Activity owns one death subscription; no polling or process-wide Activity references. */
public final class HostSession implements AutoCloseable {
    public static final String EXTRA = "com.nice.mm.HOST_SESSION";
    private final Activity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable invalidated;
    private IBinder.DeathRecipient death;
    private boolean linked;
    private IBinder host;
    private volatile boolean ended;
    private boolean disposed;
    public HostSession(Activity activity, Runnable invalidated) {
        this.activity = activity;
        this.invalidated = invalidated;
    }
    public boolean attach(Intent intent) {
        close();
        disposed = false;
        ended = false;
        host = intent == null || intent.getExtras() == null ? null : intent.getExtras().getBinder(EXTRA);
        if (host == null) { end(); return false; }
        IBinder expected = host;
        death = () -> main.post(() -> { if (!disposed && host == expected) end(); });
        try { host.linkToDeath(death, 0); linked = true; }
        catch (RemoteException failure) { end(); return false; }
        return check();
    }
    public boolean check() {
        if (disposed || ended) return false;
        if (host == null || !host.isBinderAlive()) { end(); return false; }
        return true;
    }
    private void end() {
        if (disposed) return;
        ended = true;
        try { invalidated.run(); }
        finally {
            try {
                // Settings has its own task; a choice shares the host task and must only finish itself.
                if (activity.isTaskRoot()) activity.finishAndRemoveTask();
                else activity.finish();
            } finally { close(); }
        }
    }
    @Override public void close() {
        disposed = true;
        main.removeCallbacksAndMessages(null);
        IBinder previous = host;
        host = null;
        if (previous != null && linked) previous.unlinkToDeath(death, 0);
        linked = false;
        death = null;
    }
}
