package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import com.nice.mm.core.plugin.PluginCatalog;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.lang.reflect.Executable;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Real BeanShell, owner, registry and removable leases. Native Hook/Android are explicit doubles. */
public final class HostScriptChecks {
    public static final class Target { public int value(int n) { return n + 1; } }
    private static final Queue<String> LIFECYCLE = new ConcurrentLinkedQueue<>();
    public static void recordLifecycle(String phase) {
        check(Looper.myLooper() != Looper.getMainLooper());
        LIFECYCLE.add(phase);
    }

    private static final class Resources implements FeatureResources {
        final Map<Executable, FeatureInterceptor> hooks = new ConcurrentHashMap<>();
        final ThreadPoolExecutor pool = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(8));
        public TaskOwner tasks(String id, Consumer<Throwable> errors) { return new TaskOwner(pool, 2, errors); }
        public <K,V> BudgetCache<K,V> cache(String id) { throw new UnsupportedOperationException(); }
        public AutoCloseable own(String id, AutoCloseable handle) { return handle; }
        public AutoCloseable observe(Executable method, String id, Consumer<Executable> callback) { throw new UnsupportedOperationException(); }
        public AutoCloseable modify(Executable method, String id, FeatureInterceptor callback) {
            if (hooks.putIfAbsent(method, callback) != null) throw new IllegalStateException("Conflict");
            return () -> hooks.remove(method, callback);
        }
    }
    private static final class Invocation implements FeatureInvocation {
        int count; Object argument = 2; boolean fail;
        public Object receiver() { return new Target(); }
        public Object argument(int i) { return argument; }
        public int argumentCount() { return 1; }
        public void argument(int i, Object value) { argument = value; }
        public Object proceed() { count++; if (fail) throw new IllegalArgumentException("Host"); return ((Number)argument).intValue()+1; }
        public Object proceedWith(Object receiver,Object[] args) { return proceed(); }
    }
    public static void main(String[] args) throws Throwable {
        Looper.getMainLooper();
        Resources resources = new Resources();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), resources, "com.tencent.mm", errors::add);
        AtomicReference<FeatureContext> context = new AtomicReference<>();
        registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals(ScriptPluginSettings.ID)).findFirst().orElseThrow(),context::set);
        registry.apply(Map.of(ScriptPluginSettings.ENABLED.id(),true,  ScriptPluginSettings.SELECTED.id(),""),3180L);
        Path directory=Files.createTempDirectory("nice-host-script-");
        var method=Target.class.getMethod("value",int.class);
        try {
            if (args.length == 1 && args[0].equals("container-transcode")) {
                PlContainerTranscodeChecks.verify(context.get(), directory, errors);
                return;
            }
            checkPlPreferences(context.get(), errors);
            checkPlLifecycle(context.get(), directory, errors);
            checkPlSources(context.get());
            PlDelayChecks.verify(context.get(), directory, errors);
            PlUtilityChecks.verify(context.get(), directory, errors);
            PlMediaDecodeChecks.verify(context.get(), directory, errors);
            PlAacEncoderChecks.verify(context.get(), directory, errors);
            PlM4aEncoderChecks.verify(context.get(), directory, errors);
            for (int round=0;round<20;round++) {
                PluginOwner owner=new PluginOwner(context.get(),new Application(),"host",directory,(id,state)->{});
                owner.start("void onLoad() {} void before(c) { c.argument(0, 5); } void after(c) { if(c.error()!=null) c.result(41); else c.result(9); } void replace(c) { c.proceed(); c.result(12); } void broken(c) { c.proceed(); throw new RuntimeException(); }");
                Future<?> ready=owner.execute(()->{});ready.get(5,TimeUnit.SECONDS);
                PluginApi api=new PluginApi(owner);
                for(String phase:List.of("before","after","replace")) {
                    AtomicReference<String> token=new AtomicReference<>();
                    owner.execute(()->{ try {token.set(api.hook(method,phase,phase));}catch(Exception e){throw new RuntimeException(e);} }).get(5,TimeUnit.SECONDS);
                    Invocation invocation=new Invocation();
                    Object result=resources.hooks.get(method).invoke(invocation);
                    check(invocation.count==1);
                    if (((Number)result).intValue()!=(phase.equals("before")?6:phase.equals("after")?9:12)) {
                        for(Throwable failure:errors) failure.printStackTrace();
                        throw new AssertionError(phase+" result="+result+" state="+owner.state());
                    }
                    if(phase.equals("after")){Invocation failed=new Invocation();failed.fail=true;check(((Number)resources.hooks.get(method).invoke(failed)).intValue()==41);check(failed.count==1);}
                    owner.execute(()->{try {api.unhook(token.get());}catch(Exception e){throw new RuntimeException(e);} }).get(5,TimeUnit.SECONDS);
                    check(resources.hooks.isEmpty());
                }
                AtomicReference<String> token=new AtomicReference<>();
                owner.execute(()->{try{token.set(api.hook(method,"replace","broken"));}catch(Exception e){throw new RuntimeException(e);}}).get(5,TimeUnit.SECONDS);
                Invocation broken=new Invocation();check(((Number)resources.hooks.get(method).invoke(broken)).intValue()==3);check(broken.count==1);
                owner.close();
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
                while(!owner.cleanupComplete() && System.nanoTime()<deadline) Thread.sleep(2);
                check(owner.cleanupComplete());check(resources.hooks.isEmpty());
            }
            HostScript loop=new HostScript("loop",HostScriptChecks.class.getClassLoader(),new Object(),()->true);
            boolean stopped=false;
            try {loop.load("while(true){}");}catch(Throwable expected){stopped=true;}
            check(stopped);
            HostScript recurse=new HostScript("recursion",HostScriptChecks.class.getClassLoader(),new Object(),()->true);
            recurse.load("void recurse(){ recurse(); }");
            boolean recursionStopped=false;
            try {recurse.call("recurse",null,false,8,false);}catch(Throwable expected){recursionStopped=true;}
            check(recursionStopped);
            ResourceScope leases=new ResourceScope(1,errors::add,true);
            for(int i=0;i<100;i++){AutoCloseable lease=leases.lease(()->()->{});lease.close();check(leases.size()==0);}
            leases.close();
            System.out.println("PASS trusted host real interpreter: before/after/replace, host exception recovery, post-proceed script failure at-most-once, 20 owners, 100 removable leases, loop/recursion budget, shutdown and zero hook residue (Android/native doubles)");
        } finally {registry.close();resources.pool.shutdownNow();Files.delete(directory);}
    }
    private static void checkPlSources(FeatureContext feature) throws Exception {
        Path fixture = Files.createTempDirectory("nice-pl-source-");
        Path root = Files.createDirectory(fixture.resolve("pl"));
        var updates = new AtomicInteger();
        Path alias = Files.createSymbolicLink(fixture.resolve("owned-volume"), fixture).resolve("pl");
        var owner = new PluginOwner(feature, new Application(), "pl-source", alias, (id, state) -> updates.incrementAndGet());
        var normal = new PluginOwner(feature, new Application(), "normal-source", root, (id, state) -> {});
        try {
            Files.createDirectories(root.resolve("lib"));
            Files.writeString(root.resolve("boot.java"), """
                    String prefix = "加载";
                    loadJava("lib/leaf.java");
                    void onLoad() { seen = prefix + leaf(); }
                    """);
            Files.writeString(root.resolve("lib/leaf.java"), "String leaf() { return \"链\"; }");
            Files.writeString(root.resolve("after.java"), """
                    void openSettings() {
                        if (source("repair.java")) throw new AssertionError("script file loaded on UI");
                        seen += ":settings";
                    }
                    loadJava("lib/handlers.java");
                    """);
            Files.writeString(root.resolve("lib/handlers.java"), """
                    void onHandleMsg(Map event) { seen += ":" + event.get("content"); }
                    """);
            Files.write(root.resolve("invalid.java"), new byte[]{(byte) 0xc3, 0x28});
            Files.writeString(fixture.resolve("out.java"), "seen = \"outside\";");
            Files.createSymbolicLink(root.resolve("linked.java"), fixture.resolve("out.java"));
            Files.writeString(root.resolve("a.java"), "loadJava(\"b.java\");");
            Files.writeString(root.resolve("b.java"), "loadJava(\"./a.java\");");
            for (int i = 0; i < 9; i++) Files.writeString(root.resolve("depth" + i),
                    i == 8 ? "seen = \"deep\";" : "loadJava(\"depth" + (i + 1) + "\");");
            String pad = "/*" + "x".repeat(270000) + "*/";
            Files.writeString(root.resolve("large.java"), "seen = \"large\";/*" + "x".repeat(PluginCatalog.SOURCE_BYTES) + "*/");
            Files.writeString(root.resolve("outer.java"), "loadJava(\"inner.java\");" + pad);
            Files.writeString(root.resolve("inner.java"), "seen = \"aggregate\";" + pad);
            Files.writeString(root.resolve("repair.java"), "seen = \"recovered\";");
            owner.start("""
                    nice.usePlCompatibility();
                    String seen = "";
                    loadJava(pluginDir + "/boot.java");
                    String directoryBinding(value) { return pluginDir; }
                    String read(value) { return seen; }
                    boolean source(String path) {
                        try { loadJava(path); return true; }
                        catch (Exception expected) { return false; }
                    }
                    """);
            awaitRunning(owner, List.of());
            check(alias.toString().equals(plSourceCall(owner, "directoryBinding", null)));
            check("加载链".equals(plSourceCall(owner, "read", null)));
            check(!owner.canOpenPlSettings() && !owner.wantsStoredMessages() && updates.get() == 1);
            for (String path : List.of("", " ", "../out.java", fixture.resolve("out.java").toString(), "linked.java",
                    "unknown.java", "invalid.java", "lib", "a.java", "depth0", "large.java", "outer.java")) {
                if (!Boolean.FALSE.equals(plSourceCall(owner, "source", path)) || !"加载链".equals(plSourceCall(owner, "read", null)))
                    throw new AssertionError("unexpected include outcome for synthetic fixture case " + path);
            }
            check(Boolean.TRUE.equals(plSourceCall(owner, "source", root.resolve("after.java").toString())));
            check(owner.canOpenPlSettings() && owner.wantsStoredMessages() && updates.get() == 2); // One update for both nested handlers.
            check(owner.openPlSettings()); // Installed from the library; the UI entry still invokes the same interpreter.
            owner.plMessage(Map.of("talker", "fixture", "sender", "fixture", "createTime", "1", "content", "new handler"));
            check("加载链:settings:new handler".equals(plSourceCall(owner, "read", null)));
            Files.writeString(root.resolve("a.java"), "loadJava(\"repair.java\");");
            check(Boolean.TRUE.equals(plSourceCall(owner, "source", "a.java")) && "recovered".equals(plSourceCall(owner, "read", null)));
            check(updates.get() == 2); // Same callbacks do not republish on every include.
            normal.start("""
                    boolean hasPlPath = java.util.Arrays.asList(this.variables).contains("pluginDir");
                    boolean directoryBinding(value) { return hasPlPath; }
                    boolean source(String path) {
                        try { loadJava(path); return true; }
                        catch (Exception expected) { return false; }
                    }
                    """);
            awaitRunning(normal, List.of());
            check(Boolean.FALSE.equals(plSourceCall(normal, "directoryBinding", null)));
            check(Boolean.FALSE.equals(plSourceCall(normal, "source", "after.java"))
                    && !normal.canOpenPlSettings() && !normal.wantsStoredMessages());
        } finally {
            owner.close(); normal.close(); awaitOwnerExit(owner); awaitOwnerExit(normal);
            try (var paths = Files.walk(fixture)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("PASS PL loadJava: real BeanShell same namespace, nested/absolute in-owner paths, bounded source and cycles, refreshed callbacks, failed-read recovery and ordinary host isolation");
    }

    private static Object plSourceCall(PluginOwner owner, String callback, Object value) throws Exception {
        AtomicReference<Object> result = new AtomicReference<>();
        owner.execute(() -> result.set(owner.invoke(callback, value, true, 2000))).get(5L, TimeUnit.SECONDS);
        return result.get();
    }

    private static void checkPlLifecycle(FeatureContext context, Path directory, List<Throwable> errors) throws Exception {
        String legacy = """
                nice.usePlCompatibility();
                import com.nice.mm.runtime.plugin.HostScriptChecks;
                void wrong() { throw new AssertionError("obsolete callback"); }
                void onLoad() { wrong(); }
                void onUnload() { wrong(); }
                useOnLoad("wrong");
                useOnLoad("\u3000begin\u3000");
                useOnUnload("wrong");
                void begin() {
                    useCallback(" onUnload ", " finish ");
                    try { useOnLoad("onLoad"); throw new AssertionError("self alias"); }
                    catch (IllegalArgumentException expected) {}
                    try { useOnUnload("invalid name"); throw new AssertionError("invalid alias"); }
                    catch (IllegalArgumentException expected) {}
                    try { useOnUnload("x".repeat(65)); throw new AssertionError("alias length"); }
                    catch (IllegalArgumentException expected) {}
                    try { useCallback("otherEvent", "wrong"); throw new AssertionError("unwired callback"); }
                    catch (IllegalArgumentException expected) {}
                    HostScriptChecks.recordLifecycle("pl:load");
                }
                void finish() {
                    try { useOnUnload("wrong"); throw new AssertionError("closed generation registered again"); }
                    catch (java.util.concurrent.RejectedExecutionException expected) {}
                    HostScriptChecks.recordLifecycle("pl:unload");
                }
                void attemptOnUi(event) { useOnUnload("wrong"); }
                """;
        String nativeSource = """
                import com.nice.mm.runtime.plugin.HostScriptChecks;
                void useOnLoad(String ignored) { HostScriptChecks.recordLifecycle("native:own function"); }
                void onLoad() { useOnLoad("ignored"); HostScriptChecks.recordLifecycle("native:load"); }
                void onUnload() { HostScriptChecks.recordLifecycle("native:unload"); }
                """;
        int initialErrors = errors.size();
        for (int round = 0; round < 20; round++) {
            Application app = new Application();
            PluginOwner pl = new PluginOwner(context, app, "pl-callbacks", directory, (id, state) -> {});
            PluginOwner nativeOwner = new PluginOwner(context, app, "native-callbacks", directory, (id, state) -> {});
            try {
                boolean plStartsFirst = (round & 1) == 0;
                if (plStartsFirst) { pl.start(legacy); awaitRunning(pl, errors); }
                nativeOwner.start(nativeSource); awaitRunning(nativeOwner, errors);
                if (!plStartsFirst) { pl.start(legacy); awaitRunning(pl, errors); }
                if (plStartsFirst) check("pl:load".equals(LIFECYCLE.poll()));
                check("native:own function".equals(LIFECYCLE.poll()));
                check("native:load".equals(LIFECYCLE.poll()));
                if (!plStartsFirst) check("pl:load".equals(LIFECYCLE.poll()));
                try { pl.synchronous("attemptOnUi", null); throw new AssertionError("UI registration accepted"); }
                catch (PluginOwner.ScriptFailure expected) { /* rejected without overwriting unload */ }
                boolean plClosesFirst = (round & 2) == 0;
                PluginOwner first = plClosesFirst ? pl : nativeOwner;
                PluginOwner second = plClosesFirst ? nativeOwner : pl;
                first.close(); awaitOwnerExit(first);
                check(second.active() && second.state().equals("RUNNING"));
                second.close(); awaitOwnerExit(second);
                check((plClosesFirst ? "pl:unload" : "native:unload").equals(LIFECYCLE.poll()));
                check((plClosesFirst ? "native:unload" : "pl:unload").equals(LIFECYCLE.poll()));
                check(LIFECYCLE.isEmpty());
            } finally { pl.close(); nativeOwner.close(); awaitOwnerExit(pl); awaitOwnerExit(nativeOwner); }
        }
        check(errors.size() == initialErrors);
        PluginOwner broken = new PluginOwner(context, new Application(), "pl-callbacks", directory, (id, state) -> {});
        try {
            broken.start("""
                    nice.usePlCompatibility();
                    import com.nice.mm.runtime.plugin.HostScriptChecks;
                    useOnLoad("missingTarget");
                    useOnUnload("rollback");
                    void rollback() { HostScriptChecks.recordLifecycle("failed:unload"); }
                    """);
            awaitState(broken, "SCRIPT_FAILED", errors); awaitOwnerExit(broken);
            check(errors.size() == initialErrors + 1);
            check("failed:unload".equals(LIFECYCLE.poll()) && LIFECYCLE.isEmpty());
        } finally { broken.close(); awaitOwnerExit(broken); }
        PluginOwner reopened = new PluginOwner(context, new Application(), "pl-callbacks", directory, (id, state) -> {});
        try {
            reopened.start("""
                    nice.usePlCompatibility();
                    import com.nice.mm.runtime.plugin.HostScriptChecks;
                    useOnLoad("oldAlias");
                    void oldAlias() { throw new AssertionError("older declaration won"); }
                    void onLoad() { HostScriptChecks.recordLifecycle("explicit:load"); }
                    """);
            awaitRunning(reopened, errors);
        } finally { reopened.close(); awaitOwnerExit(reopened); }
        check("explicit:load".equals(LIFECYCLE.poll()) && LIFECYCLE.isEmpty());
        HostScript outside = new HostScript("standalone", HostScriptChecks.class.getClassLoader(), new Object(), () -> true);
        try { outside.definePlAlias("onLoad", "valid"); throw new AssertionError("unowned namespace write"); }
        catch (IllegalStateException expected) { /* only inside the owning interpreter's invocation */ }
        System.out.println("PASS PL lifecycle alias dispatch: late declarations, replacement, invalid/closed/UI rejection, rollback, and 20 bidirectional native/PL owner cycles");
    }

    private static void checkPlPreferences(FeatureContext feature, List<Throwable> errors) throws Throwable {
        String previousRoot = System.getProperty("nice.plugin.test.files");
        Path directory = Files.createTempDirectory("nice-pl-preferences-");
        System.setProperty("nice.plugin.test.files", directory.toString());
        Application application = new Application() {
            @Override public String getPackageName() { return "com.tencent.mm"; }
            @Override public PackageManager getPackageManager() {
                return new PackageManager() {
                    @Override public PackageInfo getPackageInfo(String name, int flags) throws NameNotFoundException {
                        check(name.equals("com.tencent.mm") && flags == 0);
                        PackageInfo info = new PackageInfo();
                        info.versionName = "8.0.78-test";
                        info.versionCode = 3180;
                        return info;
                    }
                };
            }
        };
        PluginOwner legacy = new PluginOwner(feature, application, "legacy-config", directory, (id, state) -> {});
        PluginOwner nativeOwner = new PluginOwner(feature, application, "native-config", directory, (id, state) -> {});
        Path settings = directory.resolve("files/nice-plugins/legacy-config/config.properties");
        try {
            Path scripts = Files.createDirectory(directory.resolve("scripts"));
            Path plugin = Files.createDirectory(scripts.resolve("legacy-config"));
            Files.writeString(plugin.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\nname=PL demo\nauthor=test\nversion=2.1\nupdateTime=2026-12-09 12:00:00\n");
            Files.writeString(plugin.resolve("main.java"), "nice.usePlCompatibility();\r\n" + """
                    void onLoad() {
                        if (!pluginId.equals("legacy-config") || !pluginName.equals("PL demo") || !pluginAuthor.equals("test") || !pluginVersion.equals("2.1")) throw new AssertionError("plugin metadata");
                        if (!pluginUpdateTime.equals("2026-12-09 12:00:00") || startedAt.length() != 19) throw new AssertionError("times");
                        if (!isMainProcess || isAppBrandProcess || !processName.equals("com.tencent.mm") || !pluginProcess.equals("main")) throw new AssertionError("process metadata");
                        if (!hostVerName.equals("8.0.78-test") || hostVerCode != 3180L) throw new AssertionError("host version");
                        toast("hello"); toast(null);
                        if (!getString(null, null).equals("")) throw new AssertionError("null default");
                        putString("  ", "ignore");
                        putString("name / 键", "stored");
                        putString("name", "pl");
                        putString("flagAlias", "YeS");
                        putString("invalid", "not a number");
                        putBoolean("flag", false);
                        putInt("integer", -27);
                        putFloat("decimal", 1.5f);
                        putLong("longer", 5000000000L);
                        values = new java.util.LinkedHashSet();
                        values.add(null); values.add(""); values.add("first"); values.add(7); values.add("7");
                        putStringSet("items", values);
                        if (!getString("name / 键", "").equals("stored")) throw new AssertionError("key");
                        if (!getBoolean("flagAlias", false) || getBoolean("flag", true)) throw new AssertionError("bool");
                        if (getInt("invalid", 8) != 8 || getInt("integer", 0) != -27) throw new AssertionError("int");
                        if (getFloat("decimal", 0f) != 1.5f || getFloat("invalid", 2f) != 2f) throw new AssertionError("float");
                        if (getLong("longer", 0L) != 5000000000L || getLong("invalid", 3L) != 3L) throw new AssertionError("long");
                        if (!getStringSet("items", null).toString().equals("[first, 7]")) throw new AssertionError("set");
                        if (!getStringSet("absent", values).toString().equals("[first, 7]")) throw new AssertionError("set default");
                    }
                    void putOnUi(e) { putString("ui", "wrong thread"); }
                    void oversized(e) { putString("name", e); }
                    void notice(e) { toast(e); }
                    void onUnload() {
                        try { putString("retired", "wrong generation"); } catch (Exception expected) {}
                    }
                    """);
            Handler.deferPosts = true;
            legacy.start(PluginCatalog.scan(scripts).get(0));
            nativeOwner.start("""
                    String getString(String key, String fallback) { return "native function"; }
                    void onLoad() {
                        if (!getString("anything", "").equals("native function")) throw new AssertionError("namespace");
                        nice.files().put("name", "nice");
                    }
                    """);
            awaitRunning(legacy, errors);
            awaitRunning(nativeOwner, errors);
            check(Handler.queuedPosts() == 2);
            Handler.drainPosts();
            check("[PL demo] hello".equals(Toast.shown.poll()) && "[PL demo] null".equals(Toast.shown.poll()));
            Path invalid = Files.createDirectory(scripts.resolve("bad-config"));
            Files.writeString(invalid.resolve("info.prop"), "runtime=host\napi=2\nupdateTime=" + "x".repeat(129));
            Files.writeString(invalid.resolve("main.java"), """
                    nice.usePlCompatibility();
                    putString("started", "invalid");
                    """);
            var entries = PluginCatalog.scan(scripts);
            check(entries.size() == 2 && entries.get(0).id().equals("bad-config"));
            var badOwner = new PluginOwner(feature, application, "bad-config", invalid, (id, state) -> {});
            try {
                badOwner.start(entries.get(0));
                awaitState(badOwner, "SCRIPT_FAILED", errors);
                check(!Files.exists(directory.resolve("files/nice-plugins/bad-config/config.properties")));
                check(legacy.active() && nativeOwner.active());
            } finally { badOwner.close(); awaitOwnerExit(badOwner); }
            try { legacy.synchronous("putOnUi", null); throw new AssertionError("PL file I/O on UI thread"); }
            catch (PluginOwner.ScriptFailure expected) { /* actual interpreter guards worker-only service */ }
            legacy.execute(() -> {
                try { legacy.invoke("oversized", "x".repeat(8193), true, 1000); throw new AssertionError("PL quota"); }
                catch (PluginOwner.ScriptFailure expected) { /* existing size bound */ }
                try { legacy.invoke("notice", "x".repeat(192), true, 1000); throw new AssertionError("Toast quota"); }
                catch (PluginOwner.ScriptFailure expected) { /* displayed length includes plugin name */ }
                legacy.invoke("notice", "x".repeat(190), true, 1000);
            }).get(8, TimeUnit.SECONDS);
            check(legacy.state().equals("RUNNING"));
            check(Handler.queuedPosts() == 1);
            legacy.close();
            check(!legacy.cleanupComplete());
            Handler.drainPosts();
            check(Toast.shown.isEmpty());
            awaitOwnerExit(legacy);
            check(nativeOwner.state().equals("RUNNING") && nativeOwner.active());
            Properties stored = new Properties();
            try (var reader = Files.newBufferedReader(settings)) { stored.load(reader); }
            check(stored.getProperty("name").equals("pl") && stored.getProperty("name / 键").equals("stored"));
            check(!stored.containsKey("retired") && !stored.containsKey("ui") && !stored.containsKey("  "));
            Properties nativeProperties = new Properties();
            try (var reader = Files.newBufferedReader(directory.resolve("files/nice-plugins/native-config/config.properties"))) {
                nativeProperties.load(reader);
            }
            check(nativeProperties.size() == 1 && nativeProperties.getProperty("name").equals("nice"));
            Files.writeString(plugin.resolve("info.prop"), "runtime=host\napi=2\nname=　\n");
            Files.writeString(plugin.resolve("main.java"), """
                    nice.usePlCompatibility();
                    void onLoad() {
                        if (!pluginName.equals(pluginId) || !getString("name", "").equals("pl"))
                            throw new AssertionError("blank name fallback or settings reopen");
                    }
                    """);
            var reopenedEntry = PluginCatalog.scan(scripts).stream().filter(entry -> entry.id().equals("legacy-config")).findFirst().orElseThrow();
            for (int round = 0; round < 20; round++) {
                PluginOwner reopened = new PluginOwner(feature, application, "legacy-config", directory, (id, state) -> {});
                try {
                    reopened.start(reopenedEntry);
                    awaitRunning(reopened, errors);
                    if (round == 0) {
                        nativeOwner.close();
                        awaitOwnerExit(nativeOwner);
                        check(reopened.state().equals("RUNNING") && reopened.active());
                    }
                } finally { reopened.close(); awaitOwnerExit(reopened); }
            }
            // The previous startup binds nice but does not recognize the first-line directive.
            bsh.Interpreter oldInterpreter = new bsh.Interpreter();
            java.util.concurrent.atomic.AtomicInteger sentinel = new java.util.concurrent.atomic.AtomicInteger();
            oldInterpreter.set("nice", new PluginApi(nativeOwner));
            oldInterpreter.set("sentinel", sentinel);
            try {
                oldInterpreter.eval("nice.usePlCompatibility();\nsentinel.incrementAndGet();");
                throw new AssertionError("old evaluator accepted compatibility directive");
            } catch (bsh.EvalError expected) { check(sentinel.get() == 0); }
            System.out.println("PASS PL catalog compatibility: loaded plugin metadata/timestamps and main-process version, owner-bound toast prefix/capacity/late cancellation (Android doubles)");
            System.out.println("PASS PL preference compatibility: 12 global signatures, native/legacy namespaces, private data, value cap, main/closed owner rejection and downgrade stop");
        } finally {
            legacy.close(); nativeOwner.close();
            Handler.drainPosts(); Handler.deferPosts = false; Toast.shown.clear();
            try { awaitOwnerExit(legacy); awaitOwnerExit(nativeOwner); }
            finally {
                if (previousRoot == null) System.clearProperty("nice.plugin.test.files");
                else System.setProperty("nice.plugin.test.files", previousRoot);
                try (var paths = Files.walk(directory)) {
                    for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
                }
            }
        }
    }

    static void awaitRunning(PluginOwner owner, List<Throwable> errors) throws InterruptedException {
        awaitState(owner, "RUNNING", errors);
    }

    private static void awaitState(PluginOwner owner, String expected, List<Throwable> errors) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (owner.state().equals("STARTING") && System.nanoTime() < deadline) Thread.sleep(2);
        if (!owner.state().equals(expected)) {
            AssertionError failure = new AssertionError(owner.id + " startup: " + owner.state() + ", expected " + expected);
            errors.forEach(failure::addSuppressed);
            throw failure;
        }
    }

    static void awaitOwnerExit(PluginOwner owner) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!owner.cleanupComplete() && System.nanoTime() < deadline) Thread.sleep(2);
        check(owner.cleanupComplete());
    }

    static void check(boolean value) {if(!value)throw new AssertionError();}
}