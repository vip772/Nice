package com.nice.mm.runtime;

import com.nice.mm.core.feature.AutoRedPacketSettings;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.PaymentConfiguration;
import com.nice.mm.core.feature.PaymentSettingSnapshot;
import com.nice.mm.core.feature.PaymentTransactions;
import com.nice.mm.runtime.features.redpacket.core.RedPacketRuleResolver;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;
import com.nice.mm.runtime.features.redpacket.detect.RedPacketFilter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Real schema, generation, Kotlin rule resolver and filter; synthetic settings and no IPC. */
public final class PaymentRuleDependencyChecks {
    private PaymentRuleDependencyChecks() { }

    public static void run() throws Exception {
        var definition = FeatureDefinitions.all().stream()
                .filter(value -> value.id().equals(AutoRedPacketSettings.ID)).findFirst().orElseThrow();
        var schema = FeatureDefinitions.schema(List.of(definition));
        var values = new HashMap<String, Object>(schema.defaults());
        String templates = "[{\"id\":\"white\",\"enabled\":true,\"grabMode\":1,\"listMode\":1,"
                + "\"whitelist\":\"friend|room@chatroom\"},{\"id\":\"black\",\"enabled\":true,"
                + "\"grabMode\":0,\"listMode\":2,\"blacklist\":\"blocked\"}]";
        String bindings = "[{\"targetId\":\"bound\",\"enabled\":true,\"templateId\":\"black\"},"
                + "{\"targetId\":\"custom\",\"enabled\":true,\"customRules\":true,\"overrideRule\":{"
                + "\"id\":\"custom-rule\",\"enabled\":true,\"listMode\":1,\"whitelist\":\"custom\",\"grabMode\":0}},"
                + "{\"targetId\":\"disabled\",\"enabled\":false,\"templateId\":\"white\"}]";
        values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", true, "hb_grab_mode", 0,
                "hb_rule_templates_v1", templates, "hb_rule_default_template_id", "white",
                "hb_rule_bindings_v1", bindings)));
        var snapshot = new java.util.concurrent.atomic.AtomicReference<>(AutoRedPacketSettings.snapshot(values));
        PaymentConfiguration configuration = new PaymentConfiguration() {
            public PaymentSettingSnapshot snapshot() { return snapshot.get(); }
            public boolean recordAmount(String url, int amount, Consumer<PaymentTransactions.Result> completion) {
                throw new AssertionError("Rule lookup must not persist data");
            }
            public boolean recordCounter(String identity, boolean success, Consumer<PaymentTransactions.Result> completion) {
                throw new AssertionError("Rule lookup must not persist data");
            }
            public boolean hasAmount(String url) { throw new AssertionError("Rule lookup must not query storage"); }
            public boolean update(Map<String, Object> changes) { throw new AssertionError("Unexpected config write"); }
            public boolean updateConfirmed(Map<String, Object> changes, Consumer<Boolean> completion) {
                throw new AssertionError("Unexpected config write");
            }
            public boolean transact(Function<PaymentSettingSnapshot, Map<String, Object>> derive,
                                    Consumer<PaymentTransactions.Result> completion) {
                throw new AssertionError("Unexpected config write");
            }
        };
        try (var services = new RuntimeServices(RuntimeHookChecks.api(), failure -> { throw new AssertionError(failure); })) {
            var errors = new java.util.ArrayList<Throwable>();
            var registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
            RedPacketSettings[] retainedSettings = {null};
            registry.register(definition, context -> {
                var settings = new RedPacketSettings(context, configuration);
                var resolver = new RedPacketRuleResolver(settings);
                var filter = new RedPacketFilter(settings);
                var white = resolver.resolve("friend", "friend");
                check(white.getListMode() == 1 && white.getWhitelist().contains("friend") && white.getGrabMode() == 1);
                check(filter.getRejectReason("friend", "friend", "", null, "self", white) == null);
                check(filter.getRejectReason("other", "other", "", null, "self", white) != null);
                check(filter.getRejectReason("other", "room@chatroom", "", null, "self", white) == null);
                var bound = resolver.resolve("bound", "blocked");
                check(bound.getListMode() == 2 && bound.getBlacklist().equals("blocked") && bound.getGrabMode() == 0);
                check(filter.getRejectReason("blocked", "bound", "", null, "self", bound) != null);
                check(filter.getRejectReason("allowed", "bound", "", null, "self", bound) == null);
                var custom = resolver.resolve("custom", "custom");
                check(custom.getListMode() == 1 && custom.getWhitelist().equals("custom"));
                check(filter.getRejectReason("other", "custom", "", null, "self", custom) != null);
                check(filter.getRejectReason("custom", "custom", "", null, "self", custom) == null);
                check(!resolver.resolve("disabled", "friend").getEnabled());
                check(!settings.isSilentGrabEnabled() && white.getGrabMode() == 1);
                var templatesBefore = settings.ruleTemplates();
                var bindingsBefore = settings.ruleBindings();
                check(templatesBefore == settings.ruleTemplates() && bindingsBefore == settings.ruleBindings());
                values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_stats_count", 10)));
                snapshot.set(AutoRedPacketSettings.snapshot(values));
                check(templatesBefore == settings.ruleTemplates() && bindingsBefore == settings.ruleBindings());
                values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_rule_templates_v1",
                        "[{\"id\":\"white\",\"enabled\":true,\"delayMs\":321}]")));
                snapshot.set(AutoRedPacketSettings.snapshot(values));
                check(templatesBefore != settings.ruleTemplates() && resolver.resolve("friend", "friend").getDelayMs() == 321);
                try { settings.ruleTemplates().clear(); throw new AssertionError("Mutable template cache"); }
                catch (UnsupportedOperationException expected) { }
                values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_reply_enable", true,
                        "hb_reply_items_v1", "[{\"id\":\"private\",\"mode\":1,\"content\":\"ok\"}]")));
                snapshot.set(AutoRedPacketSettings.snapshot(values));
                var steps = settings.replySteps(RedPacketSettings.KEY_REPLY_ITEMS);
                check(steps == settings.replySteps(RedPacketSettings.KEY_REPLY_ITEMS));
                check(RedPacketRuleResolver.legacyRule(settings).getGroupReplySteps().equals(steps));
                values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_reply_group_items_v1", "[]")));
                snapshot.set(AutoRedPacketSettings.snapshot(values));
                check(RedPacketRuleResolver.legacyRule(settings).getGroupReplySteps().isEmpty());
                check(steps == settings.replySteps(RedPacketSettings.KEY_REPLY_ITEMS));
                var cacheField = RedPacketSettings.class.getDeclaredField("parsed");
                cacheField.setAccessible(true);
                var cache = (com.nice.mm.core.lifecycle.BudgetCache<?, ?>) cacheField.get(settings);
                check(cache.size() <= 4);
                // Occupy the real per-feature byte allowance. Cache refusal must preserve valid rules.
                cache.close();
                var occupied = context.<String, Object>cache();
                occupied.put("occupied", new Object(), 1024L * 1024);
                var uncached = new RedPacketSettings(context, configuration);
                var firstUncached = uncached.ruleTemplates();
                check(firstUncached.size() == 1 && firstUncached.get(0).getDelayMs() == 321);
                check(firstUncached != uncached.ruleTemplates());
                check(((com.nice.mm.core.lifecycle.BudgetCache<?, ?>) cacheField.get(uncached)).size() == 0);
                occupied.close();
                check(uncached.ruleTemplates() == uncached.ruleTemplates());
                values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_rule_templates_v1",
                        "[{\"id\":\"white\",\"enabled\":true,\"replySteps\":[{\"id\":\"step\",\"mode\":1,\"content\":\"ok\"}]}]")));
                snapshot.set(AutoRedPacketSettings.snapshot(values));
                try { uncached.ruleTemplates().get(0).getReplySteps().clear();
                    throw new AssertionError("Mutable nested reply steps"); }
                catch (UnsupportedOperationException expected) { }
                retainedSettings[0] = uncached;
            });
            registry.apply(values, 3180);
            registry.close();
            check(retainedSettings[0].ruleTemplates().isEmpty());
            var cacheField = RedPacketSettings.class.getDeclaredField("parsed");
            cacheField.setAccessible(true);
            check(((com.nice.mm.core.lifecycle.BudgetCache<?, ?>) cacheField.get(retainedSettings[0])).size() == 0);
            var bytesField = RuntimeServices.class.getDeclaredField("cacheBytes");
            bytesField.setAccessible(true);
            check(((com.nice.mm.core.lifecycle.ResourceBudget) bytesField.get(services)).used() == 0);
            if (!errors.isEmpty()) throw new AssertionError(errors.get(0));
            check(RuntimeHookChecks.hooks.isEmpty());
        }
        System.out.println("PASS real payment rule dependencies: default/template/custom/disabled bindings, white/black lists consumed by filter, group identity, per-rule mode overrides global, statistics-only cache reuse, changed-source invalidation, immutable templates, group inheritance/explicit empty, four-slot bound, full-budget fallback/recovery, immutable nested steps and closed-generation byte release, no storage writes");
    }

    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
}