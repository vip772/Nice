package com.nice.mm.runtime;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.securemessage.SecureMessageFeature;
import java.lang.reflect.*;
import java.util.*;
import com.tencent.mm.storage.e9;

/** Real installers, registry, policy and sharing manager; Android/native/host bodies are doubles. */
public final class SecureMessageChecks {
    private static int assertions;
    private static final String ID = SecureMessageSettings.ID;
    private static final ConfigSchema SCHEMA = ConfigSchema.standard();
    private static final FeatureDefinition DEF = FeatureDefinitions.all().stream()
            .filter(d -> d.id().equals(ID)).findFirst().orElseThrow();
    @FunctionalInterface interface Work { Object run() throws Throwable; }
    static void check(boolean value, String message) {
        assertions++; if (!value) throw new AssertionError(message);
    }
    static e9 message(int type, int direction) {
        e9 m=new e9();m.field_type=type;m.field_isSend=direction;
        m.G="<msgsource><uuid>original</uuid></msgsource>";return m;
    }
    static boolean marked(e9 m) { return SecureMessageSource.containsMarker(m.G); }
    static class Call implements FeatureInvocation {
        final Object receiver; final Object[] arguments; final Work work; boolean proceeded;
        Object result;
        Call(Object r,Object[] a,Work w){receiver=r;arguments=a;work=w;}
        public Object receiver(){return receiver;}
        public Object argument(int n){return arguments[n];}
        public int argumentCount(){return arguments.length;}
        public void argument(int n,Object v){arguments[n]=v;}
        public Object result(){return result;}
        public Object proceed() throws Throwable {
            check(!proceeded,"host at most once");proceeded=true;return result=work.run();
        }
        public Object proceedWith(Object r,Object[] a) throws Throwable {
            check(r==receiver && a.length==arguments.length,"unchanged receiver");
            System.arraycopy(a,0,arguments,0,a.length);return proceed();
        }
    }
    static final class Resources implements FeatureResources {
        final Map<Executable,FeatureInterceptor> hooks=new LinkedHashMap<>();
        final ResourceBudget handles = new ResourceBudget(Map.of(ID,15L));
        final List<Throwable> errors=new ArrayList<>();
        int installs,failAt; boolean failClose;
        public TaskOwner tasks(String f,java.util.function.Consumer<Throwable> e){throw new AssertionError("no tasks");}
        public <K,V> BudgetCache<K,V> cache(String f){throw new AssertionError("no caches");}
        public AutoCloseable own(String f,AutoCloseable h){throw new AssertionError("no retained owners");}
        public AutoCloseable observe(Executable m,String f,java.util.function.Consumer<Executable> c){throw new AssertionError();}
        public AutoCloseable modify(Executable m,String f,FeatureInterceptor c) throws Exception {
            AutoCloseable permit=handles.reserve(f,1);
            if (++installs==failAt) {permit.close();throw new IllegalStateException("fixture installation");}
            check(hooks.putIfAbsent(m,c)==null,"unique target");
            return () -> {if(failClose)throw new IllegalStateException("fixture unhook");hooks.remove(m);permit.close();};
        }
        Object invoke(Class<?> owner,String name,Object receiver,Work nativeWork,Object... args) throws Throwable {
            var target=hooks.keySet().stream().filter(x->x.getDeclaringClass()==owner && x.getName().equals(name))
                    .findFirst().orElse(null);
            return target==null?nativeWork.run():hooks.get(target).invoke(new Call(receiver,args,nativeWork));
        }
        void insert(e9 m) throws Throwable {invoke(com.tencent.mm.storage.f9.class,"Bb",null,()->1L,m,false);}
    }
    static FeatureRegistry registry(Resources resources) {
        FeatureRegistry registry=new FeatureRegistry(SCHEMA,resources,"com.tencent.mm",resources.errors::add);
        registry.register(DEF,c->SecureMessageFeature.install(c,new android.app.Application()));return registry;
    }
    static Map<String,Object> config(int bits) {
        Map<String,Object> values=new HashMap<>(SCHEMA.defaults());int n=0;
        for(var key:SecureMessageSettings.ALL_SETTINGS)values.put(key.id(),(bits&(1<<n++))!=0);
        return values;
    }
    static void catalog() {
        var entry = DEF.catalogEntry();
        check("反安全消息".equals(SecureMessageSettings.ANTI_TITLE), "secondary switch label");
        check(FeatureCatalog.search("反安全消息").equals(List.of(entry)), "unique search result for renamed switch");
        check(entry.title().equals("安全信息") && entry.route().equals("secure-message"), "parent and route unchanged");
        check(SecureMessageSettings.ANTI.id().equals("secure_message.anti"), "existing preference key");
        check(!FeatureCatalog.search("链接").contains(entry), "retired link keyword");
        check(SecureMessageSettings.SEND_TYPES.stream().map(k -> k.id()).toList().equals(List.of(
                "secure_message.text", "secure_message.image", "secure_message.video", "secure_message.emoji")),
                "four selectable types, legacy key is storage only");
        var saved = Map.of("secure_message.anti", true);
        check(FeatureCatalog.enabled(SCHEMA, saved).stream().filter(e -> e.id().equals(ID)).toList()
                .equals(List.of(entry)), "saved secondary switch retains the same enabled entry");
    }
    static void xml() throws Exception {
        for(String original:List.of("","<msgsource/>","<msgsource a='1'><uuid>x</uuid><unknown>z</unknown></msgsource>",
                "<MSGSOURCE><SEC_MSG_NODE id='u'><uuid>v</uuid><sfn>0</sfn><sfn-extra>keep</sfn-extra></SEC_MSG_NODE></MSGSOURCE>",
                "<uuid>bare</uuid>","<msgsource>")) {
            String next=SecureMessageSource.addMarker(original);
            check(SecureMessageSource.containsMarker(next),"marker detected");
            check(next.equals(SecureMessageSource.addMarker(next)),"idempotent merge");
            if(original.contains("uuid"))check(next.contains("<uuid>"),"UUID retained");
            if(original.contains("sfn-extra"))check(next.contains("<sfn-extra>keep</sfn-extra>"),"unknown policy node retained");
            check(!SecureMessageSource.hasNode(SecureMessageSource.stripMarker(next)),"strip");
        }
        String duplicated="<msgsource>"+SecureMessageSource.SEC_XML+"<uuid>x</uuid>"+SecureMessageSource.SEC_XML+"</msgsource>";
        check(SecureMessageSource.stripMarker(duplicated).equals("<msgsource><uuid>x</uuid></msgsource>"),"strip duplicate nodes");
        String huge="x".repeat(SecureMessageSource.MAX_SOURCE+1);
        check(SecureMessageSource.addMarker(huge)==huge && SecureMessageSource.stripMarker(huge)==huge,"overlimit unchanged");
        check(SecureMessageSource.stripMarker(null)==null,"null strip");
        for(boolean backup:List.of(false,true))for(int bits=0;bits<128;bits++){
            var v=config(bits);var round=ConfigCodec.decode(SCHEMA,ConfigCodec.encode(SCHEMA,v,backup),backup);
            for(var key:SecureMessageSettings.ALL_SETTINGS)check(v.get(key.id()).equals(round.get(key.id())),"config roundtrip");
        }
        for(var key:SecureMessageSettings.ALL_SETTINGS)check(!((Boolean)key.defaultValue()) && key.backupPolicy()==BackupPolicy.INCLUDE,"default off and backup");
    }
    // Inspect the wrapper at handoff, independently of the row, prepare and inner encoder callbacks.
    static void media(Resources r, int bits, boolean modern) throws Throwable {
        boolean image = (bits & 9) == 9, video = (bits & 17) == 17, emoji = (bits & 65) == 65;
        var pack = com.tencent.mm.modelbase.m.class.getDeclaredMethod("toProtoBuf");
        check(r.hooks.containsKey(pack) == (image || video || emoji), "only selected media install packer");
        String source = "<msgsource><sec_msg_node><uuid>original</uuid></sec_msg_node>"
                + "<atuserlist>alice</atuserlist></msgsource>";
        String marked = SecureMessageSource.addMarker(source);
        var wrapper = new com.tencent.mm.modelbase.m();
        com.tencent.mm.protobuf.e pb = modern ? new gd5.o37() : new pc5.v27();
        pb.source = source;
        wrapper.a = pb;
        byte[] result = {3};
        check(result == r.invoke(wrapper.getClass(), "toProtoBuf", wrapper, () -> {
            check((image ? marked : source).equals(pb.source), "PB3 before native sizing");
            return result;
        }), "native result retained");
        var bodies = modern ? List.of(new gd5.ut(), new gd5.a47())
                : List.of(new pc5.ot(), new pc5.h37(), new pc5.q76());
        for (var body : bodies) {
            boolean cdn = body instanceof gd5.ut || body instanceof pc5.ot;
            var field = body.getClass().getField(cdn ? "i" : body instanceof pc5.q76 ? "p" : "t");
            field.set(body, source);
            wrapper.a = body;
            r.invoke(wrapper.getClass(), "toProtoBuf", wrapper, () -> {
                check(((cdn ? image : video) ? marked : source).equals(field.get(body)), "typed request before size");
                return result;
            });
        }
        if (modern) {
            var batch = new gd5.c37();
            var entry = new gd5.el0(); entry.p = source; batch.e.add(entry); wrapper.a = batch;
            r.invoke(wrapper.getClass(), "toProtoBuf", wrapper, () -> {
                check((emoji ? marked : source).equals(entry.p), "3220 selected emoji batch"); return result;
            });
        } else {
            var batch = new pc5.h27();
            var entry = new pc5.kk0(); entry.p = source; batch.e.add(entry); wrapper.a = batch;
            r.invoke(wrapper.getClass(), "toProtoBuf", wrapper, () -> {
                check((emoji ? marked : source).equals(entry.p), "3180 selected emoji batch"); return result;
            });
        }
        var other = new com.tencent.mm.protobuf.e(); other.source = source; wrapper.a = other;
        r.invoke(wrapper.getClass(), "toProtoBuf", wrapper, () -> result);
        check(other.source == source, "unrelated payload untouched");
    }

    static void installer() throws Throwable {
        for(int bits=0;bits<128;bits++){
            Resources r=new Resources();var registry=registry(r);var cfg=config(bits);registry.apply(cfg,3180);
            check(r.errors.isEmpty(),"all switch combinations install: "+r.errors);
            boolean master=(bits&1)!=0,anti=(bits&2)!=0;
            int[] types={1,3,43,49,47};
            for(int n=0;n<5;n++){
                e9 m=message(types[n],1);if(types[n]==49)m.field_content="<msg><appmsg><type>5</type></appmsg></msg>";
                r.insert(m);check(marked(m)==(master && types[n]!=49 && (bits&(1<<(n+2)))!=0),"per-type selection");
            }
            if (bits == 33) check(r.hooks.isEmpty(), "legacy link alone installs no sender");
            media(r, bits, false);
            e9 inbound=message(1,0);inbound.G=SecureMessageSource.addMarker(inbound.G);r.insert(inbound);
            check(marked(inbound)!=anti,"independent incoming strip");
            for(String body:List.of("<appmsg><type>6</type><refermsg><type>5</type></refermsg></appmsg>",
                    "<appmsg><type>2000</type></appmsg>")){
                e9 m=message(49,1);m.field_content=body;r.insert(m);check(!marked(m),"not file/payment/quoted link");
            }
            registry.close();check(r.hooks.isEmpty() && r.handles.used()==0,"close releases all");
        }
        Resources r=new Resources();var registry=registry(r);var all=config(127);registry.apply(all,3180);
        check(r.hooks.size()==15 && r.handles.used()==15,"15 selected hooks, exact handle bound");
        try{r.handles.reserve(ID,1);throw new AssertionError("overlimit accepted");}catch(java.util.concurrent.RejectedExecutionException expected){assertions++;}
        for(var entry:r.hooks.entrySet()){
            Method m=(Method)entry.getKey();String owner=m.getDeclaringClass().getName();
            if(m.getName().equals("op")){
                Object request=m.getDeclaringClass().getConstructor().newInstance();
                entry.getValue().invoke(new Call(request,new Object[]{1,new Object[0]},()->0));
                String field=owner.equals("pc5.ot")?"i":owner.equals("pc5.h37")?"t":"p";
                check(SecureMessageSource.containsMarker((String)m.getDeclaringClass().getField(field).get(request)),"size/write source");
            }
        }
        pc5.v27 pb=new pc5.v27();r.invoke(com.tencent.mm.protobuf.e.class,"computeSize",pb,()->0);
        check(SecureMessageSource.containsMarker(pb.source),"PB3 index9 before sizing");
        var coroutine=new oa0.d();r.invoke(oa0.d.class,"invokeSuspend",coroutine,()->null,(Object)null);
        check(SecureMessageSource.containsMarker(coroutine.f.d.f),"image prepare");
        for(int i=0;i<20;i++){
            var next=config(1|4);registry.apply(next,3180);check(r.hooks.size()==3,"text reconfigure");
            var captured=r.hooks.values().iterator().next();registry.apply(config(0),3180);
            check(r.hooks.isEmpty(),"all-off after reconfigure");
            e9 late=message(1,1);captured.invoke(new Call(late,new Object[]{late,false},()->1L));check(!marked(late),"late guard");
            registry.apply(all,3180);
        }
        var msg=message(1,0);msg.G=SecureMessageSource.addMarker(msg.G);msg.s2=new com.tencent.mm.storage.c9();
        String old=msg.G;Object parsed=msg.s2;var tag=new com.tencent.mm.ui.chatting.viewitems.ps();tag.message=msg;
        var view=new android.view.View();view.setTag(tag);RuntimeException failure=new RuntimeException("native fixture");
        try{r.invoke(com.tencent.mm.ui.chatting.viewitems.o0.class,"a",new com.tencent.mm.ui.chatting.viewitems.o0(),()->{
            check(!marked(msg)&&msg.s2==null,"native menu sees stripped source");throw failure;},new kj5.i4(),view,null);
            throw new AssertionError("native failure swallowed");
        }catch(RuntimeException actual){check(actual==failure,"native failure unchanged");}
        check(old.equals(msg.G)&&parsed==msg.s2,"menu finally restores both fields");
        registry.close();
        for(int position=1;position<=15;position++){
            Resources f=new Resources();f.failAt=position;var reg=registry(f);reg.apply(all,3180);
            check(!f.errors.isEmpty() && f.hooks.isEmpty()&&f.handles.used()==0,"partial install rollback "+position);reg.close();
        }
        Resources f=new Resources();var reg=registry(f);reg.apply(all,3180);f.failClose=true;reg.apply(config(0),3180);
        check(f.handles.used()==15,"failed unhook remains charged");int installs=f.installs;reg.apply(all,3180);
        check(f.installs==installs,"cannot bypass old cleanup debt");f.failClose=false;reg.close();
        check(f.handles.used()==0,"unhook retry");
        Resources unsupported=new Resources();var ur=registry(unsupported);ur.apply(all,new FeatureEnvironment(HostProfile.V8080_3220,Set.of()));
        check(unsupported.hooks.isEmpty(),"3220 denied");ur.close();
    }
    static void sharing() throws Throwable {
        Method builder=vu1.d1.class.getDeclaredMethod("a",e9.class);
        Method encoder=pc5.kk0.class.getDeclaredMethod("op",int.class,Object[].class);
        for(Method method:List.of(builder,encoder))for(boolean reverse:List.of(false,true)){
            ResourceBudget quota=new ResourceBudget(Map.of(ID,1L,"mention_extension",1L));
            Map<Executable,FeatureInterceptor> physical=new HashMap<>();List<Throwable> errors=new ArrayList<>();
            boolean[] failClose={false};
            SharedChatBindings shared=new SharedChatBindings((m,c)->{physical.put(m,c);return ()->{
                if(failClose[0])throw new IllegalStateException("native cleanup");physical.remove(m);};},quota,errors::add,
                SharedMessageSourceTargets::accepts,2,SharedMessageSourceTargets::order);
            for(int round=0;round<20;round++){
                Map<String,AutoCloseable> leases=new HashMap<>();
                for(String owner:reverse?List.of(ID,"mention_extension"):List.of("mention_extension",ID)){
                    leases.put(owner,shared.subscribe(method,owner,call->{
                        if(method==builder){String v=(String)call.proceed();return owner.equals(ID)?SecureMessageSource.addMarker(v):MentionPolicy.merge(v,List.of("alice"));}
                        pc5.kk0 request=(pc5.kk0)call.receiver();
                        request.p=owner.equals(ID)?SecureMessageSource.addMarker(request.p):MentionPolicy.merge("<msgsource></msgsource>",List.of("alice"));
                        return call.proceed();
                    }));
                }
                pc5.kk0 req=new pc5.kk0();req.p="<msgsource></msgsource>";
                Object result=physical.get(method).invoke(new Call(method==builder?new vu1.d1():req,
                    method==builder?new Object[]{message(47,1)}:new Object[]{0,new Object[0]},()->method==builder?"<msgsource></msgsource>":0));
                String combined=method==builder?(String)result:req.p;
                check(SecureMessageSource.containsMarker(combined)&&MentionPolicy.users(combined).equals(List.of("alice")),"secure/mention combined native source");
                check(physical.size()==1&&quota.used()==2,"one physical, two subscriptions");
                leases.get(reverse?ID:"mention_extension").close();check(physical.size()==1&&quota.used()==1,"independent close");
                var last=leases.get(reverse?"mention_extension":ID);
                if(round==19){failClose[0]=true;try{last.close();throw new AssertionError();}catch(IllegalStateException expected){assertions++;}
                    check(quota.used()==1,"shared failed unhook charged");failClose[0]=false;}
                last.close();check(physical.isEmpty()&&quota.used()==0,"shared close/retry");
            }
            check(errors.isEmpty(),"shared callback errors");
        }
        Method menu=com.tencent.mm.ui.chatting.viewitems.o0.class.getDeclaredMethod("a",kj5.i4.class,android.view.View.class,android.view.ContextMenu.ContextMenuInfo.class);
        check(SharedForwardTargets.accepts(menu,ID),"secure exact menu target");
        check(SharedForwardTargets.order(menu,ID)>SharedForwardTargets.order(menu,"message_forward"),"native-only menu scope");
        check(!SharedMessageSourceTargets.accepts(builder,"script_plugins"),"unknown owner denied");
    }
    public static void main(String[] args) throws Throwable {
        catalog();
        xml();
        installer();
        sharing();
        SecureMessage3220Checks.run();
        System.out.println("PASS secure message " + assertions
                + " assertions; production policy/installer/registry/shared manager; explicit Android/host/native doubles");
    }
}
