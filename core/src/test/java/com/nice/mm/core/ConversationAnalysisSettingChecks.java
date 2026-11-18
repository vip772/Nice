package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class ConversationAnalysisSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ConversationAnalysisSettings.ID)).findFirst().orElseThrow();
        check(!definition.enabledIn(schema.defaults()));
        check(FeatureCatalog.search("群聊分析").stream().anyMatch(e -> e.route().equals(ConversationAnalysisSettings.ROUTE)));
        var values = new HashMap<String,Object>(schema.defaults());
        for (var key : ConversationAnalysisSettings.ALL_SETTINGS) check(key.featureId().equals(definition.id()));
        values.put(ConversationAnalysisSettings.ENABLED.id(), true);
        values.put(ConversationAnalysisSettings.ACTIVE_PROFILE.id(), 2);
        values.put(ConversationAnalysisSettings.SAMPLE_LIMIT.id(), 999);
        values.put(ConversationAnalysisSettings.CONTEXT_WINDOW.id(), "1m");
        for (int id=1; id<=2; id++) {
            var profile=ConversationAnalysisSettings.profile(id);
            values.put(profile.get(0).id(), "测试方案"+id); values.put(profile.get(1).id(), "https://example.invalid/v1");
            values.put(profile.get(2).id(), "/chat/completions");values.put(profile.get(3).id(), "not-a-real-key-"+id);values.put(profile.get(4).id(), "test-model-"+id);
        }
        for (boolean backup : new boolean[]{false,true}) {
            var restored = ConfigCodec.decode(schema, ConfigCodec.encode(schema,values,backup),backup);
            for (var key:ConversationAnalysisSettings.ALL_SETTINGS) {
                boolean secret=key==ConversationAnalysisSettings.KEY_1||key==ConversationAnalysisSettings.KEY_2;
                check(key.backupPolicy()==(secret?BackupPolicy.EXCLUDE_SENSITIVE:BackupPolicy.INCLUDE));
                check(restored.get(key.id()).equals(backup&&secret?"":values.get(key.id())));
            }
        }
        check(!ConversationAnalysisSettings.SAMPLE_LIMIT.accepts(0)&&!ConversationAnalysisSettings.SAMPLE_LIMIT.accepts(1501));
        check(ConversationAnalysisSettings.SAMPLE_LIMIT.accepts(1)&&ConversationAnalysisSettings.SAMPLE_LIMIT.accepts(1500));
        var old = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(definition.id())).toList());
        var migrated=ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old,Map.of(),true),true);
        check(!definition.enabledIn(migrated));
        try(var resources=new FeatureContextChecks.Services()) {
            var errors=new ArrayList<Throwable>(); var registry=new FeatureRegistry(schema,resources,"com.tencent.mm",errors::add);
            var installs=new AtomicInteger(); registry.register(definition,c->installs.incrementAndGet());
            registry.apply(values,3180); values.put(ConversationAnalysisSettings.MODEL_1.id(),"new-model");registry.apply(values,3180);
            check(installs.get()==1);
            values.put(ConversationAnalysisSettings.ENABLED.id(),false);registry.apply(values,3180);
            check(registry.states().get(definition.id()).equals("DISABLED"));check(errors.isEmpty());registry.close();
        }
        System.out.println("PASS analysis default-off/catalog, 14 settings local/backup round-trip, two secret exclusions, prior-schema migration, capacities and settings-only no-hook-reinstall");
    }
}
