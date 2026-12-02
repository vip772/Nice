"""Compile the production favorite-media FD helper with narrow Android/host doubles.
This exercises local/VFS paths, bounds, cancellation, unlink, and proto scalar projection;
it does not run WeChat, WCDB, Android ART, or native VFS.
"""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]

SOURCES = {
    'android/content/Context.java': r'''package android.content;
public class Context {
 private final java.io.File cache;
 public Context(java.io.File cache){this.cache=cache;}
 public Context getApplicationContext(){return this;}
 public java.io.File getCacheDir(){return cache;}
}''',
    'android/os/ParcelFileDescriptor.java': r'''package android.os;
public final class ParcelFileDescriptor implements java.io.Closeable {
 public static final int MODE_READ_ONLY=1;
 public static volatile java.io.File lastOpened;
 public static volatile int lastMode;
 public static final java.util.concurrent.atomic.AtomicInteger active=new java.util.concurrent.atomic.AtomicInteger();
 private java.io.FileInputStream input;
 private ParcelFileDescriptor(java.io.File file)throws java.io.IOException {input=new java.io.FileInputStream(file);lastOpened=file;active.incrementAndGet();}
 public static ParcelFileDescriptor open(java.io.File file,int mode)throws java.io.IOException {lastMode=mode;if(mode!=MODE_READ_ONLY)throw new AssertionError("read-only mode required");return new ParcelFileDescriptor(file);}
 public long size()throws java.io.IOException{return input.getChannel().size();}
 public byte[] readAll()throws java.io.IOException{return input.readAllBytes();}
 public void close()throws java.io.IOException {if(input!=null){java.io.FileInputStream prior=input;input=null;active.decrementAndGet();prior.close();}}
}''',
    'com/nice/mm/runtime/host/HostEnvironment.java': r'''package com.nice.mm.runtime.host;
public final class HostEnvironment {private HostEnvironment(){}public static void requireWorker(){if(Thread.currentThread().getName().equals("main"))throw new IllegalStateException("worker required");}}''',
    'com/nice/mm/core/host/HostReflection.java': r'''package com.nice.mm.core.host;
public final class HostReflection {
 private HostReflection(){}
 public static Object invoke(java.lang.reflect.Method method,Object receiver,Object... args)throws Exception {
  try{return method.invoke(receiver,args);}catch(java.lang.reflect.InvocationTargetException failure){Throwable cause=failure.getCause();if(cause instanceof Exception exception)throw exception;if(cause instanceof Error error)throw error;throw failure;}
 }
}''',
    'fixture/State.java': r'''package fixture;
public final class State {
 private State(){}
 public static String resolvedPath;
 public static boolean failVfs;
 public static final java.util.Map<String,byte[]> files=new java.util.HashMap<>();
 public static java.io.InputStream nextInput;
 public static volatile java.util.concurrent.CountDownLatch entered,release;
 public static int pathCalls, vfsOpenCalls;
 public static void reset(){resolvedPath=null;failVfs=false;files.clear();nextInput=null;entered=null;release=null;pathCalls=0;vfsOpenCalls=0;android.os.ParcelFileDescriptor.lastOpened=null;android.os.ParcelFileDescriptor.lastMode=0;}
}''',
    'pc5/rq0.java': r'''package pc5;
public final class rq0 {public String T,d,K,M;public int I;public String unrelated="default";}''',
    'tc2/s2.java': r'''package tc2;
public final class s2 {public static pc5.rq0 last;private s2(){}public static String y(pc5.rq0 data){fixture.State.pathCalls++;last=data;return fixture.State.resolvedPath;}}''',
    'com/tencent/mm/vfs/z6.java': r'''package com.tencent.mm.vfs;
public final class z6 {
 private z6(){}
 public static boolean j(String path){return fixture.State.files.containsKey(path);}
 public static java.io.InputStream E(String path)throws java.io.IOException {
  fixture.State.vfsOpenCalls++;if(fixture.State.failVfs)throw new java.io.IOException("fixture VFS failure");
  if(fixture.State.entered!=null){fixture.State.entered.countDown();try{fixture.State.release.await();}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new java.io.IOException(interrupted);}}
  if(fixture.State.nextInput!=null){java.io.InputStream value=fixture.State.nextInput;fixture.State.nextInput=null;return value;}
  byte[] bytes=fixture.State.files.get(path);return bytes==null?null:new java.io.ByteArrayInputStream(bytes);
 }
}''',
    'FavoriteMediaChecks.java': r'''package com.nice.mm.runtime.host;
import android.content.Context;
import android.os.ParcelFileDescriptor;
import com.nice.mm.runtime.host.HostGroupLeaveFavoriteMedia;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

public final class FavoriteMediaChecks {
 private static int checks;
 private static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
 private static boolean empty(java.io.File directory){java.io.File[] entries=directory.listFiles();return entries==null||entries.length==0;}
 private static HostGroupLeaveFavoriteMedia.MediaData data(){return new HostGroupLeaveFavoriteMedia.MediaData("media-id",42,"display-name","jpg","wxid-source");}
 private static void expectIo(Runnable action,String label){boolean failed=false;try{action.run();}catch(RuntimeException expected){failed=true;}check(failed,label);}
 public static void main(String[] args)throws Exception {
  Thread.currentThread().setName("media-worker");
  java.io.File root=new java.io.File(args[0]);if(!root.mkdirs()&&!root.isDirectory())throw new IOException("test root");
  java.io.File cache=new java.io.File(root,"cache");if(!cache.mkdirs()&&!cache.isDirectory())throw new IOException("test cache");
  Context context=new Context(cache);
  HostGroupLeaveFavoriteMedia helper=new HostGroupLeaveFavoriteMedia(context,FavoriteMediaChecks.class.getClassLoader());
  java.io.File spoolDir=new java.io.File(cache,"group_leave_favorite_media");

  fixture.State.reset();
  check(helper.open(data(),1,()->true)==null&&fixture.State.pathCalls==0,"reject non-image/video type before native path");
  check(helper.open(data(),2,()->false)==null&&fixture.State.pathCalls==0,"reject stale generation before native path");
  boolean invalid=false;try{helper.open(new HostGroupLeaveFavoriteMedia.MediaData("x".repeat(4097),1,null,null,null),2,()->true);}catch(IOException expected){invalid=true;}
  check(invalid&&fixture.State.pathCalls==0,"reject overlong scalar before native path");

  java.io.File direct=new java.io.File(root,"direct.bin");Files.writeString(direct.toPath(),"full-media",StandardCharsets.UTF_8);
  fixture.State.resolvedPath=direct.getAbsolutePath();
  try(ParcelFileDescriptor descriptor=helper.open(data(),4,()->true)){
   check(descriptor!=null,"open local media");check(ParcelFileDescriptor.lastMode==ParcelFileDescriptor.MODE_READ_ONLY,"local FD is read-only");
   check(new String(descriptor.readAll(),StandardCharsets.UTF_8).equals("full-media"),"local media bytes pass through unchanged");
  }
  check(fixture.State.pathCalls==1&&tc2.s2.last!=null,"call canonical favorite path helper with constructed rq0");
  check(tc2.s2.last!=null&&tc2.s2.last.T.equals("media-id")&&tc2.s2.last.I==42&&tc2.s2.last.d.equals("display-name")
    &&tc2.s2.last.K.equals("jpg")&&tc2.s2.last.M.equals("wxid-source")&&tc2.s2.last.unrelated.equals("default"),"only five scalar fields copied into fresh native view");
  check(ParcelFileDescriptor.active.get()==0,"caller closes local descriptor");

  java.io.File sparse=new java.io.File(root,"max-local.bin");
  try(RandomAccessFile file=new RandomAccessFile(sparse,"rw")){file.setLength(HostGroupLeaveFavoriteMedia.MAX_MEDIA_BYTES);}
  fixture.State.resolvedPath=sparse.getAbsolutePath();
  try(ParcelFileDescriptor descriptor=helper.open(data(),2,()->true)){
   check(descriptor!=null&&descriptor.size()==HostGroupLeaveFavoriteMedia.MAX_MEDIA_BYTES,"accept local media at exact 256 MiB bound");
  }
  try(RandomAccessFile file=new RandomAccessFile(sparse,"rw")){file.setLength(HostGroupLeaveFavoriteMedia.MAX_MEDIA_BYTES+1);}
  check(helper.open(data(),2,()->true)==null,"reject local media above 256 MiB");

  fixture.State.reset();fixture.State.resolvedPath="vfs://favorite/local";fixture.State.files.put(fixture.State.resolvedPath,"vfs-media".getBytes(StandardCharsets.UTF_8));
  try(ParcelFileDescriptor descriptor=helper.open(data(),2,()->true)){
   check(descriptor!=null,"open existing VFS media");check(!ParcelFileDescriptor.lastOpened.exists(),"unlink temp pathname after opening descriptor");
   check(new String(descriptor.readAll(),StandardCharsets.UTF_8).equals("vfs-media"),"unlinked VFS FD remains readable");
  }
  check(fixture.State.vfsOpenCalls==1&&empty(spoolDir),"VFS copy cleans temporary file after caller closes FD");

  fixture.State.reset();fixture.State.resolvedPath="vfs://favorite/cancel";fixture.State.files.put(fixture.State.resolvedPath,new byte[]{1});
  AtomicInteger currentCalls=new AtomicInteger();
  check(helper.open(data(),4,()->currentCalls.incrementAndGet()<5)==null,"cancellation checked during VFS copy");
  check(empty(spoolDir)&&ParcelFileDescriptor.active.get()==0,"canceled copy removes temp and returns no FD");

  fixture.State.reset();fixture.State.resolvedPath="vfs://favorite/error";fixture.State.files.put(fixture.State.resolvedPath,new byte[]{1});fixture.State.failVfs=true;
  boolean vfsFailure=false;try{helper.open(data(),2,()->true);}catch(IOException expected){vfsFailure=true;}
  check(vfsFailure&&empty(spoolDir),"VFS failure removes its temporary file");

  fixture.State.reset();fixture.State.resolvedPath="vfs://favorite/unlink-debt";fixture.State.files.put(fixture.State.resolvedPath,"debt-media".getBytes(StandardCharsets.UTF_8));
  AtomicInteger deleteFailures=new AtomicInteger(4);
  HostGroupLeaveFavoriteMedia debtHelper=new HostGroupLeaveFavoriteMedia(context,FavoriteMediaChecks.class.getClassLoader(),file->{
   if(file.getName().startsWith("favorite-")&&deleteFailures.getAndUpdate(value->Math.max(0,value-1))>0)return false;
   return file.delete();
  });
  boolean unlinkFailure=false;try{debtHelper.open(data(),2,()->true);}catch(IOException expected){unlinkFailure=true;}
  check(unlinkFailure&&spoolDir.listFiles()!=null&&spoolDir.listFiles().length==1,"failed unlink is retained as one cleanup debt");
  int vfsReads=fixture.State.vfsOpenCalls;
  check(debtHelper.open(data(),2,()->true)==null&&spoolDir.listFiles().length==1&&fixture.State.vfsOpenCalls==vfsReads,
    "unresolved cleanup debt rejects a new copy without accumulating another temp");
  debtHelper.close();check(!debtHelper.cleanupComplete()&&spoolDir.listFiles().length==1,"failed close preserves debt for retry");
  debtHelper.close();check(debtHelper.cleanupComplete()&&empty(spoolDir),"repeated close retries unlink and releases debt");
  check(debtHelper.open(data(),2,()->true)==null,"closed helper cannot reopen media");
  check(ParcelFileDescriptor.active.get()==0,"failed-unlink descriptor is closed");

  fixture.State.reset();fixture.State.resolvedPath="vfs://favorite/close-race";fixture.State.files.put(fixture.State.resolvedPath,new byte[]{4});
  fixture.State.entered=new java.util.concurrent.CountDownLatch(1);fixture.State.release=new java.util.concurrent.CountDownLatch(1);
  HostGroupLeaveFavoriteMedia closingHelper=new HostGroupLeaveFavoriteMedia(context,FavoriteMediaChecks.class.getClassLoader());
  java.util.concurrent.atomic.AtomicReference<ParcelFileDescriptor> lateDescriptor=new java.util.concurrent.atomic.AtomicReference<>();
  java.util.concurrent.atomic.AtomicReference<Throwable> workerFailure=new java.util.concurrent.atomic.AtomicReference<>();
  Thread worker=new Thread(()->{try{lateDescriptor.set(closingHelper.open(data(),2,()->true));}catch(Throwable failure){workerFailure.set(failure);}},"media-worker");
  worker.start();check(fixture.State.entered.await(5,java.util.concurrent.TimeUnit.SECONDS),"VFS open reached in-flight gate");
  java.io.File[] during=spoolDir.listFiles();check(during!=null&&during.length==1&&during[0].exists(),"in-flight temporary path is registered before VFS open returns");
  closingHelper.close();check(during[0].exists()&&!closingHelper.cleanupComplete(),"close retains in-flight path until worker actual exit");
  fixture.State.release.countDown();worker.join(5000);
  check(!worker.isAlive()&&workerFailure.get()==null&&lateDescriptor.get()==null,"late worker observes close and returns no FD");
  check(empty(spoolDir)&&closingHelper.cleanupComplete(),"actual worker exit removes path and completes deferred cleanup");

  Method checked=HostGroupLeaveFavoriteMedia.class.getDeclaredMethod("checkedTotal",long.class,int.class);checked.setAccessible(true);
  long maximum=HostGroupLeaveFavoriteMedia.MAX_MEDIA_BYTES;
  check((long)checked.invoke(null,maximum-8192,8192)==maximum,"streaming copy accepts exact byte cap");
  boolean over=false;try{checked.invoke(null,maximum-8191,8192);}catch(InvocationTargetException expected){over=expected.getCause() instanceof IOException;}
  check(over,"streaming copy rejects first byte beyond cap");
  Field buffer=HostGroupLeaveFavoriteMedia.class.getDeclaredField("COPY_BUFFER_BYTES");buffer.setAccessible(true);
  check(buffer.getInt(null)==8192,"streaming buffer is 8 KiB");

  Thread.currentThread().setName("main");boolean workerGate=false;try{helper.open(data(),2,()->true);}catch(IllegalStateException expected){workerGate=true;}
  Thread.currentThread().setName("media-worker");check(workerGate,"must use existing worker, never main");
  check(ParcelFileDescriptor.active.get()==0,"all fixture descriptors closed");
  System.out.println("PASS favorite media FD: "+checks+" assertions; canonical s2.y scalar view, direct/VFS read-only FD, unlink, 256 MiB cap, 8 KiB cancellable copy, failure cleanup, existing worker only; host doubles only");
 }
}''',
}


def run(output: Path) -> None:
    output.mkdir(parents=True, exist_ok=True)
    source_root = output / 'src'
    for relative, content in SOURCES.items():
        target = source_root / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content)
    classes = output / 'classes'
    production = [
        ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/HostGroupLeaveFavoriteMedia.java',
        ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle/DeferredCleanup.java',
    ]
    subprocess.run([
        'javac', '--release', '17', '-Xlint:all', '-Werror', '-encoding', 'UTF-8', '-d', str(classes),
        *map(str, production), *map(str, source_root.rglob('*.java')),
    ], check=True)
    fixture_root = output / 'run'
    fixture_root.mkdir()
    result = subprocess.run(
        ['java', '-cp', str(classes), 'com.nice.mm.runtime.host.FavoriteMediaChecks', str(fixture_root)],
        capture_output=True, text=True, timeout=60,
    )
    print(result.stdout + result.stderr, end='')
    if result.returncode:
        raise SystemExit(result.returncode)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='nice-favorite-media-check-') as temporary:
        run(Path(temporary))
