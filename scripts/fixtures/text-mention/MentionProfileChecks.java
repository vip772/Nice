package com.nice.mm.runtime;

import static com.nice.mm.runtime.GameEmojiChecks.check;
import static com.nice.mm.runtime.GameEmojiChecks.invoke;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Actual mention and game owners, with explicit observer and native-row doubles. */
public final class MentionProfileChecks {
    static FeatureEnvironment env;
    static boolean modern;
    private static final String id=MentionExtensionSettings.ID;
    private static Class<?> type(String old,String current)throws ClassNotFoundException{return Class.forName(modern?current:old);}
    static void admission()throws Exception {
        try(var s=new SpecifiedMentionInstallationChecks.Case()){
            s.values.put(MentionExtensionSettings.ENABLED.id(),true);
            s.values.put(MentionExtensionSettings.HIGHLIGHT.id(),true);
            for(var cap:List.of(HostCapability.MENTION_EXTENSION,HostCapability.DIRECTORY,
                    HostCapability.DEX,HostCapability.GAME_EMOJI_SEND)){
                var caps=new HashSet<>(env.capabilities());caps.remove(cap);
                s.registry.apply(s.values,new FeatureEnvironment(env.profile(),caps));
                check("UNSUPPORTED".equals(s.registry.states().get(id))&&nativeHooks.isEmpty(),"missing "+cap);
            }
            s.registry.apply(s.values,HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            check("UNSUPPORTED".equals(s.registry.states().get(id))&&nativeHooks.isEmpty(),"unknown profile");
            check(s.errors.isEmpty(),"unexpected admission error "+s.errors);
        }
    }
    static void complete()throws Exception {
        try(var s=new SpecifiedMentionInstallationChecks.Case()){
            for(var key:List.of(MentionExtensionSettings.ALL,MentionExtensionSettings.EMOJI,MentionExtensionSettings.HIGHLIGHT,
                    MentionExtensionSettings.NOTICE,MentionExtensionSettings.AVATAR))s.values.put(key.id(),true);
            s.mode(true,true,3);
            check(s.errors.isEmpty()&&"ENABLED".equals(s.registry.states().get(id)),"all settings "+s.errors);
            var slots=(ResourceBudget)field(s.services,RuntimeServices.class,"cacheEntries");
            var bytes=(ResourceBudget)field(s.services,RuntimeServices.class,"cacheBytes");
            long active=slots.used(id);
            System.out.println("All settings metadata entries="+active+" bytes="+bytes.used(id));
            var plan=new FeatureResourcePlan(FeatureDefinitions.all());
            int limit=plan.budget(id).cacheEntries();
            check(active<=64 && limit-active>=64+32+1+16,"room for notices and a complete specified batch");
            long usedBytes=bytes.used(id);
            try(var extra=s.services.<Integer,String>cache(id)){
                for(int i=0;i<limit-active;i++)extra.put(i,"pending",256);
                check(slots.used(id)==limit,"at capacity");
                try{extra.put(-1,"overflow",256);throw new AssertionError("overflow accepted");}
                catch(java.util.concurrent.RejectedExecutionException expected){}
                extra.remove(0);
                try{extra.put(-1,"overweight",plan.budget(id).cacheBytes());throw new AssertionError("byte overflow accepted");}
                catch(java.util.concurrent.RejectedExecutionException expected){}
                check(slots.used(id)==limit-1,"byte rejection returned slot");
                extra.put(-1,"retry",256);
            }
            check(slots.used(id)==active && bytes.used(id)==usedBytes,"release preserves live metadata");
            System.out.println("PASS mention slots="+limit+" total="+plan.total(FeatureBudget::cacheEntries)+" bytes="+plan.total(FeatureBudget::cacheBytes));
            var handles=(ResourceBudget)field(s.services,RuntimeServices.class,"handles");
            var owned=(ResourceBudget)field(s.services,RuntimeServices.class,"ownedHandles");
            System.out.println("All mention settings physical="+nativeHooks.size()+" handles="+handles.used(id)+" owned="+owned.used(id));
            var full=com.tencent.mm.ui.chatting.adapter.k.class.getMethod(modern?"C0":"E0",type("vv5.s0","qw5.s0"),int.class);
            var view=com.tencent.neattextview.textview.view.NeatTextView.class;
            var setter=view.getMethod("b",CharSequence.class);
            check(nativeHooks.containsKey(full)&&nativeHooks.containsKey(setter),"chat text rendering targets");
            if(modern)check(!nativeHooks.containsKey(view.getMethod("setHint",CharSequence.class)),"hint unaffected");
            var row=type("com.tencent.mm.storage.e9","com.tencent.mm.storage.f9");
            var avatar=com.tencent.mm.ui.chatting.viewitems.b0.class.getMethod("o",com.tencent.mm.ui.chatting.viewitems.h0.class,
                    type("gk5.d","wk5.d"),String.class,row);
            check(nativeHooks.containsKey(avatar),"avatar observer");
            var quote=com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class.getMethod(modern?"Q0":"V0",String.class,Integer.class,HashMap.class);
            check(nativeHooks.containsKey(quote)&&nativeHooks.containsKey(GameEmojiChecks.sender()),"input and emoji targets");
            for(int i=0;i<16;i++)s.quote("room@chatroom","小薇",true);
            check(s.errors.isEmpty() && s.nativeReplies==16 && slots.used(id)>=active+16,"specified quote batch with all settings "+s.errors);
            long beforeRoom=slots.used(id);
            var store=s.getClass().getDeclaredMethod("store",row);
            var command=row.getConstructor().newInstance();
            row.getField("field_type").setInt(command,1);row.getField("field_isSend").setInt(command,1);
            row.getField("field_talker").set(command,"room@chatroom");row.getField("field_content").set(command,"#aa hello");
            Runnable send=()->{try{store.invoke(s,command);}catch(ReflectiveOperationException e){throw new AssertionError(e);}};
            var members=com.nice.mm.runtime.host.HostDirectory.memberIds;
            try {
                com.nice.mm.runtime.host.HostDirectory.memberIds=List.of("bad id");
                android.os.Looper.onMain(send);s.settle();
                check(s.errors.size()==1 && s.errors.get(0) instanceof IllegalArgumentException,"failed member lookup reported "+s.errors);
                check(slots.used(id)==beforeRoom,"failed lookup returns room slot");
            } finally { com.nice.mm.runtime.host.HostDirectory.memberIds=members; }
            android.os.Looper.onMain(send);s.settle();
            check(slots.used(id)==beforeRoom+1 && s.errors.size()==1,"same room retry does not wait for stale placeholder");
            System.out.println("PASS all settings + 16 outgoing quotes + failed room preparation and immediate retry");
            int installed=attempts;
            s.values.put(com.nice.mm.core.config.ConfigSchema.LOGGING_ENABLED.id(),true);s.apply();
            check(attempts==installed,"unrelated setting preserves active hooks");
            s.mode(false,true,3);check(nativeHooks.isEmpty(),"complete close");
            check(slots.used(id)==0 && bytes.used(id)==0,"mention cache fully released");
        }
    }
    static void rendering()throws Exception {
        try(var s=new SpecifiedMentionInstallationChecks.Case()){
            s.values.put(MentionExtensionSettings.HIGHLIGHT.id(),true);
            s.values.put(MentionExtensionSettings.AVATAR.id(),true);
            s.mode(true,false,0);
            var adapter=new com.tencent.mm.ui.chatting.adapter.k();
            var full=adapter.getClass().getMethod(modern?"C0":"E0",type("vv5.s0","qw5.s0"),int.class);
            var view=new com.tencent.neattextview.textview.view.NeatTextView(s.activity);
            var setter=view.getClass().getMethod("b",CharSequence.class);
            var row=type("com.tencent.mm.storage.e9","com.tencent.mm.storage.f9");
            Object message=row.getConstructor().newInstance();
            var target=row.getField("field_talker");target.set(message,"room@chatroom");
            row.getField("field_type").setInt(message,1);
            row.getField("G").set(message,"<msgsource><atuserlist>fixture-account</atuserlist></msgsource>");
            if(modern)adapter.data.add(message);else{
                var item=new am5.d();item.d=new hn5.a();item.d.b=(com.tencent.mm.storage.e9)message;adapter.data.add(item);
            }
            String text="@成员\u2005 正文";row.getField("field_content").set(message,text);
            CharSequence[] rendered={null};
            Runnable display=()->invoke(setter,view,new Object[]{text},args->{rendered[0]=(CharSequence)args[0];return null;});
            var root=new android.view.ViewGroup(s.activity);root.setPadding(1,2,3,4);
            var holder=new com.tencent.mm.ui.chatting.viewitems.h0();holder.convertView=root;
            holder.avatarIV=new android.view.View(s.activity);root.addView(holder.avatarIV);
            var bind=new com.tencent.mm.ui.chatting.viewitems.b0();
            var avatar=bind.getClass().getMethod("o",holder.getClass(),type("gk5.d","wk5.d"),String.class,row);
            Runnable show=()->android.os.Looper.onMain(()->{
                invoke(full,adapter,new Object[]{null,0},a->{display.run();return null;});
                invoke(avatar,bind,new Object[]{holder,null,"",message},a->null);
            });
            show.run();
            check(s.errors.isEmpty()&&rendered[0] instanceof android.text.Spanned,"group highlight "+s.errors);
            var spans=(android.text.Spanned)rendered[0];
            var links=spans.getSpans(0,text.length(),android.text.style.ClickableSpan.class);
            check(links.length==1&&spans.getSpanStart(links[0])==0&&spans.getSpanEnd(links[0])==3,"exact @ range");
            check(root.getOverlay().decorations.size()==1&&root.getPaddingTop()+root.getPaddingBottom()>6,"avatar badge");
            display.run();check(rendered[0]==text,"binding scope cleared");
            target.set(message,"private");show.run();
            check(rendered[0]==text&&root.getPaddingTop()==2&&root.getPaddingBottom()==4,"private row restored");
            target.set(message,"room@chatroom");show.run();s.mode(false,false,0);
            check(s.errors.isEmpty()&&root.layoutHooks.isEmpty()&&holder.avatarIV.layoutHooks.isEmpty()&&root.attaches.isEmpty()
                    &&root.getOverlay().decorations.isEmpty()&&root.getPaddingTop()==2&&root.getPaddingBottom()==4,"badge release "+s.errors);
        }
        System.out.println("PASS full binding, exact highlight, private reuse, avatar padding and cleanup");
    }
    static void notices()throws Exception {
        var errors=new ArrayList<Throwable>();FeatureContext[] current={null};
        var schema=com.nice.mm.core.config.ConfigSchema.standard();var values=new HashMap<>(schema.defaults());
        try(var services=new RuntimeServices(api(),errors::add);var registry=new FeatureRegistry(schema,services,"com.tencent.mm",errors::add)){
            var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(id)).findFirst().orElseThrow();
            registry.register(definition,c->current[0]=c);
            values.put(MentionExtensionSettings.ENABLED.id(),true);values.put(MentionExtensionSettings.NOTICE.id(),true);
            registry.apply(values,env);com.nice.mm.runtime.features.mention.MentionNoticeChecks.run(current[0]);
            check(errors.isEmpty(),"notices "+errors);
        }
    }
    static void textReplacements()throws Exception {
        var row=type("com.tencent.mm.storage.e9","com.tencent.mm.storage.f9");
        var route=com.tencent.mm.pluginsdk.model.app.k0.class.getMethod(modern?"W":"U",com.tencent.mm.pluginsdk.model.app.s0.class);
        var serializer=type("vu1.d1","aw1.d1").getMethod("a",row);
        for(boolean all:new boolean[]{false,true})try(var s=new SpecifiedMentionInstallationChecks.Case()){
            s.values.put(MentionExtensionSettings.ALL.id(),all);
            s.mode(true,!all,0);
            var store=s.getClass().getDeclaredMethod("store",row);
            var original=com.tencent.mm.pluginsdk.model.app.k0.textSender;
            com.tencent.mm.pluginsdk.model.app.k0.textSender=(app,room,source)->{
                check(Boolean.FALSE.equals(invoke(route,null,new Object[]{null},a->{throw new AssertionError("nested route");})),
                        "only the replacement claims the application message route");
                return original.send(app,room,source);
            };
            var text=row.getConstructor().newInstance();
            row.getField("field_type").setInt(text,1);row.getField("field_isSend").setInt(text,1);
            row.getField("field_talker").set(text,"room@chatroom");
            row.getField("field_content").set(text,all?"#aa hello":"@成员\u2005hello");
            var expected=all?List.of("wxid_one","wxid_two"):List.of("wxid_two");
            String source="<msgsource><foo>preserved</foo></msgsource>";
            row.getField("G").set(text,all?source:MentionPolicy.merge(source,expected));
            var result=store.invoke(s,text);
            check(result.equals(501L)&&s.stored.size()==1&&s.last()!=text,"exactly one replacement row");
            check(s.last().field_content.contains("<title>hello</title>")&&s.last().field_content.contains("<type>57</type>"),
                    "original command or visible name removed");
            check(s.last().G.contains("<foo>preserved</foo>")&&MentionPolicy.users(s.last().G).equals(expected),"roster and metadata");
            var serialized=invoke(serializer,null,new Object[]{s.last()},a->source);
            check(MentionPolicy.users((String)serialized).equals(expected),"serialization retains roster");
            check(Boolean.TRUE.equals(invoke(route,null,new Object[]{null},a->true)),"route restored after nested insert");
            row.getField("field_content").set(text,all?"#aa-not-a-command":"no mention");
            store.invoke(s,text);
            check(s.stored.size()==2&&s.last()==text&&com.tencent.mm.pluginsdk.model.app.k0.xmlSent==1,"unrelated text stays native");
            s.mode(false,!all,0);
            check(source.equals(invoke(serializer,null,new Object[]{s.stored.get(0)},a->source))&&s.errors.isEmpty(),"pending roster released");
        }
        System.out.println("PASS all-members command and hidden text, nested application route once, serialization and native pass-through");
    }
    static void emojiRequest(String room,long idValue,List<String> users) {
        try {
            var scene=type("c72.y","j82.y");var node=type("pc5.kk0","gd5.el0");
            var ctor=scene.getConstructor(String.class,String.class,com.tencent.mm.storage.emotion.EmojiInfo.class,
                    long.class,int.class,int.class);
            Object[] args={"",room,GameEmojiChecks.emoji(0),idValue,0,0};
            Object target=ctor.newInstance(args);Object nested=target;
            for(String part:List.of("d","a","a","e"))nested=nested.getClass().getField(part).get(nested);
            Object item=node.getConstructor().newInstance();var source=node.getField("p");
            ((List<Object>)nested).add(item);
            invoke(ctor,target,args,a->null);
            check(MentionPolicy.users((String)source.get(item)).equals(users),"request receives only its matching row");
            source.set(item,null);
            var op=node.getMethod("op",int.class,Object[].class);Object[] parameters={1,new Object[0]};
            invoke(op,item,parameters,a->{
                try{check(MentionPolicy.users((String)source.get(item)).equals(users),"roster restored before serialization");}
                catch(IllegalAccessException failure){throw new AssertionError(failure);}
                return 0;
            });
            Object foreign=node.getConstructor().newInstance();invoke(op,foreign,parameters,a->0);
            check(source.get(foreign)==null,"unrelated serializer receiver untouched");
        }catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
    }
    static void observe()throws Exception {
        Class<?> row=type("com.tencent.mm.storage.e9","com.tencent.mm.storage.f9");
        Class<?> store=type("com.tencent.mm.storage.f9","com.tencent.mm.storage.g9");
        Method insert=modern?store.getMethod("a",row,boolean.class,boolean.class):store.getMethod("Bb",row,boolean.class);
        for(boolean observerFirst:new boolean[]{false,true}) {
            var errors=new ArrayList<Throwable>();var events=new ArrayList<String>();
            try(var services=new RuntimeServices(api(),errors::add)) {
                boolean[] skip={false};
                FeatureInterceptor modify=call->{
                    events.add("mention");if(skip[0])return 810L;
                    Object result=call.proceed();events.add("return");return result;
                };
                java.util.function.Consumer<FeatureInvocation> after=call->{
                    check(call.result().equals(551L),"observer sees original result");events.add("script");
                };
                AutoCloseable first=observerFirst?services.after(insert,"script_plugins",after):services.modify(insert,id,modify);
                AutoCloseable second=observerFirst?services.modify(insert,id,modify):services.after(insert,"script_plugins",after);
                check(nativeHooks.size()==1,"one physical insert");
                Object test=row.getConstructor().newInstance();
                Object[] arguments=modern?new Object[]{test,true,false}:new Object[]{test,true};
                Object receiver=store.getConstructor().newInstance();
                var result=invoke(insert,receiver,arguments,a->{events.add("native");return 551L;});
                check(result.equals(551L)&&events.equals(List.of("mention","native","script","return")),"order "+events);
                events.clear();skip[0]=true;
                result=invoke(insert,receiver,arguments,a->{throw new AssertionError("no original for claimed action");});
                check(result.equals(810L)&&events.equals(List.of("mention")),"no observation without insertion");
                first.close();second.close();released(services);check(errors.isEmpty(),"ordered callback errors");
            }
        }
        for(boolean scriptFirst:new boolean[]{false,true})for(boolean scriptCloseFirst:new boolean[]{false,true})
            try(var s=new SpecifiedMentionInstallationChecks.Case()) {
                var observed=new AtomicInteger();var nativeCalls=new AtomicInteger();
                if(!scriptFirst)s.mode(true,true,3);
                var script=s.services.after(insert,"script_plugins",call->{
                    check(((Number)call.result()).longValue()>0,"stored result");observed.incrementAndGet();
                });
                try {
                    if(scriptFirst)s.mode(true,true,3);
                    check(s.errors.isEmpty()&&nativeHooks.containsKey(insert),"shared insert "+s.errors);
                    var physical=nativeHooks.get(insert);
                    Object test=row.getConstructor().newInstance();
                    Object[] arguments=modern?new Object[]{test,true,false}:new Object[]{test,true};
                    Object receiver=store.getConstructor().newInstance();
                    var error=new IllegalStateException("original");
                    try {
                        invoke(insert,receiver,arguments,a->{nativeCalls.incrementAndGet();throw error;});
                        throw new AssertionError("lost native error");
                    }catch(IllegalStateException failure){check(failure==error,"error identity");}
                    check(nativeCalls.get()==1&&observed.get()==0,"failure isolated");
                    s.send(s.make("one explicit choice"));
                    check(observed.get()==1&&s.stored.size()==1&&s.nativeRuns==0,"only successful actual row observed");
                    if(scriptCloseFirst)script.close();else s.mode(false,true,3);
                    check(nativeHooks.get(insert)==physical,"survivor retained physical target");
                    if(scriptCloseFirst){
                        s.send(s.make("second choice"));
                        check(observed.get()==1&&s.stored.size()==2&&s.nativeRuns==0,"mention survives");
                        s.mode(false,true,3);
                    }else{
                        invoke(insert,receiver,arguments,a->{nativeCalls.incrementAndGet();return 517L;});
                        check(observed.get()==2&&nativeCalls.get()==2,"script survives");
                    }
                    check(s.errors.isEmpty(),"shared insert error "+s.errors);
                }finally{script.close();}
                check(nativeHooks.isEmpty(),"shared close");
            }
        System.out.println("PASS shared insertion with script success observer, both orders, native once and failure identity");
    }
    public static void main(String[] args)throws Exception {
        modern=args[0].equals("3220");
        env=HostCapabilityManifest.environment(modern?HostProfile.V8080_3220:HostProfile.V8078_3180);
        if(modern&&args[1].equals("candidate")){
            var caps=new HashSet<>(env.capabilities());caps.add(HostCapability.MENTION_EXTENSION);
            env=new FeatureEnvironment(env.profile(),caps);
        }
        check(env.supports(HostCapability.MENTION_EXTENSION),"mention admission");
        check(!modern||!env.supports(HostCapability.LEGACY_CONTRACTS),"legacy forbidden");
        admission();complete();rendering();notices();textReplacements();
        SpecifiedMentionInstallationChecks.sending();SpecifiedMentionInstallationChecks.queueCapacity();
        SpecifiedMentionInstallationChecks.picker();SpecifiedMentionInstallationChecks.menuOwnership();
        SpecifiedMentionInstallationChecks.pickerAccount();SpecifiedMentionInstallationChecks.rollback();
        System.out.println("PASS explicit text/reply, manual roster, menu identity, account isolation, 16 slots, five rollbacks, retry");
        GameEmojiChecks.mentions();GameEmojiChecks.memberSelections();
        if(modern){type("b72.h","i82.h").getField("accept").setBoolean(null,true);GameEmojiChecks.memberSelections();}
        observe();
        System.out.println("PASS "+env.profile()+" "+args[1]+" mention extension with synthetic rows and host routes");
    }
}
