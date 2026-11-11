package com.nice.mm.runtime.features.redpacket.core;

import android.text.TextUtils;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Map;
// Host configuration patches contain at most two immutable fields.
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.PaymentSettingSnapshot;
import com.nice.mm.core.feature.PaymentTransactions;
import java.util.function.Consumer;

import com.nice.mm.runtime.host.payment.RedPacketParser;

/**
 * 记录开启保护后新出现的群聊，并自动写入关闭状态的适用聊天规则。
 */
public final class RedPacketNewGroupBlocker {
    private final com.nice.mm.runtime.host.payment.PaymentGroups groups;
    private AutoCloseable subscription;
    private final RedPacketSettings settings;
    private final FeatureContext featureContext;
    private final Consumer<String> logger;
    private volatile boolean destroyed;
    private static final com.nice.mm.core.lifecycle.StateCapacity GLOBAL_REVISIONS =
            new com.nice.mm.core.lifecycle.StateCapacity(2L*1024*1024);
    private final com.nice.mm.core.feature.PaymentStatRecovery recovery;
    private final com.nice.mm.runtime.host.payment.PaymentMainQueue retries;
    private final com.nice.mm.core.lifecycle.BoundedStateMap<String,GroupRevision> revisions =
            new com.nice.mm.core.lifecycle.BoundedStateMap<>(512,
                    new com.nice.mm.core.lifecycle.StateCapacity(1024L*1024, GLOBAL_REVISIONS), (key,value)->128L+key.length()*2L+(value.label==null?0:value.label.length()*2L), this);
    private static final class GroupRevision {
        final long number;
        final boolean removed, inserted;
        final String label;
        GroupRevision(long number, boolean removed, boolean inserted, String label) {
            this.number=number;this.removed=removed;this.inserted=inserted;this.label=label;
        }
        boolean same(boolean removed, boolean inserted, String label) {
            return this.removed==removed && this.inserted==inserted && java.util.Objects.equals(this.label,label);
        }
    }
    private long sequence;
    private long reconciledThrough;
    public void destroy() {
        AutoCloseable handle;
        synchronized(this) { destroyed = true; handle = subscription; subscription = null; }
        try { if (handle != null) handle.close(); } catch (Exception failure) { featureContext.report(failure); }
        recovery.close(); retries.close(); revisions.close();
    }
    private volatile boolean subscribed;
    private volatile boolean baselineLoaded;

    public RedPacketNewGroupBlocker(RedPacketSettings settings, com.nice.mm.runtime.host.payment.PaymentGroups groups, Consumer<String> logger) throws Exception {
        this.groups = java.util.Objects.requireNonNull(groups);
        this.settings = settings;
        this.featureContext = settings.getFeatureContext();
        this.logger = logger;
        this.retries = com.nice.mm.runtime.host.payment.PaymentMainQueue.open(featureContext);
        this.recovery = new com.nice.mm.core.feature.PaymentStatRecovery((delay,action)->retries.post("new-group-replay",delay,action));
        featureContext.own(recovery);
        featureContext.own(revisions);
    }

    public AutoCloseable install() {
        synchronized (this) {
            if (destroyed || subscribed) return null;
            subscribed = true;
        }
        try {
            // Subscribe first: revisions prevent a concurrent baseline from resurrecting a delete.
            AutoCloseable handle = groups.subscribe(this::handleChatroomChange);
            if (handle == null) throw new IllegalStateException("Payment group subscription unavailable");
            synchronized (this) {
                if (!destroyed) subscription = handle;
            }
            if (destroyed) { handle.close(); return null; }
            preloadKnownGroups();
            return this::destroy;
        } catch (Exception failure) {
            destroy();
            featureContext.report(failure);
            throw new IllegalStateException("Payment group installation failed", failure);
        }
    }
    private void preloadKnownGroups() { preloadKnownGroups(false); }
    private void preloadKnownGroups(boolean reconcile) {
        try {
            // Enumeration itself may fail before a transaction exists; include it in finite recovery.
            boolean accepted = recovery.offer(com.nice.mm.core.feature.PaymentStatistics.amountIdentity(reconcile ? "group-reconcile:" + nextReconcile() : "group-baseline"),true, receipt -> {
                java.util.concurrent.atomic.AtomicLong scanned = new java.util.concurrent.atomic.AtomicLong(-1);
                return settings.transact(fresh -> {
                if (destroyed || !featureContext.isActive()) return Map.of();
                // transact derives on the managed worker, including retry after a main-thread wakeup.
                long cutoff;
                synchronized (this) { cutoff = sequence; }
                Set<String> baseline = new LinkedHashSet<>();
                java.util.List<String> rooms;
                try { rooms = groups.groups(); }
                catch (Exception failure) { throw new IllegalStateException("Payment group enumeration failed", failure); }
                for (String room : rooms) {
                    String id = normalizeGroupId(room);
                    if (!TextUtils.isEmpty(id)) baseline.add(id);
                    if(baseline.size()>512)throw new java.util.concurrent.RejectedExecutionException("New group baseline capacity");
                }
                String encoded = join(baseline);
                if (reconcile) scanned.set(cutoff);
                Set<String> known = readIdSet(fresh.getString(RedPacketSettings.KEY_BLOCK_NEW_GROUP_KNOWN, ""));
                boolean changed=false;
                String bindings = fresh.getString(RedPacketRuleConfig.KEY_BINDINGS, "");
                boolean bindingsChanged = false;
                if (reconcile) {
                    for (String id : new LinkedHashSet<>(known)) {
                        GroupRevision revision = currentRevision(id);
                        if (!baseline.contains(id) && (revision == null || revision.number <= cutoff))
                            changed |= known.remove(id);
                    }
                }
                for(String id:readIdSet(encoded)) {
                    GroupRevision revision = currentRevision(id);
                    if ((!reconcile && revision != null) || (reconcile && revision != null && revision.number > cutoff)) continue;
                    boolean added = known.add(id);
                    changed |= added;
                    if (reconcile && added && baselineLoaded && fresh.getBoolean(RedPacketSettings.KEY_BLOCK_NEW_GROUP_ENABLE, false)) {
                        String next = disabledBinding(fresh, id, null, bindings);
                        if (next != null) { bindings = next; bindingsChanged = true; }
                    }
                }
                if(!changed)return Map.of();
                if (bindingsChanged) return Map.of(RedPacketSettings.KEY_BLOCK_NEW_GROUP_KNOWN, join(known), RedPacketRuleConfig.KEY_BINDINGS, bindings);
                return Map.of(RedPacketSettings.KEY_BLOCK_NEW_GROUP_KNOWN, join(known));
            }, result -> {
                if (reconcile && scanned.get() >= 0 && (result == PaymentTransactions.Result.COMMITTED || result == PaymentTransactions.Result.UNCHANGED)) {
                    synchronized (this) { reconciledThrough = Math.max(reconciledThrough, scanned.get()); }
                }
                receipt.accept(result);
                if (!destroyed && (result == PaymentTransactions.Result.COMMITTED ||
                        result == PaymentTransactions.Result.UNCHANGED)) baselineLoaded = true;
                else if (!destroyed) log("新群基线提交失败");
            });
            });
            if (!accepted) log("新群基线提交被拒绝");
        } catch (Throwable failure) {
            featureContext.report(failure);
        }
    }
    private synchronized long nextReconcile() { return ++sequence; }
    private void handleChatroomChange(com.nice.mm.runtime.host.payment.PaymentGroups.Change change) {
        if (destroyed || !featureContext.isActive() || change == null) return;
        if ("reconcile".equals(change.operation())) { preloadKnownGroups(true); return; }
        String groupId = normalizeGroupId(change.id());
        if (TextUtils.isEmpty(groupId)) return;
        boolean removed = "delete".equals(change.operation());
        boolean inserted = "insert".equals(change.operation());
        // Snapshot only bounded strings; never retain the host change/model across worker scheduling.
        String label = change.label();
        if(groupId.length()>8192 || (label!=null&&label.length()>8192)){reportRejected();return;}
        boolean accepted;
        synchronized(this){
            if(destroyed || !featureContext.isActive()) return;
            GroupRevision previous = revisions.get(groupId);
            if(previous!=null && previous.number > reconciledThrough && previous.same(removed,inserted,label))return;
            GroupRevision revision = new GroupRevision(++sequence,removed,inserted,label);
            try { revisions.put(groupId,revision); }
            catch(java.util.concurrent.RejectedExecutionException rejected){reportRejected();return;}
            String event=com.nice.mm.core.feature.PaymentStatistics.amountIdentity("group:"+revision.number+":"+groupId);
            accepted = recovery.enqueue(event,true, receipt -> settings.transact(fresh -> {
            synchronized (this) { if (revision.number <= reconciledThrough) return Map.of(); }
            if(currentRevision(groupId)!=revision)return Map.of();
            if (destroyed || !featureContext.isActive()) return Map.of();
            Set<String> known = readIdSet(fresh.getString(RedPacketSettings.KEY_BLOCK_NEW_GROUP_KNOWN, ""));
            if (removed) return known.remove(groupId)
                    ? Map.of(RedPacketSettings.KEY_BLOCK_NEW_GROUP_KNOWN, join(known)) : Map.of();
            if (!known.add(groupId)) return Map.of();
            String encodedKnown = join(known);
            if ((inserted || baselineLoaded) && fresh.getBoolean(RedPacketSettings.KEY_BLOCK_NEW_GROUP_ENABLE, false)) {
                String bindings = disabledBinding(fresh, groupId, label);
                if (bindings != null) return Map.of(
                        RedPacketSettings.KEY_BLOCK_NEW_GROUP_KNOWN, encodedKnown,
                        RedPacketRuleConfig.KEY_BINDINGS, bindings);
            }
            return Map.of(RedPacketSettings.KEY_BLOCK_NEW_GROUP_KNOWN, encodedKnown);
        }, result -> {
            receipt.accept(result);
            if (!destroyed && result != PaymentTransactions.Result.COMMITTED &&
                    result != PaymentTransactions.Result.UNCHANGED) log("新群保护提交失败");
        }));
            if(!accepted) {
                if(previous==null) revisions.remove(groupId);
                else revisions.put(groupId,previous);
            }
        }
        if (!accepted) log("新群保护提交被拒绝");
        else recovery.dispatch();
    }
    private synchronized GroupRevision currentRevision(String id) { return revisions.get(id); }
    private String disabledBinding(PaymentSettingSnapshot fresh, String targetId, String label) {
        return disabledBinding(fresh, targetId, label, fresh.getString(RedPacketRuleConfig.KEY_BINDINGS, ""));
    }
    private String disabledBinding(PaymentSettingSnapshot fresh, String targetId, String label, String raw) {
        java.util.List<RedPacketRuleBinding> next = new java.util.ArrayList<>(RedPacketRuleConfig.parseBindings(raw));
        for (RedPacketRuleBinding binding : next) {
            if (TextUtils.equals(RedPacketRuleConfig.bindingKey(binding.getTargetId()),
                    RedPacketRuleConfig.bindingKey(targetId))) return null;
        }
        next.add(new RedPacketRuleBinding(RedPacketRuleConfig.bindingKey(targetId), targetId,
                bindingLabel(targetId, label), false, defaultTemplateId(fresh), false, null));
        return RedPacketRuleConfig.encodeBindings(next);
    }
    private String defaultTemplateId(PaymentSettingSnapshot fresh) {
        java.util.List<RedPacketRuleTemplate> templates = RedPacketRuleConfig.parseTemplates(
                fresh.getString(RedPacketRuleConfig.KEY_TEMPLATES, ""));
        String defaultId = fresh.getString(RedPacketRuleConfig.KEY_DEFAULT_TEMPLATE_ID, "").trim();
        for (RedPacketRuleTemplate template : templates) {
            if (TextUtils.equals(template.getId(), defaultId)) return defaultId;
        }
        return templates.size() == 1 ? templates.get(0).getId() : "";
    }
    private String bindingLabel(String groupId, String observedName) {
        if (!TextUtils.isEmpty(observedName)) return observedName;
        return groupId;
    }
    private Set<String> readIdSet(String raw) {
        Set<String> result = new LinkedHashSet<>();
        if (TextUtils.isEmpty(raw)) return result;
        String[] parts = raw.split("[|,，\\n\\r]+");
        for (String part : parts) {
            String groupId = normalizeGroupId(part);
            if (!TextUtils.isEmpty(groupId)) result.add(groupId);
        }
        return result;
    }

    private String join(Set<String> values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            String groupId = normalizeGroupId(value);
            if (TextUtils.isEmpty(groupId)) continue;
            if(builder.length()+groupId.length()+1>4096)throw new java.util.concurrent.RejectedExecutionException("New group setting capacity");
            if (builder.length() > 0) builder.append('\n');
            builder.append(groupId);
        }
        return builder.toString();
    }

    private String normalizeGroupId(String value) {
        String groupId = RedPacketParser.normalizeUsername(value);
        return RedPacketParser.isGroupTalker(groupId) ? groupId : "";
    }

    private void reportRejected(){featureContext.report(new java.util.concurrent.RejectedExecutionException("New group update unavailable"));}
    private void log(String message) { reportRejected(); }
}
