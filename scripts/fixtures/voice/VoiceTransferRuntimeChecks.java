package com.nice.mm.runtime;

import android.app.Activity;
import android.os.Handler;
import android.view.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.voice.VoiceTransferFeature;
import com.nice.mm.runtime.host.forward.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Production installers/adapters/workers; only Android, host methods and native codec bodies are doubles. */
public final class VoiceTransferRuntimeChecks {
    static final String SAVE="chat_voice_save", FORWARD="multi_voice_forward", MERGE="multi_voice_merge";
    static final List<String> IDS=List.of(SAVE,FORWARD,MERGE);
    static final Method CREATE=VoiceExtensionRuntimeChecks.CREATE, CLICK=VoiceExtensionRuntimeChecks.CLICK;
    static final Method MULTI_CREATE, MULTI_CLICK;
    static final Constructor<?> CONSTRUCTOR;
    static {
        try {
            MULTI_CREATE=com.tencent.mm.ui.chatting.component.m5.class.getMethod("onCreateMMMenu",kj5.i4.class);
            MULTI_CLICK=com.tencent.mm.ui.chatting.component.n5.class.getMethod("onMMMenuItemSelected",MenuItem.class,int.class);
            CONSTRUCTOR=com.tencent.mm.ui.chatting.component.n5.class.getConstructor(
                com.tencent.mm.ui.chatting.component.l5.class,List.class,ck5.j.class,View.class);
            for(String type:List.of("VoiceTransferFiles","ForwardVoices")) {
                var f=Class.forName("com.nice.mm.runtime.host.forward."+type).getDeclaredField("loaded");
                f.setAccessible(true);f.setBoolean(null,true);
            }
        } catch(Exception e) {throw new ExceptionInInitializerError(e);}
    }
    static void register(Session s) {
        VoiceExtensionRuntimeChecks.register(s);
        for(var d:FeatureDefinitions.all()) if(IDS.contains(d.id())) s.registry.register(d,c->VoiceTransferFeature.install(c,s.app));
    }
    static void enable(Session s,String id,boolean value) throws Exception {
        s.values.put(id+".enabled",value);s.apply();settle(s);s.apply();
        if(value) {if(!"ENABLED".equals(s.registry.states().get(id))) s.errors.forEach(Throwable::printStackTrace);VoiceExtensionRuntimeChecks.enabled(s,id);}
    }
    static Object dispatch(Executable target,Object receiver,Object[] args,ForwardSharedChecks.Body body) throws Throwable {
        var hook=nativeHooks.get(target);check(hook!=null,"Installed "+target);int[] calls={0};
        var chain=(io.github.libxposed.api.XposedInterface.Chain)Proxy.newProxyInstance(
            VoiceTransferRuntimeChecks.class.getClassLoader(),new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class},(proxy,m,a)->switch(m.getName()) {
                case "getThisObject"->receiver;case "getArgs"->Arrays.asList(args);
                case "proceed","proceedWith"->{check(++calls[0]==1,"Host at most once");yield body.run(a==null||a.length==0?args:(Object[])a[a.length-1]);}
                default->throw new AssertionError(m);
            });
        return hook.intercept(chain);
    }
    static com.tencent.mm.ui.chatting.component.n5 capture(Activity page,List<?> messages) throws Throwable {
        var parent=new com.tencent.mm.ui.chatting.component.l5(new com.tencent.mm.ui.chatting.component.b5());
        var owner=new com.tencent.mm.ui.chatting.component.n5(parent,messages,new ck5.j(),new View(page));
        onUi(()->dispatch(CONSTRUCTOR,owner,new Object[]{parent,messages,new ck5.j(),new View(page)},a->null));
        return owner;
    }
    static kj5.i4 menu(com.tencent.mm.ui.chatting.component.n5 owner) throws Throwable {
        var menu=new kj5.i4(new Activity());
        var creator=new com.tencent.mm.ui.chatting.component.m5(owner.g);
        onUi(()->dispatch(MULTI_CREATE,creator,new Object[]{menu},a->null));return menu;
    }
    static void transitionsAndSharing() throws Throwable {
        for(boolean reverse:new boolean[]{false,true}) try(var s=new Session(false)) {
            register(s);s.apply();check(nativeHooks.isEmpty(),"Default off");
            var order=new ArrayList<>(IDS);if(reverse) Collections.reverse(order);
            for(int cycle=0;cycle<20;cycle++) {
                for(String id:order) enable(s,id,true);
                check(nativeHooks.size()==5,"Two single and three shared multi physical targets");
                for(String id:IDS) check(VoiceExtensionRuntimeChecks.charged(s,"cacheBytes",id)>0,"State admitted");
                var page=new Activity();
                var owner=capture(page,List.of(VoiceExtensionRuntimeChecks.message(1,"friend"),VoiceExtensionRuntimeChecks.message(2,"friend")));
                var m=menu(owner);
                check(m.findItem(0x4E43564D)!=null&&m.findItem(0x4E43564E)!=null,"Both all-voice actions coexist");
                check("N逐条转发语音".contentEquals(m.findItem(0x4E43564D).getTitle()),"Forward exact N title");
                check("N合并语音".contentEquals(m.findItem(0x4E43564E).getTitle()),"Merge exact N title");
                check(m.d.stream().noneMatch(i->i.getTitle().toString().contains("[H]")),"No old menu marker");
                var one=menu(capture(page,List.of(VoiceExtensionRuntimeChecks.message(3,"friend"))));
                check(one.findItem(0x4E43564D)!=null&&one.findItem(0x4E43564E)==null,"Merge needs two");
                var text=VoiceExtensionRuntimeChecks.message(4,"friend");text.field_type=1;
                var mixed=menu(capture(page,List.of(text,VoiceExtensionRuntimeChecks.message(5,"friend"))));
                check(mixed.findItem(0x4E43564D)==null&&mixed.findItem(0x4E43564E)==null,"Mixed selection untouched");
                for(String id:order) {
                    enable(s,id,false);
                    for(String survivor:IDS) if(Boolean.TRUE.equals(s.values.get(survivor+".enabled"))) VoiceExtensionRuntimeChecks.enabled(s,survivor);
                    check(VoiceExtensionRuntimeChecks.charged(s,"cacheBytes",id)==0,"Closed state released");
                }
                check(nativeHooks.isEmpty(),"All physical hooks released");
            }
            check(s.errors.isEmpty(),"Installer/cleanup errors "+s.errors);
        }
        for(String id:IDS) for(int position=1;position<=(id.equals(SAVE)?2:3);position++) try(var s=new Session(false)) {
            register(s);attempts=0;failAt=position;
            try{s.values.put(id+".enabled",true);s.apply();}finally{failAt=-1;}
            s.pump();check("FAILED".equals(s.registry.states().get(id)),"Partial failure reported");
            check(nativeHooks.isEmpty(),"Partial installation rolled back");s.errors.clear();
        }
        System.out.println("PASS three actual voice installers: default off, both install/close orders, 40 reopen cycles, all-voice menu gates, shared constructor, exact handles and partial rollback");
    }
    static ForwardPickerChecks.Client singleSave(Session s) throws Throwable {
        var m=new kj5.i4(new Activity());var row=new View(new Activity());row.setTag(VoiceExtensionRuntimeChecks.message(10,"friend"));
        onUi(()->dispatch(CREATE,new com.tencent.mm.ui.chatting.viewitems.o0(),new Object[]{m,row,null},a->null));
        var item=m.findItem(0x4E435653);check(item!=null&&item.getTitle().equals("保存"),"Save title");
        onUi(()->dispatch(CLICK,new com.tencent.mm.ui.chatting.viewitems.r0(),new Object[]{item,0},a->null));
        return new ForwardPickerChecks.Client(android.content.Context.launched);
    }
    static void saveAndCancellation() throws Throwable {
        try(var s=new Session(false)) {
            register(s);enable(s,SAVE,true);
            var input=Path.of(System.getProperty("nice.install.files"),"voice-transfer-source.mp3");Files.write(input,new byte[]{1,2,3});wb0.b.voicePath=input.toString();
            var client=singleSave(s);client.request(0);settle(s);
            s.errors.forEach(Throwable::printStackTrace);check(s.errors.isEmpty(),"Save worker failure "+s.errors);
            var directory=Path.of(s.app.getExternalMediaDirs()[0].getPath(),"Nice/Voice");
            try(var files=Files.list(directory)) {check(files.anyMatch(p->p.getFileName().toString().startsWith("Nice_voice_")),"Permanent MP3 published");}
            check(client.dismissed==1,"Save completion dismisses owned window");
            wb0.b.entered=new CountDownLatch(1);wb0.b.release=new CountDownLatch(1);
            var pending=singleSave(s);pending.request(0);check(wb0.b.entered.await(2,TimeUnit.SECONDS),"Worker entered source path");
            pending.action(0,0);wb0.b.release.countDown();s.pump();s.pump();
            wb0.b.entered=null;wb0.b.release=null;
            var retry=singleSave(s);retry.request(0);s.pump();s.pump();
            check(retry.dismissed==1,"Cancel-running operation releases single-operation slot for retry");
            enable(s,SAVE,false);check(VoiceExtensionRuntimeChecks.charged(s,"cacheBytes",SAVE)==0,"Output cleanup releases budget");
            check(s.errors.isEmpty(),"Save errors "+s.errors);
        } finally {wb0.b.entered=null;wb0.b.release=null;wb0.b.voicePath="";}
        System.out.println("PASS real save menu/worker/export/acknowledgement, cancellation during path lookup, fresh operation and close release; native codec body is a fixture");
    }
    static void sharedAdapter() throws Throwable {
        for(var target:List.of(MULTI_CREATE,MULTI_CLICK,CONSTRUCTOR)) for(boolean reverse:new boolean[]{false,true}) {
            var owners=new ArrayList<>(target==CONSTRUCTOR?List.of(FORWARD,MERGE):List.of("message_forward",FORWARD,MERGE));
            if(reverse) Collections.reverse(owners);
            try(var services=new RuntimeServices(api(),e->{})) {
                var installed=new LinkedHashMap<String,AutoCloseable>();var events=new ArrayList<String>();
                for(String id:owners) installed.put(id,services.modify(target,id,c->{events.add(id);return c.proceed();}));
                var hostCalls=new AtomicInteger();dispatch(target,new Object(),new Object[]{null,null,null,null},a->{hostCalls.incrementAndGet();return null;});
                check(hostCalls.get()==1&&events.size()==owners.size(),"All subscribers and one host");
                try{services.modify(target,"auto_transfer",FeatureInvocation::proceed);throw new AssertionError("Unreviewed sharing owner accepted");}catch(RejectedExecutionException expected){}
                for(String id:owners) {installed.remove(id).close();check(nativeHooks.size()==(installed.isEmpty()?0:1),"Independent shared release");}
                released(services);
            }
        }
        System.out.println("PASS three shared multi contracts, both subscription orders, independent close and unrelated-owner refusal");
    }
    static com.nice.mm.core.lifecycle.SharedTasks diskCleanup() throws Exception {
        var disk=Class.forName("com.nice.mm.runtime.host.forward.ForwardDisk");
        return (com.nice.mm.core.lifecycle.SharedTasks)field(null,disk,"CLEANUP");
    }
    static boolean idle(com.nice.mm.core.lifecycle.SharedTasks tasks) throws Exception {
        synchronized(tasks) {
            return ((Map<?,?>)field(tasks,tasks.getClass(),"owners")).values().stream()
                .allMatch(o->((com.nice.mm.core.lifecycle.TaskOwner)o).size()==0);
        }
    }
    static void settle(Session s) throws Exception {
        var tasks=(com.nice.mm.core.lifecycle.SharedTasks)field(s.services,RuntimeServices.class,"tasks");
        var cleanup=diskCleanup();
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);int stable=0;
        while(stable<3) {
            Handler.drain();
            stable=idle(tasks)&&idle(cleanup)&&Handler.pending()==0?stable+1:0;
            check(System.nanoTime()<deadline,"Voice workers/disk cleanup/UI settle");Thread.sleep(2);
        }
    }
    static void deferredDiskCleanup() throws Throwable {
        for(String id:List.of(FORWARD,MERGE))try(var s=new Session(false)) {
            register(s);enable(s,id,true);
            var cleanup=diskCleanup();com.nice.mm.core.lifecycle.TaskOwner owner;
            synchronized(cleanup) {
                owner=(com.nice.mm.core.lifecycle.TaskOwner)((Map<?,?>)field(cleanup,cleanup.getClass(),"owners")).get(id);
            }
            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            owner.submit(()->{
                entered.countDown();
                try{release.await();}catch(InterruptedException error){Thread.currentThread().interrupt();throw new AssertionError(error);}
            });
            try {
                check(entered.await(2,TimeUnit.SECONDS),"Dedicated cleanup lane occupied");
                s.values.put(id+".enabled",false);s.apply();s.pump();s.apply();
                s.values.put(id+".enabled",true);s.apply();s.pump();s.apply();
                check("FAILED".equals(s.registry.states().get(id))&&owner.size()==2,"Runtime pump does not drain dedicated disk cleanup");
                check(s.app.callbacks()==1&&VoiceExtensionRuntimeChecks.charged(s,"handles",id)>0,"Old listener stays owned and charged");
                check(nativeHooks.isEmpty()&&s.errors.isEmpty(),"Pending cleanup refuses reopen without a new installation error");
            }finally{release.countDown();}
            settle(s);s.apply();VoiceExtensionRuntimeChecks.enabled(s,id);
            check(s.errors.isEmpty(),"Actual cleanup exit permits a fresh generation");
        }
        System.out.println("PASS both multi installers: blocked dedicated cleanup retains listener/charge, refuses premature reopen, and recovers only after actual cleanup exit");
    }
    static android.database.Cursor cursor(List<String[]> rows) {
        int[] pos={-1};return (android.database.Cursor)Proxy.newProxyInstance(VoiceTransferRuntimeChecks.class.getClassLoader(),
            new Class<?>[]{android.database.Cursor.class},(p,m,a)->switch(m.getName()) {
                case "moveToNext"->++pos[0]<rows.size();case "getString"->rows.get(pos[0])[(int)a[0]];case "close"->null;
                default->throw new AssertionError(m);
            });
    }
    static void directory() {
        kh5.z.reader=(sql,args)-> {
            check(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper(),"Contact query stays on worker");
            if(sql.contains("substr(reserved2"))return cursor(List.of(new String[]{"friend-a","https://example.invalid/a"},new String[]{"friend-b","https://example.invalid/b"}));
            if(sql.contains("FROM img_flag"))return cursor(List.of());
            if(sql.contains("FROM ContactLabel"))return cursor(List.<String[]>of(new String[]{"1","Family"}));
            if(sql.contains("FROM rconversation"))return cursor(List.<String[]>of(new String[]{"friend-b"}));
            if(sql.contains("FROM rcontact WHERE username IN"))return cursor(List.of(new String[]{"friend-a","Remark A","Nickname A","alias-a"},new String[]{"friend-b","Remark B","Nickname B","alias-b"}));
            check(sql.contains("username>?"),"Known contact query");
            return cursor(List.of(new String[]{"friend-a","Friend A","1"},new String[]{"friend-b","Friend B","1"}).stream()
                .filter(row->row[0].compareTo(args[0])>0).toList());
        };
    }
    static ForwardPickerChecks.Client multiStart(Session s,String id) throws Throwable {
        var page=new Activity();
        var owner=capture(page,List.of(VoiceExtensionRuntimeChecks.message(51,"friend"),VoiceExtensionRuntimeChecks.message(52,"friend")));
        var item=menu(owner).findItem(id.equals(FORWARD)?0x4E43564D:0x4E43564E);
        check(item!=null,"Multi voice action installed");
        onUi(()->dispatch(MULTI_CLICK,owner,new Object[]{item,0},a->null));
        var client=new ForwardPickerChecks.Client(android.content.Context.launched);client.request(0);settle(s);client.request(0);return client;
    }
    static void choose(ForwardPickerChecks.Client client,int index) {
        var data=new android.os.Bundle();data.putInt("revision",client.revision);
        data.putIntegerArrayList("selected",new ArrayList<>(List.of(index)));
        client.remote.send(com.nice.mm.runtime.config.ForwardPickerProtocol.SELECT,data);Handler.drain();
    }
    static void multiBusiness() throws Throwable {
        Path input=Path.of(System.getProperty("nice.install.files"),"transfer-input.silk");Files.write(input,new byte[]{1,2,3});
        wb0.b.voicePath=input.toString();directory();
        try {
            for(String id:List.of(FORWARD,MERGE))for(boolean save:new boolean[]{false,true}) {
                if(id.equals(FORWARD)&&save)continue;
                try(var s=new Session(false)) {
                    register(s);enable(s,id,true);int exits=com.tencent.mm.ui.chatting.component.b5.exits;
                    int sent=com.tencent.mm.modelbase.r1.sent.size();
                    // A native retransmit page owned elsewhere must not create a group-send coordinator here.
                    for(var cb:List.copyOf(s.app.lifecycle))cb.onActivityDestroyed(new com.tencent.mm.ui.transmit.MsgRetransmitUI());
                    var client=multiStart(s,id);
                    if(id.equals(MERGE)) {
                        var model=client.pages.get(client.pages.size()-1);
                        check(model.getBoolean("capsuleOnly")&&model.getStringArrayList("titles").equals(List.of("转发","保存")),"Nice merge capsules and order");
                        choose(client,save?1:0);settle(s);
                        if(!save)client.request(0);
                    }
                    if(!save) {
                        var model=client.pages.get(client.pages.size()-1);
                        check(model.getBoolean("contacts")&&model.getStringArrayList("subtitles").get(0).equals("friend-b"),"Recent conversation sorted first");
                        var metadata=new org.json.JSONObject(model.getStringArrayList("contactMetadata").get(0));
                        check(metadata.getJSONArray("aliases").toString().contains("alias-b")&&metadata.getJSONArray("labels").getString(0).equals("Family"),"Aliases and contact labels delivered");
                        check(metadata.getString("backupAvatar").equals("https://example.invalid/b"),"Source backup avatar preserved in protocol");
                        choose(client,0);settle(s);
                        check(com.tencent.mm.modelbase.r1.sent.size()-sent==(id.equals(FORWARD)?2:1),"Sequential original versus single merged send");
                    } else {
                        var directory=Path.of(s.app.getExternalMediaDirs()[0].getPath(),"Nice/Voice");
                        try(var files=Files.list(directory)) {
                            var output=files.filter(p->p.getFileName().toString().startsWith("Nice_merged_voice_")).max(Comparator.comparing(Path::toString)).orElseThrow();
                            check(Arrays.equals(Files.readAllBytes(output),new byte[]{1,2,3,1,2,3}),"Source order preserved by PCM append and MP3 export");
                        }
                    }
                    check(com.tencent.mm.ui.chatting.component.b5.exits==exits+1,"Multi selection exits once after accepted action");
                    check(client.dismissed==1,"Terminal voice operation closes matching window once");
                    check(s.errors.isEmpty(),"Multi operation errors "+s.errors);
                    enable(s,id,false);check(VoiceExtensionRuntimeChecks.charged(s,"cacheBytes",id)==0,"Multi operation releases state");
                    check(!Files.exists(Path.of(s.app.getCacheDir().getPath(),"Nice_voice_tools",id)),"Work directory released");
                }
            }
        } finally {kh5.z.reader=null;wb0.b.voicePath="";Files.deleteIfExists(input);}
        System.out.println("PASS actual multi menu to sequential sends / merged send / merged MP3 save, source order, recent contacts/alias/label protocol, owned UI once and work release; native codec bodies are copies");
    }
    static void admissionAndDeferredClose() throws Throwable {
        for(String id:IDS)try(var s=new Session(false)) {
            register(s);var bytes=(ResourceBudget)field(s.services,RuntimeServices.class,"cacheBytes");
            try(var held=bytes.reserve(id,1)) {
                s.values.put(id+".enabled",true);s.apply();Handler.drain();
                check(!"ENABLED".equals(s.registry.states().get(id))&&!s.errors.isEmpty(),"State cache capacity refusal");
                s.values.put(id+".enabled",false);s.apply();settle(s);s.apply();
                check(bytes.used(id)==1&&nativeHooks.isEmpty(),"Unaccepted resource rolled back, existing reservation retained");
            }
            s.errors.clear();enable(s,id,true);
        }
        try(var s=new Session(false)) {
            register(s);enable(s,SAVE,true);
            Path input=Path.of(System.getProperty("nice.install.files"),"deferred-save.mp3");Files.write(input,new byte[]{1});wb0.b.voicePath=input.toString();
            wb0.b.entered=new CountDownLatch(1);wb0.b.release=new CountDownLatch(1);
            var client=singleSave(s);client.request(0);check(wb0.b.entered.await(2,TimeUnit.SECONDS),"Save lookup blocked");
            try {
                s.values.put(SAVE+".enabled",false);s.apply();Handler.drain();
                check(VoiceExtensionRuntimeChecks.charged(s,"cacheBytes",SAVE)==ChatVoiceSaveSettings.STATE_BYTES,"Actual worker retains charge after disable");
                s.values.put(SAVE+".enabled",true);s.apply();Handler.drain();
                check(!"ENABLED".equals(s.registry.states().get(SAVE)),"Old executing generation prevents premature reopen");
            } finally {wb0.b.release.countDown();}
            settle(s);s.apply();Handler.drain();s.apply();VoiceExtensionRuntimeChecks.enabled(s,SAVE);
            check(client.dismissed>=1,"Retired window closed and late result isolated");
            wb0.b.entered=null;wb0.b.release=null;
            var retry=singleSave(s);retry.request(0);settle(s);check(retry.dismissed==1,"Fresh generation saves after actual old exit");
            check(s.errors.isEmpty(),"Deferred close errors "+s.errors);Files.delete(input);
        } finally {if(wb0.b.release!=null)wb0.b.release.countDown();wb0.b.entered=null;wb0.b.release=null;wb0.b.voicePath="";}
        System.out.println("PASS three actual cache capacity refusals / unaccepted rollback / recovery, disable during worker / retained charge / no premature reopen / late isolation / fresh save");
    }
    static void existingConsumers() throws Throwable {
        for(boolean reverse:new boolean[]{false,true})try(var s=new Session(true)) {
            register(s);
            var ids=new ArrayList<>(List.of("message_forward","voice_preview",SAVE,FORWARD,MERGE));
            if(reverse)Collections.reverse(ids);
            for(int cycle=0;cycle<20;cycle++) {
                for(String id:ids) {
                    s.values.put(id.equals("message_forward")?MessageForwardSettings.CHAT_ENABLED.id():id+".enabled",true);
                    s.apply();settle(s);s.apply();VoiceExtensionRuntimeChecks.enabled(s,id);
                }
                var page=new Activity();var row=new View(page);row.setTag(VoiceExtensionRuntimeChecks.message(100+cycle,"friend"));
                var menu=new kj5.i4(page);
                onUi(()->dispatch(CREATE,new com.tencent.mm.ui.chatting.viewitems.o0(),new Object[]{menu,row,null},a->null));
                check(menu.findItem(0x4E435653)!=null&&menu.findItem(0x4E435650)!=null,"Save and preview menus coexist with N forward");
                var multi=menu(capture(page,List.of(VoiceExtensionRuntimeChecks.message(200+cycle,"friend"),VoiceExtensionRuntimeChecks.message(300+cycle,"friend"))));
                check(multi.findItem(0x4E43564D)!=null&&multi.findItem(0x4E43564E)!=null,"Both voice multi menus coexist with N forward");
                for(String id:ids) {
                    s.values.put(id.equals("message_forward")?MessageForwardSettings.CHAT_ENABLED.id():id+".enabled",false);
                    s.apply();settle(s);s.apply();
                    for(String survivor:ids)if(!survivor.equals(id)&&Boolean.TRUE.equals(s.values.get(survivor.equals("message_forward")?MessageForwardSettings.CHAT_ENABLED.id():survivor+".enabled")))VoiceExtensionRuntimeChecks.enabled(s,survivor);
                }
                check(nativeHooks.isEmpty(),"Combined native subscriptions released");
            }
            check(s.errors.isEmpty(),"Combined installer errors "+s.errors);
        }
        System.out.println("PASS N forward / preview / save / both multi actual installers, both enable-close orders, 40 cycles, surviving states and shared native menus");
    }
    static void cleanupFailureAndAccounts() throws Throwable {
        for(String id:IDS)try(var s=new Session(false)) {
            register(s);enable(s,id,true);failUnhookTarget=id.equals(SAVE)?CREATE:MULTI_CREATE;
            try {
                s.values.put(id+".enabled",false);s.apply();Handler.drain();s.apply();
                check(VoiceExtensionRuntimeChecks.charged(s,"handles",id)>0&&nativeHooks.containsKey(failUnhookTarget),"Failed unhook retains target/subscription charge");
                s.values.put(id+".enabled",true);s.apply();
                check(!"ENABLED".equals(s.registry.states().get(id)),"Cleanup debt prevents new generation");
            }finally{failUnhookTarget=null;}
            s.apply();settle(s);s.apply();VoiceExtensionRuntimeChecks.enabled(s,id);s.errors.clear();
            enable(s,id,false);check(nativeHooks.isEmpty()&&VoiceExtensionRuntimeChecks.charged(s,"handles",id)==0,"Retry clears failed hook and reopens cleanly");
        }
        try(var s=new Session(false)) {
            register(s);for(String id:IDS)s.values.put(id+".enabled",true);
            b41.y1.current="";s.apply();check(s.registry.waitingForHost()&&nativeHooks.isEmpty(),"No account waits without hooks");
            for(String id:IDS)check(VoiceExtensionRuntimeChecks.charged(s,"cacheBytes",id)==0,"Waiting is resource free");
            b41.y1.current="fixture-account";s.apply();for(String id:IDS)VoiceExtensionRuntimeChecks.enabled(s,id);
            check(s.errors.isEmpty(),"Account recovery errors");
        }finally{b41.y1.current="fixture-account";failUnhookTarget=null;}
        System.out.println("PASS actual unhook failure retains each feature's subscription charge / blocks reopen / retries, and account WAITING/resource-free recovery");
    }
    static void cancelUpload() throws Throwable {
        try(var s=new Session(false)) {
            s.enable();s.healthy();Path source=Path.of(System.getProperty("nice.install.files"),"cancel-upload.silk");Files.write(source,new byte[]{1,2,3});
            for(boolean afterConstructor:new boolean[]{false,true}) {
                var valid=new AtomicBoolean(true);var sent=new AtomicBoolean();var failure=new AtomicReference<Throwable>();
                int before=com.tencent.mm.modelbase.r1.sent.size(),removed=v61.d1.removed;
                if(afterConstructor)v61.o.created=()->valid.set(false);
                var worker=new Thread(()->{try{sent.set(s.host.getVoices().send("friend",source.toString(),1000,1024,valid::get));}catch(Throwable e){failure.set(e);}});
                worker.start();long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
                while(Handler.pending()==0&&worker.isAlive()){check(System.nanoTime()<deadline,"Upload constructor queued");Thread.sleep(1);}
                if(!afterConstructor)valid.set(false);
                while(worker.isAlive()){Handler.drain();worker.join(2);}settle(s);v61.o.created=null;
                check(failure.get()==null&&!sent.get()&&com.tencent.mm.modelbase.r1.sent.size()==before,"Canceled upload never enters native network queue");
                check(v61.d1.removed==removed+1,"Canceled pre-send voice registration rolled back");
            }
            Files.delete(source);check(s.errors.isEmpty(),"Cancellation errors "+s.errors);
        }finally{v61.o.created=null;}
        System.out.println("PASS per-operation cancellation before queued upload constructor and after constructor/before native network; no late sends and registered voice rollback");
    }
    public static void main(String[] args) throws Throwable {
        deferredDiskCleanup();transitionsAndSharing();sharedAdapter();saveAndCancellation();multiBusiness();admissionAndDeferredClose();existingConsumers();cleanupFailureAndAccounts();cancelUpload();
    }
}