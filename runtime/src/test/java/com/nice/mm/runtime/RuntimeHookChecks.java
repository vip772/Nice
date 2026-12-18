package com.nice.mm.runtime;

import com.nice.mm.runtime.RuntimeServices;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.*;

public class RuntimeHookChecks {
    static final Map<Executable, XposedInterface.Hooker> hooks = new HashMap<>();
    static com.nice.mm.core.feature.FeatureDefinition definition(String id) {
        return com.nice.mm.core.feature.FeatureDefinitions.all().stream()
                .filter(feature -> feature.id().equals(id)).findFirst().orElseThrow();
    }
    static boolean failInstall;
    static boolean failUnhook;
    static int errors;
    public static int target(int value) { return value + 1; }
    interface Action { Object run() throws Throwable; }
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    static Object proxy(Class<?> type, InvocationHandler handler) { return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler); }
    public static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, args) -> {
            if (!method.getName().equals("hook")) throw new UnsupportedOperationException();
            Executable executable = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (!operation.getName().equals("intercept")) return builder;
                if (failInstall) throw new IllegalStateException("install");
                hooks.put(executable, (XposedInterface.Hooker) values[0]);
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) { if (failUnhook) throw new IllegalStateException("unhook"); hooks.remove(executable); return null; }
                    if (event.getName().equals("getExecutable")) return executable;
                    return null;
                });
            });
        });
    }
    static Object invoke(Executable method, AtomicInteger calls, RuntimeException hostFailure) throws Throwable {
        return invokeArguments(method, calls, hostFailure, List.of(2));
    }
    static Object invokeArguments(Executable method, AtomicInteger calls, RuntimeException hostFailure, List<Object> arguments) throws Throwable {
        XposedInterface.Chain chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, operation, values) -> {
            return switch (operation.getName()) {
                case "getThisObject" -> null;
                case "getArgs" -> arguments;
                case "getExecutable" -> method;
                case "proceed", "proceedWith" -> {
                    if (operation.getName().equals("proceedWith") && java.lang.reflect.Modifier.isStatic(method.getModifiers()))
                        throw new IllegalArgumentException("API102 static call cannot replace receiver");
                    calls.incrementAndGet();
                    if (hostFailure != null) throw hostFailure;
                    Object[] actual = values == null || values.length == 0 ? new Object[]{2} :
                            (Object[]) values[values.length - 1];
                    if (method instanceof Method targetMethod && targetMethod.getReturnType() == int.class) {
                        if (method.getParameterCount() == 1) yield (int) actual[0] + 1;
                        yield 1;
                    }
                    yield null;
                }
                default -> throw new UnsupportedOperationException();
            };
        });
        return hooks.get(method).intercept(chain);
    }
    @FunctionalInterface private interface RecallCheck { void run(com.nice.mm.core.feature.FeatureContext context) throws Exception; }
    static void recallQueueChecks() throws Exception {
        recallNoticeCheck(com.nice.mm.runtime.features.antirecall.RecallNoticeChecks::run);
        recallNoticeCheck(com.nice.mm.runtime.features.antirecall.RecallNoticeChecks::persistent);
        recallNoticeCheck(com.nice.mm.runtime.features.antirecall.RecallNoticeChecks::reopened);
        recallNoticeCheck(com.nice.mm.runtime.features.antirecall.RecallNoticeChecks::recovery);
        com.nice.mm.runtime.features.antirecall.RecallSchedulingChecks.main(new String[0]);
    }
    private static void recallNoticeCheck(RecallCheck test) throws Exception {
        var schema = com.nice.mm.core.config.ConfigSchema.standard();
        var config = new HashMap<String,Object>(schema.defaults());
        config.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(), true);
        config.put(com.nice.mm.core.feature.AntiRecallSettings.NOTICE.id(), true);
        config.put(com.nice.mm.core.feature.AntiRecallSettings.KEEP_SELF.id(), true);
        var failures = new java.util.concurrent.CopyOnWriteArrayList<Throwable>();
        try (RuntimeServices services = new RuntimeServices(api(), failures::add)) {
            var registry = new com.nice.mm.core.feature.FeatureRegistry(schema, services, "com.tencent.mm", failures::add);
            var context = new java.util.concurrent.atomic.AtomicReference<com.nice.mm.core.feature.FeatureContext>();
            registry.register(definition(com.nice.mm.core.feature.AntiRecallSettings.ID), context::set);
            try {
                registry.apply(config,3180); check(context.get() != null && context.get().isActive());
                // Assertions must escape the test, not be swallowed by installation error isolation.
                test.run(context.get());
                var field = com.nice.mm.core.feature.FeatureContext.class.getDeclaredField("tasks");
                field.setAccessible(true);
                var owner = (com.nice.mm.core.lifecycle.TaskOwner) field.get(context.get());
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                while (owner != null && owner.size() != 0 && System.nanoTime() < deadline) Thread.sleep(1);
                check(owner == null || owner.size() == 0);
            } finally { registry.close(); }
        }
        if (!failures.isEmpty()) throw new AssertionError("recall diagnostic", failures.get(0));
    }
    static void selfRecallChecks() throws Throwable {
        var schema = com.nice.mm.core.config.ConfigSchema.standard();
        var config = new HashMap<String,Object>(schema.defaults());
        config.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(), true);
        config.put(com.nice.mm.core.feature.AntiRecallSettings.NOTICE.id(), false);
        config.put(com.nice.mm.core.feature.AntiRecallSettings.KEEP_SELF.id(), true);
        var definition = definition(com.nice.mm.core.feature.AntiRecallSettings.ID);
        try (RuntimeServices services = new RuntimeServices(api(), failure -> { throw new AssertionError(failure); })) {
            var registry = new com.nice.mm.core.feature.FeatureRegistry(schema, services, "com.tencent.mm", failure -> { throw new AssertionError(failure); });
            registry.register(definition, context -> {
                // Full marker/notice path owns 11 handles before self-protection and the core hook:
                // records(3), UI(2), badge(1), bind(1), notice caches(2), scopes(2).
                for (int resource = 0; resource < 11; resource++) context.own(() -> { });
                com.nice.mm.runtime.features.antirecall.AntiRecallFeature.install(context, RuntimeHookChecks.class.getClassLoader());
            });
            Method callback = com.tencent.mm.modelsimple.d1.class.getMethod("onGYNetEnd", int.class,int.class,int.class,String.class,com.tencent.mm.network.y0.class,byte[].class);
            var message = new com.tencent.mm.storage.e9();
            message.field_msgId = 42; message.field_talker = "test@chatroom"; message.field_type = 3;
            var scene = new com.tencent.mm.modelsimple.d1(); scene.message = message;
            Object[] args = {0,0,0,"",new com.tencent.mm.network.y0(),new byte[0]};
            for (int i = 0; i < 20; i++) {
                registry.apply(config,3180);
                b41.aa.cleared = 0; com.tencent.mm.storage.f9.updated = 0;
                com.tencent.mm.autogen.events.RevokeNativeMsgEvent.published = 0;
                nativeFixture(callback,scene,args);
                check(scene.completed == i + 1 && scene.wording == 0 && message.field_type == 3);
                check(b41.aa.cleared == 0 && com.tencent.mm.storage.f9.updated == 0 && com.tencent.mm.autogen.events.RevokeNativeMsgEvent.published == 0);
                var delayed = new com.tencent.mm.modelsimple.b1(); delayed.d = message;
                nativeFixture(delayed.getClass().getMethod("run"),delayed,new Object[]{});
                check(delayed.calls == 0);
                delayed.d = null;
                nativeFixture(delayed.getClass().getMethod("run"),delayed,new Object[]{});
                check(delayed.calls == 1);
                var video = new com.tencent.mm.modelsimple.c1(); video.d = message;
                nativeFixture(video.getClass().getMethod("run"),video,new Object[]{});
                check(video.calls == 1 && message.field_type == 3 && com.tencent.mm.storage.f9.updated == 0);
                // Scope must be gone after callback: unrelated updates and cleanup pass through.
                nativeFixture(b41.aa.class.getMethod("f",com.tencent.mm.storage.e9.class,boolean.class),null,new Object[]{message,false});
                check(b41.aa.cleared == 1);
                config.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(),false); registry.apply(config,3180);
                check(hooks.isEmpty()); config.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(),true);
            }
            registry.apply(config,3180); args[1] = 1;
            nativeFixture(callback,scene,args);
            check(scene.wording == 1 && message.field_type == 10000 && b41.aa.cleared == 2);
            registry.close(); check(hooks.isEmpty());
        }
        System.out.println("PASS: self recall: successful native completion, local wording/type/storage/media/event protection, video retry completion, delayed overwrite/invalid passthrough, failure passthrough, scope exit, 20 cycles");
    }
    static void recordsChecks() throws Throwable {
        var schema = com.nice.mm.core.config.ConfigSchema.standard();
        var config = new HashMap<String,Object>(schema.defaults());
        config.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(),true);
        var directory = java.nio.file.Files.createTempDirectory("nice-records-fixture-").toFile();
        var current = new com.nice.mm.runtime.platform.RecallRecords[1];
        try (RuntimeServices services = new RuntimeServices(api(), failure -> { throw new AssertionError(failure); })) {
            var registry = new com.nice.mm.core.feature.FeatureRegistry(schema,services,"com.tencent.mm",failure -> { throw new AssertionError(failure); });
            registry.register(definition(com.nice.mm.core.feature.AntiRecallSettings.ID), context ->
                    current[0] = new com.nice.mm.runtime.platform.RecallRecords(context,() -> directory));
            registry.apply(config,3180); current[0].account("fixture_account");
            current[0].mark("room",1,10); current[0].mark("room",1,10);
            check(current[0].contains("room",1,0) && current[0].contains("room",0,10) && !current[0].contains("other",1,10));
            config.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(),false); registry.apply(config,3180);
            check(!current[0].contains("room",1,10));
            config.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(),true); registry.apply(config,3180);
            current[0].account("fixture_account"); check(current[0].contains("room",1,10));
            current[0].account("other_account"); check(!current[0].contains("room",1,10));
            registry.close();
            // Create a full valid fixture without 8192 filesystem syncs; production load and eviction remain under test.
            var hash = java.security.MessageDigest.getInstance("SHA-256").digest("full_account".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var buffer = java.nio.ByteBuffer.wrap(hash);
            var fullFile = new java.io.File(directory, Long.toHexString(buffer.getLong()) + "_" + Long.toHexString(buffer.getLong()) + ".bin");
            var roomHash = java.nio.ByteBuffer.wrap(java.security.MessageDigest.getInstance("SHA-256").digest("room".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            long roomFirst = roomHash.getLong(), roomSecond = roomHash.getLong();
            try (var out = new java.io.DataOutputStream(new java.io.FileOutputStream(fullFile))) {
                out.writeInt(0x4e524331); out.writeInt(8192);
                for (int i = 1; i <= 8192; i++) { out.writeLong(roomFirst); out.writeLong(roomSecond); out.writeLong(i); out.writeLong(i + 10000); }
            }
            var reopened = new com.nice.mm.core.feature.FeatureRegistry(schema,services,"com.tencent.mm",failure -> { throw new AssertionError(failure); });
            reopened.register(definition(com.nice.mm.core.feature.AntiRecallSettings.ID), context -> current[0] = new com.nice.mm.runtime.platform.RecallRecords(context,() -> directory));
            reopened.apply(config,3180); current[0].account("full_account");
            check(current[0].contains("room",1,0) && current[0].contains("room",8192,0));
            current[0].mark("room",8193,18193);
            check(!current[0].contains("room",1,0) && current[0].contains("room",8193,0) && fullFile.length() == 8 + 8192L * 32);
            current[0].account("other_account");
            try (var out = new java.io.DataOutputStream(new java.io.FileOutputStream(fullFile))) { out.writeInt(0x4e524331); out.writeInt(8193); }
            try { current[0].account("full_account"); throw new AssertionError(); } catch (java.io.IOException expected) { }
            check(!current[0].contains("room",8193,0));
            reopened.close();
        } finally {
            try (var files = java.nio.file.Files.walk(directory.toPath())) {
                for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) java.nio.file.Files.delete(file);
            }
        }
        System.out.println("PASS: recall records local/server identity, talker/account isolation, dedup, 8192 limit/eviction, corrupt rejection, atomic persistence, reopen, close release");
    }
    static void sharedBindingChecks() throws Throwable {
        Executable method = RuntimeHookChecks.class.getMethod("target", int.class);
        try (RuntimeServices services = new RuntimeServices(api(), ignored -> { })) {
            for (int i = 0; i < 20; i++) {
                AtomicInteger first = new AtomicInteger(), second = new AtomicInteger(), nativeCalls = new AtomicInteger();
                AutoCloseable one = services.after(method, "mention_extension", call -> { first.incrementAndGet(); throw new IllegalStateException(); });
                AutoCloseable two = services.after(method, "anti_recall", call -> {
                    check(call.result().equals(3));
                    second.incrementAndGet();
                });
                check(hooks.size() == 1);
                check(invoke(method, nativeCalls, null).equals(3));
                check(first.get() == 1 && second.get() == 1 && nativeCalls.get() == 1);
                one.close(); one.close();
                invoke(method, nativeCalls, null);
                check(first.get() == 1 && second.get() == 2);
                two.close(); check(hooks.isEmpty());
            }
            failInstall = true;
            try { services.after(method, "anti_recall", call -> { }); throw new AssertionError(); }
            catch (IllegalStateException expected) { check(hooks.isEmpty()); }
            finally { failInstall = false; }
        }
        System.out.println("PASS: shared binding observers: two owners, exception isolation, independent close, 20 cycles, install rollback");
    }
    static void sharedResumeChecks() throws Throwable {
        var schema = com.nice.mm.core.config.ConfigSchema.standard();
        var config = new HashMap<String,Object>(schema.defaults());
        var mention = com.nice.mm.core.feature.MentionExtensionSettings.ENABLED;
        var recall = com.nice.mm.core.feature.AntiRecallSettings.ENABLED;
        var method = android.app.Activity.class.getDeclaredMethod("onResume");
        try (RuntimeServices services = new RuntimeServices(api(), failure -> { throw new AssertionError(failure); })) {
            for (int cycle = 0; cycle < 20; cycle++) {
                var registry = new com.nice.mm.core.feature.FeatureRegistry(schema, services, "com.tencent.mm", failure -> { throw new AssertionError(failure); });
                var observed = new AtomicInteger[]{new AtomicInteger(), new AtomicInteger()};
                for (int i = 0; i < 2; i++) {
                    final int owner = i;
                    registry.register(definition(owner == 0 ? com.nice.mm.core.feature.MentionExtensionSettings.ID : com.nice.mm.core.feature.AntiRecallSettings.ID), context ->
                        com.nice.mm.runtime.platform.FeatureUi.observeResumes(context, call -> observed[owner].incrementAndGet()));
                }
                config.put(mention.id(), true); config.put(recall.id(), true);
                registry.apply(config, 3180);
                check(hooks.size() == 1 && hooks.containsKey(method));
                var nativeCalls = new AtomicInteger();
                invokeArguments(method, nativeCalls, null, List.of());
                check(nativeCalls.get() == 1 && observed[0].get() == 1 && observed[1].get() == 1);
                config.put((cycle % 2 == 0 ? mention : recall).id(), false);
                registry.apply(config, 3180);
                invokeArguments(method, nativeCalls, null, List.of());
                check(nativeCalls.get() == 2 && observed[cycle % 2].get() == 1 && observed[1 - cycle % 2].get() == 2);
                registry.close(); check(hooks.isEmpty());
            }
        }
        System.out.println("PASS: production FeatureUi resume registration, two owners, native once, both close orders, 20 cycles");
    }
    static void paymentBudgetChecks() throws Exception {
        var first = new RuntimeServices(api(), failure -> errors++);
        var second = new RuntimeServices(api(), failure -> errors++);
        var leases = new ArrayList<AutoCloseable>();
        AtomicInteger released = new AtomicInteger();
        for (int i = 0; i < 64; i++) leases.add((i % 2 == 0 ? first : second).own("auto_redpacket", released::incrementAndGet));
        boolean rejected = false;
        try { second.own("auto_redpacket", released::incrementAndGet); }
        catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
        check(rejected && released.get() == 1);
        leases.remove(0).close();
        leases.add(second.own("auto_redpacket", released::incrementAndGet));
        for (var lease : leases) { lease.close(); lease.close(); }
        check(released.get() == 66);
        AtomicInteger attempts = new AtomicInteger();
        var retry = first.own("auto_redpacket", () -> { if (attempts.getAndIncrement() == 0) throw new LinkageError(); });
        try { retry.close(); throw new AssertionError(); } catch (LinkageError expected) { }
        retry.close(); retry.close(); check(attempts.get() == 2);
        AtomicInteger deferredCloses = new AtomicInteger();
        var deferred = first.own("auto_redpacket", new com.nice.mm.core.lifecycle.DeferredCleanup() {
            public void close() { deferredCloses.incrementAndGet(); }
            public boolean cleanupComplete() { return deferredCloses.get() >= 2; }
        });
        deferred.close(); check(!((com.nice.mm.core.lifecycle.DeferredCleanup)deferred).cleanupComplete());
        deferred.close(); check(((com.nice.mm.core.lifecycle.DeferredCleanup)deferred).cleanupComplete());
        Executable method = RuntimeHookChecks.class.getMethod("target", int.class);
        var hook = first.modify(method, "auto_redpacket", call -> call.proceed());
        failUnhook = true;
        try { hook.close(); throw new AssertionError(); } catch (IllegalStateException expected) { }
        finally { failUnhook = false; }
        rejected = false;
        try { first.modify(method, "auto_redpacket", call -> call.proceed()); }
        catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
        check(rejected && hooks.containsKey(method));
        hook.close(); hook.close(); check(!hooks.containsKey(method));
        var reopened = first.modify(method, "auto_redpacket", call -> call.proceed());
        reopened.close();
        first.close(); second.close();
        System.out.println("PASS: payment handles cross-runtime 64-owner budget, rejection cleanup, release/reopen, cleanup Error retry, failed physical unhook retains target until successful retry");
    }
    static void foundationHookChecks() throws Throwable {
        Executable method = RuntimeHookChecks.class.getMethod("target", int.class);
        try (var services = new RuntimeServices(api(), failure -> {})) {
            for (int cycle = 0; cycle < 20; cycle++) {
                var observed = new AtomicInteger();var after = new AtomicInteger();
                var first = services.observe(method, "mention_extension", target -> observed.incrementAndGet());
                var second = services.after(method, "anti_recall", call -> {
                    check(call.result().equals(3) && call.argument(0).equals(2));
                    try { call.argument(0, 9);throw new AssertionError(); } catch (UnsupportedOperationException expected) { }
                    try { call.proceed();throw new AssertionError(); } catch (UnsupportedOperationException expected) { }
                    catch (Throwable failure) { throw new AssertionError(failure); }
                    after.incrementAndGet();
                });
                check(hooks.size() == 1);
                boolean rejected = false;
                try { services.modify(method, "custom_balance", call -> call.proceed()); }
                catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
                check(rejected);
                rejected = false;
                try { services.scoped(method, "mention_extension"); }
                catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
                check(rejected);
                var calls = new AtomicInteger();check(invoke(method, calls, null).equals(3));
                check(calls.get() == 1 && observed.get() == 1 && after.get() == 1);
                RuntimeException hostFailure = new RuntimeException();
                try { invoke(method, calls, hostFailure);throw new AssertionError(); }
                catch (RuntimeException expected) { check(expected == hostFailure); }
                check(observed.get() == 1 && after.get() == 1);
                if (cycle % 2 == 0) first.close(); else second.close();
                check(hooks.size() == 1);first.close();second.close();check(hooks.isEmpty());
                var exclusive = services.modify(method, "custom_balance", call -> call.proceed());
                rejected = false;
                try { services.observe(method, "mention_extension", target -> {}); }
                catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
                check(rejected);exclusive.close();
            }
            var retry = services.after(method, "anti_recall", call -> {});
            failUnhook = true;
            try { retry.close();throw new AssertionError(); } catch (IllegalStateException expected) { }
            finally { failUnhook = false; }
            check(hooks.containsKey(method));retry.close();check(hooks.isEmpty());
            var scoped = services.scoped(method, "anti_recall");
            failUnhook = true;
            try { scoped.close();throw new AssertionError(); } catch (IllegalStateException expected) { }
            finally { failUnhook = false; }
            boolean rejected = false;
            try { services.after(method, "mention_extension", call -> {}); }
            catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
            check(rejected);scoped.close();check(hooks.isEmpty());
        }
        System.out.println("PASS observe/after shared read-only physical Hook, host-once/failure propagation, both close orders, 20 cycles, bidirectional modify/scoped conflicts and failed after/scoped unhook retry");
    }
    public static int noArguments() { return 1; }
    private static void argumentSnapshotChecks() throws Throwable {
        class Arguments extends AbstractList<Object> {
            final Object[] input;
            Object[] snapshot;
            int copies;
            Arguments(Object... input) { this.input = input; }
            public int size() { return input.length; }
            public Object get(int index) { return input[index]; }
            @Override public Object[] toArray() { copies++; return snapshot = input.clone(); }
        }
        var failures = new ArrayList<Throwable>();
        try (var services = new RuntimeServices(api(), failures::add)) {
            var empty = RuntimeHookChecks.class.getMethod("noArguments");
            var target = RuntimeHookChecks.class.getMethod("target", int.class);
            for (String mode : List.of("empty", "read", "write", "fallback", "replace", "skip")) {
                Method method = mode.equals("empty") ? empty : target;
                var handle = services.modify(method, "mention_extension", call -> {
                    check(call.argumentCount() == method.getParameterCount());
                    if (method == empty) return call.proceed();
                    check(call.argument(0).equals(2));
                    if (mode.equals("skip")) return 42;
                    if (mode.equals("replace")) return call.proceedWith(null, new Object[]{12});
                    if (!mode.equals("read")) {
                        call.argument(0, 7);
                        call.argument(0, 9);
                        check(call.argument(0).equals(9));
                        if (mode.equals("fallback")) throw new IllegalStateException("pre");
                    }
                    return call.proceed();
                });
                try {
                    for (int iteration = 0; iteration < 20; iteration++) {
                        var input = method == empty ? new Arguments() : new Arguments(2);
                        var delivered = new ArrayList<Object[]>();
                        var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, operation, args) -> switch (operation.getName()) {
                            case "getThisObject" -> null;
                            case "getArgs" -> input;
                            case "proceed" -> { delivered.add((Object[]) args[0]); yield 42; }
                            default -> throw new AssertionError(operation);
                        });
                        check(hooks.get(method).intercept(chain).equals(42));
                        check(input.copies == (method == empty ? 0 : 1));
                        check(delivered.size() == (mode.equals("skip") ? 0 : 1));
                        if (method == empty) { check(delivered.get(0).length == 0); continue; }
                        check(input.snapshot[0].equals(2) && input.get(0).equals(2));
                        if (mode.equals("skip")) continue;
                        Object[] passed = delivered.get(0);
                        check((passed == input.snapshot) == (mode.equals("read") || mode.equals("fallback")));
                        check(passed[0].equals(mode.equals("write") ? 9 : mode.equals("replace") ? 12 : 2));
                    }
                } finally { handle.close(); }
            }
        }
        check(failures.size() == 20 && failures.stream().allMatch(e -> "pre".equals(e.getMessage())) && hooks.isEmpty());
        System.out.println("PASS argument snapshots x20 each: empty, read, repeated write, rollback, replace, skip");
    }
    public static void main(String[] args) throws Throwable {
        argumentSnapshotChecks();
        com.nice.mm.runtime.host.payment.PaymentReflectionChecks.run();
        com.nice.mm.runtime.PaymentDatabaseCoexistenceChecks.run();
        PaymentMessageCoexistenceChecks.run();
        PaymentRuleDependencyChecks.run();
        paymentBudgetChecks();
        foundationHookChecks();
        com.nice.mm.runtime.platform.MessageStorageChecks.run();
        sharedResumeChecks();
        selfRecallChecks();
        recallQueueChecks();
        recordsChecks();
        sharedBindingChecks();
        Executable method = RuntimeHookChecks.class.getMethod("target", int.class);
        try (RuntimeServices services = new RuntimeServices(api(), failure -> errors++)) {
            AtomicInteger calls = new AtomicInteger();
            AutoCloseable hook = services.modify(method, "mention_extension", call -> { call.argument(0, 7); return call.proceed(); });
            check(invoke(method, calls, null).equals(8) && calls.get() == 1);
            boolean rejected = false;
            try { services.modify(method, "other", call -> call.proceed()); } catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
            check(rejected); hook.close(); hook.close(); check(hooks.isEmpty());
            hook = services.modify(method, "mention_extension", call -> { call.proceed(); throw new IllegalStateException("post"); });
            calls.set(0); check(invoke(method, calls, null).equals(3) && calls.get() == 1); hook.close();
            hook = services.modify(method, "mention_extension", call -> { call.argument(0, 7); throw new IllegalStateException("pre"); });
            calls.set(0); check(invoke(method, calls, null).equals(3) && calls.get() == 1); hook.close();
            hook = services.modify(method, "mention_extension", call -> call.proceed());
            RuntimeException nativeFailure = new RuntimeException("host");
            calls.set(0);
            try { invoke(method, calls, nativeFailure); throw new AssertionError(); }
            catch (RuntimeException expected) { check(expected == nativeFailure && calls.get() == 1); }
            hook.close();
            failInstall = true;
            try { services.modify(method, "mention_extension", call -> call.proceed()); throw new AssertionError(); }
            catch (IllegalStateException expected) { }
            failInstall = false;
            hook = services.modify(method, "mention_extension", call -> 99); calls.set(0);
            check(invoke(method, calls, null).equals(99) && calls.get() == 0); hook.close();
            check(errors == 2 && hooks.isEmpty());
        }
        nativeNoticeChecks();
        mentionNoticeChecks();
        scopedChecks();
        recallChecks();
        System.out.println("PASS: API102 mutation, exclusive target, unhook/reopen, pre/post failure fallback executes native once, native failure propagation, install rollback");
    }
    public static Object nativeFixture(Method method, Object receiver, Object[] args) throws Throwable {
        XposedInterface.Hooker hook = hooks.get(method);
        if (hook == null) return method.invoke(receiver, args);
        var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, operation, values) -> {
            return switch (operation.getName()) {
                case "getThisObject" -> receiver;
                case "getArgs" -> Arrays.asList(args);
                case "getExecutable" -> method;
                case "proceed", "proceedWith" -> {
                    if (operation.getName().equals("proceedWith") && java.lang.reflect.Modifier.isStatic(method.getModifiers()))
                        throw new IllegalArgumentException("API102 static call cannot replace receiver");
                    Object[] actual = values == null || values.length == 0 ? args : (Object[]) values[values.length - 1];
                    if (receiver != null && method.getName().equals("setDrawColor")
                            && method.getDeclaringClass().getName().equals("com.tencent.mm.plugin.taskbar.ui.TaskBarBottomView")) {
                        receiver.getClass().getMethod("nativeSetDrawColor", int.class).invoke(receiver, actual[0]);
                        yield null;
                    }
                    yield method.invoke(receiver,
                            values == null || values.length == 0 ? args : (Object[]) values[values.length - 1]);
                }
                default -> throw new UnsupportedOperationException();
            };
        });
        return hook.intercept(chain);
    }
    static void mentionNoticeChecks() throws Exception {
        var schema = com.nice.mm.core.config.ConfigSchema.standard();
        var settings = new HashMap<String, Object>(schema.defaults());
        settings.put(com.nice.mm.core.feature.MentionExtensionSettings.ENABLED.id(), true);
        try (RuntimeServices services = new RuntimeServices(api(), failure -> { throw new AssertionError(failure); })) {
            var registry = new com.nice.mm.core.feature.FeatureRegistry(schema, services, "com.tencent.mm", failure -> { throw new AssertionError(failure); });
            var owner = new AtomicReference<com.nice.mm.core.feature.FeatureContext>();
            for (var definition : com.nice.mm.core.feature.FeatureDefinitions.all())
                if (definition.id().equals("mention_extension")) registry.register(definition, owner::set);
            registry.apply(settings, 3180);
            com.nice.mm.runtime.features.mention.MentionNoticeChecks.run(owner.get());
            registry.close();
        }
    }
    static void nativeNoticeChecks() throws Exception {
        var schema = com.nice.mm.core.config.ConfigSchema.standard();
        var settings = new HashMap<String, Object>(schema.defaults());
        settings.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(), true);
        settings.put(com.nice.mm.core.feature.MentionExtensionSettings.ENABLED.id(), true);
        try (RuntimeServices services = new RuntimeServices(api(), failure -> { throw new AssertionError(failure); })) {
            var registry = new com.nice.mm.core.feature.FeatureRegistry(schema, services, "com.tencent.mm", failure -> { throw new AssertionError(failure); });
            var adapters = new ArrayList<com.nice.mm.runtime.platform.LocalSystemMessages>();
            for (var definition : com.nice.mm.core.feature.FeatureDefinitions.all())
                registry.register(definition, context -> adapters.add(new com.nice.mm.runtime.platform.LocalSystemMessages(context, RuntimeHookChecks.class.getClassLoader())));
            registry.apply(settings, 3180);
            check(adapters.size() == 2 && hooks.size() == 2);
            check(adapters.get(0).insert("test@chatroom", "notice", 789L, "identity") == 73L);
            check(xw3.l.last.field_createTime == 789L && xw3.l.last.field_reserved.equals("identity"));
            xw3.l.fail = true;
            try { adapters.get(1).insert("test@chatroom", "notice", 999L, "other"); throw new AssertionError(); }
            catch (IllegalStateException expected) { }
            finally { xw3.l.fail = false; }
            xw3.n.e.get();
            ((xw3.l) xw3.n.e.get()).a("test@chatroom", "host", "");
            check(xw3.l.last.field_createTime == 123L && xw3.l.last.field_reserved == null);
            settings.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(), false);
            registry.apply(settings, 3180); check(hooks.size() == 2);
            settings.put(com.nice.mm.core.feature.MentionExtensionSettings.ENABLED.id(), false);
            registry.apply(settings, 3180); check(hooks.isEmpty());
        }
        System.out.println("PASS: native notice adapter fixture: provider, two feature owners, exact time/reserved/real msgId, exception cleanup, host passthrough, independent close");
    }
    static void scopedChecks() throws Throwable {
        Executable method = RuntimeHookChecks.class.getMethod("target", int.class);
        try (RuntimeServices services = new RuntimeServices(api(), failure -> { throw new AssertionError(failure); })) {
            for (int cycle = 0; cycle < 20; cycle++) {
                var first = services.scoped(method, "anti_recall");
                var second = services.scoped(method, "mention_extension");
                check(hooks.size() == 1);
                AtomicInteger calls = new AtomicInteger();
                check(invoke(method, calls, null).equals(3));
                java.util.concurrent.Callable<Object> nativeCall = () -> {
                    try { return invoke(method, calls, null); }
                    catch (Throwable failure) { throw new IllegalStateException(failure); }
                };
                check(first.call(call -> 91, () -> {
                    check(nativeCall.call().equals(91));
                    check(second.call(call -> 92, nativeCall).equals(92));
                    check(nativeCall.call().equals(91));
                    AtomicReference<Object> result = new AtomicReference<>();
                    Thread other = new Thread(() -> {
                        try { result.set(nativeCall.call()); }
                        catch (Exception failure) { throw new AssertionError(failure); }
                    });
                    other.start(); other.join(); check(result.get().equals(3));
                    return 91;
                }).equals(91));
                try { first.call(call -> 93, () -> { throw new IllegalStateException("scope"); }); throw new AssertionError(); }
                catch (IllegalStateException expected) { }
                check(nativeCall.call().equals(3));
                first.close(); first.close(); check(hooks.size() == 1);
                try { first.call(call -> 99, nativeCall); throw new AssertionError(); }
                catch (java.util.concurrent.RejectedExecutionException expected) { }
                check(second.call(call -> 94, nativeCall).equals(94));
                second.close(); check(hooks.isEmpty());
            }
            failInstall = true;
            try { services.scoped(method, "anti_recall"); throw new AssertionError(); }
            catch (IllegalStateException expected) { }
            finally { failInstall = false; }
            try (var recovered = services.scoped(method, "mention_extension")) { check(hooks.size() == 1); }
            check(hooks.isEmpty());
        }
        System.out.println("PASS: shared scoped hooks: two owners, nesting, cross-thread isolation, finally cleanup, closed rejection, 20 reopen cycles, install rollback");
    }
    static void recallChecks() throws Throwable {
        var schema = com.nice.mm.core.config.ConfigSchema.standard();
        var settings = new HashMap<String, Object>(schema.defaults());
        settings.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(), true);
        settings.put(com.nice.mm.core.feature.AntiRecallSettings.NOTICE.id(), false);
        try (RuntimeServices services = new RuntimeServices(api(), failure -> { throw new AssertionError(failure); })) {
            var registry = new com.nice.mm.core.feature.FeatureRegistry(schema, services, "com.tencent.mm",
                    failure -> { throw new AssertionError(failure); });
            var definition = com.nice.mm.core.feature.FeatureDefinitions.all().stream()
                    .filter(d -> d.id().equals(com.nice.mm.core.feature.AntiRecallSettings.ID)).findFirst().orElseThrow();
            registry.register(definition, context ->
                    com.nice.mm.runtime.features.antirecall.AntiRecallFeature.install(context, RuntimeHookChecks.class.getClassLoader()));
            registry.apply(settings, 3180);
            Method revoke = b41.t.class.getMethod("c", String.class, long.class,
                    com.tencent.mm.modelbase.p0.class, String.class, String.class, String.class);
            check(hooks.containsKey(revoke));
            var arguments = new ArrayList<Object>(List.of("test@chatroom", 123L,
                    new com.tencent.mm.modelbase.p0(), "甲撤回了一条消息", "", ""));
            AtomicInteger calls = new AtomicInteger();
            check(invokeArguments(revoke, calls, null, arguments) == null && calls.get() == 0);
            arguments.set(3, "你撤回了一条消息");
            invokeArguments(revoke, calls, null, arguments); check(calls.get() == 1);
            arguments.set(1, 0L);
            invokeArguments(revoke, calls, null, arguments); check(calls.get() == 2);
            var stale = hooks.get(revoke);
            settings.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(), false);
            registry.apply(settings, 3180); check(!hooks.containsKey(revoke));
            hooks.put(revoke, stale);
            arguments.set(1, 123L); arguments.set(3, "甲撤回了一条消息");
            invokeArguments(revoke, calls, null, arguments); check(calls.get() == 3);
            hooks.remove(revoke);
            for (int i = 0; i < 20; i++) {
                settings.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(), true);
                registry.apply(settings, 3180); check(hooks.size() == 1);
                settings.put(com.nice.mm.core.feature.AntiRecallSettings.ENABLED.id(), false);
                registry.apply(settings, 3180); check(hooks.isEmpty());
            }
            registry.close();
        }
        System.out.println("PASS: real anti-recall installer/API102 chain blocks incoming, passes self/invalid, late generation falls through, 20 reopen cycles");
    }
}