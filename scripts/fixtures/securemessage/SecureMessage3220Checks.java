package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.feature.SecureMessageSource;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.core.host.HostProfile;
import com.tencent.mm.storage.f9;
import com.tencent.mm.storage.g9;
import java.util.List;
import static com.nice.mm.runtime.SecureMessageChecks.*;

/** Current 3220 manifest and installer; native/Android/transport bodies are explicit doubles. */
final class SecureMessage3220Checks {
    static final FeatureEnvironment PUBLISHED = HostCapabilityManifest.environment(HostProfile.V8080_3220);
    private static final String SRC = "<msgsource><atuserlist>alice</atuserlist></msgsource>";
    private static final String MARKED = SecureMessageSource.addMarker(SRC);
    static final int SEND = 93; // enabled and all four types, without the other master

    static f9 row(int type, int direction) {
        f9 m = new f9();
        m.field_isSend = direction; m.field_type = type; m.G = SRC;
        m.field_content = "<msg><appmsg><type>5</type></appmsg></msg>";
        return m;
    }

    static void run() throws Throwable {
        int[] types = {1, 3, 43, 49, 47};
        for (int bits = 0; bits < 128; bits++) {
            Resources r = new Resources();
            try (var registry = registry(r)) {
                registry.apply(config(bits), PUBLISHED);
                boolean anti = (bits & 2) != 0;
                check(r.errors.isEmpty(), "3220 sender installation " + r.errors);
                boolean sends = (bits & 1) != 0;
                boolean any = sends && (bits & 92) != 0;
                int expectedTargets = (anti || any ? 1 : 0) + (any ? 2 : 0) + (anti ? 1 : 0)
                        + (anti || sends && (bits & 64) != 0 ? 1 : 0)
                        + (sends && (bits & 8) != 0 ? 4 : 0)
                        + (sends && (bits & 16) != 0 ? 2 : 0)
                        + (sends && (bits & 64) != 0 ? 1 : 0)
                        + (sends && (bits & 88) != 0 ? 1 : 0);
                check(r.hooks.size() == expectedTargets && r.handles.used() == expectedTargets,
                        "target count matches selected switches");
                media(r, bits, true);
                for (int i = 0; i < types.length; i++) {
                    boolean enabled = types[i] != 49 && (bits & 1) != 0 && (bits & (4 << i)) != 0;
                    f9 m = row(types[i], 1);
                    Object built = r.invoke(aw1.d1.class, "a", new aw1.d1(), () -> SRC, m);
                    check((enabled ? MARKED : SRC).equals(built), "builder type and mention retention");
                    r.invoke(g9.class, "a", new g9(), () -> 1L, m, false, true);
                    check((enabled ? MARKED : SRC).equals(m.G), "outbound row selection");
                    f9 received = row(types[i], 0);
                    for (String original : List.of(SRC, MARKED)) {
                        received.G = original;
                        received.r = false;
                        received.t2 = new com.tencent.mm.storage.d9();
                        var parsed = received.t2;
                        received.s2 = new com.tencent.mm.storage.z8();
                        var unrelated = received.s2;
                        r.invoke(g9.class, "a", new g9(), () -> 1L, received, true, false);
                        String expected = anti ? SecureMessageSource.stripMarker(original) : original;
                        check(expected.equals(received.G), "independent incoming policy");
                        boolean changed = !expected.equals(original);
                        check(received.r == changed && (changed ? received.t2 == null : received.t2 == parsed),
                                "native setter dirties and invalidates only changed source");
                        check(received.s2 == unrelated, "sysmsg cache is not source cache");
                        check(expected.equals(r.invoke(aw1.d1.class, "a", new aw1.d1(), () -> expected, received)),
                                "received builder never adds send policy");
                    }
                }
            }
            check(r.hooks.isEmpty() && r.handles.used() == 0, "sender released");
        }
        Resources r = new Resources();
        try (var registry = registry(r)) {
            registry.apply(config(SEND), PUBLISHED);
            check(r.hooks.size() == 12 && r.handles.used() == 12, "nine exclusive and three shared sender targets");
            var setter = r.hooks.get(f9.class.getDeclaredMethod("r3", String.class));
            for (int direction : List.of(0, 1)) {
                var call = new Call(row(1, direction), new Object[]{SRC}, () -> null);
                setter.invoke(call);
                check(call.proceeded && (direction == 1 ? MARKED : SRC).equals(call.argument(0)), "setter direction");
            }
            for (int type : List.of(4, 5, 6, 2000)) {
                f9 m = row(49, 1);
                m.field_content = "<appmsg><type>" + type + "</type><refermsg><type>5</type></refermsg></appmsg>";
                r.invoke(g9.class, "a", new g9(), () -> 1L, m, true, false);
                check(SRC.equals(m.G), "no AppMsg link, file, payment or quote");
            }
            eb0.d prepare = new eb0.d(); prepare.f.d.f = SRC;
            Object outcome = r.invoke(eb0.d.class, "invokeSuspend", prepare, () -> 12, 3);
            check(outcome.equals(12) && MARKED.equals(prepare.f.d.f), "prepared image");
            var pb = new gd5.o37();
            var unrelated = new com.tencent.mm.protobuf.e();
            for (String stage : List.of("computeSize", "writeFields")) {
                Object[] args = stage.equals("computeSize") ? new Object[0] : new Object[]{new me6.f()};
                pb.source = unrelated.source = SRC;
                r.invoke(com.tencent.mm.protobuf.e.class, stage, pb, () -> {
                    check(MARKED.equals(pb.source), "image marked before " + stage); return 1;
                }, args);
                r.invoke(com.tencent.mm.protobuf.e.class, stage, unrelated, () -> 1, args);
                check(unrelated.source == SRC, "other protobuf untouched");
            }
            check(MARKED.equals(r.invoke(fj0.s3.class, "a", null, () -> SRC, new n71.u1())), "video builder");
            for (var item : List.of(new gd5.ut(), new gd5.a47(), new gd5.el0())) {
                var field = item.getClass().getField(item instanceof gd5.ut ? "i" : item instanceof gd5.a47 ? "t" : "p");
                for (int op : List.of(0, 1, 2, 3)) {
                    field.set(item, SRC);
                    r.invoke(item.getClass(), "op", item, () -> {
                        check((op < 2 ? MARKED : SRC).equals(field.get(item)), "write and size only"); return 0;
                    }, op, new Object[0]);
                }
            }
            check(Boolean.TRUE.equals(r.invoke(w41.oa.class, "C", null, () -> false, row(47, 1))),
                    "outgoing emoji source-loss fallback");
            check(Boolean.FALSE.equals(r.invoke(w41.oa.class, "C", null, () -> false, row(47, 0))),
                    "fallback never selects received emoji");
            var wrapper = new com.tencent.mm.modelbase.m();
            var batch = new gd5.c37();
            var first = new gd5.el0();
            var second = new gd5.el0();
            first.p = second.p = SRC;
            batch.e.add(first);
            batch.e.add(second);
            wrapper.a = batch;
            var packer = r.hooks.get(wrapper.getClass().getDeclaredMethod("toProtoBuf"));
            for (int chunk = 0; chunk < 2; chunk++) {
                first.p = chunk == 0 ? null : SRC; // later doScene can rebuild the first entry
                String expected = SecureMessageSource.addMarker(first.p);
                r.invoke(wrapper.getClass(), "toProtoBuf", wrapper, () -> {
                    check(expected.equals(first.p) && MARKED.equals(second.p), "complete final batch, no duplicates");
                    return new byte[0];
                });
            }
            // The same encoder also serves mass-send records. It is intentionally not chat-only.
            var massItem = new gd5.el0();
            r.invoke(gd5.el0.class, "op", massItem, () -> {
                check(SecureMessageSource.containsMarker(massItem.p), "shared mass-send encoder gets policy too");
                return 0;
            }, 1, new Object[0]);
            // A later shared encoder write must also be covered, without rerunning the wrapper.
            first.p = SRC;
            r.invoke(gd5.el0.class, "op", first, () -> {
                check(MARKED.equals(first.p), "encoding repairs later source replacement");
                return 0;
            }, 0, new Object[0]);
            registry.apply(config(0), PUBLISHED);
            first.p = SRC;
            var stale = new Call(wrapper, new Object[0], () -> new byte[0]);
            packer.invoke(stale);
            check(stale.proceeded && first.p == SRC, "closed generation cannot patch later batches");
            var late = new Call(row(1, 1), new Object[]{SRC}, () -> null);
            setter.invoke(late);
            check(late.proceeded && late.argument(0) == SRC, "stale sender callback");
        }
        menus();
        for (int failure = 1; failure <= 13; failure++) {
            Resources broken = new Resources(); broken.failAt = failure;
            try (var registry = registry(broken)) {
                registry.apply(config(127), PUBLISHED);
                check(!broken.errors.isEmpty() && broken.hooks.isEmpty() && broken.handles.used() == 0,
                        "sender rollback " + failure);
            }
        }
    }

    private static void menus() throws Throwable {
        Resources r = new Resources();
        try (var registry = registry(r)) {
            registry.apply(config(2), PUBLISHED);
            check(r.hooks.size() == 3, "anti-only has no send targets");
            var m = row(1, 0);
            m.G = MARKED;
            m.t2 = new com.tencent.mm.storage.d9();
            m.s2 = new com.tencent.mm.storage.z8();
            var parsed = m.t2;
            var unrelated = m.s2;
            var tag = new com.tencent.mm.ui.chatting.viewitems.ws();
            tag.message = m;
            var view = new android.view.View();
            view.setTag(tag);
            var menu = new com.tencent.mm.ui.chatting.viewitems.o0();
            var target = menu.getClass().getDeclaredMethod("a", ak5.h4.class,
                    android.view.View.class, android.view.ContextMenu.ContextMenuInfo.class);
            var captured = r.hooks.get(target);
            var failure = new IllegalStateException("fixture native menu");
            try {
                captured.invoke(new Call(menu, new Object[]{new ak5.h4(), view, null}, () -> {
                    check(SRC.equals(m.G) && m.t2 == null && m.s2 == unrelated && !m.r,
                            "menu scope does not dirty the message or touch sysmsg cache");
                    captured.invoke(new Call(menu, new Object[]{new ak5.h4(), view, null}, () -> {
                        check(SRC.equals(m.G), "nested menu sees outer temporary source");
                        return null;
                    }));
                    check(SRC.equals(m.G), "nested scope does not restore too soon");
                    registry.apply(config(0), PUBLISHED);
                    check(r.hooks.isEmpty(), "disable during native call releases targets");
                    throw failure;
                }));
                throw new AssertionError("native menu error swallowed");
            } catch (IllegalStateException actual) {
                check(actual == failure, "same native menu error");
            }
            check(m.G == MARKED && m.t2 == parsed && m.s2 == unrelated && !m.r,
                    "source and cache restore after disable and native error");
            captured.invoke(new Call(menu, new Object[]{new ak5.h4(), view, null}, () -> {
                check(m.G == MARKED && m.t2 == parsed, "stale menu callback passes through");
                return null;
            }));
            for (int round = 0; round < 20; round++) {
                registry.apply(config(127), PUBLISHED);
                check(r.hooks.size() == 13, "full generation reopens");
                registry.apply(config(2), PUBLISHED);
                check(r.hooks.size() == 3, "disabling sender retains anti");
                registry.apply(config(SEND), PUBLISHED);
                check(r.hooks.size() == 12, "disabling anti retains sender");
                registry.apply(config(0), PUBLISHED);
                check(r.handles.used() == 0, "switch releases all resources");
            }
        }
    }
}
