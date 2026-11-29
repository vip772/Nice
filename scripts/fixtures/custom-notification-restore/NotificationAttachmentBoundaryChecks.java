import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.CustomNotificationSettings;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.config.PaymentBackupArchive;
import com.nice.mm.runtime.config.PaymentMediaStore;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Real config/media/archive entry points with restore-owned Android audio/disk doubles. */
public final class NotificationAttachmentBoundaryChecks {
    private static int checks;
    private static final List<SettingKey<String>> TEXT = List.of(CustomNotificationSettings.RULES,
            CustomNotificationSettings.DEFAULT_PRIVATE, CustomNotificationSettings.DEFAULT_GROUP,
            CustomNotificationSettings.DEFAULT_OFFICIAL);
    private interface Attempt { void run() throws Exception; }
    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
    private static void refuses(Attempt action, ConfigStore store, Map<String, Object> before, String label) throws Exception {
        try { action.run(); throw new AssertionError(label + " accepted"); }
        catch (IOException expected) { check(store.read().equals(before), label + " changed existing configuration"); }
    }
    private static String id(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)) + ".ogg";
    }
    private static String text(SettingKey<String> key, String reference) {
        String fields = "\"enabled\":false,\"ringtone\":\"" + reference + "\"";
        return key == CustomNotificationSettings.RULES ? "[{\"talker\":\"friend\"," + fields + "}]" : "{" + fields + "}";
    }
    private static Map<String, Object> values(SettingKey<String> key, String reference) {
        var values = new TreeMap<String, Object>(ConfigStore.SCHEMA.defaults());
        values.put(key.id(), text(key, reference));
        return values;
    }
    private static byte[] archive(Map<String, Object> values, String id, Path source) throws Exception {
        var output = new ByteArrayOutputStream();
        PaymentBackupArchive.write(ConfigStore.SCHEMA, values, Map.of(id, source.toFile()), output);
        return output.toByteArray();
    }
    private static Set<String> mediaNames(Path files) throws IOException {
        Path directory = files.resolve("payment-media");
        if (!Files.isDirectory(directory)) return Set.of();
        try (var entries = Files.list(directory)) {
            return entries.map(path -> path.getFileName().toString()).collect(java.util.stream.Collectors.toSet());
        }
    }
    private static void checkStagingClean(Path files) throws IOException {
        try (var entries = Files.list(files.resolve("cache"))) {
            check(entries.noneMatch(path -> path.getFileName().toString().startsWith("payment-restore-")), "rejected archive staging left behind");
        }
    }
    private static void rejectedTone(Path root, byte[] data, String label) throws Exception {
        Path files = root.resolve(label);
        var context = new android.content.Context(files.toFile());
        var store = new ConfigStore(context);
        var before = store.read();
        String id = id(data), reference = PaymentMediaStore.PREFIX + id;
        Path document = files.resolve("source.ogg"); Files.write(document, data);
        var media = new PaymentMediaStore(context);
        for (var key : TEXT) {
            var incoming = values(key, reference);
            var archive = archive(incoming, id, document);
            var priorFiles = mediaNames(files);
            refuses(() -> store.restore(new ByteArrayInputStream(archive)), store, before, label + " ZIP " + key.id());
            check(mediaNames(files).equals(priorFiles), label + " staged validation must precede publication");
            checkStagingClean(files);
        }
        // Install an immutable, hash-correct generic attachment without using the notification importer.
        Path staged = files.resolve("publish.ogg"); Files.write(staged, data); media.publish(id, staged.toFile());
        var priorFiles = mediaNames(files);
        for (var key : TEXT) {
            var incoming = values(key, reference);
            byte[] raw = ConfigCodec.encode(ConfigStore.SCHEMA, incoming, true);
            refuses(() -> store.restore(new ByteArrayInputStream(raw)), store, before, label + " non-ZIP " + key.id());
            refuses(() -> store.updateAll(Map.of(key.id(), incoming.get(key.id()), CustomNotificationSettings.ENABLED.id(), true)),
                    store, before, label + " ordinary save " + key.id());
            refuses(() -> store.updateCustomNotification(key, (String) before.get(key.id()), (String) incoming.get(key.id())),
                    store, before, label + " CAS save " + key.id());
            // A preexisting semantically valid config may refer to generic media. Export must refuse it too.
            Files.write(files.resolve("nice-config-v2.bin"), ConfigCodec.encode(ConfigStore.SCHEMA, incoming, false));
            var output = new ByteArrayOutputStream();
            refuses(() -> store.exportBackup(output), store, incoming, label + " export " + key.id());
            check(output.size() == 0, "invalid tone must be refused before writing any archive bytes");
            Files.write(files.resolve("nice-config-v2.bin"), ConfigCodec.encode(ConfigStore.SCHEMA, before, false));
            check(mediaNames(files).equals(priorFiles), label + " rejected update/export retains every existing attachment");
        }
        check(store.read().equals(before), label + " original setting baseline");
    }
    private static void maximumRoundTrip(Path root) throws Exception {
        Path files = root.resolve("maximum");
        var context = new android.content.Context(files.toFile());
        var store = new ConfigStore(context);
        byte[] data = new byte[(int) CustomNotificationSettings.MAX_RINGTONE_BYTES];
        data[0] = 'R'; data[1] = 'I'; data[2] = 'F'; data[3] = 'F';
        String id = id(data), reference = PaymentMediaStore.PREFIX + id;
        Path source = files.resolve("maximum.ogg"); Files.write(source, data);
        Map<String, Object> values = new TreeMap<>(ConfigStore.SCHEMA.defaults());
        values.put(CustomNotificationSettings.ENABLED.id(), true);
        for (var key : TEXT) values.put(key.id(), text(key, reference));
        store.restore(new ByteArrayInputStream(archive(values, id, source)));
        check(store.read().equals(values), "exact 5MiB restore accepts all disabled exact/template owners");
        var output = new ByteArrayOutputStream(); store.exportBackup(output);
        var freshContext = new android.content.Context(root.resolve("maximum-fresh").toFile());
        var fresh = new ConfigStore(freshContext);
        fresh.restore(new ByteArrayInputStream(output.toByteArray()));
        check(fresh.read().equals(values), "exact 5MiB export/fresh restore preserves all notification values");
        Path restored = new PaymentMediaStore(freshContext).resolve(id).toPath();
        check(Arrays.equals(Files.readAllBytes(restored), data), "exact 5MiB keeps every original byte");
        int opened = android.media.MediaExtractor.opened;
        Map<String, Object> notification = new TreeMap<>();
        for (var key : CustomNotificationSettings.ALL_SETTINGS) notification.put(key.id(), values.get(key.id()));
        fresh.updateAll(notification);
        check(android.media.MediaExtractor.opened == opened + 1, "same tone across four keys validates once per save");
        String current = (String) values.get(CustomNotificationSettings.RULES.id());
        check(fresh.updateCustomNotification(CustomNotificationSettings.RULES, current, current), "exact 5MiB CAS remains accepted");
        for (int failure = 0; failure < 4; failure++) {
            android.media.MediaExtractor.failSource = failure == 0;
            android.media.MediaExtractor.failFormat = failure == 1;
            android.media.MediaExtractor.failRelease = failure == 2;
            android.media.MediaExtractor.interruptSource = failure == 3;
            try {
                refuses(() -> fresh.update(CustomNotificationSettings.RULES.id(), current), fresh, values, "extractor failure " + failure);
            } finally {
                Thread.interrupted();
                android.media.MediaExtractor.failSource = android.media.MediaExtractor.failFormat = false;
                android.media.MediaExtractor.failRelease = android.media.MediaExtractor.interruptSource = false;
            }
        }
        check(android.media.MediaExtractor.opened == android.media.MediaExtractor.released, "all successful/failed/interrupted extractors release once");
        int beforeExternal = android.media.MediaExtractor.opened;
        var externalContext = new android.content.Context(root.resolve("external-system-tone").toFile());
        var external = new ConfigStore(externalContext);
        external.update(CustomNotificationSettings.RULES.id(), text(CustomNotificationSettings.RULES, "content://media/internal/audio/media/2"));
        external.exportBackup(new ByteArrayOutputStream());
        check(android.media.MediaExtractor.opened == beforeExternal, "external/system URIs keep source semantics without file attachment validation");
    }
    public static void main(String[] arguments) throws Exception {
        Path root = Path.of(System.getProperty("nice.attachment.files")); Files.createDirectories(root);
        byte[] oversized = new byte[(int) CustomNotificationSettings.MAX_RINGTONE_BYTES + 1];
        oversized[0] = 'R'; oversized[1] = 'I'; oversized[2] = 'F'; oversized[3] = 'F';
        rejectedTone(root, oversized, "5MiB-plus-one");
        rejectedTone(root, new byte[]{'N', 'O', 'N', 'E', 1, 2, 3}, "hash-correct-non-audio");
        maximumRoundTrip(root);
        check(android.media.MediaExtractor.opened == android.media.MediaExtractor.released, "no extractor leak across all cases");
        System.out.println("PASS actual notification attachment contract: exact5MiB/+1/hash-correct-non-audio; all4 disabled rule/template owners; ordinary/CAS/export/ZIP/non-ZIP atomic refusal; staged-before-publish and existing-media preservation; fresh full-byte round trip; extractor failure/cancellation/release and system URI compatibility; explicit audio ABI doubles; assertions=" + checks);
    }
}
