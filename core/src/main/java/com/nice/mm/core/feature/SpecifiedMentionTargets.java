package com.nice.mm.core.feature;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Persistent specified recipients. The account namespace precedes each exact per-group key. */
public final class SpecifiedMentionTargets {
    public static final String KEY_PREFIX = "hidden_mentions_targets_";
    public static final int CARRIER = 3;
    public static final int MAX_BYTES = 256 * 1024;
    private static final int MAX_GROUPS = 512;
    private final Map<String, String> rooms;

    private SpecifiedMentionTargets(Map<String, String> rooms) {
        this.rooms = Map.copyOf(rooms);
    }

    public static boolean active(boolean extension, boolean hidden, int carrier) {
        return extension && hidden && carrier == CARRIER;
    }

    public static boolean valid(String encoded) {
        try { decode(encoded); return true; }
        catch (IllegalArgumentException invalid) { return false; }
    }

    public static SpecifiedMentionTargets decode(String encoded) {
        if (encoded == null || encoded.length() > MAX_BYTES ||
                encoded.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Specified mention settings exceed capacity");
        Map<String, String> rooms = new TreeMap<>();
        if (!encoded.isEmpty()) for (String row : encoded.split("\n", MAX_GROUPS + 1)) {
            String[] fields = row.split("\t", 3);
            if (fields.length != 3 || !fields[1].startsWith(KEY_PREFIX))
                throw new IllegalArgumentException("Invalid specified mention entry");
            String key = key(fields[0], fields[1].substring(KEY_PREFIX.length()));
            List<String> ids = normalize(List.of(fields[2].split(",", MentionPolicy.MAX_RECIPIENTS + 1)), fields[0]);
            if (ids.isEmpty() || !String.join(",", ids).equals(fields[2]) || rooms.size() == MAX_GROUPS ||
                    rooms.putIfAbsent(key, fields[2]) != null)
                throw new IllegalArgumentException("Invalid specified mention list");
        }
        return new SpecifiedMentionTargets(rooms);
    }

    public boolean isEmpty() { return rooms.isEmpty(); }

    public List<String> get(String account, String talker) {
        String ids = rooms.get(key(account, talker));
        return ids == null ? List.of() : List.of(ids.split(",", -1));
    }

    public String updated(String account, String talker, Collection<String> ids) {
        String key = key(account, talker);
        List<String> saved = normalize(ids, account);
        Map<String, String> next = new TreeMap<>(rooms);
        if (saved.isEmpty()) next.remove(key);
        else next.put(key, String.join(",", saved));
        if (next.size() > MAX_GROUPS) throw new IllegalArgumentException("Too many specified mention groups");
        StringBuilder encoded = new StringBuilder();
        for (var entry : next.entrySet()) {
            if (encoded.length() > 0) encoded.append('\n');
            encoded.append(entry.getKey()).append('\t').append(entry.getValue());
        }
        String result = encoded.toString();
        if (result.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Specified mention settings exceed capacity");
        return result;
    }

    /** A missing or stale member cache must not be treated as proof that everyone left. */
    public static List<String> current(List<String> saved, Set<String> members) {
        if (members == null || saved.isEmpty()) return saved;
        var filtered = new java.util.ArrayList<String>();
        for (String id : saved) if (members.contains(id)) filtered.add(id);
        return List.copyOf(filtered);
    }

    public static boolean isRoom(String talker) {
        return talker != null && talker.endsWith("@chatroom") && talker.length() > "@chatroom".length()
                && MentionPolicy.validId(talker);
    }

    private static String key(String account, String talker) {
        if (account == null || !MentionPolicy.validId(account) || !isRoom(talker))
            throw new IllegalArgumentException("Invalid specified mention context");
        return account + '\t' + KEY_PREFIX + talker;
    }

    private static List<String> normalize(Collection<String> ids, String account) {
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (String raw : ids) {
            if (raw == null) continue;
            String id = raw.strip();
            if (id.isEmpty() || id.equals(account)) continue;
            if (!MentionPolicy.validId(id) || id.equalsIgnoreCase("notify@all") ||
                    id.equalsIgnoreCase("announcement@all") || id.equalsIgnoreCase("all") ||
                    id.equalsIgnoreCase("@all")) throw new IllegalArgumentException("Invalid specified member");
            ordered.add(id);
            if (ordered.size() > MentionPolicy.MAX_RECIPIENTS)
                throw new IllegalArgumentException("Too many specified mention members");
        }
        return List.copyOf(ordered);
    }
}
