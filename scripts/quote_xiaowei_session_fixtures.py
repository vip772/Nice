"""Reduced 3220 descriptors and explicit queues; all native behavior here is synthetic.

These doubles exercise the production owner rather than implement another session state machine.
The evidence for native ordering lives outside the fixture; passing this cannot prove ART/JNI tails.
"""


def fixtures():
    result = {
        'android/app/Application.java': r'''package android.app;
public class Application {public ClassLoader getClassLoader(){return getClass().getClassLoader();}}''',
        'android/content/Context.java': 'package android.content;public class Context {}',
        'android/content/ContextWrapper.java': '''package android.content;public class ContextWrapper extends Context {
private final Context base;public ContextWrapper(Context base){this.base=base;}public Context getBaseContext(){return base;}}''',
        'android/app/Activity.java': '''package android.app;public class Activity extends android.content.ContextWrapper {
public Activity(){super(null);}public boolean finished;public boolean isFinishing(){return finished;}public boolean isDestroyed(){return false;}}''',
        'android/view/View.java': '''package android.view;public class View {private final android.content.Context c;
public View(android.content.Context c){this.c=c;}public android.content.Context getContext(){return c;}}''',
        'fi5/m.java': 'package fi5; public interface m {}',
        'fi5/n0.java': '''package fi5;public final class n0 {public static final uy.e3 ui=new uy.e3();
public static m c(Class<?> type){if(type!=uy.l8.class)throw new AssertionError();return ui;}}''',
        'eb6/a.java': 'package eb6;public interface a {}',
        'uy/l8.java': 'package uy;public interface l8 extends fi5.m {}',
        'uy/e3.java': '''package uy;import com.tencent.wechat.aff.chatbot.*;
public final class e3 implements l8 {public boolean busy;public int launches;public android.content.Context host;
public boolean Kj(){return busy;}
public e2 bk(android.content.Context activity,b2 config,eb6.a dismiss,eb6.a present){
 if(!android.os.Looper.onMain || !(activity instanceof android.app.Activity))throw new AssertionError();
 launches++;host=activity;Host.key=Host.text(Host.parse(config.value),2)+"_42";Host.action(0,1);return new e2();}}''',
        'com/tencent/wechat/aff/chatbot/e2.java': 'package com.tencent.wechat.aff.chatbot;public final class e2 {}',
        'com/tencent/wechat/aff/chatbot/b2.java': '''package com.tencent.wechat.aff.chatbot;public final class b2 {
 public byte[] value;public d2 s;public final boolean[] v=new boolean[16];
 public byte[] toByteArray(){if(!v[13]||s==null)throw new AssertionError("missing launch context");return value;}
 public b2 d(byte[] raw){value=raw;return this;}}''',
        'com/tencent/wechat/aff/chatbot/d2.java': 'package com.tencent.wechat.aff.chatbot;public final class d2 {}',
        'h00/e.java': 'package h00;public final class e {public p a(){return new p();}}',
        'h00/p.java': '''package h00;import com.tencent.wechat.aff.chatbot.d2;public final class p {
public static final e D=new e();public d2 c(){return new d2();}}''',
        'com/tencent/wechat/aff/chatbot/ZIDL_YYLZF5l5tK.java': r'''package com.tencent.wechat.aff.chatbot;
import java.io.ByteArrayOutputStream;import java.util.Arrays;
public final class ZIDL_YYLZF5l5tK {
 public static String mode; public static int claims,submits,adoptions;public static Runnable afterClaim;
 static byte[] receipt(boolean pending,String id,int revision,int error){
  ByteArrayOutputStream bytes=new ByteArrayOutputStream();
  if(pending){bytes.write(8);bytes.write(1);}
  bytes.write(pending?42:10);bytes.write(id.length());bytes.writeBytes(Host.bytes(id));
  bytes.write(16);bytes.write(revision);if(!pending){bytes.write(32);bytes.write(error);}return bytes.toByteArray();}
 static void validate(long handle,byte[] key){if(handle!=777||!Arrays.equals(key,Host.bytes(Host.key))||android.os.Looper.onMain)throw new AssertionError();}
 public byte[] ZIDL_IB(long handle,byte[] key){validate(handle,key);claims++;afterClaim.run();
  if(mode.equals("truncated"))return new byte[]{42,5,1};
  return receipt(true,mode.equals("foreign")?"other":l2.sid,mode.equals("stale")?2:1,0);}
 public void ZIDL_LB(long handle,byte[] key,byte[] sid){validate(handle,key);
  if(!Arrays.equals(sid,Host.bytes(l2.sid)))throw new AssertionError();adoptions++;}
 public byte[] ZIDL_KB(long handle,byte[] key,long rev,byte[] extra){validate(handle,key);
  if(rev!=1||extra.length!=0||adoptions!=1)throw new AssertionError();submits++;
  return receipt(false,"",1,mode.equals("refused")?26:0);}}''',
        'android/os/Looper.java': r'''package android.os;
public final class Looper {private static final Looper MAIN=new Looper();public static boolean onMain;
public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return onMain?MAIN:null;}}''',
        'android/os/Handler.java': r'''package android.os;
public final class Handler {
private record Task(Runnable action,long delay){}
private static final java.util.ArrayList<Task> QUEUE=new java.util.ArrayList<>();
public static boolean reject,throwPost;public static int highWater;public Handler(Looper ignored){}
public boolean postDelayed(Runnable action,long delay){if(throwPost)throw new IllegalStateException("post failed");
if(reject)return false;QUEUE.add(new Task(action,delay));highWater=Math.max(highWater,QUEUE.size());return true;}
public void removeCallbacks(Runnable action){QUEUE.removeIf(t->t.action()==action);}
public static int pending(){return QUEUE.size();}
public static void one(){if(QUEUE.isEmpty())throw new AssertionError("empty main queue");
boolean old=Looper.onMain;Looper.onMain=true;try{QUEUE.remove(0).action().run();}finally{Looper.onMain=old;}}
public static void drain(){for(int i=0;!QUEUE.isEmpty();i++){if(i>32)throw new AssertionError("unbounded main queue");one();}}
public static void reset(){QUEUE.clear();reject=false;throwPost=false;highWater=0;}}''',
        'com/nice/mm/core/lifecycle/ControlScheduler.java': r'''package com.nice.mm.core.lifecycle;
public final class ControlScheduler {public static boolean control;public static boolean isControlThread(){return control;}}''',
        'com/nice/mm/core/feature/FeatureContext.java': r'''package com.nice.mm.core.feature;
import java.lang.reflect.*;import java.util.*;import java.util.function.*;
import com.nice.mm.core.lifecycle.*;import com.nice.mm.core.host.HostProfile;
public final class FeatureContext {
public static FeatureContext CURRENT;public boolean active=true;public int failHook=-1,installed,highWater;
public int ownCount;public final List<Throwable> errors=new ArrayList<>();
public final List<AutoCloseable> owners=new ArrayList<>();private final Map<Executable,Lease> hooks=new HashMap<>();
public Runnable beforeInstall=()->{};
public FeatureContext(){CURRENT=this;}public HostProfile hostProfile(){return HostProfile.V8080_3220;}
public boolean isActive(){return active;}public void reportCleanup(Throwable failure){errors.add(failure);}
public void own(AutoCloseable owner)throws Exception{ownCount++;owners.add(owner);if(!active){owner.close();throw new IllegalStateException("retired");}}
public <K,V> BudgetCache<K,V> cache(){return new BudgetCache<>(new ResourceBudget(65536,65536,1),"fixture",128);}
public AutoCloseable quoteXiaoweiCleanupModification(Executable target,FeatureInterceptor callback,BooleanSupplier detached)throws Exception{
beforeInstall.run();if(installed++==failHook)throw new IllegalStateException("hook rejected");
Lease lease=new Lease(target,callback,detached);if(hooks.putIfAbsent(target,lease)!=null)throw new AssertionError("duplicate hook");
highWater=Math.max(highWater,hooks.size());return lease;}
public int hookCount(){return hooks.size();}
private final class Lease implements DeferredCleanup {
final Executable target;final FeatureInterceptor callback;final BooleanSupplier detached;boolean done;
Lease(Executable target,FeatureInterceptor callback,BooleanSupplier detached){this.target=target;this.callback=callback;this.detached=detached;}
public void close(){if(!done&&detached.getAsBoolean()){hooks.remove(target);done=true;}}
public boolean cleanupComplete(){return done;}}
@FunctionalInterface public interface Original {Object run()throws Throwable;}
public static Object invoke(Object receiver,Class<?> owner,String name,Class<?>[] types,Object[] args,Original original){
try{Method method=owner.getDeclaredMethod(name,types);Lease lease=CURRENT.hooks.get(method);
if(lease==null)return original.run();return lease.callback.invoke(new FeatureInvocation(){
public Object receiver(){return receiver;}public Object argument(int i){return args[i];}
public int argumentCount(){return args.length;}public void argument(int i,Object value){args[i]=value;}
public Object proceed()throws Throwable{return original.run();}
public Object proceedWith(Object value,Object[] values)throws Throwable{throw new AssertionError("unexpected replacement receiver");}});
}catch(RuntimeException|Error failure){throw failure;}catch(Throwable failure){throw new IllegalStateException(failure);}}
}''',
        'com/nice/mm/runtime/host/quotexiaowei/QuoteSourceMedia.java': r'''package com.nice.mm.runtime.host.quotexiaowei;
final class QuoteSourceMedia {record Input(String localImage,String fileId,String aesKey,String md5,String fileType,
String quotedText){boolean text(){return quotedText!=null;}}
static final class ImageFailure extends java.io.IOException {private static final long serialVersionUID=1L;
ImageFailure(String hint){super(hint);}}}''',
        'com/tencent/wechat/zidl2/ZidlBaseCaller.java': r'''package com.tencent.wechat.zidl2;
public class ZidlBaseCaller {public long nativeHandler;public String zidlIdentity="identity",zidlSvrIdentity="server";
public void readyForLifeCycle(){}}''',
        'com/tencent/wechat/zidl2/ZidlObjHolder2.java': r'''package com.tencent.wechat.zidl2;
public final class ZidlObjHolder2 {public final ZidlBaseCaller value;public ZidlObjHolder2(ZidlBaseCaller value){this.value=value;}}''',
        'com/tencent/wechat/zidl2/ZidlUtil.java': r'''package com.tencent.wechat.zidl2;
public final class ZidlUtil {public static ZidlObjHolder2 javaObjToJni2(ZidlBaseCaller value){return new ZidlObjHolder2(value);}}''',
        'com/tencent/wechat/zidl2/ZidlStubCreator.java': r'''package com.tencent.wechat.zidl2;
public interface ZidlStubCreator {Object createZidlStub();}''',
        'h00/v.java': r'''package h00;
public final class v implements com.tencent.wechat.zidl2.ZidlStubCreator {
public static final v a=new v();public static int creates;public Object createZidlStub(){creates++;return new Object();}}''',
        'h00/g.java': r'''package h00;
public final class g implements com.tencent.wechat.aff.chatbot.i2 {public final String business,reuse;
public g(String business,String reuse){this.business=business;this.reuse=reuse;}}''',
        'com/tencent/wechat/zidl2/DestructorThread.java': r'''package com.tencent.wechat.zidl2;
import java.lang.ref.*;import java.util.*;import com.nice.mm.core.feature.FeatureContext;
public final class DestructorThread {
public static final ReferenceQueue<Object> QUEUE=new ReferenceQueue<>();
public abstract static class Destructor extends PhantomReference<Object>{
protected Destructor(Object value){super(value,QUEUE);DestructorList.values.add(this);}public abstract void destruct();}
public static final class DestructorList {
public static final Set<Destructor> values=Collections.newSetFromMap(new IdentityHashMap<>());
public static int drops;
public static void drop(Destructor value){FeatureContext.invoke(null,DestructorList.class,"drop",
new Class<?>[]{Destructor.class},new Object[]{value},()->{if(!values.remove(value))throw new AssertionError("double drop");drops++;return null;});}}
public static void drain(){for(Reference<?> next;(next=QUEUE.poll())!=null;){Destructor value=(Destructor)next;
value.destruct();DestructorList.drop(value);}}
public static void reset(){if(!DestructorList.values.isEmpty())throw new AssertionError("retained destructor");DestructorList.drops=0;}
}''',
        'com/tencent/wechat/aff/chatbot/c3.java': r'''package com.tencent.wechat.aff.chatbot;
import com.nice.mm.core.feature.FeatureContext;import com.tencent.wechat.zidl2.*;
public class c3 extends ZidlBaseCaller {
public final d3 marker;public static int created;public c3(d3 marker){this.marker=marker;nativeHandler=++created;readyForLifeCycle();}
public void readyForLifeCycle(){FeatureContext.invoke(this,c3.class,"readyForLifeCycle",new Class<?>[0],new Object[0],()->{
b3 value=new b3(this,nativeHandler);value.c=nativeHandler;value.a=zidlIdentity;value.b=zidlSvrIdentity;return null;});}}
''',
        'com/tencent/wechat/aff/chatbot/b3.java': r'''package com.tencent.wechat.aff.chatbot;
public class b3 extends com.tencent.wechat.zidl2.DestructorThread.Destructor {
public String a,b;public long c;public static int created,destroyed;public static Runnable beforeDestruct=()->{};
public b3(Object value,long ignored){super(value);created++;}
public void destruct(){beforeDestruct.run();destroyed++;if(destroyed>created)throw new AssertionError("double destructor");}}
''',
        'com/tencent/wechat/aff/chatbot/n8.java': r'''package com.tencent.wechat.aff.chatbot;
public final class n8 {public static com.tencent.wechat.zidl2.ZidlStubCreator a=h00.v.a;}''',
        'ia3/a6.java': r'''package ia3;
public final class a6 { public static final a6 a = new a6(); private a6() {} }''',
        'ia3/y5.java': r'''package ia3;
public final class y5 implements com.tencent.wechat.aff.chatbot.d3 {
    public final a6 a;
    public y5(a6 owner) { a = owner; }
}''',
        'com/tencent/wechat/aff/chatbot/ZIDL_E4jAvA0rDGB.java': r'''package com.tencent.wechat.aff.chatbot;
import com.nice.mm.core.feature.FeatureContext;
public final class ZIDL_E4jAvA0rDGB {
public final d3 a;public int original;public ZIDL_E4jAvA0rDGB(d3 marker){a=marker;}
public void ZIDL_A(int kind,byte[] sid,long query,long answer,int code,long time,byte[] trace){
FeatureContext.invoke(this,ZIDL_E4jAvA0rDGB.class,"ZIDL_A",
new Class<?>[]{int.class,byte[].class,long.class,long.class,int.class,long.class,byte[].class},
new Object[]{kind,sid,query,answer,code,time,trace},()->{
// The 3220 stub casts the marker before looking up a matching host report.
((ia3.y5)a).a.getClass();
original++;return null;});}}
''',
        'com/tencent/wechat/aff/chatbot/ZIDL__nzUsqdwB.java': r'''package com.tencent.wechat.aff.chatbot;
import com.nice.mm.core.feature.FeatureContext;
public final class ZIDL__nzUsqdwB {
public int originalA,originalB,originalC;
public void ZIDL_A(byte[] key,long revision,int action,byte[] route){FeatureContext.invoke(this,ZIDL__nzUsqdwB.class,"ZIDL_A",
new Class<?>[]{byte[].class,long.class,int.class,byte[].class},new Object[]{key,revision,action,route},()->{originalA++;return null;});}
public void ZIDL_B(byte[] key,long revision){FeatureContext.invoke(this,ZIDL__nzUsqdwB.class,"ZIDL_B",
new Class<?>[]{byte[].class,long.class},new Object[]{key,revision},()->{originalB++;return null;});}
public void ZIDL_C(byte[] key){FeatureContext.invoke(this,ZIDL__nzUsqdwB.class,"ZIDL_C",
new Class<?>[]{byte[].class},new Object[]{key},()->{originalC++;return null;});}}
''',
        'com/tencent/wechat/aff/chatbot/ZIDL_NvbKk8gPK.java': r'''package com.tencent.wechat.aff.chatbot;
import com.tencent.wechat.zidl2.*;
public final class ZIDL_NvbKk8gPK {
public static int detaches,aliveCalls;public static boolean alive=true;public static Runnable onDetach=()->{};
public void ZIDL_D(long handler,ZidlObjHolder2 holder){if(!com.nice.mm.core.lifecycle.ControlScheduler.control)
throw new AssertionError("detach off control");detaches++;onDetach.run();Host.cbt.add(()->Host.detached=true);}
public boolean ZIDL_K(long handler,byte[] sid){aliveCalls++;return alive;}}
''',
        'com/tencent/wechat/aff/chatbot/j3.java': r'''package com.tencent.wechat.aff.chatbot;
import com.tencent.wechat.zidl2.*;
public final class j3 extends ZidlBaseCaller {
public static final j3 b=new j3();public final ZIDL_NvbKk8gPK a=new ZIDL_NvbKk8gPK();
public static int starts,cancels,attaches;public static java.util.function.Function<byte[],byte[]> startAction=input->Host.result(7,0);
public static String sid="";public static c3 observer;
public void b(c3 value){attaches++;observer=value;Host.cbt.add(()->Host.attached=true);}
public byte[] h(byte[] input){starts++;Host.readConfig(input);return startAction.apply(input);}
public void d(long round,int reason){if(!com.nice.mm.core.lifecycle.ControlScheduler.control)throw new AssertionError("cancel off control");
if(reason!=1)throw new AssertionError("cancel reason");cancels++;}
public String g(long round){return sid;}}
''',
        'com/tencent/wechat/aff/chatbot/l2.java': r'''package com.tencent.wechat.aff.chatbot;
public final class l2 extends com.tencent.wechat.zidl2.ZidlBaseCaller {
public final ZIDL_YYLZF5l5tK a=new ZIDL_YYLZF5l5tK();public l2(){nativeHandler=777;}
public byte[] k(byte[] input){
 if(android.os.Looper.onMain)throw new AssertionError("prepare on UI");
 var fields=Host.parse(input);Host.business=Host.text(fields,2);Host.reuse=Host.text(fields,3);
 Host.key=Host.business+"_42";String mode=ZIDL_YYLZF5l5tK.mode;
 if(!mode.equals("missing"))sid="picture-1";
 if(!mode.equals("late"))Host.action(0,1);
 return ZIDL_YYLZF5l5tK.receipt(false,Host.key,1,0);}

public static final l2 b=new l2();public static String sid="";public static int destroys,presented;
public static java.util.function.BiConsumer<String,Long> onPresented=(key,revision)->{};
public static Runnable onDestroy=()->{};
public String j(String key){return sid;}
public void h(String key,long revision){if(!android.os.Looper.onMain)throw new AssertionError("presentation off main");presented++;onPresented.accept(key,revision);}
public void c(String business,String reuse,i2 callback){if(!com.nice.mm.core.lifecycle.ControlScheduler.control)
throw new AssertionError("destroy off control");if(!(callback instanceof h00.g))throw new AssertionError("destroy concrete holder");
destroys++;onDestroy.run();}}
''',
        'com/tencent/wechat/aff/chatbot/t0.java': r'''package com.tencent.wechat.aff.chatbot;
public final class t0 {
public static final t0 b=new t0();public static int fences;public static boolean inline;
public void e(r0 completion){fences++;if(inline){completion.complete(false);return;}
Host.cbt.add(()->{if(!Host.detached)throw new AssertionError("fence before detach");completion.complete(false);});}}
''',
        'com/tencent/wechat/aff/chatbot/Host.java': r'''package com.tencent.wechat.aff.chatbot;
import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;
public final class Host {
public static String business,reuse,key;public static boolean attached,detached;
public static final ArrayDeque<Runnable> cbt=new ArrayDeque<>();public static final ZIDL__nzUsqdwB launch=new ZIDL__nzUsqdwB();
public static byte[] bytes(String value){return value.getBytes(StandardCharsets.UTF_8);}
public static Map<Integer,List<Object>> parse(byte[] input){Map<Integer,List<Object>> values=new HashMap<>();int[] at={0};
while(at[0]<input.length){long tag=varint(input,at);int field=(int)(tag>>>3),wire=(int)(tag&7);Object value;
if(wire==0)value=varint(input,at);else if(wire==2){int n=(int)varint(input,at);value=Arrays.copyOfRange(input,at[0],at[0]+n);at[0]+=n;}
else throw new AssertionError("fixture unsupported wire");values.computeIfAbsent(field,ignored->new ArrayList<>()).add(value);}return values;}
public static long varint(byte[] input,int[] at){long value=0;for(int shift=0;;shift+=7){int next=input[at[0]++]&255;
value|=(long)(next&127)<<shift;if((next&128)==0)return value;}}
public static String text(Map<Integer,List<Object>> values,int tag){return new String((byte[])values.get(tag).get(0),StandardCharsets.UTF_8);}
public static void readConfig(byte[] input){Map<Integer,List<Object>> values=parse(input);business=text(values,1);reuse=text(values,2);key=business+"_18446744073709551615";}
public static byte[] result(long round,int error){ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(8);put(out,round);out.write(16);put(out,error);return out.toByteArray();}
private static void put(ByteArrayOutputStream out,long value){while((value&~127L)!=0){out.write((int)value&127|128);value>>>=7;}out.write((int)value);}
public static void bind(String value){j3.sid=value;l2.sid=value;}
public static void action(int action,long revision){launch.ZIDL_A(bytes(key),revision,action,new byte[0]);}
public static void report(String sid,long query,String trace){new ZIDL_E4jAvA0rDGB(j3.observer.marker).ZIDL_A(1,bytes(sid),query,3,0,0,bytes(trace));}
public static void destroyed(){ZIDL_NvbKk8gPK.alive=false;launch.ZIDL_C(bytes(key));}
public static void drainCbt()throws Exception{Throwable[] failure={null};Thread thread=new Thread(()->{try{
for(int n=0;!cbt.isEmpty();n++){if(n>20)throw new AssertionError("unbounded cbt queue");cbt.removeFirst().run();}}
catch(Throwable value){failure[0]=value;}},"fixture-cbt");thread.start();thread.join();
if(failure[0]!=null)throw new AssertionError(failure[0]);}
public static void reset(){cbt.clear();business=reuse=key="";attached=detached=false;
j3.starts=j3.cancels=j3.attaches=0;j3.sid="";j3.observer=null;j3.startAction=input->result(7,0);
l2.sid="";l2.destroys=l2.presented=0;l2.onPresented=(k,r)->{};l2.onDestroy=()->{};
t0.fences=0;t0.inline=false;ZIDL_NvbKk8gPK.detaches=ZIDL_NvbKk8gPK.aliveCalls=0;
ZIDL_NvbKk8gPK.alive=true;ZIDL_NvbKk8gPK.onDetach=()->{};
c3.created=0;b3.created=b3.destroyed=0;b3.beforeDestruct=()->{};n8.a=h00.v.a;
android.os.Handler.reset();com.nice.mm.core.lifecycle.ControlScheduler.control=false;
launch.originalA=launch.originalB=launch.originalC=0;}}
''',
        'org/json/JSONObject.java': r'''package org.json;
import java.util.*;
public final class JSONObject {private final Map<String,Object> values=new LinkedHashMap<>();
public JSONObject put(String key,Object value){values.put(key,value);return this;}
public String toString(){StringJoiner out=new StringJoiner(",","{","}");for(var item:values.entrySet())out.add(quote(item.getKey())+":"+render(item.getValue()));return out.toString();}
static String render(Object value){return value instanceof String s?quote(s):String.valueOf(value);}
static String quote(String value){return "\""+value.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n")+"\"";}}
''',
        'org/json/JSONArray.java': r'''package org.json;
public final class JSONArray {private final java.util.List<Object> values=new java.util.ArrayList<>();
public JSONArray put(Object value){values.add(value);return this;}public String toString(){
java.util.StringJoiner out=new java.util.StringJoiner(",","[","]");for(Object value:values)out.add(JSONObject.render(value));return out.toString();}}
''',
    }
    for name in ('d3', 'i2'):
        result[f'com/tencent/wechat/aff/chatbot/{name}.java'] = f'package com.tencent.wechat.aff.chatbot; public interface {name} {{}}'
    result['com/tencent/wechat/aff/chatbot/r0.java'] = 'package com.tencent.wechat.aff.chatbot; public interface r0 {void complete(boolean value);}'
    return result
