package com.nice.mm.runtime;

import static com.nice.mm.runtime.NotificationJvmBridge.*;
import android.app.*;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.features.avatar.CustomAvatarFeature;
import com.nice.mm.runtime.features.customnotification.CustomNotificationFeature;
import com.nice.mm.runtime.features.roundavatar.RoundAvatarFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.lang.ref.Reference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Real three installers, registry, resource partitions and shared managers. OS/ART and host ABI are explicit doubles. */
public final class CustomNotificationChecks {
    static final HostProfile PROFILE=HostProfile.valueOf(System.getProperty("nice.profile","V8078_3180"));
    static final boolean MODERN=PROFILE==HostProfile.V8080_3220;
    static final boolean CANDIDATE=MODERN&&Boolean.getBoolean("nice.candidate");
    static final FeatureEnvironment ENV=CANDIDATE?new FeatureEnvironment(PROFILE, Set.of(HostCapability.DEX,
        HostCapability.DIRECTORY,HostCapability.CUSTOM_NOTIFICATION,HostCapability.ROUND_AVATAR,
        HostCapability.CUSTOM_FRIEND_AVATAR)):HostCapabilityManifest.environment(PROFILE);
    static final String N = CustomNotificationSettings.ID, A = CustomFriendAvatarSettings.ID, R = RoundAvatarSettings.ID;
    static final String REFERENCE = "nice-media:" + "a".repeat(64) + ".png";
    static final Application APP = new Application();
    static final NotificationManager NM = Context.notifications;
    static int assertions;
    static final AtomicInteger ids = new AtomicInteger(100);
    static void check(boolean condition, String label) { assertions++; if (!condition) throw new AssertionError(label); }
    static FeatureDefinition definition(String id) { return FeatureDefinitions.all().stream().filter(d->d.id().equals(id)).findFirst().orElseThrow(); }
    static void mainThread(Body action) throws Throwable { Throwable[] failure={null}; Looper.onMain(()->{try{action.run(new Object[0]);}catch(Throwable t){failure[0]=t;}});if(failure[0]!=null)throw failure[0]; }
    static Method addMsg() throws Exception {return com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("b",com.tencent.mm.modelbase.p0.class,pc5.p35.class,tn3.e5.class);}
    static Method processor() throws Exception {return com.tencent.mm.booter.notification.m0.class.getDeclaredMethod("a",com.tencent.mm.storage.e9.class,long.class,boolean.class,boolean.class,String.class,int.class,String.class,String.class,android.content.Intent.class,boolean.class);}
    static Method item() throws Exception {return com.tencent.mm.booter.notification.NotificationItem.class.getDeclaredMethod("a",Context.class);}
    static Method builder() throws Exception {return com.tencent.mm.booter.notification.e0.class.getDeclaredMethod("b",tm.a.class);}
    static Method post() throws Exception {return NotificationManager.class.getDeclaredMethod("notify",int.class,Notification.class);}
    static Method taggedPost() throws Exception {return NotificationManager.class.getDeclaredMethod("notify",String.class,int.class,Notification.class);}
    static com.tencent.mm.storage.e9 message(String talker,String body,String source,int type,int sent) {
        var m=new com.tencent.mm.storage.e9();m.field_talker=talker;m.field_content=body;m.G=source;m.field_type=type;m.field_isSend=sent;
        m.field_msgId=ids.incrementAndGet();m.field_msgSvrId=ids.incrementAndGet();messages.put(m.field_msgSvrId,m);return m;
    }
    static RuleDraft draft(String talker) {return new RuleDraft(talker);}
    static final class RuleDraft {
        final String talker;final Map<String,Object> fields=new LinkedHashMap<>();
        RuleDraft(String talker){this.talker=talker;fields.put("talker",talker);fields.put("enabled",true);fields.put("sound",false);fields.put("vibrate",false);fields.put("markRead",false);fields.put("ignoreWechatDnd",true);}
        RuleDraft with(String key,Object value){fields.put(key,value);return this;}
        String json(){return new org.json.JSONObject(fields).toString();}
    }
    static final class Run implements AutoCloseable {
        final List<Throwable> errors=new CopyOnWriteArrayList<>();
        final RuntimeServices services=new RuntimeServices(api(),errors::add);
        final ConfigSchema schema=ConfigSchema.standard();
        final Map<String,Object> values=new HashMap<>(schema.defaults());
        final FeatureRegistry registry=new FeatureRegistry(schema,services,"com.tencent.mm",errors::add);
        final Map<String,FeatureContext> current=new HashMap<>();
        final List<FeatureContext> generations=new ArrayList<>();
        Run() throws Exception { this(APP); }
        Run(Application notificationApp) throws Exception {
            check(hooks.isEmpty(),"previous run has no hidden physical hooks");Handler.reset();NM.reset();messages.clear();NotificationActionFixture.reset();
            b41.y1.account="fixture-account";gp0.j1.ready=true;HostDirectory.current=new HostDirectory.Db();HostDirectory.dnd.clear();
            ((HostCapabilities)field(services,"capabilities")).register(HostDomains.DIRECTORY,HostDirectory::new);
            services.setRecovery(()->{});
            values.put(CustomFriendAvatarSettings.ENTRIES.id(),CustomFriendAvatarSettings.encode(Map.of("friend",REFERENCE,"room@chatroom",REFERENCE)));
            for(String id:List.of(N,A,R))registry.register(definition(id),feature->{current.put(id,feature);generations.add(feature);
                if(id.equals(N))CustomNotificationFeature.install(feature,notificationApp);else if(id.equals(A))CustomAvatarFeature.install(feature,APP);else RoundAvatarFeature.install(feature,APP);});
        }
        void rules(RuleDraft... drafts){values.put(CustomNotificationSettings.RULES.id(),"["+String.join(",",Arrays.stream(drafts).map(RuleDraft::json).toList())+"]");}
        void set(String id,boolean on) throws Exception {values.put(id+".enabled",on);flush();}
        void stopNotifications() throws Exception {
            var delivery=(com.nice.mm.core.lifecycle.DeferredCleanup)owned(current.get(N),
                    Class.forName("com.nice.mm.runtime.host.customnotification.CustomNotificationDelivery"));
            set(N,false);
            CustomNotificationActionChecks.await(delivery::cleanupComplete,"notification cleanup worker actually exited");
            flush();
            check("DISABLED".equals(registry.states().get(N)),"last notification generation fully released");
        }
        void once() throws Exception {registry.apply(values,ENV);settle();}
        void flush() throws Exception {for(int i=0;i<3;i++)once();}
        void settle() throws Exception {
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
            do {
                boolean busy=false;
                for(var feature:List.copyOf(generations)) {
                    TaskOwner owner=(TaskOwner)field(feature,"tasks");
                    if(owner!=null&&owner.size()>0){busy=true;Future<?>[] pending;synchronized(owner){pending=((Set<?>)field(owner,"tasks")).toArray(new Future<?>[0]);}
                        for(var task:pending)try{task.get(5,TimeUnit.SECONDS);}catch(CancellationException expected){} }
                }
                Handler.drain();
                if(!busy&&Handler.due()==0){Thread.yield();return;}
                Thread.sleep(1);
            }while(System.nanoTime()<deadline);
            throw new AssertionError("current actual owner work failed to settle");
        }
        void advance(long millis) throws Exception {SystemClock.advance(millis);Handler.drain();settle();}
        void healthy(String... owners){if(!errors.isEmpty())errors.forEach(Throwable::printStackTrace);check(errors.isEmpty(),"no unexpected production errors");for(String id:owners)check("ENABLED".equals(registry.states().get(id)),"real installer enabled "+id+" actual="+registry.states());}
        void aliases() throws Exception {
            for(var feature:generations) {
                String type=feature.id().equals(A)?"com.nice.mm.runtime.host.avatar.AvatarImageOwner":feature.id().equals(R)?"com.nice.mm.runtime.host.roundavatar.RoundAvatarBitmaps":null;
                if(type==null&&feature.id().equals(N)){
                    Object owner;
                    try{owner=owned(feature,Class.forName("com.nice.mm.runtime.host.customnotification.CustomNotificationImages"));}
                    catch(AssertionError absent){if(feature.isActive())throw absent;continue;}
                    Object cache=field(owner,"cache");
                    // Simulate OS/ART alias exit by clearing only the real weak ledger values.
                    // Production close/cleanupComplete must reap and release every permit itself.
                    synchronized(owner){synchronized(cache){
                        for(Object entry:((Map<?,?>)field(cache,"entries")).values()){
                            Object reference=field(entry,"value");
                            check(reference instanceof Reference<?>,"notification image debt remains a real weak reference");
                            ((Reference<?>)reference).clear();
                        }
                    }}
                    continue;
                }
                if(type==null)continue;
                try {Object owner=owned(feature,Class.forName(type));for(Object ref:(Collection<?>)field(owner,feature.id().equals(A)?"outstanding":"published"))((Reference<?>)ref).clear();}
                catch(AssertionError absent){if(feature.isActive())throw absent;}
            }
        }
        public void close() throws Exception {
            NotificationActionFixture.unblock();
            failAt=-1;failUnhook=null;NM.failCancel=NM.failNotify=false;Context.failRegister=Context.failUnregister=false;android.media.Ringtone.failStop=false;
            if(HostDirectory.queryRelease!=null)HostDirectory.queryRelease.countDown();HostDirectory.queryEntered=null;HostDirectory.queryRelease=null;
            Map<NotificationManager.Key,Notification> unrelated=new HashMap<>();NM.active.forEach((key,value)->{if(!value.extras.getBoolean("nice.custom_notification",false))unrelated.put(key,value);});
            values.put(N+".enabled",false);values.put(A+".enabled",false);values.put(R+".enabled",false);
            flush();aliases();flush();registry.close();settle();registry.close();services.close();Handler.drain();
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(NM.active.values().stream().anyMatch(n->n.extras.getBoolean("nice.custom_notification",false))&&System.nanoTime()<end){Thread.sleep(1);registry.close();Handler.drain();}
            check(hooks.isEmpty(),"all actual physical hooks released");check(Context.receivers.isEmpty(),"all registered receivers released");
            check(APP.lifecycles.isEmpty(),"all registered lifecycle callbacks released");check(Handler.pending()==0,"no pending main callback residue");
            check(NM.active.equals(unrelated),"feature close cancels only its own notices and preserves every unrelated native notice");for(var key:unrelated.keySet())NM.cancel(key.tag(),key.id());
            check(budget(services,"handles")==0,"no handle charge leak");check(budget(services,"cacheBytes")==0,"no retained state/image charge after modeled alias exit");
            check(budget(services,"capabilityLeases")==0,"no directory or DEX lease after exit");
        }
    }
    static void add(Run run,com.tencent.mm.storage.e9 m) throws Throwable {
        var wrapper=new com.tencent.mm.modelbase.p0(new pc5.k4());
        invoke(addMsg(),null,new Object[]{wrapper,new pc5.p35(),null},args->new com.tencent.mm.modelbase.q0(m));run.settle();
    }
    static void fallback(Run run,com.tencent.mm.storage.e9 m) throws Throwable {add(run,m);run.advance(900);}
    static Notification nativeNotice(Run run,com.tencent.mm.storage.e9 m,long identity) throws Throwable {
        Notification notice=postNative(m,identity,true);run.settle();return notice;
    }
    static Notification postNative(com.tencent.mm.storage.e9 m,long identity,boolean onMain) throws Throwable {
        Notification n=new Notification();n.when=m.field_createTime;n.largeIcon=new Bitmap(20,20,0);n.extras.putString("sentinel","unchanged");
        buildNative(n,m.field_talker,"native detail","native summary");
        postItem(n,m.field_talker,identity,onMain,false);return n;
    }
    static void buildNative(Notification n,String chat,String detail,String summary) throws Throwable {
        var p=new tm.a();p.o=chat;p.f=detail;p.g=summary;
        invoke(builder(),new com.tencent.mm.booter.notification.e0(),new Object[]{p},args->n);
    }
    static void postItem(Notification n,String chat,long identity,boolean onMain,boolean tagged) throws Throwable {
        var marker=new com.tencent.mm.booter.notification.NotificationItem();marker.h=chat;marker.f=n;marker.i=identity;marker.m=1;
        Body post=args->{invoke(item(),marker,new Object[]{APP},a->{if(tagged)NM.notify("original",77,n);else NM.notify(77,n);return null;});return null;};
        if(onMain)mainThread(post);else post.run(new Object[0]);
    }
    static long moduleCount(){return NotificationManager.delivered.stream().filter(n->n.extras.getBoolean("nice.custom_notification",false)).count();}
    static Notification lastModule(){return NotificationManager.delivered.stream().filter(n->n.extras.getBoolean("nice.custom_notification",false)).reduce((a,b)->b).orElseThrow();}
    static void startupAndFallback() throws Throwable {
        try(Run run=new Run()){
            run.once();check(hooks.isEmpty(),"default off leaves no hooks");run.rules(draft("friend"));
            gp0.j1.ready=false;run.values.put(N+".enabled",true);run.once();check("WAITING".equals(run.registry.states().get(N))&&hooks.isEmpty(),"host-not-ready waits and rolls back before installing hooks");
            gp0.j1.ready=true;run.errors.clear();run.set(N,true);run.healthy(N);
            check(hooks.containsKey(addMsg())&&hooks.containsKey(processor())&&hooks.containsKey(post())&&hooks.containsKey(taggedPost()),"real AddMsg/processor and both posts installed");
            check(hooks.containsKey(vm.o.class.getDeclaredMethod("a",String.class,boolean.class,boolean.class))&&hooks.containsKey(vm.x.class.getDeclaredMethod("a",String.class,boolean.class,boolean.class)),"both actual sound candidates installed");
            var m=message("friend","original text","",1,0);add(run,m);check(moduleCount()==0,"no eager fallback before native wait");
            m.field_content="later host mutation";run.advance(899);check(moduleCount()==0,"899ms remains native-priority wait");run.advance(1);
            check(moduleCount()==1&&"original text".equals(lastModule().extras.getCharSequence(Notification.EXTRA_TEXT)),"900ms fallback uses successful immutable AddMsg result");
            fallback(run,m);check(moduleCount()==1,"same server message never duplicated");
            var bad=message("friend","failed host write","",1,0);RuntimeException original=new RuntimeException("native AddMsg failure identity");
            try{invoke(addMsg(),null,new Object[]{new com.tencent.mm.modelbase.p0(new pc5.k4()),new pc5.p35(),null},a->{throw original;});throw new AssertionError("native error swallowed");}catch(RuntimeException actual){check(actual==original,"native AddMsg exception identity");}
            run.advance(900);check(moduleCount()==1,"failed AddMsg never creates fallback");run.healthy(N);
        }
        System.out.println("PASS real installer/default-off, required native/shared targets and both sound candidates, 899/900ms native-priority fallback, copied result/dedup and native failure isolation");
    }
    static void nativePriorityAndDnd() throws Throwable {
        for(Boolean state:Arrays.asList(null,Boolean.FALSE,Boolean.TRUE))try(Run run=new Run()){
            run.rules(draft("friend").with("ignoreWechatDnd",false));if(state!=null)HostDirectory.dnd.put("friend",state);run.set(N,true);run.healthy(N);
            var m=message("friend","observed","",1,0);add(run,m);Notification borrowed=nativeNotice(run,m,m.field_msgSvrId);run.advance(900);
            check(state==Boolean.FALSE?moduleCount()==1:moduleCount()==0,"DND unknown/true/false native and fallback truth table "+state);
            check(state==null?NotificationManager.delivered.contains(borrowed):!NotificationManager.delivered.contains(borrowed),"unknown preserves native, known DND suppresses/rewrites "+state);
            check("unchanged".equals(borrowed.extras.getString("sentinel")),"borrowed native extras preserved");run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(draft("friend"));run.set(N,true);var m=message("friend","fallback","",1,0);add(run,m);var nativeUnknown=nativeNotice(run,m,0);
            run.advance(900);check(moduleCount()==0&&NotificationManager.delivered.contains(nativeUnknown),"unreliable native identity owns this cycle and forbids fallback");
            for(String marker:List.of("nice.keyword_notification","nice.custom_notification")){
                var keyword=new Notification();keyword.extras.putBoolean(marker,true);keyword.extras.putString("nice.custom_notification.talker","friend");keyword.extras.putLong("nice.custom_notification.native_id",ids.incrementAndGet());
                NM.notify(78,keyword);run.settle();check(NotificationManager.delivered.contains(keyword),"independent module notification marker bypasses takeover "+marker);NM.cancel(78);
            }
            for(String channel:List.of("Nice_keyword_notification_s1_v0","Nice_custom_notification_v0")){
                var keyword=new Notification();keyword.channelId=channel;keyword.extras.putString("nice.custom_notification.talker","friend");keyword.extras.putLong("nice.custom_notification.native_id",ids.incrementAndGet());
                NM.notify(79,keyword);run.settle();check(NotificationManager.delivered.contains(keyword),"independent module notification channel bypasses takeover "+channel);
            }
        }
        System.out.println("PASS native priority, no-id ownership, DND three-state native/fallback behavior, borrowed metadata and keyword notification exemptions");
    }
    static void sourceFiltersAndSound() throws Throwable {
        try(Run run=new Run()){
            run.rules(draft("friend"),draft("room@chatroom").with("blockAtAll",true).with("blockAtMe",true));run.set(N,true);
            AtomicInteger cleanups=new AtomicInteger();var cleanup=com.tencent.mm.booter.notification.i0.class.getDeclaredMethod("b");var cleanupOwner=new com.tencent.mm.booter.notification.i0();
            var scoped=message("friend","scope","",1,0);
            invoke(processor(),new com.tencent.mm.booter.notification.m0(),new Object[]{scoped,scoped.field_msgSvrId,true,true,scoped.field_content,1,"friend","",null,false},a->{invoke(cleanup,cleanupOwner,new Object[0],v->{cleanups.incrementAndGet();return null;});return null;});
            invoke(cleanup,cleanupOwner,new Object[0],v->{cleanups.incrementAndGet();return null;});check(cleanups.get()==1,"native cleanup suppressed only inside the matched processor scope");
            RuntimeException scopeError=new RuntimeException("native processor failure");
            try{invoke(processor(),new com.tencent.mm.booter.notification.m0(),new Object[]{scoped,scoped.field_msgSvrId,true,true,scoped.field_content,1,"friend","",null,false},a->{throw scopeError;});throw new AssertionError("native processor error swallowed");}catch(RuntimeException actual){check(actual==scopeError,"native processor exception identity preserved");}
            invoke(cleanup,cleanupOwner,new Object[0],v->{cleanups.incrementAndGet();return null;});check(cleanups.get()==2,"failed processor pops its cleanup scope");
            for(int type:new int[]{10000,10002,0x10000|10000}){
                int beforeCleanup=cleanups.get();var system=message("friend","native system cleanup","",type,0);
                invoke(processor(),new com.tencent.mm.booter.notification.m0(),new Object[]{system,system.field_msgSvrId,true,true,system.field_content,type,"friend","",null,false},a->{invoke(cleanup,cleanupOwner,new Object[0],v->{cleanups.incrementAndGet();return null;});return null;});
                check(cleanups.get()==beforeCleanup+1,"source system/recalled native processor must retain its actual cleanup even when WeChat DND is ignored: type="+type);
            }
            run.settle();
            for(int type:new int[]{37,10000,10002})fallback(run,message("friend","excluded","",type,0));
            fallback(run,message("friend","outgoing","",1,1));fallback(run,message("friend","verify_ticket=abc","",1,0));
            check(moduleCount()==0,"friend request/outgoing/system/recalled filters");
            fallback(run,message("room@chatroom","member:\n@all\u2005 body","<msgsource><atuserlist>notify@all</atuserlist></msgsource>",1,0));
            fallback(run,message("room@chatroom","member:\nbody","<msgsource><atuserlist>fixture-account</atuserlist></msgsource>",1,0));
            check(moduleCount()==0,"actual im.c8.G snapshot blocks @all and @me");
            fallback(run,message("room@chatroom","member:\nannouncement","<msgsource><atuserlist>announcement@all</atuserlist></msgsource>",1,0));
            check(moduleCount()==1,"announcement@all remains distinct from ordinary @all");
            run.rules(draft("room@chatroom").with("onlyMembers","alice").with("blockMembers","bad"));run.flush();
            fallback(run,message("room@chatroom","bob:\ntext","",1,0));check(moduleCount()==1,"only-members excludes unmatched sender");
            fallback(run,message("room@chatroom","alice:\ntext","",1,0));check(moduleCount()==2,"only-members retains source substring/name matching");
            run.rules(draft("room@chatroom").with("muteEnable",true).with("muteStart","00:00:00").with("muteEnd","00:00:00"));run.flush();
            fallback(run,message("room@chatroom","alice:\nquiet","",1,0));check(moduleCount()==2,"equal mute times suppress all day");
            run.rules(draft("friend").with("sound",false));run.flush();
            Method foreground=com.tencent.mm.booter.notification.x.class.getDeclaredMethod("d",com.tencent.mm.booter.notification.x.class,String.class,String.class,int.class,int.class,boolean.class);
            AtomicInteger sounds=new AtomicInteger();
            for(Class<?> type:List.of(vm.o.class,vm.x.class)){
                Method sound=type.getDeclaredMethod("a",String.class,boolean.class,boolean.class);Object receiver=type.getConstructor().newInstance();
                invoke(foreground,null,new Object[]{new com.tencent.mm.booter.notification.x(),"friend","body",0,0,false},a->{invoke(sound,receiver,new Object[]{"body",true,true},v->{sounds.incrementAndGet();return null;});return null;});
                invoke(sound,receiver,new Object[]{"outside",true,true},v->{sounds.incrementAndGet();return null;});
            }
            check(sounds.get()==2,"both sound candidates suppressed only inside matched foreground scope");
            int played=android.media.Ringtone.plays;run.rules(draft("friend").with("sound",true).with("vibrate",true));run.flush();
            fallback(run,message("friend","audible","",1,0));check(android.media.Ringtone.plays==played+1,"sound=true uses actual owned sound loader/main playback");
            check(NM.channels.get(lastModule().getChannelId()).vibrate,"vibration=true selects a vibrating channel");
            run.rules(draft("friend").with("sound",false).with("vibrate",false));run.flush();fallback(run,message("friend","silent","",1,0));
            check(android.media.Ringtone.plays==played+1&&!NM.channels.get(lastModule().getChannelId()).vibrate,"independent silent/non-vibrating rule preserves sound count and channel isolation");
            var activity=new com.tencent.mm.ui.chatting.ChattingUI();activity.intent.putExtra("Chat_User","friend");
            mainThread(a->{for(var lifecycle:APP.lifecycles)lifecycle.onActivityResumed(activity);return null;});
            long visibleBefore=moduleCount();fallback(run,message("friend","visible chat","",1,0));check(moduleCount()==visibleBefore,"current visible chat suppresses message fallback");
            mainThread(a->{for(var lifecycle:APP.lifecycles)lifecycle.onActivityPaused(activity);return null;});
            fallback(run,message("friend","background chat","",1,0));check(moduleCount()==visibleBefore+1,"paused chat no longer suppresses notification fallback");
            var ordinary=new Activity();mainThread(a->{for(var lifecycle:APP.lifecycles)lifecycle.onActivityResumed(ordinary);return null;});
            fallback(run,message("friend","ordinary activity after direct chat","",1,0));check(moduleCount()==visibleBefore+2,"resumed non-chat activity never revives a paused direct ChattingUI talker");
            mainThread(a->{for(var lifecycle:APP.lifecycles){lifecycle.onActivityResumed(activity);lifecycle.onActivityDestroyed(activity);lifecycle.onActivityResumed(ordinary);}return null;});
            fallback(run,message("friend","ordinary activity after chat destroy","",1,0));check(moduleCount()==visibleBefore+3,"destroyed direct ChattingUI never suppresses later ordinary-activity notifications");run.healthy(N);
        }
        System.out.println("PASS real source filters, G-backed @all/@me/announcement distinction, members, mute window and both scoped native sound players");
    }
    static void coexist() throws Throwable {
        int cycles=0;
        for(boolean notificationFirst:new boolean[]{false,true})for(boolean notificationClosesFirst:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(draft("friend"));
            for(int cycle=0;cycle<20;cycle++){
                if(notificationFirst){run.set(N,true);run.set(A,true);run.set(R,true);}else{run.set(R,true);run.set(A,true);run.set(N,true);}
                run.healthy(N,A,R);var notificationGeneration=run.current.get(N);var avatarGeneration=run.current.get(A);var roundGeneration=run.current.get(R);
                var m=message("friend","coexist "+cycle,"",1,0);long postsBefore=moduleCount();fallback(run,m);check(moduleCount()==postsBefore+1,"notification publishes exactly once in every cycle with both avatars");
                Notification actual=lastModule();
                if(notificationFirst){
                    // A warms its default factor before R changes the shared shape factor. The
                    // first cold lookup only queues warming; existing avatar semantics never replay
                    // or mutate the already-published notification when that new bitmap is ready.
                    Notification cold=actual;
                    check(cold.largeIcon==null&&cold.mLargeIcon==null,"new shape factor cold miss preserves the first notification without an avatar");
                    run.settle();
                    check(moduleCount()==postsBefore+1&&cold.largeIcon==null&&cold.mLargeIcon==null,"avatar warming never replays or mutates the cold published notification");
                    fallback(run,message("friend","coexist warmed "+cycle,"",1,0));
                    check(moduleCount()==postsBefore+2,"the next warmed notification publishes exactly once");
                    actual=lastModule();
                }
                check(actual.largeIcon!=null&&actual.mLargeIcon!=null&&actual.mLargeIcon.getBitmap()==actual.largeIcon,"custom notification receives final custom/round avatar aliases");
                if(notificationClosesFirst){run.set(N,false);check(run.current.get(A)==avatarGeneration&&run.current.get(R)==roundGeneration,"closing notification never reinstalls healthy avatars");check("ENABLED".equals(run.registry.states().get(A))&&"ENABLED".equals(run.registry.states().get(R)),"both avatars survive notification close");run.set(A,false);run.set(R,false);}
                else{run.set(A,false);run.set(R,false);check(run.current.get(N)==notificationGeneration&&"ENABLED".equals(run.registry.states().get(N)),"notification survives both avatar closes");run.set(N,false);}
                run.aliases();run.flush();check(hooks.isEmpty(),"all three disabled release physical targets each cycle");cycles++;
            }
        }
        System.out.println("PASS all three real installers and shared notification/shape ownership, two enable/two close orders, "+cycles+" full enable/disable cycles with notification/icon behavior");
    }
    static void messageSharing() throws Throwable {
        for(boolean notificationFirst:new boolean[]{false,true})for(boolean notificationClosesFirst:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(draft("friend"));
            for(int cycle=0;cycle<20;cycle++){
                List<AutoCloseable> peers=new ArrayList<>();AtomicInteger seen=new AtomicInteger();
                try {
                    if(notificationFirst)run.set(N,true);
                    for(String peer:List.of("auto_redpacket","auto_transfer","script_plugins","auto_cache","real_name_tail","group_leave_monitor"))
                        peers.add(run.services.modify(addMsg(),peer,call->{seen.incrementAndGet();return call.proceed();}));
                    if(!notificationFirst)run.set(N,true);run.healthy(N);
                    var m=message("friend","shared incoming","",1,0);int start=nativeCalls.get();add(run,m);
                    check(nativeCalls.get()==start+1&&seen.get()==6,"actual shared AddMsg native executes once and all six existing consumers see the call");
                    run.advance(900);check(moduleCount()==cycle+1,"notification real observer remains functional with every direct message consumer");
                    if(notificationClosesFirst){run.stopNotifications();check(hooks.containsKey(addMsg()),"peer message subscriptions survive notification close");for(var peer:peers)peer.close();peers.clear();}
                    else{for(var peer:peers)peer.close();peers.clear();check(hooks.containsKey(addMsg()),"notification AddMsg survives all message peers close");run.stopNotifications();}
                    check(hooks.isEmpty(),"all shared message subscriptions release one physical target each cycle");
                }finally{for(var peer:peers)peer.close();}
            }
        }
        System.out.println("PASS actual SharedPaymentMessages with six peer callback IDs, both enable/close orders and 80 real notification enable/disable cycles; native once and independent close");
    }
    static void failuresAndCapacity() throws Throwable {
        int count;
        try(Run run=new Run()){run.rules(draft("friend"));int start=attempts;run.set(N,true);run.healthy(N);count=attempts-start;check(count>0,"physical installer must actually run before failure enumeration");}
        for(int position=1;position<=count;position++)try(Run run=new Run()){
            run.rules(draft("friend"));failAt=attempts+position;run.values.put(N+".enabled",true);run.once();failAt=-1;
            check(!"ENABLED".equals(run.registry.states().get(N))&&!run.errors.isEmpty(),"every physical installation failure closes notification "+position);
            check(hooks.isEmpty()&&Context.receivers.isEmpty(),"partial installer rollback leaves no accepted hook or receiver "+position);
            run.set(N,false);run.errors.clear();run.set(N,true);run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(draft("friend"));Context.failRegister=true;run.values.put(N+".enabled",true);run.once();Context.failRegister=false;
            check(!run.errors.isEmpty()&&hooks.isEmpty()&&APP.lifecycles.isEmpty()&&Context.receivers.isEmpty(),"receiver registration failure rolls back preceding hooks and lifecycle registration");
            run.set(N,false);run.errors.clear();run.set(N,true);run.healthy(N);
        }
        try(Run run=new Run()){
            var occupied=run.services.<String,Object>cache(N);occupied.put("occupied",new Object(),definition(N).budget().cacheBytes());
            run.rules(draft("friend"));run.values.put(N+".enabled",true);run.once();check(!run.errors.isEmpty()&&hooks.isEmpty(),"actual weighted capacity refuses before hook installation");
            occupied.close();run.set(N,false);run.errors.clear();run.set(N,true);run.healthy(N);
            failUnhook=processor();run.set(N,false);check(hooks.containsKey(processor())&&budget(run.services,"handles")>0,"failed native unhook retains physical target and charge");
            failUnhook=null;run.flush();check(hooks.isEmpty(),"explicit control retry releases failed unhook");run.errors.clear();
        }
        try(Run run=new Run()){
            run.rules(draft("friend"));run.set(N,true);for(int i=0;i<64;i++)fallback(run,message("friend","capacity "+i,"",1,0));
            check(NM.active.size()==64,"exact 64 active notices admitted");fallback(run,message("friend","one over limit","",1,0));check(NM.active.size()==64,"65th notice rejected without eviction");
            var nativeMessage=message("friend","native survives capacity","",1,0);add(run,nativeMessage);var borrowed=nativeNotice(run,nativeMessage,nativeMessage.field_msgSvrId);
            check(NotificationManager.delivered.contains(borrowed),"native notice remains synchronous when custom admission is full");
            NM.cancel(77);run.healthy(N);
        }
        System.out.println("PASS "+count+" actual physical-install failure positions/rollback/retry, declared weighted capacity refusal, failed-unhook charge/retry and 64/65-notice non-eviction/native fallback");
    }
    static void accountAndLate() throws Throwable {
        try(Run run=new Run()){
            run.rules(draft("friend"));run.set(N,true);var m=message("friend","old account","",1,0);add(run,m);var stale=hooks.get(addMsg());
            b41.y1.account="next-account";run.advance(900);check(moduleCount()==0,"account switch rejects old fallback before publication");
            run.set(N,false);run.errors.clear();run.set(N,true);run.healthy(N);fallback(run,message("friend","new account","",1,0));check(moduleCount()==1,"new account can publish after real reinstallation");
            run.set(N,false);hooks.put(addMsg(),stale);
            try{invoke(addMsg(),null,new Object[]{new com.tencent.mm.modelbase.p0(new pc5.k4()),new pc5.p35(),null},a->new com.tencent.mm.modelbase.q0(message("friend","late old hook","",1,0)));}
            finally{hooks.remove(addMsg(),stale);}run.advance(900);check(moduleCount()==1,"retired Hook callback cannot publish in the new or disabled generation");
        }
        System.out.println("PASS real account identity invalidation/reinstall, old fallback and retired native Hook callback isolation");
    }
    interface Suite {void run() throws Throwable;}
    public static void main(String[] arguments) throws Throwable {
        System.out.println("RUN custom_notification "+PROFILE+(CANDIDATE?" candidate only":" production manifest"));
        List<String> failures=new ArrayList<>();
        var suites=new LinkedHashMap<String,Suite>();suites.put("startup-fallback",CustomNotificationChecks::startupAndFallback);suites.put("native-dnd-keyword",CustomNotificationChecks::nativePriorityAndDnd);suites.put("filters-sound",CustomNotificationChecks::sourceFiltersAndSound);suites.put("three-installer-coexistence",CustomNotificationChecks::coexist);suites.put("message-sharing",CustomNotificationChecks::messageSharing);suites.put("capacity-rollback",CustomNotificationChecks::failuresAndCapacity);suites.put("account-late",CustomNotificationChecks::accountAndLate);
        suites.put("delivery-merge",CustomNotificationActionChecks::deliveryMerge);
        suites.put("action-security",CustomNotificationActionChecks::actionSecurity);
        suites.put("reply-failure-late",CustomNotificationActionChecks::replyFailureAndLate);
        suites.put("filter-source-boundaries",CustomNotificationActionChecks::filterSourceBoundaries);
        suites.put("publication-handoff",CustomNotificationActionChecks::publicationHandoff);
        suites.put("cleanup-handoff",CustomNotificationActionChecks::cleanupHandoff);
        suites.put("preparation-lifecycle",CustomNotificationActionChecks::preparationLifecycle);
        suites.put("acknowledgement-failures",CustomNotificationActionChecks::acknowledgementFailures);
        suites.put("native-cold-readiness",CustomNotificationNativeChecks::coldReadiness);
        suites.put("builder-fallback-contract",CustomNotificationNativeChecks::builderContract);
        suites.put("native-payload-selection",CustomNotificationNativeChecks::payloadSelection);
        suites.put("profile-rule-ownership",CustomNotificationNativeChecks::profileRuleOwnership);
        for(var suite:suites.entrySet())if(arguments.length==0||Arrays.asList(arguments).contains(suite.getKey()))try{suite.getValue().run();}catch(Throwable failure){failures.add(suite.getKey()+": "+failure);System.err.println("FAIL "+suite.getKey());failure.printStackTrace();}
        if(!failures.isEmpty())throw new AssertionError("Notification verification failures retained: "+failures);
        System.out.println("PASS real notification behavioral/coexistence suites; assertions="+assertions+"; no ART/OS notification/real avatar pixels/ringtone/long-term performance claim");
    }
}
