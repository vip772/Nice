package com.nice.mm.runtime.plugin;

import android.app.*;
import android.os.*;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import java.lang.reflect.*;
import java.nio.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;

/** Production adapters on explicit host/Android doubles, not ART, windows or message delivery. */
public final class PluginBoundaryChecks {
    private static void check(boolean ok) { PluginCapabilitiesChecks.check(ok); }
    private static void reject(PluginCapabilitiesChecks.Work work) throws Throwable { PluginCapabilitiesChecks.reject(work); }
    private static void work(PluginOwner owner,PluginCapabilitiesChecks.Work work) throws Exception { PluginCapabilitiesChecks.work(owner,work); }
    private static PluginData data(PluginOwner owner) throws Exception {
        PluginData data=new PluginData(owner);
        Constructor<?> ctor=Class.forName("com.nice.mm.runtime.host.HostDirectory").getDeclaredConstructor(ClassLoader.class);
        ctor.setAccessible(true);
        Field field=PluginData.class.getDeclaredField("directory");field.setAccessible(true);
        field.set(data,ctor.newInstance(PluginBoundaryChecks.class.getClassLoader()));return data;
    }
    public static void main(String[] args) throws Throwable {
        Looper.getMainLooper();Path root=Files.createTempDirectory("nice-boundaries-");System.setProperty("nice.plugin.test.files",root.toString());
        PluginCapabilitiesChecks.Resources resources=new PluginCapabilitiesChecks.Resources();
        List<Throwable> errors=new CopyOnWriteArrayList<>();
        FeatureRegistry registry=new FeatureRegistry(ConfigSchema.standard(),resources,"com.tencent.mm",errors::add);
        AtomicReference<FeatureContext> context=new AtomicReference<>();
        registry.register(FeatureDefinitions.all().stream().filter(d->d.id().equals("script_plugins")).findFirst().orElseThrow(),context::set);
        registry.apply(Map.of(ScriptPluginSettings.ENABLED.id(),true,ScriptPluginSettings.RUN_ON_START.id(),false),3180L);
        PluginOwner owner=new PluginOwner(context.get(),new Application(),"boundaries",root,(id,state)->{});
        owner.start("void onLoad(){} void idle(e){} void onUnload(){}");work(owner,()->{});
        try {
            PluginFiles files=new PluginFiles(owner);
            work(owner,()->{
                reject(()->files.path(files.path("absolute.txt")));
                kh5.z db=new kh5.z();gp0.j1.STORE.f=db;
                PluginData data=data(owner);
                data.write("account","UPDATE message SET id=?",new Object[]{2L});check(db.a.calls==1);
                reject(()->data.write("wrong","DELETE FROM message",new Object[]{}));check(db.a.calls==1);
                reject(()->data.write("account","PRAGMA journal_mode=WAL",new Object[]{}));
                db.a.after=()->gp0.j1.STORE.f=new kh5.z();
                try {data.write("account","DELETE FROM message",new Object[]{});throw new AssertionError("ambiguous write accepted");}
                catch(IllegalStateException expected){check(expected.getMessage().contains("ambiguous"));}
                check(db.a.calls==2);reject(data::account);data.close();
                messages(owner,files);
                code(owner,files,root);
            });
            ui(owner,files,errors);
            System.out.println("PASS production message adapters: native text/image/file signatures, accepted/rejected results, account/database replacement, send exception and copy-cancellation cleanup, existing destination preservation; explicit host doubles, no sends");
            System.out.println("PASS production code adapter: DEX header/version/size/endian/signature/checksum, dex-backed Jar rejection/acceptance, SHA cache reuse/tamper/capacity, ELF bitness/ABI, private loader paths and foreign JNI caller rejection; loader double only, no ART/JNI execution");
            System.out.println("PASS production UI owner: four-dialog cap, failed attachment, close deduplication, dispatch/dismiss failure retention and retry, late-show suppression, queue overflow and late callbacks; deterministic main queue, no Android windows");
        } finally {
            Handler.rejectPosts=false;Handler.drainPosts();Handler.deferPosts=false;
            owner.close();long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
            while(!owner.cleanupComplete()&&System.nanoTime()<end)Thread.sleep(2);
            check(owner.cleanupComplete());registry.close();resources.pool.shutdownNow();
            try(var paths=Files.walk(root)){for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}
        }
    }
    private static void messages(PluginOwner owner,PluginFiles files) throws Throwable {
        PluginData data=data(owner);PluginMessages messages=new PluginMessages(owner,files,data);
        check(messages.text("group@chatroom","hello"));check(gp0.j1.QUEUE.calls==1);
        check(((v51.r0)gp0.j1.QUEUE.last).text.equals("hello"));
        gp0.j1.QUEUE.accepted=false;check(!messages.text("group@chatroom","rejected"));gp0.j1.QUEUE.accepted=true;
        int sent=gp0.j1.QUEUE.calls;
        gp0.j1.queueAvailable=false;reject(()->messages.text("group@chatroom","unavailable"));gp0.j1.queueAvailable=true;
        reject(()->messages.text("","invalid"));reject(()->messages.text("group@chatroom","x".repeat(32769)));check(gp0.j1.QUEUE.calls==sent);
        files.text("report.png","test-image");files.text("report.txt","test-file");
        check(messages.image("group@chatroom","report.png"));check(ph5.n0.INSTANCE.calls==1);
        ph5.n0.service=null;check(!messages.image("group@chatroom","report.png"));ph5.n0.service=ph5.n0.INSTANCE;
        reject(()->messages.image("group@chatroom","../outside"));files.text("empty","");reject(()->messages.file("group@chatroom","empty"));
        check(messages.file("group@chatroom","report.txt"));
        Path accepted=Path.of(com.tencent.mm.pluginsdk.model.app.k0.destination);check(Files.readString(accepted).equals("test-file"));
        com.tencent.mm.pluginsdk.model.app.k0.result=-1;
        check(!messages.file("group@chatroom","report.txt"));check(!Files.exists(Path.of(com.tencent.mm.pluginsdk.model.app.k0.destination)));
        com.tencent.mm.pluginsdk.model.app.k0.result=0;com.tencent.mm.pluginsdk.model.app.k0.fail=true;
        reject(()->messages.file("group@chatroom","report.txt"));check(!Files.exists(Path.of(com.tencent.mm.pluginsdk.model.app.k0.destination)));
        com.tencent.mm.pluginsdk.model.app.k0.fail=false;
        com.tencent.mm.pluginsdk.model.app.k0.override=accepted.toString();
        reject(()->messages.file("group@chatroom","report.txt"));check(Files.readString(accepted).equals("test-file"));com.tencent.mm.pluginsdk.model.app.k0.override=null;
        com.tencent.mm.pluginsdk.model.app.k0.afterAllocate=()->Thread.currentThread().interrupt();
        try {reject(()->messages.file("group@chatroom","report.txt"));} finally {Thread.interrupted();com.tencent.mm.pluginsdk.model.app.k0.afterAllocate=null;}
        check(!Files.exists(Path.of(com.tencent.mm.pluginsdk.model.app.k0.destination)));
        sent=gp0.j1.QUEUE.calls;gp0.j1.afterQueue=()->gp0.j1.STORE.f=new kh5.z();
        reject(()->messages.text("group@chatroom","stale"));gp0.j1.afterQueue=null;check(gp0.j1.QUEUE.calls==sent);data.close();
        PluginData fresh=data(owner);PluginMessages imageMessages=new PluginMessages(owner,files,fresh);int images=ph5.n0.INSTANCE.calls;
        ph5.n0.after=()->gp0.j1.STORE.f=new kh5.z();reject(()->imageMessages.image("group@chatroom","report.png"));ph5.n0.after=null;check(ph5.n0.INSTANCE.calls==images);fresh.close();
    }
    private static byte[] dex(String version) throws Exception {
        // Structurally checksummed header fixture only; it is deliberately not executable code.
        byte[] result=new byte[112];result[0]='d';result[1]='e';result[2]='x';result[3]='\n';
        System.arraycopy(version.getBytes(java.nio.charset.StandardCharsets.US_ASCII),0,result,4,3);
        ByteBuffer header=ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);header.putInt(32,result.length);header.putInt(36,112);header.putInt(40,0x12345678);
        MessageDigest sha=MessageDigest.getInstance("SHA-1");sha.update(result,32,result.length-32);System.arraycopy(sha.digest(),0,result,12,20);
        Adler32 adler=new Adler32();adler.update(result,12,result.length-12);header.putInt(8,(int)adler.getValue());return result;
    }
    private static void code(PluginOwner owner,PluginFiles files,Path root) throws Throwable {
        for(String version:List.of("035","037","038","039","040"))PluginCode.validateDex(dex(version));
        reject(()->PluginCode.validateDex(new byte[8]));reject(()->PluginCode.validateDex(dex("041")));reject(()->PluginCode.validateDex(dex("036")));
        for(int offset:new int[]{7,8,12,32,36,40}){byte[] bad=dex("035");bad[offset]^=1;reject(()->PluginCode.validateDex(bad));}
        Files.write(root.resolve("helper.dex"),dex("035"));Files.write(root.resolve("bad.dex"),new byte[120]);
        Path jar=root.resolve("helper.jar");try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(jar))){zip.putNextEntry(new ZipEntry("classes.dex"));zip.write(dex("035"));zip.closeEntry();}
        Path plain=root.resolve("plain.jar");try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(plain))){zip.putNextEntry(new ZipEntry("Helper.class"));zip.write(new byte[]{1});zip.closeEntry();}
        Path badJar=root.resolve("bad.jar");try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(badJar))){zip.putNextEntry(new ZipEntry("classes.dex"));zip.write(new byte[]{1});zip.closeEntry();}
        PluginCode code=new PluginCode(owner,files);reject(()->code.load("bad.dex",null));reject(()->code.load("plain.jar",null));reject(()->code.load("bad.jar",null));
        ClassLoader loader=code.load("helper.dex",null);check(loader==code.load("helper.dex",null));
        String cached=dalvik.system.DexClassLoader.dex;check(Path.of(cached).startsWith(files.root()));
        check(code.load("helper.jar",null)!=loader);
        byte[] elf=new byte[64];elf[0]=0x7f;elf[1]='E';elf[2]='L';elf[3]='F';elf[4]=2;elf[5]=1;elf[18]=(byte)183;
        PluginCode.validateElf(elf);byte[] wrong=elf.clone();wrong[4]=1;reject(()->PluginCode.validateElf(wrong));wrong[4]=2;wrong[18]=62;reject(()->PluginCode.validateElf(wrong));
        Path nativeDir=root.resolve("native");Files.createDirectories(nativeDir);Files.write(nativeDir.resolve("libdemo.so"),elf);
        code.load("helper.dex","native");check(dalvik.system.DexClassLoader.nativePath!=null);
        reject(()->code.initializeJni(loader,"java.lang.System","gc"));reject(()->code.initializeJni(ClassLoader.getSystemClassLoader(),"java.lang.System","gc"));
        Files.write(root.resolve("two.dex"),dex("037"));code.load("two.dex",null);
        Files.write(root.resolve("three.dex"),dex("038"));reject(()->code.load("three.dex",null));
        code.clear();Path output=Path.of(cached);output.toFile().setWritable(true);Files.write(output,new byte[]{1});reject(()->code.load("helper.dex",null));code.clear();
    }
    private static void ui(PluginOwner owner,PluginFiles files,List<Throwable> errors) throws Throwable {
        PluginUi ui=new PluginUi(owner,files);List<Dialog> dialogs=new ArrayList<>();
        for(int i=0;i<4;i++){Dialog dialog=new Dialog();ui.attach(dialog);dialogs.add(dialog);}
        reject(()->ui.attach(new Dialog()));dialogs.get(0).dismiss();Dialog replacement=new Dialog();ui.attach(replacement);
        Handler.deferPosts=true;ui.close();ui.close();check(Handler.queuedPosts()==4);check(!ui.complete());Handler.drainPosts();check(ui.complete());
        check(replacement.dismisses==1);for(int i=1;i<4;i++)check(dialogs.get(i).dismisses==1);
        PluginUi failed=new PluginUi(owner,files);Dialog bad=new Dialog();bad.failDismiss=true;failed.attach(bad);
        int before=errors.size();failed.close();Handler.drainPosts();check(!failed.complete()&&errors.size()>before);
        bad.failDismiss=false;Handler.rejectPosts=true;before=errors.size();failed.close();check(!failed.complete()&&errors.size()>before);
        Handler.rejectPosts=false;failed.close();Handler.drainPosts();check(failed.complete());
        PluginUi attachFailed=new PluginUi(owner,files);
        reject(()->attachFailed.attach(new Dialog(){@Override public void setOnDismissListener(android.content.DialogInterface.OnDismissListener listener){throw new IllegalStateException("listener fault");}}));check(attachFailed.complete());attachFailed.close();
        PluginUi late=new PluginUi(owner,files);Dialog closing=new Dialog(){@Override public void setOnDismissListener(android.content.DialogInterface.OnDismissListener listener){super.setOnDismissListener(listener);late.close();}};
        Method show=PluginUi.class.getDeclaredMethod("show",Dialog.class);show.setAccessible(true);show.invoke(late,closing);Handler.drainPosts();check(closing.shows==0&&closing.dismissed&&late.complete());
        PluginUi queued=new PluginUi(owner,files);
        for(int i=0;i<16;i++)queued.run("idle",null);reject(()->queued.run("idle",null));queued.close();check(!queued.complete());Handler.drainPosts();check(queued.complete());
        Handler.deferPosts=false;
    }
}
