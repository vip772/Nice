import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.feature.CustomNotificationSettings;
import com.nice.mm.core.feature.CustomNotificationSettings.Rule;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.config.PaymentBackupArchive;
import com.nice.mm.runtime.config.PaymentMediaStore;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Executes current ConfigStore/MediaStore/archive. SQLite and Android transport are explicit doubles. */
public final class NotificationRestoreChecks {
    static int checks;
    static void check(boolean condition, String label) { checks++; if (!condition) throw new AssertionError(label); }
    static Rule rule(String talker, String ringtone, boolean enabled) {
        Rule r = CustomNotificationSettings.newRule(talker, "label", talker.endsWith("@chatroom"), false);
        return new Rule(r.id(),r.talker(),r.label(),r.group(),r.official(),enabled,r.mode(),r.vibrate(),r.sound(),
                r.markRead(),r.quickReply(),r.quoteQuickReply(),r.mergeByTalker(),r.showDetail(),r.ignoreWechatDnd(),
                r.muteEnable(),r.muteStart(),r.muteEnd(),ringtone,r.blockAtAll(),r.blockAtMe(),r.onlyMembers(),r.blockMembers());
    }
    static Map<String,Object> configuration(String reference, boolean exact, int template, boolean enabled) {
        Map<String,Object> values = new TreeMap<>(ConfigStore.SCHEMA.defaults());
        values.put(CustomNotificationSettings.ENABLED.id(), true);
        if (exact) values.put(CustomNotificationSettings.RULES.id(),
                CustomNotificationSettings.encodeRules(List.of(rule("friend", reference, enabled))));
        else {
            var key = template == 0 ? CustomNotificationSettings.DEFAULT_PRIVATE : template == 1
                    ? CustomNotificationSettings.DEFAULT_GROUP : CustomNotificationSettings.DEFAULT_OFFICIAL;
            values.put(key.id(), CustomNotificationSettings.encodeDefaultRule(rule("template", reference, enabled), template == 1, template == 2));
        }
        return values;
    }
    static byte[] raw(Map<String,Object> values) throws Exception { return ConfigCodec.encode(ConfigStore.SCHEMA, values, true); }
    static byte[] archive(Map<String,Object> values, String id, Path file) throws Exception {
        var output = new ByteArrayOutputStream();
        PaymentBackupArchive.write(ConfigStore.SCHEMA, values, id == null ? Map.of() : Map.of(id,file.toFile()), output);
        return output.toByteArray();
    }
    static void rejected(ConfigStore store, byte[] bytes, Map<String,Object> before, String label) throws Exception {
        try { store.restore(new ByteArrayInputStream(bytes)); throw new AssertionError(label + " accepted"); }
        catch (IOException expected) { check(store.read().equals(before), label + " must preserve every original setting"); }
    }
    interface Attempt { void run() throws Exception; }
    static void invalid(Attempt attempt, String label) throws Exception {
        try { attempt.run(); throw new AssertionError(label + " accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    static void cas(ConfigStore store, android.content.Context context) throws Exception {
        var key = CustomNotificationSettings.RULES;
        var before = store.read();
        String expected = (String) before.get(key.id());
        String one = CustomNotificationSettings.encodeRules(List.of(rule("cas-one", "", true)));
        String two = CustomNotificationSettings.encodeRules(List.of(rule("cas-two", "", true)));
        var ready = new java.util.concurrent.CountDownLatch(2);
        var start = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> { ready.countDown(); start.await(); return store.updateCustomNotification(key, expected, one); });
            var second = pool.submit(() -> { ready.countDown(); start.await(); return new ConfigStore(context).updateCustomNotification(key, expected, two); });
            check(ready.await(5, java.util.concurrent.TimeUnit.SECONDS), "CAS contenders both reached start"); start.countDown();
            check(first.get(5, java.util.concurrent.TimeUnit.SECONDS) ^ second.get(5, java.util.concurrent.TimeUnit.SECONDS),
                    "actual two-instance CAS admits exactly one contender");
        } finally { start.countDown(); pool.shutdownNow(); }
        var after = store.read();
        check(after.get(key.id()).equals(one) || after.get(key.id()).equals(two), "CAS publishes one complete draft");
        for (var entry : before.entrySet()) if (!entry.getKey().equals(key.id()))
            check(Objects.equals(entry.getValue(), after.get(entry.getKey())), "CAS preserves unrelated setting " + entry.getKey());
        check(!store.updateCustomNotification(key, expected, ""), "stale draft is rejected without overwrite");
        check(store.read().equals(after), "stale CAS preserves winner");
        invalid(() -> store.updateCustomNotification(null, "", ""), "null key");
        invalid(() -> store.updateCustomNotification(key, null, one), "null expected");
        invalid(() -> store.updateCustomNotification(key, one, null), "null draft");
        invalid(() -> store.updateCustomNotification(com.nice.mm.core.feature.CustomFriendAvatarSettings.ENTRIES, "", ""), "foreign feature key");
        var foreign = new com.nice.mm.core.config.SettingKey<String>(key.id(), CustomNotificationSettings.ID, String.class, "", 1,
                com.nice.mm.core.config.BackupPolicy.INCLUDE, value -> true);
        invalid(() -> store.updateCustomNotification(foreign, "", "bad"), "forged equivalent key");
        String current = (String) after.get(key.id());
        String missing = CustomNotificationSettings.encodeRules(List.of(rule("missing", "nice-media:" + "b".repeat(64) + ".ogg", false)));
        try { store.updateCustomNotification(key, current, missing); throw new AssertionError("CAS missing ringtone accepted"); }
        catch (IOException expectedFailure) { check(store.read().equals(after), "CAS invalid attachment preserves complete original"); }
        android.util.AtomicFile.fail = true;
        try { store.updateCustomNotification(key, current, ""); throw new AssertionError("CAS write failure accepted"); }
        catch (IOException expectedFailure) { check(store.read().equals(after), "CAS write failure preserves complete original"); }
        finally { android.util.AtomicFile.fail = false; }
        store.updateAll(Map.of(com.nice.mm.core.feature.RoundAvatarSettings.ENABLED.id(), true));
        check(store.updateCustomNotification(key, current, ""), "valid CAS can merge after unrelated commit");
        check(Boolean.TRUE.equals(store.read().get(com.nice.mm.core.feature.RoundAvatarSettings.ENABLED.id())),
                "valid CAS never clobbers another feature's newer value");
        System.out.println("PASS actual notification ConfigStore CAS: concurrent two-instance winner/stale/null/foreign/forged key, missing ringtone and write rollback, unrelated current value preserved");
    }
    static void ordinaryUpdates(ConfigStore store) throws Exception {
        var before = store.read();
        String missing = "nice-media:" + "e".repeat(64) + ".ogg";
        var changes = new LinkedHashMap<String,Object>();
        changes.put(CustomNotificationSettings.ENABLED.id(), true);
        changes.put(CustomNotificationSettings.RULES.id(), CustomNotificationSettings.encodeRules(List.of(rule("new", missing, false))));
        try { store.updateAll(changes); throw new AssertionError("ordinary missing tone accepted"); }
        catch (IOException expected) { check(store.read().equals(before), "ordinary update rejects missing disabled tone and preserves enable switch"); }
        for (var key : List.of(CustomNotificationSettings.DEFAULT_PRIVATE, CustomNotificationSettings.DEFAULT_GROUP,
                CustomNotificationSettings.DEFAULT_OFFICIAL)) {
            try { store.update(key.id(), "{\"ringtone\":\"" + missing + "\"}"); throw new AssertionError("missing default tone accepted"); }
            catch (IOException expected) { check(store.read().equals(before), "ordinary template rejects missing tone " + key.id()); }
        }
        invalid(() -> store.update(CustomNotificationSettings.RULES.id(), "[{\"talker\":\"x\",\"unknown\":true}]"), "ordinary unknown rule field");
        check(store.read().equals(before), "unknown ordinary input preserves every setting");
        store.updateAll(Map.of(CustomNotificationSettings.RULES.id(), "", CustomNotificationSettings.DEFAULT_PRIVATE.id(), "",
                CustomNotificationSettings.DEFAULT_GROUP.id(), "", CustomNotificationSettings.DEFAULT_OFFICIAL.id(), "",
                CustomNotificationSettings.ENABLED.id(), false));
        check(!Boolean.TRUE.equals(store.read().get(CustomNotificationSettings.ENABLED.id())), "clear/default ringtone path remains valid");
        System.out.println("PASS ordinary notification updates: actual fields/defaults validate missing tones before enable commit; unknown fields refused; clear/default remains valid");
    }
    static String digest(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    static Map<String,Object> completeConfiguration(String tone) {
        var values = configuration(tone, true, 0, true);
        values.put(CustomNotificationSettings.RULES.id(), "[{\"talker\":\"friend\",\"label\":\"完整规则😀\",\"enabled\":true,"
                + "\"vibrate\":false,\"sound\":false,\"markRead\":true,\"quickReply\":true,\"quoteQuickReply\":true,"
                + "\"mergeByTalker\":true,\"showDetail\":false,\"ignoreWechatDnd\":true,\"ringtone\":\"" + tone + "\"},"
                + "{\"talker\":\"disabled\",\"enabled\":false,\"ringtone\":\"" + tone + "\"},"
                + "{\"talker\":\"muted\",\"mode\":0,\"ringtone\":\"" + tone + "\"},"
                + "{\"talker\":\"exact@chatroom\",\"onlyMembers\":\"Alice；Bob\",\"blockMembers\":\"spam\","
                + "\"blockAtMe\":true,\"muteEnable\":true,\"muteStart\":\"23:00\",\"muteEnd\":\"07:00\"}]");
        values.put(CustomNotificationSettings.DEFAULT_PRIVATE.id(), "{\"enabled\":true,\"ignoreWechatDnd\":true,\"sound\":false,\"ringtone\":\"" + tone + "\"}");
        values.put(CustomNotificationSettings.DEFAULT_GROUP.id(), "{\"enabled\":true,\"ignoreWechatDnd\":true,\"sound\":false,\"blockAtAll\":true,\"ringtone\":\"" + tone + "\"}");
        values.put(CustomNotificationSettings.DEFAULT_OFFICIAL.id(), "{\"enabled\":true,\"ignoreWechatDnd\":true,\"sound\":false,\"showDetail\":true,\"ringtone\":\"" + tone + "\"}");
        values.put(com.nice.mm.core.feature.RoundAvatarSettings.ENABLED.id(), false);
        values.put(com.nice.mm.core.feature.ConversationAnalysisSettings.KEY_1.id(), "fixture-secret-not-exported");
        return values;
    }
    static byte[] unchecked(String id, Object value) throws Exception {
        var type = value instanceof Boolean ? Boolean.class : String.class;
        com.nice.mm.core.config.SettingKey<?> key;
        if (type == Boolean.class) key = new com.nice.mm.core.config.SettingKey<>(id, CustomNotificationSettings.ID,
                Boolean.class, false, 1, com.nice.mm.core.config.BackupPolicy.INCLUDE, ignored -> true);
        else key = new com.nice.mm.core.config.SettingKey<>(id, CustomNotificationSettings.ID,
                String.class, "", 1, com.nice.mm.core.config.BackupPolicy.INCLUDE, ignored -> true);
        return ConfigCodec.encode(new com.nice.mm.core.config.ConfigSchema(List.of(key)), Map.of(id,value), true);
    }
    static byte[] zip(byte[] configuration, Map<String,byte[]> entries) throws Exception {
        var output = new ByteArrayOutputStream();
        try (var archive = new java.util.zip.ZipOutputStream(output)) {
            archive.putNextEntry(new java.util.zip.ZipEntry("configuration.bin")); archive.write(configuration); archive.closeEntry();
            for (var entry : entries.entrySet()) {
                archive.putNextEntry(new java.util.zip.ZipEntry(entry.getKey())); archive.write(entry.getValue()); archive.closeEntry();
            }
        }
        return output.toByteArray();
    }
    static Set<String> mediaNames(Path root) throws IOException {
        Path directory = root.resolve("payment-media");
        if (!Files.isDirectory(directory)) return Set.of();
        try (var entries = Files.list(directory)) { return entries.map(p -> p.getFileName().toString()).collect(java.util.stream.Collectors.toSet()); }
    }
    static void roundTripAndCorruption(Path root, String tone, byte[] sound) throws Exception {
        Path senderRoot = root.resolve("configured-before-export");
        var senderContext = new android.content.Context(senderRoot.toFile());
        var sender = new ConfigStore(senderContext);
        var media = new PaymentMediaStore(senderContext);
        Path document = senderRoot.resolve("picked-tone.bin"); Files.write(document, sound);
        String imported = media.importDocument(senderContext, android.net.Uri.parse(document.toUri().toString()), "ogg", 5L * 1024 * 1024,
                file -> { if (!Arrays.equals(Files.readAllBytes(file.toPath()), sound)) throw new IOException("Bad staged bytes"); });
        check(imported.equals(tone), "selected document uses verified SHA-256 content identity");
        check(media.importDocument(senderContext, android.net.Uri.parse(document.toUri().toString()), "ogg").equals(tone), "identical document deduplicates immutable tone");
        check(mediaNames(senderRoot).equals(Set.of(tone.substring("nice-media:".length()))), "identical import keeps one stored attachment");
        var configured = completeConfiguration(imported);
        sender.updateAll(configured);
        var committed = sender.read();
        for (var key : CustomNotificationSettings.ALL_SETTINGS)
            check(Objects.equals(committed.get(key.id()), configured.get(key.id())), "configure and enable notification value before export " + key.id());
        check(committed.get(com.nice.mm.core.feature.ConversationAnalysisSettings.KEY_1.id()).equals("fixture-secret-not-exported"),
                "local secret is actually present before INCLUDE export");
        // The payment writer intentionally normalizes its own presence metadata; preserve that real committed baseline.
        configured = new TreeMap<>(committed);
        var backup = new ByteArrayOutputStream(); sender.exportBackup(backup);
        Path targetRoot = root.resolve("cleared-install-substitute");
        var targetContext = new android.content.Context(targetRoot.toFile());
        var target = new ConfigStore(targetContext);
        check(target.read().equals(ConfigStore.SCHEMA.defaults()) && mediaNames(targetRoot).isEmpty(), "fresh data substitute starts with defaults and no attachments");
        target.restore(new ByteArrayInputStream(backup.toByteArray()));
        var restored = target.read();
        var expected = new TreeMap<String,Object>(configured);
        for (var key : ConfigStore.SCHEMA.keys())
            if (key.backupPolicy() != com.nice.mm.core.config.BackupPolicy.INCLUDE) expected.put(key.id(), key.defaultValue());
        check(restored.equals(expected), "export to fresh restore preserves every INCLUDE setting while excluding secret");
        check(Boolean.TRUE.equals(restored.get(CustomNotificationSettings.ENABLED.id())), "restore keeps actual activation switch");
        var targetMedia = new PaymentMediaStore(targetContext);
        for (var entry : targetMedia.referenced(restored).entrySet()) {
            targetMedia.verify(entry.getKey(), entry.getValue());
            check(Arrays.equals(Files.readAllBytes(entry.getValue().toPath()), sound), "fresh restore transfers selected tone bytes");
        }
        check(CustomNotificationSettings.effectiveRule(restored, "friend").quickReply(), "restored exact quick-reply setting");
        check(!CustomNotificationSettings.effectiveRule(restored, "disabled").enabled(), "restored disabled exact overrides enabled template");
        check(CustomNotificationSettings.effectiveRule(restored, "other@chatroom").blockAtAll(), "restored group template behavior");
        check(CustomNotificationSettings.effectiveRule(restored, "gh_example").official(), "restored official template classification");
        // The installer subprocess consumes precisely this public host snapshot, never a reconstructed test map.
        byte[] snapshot = target.hostSnapshot().getByteArray("config");
        check(ConfigCodec.decodeCurrentOrLegacy(snapshot, true).equals(restored), "public host snapshot equals restored config including actual five notification values");
        Files.write(root.resolve("restored-host-config.bin"), snapshot);
        var beforeMedia = mediaNames(targetRoot);
        byte[] badConfiguration = raw(expected).clone(); badConfiguration[17] ^= 1;
        rejected(target, badConfiguration, restored, "checksum damaged binary");
        for (String malformed : List.of("[{\"talker\":\"x\",\"unknown\":true}]", "[{\"talker\":\"x\",\"sound\":0}]",
                "[{\"talker\":\"x\",\"talker\":\"y\"}]", "[null]", " ".repeat(CustomNotificationSettings.MAX_JSON_BYTES + 1)))
            rejected(target, unchecked(CustomNotificationSettings.RULES.id(), malformed), restored, "semantically damaged/over-limit rule binary");
        rejected(target, unchecked("custom_notification.unknown", true), restored, "unknown schema field");
        rejected(target, zip(raw(expected), Map.of("unknown-entry",new byte[]{1})), restored, "unknown archive entry");
        rejected(target, zip(raw(expected), Map.of("media/../outside",sound)), restored, "path traversal attachment");
        rejected(target, zip(raw(expected), Map.of("media/" + "0".repeat(64) + ".ogg", sound)), restored, "archive mismatched attachment key");
        String id = tone.substring("nice-media:".length());
        rejected(target, zip(raw(expected), Map.of("media/" + id, new byte[]{1,2,3})), restored, "archive wrong attachment digest");
        check(mediaNames(targetRoot).equals(beforeMedia), "every refused restore leaves original immutable media set unchanged");
        // Fail after new attachment publication, then retain an existing live tone while removing only the uncommitted one.
        byte[] fresh = new byte[]{82,73,70,70,9,8,7}; String newId = digest(fresh) + ".ogg";
        Path newSource = root.resolve("rollback-new.ogg"); Files.write(newSource, fresh);
        var replacement = configuration("nice-media:" + newId, true, 0, true);
        android.util.AtomicFile.fail = true;
        try { rejected(target, archive(replacement,newId,newSource), restored, "ZIP post-publication persistence failure"); }
        finally { android.util.AtomicFile.fail = false; }
        check(mediaNames(targetRoot).equals(beforeMedia), "failed ZIP commit removes newly published tone only");
        check(Arrays.equals(Files.readAllBytes(targetMedia.resolve(id).toPath()), sound), "existing referenced tone survives ZIP rollback");
        byte[] maximum = new byte[5 * 1024 * 1024]; maximum[0] = 82;
        Path large = senderRoot.resolve("limit-tone.bin"); Files.write(large, maximum);
        String maxReference = media.importDocument(senderContext, android.net.Uri.parse(large.toUri().toString()), "audio", maximum.length, file -> { });
        check(media.resolve(maxReference.substring("nice-media:".length())).length() == maximum.length, "exact 5MiB selected audio capacity admitted");
        Files.write(large, new byte[]{1}, StandardOpenOption.APPEND);
        var prior = mediaNames(senderRoot);
        try { media.importDocument(senderContext, android.net.Uri.parse(large.toUri().toString()), "audio", maximum.length, file -> { }); throw new AssertionError("oversized tone accepted"); }
        catch (IOException expectedFailure) { check(mediaNames(senderRoot).equals(prior) && sender.read().equals(configured), "5MiB+1 refuses without incoming file residue or configuration change"); }
        try { media.importDocument(senderContext, android.net.Uri.parse(document.toUri().toString()), "wav", maximum.length, file -> { throw new IOException("decoder rejected"); }); throw new AssertionError("invalid audio accepted"); }
        catch (IOException expectedFailure) { check(mediaNames(senderRoot).equals(prior) && sender.read().equals(configured), "staged audio validation failure preserves configuration and every old attachment"); }
        for (String badId : List.of(id + ".tail", "../" + id, "F".repeat(64)))
            try { media.verify(badId, document.toFile()); throw new AssertionError("noncanonical identity accepted"); }
            catch (IOException expectedFailure) { checks++; }
        Thread.currentThread().interrupt();
        try { media.importDocument(senderContext, android.net.Uri.parse(document.toUri().toString()), "wav"); throw new AssertionError("cancelled import accepted"); }
        catch (InterruptedIOException expectedFailure) { check(mediaNames(senderRoot).equals(prior), "cancelled import retains old files without incoming residue"); }
        finally { Thread.interrupted(); }
        var oldSchema = com.nice.mm.core.feature.FeatureDefinitions.schema(com.nice.mm.core.feature.FeatureDefinitions.all().stream()
                .filter(definition -> !definition.id().equals(CustomNotificationSettings.ID)).toList());
        target.restore(new ByteArrayInputStream(ConfigCodec.encode(oldSchema, Map.of(), true)));
        for (var key : CustomNotificationSettings.ALL_SETTINGS) check(target.read().get(key.id()).equals(key.defaultValue()), "old pre-notification backup defaults " + key.id());
        System.out.println("PASS configure+enable -> export -> fresh cleared-data substitute -> restore -> public host snapshot; content SHA-256 dedup/5MiB/5MiB+1/validator/cancel; malformed/unknown/checksum/archive/path/hash refusal, ZIP rollback and pre-feature migration");
    }
    static void concurrentRestoreRollback(Path root) throws Exception {
        Path files = root.resolve("concurrent-rollback");
        var context = new android.content.Context(files.toFile());
        var store = new ConfigStore(context);
        var initial = store.read();
        byte[] bytes = {82,73,70,70,99,100}; String id = digest(bytes) + ".ogg";
        Path source = files.resolve("new-tone.ogg"); Files.write(source, bytes);
        String reference = "nice-media:" + id;
        var incoming = configuration(reference, true, 0, true);
        byte[] zip = archive(incoming, id, source);
        var writeEntered = new java.util.concurrent.CountDownLatch(1);
        var writeRelease = new java.util.concurrent.CountDownLatch(1);
        android.util.AtomicFile.writeEntered = writeEntered;
        android.util.AtomicFile.writeRelease = writeRelease;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var restore = pool.submit(() -> {
                try { store.restore(new ByteArrayInputStream(zip)); return false; }
                catch (IOException expected) { return true; }
            });
            check(writeEntered.await(5, java.util.concurrent.TimeUnit.SECONDS), "failing restore reaches actual post-publication config write");
            var media = new PaymentMediaStore(context);
            check(media.exists(id), "uncommitted fresh attachment is visible before configuration failure");
            var started = new java.util.concurrent.CountDownLatch(1);
            var save = pool.submit(() -> {
                started.countDown();
                try { new ConfigStore(context).updateAll(Map.of(CustomNotificationSettings.RULES.id(), incoming.get(CustomNotificationSettings.RULES.id()),
                        CustomNotificationSettings.ENABLED.id(), true)); return false; }
                catch (IOException expected) { return true; }
            });
            check(started.await(5, java.util.concurrent.TimeUnit.SECONDS), "ordinary writer contends while restore still owns publication");
            writeRelease.countDown();
            check(restore.get(5, java.util.concurrent.TimeUnit.SECONDS), "injected restore persistence failure occurs");
            check(save.get(5, java.util.concurrent.TimeUnit.SECONDS), "concurrent notification save verifies after rollback and refuses missing tone");
            check(store.read().equals(initial) && !media.exists(id), "restore rollback never leaves concurrent config pointing at deleted media");
        } finally {
            writeRelease.countDown();
            android.util.AtomicFile.writeEntered = android.util.AtomicFile.writeRelease = null;
            pool.shutdownNow();
            check(pool.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS), "concurrent storage fixture workers exit");
        }
        System.out.println("PASS actual concurrent restore post-publication rollback versus ordinary save: consistent media->config locking preserves original and no dangling tone");
    }
    public static void main(String[] arguments) throws Exception {
        Path root = Path.of(System.getProperty("nice.restore.files"));
        Files.createDirectories(root);
        var context = new android.content.Context(root.toFile());
        var store = new ConfigStore(context);
        byte[] sound = new byte[]{82,73,70,70,1,2,3,4};
        String id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sound)) + ".ogg";
        String reference = "nice-media:" + id;
        Path file = root.resolve("ringtone.ogg");
        Files.write(file, sound);
        Map<String,Object> original = new TreeMap<>(store.read());
        // Disabled entries/templates still own ringtone attachments and must not escape validation.
        for (boolean enabled : new boolean[]{false,true}) {
            rejected(store, raw(configuration(reference,true,0,enabled)), original, "non-ZIP exact missing ringtone");
            for (int template = 0; template < 3; template++)
                rejected(store, raw(configuration(reference,false,template,enabled)), original, "non-ZIP template missing ringtone " + template);
        }
        var media = new PaymentMediaStore(context);
        Path staged = root.resolve("staged.ogg");
        Files.write(staged, sound); media.publish(id, staged.toFile());
        Map<String,Object> accepted = configuration(reference,true,0,true);
        store.restore(new ByteArrayInputStream(raw(accepted)));
        check(store.read().equals(accepted), "non-ZIP existing verified ringtone restores all settings");
        check(media.referenced(accepted).keySet().equals(Set.of(id)), "only actual ringtone fields introduce media dependencies");
        // Opaque labels and identities may contain text resembling a reference; they are not attachments.
        var literal = new TreeMap<>(ConfigStore.SCHEMA.defaults());
        literal.put(CustomNotificationSettings.RULES.id(), CustomNotificationSettings.encodeRules(List.of(
                CustomNotificationSettings.newRule("opaque", reference, false, false))));
        check(media.referenced(literal).isEmpty(), "reference-looking label is not treated as a ringtone");
        store.restore(new ByteArrayInputStream(raw(literal)));
        check(store.read().equals(literal), "non-ZIP literal label survives with no required media");
        Path installed = media.resolve(id).toPath();
        Files.write(installed, new byte[]{9,9,9});
        rejected(store, raw(accepted), literal, "non-ZIP hash mismatch");
        Files.write(installed, sound);
        store.restore(new ByteArrayInputStream(archive(accepted,id,file)));
        check(store.read().equals(accepted), "ZIP exact ringtone and configuration restore together");
        rejected(store, archive(accepted,null,null), accepted, "ZIP missing attachment");
        var disabledDefault = configuration(reference,false,1,false);
        store.restore(new ByteArrayInputStream(archive(disabledDefault,id,file)));
        check(store.read().equals(disabledDefault), "ZIP disabled default group retains ringtone attachment");
        android.util.AtomicFile.fail = true;
        try { rejected(store, raw(accepted), disabledDefault, "non-ZIP persistence failure"); }
        finally { android.util.AtomicFile.fail = false; }
        check(media.resolve(id).length() == sound.length, "failed restore leaves existing immutable ringtone intact");
        cas(store, context);
        ordinaryUpdates(store);
        roundTripAndCorruption(root, reference, sound);
        concurrentRestoreRollback(root);
        System.out.println("PASS actual notification ConfigStore restore: missing/hash-invalid attachment rejects atomically, existing non-ZIP/ZIP restores, all disabled/default ringtone branches, literal labels excluded, write failure retains original; assertions=" + checks);
    }
}
