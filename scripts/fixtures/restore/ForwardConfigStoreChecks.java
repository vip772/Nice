import com.nice.mm.core.config.*;
import com.nice.mm.runtime.config.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Production ConfigStore, Codec, archive and media owner; Android and SQLite are explicit doubles. */
public final class ForwardConfigStoreChecks {
    private static int assertions;
    private static void check(boolean value) { assertions++; if (!value) throw new AssertionError("forward store " + assertions); }
    private static final SettingKey<Boolean> FUTURE = key("future.enabled", Boolean.class, false, BackupPolicy.INCLUDE);
    private static final SettingKey<String> TEXT = key("future.rules", String.class, "", BackupPolicy.INCLUDE);
    private static final SettingKey<String> SECRET = key("future.secret", String.class, "", BackupPolicy.EXCLUDE_SENSITIVE);
    private static final SettingKey<String> LOCAL = key("future.local", String.class, "", BackupPolicy.EXCLUDE_EPHEMERAL);
    private static <T> SettingKey<T> key(String id, Class<T> type, T value, BackupPolicy policy) {
        return new SettingKey<>(id, "future", type, value, 1, policy, ignored -> true);
    }
    private static Map<String,Object> upgrade(ConfigSchema schema, Map<String,Object> values) throws Exception {
        return ConfigCodec.decode(schema, ConfigCodec.encode(ConfigStore.SCHEMA, values, false), false);
    }
    private static void retained(ConfigSchema schema, ConfigStore store, boolean enabled) throws Exception {
        var values = upgrade(schema, store.read());
        check(Boolean.valueOf(enabled).equals(values.get(FUTURE.id())));
        check("规则与名单".equals(values.get(TEXT.id())));
        check("private-test".equals(values.get(SECRET.id())));
        check("local-test".equals(values.get(LOCAL.id())));
    }
    public static void main(String[] args) throws Exception {
        var keys = new ArrayList<SettingKey<?>>(ConfigStore.SCHEMA.keys());
        keys.addAll(List.of(FUTURE, TEXT, SECRET, LOCAL));
        var newer = new ConfigSchema(keys);
        for (boolean enabled : List.of(false, true)) {
            Path root = Files.createTempDirectory("forward-store-check-");
            try {
                var context = new android.content.Context(root.toFile());
                var store = new ConfigStore(context);
                var original = new TreeMap<>(newer.defaults());
                original.put(FUTURE.id(), enabled); original.put(TEXT.id(), "规则与名单");
                original.put(SECRET.id(), "private-test"); original.put(LOCAL.id(), "local-test");
                Path disk = root.resolve("nice-config-v2.bin");
                Files.write(disk, ConfigCodec.encode(newer, original, false));
                retained(newer, store, enabled);
                store.update(ConfigSchema.LOGGING_ENABLED.id(), true);
                check(Boolean.TRUE.equals(store.read().get(ConfigSchema.LOGGING_ENABLED.id())));
                retained(newer, store, enabled);
                store.reset();
                check(Boolean.FALSE.equals(store.read().get(ConfigSchema.LOGGING_ENABLED.id())));
                retained(newer, store, enabled);
                var host = ConfigCodec.decode(newer, store.hostSnapshot().getByteArray("config"), true);
                check(Boolean.FALSE.equals(host.get(FUTURE.id())) && "".equals(host.get(TEXT.id())));
                check("".equals(host.get(SECRET.id())));
                var payment = ConfigCodec.decode(newer, store.paymentSnapshot().getByteArray("config"), false);
                check(Boolean.FALSE.equals(payment.get(FUTURE.id())) && "".equals(payment.get(SECRET.id())));
                // Older backup export retains INCLUDE future fields, excludes future secrets/runtime fields.
                var backup = new ByteArrayOutputStream(); store.exportBackup(backup);
                Path staging = Files.createTempDirectory(root, "staging-");
                var restored = PaymentBackupArchive.read(newer, new ByteArrayInputStream(backup.toByteArray()), staging.toFile());
                check(Boolean.valueOf(enabled).equals(restored.configuration().get(FUTURE.id())));
                check("规则与名单".equals(restored.configuration().get(TEXT.id())));
                check("".equals(restored.configuration().get(SECRET.id())) && "".equals(restored.configuration().get(LOCAL.id())));
                store.restore(new ByteArrayInputStream(ConfigCodec.encode(ConfigStore.SCHEMA, ConfigStore.SCHEMA.defaults(), true)));
                retained(newer, store, enabled);
                // ZIP restore with no knowledge of the future field must retain current opaque values too.
                var oldZip = new ByteArrayOutputStream();
                PaymentBackupArchive.write(ConfigStore.SCHEMA, ConfigStore.SCHEMA.defaults(), Map.of(), oldZip);
                store.restore(new ByteArrayInputStream(oldZip.toByteArray()));
                retained(newer, store, enabled);
                // Invalid read/write never overwrites disk with defaults.
                byte[] corrupt = Files.readAllBytes(disk); corrupt[corrupt.length - 1] ^= 1; Files.write(disk, corrupt);
                try { store.reset(); throw new AssertionError("corrupt file reset"); } catch (IOException expected) { }
                check(Arrays.equals(corrupt, Files.readAllBytes(disk)));
                Files.write(disk, ConfigCodec.encode(newer, original, false));
                // Existing SQLite-authoritative blob preserves fields through updates/replacement.
                Files.createFile(root.resolve(PaymentAmountStore.NAME));
                PaymentAmountStore.configuration = null;
                retained(newer, store, enabled); // Database exists, file remains authoritative until first commit.
                store.update(ConfigSchema.LOGGING_ENABLED.id(), true);
                retained(newer, store, enabled);
                store.reset();
                retained(newer, store, enabled);
                byte[] before = PaymentAmountStore.configuration.clone();
                PaymentAmountStore.failReplace = true;
                try { store.update(ConfigSchema.LOGGING_ENABLED.id(), true); throw new AssertionError("SQL failure accepted"); }
                catch (IOException expected) { }
                finally { PaymentAmountStore.failReplace = false; }
                check(Arrays.equals(before, PaymentAmountStore.configuration));
            } finally {
                PaymentAmountStore.configuration = null;
                try (var paths = Files.walk(root)) { for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path); }
            }
        }
        Path migration = Files.createTempDirectory("legacy-forward-migration-");
        try {
            var store = new ConfigStore(new android.content.Context(migration.toFile()));
            Path legacy = migration.resolve("nice-config-v1.bin");
            Path current = migration.resolve("nice-config-v2.bin");
            // A future document under the retired filename must never trigger a reset migration.
            var future = new TreeMap<String,Object>(newer.defaults());
            future.put(TEXT.id(), "规则与名单");
            byte[] invalidLegacy = ConfigCodec.encode(newer, future, false);
            Files.write(legacy, invalidLegacy);
            try { store.read(); throw new AssertionError("non-legacy data reset"); } catch (IOException expected) { }
            check(Arrays.equals(invalidLegacy, Files.readAllBytes(legacy)) && !Files.exists(current));
            // Real retired format-1 fixture: module.enabled=true. Migration keeps its historical semantics.
            var bytes = new ByteArrayOutputStream();
            try (var output = new DataOutputStream(bytes)) {
                output.writeInt(0x4e494345); output.writeInt(1); output.writeBoolean(false); output.writeInt(1);
                output.writeUTF("module.enabled"); output.writeByte(1); output.writeBoolean(true);
            }
            byte[] payload = bytes.toByteArray();
            bytes.write(java.security.MessageDigest.getInstance("SHA-256").digest(payload));
            Files.write(legacy, bytes.toByteArray());
            android.util.AtomicFile.fail = true;
            try { store.read(); throw new AssertionError("failed migration accepted"); } catch (IOException expected) { }
            finally { android.util.AtomicFile.fail = false; }
            check(Arrays.equals(bytes.toByteArray(), Files.readAllBytes(legacy)) && !Files.exists(current));
            check(store.read().equals(ConfigStore.SCHEMA.defaults()));
            check(!Files.exists(legacy) && Files.exists(current));
            check(ConfigCodec.decode(ConfigStore.SCHEMA, Files.readAllBytes(current), false).equals(store.read()));
        } finally {
            try (var paths = Files.walk(migration)) { for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path); }
        }
        System.out.println("PASS ConfigStore forward storage/edits/reset/raw+ZIP restore/backup/host projection/failure preservation: " + assertions + " assertions; AtomicFile+SQLite doubles");
    }
}
