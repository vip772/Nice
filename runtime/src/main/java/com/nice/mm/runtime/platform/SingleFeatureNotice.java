package com.nice.mm.runtime.platform;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import com.nice.mm.core.feature.FeatureContext;

/** One coalesced main-thread notice, transferred to the caller's owned lifecycle. */
public final class SingleFeatureNotice implements AutoCloseable {
    private final FeatureContext context;
    private final Application application;
    private final String text;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable display = this::show;
    private boolean posted, closed;

    public SingleFeatureNotice(FeatureContext context, Application application, String text) {
        this.context = context;
        this.application = application;
        this.text = text;
    }

    public synchronized void post() {
        if (!closed && context.isActive() && !posted) posted = main.post(display);
    }

    private void show() {
        synchronized (this) { posted = false; if (closed || !context.isActive()) return; }
        Toast.makeText(application, text, Toast.LENGTH_SHORT).show();
    }

    @Override public synchronized void close() {
        closed = true;
        main.removeCallbacks(display);
        posted = false;
    }
}
