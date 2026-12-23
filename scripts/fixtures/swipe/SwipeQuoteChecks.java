package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import android.os.Handler;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.runtime.features.swipe.SwipeQuoteFeature;
import com.nice.mm.runtime.features.message.MessageDetailsFeature;
import com.nice.mm.runtime.features.mention.MentionExtensionFeature;
import com.nice.mm.runtime.features.antirecall.AntiRecallFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Real installers/registry/managers. Host execution, ART and Android geometry are test boundaries. */
public final class SwipeQuoteChecks {
    private static final class ObservedApplication extends Application {
        int registrations;
        @Override public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) {
            registrations++;
            super.registerActivityLifecycleCallbacks(callback);
        }
    }
    private static final ObservedApplication APP = new ObservedApplication();
    private static final String ID = SwipeQuoteSettings.ID;
    private static final boolean MODERN = Boolean.getBoolean("nice.swipe.modern");
    private static final HostProfile PROFILE = MODERN ? HostProfile.V8080_3220 : HostProfile.V8078_3180;
    private static FeatureEnvironment environment() {
        return HostCapabilityManifest.environment(PROFILE);
    }
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    private static final class Session implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final Map<String,Object> values = new HashMap<>(schema.defaults());
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        FeatureContext context;
        Object runtime;
        boolean captureRuntime;
        int recovery;
        Session() throws Exception {
            services.setRecovery(() -> recovery++);
            var capabilities = (HostCapabilities)field(services, RuntimeServices.class, "capabilities");
            capabilities.register(HostDomains.DIRECTORY, () -> new HostDirectory());
            for (var definition : FeatureDefinitions.all()) switch (definition.id()) {
                case "swipe_quote" -> registry.register(definition, c -> { context=c;
                    if(!captureRuntime){SwipeQuoteFeature.install(c,APP);return;}
                    var hostType=Class.forName("com.nice.mm.runtime.host.swipe.SwipeHost");
                    var host=hostType.getDeclaredConstructor(FeatureContext.class,Application.class).newInstance(c,APP);
                    c.own((AutoCloseable)host);
                    var resources=hostType.getMethod("getResources").invoke(host);
                    var type=Class.forName("com.nice.mm.runtime.host.swipe.SwipeQuoteRuntime");
                    kotlin.jvm.functions.Function2<String,Throwable,kotlin.Unit> logger=(stage,error)->{if(error!=null)c.report(error);return kotlin.Unit.INSTANCE;};
                    runtime=type.getDeclaredConstructors()[0].newInstance(c,host,resources,logger);c.own((AutoCloseable)runtime);
                    check((boolean)type.getMethod("install").invoke(runtime),"Production runtime install"); });
                case "message_details" -> registry.register(definition, c -> MessageDetailsFeature.install(c, APP));
                case "mention_extension" -> registry.register(definition, c -> MentionExtensionFeature.install(c, APP));
                case "anti_recall" -> registry.register(definition, c -> AntiRecallFeature.install(c, APP));
            }
        }
        void set(String id, boolean enabled) throws Exception {
            if (id.equals(ID)) { values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(),enabled); values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(),enabled); }
            if (id.equals("message_details")) values.put(MessageDetailsSettings.ENABLED.id(),enabled);
            if (id.equals("mention_extension")) { values.put(MentionExtensionSettings.ENABLED.id(),enabled); values.put(MentionExtensionSettings.HIGHLIGHT.id(),enabled); }
            if (id.equals("anti_recall")) values.put(AntiRecallSettings.ENABLED.id(),enabled);
            apply();
        }
        void await() throws Exception {
            var tasks = (com.nice.mm.core.lifecycle.SharedTasks)field(services,RuntimeServices.class,"tasks");
            long end = System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
            while (true) {
                List<com.nice.mm.core.lifecycle.TaskOwner> owners;
                synchronized(tasks) { owners=((Map<?,?>)field(tasks,tasks.getClass(),"owners")).values().stream().map(v->(com.nice.mm.core.lifecycle.TaskOwner)v).toList(); }
                if (owners.stream().allMatch(v->v.size()==0)) return;
                check(System.nanoTime()<end,"Managed worker completes");Thread.sleep(1);
            }
        }
        void apply() throws Exception {
            apply(environment());
        }
        void apply(FeatureEnvironment env) throws Exception {
            for (int pass=0;pass<3;pass++) { registry.apply(values,env);await();Handler.drain();Thread.sleep(2); }
        }
        void healthy() {
            for(var error:errors)error.printStackTrace();
            check(errors.isEmpty(),"Unexpected errors "+errors+" states="+registry.states());
            for(var definition:FeatureDefinitions.all()) if(registry.states().containsKey(definition.id()))
                check(registry.states().get(definition.id()).equals(definition.enabledIn(values)?"ENABLED":"DISABLED"),"State "+definition.id()+registry.states());
        }
        public void close() throws Exception {
            registry.close();await();Handler.drain();
            for(int retry=0;retry<100;retry++) {registry.close();Handler.drain();if(APP.callbacks()==0 && budget(services,RuntimeServices.class,"handles")==0)break;Thread.sleep(2);}
            services.close();released(services);
            check(APP.callbacks()==0,"All lifecycle listeners released");check(Handler.pending()==0,"No queued main callbacks");
        }
    }
    private static void lifecycle() throws Exception {
        if (!MODERN) for(String related:List.of("message_details","mention_extension","anti_recall"))
            for(boolean first: new boolean[]{false,true}) for(boolean closeFirst:new boolean[]{false,true}) try(var s=new Session()) {
                s.apply();s.healthy();check(nativeHooks.isEmpty(),"Default off");
                s.set(first?ID:related,true);s.healthy();var old=new HashMap<>(nativeHooks);
                s.set(first?related:ID,true);s.healthy();old.forEach((method,hook)->check(nativeHooks.get(method)==hook,"Existing physical hook retained"));
                int installed=attempts;s.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);s.apply();s.healthy();check(attempts==installed,"Unrelated config does not reinstall");
                s.set(closeFirst?ID:related,false);s.healthy();check(!nativeHooks.isEmpty(),"Survivor active");
                s.set(closeFirst?related:ID,false);s.healthy();check(nativeHooks.isEmpty(),"Both independently released");
            }
        try(var s=new Session()) {
            for(int cycle=0;cycle<20;cycle++){s.set(ID,true);s.healthy();check(nativeHooks.size()==8,"Eight selected swipe hook targets");s.set(ID,false);s.healthy();check(nativeHooks.isEmpty(),"No native residue");}
            s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(),true);s.apply();s.healthy();check(nativeHooks.size()==7,"Quote-only skips completion hook");
            s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(),false);s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(),true);s.apply();s.healthy();check(nativeHooks.size()==8,"Repeat independent activation");
            if (!MODERN) {s.set("message_details",true);s.set("mention_extension",true);s.set("anti_recall",true);s.healthy();}
        }
        if (!MODERN) System.out.println("PASS 3180 message/mention/recall installers, both enable/close orders and full combined capacity");
        System.out.println("PASS production swipe, 20 reopen cycles and two independent activation switches");
    }
    private static void rollback() throws Exception {
        for(int position=1;position<=8;position++)try(var s=new Session()) {
            s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(),true);s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(),true);
            attempts=0;failAt=position;
            try{s.registry.apply(s.values,environment());s.await();Handler.drain();}finally{failAt=-1;}
            check(s.registry.states().get(ID).equals("FAILED"),"Selected install failure surfaced "+position);
            s.registry.close();Handler.drain();s.registry.close();check(nativeHooks.isEmpty(),"Failed install atomic rollback");
            s.errors.clear();s.apply();s.healthy();
        }
        if (!MODERN) for(String related:List.of("message_details","mention_extension","anti_recall"))try(var s=new Session()) {
            s.set(related,true);s.healthy();var old=new HashMap<>(nativeHooks);
            failTarget=androidx.recyclerview.widget.RecyclerView.class.getMethod("onTouchEvent",android.view.MotionEvent.class);
            s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(),true);
            try{s.registry.apply(s.values,environment());s.await();Handler.drain();}finally{failTarget=null;}
            check(s.registry.states().get(ID).equals("FAILED"),"Failure visible");check(nativeHooks.equals(old),"Related feature survives swipe rollback");
            s.errors.clear();s.apply();s.healthy();
        }
        System.out.println("PASS all eight selected physical install failures, rollback and explicit recovery");
    }
    private interface Native {Object run() throws Throwable;}
    private static Object invoke(Method method,Object receiver,Object[] args,Native nativeBody) throws Throwable {
        var hook=nativeHooks.get(method);check(hook!=null,"Installed method "+method);int[] calls={0};
        var chain=(io.github.libxposed.api.XposedInterface.Chain)Proxy.newProxyInstance(SwipeQuoteChecks.class.getClassLoader(),new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class},(self,event,values)->switch(event.getName()){
            case "getThisObject"->receiver;case "getArgs"->Arrays.asList(args);
            case "proceed","proceedWith"->{check(++calls[0]==1,"Host executes at most once");yield nativeBody.run();}
            default->throw new AssertionError(event);
        });return hook.intercept(chain);
    }
    private static void mainThread(Native work){android.os.Looper.onMain(()->{try{work.run();}catch(Throwable error){throw new AssertionError(error);}});}
    private static void contracts() throws Exception {
        var env = environment();
        check(!MODERN || !env.supports(HostCapability.LEGACY_CONTRACTS), "3220 cannot use a legacy contract");
        try (var s = new Session()) {
            s.apply();s.healthy();check(nativeHooks.isEmpty(), "Both directions default off");
            int before = APP.registrations;
            s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(), true);
            s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(), true);
            try {
                b41.y1.current = "switching-account";
                s.registry.apply(s.values, env);
                check(APP.registrations == before && nativeHooks.isEmpty(), "A mismatched directory must wait before registering any listener");
                check(s.registry.waitingForHost() && "WAITING".equals(s.registry.states().get(ID)) && s.errors.isEmpty(),
                        "Mismatched directory waits for the active account without any cleanup debt");
            } finally { b41.y1.current = "fixture-account"; }
            s.apply();s.healthy();
            check(nativeHooks.size()==8, "Account recovery installs both directions");
            var initial = Map.copyOf(nativeHooks);
            s.values.put(ConfigSchema.LOGGING_ENABLED.id(), true);s.apply();
            check(initial.equals(nativeHooks), "Unrelated settings keep all swipe targets");
            for (var cap : List.of(HostCapability.SWIPE_QUOTE, HostCapability.DEX, HostCapability.DIRECTORY)) {
                var retained = EnumSet.copyOf(env.capabilities());retained.remove(cap);
                s.apply(new FeatureEnvironment(PROFILE, retained));
                check(s.registry.featureStatuses().get(ID).missingRequired().equals(Set.of(cap)), "Exact missing contract " + cap);
                check(nativeHooks.isEmpty() && APP.callbacks() == 0, "Missing contract releases hooks and listeners");
                for (String name : List.of("cacheBytes", "handles", "ownedHandles", "capabilityLeases")) {
                    var budget = (com.nice.mm.core.lifecycle.ResourceBudget) field(s.services, RuntimeServices.class, name);
                    check(budget.used(ID) == 0, "Unreleased swipe charge " + name);
                }
                s.apply();s.healthy();
            }
            s.apply(HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            check("UNSUPPORTED".equals(s.registry.states().get(ID)) && nativeHooks.isEmpty(), "Unknown profile rejected");
            s.apply();s.healthy();
        }
        System.out.println("PASS " + PROFILE + " account wait before listeners, independent DEX, directory and swipe withdrawal, UNKNOWN rejection, recovery");
    }
    private static void sharing() throws Exception {
        var done = com.tencent.mm.ui.transmit.MsgRetransmitUI.class.getMethod("i7", String.class);
        var full = com.tencent.mm.ui.chatting.adapter.k.class.getMethod("E0", vv5.s0.class, int.class);
        for (boolean swipeFirst : new boolean[]{false,true}) for (boolean closeSwipe : new boolean[]{false,true}) {
            try (var s = new Session()) {
                if (swipeFirst) s.set(ID,true);
                int[] calls = {0,0};
                var completion = s.services.modify(done,"message_forward", call -> {
                    calls[0]++;
                    return call.proceed();
                });
                var bind = s.services.modify(full,"message_details", FeatureInvocation::proceed);
                var retained = Map.copyOf(nativeHooks);
                if (!swipeFirst) s.set(ID,true);
                s.healthy();
                check(nativeHooks.size()==8 && nativeHooks.get(done)==retained.get(done) && nativeHooks.get(full)==retained.get(full),
                    "Forward completion and full bind each retain one physical hook");
                var page = new com.tencent.mm.ui.transmit.MsgRetransmitUI();
                mainThread(() -> invoke(done,page,new Object[]{""},()->{ calls[1]++;return null; }));
                check(calls[0]==1 && calls[1]==1 && !page.finished,"Ordinary completion reaches forward and host once");
                var owned = new com.tencent.mm.ui.transmit.MsgRetransmitUI();
                owned.setIntent(new android.content.Intent().putExtra("com.nice.mm.swipe_silent_repeat",true));
                mainThread(() -> invoke(done,owned,new Object[]{""},()->{ calls[1]++;return null; }));
                check(calls[0]==2 && calls[1]==1 && owned.finished,"Only the marked swipe completion is consumed");
                if (closeSwipe) s.set(ID,false); else {completion.close();bind.close();}
                check(nativeHooks.size()==(closeSwipe?2:8) && nativeHooks.get(done)==retained.get(done) && nativeHooks.get(full)==retained.get(full),
                    "Closing one subscriber preserves physical targets");
                mainThread(() -> invoke(done,page,new Object[]{""},()->{calls[1]++;return null;}));
                check(calls[0]==(closeSwipe?3:2) && calls[1]==2,"Survivor still dispatches once");
                if (!closeSwipe) s.set(ID,false); else {completion.close();bind.close();}
                check(nativeHooks.isEmpty(),"Shared owners released");
            }
        }
        try (var s = new Session();
             var bind = s.services.modify(full,"message_details", FeatureInvocation::proceed);
             var completion = s.services.modify(done,"message_forward", FeatureInvocation::proceed)) {
            var retained = Map.copyOf(nativeHooks);
            failTarget=androidx.recyclerview.widget.RecyclerView.class.getMethod("onTouchEvent",android.view.MotionEvent.class);
            s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(),true);
            try{s.registry.apply(s.values,environment());s.await();Handler.drain();}finally{failTarget=null;}
            check("FAILED".equals(s.registry.states().get(ID)) && retained.equals(nativeHooks),"Partial installation preserves both peers");
            s.errors.clear();s.apply();s.healthy();
        }
        System.out.println("PASS " + PROFILE + " swipe installer with message and N-forward subscriptions, both enable/close orders, host once, rollback");
    }
    public static final class QuoteMetadata {
        int reads;
        public long getMsgId() { reads++; return 91L; }
    }
    public static final class QuoteMessage extends com.tencent.mm.storage.e9 {
        public final QuoteMetadata metadata = new QuoteMetadata();
        @Override public long getMsgId() { return field_msgId; }
    }
    public static final class QuoteWrapper {
        public final com.tencent.mm.storage.e9 wrong = new com.tencent.mm.storage.e9();
        public final com.tencent.mm.storage.e9 message = new com.tencent.mm.storage.e9();
        public long getMsgId() { return 91L; }
        QuoteWrapper() { wrong.field_msgId = 92; message.field_msgId = 91; }
    }
    public static final class QuoteAlternative extends com.tencent.mm.storage.e9 {
        public final com.tencent.mm.storage.e9 message = new com.tencent.mm.storage.e9();
        QuoteAlternative() { field_msgId = 91; message.field_msgId = 91; }
    }
    public static final class LegacyQuoteFooter extends com.tencent.mm.pluginsdk.ui.chat.ChatFooter {
        int calls;
        Object received;
        LegacyQuoteFooter(android.content.Context context) { super(context); }
        public void setLastQuoteMsgInfo(com.tencent.mm.storage.e9 message) {
            check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper(), "Native quote stays on main");
            calls++;
            if (message instanceof QuoteAlternative) throw new IllegalStateException("Legacy source needs wrapped record");
            received = message; quote = message.field_msgId;
        }
    }
    public static final class InputFooter extends com.tencent.mm.pluginsdk.ui.chat.ChatFooter {
        public final InputFooter m = this;
        public final android.view.View editor;
        InputFooter(android.content.Context context) { super(context); editor = new android.view.View(context); }
        public android.view.View i() { return MODERN ? editor : null; }
        public android.view.View g() { return MODERN ? null : editor; }
    }
    private static void gestures() throws Exception {
        try(var s=new Session()) {
            s.captureRuntime=true;s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(),true);s.apply();s.healthy();
            var activity=new android.app.Activity();activity.setIntent(new android.content.Intent().putExtra("Chat_User","room@chatroom"));
            var row=new android.view.View(activity);var holder=new vv5.s0();holder.itemView=row;
            var message=new QuoteMessage();message.field_msgId=91;message.field_talker="room@chatroom";message.field_type=1;message.field_content="hello";
            var item=new am5.d();item.d=new hn5.a();item.d.b=message;
            var adapter=new com.tencent.mm.ui.chatting.adapter.k();adapter.data.add(item);
            Method bind=adapter.getClass().getMethod("E0",vv5.s0.class,int.class);
            mainThread(()->invoke(bind,adapter,new Object[]{holder,0},()->null));
            var recycler=new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(activity);recycler.addView(row);
            var footer=new InputFooter(activity);
            Method attach=footer.getClass().getMethod("onAttachedToWindow");mainThread(()->invoke(attach,footer,new Object[0],()->null));
            Method intercept=recycler.getClass().getMethod("onInterceptTouchEvent",android.view.MotionEvent.class);
            Method touch=recycler.getClass().getMethod("onTouchEvent",android.view.MotionEvent.class);
            var down=new android.view.MotionEvent(0,1,200,10);var move=new android.view.MotionEvent(2,2,140,10);var up=new android.view.MotionEvent(1,3,140,10);
            mainThread(()->{check(!(boolean)invoke(intercept,recycler,new Object[]{down},()->false),"Down passes through");return null;});
            mainThread(()->{check((boolean)invoke(intercept,recycler,new Object[]{move},()->false),"Left swipe takes over");return null;});
            check(row.getTranslationX()<0&&row.getTranslationX()>=-132,"Original visual bound");
            mainThread(()->{check((boolean)invoke(touch,recycler,new Object[]{move},()->false),"Duplicate entry preserves gesture");return null;});
            mainThread(()->invoke(intercept,recycler,new Object[]{up},()->false));
            mainThread(()->invoke(touch,recycler,new Object[]{up},()->false));check(footer.quote==91,"52dp left swipe invokes native quote");s.healthy();
            check(call(s.runtime,"findNativeQuoteInput",new Class<?>[]{Object.class},footer)==footer.editor,
                    "Use the current native input accessor");
            check(message.metadata.reads == 0, "Native quote must not inspect unrelated message metadata for an absent legacy setter");
            check(row.getTranslationX()==0&&row.getAlpha()==1,"Original 96ms reset endpoint");
            if (MODERN) {
                var targets = (Map<?,?>) field(s.runtime, s.runtime.getClass(), "rootTargets");
                int reads = adapter.getItemCalls;
                adapter.data.add(new QuoteWrapper());
                mainThread(()->invoke(bind,adapter,new Object[]{holder,1},()->null));
                check(!targets.containsKey(row) && adapter.getItemCalls == reads + 1,
                        "Recycling into an unknown wrapper clears the previous row without reading its neighbor");
                mainThread(()->invoke(bind,adapter,new Object[]{holder,0},()->null));
                check(targets.containsKey(row), "A known row can be rebound after recycling");
            }
            footer.quote=0;var verticalDown=new android.view.MotionEvent(0,4,200,10);var verticalMove=new android.view.MotionEvent(2,5,190,55);
            mainThread(()->invoke(intercept,recycler,new Object[]{verticalDown},()->false));
            mainThread(()->{check(!(boolean)invoke(intercept,recycler,new Object[]{verticalMove},()->false),"Vertical scrolling escapes");return null;});
            check(footer.quote==0,"Vertical movement never quotes");
            var belowDown=new android.view.MotionEvent(0,6,200,10);var belowMove=new android.view.MotionEvent(2,7,170,10);var belowUp=new android.view.MotionEvent(1,8,170,10);
            mainThread(()->invoke(intercept,recycler,new Object[]{belowDown},()->false));mainThread(()->invoke(touch,recycler,new Object[]{belowMove},()->false));mainThread(()->invoke(touch,recycler,new Object[]{belowUp},()->false));
            check(footer.quote==0,"Below trigger does not quote");
            row.setTranslationX(19f); row.setAlpha(.75f);
            var plain = new androidx.recyclerview.widget.RecyclerView(activity);
            var recyclerStates = (java.util.Map<?,?>) field(s.runtime,s.runtime.getClass(),"recyclerStates");
            int registered = recyclerStates.size();
            mainThread(() -> invoke(intercept, plain, new Object[]{new android.view.MotionEvent(0,9,200,10)}, () -> false));
            check(recyclerStates.size() == registered, "unrelated RecyclerView DOWN allocates no gesture state");
            android.animation.ValueAnimator.fixtureManual = true;
            try {
                mainThread(() -> {
                    invoke(intercept,recycler,new Object[]{new android.view.MotionEvent(0,10,200,10)},()->false);
                    invoke(touch,recycler,new Object[]{new android.view.MotionEvent(2,11,170,10)},()->false);
                    check(row.getTranslationX()<19f&&row.getAlpha()<.75f,"drag is relative to the host baseline");
                    invoke(touch,recycler,new Object[]{new android.view.MotionEvent(1,12,170,10)},()->false);
                    android.animation.ValueAnimator.fixtureFrame(.5f);
                    row.setTranslationX(27f); // The host replaces one property during the return.
                    invoke(bind,adapter,new Object[]{holder,0},()->null);
                    android.animation.ValueAnimator.fixtureFrame(1f);
                    check(row.getTranslationX()==27f&&row.getAlpha()==.75f,"recycle cancels only Nice animation and preserves native late writes");
                    invoke(intercept,recycler,new Object[]{new android.view.MotionEvent(0,13,200,10)},()->false);
                    invoke(touch,recycler,new Object[]{new android.view.MotionEvent(2,14,170,10)},()->false);
                    invoke(touch,recycler,new Object[]{new android.view.MotionEvent(1,15,170,10)},()->false);
                    ((AutoCloseable)field(s.runtime,s.runtime.getClass(),"resources")).close();
                    android.animation.ValueAnimator.fixtureFrame(1f);
                    ((AutoCloseable)s.runtime).close();
                    check(row.getTranslationX()==27f&&row.getAlpha()==.75f,"animation ending between invalidation and cleanup preserves restoration debt");
                    return null;
                });
            } finally { android.animation.ValueAnimator.fixtureManual = false; }
            var host=field(s.runtime,s.runtime.getClass(),"host");host.getClass().getMethod("close").invoke(host);
            var show=s.runtime.getClass().getDeclaredMethod("showNativeQuote",android.view.View.class,Class.forName("com.nice.mm.runtime.host.swipe.SwipeQuoteRuntime$QuoteTarget"));show.setAccessible(true);
            var targetType=show.getParameterTypes()[1];var ctor=targetType.getDeclaredConstructor(String.class,long.class,Object.class);ctor.setAccessible(true);
            check(!(boolean)show.invoke(s.runtime,row,ctor.newInstance("room@chatroom",91L,message)),"Late quote after host close is inert");
        }
        System.out.println("PASS production bound-row touch flow: left threshold, visual reset, vertical escape, below threshold, intercept/touch dedup, terminal ownership and closed-host rejection; Android geometry/animation explicit fixtures");
    }
    private static void quoteCompatibility() throws Exception {
        try (var s = new Session()) {
            s.captureRuntime = true; s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(), true); s.apply(); s.healthy();
            var footer = new LegacyQuoteFooter(new android.app.Activity());
            var direct = new QuoteMessage(); direct.field_msgId = 91;
            mainThread(() -> {
                check((boolean) call(s.runtime, "invokeQuoteInfoMethod", new Class<?>[] {Object.class, Object.class}, footer, direct), "Legacy direct setter retained");
                return null;
            });
            check(footer.received == direct && direct.metadata.reads == 0 && footer.calls == 1, "Compatible source is passed once before inspecting nested metadata");
            var wrapper = new QuoteWrapper();
            mainThread(() -> {
                check((boolean) call(s.runtime, "invokeQuoteInfoMethod", new Class<?>[] {Object.class, Object.class}, footer, wrapper), "Wrapped native record remains supported");
                return null;
            });
            check(footer.received == wrapper.message && footer.quote == 91, "Fallback keeps the source message ID and excludes other records");
            int previous = footer.calls;
            var alternative = new QuoteAlternative();
            mainThread(() -> {
                check((boolean) call(s.runtime, "invokeQuoteInfoMethod", new Class<?>[] {Object.class, Object.class}, footer, alternative), "Failed direct setter still tries matching wrapped record");
                return null;
            });
            check(footer.received == alternative.message && footer.calls == previous + 2, "Failed source is not invoked twice and compatible fallback remains active");
            for (int i = 0; i < 20; i++) {
                mainThread(() -> {
                    check((boolean) call(s.runtime, "invokeQuoteInfoMethod", new Class<?>[] {Object.class, Object.class}, footer, direct), "Repeated direct quote");
                    return null;
                });
            }
            check(direct.metadata.reads == 0, "Repeated quote keeps the fast direct path");
            s.healthy();
        }
        System.out.println("PASS production quote direct path, 20 repeated calls, ID-checked wrapped fallback and failed-direct fallback; native invocation remains on main");
    }
    private static Object call(Object target,String name,Class<?>[] types,Object... args) throws Exception {
        var method=target.getClass().getDeclaredMethod(name,types);method.setAccessible(true);return method.invoke(target,args);
    }
    private static void messagesAndFiles() throws Exception {
        try(var s=new Session()) {
            s.captureRuntime=true;s.set(ID,true);s.healthy();
            var host=field(s.runtime,s.runtime.getClass(),"host");
            var fragment=new com.tencent.mm.ui.chatting.ChattingUIFragment();
            Method enter=fragment.getClass().getMethod("a1");mainThread(()->invoke(enter,fragment,new Object[0],()->null));
            var factory=host.getClass().getMethod("getPayloads").invoke(host);
            var messageType=com.nice.mm.runtime.host.swipe.WeChatMessage.class;
            var build=factory.getClass().getDeclaredMethod("build",messageType,Object.class);build.setAccessible(true);
            for(var spec:List.of(new Object[]{1,"plain",4},new Object[]{42,"card",8},new Object[]{48,"location",9},new Object[]{47,"emoji",5},new Object[]{49,"<appmsg><type>5</type><title>link</title></appmsg>",2})) {
                var message=new com.nice.mm.runtime.host.swipe.WeChatMessage(91,103,(int)spec[0],0,0,1700000000123L,"room@chatroom",(String)spec[1],"","","",0,"","fixture-account");
                var payload=(com.nice.mm.runtime.host.swipe.WeChatRetransmitPayload)build.invoke(factory,message,null);
                check(payload!=null&&payload.getRetrType()==(int)spec[2],"Original retransmit branch "+spec[0]);
                check(payload.getMsgId()==91&&payload.getSourceTalker().equals("room@chatroom"),"Original identity");
            }
            var payload=new com.nice.mm.runtime.host.swipe.WeChatRetransmitPayload(91,"room@chatroom","plain",4,2,"",0);
            var start=s.runtime.getClass().getDeclaredMethod("startQuickRetransmit",String.class,payload.getClass());start.setAccessible(true);
            mainThread(()->{boolean launched=(boolean)start.invoke(s.runtime,"room@chatroom",payload);s.healthy();check(launched,"Launch native retransmit");return null;});
            var intent=android.content.Context.launched;check(intent.className.equals("com.tencent.mm.ui.transmit.MsgRetransmitUI"),"Native UI target");
            check(intent.getBooleanExtra("Retr_MsgQuickShare",false)&&intent.getLongExtra("Retr_Msg_Id",0)==91&&intent.getIntExtra("Retr_Msg_Type",0)==4,"Original quick-share parameters");
            check(intent.getBooleanExtra("Edit_Mode_Sigle_Msg",false)&&intent.getBooleanExtra("Retr_start_where_you_are",false)&&!intent.getBooleanExtra("Retr_go_to_chattingUI",true),"Original navigation flags");
            check(intent.getIntExtra("scene_from",0)==17&&intent.getBooleanExtra("com.nice.mm.swipe_silent_repeat",false),"Original scene, Nice-owned marker");
            var done=com.tencent.mm.ui.transmit.MsgRetransmitUI.class.getMethod("i7",String.class);var ui=new com.tencent.mm.ui.transmit.MsgRetransmitUI();ui.setIntent(intent);int[] called={0};
            mainThread(()->invoke(done,ui,new Object[]{""},()->{called[0]++;return null;}));check(ui.finished&&called[0]==0,"Only owned silent completion intercepted");
            var ordinary=new com.tencent.mm.ui.transmit.MsgRetransmitUI();mainThread(()->invoke(done,ordinary,new Object[]{""},()->{called[0]++;return null;}));check(!ordinary.finished&&called[0]==1,"Ordinary forwards untouched");
            var unsupported=s.runtime.getClass().getDeclaredMethod("isUnsupportedRepeatMessage",messageType);unsupported.setAccessible(true);
            for(int appType:new int[]{2001,2000,2011})check((boolean)unsupported.invoke(s.runtime,new com.nice.mm.runtime.host.swipe.WeChatMessage(91,0,49,0,0,0,"room@chatroom","<appmsg><type>"+appType+"</type></appmsg>","","","",0)),"Redpacket/transfer excluded");
            var quote=host.getClass().getDeclaredField("quote");quote.setAccessible(true);var sender=quote.get(host);
            var xmlMethod=sender.getClass().getDeclaredMethod("buildQuoteXml",String.class,messageType,String.class);xmlMethod.setAccessible(true);
            var original=new com.nice.mm.runtime.host.swipe.WeChatMessage(91,103,1,0,0,1700000000123L,"room@chatroom","wxid_a:\nhello <&>","","","",0,"","fixture-account");
            var xml=(String)xmlMethod.invoke(sender,"room@chatroom",original,"repeat <&>");
            check(xml.contains("<type>57</type>")&&xml.contains("<svrid>103</svrid>")&&xml.contains("repeat &lt;&amp;&gt;")&&xml.contains("<createtime>1700000000</createtime>"),"Source quote XML identity/time/escaping");
            var talker = host.getClass().getMethod("currentTalker");
            check(fragment.talker.equals(talker.invoke(host)), "Chat enter captures the current conversation");
            Method exit = fragment.getClass().getMethod("c1");
            mainThread(()->invoke(exit,fragment,new Object[0],()->null));
            check("".equals(talker.invoke(host)), "Chat exit begin clears the previous conversation");
            var files=host.getClass().getMethod("getFiles").invoke(host);
            var temporary=call(files,"temporary",new Class<?>[]{String.class,long.class,String.class},"image",1024L,"");
            var file=(java.io.File)temporary.getClass().getMethod("getFile").invoke(temporary);java.nio.file.Files.writeString(file.toPath(),"media");temporary.getClass().getMethod("keep").invoke(temporary);
            var transfer=new android.content.Intent();var token=(String)call(files,"handoff",new Class<?>[]{String.class,android.content.Intent.class},file.getPath(),transfer);
            check(token!=null,"Transfer file has lease");((AutoCloseable)files).close();Thread.sleep(20);check(file.isFile(),"Feature close retains file during native transfer");
            var transferUi=new android.app.Activity();transferUi.setIntent(transfer);files.getClass().getMethod("onActivityDestroyed",android.app.Activity.class).invoke(files,transferUi);
            for(int retry=0;retry<100&&file.exists();retry++){((AutoCloseable)files).close();Thread.sleep(2);}check(!file.exists(),"Native Activity destruction releases file on worker");
            s.healthy();
        }
        System.out.println("PASS original text/card/location/emoji/app payloads, native Intent flags, owned-only completion, payment exclusions, quote XML escaping/time and transfer-file deferred cleanup");
    }
    private static void click(android.view.View view) {check(view.mListenerInfo.mOnClickListener!=null,"Clickable fixture view");view.mListenerInfo.mOnClickListener.onClick(view);}
    /** File/queue work runs on a worker while the test drives the Android main-loop boundary. */
    private static boolean sendVoice(Object voice, Method method, String source, int duration) throws Exception {
        var result = new java.util.concurrent.atomic.AtomicBoolean();
        var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        var worker = new Thread(() -> {
            try { result.set((boolean) method.invoke(voice, "room@chatroom", source, duration)); }
            catch (Throwable error) { failure.set(error); }
        });
        worker.start();
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (worker.isAlive() && System.nanoTime() < end) { Handler.drain(); worker.join(2); }
        if (worker.isAlive()) { worker.interrupt(); worker.join(2000); throw new AssertionError("Voice worker timed out"); }
        if (failure.get() != null) throw new AssertionError("Voice worker failed", failure.get());
        return result.get();
    }

    private static void mediaPayloads() throws Exception {
        try (var s = new Session()) {
            s.captureRuntime = true; s.set(ID, true); s.healthy();
            var host = field(s.runtime, s.runtime.getClass(), "host");
            var fragment = new com.tencent.mm.ui.chatting.ChattingUIFragment();
            mainThread(() -> invoke(fragment.getClass().getMethod("a1"), fragment, new Object[0], () -> null));
            var factory = host.getClass().getMethod("getPayloads").invoke(host);
            var build = factory.getClass().getDeclaredMethod("build", com.nice.mm.runtime.host.swipe.WeChatMessage.class, Object.class);
            build.setAccessible(true);
            var source = java.nio.file.Path.of(System.getProperty("nice.install.files"), "original-video.mp4");
            java.nio.file.Files.write(source, new byte[] {0, 0, 0, 24, 102, 116, 121, 112});
            try {
                for (int type : new int[] {43, 62}) {
                    String token = "video-record-" + type;
                    var message = new com.nice.mm.runtime.host.swipe.WeChatMessage(91, 103, type, 0, 0, 0,
                            "room@chatroom", "<msg><videomsg playlength=\"7\"/></msg>", token, "", "", 0);
                    var payload = (com.nice.mm.runtime.host.swipe.WeChatRetransmitPayload) build.invoke(factory, message, null);
                    check(payload != null && payload.getRetrType() == (type == 62 ? 11 : 1), "Both native video type mappings");
                    check(payload.getFileName().equals(token), "Native video lookup requires the original record token, not the readable media path");
                    mainThread(() -> call(s.runtime, "startQuickRetransmit", new Class<?>[] {String.class, payload.getClass()}, "room@chatroom", payload));
                    check(android.content.Context.launched.getStringExtra("Retr_File_Name").equals(token), "Video record token survives the native Intent handoff");
                    check(android.content.Context.launched.getLongExtra("Retr_Msg_Id", 0) == 91, "Native video identity retained");
                    var nativeMessage = new com.tencent.mm.storage.e9();
                    nativeMessage.field_msgId = 91; nativeMessage.field_type = type;
                    nativeMessage.field_talker = "room@chatroom"; nativeMessage.field_imgPath = token;
                    nativeMessage.field_content = message.content;
                    var targetType = Class.forName("com.nice.mm.runtime.host.swipe.SwipeQuoteRuntime$QuoteTarget");
                    var ctor = targetType.getDeclaredConstructor(String.class, long.class, Object.class); ctor.setAccessible(true);
                    var repeat = s.runtime.getClass().getDeclaredMethod("repeatNativeMessage", targetType); repeat.setAccessible(true);
                    var target = ctor.newInstance("room@chatroom", 91L, nativeMessage);
                    android.content.Context.launched = null;
                    mainThread(() -> { check((boolean) repeat.invoke(s.runtime, target), "Native video repeat admitted"); return null; });
                    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
                    while (((java.util.concurrent.atomic.AtomicBoolean) field(s.runtime, s.runtime.getClass(), "repeatPending")).get() && System.nanoTime() < end) {
                        Handler.drain(); Thread.sleep(2);
                    }
                    check(android.content.Context.launched != null && android.content.Context.launched.getStringExtra("Retr_File_Name").equals(token), "Complete video repeat retains native record lookup identity");
                }
                var image = new com.nice.mm.runtime.host.swipe.WeChatMessage(91, 103, 3, 0, 0, 0,
                        "room@chatroom", "", source.toString(), "", "", 0);
                var payload = (com.nice.mm.runtime.host.swipe.WeChatRetransmitPayload) build.invoke(factory, image, null);
                check(payload != null && payload.getRetrType() == 0 && payload.getFileName().equals(source.toString()), "Images still hand off a readable path");
                check(java.nio.file.Files.isRegularFile(source), "Original media is never removed");
                s.healthy();
            } finally { java.nio.file.Files.deleteIfExists(source); }
        }
        System.out.println("PASS production image path and both complete video repeat record-token/Intent handoffs; native sender bodies remain fixtures");
    }

    private static void voiceOriginalPath() throws Exception {
        try (var s = new Session()) {
            s.captureRuntime = true; s.set(ID, true); s.healthy();
            var host = field(s.runtime, s.runtime.getClass(), "host");
            var fragment = new com.tencent.mm.ui.chatting.ChattingUIFragment();
            mainThread(() -> invoke(fragment.getClass().getMethod("a1"), fragment, new Object[0], () -> null));
            var message = new com.tencent.mm.storage.e9();
            message.field_msgId = 91; message.field_type = 34; message.field_talker = "room@chatroom";
            message.field_imgPath = "new-store-voice"; message.field_content = "new-store-voice:1234:1";
            var source = java.nio.file.Path.of(System.getProperty("nice.install.files"), "original-voice.amr");
            java.nio.file.Files.write(source, new byte[] {35, 33, 65, 77, 82, 10});
            wb0.b.voicePath = source.toString();
            try {
                var targetType = Class.forName("com.nice.mm.runtime.host.swipe.SwipeQuoteRuntime$QuoteTarget");
                var ctor = targetType.getDeclaredConstructor(String.class, long.class, Object.class); ctor.setAccessible(true);
                var target = ctor.newInstance("room@chatroom", 91L, message);
                var repeat = s.runtime.getClass().getDeclaredMethod("repeatNativeMessage", targetType); repeat.setAccessible(true);
                v61.o.name = null; android.content.Context.launched = null;
                mainThread(() -> { check((boolean) repeat.invoke(s.runtime, target), "Voice repeat is admitted"); return null; });
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
                while ((boolean) ((java.util.concurrent.atomic.AtomicBoolean) field(s.runtime, s.runtime.getClass(), "repeatPending")).get() && System.nanoTime() < end) {
                    Handler.drain(); Thread.sleep(2);
                }
                check(v61.o.name != null, "Production right-repeat reaches native voice upload through the original-message path");
                check(android.content.Context.launched == null, "Voice stays on its direct upload route");
                check(v61.d1.duration == 1234, "Native voice metadata duration retained");
                java.nio.file.Files.deleteIfExists(java.nio.file.Path.of(System.getProperty("nice.install.files"), v61.o.name));
                s.healthy();
            } finally { wb0.b.voicePath = ""; java.nio.file.Files.deleteIfExists(source); }
        }
        System.out.println("PASS complete production voice repeat from original message to Looper-bound request and worker network; Android/host bodies are fixtures");
    }

    private static void confirmationAndVoice() throws Exception {
        try(var s=new Session()) {
            s.captureRuntime=true;s.set(ID,true);s.healthy();
            var host=field(s.runtime,s.runtime.getClass(),"host");
            var activity=new android.app.Activity();var row=new android.view.View(activity);
            var nativeMessage=new com.tencent.mm.storage.e9();nativeMessage.field_msgId=91;nativeMessage.field_talker="room@chatroom";nativeMessage.field_type=1;nativeMessage.field_content="hello";
            var holder=new vv5.s0();holder.itemView=row;var item=new am5.d();item.d=new hn5.a();item.d.b=nativeMessage;
            var adapter=new com.tencent.mm.ui.chatting.adapter.k();adapter.data.add(item);
            mainThread(()->invoke(adapter.getClass().getMethod("E0",vv5.s0.class,int.class),adapter,new Object[]{holder,0},()->null));
            var recycler=new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(activity);recycler.addView(row);
            var intercept=recycler.getClass().getMethod("onInterceptTouchEvent",android.view.MotionEvent.class);var touch=recycler.getClass().getMethod("onTouchEvent",android.view.MotionEvent.class);
            mainThread(()->invoke(intercept,recycler,new Object[]{new android.view.MotionEvent(0,11,100,10)},()->false));
            mainThread(()->invoke(intercept,recycler,new Object[]{new android.view.MotionEvent(2,12,200,10)},()->false));
            mainThread(()->invoke(touch,recycler,new Object[]{new android.view.MotionEvent(1,13,200,10)},()->false));s.healthy();
            var dialog=(android.app.AlertDialog)field(s.runtime,s.runtime.getClass(),"repeatConfirmation");
            check(dialog!=null&&dialog.isShowing(),"92dp right swipe displays fingerprint");
            var fingerprintButton = ((android.view.ViewGroup) dialog.content).getChildAt(0);
            check(fingerprintButton.getElevation() == 3f * fingerprintButton.getResources().getDisplayMetrics().density,
                    "The fingerprint button gets the 3dp elevation");
            android.content.Context.launched=null;mainThread(()->{click(dialog.content);return null;});s.await();Handler.drain();
            check(!dialog.isShowing()&&android.content.Context.launched==null&&row.attaches.isEmpty(),"Blank overlay cancels without sending or retaining row");
            var type=Class.forName("com.nice.mm.runtime.host.swipe.SwipeQuoteRuntime$QuoteTarget");var ctor=type.getDeclaredConstructor(String.class,long.class,Object.class);ctor.setAccessible(true);var target=ctor.newInstance("room@chatroom",91L,nativeMessage);
            var confirm=s.runtime.getClass().getDeclaredMethod("confirmSwipeRepeat",android.view.View.class,type);confirm.setAccessible(true);
            mainThread(()->confirm.invoke(s.runtime,row,target));var stale=(android.app.AlertDialog)field(s.runtime,s.runtime.getClass(),"repeatConfirmation");
            var fragment=new com.tencent.mm.ui.chatting.ChattingUIFragment();fragment.talker="other";
            mainThread(()->invoke(fragment.getClass().getMethod("a1"),fragment,new Object[0],()->null));
            mainThread(()->{click(((android.view.ViewGroup)stale.content).getChildAt(0));return null;});s.await();Handler.drain();
            check(android.content.Context.launched==null,"Confirmation after conversation change cannot send");
            fragment.talker="room@chatroom";mainThread(()->invoke(fragment.getClass().getMethod("a1"),fragment,new Object[0],()->null));
            mainThread(()->confirm.invoke(s.runtime,row,target));var send=(android.app.AlertDialog)field(s.runtime,s.runtime.getClass(),"repeatConfirmation");
            mainThread(()->{var button=((android.view.ViewGroup)send.content).getChildAt(0);click(button);click(button);return null;});s.await();Handler.drain();s.healthy();
            check(android.content.Context.launched!=null&&row.attaches.isEmpty(),"Fingerprint confirms once and starts native forwarding");
            var voice=host.getClass().getMethod("getVoices").invoke(host);
            var voiceSend=voice.getClass().getDeclaredMethod("send",String.class,String.class,int.class);voiceSend.setAccessible(true);
            var source=java.nio.file.Path.of(System.getProperty("nice.install.files"),"source.amr");java.nio.file.Files.write(source,new byte[]{35,33,65,77,82,10});
            for(int duration:new int[]{1,60000,60001}) {
                v61.d1.order.clear();var sent=sendVoice(voice,voiceSend,source.toString(),duration);check(sent,"Voice accepted on worker");
                check(v61.d1.duration==Math.min(duration,60000)&&v61.o.cdn==(duration>60000),"Source display/CDN duration boundary");
                check(v61.d1.order.equals(List.of("start","path-create","finish",duration>60000?"cdn":"normal")),"Source voice call order");
                check(java.util.Arrays.equals(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(System.getProperty("nice.install.files"),v61.o.name)),java.nio.file.Files.readAllBytes(source)),"Voice bytes copied unchanged");
                java.nio.file.Files.deleteIfExists(java.nio.file.Path.of(System.getProperty("nice.install.files"),v61.o.name));
            }
            java.nio.file.Files.write(source,new byte[460000]);check(sendVoice(voice,voiceSend,source.toString(),1000)&&v61.o.cdn,"Source 460000-byte CDN boundary");java.nio.file.Files.deleteIfExists(java.nio.file.Path.of(System.getProperty("nice.install.files"),v61.o.name));
            int removed=v61.d1.removed;v61.d1.failFinish=true;
            try{check(!sendVoice(voice,voiceSend,source.toString(),1000),"Failed voice finish does not upload");}finally{v61.d1.failFinish=false;}
            for(int retry=0;retry<100&&v61.d1.removed<removed+1;retry++)Thread.sleep(2);
            check(v61.d1.removed==removed+1&&!java.nio.file.Files.exists(java.nio.file.Path.of(System.getProperty("nice.install.files"),v61.d1.lastName)),"Failed voice record rolled back");
            com.tencent.mm.modelbase.r1.failing=true;
            try{check(!sendVoice(voice,voiceSend,source.toString(),1000),"Queue refusal remains failure");}finally{com.tencent.mm.modelbase.r1.failing=false;}
            for(int retry=0;retry<100&&v61.d1.removed<removed+2;retry++)Thread.sleep(2);
            check(v61.d1.removed==removed+2,"Queue refusal rolls back only new voice");
            java.nio.file.Files.delete(source);s.healthy();
        }
        System.out.println("PASS right threshold, fingerprint cancel/single confirmation/conversation guard and source voice order/bytes/60000ms/460000-byte CDN boundaries/finish and queue rollback; host/JNI bodies are fixtures");
    }
    private static void voiceCancellation() throws Exception {
        try (var s = new Session()) {
            s.captureRuntime = true; s.set(ID, true); s.healthy();
            var host = field(s.runtime, s.runtime.getClass(), "host");
            var fragment = new com.tencent.mm.ui.chatting.ChattingUIFragment();
            mainThread(() -> invoke(fragment.getClass().getMethod("a1"), fragment, new Object[0], () -> null));
            var voice = host.getClass().getMethod("getVoices").invoke(host);
            var send = voice.getClass().getDeclaredMethod("send", String.class, String.class, int.class); send.setAccessible(true);
            var path = voice.getClass().getDeclaredMethod("resolvePath", Object.class, String.class); path.setAccessible(true);
            var source = java.nio.file.Path.of(System.getProperty("nice.install.files"), "cancel-voice.amr");
            java.nio.file.Files.write(source, new byte[] {35, 33, 65, 77, 82, 10});
            try {
                wb0.b.voicePathFails = true;
                check(path.invoke(voice, new com.tencent.mm.storage.e9(), source.getFileName().toString()).equals(source.toString()), "Unavailable new path falls back to the legacy file name");
                wb0.b.voicePathFails = false;
                int removed = v61.d1.removed;
                Handler.rejecting = true;
                try { check(!sendVoice(voice, send, source.toString(), 1000), "Rejected UI constructor does not send"); }
                finally { Handler.rejecting = false; }
                s.errors.clear();
                for (int attempt = 0; attempt < 200 && v61.d1.removed != removed + 1; attempt++) Thread.sleep(2);
                check(v61.d1.removed == removed + 1, "UI rejection rolls back the new record");
                for (String mode : List.of("timeout", "interrupt", "close")) {
                    Handler.drain();
                    v61.o.name = null;
                    var result = new java.util.concurrent.atomic.AtomicBoolean(true);
                    var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
                    var worker = new Thread(() -> {
                        try { result.set((boolean) send.invoke(voice, "room@chatroom", source.toString(), 1000)); }
                        catch (Throwable error) { failure.set(error); }
                    });
                    worker.start();
                    for (int attempt = 0; attempt < 500 && Handler.pending() == 0 && worker.isAlive(); attempt++) Thread.sleep(2);
                    check(Handler.pending() != 0 && worker.isAlive(), "Owned constructor is queued before " + mode);
                    if (mode.equals("interrupt")) worker.interrupt();
                    if (mode.equals("close")) call(host.getClass().getMethod("getResources").invoke(host), "close", new Class<?>[0]);
                    worker.join(4500);
                    check(!worker.isAlive() && !result.get() && failure.get() == null, "Bounded worker exits after " + mode);
                    Handler.drain();
                    check(v61.o.name == null, "Late constructor cannot run after " + mode);
                    for (int attempt = 0; attempt < 200 && v61.d1.removed != removed + 2; attempt++) Thread.sleep(2);
                    check(v61.d1.removed == removed + 2, "Canceled record is removed exactly once after " + mode);
                    removed++;
                    check(Handler.pending() == 0, "No stale main work after " + mode);
                }
                s.healthy();
            } finally { Handler.rejecting = false; wb0.b.voicePathFails = false; java.nio.file.Files.deleteIfExists(source); }
        }
        System.out.println("PASS production voice fallback/UI rejection/timeout/interruption/close cleanup; late constructors never upload and record rollback remains owned");
    }

    private static android.database.Cursor cursor(Object[] row,boolean[] closed) {
        return (android.database.Cursor)Proxy.newProxyInstance(SwipeQuoteChecks.class.getClassLoader(),new Class<?>[]{android.database.Cursor.class},(self,method,args)->switch(method.getName()) {
            case "getColumnIndex" -> List.of("msgId","msgSvrId","type","status","isSend","createTime","talker","content","imgPath","lvbuffer").indexOf((String)args[0]);case "getBlob" -> row[(int)args[0]];
            case "moveToFirst" -> true;case "getLong" -> ((Number)row[(int)args[0]]).longValue();case "getInt" -> ((Number)row[(int)args[0]]).intValue();case "getString" -> (String)row[(int)args[0]];
            case "close" -> {closed[0]=true;yield null;}default -> throw new AssertionError(method);
        });
    }
    private static void boundaries() throws Exception {
        try(var s=new Session()) {
            s.captureRuntime=true;s.set(ID,true);s.healthy();var host=field(s.runtime,s.runtime.getClass(),"host");
            var read=host.getClass().getMethod("messageById",long.class,String.class);boolean[] closed={false};
            Object[] row={91L,103L,1,0,0,1700000000123L,"room@chatroom","stored","","binary<msgsource><atuserlist>wxid_a</atuserlist></msgsource>tail".getBytes(java.nio.charset.StandardCharsets.UTF_8)};
            kh5.z.reader=(sql,args)->{check(sql.contains("FROM \"message\"")&&sql.contains("msgId=? AND talker=?")&&Arrays.equals(args,new String[]{"91","room@chatroom"}),"Source local-id partition query");return cursor(row,closed);};
            try {
                var value=(com.nice.mm.runtime.host.swipe.WeChatMessage)read.invoke(host,91L,"room@chatroom");check(value!=null&&value.msgId==91&&closed[0]&&value.getMsgSource().contains("<atuserlist>wxid_a</atuserlist>"),"Partition read and cursor ownership, source lvbuffer fallback without msgSource column");
                row[6]="other";closed[0]=false;check(read.invoke(host,91L,"room@chatroom")==null&&closed[0],"Talker mismatch rejected and cursor closed");row[6]="room@chatroom";
                var nativeRow=new com.tencent.mm.storage.e9();nativeRow.field_talker="room@chatroom";nativeRow.field_msgId=91;
                com.tencent.mm.storage.f9.byServerId=nativeRow;
                var lookup=host.getClass().getMethod("nativeMessageById",long.class,String.class);
                check(lookup.invoke(host,91L,"room@chatroom")==nativeRow,"Local partition row resolves via server ID, not sequence");
                nativeRow.field_msgId=92;
                check(lookup.invoke(host,91L,"room@chatroom")==null,"Mismatched native local ID rejected");
                nativeRow.field_msgId=91;nativeRow.field_talker="wrong";
                check(lookup.invoke(host,91L,"room@chatroom")==null,"Mismatched native chat rejected");
                int count=com.tencent.mm.pluginsdk.model.app.k0.xmlSent;
                check((boolean)host.getClass().getMethod("sendQuote",String.class,long.class,String.class)
                        .invoke(host,"room@chatroom",91L,"fixture") && com.tencent.mm.pluginsdk.model.app.k0.xmlSent==count+1,
                        "Confirmed quote reaches the profile-specific XML adapter once");
                nativeRow.field_talker="room@chatroom";
                var images=host.getClass().getMethod("getImages").invoke(host);
                var image=java.nio.file.Path.of(System.getProperty("nice.install.files"),"swipe-test-image.bin");
                java.nio.file.Files.writeString(image,"host bytes");
                l51.l0.image=image.toString();wb0.b.imagePath=image.toString();
                check(image.toString().equals(call(images,"resolveBestAvailablePath",new Class<?>[]{Object.class},nativeRow)),"Native picture path");
                check(image.toString().equals(call(images,"resolvePathToken",new Class<?>[]{String.class},"test-image")),"Native picture token fallback");
                check(java.nio.file.Files.readString(image).equals("host bytes"),"Source image intact");
                java.nio.file.Files.delete(image);
            } finally {kh5.z.reader=null;com.tencent.mm.storage.f9.byServerId=null;l51.l0.image="";wb0.b.imagePath="";}
            var files=host.getClass().getMethod("getFiles").invoke(host);
            var owner=files.getClass();var temp=owner.getDeclaredMethod("temporary",String.class,long.class,String.class);temp.setAccessible(true);
            var retained=new ArrayList<AutoCloseable>();
            try {
                for(int i=0;i<4;i++)retained.add((AutoCloseable)temp.invoke(files,"image",1024L,""));
                boolean rejected=false;try{temp.invoke(files,"image",1024L,"");}catch(InvocationTargetException expected){rejected=expected.getCause() instanceof RejectedExecutionException || expected.getCause() instanceof IllegalStateException;}
                check(rejected,"Per-kind disk capacity refuses fifth file");
            }finally{for(var entry:retained)entry.close();}
            java.util.function.BooleanSupplier empty=()->{try{return ((List<?>)field(files,owner,"entries")).isEmpty();}catch(Exception error){throw new AssertionError(error);}};
            for(int retry=0;retry<100&&!empty.getAsBoolean();retry++)Thread.sleep(2);check(empty.getAsBoolean(),"Capacity files deleted");
            var item=temp.invoke(files,"video",100L*1024*1024,"");boolean diskRejected=false;
            try{temp.invoke(files,"image",32L*1024*1024,"");}catch(InvocationTargetException expected){diskRejected=expected.getCause() instanceof RejectedExecutionException;}
            check(diskRejected,"Cross-kind 128MiB disk envelope enforced");((AutoCloseable)item).close();
            Handler.rejecting=true;try{check(!(boolean)call(field(s.runtime,s.runtime.getClass(),"resources"),"post",new Class<?>[]{String.class,Runnable.class},"rejected",(Runnable)()->{throw new AssertionError();}),"Rejected main queue returns false");}finally{Handler.rejecting=false;}
            var attached=new android.app.Activity();var view=new android.view.View(attached);
            var targetType=Class.forName("com.nice.mm.runtime.host.swipe.SwipeQuoteRuntime$QuoteTarget");var ctor=targetType.getDeclaredConstructor(String.class,long.class,Object.class);ctor.setAccessible(true);
            var fragment=new com.tencent.mm.ui.chatting.ChattingUIFragment();mainThread(()->invoke(fragment.getClass().getMethod("a1"),fragment,new Object[0],()->null));
            var message=new com.tencent.mm.storage.e9();message.field_type=1;message.field_content="late";message.field_msgId=91;message.field_talker="room@chatroom";
            var confirm=s.runtime.getClass().getDeclaredMethod("confirmSwipeRepeat",android.view.View.class,targetType);confirm.setAccessible(true);
            mainThread(()->confirm.invoke(s.runtime,view,ctor.newInstance("room@chatroom",91L,message)));var dialog=(android.app.AlertDialog)field(s.runtime,s.runtime.getClass(),"repeatConfirmation");
            view.failDetach=true;s.values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(),false);s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(),false);
            s.registry.apply(s.values,environment());Handler.drain();check(s.registry.states().get(ID).equals("FAILED"),"Failed UI detach remains owned");view.failDetach=false;s.errors.clear();s.apply();s.healthy();
            check(view.attaches.isEmpty()&&!dialog.isShowing(),"Explicit cleanup retry releases fingerprint row");
        }
        System.out.println("PASS partition, server ID and talker identity, cursor close, XML and both picture paths, file-kind/global disk refusal, main-queue refusal and failed fingerprint detach cleanup retry");
    }
    private static void deferredResourceFailures() throws Exception {
        try(var s=new Session()) {
            s.captureRuntime=true;s.set(ID,true);s.healthy();var host=field(s.runtime,s.runtime.getClass(),"host");
            var files=host.getClass().getMethod("getFiles").invoke(host);var owner=files.getClass();
            var fragment=new com.tencent.mm.ui.chatting.ChattingUIFragment();mainThread(()->invoke(fragment.getClass().getMethod("a1"),fragment,new Object[0],()->null));
            var voice=host.getClass().getMethod("getVoices").invoke(host);var send=voice.getClass().getDeclaredMethod("send",String.class,String.class,int.class);send.setAccessible(true);
            var source=java.nio.file.Path.of(System.getProperty("nice.install.files"),"failure-source.amr");java.nio.file.Files.write(source,new byte[]{35,33,65,77,82,10});
            try {
                v61.d1.failFinish=true;v61.d1.failRemove=true;
                check(!sendVoice(voice,send,source.toString(),1000),"Voice failure remains failure");
                var failedFile=java.nio.file.Path.of(System.getProperty("nice.install.files"),v61.d1.lastName);
                var cleanup=(com.nice.mm.core.lifecycle.TaskOwner)field(files,owner,"cleanupOwner");
                for(int retry=0;retry<100&&cleanup.size()!=0;retry++)Thread.sleep(2);
                check(java.nio.file.Files.exists(failedFile)&&((List<?>)field(files,owner,"rollbacks")).size()==1,"Host remove refusal retains rollback owner and bytes");
                v61.d1.failRemove=false;((AutoCloseable)files).close();
                for(int retry=0;retry<100&&java.nio.file.Files.exists(failedFile);retry++)Thread.sleep(2);
                check(!java.nio.file.Files.exists(failedFile),"Explicit close retries failed host removal");
            } finally {v61.d1.failFinish=false;v61.d1.failRemove=false;java.nio.file.Files.deleteIfExists(source);s.errors.clear();}
        }
        try(var s=new Session()) {
            s.captureRuntime=true;s.set(ID,true);s.healthy();var host=field(s.runtime,s.runtime.getClass(),"host");
            var files=host.getClass().getMethod("getFiles").invoke(host);var owner=files.getClass();
            var fragment=new com.tencent.mm.ui.chatting.ChattingUIFragment();mainThread(()->invoke(fragment.getClass().getMethod("a1"),fragment,new Object[0],()->null));
            var voice=host.getClass().getMethod("getVoices").invoke(host);var send=voice.getClass().getDeclaredMethod("send",String.class,String.class,int.class);send.setAccessible(true);
            var source=java.nio.file.Path.of(System.getProperty("nice.install.files"),"account-source.amr");java.nio.file.Files.write(source,new byte[]{35,33,65,77,82,10});
            try {
                int removed=v61.d1.removed;v61.d1.switchBeforeFinish=true;
                check(!sendVoice(voice,send,source.toString(),1000),"Account change during finish never uploads");
                check(s.recovery>0,"Account change requests production control recovery");
                var failedFile=java.nio.file.Path.of(System.getProperty("nice.install.files"),v61.d1.lastName);
                var cleanup=(com.nice.mm.core.lifecycle.TaskOwner)field(files,owner,"cleanupOwner");
                for(int retry=0;retry<100&&cleanup.size()!=0;retry++)Thread.sleep(2);
                check(v61.d1.removed==removed&&java.nio.file.Files.exists(failedFile)&&((List<?>)field(files,owner,"rollbacks")).size()==1,"Rollback cannot delete another account's host record");
                b41.y1.current="fixture-account";v61.d1.switchBeforeFinish=false;((AutoCloseable)files).close();
                for(int retry=0;retry<100&&java.nio.file.Files.exists(failedFile);retry++)Thread.sleep(2);
                check(!java.nio.file.Files.exists(failedFile)&&v61.d1.removed==removed+1,"Returning original account allows explicit cleanup retry");
            } finally {b41.y1.current="fixture-account";v61.d1.switchBeforeFinish=false;java.nio.file.Files.deleteIfExists(source);s.errors.clear();}
        }
        try(var s=new Session()) {
            s.captureRuntime=true;s.set(ID,true);s.healthy();var host=field(s.runtime,s.runtime.getClass(),"host");
            var files=host.getClass().getMethod("getFiles").invoke(host);var owner=files.getClass();APP.failUnregister=true;
            try {
                ((AutoCloseable)files).close();var cleanup=(com.nice.mm.core.lifecycle.TaskOwner)field(files,owner,"cleanupOwner");
                for(int retry=0;retry<100&&cleanup.size()!=0;retry++)Thread.sleep(2);
                check(!(boolean)owner.getMethod("cleanupComplete").invoke(files)&&APP.lifecycle.contains(files),"Failed platform unregister remains owned");
                APP.failUnregister=false;((AutoCloseable)files).close();
                for(int retry=0;retry<100&&!(boolean)owner.getMethod("cleanupComplete").invoke(files);retry++)Thread.sleep(2);
                check((boolean)owner.getMethod("cleanupComplete").invoke(files)&&!APP.lifecycle.contains(files),"Explicit retry releases listener and cleanup owner");
            } finally {APP.failUnregister=false;s.errors.clear();}
        }
        System.out.println("PASS failed voice remove retains retryable owner, account-switch rollback isolation, platform unregister failure retention and explicit cleanup retries");
    }
    public static void main(String[] args) throws Throwable {
        if (args.length == 1) {
            switch (args[0]) { case "quote-latency" -> { gestures(); quoteCompatibility(); } case "video" -> mediaPayloads(); case "voice-path" -> voiceOriginalPath(); case "voice-looper" -> confirmationAndVoice(); default -> throw new AssertionError(args[0]); }
            return;
        }
        contracts();sharing();lifecycle(); rollback(); gestures(); quoteCompatibility(); messagesAndFiles(); mediaPayloads(); confirmationAndVoice(); voiceOriginalPath(); voiceCancellation(); boundaries(); deferredResourceFailures();
    }
}
