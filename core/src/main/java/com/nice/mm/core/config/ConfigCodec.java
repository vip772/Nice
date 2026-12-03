package com.nice.mm.core.config;

import com.nice.mm.core.feature.FloatingHomeBarSettings;
import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Bounded, checksummed binary format. Never uses Java object deserialization. */
public final class ConfigCodec {
    public static final int MAX_BYTES=1024*1024;
    private static final int MAGIC=0x4E494345;
    private ConfigCodec() { }
    public static byte[] encode(ConfigSchema schema, Map<String,?> input, boolean backup) throws IOException {
        Map<String,Object> values=schema.validate(input);
        Map<String,Object> selected=new TreeMap<>();
        for (SettingKey<?> key:schema.keys()) {
            if (!backup || key.backupPolicy()==BackupPolicy.INCLUDE) selected.put(key.id(),values.get(key.id()));
        }
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        try (DataOutputStream out=new DataOutputStream(buffer)) {
            out.writeInt(MAGIC); out.writeInt(2); out.writeBoolean(backup); out.writeInt(selected.size());
            for (Map.Entry<String,Object> item:selected.entrySet()) {
                out.writeUTF(item.getKey()); Object value=item.getValue();
                if (value instanceof Boolean) { out.writeByte(1); out.writeBoolean((Boolean)value); }
                else if (value instanceof Integer) { out.writeByte(2); out.writeInt((Integer)value); }
                else { out.writeByte(3); byte[] text=((String)value).getBytes(java.nio.charset.StandardCharsets.UTF_8); out.writeInt(text.length); out.write(text); }
            }
        }
        byte[] payload=buffer.toByteArray();
        if (payload.length+32>MAX_BYTES) throw new IOException("Configuration too large");
        buffer.write(digest(payload));
        return buffer.toByteArray();
    }
    public static Map<String,Object> decode(ConfigSchema schema, byte[] data, boolean backup) throws IOException {
        if (data.length<45 || data.length>MAX_BYTES) throw new IOException("Invalid configuration size");
        byte[] payload=Arrays.copyOf(data,data.length-32);
        if (!MessageDigest.isEqual(digest(payload),Arrays.copyOfRange(data,data.length-32,data.length)))
            throw new IOException("Checksum mismatch");
        Map<String,Object> values=new TreeMap<>();
        try (DataInputStream in=new DataInputStream(new ByteArrayInputStream(payload))) {
            int magic=in.readInt(); int version=in.readInt();
            if (magic!=MAGIC || (version!=1 && version!=2) || in.readBoolean()!=backup)
                throw new IOException("Unsupported format/version");
            int count=in.readInt();
            if (count<0 || count>ConfigSchema.MAX_SETTINGS) throw new IOException("Invalid entry count");
            for (int i=0;i<count;i++) {
                String id=in.readUTF(); int type=in.readUnsignedByte(); Object value;
                switch(type) {
                    case 1: value=in.readBoolean(); break;
                    case 2: value=in.readInt(); break;
                    case 3:
                        if(version==1) value=in.readUTF();
                        else {
                            int length=in.readInt();
                            if(length<0 || length>MAX_BYTES || length>in.available()) throw new IOException("Invalid string size");
                            byte[] text=new byte[length]; in.readFully(text);
                            try { value=java.nio.charset.StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(text)).toString(); }
                            catch(java.nio.charset.CharacterCodingException invalid) { throw new IOException("Invalid UTF-8",invalid); }
                        }
                        break;
                    default: throw new IOException("Unknown setting type");
                }
                if (values.put(id,value)!=null) throw new IOException("Duplicate setting");
            }
            if (in.read()!=-1) throw new IOException("Trailing data");
        }
        try {
            RetiredPaymentSettings.discard(schema, values);
            RetiredHomeBarSettings.discard(schema, values);
            RetiredGroupLeaveSettings.discard(schema, values);
            // Exact read-only compatibility: the old startup switch no longer controls execution.
            if (schema.keys().stream().anyMatch(key -> key.id().equals("script_plugins.order"))
                    && values.containsKey("script_plugins.run_on_start")) {
                if (!(values.remove("script_plugins.run_on_start") instanceof Boolean))
                    throw new IOException("Invalid retired plugin setting");
            }
            Map<String,Object> validated=schema.validate(values);
            validated = migrateMissingHomeBarCustomIcons(schema, values, validated);
            if (backup) {
                for (SettingKey<?> key:schema.keys()) {
                    if (key.backupPolicy()!=BackupPolicy.INCLUDE && values.containsKey(key.id()))
                        throw new IOException("Excluded setting in backup");
                }
            }
            return validated;
        } catch (IllegalArgumentException failure) { throw new IOException("Invalid configuration",failure); }
    }
    private static Map<String,Object> migrateMissingHomeBarCustomIcons(ConfigSchema schema,
            Map<String,Object> decoded, Map<String,Object> validated) {
        SettingKey<Boolean> customIcons = FloatingHomeBarSettings.CUSTOM_ICONS;
        if (schema.keys().stream().noneMatch(key -> key.id().equals(customIcons.id()))
                || decoded.containsKey(customIcons.id())) return validated;
        // The old schema applied stored appearance directly; retain it once when the switch is absent.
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

    /** Validate both formats completely; only explicitly retired settings are discarded. */
    public static Map<String,Object> decodeCurrentOrLegacy(byte[] data, boolean backup) throws IOException {
        try { return decode(ConfigSchema.standard(), data, backup); }
        catch (IOException currentFailure) {
            try { decode(ConfigSchema.legacy(), data, backup); }
            catch (IOException legacyFailure) { currentFailure.addSuppressed(legacyFailure); throw currentFailure; }
            return ConfigSchema.standard().defaults();
        }
    }
    public static byte[] readBounded(InputStream in) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] block=new byte[8192]; int n;
        while ((n=in.read(block))!=-1) {
            if (out.size()+n>MAX_BYTES) throw new IOException("Input too large");
            out.write(block,0,n);
        }
        return out.toByteArray();
    }
    private static byte[] digest(byte[] bytes) {
        try { return MessageDigest.getInstance("SHA-256").digest(bytes); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}