package com.nice.mm.runtime.host.media;

import static com.nice.mm.runtime.MediaFeatureChecks.*;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.runtime.RuntimeServices;
import com.nice.mm.runtime.MediaFeatureChecks;
import com.nice.mm.runtime.host.*;
import com.tencent.mm.storage.e9;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Production cache metadata/parser/store/native submission; only native/Android bodies are fixtures. */
public final class MediaCacheChecks {
    private static Object field(Object owner,String name) throws Exception {var f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);}
    private static final class Probe implements AutoCloseable {
        final Session session=new Session();CacheStore store;NativeMediaCache nativeCache;
        Probe() throws Exception {
            // A separate registry uses the real context/budgets for direct worker-boundary checks.
            var registry=new FeatureRegistry(session.schema,session.services,"com.tencent.mm",session.errors::add);
            var d=FeatureDefinitions.all().stream().filter(v->v.id().equals("auto_cache")).findFirst().orElseThrow();
            registry.register(d,c->{store=new CacheStore(c,APP.getClassLoader());nativeCache=new NativeMediaCache(store,APP.getClassLoader());});
            session.values.put("auto_cache.enabled",true);registry.apply(session.values,3180);this.registry=registry;
            check(store!=null,"Cache worker adapter installed");
        }
        final FeatureRegistry registry;
        public void close() throws Exception {registry.close();session.close();}
    }
    private static CacheMessage msg(int type,String body) {return new CacheMessage(7,77,"room@chatroom",type,0,body,"video-name");}
    private static void parser() {
        check(msg(3,"").accepts("media")&&msg(43,"").accepts("media_pdf"),"Photo/video modes");
        check(!new CacheMessage(1,2,"peer",3,1,"","").accepts("all"),"Outgoing ignored");
        check(msg(49,"member:\n<msg><type>6</type><fileext>PDF</fileext></msg>").accepts("media_pdf"),"Group XML/PDF");
        check(!msg(49,"<type>5</type><filename>x.pdf</filename>").accepts("all"),"Link not treated as file");
        check(msg(49,"<filename>x.PdF</filename>").accepts("media_pdf"),"Missing subtype uses filename");
        check(msg(49,"<type>6</type><title><![CDATA[x.pdf]]></title>").accepts("media_pdf"),"CDATA title fallback");
        check(!msg(49,"<type>6</type><fileext>docx</fileext>").accepts("media_pdf"),"PDF mode excludes documents");
        check(!msg(49,"<type>6</type><fileext>pdf</fileext>").accepts("media"),"Media excludes all files");
        check(CacheMessage.tag("<title>first.txt</title><TITLE><![CDATA[ spaced.pdf ]]></TITLE>","title").equals(" spaced.pdf "),"Source CDATA-first semantics and case");
        check(CacheMessage.tag("<type attr='x'>6</type>","type").isEmpty(),"Source exact tag boundary");
        check(CacheMessage.normalize(0x1000003)==3&&CacheMessage.normalize(10002)==10002,"Packed native type normalization");
        System.out.println("PASS original media mode, group prefix, filename/CDATAs, XML boundary and packed type behavior");
    }
    private static Cursor row(Object...values) {
        boolean[] moved={false};
        return (Cursor)Proxy.newProxyInstance(MediaCacheChecks.class.getClassLoader(),new Class<?>[]{Cursor.class},(self,m,args)->switch(m.getName()) {
            case "moveToFirst" -> values.length>0;
            case "moveToNext" -> {boolean next=!moved[0]&&values.length>0;moved[0]=true;yield next;}
            case "getLong" -> ((Number)values[(Integer)args[0]]).longValue();
            case "getInt" -> ((Number)values[(Integer)args[0]]).intValue();
            case "getString" -> (String)values[(Integer)args[0]];
            case "isNull" -> values[(Integer)args[0]]==null;
            case "close" -> null;
            default -> throw new AssertionError(m);
        });
    }
    private static e9 stored(int type,long local,long server) {var value=new e9();value.field_msgId=local;value.field_msgSvrId=server;value.field_talker="room@chatroom";value.field_type=type;value.field_content="<type>6</type><title>report.pdf</title>";value.field_imgPath="video-name";return value;}
    private static void storeAndNative() throws Exception {
        try(var p=new Probe()) {
            int[] localReads={0};var value=stored(49,7,77);com.tencent.mm.storage.f9.messages.put(77L,value);com.tencent.mm.storage.f9.reads=0;
            com.tencent.mm.storage.f9.tableByTalker.put("room@chatroom","room_partition_42");
            kh5.z.reader=(sql,args)->{check(Looper.myLooper()!=Looper.getMainLooper(),"DB on worker");check(sql.contains("FROM \"room_partition_42\" WHERE msgId=? AND talker=?"),"Conversation-specific partition and bound local query");localReads[0]++;return row(7L,77L,"room@chatroom",49,0,value.field_content,"video-name");};
            var read=p.store.read("room@chatroom",7,77);check(read!=null&&read.localId()==7&&localReads[0]==1&&com.tencent.mm.storage.f9.reads==0,"Local ID preferred to server lookup");
            com.tencent.mm.storage.f9.tableByTalker.put("other@chatroom","other_partition_42");
            kh5.z.reader=(sql,args)->{check(sql.contains("FROM \"room_partition_42\""),"Local miss uses the original conversation partition");return row();};
            check(p.store.read("room@chatroom",8,77)!=null&&com.tencent.mm.storage.f9.reads==1,"Local miss falls back to server ID");
            kh5.z.reader=(sql,args)->{check(sql.contains("FROM \"other_partition_42\""),"Different conversation resolves its own partition");return row();};
            check(p.store.read("other@chatroom",7,77)==null&&com.tencent.mm.storage.f9.reads==2,"Server fallback cannot return another conversation row");

            check(p.store.localId(new com.tencent.mm.modelbase.q0(value,false),"room@chatroom",77)==7,"Scalar local ID from result");
            check(p.store.localId(new com.tencent.mm.modelbase.q0(value,false),"other",77)==0,"Result talker validated");
            com.tencent.mm.modelbase.r1.sent.clear();k04.l0.record=null;com.tencent.mm.pluginsdk.model.app.k0.initialized=0;
            check(!p.nativeCache.complete(read)&&com.tencent.mm.pluginsdk.model.app.k0.initialized==0,"Completion probe never initializes missing attachment");
            check(p.nativeCache.check(read,true)&&com.tencent.mm.pluginsdk.model.app.k0.initialized==1&&com.tencent.mm.modelbase.r1.sent.size()==1,"Missing attachment initialized once then submitted");
            var attachment=k04.l0.record;attachment.field_status=199;attachment.field_totalLen=10;attachment.field_offset=10;attachment.field_fileFullPath="vfs://media";com.tencent.mm.vfs.z6.size=10;
            check(p.nativeCache.complete(read),"Native VFS length participates in completion");com.tencent.mm.vfs.z6.size=9;check(!p.nativeCache.complete(read),"Truncated file not complete");
            attachment.field_msgInfoTalker="other";check(!p.nativeCache.complete(read),"Other chat attachment cannot satisfy completion");
            check(p.nativeCache.check(read,true)&&com.tencent.mm.pluginsdk.model.app.k0.initialized==2,"Other-chat record re-associated before download");
            kh5.z.reader=(sql,args)->sql.contains("WHERE id=")?row(11L,0L,100L,100L):row(10L,11L,0L,100L);
            check(p.nativeCache.complete(msg(3,"")),"HD parent completion");
            kh5.z.reader=(sql,args)->sql.contains("WHERE id=")?row(11L,0L,0L,100L):row(10L,11L,0L,100L);
            check(p.nativeCache.check(msg(3,""),true),"Native HD image submit");var image=(l51.t0)com.tencent.mm.modelbase.r1.sent.get(com.tencent.mm.modelbase.r1.sent.size()-1);
            check(image.original==1&&image.imageId==10&&image.localId==7&&image.talker.equals("room@chatroom"),"Exact image constructor arguments");
            s61.d3.info.values.put("totallen",10);s61.d3.info.values.put("filenowsize",10);check(p.nativeCache.complete(msg(43,"")),"Complete video not resubmitted");
            s61.d3.info.values.put("reserved4","<msg><videomsg length='12'/></msg>");s61.d3.info.values.put("filenowsize",10);
            check(!p.nativeCache.complete(msg(43,"")),"Video attribute total overrides stored fallback");
            check(NativeMediaCache.videoLength("<msg><length>15</length><videomsg totallen='20'/></msg>")==15,"Video text and attribute length precedence");
            s61.d3.info.values.put("reserved4","");s61.d3.info.values.put("filenowsize",0);int before=s61.d3.downloads;check(p.nativeCache.check(msg(43,""),true)&&s61.d3.downloads==before+1,"Native offline video entry");
            HostDirectory.currentAccount="replacement";boolean failed=false;try{p.store.verify();}catch(Exception expected){failed=true;}check(failed,"Account replacement invalidates old worker");HostDirectory.currentAccount="fixture-account";
        } finally {kh5.z.reader=null;HostDirectory.currentAccount="fixture-account";com.tencent.mm.storage.f9.messages.clear();com.tencent.mm.storage.f9.tableByTalker.clear();com.tencent.mm.plugin.messenger.foundation.a2.wrapped=null;com.tencent.mm.modelbase.r1.sent.clear();}
        System.out.println("PASS production cache store local-first/server fallback and native image/video/file completion, ownership, initialization, VFS and account guard");
    }
    private static void reception() throws Exception {
        try(var s=new Session()) {
            s.values.put(AutoCacheSettings.CHATS.id(),"room@chatroom");
            s.set("auto_cache",true);s.healthy();
            var message=stored(43,9,99);com.tencent.mm.storage.f9.messages.put(99L,message);
            s61.d3.info.values.put("totallen",100);s61.d3.info.values.put("filenowsize",0);s61.d3.info.values.put("reserved4","");
            var raw=new pc5.k4();raw.g=43;raw.r=99;raw.e=new pc5.q16("wxid_member");raw.f=new pc5.q16("fixture-account");
            var wrapped=new com.tencent.mm.modelbase.p0(raw);
            var target=com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("b",com.tencent.mm.modelbase.p0.class,pc5.p35.class,tn3.e5.class);
            var direct=com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("c",pc5.k4.class,Object.class,int.class,pc5.p35.class,tn3.e5.class);
            com.tencent.mm.plugin.messenger.foundation.a2.wrapped=ignored->new com.tencent.mm.modelbase.q0(message,false);
            int[] db={0};kh5.z.reader=(sql,args)->{db[0]++;return row();};int before=s61.d3.downloads;
            int installed=MediaFeatureChecks.hookCount();
            check(installed==1&&!MediaFeatureChecks.hasHook(direct),"Cache observes only the q0-returning b target");
            int directBefore=com.tencent.mm.plugin.messenger.foundation.a2.bCalls;
            com.tencent.mm.plugin.messenger.foundation.a2.observer=delegated->{
                try{return (com.tencent.mm.modelbase.q0)invoke(target,null,new Object[]{delegated,null,null},()->com.tencent.mm.plugin.messenger.foundation.a2.wrapped.apply(delegated));}
                catch(Throwable failure){throw new IllegalStateException(failure);}
            };
            try{new com.tencent.mm.plugin.messenger.foundation.a2().c(raw,null,0,null,null);}
            finally{com.tencent.mm.plugin.messenger.foundation.a2.observer=null;}
            var pending=(Map<?,?>)field(runtime(s),"pending");
            check(com.tencent.mm.plugin.messenger.foundation.a2.bCalls==directBefore+1&&pending.size()==1&&Handler.pending()==1&&installed==MediaFeatureChecks.hookCount(),"c-only event passes through b and queues the persisted group once");
            for(int i=0;i<30;i++)try{invoke(target,null,new Object[]{wrapped,null,null},()->new com.tencent.mm.modelbase.q0(message,false));}catch(Throwable failure){throw new AssertionError(failure);}
            check(db[0]==0&&pending.size()==1&&Handler.pending()==1,"Different sender and persisted talker use one group key, without DB calls in hook");
            SystemClock.offset+=600;Handler.expire();s.await();check(s61.d3.downloads==before+1,"Persisted group talker reaches worker download");
            SystemClock.offset+=5000;Handler.expire();s.await();check(s61.d3.downloads==before+1,"Accepted request throttled for 60 seconds");
            s61.d3.info.values.put("filenowsize",100);SystemClock.offset+=5000;Handler.expire();s.await();check(Handler.pending()==0,"Completed cache has no idle timers");
            s.values.put(AutoCacheSettings.CHATS.id(),"wxid_member");s.apply();s.healthy();
            try{invoke(target,null,new Object[]{wrapped,null,null},()->new com.tencent.mm.modelbase.q0(message,false));}catch(Throwable failure){throw new AssertionError(failure);}
            check(Handler.pending()==0,"Selecting group member does not select group conversation");
            s.values.put(AutoCacheSettings.CHATS.id(),"room@chatroom");s.apply();s.healthy();
            message.field_msgSvrId=98;
            try{invoke(target,null,new Object[]{wrapped,null,null},()->new com.tencent.mm.modelbase.q0(message,false));}catch(Throwable failure){throw new AssertionError(failure);}
            check(Handler.pending()==0,"Mismatched persisted server ID rejected");message.field_msgSvrId=99;
            message.field_isSend=1;
            try{invoke(target,null,new Object[]{wrapped,null,null},()->new com.tencent.mm.modelbase.q0(message,false));}catch(Throwable failure){throw new AssertionError(failure);}
            check(Handler.pending()==0,"Persisted outgoing row rejected");message.field_isSend=0;
            message.field_msgId=-1;
            try{invoke(target,null,new Object[]{wrapped,null,null},()->new com.tencent.mm.modelbase.q0(message,false));}catch(Throwable failure){throw new AssertionError(failure);}
            check(Handler.pending()==0,"Failed persisted local ID rejected");
        } finally {kh5.z.reader=null;com.tencent.mm.storage.f9.messages.clear();com.tencent.mm.plugin.messenger.foundation.a2.wrapped=null;com.tencent.mm.plugin.messenger.foundation.a2.observer=null;}
        System.out.println("PASS production cache: c->b-only event, persisted group distinct from sender, 30 duplicates/one key/timer, no hook DB, local/server/outgoing guards, download throttle and chat filter");
    }
    private static Object runtime(Session s) throws Exception {
        var payload=s.contexts.get("auto_cache");
        var session=field(payload,"session");var scope=field(session,"resources");
        for(Object entry:((java.util.Deque<?>)field(scope,"resources"))) {
            for(var f:entry.getClass().getDeclaredFields())if(f.getType()==AutoCloseable.class) {
                f.setAccessible(true);Object value=f.get(entry);if(value instanceof AutoCacheRuntime)return value;
            }
        }
        throw new AssertionError("Actual cache runtime ownership anchor");
    }
    private static void event(long server,e9 stored) throws Exception {
        var raw=new pc5.k4();raw.g=stored.field_type;raw.r=server;raw.e=new pc5.q16("room@chatroom");raw.f=new pc5.q16("fixture-account");
        var target=com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("b",com.tencent.mm.modelbase.p0.class,pc5.p35.class,tn3.e5.class);
        try{invoke(target,null,new Object[]{new com.tencent.mm.modelbase.p0(raw),null,null},()->new com.tencent.mm.modelbase.q0(stored,false));}catch(Throwable failure){throw new AssertionError(failure);}
    }
    private static void awaitLatch(CountDownLatch latch) {
        try{check(latch.await(3,TimeUnit.SECONDS),"Fixture latch entered");}catch(InterruptedException error){throw new AssertionError(error);}
    }
    private static void bounds() throws Exception {
        try(var s=new Session()) {
            s.set("auto_cache",true);Object runtime=runtime(s);var queue=(Map<?,?>)field(runtime,"pending");
            for(int i=1;i<=129;i++)event(i,stored(43,i,i));
            check(queue.size()==128&&Handler.pending()==1&&s.errors.size()==1,"128 bounded pending events and one error on overflow");
            s.set("auto_cache",false);check(queue.isEmpty()&&Handler.pending()==0,"Disable clears bounded pending metadata");
        }
        try(var s=new Session()) {
            s.set("auto_cache",true);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            s.contexts.get("auto_cache").submit(()->{entered.countDown();awaitLatch(release);});awaitLatch(entered);
            try {
                event(9,stored(43,9,9));SystemClock.offset+=600;Handler.expire();
                check(s.errors.size()==1&&Handler.pending()==1,"Task budget refusal retains a single backed-off timer");
                var runtime=runtime(s);check(!((Boolean)field(runtime,"queued"))&&!((Boolean)field(runtime,"working")),"Rejected submit cannot strand working state");
            } finally{release.countDown();s.await();}
            s.errors.clear();com.tencent.mm.storage.f9.messages.put(9L,stored(43,9,9));kh5.z.reader=(sql,args)->row();
            s61.d3.info.values.put("totallen",100);s61.d3.info.values.put("filenowsize",100);SystemClock.offset+=1100;Handler.expire();s.await();check(Handler.pending()==0,"Task refusal recovers after budget available");
        } finally{kh5.z.reader=null;com.tencent.mm.storage.f9.messages.clear();}
        try(var s=new Session()) {
            s.set("auto_cache",true);Handler.rejecting=true;
            try{event(1,stored(43,1,1));check(s.errors.size()==1&&Handler.pending()==0,"Platform timer refusal reported without queued runnable");}
            finally{Handler.rejecting=false;}
            s.set("auto_cache",false);s.errors.clear();s.set("auto_cache",true);s.healthy();
        }
        System.out.println("PASS pending overflow, shared task capacity/backoff/recovery, platform timer refusal and clean re-enable");
    }
    private static void inFlight() throws Exception {
        try(var s=new Session()) {
            s.set("auto_cache",true);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var value=stored(3,19,199);
            com.tencent.mm.storage.f9.messages.put(199L,value);com.tencent.mm.modelbase.r1.sent.clear();
            kh5.z.reader=(sql,args)->{
                if(sql.contains("WHERE msgId=")) {
                    entered.countDown();
                    boolean done=false;while(!done)try{done=release.await(3,TimeUnit.SECONDS);check(done,"Release host query");}catch(InterruptedException ignored){}
                    return row(19L,199L,"room@chatroom",3,0,"","");
                }
                return row(10L,0L,0L,100L);
            };
            try {
                event(199,value);SystemClock.offset+=600;Handler.expire();awaitLatch(entered);
                Object old=runtime(s);s.values.put("auto_cache.enabled",false);s.registry.apply(s.values,3180);
                check(s.registry.states().get("auto_cache").equals("FAILED")&&!((AutoCacheRuntime)old).cleanupComplete(),"Running host query retains generation resources after cancellation");
                s.values.put("auto_cache.enabled",true);s.registry.apply(s.values,3180);check(s.registry.states().get("auto_cache").equals("FAILED"),"Old in-flight generation prevents a new installer");
            } finally{release.countDown();s.await();}
            check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"Late query cannot submit download after disable");s.errors.clear();s.apply();s.healthy();
        } finally{kh5.z.reader=null;com.tencent.mm.storage.f9.messages.clear();}
        try(var s=new Session()) {
            s.set("auto_cache",true);event(29,stored(43,29,29));HostDirectory.currentAccount="changed";
            SystemClock.offset+=600;Handler.expire();s.await();check(s.recoveries==1&&!s.contexts.get("auto_cache").isActive(),"Real cache worker requests reinstall and closes old account generation");
            HostDirectory.currentAccount="fixture-account";s.errors.clear();s.apply();s.healthy();
        } finally{HostDirectory.currentAccount="fixture-account";}
        System.out.println("PASS in-flight native query cancellation retains budget, blocks new generation, rejects late sends, then releases; real account-change reinstallation");
    }
    public static void main(String[] args) throws Exception {parser();storeAndNative();reception();bounds();inFlight();}

}