package com.nice.mm.core.feature;
import java.util.Map;
/** Two primitive values, no configuration copy or global host reference. Called on the control lane. */
public final class DpiProcessConfiguration {
    private boolean captured, enabled;
    private int dpi;
    public void latch(Map<String, Object> values) {
        if (!captured) {
            enabled = DpiSettings.ENABLED.type().cast(values.getOrDefault(DpiSettings.ENABLED.id(), DpiSettings.ENABLED.defaultValue()));
            dpi = DpiSettings.DPI.type().cast(values.getOrDefault(DpiSettings.DPI.id(), DpiSettings.DPI.defaultValue()));
            captured = true;
        } else {
            values.put(DpiSettings.ENABLED.id(), enabled);
            values.put(DpiSettings.DPI.id(), dpi);
        }
    }
}
