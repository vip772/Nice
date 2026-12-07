import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.config.*;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Real ConfigStore/codec/archive; file and SQLite boundaries are the restore runner's doubles. */
public final class RestoreValidationChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static byte[] backup(ConfigSchema schema, Map<String, Object> values, boolean zip) throws Exception {
        if (!zip) return ConfigCodec.encode(schema, values, true);
        var output = new ByteArrayOutputStream();
        PaymentBackupArchive.write(schema, values, Map.of(), output);
        return output.toByteArray();
    }
    private static Map<String, String> mediaBytes(Path root) throws Exception {
        var result = new TreeMap<String, String>();
        Path directory = root.resolve("payment-media");
        if (Files.isDirectory(directory)) try (var stream = Files.list(directory)) {
            for (Path file : stream.toList()) result.put(file.getFileName().toString(),
                    HexFormat.of().formatHex(Files.readAllBytes(file)));
        }
        return result;
    }
    private static void reject(ConfigStore store, Path root, byte[] bytes, String reason) throws Exception {
        var before = store.read();
        byte[] persisted = Files.readAllBytes(root.resolve("nice-config-v2.bin"));
        var media = mediaBytes(root);
        try {
            store.restore(new ByteArrayInputStream(bytes));
            throw new AssertionError("Invalid payment presence accepted: " + reason);
        } catch (IOException expected) { }
        check(before.equals(store.read()), "Rejected restore changed effective configuration");
        check(Arrays.equals(persisted, Files.readAllBytes(root.resolve("nice-config-v2.bin"))),
                "Rejected restore changed committed bytes");
        check(media.equals(mediaBytes(root)), "Rejected restore changed existing media");
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("nice-presence-restore-");
        try {
            var context = new android.content.Context(root.toFile());
            var store = new ConfigStore(context);
            var schema = ConfigStore.SCHEMA;
            store.update(ConfigSchema.LOGGING_ENABLED.id(), true);
            store.updateAll(AutoRedPacketSettings.patch(store.read(), Map.of(
                    "hb_auto_enable", true, "hb_reply_text", "preserve original")));
            Path mediaDirectory = Files.createDirectories(root.resolve("payment-media"));
            byte[] oldMedia = "existing immutable attachment".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            String id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(oldMedia)) + ".png";
            Files.write(mediaDirectory.resolve(id), oldMedia);
            store.update(HomeExtensionSettings.HOME_EXTENSION_PHOTO.id(), "nice-media:" + id);
            var wrongKeys = new ArrayList<SettingKey<?>>(schema.keys());
            wrongKeys.removeIf(k -> k.id().equals(RedPacketDetailsSettings.ENABLED.id()));
            wrongKeys.add(new SettingKey<>(RedPacketDetailsSettings.ENABLED.id(), RedPacketDetailsSettings.ID,
                    String.class, "invalid", 1, BackupPolicy.INCLUDE, value -> true));
            var wrongSchema = new ConfigSchema(wrongKeys);
            for (boolean zip : new boolean[] {false, true})
                reject(store, root, backup(wrongSchema, wrongSchema.defaults(), zip), "details illegal type");
            for (boolean zip : new boolean[] {false, true}) {
                for (Map.Entry<String, String> invalid : List.of(
                        Map.entry(AutoRedPacketSettings.PRESENT.id(), "hb_unknown"),
                        Map.entry(AutoRedPacketSettings.PRESENT.id(), "hb_stats_count"),
                        Map.entry(AutoRedPacketSettings.PRESENT.id(), "hb_auto_enable,"),
                        Map.entry(AutoTransferSettings.PRESENT.id(), "transfer_unknown"))) {
                    var values = new TreeMap<String, Object>(schema.defaults());
                    values.put(invalid.getKey(), invalid.getValue());
                    reject(store, root, backup(schema, values, zip), invalid + " zip=" + zip);
                }
            }
            for (boolean zip : new boolean[] {false, true}) {
                var values = new TreeMap<String, Object>(schema.defaults());
                values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_reply_group_items_v1", "")));
                values.putAll(AutoTransferSettings.patch(values, Map.of("transfer_reply_group_items_v1", "")));
                store.restore(new ByteArrayInputStream(backup(schema, values, zip)));
                check(AutoRedPacketSettings.snapshot(store.read()).contains("hb_reply_group_items_v1"),
                        "Explicit empty redpacket group reply became absent");
                check(AutoTransferSettings.snapshot(store.read()).containsKey("transfer_reply_group_items_v1"),
                        "Explicit empty transfer group reply became absent");
                var keys = new ArrayList<SettingKey<?>>(schema.keys());
                keys.add(new SettingKey<>("auto_redpacket.hb_wish_text", AutoRedPacketSettings.ID,
                        String.class, "", 1, BackupPolicy.INCLUDE, value -> value.length() <= 4096));
                var previous = new ConfigSchema(keys);
                var legacy = new TreeMap<String, Object>(previous.defaults());
                legacy.put(AutoRedPacketSettings.PRESENT.id(), "hb_reply_text,hb_wish_text");
                legacy.put("auto_redpacket.hb_wish_text", "retired wish");
                legacy.put("auto_redpacket.hb_reply_text", "retained reply");
                store.restore(new ByteArrayInputStream(backup(previous, legacy, zip)));
                var migrated = store.read();
                check(!migrated.containsKey("auto_redpacket.hb_wish_text"), "Retired wish persisted");
                check(AutoRedPacketSettings.snapshot(migrated).getString("hb_reply_text", "").equals("retained reply"),
                        "Retired wish migration lost independent reply");
            }
            System.out.println("PASS actual ConfigStore raw/ZIP rejects unknown, wrong-policy and trailing presence before writes; non-default config/media preserved; explicit-empty and retired-wish migration retained");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }
}
