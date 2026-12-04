package com.nice.mm.core.feature;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;
import java.util.Set;
/** Logical density only; values are latched for each host process until a full restart. */
public final class DpiSettings {
    public static final String ID = "dpi_adjust", TITLE = "Dpi调节", ROUTE = "dpi-adjust";
    public static final int MIN = 120, MAX = 960, DEFAULT = 400;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<Integer> DPI = new SettingKey<>(ID + ".dpi", ID,
            Integer.class, DEFAULT, 1, BackupPolicy.INCLUDE, value -> value >= MIN && value <= MAX);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, DPI);
    // Manifest-verified regular UI processes. Recovery/kill helpers and isolated renderers are not patched.
    public static final Set<String> PROCESSES = Set.of("com.tencent.mm", "com.tencent.mm:tools",
            "com.tencent.mm:appbrand0", "com.tencent.mm:appbrand1", "com.tencent.mm:appbrand2",
            "com.tencent.mm:appbrand3", "com.tencent.mm:appbrand4", "com.tencent.mm:pay",
            "com.tencent.mm:support", "com.tencent.mm:switch", "com.tencent.mm:sandbox");
    private DpiSettings() { }
    public static boolean childProcess(String process) {
        return !"com.tencent.mm".equals(process) && PROCESSES.contains(process);
    }
}
