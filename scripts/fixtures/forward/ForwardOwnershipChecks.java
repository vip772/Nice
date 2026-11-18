package com.nice.mm.runtime;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.view.View;
import android.widget.TextView;
import com.nice.mm.runtime.host.forward.*;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import kotlin.Unit;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.field;

/** Production editor/file and listener cleanup with faulting Android setters/dispatch/launch. */
public final class ForwardOwnershipChecks {
    static kotlin.jvm.functions.Function2<String,Throwable,Unit> logger(Session s) {
        return (message,error)->{if(error!=null)s.errors.add(error);return Unit.INSTANCE;};
    }
    static MessageForwardHooker hooker(Session s) throws Exception {
        var resolver=new SnsForwardContentResolver(s.host,logger(s));s.context.own(resolver);
        var runtime=new MessageForwardHooker(s.host,resolver,logger(s));s.context.own(()->runtime.destroy());return runtime;
    }
    static void restoredFiles(List<File> files, ForwardDisk disk) throws Exception {
        for(int i=0;i<400&&files.stream().anyMatch(File::exists);i++){disk.close();Thread.sleep(2);}
        check(files.stream().noneMatch(File::exists),"Editor payloads released after terminal/failure");
    }
    static void editor() throws Throwable {
        Method launch=MessageForwardHooker.class.getDeclaredMethod("startMomentsEditor",Activity.class,Intent.class);launch.setAccessible(true);
        for(int mode=0;mode<4;mode++)try(var s=new Session(false)) {
            s.enable();s.healthy();var runtime=hooker(s);var disk=s.host.getDisk();List<File> files=new ArrayList<>();
            for(int i=0;i<3;i++){var temporary=disk.temporary("image",1024,"",".jpg");Files.write(temporary.getFile().toPath(),new byte[]{1,2,3});files.add(temporary.getFile());temporary.keep();}
            Intent intent=new Intent().putStringArrayListExtra("sns_kemdia_path_list",new ArrayList<>(List.of(files.get(0).getPath())))
                .putStringArrayListExtra("com.nice.mm.forward.moments_files",new ArrayList<>(List.of(files.get(0).getPath(),files.get(1).getPath())))
                .putExtra("KSightThumbPath",files.get(2).getPath());
            Activity page=mode==1?new Activity(){@Override public void startActivity(Intent value){throw new IllegalStateException("Launch fixture");}}:new Activity();
            List<String> retained=new ArrayList<>();
            if(mode==3)for(int i=0;i<31;i++)retained.add(disk.handoff(files.get(0).getPath(),new Intent()));
            if(mode==2)s.registry.close();
            android.content.Context.launched=null;
            onUi(()->launch.invoke(runtime,page,intent));
            if(mode==0){
                check(android.content.Context.launched==intent,"Native editor launched");
                check(intent.getStringArrayListExtra("com.nice.mm.forward_file_lease").size()==3,"Images/live covers/video thumbs transferred once each");
                s.registry.close();Thread.sleep(20);check(files.stream().allMatch(File::exists),"Disabling feature preserves native editor files");
                var editor=new Activity();editor.setIntent(intent);disk.onActivityDestroyed(editor);restoredFiles(files,disk);
            }else{
                check(android.content.Context.launched==null,"Failed/closed/over-budget editor never launches");
                if(mode==3)check(intent.getStringArrayListExtra("com.nice.mm.forward_file_lease")==null,"Capacity refusal adds no partial handoff");
                retained.forEach(disk::cancel);disk.close();restoredFiles(files,disk);s.errors.clear();
            }
        }
        System.out.println("PASS actual editor launch: all media handed off, disable retains, Activity terminal releases, launch/closed/capacity failures roll back atomically");
    }
    static final class FaultView extends TextView {
        boolean fail;
        FaultView(android.content.Context context){super(context);}
        @Override public void setOnLongClickListener(View.OnLongClickListener value){if(fail)throw new IllegalStateException("Listener setter fixture");super.setOnLongClickListener(value);}
    }
    static void fold() throws Throwable {
        Method bind=SnsForwardMenus.class.getDeclaredMethod("bindFold",TextView.class,Object.class);bind.setAccessible(true);
        for(int mode=0;mode<4;mode++)try(var s=new Session(false)) {
            s.enable();s.healthy();var runtime=hooker(s);var resolver=new SnsForwardContentResolver(s.host,logger(s));s.context.own(resolver);
            var menus=new SnsForwardMenus(s.host,resolver,runtime);s.context.own(menus);
            var view=new FaultView(new Activity());var other=new FaultView(new Activity());AtomicInteger originalCalls=new AtomicInteger();
            View.OnLongClickListener original=v->{originalCalls.incrementAndGet();return true;};
            view.setOnLongClickListener(original);view.setLongClickable(false);other.setOnLongClickListener(original);
            onUi(()->{bind.invoke(menus,view,new Object());bind.invoke(menus,other,new Object());});
            var captured=view.mListenerInfo.mOnLongClickListener;
            if(mode==1)view.fail=true;
            if(mode==2)Handler.rejecting=true;
            View.OnLongClickListener replacement=v->false;
            if(mode==3)onUi(()->view.setOnLongClickListener(replacement));
            try{menus.close();Handler.drain();}finally{Handler.rejecting=false;}
            var model=captured.getClass().getDeclaredField("owners");model.setAccessible(true);
            check(((Map<?,?>)model.get(captured)).isEmpty(),"Native model cleared immediately even when restore fails");
            if(mode==1||mode==2){
                check(!((DeferredCleanup)menus).cleanupComplete(),"Rejected/failed restoration remains owned");
                check(captured.onLongClick(view)&&originalCalls.get()==1,"Closed binding delegates to original");
                if(mode==1)check(other.mListenerInfo.mOnLongClickListener==original,"One setter failure does not stop other restores");
                view.fail=false;menus.close();Handler.drain();s.errors.clear();
            }
            check(menus.cleanupComplete(),"Explicit retry releases cleanup ownership");
            check(view.mListenerInfo.mOnLongClickListener==(mode==3?replacement:original),"Restore only our listener");
            if(mode!=3)check(!view.isLongClickable(),"Native long-clickable state restored");
        }
        System.out.println("PASS fold listeners: main-thread restoration, immediate model release, dispatch/setter failure retains ownership, isolated retry, no overwrite of another owner");
    }
    public static void main(String[] args) throws Throwable {editor();fold();}
}
