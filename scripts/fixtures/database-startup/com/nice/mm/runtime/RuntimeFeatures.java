package com.nice.mm.runtime;

import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.CapabilityLease;
import com.nice.mm.runtime.host.HostDirectory;
import java.util.*;

/** Business installer double: obtains the actual directory through actual context/capability leases. */
public final class RuntimeFeatures {
    public static final String DATABASE = AutoTransferSettings.ID;
    public static final String HEALTHY = AutoRedPacketSettings.ID;
    public static final Map<String,Integer> attempts = new HashMap<>();
    public static final Map<String,Integer> successes = new HashMap<>();
    public static final Map<String,Integer> releases = new HashMap<>();
    public static final Map<String,List<FeatureContext>> generations = new HashMap<>();
    public static final Map<String,CapabilityLease<HostDirectory>> directoryLeases = new HashMap<>();
    public static final Map<String,RuntimeException> failures = new HashMap<>();
    public static volatile boolean dirty;

    public static void reset() {
        attempts.clear();successes.clear();releases.clear();generations.clear();directoryLeases.clear();failures.clear();dirty=false;
    }
    public static void register(FeatureRegistry registry, android.app.Application app) {
        for (var definition : FeatureDefinitions.all()) {
            registry.register(definition, context -> install(context));
        }
    }
    public static void install(FeatureContext context) throws Exception {
        String id = context.id();
        attempts.merge(id, 1, Integer::sum);
        generations.computeIfAbsent(id, ignored -> new ArrayList<>()).add(context);
        context.own(() -> releases.merge(id, 1, Integer::sum));
        RuntimeException failure = failures.get(id);
        if (failure != null) throw failure;
        if (id.equals(DATABASE) || id.equals(HEALTHY)) {
            var lease = context.capability(RuntimeServices.DIRECTORY);
            directoryLeases.put(id, lease);
            if (id.equals(DATABASE)) {
                if (dirty) {
                    context.capability(RuntimeServices.DIRTY);
                }
                lease.get().databaseIdentity();
            }
        }
        successes.merge(id, 1, Integer::sum);
    }
    public static int attempts(String id) { return attempts.getOrDefault(id, 0); }
    public static int successes(String id) { return successes.getOrDefault(id, 0); }
    public static int releases(String id) { return releases.getOrDefault(id, 0); }
}
