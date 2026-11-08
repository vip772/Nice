package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Verifies the real feature's registration/backup contract without pretending to test Android. */
public final class KeepScreenOnChecks {
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        ConfigSchema schema = ConfigSchema.standard();
        check(Boolean.FALSE.equals(schema.defaults().get(ConfigSchema.KEEP_SCREEN_ON.id())));
        ConfigSchema previous = new ConfigSchema(Arrays.asList(ConfigSchema.MODULE, ConfigSchema.SAFE));
        for (boolean backup : new boolean[] {false, true}) {
            byte[] old = ConfigCodec.encode(previous, previous.defaults(), backup);
            check(Boolean.FALSE.equals(ConfigCodec.decode(schema, old, backup).get(ConfigSchema.KEEP_SCREEN_ON.id())));
        }
        Map<String,Object> on = new TreeMap<>(schema.defaults());
        on.put(ConfigSchema.MODULE.id(), true);
        on.put(ConfigSchema.SAFE.id(), false);
        on.put(ConfigSchema.KEEP_SCREEN_ON.id(), true);
        check(Boolean.TRUE.equals(ConfigCodec.decode(schema, ConfigCodec.encode(schema, on, true), true)
                .get(ConfigSchema.KEEP_SCREEN_ON.id())));
        AtomicInteger installed = new AtomicInteger(), closed = new AtomicInteger();
        FeatureRegistry registry = new FeatureRegistry(schema, error -> { throw new AssertionError(error); });
        registry.register(new FeatureRegistry.Definition("keep_screen_on", ConfigSchema.KEEP_SCREEN_ON,
                Collections.singleton(3180L), session -> {
                    installed.incrementAndGet();
                    session.own(closed::incrementAndGet);
                    session.own(closed::incrementAndGet);
                    session.own(closed::incrementAndGet);
                }, 3));
        registry.apply(on, 3181L); check(installed.get() == 0);
        for (int i = 0; i < 100; i++) {
            registry.apply(on, 3180L);
            registry.apply(on, 3180L);
            Map<String,Object> off = new TreeMap<>(on);
            off.put(i % 3 == 0 ? ConfigSchema.MODULE.id() : i % 3 == 1 ? ConfigSchema.SAFE.id()
                    : ConfigSchema.KEEP_SCREEN_ON.id(), i % 3 == 1);
            registry.apply(off, 3180L);
            check(installed.get() == i + 1 && closed.get() == 3 * (i + 1));
        }
        registry.close();
        System.out.println("PASS: keep-screen-on defaults, v0.2 config/backup compatibility, backup inclusion, version gate, 100 toggle/safety/module cleanup cycles");
    }
}
