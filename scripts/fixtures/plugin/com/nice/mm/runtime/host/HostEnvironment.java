package com.nice.mm.runtime.host;

import android.app.Application;
import com.nice.mm.core.host.HostBuildInfo;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.host.HostProfile;
import java.io.File;
import java.util.List;

/**
 * Plugin-service JVM fixture: supplies a reviewed host identity so tests can exercise
 * directory/plugin behavior. This does not inspect APK or class-loader evidence;
 * production recognition and UNKNOWN refusal are covered by check_host_build.py.
 */
public final class HostEnvironment {
    private HostEnvironment() { }

    public static void requireWorker() {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
            throw new IllegalStateException("Host service requires worker thread");
    }

    public static HostIdentity capture(Application app) throws Exception {
        requireWorker();
        String path = app.getApplicationInfo().sourceDir;
        File file = new File(path == null ? "plugin-fixture-reviewed-3180" : path).getCanonicalFile();
        var source = new HostIdentity.Source(file.getPath(), file.length(), file.lastModified());
        var build = new HostBuildInfo("com.tencent.mm", 3180, "8.0.78-fixture", 1,
                List.of(new HostBuildInfo.SourceInventory(source, List.of(), 0)), true);
        ClassLoader loader = app.getClassLoader();
        if (loader == null) loader = HostEnvironment.class.getClassLoader();
        return new HostIdentity(build, "com.tencent.mm", loader,
                List.of(new HostIdentity.LoaderSource(loader, new Object(), source)),
                HostProfile.V8078_3180);
    }

    public static void requireCurrent(Application app, HostIdentity expected) {
        if (expected.profile() != HostProfile.V8078_3180 || !expected.process().equals("com.tencent.mm"))
            throw new IllegalStateException("Fixture host identity changed");
    }
}
