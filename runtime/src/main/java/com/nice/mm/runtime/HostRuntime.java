package com.nice.mm.runtime;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.runtime.config.ConfigStore;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** One bounded control worker, event-driven refresh, no periodic polling. */
public final class HostRuntime implements AutoCloseable {
    private final Context context;
    private final ThreadPoolExecutor control;
    private final FeatureRegistry features;
    private final AtomicBoolean featureFault=new AtomicBoolean();
    private final AtomicBoolean dirty=new AtomicBoolean();
    private final AtomicBoolean scheduled=new AtomicBoolean();
    private final AtomicBoolean closed=new AtomicBoolean();
    private long version;
    private volatile boolean observing;
    private final ContentObserver observer=new ContentObserver(null) {
        @Override public void onChange(boolean selfChange) { requestRefresh(); }
    };
    public HostRuntime(Context context, io.github.libxposed.api.XposedInterface api) throws Exception {
        this.context=context.getApplicationContext();
        control=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new ArrayBlockingQueue<>(4),work -> {
            Thread thread=new Thread(work,"Nice-control"); thread.setDaemon(true); return thread;
        },new ThreadPoolExecutor.AbortPolicy());
        control.allowCoreThreadTimeOut(true);
        features=new FeatureRegistry(ConfigStore.SCHEMA, failure -> featureFault.set(true));
        features.register(new FeatureRegistry.Definition("keep_screen_on", ConfigSchema.KEEP_SCREEN_ON,
                java.util.Collections.singleton(3180L),
                session -> com.nice.mm.runtime.features.KeepScreenOnFeature.install(api, session), 3));
    }
    public void start() {
        control.execute(() -> {
            if (closed.get()) return;
            try {
        android.content.pm.PackageInfo info=context.getPackageManager().getPackageInfo("com.tencent.mm",0);
        version=android.os.Build.VERSION.SDK_INT>=28 ? info.getLongVersionCode() : info.versionCode;
                context.getContentResolver().registerContentObserver(ConfigStore.URI,false,observer);
                observing=true;
                refresh();
            } catch (Exception failure) { fault(); }
        });
    }
    private void requestRefresh() {
        dirty.set(true);
        if (closed.get() || !scheduled.compareAndSet(false,true)) return;
        try { control.execute(() -> {
            try {
                do { dirty.set(false); if (!closed.get()) refresh(); }
                while (dirty.get() && !closed.get());
            } finally {
                scheduled.set(false);
                if (dirty.get() && !closed.get()) requestRefresh();
            }
        }); } catch (RejectedExecutionException unavailable) { scheduled.set(false); }
    }
    private void refresh() {
        try {
            Bundle reply=context.getContentResolver().call(ConfigStore.URI,"snapshot",null,null);
            if (reply==null || !reply.getBoolean("ok")) throw new IllegalStateException("Configuration unavailable");
            byte[] bytes=reply.getByteArray("config");
            if (bytes==null) throw new IllegalStateException("Configuration absent");
            features.apply(ConfigCodec.decode(ConfigStore.SCHEMA,bytes,true),version);
            if (featureFault.get()) { fault(); return; }
            Bundle status=new Bundle(); status.putLong("version",version);
            context.getContentResolver().call(ConfigStore.URI,"report",null,status);
        } catch (Exception failure) { fault(); }
    }
    /** A framework fault latches off this process. Restart is required after fixing configuration. */
    private void fault() { close(); }
    @Override public void close() {
        if (!closed.compareAndSet(false,true)) return;
        if (observing) {
            observing=false;
            try { context.getContentResolver().unregisterContentObserver(observer); }
            catch (RuntimeException ignored) { }
        }
        features.close();
        control.shutdownNow();
    }
}