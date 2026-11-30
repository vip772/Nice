import android.graphics.BitmapFactory;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.runtime.config.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Real ConfigStore/PaymentMediaStore/archive/icon helper; PNG decode/Bitmap APIs are explicit deterministic doubles. */
public final class HomeBarIconRestoreChecks {
    interface Action { void run() throws Exception; }
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static byte[] image(int width, int height, int color) throws IOException {
        var bytes = new ByteArrayOutputStream(); var out = new DataOutputStream(bytes);
        out.write(new byte[] {(byte)137,80,78,71,13,10,26,10});
        out.writeInt(width); out.writeInt(height); out.writeInt(color); return bytes.toByteArray();
    }
    static String name(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)) + ".png";
    }
    static byte[] archive(Map<String,Object> values, Map<String,File> files) throws Exception {
        var output = new ByteArrayOutputStream();
        PaymentBackupArchive.write(ConfigStore.SCHEMA, values, files, output); return output.toByteArray();
    }
    static Map<String,Object> withIcons(Map<String,Object> base, List<String> refs) {
        var values = new TreeMap<String,Object>(base);
        for (var slot : FloatingHomeBarSettings.SLOTS) {
            values.put(slot.icon().id(), refs.get(slot.index()));
            values.put(slot.label().id(), "自定义" + slot.index());
        }
        return values;
    }
    static void rejected(ConfigStore store, byte[] backup, String reason) throws Exception {
        var before = store.read(); byte[] committed = Files.readAllBytes(storeFile(store));
        try { store.restore(new ByteArrayInputStream(backup)); throw new AssertionError("accepted " + reason); }
        catch (IOException expected) { }
        check(before.equals(store.read()), reason + " changed effective configuration");
        check(Arrays.equals(committed, Files.readAllBytes(storeFile(store))), reason + " changed persisted configuration");
    }
    static Path storeFile(ConfigStore store) throws Exception {
        var field = ConfigStore.class.getDeclaredField("file"); field.setAccessible(true);
        return ((android.util.AtomicFile)field.get(store)).getBaseFile().toPath();
    }
    static void removeTree(Path path) throws IOException {
        try (var walk = Files.walk(path)) { for (Path item : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(item); }
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("homebar-icon-restore-");
        try {
            var sourceContext = new android.content.Context(root.resolve("source-install").toFile());
            var sourceStore = new ConfigStore(sourceContext);
            var refs = new ArrayList<String>(); var ids = new TreeSet<String>();
            int color = 0x7f123456;
            for (int index = 0; index < FloatingHomeBarSettings.SLOTS.size(); index++) {
                byte[] input = image(513, 257, color + index);
                Path inputFile = root.resolve("icon-" + index + ".png"); Files.write(inputFile, input);
                String reference = HomeBarIconMedia.importDocument(sourceContext,
                        android.net.Uri.parse(inputFile.toUri().toString()));
                refs.add(reference); ids.add(reference.substring(PaymentMediaStore.PREFIX.length()));
                File normalized = new PaymentMediaStore(sourceContext).resolve(reference.substring(PaymentMediaStore.PREFIX.length()));
                HomeBarIconMedia.validate(normalized);
                var dimensions = new BitmapFactory.Options(); dimensions.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(normalized.getPath(), dimensions);
                check(dimensions.outWidth == 256 && dimensions.outHeight == 128, "sampled PNG retains aspect ratio at 256px bound");
                var decoded = BitmapFactory.decodeFile(normalized.getPath(), new BitmapFactory.Options());
                check(decoded != null && decoded.getPixel(0,0) == color + index, "ARGB alpha/color survives normalization");
                decoded.recycle();
            }
            check(FloatingHomeBarSettings.ALL_SETTINGS.size() == 18, "all eighteen home-bar settings are included");
            var values = withIcons(ConfigStore.SCHEMA.defaults(), refs);
            values.put(FloatingHomeBarSettings.ENABLED.id(), true);
            values.put(FloatingHomeBarSettings.CUSTOM_ICONS.id(), true);
            sourceStore.updateAll(values);
            var exported = new ByteArrayOutputStream(); sourceStore.exportBackup(exported);
            var freshContext = new android.content.Context(root.resolve("fresh-install").toFile());
            var freshStore = new ConfigStore(freshContext);
            freshStore.restore(new ByteArrayInputStream(exported.toByteArray()));
            var restoredValues = freshStore.read();
            for (var setting : FloatingHomeBarSettings.ALL_SETTINGS) {
                check(Objects.equals(values.get(setting.id()), restoredValues.get(setting.id())),
                        "home bar setting round-trips: " + setting.id());
            }
            check(refs.equals(FloatingHomeBarSettings.SLOTS.stream()
                    .map(slot -> (String) restoredValues.get(slot.icon().id())).toList()),
                    "four icon references restore in fixed slot order");
            var freshMedia = new PaymentMediaStore(freshContext);
            check(freshMedia.referenced(freshStore.read()).keySet().equals(ids), "only four *_icon references create four attachments");
            for (var entry : freshMedia.referenced(freshStore.read()).entrySet()) {
                freshMedia.verify(entry.getKey(), entry.getValue()); HomeBarIconMedia.validate(entry.getValue());
            }

            // Turning customization off preserves saved appearance and all four backup attachments.
            freshStore.update(FloatingHomeBarSettings.CUSTOM_ICONS.id(), false);
            var disabledValues = freshStore.read();
            check(Boolean.FALSE.equals(disabledValues.get(FloatingHomeBarSettings.CUSTOM_ICONS.id())),
                    "custom icon switch is explicitly disabled");
            for (var slot : FloatingHomeBarSettings.SLOTS) {
                check(Objects.equals(disabledValues.get(slot.icon().id()), values.get(slot.icon().id()))
                        && Objects.equals(disabledValues.get(slot.label().id()), values.get(slot.label().id())),
                        "disabled customization retains icon and label: " + slot.index());
            }
            check(freshMedia.referenced(disabledValues).keySet().equals(ids),
                    "disabled customization keeps four media attachments");
            var disabledBackup = new ByteArrayOutputStream(); freshStore.exportBackup(disabledBackup);
            var disabledContext = new android.content.Context(root.resolve("disabled-install").toFile());
            var disabledStore = new ConfigStore(disabledContext);
            disabledStore.restore(new ByteArrayInputStream(disabledBackup.toByteArray()));
            var disabledRestored = disabledStore.read();
            for (var setting : FloatingHomeBarSettings.ALL_SETTINGS)
                check(Objects.equals(disabledRestored.get(setting.id()), disabledValues.get(setting.id())),
                        "disabled home-bar setting round-trips: " + setting.id());
            check(Boolean.FALSE.equals(new ConfigStore(disabledContext).read()
                    .get(FloatingHomeBarSettings.CUSTOM_ICONS.id())), "reloaded explicit false never migrates to true");
            var disabledMedia = new PaymentMediaStore(disabledContext);
            check(disabledMedia.referenced(disabledRestored).keySet().equals(ids),
                    "disabled backup restores all four attachments");
            for (var entry : disabledMedia.referenced(disabledRestored).entrySet()) {
                disabledMedia.verify(entry.getKey(), entry.getValue()); HomeBarIconMedia.validate(entry.getValue());
            }

            // A pre-home-bar schema restores without icon fields and acquires their declared defaults.
            var oldKeys = ConfigStore.SCHEMA.keys().stream()
                    .filter(key -> !FloatingHomeBarSettings.ALL_SETTINGS.contains(key)).toList();
            var oldSchema = new ConfigSchema(oldKeys);
            byte[] oldRaw = ConfigCodec.encode(oldSchema, oldSchema.defaults(), true);
            var legacyContext = new android.content.Context(root.resolve("legacy-install").toFile());
            var legacyStore = new ConfigStore(legacyContext);
            legacyStore.restore(new ByteArrayInputStream(oldRaw));
            for (var setting : FloatingHomeBarSettings.ALL_SETTINGS)
                check(Objects.equals(legacyStore.read().get(setting.id()), setting.defaultValue()), "old backup default: " + setting.id());

            var oldConfig = freshStore.read();
            // Wrong field type is transported by an intentionally permissive historical schema.
            var wrongTypeKeys = new ArrayList<SettingKey<?>>();
            for (var key : ConfigStore.SCHEMA.keys()) {
                if (key.id().equals(FloatingHomeBarSettings.SLOTS.get(0).icon().id()))
                    wrongTypeKeys.add(new SettingKey<>(key.id(), key.featureId(), Boolean.class, false, 1, BackupPolicy.INCLUDE, ignored -> true));
                else wrongTypeKeys.add(key);
            }
            var wrongTypeSchema = new ConfigSchema(wrongTypeKeys); var wrongType = new TreeMap<String,Object>(oldConfig);
            wrongType.put(FloatingHomeBarSettings.SLOTS.get(0).icon().id(), true);
            rejected(freshStore, archiveWithSchema(wrongTypeSchema, wrongType, Map.of()), "wrong icon field type");

            var missingValues = withIcons(ConfigStore.SCHEMA.defaults(), refs);
            rejected(freshStore, archive(missingValues, Map.of()), "missing icon attachment");

            byte[] corrupt = new byte[] {1,2,3,4}; String corruptId = name(corrupt);
            var corruptValues = new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());
            corruptValues.put(FloatingHomeBarSettings.SLOTS.get(0).icon().id(), PaymentMediaStore.PREFIX + corruptId);
            rejected(freshStore, archive(corruptValues, Map.of(corruptId, source(root, corrupt))), "corrupt PNG");

            byte[] oversized = new byte[(int) FloatingHomeBarSettings.MAX_ICON_BYTES + 1];
            byte[] header = image(1,1,0x7f010203); System.arraycopy(header,0,oversized,0,header.length);
            String oversizedId = name(oversized); var oversizedValues = new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());
            oversizedValues.put(FloatingHomeBarSettings.SLOTS.get(0).icon().id(), PaymentMediaStore.PREFIX + oversizedId);
            rejected(freshStore, archive(oversizedValues, Map.of(oversizedId, source(root, oversized))), "oversized PNG");

            // Labels may contain ordinary text that resembles the media prefix, but never contribute references.
            var labelValues = new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());
            for (var slot : FloatingHomeBarSettings.SLOTS) labelValues.put(slot.label().id(), "nice-media");
            check(new PaymentMediaStore(freshContext).referenced(labelValues).isEmpty(), "labels do not create attachment references");
            try (var cache = Files.list(freshContext.getCacheDir().toPath())) {
                check(cache.findAny().isEmpty(), "restore/import scratch files cleaned");
            }
            System.out.println("PASS HomeBar PNG import/restore: 18 settings, four icon + four label backup roundtrip, disabled customization preserves saved appearance and attachments, legacy defaults, icon-only attachment references, wrong type/missing/corrupt/oversized rejection preserves config, 256x128 aspect and ARGB alpha, worker scratch cleanup");
            System.out.println("BOUNDARY real ConfigStore/PaymentMediaStore/PaymentBackupArchive/HomeBarIconMedia; deterministic synthetic PNG/BitmapFactory, AtomicFile/SQLite/ContentResolver doubles; not real Android PNG codec, ART, UI or device acceptance");
        } finally { removeTree(root); }
    }
    static File source(Path root, byte[] bytes) throws IOException {
        Path file = Files.createTempFile(root, "attachment-", ".png"); Files.write(file, bytes); return file.toFile();
    }
    static byte[] archiveWithSchema(ConfigSchema schema, Map<String,Object> values, Map<String,File> files) throws Exception {
        var output = new ByteArrayOutputStream(); PaymentBackupArchive.write(schema, values, files, output); return output.toByteArray();
    }
}
