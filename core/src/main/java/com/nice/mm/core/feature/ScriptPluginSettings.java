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
    public static final int STORED_MESSAGE_RECENT_BYTES = 8 * 1024;
    // One shared script roster subscription per generation. Compat has 2 writes, 2 wrapper
    // boundaries and 3 native transaction-validation targets; older wrappers have 2 + 1.
    public static final int PL_ROOM_JOURNAL_HOOKS = 7;
    public static final int PL_ROOM_JOURNAL_EVENTS = 128, PL_ROOM_JOURNAL_TRANSACTIONS = 16;
    public static final long PL_ROOM_JOURNAL_EVENT_BYTES = 1536L * PL_ROOM_JOURNAL_EVENTS;
    // Reserve both event payloads and up to 64 names of 512 UTF-16 units per SQL transaction.
    // Separate capacity reservations keep wrapper and SQL journals within one owner envelope.
    public static final long PL_ROOM_JOURNAL_BYTES = PL_ROOM_JOURNAL_EVENT_BYTES
            + PL_ROOM_JOURNAL_TRANSACTIONS * (4096L + 64L * (96 + 2 * 512));
    public static final int PL_ROOM_HISTORY_ROOMS = 512, PL_ROOM_HISTORY_PENDING = 64;
    public static final long PL_ROOM_HISTORY_RETAINED_BYTES = 8L * 1024 * 1024;
    // One mailbox: cursor/decoded room/input plus old/new room maps and join projection.
    // Each of four script invocations can own one roster projection/profile/cursor workspace.
    public static final long PL_ROOM_HISTORY_BYTES = PL_ROOM_HISTORY_RETAINED_BYTES
            + (1L + MAX_RUNNING) * 8 * 1024 * 1024
            + (PL_ROOM_HISTORY_PENDING + 1L) * (128 + 2 * 512) + 32 * 1024;
    public static final int PLUS_MENUS_PER_OWNER = 4;
    public static final int PLUS_MENU_SLOTS = MAX_RUNNING * PLUS_MENUS_PER_OWNER;
    public static final int PLUS_MENU_ICON_EDGE = 64, PLUS_MENU_ICON_INPUT_BYTES = 64 * 1024;
    // Live and retired slots, one in-flight input/pixel buffer per existing worker, bounded menu/row metadata.
    public static final long PLUS_MENU_STATE_BYTES = (long) (PLUS_MENU_SLOTS + MAX_RUNNING)
            * PLUS_MENU_ICON_EDGE * PLUS_MENU_ICON_EDGE * 4
            + (long) MAX_RUNNING * (PLUS_MENU_ICON_INPUT_BYTES + 1) + 16 * 1024;
    public static final int MESSAGE_MENUS_PER_OWNER = 4;
    public static final int MESSAGE_MENU_SLOTS = MAX_RUNNING * MESSAGE_MENUS_PER_OWNER;
    // Separate registration slots, reuse the existing icon decoder and serialized workers.
    // Per owner: one read/posted value, one quote cursor and parser workspace, never two deliveries.
    public static final long MESSAGE_MENU_STATE_BYTES = (long) (MESSAGE_MENU_SLOTS + MAX_RUNNING)
            * PLUS_MENU_ICON_EDGE * PLUS_MENU_ICON_EDGE * 4
            + (long) MAX_RUNNING * (PLUS_MENU_ICON_INPUT_BYTES + 1 + 3 * 1024 * 1024)
            + 32 * 1024;
    // 32 MiB of mono, 16-bit PCM is 16384 AAC-LC units at 1024 samples/unit;
    // allow encoder padding and keep a bounded single-track muxer index per owner.
    public static final int PCM_M4A_MAX_SAMPLES = 20 * 1024;
    public static final long PCM_M4A_STATE_BYTES = MAX_RUNNING * (128 * 1024L + PCM_M4A_MAX_SAMPLES * 128L);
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
