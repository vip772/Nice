package com.nice.mm.runtime;

import static com.nice.mm.runtime.CustomNotificationChecks.*;
import static com.nice.mm.runtime.NotificationActionFixture.*;
import static com.nice.mm.runtime.NotificationJvmBridge.*;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import com.nice.mm.core.feature.CustomNotificationSettings;
import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Drives cold native posts through real installers; only native DND/DB/thread/DEX boundaries are doubled. */
public final class CustomNotificationNativeChecks {
    private CustomNotificationNativeChecks() { }
    static void observeWithoutSettling(com.tencent.mm.storage.e9 message)throws Throwable {
        invoke(addMsg(),null,new Object[]{new com.tencent.mm.modelbase.p0(new pc5.k4()),new pc5.p35(),null},a->new com.tencent.mm.modelbase.q0(message));
    }
    public static void coldReadiness()throws Throwable {
        var module = Class.forName("com.nice.mm.runtime.host.customnotification.CustomNotificationNative")
                .getDeclaredMethod("module", android.app.Notification.class);
        module.setAccessible(true);
        var script = new android.app.Notification.Builder(APP, "Nice_script_plugin_notice").build();
        var unrelated = new android.app.Notification.Builder(APP, "Nice_script_plugin_notice_other").build();
        check(Boolean.TRUE.equals(module.invoke(null, script)) && Boolean.FALSE.equals(module.invoke(null, unrelated)),
                "generic PL notifications skip the native chat pipeline by exact channel only");
        for(String talker:List.of("friend","room@chatroom"))for(Boolean state:Arrays.asList(null,Boolean.FALSE,Boolean.TRUE))try(Run run=new Run()){
            run.rules(draft(talker).with("ignoreWechatDnd",false));if(state!=null)HostDirectory.dnd.put(talker,state);run.set(N,true);
            var message=message(talker,"first native message","",1,0);
            var borrowed=postNative(message,message.field_msgSvrId,false);run.settle();
            check(dndQueries.equals(List.of(talker)),"a matched off-main cold native post resolves its own DND exactly once: "+talker+"/"+state);
            check(moduleCount()==(Boolean.FALSE.equals(state)?1:0),"off-main cold native preserves the source DND true/null/false truth table: "+talker+"/"+state);
            check(NotificationManager.delivered.contains(borrowed)==(state==null),"only genuinely unknown DND keeps the original off-main native post: "+state);
            if(Boolean.FALSE.equals(state))check("native detail".contentEquals(lastModule().extras.getCharSequence(android.app.Notification.EXTRA_TEXT)),"cold takeover uses the copied native payload, not reconstructed fallback text");
            observeWithoutSettling(message);run.settle();run.advance(900);
            check(moduleCount()==(Boolean.FALSE.equals(state)?1:0),"native ownership prevents a second observed-message fallback in every DND state");run.healthy(N);
        }
        for(String talker:List.of("friend","room@chatroom"))try(Run run=new Run()){
            run.rules(draft(talker).with("ignoreWechatDnd",false));HostDirectory.dnd.put(talker,false);run.set(N,true);
            var message=message(talker,"main-thread cold message","",1,0);
            var borrowed=postNative(message,message.field_msgSvrId,true);
            check(dndQueries.isEmpty()&&NotificationManager.delivered.contains(borrowed),"main-thread cold post performs no DND I/O and preserves the native notification");
            observeWithoutSettling(message);run.settle();run.advance(900);
            check(moduleCount()==0,"later preparation must not duplicate the main-thread native-owned cycle");run.healthy(N);
        }
        reuseQueuedPreparation();doNotWaitForPreparation();closeDuringColdLookup();coldMentionRules();lateNativeDedup();
        try(Run run=new Run()){
            run.rules(draft("friend").with("ignoreWechatDnd",false));HostDirectory.dnd.put("friend",false);run.set(N,true);
            postNative(message("unrelated","unconfigured native","",1,0),1,false);
            postNative(message("friend","native without reliable identity","",1,0),0,false);
            check(dndQueries.isEmpty(),"unconfigured and no-identity native posts never perform cold DND lookups");run.healthy(N);
        }
        System.out.println("PASS cold native readiness: off-main private/group DND truth table, main-thread no-I/O native ownership, queued/in-flight preparation sharing, source mention/member boundary and both native/fallback dedup orders");
    }
    static void reuseQueuedPreparation()throws Throwable {
        for(String talker:List.of("friend","room@chatroom"))try(Run run=new Run()){
            run.rules(draft(talker).with("ignoreWechatDnd",false).with("blockAtAll",true));HostDirectory.dnd.put(talker,false);run.set(N,true);
            var occupied=new CountDownLatch(2);var releaseWorkers=new CountDownLatch(1);
            try {
                for(int i=0;i<2;i++)run.current.get(N).submit(()->{occupied.countDown();try{if(!releaseWorkers.await(5,TimeUnit.SECONDS))throw new AssertionError("occupied worker timeout");}catch(InterruptedException failure){throw new AssertionError(failure);}});
                check(occupied.await(5,TimeUnit.SECONDS),"both real shared workers are occupied before message admission");
                var message=message(talker,"member:\nqueued preparation","",1,0);observeWithoutSettling(message);
                var borrowed=postNative(message,message.field_msgSvrId,false);
                check(dndQueries.equals(List.of(talker))&&!NotificationManager.delivered.contains(borrowed),"matched off-main native takes over the same queued preparation before deciding to suppress the native post");
            } finally { releaseWorkers.countDown(); }
            run.settle();run.advance(900);
            check(dndQueries.equals(List.of(talker))&&moduleCount()==1,"the original queued preparation becomes a no-op; no duplicate DND read or native/fallback notification");run.healthy(N);
        }
    }
    static void doNotWaitForPreparation()throws Throwable {
        try(Run run=new Run()){
            run.rules(draft("friend").with("ignoreWechatDnd",false));HostDirectory.dnd.put("friend",false);run.set(N,true);
            block("dnd-query");var message=message("friend","in-flight preparation","",1,0);
            try {
                observeWithoutSettling(message);awaitEntered();
                var borrowed=postNative(message,message.field_msgSvrId,false);
                check(dndQueries.equals(List.of("friend"))&&NotificationManager.delivered.contains(borrowed),"native post never waits for or duplicates an already-running DND read");
            } finally { unblock(); }
            run.settle();run.advance(900);check(moduleCount()==0,"an in-flight preparation cannot later create a duplicate native-owned fallback");run.healthy(N);
        }
    }
    static void closeDuringColdLookup()throws Throwable {
        try(Run run=new Run()){
            run.rules(draft("friend").with("ignoreWechatDnd",false));HostDirectory.dnd.put("friend",false);run.set(N,true);
            var old=run.current.get(N);var message=message("friend","closing cold lookup","",1,0);
            var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();
            Thread nativeThread=new Thread(()->{try{postNative(message,message.field_msgSvrId,false);}catch(Throwable error){failure.set(error);}},"fixture-native-notify");
            block("dnd-query");nativeThread.start();
            try {
                awaitEntered();run.values.put(N+".enabled",false);run.registry.apply(run.values,ENV);
                check(budget(run.services,"cacheBytes")>=CustomNotificationSettings.STATE_BYTES,"a cold native lookup still holds its production state reservation after close begins");
                check(budget(run.services,"capabilityLeases")==1,"cold lookup retains its directory until actual exit");
                run.values.put(N+".enabled",true);run.registry.apply(run.values,ENV);
                check(run.current.get(N)==old,"a still-running native lookup cannot lose its state debt and admit a new generation early");
            } finally { unblock();nativeThread.join(5000); }
            check(!nativeThread.isAlive()&&failure.get()==null,"closed cold native lookup exits without replay or hidden failure");
            run.settle();check(moduleCount()==0&&dndQueries.equals(List.of("friend")),"closed cold lookup only preserves the original native post, never publishes late custom output");
            run.flush();run.errors.clear();run.healthy(N);check(run.current.get(N)!=old,"new generation is admitted after the original cold lookup actually exits");
        }
    }
    static void coldMentionRules()throws Throwable {
        for(String mention:List.of("notify@all","fixture-account","announcement@all",""))try(Run run=new Run()){
            run.rules(draft("room@chatroom").with("ignoreWechatDnd",false).with("blockAtAll",true).with("blockAtMe",true).with("onlyMembers","different-member"));
            HostDirectory.dnd.put("room@chatroom",false);run.set(N,true);
            String source=mention.isEmpty()?"":"<msgsource><atuserlist>"+mention+"</atuserlist></msgsource>";
            var message=message("room@chatroom","member:\nbody",source,1,0);var borrowed=postNative(message,message.field_msgSvrId,false);run.settle();
            boolean filtered=mention.equals("notify@all")||mention.equals("fixture-account");
            check(moduleCount()==(filtered?0:1)&&!NotificationManager.delivered.contains(borrowed),"cold off-main native applies only source @all/@me rules, preserves announcement-all, and does not apply fallback member filters: "+mention);
            check(lookups.equals(List.of(new Lookup("room@chatroom",message.field_msgSvrId))),"cold mention lookup uses only the current native talker/server identity");run.healthy(N);
        }
    }
    static void lateNativeDedup()throws Throwable {
        try(Run run=new Run()){
            run.rules(draft("friend").with("ignoreWechatDnd",false));HostDirectory.dnd.put("friend",false);run.set(N,true);
            var message=message("friend","fallback before late native","",1,0);fallback(run,message);
            var borrowed=postNative(message,message.field_msgSvrId,false);run.settle();
            check(moduleCount()==1&&!NotificationManager.delivered.contains(borrowed),"a late native post after the successful fallback is consumed without a second publication");run.healthy(N);
        }
    }
    static final class CountedText implements CharSequence {
        final String text;final int declaredLength;int copies;
        CountedText(String text){this(text,text.length());}
        CountedText(String text,int declaredLength){this.text=text;this.declaredLength=declaredLength;}
        public int length(){return declaredLength;}
        public char charAt(int index){return text.charAt(index);}
        public CharSequence subSequence(int start,int end){return text.subSequence(start,end);}
        public String toString(){copies++;return text;}
    }
    static String payloadText(android.app.Notification notice)throws Throwable {
        Class<?> type=Class.forName("com.nice.mm.runtime.host.customnotification.CustomNotificationNative");
        var extract=type.getDeclaredMethod("payload",android.app.Notification.class,boolean.class);extract.setAccessible(true);
        Object payload;
        try{payload=extract.invoke(null,notice,true);}catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}
        if(payload==null)return null;
        var text=payload.getClass().getDeclaredMethod("text");text.setAccessible(true);return(String)text.invoke(payload);
    }
    static void inputCapacity()throws Throwable {
        Class<?> type=Class.forName("com.nice.mm.runtime.host.customnotification.CustomNotificationMessageObserver");
        var preview=type.getDeclaredMethod("preview",String.class,int.class);preview.setAccessible(true);
        String astral="x".repeat(32767)+"\ud83d\ude00";
        String clipped=(String)preview.invoke(null,astral,32768);
        check(clipped.length()==32767&&!Character.isHighSurrogate(clipped.charAt(clipped.length()-1)),"display prefix never cuts a surrogate pair");
        var strict=type.getDeclaredMethod("bounded",String.class,int.class);strict.setAccessible(true);
        try{strict.invoke(null,"x".repeat(513),512);throw new AssertionError("identity capacity weakened");}
        catch(java.lang.reflect.InvocationTargetException expected){check(expected.getCause() instanceof IllegalArgumentException,"identity validation remains strict");}
        try(Run run=new Run()){
            run.rules(draft("friend"));run.set(N,true);
            Object runtime=owned(run.current.get(N),Class.forName("com.nice.mm.runtime.host.customnotification.CustomNotificationRuntime"));
            Object observer=field(runtime,"messages");
            var snapshot=type.getDeclaredMethod("snapshot",Object.class);snapshot.setAccessible(true);
            var edge=message("friend","x".repeat(32768),"",1,0);
            check(snapshot.invoke(observer,edge)!=null,"exact 32768 raw characters still accepted");
            edge.G="x".repeat(32769);check(snapshot.invoke(observer,edge)==null,"raw source XML is refused, never truncated or parsed as complete");
            for(int i=0;i<20;i++){
                var raw=message("friend","x".repeat(32769),"",1,i%2);
                add(run,raw);run.advance(900);check(moduleCount()==0,"oversized/sent AddMsg never retained for fallback");
                var notice=new android.app.Notification();buildNative(notice,"friend","x".repeat(32769),"safe summary");
                postItem(notice,"friend",raw.field_msgSvrId,true,i%2==0);run.settle();run.advance(900);
                check(android.app.NotificationManager.delivered.contains(notice)&&moduleCount()==0,"oversized native post passes through exactly once, without duplicate custom fallback");
            }
            run.healthy(N);
        }
        System.out.println("PASS capacity boundary: raw XML refusal/native pass-through 20 rounds, strict identities and UTF-16 display prefix");
    }
    public static void payloadSelection()throws Throwable {
        inputCapacity();
        final String nativeText="nice.custom_notification.native_text",nativeSummary="nice.custom_notification.native_summary";
        for(String winner:List.of(nativeText,nativeSummary,android.app.Notification.EXTRA_BIG_TEXT,android.app.Notification.EXTRA_TEXT,
                android.app.Notification.EXTRA_TEXT_LINES,android.app.Notification.EXTRA_SUMMARY_TEXT,"ticker")){
            var notice=new android.app.Notification();var selected=new CountedText("selected "+winner);
            var later=new CountedText("unselected oversized later source",32769);
            var ordered=List.of(nativeText,nativeSummary,android.app.Notification.EXTRA_BIG_TEXT,android.app.Notification.EXTRA_TEXT,
                    android.app.Notification.EXTRA_TEXT_LINES,android.app.Notification.EXTRA_SUMMARY_TEXT,"ticker");
            boolean chosen=false;
            for(String key:ordered){
                boolean current=key.equals(winner);if(current)chosen=true;
                if(key.equals(nativeText)||key.equals(nativeSummary))notice.extras.putString(key,current?"selected "+winner:chosen?"later native string":"");
                else if(key.equals(android.app.Notification.EXTRA_TEXT_LINES))notice.extras.putCharSequenceArray(key,new CharSequence[]{chosen?(current?selected:later):null});
                else if(key.equals("ticker"))notice.tickerText=current?selected:chosen?later:null;
                else notice.extras.putCharSequence(key,current?selected:chosen?later:null);
            }
            check(payloadText(notice).equals("selected "+winner),"payload keeps exact first usable source precedence: "+winner);
            check(later.copies==0,"unselected later styled sources never call toString: "+winner);
            check(selected.copies==((winner.equals(nativeText)||winner.equals(nativeSummary))?0:1),"only selected styled source copies once: "+winner);
        }
        for(String source:List.of(android.app.Notification.EXTRA_BIG_TEXT,android.app.Notification.EXTRA_TEXT,
                android.app.Notification.EXTRA_TEXT_LINES,android.app.Notification.EXTRA_SUMMARY_TEXT,"ticker")){
            var notice=new android.app.Notification();var oversized=new CountedText("no oversized allocation",32769);
            if(source.equals("ticker"))notice.tickerText=oversized;
            else if(source.equals(android.app.Notification.EXTRA_TEXT_LINES))notice.extras.putCharSequenceArray(source,new CharSequence[]{oversized});
            else notice.extras.putCharSequence(source,oversized);
            check(payloadText(notice)==null&&oversized.copies==0,"selected styled length 32769 declines without copying and preserves native ownership: "+source);
        }
        var notice=new android.app.Notification();var first=new CountedText("earlier");var last=new CountedText("last nonempty");
        notice.extras.putCharSequenceArray(android.app.Notification.EXTRA_TEXT_LINES,new CharSequence[]{first,null,"",last,"",null});
        check(payloadText(notice).equals("last nonempty")&&first.copies==0&&last.copies==1,"lastLine retains last nonempty selection without copying earlier history");
        notice=new android.app.Notification();first=new CountedText("earlier");last=new CountedText("   ");
        notice.extras.putCharSequenceArray(android.app.Notification.EXTRA_TEXT_LINES,new CharSequence[]{first,last,""});
        notice.extras.putCharSequence(android.app.Notification.EXTRA_SUMMARY_TEXT,"summary after blank last line");
        check(payloadText(notice).equals("summary after blank last line")&&first.copies==0&&last.copies==1,"blank last nonempty line falls through to summary rather than resurrecting earlier history");
        System.out.println("PASS native payload selection: lazy source precedence, later toString zero, selected 32769 refusal before copying and last nonempty line semantics");
    }
    public static void profileRuleOwnership()throws Throwable {
        var published=HostCapabilityManifest.environment(PROFILE);
        check(!MODERN || !published.supports(HostCapability.LEGACY_CONTRACTS),"no whole legacy grant on 3220");
        check(published.supports(HostCapability.CUSTOM_NOTIFICATION)!=CANDIDATE,"candidate and published runs are distinct");
        try(Run run=new Run()){
            run.rules(draft("friend"));run.values.put(N+".enabled",true);
            for(var missing:List.of(HostCapability.CUSTOM_NOTIFICATION,HostCapability.DIRECTORY,HostCapability.DEX)){
                var caps=new java.util.HashSet<>(ENV.capabilities());caps.remove(missing);
                run.registry.apply(run.values,new FeatureEnvironment(PROFILE,caps));
                check("UNSUPPORTED".equals(run.registry.states().get(N))&&hooks.isEmpty()&&run.current.isEmpty()
                    &&budget(run.services,"capabilityLeases")==0,"missing "+missing+" rejected before installer");
            }
            run.flush();run.healthy(N);
            check(hooks.size()==12&&budget(run.services,"capabilityLeases")==1&&budget(run.services,"afterSubscriptions")==2,
                    "five exclusive, five shared, two after; direct path takes directory only");
            var delegate=com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("c",pc5.k4.class,Object.class,int.class,pc5.p35.class,tn3.e5.class);
            check(SharedPaymentMessages.accepts(addMsg(),N)&&!SharedPaymentMessages.accepts(delegate,N)&&!hooks.containsKey(delegate),"only successful b is eligible");
            var old=run.current.get(N);
            var unknown=HostCapabilityManifest.environment(HostProfile.UNKNOWN);
            run.registry.apply(run.values,unknown);
            check(hooks.isEmpty()&&!old.isActive(),"profile loss retires callbacks before deferred cleanup");
            run.settle();run.registry.apply(run.values,unknown);
            check(hooks.isEmpty()&&!old.isActive()&&"UNSUPPORTED".equals(run.registry.states().get(N)),"unknown host retires the generation");
            run.flush();run.healthy(N);check(run.current.get(N)!=old,"fresh generation after profile restoration");
            Object runtime=owned(run.current.get(N),Class.forName("com.nice.mm.runtime.host.customnotification.CustomNotificationRuntime"));
            Object observer=field(runtime,"messages");var snapshot=observer.getClass().getDeclaredMethod("snapshot",Object.class);snapshot.setAccessible(true);
            for(String chat:List.of("unmatched","room@chatroom","gh_unmatched","filehelper")){
                var raw=message(chat,"not selected","",1,0);
                check(snapshot.invoke(observer,raw)==null,"no out-of-scope message snapshot "+chat);
                add(run,raw);var n=new Notification();buildNative(n,chat,"unselected","unselected");
                check(n.extras.isEmpty(),"no out-of-scope builder metadata");
                postItem(n,chat,raw.field_msgSvrId,false,true);run.advance(900);
                check(NotificationManager.delivered.contains(n)&&n.extras.isEmpty()&&moduleCount()==0,"unselected native remains original");
            }
            check(dndQueries.isEmpty()&&lookups.isEmpty()&&android.os.Handler.pending()==0,"unselected paths start no preparation");
            var reused=new Notification();reused.extras.putString("sentinel","original");
            buildNative(reused,"friend","first","unused");buildNative(reused,"unmatched","second","unused");
            check(reused.extras.size()==1,"builder reuse revokes preceding identity and detail");
            buildNative(reused,"friend","first","unused");postItem(reused,"unmatched",34,true,true);
            check(reused.extras.size()==1&&moduleCount()==0,"unmatched item revokes an earlier matched builder");
            buildNative(reused,"friend","old configuration","unused");run.rules(draft("friend").with("showDetail",false));run.flush();run.healthy(N);
            postItem(reused,"friend",35,true,true);run.settle();
            check(reused.extras.size()==1&&moduleCount()==0,"prior generation cannot claim an item after reconfiguration");
            var styled=new CountedText("must not be copied");reused.extras.putCharSequence(Notification.EXTRA_TEXT,styled);
            buildNative(reused,"friend","private","summary");
            check(!reused.extras.containsKey("nice.custom_notification.native_text")&&!reused.extras.containsKey("nice.custom_notification.native_summary"),"hidden builder skips detail");
            postItem(reused,"friend",36,true,true);run.settle();
            check(styled.copies==0&&reused.extras.size()==2&&moduleCount()==1&&"[收到一条新消息]".contentEquals(lastModule().extras.getCharSequence(Notification.EXTRA_TEXT)),"hidden tagged post never copies body or leaks metadata");
            run.healthy(N);
        }
        templateOwnership();
        System.out.println("PASS profile gates, lease count, explicit exclusions, all templates, hidden/reused native data and fragment entry/exit");
    }
    private static void templateOwnership()throws Throwable {
        try(Run run=new Run()){
            String defaults="{\"enabled\":true,\"sound\":false,\"ignoreWechatDnd\":true,\"quickReply\":true,\"markRead\":true}";
            for(var key:List.of(CustomNotificationSettings.DEFAULT_PRIVATE,CustomNotificationSettings.DEFAULT_GROUP,CustomNotificationSettings.DEFAULT_OFFICIAL))run.values.put(key.id(),defaults);
            run.rules(draft("disabled").with("enabled",false),draft("off@chatroom").with("enabled",false),draft("gh_off").with("enabled",false),draft("friend"));run.set(N,true);
            for(String chat:List.of("disabled","off@chatroom","gh_off","\u00a0disabled ","filehelper")){
                var raw=message(chat,"disabled","",1,0);fallback(run,raw);var notice=nativeNotice(run,raw,raw.field_msgSvrId);
                check(moduleCount()==0&&NotificationManager.delivered.contains(notice)&&notice.extras.size()==1,"no enabled template fallback for "+chat);
            }
            for(String chat:List.of("private","group@chatroom","gh_test")){
                fallback(run,message(chat,"normal","",1,0));var n=lastModule();
                check(n.actions.length==2&&chat.equals(n.extras.getString(CustomNotificationActionChecks.TALKER)),"opted-in category binds actions to "+chat);
            }
            check(moduleCount()==3&&textAttempts.isEmpty()&&xmlAttempts.isEmpty()&&readAttempts.isEmpty(),"display alone initiates no action");
            var activity=new android.app.Activity();var fragment=new com.tencent.mm.ui.chatting.ChattingUIFragment();
            var enter=fragment.getClass().getDeclaredMethod(MODERN?"Z0":"a1");var exit=fragment.getClass().getDeclaredMethod(MODERN?"b1":"c1");
            mainThread(a->{for(var listener:APP.lifecycles)listener.onActivityResumed(activity);return invoke(enter,fragment,new Object[0],v->null);});
            fallback(run,message("friend","visible fragment","",1,0));check(moduleCount()==3,"entered fragment suppresses only its foreground chat");
            mainThread(a->invoke(exit,fragment,new Object[0],v->null));fallback(run,message("friend","after exit","",1,0));
            check(moduleCount()==4&&lastModule().actions.length==0,"correct exit method and exact button override");run.healthy(N);
        }
    }
    public static void builderContract()throws Throwable {
        String builderType=builder().getParameterTypes()[0].getPackageName();
        ClassLoader normal=CustomNotificationNativeChecks.class.getClassLoader();
        ClassLoader missingFixed=new ClassLoader(normal){
            @Override protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
                if(name.equals("com.tencent.mm.booter.notification.e0"))throw new ClassNotFoundException("fixed builder deliberately unavailable");
                return super.loadClass(name,resolve);
            }
        };
        Application alternate=new Application(){@Override public ClassLoader getClassLoader(){return missingFixed;}};
        AtomicInteger queries=new AtomicInteger();
        try(Run run=new Run(alternate)){
            var identity=new HostIdentity("com.tencent.mm","com.tencent.mm",PROFILE.versionCode(),1,normal,List.of(new HostIdentity.Source("fixture.dex",1,1)));
            ((HostCapabilities)field(run.services,"capabilities")).register(HostDomains.DEX,()->new DexLocator(identity,source->new DexLocator.Backend(){
                public List<String> methods(com.nice.mm.core.host.DexQuery query){queries.incrementAndGet();return List.of("Lcom/tencent/mm/booter/notification/e0;->renamed(L"+builderType+"/a;)Landroid/app/Notification;");}
                public void close(){}
            },()->{},4));
            run.rules(draft("friend"));run.values.put(N+".enabled",true);run.once();
            check(queries.get()==1,"actual DEX fallback was consulted for the missing fixed builder");
            boolean unsupported=false;
            for(Throwable failure:run.errors)for(Throwable cause=failure;cause!=null;cause=cause.getCause())unsupported|=cause instanceof NoSuchMethodException;
            check(unsupported&&!"ENABLED".equals(run.registry.states().get(N)),"same-shape renamed builder is explicitly unsupported before it can consume an extra exclusive hook");
            check(hooks.isEmpty()&&android.content.Context.receivers.isEmpty()&&budget(run.services,"handles")==0,"actual installer rolls back all preceding hooks and ownership after unsupported shared-builder fallback");
        }
        check(alternate.lifecycles.isEmpty(),"unsupported alternate loader leaves no lifecycle callback");
        System.out.println("PASS actual installer rejects a shape-compatible renamed DEX builder outside e0.b and rolls back without budget expansion");
    }
}
