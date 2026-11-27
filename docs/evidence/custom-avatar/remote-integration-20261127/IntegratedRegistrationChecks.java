package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.CustomFriendAvatarSettings;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import java.util.*;
import static com.nice.mm.runtime.CustomAvatarChecks.*;

/** Real RuntimeFeatures/registry ordering; selected installer bodies trace events, not native rendering. */
public final class IntegratedRegistrationChecks {
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Throwable {
        for (int cycle=0;cycle<20;cycle++) try (Run run=new Run(); FeatureRegistry registry=new FeatureRegistry(run.schema,run.services,"com.tencent.mm",run.errors::add)) {
            RuntimeFeatures.register(registry,APP);
            List<String> catalog=FeatureDefinitions.all().stream().map(d->d.id()).toList();
            List<String> expected=new ArrayList<>(catalog);
            expected.remove(FloatingHomeBarSettings.ID); expected.add(0,FloatingHomeBarSettings.ID);
            Map<String,?> definitions=(Map<String,?>)field(registry,"definitions");
            check(new ArrayList<>(definitions.keySet()).equals(expected),"homebar first and all remaining relative order preserved");
            check(expected.get(1).equals(CustomFriendAvatarSettings.ID),"avatar remains first among non-priority features");
            check(FeatureDefinitions.all().stream().map(d->d.id()).toList().equals(catalog),"settings catalog never reordered");
            Map<String,FeatureRegistry.Installer> installers=(Map<String,FeatureRegistry.Installer>)field(registry,"installers");
            List<String> trace=new ArrayList<>();
            Set<String> selected=Set.of(FloatingHomeBarSettings.ID,CustomFriendAvatarSettings.ID,"message_bubble","home_text_color","message_text_color");
            Map<String,Object> values=new HashMap<>(run.schema.defaults());
            for(var definition:FeatureDefinitions.all()) if(selected.contains(definition.id())) {
                definition.activationSwitches().forEach(k->values.put(k.id(),true));
                installers.put(definition.id(),context->trace.add(definition.id()));
            }
            List<String> enabled=expected.stream().filter(selected::contains).toList();
            check(enabled.size()==5,"bar avatar and three prior chat features included");
            registry.apply(values,3180);check(trace.equals(enabled),"actual apply runs prioritized bar before avatar and chat discovery");
            registry.apply(values,3180);check(trace.equals(enabled),"unchanged config does not reinstall");
            values.put(CustomFriendAvatarSettings.ENABLED.id(),false);registry.apply(values,3180);
            values.put(FloatingHomeBarSettings.ENABLED.id(),false);registry.apply(values,3180);
            check(trace.equals(enabled),"independent shutdown never reinstalls peer");
            check(run.errors.isEmpty(),"no registration/capacity errors");
        }
        System.out.println("PASS integrated RuntimeFeatures/FeatureRegistry: 20 cycles, homebar first, avatar/other relative order, unchanged config and independent shutdown; installer bodies are explicit trace doubles");
    }
}
