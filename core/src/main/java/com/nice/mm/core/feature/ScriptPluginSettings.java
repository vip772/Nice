package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Script files remain host-owned attachments; only selection and switches enter settings backup.
 */
public final class ScriptPluginSettings {
    public static final String ID = "script_plugins", ROUTE = "script-plugins";
    public static final int MAX_PLUGINS = 128, MAX_RUNNING = 4;
    public static final SettingKey<Boolean> ENABLED = flag("enabled");
    public static final SettingKey<Boolean> RUN_ON_START = flag("run_on_start");
    public static final SettingKey<String> SELECTED =
            new SettingKey<>(
                    ID + ".selected",
                    ID,
                    String.class,
                    "",
                    1,
                    BackupPolicy.INCLUDE,
                    ScriptPluginSettings::validSelection);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, RUN_ON_START, SELECTED);

    private ScriptPluginSettings() {}

    public static boolean validId(String id) {
        return id != null && id.matches("[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,63}") && !id.contains("..");
    }

    public static Set<String> selected(String text) {
        if (!validSelection(text)) throw new IllegalArgumentException("Plugin selection");
        return text.isEmpty() ? Set.of() : Set.copyOf(List.of(text.split("\n", -1)));
    }

    public static String selection(Set<String> ids) {
        String text = ids.stream().sorted().collect(java.util.stream.Collectors.joining("\n"));
        if (!validSelection(text)) throw new IllegalArgumentException("Plugin selection capacity");
        return text;
    }

    private static boolean validSelection(String text) {
        if (text == null || text.length() > 8319) return false;
        if (text.isEmpty()) return true;
        String[] ids = text.split("\n", -1);
        if (ids.length > MAX_PLUGINS) return false;
        Set<String> seen = new LinkedHashSet<>();
        for (String id : ids) if (!validId(id) || !seen.add(id)) return false;
        return true;
    }

    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(
                ID + "." + name, ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    }
}
