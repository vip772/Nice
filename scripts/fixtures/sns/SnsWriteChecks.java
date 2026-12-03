package com.nice.mm.runtime;

import static com.nice.mm.runtime.SnsTestSupport.*;
import android.content.ContentValues;
import com.nice.mm.core.feature.SnsAntiRecallSettings;
import com.nice.mm.core.feature.SnsWire;
import com.tencent.mm.plugin.sns.storage.SnsInfo;
import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import io.github.libxposed.api.XposedInterface;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Real installer/write transforms/owned publisher; Android, storage and MVVM transport are doubles. */
public final class SnsWriteChecks {
    private static final String CUSTOM = "[自定义文案]";
    private static final List<Class<?>> BACKENDS = List.of(com.tencent.wcdb.database.SQLiteDatabase.class,
            com.tencent.wcdb.compat.SQLiteDatabase.class, android.database.sqlite.SQLiteDatabase.class);

    private static void configure(Harness h) {
        h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(), true);
        h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_TEXT.id(), CUSTOM);
    }
    private static Method update(Class<?> type) throws Exception {
        return type.getMethod("updateWithOnConflict", String.class, ContentValues.class, String.class, String[].class, int.class);
    }
    private static String text(byte[] bytes) { return SnsWire.parse(bytes).text(5); }
    private static ContentValues values(byte[] content) {
        var values = new ContentValues();
        values.put("sourceType", 0); values.put("type", 1); values.put("content", content);
        return values;
    }
    private static void backend() throws Throwable {
        try (var h = new Harness()) {
            configure(h); h.apply(true, false);
            for (Class<?> type : BACKENDS) {
                byte[] before = SnsPostChecks.timeline("测试");
                var values = values(before);
                values.put("contentDesc", "测试"); values.put("field_contentDesc", "测试");
                values.put("field_content", before); values.put("field_sourceType", 0);
                byte[] attr = snapshot(42, 1, node(7, "评论")).toByteArray(); values.put("attrBuf", attr);
                var count = new AtomicInteger();
                Object result = call(update(type), type.getConstructor().newInstance(),
                        new Object[]{"SnsInfo", values, "snsId=?", new String[]{"42"}, 0}, args -> {
                            count.incrementAndGet(); var copy = (ContentValues) args[1];
                            check(copy != values && !copy.containsKey("sourceType") && !copy.containsKey("field_sourceType"), "retained write isolation");
                            check(text(copy.getAsByteArray("content")).equals(CUSTOM + " 测试"), "native retained write omitted configured moment caption");
                            check(text(copy.getAsByteArray("field_content")).equals(CUSTOM + " 测试"), "aliased content omitted caption");
                            check(copy.getAsString("contentDesc").equals(CUSTOM + " 测试") && copy.getAsString("field_contentDesc").equals(CUSTOM + " 测试"), "description aliases omitted caption");
                            check(copy.get("attrBuf") == attr, "moment write touched comment snapshot");
                            return 7;
                        });
                check(result.equals(7) && count.get() == 1, "native update result/count changed");
                check(values.containsKey("sourceType") && text(before).equals("测试") && values.getAsString("contentDesc").equals("测试"), "native input mutated");
            }
            check(h.errors.isEmpty(), "backend errors " + h.errors);
        }
        System.out.println("PASS all three backend writes synchronously persist custom moment caption, both aliases, native once/result, comments and input isolation");
    }
    private static void conversion() throws Throwable {
        try (var h = new Harness()) {
            configure(h); h.apply(true, false);
            var row = row(42, snapshot(42, 0).toByteArray()); row.field_sourceType = 0;
            row.field_content = SnsPostChecks.timeline("测试");
            var next = converted(row);
            check(text(next.getAsByteArray("content")).equals(CUSTOM + " 测试"), "SnsInfo conversion omitted retained moment caption");
            check(!next.containsKey("sourceType") && row.field_sourceType == 0 && text(row.field_content).equals("测试"), "conversion mutated cached native row");
            for (int source : new int[]{1, 2, 128, 130}) {
                row.field_sourceType = source;
                var normal = converted(row);
                check(normal.getAsInteger("sourceType") == source && text(normal.getAsByteArray("content")).equals("测试"), "returned native post was marked");
            }
            row.field_sourceType = 0; row.field_snsId = 0;
            check(converted(row).containsKey("sourceType"), "unsent post was retained");
            row.field_snsId = 42; row.field_type = 999;
            check(converted(row).containsKey("sourceType"), "unsupported native row changed");
            check(h.errors.isEmpty(), "conversion errors " + h.errors);
        }
        System.out.println("PASS SnsInfo conversion writes caption with visibility retention; source bits for returned posts, unsent/type and native object boundaries");
    }
    private static void boundaries() throws Throwable {
        try (var h = new Harness()) {
            configure(h); h.apply(true, false);
            Method method = update(BACKENDS.get(0)); Object database = BACKENDS.get(0).getConstructor().newInstance();
            byte[][] invalid = {new byte[]{42, 4, 65}, new byte[]{42, 1, (byte) 255},
                    new byte[]{42, 1, 65, 42, 1, 66}, new byte[]{40, 1}, new byte[SnsWire.MAX_BYTES + 1]};
            for (byte[] bytes : invalid) {
                var values = values(bytes);
                call(method, database, new Object[]{"SnsInfo", values, "snsId=?", new String[]{"42"}, 0}, args -> {
                    check(((ContentValues) args[1]).get("content") == bytes, "malformed/ambiguous/oversize caption changed"); return 1;
                });
            }
            byte[] unknown = {8, 7, 42, 0, 61, 1, 2, 3, 4};
            var values = values(unknown);
            call(method, database, new Object[]{"SnsInfo", values, "snsId=?", new String[]{"42"}, 0}, args -> {
                byte[] bytes = ((ContentValues) args[1]).getAsByteArray("content");
                check(text(bytes).equals(CUSTOM) && bytes[0] == 8 && bytes[1] == 7 && Arrays.equals(Arrays.copyOfRange(bytes, bytes.length - 5, bytes.length), Arrays.copyOfRange(unknown, 4, 9)), "empty caption/unknown protobuf fields"); return 1;
            });
            values = values(new byte[]{8, 7});
            call(method, database, new Object[]{"SnsInfo", values, "snsId=?", new String[]{"42"}, 0}, args -> {
                check(text(((ContentValues) args[1]).getAsByteArray("content")).equals(CUSTOM), "media caption absent field not appended"); return 1;
            });
            values = values(SnsPostChecks.timeline(CUSTOM + " 测试"));
            byte[] already = values.getAsByteArray("content");
            call(method, database, new Object[]{"SnsInfo", values, "snsId=?", new String[]{"42"}, 0}, args -> {
                check(((ContentValues) args[1]).get("content") == already, "duplicate retention prefix/copy"); return 1;
            });
            for (int mode = 0; mode < 4; mode++) {
                values = values(SnsPostChecks.timeline("normal"));
                if (mode == 0) values.put("sourceType", 2);
                if (mode == 1) values.put("type", 999);
                if (mode == 2) values.remove("type");
                ContentValues original = values; String table = mode == 3 ? "message" : "SnsInfo";
                call(method, database, new Object[]{table, values, "snsId=?", new String[]{"42"}, 0}, args -> {
                    check(text(((ContentValues) args[1]).getAsByteArray("content")).equals("normal"), "non-target/untyped partial write marked"); return 1;
                });
                check(original.containsKey("sourceType"), "boundary input mutated");
            }
            check(h.errors.isEmpty(), "boundary errors " + h.errors);
        }
        try (var h = new Harness()) {
            configure(h); h.apply(false, true);
            var row = row(42, snapshot(42, 0).toByteArray()); row.field_sourceType = 0; row.field_content = SnsPostChecks.timeline("comment only");
            check(text(converted(row).getAsByteArray("content")).equals("comment only"), "comments-only enabled moment caption");
        }
        System.out.println("PASS empty/media/unknown-field handling, invalid UTF-8/duplicate/wrong-wire/size preservation, dedup, partial/foreign writes and comments-only");
    }
    private static com.tencent.mm.plugin.sns.storage.f2 store() {
        var store = new com.tencent.mm.plugin.sns.storage.f2(); store.detachedReads = true;
        com.tencent.mm.plugin.sns.model.p4.store = store;
        com.tencent.mm.modelbase.r1.sent.clear(); b41.y1.current = "fixture-account";
        lk4.g.posted = 0; lk4.g.fail = false; jp0.i.override = null;
        return store;
    }
    private static SnsInfo cache(com.tencent.mm.plugin.sns.storage.f2 store, long id) throws Exception {
        var row = row(id, snapshot(id, 1, node(7, "评论")).toByteArray());
        row.field_sourceType = 0; row.field_content = SnsPostChecks.timeline("测试");
        store.rows.put(id, row); store.d.contents.put(id, row.field_content.clone());
        var model = new jk4.p(); model.field_snsId = id; model.field_content = row.field_content.clone();
        model.i1(); store.visible.put(id, model);
        return row;
    }
    private static String shown(com.tencent.mm.plugin.sns.storage.f2 store, long id) {
        return text(store.visible.get(id).i1().toByteArray());
    }
    private static void idle(Harness h) throws Exception {
        Field poolField = RuntimeServices.class.getDeclaredField("tasks"); poolField.setAccessible(true);
        Object pool = poolField.get(h.services);
        Field ownersField = pool.getClass().getDeclaredField("owners"); ownersField.setAccessible(true);
        com.nice.mm.core.lifecycle.TaskOwner owner;
        synchronized (pool) {
            owner = ((java.util.Map<String, com.nice.mm.core.lifecycle.TaskOwner>) ownersField.get(pool)).get(SnsAntiRecallSettings.ID);
        }
        if (owner != null) await(() -> owner.size() == 0, "owned publication worker did not finish");
    }
    private static void nativeBoundary() throws Throwable {
        for (int mode = 0; mode < 3; mode++) {
            var store = store(); store.d.nativeResult = mode == 0 ? 1 : 0;
            var failure = new IllegalStateException("native Y4 write");
            if (mode == 2) store.d.nativeFailure = failure;
            try (var h = new Harness()) {
                configure(h); h.apply(true, false);
                var row = cache(store, 701);
                if (mode == 2) {
                    try { persist(store, row, null); throw new AssertionError("native Y4 exception swallowed"); }
                    catch (IllegalStateException actual) { check(actual == failure, "native exception identity"); }
                } else check(persist(store, row, null) == (mode == 0), "native Y4 result changed");
                check(store.y4Calls.get() == 1 && store.d.nativeAttempts.get() == 1, "native Y4 ran more than once");
                check(text(store.d.lastNativeValues.getAsByteArray("content")).equals(CUSTOM + " 测试"), "Y4 did not synchronously write caption");
                check(!store.d.lastNativeValues.containsKey("sourceType"), "Y4 wrote cleared visibility");
                check(text(row.field_content).equals("测试"), "native source object mutated");
                if (mode == 0) {
                    await(() -> lk4.g.posted == 1, "successful native Y4 did not publish cached hint");
                    android.os.Handler.drain();
                    check(shown(store, 701).equals(CUSTOM + " 测试"), "Y4-only independent model stayed stale");
                } else {
                    idle(h); android.os.Handler.drain();
                    check(lk4.g.posted == 0 && text(store.d.contents.get(701L)).equals("测试"), "failed native Y4 changed page/storage");
                }
                check(store.writes.get() == 0 && store.d.attempts.get() == 0, "publication added a second CAS");
                check(com.tencent.mm.modelbase.r1.sent.isEmpty() && h.errors.isEmpty(), "native Y4 waited for detail or errored " + h.errors);
            }
        }
        System.out.println("PASS Y4-only backend double: real installer observes successful Y4 only, synchronous caption/native-once, zero/throw result and exception identity, independent MVVM page without detail/CAS");
    }
    private static void page() throws Throwable {
        for (int cycle = 0; cycle < 20; cycle++) {
            final Class<?> backend = cycle % 4 == 3 ? null : BACKENDS.get(cycle % 4);
            var store = store();
            try (var h = new Harness()) {
                configure(h); h.apply(true, (cycle & 1) == 0);
                var row = cache(store, 700); row.field_sourceType = 2;
                byte[] comments = row.field_attrBuf.clone();
                var insert = com.tencent.mm.plugin.sns.model.w5.class.getMethod("h", String.class, int.class, java.util.LinkedList.class, String.class);
                var calls = new AtomicInteger();
                call(insert, null, new Object[]{"author", 2, new java.util.LinkedList<>(), ""}, args -> {
                    calls.incrementAndGet(); row.removeSourceFlag(2);
                    check(persist(store, row, backend), "native refresh write failed");
                    check(lk4.g.posted == 0, "page published before refresh completed"); return null;
                });
                await(() -> lk4.g.posted == 1, "retained native write did not refresh independent Improve page");
                android.os.Handler.drain();
                check(shown(store, 700).equals(CUSTOM + " 测试"), "visible independent model kept old moment caption");
                check(Arrays.equals(comments, row.field_attrBuf), "moment flow changed comments");
                check(calls.get() == 1 && store.y4Calls.get() == 1 && store.d.nativeAttempts.get() == 1 && store.writes.get() == 0 && store.d.attempts.get() == 0, "retention publisher added a second write or skipped native Y4");
                check(com.tencent.mm.modelbase.r1.sent.isEmpty(), "synchronous retained caption still waited for detail response");
                check(h.errors.isEmpty(), "reference page errors " + h.errors);
            }
            check(RuntimeHookChecks.hooks.isEmpty(), "reference flow close leaked hooks");
        }
        System.out.println("PASS 20 native refresh/removeSourceFlag/Y4/inherited-convertTo/p2/publisher cycles rotating three legacy backends and Y4-only backend double: caption reaches independent Improve page without action11/detail/CAS; comments both modes, owned close");
    }
    private static void sourceMaskRefresh() throws Throwable {
        var store = store();
        try (var h = new Harness()) {
            configure(h); h.apply(true, false);
            var insert = com.tencent.mm.plugin.sns.model.w5.class.getMethod(
                    "h", String.class, int.class, java.util.LinkedList.class, String.class);

            var outside = cache(store, 780);
            outside.field_sourceType = 3;
            outside.removeSourceFlag(2);
            check(outside.field_sourceType == 1, "outside-scope fixture did not clear bit 2");
            persist(store, outside, null);
            check(com.tencent.mm.modelbase.r1.sent.isEmpty(),
                    "source-bit clearing outside the native refresh scope requested deletion verification");

            var stillPresent = cache(store, 781);
            stillPresent.field_sourceType = 2;
            call(insert, null, new Object[]{"author", 2, new java.util.LinkedList<>(), ""}, args -> {
                persist(store, stillPresent, null); // The source bit remains set; this is not a missing row.
                return null;
            });
            android.os.Handler.drain();
            check(stillPresent.field_sourceType == 2 && com.tencent.mm.modelbase.r1.sent.isEmpty(),
                    "a successful in-scope write with sourceType=2 still set triggered deletion verification");

            var failedRefresh = cache(store, 782);
            failedRefresh.field_sourceType = 3;
            var refreshFailure = new IllegalStateException("native main timeline refresh failed");
            try {
                call(insert, null, new Object[]{"author", 2, new java.util.LinkedList<>(), ""}, args -> {
                    failedRefresh.removeSourceFlag(2);
                    check(failedRefresh.field_sourceType == 1, "throwing refresh did not model source3->1");
                    persist(store, failedRefresh, null);
                    throw refreshFailure;
                });
                throw new AssertionError("native refresh exception was swallowed");
            } catch (IllegalStateException actual) {
                check(actual == refreshFailure, "native refresh exception identity changed");
            }
            android.os.Handler.drain();
            check(com.tencent.mm.modelbase.r1.sent.isEmpty(),
                    "failed w5.h scope submitted a missing-row detail request");

            var returnedTimeline = SnsRefreshChecks.cached(store, 783, "returned source one");
            returnedTimeline.field_sourceType = 1;
            var returnedProfile = SnsRefreshChecks.cached(store, 784, "returned source 128");
            returnedProfile.field_sourceType = 128;
            int nativeWritesBeforeReturned = store.y4Calls.get();
            call(insert, null, new Object[]{"author", 2, new java.util.LinkedList<>(), ""}, args -> {
                // Native w5.h returned these rows; neither missing-row source clear calls Y4.
                return null;
            });
            SnsRefreshChecks.refresh(true, 0, 0, 783, 784);
            check(store.y4Calls.get() == nativeWritesBeforeReturned && com.tencent.mm.modelbase.r1.sent.isEmpty(),
                    "returned sourceType=1/128 rows were treated as native missing-row writes");

            var timeline = cache(store, 800);
            timeline.field_sourceType = 3;
            var profile = cache(store, 801);
            profile.field_sourceType = 130;
            call(insert, null, new Object[]{"author", 2, new java.util.LinkedList<>(), ""}, args -> {
                timeline.removeSourceFlag(2);
                check(timeline.field_sourceType == 1, "fixture did not preserve non-timeLine source bit");
                check(persist(store, timeline, null), "main-timeline Y4 write failed");
                profile.removeSourceFlag(2);
                check(profile.field_sourceType == 128, "fixture did not preserve profile source bit");
                check(persist(store, profile, null), "profile-source Y4 write failed");
                return null;
            });
            android.os.Handler.drain();
            check(com.tencent.mm.modelbase.r1.sent.size() == 2,
                    "successful source=2 scope did not verify source3->1/source130->128 missing rows: " +
                            com.tencent.mm.modelbase.r1.sent);
            check(SnsWire.parse(store.d.contents.get(800L)).text(5).equals("测试") &&
                            SnsWire.parse(store.d.contents.get(801L)).text(5).equals("测试"),
                    "source-bit clearing alone marked a post before native detail confirmation");
            SnsRefreshChecks.response(SnsRefreshChecks.pending(800), 0, 0, 800, 0, 0);
            SnsRefreshChecks.response(SnsRefreshChecks.pending(801), 0, 0, 801, 1, 0);
            await(() -> SnsWire.parse(store.d.contents.get(801L)).text(5).equals(CUSTOM + " 测试") &&
                            lk4.g.posted == 1,
                    "confirmed source-mask deletion did not retain content with configured wording and publish it");
            check(SnsWire.parse(store.d.contents.get(800L)).text(5).equals("测试"),
                    "accessible detail response was mislabeled as deletion");
            android.os.Handler.drain();
            check(shown(store, 800).equals("测试") && shown(store, 801).equals(CUSTOM + " 测试"),
                    "detail outcomes were not reflected in the corresponding Improve rows");
            check(store.writes.get() == 1, "only the confirmed source-mask deletion should CAS-mark its content");
            check(h.errors.isEmpty(), "source-mask refresh errors " + h.errors);
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "source-mask refresh leaked hooks");
        System.out.println("PASS w5.h source=2 success verifies source3->1/source130->128; no marking before owned tombstone; scope throw/outside scope/source2 remaining bit/source1+128 returned-row isolation");
    }

    private static void scopes() throws Throwable {
        var insert = com.tencent.mm.plugin.sns.model.w5.class.getMethod("h", String.class, int.class, java.util.LinkedList.class, String.class);
        Object[] refresh = {"author", 2, new java.util.LinkedList<>(), ""};
        for (boolean fails : new boolean[]{false, true}) {
            var store = store();
            try (var h = new Harness()) {
                configure(h); h.apply(true, false);
                var outer = cache(store, 710); var inner = cache(store, 711);
                var failure = new IllegalStateException("outer refresh");
                try {
                    call(insert, null, refresh, args -> {
                        persist(store, outer, null);
                        call(insert, null, refresh, nested -> { persist(store, inner, null); return null; });
                        check(lk4.g.posted == 0, "nested refresh published early");
                        if (fails) throw failure;
                        return null;
                    });
                    check(!fails, "refresh exception lost");
                } catch (IllegalStateException actual) { check(fails && actual == failure, "refresh exception changed"); }
                if (!fails) await(() -> lk4.g.posted == 2, "nested refresh lost successful publication");
                else { h.close(); check(lk4.g.posted == 0, "failed outer refresh published nested writes"); }
                check(h.errors.isEmpty(), "refresh scopes errors " + h.errors);
            }
        }
        // A failed Y4 must restore its scope so the next successful write can publish.
        var store = store();
        try (var h = new Harness()) {
            configure(h); h.apply(true, false); var row = cache(store, 712);
            store.d.nativeFailure = new IllegalArgumentException("first write");
            try { persist(store, row, null); throw new AssertionError("expected failed write"); }
            catch (IllegalArgumentException actual) { check(actual == store.d.nativeFailure, "scope failure identity"); }
            store.d.nativeFailure = null; persist(store, row, null);
            await(() -> lk4.g.posted == 1, "Y4 scope leaked after exception");
            check(h.errors.isEmpty(), "scope restore errors " + h.errors);
        }
        System.out.println("PASS nested refresh merge, failed outer refresh drops publication, host exception identity and Y4 finally scope restoration");
    }
    private static void dirtyAndConversionOnly() throws Throwable {
        var store = store();
        try (var h = new Harness()) {
            configure(h); h.apply(true, false);
            var row = cache(store, 720);
            check(row.getClass().getMethod("convertTo").getDeclaringClass() == im.ua.class, "convertTo must be inherited");
            converted(row);
            check(lk4.g.posted == 0 && store.d.nativeAttempts.get() == 0, "conversion alone published/wrote");
            row.__hadSettype = false;
            persist(store, row, null); // Known native type remains available without a dirty type column.
            await(() -> lk4.g.posted == 1, "omitted dirty type lost known-type caption");
            check(!store.d.lastNativeValues.containsKey("type"), "module added omitted type column");
            check(h.errors.isEmpty(), "dirty boundary errors " + h.errors);
        }
        store = store();
        try (var h = new Harness()) {
            configure(h); h.apply(true, false); var row = cache(store, 721);
            row.__hadSetcontent = false; persist(store, row, null);
            h.close(); android.os.Handler.drain();
            check(lk4.g.posted == 0 && !store.d.lastNativeValues.containsKey("content") && text(store.d.contents.get(721L)).equals("测试"), "module invented non-dirty content/write publication");
        }
        System.out.println("PASS inherited convertTo/default dirty fields, conversion-only no publication, omitted type uses verified receiver, non-dirty content stays absent");
    }
    private static void publishBoundaries() throws Throwable {
        for (int mode = 0; mode < 7; mode++) {
            var store = store();
            try (var h = new Harness()) {
                configure(h); h.apply(true, false); var row = cache(store, 730);
                final int scenario = mode;
                store.d.afterNativeWrite = () -> {
                    if (scenario == 0) b41.y1.current = "other-account";
                    if (scenario == 1) com.tencent.mm.plugin.sns.model.p4.store = new com.tencent.mm.plugin.sns.storage.f2();
                    if (scenario == 2) h.apply(false, false);
                    if (scenario == 3) lk4.g.fail = true;
                    if (scenario == 4) store.failLegacy = true;
                    if (scenario == 5) store.d.contents.put(730L, SnsPostChecks.timeline("newer native content"));
                    if (scenario == 6) { var foreign = new lk4.h(); foreign.g = new com.tencent.mm.plugin.sns.storage.f2().d; jp0.i.override = foreign; }
                };
                persist(store, row, null);
                if (mode == 3) {
                    await(() -> !h.errors.isEmpty(), "native publication failure not reported");
                    check(lk4.g.posted == 0, "failed event reported success");
                    lk4.g.fail = false; store.d.afterNativeWrite = null;
                    persist(store, cache(store, 731), null);
                    await(() -> lk4.g.posted == 1, "publication failure killed worker");
                } else if (mode == 4) {
                    await(() -> lk4.g.posted == 1, "legacy notification failure suppressed Improve");
                    check(!h.errors.isEmpty(), "legacy failure not reported");
                } else {
                    idle(h); android.os.Handler.drain();
                    check(lk4.g.posted == 0, "old account/db/closed/replaced content published in mode " + mode);
                    if (mode == 5) check(text(store.d.contents.get(730L)).equals("newer native content"), "publisher overwrote newer payload");
                }
                check(store.writes.get() == 0 && store.d.attempts.get() == 0, "retained publication made a second content write");
            } finally { b41.y1.current = "fixture-account"; jp0.i.override = null; lk4.g.fail = false; }
        }
        System.out.println("PASS retained publication account/storage/MVVM identity/closed generation/new-content boundaries, event failure recovery and independent legacy failure; no CAS");
    }
    private static void standaloneConvertedWrite() throws Throwable {
        var store = store();
        try (var h = new Harness()) {
            configure(h); h.apply(true, false); var row = cache(store, 740);
            ContentValues values = converted(row);
            for (boolean success : new boolean[]{false, true}) {
                store.d.nativeResult = success ? 1 : 0;
                call(update(BACKENDS.get(0)), BACKENDS.get(0).getConstructor().newInstance(),
                        new Object[]{"SnsInfo", values, "snsId=?", new String[]{"740"}, 0}, args ->
                                store.d.q((String) args[0], (ContentValues) args[1], (String) args[2], (String[]) args[3]));
                if (success) await(() -> lk4.g.posted == 1, "source-less standalone conversion did not publish");
                else { idle(h); check(lk4.g.posted == 0, "zero standalone update published"); }
            }
            check(store.y4Calls.get() == 0 && store.writes.get() == 0 && h.errors.isEmpty(), "standalone write added Y4/CAS/errors");
        }
        System.out.println("PASS standalone converted/source-less legacy write publishes only on real positive update, no Y4 dependency or CAS");
    }
    private static void queueCoalescing() throws Throwable {
        for (int order = 0; order < 2; order++) {
            var store = store();
            try (var h = new Harness()) {
                configure(h); h.apply(true, false);
                var blocker = cache(store, 750); var target = cache(store, 751);
                var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
                store.beforeRead = () -> {
                    entered.countDown();
                    try { check(release.await(2, TimeUnit.SECONDS), "queue blocker not released"); }
                    catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
                };
                persist(store, blocker, null);
                check(entered.await(2, TimeUnit.SECONDS), "worker queue blocker not entered");
                try {
                    if (order == 0) call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, 751), args -> true);
                    persist(store, target, null);
                    if (order == 1) call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, 751), args -> true);
                } finally { store.beforeRead = null; release.countDown(); }
                idle(h); android.os.Handler.drain();
                check(lk4.g.posted == 2 && shown(store, 751).equals(CUSTOM + " 测试"), "queued deletion/publication displaced caption/update");
                check(store.writes.get() == 0 && store.d.attempts.get() == 0 && h.errors.isEmpty(), "coalesced marked row caused extra write/error " + h.errors);
            }
        }
        System.out.println("PASS queued confirmed deletion/retained publication in both orders coalesces to one page update per ID without a second write");
    }
    private static void queueDecisionPriority() throws Throwable {
        var store = store();
        try (var h = new Harness()) {
            configure(h); h.apply(true, false);
            cache(store, 2000); cache(store, 4000);
            var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
            store.beforeRead = () -> {
                entered.countDown();
                try { check(release.await(2, TimeUnit.SECONDS), "priority queue blocker not released"); }
                catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
            };
            call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, 2000), args -> true);
            check(entered.await(2, TimeUnit.SECONDS), "priority queue worker did not enter read");
            try {
                // One active DB read plus the full existing 64-ID viewed ring. Even
                // unmarked rows occupy read-only pending entries until that read finishes.
                for (int index = 0; index < 64; index++)
                    SnsRefreshChecks.cached(store, 3000 + index, "unconfirmed " + index);
                SnsRefreshChecks.refresh(true, 0, 0);
                call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, 4000), args -> true);
            } finally { store.beforeRead = null; release.countDown(); }
            idle(h); android.os.Handler.drain();
            check(shown(store, 4000).equals(CUSTOM + " 测试"),
                    "read-only retained publication queue displaced confirmed deletion");
            check(store.writes.get() == 2 && store.d.attempts.get() == 2 && lk4.g.posted == 2,
                    "queue priority inferred status for an unconfirmed post or added a write");
            check(com.tencent.mm.modelbase.r1.sent.size() == 2 && h.errors.isEmpty(),
                    "queue priority exceeded detail limit or rejected confirmed work " + h.errors);
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "priority queue leaked hooks");
        System.out.println("PASS full 64-ID retained-publication queue admits another ID's confirmed deletion without expansion, unconfirmed marking or extra CAS");
    }
    private static void installAndLate() throws Throwable {
        var target = com.tencent.mm.plugin.sns.storage.f2.class.getMethod("Y4", long.class, SnsInfo.class);
        XposedInterface base = RuntimeHookChecks.api();
        XposedInterface failing = (XposedInterface) Proxy.newProxyInstance(SnsWriteChecks.class.getClassLoader(),
                new Class<?>[]{XposedInterface.class}, (self, method, args) -> {
                    if (method.getName().equals("hook") && args[0].equals(target)) throw new IllegalStateException("Y4 installation");
                    try { return method.invoke(base, args); }
                    catch (InvocationTargetException failure) { throw failure.getCause(); }
                });
        store();
        try (var h = new Harness(failing)) {
            configure(h); h.config.put(SnsAntiRecallSettings.ENABLED.id(), true); h.registry.apply(h.config, 3180);
            check("FAILED".equals(h.registry.states().get(SnsAntiRecallSettings.ID)) && RuntimeHookChecks.hooks.isEmpty() && !h.errors.isEmpty(), "Y4 install failure did not roll back completely");
        }
        var store = store();
        try (var h = new Harness()) {
            configure(h); h.apply(true, false); var row = cache(store, 760);
            var saved = RuntimeHookChecks.hooks.get(target); var count = new AtomicInteger();
            check(saved != null && !RuntimeHookChecks.hooks.containsKey(row.getClass().getMethod("removeSourceFlag", int.class)), "Y4 replacement did not install exclusively");
            h.apply(false, false);
            Object result = call(saved, target, store, new Object[]{760L, row}, args -> { count.incrementAndGet(); return true; });
            check(Boolean.TRUE.equals(result) && count.get() == 1 && lk4.g.posted == 0 && h.errors.isEmpty(), "closed generation Y4 did not pass through once");
        }
        System.out.println("PASS exact Y4 install failure rolls back, old removeSourceFlag target removed, closed-generation native result/count preserved");
    }
    private static void counts() throws Throwable {
        for (int mode = 1; mode <= 3; mode++) {
            store();
            try (var h = new Harness()) {
                h.config.put(SnsAntiRecallSettings.FORCE_LEGACY_PROFILE.id(), true);
                h.apply((mode & 1) != 0, (mode & 2) != 0);
                long sharedWrites = RuntimeHookChecks.hooks.keySet().stream().filter(method -> method.getName().equals("updateWithOnConflict")).count();
                long queries = RuntimeHookChecks.hooks.keySet().stream().filter(method -> method.getName().startsWith("rawQuery")).count();
                long physical = RuntimeHookChecks.hooks.size();
                check(physical == (mode == 1 ? 23 : mode == 2 ? 4 : 27), "unexpected SNS physical targets " + mode + ":" + physical);
                check(sharedWrites == (mode == 2 ? 0 : 3) && queries == (mode == 2 ? 0 : 10), "shared target counts");
                System.out.println("PASS installed mode=" + mode + " physical=" + physical + " sharedWrites=" + sharedWrites + " sharedQueries=" + queries);
            }
        }
    }
    public static void main(String[] args) throws Throwable {
        if (args.length == 1 && args[0].equals("source-mask")) {
            sourceMaskRefresh();
            check(RuntimeHookChecks.hooks.isEmpty(), "source-mask refresh final hooks");
            return;
        }
        if (args.length == 1 && args[0].equals("queue-priority")) {
            queueDecisionPriority();
            return;
        }
        if (args.length == 0 || args[0].equals("backend")) backend();
        if (args.length == 0 || args[0].equals("conversion")) conversion();
        if (args.length == 0) boundaries();
        if (args.length == 0 || args[0].equals("native")) nativeBoundary();
        if (args.length == 0 || args[0].equals("page")) page();
        if (args.length == 0) { sourceMaskRefresh(); scopes(); dirtyAndConversionOnly(); publishBoundaries(); standaloneConvertedWrite(); queueCoalescing(); queueDecisionPriority(); installAndLate(); counts(); }
        check(RuntimeHookChecks.hooks.isEmpty(), "write suite final hooks");
    }
}
