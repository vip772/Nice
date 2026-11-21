package com.nice.mm.runtime;

import android.app.Application;
import android.content.ContentResolver;
import android.os.Bundle;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.host.snsfake.FakeRecordStore;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Actual immutable cache publication, with only provider transport replaced. */
public final class SnsFakeRecordChecks {
    private static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    public static void main(String[] arguments) throws Exception {
        try (var fixture = new HomeExtensionChecks.Session()) {
            final class Resolver extends ContentResolver {
                boolean fail;
                int calls;
                public Bundle call(android.net.Uri uri, String method, String arg, Bundle request) {
                    calls++;
                    var reply = new Bundle();
                    reply.putBoolean("ok", !fail);
                    return reply;
                }
            }
            var resolver = new Resolver();
            Application application = new Application() {
                @Override public ContentResolver getContentResolver() { return resolver; }
            };
            var accountMatches = new AtomicBoolean(true);
            var store = new AtomicReference<FakeRecordStore>();
            var registry = new FeatureRegistry(ConfigSchema.standard(), fixture.services, "com.tencent.mm", fixture.errors::add);
            var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(SnsFakeSettings.FORWARD_ID)).findFirst().orElseThrow();
            registry.register(definition, context -> store.set(new FakeRecordStore(context, application, "alice", accountMatches::get)));
            Map<String, Object> configuration = new HashMap<>(ConfigSchema.standard().defaults());
            configuration.put(SnsFakeSettings.FORWARD_ENABLED.id(), true);
            configuration.put(SnsFakeSettings.FORWARD_IDS.id(), "{\"alice\":{\"1\":{},\"9223372036854775808\":{}},\"bob\":{\"99\":{}}}");
            try {
                registry.apply(configuration, 3180);
                FakeRecordStore records = store.get();
                check(records != null, "Record owner installed");
                Set<Long> initial = records.forwardIds();
                check(initial.equals(Set.of(1L, Long.MIN_VALUE)), "Unsigned IDs and account partition preserved");
                for (int i = 0; i < 100; i++) check(initial == records.forwardIds(), "Each host lookup rebuilds its ID set");
                try { initial.add(7L); throw new AssertionError("Host reader can mutate the registry"); }
                catch (UnsupportedOperationException expected) { }
                records.register(2L);
                Set<Long> saved = records.forwardIds();
                check(saved != initial && saved.equals(Set.of(1L, 2L, Long.MIN_VALUE)) && initial.equals(Set.of(1L, Long.MIN_VALUE)), "Successful write atomically publishes a new immutable view");
                check(records.post(2L) != null && records.snapshot().length() == saved.size(), "Rows and ID snapshot correspond");
                resolver.fail = true;
                try { records.register(3L); throw new AssertionError("Persistence failure accepted"); }
                catch (IllegalStateException expected) { }
                check(records.forwardIds() == saved && records.post(3L) == null, "Failed write preserves both old snapshots");
                resolver.fail = false;
                accountMatches.set(false);
                int calls = resolver.calls;
                try { records.register(4L); throw new AssertionError("Other account accepted"); }
                catch (IllegalStateException expected) { }
                check(records.forwardIds() == saved && resolver.calls == calls, "Account rejection does not publish or persist");
                accountMatches.set(true);
                records.unregister(1L);
                check(records.forwardIds().equals(Set.of(2L, Long.MIN_VALUE)) && records.post(1L) == null, "Delete publishes the same row/ID boundary");
                records.clearAcknowledged();
                Set<Long> empty = records.forwardIds();
                check(empty.isEmpty() && empty == records.forwardIds() && records.snapshot().length() == 0, "Cleanup publishes stable empty snapshot");
            } finally { registry.close(); }
        }
        System.out.println("PASS SNS forward ID snapshots: stable immutable lookups, unsigned/account isolation, successful publication, persistence/account failure and clear");
    }
}
