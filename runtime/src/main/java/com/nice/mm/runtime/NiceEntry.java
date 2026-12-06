package com.nice.mm.runtime;

import android.app.Application;
import android.content.Context;
import android.util.Log;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;
import io.github.libxposed.api.XposedInterface;
import java.util.concurrent.atomic.AtomicReference;

/** Native API 102 entry. No legacy API shims; bootstrap hook removes itself after attach. */
public final class NiceEntry extends XposedModule {
    private String process;
    private boolean mainProcess;
    private boolean installed;
    @Override public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        process = param.isSystemServer() ? "" : param.getProcessName();
        mainProcess = "com.tencent.mm".equals(process);
    }
    @Override public synchronized void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if ((!mainProcess && !com.nice.mm.core.feature.DisableHotUpdateSettings.childProcess(process)) || installed || !"com.tencent.mm".equals(param.getPackageName())) return;
        installed=true;
        AtomicReference<XposedInterface.HookHandle> bootstrap=new AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean launched = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicBoolean unhooking = new java.util.concurrent.atomic.AtomicBoolean();
        try {
            bootstrap.set(hook(Application.class.getDeclaredMethod("attach",Context.class))
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object result=chain.proceed(); // Never swallow a host exception.
                    XposedInterface.HookHandle handle=bootstrap.get();
                    if (handle != null && unhooking.compareAndSet(false, true)) {
                        try {
                            handle.unhook();
                            bootstrap.compareAndSet(handle, null);
                        } catch (RuntimeException ignored) {
                            // Keep the handle for a later callback to retry cleanup.
                        } finally {
                            unhooking.set(false);
                        }
                    }
                    if (!launched.compareAndSet(false, true)) return result;
                    Application app=(Application)chain.getThisObject();
                    try {
                        if (mainProcess) new HostRuntime(app, NiceEntry.this).start();
                        else new HostChildRuntime(app, NiceEntry.this, process).start();
                    } catch (Exception failure) {
                        log(Log.ERROR,"Nice","Runtime initialization failed: " + failure.getClass().getSimpleName());
                    }
                    return result;
                }));
        } catch (Exception failure) {
            log(Log.ERROR,"Nice","Bootstrap installation failed: " + failure.getClass().getSimpleName());
        }
    }
}
