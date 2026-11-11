package com.nice.mm.runtime.host;
import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Build;
import com.nice.mm.core.host.HostIdentity;
import java.io.File;
import java.util.ArrayList;
/** Captured on control worker after Application.attach; uses actual application/Tinker loader. */
public final class HostEnvironment {
    private HostEnvironment() { }
    public static void requireWorker() {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
            throw new IllegalStateException("Host service requires worker thread");
    }
    public static HostIdentity capture(Application app) throws Exception {
        requireWorker();
        PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
        var sources = new ArrayList<HostIdentity.Source>();
        add(sources, app.getApplicationInfo().sourceDir);
        String[] splits = app.getApplicationInfo().splitSourceDirs;
        if (splits != null && splits.length > 31) throw new IllegalArgumentException("DEX source budget");
        if (splits != null) for (String split : splits) add(sources, split);
        return new HostIdentity(app.getPackageName(), (Build.VERSION.SDK_INT >= 28 ? Application.getProcessName() : app.getPackageName()),
                versionCode(info),
                info.lastUpdateTime, app.getClassLoader(), sources);
    }
    @SuppressWarnings("deprecation") // PackageInfo exposes only this field before API 28.
    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }
    private static void add(ArrayList<HostIdentity.Source> sources, String path) {
        if (path == null || sources.size() >= 32) throw new IllegalArgumentException("DEX source budget");
        File file = new File(path);
        if (!file.isFile()) throw new IllegalArgumentException("DEX source absent");
        sources.add(new HostIdentity.Source(path, file.length(), file.lastModified()));
    }
}
