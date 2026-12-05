package com.nice.mm.core.feature;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;
/** Album/long-press QR recognition uses the native camera source parameters. */
public final class FakeScanCameraSettings {
    public static final String ID = "fake_scan_camera";
    public static final String TITLE = "模拟相机扫码";
    public static final String ROUTE = "fake-scan-camera";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private FakeScanCameraSettings() { }
}
