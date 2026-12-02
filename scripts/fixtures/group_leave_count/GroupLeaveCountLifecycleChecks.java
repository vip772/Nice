package com.nice.mm.runtime.config;

import android.content.Context;
import android.os.Bundle;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.AtomicFile;
import com.nice.mm.core.feature.AutoRedPacketSettings;
import com.nice.mm.core.feature.ConversationAnalysisSettings;
import com.nice.mm.core.feature.GroupLeaveMonitorSettings;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipOutputStream;

public final class GroupLeaveCountLifecycleChecks {
    private static final String A = "a@chatroom", B = "b@chatroom", INVITER = "inviter@wx";
    private GroupLeaveCountLifecycleChecks() { }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static Context context(File root) { return new Context(root); }
    private static String epoch(ConfigStore store) throws IOException {
        return store.hostSnapshot().getString("groupLeaveEpoch");
    }
    private static Bundle record(ConfigProvider provider, String account, String room, String inviter,
                                 int delta, String epoch) {
        Bundle request = new Bundle();
        request.putString("account", account); request.putString("room", room);
        request.putString("inviter", inviter); request.putInt("delta", delta);
        request.putString("epoch", epoch);
        return provider.call("group-leave-invite-count", null, request);
    }
    private static long rows(Context context, String account, String room, String inviter) {
        try (SQLiteDatabase db = new SQLiteDatabase(context.getDatabasePath(GroupLeaveInviteCountStore.NAME))) {
            try (Cursor cursor = db.rawQuery(
                    "SELECT count FROM invite_counts WHERE account=? AND room=? AND inviter=?",
                    new String[]{account, room, inviter})) {
                return cursor.moveToFirst() ? cursor.getLong(0) : 0;
            }
        }
    }
    private static String journalRooms(ConfigStore store) throws IOException {
        return (String) store.read().get(GroupLeaveMonitorSettings.COUNT_RESET_ROOMS.id());
    }

    private static void migrationPreservesTotals(File root) throws Exception {
        Context context = context(root);
        File path = context.getDatabasePath(GroupLeaveInviteCountStore.NAME);
        try (SQLiteDatabase db = new SQLiteDatabase(path)) {
            db.execSQL(GroupLeaveInviteCountStore.CREATE);
            db.execSQL("INSERT INTO invite_counts(account,room,inviter,count) VALUES(?,?,?,?)",
                    new Object[]{"legacy-account", A, INVITER, 7});
            db.execSQL("PRAGMA user_version=1");
        }
        try (GroupLeaveInviteCountStore counts = new GroupLeaveInviteCountStore(context)) {
            check(counts.add("legacy-account", A, INVITER, 3) == 10, "v1 migration retains existing totals");
            counts.applyReset("legacy", Set.of(A));
        }
        check(rows(context, "legacy-account", A, INVITER) == 10, "legacy epoch acknowledgement does not erase migrated rows");
        try (SQLiteDatabase db = new SQLiteDatabase(path); Cursor cursor = db.rawQuery("PRAGMA user_version", null)) {
            check(cursor.moveToFirst() && cursor.getInt(0) == 2, "count database upgraded to schema v2");
        }
    }

    private static void realTailTextProjection(ConfigStore store, ConfigProvider provider) throws Exception {
        store.updateAll(Map.of(
                com.nice.mm.core.feature.GroupRealNameTailSettings.GLOBAL_PREFIX_ENABLED.id(), true,
                com.nice.mm.core.feature.GroupRealNameTailSettings.GLOBAL_PREFIX.id(), "前缀",
                com.nice.mm.core.feature.GroupRealNameTailSettings.GENDER_MALE_TEXT.id(), "男",
                com.nice.mm.core.feature.GroupRealNameTailSettings.GENDER_FEMALE_TEXT.id(), "女",
                com.nice.mm.core.feature.GroupRealNameTailSettings.GENDER_UNKNOWN_TEXT.id(), "未知"));
        Bundle result = provider.call("group-leave-real-tail-text", null, null);
        check(result.getBoolean("ok") && result.size() == 6
                        && result.getBoolean("prefixEnabled")
                        && result.getString("prefix").equals("前缀")
                        && result.getString("male").equals("男")
                        && result.getString("female").equals("女")
                        && result.getString("unknown").equals("未知"),
                "dedicated RPC returns only the five sanitized real-name text settings and ok");
        Bundle invalid = new Bundle(); invalid.putString("unrelated", "data");
        try {
            provider.call("group-leave-real-tail-text", null, invalid);
            throw new AssertionError("unexpected read RPC arguments were accepted");
        } catch (IllegalArgumentException expected) { }
    }

    private static void unlistedAndDeltaAndAccountIsolation(Context context, ConfigStore store,
                                                              ConfigProvider provider) throws Exception {
        realTailTextProjection(store, provider);
        Bundle result = record(provider, "account-a", "unlisted@chatroom", INVITER, 1, "legacy");
        check(result.getBoolean("ok") && result.getBoolean("tracked") && result.getInt("count") == 1,
                "unlisted room counts regardless of notice switches");
        check(record(provider, "account-b", "unlisted@chatroom", INVITER, 1, "legacy").getInt("count") == 1,
                "count totals are account isolated");
        check(record(provider, "account-a", "unlisted@chatroom", INVITER, 2, "legacy").getInt("count") == 3,
                "resolved roomdata delta is persisted in one request");
        check(rows(context, "account-a", "unlisted@chatroom", INVITER) == 3
                && rows(context, "account-b", "unlisted@chatroom", INVITER) == 1,
                "account and delta totals persisted");
    }

    private static void deletionEpochs(Context context, ConfigStore store,
                                       ConfigProvider provider) throws Exception {
        store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), A + "|" + B));
        String firstEpoch = epoch(store);
        record(provider, "account-a", A, INVITER, 2, firstEpoch);
        record(provider, "account-a", B, INVITER, 1, firstEpoch);
        store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), B));
        String secondEpoch = epoch(store);
        check(!firstEpoch.equals(secondEpoch) && rows(context, "account-a", A, INVITER) == 0,
                "room removal rotates epoch and clears every account's removed room");
        Bundle stale = record(provider, "account-a", B, INVITER, 1, firstEpoch);
        check(stale.getBoolean("ok") && !stale.getBoolean("tracked")
                && rows(context, "account-a", B, INVITER) == 1,
                "old callbacks for unrelated rooms are acknowledged without replay");
        store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), A + "|" + B));
        check(!record(provider, "account-a", A, INVITER, 1, firstEpoch).getBoolean("tracked"),
                "deletion and re-addition rejects ABA callbacks");
        record(provider, "account-a", A, INVITER, 1, secondEpoch);
        store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), A));
        String thirdEpoch = epoch(store);
        check(!secondEpoch.equals(thirdEpoch) && rows(context, "account-a", B, INVITER) == 0
                && rows(context, "account-a", A, INVITER) == 1,
                "consecutive removal batches clear only their own rooms");
    }

    private static void cleanupDebtAndRetry(Context context, ConfigStore store,
                                            ConfigProvider provider) throws Exception {
        store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), A + "|" + B));
        String activeEpoch = epoch(store);
        check(activeEpoch.equals("legacy"), "fresh count store starts at legacy generation");
        record(provider, "account-a", A, INVITER, 1, activeEpoch);
        record(provider, "account-a", B, INVITER, 1, activeEpoch);
        SQLiteDatabase.failBeforeCommitOnce = true;
        try {
            store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), B));
            throw new AssertionError("post-commit cleanup failure was hidden");
        } catch (ConfigStore.PostCommitCleanupException expected) { }
        String pendingEpoch = epoch(store);
        check(!pendingEpoch.equals(activeEpoch) && journalRooms(store).equals(A),
                "committed removal retains its cleanup journal");
        SQLiteDatabase.failBeforeCommitOnce = true;
        try {
            store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), ""));
            throw new AssertionError("new removal overwrote unapplied journal");
        } catch (IOException expected) {
            check(!(expected instanceof ConfigStore.PostCommitCleanupException),
                    "precommit old-debt retry is reported as uncommitted");
        }
        check(epoch(store).equals(pendingEpoch) && store.read().get(GroupLeaveMonitorSettings.LISTEN_GROUPS.id()).equals(B)
                && journalRooms(store).equals(A), "failed prior cleanup leaves new deletion uncommitted");

        SQLiteDatabase.failBeforeCommitOnce = true;
        Bundle failedNewGeneration = record(provider, "account-a", "fresh@chatroom", INVITER, 1, pendingEpoch);
        check(!failedNewGeneration.getBoolean("ok") && rows(context, "account-a", "fresh@chatroom", INVITER) == 0,
                "current-epoch count failure returns ok=false without inserting a total");
        Bundle staleDuringDebt = record(provider, "account-a", B, INVITER, 1, "legacy");
        check(staleDuringDebt.getBoolean("ok") && !staleDuringDebt.getBoolean("tracked"),
                "stale callbacks remain acknowledged while cleanup is pending");

        store.updateAll(Map.of(ConversationAnalysisSettings.ENABLED.id(), true));
        check(Boolean.TRUE.equals(store.read().get(ConversationAnalysisSettings.ENABLED.id()))
                && epoch(store).equals(pendingEpoch),
                "ordinary configuration commit succeeds while preserving old cleanup debt");
        SQLiteDatabase.failBeforeCommitOnce = true;
        Bundle pendingSnapshot = store.hostSnapshot();
        check(pendingSnapshot.getBoolean("ok") && pendingSnapshot.getBoolean("groupLeaveCleanupPending")
                && epoch(store).equals(pendingEpoch),
                "snapshot is best-effort and reports group cleanup pending");
        Bundle recovered = store.hostSnapshot();
        check(recovered.getBoolean("ok") && !recovered.getBoolean("groupLeaveCleanupPending"),
                "snapshot retries and clears pending journal");
        record(provider, "account-a", A, INVITER, 1, pendingEpoch);
        store.hostSnapshot();
        check(rows(context, "account-a", A, INVITER) == 1,
                "reapplying an acknowledged epoch cannot erase post-cleanup counts");
    }

    private static void lostAcknowledgementAndFailedCommit(Context context, ConfigStore store,
                                                            ConfigProvider provider) throws Exception {
        store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), B));
        String initialEpoch = epoch(store);
        record(provider, "account-a", B, INVITER, 1, initialEpoch);
        SQLiteDatabase.failAfterCommitOnce = true;
        try {
            store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), ""));
            throw new AssertionError("lost cleanup acknowledgement was hidden");
        } catch (ConfigStore.PostCommitCleanupException expected) { }
        String committedEpoch = epoch(store);
        check(!committedEpoch.equals(initialEpoch), "new removal epoch committed despite lost acknowledgement");
        record(provider, "account-a", B, INVITER, 1, committedEpoch);
        store.hostSnapshot();
        check(rows(context, "account-a", B, INVITER) == 1,
                "retry after lost acknowledgement preserves counts written in the committed epoch");

        store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), B));
        String beforeFailedCommit = epoch(store);
        record(provider, "account-a", B, INVITER, 1, beforeFailedCommit);
        Map<String, Object> before = store.read();
        AtomicFile.failNextStart = true;
        try {
            store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), ""));
            throw new AssertionError("injected config write failure was hidden");
        } catch (IOException expected) {
            check(!(expected instanceof ConfigStore.PostCommitCleanupException), "write failure is precommit");
        }
        check(store.read().equals(before) && epoch(store).equals(beforeFailedCommit)
                && rows(context, "account-a", B, INVITER) == 2,
                "failed settings commit leaves configuration, generation, and counts unchanged");
    }

    private static byte[] archive(Context context, ConfigStore store, String room, String contents,
                                  String attachmentId) throws Exception {
        Map<String, Object> values = new TreeMap<>(store.read());
        values.put(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), room);
        values.put(AutoRedPacketSettings.ID + ".hb_reply_media_paths", "nice-media:" + attachmentId);
        File source = new File(context.getCacheDir(), "source-" + attachmentId);
        Files.writeString(source.toPath(), contents);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PaymentBackupArchive.write(ConfigStore.SCHEMA, values, Map.of(attachmentId, source), output);
        return output.toByteArray();
    }
    private static String attachmentId(String contents) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(contents.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder text = new StringBuilder();
        for (byte value : digest) text.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        return text + ".bin";
    }
    private static void zipCommitBoundaries(File root) throws Exception {
        Context context = context(root);
        ConfigStore store = new ConfigStore(context);
        store.updateAll(Map.of(GroupLeaveMonitorSettings.LISTEN_GROUPS.id(), "zip@chatroom"));
        String oldEpoch = epoch(store);
        ConfigProvider provider = provider(context);
        record(provider, "zip-account", "zip@chatroom", INVITER, 1, oldEpoch);
        String failedBytes = "precommit-media";
        String failedId = attachmentId(failedBytes);
        byte[] failedArchive = archive(context, store, "", failedBytes, failedId);
        AtomicFile.failNextStart = true;
        try {
            store.restore(new ByteArrayInputStream(failedArchive));
            throw new AssertionError("precommit zip restore failure was hidden");
        } catch (IOException expected) {
            check(!(expected instanceof ConfigStore.PostCommitCleanupException), "zip write fault happened before commit");
        }
        PaymentMediaStore media = new PaymentMediaStore(context);
        check(store.read().get(GroupLeaveMonitorSettings.LISTEN_GROUPS.id()).equals("zip@chatroom")
                && !media.exists(failedId), "precommit ZIP failure rolls back newly published attachment");

        String committedBytes = "committed-media";
        String committedId = attachmentId(committedBytes);
        byte[] committedArchive = archive(context, store, "", committedBytes, committedId);
        SQLiteDatabase.failBeforeCommitOnce = true;
        try {
            store.restore(new ByteArrayInputStream(committedArchive));
            throw new AssertionError("postcommit zip cleanup failure was hidden");
        } catch (ConfigStore.PostCommitCleanupException expected) { }
        check(store.read().get(GroupLeaveMonitorSettings.LISTEN_GROUPS.id()).equals("")
                && media.exists(committedId), "postcommit cleanup debt retains committed ZIP attachment");
        Bundle snapshot = store.hostSnapshot();
        check(snapshot.getBoolean("ok") && !snapshot.getBoolean("groupLeaveCleanupPending") && media.exists(committedId),
                "retry completes ZIP cleanup without removing referenced attachment");
    }

    private static ConfigProvider provider(Context context) {
        ConfigProvider provider = new ConfigProvider();
        provider.attachInfo(context);
        context.getContentResolver().bind(provider);
        return provider;
    }

    private static void writerSerialization(File root) throws Exception {
        Context context = context(root);
        ConfigStore store = new ConfigStore(context);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        SQLiteDatabase.countWriteEntered = entered;
        SQLiteDatabase.countWriteRelease = release;
        SQLiteDatabase.blockNextCountWrite = true;
        try {
            Future<Bundle> count = executor.submit(() -> store.recordGroupInvite(
                    "race-account", "race@chatroom", INVITER, 1, "legacy"));
            check(entered.await(5, TimeUnit.SECONDS), "count write reached deterministic lock gate");
            Future<?> update = executor.submit(() -> {
                store.updateAll(Map.of(ConversationAnalysisSettings.ENABLED.id(), true));
                return null;
            });
            release.countDown();
            check(count.get(5, TimeUnit.SECONDS).getBoolean("ok"), "blocked count writer commits");
            update.get(5, TimeUnit.SECONDS);
            check(Boolean.TRUE.equals(store.read().get(ConversationAnalysisSettings.ENABLED.id()))
                    && rows(context, "race-account", "race@chatroom", INVITER) == 1,
                    "serialized concurrent count and settings writers both commit without deadlock");
        } finally {
            release.countDown();
            executor.shutdownNow();
            SQLiteDatabase.blockNextCountWrite = false;
            SQLiteDatabase.countWriteEntered = null;
            SQLiteDatabase.countWriteRelease = null;
        }
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("group-count-lifecycle-").toFile();
        try {
            migrationPreservesTotals(new File(root, "migration"));
            Context context = context(new File(root, "lifecycle"));
            ConfigStore store = new ConfigStore(context);
            ConfigProvider provider = provider(context);
            unlistedAndDeltaAndAccountIsolation(context, store, provider);
            deletionEpochs(context, store, provider);
            Context cleanupContext = context(new File(root, "cleanup-debt"));
            ConfigStore cleanupStore = new ConfigStore(cleanupContext);
            cleanupDebtAndRetry(cleanupContext, cleanupStore, provider(cleanupContext));
            Context lostAckContext = context(new File(root, "lost-ack"));
            lostAcknowledgementAndFailedCommit(lostAckContext, new ConfigStore(lostAckContext), provider(lostAckContext));
            zipCommitBoundaries(new File(root, "zip"));
            writerSerialization(new File(root, "concurrency"));
            System.out.println("PASS production ConfigStore/ConfigProvider/GroupLeaveInviteCountStore lifecycle and real-tail text projection RPC: v1 migration, exact six-field projection, unlisted and notice-disabled-equivalent counts, roomdata delta, account isolation, deletion/re-add stale epochs, consecutive resets, journal retry/lost-ack idempotence, best-effort snapshot, current-epoch failure=false, old-epoch tracked=false, ordinary update during debt, failed config/ZIP commits, postcommit ZIP attachment retention, and serialized concurrent writers");
        } finally {
            delete(root);
        }
    }
    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) delete(child);
        if (!file.delete() && file.exists()) file.deleteOnExit();
    }
}
