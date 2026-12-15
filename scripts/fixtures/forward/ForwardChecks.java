package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.*;
import android.os.*;
import android.content.Intent;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.config.ForwardPickerProtocol;
import com.nice.mm.runtime.host.*;
import com.nice.mm.runtime.host.forward.*;
import com.nice.mm.runtime.features.forward.MessageForwardFeature;
import com.nice.mm.runtime.features.swipe.SwipeQuoteFeature;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import kotlin.Unit;
import kotlin.jvm.functions.Function3;

/** Production contexts, workers, senders, disk and shared hooks. Android/host bodies are explicit fixtures. */
public final class ForwardChecks {
    static final String ID="message_forward";
    static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    static final class Session implements AutoCloseable {
        final Application app=new Application();
        final List<Throwable> errors=new CopyOnWriteArrayList<>();
        final RuntimeServices services=new RuntimeServices(api(),errors::add);
        final ConfigSchema schema=ConfigSchema.standard();
        final Map<String,Object> values=new HashMap<>(schema.defaults());
        final FeatureRegistry registry=new FeatureRegistry(schema,services,"com.tencent.mm",errors::add);
        FeatureContext context; ForwardHost host;
        // Stand in for Android's ownership of a resumed Activity while the picker is open.
        Activity resumed;
        Session(boolean full) throws Exception {
            Files.createDirectories(Path.of(System.getProperty("nice.install.files")));
            var caps=(HostCapabilities)field(services,RuntimeServices.class,"capabilities");
            caps.register(HostDomains.DIRECTORY,HostDirectory::new);
            var def=FeatureDefinitions.all().stream().filter(d->d.id().equals(ID)).findFirst().orElseThrow();
            registry.register(def,c->{context=c;if(full){MessageForwardFeature.install(c,app);return;}
                host=new ForwardHost(c,app);c.own(host);c.own(host.getUi());c.own(()->host.getCoordinator().close());host.getCoordinator().install();});
            var swipe=FeatureDefinitions.all().stream().filter(d->d.id().equals("swipe_quote")).findFirst().orElseThrow();
            registry.register(swipe,c->SwipeQuoteFeature.install(c,app));
        }
        void enable(){values.put(MessageForwardSettings.CHAT_ENABLED.id(),true);apply();}
        void apply(){registry.apply(values,3180);}
        void healthy(){for(var e:errors)e.printStackTrace();check(errors.isEmpty(),"Unexpected errors "+registry.states());check(registry.states().get(ID).equals("ENABLED"),"Forward enabled "+registry.states());}
        void await() throws Exception {
            var shared=(SharedTasks)field(services,RuntimeServices.class,"tasks");long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
            while(true){List<TaskOwner> owners;synchronized(shared){owners=((Map<?,?>)field(shared,shared.getClass(),"owners")).values().stream().map(v->(TaskOwner)v).toList();}
                if(owners.stream().allMatch(v->v.size()==0))return;check(System.nanoTime()<end,"Worker exits");Thread.sleep(1);}
        }
        void pump() throws Exception {Handler.drain();await();Handler.drain();}
        void until(AtomicInteger count) throws Exception {for(int i=0;i<40&&count.get()==0;i++){pump();if(count.get()==0){Handler.expire();await();}}check(count.get()==1,"Exactly one completion");}
        public void close() throws Exception {
            registry.close();await();Handler.drain();
            for(int i=0;i<200;i++){registry.close();if(app.callbacks()==0&&budget(services,RuntimeServices.class,"handles")==0)break;Thread.sleep(2);}
            services.close();released(services);check(app.callbacks()==0,"No activity listener residue");check(Handler.pending()==0,"No queued UI callbacks");
        }
    }
    static SelectedMessageSnapshot text(String value){return new SelectedMessageSnapshot(91,1,"room@chatroom",value,"",1,
        new WeChatRetransmitPayload(91,"room@chatroom",value,4,2,"",0),"",0,"",0,null);}
    static Function3<Integer,Integer,Boolean,Unit> callback(AtomicInteger calls,int success,int total,boolean canceled){return(a,b,c)->{
        check(a==success&&b==total&&c==canceled,"Completion counts "+a+"/"+b+" canceled="+c);calls.incrementAndGet();return Unit.INSTANCE;};}
    static void settings() throws Exception {
        var schema=ConfigSchema.standard();var def=FeatureDefinitions.all().stream().filter(d->d.id().equals(ID)).findFirst().orElseThrow();
        check(!def.enabledIn(schema.defaults()),"Default off");check(def.route().equals("message-forward"),"Searchable route");
        check(MessageForwardSettings.MULTI_ENABLED.id().equals("message_forward.multi_moments_enabled"), "Retain the old persisted ID");
        check(FeatureCatalog.search("多选消息转发").stream().anyMatch(e->e.id().equals(ID)), "Find the renamed setting in its existing N转发 page");
        for(int mask=0;mask<16;mask++){var values=new HashMap<String,Object>(schema.defaults());
            for(int i=0;i<4;i++){var key=MessageForwardSettings.ACTIVATION_SWITCHES.get(i);check(key.backupPolicy()==BackupPolicy.INCLUDE,"Included backup");values.put(key.id(),(mask&(1<<i))!=0);}
            check(def.enabledIn(values)==(mask!=0),"Four independent switches");
            for(boolean backup:new boolean[]{false,true}){var restored=ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema,values,backup),backup);
                for(var key:MessageForwardSettings.ALL_SETTINGS)check(restored.get(key.id()).equals(values.get(key.id())),"Settings restore");}}
        var old=FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d->!d.id().equals(ID)).toList());
        check(!def.enabledIn(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old,Map.of(),true),true)),"Prior backup defaults off");
        System.out.println("PASS four independent default-off activations, all 16 states, persistence/backup roundtrip and prior-schema migration");
    }
    static void lifecycle() throws Exception {
        try(var s=new Session(true)){s.apply();check(nativeHooks.isEmpty(),"Default-off hooks");
            for(int cycle=0;cycle<20;cycle++){for(var key:MessageForwardSettings.ACTIVATION_SWITCHES)s.values.put(key.id(),true);s.apply();s.healthy();
                check(nativeHooks.size()==29,"All sources install 29 unique physical targets, got "+nativeHooks.size());
                if(cycle==0){
                    var modifying=field(s.services,RuntimeServices.class,"modifying");
                    var used=modifying.getClass().getDeclaredMethod("used",String.class);used.setAccessible(true);
                    int direct=(int)used.invoke(modifying,ID);int shared=(int)used.invoke(modifying,"forward_menu_sharing");
                    check(direct==16&&shared==10,"Exact modifying partition use: direct="+direct+" shared="+shared);
                    var owned=(com.nice.mm.core.lifecycle.ResourceBudget)field(s.services,RuntimeServices.class,"ownedHandles");
                    var handles=(com.nice.mm.core.lifecycle.ResourceBudget)field(s.services,RuntimeServices.class,"handles");
                    System.out.println("PASS full installer measured budget: direct="+direct+"/22 shared="+shared+"/11 owned="+owned.used(ID)+"/24 handles="+handles.used(ID)+"/64");
                }
                int installed=attempts;s.values.put(ConfigSchema.LOGGING_ENABLED.id(),cycle%2==0);s.apply();check(attempts==installed,"Unrelated config stable");
                for(var key:MessageForwardSettings.ACTIVATION_SWITCHES)s.values.put(key.id(),false);s.apply();s.await();Handler.drain();
                for(int i=0;i<200&&s.app.callbacks()!=0;i++){s.apply();Thread.sleep(2);}check(nativeHooks.isEmpty(),"All hook sources released");}
        }
        for(boolean forwardFirst:new boolean[]{false,true})for(boolean forwardCloseFirst:new boolean[]{false,true})try(var s=new Session(true)){
            if(!forwardFirst){s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(),true);s.apply();}s.enable();s.healthy();
            if(forwardFirst){s.values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(),true);s.apply();}s.healthy();
            check(nativeHooks.size()==11,"Forward 4 + swipe 8 - one shared completion");
            s.values.put(forwardCloseFirst?MessageForwardSettings.CHAT_ENABLED.id():SwipeQuoteSettings.REPEAT_ENABLED.id(),false);s.apply();
            check(nativeHooks.size()==(forwardCloseFirst?8:4),"Independent surviving feature");}
        for(int failure=1;failure<=29;failure++)try(var s=new Session(true)){
            for(var key:MessageForwardSettings.ACTIVATION_SWITCHES)s.values.put(key.id(),true);attempts=0;failAt=failure;
            try{s.apply();}finally{failAt=-1;}check(s.registry.states().get(ID).equals("FAILED"),"Failure surfaced "+failure);
            s.registry.close();s.await();check(nativeHooks.isEmpty(),"Install rollback "+failure);s.errors.clear();}
        System.out.println("PASS real installer all four sources, 20 reopen cycles, swipe both enable/close orders, all 29 target failures and rollback; native/Android bodies are fixtures");
    }
    static void retransmitLifecycle() throws Exception {
        var pageType=com.tencent.mm.ui.transmit.MsgRetransmitUI.class;
        try {pageType.getDeclaredMethod("onDestroy");throw new AssertionError("Fixture must inherit onDestroy");}
        catch (NoSuchMethodException expected) { }
        check(pageType.getMethod("onDestroy").getDeclaringClass()==com.tencent.mm.ui.MMBaseActivity.class,"Real inherited declaration");
        for (boolean success : new boolean[]{false,true}) try(var s=new Session(false)) {
            s.enable();s.healthy();var host=s.host;var coordinator=host.getCoordinator();
            var snapshot=new SelectedMessageSnapshot(91,10000,"room@chatroom","native payload","",1,
                new WeChatRetransmitPayload(91,"room@chatroom","native payload",4,2,"",0),"",0,"",0,null);
            AtomicInteger completed=new AtomicInteger();
            var handle=coordinator.enqueueScheduledSnapshots(coordinator.getCHANNEL_MODULE(),List.of(snapshot),List.of("friend"),0,0,callback(completed,success?1:0,1,false));
            check(handle!=null,"Native fallback admitted");s.pump();
            var launch=android.content.Context.launched;
            check("com.tencent.mm.ui.transmit.MsgRetransmitUI".equals(launch.className),"Native fallback page launched");
            var page=new com.tencent.mm.ui.transmit.MsgRetransmitUI();page.setIntent(launch);
            var callbacks=List.copyOf(s.app.lifecycle);
            var unrelated=new Activity();unrelated.setIntent(launch);
            for(var cb:callbacks)cb.onActivityDestroyed(unrelated);s.pump();check(completed.get()==0,"Unrelated page cannot terminate batch");
            if(success)check(coordinator.retransmitDone(page),"Matching done consumed");
            for(var cb:callbacks)cb.onActivityDestroyed(page);s.pump();
            check(completed.get()==1,"Done or page termination completes once");
            for(var cb:callbacks)cb.onActivityDestroyed(page);s.pump();
            check(completed.get()==1&&!coordinator.retransmitDone(page),"Duplicate terminal callback inert");
            s.registry.close();for(var cb:callbacks)cb.onActivityDestroyed(page);s.await();
            check(completed.get()==1,"Closed generation ignores captured lifecycle callback");
        }
        System.out.println("PASS inherited host onDestroy, existing owned lifecycle fallback, unrelated/duplicate/late events and no false delivery success");
    }
    static void senders() throws Throwable {
        com.tencent.mm.modelbase.r1.sent.clear();
        try(var s=new Session(false)){s.enable();s.healthy();var coordinator=s.host.getCoordinator();
            AtomicInteger custom=new AtomicInteger();
            var items=List.of(new ScheduledTaskContentItem(ScheduledTaskSettings.TYPE_TEXT,"hello %friendName%"));
            var handle=coordinator.enqueueScheduledItems(coordinator.getCHANNEL_MODULE(),items,List.of("friend","group@chatroom"),0,0,callback(custom,2,2,false));check(handle!=null,"Custom admitted");s.until(custom);
            check(com.tencent.mm.modelbase.r1.sent.size()==2,"Friend and ordinary group both sent");
            AtomicInteger selected=new AtomicInteger();handle=coordinator.enqueueScheduledSnapshots(coordinator.getCHANNEL_MODULE(),List.of(text("hello")),List.of("friend","group@chatroom"),0,0,callback(selected,2,2,false));check(handle!=null,"Selected admitted");s.until(selected);
            AtomicInteger stopped=new AtomicInteger();handle=coordinator.enqueueScheduledItems(coordinator.getCHANNEL_MODULE(),items,List.of("friend"),0,0,callback(stopped,0,1,true));check(handle!=null,"Pending admitted");handle.cancel();s.pump();check(stopped.get()==1,"Pre-admission cancel completes");
            Handler.rejecting=true;try{check(coordinator.enqueueScheduledItems(coordinator.getCHANNEL_MODULE(),items,List.of("friend"),0,0,callback(new AtomicInteger(),0,1,true))==null,"UI rejection refuses admission");}finally{Handler.rejecting=false;}
            com.tencent.mm.modelbase.r1.entered=new CountDownLatch(1);com.tencent.mm.modelbase.r1.release=new CountDownLatch(1);
            AtomicInteger running=new AtomicInteger();handle=coordinator.enqueueScheduledItems(coordinator.getCHANNEL_MODULE(),items,List.of("friend"),0,0,callback(running,1,1,true));Handler.drain();
            check(com.tencent.mm.modelbase.r1.entered.await(2,TimeUnit.SECONDS),"Native send entered");handle.cancel();check(running.get()==0,"Cancel retains running payload/budget");
            com.tencent.mm.modelbase.r1.release.countDown();s.await();check(running.get()==1,"Completes after actual send exit");
            com.tencent.mm.modelbase.r1.entered=null;com.tencent.mm.modelbase.r1.release=null;
            AtomicInteger nativeDone=new AtomicInteger();com.tencent.mm.modelbase.r1.sent.clear();
            handle=coordinator.enqueueScheduledSnapshots(coordinator.getCHANNEL_OFFICIAL(),List.of(text("native")),List.of("friend"),0,0,callback(nativeDone,1,1,false));check(handle!=null,"Official admitted");s.pump();
            var scene=(dm3.g0)com.tencent.mm.modelbase.r1.sent.get(0);scene.info.e=199;
            Method end=dm3.g0.class.getMethod("onGYNetEnd",int.class,int.class,int.class,String.class,com.tencent.mm.network.y0.class,byte[].class);
            invoke(end,scene,new Object[]{0,0,0,"",null,new byte[0]});s.pump();check(nativeDone.get()==1,"Official native completion matched once");
            invoke(end,scene,new Object[]{0,0,0,"",null,new byte[0]});s.pump();check(nativeDone.get()==1,"Late native callback inert");
            com.tencent.mm.modelbase.r1.sent.clear();com.tencent.mm.modelbase.r1.throwAfterAccept=true;
            AtomicInteger failed=new AtomicInteger();try{handle=coordinator.enqueueScheduledSnapshots(coordinator.getCHANNEL_OFFICIAL(),List.of(text("native")),List.of("friend"),0,0,callback(failed,0,1,false));s.pump();}finally{com.tencent.mm.modelbase.r1.throwAfterAccept=false;}
            check(com.tencent.mm.modelbase.r1.sent.size()==1&&failed.get()==1,"Ambiguous native failure never dispatches second fallback");s.errors.clear();
        }finally{com.tencent.mm.modelbase.r1.entered=null;com.tencent.mm.modelbase.r1.release=null;com.tencent.mm.modelbase.r1.throwAfterAccept=false;}
        System.out.println("PASS production custom/selected text to friend+group, paced steps, pre-start/running cancel, rejected admission, native completion/late duplicate and no second dispatch on ambiguous failure");
    }
    static Object invoke(Executable target,Object receiver,Object[] args) throws Throwable {
        var hook=nativeHooks.get(target);check(hook!=null,"Installed target "+target);int[] calls={0};
        var chain=(io.github.libxposed.api.XposedInterface.Chain)Proxy.newProxyInstance(ForwardChecks.class.getClassLoader(),new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class},(self,m,a)->switch(m.getName()){
            case "getThisObject"->receiver;case "getArgs"->Arrays.asList(args);case "proceed","proceedWith"->{check(++calls[0]==1,"Host at most once");yield null;}default->throw new AssertionError(m);});
        return hook.intercept(chain);
    }
    static void completionAndBudget() throws Exception {
        AtomicInteger calls=new AtomicInteger();var completion=new ForwardBatchCompletion(callback(calls,0,1,true));
        check(completion.enter(),"Enter active work");completion.finish(0,1,true);check(calls.get()==0,"Stop deferred until exit");completion.leave();completion.finish(0,1,true);check(calls.get()==1&&!completion.enter(),"Exactly once and late entry denied");
        var first=new SelectedSendBudget();var lease=first.acquire(256,256);check(lease!=null,"Delivery envelope admitted");first.close();
        var next=new SelectedSendBudget();check(next.acquire(1,1)==null,"Closed generation still bills live envelope");check(lease.release()&&!lease.release(),"Lease idempotent");var free=next.acquire(1,1);check(free!=null,"Capacity restored after actual release");free.release();next.close();
        var oldMulti=new SelectedSendBudget(); var newMulti=new SelectedSendBudget();
        int units=(int)((SelectedSendBudget.MAX_MULTI_SNAPSHOT_BYTES-2*text("").retainedWeight())/4);
        var max=List.of(text("x".repeat(units)),text(""));
        check(max.stream().mapToLong(SelectedMessageSnapshot::retainedWeight).sum()==SelectedSendBudget.MAX_MULTI_SNAPSHOT_BYTES,"Exact multi-byte fixture");
        check(oldMulti.acquire(List.of(text("x".repeat(units+1)),text("")),1)==null,"One code unit over the multi-byte limit refused");
        var held=oldMulti.acquire(max,1);check(held!=null,"Exact multi-byte limit admitted");oldMulti.close();
        var single=newMulti.acquire(List.of(text("single")),1);check(single!=null,"Multi-byte saturation does not charge single-message work");single.release();
        check(newMulti.acquire(List.of(text("a"),text("b")),1)==null,"Retained multi-byte quota survives generation close until actual release");
        held.release();var admitted=newMulti.acquire(List.of(text("a"),text("b")),1);check(admitted!=null,"Multi byte quota released");admitted.release();newMulti.close();
        System.out.println("PASS production completion gate and cross-sender/cross-generation outstanding work budget");
    }
    static void filesAndUi() throws Exception {
        try(var s=new Session(false)){s.enable();s.healthy();var disk=s.host.getDisk();var temp=disk.temporary("image",1024,"",".jpg");var file=temp.getFile();Files.write(file.toPath(),new byte[]{1,2,3});temp.keep();
            var hold=disk.retain(List.of(file.getPath()));disk.discardUnclaimed("");check(file.exists(),"Retained payload survives unclaimed cleanup");
            var intent=new Intent();String token=disk.handoff(file.getPath(),intent);check(token!=null,"Native handoff token");hold.close();disk.close();Thread.sleep(20);check(file.exists(),"Close retains native handoff");
            var activity=new Activity();activity.setIntent(intent);disk.onActivityDestroyed(activity);
            for(int i=0;i<200&&file.exists();i++){disk.close();Thread.sleep(2);}check(!file.exists(),"Native activity terminal event releases file");
        }
        try(var s=new Session(false)){s.enable();s.healthy();AtomicInteger selected=new AtomicInteger(),dismissed=new AtomicInteger();
            List<kotlin.Pair<String,String>> rows=new ArrayList<>();for(int i=0;i<65;i++)rows.add(new kotlin.Pair<>("friend"+i,"id"+i));
            var ui=s.host.getUi();var dialog=ui.showMultiChoices(new Activity(),"friends","",rows,indices->{check(indices.equals(List.of(64)),"Selection index from second page");selected.incrementAndGet();return Unit.INSTANCE;},()->{dismissed.incrementAndGet();return Unit.INSTANCE;});
            Intent launch=android.content.Context.launched;ResultReceiver remote=launch.getParcelableExtra("forward");List<Bundle> pages=new ArrayList<>();
            ResultReceiver reply=new ResultReceiver(null){protected void onReceiveResult(int code,Bundle data){pages.add(data);}};
            for(int offset:new int[]{0,64}){Bundle request=new Bundle();request.putInt("offset",offset);request.putParcelable("reply",reply);remote.send(1,request);Handler.drain();}
            check(pages.size()==2&&pages.get(0).getStringArrayList("titles").size()==64&&pages.get(1).getStringArrayList("titles").size()==1,"Binder pagination 64+1");
            Bundle wrong=new Bundle();wrong.putIntegerArrayList("selected",new ArrayList<>(List.of(65)));remote.send(2,wrong);Handler.drain();check(selected.get()==0,"Out-of-bounds selection ignored");
            Bundle choice=new Bundle();choice.putIntegerArrayList("selected",new ArrayList<>(List.of(64)));remote.send(2,choice);Handler.drain();remote.send(2,choice);Handler.drain();dialog.close();check(selected.get()==1&&dismissed.get()==0,"Valid selection once, late request inert");
        }
        System.out.println("PASS production disk leases/native handoff/close cleanup and ephemeral picker 64-row pagination, invalid/late selection rejection");
    }
    interface Action { void run() throws Throwable; }
    static void onUi(Action action) throws Throwable {
        Throwable[] failure={null};Looper.onMain(()->{try{action.run();}catch(Throwable error){failure[0]=error;}});
        if(failure[0]!=null)throw failure[0];
    }
    static android.view.MenuItem item(int id) {
        return (android.view.MenuItem)Proxy.newProxyInstance(ForwardChecks.class.getClassLoader(),new Class<?>[]{android.view.MenuItem.class},(self,m,args)->switch(m.getName()){
            case "getItemId","hashCode"->id;case "getGroupId","getOrder"->0;case "equals"->self==args[0];default->m.getReturnType()==boolean.class?false:null;});
    }
    static com.tencent.mm.storage.e9 nativeText(long id,long time,String text){
        var message=new com.tencent.mm.storage.e9();message.field_msgId=id;message.field_createTime=time;message.field_content=text;message.field_talker="friend";message.field_type=1;return message;
    }
    private static ForwardPickerChecks.Client openMulti(Session s, List<com.tencent.mm.storage.e9> selected) throws Throwable {
        var page=new Activity();page.setIntent(new Intent().putExtra("Chat_User","friend"));
        s.resumed=page;
        var m5=new com.tencent.mm.ui.chatting.component.m5();
        var menu=new kj5.i4(page);
        onUi(()->{
            for(var cb:List.copyOf(s.app.lifecycle))cb.onActivityResumed(page);
            invoke(m5.getClass().getMethod("onCreateMMMenu",kj5.i4.class),m5,new Object[]{menu});
        });
        var item=menu.findItem(0x48434d50);
        check(item!=null&&"N转发".contentEquals(item.getTitle()),"Exact N转发 item on the native multi menu");
        var owner=new com.tencent.mm.ui.chatting.component.n5();owner.d=selected;
        owner.g=new com.tencent.mm.ui.chatting.component.l5(new com.tencent.mm.ui.chatting.component.b5());
        com.tencent.mm.ui.chatting.component.b5.exits=0;
        com.tencent.mm.storage.e9.snapshotReads.set(0);com.tencent.mm.storage.e9.mainSnapshotReads.set(0);
        android.content.Context.launched=null;
        onUi(()->invoke(owner.getClass().getMethod("onMMMenuItemSelected",android.view.MenuItem.class,int.class),owner,new Object[]{item,0}));
        Intent launch=android.content.Context.launched;
        if(launch==null)return null;
        check("com.nice.mm.ForwardActivity".equals(launch.className),"Click starts existing N转发 panel, not the Moments editor");
        check(com.tencent.mm.ui.chatting.component.b5.exits==1&&com.tencent.mm.storage.e9.snapshotReads.get()==0,
            "Exit multi once, without reading or preparing payloads before a choice");
        var client=new ForwardPickerChecks.Client(launch);client.request(0);
        Bundle first=client.pages.get(0);
        check("N转发".equals(first.getString("title")),"Real root page");
        var commands=new ArrayList<>(List.of("转发到朋友圈","转发给好友","群发助手","转发至好友标签"));
        if(selected.size()==1)commands.add(2,"分享");
        check(commands.equals(first.getStringArrayList("titles")),"Available root actions, system share only for a single item");
        return client;
    }
    private static void select(ForwardPickerChecks.Client client, int index) {
        var choice=new Bundle();choice.putInt("revision",client.revision);
        choice.putIntegerArrayList("selected",new ArrayList<>(List.of(index)));
        client.remote.send(ForwardPickerProtocol.SELECT,choice);Handler.drain();
    }
    /** Host DB substitute: insist that production binds both captured id and original talker. */
    private static android.database.Cursor messageRow(String sql, String[] args, List<com.tencent.mm.storage.e9> rows) {
        check(sql.contains("FROM \"message\"")&&args.length==2,"Exact conversation-bound message query: "+sql);
        com.tencent.mm.storage.e9.snapshotReads.incrementAndGet();
        if(Looper.myLooper()==Looper.getMainLooper())com.tencent.mm.storage.e9.mainSnapshotReads.incrementAndGet();
        var row=rows.stream().filter(m->Long.toString(m.field_msgId).equals(args[0])&&m.field_talker.equals(args[1])).findFirst().orElse(null);
        if(row==null)return null;
        var columns=List.of("msgId","type","isSend","createTime","talker","content","imgPath");
        var data=new Object[]{row.field_msgId,row.field_type,row.field_isSend,row.field_createTime,row.field_talker,row.field_content,row.field_imgPath};
        return (android.database.Cursor)Proxy.newProxyInstance(ForwardChecks.class.getClassLoader(),new Class<?>[]{android.database.Cursor.class},
            (owner,method,values)->switch(method.getName()){
                case "moveToFirst" -> true;
                case "getColumnIndex" -> columns.indexOf(values[0]);
                case "getLong" -> ((Number)data[(Integer)values[0]]).longValue();
                case "getString" -> data[(Integer)values[0]];
                case "close" -> null;
                default -> throw new AssertionError(method);
            });
    }
    private static void multiForward() throws Throwable {
        for(int mode=0;mode<14;mode++)try(var s=new Session(true)) {
            s.values.put(MessageForwardSettings.MULTI_ENABLED.id(),true);s.apply();s.healthy();
            com.tencent.mm.modelbase.r1.sent.clear();
            var second=nativeText(11,2,"second");var first=nativeText(10,1,"first");
            if(mode==11)first.field_type=10000;
            List<com.tencent.mm.storage.e9> selected=switch(mode){
                case 1 -> List.of(first);
                case 3 -> List.of();
                case 9 -> Collections.nCopies(256,first);
                default -> List.of(second,first);
            };
            com.tencent.mm.ui.chatting.component.b5.fail=mode==2;
            var client=openMulti(s,selected);
            if(mode==2||mode==3){check(client==null,"Failed exit or empty selection never opens a panel");s.errors.clear();continue;}
            check(client!=null,"Multi-only switch opens a panel without enabling single chat forwarding");
            var panel=android.content.Context.launched;
            check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"Click alone sends nothing");
            if(mode==0) {
                select(client,0);s.pump();
                check(com.tencent.mm.storage.e9.snapshotReads.get()==2,"All snapshots resolved on worker, after the explicit Moments choice");
                check("com.tencent.mm.plugin.sns.ui.SnsUploadUI".equals(android.content.Context.launched.className)
                    &&"first\n\nsecond".equals(android.content.Context.launched.getStringExtra("Kdescription")),"Ordered batch in native Moments editor");
            } else if(mode==13) {
                var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
                for(int i=0;i<4;i++)s.context.submit(()->{entered.countDown();try{release.await();}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}});
                try {
                    check(entered.await(2,TimeUnit.SECONDS),"Shared worker saturated");
                    select(client,0);
                } finally {release.countDown();}
                s.pump();
                check(android.content.Context.launched==panel&&com.tencent.mm.storage.e9.snapshotReads.get()==0,
                    "Rejected preparation starts neither snapshot work nor editor");
                check(s.errors.size()==1&&s.errors.get(0) instanceof RejectedExecutionException,"Quota refused and contained");
                s.errors.clear();
            } else if((mode>=5&&mode<=8)||mode>=10) {
                kh5.z.reader=(sql,args)->{
                    if(sql.contains("WHERE msgId=? AND talker=?"))return messageRow(sql,args,selected);
                    if(sql.contains("FROM img_flag"))return null;
                    if(sql.contains("FROM ContactLabel"))return ForwardContactChecks.cursor(
                        List.<String[]>of(new String[]{"1","测试标签"}),new AtomicInteger(),()->{});
                    if(!sql.contains("rcontact"))return null;
                    return ForwardContactChecks.cursor(args[0].isEmpty()?List.<String[]>of(new String[]{"friend","Friend","1"}):List.of(),new AtomicInteger(),()->{});
                };
                if(mode==7||mode==10){select(client,2);client.request(0);check("选择群发通道".equals(client.pages.get(client.pages.size()-1).getString("title")),"Existing mass-send channel page");select(client,mode==10?1:0);}
                else select(client,mode==8?3:1);
                s.pump();client.request(0);
                check((mode==8?"选择好友标签":mode==7?"选择群发对象":mode==10?"选择官方群发好友":"选择转发对象").equals(client.pages.get(client.pages.size()-1).getString("title")),"Existing recipient picker");
                check(com.tencent.mm.modelbase.r1.sent.isEmpty()&&com.tencent.mm.storage.e9.snapshotReads.get()==0,"Recipient picker never sends or reads payloads before confirmation");
                if(mode==6)second.field_msgId=99;
                if(mode==12)client.action(ForwardPickerProtocol.DISMISS,client.revision);
                select(client,0);s.pump();
                if(mode==11){client.request(0);select(client,0);s.pump();}
                if(mode==10){
                    var end=dm3.g0.class.getMethod("onGYNetEnd",int.class,int.class,int.class,String.class,com.tencent.mm.network.y0.class,byte[].class);
                    for(int i=0;i<2;i++){
                        // The first worker prepares the batch, then the Handler admits a second worker to send.
                        s.pump();
                        check(com.tencent.mm.modelbase.r1.sent.size()==i+1,"Official channel next item="+i+", submitted="+com.tencent.mm.modelbase.r1.sent.size()+", errors="+s.errors);
                        var scene=(dm3.g0)com.tencent.mm.modelbase.r1.sent.get(i);scene.info.e=199;
                        invoke(end,scene,new Object[]{0,0,0,"",null,new byte[0]});s.pump();
                        if(i==0){Handler.expire();s.pump();}
                    }
                }
                if(mode!=10)for(int i=0;i<4;i++)advanceMulti(s);
                boolean partial=mode==6||mode==11;
                check(com.tencent.mm.modelbase.r1.sent.size()==(mode==12?0:partial?1:2),
                    "Only the specific stale/unsupported item fails; canceled picker sends none; mode="+mode);
                if(partial){
                    check(((v51.r0)com.tencent.mm.modelbase.r1.sent.get(0)).text.equals(mode==6?"first":"second"),
                        "Valid later messages still send after an unsupported first item");
                    client.request(0); var result=client.pages.get(client.pages.size()-1);
                    String detail=result.getString("summary");
                    check("N转发结果".equals(result.getString("title"))&&detail.contains("已完成 1/2 条")&&detail.contains(mode==6?"第 2 条":"第 1 条")
                        && detail.contains(mode==6?"已失效":"未选择分享记录"),"Per-item failure with actual counts: "+detail);
                }
            } else {
                if(mode==4){s.values.put(MessageForwardSettings.MULTI_ENABLED.id(),false);s.apply();}
                else client.action(ForwardPickerProtocol.DISMISS,client.revision);
                select(client,0);s.pump();
                check(android.content.Context.launched==panel&&com.tencent.mm.storage.e9.snapshotReads.get()==0&&com.tencent.mm.modelbase.r1.sent.isEmpty(),
                    "Cancel/disable rejects late choices and leaves no worker payload");
            }
            check(com.tencent.mm.storage.e9.mainSnapshotReads.get()==0,"No snapshot/database/media work inside UI hook");
            if(mode==4)check(s.errors.isEmpty(),"Disable cleans the session");else s.healthy();
        }finally{kh5.z.reader=null;com.tencent.mm.ui.chatting.component.b5.fail=false;}
        System.out.println("PASS actual multi N转发 menu and reused panel, original Moments order, direct/module and official mass/label confirmation, individual failures and cancel/disable isolation");
    }
    private static void advanceMulti(Session s) throws Exception {Handler.expire();s.pump();s.pump();s.pump();}
    private static ForwardPickerChecks.Client confirmDirect(Session s,List<com.tencent.mm.storage.e9> items) throws Throwable {
        var client=pickDirect(s,items,items);
        select(client,0);s.pump();s.pump();s.pump();return client;
    }
    private static ForwardPickerChecks.Client pickDirect(Session s,List<com.tencent.mm.storage.e9> items,List<com.tencent.mm.storage.e9> stored) throws Throwable {
        kh5.z.reader=(sql,args)->{
            if(sql.contains("WHERE msgId=? AND talker=?"))return messageRow(sql,args,stored);
            return !sql.contains("rcontact")?null:ForwardContactChecks.cursor(
                args[0].isEmpty()?List.<String[]>of(new String[]{"friend","Friend","1"}):List.of(),new AtomicInteger(),()->{});
        };
        var client=openMulti(s,items);
        check(client!=null,"No Nice item-count rejection at multi menu");
        select(client,1);s.pump();client.request(0);
        check(com.tencent.mm.storage.e9.snapshotReads.get()==0,"Group and large selections aren't read before confirmation");
        return client;
    }
    private static void finishNative(Session s,Intent request,int type,long id,String origin) throws Throwable {
        check("com.tencent.mm.ui.transmit.MsgRetransmitUI".equals(request.className)&&request.getIntExtra("Retr_Msg_Type",-1)==type
            &&request.getLongExtra("Retr_Msg_Id",0)==id&&origin.equals(request.getStringExtra("Retr_MsgTalker")),
            "Original native media dispatch with captured source, type="+type+", id="+id);
        var page=new com.tencent.mm.ui.transmit.MsgRetransmitUI();page.setIntent(request);
        onUi(()->{
            invoke(page.getClass().getMethod("i7",String.class),page,new Object[]{"friend"});
            for(var cb:List.copyOf(s.app.lifecycle))cb.onActivityDestroyed(page);
        });s.pump();
    }
    private static void groupForward() throws Throwable {
        try(var s=new Session(true)){
            s.values.put(MessageForwardSettings.MULTI_ENABLED.id(),true);s.apply();s.healthy();
            com.tencent.mm.modelbase.r1.sent.clear();b72.h.submitted.clear();
            String room="room@chatroom", md5="0123456789abcdef0123456789abcdef";
            var text=nativeText(21,1,"member:\nhello from group");
            var photo=nativeText(22,2,"member:\n<msg><img/></msg>");photo.field_type=3;photo.field_imgPath="vfs://group/photo";
            var emoji=nativeText(23,3,"member:\n<msg><emoji md5=\""+md5+"\" /></msg>");emoji.field_type=47;
            var video=nativeText(24,4,"member:\n<msg><videomsg/></msg>");video.field_type=43;video.field_imgPath="vfs://group/video";
            for(var message:List.of(text,photo,emoji,video))message.field_talker=room;
            com.tencent.mm.vfs.z6.missingPath=video.field_imgPath;
            // openMulti intentionally leaves Activity.Chat_User='friend', not the source of any selected row.
            confirmDirect(s,List.of(video,emoji,photo,text));
            check(com.tencent.mm.modelbase.r1.sent.size()==1&&com.tencent.mm.modelbase.r1.sent.get(0) instanceof v51.r0 sent
                &&"hello from group".equals(sent.text)&&"friend".equals(sent.talker),"Group text is routed by captured source, not stale Activity talker");
            check(com.tencent.mm.storage.e9.snapshotReads.get()==1,"Only the first message prepared ahead of its result");
            advanceMulti(s); var imageIntent=android.content.Context.launched;
            check(com.tencent.mm.storage.e9.snapshotReads.get()==2&&b72.h.submitted.isEmpty(),
                "Next media waits for the native image acknowledgement");
            var prepared=Path.of(imageIntent.getStringExtra("Retr_File_Name"));
            check(Files.isRegularFile(prepared),"VFS image remains leased after worker exit until native handoff completes");
            finishNative(s,imageIntent,0,22,room);
            advanceMulti(s);
            check(b72.h.submitted.equals(List.of("friend:"+md5)),"Group emoji remains an emoji and uses its native MD5");
            advanceMulti(s); var videoIntent=android.content.Context.launched;
            check(video.field_imgPath.equals(videoIntent.getStringExtra("Retr_File_Name")),"Native video fallback receives the original token, not a thumbnail");
            finishNative(s,videoIntent,1,24,room);
            check(com.tencent.mm.storage.e9.mainSnapshotReads.get()==0,"Group media reads remain on workers");
            for(int i=0;i<100&&Files.exists(prepared);i++)Thread.sleep(4);
            check(!Files.exists(prepared),"Native image handoff releases the scoped VFS file");s.healthy();
        } finally {kh5.z.reader=null;com.tencent.mm.vfs.z6.missingPath=null;b72.h.submitted.clear();}
        System.out.println("PASS group mixed text/image/emoji/video through actual forward dispatch despite stale Activity talker, original media types, pacing and VFS ownership");
    }
    private static void longForward() throws Throwable {
        for(boolean cancel:new boolean[]{false,true})try(var s=new Session(true)){
            s.values.put(MessageForwardSettings.MULTI_ENABLED.id(),true);s.apply();s.healthy();
            com.tencent.mm.modelbase.r1.sent.clear();
            String content="v".repeat(5000);
            var items=new ArrayList<com.tencent.mm.storage.e9>();
            for(int i=259;i>=0;i--)items.add(nativeText(2000+i,i,i+":"+content));
            var client=confirmDirect(s,items);
            check(com.tencent.mm.modelbase.r1.sent.size()==1&&com.tencent.mm.storage.e9.snapshotReads.get()==1,"Large confirmation holds one prepared item");
            if(cancel){client.request(0);client.action(ForwardPickerProtocol.DISMISS,client.revision);}
            for(int i=1;i<(cancel?3:260);i++)advanceMulti(s);
            var sends=com.tencent.mm.modelbase.r1.sent;
            check(sends.size()==(cancel?1:260)&&com.tencent.mm.storage.e9.snapshotReads.get()==sends.size(),"No count or aggregate byte refusal; canceled work does not read/send remaining rows");
            for(int i=0;i<sends.size();i++)check(((v51.r0)sends.get(i)).text.equals(i+":"+content),"Preserve chronological order and full payload "+i);
            check(com.tencent.mm.storage.e9.mainSnapshotReads.get()==0,"Large selection carries no content work on UI");s.healthy();
        }finally{kh5.z.reader=null;}
        System.out.println("PASS 260 messages above old 256 / 4MiB aggregate budget, ordered native dispatch, one active prepared item and progress dismissal cancels all remaining items");
    }
    private static com.tencent.mm.storage.e9 typed(long id,int type,String body,String room){
        var row=nativeText(id,1700000000000L+id*1000,body);row.field_type=type;row.field_talker=room;return row;
    }
    private static void drainUntil(java.util.function.BooleanSupplier ready) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(!ready.getAsBoolean()){
            Handler.drain();
            check(System.nanoTime()<deadline,"Native sender follow-up reached");Thread.sleep(1);
        }
    }
    private static void typedForward() throws Throwable {
        for(boolean vfs:new boolean[]{false,true})try(var s=new Session(true)){
            s.values.put(MessageForwardSettings.MULTI_ENABLED.id(),true);s.apply();s.healthy();
            var sent=com.tencent.mm.modelbase.r1.sent;sent.clear();
            String room=vfs?"room@chatroom":"friend", prefix=vfs?"member:\n":"";
            var voice=typed(101,34,prefix+"chosen-voice.amr:2310:1",room);voice.field_imgPath="chosen-voice.amr";
            var quote=typed(102,0x39000031,prefix+"<msg><appmsg><refermsg><type>1</type></refermsg><title>quoted</title><type>57</type></appmsg></msg>",room);
            var file=typed(103,49,prefix+"<msg><appmsg><title>manual.pdf</title><type>6</type></appmsg></msg>",room);
            var history=typed(104,49,prefix+"<msg><appmsg><title>messages</title><type>19</type></appmsg></msg>",room);
            var location=typed(105,48,prefix+"<msg><location label=\"test\"/></msg>",room);
            var packet=typed(106,49,prefix+"<msg><appmsg><type>2001</type><title>private packet text fixture</title></appmsg></msg>",room);
            var transfer=typed(107,49,prefix+"<msg><appmsg><type>2000</type><title>private transfer text fixture</title></appmsg></msg>",room);
            var call=typed(108,1000053,prefix+"private call details fixture",room);
            var system=typed(109,10000,prefix+"private system body fixture",room);
            var recall=typed(110,10002,prefix+"private revoked fixture",room);
            var unknown=typed(111,800,prefix+"private unknown fixture",room);
            String plain="撤回是测试用词\n<appmsg><type>57</type></appmsg>";
            var plainRow=typed(112,1,prefix+plain,room);
            var vanished=typed(113,1,prefix+"must not send a stale row",room);
            var last=typed(114,1,prefix+"after failure",room);
            var items=List.of(last,unknown,recall,system,call,transfer,packet,location,history,file,quote,voice,vanished,plainRow);
            var stored=items.stream().filter(m->m!=vanished).toList();
            Path original=Files.createTempFile("nice-voice-fixture-",".amr");
            Files.writeString(original,"#!AMR\nfixture");
            try {
                wb0.b.voicePath=vfs?"vfs://selected-voice/source":original.toString();
                com.tencent.mm.vfs.z6.bytes=13;
                var client=pickDirect(s,items,stored);select(client,0);s.pump();client.request(0);
                var confirmation=client.pages.get(client.pages.size()-1);
                check("确认转发方式".equals(confirmation.getString("title"))&&sent.isEmpty()&&com.tencent.mm.storage.e9.snapshotReads.get()==0,
                    "Records need separate consent before any payload read or submission");
                select(client,1);
                drainUntil(()->!sent.isEmpty());s.pump();
                check(sent.size()==1&&sent.get(0) instanceof v61.o&&"friend".equals(v61.d1.recipient)&&v61.d1.duration==2310,
                    "Voice is submitted as native audio, with its original duration, not as a file or text");
                check(com.tencent.mm.storage.e9.snapshotReads.get()==1,"Voice is the only prepared message before its result");
                var storedVoice=Path.of(System.getProperty("nice.install.files"),v61.o.name);
                check(Files.size(storedVoice)==(vfs?13:Files.size(original)),"Resolved original voice bytes copied intact to the native send record");
                Files.delete(storedVoice);
                for(var item:List.of(quote,file,history)){
                    advanceMulti(s);var request=android.content.Context.launched;
                    int retr=item==history?10:2;
                    check(item.field_content.substring(prefix.length()).equals(request.getStringExtra("Retr_Msg_content")),
                        "Ordinary application card keeps the original XML and appmsg type (not nested refermsg.type)");
                    finishNative(s,request,retr,item.field_msgId,room);
                }
                advanceMulti(s);check(sent.size()==2&&sent.get(1) instanceof v51.r0,"Location goes through existing typed sender");
                for(int i=0;i<9;i++)advanceMulti(s);
                check(sent.size()==10,"Only original voice, location, six records and two normal texts submitted: "+sent.size());
                var labels=List.of("红包","转账","通话记录","系统提示","撤回提示","其他消息");
                for(int i=0;i<labels.size();i++){
                    var msg=(v51.r0)sent.get(i+2);
                    check("friend".equals(msg.talker)&&msg.text.startsWith("【N转发记录】"+labels.get(i))&&msg.text.contains("仅为记录")
                        &&!msg.text.contains("private")&&!msg.text.contains("<"),"Record is a non-actionable type/time text, not the source body");
                }
                check(((v51.r0)sent.get(8)).text.equals(plain)&&((v51.r0)sent.get(9)).text.equals("after failure"),
                    "Typed text stays text; missing storage row is never sent from a captured copy and later messages continue");
                int pages=client.pages.size();client.request(0);
                check(client.pages.size()==pages+1&&"N转发结果".equals(client.pages.get(pages).getString("title")),
                    "Active source receives a fresh results page");
                var result=client.pages.get(pages).getString("summary");
                check(result.contains("已完成 13/14 条")&&result.contains("原消息 7 条，记录 6 条")&&result.contains("第 13 条"),"Separate result counts and storage failure: "+result);
                check(com.tencent.mm.storage.e9.mainSnapshotReads.get()==0,"Source queries remain worker-only");s.healthy();
                if(vfs){
                    Path fileOwner=Path.of(System.getProperty("nice.install.files"));
                    for(int i=0;i<100&&hasVoiceSource(fileOwner);i++)Thread.sleep(3);
                    check(!hasVoiceSource(fileOwner),"Scoped VFS copy released after sender handoff");
                }
            }finally{Files.deleteIfExists(original);wb0.b.voicePath="";com.tencent.mm.vfs.z6.bytes=1;}
        }finally{kh5.z.reader=null;}
        System.out.println("PASS selected voice file/VFS, original app/quote/file/history and location dispatch, explicit record sharing and separate results, storage invalidation and text preservation");
    }
    private static boolean hasVoiceSource(Path root) throws IOException {
        try(var paths=Files.walk(root)){return paths.anyMatch(p->p.getFileName().toString().startsWith("forward_voice-source_"));}
    }
    public static void main(String[] args) throws Throwable {
        if(args.length>0){switch(args[0]){case "group" -> groupForward();case "long" -> longForward();case "types" -> typedForward();default -> throw new IllegalArgumentException(args[0]);}return;}
        settings();completionAndBudget();lifecycle();retransmitLifecycle();senders();filesAndUi();multiForward();groupForward();longForward();typedForward();
    }
}
