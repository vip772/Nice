package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.host.DexLocator;
import java.util.List;
import java.util.Set;

/** The source installs in the main process and WeChat's private child processes. */
public final class DisableHotUpdateSettings {
    public static final String ID = "disable_hot_update";
    public static final String TITLE = "屏蔽热更新";
    public static final String ROUTE = "disable-hot-update";
    public static final Set<String> PROCESSES = Set.of("com.tencent.mm", "com.tencent.mm:*");
    // Two bounded multi-result queries, the first manual updater and one verified 3180 legacy callback.
    public static final int MAX_TARGETS = 2 * DexLocator.MAX_CANDIDATES + 2;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private DisableHotUpdateSettings() { }
    public static boolean childProcess(String process) {
        return process != null && process.startsWith("com.tencent.mm:") && process.length() > "com.tencent.mm:".length();
    }
}
