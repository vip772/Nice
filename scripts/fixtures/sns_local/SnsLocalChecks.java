package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.core.feature.SnsFakeSettings.*;
import android.app.Application;
import android.content.ContentValues;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Handler;
import android.view.*;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.config.SnsFakeConfigProtocol;
import com.nice.mm.runtime.features.snsfake.SnsFakeFeature;
import com.nice.mm.runtime.host.*;
import com.nice.mm.runtime.host.snsfake.*;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.tencent.mm.plugin.sns.model.p4;
import com.tencent.mm.plugin.sns.storage.SnsInfo;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Real registry, resources, installers and config transaction. Only synthetic rows and UI doubles. */
public final class SnsLocalChecks {
    private static final String ACCOUNT = "fixture-account";
    private static final String[] IDS = {LIKE_ID, COMMENT_ID, FORWARD_ID};
    private static final HostCapability[] CAPS = {HostCapability.SNS_FAKE_LIKE, HostCapability.SNS_FAKE_COMMENT, HostCapability.SNS_FAKE_FORWARD};
    private static final int[] COUNTS = {11,14,11};
    private static boolean modern;
    private static FeatureEnvironment env;
    private static final AtomicInteger checks = new AtomicInteger();
    public static final AtomicInteger updates = new AtomicInteger();
    private static Map<String,Object> persisted;
    private static void expect(boolean ok,String why){checks.incrementAndGet();if(!ok)throw new AssertionError(why);}
    private static Class<?> type(String old,String current)throws Exception{return Class.forName(modern?current:old);}
    public static synchronized Bundle persist(Bundle request){
        var result=SnsFakeConfigProtocol.apply(persisted,SnsFakeConfigProtocol.decode(request));
        if(result!=null) persisted=result;
        var reply=new Bundle();reply.putBoolean("ok",result!=null);return reply;
    }
    private interface Body {Object run(Object[] args)throws Throwable;}
    private static Object dispatch(XposedInterface.Hooker hook,Method method,Object receiver,Object[] args,Body body)throws Throwable{
        expect(hook!=null,"missing "+method);int[] calls={0};
        var chain=(XposedInterface.Chain)Proxy.newProxyInstance(SnsLocalChecks.class.getClassLoader(),
                new Class<?>[]{XposedInterface.Chain.class},(self,m,v)->switch(m.getName()){
                    case "getThisObject"->receiver;case "getExecutable"->method;case "getArgs"->Arrays.asList(args);
                    case "proceed","proceedWith"->{expect(++calls[0]==1,"double proceed");yield body.run(v==null||v.length==0?args:(Object[])v[v.length-1]);}
                    default->throw new AssertionError(m);
                });
        return hook.intercept(chain);
    }
    private static Object fire(Method m,Object receiver,Object[] args,Body body)throws Throwable{
        return dispatch(nativeHooks.get(m),m,receiver,args,body);
    }
    public static SnsInfo detached(SnsInfo source){
        if(source==null)return null;
        try {
            var row=new SnsInfo();row.setSnsId(source.field_snsId);row.field_attrBuf=source.field_attrBuf.clone();
            row.timeline=source.timeline;var read=SnsInfo.class.getMethod("convertFrom",Cursor.class);
            if(nativeHooks.containsKey(read))fire(read,row,new Object[]{null},a->null);
            return row;
        }catch(Throwable error){throw new AssertionError(error);}
    }
    public static Cursor boundaries(){
        int[] pos={-1};
        return (Cursor)Proxy.newProxyInstance(SnsLocalChecks.class.getClassLoader(),new Class<?>[]{Cursor.class},(self,m,v)->switch(m.getName()){
            case "getColumnIndexOrThrow"->v[0].equals("snsId")?0:1;
            case "moveToNext"->++pos[0]<2;
            case "getLong"->(int)v[0]==0?(pos[0]==0?100L:300L):(pos[0]==0?10L:30L);
            case "close"->null;default->throw new AssertionError(m);
        });
    }
    private static final class Session implements AutoCloseable {
        final Application app=new Application();
        final List<Throwable> errors=new CopyOnWriteArrayList<>();
        final RuntimeServices services=new RuntimeServices(api(),errors::add);
        final ConfigSchema schema=ConfigSchema.standard();
        final Map<String,Object> cfg=new HashMap<>(schema.defaults());
        final FeatureRegistry registry=new FeatureRegistry(schema,services,"com.tencent.mm",errors::add);
        final Map<String,FeatureContext> contexts=new HashMap<>();
        Session()throws Exception{
            var caps=(HostCapabilities)field(services,RuntimeServices.class,"capabilities");
            caps.register(HostDomains.DIRECTORY,HostDirectory::new);
            for(var d:FeatureDefinitions.all())if(owns(d.id()))registry.register(d,c->{contexts.put(c.id(),c);SnsFakeFeature.install(c,app);});
        }
        void enable(int index,boolean state){cfg.put(keys(IDS[index]).enabled().id(),state);}
        void apply(){registry.apply(cfg,env);}
        void healthy(){if(!errors.isEmpty())throw new AssertionError(registry.states().toString(),errors.get(0));}
        void drain()throws Exception{
            var shared=(SharedTasks)field(services,RuntimeServices.class,"tasks");
            long end=System.nanoTime()+5_000_000_000L;
            while(true){
                Handler.drain();List<TaskOwner> owners;
                synchronized(shared){owners=((Map<?,?>)field(shared,SharedTasks.class,"owners")).values().stream().map(v->(TaskOwner)v).toList();}
                if(owners.stream().allMatch(v->v.size()==0)){Handler.drain();return;}
                if(System.nanoTime()>end)throw new AssertionError("workers still active");Thread.sleep(1);
            }
        }
        void releasedAll()throws Exception{
            expect(nativeHooks.isEmpty(),"hooks retained "+nativeHooks.keySet());
            expect(app.callbacks()==0&&Handler.pending()==0,"UI residue");
            expect(budget(services,RuntimeServices.class,"handles")==0&&budget(services,RuntimeServices.class,"ownedHandles")==0,"budget retained");
        }
        public void close()throws Exception{
            registry.close();drain();registry.close();services.close();releasedAll();
        }
    }
    static void menus(int mask)throws Throwable{
        var creator=new com.tencent.mm.plugin.sns.ui.listener.h1();var binder=new com.tencent.mm.plugin.sns.ui.listener.c();
        var view=new View(new android.app.Activity());var menu=new kj5.i4(view.getContext());
        var line=new com.tencent.mm.protocal.protobuf.TimeLineObject();line.Id="100";line.ContentDesc="synthetic";
        var content=type("pc5.da0","gd5.na0").getConstructor().newInstance();content.getClass().getField("e").setInt(content,2);
        line.getClass().getField("ContentObj").set(line,content);
        Method create=creator.getClass().getMethod("onCreateContextMenu",ContextMenu.class,View.class,ContextMenu.ContextMenuInfo.class);
        Method bind=binder.getClass().getMethod("e",View.class,String.class,line.getClass());
        int[] n={0};fire(create,creator,new Object[]{menu,view,null},a->{n[0]++;return fire(bind,binder,new Object[]{view,"100",line},b->null);});
        expect(n[0]==1&&menu.size()==Integer.bitCount(mask),"menu count "+mask+" got "+menu.size());
        int[] items={0x4e464c4b,0x4e46434d,0x4e464657};
        for(int i=0;i<3;i++)expect((menu.findItem(items[i])!=null)==((mask&(1<<i))!=0),"menu owner "+i);
        var error=new IllegalArgumentException();
        try{fire(create,creator,new Object[]{menu,view,null},a->{throw error;});throw new AssertionError("lost host error");}
        catch(IllegalArgumentException e){expect(e==error,"wrong error");}
    }
    static void lifecycle()throws Throwable{
        for(boolean reverse:new boolean[]{false,true})for(boolean closeReverse:new boolean[]{false,true})try(var s=new Session()){
            for(int cycle=0;cycle<20;cycle++){
                int mask=0;
                for(int step=0;step<3;step++){
                    int n=reverse?2-step:step;s.enable(n,true);mask|=1<<n;s.apply();s.healthy();
                    expect("ENABLED".equals(s.registry.states().get(IDS[n])),"admitted "+s.registry.states());
                    if(step==0)expect(nativeHooks.size()==COUNTS[n],"single targets "+n+" "+nativeHooks.size());
                    menus(mask);
                }
                expect(nativeHooks.size()==18,"combined physical "+nativeHooks.size());
                if(cycle==0){for(String id:IDS){var handles=(ResourceBudget)field(s.services,RuntimeServices.class,"handles");
                    var owned=(ResourceBudget)field(s.services,RuntimeServices.class,"ownedHandles");
                    System.out.println(id+" total="+handles.used(id)+" owned="+owned.used(id));}}
                var installed=attempts;s.cfg.put(ConfigSchema.LOGGING_ENABLED.id(),cycle%2==0);s.apply();expect(attempts==installed,"unrelated reinstall");
                for(int step=0;step<3;step++){
                    int n=closeReverse?2-step:step;s.enable(n,false);mask&=~(1<<n);s.apply();s.drain();s.apply();s.healthy();
                    if(mask!=0)menus(mask);
                }
                s.releasedAll();
            }
        }
    }
    static void refusal()throws Exception{
        for(int n=0;n<3;n++){
            try(var s=new Session()){
                s.enable(n,true);
                for(var key:List.of(CAPS[n],HostCapability.DIRECTORY)){
                    var caps=new HashSet<>(env.capabilities());caps.remove(key);
                    s.registry.apply(s.cfg,new FeatureEnvironment(env.profile(),caps));
                    expect(s.registry.states().get(IDS[n]).equals("UNSUPPORTED")&&s.contexts.isEmpty(),"missing "+key);
                }
                s.registry.apply(s.cfg,HostCapabilityManifest.environment(HostProfile.UNKNOWN));
                expect(s.contexts.isEmpty(),"unknown");
                var owned=(ResourceBudget)field(s.services,RuntimeServices.class,"ownedHandles");
                try(var full=owned.reserve(IDS[n],16)){
                    s.apply();expect(s.registry.states().get(IDS[n]).equals("FAILED"),"capacity");
                    expect(owned.used(IDS[n])==16&&nativeHooks.isEmpty(),"reservation");
                }
                s.errors.clear();s.apply();s.healthy();expect(nativeHooks.size()==COUNTS[n],"capacity retry");
            }
            for(int pos=1;pos<=COUNTS[n];pos++)try(var s=new Session()){
                attempts=0;failAt=pos;s.enable(n,true);
                try{s.apply();}finally{failAt=-1;}
                expect("FAILED".equals(s.registry.states().get(IDS[n])),"install failure "+n+"/"+pos);
                expect(nativeHooks.isEmpty(),"rollback");
            }
        }
        try(var s=new Session()){
            s.enable(0,true);s.apply();s.healthy();failUnhookTarget=type("im.t6","lm.t6").getMethod("p0");
            try{s.enable(0,false);s.apply();expect(!s.errors.isEmpty()&&nativeHooks.containsKey(failUnhookTarget),"retain failed handle");}
            finally{failUnhookTarget=null;}
            s.drain();s.apply();s.releasedAll();
        }
    }
    static void rows()throws Throwable{
        try(var s=new Session()){
            s.enable(0,true);s.enable(1,true);
            s.cfg.put(LIKE_ENTRIES.id(),"{\"fixture-account\":{\"100\":{\"likes\":[{\"id\":\"alice\",\"name\":\"A\"}]}}}");
            s.cfg.put(COMMENT_ENTRIES.id(),"{\"fixture-account\":{\"100\":{\"comments\":[{\"id\":\"c\",\"author\":\"bob\",\"name\":\"B\",\"text\":\"local\",\"time\":1000}]}}}");
            s.apply();s.healthy();var store=p4.store;var row=new SnsInfo();row.setSnsId(100);store.rows.put(100L,row);
            var model=type("im.t6","lm.t6").getConstructor().newInstance();var read=model.getClass().getMethod("p0");
            model.getClass().getField("id").setLong(model,100L);byte[] raw={8,1};
            byte[] bytes=(byte[])fire(read,model,new Object[]{},a->raw);
            var wire=SnsWire.parse(bytes);expect(wire.number(7)==1&&wire.number(10)==1,"display both");
            expect(Arrays.equals(row.field_attrBuf,raw),"in-memory overlay wrote storage");
            var copy=detached(row);expect(SnsWire.parse(copy.field_attrBuf).number(7)==1,"convertFrom");
            var scalar=com.tencent.mm.plugin.sns.model.h6.class.getMethod(modern?"o":"m",SnsInfo.class,int.class,String.class,long.class,String.class,boolean.class,int.class);
            var codec=new FakeInteractionCodec(()->1000L);int fake=codec.commentNodeId("c");
            for(long id:new long[]{fake,Integer.toUnsignedLong(fake),123L}){
                int[] calls={0};fire(scalar,null,new Object[]{row,1,"bob",id,"",false,0},a->{calls[0]++;return null;});
                expect(calls[0]==(id==123?1:0),"reply guard");
            }
            var node=type("pc5.uf6","gd5.mg6");var action=type("lj4.a","ek4.a");
            for(String name:List.of(modern?"n":"o","r")){
                var reply=com.tencent.mm.plugin.sns.model.h6.class.getMethod(name,SnsInfo.class,int.class,action,node,boolean.class,int.class,int.class);
                for(String author:List.of("bob","other")){
                    var entry=new FakeEntry(List.of(),List.of(new FakeComment("c",author,"B","local",1000L)),List.of(),List.of());
                    byte[] encoded=codec.merge(raw,entry,entry,false,true);
                    // Known fixture: source field 1, four one-byte counts, then field 12.
                    expect(encoded[10]==98&&encoded[11]==encoded.length-12,"comment wire layout");
                    var value=node.getConstructor().newInstance();node.getField("wire").set(value,Arrays.copyOfRange(encoded,12,encoded.length));
                    var result=fire(reply,null,new Object[]{row,1,null,value,false,0,0},a->value);
                    expect(author.equals("bob")?result==null:result==value,"reply node author identity");
                }
            }
            var stored=store.getClass().getMethod(modern?"l5":"x4",long.class,SnsInfo.class);
            fire(stored,store,new Object[]{100L,row},a->false);s.drain();expect(store.d.attempts==0,"failed write observed");
            fire(stored,store,new Object[]{100L,row},a->true);s.drain();s.healthy();
            wire=SnsWire.parse(row.field_attrBuf);expect(wire.number(7)==1&&wire.number(10)==1,"shared CAS bytes");
            expect(updates.get()>=2&&store.notifications>=2,"post write update");
            var old=nativeHooks.get(read);
            var account=type("b41.y1","w41.z1").getField("current");account.set(null,"other");
            try{expect(fire(read,model,new Object[]{},a->raw)==raw,"foreign account display");}
            finally{account.set(null,ACCOUNT);}
            s.registry.close();s.drain();s.registry.close();
            expect(dispatch(old,read,model,new Object[]{},a->raw)==raw,"stale display");
        }
    }
    static void protections()throws Throwable{
        try(var s=new Session()){
            s.cfg.put(FORWARD_IDS.id(),"{\"fixture-account\":{\"101\":{},\"102\":{}}}");
            persisted=new HashMap<>(s.cfg);s.apply();s.healthy();
            expect(nativeHooks.size()==4&&LocalPostIds.contains(ACCOUNT,101L),"restart records without menu");
            var row=new SnsInfo();row.setSnsId(101);row.field_sourceType=7;p4.store.rows.put(101L,row);
            var remove=SnsInfo.class.getMethod("removeSourceFlag",int.class);
            fire(remove,row,new Object[]{7},a->{row.removeSourceFlag((int)a[0]);return null;});
            expect(row.field_sourceType==6,"preserve local source only");
            var owner=type("gk4.a0","zk4.a0").getConstructor().newInstance();var field=owner.getClass().getField("a");
            field.getType().getField("id").setLong(field.get(owner),101);
            var delete=owner.getClass().getMethod("a",boolean.class,String.class);
            fire(delete,owner,new Object[]{true,""},a->{throw new AssertionError("native deletion of local post");});s.drain();s.healthy();
            expect(!LocalPostIds.contains(ACCOUNT,101)&&!p4.store.rows.containsKey(101L),"local removal");
            int[] count={0};fire(delete,owner,new Object[]{true,""},a->{count[0]++;return null;});expect(count[0]==1,"real post preserved");
            var old=new com.tencent.mm.plugin.sns.ui.listener.w();old.a=new View(new android.app.Activity());
            var byLocal=p4.store.getClass().getMethod(modern?"I2":"u2",String.class);
            var local=new SnsInfo();local.localid=77;local.setSnsId(102L);p4.store.rows.put(102L,local);
            var real=new SnsInfo();real.localid=102;real.setSnsId(988L);
            for(String key:List.of(real.getLocalid(),"ad_table_102")){
                old.a.setTag(key);var original=key.startsWith("ad_")?local:real;int[] calls={0};
                fire(old.getClass().getMethod("a",boolean.class,String.class),old,new Object[]{true,""},a->{
                    expect(fire(byLocal,p4.store,new Object[]{key},b->{calls[0]++;return original;})==original,"ordinary/ad row identity");return null;
                });
                s.drain();expect(calls[0]==1&&LocalPostIds.contains(ACCOUNT,102),"row number collision, one host lookup");
            }
            old.a.setTag(local.getLocalid());
            var failure=new IllegalArgumentException("native lookup");
            try {
                fire(old.getClass().getMethod("a",boolean.class,String.class),old,new Object[]{true,""},a->
                    fire(byLocal,p4.store,new Object[]{old.a.getTag()},b->{throw failure;}));
                throw new AssertionError("lost lookup exception");
            } catch(IllegalArgumentException error){expect(error==failure,"original lookup failure");}
            expect(fire(byLocal,p4.store,new Object[]{old.a.getTag()},b->local)==local,"failed scope cleared");
            fire(old.getClass().getMethod("a",boolean.class,String.class),old,new Object[]{true,""},a->{
                expect(fire(byLocal,p4.store,new Object[]{old.a.getTag()},b->null)==null&&LocalPostIds.contains(ACCOUNT,102),"empty lookup");
                expect(fire(byLocal,p4.store,new Object[]{"sns_table_88"},b->local)==local,"different row unaffected");
                expect(fire(byLocal,p4.store,new Object[]{old.a.getTag()},b->real)==real,"ordinary post unaffected");
                expect(fire(byLocal,p4.store,new Object[]{old.a.getTag()},b->local)==null,"stop only matched native removal");
                return null;
            });
            expect(fire(byLocal,p4.store,new Object[]{old.a.getTag()},b->local)==local,"lookup scope cleared");
            s.drain();s.healthy();expect(!LocalPostIds.contains(ACCOUNT,102),"legacy local id removal");
        }
    }
    static void createAndRollback()throws Exception{
        var ids=new HashSet<Long>();var owner=new FakeForwardNative[1];var errors=new ArrayList<Throwable>();
        var schema=ConfigSchema.standard();var values=new HashMap<String,Object>(schema.defaults());values.put(FORWARD_ENABLED.id(),true);
        try(var services=new RuntimeServices(api(),errors::add);var registry=new FeatureRegistry(schema,services,"com.tencent.mm",errors::add)){
            var d=FeatureDefinitions.all().stream().filter(f->f.id().equals(FORWARD_ID)).findFirst().orElseThrow();
            registry.register(d,c->{owner[0]=new FakeForwardNative(c,SnsLocalChecks.class.getClassLoader(),()->ACCOUNT,()->ids,
                id->{ids.add(id);return kotlin.Unit.INSTANCE;},id->{ids.remove(id);return kotlin.Unit.INSTANCE;});
                owner[0].installProtections();});
            registry.apply(values,env);expect(errors.isEmpty(),"writer install "+errors);
            var source=new SnsInfo();source.setSnsId(100L);source.timeline.ContentDesc="original";p4.store.rows.put(100L,source);
            p4.store.failInsert=true;
            try{owner[0].create(100L,"local",20000L);throw new AssertionError("insert error lost");}
            catch(IllegalStateException expected){expect(ids.isEmpty()&&p4.store.rows.size()==1,"registration rollback");}
            finally{p4.store.failInsert=false;}
            long id=owner[0].create(100L,"local",20000L);var saved=p4.store.rows.get(id);
            expect(id>100&&id<300&&ids.contains(id)&&saved.field_sourceType==6,"synthetic ID and ownership");
            expect(saved.field_createTime==20&&ACCOUNT.equals(saved.user)&&"local".equals(saved.timeline.ContentDesc),"local clone");
            expect(source.timeline.ContentDesc.equals("original")&&source.field_snsId==100L,"source unchanged");
            p4.store.failDelete=true;expect(!owner[0].delete(id)&&ids.contains(id),"retain failed deletion");
            p4.store.failDelete=false;expect(owner[0].delete(id)&&ids.isEmpty()&&p4.store.rows.size()==1,"retry and verify removal");
            expect(!owner[0].delete(100L)&&p4.store.rows.containsKey(100L),"ordinary post kept");
            registry.close();expect(nativeHooks.isEmpty()&&errors.isEmpty(),"writer shutdown");
        }
    }
    public static void main(String[] args)throws Throwable{
        Files.createDirectories(Path.of(System.getProperty("nice.install.files")));
        modern=args[0].equals("3220");var profile=modern?HostProfile.V8080_3220:HostProfile.V8078_3180;
        env=HostCapabilityManifest.environment(profile);
        if(modern&&args[1].equals("candidate")){
            var caps=new HashSet<>(env.capabilities());caps.addAll(List.of(CAPS));env=new FeatureEnvironment(profile,caps);
        }
        expect(!modern||!env.supports(HostCapability.LEGACY_CONTRACTS),"legacy not granted");
        lifecycle();refusal();rows();protections();createAndRollback();
        expect(com.tencent.mm.modelbase.r1.sent.isEmpty(),"no sends");
        System.out.println("PASS "+profile+" "+args[1]+" local-only, 80 lifecycle cycles, 36 install failures, limits, menu, CAS, replies, creation rollback, deletion, zero sends; checks="+checks);
    }
}
