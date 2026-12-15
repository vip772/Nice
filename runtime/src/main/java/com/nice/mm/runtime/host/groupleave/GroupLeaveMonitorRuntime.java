package com.nice.mm.runtime.host.groupleave;

import android.app.Application;
import android.os.Bundle;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.GroupLeaveMonitorSettings;
import com.nice.mm.core.feature.GroupRealNameTailSettings;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.realtail.GroupRealNameTailStore;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.host.realtail.RealNameTailPersistence;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.payment.PaymentMessagePayload;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** Commits are reduced to detached scalars here, then queried and processed on one worker lane. */
public final class GroupLeaveMonitorRuntime implements AutoCloseable, DeferredCleanup,
        GroupLeaveMembershipRuntime.Listener {
    private static final int MAX_PENDING_GROUPS = 128;
    private static final long COORDINATOR_QUEUE_BYTES = GroupLeaveMonitorSettings.COORDINATOR_QUEUE_BYTES;
    private static final long REAL_TAIL_RESTORE_PEAK_BYTES = GroupLeaveMonitorSettings.REAL_TAIL_READ_BYTES;
    // Reserve the serialized read/parser lane before creating any payload. This also covers one
    // concurrent reply worker on RuntimeServices' two-worker pool; it is an admission weight.
    private static final long COORDINATOR_RESERVATION_BYTES = COORDINATOR_QUEUE_BYTES
            + GroupLeaveMonitorSettings.WORKSPACE_BYTES + GroupLeaveMonitorSettings.ADAPTER_STATE_BYTES;
    private static final long MAX_INVITE_QUEUE_BYTES = 48L * 1024;
    private final FeatureContext feature;
    private final Application application;
    private final ClassLoader loader;
    private final HostDirectory directory;
    private final GroupLeaveMembershipProvider provider;
    private final GroupLeaveMembershipRuntime membership;
    private final GroupLeaveNoticeRuntime notice;
    private final GroupLeaveReplyRuntime reply;
    private final GroupLeaveDatabaseObserver databaseObserver;
    private final BudgetCache<String, GroupLeaveMonitorRuntime> queueCache;
    private final GroupRealNameTailStore realNameTails;
    private final RealNameTailPersistence realTailPersistence;
    private final Object lock = new Object();
    private final LinkedHashMap<String, Change> changes = new LinkedHashMap<>();
    private final ArrayDeque<InviteMessage> inviteMessages = new ArrayDeque<>();
    private boolean draining, reconcileAll, closed, preloaded;
    private volatile boolean cleanupComponentsComplete, queueCacheReleased;
    private long drainTicket;
    private long inviteQueueBytes;
    private final Field storedMessage, talker, content, sent, messageType;

    private record Change(String room, String row, boolean members, boolean roomData, boolean deleted) { }
    private record InviteMessage(String room, String sender, String content, String xml) {
        long weight() { return 256L + 2L * (room.length() + sender.length() + content.length() + xml.length()); }
    }

    public GroupLeaveMonitorRuntime(FeatureContext feature, Application application) throws Exception {
        HostEnvironment.requireWorker();
        this.feature = java.util.Objects.requireNonNull(feature);
        this.application = java.util.Objects.requireNonNull(application);
        loader = application.getClassLoader();
        var profile = feature.requireHostCapability(com.nice.mm.core.host.HostCapability.GROUP_LEAVE_MONITOR);
        queueCache = feature.<String, GroupLeaveMonitorRuntime>cache(this);
        feature.own(this); // reverse cleanup closes the owner before its deferred cache wrapper
        long reservation = COORDINATOR_RESERVATION_BYTES;
        if (feature.setting(GroupLeaveMonitorSettings.REPLY_ENABLE)) reservation += REAL_TAIL_RESTORE_PEAK_BYTES;
        else reservation += GroupLeaveMonitorSettings.FRAMEWORK_CONFIGURATION_BYTES;
        queueCache.put("group-leave-coordinator", this, reservation);
        directory = feature.capability(HostDomains.DIRECTORY).get();
        provider = new GroupLeaveMembershipProvider(feature, directory);
        feature.own(provider);
        realNameTails = new GroupRealNameTailStore();
        realTailPersistence = feature.setting(GroupLeaveMonitorSettings.REPLY_ENABLE)
                ? new RealNameTailPersistence(application, directory.account()) : null;
        notice = new GroupLeaveNoticeRuntime(feature, application);
        if (feature.setting(GroupLeaveMonitorSettings.REPLY_ENABLE)) {
            Map<String, Object> canonical = canonicalConfiguration(feature);
            reply = new GroupLeaveReplyRuntime(feature, application, profile.versionCode(), loader, canonical,
                    this::resolveMemberInfo, feature::report);
        } else reply = null;
        membership = new GroupLeaveMembershipRuntime(feature, this);
        Class<?> resultClass = Class.forName("com.tencent.mm.modelbase.q0", false, loader);
        Class<?> messageClass = Class.forName(profile == com.nice.mm.core.host.HostProfile.V8080_3220
                ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9", false, loader);
        storedMessage = field(resultClass, "a", messageClass);
        talker = field(messageClass, "field_talker", String.class);
        content = field(messageClass, "field_content", String.class);
        sent = field(messageClass, "field_isSend", int.class);
        messageType = field(messageClass, "field_type", int.class);
        databaseObserver = new GroupLeaveDatabaseObserver(feature, directory, loader, this::onCommittedChange);
        databaseObserver.install();
        installInviteMessages();
        enqueueReconcile();
    }

    private void installInviteMessages() throws Exception {
        PaymentMessagePayload payloads = new PaymentMessagePayload(feature.hostProfile().versionCode(), loader);
        feature.modify(payloads.resultEntryPoint(), call -> {
            Object result = call.proceed();
            if (result != null && feature.isActive()) {
                try {
                    Object msg = storedMessage.get(result);
                    Object payload = payloads.unwrap(call.argument(0));
                    if (msg != null && payload != null && sent.getInt(msg) == 0 && messageType.getInt(msg) == 10000) {
                        String room = (String) talker.get(msg);
                        String storedContent = (String) content.get(msg);
                        String payloadContent = payloads.content(payload);
                        if (validGroup(room) && storedContent != null && payloadContent != null
                                && storedContent.length() <= 32768 && payloadContent.length() <= 32768
                                && (storedContent.contains("sysmsg") || payloadContent.contains("sysmsg")
                                    || storedContent.contains("addchatroom") || payloadContent.contains("addchatroom"))) {
                            String sender = payloads.from(payload);
                            if (sender == null || sender.isBlank()) sender = senderFrom(storedContent);
                            if (sender == null) sender = "";
                            if (sender.length() > 512) enqueueReconcile();
                            else enqueueInviteMessage(new InviteMessage(room, sender.trim(), storedContent, payloadContent));
                        }
                    }
                } catch (Throwable failure) { feature.report(failure); }
            }
            return result;
        });
    }

    private void onCommittedChange(GroupLeaveDatabaseObserver.Change event) {
        if (event == null || !feature.isActive()) return;
        String room = event.roomId();
        String row = event.rowId();
        if (!validGroup(room)) {
            enqueueReconcile();
            return;
        }
        enqueue(new Change(room, row == null || row.isBlank() ? null : row,
                event.memberListChanged(), event.roomDataChanged(), event.deleted()));
    }

    private void enqueueReconcile() { enqueue(null); }
    private void enqueue(Change change) {
        boolean start = false;
        synchronized (lock) {
            if (closed || !feature.isActive()) return;
            if (change == null) {
                reconcileAll = true;
                changes.clear();
            } else if (!reconcileAll) {
                Change old = changes.get(change.room());
                if (old != null) {
                    changes.put(change.room(), new Change(change.room(), change.row(), old.members() || change.members(),
                            old.roomData() || change.roomData(), change.deleted()));
                } else if (changes.size() >= MAX_PENDING_GROUPS) {
                    reconcileAll = true;
                    changes.clear();
                } else changes.put(change.room(), change);
            }
            if (!draining) { draining = true; drainTicket++; start = true; }
        }
        if (start) scheduleDrain();
    }
    private void enqueueInviteMessage(InviteMessage message) {
        boolean start = false;
        long weight = message.weight();
        if (weight > MAX_INVITE_QUEUE_BYTES) {
            synchronized (lock) {
                if (closed || !feature.isActive()) return;
                reconcileAll = true; changes.clear();
                if (!draining) { draining = true; drainTicket++; start = true; }
            }
            if (start) scheduleDrain();
            return;
        }
        synchronized (lock) {
            if (closed || !feature.isActive()) return;
            if (inviteQueueBytes + weight > MAX_INVITE_QUEUE_BYTES) {
                // Preserve prior names; reconciliation recovers membership/inviters, not dropped
                // system-message-only display names.
                reconcileAll = true;
                changes.clear();
                if (!draining) { draining = true; drainTicket++; start = true; }
            } else {
                inviteMessages.addLast(message);
                inviteQueueBytes += weight;
                if (!draining) { draining = true; drainTicket++; start = true; }
            }
        }
        if (start) scheduleDrain();
    }
    private void scheduleDrain() {
        final long ticket;
        synchronized (lock) {
            if (!draining) return;
            if (closed) {
                draining = false;
                ticket = drainTicket;
            } else ticket = drainTicket;
        }
        if (closed) { releaseQueueCache(); return; }
        try { feature.submit(() -> drain(ticket), () -> drainExited(ticket)); }
        catch (RuntimeException rejected) {
            boolean release;
            synchronized (lock) {
                if (ticket != drainTicket) return;
                changes.clear(); inviteMessages.clear(); inviteQueueBytes = 0;
                reconcileAll = false; draining = false;
                release = closed;
            }
            feature.requestReinstallation();
            feature.report(rejected);
            if (release) releaseQueueCache();
        }
    }
    private void drainExited(long ticket) {
        boolean reschedule = false, release = false;
        synchronized (lock) {
            if (ticket == drainTicket) {
                if (closed || !feature.isActive()) draining = false;
                else if (reconcileAll || !changes.isEmpty() || !inviteMessages.isEmpty()) {
                    drainTicket++;
                    reschedule = true;
                } else draining = false;
            }
            release = closed && !draining;
        }
        if (release) releaseQueueCache();
        else if (reschedule) scheduleDrain();
    }
    private void drain(long ticket) {
        synchronized (lock) { if (ticket != drainTicket || closed) return; }
        try { drainLoop(); }
        catch (Throwable failure) { feature.report(failure); }
    }
    private void drainLoop() {
        HostEnvironment.requireWorker();
        while (feature.isActive()) {
            Change next;
            InviteMessage message = null;
            boolean reconcile;
            synchronized (lock) {
                if (closed) { changes.clear(); inviteMessages.clear(); inviteQueueBytes = 0; reconcileAll = false; return; }
                if (reconcileAll) {
                    reconcileAll = false; next = null; reconcile = true;
                } else if (!changes.isEmpty()) {
                    var iterator = changes.values().iterator();
                    next = iterator.next(); iterator.remove(); reconcile = false;
                } else if (!inviteMessages.isEmpty()) {
                    message = inviteMessages.removeFirst();
                    inviteQueueBytes -= message.weight();
                    next = null; reconcile = false;
                } else return;
            }
            try {
                if (reconcile) reconcileAllGroups();
                else if (next != null) process(next);
                else if (message != null) {
                    ensureIdentity();
                    notice.onObservedInviteMessage(message.room(), message.sender(), message.content(), message.xml());
                }
            } catch (Throwable failure) {
                feature.report(failure);
                if (failure instanceof RejectedExecutionException && feature.isActive()) feature.requestReinstallation();
            }
        }
    }

    private void reconcileAllGroups() throws Exception {
        ensureIdentity();
        List<String> groups = provider.groups();
        var found = new LinkedHashSet<String>(groups);
        boolean initial = !preloaded;
        for (String group : groups) {
            if (!feature.isActive()) return;
            GroupLeaveMembershipRuntime.Snapshot snapshot = provider.read(group);
            if (snapshot == null || !snapshot.complete()) { membership.invalidate(group); continue; }
            if (initial) membership.preload(snapshot);
            else if (!membership.hasBaseline(group)) membership.observe(snapshot);
            else {
                GroupLeaveMembershipRuntime.Result result = membership.observe(snapshot);
                if (result != GroupLeaveMembershipRuntime.Result.WARMUP
                        && result != GroupLeaveMembershipRuntime.Result.BASELINE
                        && result != GroupLeaveMembershipRuntime.Result.INVALIDATED)
                    membership.roomDataChanged(snapshot);
            }
        }
        membership.removeAbsent(found);
        preloaded = true;
    }

    private void process(Change change) throws Exception {
        ensureIdentity();
        if (change.deleted()) { membership.invalidate(change.room()); return; }
        GroupLeaveMembershipRuntime.Snapshot snapshot = provider.read(change.room());
        if (snapshot == null) { membership.invalidate(change.room()); return; }
        if (!snapshot.complete()) { membership.invalidate(change.room()); return; }
        if (change.members()) {
            GroupLeaveMembershipRuntime.Result result = membership.observe(snapshot);
            if (change.roomData() && result != GroupLeaveMembershipRuntime.Result.WARMUP
                    && result != GroupLeaveMembershipRuntime.Result.BASELINE
                    && result != GroupLeaveMembershipRuntime.Result.INVALIDATED)
                membership.roomDataChanged(snapshot);
        } else if (change.roomData()) membership.roomDataChanged(snapshot);
    }

    private void ensureIdentity() throws Exception {
        if (!feature.isActive()) throw new RejectedExecutionException("Group leave monitor generation closed");
        provider.verifyCurrent();
    }
    private boolean identityUsable() {
        try { ensureIdentity(); return true; }
        catch (Throwable failure) {
            if (feature.isActive()) feature.report(failure);
            return false;
        }
    }

    @Override public void onMemberSnapshot(String room, List<String> members, Map<String, String> nicknames) {
        if (identityUsable()) notice.onMemberSnapshot(room, members, nicknames);
    }
    @Override public void onMemberLeft(String room, String member, String oldNick) {
        if (!identityUsable()) return;
        notice.rememberMemberDisplay(room, member, oldNick);
        notice.onMemberLeft(room, member);
        if (reply != null) reply.onMemberChange("left", room, member, oldNick);
    }
    @Override public void onMemberJoined(String room, String member, String inviter, String groupNickname) {
        if (!identityUsable()) return;
        notice.onMemberJoined(room, member, inviter);
        if (reply != null) reply.onMemberChange("join", room, member, groupNickname);
    }
    @Override public void onRoomDataChanged(String room, Map<String, String> inviters) {
        if (identityUsable()) notice.onRoomDataChanged(room, inviters);
    }
    @Override public void onWarmup(String room) {
        if (identityUsable()) notice.clearPendingInviteDetails(room);
    }

    private GroupLeaveReplyRuntime.MemberInfo resolveMemberInfo(String room, String member, String cachedNick) throws Exception {
        HostEnvironment.requireWorker();
        ensureIdentity();
        GroupLeaveMembershipProvider.ContactNames contacts = provider.contactNames(member);
        String nickname = contacts.nickname();
        String remark = contacts.remark();
        String observed = notice.observedMemberName(room, member);
        String groupNick = cleanResolvedName(cachedNick, member);
        if (groupNick.isEmpty()) groupNick = cleanResolvedName(observed, member);
        if (groupNick.isEmpty()) groupNick = cleanResolvedName(directory.memberDisplayName(room, member), member);
        String primaryName = !groupNick.isEmpty() && !groupNick.equals(remark) ? groupNick
                : !nickname.isEmpty() ? nickname : !remark.isEmpty() ? remark : member;
        String userName = !nickname.isEmpty() ? nickname : !remark.isEmpty() ? remark
                : !observed.isEmpty() ? observed : !groupNick.isEmpty() ? groupNick : member;
        HostDirectory.RealTailContact profile = directory.realTailContact(member);
        RealTailTextSettings tailSettings = readRealTailTextSettings();
        String realNameTail = currentRealNameTail(member);
        if (!realNameTail.isEmpty() && tailSettings.prefixEnabled() && !tailSettings.prefix().isEmpty())
            realNameTail = tailSettings.prefix() + realNameTail.substring(realNameTail.length() - 1);
        String gender = switch (profile.gender()) {
            case 1 -> tailSettings.male();
            case 2 -> tailSettings.female();
            default -> tailSettings.unknown();
        };
        String region = profile.region().trim().replaceAll("\\s+", " ");
        String groupName = directory.groupTitle(room);
        String avatar = directory.avatarUrl(member);
        ensureIdentity();
        return new GroupLeaveReplyRuntime.MemberInfo(userName, primaryName, realNameTail, gender, region, groupName, avatar);
    }

    private record RealTailTextSettings(boolean prefixEnabled, String prefix,
                                        String male, String female, String unknown) {
        static RealTailTextSettings defaults() {
            return new RealTailTextSettings(false, "", "男", "女", "");
        }
    }

    /** Read only five display scalars; decoding another feature's complete configuration is unnecessary. */
    private RealTailTextSettings readRealTailTextSettings() throws Exception {
        ensureIdentity();
        Bundle result = application.getContentResolver().call(ConfigStore.URI, "group-leave-real-tail-text", null, null);
        if (result == null || !result.getBoolean("ok", false))
            throw new IllegalStateException("Real-name display settings unavailable");
        RealTailTextSettings settings = new RealTailTextSettings(result.getBoolean("prefixEnabled", false),
                GroupRealNameTailSettings.cleanText(result.getString("prefix", ""), 8),
                GroupRealNameTailSettings.cleanText(result.getString("male", "男"), 12),
                GroupRealNameTailSettings.cleanText(result.getString("female", "女"), 12),
                GroupRealNameTailSettings.cleanText(result.getString("unknown", ""), 12));
        ensureIdentity();
        return settings;
    }

    /** Refresh the independent persisted cache on reply workers so later successes stay visible. */
    private String currentRealNameTail(String member) throws Exception {
        synchronized (realNameTails) {
            ensureIdentity();
            if (realTailPersistence != null) {
                try { realTailPersistence.restore(realNameTails); }
                catch (Exception failure) { realNameTails.clear(); feature.report(failure); }
            }
            ensureIdentity();
            return realNameTails.cachedTail(member);
        }
    }
    private static String cleanResolvedName(String value, String member) {
        if (value == null) return "";
        String clean = value.trim();
        return clean.length() <= 4096 && !clean.equals(member) && !clean.equals("null") ? clean : "";
    }

    private static Map<String, Object> canonicalConfiguration(FeatureContext feature) {
        var values = new LinkedHashMap<String, Object>();
        for (SettingKey<?> key : GroupLeaveMonitorSettings.ALL_SETTINGS) values.put(key.id(), readSetting(feature, key));
        return Map.copyOf(values);
    }
    private static <T> Object readSetting(FeatureContext feature, SettingKey<T> key) { return feature.setting(key); }
    private static String senderFrom(String value) {
        int marker = value.indexOf(":\n");
        if (marker <= 0 || marker > 512) return "";
        return value.substring(0, marker).trim();
    }
    private static boolean validGroup(String group) {
        return group != null && group.length() <= 512
                && (group.endsWith("@chatroom") || group.endsWith("@im.chatroom"));
    }
    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = HostReflection.findField(owner, name);
        if (field.getType() != type || java.lang.reflect.Modifier.isStatic(field.getModifiers()))
            throw new NoSuchFieldException("Group leave message field signature");
        field.setAccessible(true);
        return field;
    }

    @Override public void close() {
        boolean release;
        synchronized (lock) {
            closed = true;
            changes.clear();
            inviteMessages.clear();
            inviteQueueBytes = 0;
            reconcileAll = false;
            release = !draining;
        }
        boolean complete = true;
        complete &= closePart(membership);
        complete &= closePart(notice);
        complete &= closePart(reply);
        complete &= closePart(provider);
        complete &= closePart(databaseObserver);
        cleanupComponentsComplete = complete;
        if (release) releaseQueueCache();
    }

    @Override public boolean cleanupComplete() {
        synchronized (lock) {
            return closed && !draining && cleanupComponentsComplete
                    && (queueCache == null || queueCacheReleased);
        }
    }

    private boolean closePart(AutoCloseable resource) {
        if (resource == null) return true;
        try {
            resource.close();
            return !(resource instanceof DeferredCleanup deferred) || deferred.cleanupComplete();
        }
        catch (Throwable failure) { feature.reportCleanup(failure); return false; }
    }

    private void releaseQueueCache() {
        synchronized (lock) {
            if (!closed || draining || !cleanupComponentsComplete || queueCacheReleased) return;
        }
        if (realNameTails != null) realNameTails.clear();
        if (queueCache == null) { queueCacheReleased = true; return; }
        try { queueCache.close(); queueCacheReleased = true; }
        catch (Throwable failure) { feature.reportCleanup(failure); }
    }
}
