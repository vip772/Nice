package com.nice.mm.runtime;

import android.app.*;
import android.content.*;
import android.os.*;
import com.nice.mm.core.feature.MessageForwardSettings;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.forward.*;
import com.tencent.mm.plugin.sns.ui.SnsUploadUI;
import com.tencent.mm.plugin.sns.ui.SnsUploadUI$10;
import com.sun.net.httpserver.HttpServer;
import java.lang.reflect.*;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import kotlin.Unit;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ForwardOwnershipChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.field;
import static com.nice.mm.runtime.ForwardSharedChecks.dispatch;

/** Real async editor/resolver/file owners, gated VFS and explicit Android/3180 method doubles. */
public final class ForwardSnsEditorChecks {
    static SnsForwardSnapshot images(int count) {
        var list=new ArrayList<SnsForwardMedia>();
        for(int i=0;i<count;i++){var media=new pc5.jp4();media.d="photo-"+i;media.e=2;
            list.add(new SnsForwardMedia(media.d,2,"","",media,null));}
        return new SnsForwardSnapshot("18446744073709551615","original",1,list);
    }
    static SnsForwardEditor editor(Session s,SnsForwardContentResolver resolver)throws Exception {
        var value=new SnsForwardEditor(s.host,resolver,(intent,items)->false);
        s.context.own(value);value.install();s.host.setSnsEditor(value);return value;
    }
    static void gate(int lanes) {
        com.tencent.mm.vfs.z6.entered=new CountDownLatch(lanes);
        com.tencent.mm.vfs.z6.release=new CountDownLatch(1);
        com.tencent.mm.vfs.z6.maxReads.set(0);
    }
    static void unblock(){var gate=com.tencent.mm.vfs.z6.release;if(gate!=null)gate.countDown();}
    static void reset(){unblock();com.tencent.mm.vfs.z6.entered=null;com.tencent.mm.vfs.z6.release=null;SnsUploadUI.resetFails=false;}
    static void waitFor(java.util.function.BooleanSupplier done)throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(!done.getAsBoolean()){Handler.drain();check(System.nanoTime()<end,"Async preparation/teardown returns");Thread.sleep(2);}
        Handler.drain();
    }
    static ResourceBudget budget()throws Exception {return (ResourceBudget)field(null,SnsForwardEditor.class,"EDITORS");}
    static void commit(SnsUploadUI page)throws Throwable {
        var callback=new SnsUploadUI$10(page);var target=callback.getClass().getMethod("onMenuItemClick",android.view.MenuItem.class);
        dispatch(target,callback,new Object[]{item(0)},args->callback.onMenuItemClick((android.view.MenuItem)args[0]));
    }
    static void nav(SnsUploadUI page)throws Throwable {
        dispatch(page.getClass().getMethod("L7"),page,new Object[0],args->{page.L7();return null;});
    }
    static void closePage(Session s,SnsForwardEditor editor,SnsUploadUI page)throws Throwable {
        onUi(()->editor.destroyed(page));s.host.getDisk().onActivityDestroyed(page);
    }
    static void immediateAndRefresh()throws Throwable {
        try(var s=new Session(false)){
            s.values.put(MessageForwardSettings.SNS_ENABLED.id(),true);s.apply();s.healthy();
            var resolver=new SnsForwardContentResolver(s.host,logger(s));s.context.own(resolver);var editor=editor(s,resolver);
            gate(2);android.content.Context.launched=null;
            onUi(()->editor.open(new Activity(),images(9)));
            Intent intent=android.content.Context.launched;
            check(intent!=null&&intent.className.endsWith("SnsUploadUI"),"Editor launched before any media worker starts");
            check(com.tencent.mm.vfs.z6.entered.getCount()==2,"Launch performs no file read");
            var unrelated=new SnsUploadUI();onUi(()->commit(unrelated));check(unrelated.commits==1,"Unrelated native post still commits");
            var page=new SnsUploadUI();page.setIntent(intent);onUi(()->editor.resumed(page));
            check(com.tencent.mm.vfs.z6.entered.await(2,TimeUnit.SECONDS),"Both bounded image lanes run concurrently");
            check(com.tencent.mm.vfs.z6.maxReads.get()==2,"Exactly two active media lanes");
            onUi(()->{nav(page);commit(page);});check(!page.optionEnabled&&page.commits==0,"Text watcher/navigation and real commit protected while loading");
            unblock();try{waitFor(()->page.resets==1);}catch(AssertionError failure){for(var error:s.errors)error.printStackTrace();throw failure;}
            var paths=intent.getStringArrayListExtra("sns_kemdia_path_list");
            check(paths.size()==9,"All nine photos delivered to same native page");
            check(intent.getStringArrayListExtra("com.nice.mm.forward_file_lease").size()==9,"Every managed file handed to page");
            check("edited text".equals(page.editedText)&&"chosen location".equals(page.location),"Edits/location preserved across media reset");
            for(int i=0;i<9;i++)check(new java.io.File(paths.get(i)).exists(),"Prepared ordered photo exists");
            onUi(()->commit(page));check(page.commits==1&&page.optionEnabled,"Ready native commit executes once");
            editor.close();Handler.drain();check(!page.finished,"Disable leaves ready native editor usable");
            check(paths.stream().allMatch(v->new java.io.File(v).exists()),"Disable preserves page-owned media");
            s.host.getDisk().onActivityDestroyed(page);waitFor(()->paths.stream().noneMatch(v->new java.io.File(v).exists()));
        } finally {reset();}
        System.out.println("PASS immediate launch without worker/file/network wait; 9 images / 2 lanes, same-page refresh, native commit guard, unrelated post, preserved text/location and disable/file handoff lifetime");
    }
    static void cancelAndLate()throws Throwable {
        for(boolean disable:new boolean[]{false,true})try(var s=new Session(false)){
            s.enable();s.healthy();var resolver=new SnsForwardContentResolver(s.host,logger(s));s.context.own(resolver);var editor=editor(s,resolver);
            gate(2);onUi(()->editor.open(new Activity(),images(2)));var page=new SnsUploadUI();page.setIntent(android.content.Context.launched);
            onUi(()->editor.resumed(page));check(com.tencent.mm.vfs.z6.entered.await(2,TimeUnit.SECONDS),"Both uncancelable native reads entered");
            if(disable){editor.close();editor.close();Handler.drain();check(page.finished,"Disable closes incomplete editor");}
            else closePage(s,editor,page);
            check(budget().used("message_forward")==1,"Canceled running task retains cross-generation reservation until actual exit");
            unblock();var reservation=budget();waitFor(()->reservation.used("message_forward")==0);
            check(page.resets==0,"Late prepared files cannot mutate retired page");
            if(!disable){reset();onUi(()->editor.open(new Activity(),images(1)));var next=new SnsUploadUI();next.setIntent(android.content.Context.launched);
                onUi(()->editor.resumed(next));waitFor(()->next.resets==1);check(page.resets==0,"Old transaction cannot mutate subsequent native page");closePage(s,editor,next);}
            s.errors.clear();
        }finally{reset();}
        System.out.println("PASS actual-exit billing under noninterruptible native reads, cancel/disable, bounded repeated close, stale results and new-transaction isolation");
    }
    static void exactFieldsAndLocalId()throws Throwable {
        try(var s=new Session(false)){
            s.enable();s.healthy();var resolver=new SnsForwardContentResolver(s.host,logger(s));s.context.own(resolver);
            var raw=new pc5.jp4();raw.d="video";raw.e=6;raw.g="https://example.invalid/full.mp4?a=1&amp;b=2";raw.i="https://example.invalid/thumb.jpg";raw.q="https://example.invalid/not-thumb";raw.n=99;
            var timeline=new com.tencent.mm.protocal.protobuf.TimeLineObject();timeline.Id="18446744073709551615";timeline.ContentDesc="video";timeline.ContentObj=new pc5.da0();timeline.ContentObj.e=15;timeline.ContentObj.h.add(raw);
            var snapshot=resolver.snapshotFromBoundTimeline(timeline);var media=snapshot.getMedia().get(0);
            check(media.getUrl().equals("https://example.invalid/full.mp4?a=1&b=2")&&media.getThumbUrl().equals(raw.i),"3180 full/thumbnail fields and entity decoding are exact");
            var local=SnsForwardContentResolver.class.getDeclaredMethod("snsLocalId",String.class);local.setAccessible(true);
            check("sns_table_9".equals(local.invoke(resolver,snapshot.getId()))&&com.tencent.mm.plugin.sns.storage.f2.queried==-1L,"Unsigned timeline ID resolves database local ID");
            var imageRequest=SnsForwardContentResolver.class.getDeclaredMethod("triggerImageDownload",SnsForwardMedia.class);imageRequest.setAccessible(true);
            var answer=new AtomicReference<Object>();s.context.submit(()->{try{answer.set(imageRequest.invoke(resolver,media));}catch(Exception e){throw new RuntimeException(e);}});s.pump();
            check(Boolean.FALSE.equals(answer.get()),"Rejected native image enqueue Boolean respected");
        }
        System.out.println("PASS 3180 jp4 g/i vs int n/string q, unsigned SNS ID to getLocalid and native image enqueue result");
    }
    static void missingVfsImageFallback()throws Exception {
        var requests=new AtomicInteger();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/image",exchange->{
            byte[] bytes=new byte[]{(byte)0xff,(byte)0xd8,1,2};requests.incrementAndGet();
            try{exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);}
            finally{exchange.close();}
        });
        server.start();
        try {
            for(int mode=0;mode<5;mode++)try(var s=new Session(false)) {
                s.enable();s.healthy();
                var resolver=new SnsForwardContentResolver(s.host,logger(s));s.context.own(resolver);
                var raw=new pc5.jp4();raw.d="fallback-"+mode;raw.e=2;
                String source="vfs://sns/"+raw.d+"/big_"+raw.d;
                com.tencent.mm.vfs.z6.missingPath=null;com.tencent.mm.vfs.z6.notDirectoryPath=null;
                com.tencent.mm.vfs.z6.accessDeniedPath=null;com.tencent.mm.vfs.z6.ioFailurePath=null;
                com.tencent.mm.vfs.z6.readFailurePath=null;com.tencent.mm.vfs.z6.lastFailure=null;
                switch(mode) {
                    case 0 -> com.tencent.mm.vfs.z6.missingPath=source;
                    case 1 -> com.tencent.mm.vfs.z6.notDirectoryPath=source;
                    case 2 -> com.tencent.mm.vfs.z6.accessDeniedPath=source;
                    case 3 -> com.tencent.mm.vfs.z6.ioFailurePath=source;
                    case 4 -> com.tencent.mm.vfs.z6.readFailurePath=source;
                }
                String url="http://127.0.0.1:"+server.getAddress().getPort()+"/image";
                var media=new SnsForwardMedia(raw.d,2,url,"",raw,null);
                var snapshot=new SnsForwardSnapshot("post-"+mode,"caption",1,List.of(media));
                var task=new FutureTask<PreparedSnsForward>(()->resolver.prepare(snapshot,new AtomicBoolean()));
                new Thread(task,"forward-vfs-fallback-test").start();
                var prepared=task.get(8,TimeUnit.SECONDS);
                check(prepared.getImages().size()==1,"Local VFS miss still prepares one image, mode="+mode);
                String path=prepared.getImages().get(0);
                check(new java.io.File(path).isFile()&&Files.size(Path.of(path))>0,"Loopback HTTP bytes materialized, mode="+mode);
                check(requests.get()==mode+1,"HTTP fallback used exactly once, mode="+mode);
                if(mode<2) check(s.errors.isEmpty(),"ENOENT/ENOTDIR cache miss is not logged as an error");
                else check(s.errors.size()==1&&s.errors.get(0)==com.tencent.mm.vfs.z6.lastFailure,
                    "EACCES/ordinary I/O keep the original throwable in the existing logger");
                if(mode==2) check(com.tencent.mm.vfs.z6.lastFailure instanceof java.io.FileNotFoundException&&
                    com.tencent.mm.vfs.z6.lastFailure.getCause() instanceof android.system.ErrnoException&&
                    ((android.system.ErrnoException)com.tencent.mm.vfs.z6.lastFailure.getCause()).errno==android.system.OsConstants.EACCES,
                    "Permission-denied FileNotFoundException remains reportable");
                if(mode==3) check(com.tencent.mm.vfs.z6.lastFailure instanceof java.io.IOException&&
                    !(com.tencent.mm.vfs.z6.lastFailure instanceof java.io.FileNotFoundException),"Ordinary I/O is not swallowed");
                if(mode==4) check(com.tencent.mm.vfs.z6.lastFailure instanceof java.io.FileNotFoundException&&
                    com.tencent.mm.vfs.z6.lastFailure.getCause() instanceof android.system.ErrnoException&&
                    ((android.system.ErrnoException)com.tencent.mm.vfs.z6.lastFailure.getCause()).errno==android.system.OsConstants.ENOENT,
                    "ENOENT from an already-open stream remains reportable");
                s.host.getDisk().discard(path);s.await();s.errors.clear();
            }
        } finally {
            com.tencent.mm.vfs.z6.missingPath=null;com.tencent.mm.vfs.z6.notDirectoryPath=null;
            com.tencent.mm.vfs.z6.accessDeniedPath=null;com.tencent.mm.vfs.z6.ioFailurePath=null;
            com.tencent.mm.vfs.z6.readFailurePath=null;com.tencent.mm.vfs.z6.lastFailure=null;server.stop(0);
        }
        System.out.println("PASS SNS image local VFS ENOENT/ENOTDIR fallback to loopback HTTP without error logging; EACCES, ordinary IOException and an already-open stream's ENOENT preserve logger throwable identity");
    }
    static void missingChatLiveVideoCandidates() throws Throwable {
        for (int mode=0;mode<6;mode++) try (var s=new Session(false)) {
            s.enable();s.healthy();
            var video=Files.createTempFile(s.app.getCacheDir().toPath(),"live-fallback-",".mp4");
            Files.write(video,new byte[]{1,2,3});
            String path="vfs://chat-live/optional";
            try {
                mq5.y0.live=new hm3.k(path,mode==2?path:video.toString());
                android.media.MediaMetadataRetriever.duration="1240";
                switch(mode){
                    case 0,2 -> com.tencent.mm.vfs.z6.missingPath=path;
                    case 1 -> com.tencent.mm.vfs.z6.notDirectoryPath=path;
                    case 3 -> com.tencent.mm.vfs.z6.accessDeniedPath=path;
                    case 4 -> com.tencent.mm.vfs.z6.ioFailurePath=path;
                    case 5 -> com.tencent.mm.vfs.z6.readFailurePath=path;
                }
                var nativeImage=nativeText(41,1,"fixture");nativeImage.field_type=3;
                var snapshot=new SelectedMessageSnapshot(41,3,"friend","","",1,null,"",0,"",0,nativeImage);
                var live=new ChatLivePhotoResolver(s.host,logger(s)).resolve(snapshot);
                if(mode<2) {
                    check(live!=null&&live.getVideoPath().equals(video.toString())&&live.getDurationMillis()==1240,
                        "Absent chat live-photo VFS candidate must not block the usable video");
                } else check(live==null,"No usable video or genuine I/O failure returns to the image path");
                if(mode<3) check(s.errors.isEmpty(),"Missing optional candidate must not report a lifecycle error");
                else check(s.errors.size()==1&&s.errors.get(0)==com.tencent.mm.vfs.z6.lastFailure,
                    "Permission, I/O and stream read failures remain reportable with original cause");
                s.errors.clear();
            } finally {
                mq5.y0.live=null;android.media.MediaMetadataRetriever.duration=null;
                com.tencent.mm.vfs.z6.missingPath=null;com.tencent.mm.vfs.z6.notDirectoryPath=null;
                com.tencent.mm.vfs.z6.accessDeniedPath=null;com.tencent.mm.vfs.z6.ioFailurePath=null;
                com.tencent.mm.vfs.z6.readFailurePath=null;com.tencent.mm.vfs.z6.lastFailure=null;
                Files.deleteIfExists(video);
            }
        }
        System.out.println("PASS chat live-photo VFS open ENOENT/ENOTDIR continue to the usable candidate, absent video uses image fallback, permission/read errors stay visible");
    }
    static void videoAndRefreshFailure()throws Throwable {
        for(boolean fail:new boolean[]{false,true})try(var s=new Session(false)) {
            s.enable();s.healthy();var resolver=new SnsForwardContentResolver(s.host,logger(s));s.context.own(resolver);var editor=editor(s,resolver);
            var raw=new pc5.jp4();raw.d="video";raw.e=6;
            var snapshot=new SnsForwardSnapshot("18446744073709551615","video text",15,List.of(new SnsForwardMedia("video",6,"","",raw,null)));
            com.tencent.mm.plugin.sns.model.j7.localCalls=0;android.media.MediaMetadataRetriever.duration="7500";
            gate(1);onUi(()->editor.open(new Activity(),snapshot));Intent intent=android.content.Context.launched;
            check(intent!=null&&com.tencent.mm.vfs.z6.entered.getCount()==1,"Video opens without waiting for local VFS or downloader");
            var page=new SnsUploadUI();page.setIntent(intent);onUi(()->editor.resumed(page));
            check(com.tencent.mm.vfs.z6.entered.await(2,TimeUnit.SECONDS),"Video preparation on worker");
            SnsUploadUI.resetFails=fail;unblock();
            if(fail)waitFor(()->page.finished);else waitFor(()->page.resets==1);
            check(com.tencent.mm.plugin.sns.model.j7.localCalls>0,"j7.p local video is checked even when j7.o exists");
            check("sns_table_9".equals(com.tencent.mm.plugin.sns.model.j7.localId),"Native video paths receive database local ID");
            check(intent.getIntExtra("Ksnsupload_type",-1)==14,"Switches same editor to native sight widget");
            var paths=List.of(intent.getStringExtra("KSightPath"),intent.getStringExtra("KSightThumbPath"));
            check(paths.stream().allMatch(v->v!=null&&new java.io.File(v).exists()),"Video and thumbnail readable through success or partial reset");
            check(intent.getStringArrayListExtra("com.nice.mm.forward_file_lease").size()==2,"Both video files leased to native Activity");
            closePage(s,editor,page);waitFor(()->paths.stream().noneMatch(v->new java.io.File(v).exists()));s.errors.clear();
        }finally{reset();android.media.MediaMetadataRetriever.duration=null;}
        System.out.println("PASS video opens before local VFS wait, j7.p fallback and snsLocalId, same-page sight+thumb, partial native reset retains files until Activity destruction");
    }
    public static void main(String[] args)throws Throwable {exactFieldsAndLocalId();immediateAndRefresh();cancelAndLate();missingVfsImageFallback();missingChatLiveVideoCandidates();videoAndRefreshFailure();}
}
