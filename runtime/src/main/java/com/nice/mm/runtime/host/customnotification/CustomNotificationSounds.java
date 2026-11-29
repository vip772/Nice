package com.nice.mm.runtime.host.customnotification;

import android.content.Context;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.config.PaymentMediaStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Dedicated notification sound ownership. Failed stop/loading survives close and keeps its permit. */
final class CustomNotificationSounds implements DeferredCleanup {
    private static final ResourceBudget BUDGET = new ResourceBudget(Map.of("custom_notification", 4L));
    private final FeatureContext feature;
    private final Context host;
    private final CustomNotificationMainQueue main;
    private final Handler cleanup = new Handler(Looper.getMainLooper());
    private final List<Sound> sounds = new ArrayList<>(4);
    private boolean closed, cleanupQueued;
    private long lastAdmission = Long.MIN_VALUE / 2, sequence;
    private static final class Sound {
        final AutoCloseable permit;
        final long sequence;
        Ringtone ringtone;
        boolean loading = true, started, released;
        java.util.concurrent.Future<?> future;
        Sound(AutoCloseable permit, long sequence) { this.permit = permit; this.sequence = sequence; }
    }
    CustomNotificationSounds(FeatureContext feature, Context host, CustomNotificationMainQueue main) throws Exception {
        this.feature = feature; this.host = host; this.main = main;
        feature.own(this);
    }
    void play(String raw) {
        Sound sound;
        synchronized (this) {
            if (closed || !feature.isActive() || SystemClock.elapsedRealtime() - lastAdmission < 1200) return;
            if (sounds.size() >= 4) return;
            sound = new Sound(BUDGET.reserve(feature.id(), 1), ++sequence);
            sounds.add(sound); lastAdmission = SystemClock.elapsedRealtime();
        }
        try {
            var future = feature.submit(() -> load(sound, raw));
            synchronized (this) {
                sound.future = future;
                if (closed && !sound.started) { future.cancel(false); sound.loading = false; }
            }
            if (closed) requestCleanup();
        } catch (RuntimeException failure) {
            synchronized (this) { sound.loading = false; }
            release(sound); feature.report(failure);
        }
    }
    private Uri uri(String raw) throws Exception {
        if (raw == null || raw.isBlank()) return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        if (raw.startsWith(PaymentMediaStore.PREFIX)) return PaymentMediaStore.uriForReference(raw);
        return Uri.parse(raw);
    }
    private void load(Sound sound, String raw) {
        synchronized (this) { sound.started = true; if (sound.released) return; }
        try {
            if (closed || !feature.isActive()) return;
            sound.ringtone = RingtoneManager.getRingtone(host, uri(raw));
            if (sound.ringtone != null) sound.ringtone.setStreamType(AudioManager.STREAM_NOTIFICATION);
        } catch (Exception failure) { feature.report(failure); }
        finally {
            synchronized (this) { sound.loading = false; }
            if (sound.ringtone == null) release(sound);
            else if (closed || !feature.isActive()) requestCleanup();
            else if (!main.post("sound:" + sound.sequence, 0, () -> start(sound))) requestCleanupSound(sound);
        }
    }
    private void start(Sound sound) {
        synchronized (this) { if (sound.released) return; }
        if (closed || !feature.isActive()) { requestCleanupSound(sound); return; }
        try {
            sound.ringtone.play();
            if (closed || !feature.isActive() || !main.post("stop:" + sound.sequence, 3500, () -> stop(sound))) stop(sound);
        } catch (Throwable failure) { feature.report(failure); stop(sound); }
    }
    private void stop(Sound sound) {
        synchronized (this) { if (sound.loading || sound.released) return; }
        try { if (sound.ringtone != null) sound.ringtone.stop(); release(sound); }
        catch (Throwable failure) { feature.report(failure); }
    }
    private void release(Sound sound) {
        synchronized (this) {
            if (sound.released) return;
            sound.released = true; sounds.remove(sound);
        }
        try { sound.permit.close(); } catch (Exception failure) { feature.report(failure); }
    }
    private void requestCleanupSound(Sound sound) {
        // A rejected start owns a ringtone even though this generation is still open.
        synchronized (this) { sound.started = false; }
        requestCleanup();
    }
    private void requestCleanup() {
        synchronized (this) {
            if (cleanupQueued || sounds.isEmpty()) return;
            cleanupQueued = true;
        }
        if (!cleanup.post(this::cleanupMain)) {
            synchronized (this) { cleanupQueued = false; }
            feature.report(new IllegalStateException("Notification sound cleanup rejected"));
        }
    }
    private void cleanupMain() {
        List<Sound> snapshot;
        synchronized (this) { cleanupQueued = false; snapshot = new ArrayList<>(sounds); }
        for (Sound sound : snapshot) {
            synchronized (this) {
                if (closed && sound.loading && !sound.started && sound.future != null) {
                    sound.future.cancel(false); sound.loading = false;
                }
                if (sound.loading || !closed && sound.started) continue;
            }
            stop(sound);
        }
    }
    public void close() { synchronized (this) { closed = true; } requestCleanup(); }
    public synchronized boolean cleanupComplete() { return sounds.isEmpty() && !cleanupQueued; }
}
