package com.nice.mm.runtime;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.scan.FakeScanCameraFeature;
import com.nice.mm.runtime.features.gameemoji.GameEmojiFeature;
import com.nice.mm.runtime.host.HostDomains;
import fixture.DensityHooks;
import java.lang.reflect.*;
import java.util.*;
/** Real managers and installers; native API, DEX backend and host objects are explicit doubles. */
public final class FakeScanCameraRuntimeChecks {
    private static int assertions;
    private static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }
    private static FeatureDefinition definition(String id) { return FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow(); }
    private static Method named(Class<?> owner, String name) { return Arrays.stream(owner.getDeclaredMethods()).filter(m -> m.getName().equals(name)).findFirst().orElseThrow(); }
    private static final Method ACTUAL = named(v74.v.class, "g");
    private static final Method LEGACY = named(fixture.ScanHosts.class, "legacy");
    private static final Method GAME = named(com.tencent.mm.feature.emoji.b0.class, "sj");
    private static String descriptor(Method m) {
        return m.getDeclaringClass().descriptorString() + "->" + m.getName() + "("
                + Arrays.stream(m.getParameterTypes()).map(Class::descriptorString).reduce("", String::concat) + ")" + m.getReturnType().descriptorString();
    }
    private static List<String> targets(int count) {
        var methods = new ArrayList<String>(List.of(descriptor(ACTUAL), descriptor(LEGACY)));
        for (int i=0; i<count-2; i++) methods.add(descriptor(named(fixture.ScanHosts.class, "q"+i)));
        return methods;
    }
    private static TreeMap<String,Object> values(boolean scan, boolean game) {
        var map = new TreeMap<String,Object>(ConfigSchema.standard().defaults());
        map.put(FakeScanCameraSettings.ENABLED.id(), scan); map.put(GameEmojiSettings.FIXED_RESULT.id(), game);
        map.put(GameEmojiSettings.DICE_RESULT.id(), 6); return map;
    }
    private static final class Env implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services; final FeatureRegistry registry; final List<String> found;
        int opened, closed, scans;
        Env(List<String> found, FeatureBudget budget) throws Exception {
            this.found = found; var source = definition(FakeScanCameraSettings.ID);
            var scan = new FeatureDefinition(source.category(),source.id(),source.title(),source.keywords(),source.route(),source.enabled(),
                    source.settings(),source.processes(),source.versions(),source.resourceLimit(),budget);
            services = new RuntimeServices(DensityHooks.api(), errors::add, List.of(scan, definition(GameEmojiSettings.ID)));
            Field field = RuntimeServices.class.getDeclaredField("capabilities"); field.setAccessible(true);
            var capabilities = (HostCapabilities) field.get(services);
            var identity = new HostIdentity("com.tencent.mm", "com.tencent.mm", 3180, 1, getClass().getClassLoader(),
                    List.of(new HostIdentity.Source("fixture.apk",1,1)));
            capabilities.register(HostDomains.DEX, () -> { opened++; return new DexLocator(identity, path -> new DexLocator.Backend() {
                public List<String> methods(DexQuery q) {
                    scans++;
                    if (q.id().equals("game_emoji.send")) { check(!q.exactAnchors() && !q.anyParameters(), "Legacy query contract preserved"); return List.of(descriptor(GAME)); }
                    check(q.exactAnchors() && q.anyParameters() && q.anchors().equals(List.of("MicroMsg.QBarStringHandler", "key_offline_scan_show_tips")), "Exact dual anchors");
                    return Env.this.found;
                }
                public void close() { closed++; }
            }, () -> { }, 128); });
            registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
            registry.register(scan, FakeScanCameraFeature::install);
            // Force the existing game's real DEX fallback; locator uses the unmodified fixture loader.
            var app = new android.app.Application() { @Override public ClassLoader getClassLoader() {
                return new ClassLoader(super.getClassLoader()) {
                    @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                        if (name.equals("com.tencent.mm.feature.emoji.b0")) throw new ClassNotFoundException();
                        return super.loadClass(name, resolve);
                    }
                };
            } };
            registry.register(definition(GameEmojiSettings.ID), context -> GameEmojiFeature.install(context, app));
        }
        Env(int count) throws Exception { this(targets(count), definition(FakeScanCameraSettings.ID).budget()); }
        void apply(boolean scan, boolean game) { registry.apply(values(scan, game),3180); }
        boolean enabled() { return registry.states().get(FakeScanCameraSettings.ID).equals("ENABLED"); }
        long used(String name) throws Exception {
            Field f = RuntimeServices.class.getDeclaredField(name); f.setAccessible(true);
            return ((ResourceBudget) f.get(services)).used(FakeScanCameraSettings.ID);
        }
        public void close() throws Exception { registry.close(); services.close(); check(DensityHooks.hooks.isEmpty(), "No residual native double hooks"); }
    }
    private static void behavior(Method target, Object source, Object scene, boolean patched) throws Throwable {
        Object[] args = new Object[target.getParameterCount()]; Arrays.fill(args, new Object());
        int index = args.length == 16 ? 3 : 2; args[index] = source; args[index+1] = scene; Object[] original = args.clone();
        int calls = DensityHooks.nativeCalls; Object marker = new Object();
        Object result = DensityHooks.invoke(DensityHooks.hooks.get(target),target,null,args,actual -> {
            check(Objects.equals(actual[index], patched ? 0 : source) && Objects.equals(actual[index+1],patched ? 4 : scene), "Only source scene mapping");
            for (int i=0; i<actual.length; i++) if (i != index && i != index+1) check(actual[i] == original[i], "Unrelated argument identity preserved");
            return marker;
        });
        check(result==marker && DensityHooks.nativeCalls == calls+1, "Host proceeds exactly once/result identity");
    }
    private static void business() throws Throwable {
        var found = targets(2);
        for (String name : List.of("arity","first","second","returns")) found.add(descriptor(named(fixture.ScanHosts.class,name)));
        try (Env env = new Env(found,definition(FakeScanCameraSettings.ID).budget())) {
            env.apply(true,false); check(env.enabled() && DensityHooks.hooks.size()==2, "All valid 15/16 targets and Activity subtype");
            check(env.used("handles")==3 && env.used("ownedHandles")==1 && env.used("capabilityLeases")==1, "Two hooks plus one owned DEX lease");
            for (Method method : List.of(ACTUAL,LEGACY)) {
                behavior(method,1,34,true); behavior(method,4,37,true);
                behavior(method,1L,34.9d,true); behavior(method,(byte)4,(short)37,true);
                for (Object[] pair : new Object[][]{{0,4},{1,37},{4,34},{2,34},{null,34},{1,null},{"1",34},{1,"34"}})
                    behavior(method,pair[0],pair[1],false);
            }
            int installs = DensityHooks.install; var config = values(true,false); config.put(ConfigSchema.LOGGING_ENABLED.id(),true);
            env.registry.apply(config,3180); check(DensityHooks.install==installs, "Unrelated config does not reinstall scan");
            DensityHooks.failTarget=ACTUAL; int calls=DensityHooks.nativeCalls;
            try { behavior(ACTUAL,1,34,true); throw new AssertionError("Swallowed host failure"); }
            catch (RuntimeException expected) { check(expected==DensityHooks.HOST_FAILURE && DensityHooks.nativeCalls==calls+1,"Host error identity/once-only propagation"); }
            finally { DensityHooks.failTarget=null; }
            var late=DensityHooks.hooks.get(ACTUAL); env.apply(false,false);
            Object[] old=new Object[16]; old[3]=1;old[4]=34;
            DensityHooks.invoke(late,ACTUAL,null,old,a->{check(a[3].equals(1)&&a[4].equals(34),"Closed-generation callback cannot mutate");return null;});
            check(env.used("handles")==0 && env.used("capabilityLeases")==0 && env.errors.isEmpty(),"Disable releases resources");
        }
    }
    private static void boundaryAndFailures() throws Exception {
        try (Env env=new Env(16)) { env.apply(true,false); check(env.enabled()&&env.used("handles")==17&&DensityHooks.hooks.size()==16,"Exact 16 target/17 handle boundary"); env.apply(false,false); check(env.used("handles")==0,"Boundary closes"); }
        for(int position=1;position<=16;position++) {
            DensityHooks.install=0;DensityHooks.failAt=position;
            try(Env env=new Env(16)) {
                env.apply(true,false);check(!env.enabled()&&DensityHooks.hooks.isEmpty()&&env.used("handles")==0&&env.used("capabilityLeases")==0,"Partial install rollback at "+position);
                DensityHooks.failAt=0;env.apply(true,false);check(env.enabled(),"Clean generation retries installation");
            } finally {DensityHooks.failAt=0;}
        }
        for(FeatureBudget budget:List.of(new FeatureBudget(1,3,1,0,0,0,0,1,0,0),new FeatureBudget(2,2,1,0,0,0,0,1,0,0),
                new FeatureBudget(2,3,0,0,0,0,0,1,0,0),new FeatureBudget(2,3,1,0,0,0,0,0,0,0))) {
            try(Env env=new Env(targets(2),budget)) { env.apply(true,false);check(!env.enabled()&&DensityHooks.hooks.isEmpty()&&env.used("handles")==0&&env.used("capabilityLeases")==0,"Independent target/handle/owned/lease refusal returns unaccepted resources"); }
        }
        try(Env env=new Env(List.of(descriptor(named(fixture.ScanHosts.class,"arity"))),definition(FakeScanCameraSettings.ID).budget())) {
            env.apply(true,false);check(!env.enabled()&&!env.errors.isEmpty()&&env.used("handles")==0,"No supported signature fails and releases lease");
        }
        try(Env env=new Env(2)) {
            env.apply(true,false);DensityHooks.failUnhook=true;env.apply(false,false);
            check(!env.enabled()&&env.used("handles")==2,"Failed unhooks remain charged");
            int installs=DensityHooks.install;env.apply(true,false);check(DensityHooks.install==installs,"Cleanup debt blocks a new generation");
            DensityHooks.failUnhook=false;env.apply(false,false);check(env.used("handles")==0&&DensityHooks.hooks.isEmpty(),"Cleanup retry releases debt");
            env.apply(true,false);check(env.enabled(),"Clean re-enable succeeds");
        }finally{DensityHooks.failUnhook=false;}
    }
    private static void gameBehavior() throws Throwable {
        var emoji=new com.tencent.mm.storage.emotion.EmojiInfo();Object[] args={"fixture",emoji,null,null,null,0};
        DensityHooks.invoke(DensityHooks.hooks.get(GAME),GAME,new com.tencent.mm.feature.emoji.b0(),args,a->{
            check(emoji.field_md5.equals(GameEmojiResults.result(2,6).md5()),"Existing game business still applies selected dice result");return null;});
    }
    private static void coexistence() throws Throwable {
        for(boolean gameFirst:new boolean[]{false,true})for(boolean closeGameFirst:new boolean[]{false,true}) {
            try(Env env=new Env(2)) {
                for(int cycle=0;cycle<20;cycle++) {
                    env.apply(!gameFirst,gameFirst);env.apply(true,true);
                    check(env.enabled()&&DensityHooks.hooks.size()==3,"Both enable orders with real game installer/fallback");
                    gameBehavior();behavior(ACTUAL,1,34,true);
                    env.apply(closeGameFirst,!closeGameFirst);
                    if(closeGameFirst) {check(env.enabled(),"Closing game preserves scan");behavior(ACTUAL,4,37,true);}
                    else {check(DensityHooks.hooks.containsKey(GAME)&&env.used("handles")==0,"Closing scan preserves game's physical hook/DEX lease");gameBehavior();}
                    env.apply(false,false);check(DensityHooks.hooks.isEmpty()&&env.used("handles")==0,"Both close orders release their own resources");
                }
                check(env.errors.isEmpty()&&env.scans==env.closed,"Shared DEX backend always closed");
            }
        }
    }
    public static void main(String[] args) throws Throwable {
        business();boundaryAndFailures();coexistence();
        System.out.println("PASS scan production rules/real 3180 and 15-argument contracts/filtering/Number handling/once-only and exception propagation; "
                +"16 target boundary/16 install failures/four capacity refusals/cleanup debt/late callbacks/80 coexistence cycles; assertions="+assertions);
    }
}
