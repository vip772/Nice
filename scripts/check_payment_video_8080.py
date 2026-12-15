"""Execute the 3220 native task adapter with explicit Android/host task doubles."""
import ast
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
base = ROOT / 'scripts/check_payment_video_runtime.py'
nodes = []
for node in ast.parse(base.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
ns = {'__file__': str(base)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(base), 'exec'), ns)
fixtures = {k: v for k, v in ns['fixtures'].items() if k.startswith(('android/', 'com/nice/'))}
fixtures.update({
    'kotlin/jvm/internal/j.java': 'package kotlin.jvm.internal;public class j{}',
    'w41/l7.java': 'package w41;public class l7{}',
    'fj0/x2.java': 'package fj0;public class x2{}',
    'fj0/o3.java': 'package fj0;public class o3{}',
    'com/tencent/mm/sdk/coroutines/LifecycleScope.java': 'package com.tencent.mm.sdk.coroutines;public class LifecycleScope{}',
    'zp0/b.java': 'package zp0;public class b{public com.tencent.mm.sdk.coroutines.LifecycleScope e=new com.tencent.mm.sdk.coroutines.LifecycleScope();}',
    'zp0/f.java': 'package zp0;public class f{public b h=new b();}',
    'zp0/j1.java': 'package zp0;public class j1{public static f value=new f();public static f b(){return value;}}',
    'gj0/a2.java': 'package gj0;public interface a2{}',
    'gj0/i1.java': 'package gj0;public interface i1{void D6(hr3.i0 event);}',
    'fi5/n0.java': 'package fi5;public class n0{public static Object receiver=new fj0.e3();public static Runnable onService;public static Object c(Class<?> key){if(onService!=null)onService.run();return receiver;}}',
    'n71/a2.java': 'package n71;public class a2{public static String a(String talker){return "fixture"+(++count);}public static int count;}',
    'fj0/a3.java': '''package fj0;public class a3{public final String g,a,b;public final boolean c;public final int d;
 public final x2 e;public final w41.l7 f;public a3(String name,String path,String thumb,boolean raw,int seconds,x2 cross,w41.l7 forward,int mask,kotlin.jvm.internal.j marker){
 if(mask!=0x60||cross!=null||forward!=null||marker!=null)throw new AssertionError("defaults");g="NS"+name;a=path;b=thumb;c=raw;d=seconds;e=new x2();f=null;}}''',
    'fj0/n3.java': 'package fj0;public class n3{public final String a;public final a3 b;public n3(String talker,a3 element,boolean resend,o3 extra){if(resend||extra!=null)throw new AssertionError();a=talker;b=element;}}',
    'hr3/f0.java': 'package hr3;public interface f0{void A();}',
    'hr3/k0.java': 'package hr3;public enum k0{e,n,o,other}',
    'hr3/i0.java': 'package hr3;public class i0{public k0 a;public f0 b;public com.tencent.mm.plugin.msg.MsgIdTalker g;public int ret;public i0(k0 state,f0 task,int code,com.tencent.mm.plugin.msg.MsgIdTalker id){a=state;b=task;ret=code;g=id;}public int a(){return ret;}}',
    'com/tencent/mm/plugin/msg/MsgIdTalker.java': 'package com.tencent.mm.plugin.msg;public class MsgIdTalker{public long d;private String talker;public MsgIdTalker(long id,String t){d=id;talker=t;}public String a(){return talker;}}',
    'com/tencent/mm/storage/f9.java': 'package com.tencent.mm.storage;public class f9{public String name;public f9(String n){name=n;}public String z0(){return name;}}',
    'yx0/k0.java': 'package yx0;public class k0{public static j0 A1=new j0();}',
    'yx0/j0.java': 'package yx0;public class j0{public static final java.util.Map<Long,com.tencent.mm.storage.f9> rows=new java.util.concurrent.ConcurrentHashMap<>();public static volatile Runnable onLookup;public com.tencent.mm.storage.f9 k(String talker,long id){if(onLookup!=null)onLookup.run();return rows.get(id);}}',
    'mj0/x0.java': 'package mj0;public class x0 implements hr3.f0{public final fj0.n3 params;public volatile boolean cancelled;public x0(fj0.n3 p){params=p;}public void A(){cancelled=true;}}',
    'fj0/e3.java': '''package fj0;public class e3 implements gj0.a2{public static final java.util.Set<gj0.i1> listeners=new java.util.concurrent.CopyOnWriteArraySet<>();
 public static volatile boolean failAdd,failRemove;public static volatile Runnable onAdd,onRemove;public hr3.f0 Oj(n3 p){return new mj0.x0(p);}public void Mj(gj0.i1 l){listeners.add(l);if(onAdd!=null)onAdd.run();if(failAdd)throw new IllegalStateException("add");}
 public void Rj(gj0.i1 l){if(onRemove!=null)onRemove.run();if(failRemove)throw new IllegalStateException("remove");if(!listeners.remove(l))throw new AssertionError("duplicate removal");}public static void event(hr3.i0 e){for(var l:listeners)l.D6(e);}}''',
    'hr3/b0.java': '''package hr3;public class b0{public static final b0 a=new b0();public static final java.util.List<mj0.x0> tasks=new java.util.concurrent.CopyOnWriteArrayList<>();
 public static boolean fail;public static volatile Runnable onDispatch;public Object d(f0 task){tasks.add((mj0.x0)task);if(onDispatch!=null)onDispatch.run();if(fail)throw new IllegalStateException("dispatch");return new Object();}}''',
    'Video8080Checks.java': '''import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.runtime.host.payment.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;
public class Video8080Checks{static int assertions;static void check(boolean b){assertions++;if(!b)throw new AssertionError("check "+assertions+" "+Thread.currentThread().getStackTrace()[2]);}
 static void waitFor(java.util.function.BooleanSupplier b)throws Exception{long end=System.nanoTime()+3_000_000_000L;while(!b.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(2);check(b.getAsBoolean());}
 static PaymentVideoSender sender(FeatureContext c)throws Exception{return new PaymentVideoSender(c,new android.content.Context(),3220,Video8080Checks.class.getClassLoader());}
 static class Call{List<Boolean> values=new CopyOnWriteArrayList<>();AtomicReference<Boolean> result=new AtomicReference<>();AtomicReference<Throwable> failure=new AtomicReference<>();Thread thread;}
 static Call start(PaymentVideoSender s,java.io.File file,java.util.function.BooleanSupplier guard){var c=new Call();c.thread=new Thread(()->{try{c.result.set(s.send("talker",file.getPath(),guard,c.values::add));}catch(Throwable e){c.failure.set(e);}});c.thread.setDaemon(true);c.thread.start();return c;}
 static void join(Call c)throws Exception{c.thread.join(3000);check(!c.thread.isAlive());check(c.values.size()==1);}
 static mj0.x0 task()throws Exception{waitFor(()->!hr3.b0.tasks.isEmpty());return hr3.b0.tasks.get(hr3.b0.tasks.size()-1);}
 static void event(mj0.x0 t,hr3.k0 state,int code,long id,String target,boolean row){if(row)yx0.j0.rows.put(id,new com.tencent.mm.storage.f9(t.params.b.g));fj0.e3.event(new hr3.i0(state,t,code,new com.tencent.mm.plugin.msg.MsgIdTalker(id,target)));}
 static void reset(){hr3.b0.tasks.clear();hr3.b0.fail=false;hr3.b0.onDispatch=null;fj0.e3.listeners.clear();fj0.e3.failAdd=false;fj0.e3.failRemove=false;fj0.e3.onAdd=null;fj0.e3.onRemove=null;yx0.j0.rows.clear();yx0.j0.onLookup=null;fi5.n0.receiver=new fj0.e3();fi5.n0.onService=null;zp0.j1.value=new zp0.f();}
 static Object field(Object target,String name)throws Exception{
  var f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);
 }
 static long charged()throws Exception{
  var f=PaymentVideoSender.class.getDeclaredField("BUDGET");f.setAccessible(true);
  return ((com.nice.mm.core.lifecycle.ResourceBudget)f.get(null)).used();
 }
 static class Gate implements Runnable {
  final CountDownLatch entered=new CountDownLatch(1),leave=new CountDownLatch(1);
  public void run(){entered.countDown();try{if(!leave.await(3,TimeUnit.SECONDS))throw new AssertionError("gate timeout");}
   catch(InterruptedException e){throw new AssertionError(e);}}
  void await()throws Exception{check(entered.await(3,TimeUnit.SECONDS));}
 }
 static void verifiedAfterRemoval(java.io.File file)throws Exception{
  reset();var owner=new FeatureContext();var sender=sender(owner);var lookup=new Gate();var remove=new Gate();
  yx0.j0.onLookup=lookup;fj0.e3.onRemove=remove;
  var call=start(sender,file,()->true);var first=task();event(first,hr3.k0.e,0,101,"talker",true);
  lookup.await();remove.await();
  var adapter=field(sender,"nativeVideo");var records=(Set<?>)field(adapter,"records");
  // Pause TaskOwner's exit tail, but allow its work to release the record first.
  synchronized(field(adapter,"cleanupOwner")){
   remove.leave.countDown();waitFor(()->{synchronized(adapter){return records.isEmpty();}});
   check(charged()==0&&fj0.e3.listeners.isEmpty()&&!sender.cleanupComplete());
   lookup.leave.countDown();join(call);check(call.values.equals(List.of(true))&&call.failure.get()==null);
   synchronized(adapter){if(!records.isEmpty())throw new AssertionError("send finally revived a released video record");}
  }
  waitFor(sender::cleanupComplete);check(owner.errors.isEmpty());owner.close();
 }
 static void pendingDuringRemoval(java.io.File file)throws Exception{
  reset();var owner=new FeatureContext();var sender=sender(owner);var remove=new Gate();fj0.e3.onRemove=remove;
  check(sender.send("talker",file.getPath()));var first=task();check(sender.send("talker",file.getPath()));var second=task();
  event(first,hr3.k0.e,0,102,"talker",true);remove.await();
  event(second,hr3.k0.n,1,0,"talker",false);check(charged()==2&&!sender.cleanupComplete());
  remove.leave.countDown();waitFor(sender::cleanupComplete);
  check(charged()==0&&fj0.e3.listeners.isEmpty()&&owner.errors.isEmpty());
  check(!new java.io.File(first.params.b.b).exists()&&!new java.io.File(second.params.b.b).exists());owner.close();
 }
 static void closeDuringSetup(java.io.File file,boolean dispatch)throws Exception{
  reset();var owner=new FeatureContext();var sender=sender(owner);var gate=new Gate();
  if(dispatch)hr3.b0.onDispatch=gate;else fj0.e3.onAdd=gate;
  var call=start(sender,file,()->true);gate.await();
  if(dispatch)event(task(),hr3.k0.n,1,0,"talker",false);
  owner.close();check(!sender.cleanupComplete()&&charged()==1&&fj0.e3.listeners.size()==1);
  gate.leave.countDown();join(call);waitFor(sender::cleanupComplete);
  check(Objects.equals(call.result.get(),dispatch)&&call.values.equals(List.of(false))&&call.failure.get()==null);
  check(hr3.b0.tasks.size()==(dispatch?1:0)&&charged()==0&&fj0.e3.listeners.isEmpty()&&owner.errors.isEmpty());
 }
 static void closeDuringEvent(java.io.File file)throws Exception{
  reset();var owner=new FeatureContext();var sender=sender(owner);var gate=new Gate();
  var eventThread=new AtomicReference<Thread>();
  var call=start(sender,file,()->{if(Thread.currentThread()==eventThread.get())gate.run();return true;});
  var first=task();var callback=new Thread(()->event(first,hr3.k0.e,0,104,"talker",true));
  eventThread.set(callback);callback.start();gate.await();owner.close();join(call);
  // A second sender is a FIFO barrier on the same cleanup worker, not a timing guess.
  var otherOwner=new FeatureContext();var other=sender(otherOwner);check(other.send("talker",file.getPath()));
  event(task(),hr3.k0.n,1,0,"talker",false);waitFor(other::cleanupComplete);otherOwner.close();
  try{
   if(sender.cleanupComplete()||charged()!=1||!new java.io.File(first.params.b.b).isFile())
    throw new AssertionError("closed while its terminal callback still held the record");
  }finally{gate.leave.countDown();}
  callback.join(3000);check(!callback.isAlive());waitFor(sender::cleanupComplete);
  check(charged()==0&&fj0.e3.listeners.isEmpty()&&owner.errors.isEmpty()&&call.values.equals(List.of(false)));
 }
 static void capacity(java.io.File file)throws Exception{
  reset();var owner=new FeatureContext();var sender=sender(owner);
  for(int i=0;i<16;i++)check(sender.send("talker",file.getPath()));
  owner.close();check(!sender.cleanupComplete()&&charged()==16);
  var nextOwner=new FeatureContext();var next=sender(nextOwner);var call=start(next,file,()->true);join(call);
  check(call.failure.get() instanceof RejectedExecutionException&&call.values.equals(List.of(false)));
  check(charged()==16&&hr3.b0.tasks.size()==16&&fj0.e3.listeners.size()==16);
  for(var old:hr3.b0.tasks){check(old.cancelled);event(old,hr3.k0.n,1,0,"talker",false);}
  waitFor(sender::cleanupComplete);check(charged()==0&&owner.errors.isEmpty()&&fj0.e3.listeners.isEmpty());
  check(next.send("talker",file.getPath()));event(task(),hr3.k0.e,0,103,"talker",true);waitFor(next::cleanupComplete);
  check(nextOwner.errors.isEmpty()&&charged()==0);nextOwner.close();
 }
 public static void main(String[] args)throws Exception{var file=java.io.File.createTempFile("video8080", ".mp4");java.nio.file.Files.write(file.toPath(),new byte[]{1});try{
 verifiedAfterRemoval(file);pendingDuringRemoval(file);capacity(file);
 closeDuringSetup(file,false);closeDuringSetup(file,true);closeDuringEvent(file);
 for(int cycle=0;cycle<20;cycle++){reset();var owner=new FeatureContext();var s=sender(owner);var c=start(s,file,()->true);var t=task();check(c.values.isEmpty());check(!s.cleanupComplete());
 check(t.params.a.equals("talker")&&t.params.b.a.equals(file.getAbsolutePath())&&t.params.b.d==1&&!t.params.b.c);check(new java.io.File(t.params.b.b).isFile());
 event(new mj0.x0(t.params),hr3.k0.e,0,70,"talker",true);check(c.values.isEmpty());event(t,hr3.k0.other,0,70,"talker",true);check(c.values.isEmpty());
 event(t,hr3.k0.e,0,71,"talker",true);join(c);check(c.failure.get()==null&&Boolean.TRUE.equals(c.result.get())&&c.values.equals(List.of(true)));waitFor(s::cleanupComplete);check(fj0.e3.listeners.isEmpty());check(!new java.io.File(t.params.b.b).exists());owner.close();}
  for(int kind=0;kind<5;kind++){reset();var owner=new FeatureContext();var s=sender(owner);var c=start(s,file,()->true);var t=task();if(kind==4)yx0.j0.rows.put(72L,new com.tencent.mm.storage.f9("foreign-file"));event(t,hr3.k0.e,kind==0?1:0,kind==1?0:72,kind==2?"other":"talker",kind<3);join(c);check(c.values.equals(List.of(false)));waitFor(s::cleanupComplete);owner.close();}
 reset();var owner=new FeatureContext();var s=sender(owner);var guard=new AtomicBoolean(true);var c=start(s,file,guard::get);var t=task();guard.set(false);event(t,hr3.k0.e,0,73,"talker",true);join(c);check(c.values.equals(List.of(false))&&t.cancelled);waitFor(s::cleanupComplete);owner.close();
 reset();owner=new FeatureContext();s=sender(owner);c=start(s,file,()->true);t=task();owner.close();join(c);check(c.values.equals(List.of(false))&&t.cancelled);check(!s.cleanupComplete());event(t,hr3.k0.o,0,0,"talker",false);check(!s.cleanupComplete());event(t,hr3.k0.n,1,0,"talker",false);waitFor(s::cleanupComplete);
 reset();owner=new FeatureContext();s=sender(owner);c=start(s,file,()->false);join(c);check(Boolean.FALSE.equals(c.result.get())&&hr3.b0.tasks.isEmpty());owner.close();
 reset();owner=new FeatureContext();s=sender(owner);zp0.j1.value.h.e=null;c=start(s,file,()->true);join(c);check(Boolean.FALSE.equals(c.result.get())&&hr3.b0.tasks.isEmpty());owner.close();
  reset();owner=new FeatureContext();s=sender(owner);fj0.e3.failAdd=true;c=start(s,file,()->true);join(c);check(c.failure.get() instanceof IllegalStateException&&hr3.b0.tasks.isEmpty());waitFor(s::cleanupComplete);check(fj0.e3.listeners.isEmpty());owner.close();
  reset();owner=new FeatureContext();s=sender(owner);hr3.b0.fail=true;c=start(s,file,()->true);t=task();join(c);check(c.failure.get() instanceof IllegalStateException&&c.values.equals(List.of(false))&&t.cancelled);check(!s.cleanupComplete());event(t,hr3.k0.n,1,0,"talker",false);waitFor(s::cleanupComplete);owner.close();
 reset();owner=new FeatureContext();s=sender(owner);c=start(s,file,()->true);t=task();fj0.e3.failRemove=true;event(t,hr3.k0.e,0,74,"talker",true);join(c);var failed=owner;waitFor(()->!failed.errors.isEmpty());check(!s.cleanupComplete()&&charged()==1&&!fj0.e3.listeners.isEmpty()&&new java.io.File(t.params.b.b).isFile());fj0.e3.failRemove=false;s.close();waitFor(s::cleanupComplete);check(fj0.e3.listeners.isEmpty()&&charged()==0&&!new java.io.File(t.params.b.b).exists());
 reset();owner=new FeatureContext();s=sender(owner);check(s.send("talker",file.getPath()));t=task();check(!s.cleanupComplete());event(t,hr3.k0.e,0,75,"talker",true);waitFor(s::cleanupComplete);owner.close();
 System.out.println("PASS 3220 native video task: "+assertions+" assertions, 20 cycles, native args/defaults, task/recipient/id/filename identity, prepare vs queue, guard/close/late/cancel, registration failure, cleanup debt, exit handoff and 16/17 across generations; explicit doubles");
 }finally{file.delete();}}}
''',
})
with tempfile.TemporaryDirectory(prefix='nice-video8080-') as temporary:
    work = Path(temporary)
    sources = []
    for name, text in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    sources += list((ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle').glob('*.java'))
    sources += [ROOT / path for path in (
        'core/src/main/java/com/nice/mm/core/host/HostReflection.java',
        'core/src/main/java/com/nice/mm/core/host/versions/HostVersions.java',
        'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentVideoSender.java',
        'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentVideo8080.java')]
    subprocess.run(['javac', '--release', '17', '-d', str(work), *map(str, sources)], cwd=work, check=True)
    subprocess.run(['java', '-cp', str(work), 'Video8080Checks'], check=True, timeout=40)
