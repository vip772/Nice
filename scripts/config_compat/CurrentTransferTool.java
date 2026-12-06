package com.nice.mm.core.config;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Offline exchange only. All configuration validation and encoding use production code. */
public final class CurrentTransferTool {
    public static void main(String[] args) throws Exception {
        boolean backup = Boolean.parseBoolean(args[1]);
        var schema = ConfigSchema.standard();
        var target = new TreeMap<String,SettingKey<?>>();
        for (String line : Files.readAllLines(Path.of(args[2]))) {
            String[] parts = line.split("\t", -1);
            if (parts.length != 3) throw new IOException("Invalid target metadata");
            var key = schema.key(parts[0]);
            if (key == null || !key.type().getSimpleName().equals(parts[1]) || !key.backupPolicy().name().equals(parts[2])
                    || target.put(parts[0], key) != null) throw new IOException("Incompatible historical schema");
        }
        byte[] bytes;
        try (var input = Files.newInputStream(Path.of(args[3]))) { bytes = ConfigCodec.readBounded(input); }
        var original = ConfigCodec.decode(schema, bytes, backup);
        if (args[0].equals("prepare")) {
            var properties = new Properties();
            for (var entry : target.entrySet()) if (!backup || entry.getValue().backupPolicy() == BackupPolicy.INCLUDE)
                properties.setProperty(entry.getKey(), String.valueOf(original.get(entry.getKey())));
            try (var output = Files.newOutputStream(Path.of(args[4]))) { properties.store(output, null); }
        } else if (args[0].equals("restore")) {
            var properties = new Properties();
            try (var input = Files.newInputStream(Path.of(args[4]))) { properties.load(input); }
            var merged = new TreeMap<>(original);
            int expected = 0;
            for (var entry : target.entrySet()) {
                var key = entry.getValue();
                if (backup && key.backupPolicy() != BackupPolicy.INCLUDE) continue;
                expected++;
                String text = properties.getProperty(key.id());
                if (text == null) throw new IOException("Missing historical field");
                Object value;
                if (key.type() == Boolean.class) {
                    if (!text.equals("true") && !text.equals("false")) throw new IOException("Invalid boolean");
                    value = Boolean.valueOf(text);
                } else if (key.type() == Integer.class) value = Integer.valueOf(text);
                else value = text;
                if (!key.accepts(value)) throw new IOException("Invalid historical value");
                merged.put(key.id(), value);
            }
            if (properties.size() != expected) throw new IOException("Unexpected historical field");
            Files.write(Path.of(args[5]), ConfigCodec.encode(schema, merged, backup));
        } else throw new IOException("Unsupported action");
    }
}
