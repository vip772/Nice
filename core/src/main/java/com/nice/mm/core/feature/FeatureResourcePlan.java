package com.nice.mm.core.feature;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.ToLongFunction;

/** A checked capacity plan, built once before native installation. Declarations do not allocate payloads or threads. */
public final class FeatureResourcePlan {
    public static final int MAX_FEATURES = 256;
    // These are admission weights, not measured process RAM; owner partitions remain independent.
    public static final long MAX_CACHE_BYTES = (98L + 4L + 128L + 136L + 52L + 33L + 28L + 32L + 17L) * 1024 * 1024
            + GroupMemberHistorySettings.STATE_BYTES + FloatingGroupStatisticsSettings.FRIEND_DIRECT_STATE_BYTES
            + 6L * 1024 * 1024 + GroupLeaveMonitorSettings.STATE_BYTES + GroupRenameMonitorSettings.STATE_BYTES
            + ChatToolbarSettings.STATE_BYTES + VoiceToTextSettings.STATE_BYTES + VoicePreviewSettings.STATE_BYTES
            + VoicePlaybackTakeoverSettings.STATE_BYTES + GroupNicknameWidthSettings.STATE_BYTES
            + MultiVoiceForwardSettings.STATE_BYTES + MultiVoiceMergeSettings.STATE_BYTES
            + NewGroupMuteSettings.STATE_BYTES + HomeCapsuleSettings.STATE_BYTES + RedPacketDetailsSettings.STATE_BYTES + SnsCardSettings.STATE_BYTES
            + (long) ScriptPluginSettings.MAX_RUNNING * ScriptPluginSettings.STORED_MESSAGE_RECENT_BYTES
            + ScriptPluginSettings.PLUS_MENU_STATE_BYTES + ScriptPluginSettings.MESSAGE_MENU_STATE_BYTES
            + ScriptPluginSettings.PCM_M4A_STATE_BYTES + ScriptPluginSettings.PL_ROOM_JOURNAL_BYTES
            + ScriptPluginSettings.PL_ROOM_HISTORY_BYTES + QuoteXiaoweiSettings.STATE_BYTES
            + VoicePanelSettings.STATE_BYTES;
    private final Map<String, FeatureBudget> budgets;
    public FeatureResourcePlan(Collection<FeatureDefinition> definitions) {
        if (definitions.isEmpty() || definitions.size() > MAX_FEATURES)
            throw new IllegalArgumentException("Feature declaration capacity exceeded");
        Map<String, FeatureBudget> next = new HashMap<>();
        var reservedOwners = java.util.Set.of(
                "database_write_sharing", "database_transaction_sharing", "group_notice_link_sharing",
                "plus_menu_sharing", "database_query_sharing", "payment_message_sharing",
                "chat_binding_observers", "native_system_notice", "chat_message_binding",
                "chat_name_sharing", "before_transfer_sharing", "red_packet_scene_sharing",
                "forward_menu_sharing", "sns_fake_shared", "game_emoji_send_sharing",
                "home_surface_sharing", "view_group_touch_sharing", "event_dispatch_sharing",
                "floating_surface_sharing", "home_bar_sharing", "avatar_shape_sharing",
                "entry_lifecycle_sharing", "message_insert_sharing", "message_source_sharing", "quote_send_sharing");
        for (FeatureDefinition definition : definitions) {
            if (reservedOwners.contains(definition.id())) throw new IllegalArgumentException("Reserved adapter owner");
            if (!definition.budget().declared() || next.putIfAbsent(definition.id(), definition.budget()) != null)
                throw new IllegalArgumentException("Missing or duplicate feature resource declaration");
        }
        budgets = Map.copyOf(next);
        requireTotal(FeatureBudget::modifyingTargets, 4096);
        requireTotal(FeatureBudget::handles, 8192);
        requireTotal(FeatureBudget::ownedHandles, 8192);
        requireTotal(FeatureBudget::observations, 4096);
        requireTotal(FeatureBudget::taskSlots, 2048);
        requireTotal(FeatureBudget::cacheBytes, MAX_CACHE_BYTES);
        requireTotal(FeatureBudget::cacheEntries, 65536);
        requireTotal(FeatureBudget::capabilityLeases, 1024);
        requireTotal(FeatureBudget::afterTargets, 1024);
        requireTotal(FeatureBudget::scopedTargets, 1024);
    }
    private void requireTotal(ToLongFunction<FeatureBudget> field, long maximum) {
        if (total(field) > maximum) throw new IllegalArgumentException("Declared runtime envelope exceeded");
    }
    public long total(ToLongFunction<FeatureBudget> field) {
        long total = 0;
        for (FeatureBudget budget : budgets.values()) total = Math.addExact(total, field.applyAsLong(budget));
        return total;
    }
    public int features() { return budgets.size(); }
    public FeatureBudget budget(String id) {
        FeatureBudget budget = budgets.get(id);
        if (budget == null) throw new IllegalArgumentException("Undeclared resource owner");
        return budget;
    }
    public Map<String, Long> partitions(ToLongFunction<FeatureBudget> field) {
        Map<String, Long> result = new HashMap<>();
        budgets.forEach((id, budget) -> result.put(id, field.applyAsLong(budget)));
        return Map.copyOf(result);
    }
    public Map<String, Integer> modifyingPartitions() {
        Map<String, Integer> result = new HashMap<>();
        budgets.forEach((id, budget) -> result.put(id, budget.modifyingTargets()));
        // Exact reviewed adapters retain their own physical partition and caller-specific subscriptions.
        addAdapter(result, "database_write_sharing", 9);
        addAdapter(result, "database_transaction_sharing", 7);
        addAdapter(result, "group_notice_link_sharing", 1);
        addAdapter(result, "plus_menu_sharing", 2);
        addAdapter(result, "database_query_sharing", 12);
        addAdapter(result, "payment_message_sharing", 2);
        addAdapter(result, "chat_name_sharing", 2);
        addAdapter(result, "before_transfer_sharing", 1);
        addAdapter(result, "red_packet_scene_sharing", 1);
        addAdapter(result, "chat_message_binding", 3);
        addAdapter(result, "message_insert_sharing", 1);
        addAdapter(result, "message_source_sharing", 2);
        addAdapter(result, "forward_menu_sharing", 11);
        addAdapter(result, "sns_fake_shared", 7);
        addAdapter(result, "game_emoji_send_sharing", 1);
        // Command capture and specified mentions enclose one exact native quote sender.
        addAdapter(result, "quote_send_sharing", 1);
        // Visibility + two home adapters + contacts/preference colour/immersive bindings.
        addAdapter(result, "home_surface_sharing", 5);
        addAdapter(result, "view_group_touch_sharing", 3);
        addAdapter(result, "event_dispatch_sharing", 1);
        // Three existing layout methods plus the two exact shared ChatFooter constructors.
        addAdapter(result, "floating_surface_sharing", 5);
        // MoreTabUI create/resume and MainUI resume; existing observers share the same native call.
        addAdapter(result, "entry_lifecycle_sharing", 3);
        addAdapter(result, "home_bar_sharing", 5);
        // Three avatar binders + two notify overloads + the reviewed item/builder notification pair.
        addAdapter(result, "avatar_shape_sharing", 7);
        addAdapter(result, "native_system_notice", Math.toIntExact(total(FeatureBudget::scopedTargets)));
        return Map.copyOf(result);
    }
    private static void addAdapter(Map<String, Integer> owners, String id, int capacity) {
        if (owners.putIfAbsent(id, capacity) != null) throw new IllegalArgumentException("Reserved adapter owner");
    }
    public Map<String, Long> handlePartitions() {
        Map<String, Long> result = new HashMap<>(partitions(FeatureBudget::handles));
        modifyingPartitions().forEach((id, count) -> result.putIfAbsent(id, count.longValue()));
        result.put("chat_binding_observers", total(budget -> (long) budget.observations() + budget.afterTargets()));
        return Map.copyOf(result);
    }
}
