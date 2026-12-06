package com.nice.mm.core;

import com.nice.mm.core.config.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/** Exercises the production reader/writer with different registered schemas. */
public final class ConfigForwardChecks {
    private static int assertions;
    private static final SettingKey<Boolean> OLD = key("existing.enabled", Boolean.class, false, BackupPolicy.INCLUDE);
    private static final SettingKey<Boolean> NEW = key("future.enabled", Boolean.class, false, BackupPolicy.INCLUDE);
    private static final SettingKey<Integer> COUNT = new SettingKey<>("future.count", "future", Integer.class, 3, 1,
            BackupPolicy.INCLUDE, value -> value >= 0 && value <= 10);
    private static final SettingKey<String> TEXT = key("future.text", String.class, "", BackupPolicy.INCLUDE);
    private static final SettingKey<String> SECRET = key("future.secret", String.class, "", BackupPolicy.EXCLUDE_SENSITIVE);
    private static final SettingKey<String> LOCAL = key("future.local", String.class, "", BackupPolicy.EXCLUDE_EPHEMERAL);
    private static <T> SettingKey<T> key(String id, Class<T> type, T value, BackupPolicy policy) {
        return new SettingKey<>(id, "test", type, value, 1, policy, ignored -> true);
    }
    private static void check(boolean condition) { assertions++; if (!condition) throw new AssertionError("check " + assertions); }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void reject(Action action) throws Exception {
        assertions++;
        try { action.run(); } catch (IOException | IllegalArgumentException expected) { return; }
        throw new AssertionError("Expected rejection " + assertions);
    }
    private record Entry(String id, int policy, int type, Object value) { }
    private static byte[] raw(int format, int mode, int count, Entry... entries) throws Exception {
        var buffer = new ByteArrayOutputStream();
        var out = new DataOutputStream(buffer);
        out.writeInt(0x4e494345); out.writeInt(format); out.writeByte(mode); out.writeInt(count);
        for (Entry entry : entries) {
            out.writeUTF(entry.id()); if (format >= 3) out.writeByte(entry.policy()); out.writeByte(entry.type());
            switch (entry.type()) {
                case 1 -> out.writeByte((Integer) entry.value());
                case 2 -> out.writeInt((Integer) entry.value());
                case 3 -> {
                    if (format == 1) out.writeUTF((String) entry.value());
                    else { byte[] bytes = entry.value() instanceof byte[] b ? b : ((String) entry.value()).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        out.writeInt(bytes.length); out.write(bytes); }
                }
                default -> { }
            }
        }
        byte[] payload = buffer.toByteArray(); buffer.write(MessageDigest.getInstance("SHA-256").digest(payload));
        return buffer.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        var old = new ConfigSchema(List.of(OLD));
        var newer = new ConfigSchema(List.of(OLD, NEW, COUNT, TEXT, SECRET, LOCAL));
        for (boolean backup : List.of(false, true)) for (boolean enabled : List.of(false, true)) {
            var original = new TreeMap<String,Object>(newer.defaults());
            original.put(OLD.id(), true); original.put(NEW.id(), enabled); original.put(COUNT.id(), 7);
            original.put(TEXT.id(), "规则与名单\u0000😀"); original.put(SECRET.id(), "private-test-value"); original.put(LOCAL.id(), "local-test-value");
            byte[] saved = ConfigCodec.encode(newer, original, backup);
            var olderRead = old.validate(ConfigCodec.decode(old, saved, backup));
            check(Boolean.TRUE.equals(olderRead.get(OLD.id())));
            check(!(olderRead.get(NEW.id()) instanceof Boolean));
            check(!olderRead.toString().contains("private-test-value"));
            check(old.knownValues(olderRead).keySet().equals(Set.of(OLD.id())));
            var edited = new TreeMap<>(olderRead); edited.put(OLD.id(), false);
            var upgraded = ConfigCodec.decode(newer, ConfigCodec.encode(old, edited, backup), backup);
            check(Boolean.FALSE.equals(upgraded.get(OLD.id())));
            check(Boolean.valueOf(enabled).equals(upgraded.get(NEW.id())));
            check(Integer.valueOf(7).equals(upgraded.get(COUNT.id())));
            check(original.get(TEXT.id()).equals(upgraded.get(TEXT.id())));
            check((backup ? "" : original.get(SECRET.id())).equals(upgraded.get(SECRET.id())));
            check((backup ? "" : original.get(LOCAL.id())).equals(upgraded.get(LOCAL.id())));
            // Replacement, reset and import retain fields an older version cannot edit.
            var reset = old.preserveUnknown(olderRead, old.defaults());
            var restored = ConfigCodec.decode(newer, ConfigCodec.encode(old, reset, backup), backup);
            check(Boolean.FALSE.equals(restored.get(OLD.id())));
            check(Boolean.valueOf(enabled).equals(restored.get(NEW.id())));
            check(Integer.valueOf(7).equals(restored.get(COUNT.id())));
            check(original.get(TEXT.id()).equals(restored.get(TEXT.id())));
            // Even a local opaque secret must be excluded by an older backup writer.
            var exported = ConfigCodec.decode(newer, ConfigCodec.encode(old, olderRead, true), true);
            check("".equals(exported.get(SECRET.id())) && "".equals(exported.get(LOCAL.id())));
        }
        reject(() -> old.validate(Map.of(NEW.id(), true)));
        var yes = new Entry(OLD.id(), 0, 1, 1);
        for (int format : List.of(1, 2)) {
            check(Boolean.TRUE.equals(ConfigCodec.decode(old, raw(format, 0, 1, yes), false).get(OLD.id())));
            reject(() -> ConfigCodec.decode(old, raw(format, 0, 1, new Entry(NEW.id(), 0, 1, 1)), false));
        }
        for (byte[] invalid : List.of(
                raw(4, 0, 0), raw(3, 2, 0), raw(3, 0, -1), raw(3, 0, 8193),
                raw(3, 0, 2, yes, yes), raw(3, 0, 1, new Entry("INVALID", 0, 1, 1)),
                raw(3, 0, 1, new Entry(NEW.id(), 3, 1, 1)),
                raw(3, 1, 1, new Entry(NEW.id(), 2, 1, 1)),
                raw(3, 0, 1, new Entry(OLD.id(), 1, 1, 1)),
                raw(3, 0, 1, new Entry(NEW.id(), 0, 1, 2)),
                raw(3, 0, 1, new Entry(NEW.id(), 0, 99, 0)),
                raw(3, 0, 1, new Entry(TEXT.id(), 0, 3, new byte[]{(byte)0xc3})),
                raw(3, 0, 1, new Entry(COUNT.id(), 0, 2, 11)),
                raw(3, 0, 1, new Entry(OLD.id(), 0, 2, 1)))) {
            reject(() -> ConfigCodec.decode(newer, invalid, invalid[8] == 1));
        }
        byte[] valid = ConfigCodec.encode(old, old.defaults(), false);
        valid[valid.length - 1] ^= 1;
        reject(() -> ConfigCodec.decode(old, valid, false));
        reject(() -> ConfigCodec.decode(old, new byte[ConfigCodec.MAX_BYTES + 1], false));
        reject(() -> ConfigCodec.readBounded(new ByteArrayInputStream(new byte[ConfigCodec.MAX_BYTES + 1])));
        reject(() -> ConfigCodec.encode(newer, Map.of(TEXT.id(), "x".repeat(ConfigCodec.MAX_BYTES)), false));
        reject(() -> ConfigCodec.encode(newer, Map.of(TEXT.id(), "\ud800"), false));
        // Filling defaults must not push a valid-looking incoming count past the schema limit.
        var keys = new ArrayList<SettingKey<?>>();
        for (int i = 0; i < ConfigSchema.MAX_SETTINGS; i++) keys.add(key("capacity.k" + i, Boolean.class, false, BackupPolicy.INCLUDE));
        var full = new ConfigSchema(keys);
        byte[] fullBytes = ConfigCodec.encode(full, full.defaults(), false);
        check(ConfigCodec.decode(full, fullBytes, false).size() == ConfigSchema.MAX_SETTINGS);
        reject(() -> ConfigCodec.decode(old, fullBytes, false));
        // A current/legacy fallback must not silently erase invalid known settings.
        reject(() -> ConfigCodec.decodeCurrentOrLegacy(raw(3, 0, 1, new Entry("disable_hot_update.enabled", 0, 2, 1)), false));
        check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(ConfigSchema.legacy(), ConfigSchema.legacy().defaults(), false), false).equals(ConfigSchema.standard().defaults()));
        System.out.println("PASS configuration forward compatibility " + assertions + " assertions");
    }
}
