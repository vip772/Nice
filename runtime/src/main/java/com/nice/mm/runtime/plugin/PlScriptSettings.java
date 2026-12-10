package com.nice.mm.runtime.plugin;

import bsh.Interpreter;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** PL script preferences over the current Nice owner and its private configuration file. */
public final class PlScriptSettings {
    static final String PRELUDE = """
            import java.util.Set;
            String getString(String key, String fallback) { return __nicePlSettings.getString(key, fallback); }
            Set getStringSet(String key, Set fallback) { return __nicePlSettings.getStringSet(key, fallback); }
            boolean getBoolean(String key, boolean fallback) { return __nicePlSettings.getBoolean(key, fallback); }
            int getInt(String key, int fallback) { return __nicePlSettings.getInt(key, fallback); }
            float getFloat(String key, float fallback) { return __nicePlSettings.getFloat(key, fallback); }
            long getLong(String key, long fallback) { return __nicePlSettings.getLong(key, fallback); }
            void putString(String key, String value) { __nicePlSettings.putString(key, value); }
            void putStringSet(String key, Set value) { __nicePlSettings.putStringSet(key, value); }
            void putBoolean(String key, boolean value) { __nicePlSettings.putBoolean(key, value); }
            void putInt(String key, int value) { __nicePlSettings.putInt(key, value); }
            void putFloat(String key, float value) { __nicePlSettings.putFloat(key, value); }
            void putLong(String key, long value) { __nicePlSettings.putLong(key, value); }
            """;

    private final PluginApi api;

    private PlScriptSettings(PluginApi api) { this.api = api; }

    static void bind(Interpreter interpreter, PluginApi api) throws Exception {
        interpreter.set("__nicePlSettings", new PlScriptSettings(api));
    }

    private static String configKey(String key) throws IOException {
        if (key == null || key.isEmpty()) return null;
        if (key.length() > PluginFiles.MAX_SETTING_LENGTH) throw new IOException("Plugin setting key capacity");
        return isBlank(key) ? null : key;
    }

    static boolean isBlank(String value) {
        return value.chars().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c));
    }

    public String getString(String key, String fallback) throws IOException {
        PluginFiles files = api.files();
        files.requireWorker();
        String name = configKey(key);
        String defaultValue = fallback == null ? "" : fallback;
        return name == null ? defaultValue : files.getSetting(name, defaultValue);
    }

    public Set<String> getStringSet(String key, Set<?> fallback) throws IOException {
        String value = getString(key, null);
        if (value.isEmpty()) return normalize(fallback);
        Set<String> result = new LinkedHashSet<>();
        for (int start = 0; start < value.length();) {
            int end = value.indexOf('\n', start);
            if (end == -1) end = value.length();
            if (start != end) result.add(value.substring(start, end));
            start = end + 1;
        }
        return result;
    }

    public boolean getBoolean(String key, boolean fallback) throws IOException {
        return switch (getString(key, null).toLowerCase(Locale.US)) {
            case "true", "1", "yes", "y", "on" -> true;
            case "false", "0", "no", "n", "off" -> false;
            default -> fallback;
        };
    }

    public int getInt(String key, int fallback) throws IOException {
        try { return Integer.parseInt(getString(key, null)); }
        catch (NumberFormatException missingOrInvalid) { return fallback; }
    }

    public float getFloat(String key, float fallback) throws IOException {
        try { return Float.parseFloat(getString(key, null)); }
        catch (NumberFormatException missingOrInvalid) { return fallback; }
    }

    public long getLong(String key, long fallback) throws IOException {
        try { return Long.parseLong(getString(key, null)); }
        catch (NumberFormatException missingOrInvalid) { return fallback; }
    }

    public void putString(String key, String value) throws IOException {
        PluginFiles files = api.files();
        files.requireWorker();
        String name = configKey(key);
        if (name != null) files.putSetting(name, value == null ? "" : value);
    }

    public void putStringSet(String key, Set<?> value) throws IOException {
        PluginFiles files = api.files();
        files.requireWorker();
        String name = configKey(key);
        if (name != null) files.putSetting(name, String.join("\n", normalize(value)));
    }

    public void putBoolean(String key, boolean value) throws IOException { putString(key, Boolean.toString(value)); }
    public void putInt(String key, int value) throws IOException { putString(key, Integer.toString(value)); }
    public void putFloat(String key, float value) throws IOException { putString(key, Float.toString(value)); }
    public void putLong(String key, long value) throws IOException { putString(key, Long.toString(value)); }

    private static Set<String> normalize(Set<?> values) throws IOException {
        Set<String> normalized = new LinkedHashSet<>();
        if (values == null) return normalized;
        int length = 0, count = 0;
        for (Object item : values) {
            if (++count > PluginFiles.MAX_SETTING_LENGTH) throw new IOException("Plugin setting set capacity");
            if (item == null) continue;
            String text = item.toString();
            if (text == null || text.isEmpty() || normalized.contains(text)) continue;
            int separator = normalized.isEmpty() ? 0 : 1;
            if (text.length() > PluginFiles.MAX_SETTING_LENGTH - length - separator)
                throw new IOException("Plugin setting capacity");
            normalized.add(text);
            length += separator + text.length();
        }
        return normalized;
    }
}
