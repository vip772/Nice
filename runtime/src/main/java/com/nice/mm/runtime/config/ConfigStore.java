package com.nice.mm.runtime.config;

import android.content.Context;
import android.net.Uri;
import android.os.Looper;
import android.util.AtomicFile;
import com.nice.mm.core.config.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;

/** Sole configuration disk owner. Call from a worker, never a UI or hook callback. */
public final class ConfigStore {
    public static final Uri URI = Uri.parse("content://com.nice.mm.config/settings");
    public static final Uri STATUS_URI = Uri.parse("content://com.nice.mm.config/status");
    public static final ConfigSchema SCHEMA = ConfigSchema.standard();
    private static final Object LOCK = new Object();
    private final Context context;
    private final AtomicFile file;
    private final AtomicFile legacy;

    public ConfigStore(Context context) {
        this.context = context.getApplicationContext();
        file = new AtomicFile(new File(this.context.getFilesDir(), "nice-config-v2.bin"));
        legacy = new AtomicFile(new File(this.context.getFilesDir(), "nice-config-v1.bin"));
    }
    private static boolean exists(AtomicFile file) {
        return file.getBaseFile().exists() || new File(file.getBaseFile() + ".bak").exists();
    }
    private static void requireWorker() {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new RejectedExecutionException("Configuration storage requires worker");
    }
    /** Native analysis popup writes only changed AI fields; concurrent edits fail without overwrite. */
    public android.os.Bundle updateAnalysis(AnalysisConfigProtocol.Request request) throws IOException {
        requireWorker();
        android.os.Bundle reply = new android.os.Bundle();
        synchronized (LOCK) {
            var values = AnalysisConfigProtocol.apply(readLocked(), request);
            if (values == null) {
                reply.putBoolean("ok", false); reply.putBoolean("conflict", true);
                return reply;
            }
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
            reply.putBundle("settings", AnalysisConfigProtocol.snapshot(values));
            reply.putBoolean("ok", true);
        }
        notifyCommitted();
        return reply;
    }
    /** A host editor merges only its selected member under the same configuration lock. */
    public android.os.Bundle updateMemberTitle(MemberTitleConfigProtocol.Request request) throws IOException {
        requireWorker();
        android.os.Bundle reply = new android.os.Bundle();
        synchronized (LOCK) {
            var values = MemberTitleConfigProtocol.apply(readLocked(), request);
            if (values == null) {
                reply.putBoolean("ok", false); reply.putBoolean("conflict", true);
                return reply;
            }
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
            reply.putBoolean("ok", true);
        }
        notifyCommitted();
        return reply;
    }
    /** Host writer may update only its own validated user settings. */
    public void updatePinnedGroups(android.os.Bundle changes) throws IOException {
        requireWorker();
        synchronized (LOCK) {
            var values = new TreeMap<>(readLocked());
            for (String name : changes.keySet()) {
                var key = com.nice.mm.core.feature.PinnedGroupSettings.BY_SOURCE_KEY.get(name);
                @SuppressWarnings("deprecation") Object value = changes.get(name);
                if (key == null || !key.accepts(value)) throw new IllegalArgumentException("Invalid pinned group setting");
                values.put(key.id(), value);
            }
            validatePinnedGroups(values);
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
        }
        notifyCommitted();
    }
    public boolean updateSnsFake(SnsFakeConfigProtocol.Request request) throws IOException {
        requireWorker();
        synchronized (LOCK) {
            var values = SnsFakeConfigProtocol.apply(readLocked(), request);
            if (values == null) return false;
            validatePaymentCollections(values);
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
        }
        // The active host already owns the new immutable record snapshot. Ordinary record
        // writes must not tear down an in-flight native clone or editor; user/import changes
        // still notify through updateAll/replaceConfiguration. Cleanup completion can retire it.
        if (request.acknowledge()) notifyCommitted();
        return true;
    }
    public void updateHome(android.os.Bundle changes) throws IOException {
        requireWorker();
        synchronized (LOCK) {
            var values = new TreeMap<>(readLocked());
            for (String name : changes.keySet()) {
                var key = com.nice.mm.core.feature.HomeExtensionSettings.BY_SOURCE_KEY.get(name);
                @SuppressWarnings("deprecation") Object value = changes.get(name);
                if (key == null || !key.accepts(value)) throw new IllegalArgumentException("Invalid home setting");
                values.put(key.id(), value);
            }
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
        }
        notifyCommitted();
    }
    public void updateSide(android.os.Bundle changes) throws IOException {
        requireWorker();
        synchronized (LOCK) {
            var values = new TreeMap<>(readLocked());
            for (String name : changes.keySet()) {
                var key = com.nice.mm.core.feature.HomeSidePanelSettings.BY_SOURCE_KEY.get(name);
                @SuppressWarnings("deprecation") Object value = changes.get(name);
                if (key == null || !key.accepts(value)) throw new IllegalArgumentException("Invalid side setting");
                values.put(key.id(), value);
            }
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
        }
        notifyCommitted();
    }
    public Map<String,Object> read() throws IOException {
        requireWorker();
        synchronized (LOCK) { return readLocked(); }
    }
    /** Caller holds LOCK. Representation-only migration does not change effective settings. */
    private Map<String,Object> readLocked() throws IOException {
        if (context.getDatabasePath(PaymentAmountStore.NAME).exists()) {
            try (PaymentAmountStore amounts = new PaymentAmountStore(context)) {
                byte[] bytes = amounts.readConfiguration();
                if (bytes != null) return ConfigCodec.decode(SCHEMA, bytes, false);
            }
        }
        if (!exists(file)) {
            if (exists(legacy)) {
                try (InputStream input = legacy.openRead()) {
                    ConfigCodec.decode(ConfigSchema.legacy(), ConfigCodec.readBounded(input), false);
                }
                writeLocked(ConfigCodec.encode(SCHEMA, SCHEMA.defaults(), false));
                legacy.delete();
            }
            return SCHEMA.defaults();
        }
        try (InputStream input = file.openRead()) {
            return ConfigCodec.decode(SCHEMA, ConfigCodec.readBounded(input), false);
        }
    }
    /** Serialize only reports that may append history with setting updates. */
    public void report(android.os.Bundle report) throws IOException {
        requireWorker();
        RuntimeDiagnostics diagnostics = new RuntimeDiagnostics(context);
        String event = report.getString("event", "");
        final boolean accepted;
        if (event.equals("error")) {
            synchronized (LOCK) {
                boolean enabled = false;
                try { enabled = Boolean.TRUE.equals(readLocked().get(ConfigSchema.LOGGING_ENABLED.id())); }
                catch (IOException | android.database.sqlite.SQLiteException | IllegalStateException | SecurityException unavailable) {
                    /* Configuration may itself be the failure: publish health without appending history. */
                }
                accepted = diagnostics.report(report, enabled);
            }
        } else {
            // Loaded/state reports update the current health snapshot only and never inspect the log switch.
            accepted = diagnostics.report(report, false);
        }
        if (!accepted) return;
        try { context.getContentResolver().notifyChange(STATUS_URI, null); }
        catch (RuntimeException ignored) { /* The next foreground snapshot remains authoritative. */ }
    }
    public void update(String id, Object value) throws IOException {
        updateAll(Map.of(id, value));
    }
    /** One atomic commit and one notification for coalesced setting changes. */
    public void updateAll(Map<String, ?> updates) throws IOException {
        requireWorker();
        if (updates.containsKey(com.nice.mm.core.feature.CustomFriendAvatarSettings.ENTRIES.id()))
            validateAvatarConfiguration(updates);
        boolean notification = notificationTextUpdated(updates);
        boolean homeBarIcons = homeBarIconUpdated(updates);
        if (notification || homeBarIcons) {
            // Media is validated before the configuration lock is committed. A refusal leaves
            // the previous settings and every already-published attachment untouched.
            synchronized (PaymentMediaStore.LOCK) {
                if (notification) validateNotificationConfiguration(updates);
                if (homeBarIcons) validateHomeBarIconConfiguration(updates);
                updateAllValidated(updates);
            }
        } else updateAllValidated(updates);
        notifyCommitted();
    }
    private static boolean homeBarIconUpdated(Map<String, ?> updates) {
        for (var slot : com.nice.mm.core.feature.FloatingHomeBarSettings.SLOTS)
            if (updates.containsKey(slot.icon().id())) return true;
        return false;
    }
    private void validateHomeBarIconConfiguration(Map<String, ?> configuration) throws IOException {
        PaymentMediaStore media = new PaymentMediaStore(context);
        Map<String, File> attachments = media.referenced(configuration);
        for (var attachment : attachments.entrySet()) media.verify(attachment.getKey(), attachment.getValue());
        HomeBarIconMedia.validateReferences(configuration, attachments);
    }
    private static boolean notificationTextUpdated(Map<String, ?> updates) {
        for (var key : com.nice.mm.core.feature.CustomNotificationSettings.ALL_SETTINGS)
            if (key.type() == String.class && updates.containsKey(key.id())) return true;
        return false;
    }
    private void updateAllValidated(Map<String, ?> updates) throws IOException {
        synchronized (LOCK) {
            Map<String,Object> values = new TreeMap<>(readLocked());
            Map<String,Object> payment = new LinkedHashMap<>();
            Map<String,Object> transfer = new LinkedHashMap<>();
            for (var entry : updates.entrySet()) {
                if (entry.getKey().startsWith("auto_redpacket.hb_"))
                    payment.put(entry.getKey().substring("auto_redpacket.".length()), entry.getValue());
                else if (entry.getKey().startsWith("auto_transfer.transfer_"))
                    transfer.put(entry.getKey().substring("auto_transfer.".length()), entry.getValue());
                else if (!entry.getKey().equals("auto_transfer.present") && !entry.getKey().equals("auto_transfer.runtime_present")
                        && !entry.getKey().equals("auto_redpacket.present") && !entry.getKey().equals("auto_redpacket.runtime_present"))
                    values.put(entry.getKey(), entry.getValue());
            }
            if (!payment.isEmpty()) values.putAll(com.nice.mm.core.feature.AutoRedPacketSettings.patch(values, payment));
            if (!transfer.isEmpty()) values.putAll(com.nice.mm.core.feature.AutoTransferSettings.patch(values, transfer));
            validatePaymentCollections(values);
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
        }
    }
    /** Settings worker only. Merge presence under the same lock as host transactions. */
    public void updatePaymentSettings(Map<String, ?> changes) throws IOException {
        requireWorker();
        synchronized (LOCK) {
            if (!paymentRegistered()) throw new IOException("Payment settings unavailable");
            var values = new TreeMap<>(readLocked());
            for (String name : changes.keySet()) {
                var key = com.nice.mm.core.feature.AutoRedPacketSettings.BY_SOURCE_KEY.get(name);
                if (key == null || key.backupPolicy() != BackupPolicy.INCLUDE)
                    throw new IllegalArgumentException("Unsupported user payment setting");
            }
            values.putAll(com.nice.mm.core.feature.AutoRedPacketSettings.patch(values, changes));
            validatePaymentCollections(values);
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
        }
        notifyCommitted();
    }
    /** IPC worker only. Compare and merge against the latest committed values under the disk lock. */
    public boolean updatePayment(PaymentConfigProtocol.Request request) throws IOException {
        requireWorker();
        com.nice.mm.core.feature.PaymentConfigMutation.validateHost(request.expected(), request.changes());
        synchronized (LOCK) {
            // The unfinished feature must not persist unregistered settings or expose a usable stub.
            if (SCHEMA.keys().stream().noneMatch(key ->
                    key.id().equals(com.nice.mm.core.feature.AutoRedPacketSettings.PRESENT.id())))
                return false;
            Map<String, Object> values = com.nice.mm.core.feature.PaymentConfigMutation.apply(
                    readLocked(), request.expected(), request.changes());
            validatePaymentCollections(values);
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
        }
        notifyCommitted();
        return true;
    }
    /** Caller holds LOCK; never calls observers while the disk lock is held. */
    private void writeLocked(byte[] bytes) throws IOException {
        if (context.getDatabasePath(PaymentAmountStore.NAME).exists()) {
            try (PaymentAmountStore amounts = new PaymentAmountStore(context)) {
                if (amounts.readConfiguration() != null) {
                    amounts.replace(bytes, false);
                    return;
                }
            }
        }
        FileOutputStream output = null;
        try {
            output = file.startWrite(); output.write(bytes); file.finishWrite(output);
        } catch (IOException | RuntimeException failure) {
            if (output != null) file.failWrite(output);
            throw failure;
        }
    }
    private void notifyCommitted() {
        try { context.getContentResolver().notifyChange(URI, null); }
        catch (RuntimeException ignored) { /* Committed data remains valid. */ }
    }
    public void exportBackup(OutputStream output) throws IOException {
        requireWorker();
        Map<String,Object> values = read();
        var media = new PaymentMediaStore(context);
        Map<String,Object> backup = new TreeMap<>();
        for (var key : SCHEMA.keys()) if (key.backupPolicy() == BackupPolicy.INCLUDE) backup.put(key.id(), values.get(key.id()));
        var attachments = media.referenced(backup);
        for (var attachment : attachments.entrySet()) media.verify(attachment.getKey(), attachment.getValue());
        PaymentMediaStore.validateNotificationReferences(values, attachments);
        CustomAvatarMedia.validateReferences(values, attachments);
        HomeBarIconMedia.validateReferences(values, attachments);
        PaymentBackupArchive.write(SCHEMA, values, attachments, output);
    }
    android.os.ParcelFileDescriptor openPaymentMedia(String id) throws IOException {
        requireWorker();
        synchronized (PaymentMediaStore.LOCK) {
            if (!PaymentMediaStore.referenceIds(read()).contains(id)) throw new IOException("Unreferenced media");
            return android.os.ParcelFileDescriptor.open(new PaymentMediaStore(context).resolve(id),
                    android.os.ParcelFileDescriptor.MODE_READ_ONLY);
        }
    }
    public void resetPaymentStatistics() throws IOException {
        requireWorker();
        synchronized (LOCK) {
            if (!paymentRegistered()) throw new IOException("Payment settings unavailable");
            Map<String,Object> values = new TreeMap<>(readLocked());
            values.putAll(com.nice.mm.core.feature.AutoRedPacketSettings.patch(values, Map.of(
                    "hb_stats_count", 0, "hb_stats_amount", 0, "hb_stats_failed", 0, "hb_stats_today", 0, "hb_stats_today_amount", 0, "hb_stats_day", "")));
            byte[] encoded = ConfigCodec.encode(SCHEMA, values, false);
            try (PaymentAmountStore amounts = new PaymentAmountStore(context)) {
                amounts.replace(encoded, true);
            }
        }
        notifyCommitted();
    }
    public android.os.Bundle transferRecords() {
        requireWorker();
        try (TransferRecordStore records = new TransferRecordStore(context)) { return records.snapshot(); }
    }
    public void clearTransferRecords() {
        requireWorker();
        try (TransferRecordStore records = new TransferRecordStore(context)) { records.clear(); }
        notifyCommitted();
    }
    public boolean recordTransfer(String identity, int fen, String epoch) {
        requireWorker();
        TransferRecordStore.Result result;
        try (TransferRecordStore records = new TransferRecordStore(context)) { result = records.record(identity, fen, epoch); }
        if (result == TransferRecordStore.Result.ADDED) notifyCommitted();
        return true; // A duplicate or deliberately cleared request is fully handled.
    }
    private boolean paymentRegistered() {
        return SCHEMA.keys().stream().anyMatch(key -> key.id().equals(
                com.nice.mm.core.feature.AutoRedPacketSettings.PRESENT.id()));
    }
    /** Host workers only; config and marker commit together, including initial AtomicFile migration. */
    public boolean recordPaymentAmount(String identity, int fen, String epoch) throws IOException {
        requireWorker();
        com.nice.mm.core.feature.PaymentStatistics.validateIdentity(identity);
        if (fen <= 0) throw new IllegalArgumentException("Invalid amount");
        boolean inserted;
        synchronized (LOCK) {
            if (!paymentRegistered()) return false;
            Map<String, Object> current = readLocked();
            try (PaymentAmountStore amounts = new PaymentAmountStore(context)) {
                inserted = amounts.record(identity, fen, epoch, current, SCHEMA);
            }
        }
        if (inserted) notifyCommitted();
        return true; // Duplicate means already committed, not refused.
    }
    /** Public settings snapshot plus reset generation, captured under the storage lock. */
    public android.os.Bundle hostSnapshot() throws IOException {
        requireWorker();
        synchronized (LOCK) {
            android.os.Bundle result = new android.os.Bundle();
            Map<String,Object> values = readLocked();
            result.putByteArray("config", ConfigCodec.encode(SCHEMA, values, true));
            var enabled = com.nice.mm.core.feature.ConversationAnalysisSettings.ENABLED;
            if (Boolean.TRUE.equals(values.get(enabled.id()))) {
                android.os.Bundle analysis = new android.os.Bundle();
                for (var key : com.nice.mm.core.feature.ConversationAnalysisSettings.ALL_SETTINGS) {
                    Object value = values.get(key.id());
                    if (value instanceof Boolean flag) analysis.putBoolean(key.id(), flag);
                    else if (value instanceof Integer number) analysis.putInt(key.id(), number);
                    else if (value instanceof String text) analysis.putString(key.id(), text);
                }
                result.putBundle("conversationAnalysis", analysis);
            }
            String epoch = "";
            if (context.getDatabasePath(PaymentAmountStore.NAME).exists()) {
                try (PaymentAmountStore amounts = new PaymentAmountStore(context)) { epoch = amounts.epoch(); }
            }
            result.putString("paymentEpoch", epoch);
            result.putBoolean("ok", true);
            return result;
        }
    }
    /** Snapshot and reset token must be observed under the same storage lock. */
    public android.os.Bundle paymentSnapshot() throws IOException {
        requireWorker();
        synchronized (LOCK) {
            if (!paymentRegistered()) throw new IllegalStateException("Payment settings not registered");
            Map<String,Object> values = readLocked();
            try (PaymentAmountStore amounts = new PaymentAmountStore(context)) {
                android.os.Bundle result = new android.os.Bundle();
                var paymentValues = new TreeMap<>(values);
                paymentValues.remove(com.nice.mm.core.feature.ConversationAnalysisSettings.KEY_1.id());
                paymentValues.remove(com.nice.mm.core.feature.ConversationAnalysisSettings.KEY_2.id());
                result.putByteArray("config", ConfigCodec.encode(SCHEMA, paymentValues, false));
                result.putString("epoch", amounts.epoch());
                result.putBoolean("ok", true);
                return result;
            }
        }
    }
    /** Counter and event marker share exactly the same SQLite commit. */
    public boolean recordPaymentCounter(String identity, boolean success, String epoch) throws IOException {
        requireWorker();
        com.nice.mm.core.feature.PaymentStatistics.validateIdentity(identity);
        boolean inserted;
        synchronized (LOCK) {
            if (!paymentRegistered()) return false;
            Map<String, Object> current = readLocked();
            try (PaymentAmountStore amounts = new PaymentAmountStore(context)) {
                inserted = amounts.recordCounter(identity, success, epoch, current, SCHEMA);
            }
        }
        if (inserted) notifyCommitted();
        return true;
    }
    public boolean hasPaymentAmount(String identity) {
        requireWorker();
        com.nice.mm.core.feature.PaymentStatistics.validateIdentity(identity);
        synchronized (LOCK) {
            if (!paymentRegistered() || !context.getDatabasePath(PaymentAmountStore.NAME).exists()) return false;
            try (PaymentAmountStore amounts = new PaymentAmountStore(context)) {
                return amounts.contains(identity);
            }
        }
    }
    /** Keep malformed or oversized rule collections out of the persisted settings. */
    private static void validatePinnedGroups(Map<String, ?> values) throws IOException {
        Object value = values.get(com.nice.mm.core.feature.PinnedGroupSettings.GROUPS.id());
        if (value instanceof String text) {
            try { com.nice.mm.runtime.host.groupbar.GroupBarStore.validate(text); }
            catch (Exception invalid) { throw new IOException("Invalid pinned groups", invalid); }
        }
    }
    private static void validatePaymentCollections(Map<String, ?> values) throws IOException {
        validatePinnedGroups(values);
        for (String name : List.of("hb_rule_templates_v1", "hb_rule_bindings_v1",
                "hb_reply_items_v1", "hb_reply_group_items_v1", "transfer_rule_templates_v1",
                "transfer_rule_bindings_v1", "transfer_reply_items_v1", "transfer_reply_group_items_v1")) {
            boolean transfer = name.startsWith("transfer_");
            String canonical = transfer ? name.replaceFirst("transfer_", "hb_") : name;
            Object value = values.get((transfer ? "auto_transfer." : "auto_redpacket.") + name);
            if (!(value instanceof String text) || text.isBlank()) continue;
            try {
                org.json.JSONTokener parser = new org.json.JSONTokener(text);
                if (!(parser.nextValue() instanceof org.json.JSONArray entries) || parser.nextClean() != 0)
                    throw new IOException("Invalid payment rule collection");
                int limit = canonical.equals("hb_rule_bindings_v1") ? 512 : canonical.startsWith("hb_reply_") ? 64 : 128;
                if (entries.length() > limit) throw new IOException("Payment rule capacity");
                java.util.Set<String> identities = new java.util.HashSet<>();
                for (int i = 0; i < entries.length(); i++) {
                    org.json.JSONObject item = entries.getJSONObject(i);
                    if (canonical.startsWith("hb_reply_")) validatePaymentStep(item);
                    else if (canonical.equals("hb_rule_templates_v1")) {
                        String id = item.getString("id");
                        if (id.isBlank() || id.length() > 512 || !identities.add(id)) throw new IOException("Invalid template identity");
                        validatePaymentRule(item);
                    } else {
                        String target = item.getString("targetId").trim();
                        if (target.isEmpty() || target.length() > 512 || !identities.add(target)) throw new IOException("Invalid binding target");
                        if (item.has("overrideRule")) validatePaymentRule(item.getJSONObject("overrideRule"));
                    }
                }
            } catch (org.json.JSONException invalid) {
                throw new IOException("Invalid payment rule collection", invalid);
            }
        }
    }
    private static void validatePaymentStep(org.json.JSONObject item) throws org.json.JSONException, IOException {
        int mode = item.getInt("mode");
        if (mode < 0 || mode > 9) throw new IOException("Invalid reply mode");
        if (item.optString("content").length() > 32768) throw new IOException("Reply content capacity");
        long delay = item.optLong("delayMs", 0);
        if (delay < 0 || delay > 86400000L) throw new IOException("Invalid reply delay");
    }
    private static void validatePaymentRule(org.json.JSONObject item) throws org.json.JSONException, IOException {
        for (String field : List.of("grabMode", "delayMode", "listMode", "keywordMode", "replyMode", "notifySoundMode", "amountCondition", "amountAction")) {
            if (!item.has(field)) continue;
            int max = field.equals("replyMode") ? 9 : field.equals("grabMode") || field.equals("notifySoundMode") || field.equals("amountAction") ? 1 : 2;
            int value = item.getInt(field);
            if (value < 0 || value > max) throw new IOException("Invalid rule mode");
        }
        for (String field : List.of("delayMs", "randomMinMs", "randomMaxMs", "replyDelayMs", "quietStartSecond", "quietEndSecond")) {
            if (!item.has(field)) continue;
            long value = item.getLong(field);
            long max = field.startsWith("quiet") ? 86399L : 86400000L;
            if (value < 0 || value > max) throw new IOException("Invalid rule time");
        }
        if (item.optLong("randomMinMs") > item.optLong("randomMaxMs")) throw new IOException("Invalid random interval");
        for (String field : List.of("replySteps", "groupReplySteps")) {
            if (!item.has(field)) continue;
            org.json.JSONArray steps = item.getJSONArray(field);
            if (steps.length() > 64) throw new IOException("Rule step capacity");
            for (int i = 0; i < steps.length(); i++) validatePaymentStep(steps.getJSONObject(i));
        }
        for (java.util.Iterator<String> keys = item.keys(); keys.hasNext();) {
            Object value = item.get(keys.next());
            if (value instanceof String text && text.length() > 32768) throw new IOException("Rule text capacity");
        }
    }

    /** Reject source-presence metadata that the live payment parsers would refuse. */
    private static void validatePaymentPresence(Map<String, ?> values) throws IOException {
        try {
            com.nice.mm.core.feature.AutoRedPacketSettings.snapshot(values);
            com.nice.mm.core.feature.AutoTransferSettings.snapshot(values);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid payment presence", invalid);
        }
    }
    /** Config replacement and removal of excluded runtime markers share one transaction. */
    private void replaceConfiguration(Map<String, ?> values) throws IOException {
        requireWorker();
        validatePaymentCollections(values);
        validatePaymentPresence(values);
        byte[] bytes = ConfigCodec.encode(SCHEMA, values, false);
        synchronized (LOCK) {
            if (context.getDatabasePath(PaymentAmountStore.NAME).exists()) {
                try (PaymentAmountStore amounts = new PaymentAmountStore(context)) {
                    amounts.replace(bytes, true);
                }
            } else writeLocked(bytes);
            legacy.delete();
        }
        notifyCommitted();
    }
    public void restore(InputStream input) throws IOException {
        requireWorker();
        BufferedInputStream buffered = new BufferedInputStream(input);
        buffered.mark(4); int first = buffered.read(); int second = buffered.read(); buffered.reset();
        if (first != 0x50 || second != 0x4b) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.readBounded(buffered), true);
            PaymentMediaStore media = new PaymentMediaStore(context);
            var bubbleConfiguration = new HashMap<String, Object>();
            restored.forEach((key, value) -> {
                if (key.startsWith("message_bubble.")
                        || key.startsWith(com.nice.mm.core.feature.CustomNotificationSettings.ID + ".")
                        || key.equals(com.nice.mm.core.feature.CustomFriendAvatarSettings.ENTRIES.id())
                        || isHomeBarIconKey(key))
                    bubbleConfiguration.put(key, value);
            });
            synchronized (PaymentMediaStore.LOCK) {
                var bubbleAttachments = media.referenced(bubbleConfiguration);
                for (var attachment : bubbleAttachments.entrySet()) media.verify(attachment.getKey(), attachment.getValue());
                BubbleMediaValidation.validateReferences(restored, bubbleAttachments);
                PaymentMediaStore.validateNotificationReferences(restored, bubbleAttachments);
                CustomAvatarMedia.validateReferences(restored, bubbleAttachments);
                HomeBarIconMedia.validateReferences(restored, bubbleAttachments);
                replaceConfiguration(restored);
            }
            return;
        }
        File staging = new File(context.getCacheDir(), "payment-restore-" + UUID.randomUUID());
        if (!staging.mkdirs()) throw new IOException("Restore staging unavailable");
        try {
            var restored = PaymentBackupArchive.read(SCHEMA, buffered, staging);
            validatePaymentCollections(restored.configuration());
            validatePaymentPresence(restored.configuration());
            PaymentMediaStore media = new PaymentMediaStore(context);
            if (!PaymentMediaStore.referenceIds(restored.configuration()).equals(restored.attachments().keySet()))
                throw new IOException("Archive attachments do not match configuration");
            // Stage validation runs before publication and outside the shared media lock.
            for (var attachment : restored.attachments().entrySet()) media.verify(attachment.getKey(), attachment.getValue());
            BubbleMediaValidation.validateReferences(restored.configuration(), restored.attachments());
            PaymentMediaStore.validateNotificationReferences(restored.configuration(), restored.attachments());
            CustomAvatarMedia.validateReferences(restored.configuration(), restored.attachments());
            HomeBarIconMedia.validateReferences(restored.configuration(), restored.attachments());
            synchronized (PaymentMediaStore.LOCK) {
                List<String> published = new ArrayList<>();
                try {
                    for (var attachment : restored.attachments().entrySet()) media.verify(attachment.getKey(), attachment.getValue());
                    for (var attachment : restored.attachments().entrySet()) {
                        boolean existed = media.exists(attachment.getKey());
                        media.publish(attachment.getKey(), attachment.getValue());
                        if (!existed) published.add(attachment.getKey());
                    }
                    media.referenced(restored.configuration());
                    replaceConfiguration(restored.configuration());
                } catch (IOException | RuntimeException failure) {
                    for (String id : published) {
                        try { media.removePublished(id); }
                        catch (IOException cleanup) { failure.addSuppressed(cleanup); }
                    }
                    throw failure;
                }
            }
        } finally {
            File[] files = staging.listFiles();
            if (files != null) for (File child : files) if (!child.delete()) child.deleteOnExit();
            if (!staging.delete()) staging.deleteOnExit();
        }
    }
    /** A notification editor publishes only against the exact draft it opened. */
    public boolean updateCustomNotification(SettingKey<String> key, String expected, String encoded) throws IOException {
        requireWorker();
        var settings = com.nice.mm.core.feature.CustomNotificationSettings.ALL_SETTINGS;
        if (key == null || !settings.contains(key) || key.type() != String.class
                || expected == null || !key.accepts(encoded))
            throw new IllegalArgumentException("Invalid notification setting");
        synchronized (PaymentMediaStore.LOCK) {
            validateNotificationConfiguration(Map.of(key.id(), encoded));
            synchronized (LOCK) {
                Map<String, Object> values = new TreeMap<>(readLocked());
                if (!Objects.equals(values.get(key.id()), expected)) return false;
                values.put(key.id(), encoded);
                writeLocked(ConfigCodec.encode(SCHEMA, values, false));
            }
        }
        notifyCommitted();
        return true;
    }
    private void validateNotificationConfiguration(Map<String, ?> configuration) throws IOException {
        Map<String, Object> selected = new HashMap<>();
        for (var key : com.nice.mm.core.feature.CustomNotificationSettings.ALL_SETTINGS) {
            if (key.type() != String.class || !configuration.containsKey(key.id())) continue;
            Object value = configuration.get(key.id());
            if (!key.accepts(value)) throw new IllegalArgumentException("Invalid notification setting");
            selected.put(key.id(), value);
        }
        PaymentMediaStore media = new PaymentMediaStore(context);
        Map<String, File> attachments = media.referenced(selected);
        for (var attachment : attachments.entrySet()) media.verify(attachment.getKey(), attachment.getValue());
        PaymentMediaStore.validateNotificationReferences(selected, attachments);
    }
    /** Merge one avatar change against current storage, not an out-of-date settings-page snapshot. */
    public void updateCustomAvatar(String id, String reference) throws IOException {
        requireWorker();
        if (!com.nice.mm.core.feature.CustomFriendAvatarSettings.validId(id) || reference == null)
            throw new IOException("Invalid avatar identity");
        if (!reference.isEmpty()) {
            String single;
            try { single = com.nice.mm.core.feature.CustomFriendAvatarSettings.encode(Map.of(id, reference)); }
            catch (IllegalArgumentException invalid) { throw new IOException("Invalid avatar reference", invalid); }
            validateAvatarConfiguration(Map.of(com.nice.mm.core.feature.CustomFriendAvatarSettings.ENTRIES.id(), single));
        }
        synchronized (LOCK) {
            Map<String, Object> values = new TreeMap<>(readLocked());
            String key = com.nice.mm.core.feature.CustomFriendAvatarSettings.ENTRIES.id();
            String current = (String) values.getOrDefault(key, "");
            values.put(key, com.nice.mm.core.feature.CustomFriendAvatarSettings.withAvatar(current, id, reference));
            writeLocked(ConfigCodec.encode(SCHEMA, values, false));
        }
        notifyCommitted();
    }
    private void validateAvatarConfiguration(Map<String, ?> configuration) throws IOException {
        String key = com.nice.mm.core.feature.CustomFriendAvatarSettings.ENTRIES.id();
        Object value = configuration.get(key);
        if (!(value instanceof String encoded)
                || !com.nice.mm.core.feature.CustomFriendAvatarSettings.ENTRIES.accepts(encoded))
            throw new IOException("Invalid avatar mapping");
        Map<String, Object> selected = Map.of(key, encoded);
        PaymentMediaStore media = new PaymentMediaStore(context);
        Map<String, File> attachments = media.referenced(selected);
        for (var attachment : attachments.entrySet()) media.verify(attachment.getKey(), attachment.getValue());
        CustomAvatarMedia.validateReferences(selected, attachments);
    }
    private static boolean isHomeBarIconKey(String key) {
        for (var slot : com.nice.mm.core.feature.FloatingHomeBarSettings.SLOTS)
            if (slot.icon().id().equals(key)) return true;
        return false;
    }
    public void reset() throws IOException {
        replaceConfiguration(SCHEMA.defaults());
    }
}
