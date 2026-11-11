package com.nice.mm.runtime.host.payment;

import android.content.Context;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

/** Bounded sound loading on shared workers, with play/stop serialized on the host main thread.
 * Reservations survive generation close until loading returns and stop actually succeeds.
 */
@SuppressWarnings("deprecation")
public final class PaymentSoundResources implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private static final ResourceBudget BUDGET = new ResourceBudget(8, 4, 8);
    private static final long DEBOUNCE_MS = 1200;
    private static final long STOP_DELAY_MS = 3500;
    private final FeatureContext context;
    private final Context host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final PaymentMainQueue business;
    private final List<Sound> sounds = new ArrayList<>(4);
    private volatile boolean closed;
    private boolean cleanupQueued;
    private boolean admitted;
    private long lastAdmission;
    private long sequence;

    private static final class Sound {
        long sequence;
        final AutoCloseable permit;
        volatile Ringtone ringtone;
        boolean loading = true;
        boolean released;
        boolean started;
        boolean abandoned;
        java.util.concurrent.Future<?> future;
        Sound(AutoCloseable permit) { this.permit = permit; }
    }

    public PaymentSoundResources(FeatureContext context, Context host) throws Exception {
        this.context = context;
        Context application = host.getApplicationContext();
        this.host = application == null ? host : application;
        business = PaymentMainQueue.open(context);
        context.own(this);
    }

    public boolean play(Uri uri) {
        if (uri == null) return false;
        Sound sound;
        synchronized (this) {
            if (closed || !context.isActive()) return false;
            long now = SystemClock.elapsedRealtime();
            if (admitted && now - lastAdmission < DEBOUNCE_MS) return false;
            if (sounds.size() >= 4) throw new RejectedExecutionException("Payment sound capacity");
            sound = new Sound(BUDGET.reserve(context.id(), 1));
            sound.sequence = ++sequence;
            sounds.add(sound);
            admitted = true;
            lastAdmission = now;
        }
        try {
            var future = context.submit(() -> load(sound, uri));
            synchronized (this) {
                sound.future = future;
                if (closed && !sound.started) { future.cancel(false); sound.loading = false; }
            }
            if (closed) requestCleanup();
            return true;
        } catch (RuntimeException failure) {
            synchronized (this) { sound.loading = false; }
            releaseEmpty(sound);
            throw failure;
        }
    }

    private void load(Sound sound, Uri uri) {
        synchronized (this) {
            sound.started = true;
            if (sound.released) return;
        }
        try {
            synchronized (this) { if (closed || !context.isActive()) return; }
            sound.ringtone = RingtoneManager.getRingtone(host, uri);
            if (sound.ringtone != null) sound.ringtone.setStreamType(AudioManager.STREAM_NOTIFICATION);
        } catch (Throwable failure) {
            report();
        } finally {
            synchronized (this) { sound.loading = false; }
            if (sound.ringtone == null) releaseEmpty(sound);
            else {
                try {
                    if (!business.post("sound:" + sound.sequence, 0, () -> startOnMain(sound))) {
                        synchronized (this) { sound.abandoned = true; }
                        requestCleanup();
                    }
                } catch (RuntimeException failure) {
                    synchronized (this) { sound.abandoned = true; }
                    report(); requestCleanup();
                }
            }
        }
    }

    private void startOnMain(Sound sound) {
        synchronized (this) {
            if (sound.released) return;
        }
        if (closed || !context.isActive()) {
            synchronized (this) { sound.abandoned = true; }
            requestCleanup(); return;
        }
        try {
            sound.ringtone.play();
            if (closed || !context.isActive()) {
            synchronized (this) { sound.abandoned = true; }
            requestCleanup(); return;
        }
            if (!business.post("stop:" + sound.sequence, STOP_DELAY_MS, () -> stopOnMain(sound)))
                stopOnMain(sound);
        } catch (Throwable failure) { report(); stopOnMain(sound); }
    }

    private void stopOnMain(Sound sound) {
        synchronized (this) { if (sound.loading || sound.released) return; }
        try {
            sound.ringtone.stop();
            releaseEmpty(sound);
        } catch (Throwable failure) { report(); } // Retain ownership and budget on failed stop.
    }

    private void releaseEmpty(Sound sound) {
        synchronized (this) {
            if (sound.released) return;
            sound.released = true;
            sounds.remove(sound);
        }
        try { sound.permit.close(); } catch (Exception failure) { report(); }
    }

    private void requestCleanup() {
        synchronized (this) {
            if (cleanupQueued || sounds.isEmpty()) return;
            cleanupQueued = true;
        }
        boolean posted;
        try { posted = main.post(this::cleanupOnMain); }
        catch (RuntimeException failure) { posted = false; }
        if (!posted) {
            synchronized (this) { cleanupQueued = false; }
            report(); // Explicit close retries; never discard reservations on rejection.
        }
    }

    private void cleanupOnMain() {
        List<Sound> snapshot;
        synchronized (this) { cleanupQueued = false; snapshot = new ArrayList<>(sounds); }
        for (Sound sound : snapshot) {
            synchronized (this) {
                if (closed && sound.loading && !sound.started && sound.future != null) {
                    sound.future.cancel(false);
                    sound.loading = false;
                }
                if (sound.loading || (!closed && !sound.abandoned)) continue;
            }
            if (sound.ringtone == null) releaseEmpty(sound); else stopOnMain(sound);
        }
    }

    private void report() { context.report(new IllegalStateException("Payment sound operation failed")); }

    @Override public synchronized boolean cleanupComplete() { return sounds.isEmpty(); }
    @Override public void close() {
        synchronized (this) { closed = true; }
        business.close();
        requestCleanup();
    }
}
