package com.nice.mm.core.config;

import com.nice.mm.core.feature.FloatingHomeBarSettings;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Bounded, checksummed binary format. Format 3 carries the backup policy of every field. */
public final class ConfigCodec {
    public static final int MAX_BYTES = 1024 * 1024;
    public static final int FORMAT = 3;
    private static final int MAGIC = 0x4E494345;
    private ConfigCodec() { }

    public static byte[] encode(ConfigSchema schema, Map<String,?> input, boolean backup) throws IOException {
        Map<String,Object> values = schema.validate(input);
        Map<String,Object> selected = new TreeMap<>();
        for (var entry : values.entrySet()) {
            SettingKey<?> key = schema.key(entry.getKey());
            BackupPolicy policy = key == null ? ((ForwardSetting) entry.getValue()).policy() : key.backupPolicy();
            if (!backup || policy == BackupPolicy.INCLUDE) selected.put(entry.getKey(), entry.getValue());
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new OutputStream() {
            private int count;
            @Override public void write(int value) throws IOException {
                if (count == MAX_BYTES - 32) throw new IOException("Configuration too large");
                buffer.write(value); count++;
            }
            @Override public void write(byte[] bytes, int offset, int length) throws IOException {
                if (length > MAX_BYTES - 32 - count) throw new IOException("Configuration too large");
                buffer.write(bytes, offset, length); count += length;
            }
        })) {
            out.writeInt(MAGIC); out.writeInt(FORMAT); out.writeBoolean(backup); out.writeInt(selected.size());
            for (var entry : selected.entrySet()) {
                out.writeUTF(entry.getKey());
                Object value = entry.getValue();
                SettingKey<?> key = schema.key(entry.getKey());
                BackupPolicy policy;
                if (value instanceof ForwardSetting forward) { value = forward.value(); policy = forward.policy(); }
                else policy = Objects.requireNonNull(key).backupPolicy();
                out.writeByte(policyCode(policy));
                if (value instanceof Boolean flag) { out.writeByte(1); out.writeBoolean(flag); }
                else if (value instanceof Integer integer) { out.writeByte(2); out.writeInt(integer); }
                else {
                    String text = (String) value;
                    if (text.length() > MAX_BYTES) throw new IOException("Configuration string too large");
                    ByteBuffer encoded;
                    try {
                        encoded = StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT)
                                .onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(text));
                    } catch (CharacterCodingException invalid) { throw new IOException("Invalid text encoding", invalid); }
                    out.writeByte(3); out.writeInt(encoded.remaining());
                    out.write(encoded.array(), encoded.arrayOffset() + encoded.position(), encoded.remaining());
                }
            }
        }
        byte[] payload = buffer.toByteArray();
        buffer.write(digest(payload));
        return buffer.toByteArray();
    }

    public static Map<String,Object> decode(ConfigSchema schema, byte[] data, boolean backup) throws IOException {
        return decode(schema, data, backup, true);
    }

    private static Map<String,Object> decode(ConfigSchema schema, byte[] data, boolean backup,
                                              boolean allowForward) throws IOException {
        if (data.length < 45 || data.length > MAX_BYTES) throw new IOException("Invalid configuration size");
        byte[] payload = Arrays.copyOf(data, data.length - 32);
        if (!MessageDigest.isEqual(digest(payload), Arrays.copyOfRange(data, data.length - 32, data.length)))
            throw new IOException("Checksum mismatch");
        Map<String,Object> values = new TreeMap<>();
        Map<String,BackupPolicy> policies = new HashMap<>();
        int version;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            int magic = in.readInt(); version = in.readInt();
            if (magic != MAGIC || (version != 1 && version != 2 && version != FORMAT) || readFlag(in) != backup)
                throw new IOException("Unsupported format/version");
            int count = in.readInt();
            if (count < 0 || count > ConfigSchema.MAX_SETTINGS) throw new IOException("Invalid entry count");
            for (int i = 0; i < count; i++) {
                String id = in.readUTF();
                if (!ConfigSchema.validId(id)) throw new IOException("Invalid setting identifier");
                BackupPolicy policy = version >= 3 ? policy(in.readUnsignedByte()) : null;
                SettingKey<?> key = schema.key(id);
                if (policy != null) {
                    if (backup && policy != BackupPolicy.INCLUDE) throw new IOException("Excluded setting in backup");
                    if (key != null && key.backupPolicy() != policy) throw new IOException("Setting policy mismatch");
                    policies.put(id, policy);
                }
                int type = in.readUnsignedByte();
                Object value;
                switch (type) {
                    case 1: value = readFlag(in); break;
                    case 2: value = in.readInt(); break;
                    case 3:
                        if (version == 1) value = in.readUTF();
                        else {
                            int length = in.readInt();
                            if (length < 0 || length > MAX_BYTES || length > in.available()) throw new IOException("Invalid string size");
                            byte[] text = new byte[length]; in.readFully(text);
                            try {
                                value = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(text)).toString();
                            } catch (CharacterCodingException invalid) { throw new IOException("Invalid UTF-8", invalid); }
                        }
                        break;
                    default: throw new IOException("Unknown setting type");
                }
                if (values.put(id, value) != null) throw new IOException("Duplicate setting");
            }
            if (in.read() != -1) throw new IOException("Trailing data");
        }
        try {
            RetiredPaymentSettings.discard(schema, values);
            RetiredHomeBarSettings.discard(schema, values);
            RetiredGroupLeaveSettings.discard(schema, values);
            if (schema.key("script_plugins.order") != null && values.containsKey("script_plugins.run_on_start")) {
                if (!(values.remove("script_plugins.run_on_start") instanceof Boolean))
                    throw new IOException("Invalid retired plugin setting");
            }
            // Only format 3 declares enough metadata to preserve an unknown field safely.
            if (version == FORMAT && allowForward) {
                for (var entry : values.entrySet()) if (schema.key(entry.getKey()) == null)
                    entry.setValue(new ForwardSetting(entry.getValue(), policies.get(entry.getKey())));
            }
            Map<String,Object> validated = schema.validate(values);
            validated = migrateMissingHomeBarCustomIcons(schema, values, validated);
            if (backup) {
                for (SettingKey<?> key : schema.keys()) {
                    if (key.backupPolicy() != BackupPolicy.INCLUDE && values.containsKey(key.id()))
                        throw new IOException("Excluded setting in backup");
                }
            }
            return validated;
        } catch (IllegalArgumentException failure) { throw new IOException("Invalid configuration", failure); }
    }

    private static boolean readFlag(DataInputStream input) throws IOException {
        int flag = input.readUnsignedByte();
        if (flag > 1) throw new IOException("Invalid boolean");
        return flag == 1;
    }
    private static int policyCode(BackupPolicy policy) {
        return switch (policy) {
            case INCLUDE -> 0;
            case EXCLUDE_EPHEMERAL -> 1;
            case EXCLUDE_SENSITIVE -> 2;
        };
    }
    private static BackupPolicy policy(int code) throws IOException {
        return switch (code) {
            case 0 -> BackupPolicy.INCLUDE;
            case 1 -> BackupPolicy.EXCLUDE_EPHEMERAL;
            case 2 -> BackupPolicy.EXCLUDE_SENSITIVE;
            default -> throw new IOException("Unsupported backup policy");
        };
    }
    private static Map<String,Object> migrateMissingHomeBarCustomIcons(ConfigSchema schema,
            Map<String,Object> decoded, Map<String,Object> validated) {
        SettingKey<Boolean> customIcons = FloatingHomeBarSettings.CUSTOM_ICONS;
        if (schema.key(customIcons.id()) == null || decoded.containsKey(customIcons.id())) return validated;
        for (FloatingHomeBarSettings.Slot slot : FloatingHomeBarSettings.SLOTS) {
            if ((decoded.containsKey(slot.icon().id())
                    && !Objects.equals(validated.get(slot.icon().id()), slot.icon().defaultValue()))
                    || (decoded.containsKey(slot.label().id())
                    && !Objects.equals(validated.get(slot.label().id()), slot.label().defaultValue()))) {
                Map<String,Object> migrated = new TreeMap<>(validated);
                migrated.put(customIcons.id(), Boolean.TRUE);
                return Collections.unmodifiableMap(migrated);
            }
        }
        return validated;
    }

    public static Map<String,Object> decodeRetiredLegacy(byte[] data, boolean backup) throws IOException {
        return decode(ConfigSchema.legacy(), data, backup, false);
    }

    /** The retired sample schema stays strict, so a failed current value can never reset to defaults. */
    public static Map<String,Object> decodeCurrentOrLegacy(byte[] data, boolean backup) throws IOException {
        IOException legacyFailure;
        try { decode(ConfigSchema.legacy(), data, backup, false); return ConfigSchema.standard().defaults(); }
        catch (IOException failure) { legacyFailure = failure; }
        try { return decode(ConfigSchema.standard(), data, backup); }
        catch (IOException currentFailure) { currentFailure.addSuppressed(legacyFailure); throw currentFailure; }
    }
    public static byte[] readBounded(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] block = new byte[8192]; int n;
        while ((n = in.read(block)) != -1) {
            if (out.size() + n > MAX_BYTES) throw new IOException("Input too large");
            out.write(block, 0, n);
        }
        return out.toByteArray();
    }
    private static byte[] digest(byte[] bytes) {
        try { return MessageDigest.getInstance("SHA-256").digest(bytes); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}