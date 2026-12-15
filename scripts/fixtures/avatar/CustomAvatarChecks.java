package com.nice.mm.runtime;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.CustomFriendAvatarSettings;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.features.avatar.CustomAvatarFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.runtime.host.avatar.AvatarImageOwner;
import com.nice.mm.runtime.host.avatar.AvatarSurface;
import com.nice.mm.runtime.host.avatar.AvatarSurfaceClassifier;
import com.nice.mm.runtime.host.avatar.AvatarSurfaceKt;
import com.nice.mm.runtime.host.avatar.AvatarWeakMap;
import io.github.libxposed.api.XposedInterface;
import java.io.File;
import java.lang.ref.Reference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Real production installer, registry, budget and image ownership. Platform/native ABI are explicit doubles. */
public final class CustomAvatarChecks {
    static final Application APP = new Application();
    static final HostProfile PROFILE = HostProfile.valueOf(System.getProperty("nice.avatar.profile", "V8078_3180"));
    static final boolean MODERN = PROFILE == HostProfile.V8080_3220;
    static final FeatureEnvironment ENV = HostCapabilityManifest.environment(PROFILE);
    static final Class<? extends Drawable> WORKER = MODERN ? at1.e.class : ds1.e.class;
    static final String ID = CustomFriendAvatarSettings.ID;
    static final String REFERENCE = "nice-media:" + "a".repeat(64) + ".png";
    static final Map<Executable, XposedInterface.Hooker> HOOKS = new ConcurrentHashMap<>();
    static int attempts, failAt = -1;
    static Executable failUnhook;
    static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    static Object field(Object object, String name) throws Exception {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try { Field f = type.getDeclaredField(name); f.setAccessible(true); return f.get(object); }
            catch (NoSuchFieldException absent) { }
        }
        throw new NoSuchFieldException(name);
    }
    static long budget(RuntimeServices services, String name) throws Exception {
        return ((ResourceBudget) field(services, name)).used();
    }
    static XposedInterface api() {
        return (XposedInterface) Proxy.newProxyInstance(CustomAvatarChecks.class.getClassLoader(),
            new Class<?>[]{XposedInterface.class}, (proxy, operation, args) -> {
                if (!operation.getName().equals("hook")) throw new AssertionError(operation);
                Executable target = (Executable) args[0];
                return Proxy.newProxyInstance(CustomAvatarChecks.class.getClassLoader(),
                    new Class<?>[]{XposedInterface.HookBuilder.class}, (builder, method, values) -> {
                        if (!method.getName().equals("intercept")) return builder;
                        if (++attempts == failAt) throw new IllegalStateException("fixture install failure " + attempts);
                        check(HOOKS.putIfAbsent(target, (XposedInterface.Hooker) values[0]) == null, "no duplicate physical target");
                        return Proxy.newProxyInstance(CustomAvatarChecks.class.getClassLoader(),
                            new Class<?>[]{XposedInterface.HookHandle.class}, (handle, event, unused) -> {
                                if (event.getName().equals("unhook")) {
                                    if (target.equals(failUnhook)) throw new IllegalStateException("fixture unhook refusal");
                                    HOOKS.remove(target);
                                }
                                return event.getName().equals("getExecutable") ? target : null;
                            });
                    });
            });
    }
    static Method legacy() throws Exception { return com.tencent.mm.pluginsdk.ui.u.class.getMethod("b", ImageView.class, String.class, float.class, boolean.class); }
    static Constructor<? extends Drawable> constructor() throws Exception { return WORKER.getConstructor(com.tencent.mm.sdk.coroutines.LifecycleScope.class, String.class, float.class, boolean.class, String.class, int.class, MODERN ? kotlin.jvm.internal.j.class : kotlin.jvm.internal.i.class); }
    static Method rebind() throws Exception { return WORKER.getMethod("c", WORKER, com.tencent.mm.sdk.coroutines.LifecycleScope.class, String.class, float.class, boolean.class, String.class, int.class, Object.class); }
    static Method draw() throws Exception { return WORKER.getMethod("draw", Canvas.class); }
    interface Body { Object run(Object[] args) throws Throwable; }
    static Object invoke(Executable target, Object receiver, Object[] args, boolean main, int expectedCalls, Body body) throws Throwable {
        XposedInterface.Hooker hook = HOOKS.get(target);
        AtomicInteger calls = new AtomicInteger(); Object[] result = {null}; Throwable[] failure = {null};
        XposedInterface.Chain chain = (XposedInterface.Chain) Proxy.newProxyInstance(CustomAvatarChecks.class.getClassLoader(),
            new Class<?>[]{XposedInterface.Chain.class}, (proxy, method, values) -> switch (method.getName()) {
                case "getThisObject" -> receiver;
                case "getArgs" -> Arrays.asList(args);
                case "proceed", "proceedWith" -> {
                    check(calls.incrementAndGet() <= 1, "native invoked at most once");
                    Object[] actual = args;
                    if (values != null) for (Object v : values) if (v instanceof Object[] array) actual = array;
                    yield body.run(actual);
                }
                default -> throw new AssertionError(method);
            });
        Runnable action = () -> { try { result[0] = hook == null ? body.run(args) : hook.intercept(chain); if (hook == null) calls.incrementAndGet(); } catch (Throwable t) { failure[0] = t; } };
        if (main) Looper.onMain(action); else action.run();
        check(calls.get() == expectedCalls, "native count " + target + ": " + calls + " expected " + expectedCalls);
        if (failure[0] != null) throw failure[0];
        return result[0];
    }
    static Object owned(FeatureContext context, Class<?> target) throws Exception {
        Object scope = field(field(context, "session"), "resources");
        for (Object resource : (Collection<?>) field(scope, "resources")) {
            if (target.isInstance(resource)) return resource;
            for (Field f : resource.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true); Object value = f.get(resource);
                if (target.isInstance(value)) return value;
            }
        }
        throw new AssertionError("real owned resource missing " + target);
    }
    static final class Run implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final Map<String,Object> values = new HashMap<>(schema.defaults());
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        final List<AvatarImageOwner> images = new ArrayList<>();
        FeatureContext feature;
        Run() throws Exception {
            new File(System.getProperty("nice.install.files")).mkdirs();
            ((HostCapabilities) field(services, "capabilities")).register(HostDomains.DIRECTORY, HostDirectory::new);
            values.put(CustomFriendAvatarSettings.ENTRIES.id(), CustomFriendAvatarSettings.encode(Map.of("friend", REFERENCE, "room@chatroom", REFERENCE)));
            registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals(ID)).findFirst().orElseThrow(), context -> {
                feature = context; CustomAvatarFeature.install(context, APP);
                images.add((AvatarImageOwner) owned(context, AvatarImageOwner.class));
            });
        }
        void enable(boolean value) throws Exception { values.put(CustomFriendAvatarSettings.ENABLED.id(), value); flush(); }
        void flush() throws Exception { for (int i=0;i<3;i++) { registry.apply(values,ENV); settle(); } }
        void settle() throws Exception {
            for (int pass=0;pass<10;pass++) {
                TaskOwner owner = feature == null ? null : (TaskOwner) field(feature, "tasks");
                if (owner != null) {
                    Future<?>[] snapshot;
                    synchronized(owner) { snapshot = ((Set<?>)field(owner,"tasks")).toArray(new Future<?>[0]); }
                    for(Future<?> pending:snapshot) try { pending.get(10,TimeUnit.SECONDS); } catch(CancellationException expected) { }
                    // Future completion precedes TaskOwner's finally/charge release by design.
                    // Wait for that actual exit instead of spending ten CPU-speed retry passes.
                    awaitWorkerExit(this);
                }
                Handler.drain();
                if ((owner == null || owner.size()==0) && Handler.pending()==0) return;
            }
            throw new AssertionError("owned work did not settle");
        }
        void healthy() { if (!errors.isEmpty()) errors.forEach(Throwable::printStackTrace); check(errors.isEmpty(), "no unexpected production error"); check("ENABLED".equals(registry.states().get(ID)), "independent runtime enabled"); }
        void healthyDisabled() { if (!errors.isEmpty()) errors.forEach(Throwable::printStackTrace); check(errors.isEmpty(), "observer coexistence has no production error"); }
        AvatarImageOwner image() { return images.get(images.size()-1); }
        void releaseFixtureAliases() throws Exception {
            // Deterministic reachability boundary, NOT real Android Bitmap/render-cache GC evidence.
            for(AvatarImageOwner image:images) for(Object ref:(Collection<?>)field(image,"outstanding")) ((Reference<?>)ref).clear();
        }
        @Override public void close() throws Exception {
            failAt=-1; failUnhook=null; BitmapFactory.entered=null; if(BitmapFactory.release!=null)BitmapFactory.release.countDown(); BitmapFactory.release=null;
            Canvas.entered=null;if(Canvas.release!=null)Canvas.release.countDown();Canvas.release=null;
            values.put(CustomFriendAvatarSettings.ENABLED.id(),false);flush();releaseFixtureAliases();flush();registry.close();Handler.drain();registry.close();services.close();
            check(HOOKS.isEmpty(),"no physical Hook residue");check(budget(services,"handles")==0,"no handle reservation residue");check(budget(services,"cacheBytes")==0,"deferred image/state charge released after modeled alias exit");check(Handler.pending()==0,"no UI callback residue");
            check(budget(services,"capabilityLeases")==0 && budget(services,"ownedHandles")==0,"directory and all owned handles released");
        }
    }
    static ImageView image() { ImageView v=new ImageView(APP);v.nativeImage=new Drawable();v.setImageDrawable(v.nativeImage);return v; }
    static void bind(Run run,ImageView view,String id,float radius,Body body) throws Throwable { invoke(legacy(),null,new Object[]{view,id,radius,false},true,1,body); }
    static Drawable worker(Run run,String id,float radius,int mask,com.tencent.mm.sdk.coroutines.LifecycleScope scope) throws Throwable {
        Drawable target=constructor().newInstance(scope,id,radius,false,null,mask,null);
        invoke(constructor(),target,new Object[]{scope,id,radius,false,null,mask,null},true,1,a->null);return target;
    }
    static void basics() throws Throwable {
        try(Run run=new Run()) {
            run.flush();check(HOOKS.isEmpty(),"default off installs nothing");run.enable(true);run.healthy();check(HOOKS.size()==12,"11 modifications plus dismissal observer");
            ImageView view=image();int reads=android.content.ContentResolver.opens;
            bind(run,view,"friend",.1f,a->null);check(view.getDrawable()!=view.nativeImage,"legacy applies configured image");
            for(int cycle=0;cycle<20;cycle++)bind(run,view,"friend",.1f,a->{check(view.getDrawable()==view.nativeImage,"restore before native rebind");return null;});
            check(android.content.ContentResolver.opens==reads,"warm legacy performs no UI I/O");
            bind(run,view,"stranger",.1f,a->null);check(view.getDrawable()==view.nativeImage,"unmatched native passthrough restores prior binding");
            IllegalArgumentException nativeError=new IllegalArgumentException("host failure identity");
            try{bind(run,view,"friend",.1f,a->{throw nativeError;});throw new AssertionError("native failure swallowed");}catch(IllegalArgumentException actual){check(actual==nativeError,"same native exception escapes");}
            check(view.getDrawable()==view.nativeImage,"no custom image after native exception");
            bind(run,view,"friend",.1f,a->null);Drawable newer=new Drawable();view.setImageDrawable(newer);run.enable(false);check(view.getDrawable()==newer,"native later image not overwritten on close");
        }
        try(Run run=new Run()){run.values.put(CustomFriendAvatarSettings.OTHER_UI.id(),false);run.enable(true);ImageView v=image();bind(run,v,"friend",.1f,a->null);check(v.getDrawable()==v.nativeImage,"source surface off is native passthrough");run.healthy();}
        System.out.println("PASS actual legacy installation/default-off/surface-off/unmatched/native-once/exception/rebind/comparison-close and no UI attachment I/O");
    }
    public static class ChattingScope extends com.tencent.mm.sdk.coroutines.LifecycleScope {}
    public static class ContactProfileScope extends com.tencent.mm.sdk.coroutines.LifecycleScope {}
    static void workers() throws Throwable {
        check(AvatarSurfaceKt.avatarRadius(.9f,0)==.5f,"radius upper bound");check(AvatarSurfaceKt.avatarRadius(-1f,0)==.1f,"nonpositive radius native fallback");check(AvatarSurfaceKt.avatarRadius(.4f,4)==.1f,"mask bit4 native default");
        AvatarSurfaceClassifier classifier=new AvatarSurfaceClassifier();check(classifier.forObject(new ChattingScope())==AvatarSurface.CHAT,"source chatting classification");check(classifier.forObject(new ContactProfileScope())==AvatarSurface.CONTACTS,"contact precedes profile as source");
        try(Run run=new Run()) {
            run.enable(true);Drawable d=worker(run,"friend",.4f,4,new ChattingScope());Canvas c=new Canvas();invoke(draw(),d,new Object[]{c},true,0,a->null);check(c.bitmapDraws==1,"worker mask default prewarmed output");
            IllegalStateException failure = new IllegalStateException("host rebind");
            try {
                invoke(rebind(),null,new Object[]{d,new ChattingScope(),"room@chatroom",.1f,false,null,0,null},true,1,a->{throw failure;});
                throw new AssertionError("worker failure swallowed");
            } catch (IllegalStateException expected) {check(expected == failure, "worker exception identity");}
            invoke(draw(),d,new Object[]{new Canvas()},true,1,a->null);
            invoke(rebind(),null,new Object[]{d,new ChattingScope(),"stranger",.2f,false,null,0,null},true,1,a->null);
            invoke(draw(),d,new Object[]{new Canvas()},true,1,a->null);
            invoke(rebind(),null,new Object[]{d,new ChattingScope(),"room@chatroom",.3f,false,null,0,null},true,1,a->null);
            invoke(draw(),d,new Object[]{new Canvas()},true,1,a->null);run.settle();Canvas rounded=new Canvas();invoke(draw(),d,new Object[]{rounded},true,0,a->null);check(rounded.bitmapDraws==1,"worker rebind args2 username/radius3/mask6");
            check(Canvas.radii.stream().anyMatch(r->Math.abs(r-1.2f)<.0001f),"round renderer uses min dimension times source factor");
            Canvas.fail=true;try{invoke(draw(),d,new Object[]{new Canvas()},true,1,a->null);}finally{Canvas.fail=false;}check(!run.errors.isEmpty(),"custom draw failure reports and preserves native fallback once");
        }
        System.out.println("PASS actual worker constructor/default mask/static rebind/draw-only substitution/source radius and scoped draw-error fallback");
    }
    static void nativeRadiusRestoration() throws Throwable {
        for(float radius:new float[]{0f,-.25f,.9f})try(Run run=new Run()) {
            run.enable(true);ImageView view=image();bind(run,view,"friend",radius,a->null);run.settle();
            check(view.getDrawable()!=view.nativeImage,"custom image applied before weak baseline loss");
            Object runtime=owned(run.feature,Class.forName("com.nice.mm.runtime.host.avatar.CustomAvatarRuntime"));
            Object state=((Map<?,?>)field(runtime,"views")).get(view);
            ((Reference<?>)field(state,"original")).clear(); // Deterministic weak-baseline loss, not a GC claim.
            run.enable(false);
            check(Float.compare(com.tencent.mm.pluginsdk.ui.u.restoredRadius,radius)==0,"native loader receives raw radius, not custom render clamp");
            check("friend".equals(com.tencent.mm.pluginsdk.ui.u.restoredId)&&!com.tencent.mm.pluginsdk.ui.u.restoredForce,"native restore identity and flag preserved");
            check(view.getDrawable()==view.nativeImage,"weak baseline fallback restores host image");
        }
        System.out.println("PASS weak-baseline native reload preserves zero/negative/above-clamp original radius instead of custom rounding factor");
    }
    static void failures() throws Throwable {
        for(int at=1;at<=12;at++)try(Run run=new Run()) {
            attempts=0;failAt=at;run.values.put(CustomFriendAvatarSettings.ENABLED.id(),true);run.registry.apply(run.values,ENV);run.settle();failAt=-1;check(!run.errors.isEmpty()&&HOOKS.isEmpty(),"every partial install position rolls back "+at);
            run.enable(false);run.errors.clear();run.enable(true);run.healthy();
        }
        try(Run run=new Run()) {
            run.enable(true);ImageView v=image();bind(run,v,"friend",.1f,a->null);v.failRestore=true;run.enable(false);
            check(!run.errors.isEmpty(),"failed restoration reported even after owner became inactive");
            check(budget(run.services,"cacheBytes")>=4L*1024*1024,"restore failure retains real state charge");v.failRestore=false;run.flush();check(v.getDrawable()==v.nativeImage,"explicit control retries restoration");
        }
        try(Run run=new Run()) {
            run.enable(true);ImageView v=image();v.failAfterWrite=true;bind(run,v,"friend",.1f,a->null);
            check(!run.errors.isEmpty(),"post-write image setter error diagnosed");run.enable(false);
            check(v.getDrawable()==v.nativeImage,"post-write setter failure still restores actual native image");
        }
        try(Run run=new Run()) {
            run.enable(true);failUnhook=draw();run.enable(false);check(HOOKS.containsKey(draw()),"failed native unhook keeps actual target");failUnhook=null;run.flush();check(HOOKS.isEmpty(),"native unhook cleanup retry");
        }
        AvatarWeakMap<Object,Object> bounded=new AvatarWeakMap<>(1024);List<Object> strong=new ArrayList<>();for(int i=0;i<1024;i++){Object key=new Object();strong.add(key);bounded.put(key,i);}try{bounded.put(new Object(),1);throw new AssertionError("1025th obligation accepted");}catch(RejectedExecutionException expected){}check(bounded.size()==1024,"state refusal never evicts live restoration obligations");
        System.out.println("PASS twelve real installation-failure rollbacks, failed view/native cleanup charge and retry, exact1024/1025 non-eviction state capacity");
    }
    static void weightedRefusal() throws Throwable {
        try(Run run=new Run()) {
            FeatureRegistry extra=new FeatureRegistry(run.schema,run.services,"com.tencent.mm",run.errors::add);
            extra.register(FeatureDefinitions.all().stream().filter(d->d.id().equals(ID)).findFirst().orElseThrow(),context->{
                long declared = FeatureDefinitions.all().stream().filter(d->d.id().equals(ID)).findFirst().orElseThrow().budget().cacheBytes();
                context.<String,Object>cache().put("occupied",new Object(),declared);
                CustomAvatarFeature.install(context,APP);
            });
            run.values.put(CustomFriendAvatarSettings.ENABLED.id(),true);int reads=android.content.ContentResolver.opens;
            extra.apply(run.values,ENV);Handler.drain();check(!run.errors.isEmpty(),"actual declared weighted capacity refuses image envelope");check(android.content.ContentResolver.opens==reads,"capacity rejection before decode");extra.close();Handler.drain();extra.close();check(HOOKS.isEmpty()&&budget(run.services,"cacheBytes")==0,"unaccepted resources returned on reservation refusal");
        }
        System.out.println("PASS actual FeatureContext weighted admission refuses before I/O, leaves no accepted or unaccepted resource debt");
        BitmapFactory.size=1024;
        try (Run run=new Run()) {
            run.values.put(CustomFriendAvatarSettings.DESKTOP_SHORTCUT.id(), false);
            run.enable(true);run.healthy();
            // 4 MiB source plus seven still-reachable 4 MiB variants exactly fill the live envelope.
            List<Bitmap> published=new ArrayList<>();
            for(int n=10;n<=16;n++) {
                run.image().bitmap(REFERENCE,n/100f,0,0);run.settle();
                published.add(Objects.requireNonNull(run.image().bitmap(REFERENCE,n/100f,0,0)));
            }
            ImageView view=image(); bind(run,view,"friend",.35f,a->null);run.settle();
            check(view.getDrawable()==view.nativeImage && run.errors.size()==1 && run.errors.get(0) instanceof RejectedExecutionException,
                "over-capacity bind falls back once without recursive UI refresh");
            check(Handler.pending()==0 && published.stream().noneMatch(Bitmap::isRecycled),"no UI debt or live image eviction on refusal");
        } finally { BitmapFactory.size=4; }
        System.out.println("PASS custom 32MiB live capacity, published images preserved, no retry loop after refused bind");
    }
    static void cyclesAndObservers() throws Throwable {
        for(boolean observersFirst:new boolean[]{false,true})for(boolean avatarClosesFirst:new boolean[]{false,true})try(Run run=new Run()) {
            AtomicInteger monet=new AtomicInteger(),immersive=new AtomicInteger();Method setter=ImageView.class.getMethod("setImageDrawable",Drawable.class);
            AutoCloseable one=null,two=null;
            if(observersFirst){one=run.services.after(setter,"monet_color",call->monet.incrementAndGet());two=run.services.after(setter,"four_page_immersive",call->immersive.incrementAndGet());}
            run.enable(true);
            if(!observersFirst){one=run.services.after(setter,"monet_color",call->monet.incrementAndGet());two=run.services.after(setter,"four_page_immersive",call->immersive.incrementAndGet());}
            ImageView.setterObserver=(view,d)->{try{invoke(setter,view,new Object[]{d},true,1,a->null);}catch(Throwable error){throw new AssertionError(error);}};
            for(int cycle=0;cycle<20;cycle++) {
                ImageView view=image();bind(run,view,"friend",.1f,a->null);check(monet.get()>0&&monet.get()==immersive.get(),"shared successful ImageView observers coexist");
                if(cycle<19){run.enable(false);check(HOOKS.size()==1,"other observer owners survive avatar close");run.releaseFixtureAliases();run.flush();run.enable(true);}
            }
            if(avatarClosesFirst){run.enable(false);check(HOOKS.size()==1,"observer survives avatar close");one.close();two.close();}
            else {one.close();two.close();check(HOOKS.size()==12,"avatar survives observer close");ImageView.setterObserver=null;run.enable(false);}
            ImageView.setterObserver=null;run.healthyDisabled();
        }
        System.out.println("PASS real shared-success dispatch with Monet/immersive owner IDs, both installation/close orders and80 avatar enable/disable cycles; NOT full Monet/immersive visual acceptance");
    }
    static void notificationsAndDesktop() throws Throwable {
        try(Run run=new Run()) {
            run.enable(true);Notification original=new Notification();original.largeIcon=new Bitmap(2,2,0);original.extras.putString("sentinel","preserved");
            com.tencent.mm.booter.notification.NotificationItem item=new com.tencent.mm.booter.notification.NotificationItem();item.h="friend";item.f=original;
            Method notify=NotificationManager.class.getMethod("notify",int.class,Notification.class);
            NotificationManager.delivered.clear();NotificationManager manager=new NotificationManager();
            invoke(item.getClass().getMethod("a",android.content.Context.class),item,new Object[]{APP},false,1,a->{
                invoke(notify,manager,new Object[]{9,original},false,1,b->{Notification actual=(Notification)b[1];check(actual!=original&&actual.largeIcon!=original.largeIcon,"native notice clone has custom icon");check("native".equals(actual.fixtureContent)&&"preserved".equals(actual.extras.getString("sentinel")),"notification content and extras unchanged");return null;});return null;
            });
            check(NotificationManager.delivered.isEmpty(),"warm path does not bypass native chain by reflection");
            IllegalStateException nativeFailure=new IllegalStateException("notify host failure identity");
            try{invoke(notify,manager,new Object[]{9,original},false,1,a->{throw nativeFailure;});throw new AssertionError("warm host notify exception swallowed");}catch(IllegalStateException actual){check(actual==nativeFailure,"warm native notify exception propagated unchanged");}
            check(original.largeIcon.getWidth()==2,"borrowed notification not mutated");
            Object payload=MODERN ? new wm.a() : new tm.a();
            Method builder=com.tencent.mm.booter.notification.e0.class.getMethod("b",payload.getClass());
            check(SharedAvatarTargets.accepts(builder,ID) && !SharedAvatarTargets.accepts(builder,"round_avatar"),"exact avatar builder owner");
            check(SharedAvatarTargets.accepts(builder,"custom_notification") && !SharedAvatarTargets.accepts(builder,"auto_cache"),"exact notification builder sharing, no unrelated owner");
            Notification built = new Notification();
            for(String who : new String[]{"friend", "stranger", null}) {
                payload.getClass().getField("o").set(payload, who);
                invoke(builder,new com.tencent.mm.booter.notification.e0(),new Object[]{payload},false,1,a->built);
                invoke(notify,manager,new Object[]{9,built},false,1,a->{check((a[1]!=built)=="friend".equals(who),"builder-only notice identity and revocation");return null;});
            }
            invoke(notify,new NotificationManager(),new Object[]{9,new Notification()},false,1,a->{check(((Notification)a[1]).largeIcon==null,"unmatched notice native passthrough");return null;});
            Method marker=item.getClass().getMethod("a",android.content.Context.class);
            for(String unknown:new String[]{"stranger",null}) {
                item.h=unknown;
                invoke(marker,item,new Object[]{APP},false,1,a->null);
                invoke(notify,manager,new Object[]{9,original},false,1,a->{check(a[1]==original,"reused notice cannot retain preceding contact identity");return null;});
            }
            item.h="friend";invoke(marker,item,new Object[]{APP},false,1,a->null);
            Method tagged=NotificationManager.class.getMethod("notify",String.class,int.class,Notification.class);
            invoke(tagged,manager,new Object[]{"native-tag",9,original},false,1,a->{check(a[2]!=original&&"native-tag".equals(a[0]),"tagged notify replaces only cloned large icon");return null;});
            Intent intent=new Intent().putExtra(Intent.EXTRA_SHORTCUT_ICON,new Bitmap(48,48,0));
            Method shortcut=(MODERN ? xv1.c.class : su1.c.class).getMethod("f",android.content.Context.class,String.class,boolean.class,String.class);
            invoke(shortcut,null,new Object[]{APP,"friend",false,""},true,1,a->intent);check(((Bitmap)intent.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON)).getWidth()==48,"disabled shortcut mode native passthrough");
            Bitmap previous=(Bitmap)intent.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON);
            invoke(shortcut,null,new Object[]{APP,"friend",true,""},true,1,a->intent);
            Bitmap replacement=(Bitmap)intent.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON);check(replacement!=previous&&replacement.getWidth()==48&&replacement.getHeight()==48,"warm desktop native-size tile replaced without UI I/O");
            run.healthy();
        }
        BitmapFactory.size=48;
        try(Run run=new Run()){
            run.enable(true);Bitmap desktop=run.image().bitmap(REFERENCE,.1f,48,48);
            Object original=((Map<?,?>)field(run.image(),"originals")).get(REFERENCE);
            check(desktop!=null&&desktop!=field(original,"bitmap"),"same-size desktop copy never aliases unpublished source LRU bitmap");
            run.enable(false);check(!desktop.isRecycled(),"published desktop survives source-cache cleanup");
        }finally{BitmapFactory.size=4;}
        System.out.println("PASS actual native item/payload notification identity and clone-icon transport, borrowed content retention, unmatched notice and desktop false-flag passthrough; OS delivery is a double");
    }
    static void awaitWorkerExit(Run run) throws Exception {
        TaskOwner owner=(TaskOwner)field(run.feature,"tasks");long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(owner!=null&&owner.size()!=0&&System.nanoTime()<deadline)Thread.sleep(1);
        check(owner==null||owner.size()==0,"canceled worker actually exited before charge release");
    }
    static void coldAndPendingBoundaries() throws Throwable {
        try(Run run=new Run()) {
            run.enable(true);Canvas.entered=new CountDownLatch(1);Canvas.release=new CountDownLatch(1);
            String fresh="nice-media:"+"b".repeat(64)+".png";
            run.image().bitmap(fresh,.2f,0,0);check(Canvas.entered.await(5,TimeUnit.SECONDS),"actual production image worker entered rendering gate");
            for(int n=0;n<128;n++)run.image().bitmap("nice-media:"+String.format("%064x",n+10)+".png",.2f,0,0);
            check(((Collection<?>)field(run.image(),"requests")).size()==128,"exact128 pending requests admitted");
            run.image().bitmap("nice-media:"+"c".repeat(64)+".png",.2f,0,0);
            check(((Collection<?>)field(run.image(),"requests")).size()==128,"129th pending request refused without evicting existing requests");
            run.values.put(CustomFriendAvatarSettings.ENABLED.id(),false);run.registry.apply(run.values,ENV);Handler.drain();
            check(budget(run.services,"cacheBytes")>=44L*1024*1024,"in-flight canceled decoder retains real image charge");
            Canvas.release.countDown();awaitWorkerExit(run);Canvas.entered=null;Canvas.release=null;run.flush();
            check(((Collection<?>)field(run.image(),"requests")).isEmpty(),"close clears pending requests after actual worker exit");
        }finally{Canvas.entered=null;if(Canvas.release!=null)Canvas.release.countDown();Canvas.release=null;}
        try(Run run=new Run()) {
            run.enable(true);
            // Actual LRU traffic evicts default rounded output; do not alter production caches by reflection.
            for(int n=1;n<=70;n++){float factor=.11f+n*.001f;run.image().bitmap(REFERENCE,factor,0,0);run.settle();}
            Canvas.entered=new CountDownLatch(1);Canvas.release=new CountDownLatch(1);
            NotificationManager manager=new NotificationManager();Notification original=new Notification();original.largeIcon=new Bitmap(2,2,0);
            var item=new com.tencent.mm.booter.notification.NotificationItem();item.h="friend";item.f=original;
            Method marker=item.getClass().getMethod("a",android.content.Context.class);Method notify=NotificationManager.class.getMethod("notify",int.class,Notification.class);
            invoke(marker,item,new Object[]{APP},false,1,a->null);NotificationManager.delivered.clear();
            List<Notification> nativePosts=new ArrayList<>();
            invoke(notify,manager,new Object[]{9,original},false,1,a->{check(a[1]==original,"cold native notification immediately preserved");nativePosts.add((Notification)a[1]);return null;});
            check(Canvas.entered.await(5,TimeUnit.SECONDS),"cold notification only schedules owned warming");
            Notification newer=new Notification();
            invoke(marker,item,new Object[]{APP},false,1,a->null);
            invoke(notify,manager,new Object[]{9,newer},false,1,a->{nativePosts.add((Notification)a[1]);return null;});
            check(nativePosts.equals(List.of(original,newer)),"same-ID native order remains synchronous");
            IllegalStateException coldFailure=new IllegalStateException("cold native failure identity");
            try{invoke(notify,manager,new Object[]{9,original},false,1,a->{throw coldFailure;});throw new AssertionError("cold host error swallowed");}catch(IllegalStateException actual){check(actual==coldFailure,"cold original exception propagated");}
            run.values.put(CustomFriendAvatarSettings.ENABLED.id(),false);run.registry.apply(run.values,ENV);Handler.drain();
            check(NotificationManager.delivered.isEmpty(),"close never replays native notifications");
            Canvas.release.countDown();awaitWorkerExit(run);Canvas.entered=null;Canvas.release=null;run.flush();
            check(NotificationManager.delivered.isEmpty(),"late image completion cannot resurrect cancelled or replaced notifications");
        }finally{Canvas.entered=null;if(Canvas.release!=null)Canvas.release.countDown();Canvas.release=null;}
        System.out.println("PASS actual128/129 request backpressure, in-flight cancellation charge, cold-notification synchronous ordering/error passthrough and no close/late replay");
    }
    public static void main(String[] args) throws Throwable {
        basics();workers();nativeRadiusRestoration();failures();weightedRefusal();cyclesAndObservers();notificationsAndDesktop();coldAndPendingBoundaries();AvatarMenuChecks.run();
        check(HOOKS.isEmpty(),"suite exit zero native targets");
    }
}
