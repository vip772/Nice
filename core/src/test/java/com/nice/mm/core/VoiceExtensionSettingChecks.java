package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;

/** Real schema, backup migration and independent feature scopes. */
public final class VoiceExtensionSettingChecks {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var values = new HashMap<String, Object>(schema.defaults());
        var toText = VoiceToTextSettings.ENABLED;
        var preview = VoicePreviewSettings.ENABLED;
        var chats = VoiceToTextSettings.CHATS;
        var takeover = VoicePlaybackTakeoverSettings.ENABLED;
        check(Boolean.FALSE.equals(values.get(takeover.id())) && takeover.backupPolicy() == BackupPolicy.INCLUDE,
                "Playback takeover has its own default-off backed-up key");
        check(Boolean.FALSE.equals(values.get(toText.id())) && Boolean.FALSE.equals(values.get(preview.id())), "Independent defaults off");
        check(chats.accepts("friend-a|room@chatroom") && chats.accepts(""), "Contacts and groups");
        for (String invalid : List.of("a|", "|a", "a||b", "a|a", " a", "a\nb", "a\rb", "a\0b", "a".repeat(513)))
            check(!chats.accepts(invalid), "Invalid scope rejected");
        check(chats.accepts(String.join("|", java.util.stream.IntStream.range(0,512).mapToObj(i -> "id" + i).toList())), "Exact scope capacity");
        check(!chats.accepts(String.join("|", java.util.stream.IntStream.range(0,513).mapToObj(i -> "id" + i).toList())), "Scope overflow rejected");
        values.put(toText.id(), true); values.put(chats.id(), "friend-a|room@chatroom");
        for (boolean backup : new boolean[]{false, true}) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
            check(Boolean.TRUE.equals(restored.get(toText.id())) && Boolean.FALSE.equals(restored.get(preview.id())), "Independent round trip");
            check(restored.get(chats.id()).equals(values.get(chats.id())), "Scope restored");
            values.put(toText.id(), false);
            var disabled = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
            check(disabled.get(chats.id()).equals("friend-a|room@chatroom"), "Disable preserves scope");
            values.put(toText.id(), true);
            var oldSchema = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d ->
                    !Set.of(VoiceToTextSettings.ID,VoicePreviewSettings.ID).contains(d.id())).toList());
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(oldSchema, oldSchema.defaults(), backup), backup);
            check(Boolean.FALSE.equals(migrated.get(toText.id())) && Boolean.FALSE.equals(migrated.get(preview.id()))
                    && migrated.get(chats.id()).equals(""), "Old backup defaults off");
        }
        var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream()
                .filter(d -> !d.id().equals(VoicePlaybackTakeoverSettings.ID)).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var upgraded = ConfigCodec.decode(schema, ConfigCodec.encode(previous, previous.defaults(), backup), backup);
            check(Boolean.FALSE.equals(upgraded.get(takeover.id())), "Old settings use false by default");
            for (boolean enabled : new boolean[]{false, true}) {
                var current = new HashMap<String,Object>(schema.defaults());
                current.put(takeover.id(), enabled);
                var old = new TreeMap<>(ConfigCodec.decode(previous, ConfigCodec.encode(schema, current, backup), backup));
                old.put(preview.id(), true);
                var restored = ConfigCodec.decode(schema, ConfigCodec.encode(previous, old, backup), backup);
                check(Boolean.valueOf(enabled).equals(restored.get(takeover.id())) && Boolean.TRUE.equals(restored.get(preview.id())),
                        "Downgraded edit preserves the independent new field and existing preview choice");
            }
        }
        check(FeatureCatalog.search("语音扩展").size() == 5, "Five standalone voice features");
        check(FeatureCatalog.search(VoicePlaybackTakeoverSettings.TITLE).isEmpty(), "Takeover is panel-only");
        var child = FeatureDefinitions.all().stream().filter(d -> d.id().equals(takeover.featureId())).findFirst().orElseThrow();
        var floating = VoicePlaybackTakeoverSettings.FLOATING;
        var style = VoicePlaybackTakeoverSettings.STYLE;
        check(!floating.defaultValue() && style.defaultValue().equals("icon") && !style.accepts("other"), "Style domain");
        var character = VoicePlaybackTakeoverSettings.CHARACTER_STYLE;
        check(!character.defaultValue() && character.backupPolicy() == BackupPolicy.INCLUDE && !style.accepts("ballet"),
                "New selection keeps the old enum readable");
        check(character.id().equals("voice_playback_takeover.floating_dog") &&
                VoicePlaybackTakeoverSettings.styleIn(Map.of(character.id(), true)).equals("ballet"),
                "The previous third card upgrades in place");
        try {
            VoicePlaybackTakeoverSettings.styleUpdate("dog");
            throw new AssertionError("Removed card is no longer selectable");
        } catch (IllegalArgumentException expected) { /* no fourth style */ }
        var beforeCharacter = new ConfigSchema(schema.keys().stream().filter(k -> k != character).toList());
        for (boolean backup : new boolean[]{false, true}) for (String fallback : List.of("icon", "capsule")) {
            var legacy = new HashMap<String,Object>(beforeCharacter.defaults());
            legacy.put(style.id(), fallback);
            var upgraded = new HashMap<>(ConfigCodec.decode(schema, ConfigCodec.encode(beforeCharacter, legacy, backup), backup));
            check(VoicePlaybackTakeoverSettings.styleIn(upgraded).equals(fallback), "Existing choice is retained");
            upgraded.putAll(VoicePlaybackTakeoverSettings.styleUpdate("ballet"));
            check(!VoicePlaybackTakeoverSettings.floatingIn(upgraded), "Style does not turn playback on");
            var down = new HashMap<>(ConfigCodec.decode(beforeCharacter, ConfigCodec.encode(schema, upgraded, backup), backup));
            check(down.get(style.id()).equals(fallback), "Previous build keeps its valid fallback");
            down.put(floating.id(), true);
            var back = new HashMap<>(ConfigCodec.decode(schema, ConfigCodec.encode(beforeCharacter, down, backup), backup));
            check(VoicePlaybackTakeoverSettings.styleIn(back).equals("ballet") && Boolean.TRUE.equals(back.get(floating.id())),
                    "Character preference and downgraded edit survive together");
            back.putAll(VoicePlaybackTakeoverSettings.styleUpdate(fallback));
            check(VoicePlaybackTakeoverSettings.styleIn(back).equals(fallback) && Boolean.FALSE.equals(back.get(character.id())),
                    "Picking a classic style clears character mode in the same patch");
        }
        var oldSchema = new ConfigSchema(schema.keys().stream().filter(k -> k != floating && k != style && k != character).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var oldConfig = new HashMap<String,Object>(oldSchema.defaults());
            oldConfig.put(takeover.id(), true);
            var current = new HashMap<>(ConfigCodec.decode(schema, ConfigCodec.encode(oldSchema, oldConfig, backup), backup));
            check(!child.requiresInstallation(current) && Boolean.TRUE.equals(current.get(takeover.id())) &&
                    Boolean.FALSE.equals(current.get(floating.id())) && current.get(style.id()).equals("icon"), "Legacy child held while preview off");
            current.put(style.id(), "capsule");
            for (int flags = 0; flags < 8; flags++) {
                current.put(preview.id(), (flags & 1) != 0);
                current.put(takeover.id(), (flags & 2) != 0);
                current.put(floating.id(), (flags & 4) != 0);
                check(child.requiresInstallation(current) == ((flags & 3) == 3), "Parent controls both tap hooks");
                check(VoicePlaybackTakeoverSettings.floatingIn(current) == (flags == 7), "Requires all three switches");
                check(FeatureCatalog.enabled(schema, current).stream().noneMatch(e -> e.id().equals(child.id())), "No standalone enabled row");
                var down = new HashMap<>(ConfigCodec.decode(oldSchema, ConfigCodec.encode(schema, current, backup), backup));
                down.put(preview.id(), false);
                var restored = ConfigCodec.decode(schema, ConfigCodec.encode(oldSchema, down, backup), backup);
                check(restored.get(style.id()).equals("capsule") && restored.get(floating.id()).equals(current.get(floating.id()))
                        && restored.get(takeover.id()).equals(current.get(takeover.id())) && !child.requiresInstallation(restored),
                        "Downgrade preserves both floating keys and the old switch while editing preview");
            }
        }
        for (var definition : FeatureDefinitions.all()) if (Set.of(VoiceToTextSettings.ID,VoicePreviewSettings.ID).contains(definition.id())) {
            check(definition.category() == FeatureCategory.CHAT, "Chat features");
            check(definition.settings().stream().allMatch(k -> k.backupPolicy() == BackupPolicy.INCLUDE), "All fields backed up");
        }
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES, "Global admission");
        System.out.println("PASS voice defaults, scope boundaries, persistence/backup, old schema and search");
        System.out.println("RESOURCE_TOTAL modifying=" + plan.total(FeatureBudget::modifyingTargets) + " handles=" + plan.total(FeatureBudget::handles)
                + " cacheBytes=" + plan.total(FeatureBudget::cacheBytes) + " cacheLimit=" + FeatureResourcePlan.MAX_CACHE_BYTES);
    }
}
