package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Script files remain host-owned attachments; only switches, selection and display order enter settings backup.
 */
public final class ScriptPluginSettings {
    public static final String ID = "script_plugins", ROUTE = "script-plugins";
    public static final int MAX_PLUGINS = 128, MAX_RUNNING = 4;
    public static final SettingKey<Boolean> ENABLED = flag("enabled");
    public static final SettingKey<String> SELECTED =
            new SettingKey<>(
                    ID + ".selected",
                    ID,
                    String.class,
                    "",
                    1,
                    BackupPolicy.INCLUDE,
                    ScriptPluginSettings::validSelection);
    public static final SettingKey<String> ORDER =
            new SettingKey<>(ID + ".order", ID, String.class, "", 1,
                    BackupPolicy.INCLUDE, text -> validIds(text, MAX_PLUGINS * 2));
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, SELECTED, ORDER);

    /** Display order is independent of selection and execution order. New IDs append alphabetically. */
    public static List<String> displayOrder(String saved, java.util.Collection<String> available) {
        if (!validIds(saved, MAX_PLUGINS * 2)) throw new IllegalArgumentException("Plugin order");
        var remaining = new java.util.TreeSet<>(available);
        if (remaining.size() > MAX_PLUGINS * 2 || remaining.stream().anyMatch(id -> !validId(id)))
            throw new IllegalArgumentException("Plugin order capacity");
        var result = new java.util.ArrayList<String>();
        if (!saved.isEmpty()) for (String id : saved.split("\n"))
            if (remaining.remove(id)) result.add(id);
        result.addAll(remaining);
        return List.copyOf(result);
    }

    public static String order(List<String> ids) {
        String text = String.join("\n", ids);
        if (!validIds(text, MAX_PLUGINS * 2)) throw new IllegalArgumentException("Plugin order capacity");
        return text;
    }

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
        return validIds(text, MAX_PLUGINS);
    }

    private static boolean validIds(String text, int capacity) {
        if (text == null || text.length() > capacity * 65 - 1) return false;
        if (text.isEmpty()) return true;
        String[] ids = text.split("\n", -1);
        if (ids.length > capacity) return false;
        Set<String> seen = new LinkedHashSet<>();
        for (String id : ids) if (!validId(id) || !seen.add(id)) return false;
        return true;
    }

    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(
                ID + "." + name, ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    }
}
