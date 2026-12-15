package com.nice.mm.runtime;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.view.*;
import com.nice.mm.runtime.host.forward.*;
import com.nice.mm.runtime.config.ForwardPickerProtocol;
import com.nice.mm.core.feature.MessageForwardSettings;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import kotlin.Unit;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ForwardOwnershipChecks.*;
import static com.nice.mm.runtime.ForwardSharedChecks.dispatch;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Actual production hooks/bindings/senders. Android/native UI and network bodies are fixtures. */
public final class ForwardFavoriteChecks {
    static tc2.m3 item(long id, int type) {
        var value=new tc2.m3();value.field_localId=id;value.field_type=type;tc2.h5.rows.put(id,value);return value;
    }
    static MessageForwardHooker install(Session s) throws Exception {
        s.values.put(MessageForwardSettings.FAVORITE_ENABLED.id(),true);s.enable();s.healthy();var runtime=hooker(s);runtime.install();return runtime;
    }
    static void click(MenuItem item, boolean modern) throws Throwable {
        Class<?> type=modern?de2.n.class:com.tencent.mm.plugin.fav.ui.hc.class;
        dispatch(type.getMethod("onMMMenuItemSelected",MenuItem.class,int.class),type.getConstructor().newInstance(),new Object[]{item,0},args->{throw new AssertionError("Owned click entered host");});
    }
    static void menus() throws Throwable {
        for(int mode=0;mode<5;mode++)try(var s=new Session(false)) {
            var runtime=install(s);var actual=item(91,1);var stale=item(92,1);
            Activity page;Object listener;Class<?> type;String method;
            var adapter=new com.tencent.mm.plugin.fav.ui.adapter.c();adapter.rows=List.of(stale,actual);
            if(mode==0){var p=new com.tencent.mm.plugin.fav.ui.FavoriteIndexUI();p.h.headers=1;p.W=adapter;var l=new com.tencent.mm.plugin.fav.ui.gc();l.c=p;l.a=2;page=p;listener=l;type=l.getClass();method="a";}
            else if(mode==1){page=new com.tencent.mm.plugin.fav.ui.FavoriteIndexUI();var l=new de2.m();l.b=actual;listener=l;type=l.getClass();method="a";}
            else if(mode==2){page=new com.tencent.mm.plugin.fav.ui.FavSearchUI();var component=new com.tencent.mm.plugin.fav.ui.la();component.n=adapter;component.list=new android.widget.ListView(page);component.list.headers=1;var l=new com.tencent.mm.plugin.fav.ui.ea();l.a=component;l.b=2;listener=l;type=l.getClass();method="a";}
            else if(mode==3){var p=new com.tencent.mm.plugin.fav.ui.FavFilterUI();p.o=adapter;p.p.headers=1;var l=new com.tencent.mm.plugin.fav.ui.v1();l.e=p;l.d=3;page=p;listener=l;type=l.getClass();method="onCreateContextMenu";}
            else {var p=new com.tencent.mm.plugin.fav.ui.FavSearchUI();p.n=adapter;p.q.headers=1;var l=new com.tencent.mm.plugin.fav.ui.w4();l.e=p;l.d=3;page=p;listener=l;type=l.getClass();method="onCreateContextMenu";}
            var row=new View(page);row.setTag(new zd2.g(stale));var menu=new kj5.i4(page);var creates=new AtomicInteger();
            Method create=type.getMethod(method,mode<3?kj5.i4.class:ContextMenu.class,View.class,ContextMenu.ContextMenuInfo.class);
            Object source=listener;
            onUi(()->dispatch(create,source,new Object[]{menu,row,null},args->{creates.incrementAndGet();return null;}));
            s.healthy();
            check(creates.get()==1&&menu.size()==1,"Old/new/search/filter menu once: "+type.getName());
            var map=(Map<?,?>)field(runtime,MessageForwardHooker.class,"favoriteBindingsByItem");var binding=map.get(menu.getItem(0));
            check((long)field(binding,binding.getClass(),"localId")==91,"Exact native row beats stale recycled tag, including headers");
            // No activity resumed callback is required: ownership is tied to the menu row's page.
            Context.launched=null;final boolean modern=mode==1;onUi(()->click(menu.getItem(0),modern));Handler.drain();
            check(Context.launched!=null,"Settings-path menu opens N forward without prior chat");var client=new ForwardPickerChecks.Client(Context.launched);client.request(0);
            check("N转发".equals(client.pages.get(0).getString("title")),"Action UI available");
            Context.launched=null;onUi(()->click(menu.getItem(0),modern));Handler.drain();check(Context.launched==null,"Duplicate menu click consumed once");
            check(map.isEmpty(),"No pending favorite or page residue after click");
        }
        System.out.println("PASS favorite old/new/top-search/legacy-search/filter menus, exact index/header binding, stale tags, settings path and duplicate identity");
    }
    static Method selector(Object listener) throws Exception {return listener.getClass().getMethod("onItemClick",android.widget.AdapterView.class,View.class,int.class,long.class);}
    static void select(Object listener,Activity page,tc2.m3 item,AtomicInteger original) throws Throwable {
        var row=new View(page);row.setTag(new zd2.g(item));
        onUi(()->dispatch(selector(listener),listener,new Object[]{null,row,2,1L},args->{original.incrementAndGet();return null;}));
    }
    static void selectors() throws Throwable {
        for(int mode=0;mode<5;mode++)try(var s=new Session(false)) {
            install(s);Activity page=mode==0||mode==4?new com.tencent.mm.plugin.fav.ui.FavSelectUI():mode==1?new com.tencent.mm.plugin.fav.ui.FavSearchUI():new com.tencent.mm.plugin.fav.ui.FavFilterUI();
            page.setIntent(new Intent().putExtra("key_to_user","target@chatroom").putExtra("key_search_type",1));
            Object listener=mode==0||mode==4?page:mode==1?new com.tencent.mm.plugin.fav.ui.o9():mode==2?new com.tencent.mm.plugin.fav.ui.j2():new com.tencent.mm.plugin.fav.ui.p5();
            var original=new AtomicInteger();Context.launched=null;
            select(listener,page,item(91,1),original);check(original.get()==1&&Context.launched==null,"Nonvoice stays native");
            if(mode==4)page.setIntent(new Intent());
            select(listener,page,item(91,3),original);Handler.drain();check(original.get()==1,"Voice intercepted before native unsupported branch");
            if(mode==4){check(Context.launched==null,"No stale current-chat fallback");continue;}
            var client=new ForwardPickerChecks.Client(Context.launched);client.request(0);
            check("发送收藏语音".equals(client.pages.get(0).getString("title")),"Explicit confirmation");
            client.remote.send(ForwardPickerProtocol.DISMISS,null);Handler.drain();
            check(tc2.s2.downloads==0&&!page.finished,"Cancel sends nothing and keeps selector");
            if(mode!=0){page.setIntent(new Intent().putExtra("key_to_user","target@chatroom"));Context.launched=null;select(listener,page,item(91,3),original);check(original.get()==2&&Context.launched==null,"Browsing search remains native");}
        }
        System.out.println("PASS four selector click declarations, only voice selection consumed, confirmation/cancel, exact intent target and browsing/nonvoice preserved");
    }
    static void waitUntil(Session s,java.util.function.BooleanSupplier done) throws Exception {
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while(!done.getAsBoolean()){Handler.drain();if(System.nanoTime()>=end){s.errors.forEach(Throwable::printStackTrace);throw new AssertionError("Async favorite completes; pending="+Handler.pending()+" downloads="+tc2.s2.downloads+" order="+v61.d1.order);}Thread.sleep(2);}Handler.drain();
    }
    static void sending() throws Throwable {
        var path=Path.of(System.getProperty("nice.install.files"),"favorite.amr");Files.createDirectories(path.getParent());Files.write(path,new byte[]{35,33,65,77,82,10});
        try {
            for(int millis:new int[]{1,500,7500}) for(boolean downloaded:new boolean[]{false,true})try(var s=new Session(false)) {
                install(s);tc2.s2.path=path.toString();tc2.s2.downloads=0;tc2.s2.downloadMakesAvailable=false;
                if(downloaded){com.tencent.mm.vfs.z6.exists=false;Files.move(path,path.resolveSibling("favorite-away.amr"));}
                var page=new com.tencent.mm.plugin.fav.ui.FavSelectUI();page.setIntent(new Intent().putExtra("key_to_user","target@chatroom"));
                var voice=item(1,3);((pc5.rq0)voice.field_favProto.f.get(0)).y=millis;
                select(page,page,voice,new AtomicInteger());var client=new ForwardPickerChecks.Client(Context.launched);client.request(0);client.action(ForwardPickerProtocol.VOICE_SEND,0);
                // The download counter is published before the worker schedules its next probe.
                // Let that worker exit before advancing the fixture's delayed-callback clock.
                if(downloaded){waitUntil(s,()->tc2.s2.downloads==1);s.await();Files.move(path.resolveSibling("favorite-away.amr"),path);Handler.expire();}
                waitUntil(s,()->page.finished);
                check(v61.d1.duration==millis,"Favorite duration retained instead of media metadata fallback");
                check(tc2.s2.downloads==(downloaded?1:0),"At most one download request");s.healthy();
            }
            for(int mode=0;mode<3;mode++)try(var s=new Session(false)) {
                s.enable();s.healthy();tc2.s2.path="/absent/favorite";tc2.s2.downloads=0;com.tencent.mm.vfs.z6.exists=false;var done=new AtomicInteger();var sent=new AtomicBoolean();
                var handle=s.host.getFavoriteVoiceSends().enqueue(1,"target",success->{sent.set(success);done.incrementAndGet();return Unit.INSTANCE;});check(handle!=null,"Favorite wait admitted");
                waitUntil(s,()->tc2.s2.downloads==1);s.await();
                if(mode==0)handle.cancel();else if(mode==1){var value=field(s.host.getFavoriteVoiceSends(),FavoriteVoiceSend.class,"operations");var op=((Set<?>)value).iterator().next();var deadline=op.getClass().getDeclaredField("deadline");deadline.setAccessible(true);deadline.setLong(op,0);Handler.expire();}
                else s.registry.close();
                waitUntil(s,()->done.get()==1);check(!sent.get(),"Cancel/timeout/disable never reports sent");Handler.expire();s.await();check(done.get()==1,"Completion exactly once and no late download");
            }
        } finally {Files.deleteIfExists(path);Files.deleteIfExists(path.resolveSibling("favorite-away.amr"));tc2.s2.path="vfs://favorite";tc2.s2.downloads=0;tc2.s2.downloadMakesAvailable=false;tc2.h5.rows.clear();}
        System.out.println("PASS full confirmation -> local/downloaded voice -> UI Looper upload, native duration, cancellation/60s deadline/disable and once-only completion");
    }
    static long pendingBudget() throws Exception {
        var field=FavoriteVoiceSend.class.getDeclaredField("PENDING");field.setAccessible(true);
        return ((com.nice.mm.core.lifecycle.ResourceBudget)field.get(null)).used();
    }
    static void failures() throws Throwable {
        try(var s=new Session(false)) {
            s.enable();s.healthy();var sender=s.host.getFavoriteVoiceSends();var done=new AtomicInteger();
            Handler.rejecting=true;
            try {check(sender.enqueue(1,"target",ok->{done.incrementAndGet();return Unit.INSTANCE;})==null,"Callback refusal returns no handle");}
            finally {Handler.rejecting=false;}
            check(done.get()==0&&pendingBudget()==0,"Refused admission never invokes callback or retains permit");s.errors.clear();
            var owned=(com.nice.mm.core.lifecycle.ResourceBudget)field(s.services,RuntimeServices.class,"ownedHandles");
            System.out.println("PASS active favorite sender owns "+owned.used("message_forward")+"/24 transferred handles, with fixed 16 cross-generation pending limit");
            var handles=new ArrayList<SelectedMessageSendHandle>();
            for(int i=0;i<16;i++)handles.add(sender.enqueue(1,"target",ok->{done.incrementAndGet();return Unit.INSTANCE;}));
            check(handles.stream().allMatch(Objects::nonNull)&&pendingBudget()==16,"Sixteen pending reservations");
            check(sender.enqueue(1,"target",ok->{throw new AssertionError("Over-budget callback");})==null,"Seventeenth rejected");
            handles.forEach(SelectedMessageSendHandle::cancel);Handler.drain();
            check(done.get()==16&&pendingBudget()==0,"Cancel releases every reservation exactly once");
            done.set(0);var entered=new java.util.concurrent.CountDownLatch(2);var release=new java.util.concurrent.CountDownLatch(1);
            for(int i=0;i<4;i++)s.context.submit(()->{entered.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}});
            check(entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"Workers occupied");
            check(sender.enqueue(1,"target",ok->{done.incrementAndGet();return Unit.INSTANCE;})!=null,"Probe accepted before worker refusal");
            Handler.drain();check(done.get()==1&&pendingBudget()==0,"Task-slot refusal completes once and releases permit");
            release.countDown();s.await();s.errors.clear();
        }
        for(int mode=0;mode<3;mode++)try(var s=new Session(false)) {
            s.enable();s.healthy();var sender=s.host.getFavoriteVoiceSends();var done=new AtomicInteger();
            tc2.s2.path="/absent/favorite";tc2.s2.downloads=0;tc2.s2.failDownload=mode==0;
            tc2.s2.entered=new java.util.concurrent.CountDownLatch(1);tc2.s2.release=mode==0?null:new java.util.concurrent.CountDownLatch(1);tc2.s2.ignoreInterrupt=true;
            var handle=sender.enqueue(1,"target",ok->{check(!ok,"Failed or canceled download never sends");done.incrementAndGet();return Unit.INSTANCE;});Handler.drain();
            check(tc2.s2.entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"Download worker entered");
            if(mode==0)waitUntil(s,()->done.get()==1);
            else {
                if(mode==1)handle.cancel();else s.registry.close();
                check(!sender.cleanupComplete()&&pendingBudget()==1&&done.get()==0,"Noncooperative download remains owned until actual exit");
                tc2.s2.release.countDown();waitUntil(s,()->done.get()==1);
            }
            check(sender.cleanupComplete()&&pendingBudget()==0,"Download terminal cleanup releases reservation");
            Handler.expire();s.await();check(done.get()==1&&tc2.s2.downloads==1,"No retry or duplicate completion after failure/cancel/close");s.errors.clear();
        } finally {tc2.s2.entered=null;tc2.s2.release=null;tc2.s2.ignoreInterrupt=false;tc2.s2.failDownload=false;tc2.s2.path="vfs://favorite";}
        System.out.println("PASS favorite callback/worker/budget refusal, 16+1 admission, download failure, blocked cancel/disable retains charge until exit, no late completion");
    }
    static void batch() throws Throwable {
        var path=Path.of(System.getProperty("nice.install.files"),"favorite-batch.amr");Files.write(path,new byte[]{35,33,65,77,82,10});
        try {
            for(int mode=0;mode<4;mode++)try(var s=new Session(false)) {
                s.enable();s.healthy();tc2.s2.path=path.toString();item(1,3);var done=new AtomicInteger();var success=new AtomicInteger();var stopped=new AtomicBoolean();
                var values=List.of(new ScheduledTaskContentItem(ScheduledTaskSettings.TYPE_FAVORITE,"1"),new ScheduledTaskContentItem(ScheduledTaskSettings.TYPE_TEXT,"after"));
                var targets=mode==0?List.of("friend","target@chatroom"):List.of("friend");
                com.tencent.mm.modelbase.r1.sent.clear();var coordinator=s.host.getCoordinator();
                if(mode==1)com.tencent.mm.modelbase.r1.failing=true;
                if(mode>=2){tc2.s2.path="/absent/favorite";tc2.s2.downloads=0;}
                var handle=coordinator.enqueueScheduledItems(coordinator.getCHANNEL_MODULE(),values,targets,0,0,(ok,total,canceled)->{
                    success.set(ok);stopped.set(canceled);done.incrementAndGet();return Unit.INSTANCE;});
                check(handle!=null,"Favorite batch admitted");
                if(mode>=2){waitUntil(s,()->tc2.s2.downloads==1);if(mode==2)handle.cancel();else s.registry.close();}
                for(int attempt=0;attempt<500&&done.get()==0;attempt++){Handler.drain();Handler.expire();Thread.sleep(2);}
                check(done.get()==1,"Favorite batch terminal exactly once");
                check(success.get()==(mode==0?4:0)&&stopped.get()==(mode>=2),"Voice/text continuation mode="+mode+" success="+success.get()+" stopped="+stopped.get()+" errors="+s.errors);
                if(mode==0)check(com.tencent.mm.modelbase.r1.sent.size()==4,"Each voice and following text dispatched once per recipient");
                else check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"No late text after voice failure/cancel/close");
                Handler.expire();s.await();check(done.get()==1&&pendingBudget()==0,"No residual batch callbacks or favorite charge");s.errors.clear();
            } finally {com.tencent.mm.modelbase.r1.failing=false;}
        } finally {Files.deleteIfExists(path);tc2.s2.path="vfs://favorite";tc2.h5.rows.clear();}
        System.out.println("PASS owned favorite+text batch across friend/group, async pacing, network refusal, cancellation and disable finish once without late text");
    }
    static void storageContract() throws Exception {
        check(java.lang.reflect.Modifier.isAbstract(tc2.h5.class.getMethod("H",long.class).getModifiers()),"Fixture retains real abstract H contract");
        try(var s=new Session(false)) {s.enable();s.healthy();item(91,3);check(s.host.getMediaSender().favorites().get(91).getType()==3,"Abstract declaration dispatches to actual service receiver");}
        System.out.println("PASS real abstract h5.H contract with concrete service dispatch");
    }
    static void preview() throws Throwable {
        var path=Path.of(System.getProperty("nice.install.files"),"favorite-preview.amr");Files.write(path,new byte[]{35,33,65,77,82,10});
        android.media.MediaMetadataRetriever.duration="7500";
        try {
            for(int mode=0;mode<4;mode++)try(var s=new Session(false)) {
                install(s);tc2.s2.path=path.toString();tc2.s2.downloads=0;tc2.s2.downloadMakesAvailable=false;
                var page=new com.tencent.mm.plugin.fav.ui.FavSelectUI();page.setIntent(new Intent().putExtra("key_to_user","friend"));
                var voice=item(91,3);select(page,page,voice,new AtomicInteger());var client=new ForwardPickerChecks.Client(Context.launched);client.request(0);
                check(client.pages.get(0).getInt("kind")==ForwardPickerProtocol.KIND_VOICE,"Voice-specific page");
                check(tc2.s2.downloads==0,"Opening page never downloads");
                client.select(1,0);client.action(ForwardPickerProtocol.VOICE_PREVIEW,9);check(client.voiceStates.isEmpty(),"SELECT and stale voice action ignored");
                if(mode>0){Files.move(path,path.resolveSibling("preview-away"));com.tencent.mm.vfs.z6.exists=false;}
                client.action(ForwardPickerProtocol.VOICE_PREVIEW,0);
                if(mode>0){waitUntil(s,()->tc2.s2.downloads==1);s.await();}
                if(mode==2){client.remote.send(ForwardPickerProtocol.DISMISS,null);Handler.drain();}
                else if(mode==3)s.registry.close();
                if(mode>0){Files.move(path.resolveSibling("preview-away"),path);Handler.expire();}
                if(mode<2){
                    waitUntil(s,()->client.voiceStates.stream().anyMatch(b->b.getParcelable("audio")!=null));
                    check(!page.finished,"Preview never sends or closes selector");
                    check(client.voiceStates.stream().anyMatch(b->b.getInt("duration")==7500),"Preview preserves native duration");
                    check(tc2.s2.downloads==(mode==1?1:0),"Preview starts at most one download");
                    client.action(ForwardPickerProtocol.VOICE_PREVIEW,0);
                    waitUntil(s,()->client.voiceStates.stream().filter(b->b.getParcelable("audio")!=null).count()==2);
                    check(tc2.s2.downloads==(mode==1?1:0),"Reload uses cached source");
                    client.remote.send(ForwardPickerProtocol.DISMISS,null);Handler.drain();
                }else {s.await();Handler.drain();check(client.voiceStates.stream().noneMatch(b->b.getParcelable("audio")!=null),"Cancel/disable cannot deliver late audio");}
                check(android.os.ParcelFileDescriptor.opened.get()==0,"No host descriptor residue");
                var owned=(com.nice.mm.core.lifecycle.ResourceBudget)field(s.services,RuntimeServices.class,"ownedHandles");
                check(owned.used("message_forward")<=24,"Preview owner stays inside transferred handle budget");
                System.out.println("PASS active preview transferred handles "+owned.used("message_forward")+"/24");
            }
        }finally{android.media.MediaMetadataRetriever.duration=null;Files.deleteIfExists(path);Files.deleteIfExists(path.resolveSibling("preview-away"));tc2.s2.path="vfs://favorite";tc2.h5.rows.clear();}
        System.out.println("PASS voice preview page, explicit download, cached reload, duration, action/revision isolation, cancel/disable and descriptor closure; Binder duplication and decoder remain platform boundaries");
    }
    public static void main(String[] args) throws Throwable {storageContract();menus();selectors();sending();preview();failures();batch();}
}
