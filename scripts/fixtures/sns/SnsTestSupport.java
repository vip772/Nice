package com.nice.mm.runtime;

import android.content.ContentValues;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** Shared assertions exercise real ownership and API102 dispatch, with an explicit native body. */
final class SnsTestSupport {
    static final String MARK = "[已删除]";
    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    @FunctionalInterface interface Body { Object run(Object[] args) throws Throwable; }
    @FunctionalInterface interface Work { void run() throws Throwable; }
    static void refused(Work work) throws Throwable {
        try { work.run(); throw new AssertionError("Expected resource refusal"); }
        catch (RejectedExecutionException | IllegalArgumentException expected) { }
    }
    static Object call(Method method, Object receiver, Object[] args, Body body) throws Throwable {
        return call(RuntimeHookChecks.hooks.get(method), method, receiver, args, body);
    }
    static Object call(XposedInterface.Hooker hook, Method method, Object receiver, Object[] args, Body body) throws Throwable {
        if (hook == null) return body.run(args);
        var chain = (XposedInterface.Chain) Proxy.newProxyInstance(SnsTestSupport.class.getClassLoader(),
                new Class<?>[]{XposedInterface.Chain.class}, (self, operation, values) -> switch (operation.getName()) {
                    case "getThisObject" -> receiver;
                    case "getArgs" -> Arrays.asList(args);
                    case "getExecutable" -> method;
                    case "proceed", "proceedWith" -> body.run(values == null || values.length == 0 ? args : (Object[]) values[values.length - 1]);
                    default -> throw new UnsupportedOperationException(operation.getName());
                });
        return hook.intercept(chain);
    }
    static void await(BooleanSupplier condition, String why) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(2);
        check(condition.getAsBoolean(), why);
    }
    static pc5.uf6 node(int id, String text) {
        var node = new pc5.uf6(); node.d = "comment-author"; node.h = text;
        node.g = 2; node.i = 1700000000 + Math.abs(id); node.m = id; node.r = 9000000000L + id;
        return node;
    }
    static com.tencent.mm.protocal.protobuf.SnsObject snapshot(long id, int count, pc5.uf6... nodes) {
        var object = new com.tencent.mm.protocal.protobuf.SnsObject(); object.Id = id;
        object.CommentCount = count; object.CommentUserListCount = nodes.length;
        object.CommentUserList.addAll(Arrays.asList(nodes)); return object;
    }
    static com.tencent.mm.protocal.protobuf.SnsObject decode(byte[] bytes) throws Exception {
        return new com.tencent.mm.protocal.protobuf.SnsObject().parseFrom(bytes);
    }
    static Method setter() throws Exception {
        return com.tencent.mm.plugin.sns.storage.SnsInfo.class.getMethod("setAttrBuf", byte[].class);
    }
    static com.tencent.mm.plugin.sns.storage.SnsInfo row(long id, byte[] bytes) {
        var row = new com.tencent.mm.plugin.sns.storage.SnsInfo(); row.field_snsId = id; row.field_attrBuf = bytes; return row;
    }
    static ContentValues converted(com.tencent.mm.plugin.sns.storage.SnsInfo row) throws Throwable {
        return (ContentValues) call(row.getClass().getMethod("convertTo"), row, new Object[0], args -> row.convertTo());
    }
    /** Explicit native Y4 body: inherited convertTo, no rowid, exact p2 update, positive rows. */
    static boolean persist(com.tencent.mm.plugin.sns.storage.f2 store,
                           com.tencent.mm.plugin.sns.storage.SnsInfo row, Class<?> oldBackend) throws Throwable {
        Method method = store.getClass().getMethod("Y4", long.class, row.getClass());
        return Boolean.TRUE.equals(call(method, store, new Object[]{row.field_snsId, row}, args -> {
            store.y4Calls.incrementAndGet();
            ContentValues values = converted(row); values.remove("rowid");
            String[] selection = {Long.toString(row.field_snsId)};
            int changed;
            if (oldBackend == null) { // Deliberately bypass legacy hooks to isolate the Y4 success boundary.
                changed = store.d.q("SnsInfo", values, "snsId=?", selection);
            } else {
                Method update = oldBackend.getMethod("updateWithOnConflict", String.class, ContentValues.class,
                        String.class, String[].class, int.class);
                changed = ((Number) call(update, oldBackend.getConstructor().newInstance(),
                        new Object[]{"SnsInfo", values, "snsId=?", selection, 0}, written ->
                                store.d.q((String) written[0], (ContentValues) written[1],
                                        (String) written[2], (String[]) written[3]))).intValue();
            }
            return changed > 0;
        }));
    }
    static void set(com.tencent.mm.plugin.sns.storage.SnsInfo row, byte[] bytes) throws Throwable {
        call(setter(), row, new Object[]{bytes}, args -> { row.setAttrBuf((byte[])args[0]); return null; });
    }
    static Method signal(String name) throws Exception {
        return com.tencent.mm.plugin.sns.model.f3.class.getMethod(name, pc5.bf6.class, pc5.af6.class,
                long.class, long.class, String.class, com.tencent.mm.sdk.platformtools.q3.class);
    }
    static Object[] signalArgs(int kind, int comment, long id) {
        var action = new pc5.af6(); action.h = kind; action.p = comment;
        var bundle = new pc5.bf6(); bundle.f = action;
        // The independent second action is a decoy; only bf6.f carries the incoming action.
        var decoy = new pc5.af6(); decoy.h = 11; decoy.p = 999;
        return new Object[]{bundle, decoy, id, 0L, "fixture-user", new com.tencent.mm.sdk.platformtools.q3()};
    }
    static final class Harness implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services;
        final FeatureRegistry registry;
        final Map<String,Object> config = new HashMap<>(ConfigSchema.standard().defaults());
        Harness() { this(RuntimeHookChecks.api()); }
        Harness(XposedInterface api) {
            services = new RuntimeServices(api, errors::add);
            registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
            registry.register(RuntimeHookChecks.definition(SnsAntiRecallSettings.ID),
                    context -> com.nice.mm.runtime.features.sns.SnsAntiRecallFeature.install(context, getClass().getClassLoader()));
        }
        void apply(boolean moments, boolean comments) {
            config.put(SnsAntiRecallSettings.ENABLED.id(), moments);
            config.put(SnsAntiRecallSettings.COMMENT_ENABLED.id(), comments);
            registry.apply(config, 3180);
            check(registry.states().get(SnsAntiRecallSettings.ID).equals(moments || comments ? "ENABLED" : "DISABLED"),
                    "SNS state " + registry.states() + " errors=" + errors);
        }
        public void close() throws Exception {
            registry.close();
            for (int i=0;i<50 && (!RuntimeHookChecks.hooks.isEmpty() || registry.needsRecovery());i++){android.os.Handler.drain();Thread.sleep(2);registry.close();}
            services.close();
        }
    }
}
