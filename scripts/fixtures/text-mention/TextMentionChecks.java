package com.nice.mm.runtime;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.mention.*;
import com.nice.mm.runtime.host.*;
import com.tencent.mm.pluginsdk.model.app.k0;
import com.tencent.mm.storage.*;
import com.tencent.mm.ui.chatting.component.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.GameEmojiChecks.check;
import static com.nice.mm.runtime.GameEmojiChecks.invoke;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Real text/mention installers and resource owners. Native bodies and SQLite are explicit doubles. */
public final class TextMentionChecks {
    private static final String ROOM = "room@chatroom", SELF = "fixture-account", TOKEN = "atuserlist";
    private static final String ZERO = "@\u200b\u2005正文";
    private static final List<String> ONE = List.of(SELF, "wxid_one");
    private static final Constructor<pm> INIT;
    private static final Constructor<v51.r0> LEGACY;
    private static final Method RUN, ART, INSERT, PPC, REPAIR;
    static {
        try {
            INIT = pm.class.getConstructor(om.class, boolean.class, String.class, y3.class, String.class,
                    boolean.class, String.class, String.class, String.class, int.class, Map.class, String.class,
                    String.class, tn3.f4.class, Context.class);
            LEGACY = v51.r0.class.getConstructor(String.class, String.class, int.class, int.class, Object.class, String.class);
            RUN = pm.class.getMethod("run"); ART = om.class.getMethod("Q", int.class, int.class, Intent.class);
            INSERT = f9.class.getMethod("Bb", e9.class, boolean.class);
            PPC = x51.q.class.getMethod("i", lf5.z.class, of5.b.class, kotlin.coroutines.Continuation.class);
            REPAIR = qh0.p.class.getMethod("C", r96.l.class, kotlin.coroutines.Continuation.class);
        } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
    }
    enum Backend { LEGACY, PPC, REPAIR }
    static final class Case implements AutoCloseable {
        final Application app = new Application();
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry features = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String,Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        final List<e9> stored = new CopyOnWriteArrayList<>();
        final AtomicInteger originalRuns = new AtomicInteger();
        Case() throws Exception {
            var capabilities = (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
            capabilities.register(HostDomains.DIRECTORY, HostDirectory::new);
            var route = new TextMentionRouting();
            for (var d : FeatureDefinitions.all()) {
                if (d.id().equals(TextMentionSettings.ID)) features.register(d, c -> TextMentionFeature.install(c, app, route));
                if (d.id().equals(MentionExtensionSettings.ID)) features.register(d, c -> MentionExtensionFeature.install(c, app, route));
            }
            HostDirectory.memberIds=ONE; HostDirectory.emojiAccount=SELF; HostDirectory.textRead=null;
            HostDirectory.textDatabase=null; HostDirectory.textLoads.set(0); k0.xmlSent=0; Toast.shown=0;
            values.put(MentionExtensionSettings.ALL.id(), false);
            values.put(MentionExtensionSettings.HIDDEN.id(), false);
            values.put(MentionExtensionSettings.COMMAND.id(), "#aa");
            values.put(MentionExtensionSettings.EMOJI.id(), false);
            values.put(MentionExtensionSettings.HIGHLIGHT.id(), false);
            values.put(MentionExtensionSettings.NOTICE.id(), false);
            values.put(MentionExtensionSettings.AVATAR.id(), false);
        }
        void apply(){features.apply(values,3180);}
        void text(boolean enabled){values.put(TextMentionSettings.ENABLED.id(),enabled);apply();}
        void old(boolean enabled){
            values.put(MentionExtensionSettings.ENABLED.id(),enabled);
            values.put(MentionExtensionSettings.ALL.id(),enabled);
            values.put(MentionExtensionSettings.HIDDEN.id(),enabled);
            apply();
        }
        String state(String id){return features.states().get(id);}
        long handles(String fieldName,String id) throws Exception {
            return ((ResourceBudget) field(services,RuntimeServices.class,fieldName)).used(id);
        }
        pm make(String body){return make(ROOM,ROOM,body,0,null,false);}
        pm make(String current,String room,String body,int flag,Map<String,String> source,boolean local) {
            om composer=new om();
            return (pm) invoke(INIT,null,new Object[]{composer,local,"",null,"",false,current,room,body,flag,
                    source,null,null,null,app},a->new pm(composer,local,"",null,"",false,(String)a[6],(String)a[7],
                            (String)a[8],(Integer)a[9],cast(a[10]),null,null,null,app));
        }
        @SuppressWarnings("unchecked") static Map<String,String> cast(Object source){return (Map<String,String>) source;}
        e9 row(pm work) {
            var row=new e9(); row.field_talker=work.m; row.field_content=work.n; row.field_isSend=1; row.field_type=1;
            if ((work.o&1)!=0 && work.p!=null && !work.p.isEmpty()) {
                StringBuilder source=new StringBuilder("<msgsource>");
                work.p.forEach((k,v)->source.append('<').append(k).append('>').append(v).append("</").append(k).append('>'));
                row.r3(source.append("</msgsource>").toString());
            }
            return row;
        }
        Object store(e9 row){return invoke(INSERT,new f9(),new Object[]{row,true},a->{stored.add((e9)a[0]);return 22L;});}
        Runnable send(pm work,Backend backend){
            return (Runnable) invoke(RUN,work,new Object[0],a->{
                originalRuns.incrementAndGet();
                switch(backend){
                    case LEGACY -> invoke(LEGACY,null,new Object[]{work.m,work.n,1,work.o,work.p,""},args->store(row(work)));
                    case PPC -> {
                        var stage=new x51.q(new v51.r1(work.m,work.n,work.p));
                        var row=row(work);
                        return (Runnable) ()-> invoke(PPC,stage,new Object[3],args->store(row));
                    }
                    case REPAIR -> {
                        var repair=new qh0.p(new ph0.f(work.m,work.n,work.p));
                        // The repair worker creates its row and then persists the source update.
                        return (Runnable) ()-> invoke(REPAIR,repair,new Object[2],args->{stored.add(row(work));return null;});
                    }
                }
                return null;
            });
        }
        e9 last(){return stored.get(stored.size()-1);}
        @Override public void close() throws Exception {
            HostDirectory.textRead=null; HostDirectory.textDatabase=null; HostDirectory.emojiAccount=SELF;
            features.close(); Handler.drain(); features.close(); services.close(); released(services);
            check(Handler.pending()==0 && handles("ownedHandles",TextMentionSettings.ID)==0,"Text owner/alert released");
        }
    }
    static void complete(Runnable task){if(task!=null)task.run();}
    static void assertRow(e9 row,String text,List<String> members){
        check(row.field_type==1 && row.field_content.equals(text),"Original exact plain body/type");
        check(MentionPolicy.users(row.G).equals(members),"Exact ordinary mention recipients");
    }
    static void normal() throws Exception {
        try(var s=new Case()) {
            s.apply(); check(nativeHooks.isEmpty(),"Default off");
            var before=s.make("关闭"); s.text(true);
            check(s.state(TextMentionSettings.ID).equals("ENABLED") && nativeHooks.size()==3,"Independent owner installs");
            check(s.handles("handles",TextMentionSettings.ID)==4 && s.handles("ownedHandles",TextMentionSettings.ID)==1,"Idle budgets");
            s.send(before,Backend.LEGACY); assertRow(s.last(),"关闭",List.of());
            String text="文字 123！？\n原样@符号";
            for(var backend:Backend.values()) {
                var nativeMap=new HashMap<>(Map.of("similar_paste_seq","4"));
                var job=s.make(ROOM,ROOM,text,8,nativeMap,false);
                check(job.o==9 && job.p instanceof HashMap && !job.p.containsKey(TOKEN) && !nativeMap.containsKey(TOKEN),"Deferred source, retained flags, caller Map untouched");
                complete(s.send(job,backend)); assertRow(s.last(),text,List.of("wxid_one"));
                check(s.last().G.contains("<similar_paste_seq>4</similar_paste_seq>"),"Preserve other map entries");
            }
            var manual=new HashMap<>(Map.of(TOKEN,"<![CDATA[wxid_manual]]>")); int start=HostDirectory.textLoads.get();
            var explicit=s.make(ROOM,ROOM,"手动",1,manual,false);
            check(explicit.p==manual,"Keep explicit native map"); s.send(explicit,Backend.LEGACY);
            assertRow(s.last(),"手动",List.of("wxid_manual"));
            for(var job:List.of(s.make("private","private","私聊",0,null,false),
                    s.make(ROOM,"other@chatroom","非当前群",0,null,false),s.make(ROOM,ROOM,"特殊本地",0,null,true))) {
                s.send(job,Backend.LEGACY); assertRow(s.last(),job.n,List.of());
            }
            var art=(pm) invoke(ART,new om(),new Object[]{207,0,null},args->s.make(ROOM,ROOM,"艺术表情",4,null,false));
            s.send(art,Backend.LEGACY); assertRow(s.last(),art.n,List.of());
            check(art.o==4 && HostDirectory.textLoads.get()==start,"Art/manual/special routes never borrow a roster");
            s.send(s.make("#aa 独立文字"),Backend.LEGACY); assertRow(s.last(),"#aa 独立文字",List.of("wxid_one"));
            var stale=s.make("旧代排队"); s.text(false); s.text(true); s.send(stale,Backend.LEGACY);
            assertRow(s.last(),stale.n,List.of());
            var failure=new IllegalStateException("host send fixture");
            try { invoke(RUN,s.make("宿主异常"),new Object[0],a->{throw failure;}); throw new AssertionError("Missing native error"); }
            catch(IllegalStateException expected){check(expected==failure,"Original exception propagates unchanged");}
            s.send(s.make("下一条"),Backend.LEGACY); assertRow(s.last(),"下一条",List.of("wxid_one"));
            check(s.errors.isEmpty(),"No unexpected failures " + s.errors);
        }
    }
    static void cooperative() throws Exception {
        for(boolean textFirst:new boolean[]{false,true}) try(var s=new Case()) {
            if(textFirst){s.text(true);s.old(true);} else{s.old(true);s.text(true);}
            check(s.errors.isEmpty() && s.state(MentionExtensionSettings.ID).equals("ENABLED"),"Old routes install independently " + s.errors);
            for(int n=0;n<20;n++) {
                int before=k0.xmlSent;
                s.send(s.make(ZERO),Backend.LEGACY); assertRow(s.last(),ZERO,List.of("wxid_one"));
                var delayed=s.send(s.make(ZERO),Backend.PPC);
                s.text(false); complete(delayed); assertRow(s.last(),ZERO,List.of("wxid_one"));
                check(k0.xmlSent==before,"Auto source was not replaced during either insertion");
                var manual=new HashMap<>(Map.of(TOKEN,"<![CDATA[wxid_one]]>"));
                s.send(s.make(ROOM,ROOM,ZERO,1,manual,false),Backend.LEGACY);
                check(k0.xmlSent==before+1,"Native hidden mention still replaces manual text");
                s.text(true); int queries=HostDirectory.textLoads.get();
                s.send(s.make("#aa 原指令"),Backend.LEGACY);
                check(k0.xmlSent==before+2 && HostDirectory.textLoads.get()==queries,"Old #aa has precedence, one send");
                s.old(false); s.send(s.make(ZERO),Backend.LEGACY); assertRow(s.last(),ZERO,List.of("wxid_one"));
                check(nativeHooks.size()==3,"Closing old affects only old targets");
                s.old(true); complete(s.send(s.make(ZERO),Backend.REPAIR)); assertRow(s.last(),ZERO,List.of("wxid_one"));
            }
            check(s.errors.isEmpty(),"Both sequences and repeated independent switches healthy " + s.errors);
        }
    }
    static List<String> roster(int count){
        var result=new ArrayList<String>(); result.add(SELF); result.add("notify@all"); result.add("filehelper");
        for(int n=0;n<count;n++)result.add("wxid_"+n);
        result.add("wxid_0"); return result;
    }
    static void limits() throws Exception {
        try(var s=new Case()) {
            s.text(true); HostDirectory.memberIds=roster(499);
            s.send(s.make("正好上限"),Backend.LEGACY);
            check(MentionPolicy.users(s.last().G).size()==499 && !s.last().G.contains("notify@all"),"Full 499 real recipients only");
            HostDirectory.memberIds=roster(500);s.send(s.make("不可截断"),Backend.LEGACY);
            HostDirectory.memberIds=List.of("wxid_other");s.send(s.make("不在群内"),Backend.LEGACY);
            HostDirectory.memberIds=ONE;
            HostDirectory.textRead=()->HostDirectory.emojiAccount="another-account";s.send(s.make("切换账户"),Backend.LEGACY);
            HostDirectory.emojiAccount=SELF;
            HostDirectory.textRead=()->HostDirectory.textDatabase=new Object();s.send(s.make("切换数据库"),Backend.LEGACY);
            HostDirectory.textDatabase=null;HostDirectory.textRead=null;
            check(s.originalRuns.get()==1 && Handler.pending()==1,"No downgrade or duplicate; one pending notice only");
            Handler.drain(); check(Toast.shown==1,"One failure notice shown");
            var entered=new CountDownLatch(2); var release=new CountDownLatch(1);
            HostDirectory.textRead=()->{entered.countDown();await(release);};
            var first=s.make("并发甲");var second=s.make("并发乙");
            var workers=Executors.newFixedThreadPool(2);
            try {
                var a=workers.submit(()->s.send(first,Backend.PPC));var b=workers.submit(()->s.send(second,Backend.PPC));
                await(entered);
                check(s.handles("handles",TextMentionSettings.ID)==6 && s.handles("ownedHandles",TextMentionSettings.ID)==3,"Exactly two counted borrows");
                s.send(s.make("超出并发"),Backend.LEGACY);
                check(s.originalRuns.get()==1 && Handler.pending()==1,"Third request rejected before native send");
                s.text(false);check(s.handles("ownedHandles",TextMentionSettings.ID)>0 && Handler.pending()==0,"Close retains entered work and cancels UI");
                s.text(true);check(!s.state(TextMentionSettings.ID).equals("ENABLED"),"Old work retains the generation");
                release.countDown(); check(a.get(5,TimeUnit.SECONDS)==null && b.get(5,TimeUnit.SECONDS)==null,"Late entered calls do not send");
                HostDirectory.textRead=null;s.apply();
                check(s.state(TextMentionSettings.ID).equals("ENABLED"),"After readers exit, reenable without leaking");
                s.send(s.make("恢复"),Backend.LEGACY); assertRow(s.last(),"恢复",List.of("wxid_one"));
            } finally { release.countDown(); workers.shutdownNow(); workers.awaitTermination(5,TimeUnit.SECONDS); }
        }
    }
    static void await(CountDownLatch latch){
        try{check(latch.await(5,TimeUnit.SECONDS),"Worker deadline");}
        catch(InterruptedException error){Thread.currentThread().interrupt();throw new AssertionError(error);}
    }
    static void rollback() throws Exception {
        for (Executable target:List.of(INIT,RUN,ART)) try(var s=new Case()) {
            s.old(true);var keep=new HashMap<>(nativeHooks);
            failTarget=target;
            try{s.text(true);}finally{failTarget=null;}
            check(nativeHooks.equals(keep) && s.state(TextMentionSettings.ID).equals("FAILED"),"Partial install rolls back only text");
            s.text(false);s.text(true);
            failUnhookTarget=RUN;
            try{s.text(false);check(nativeHooks.containsKey(RUN) && s.handles("handles",TextMentionSettings.ID)>0,"Unhook failure remains accounted");}
            finally{failUnhookTarget=null;}
            s.apply();check(nativeHooks.equals(keep),"Cleanup retry preserves existing owners");
        }
    }
    public static void main(String[] args) throws Exception {
        normal(); cooperative(); limits(); rollback();
        var plan=new FeatureResourcePlan(FeatureDefinitions.all());
        System.out.println("PASS text mention production installers: exact text/metadata across three backend doubles; 40 co-open cycles; limits, late drain and rollback");
        System.out.printf("BUDGET features=%d modify=%d handles=%d owned=%d leases=%d cache=%d/%d%n",
                plan.features(),plan.total(FeatureBudget::modifyingTargets),plan.total(FeatureBudget::handles),
                plan.total(FeatureBudget::ownedHandles),plan.total(FeatureBudget::capabilityLeases),
                plan.total(FeatureBudget::cacheBytes),FeatureResourcePlan.MAX_CACHE_BYTES);
    }
}
