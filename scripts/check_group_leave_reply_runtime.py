"""Production group reply and monitor-favorite behavior with explicit JVM platform/host doubles.

No Gradle/APK or device operation. Native webpage reflection is tested against a signature fixture;
this does not establish the real host's behavior or message delivery.
"""
from pathlib import Path
import ast
import json
import subprocess
import tempfile
import sys

root = Path(__file__).resolve().parents[1]
# Reuse only fixture literals; importing the legacy script would execute its check immediately.
tree = ast.parse((root / 'scripts/check_payment_favorite_runtime.py').read_text())
fixtures = ast.literal_eval(next(n.value for n in tree.body if isinstance(n, ast.Assign)
                                and any(isinstance(t, ast.Name) and t.id == 'f' for t in n.targets)))
fixtures['com/nice/mm/core/feature/FeatureContext.java'] = r'''package com.nice.mm.core.feature;
import java.util.*;import com.nice.mm.core.lifecycle.*;
public class FeatureContext {
 public boolean active=true,reject,holdExits;public String featureId="favorite";
 public int heldTasks,maxHeldTasks,plainSubmits,exitSubmits;
 public final List<Runnable> jobs=new ArrayList<>(),exits=new ArrayList<>();
 public final List<AutoCloseable> owned=new ArrayList<>();public final List<Throwable> errors=new ArrayList<>();
 public final ResourceScope scope=new ResourceScope(256,errors::add,true);
 public final ResourceBudget bytes=new ResourceBudget(64L*1024*1024,64L*1024*1024,8);
 public String id(){return featureId;}public boolean isActive(){return active;}
 public <K,V> BudgetCache<K,V> cache(){return new BudgetCache<>(bytes,id(),2048);}
 public <K,V> BudgetCache<K,V> cache(DeferredCleanup d){BudgetCache<K,V> c=cache();own(new DeferredCleanup(){boolean done;public void close(){if(d.cleanupComplete()){c.close();done=true;}}public boolean cleanupComplete(){return done;}});return c;}
 public void own(AutoCloseable c){owned.add(c);if(!scope.own(c))throw new IllegalStateException("fixture scope admission");}public void report(Throwable t){errors.add(t);}public void reportCleanup(Throwable t){errors.add(t);}
 public void submit(Runnable r){plainSubmits++;admit(r,()->{});}
 public void submit(Runnable r,Runnable afterExit){exitSubmits++;admit(r,afterExit);}
 private void admit(Runnable r,Runnable afterExit){if(reject)throw new java.util.concurrent.RejectedExecutionException();heldTasks++;maxHeldTasks=Math.max(maxHeldTasks,heldTasks);jobs.add(()->{try{if(active)r.run();}finally{Runnable exit=()->{heldTasks--;afterExit.run();};if(holdExits)exits.add(exit);else exit.run();}});}
 public void drain(){var copy=List.copyOf(jobs);jobs.clear();for(var r:copy)r.run();}
 public void releaseExits(){var copy=List.copyOf(exits);exits.clear();for(var r:copy)r.run();}
 public void close()throws Exception{active=false;scope.close();}
}'''
fixtures['com/nice/mm/runtime/host/payment/PaymentComponentQueue.java'] = r'''package com.nice.mm.runtime.host.payment;
public class PaymentComponentQueue {
 public static final java.util.List<Runnable> jobs=new java.util.ArrayList<>();
 public static final java.util.List<Long> delays=new java.util.ArrayList<>();public static boolean reject;
 public PaymentComponentQueue(com.nice.mm.core.feature.FeatureContext c){}
 public boolean postDelayed(Runnable r,long d){if(reject)return false;jobs.add(r);delays.add(d);return true;}
 public void close(){jobs.clear();}public static void drain(){var copy=java.util.List.copyOf(jobs);jobs.clear();for(var r:copy)r.run();}
}'''
fixtures['com/nice/mm/runtime/host/payment/PaymentDirectory.java'] = r'''package com.nice.mm.runtime.host.payment;public class PaymentDirectory {public boolean changed;public PaymentDirectory(){}public PaymentDirectory(com.nice.mm.core.feature.FeatureContext c){}public void verifyAccount(){if(changed)throw new IllegalStateException();}}'''
fixtures['com/nice/mm/runtime/host/payment/PaymentVoiceSender.java'] = r'''package com.nice.mm.runtime.host.payment;public class PaymentVoiceSender {public static int sent;public PaymentVoiceSender(com.nice.mm.core.feature.FeatureContext c,android.content.Context h,long v,ClassLoader l){}public boolean send(String a,String b){sent++;test.Trace.events.add("voice:"+b);return true;}}'''
fixtures['com/nice/mm/runtime/host/payment/PaymentTextSender.java'] = r'''package com.nice.mm.runtime.host.payment;public class PaymentTextSender {public PaymentTextSender(com.nice.mm.core.feature.FeatureContext c,long v,ClassLoader l){}public boolean sendText(String g,String t,java.util.function.BooleanSupplier a){if(!a.getAsBoolean())return false;test.Trace.events.add("text:"+t);return true;}public boolean sendTextWithAtList(String g,String t,java.util.List<String> ids,java.util.function.BooleanSupplier a){if(!a.getAsBoolean())return false;test.Trace.mentions=java.util.List.copyOf(ids);test.Trace.events.add("at:"+t);return !test.Trace.declineAt;}}'''
fixtures['com/nice/mm/runtime/host/payment/PaymentMediaFiles.java'] = r'''package com.nice.mm.runtime.host.payment;public class PaymentMediaFiles {public PaymentMediaFiles(com.nice.mm.core.feature.FeatureContext c,android.content.Context a){}public String resolve(String s){return s;}}'''
for kind in ['Image', 'Emoji', 'File']:
    extra = ',android.content.Context a' if kind == 'Image' else ''
    method = ('public boolean send(String g,String p,java.util.function.BooleanSupplier a){if(!a.getAsBoolean())return false;test.Trace.events.add("image:"+p);return true;}'
              if kind == 'Image' else f'public boolean send(String g,String p){{test.Trace.events.add("{kind.lower()}:"+p);return true;}}')
    if kind == 'File':
        method += 'public boolean sendMiniProgram(String a,String b,String c,String d,String e,String f){return true;}'
    fixtures[f'com/nice/mm/runtime/host/payment/Payment{kind}Sender.java'] = f'package com.nice.mm.runtime.host.payment;public class Payment{kind}Sender {{public Payment{kind}Sender(com.nice.mm.core.feature.FeatureContext c{extra},long v,ClassLoader l){{}}{method}}}'
fixtures['com/nice/mm/runtime/host/payment/PaymentVideoSender.java'] = r'''package com.nice.mm.runtime.host.payment;public class PaymentVideoSender {public PaymentVideoSender(com.nice.mm.core.feature.FeatureContext c,android.content.Context a,long v,ClassLoader l){}public boolean send(String g,String p,java.util.function.BooleanSupplier a,java.util.function.Consumer<Boolean> done){if(!a.getAsBoolean())return false;test.Trace.events.add("video:"+p);done.accept(true);return true;}}'''
fixtures['android/net/Uri.java'] = 'package android.net;public class Uri{public static String encode(String s){return java.net.URLEncoder.encode(s,java.nio.charset.StandardCharsets.UTF_8);}public static String decode(String s){return java.net.URLDecoder.decode(s,java.nio.charset.StandardCharsets.UTF_8);}}'
fixtures['test/Trace.java'] = r'''package test;public class Trace {public static final java.util.List<String> events=new java.util.ArrayList<>();public static java.util.List<String> mentions=java.util.List.of();public static boolean declineAt,cardSuccess=true;public static String cardUrl="";public static void reset(){events.clear();mentions=java.util.List.of();declineAt=false;cardSuccess=true;cardUrl="";com.nice.mm.runtime.host.payment.PaymentComponentQueue.delays.clear();com.nice.mm.runtime.host.payment.PaymentComponentQueue.jobs.clear();}}'''
fixtures['com/tencent/mm/opensdk/modelmsg/WXMediaMessage.java'] = 'package com.tencent.mm.opensdk.modelmsg;public class WXMediaMessage {public interface IMediaObject{}public IMediaObject mediaObject;public String title,description;public byte[] thumbData;}'
fixtures['com/tencent/mm/opensdk/modelmsg/WXWebpageObject.java'] = 'package com.tencent.mm.opensdk.modelmsg;public class WXWebpageObject implements WXMediaMessage.IMediaObject {public String webpageUrl;}'
fixtures['com/tencent/mm/pluginsdk/model/app/k0.java'] = r'''package com.tencent.mm.pluginsdk.model.app;public class k0 {public static int D(com.tencent.mm.opensdk.modelmsg.WXMediaMessage m,String id,String app,String g,int n,String t){test.Trace.cardUrl=((com.tencent.mm.opensdk.modelmsg.WXWebpageObject)m.mediaObject).webpageUrl;test.Trace.events.add("card:"+test.Trace.cardUrl);return test.Trace.cardSuccess?1:-1;}}'''
fixtures['com/nice/mm/runtime/config/PaymentMediaStore.java'] = 'package com.nice.mm.runtime.config;public class PaymentMediaStore {public static final String PREFIX="nice-media:";public PaymentMediaStore(android.content.Context c){}public java.io.File resolve(String s){throw new UnsupportedOperationException();}public interface Check{void accept(java.io.File f)throws java.io.IOException;}public String importDocument(android.content.Context c,android.net.Uri u,String e,long n,Check check)throws java.io.IOException{throw new UnsupportedOperationException();}}'
fixtures['android/content/Context.java'] = 'package android.content;public class Context {public Context getApplicationContext(){return this;}public java.io.File getCacheDir(){return new java.io.File(System.getProperty("java.io.tmpdir"));}public ContentResolver getContentResolver(){return new ContentResolver();}}'
fixtures['android/content/ContentResolver.java'] = 'package android.content;public class ContentResolver{public String getType(android.net.Uri u){return "application/octet-stream";}}'
fixtures['android/webkit/MimeTypeMap.java'] = 'package android.webkit;public class MimeTypeMap{public static MimeTypeMap getSingleton(){return new MimeTypeMap();}public String getExtensionFromMimeType(String s){return "bin";}}'
fixtures['ReplyChecks.java'] = r'''
import java.util.*;import java.lang.reflect.*;
import com.nice.mm.core.feature.*;import com.nice.mm.runtime.host.groupleave.*;import com.nice.mm.runtime.host.payment.*;
import com.nice.mm.runtime.config.GroupLeaveMonitorMedia;import org.json.*;import test.Trace;
public class ReplyChecks {
 static final String P="group_leave_monitor.",G="room@chatroom",A="nice-media:"+"a".repeat(64),B="nice-media:"+"b".repeat(64);
 static int checks;
 static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static Map<String,Object> cfg(){Map<String,Object> c=new HashMap<>();for(var k:GroupLeaveMonitorSettings.ALL_SETTINGS)c.put(k.id(),k.defaultValue());c.put(P+"reply_enable",true);c.put(P+"listen_groups",G);c.put(P+"join_text","HELLO %userName%");return c;}
 static FeatureContext context(){var c=new FeatureContext();c.featureId="group_leave_monitor";return c;}
 static GroupLeaveReplyRuntime.MemberInfo info(){return new GroupLeaveReplyRuntime.MemberInfo("Nick","Current","Tail","男","Region","Room","avatar:test");}
 static GroupLeaveReplyRuntime runtime(FeatureContext c,Map<String,Object> values)throws Exception{return new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),values,(g,m,s)->info(),c::report);}
 static final class ParseProbe extends HashMap<String,Object>{final FeatureContext context;final boolean fail;boolean seen;long reserved;ParseProbe(FeatureContext c,Map<String,Object> values,boolean fail){super(values);context=c;this.fail=fail;}@Override public Object get(Object key){if(!seen&&Objects.equals(key,P+"group_overrides")){seen=true;reserved=context.bytes.used();if(fail)throw new AssertionError("intentional parse entry failure");}return super.get(key);}}
 static Object field(Object o,String name)throws Exception{var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 static Object call(Object o,String name,Object... args)throws Exception{for(var m:o.getClass().getDeclaredMethods())if(m.getName().equals(name)&&m.getParameterCount()==args.length){m.setAccessible(true);try{return m.invoke(o,args);}catch(InvocationTargetException e){if(e.getCause() instanceof Exception x)throw x;throw e;}}throw new NoSuchMethodException(name);}
 static void drain(FeatureContext c){for(int i=0;i<300;i++){if(c.jobs.isEmpty()&&PaymentComponentQueue.jobs.isEmpty()&&c.exits.isEmpty())return;PaymentComponentQueue.drain();c.drain();if(!c.holdExits)c.releaseExits();}throw new AssertionError("Nonterminating fixture chain");}
  static void constructionEnvelope()throws Exception{
   var c=context();var probe=new ParseProbe(c,cfg(),true);try{new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),probe,(g,m,s)->info(),c::report);throw new AssertionError("probe failure expected");}catch(AssertionError expected){check(expected.getMessage().contains("intentional parse entry failure"),"failure injected at first JSON parse input");}
   long envelope=16L*1024*1024+128L*1024;check(probe.seen&&probe.reserved==envelope,"configuration and favorite envelope charged before JSON parse");c.close();check(c.bytes.used()==0&&c.scope.size()==0,"parse failure closes reserved cache and direct owner");
   c=context();probe=new ParseProbe(c,cfg(),false);var r=runtime(c,probe);check(probe.seen&&probe.reserved==envelope,"successful parse also starts under full envelope");Map<?,?> kept=(Map<?,?>)field(r,"fullConfig");check(!kept.containsKey(P+"count_epoch")&&!kept.containsKey(P+"count_reset_rooms"),"reply does not retain invocation-count metadata");check(c.bytes.used()<envelope,"final graph charge replaces construction envelope");r.close();c.close();check(c.bytes.used()==0,"final graph reservation closes");
  }
  static void capacity()throws Exception{
  Trace.reset();var c=context();var v=cfg();v.put(P+"delay_seconds",600);var r=runtime(c,v);
  long base=c.bytes.used();for(int i=0;i<64;i++)check(r.onMemberChange("join",G,"u"+i,""),"admit chain "+i);
  check(!r.onMemberChange("join",G,"overflow",""),"reject chain65");check(c.bytes.used()-base==64L*8192,"512KiB chain pool");
  check(PaymentComponentQueue.jobs.size()==64,"64 delayed callbacks");r.close();check(r.cleanupComplete()&&c.bytes.used()==0,"close pending pool");
  Trace.reset();c=context();r=runtime(c,cfg());check(!r.onMemberChange("left",G,"u","n".repeat(5000)),"reject complete overweight snapshot");check(!c.errors.isEmpty(),"snapshot rejection reported");r.close();
 }
 static void orderAndExit()throws Exception{
  Trace.reset();var c=context();c.holdExits=true;var v=cfg();v.put(P+"prompt_type","both");
  JSONObject group=new JSONObject().put("promptType","both").put("bothOrder","card_first").put("mediaMode","custom").put("mediaOrder","before")
   .put("mediaSequence","image,unknown,image,voice").put("joinImages",new JSONArray(List.of(A,B,A))).put("joinVoices",new JSONArray(List.of(B)))
   .put("joinText","%userName%|%groupNickname%|%userWxid%|%realNameTail%|%gender%|%region%|%groupName%|%time%")
   .put("delayMode","custom").put("imageDelayMs",11).put("voiceDelayMs",13).put("promptDelayMs",7);
  v.put(P+"group_overrides",new JSONObject().put(G,group).toString());var r=runtime(c,v);
  check(r.onMemberChange("join",G,"u","Snapshot"),"admit ordered chain");c.drain();
  check(c.heldTasks==1&&PaymentComponentQueue.jobs.isEmpty(),"continuation waits for afterExit");c.releaseExits();c.holdExits=false;drain(c);
  var e=Trace.events;check(e.size()==9,"duplicate kind and values retained");
  check(e.subList(0,6).equals(List.of("image:"+A,"image:"+B,"image:"+A,"image:"+A,"image:"+B,"image:"+A)),"ordered duplicate images");
  check(e.get(6).equals("voice:"+B)&&e.get(7).equals("card:avatar:test")&&e.get(8).startsWith("text:Nick|Snapshot|u|Tail|男|Region|Room|"),"all variables, card URL and order");
  check(PaymentComponentQueue.delays.equals(List.of(11L,311L,313L,420L,307L)),"source stage delays");check(c.maxHeldTasks==1,"one task per chain");r.close();check(c.bytes.used()==0,"ordered close releases");
 }
 static void closeAndValues()throws Exception{
  Trace.reset();var c=context();c.holdExits=true;GroupLeaveReplyRuntime[] ref=new GroupLeaveReplyRuntime[1];long[] during=new long[1];
  final var enteredContext=c;var r=new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),cfg(),(g,m,s)->{ref[0].close();during[0]=enteredContext.bytes.used();check(!ref[0].cleanupComplete(),"entered resolver blocks cleanup");return info();},c::report);ref[0]=r;
  check(r.onMemberChange("left",G,"u","Old"),"admit close case");c.drain();check(during[0]>0&&c.bytes.used()>0&&!r.cleanupComplete(),"charge through task exit");check(Trace.events.isEmpty(),"no native send after close");c.releaseExits();check(c.bytes.used()==0&&r.cleanupComplete(),"actual exit releases");
  Trace.reset();c=context();var v=cfg();String full="n".repeat(400);var names=new GroupLeaveReplyRuntime.MemberInfo(full,"Group","Tail","男","Region","Room","avatar:"+"a".repeat(1200));check(names.userName().equals(full)&&names.avatarUrl().length()==1207,"MemberInfo complete");
  r=new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),v,(g,m,s)->names,c::report);r.onMemberChange("join",G,"u","");drain(c);check(Trace.events.get(0).equals("text:HELLO "+full),"no256-char truncation");r.close();
  Trace.reset();c=context();var huge=new GroupLeaveReplyRuntime.MemberInfo("x".repeat(10000),"","","","","","");r=new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),cfg(),(g,m,s)->huge,c::report);r.onMemberChange("join",G,"u","");drain(c);check(Trace.events.isEmpty()&&c.errors.stream().anyMatch(x->x.getMessage().contains("8192")),"overweight resolved data rejects chain explicitly");r.close();
 }
 static void precedenceAndMentions()throws Exception{
  Trace.reset();var c=context();var v=cfg();v.put(P+"join_reply_enable",false);v.put(P+"join_disabled_groups",G);v.put(P+"reply_templates","[{\"id\":\"t\",\"name\":\"N\",\"promptType\":\"text\"}]");v.put(P+"reply_template_bindings","[{\"groupId\":\""+G+"\",\"label\":\"N\",\"templateId\":\"t\"}]");var r=runtime(c,v);check(r.onMemberChange("join",G,"u",""),"template overrides global eligibility");drain(c);check(Trace.events.stream().anyMatch(x->x.contains("欢迎进群"))&&!Trace.events.stream().anyMatch(x->x.contains("HELLO")),"missing template text uses source default");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"prompt_delay_ms",33);v.put(P+"group_overrides",new JSONObject().put(G,new JSONObject().put("delayMode","custom")).toString());r=runtime(c,v);r.onMemberChange("join",G,"u","");drain(c);check(PaymentComponentQueue.delays.equals(List.of(33L)),"missing group delay inherits global");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"join_text","[AtWx=u][AtWx=u][AtWx=notify@all][AtWx= , ]TEXT");r=runtime(c,v);Trace.declineAt=true;r.onMemberChange("join",G,"u","");drain(c);check(Trace.mentions.equals(List.of("u","notify@all")),"mention dedup/all/invalid identity");check(Trace.events.size()==2&&Trace.events.get(1).startsWith("text:@Current"),"native mention decline uses cleaned text fallback");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"join_text","[AtWx= , ]TEXT");r=runtime(c,v);r.onMemberChange("join",G,"u","");drain(c);check(Trace.events.equals(List.of("text:TEXT")),"all-invalid tokens removed");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"join_favorites","0".repeat(100)+"1,2|2");r=runtime(c,v);var ctor=Class.forName(GroupLeaveReplyRuntime.class.getName()+"$Settings").getDeclaredConstructor(GroupLeaveReplyRuntime.class,String.class,String.class);ctor.setAccessible(true);Object settings=ctor.newInstance(r,G,"join");check(call(settings,"mediaValues","favorite").equals(List.of("1","2","2")),"favorite long-positive normalization/order/duplicates");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"media_sequence",String.join(",",Collections.nCopies(65,"image")));r=runtime(c,v);check(!r.onMemberChange("join",G,"u",""),"65 sequence tokens explicitly rejected");r.close();
 }
 static void rejectionAndRetries()throws Exception{
  Trace.reset();var c=context();c.reject=true;var r=runtime(c,cfg());long base=c.bytes.used();check(!r.onMemberChange("join",G,"u",""),"worker rejection returns false");check(c.bytes.used()==base&&c.heldTasks==0,"worker rejection releases chain");r.close();
  Trace.reset();c=context();var v=cfg();v.put(P+"delay_seconds",600);r=runtime(c,v);PaymentComponentQueue.reject=true;check(!r.onMemberChange("join",G,"u",""),"callback rejection returns false");PaymentComponentQueue.reject=false;r.close();check(c.bytes.used()==0,"callback rejection cleanup");
  Trace.reset();c=context();int[] calls={0};r=new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),cfg(),(g,m,s)->{calls[0]++;return calls[0]<3?new GroupLeaveReplyRuntime.MemberInfo(m,"","","","","",""):info();},c::report);r.onMemberChange("join",G,"u","");drain(c);check(calls[0]==3&&Trace.events.equals(List.of("text:HELLO Nick")),"unresolved join retries until name resolves");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"left_text","%groupNickname%");calls[0]=0;r=new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),v,(g,m,s)->{calls[0]++;return new GroupLeaveReplyRuntime.MemberInfo(m,"","","","","","");},c::report);r.onMemberChange("left",G,"u","Old snapshot");drain(c);check(calls[0]==1&&Trace.events.equals(List.of("text:Old snapshot")),"leave uses previous snapshot without join retry");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"join_text"," || ONLY || ");r=runtime(c,v);r.onMemberChange("join",G,"u","");drain(c);check(Trace.events.equals(List.of("text:ONLY")),"random alternatives omit blanks");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"media_order","after");v.put(P+"media_sequence","emoji,video,file");for(String f:List.of("join_emojis","join_videos","join_files"))v.put(P+f,new JSONArray(List.of(A,A)).toString());r=runtime(c,v);r.onMemberChange("join",G,"u","");drain(c);check(Trace.events.equals(List.of("text:HELLO Nick","emoji:"+A,"emoji:"+A,"video:"+A,"video:"+A,"file:"+A,"file:"+A)),"after media dispatch preserves emoji video file duplicates");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"join_text",String.join("",java.util.stream.IntStream.range(0,65).mapToObj(i->"[AtWx=u"+i+"]").toList()));r=runtime(c,v);r.onMemberChange("join",G,"u","");drain(c);check(Trace.events.isEmpty()&&c.errors.stream().anyMatch(e->e.getMessage().contains("64 native mentions")),"65 distinct mentions explicitly reject");r.close();
 }
 static void favoriteCleanup()throws Exception{
  Trace.reset();android.os.SystemClock.now=0;com.tencent.mm.vfs.z6.exists=false;var c=context();var v=cfg();v.put(P+"media_order","after");v.put(P+"media_sequence","favorite");v.put(P+"join_favorites","1");var r=runtime(c,v);
  check(r.onMemberChange("join",G,"u",""),"favorite reply admitted");c.drain();c.drain();PaymentComponentQueue.drain();c.drain();
  check(c.jobs.size()==1,"favorite worker queued after reply stage");c.holdExits=true;c.drain();c.close();check(!r.cleanupComplete()&&c.bytes.used()>0&&c.scope.size()>0,"reverse ResourceScope close retains favorite and cache through exit");c.close();check(c.bytes.used()>0,"retry close cannot release entered favorite reservation");c.releaseExits();c.close();check(r.cleanupComplete()&&c.bytes.used()==0&&c.scope.size()==0,"favorite exit permits all deferred ResourceScope registrations to release");check(PaymentComponentQueue.jobs.isEmpty(),"closed favorite never posts another poll");
 }
 static void renderCapacity()throws Exception{
  Trace.reset();var c=context();var v=cfg();v.put(P+"join_text", "%userName%".repeat(3276)+"xxxxxxxx");
  var huge=new GroupLeaveReplyRuntime.MemberInfo("n".repeat(3000),"Group","","","","Room","");
  var r=new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),v,(g,m,s)->huge,c::report);
  check(r.onMemberChange("join",G,"u",""),"large render chain admitted before worker render");drain(c);
  check(Trace.events.isEmpty(),"render capacity rejects before native send");check(c.errors.stream().anyMatch(e->e.getMessage()!=null&&e.getMessage().contains("render workspace")),"render capacity is reported");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"join_text", "%userName%");
  r=new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),v,(g,m,s)->new GroupLeaveReplyRuntime.MemberInfo("%groupName%","Group","","","","Room",""),c::report);
  r.onMemberChange("join",G,"u","");drain(c);check(Trace.events.equals(List.of("text:%groupName%")),"variable replacement is single-pass and does not expand resolver values");r.close();
   Trace.reset();c=context();v=cfg();v.put(P+"join_text","[AtWx=u]".repeat(600));
   r=new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),v,(g,m,s)->new GroupLeaveReplyRuntime.MemberInfo("user","n".repeat(3000),"","","","Room",""),c::report);
   check(r.onMemberChange("join",G,"u",""),"repeated mention chain admitted before render");drain(c);check(Trace.events.isEmpty()&&c.errors.stream().anyMatch(e->e.getMessage()!=null&&e.getMessage().contains("render workspace")),"repeated mention with long nickname rejects before native send");r.close();
    Trace.reset();c=context();v=cfg();v.put(P+"prompt_type","card");String cardTitle="T".repeat(4096),cardDesc="D".repeat(8192);v.put(P+"join_card_title",cardTitle);v.put(P+"join_card_desc",cardDesc);Trace.cardSuccess=false;
    r=new GroupLeaveReplyRuntime(c,new android.content.Context(),3180,ReplyChecks.class.getClassLoader(),v,(g,m,s)->new GroupLeaveReplyRuntime.MemberInfo("user","Group","","","","","avatar:test"),c::report);
    check(r.onMemberChange("join",G,"u",""),"card fallback chain admitted");drain(c);check(Trace.events.equals(List.of("card:avatar:test","text:"+cardTitle+"\n"+cardDesc)),"card failure uses complete joinedLength fallback without truncation");check(c.errors.isEmpty(),"valid card fallback reports no error");r.close();
  }
  static int size(String s){return s.length();}
 static String denseTemplates(){StringBuilder b=new StringBuilder("[");for(int i=0;;i++){String row=(i==0?"":",")+"{\"id\":\""+Integer.toString(i,36)+"\",\"name\":\"a\"}";if(b.length()+row.length()+1>262144)break;b.append(row);}return b.append(']').toString();}
 static String denseBindings(){StringBuilder b=new StringBuilder("[");for(int i=0;;i++){String row=(i==0?"":",")+"{\"groupId\":\"b"+Integer.toString(i,36)+"\",\"label\":\"a\",\"templateId\":\"0\"}";if(b.length()+row.length()+1>131072)break;b.append(row);}return b.append(']').toString();}
 static void graph()throws Exception{
  Trace.reset();var c=context();var v=cfg();JSONArray templates=new JSONArray(denseTemplates()),bindings=new JSONArray(denseBindings());JSONObject overrides=new JSONObject();for(int i=0;i<512;i++)overrides.put("g"+i,new JSONObject());
  String[] text={"joinText","leftText","joinCardTitle","leftCardTitle","joinCardDesc","leftCardDesc"};for(String f:text)for(int i=0;i<512;i++)overrides.getJSONObject("g"+i).put(f,"");
  int overrideChars=overrides.toString().length();JSONObject denseFields=new JSONObject();for(String f:List.of("joinImages","leftImages","joinVoices","leftVoices","joinEmojis","leftEmojis","joinVideos","leftVideos","joinFiles","leftFiles"))denseFields.put(f,new JSONArray());
  for(String f:List.of("promptDelayMs","imageDelayMs","voiceDelayMs","emojiDelayMs","videoDelayMs","fileDelayMs","favoriteDelayMs"))denseFields.put(f,0);
  denseFields.put("joinFavorites","").put("leftFavorites","").put("mediaSequence","").put("promptType","text").put("bothOrder","text_first").put("mediaMode","none").put("mediaOrder","none").put("delayMode","global");
  for(String f:denseFields.keySet())for(int i=0;i<512;i++){Object val=denseFields.get(f);int extra=f.length()+4+JSONObject.valueToString(val).length();if(overrideChars+extra>262144)break;overrides.getJSONObject("g"+i).put(f,val);overrideChars+=extra;}
  int remain=262144-overrides.toString().length();overrides.getJSONObject("g0").put("joinText","x".repeat(remain));check(overrides.toString().length()==262144,"override reaches exact JSON character cap");
  String groupList=String.join("|",java.util.stream.IntStream.range(0,512).mapToObj(i->"g"+i).toList());groupList=" ".repeat(32768-groupList.length())+groupList;
  for(String f:List.of("notice_groups","listen_groups","join_disabled_groups","left_disabled_groups"))v.put(P+f,groupList);
  v.put(P+"group_overrides",overrides.toString());v.put(P+"reply_templates",templates.toString());v.put(P+"reply_template_bindings",bindings.toString());
  for(String f:List.of("join_images","left_images","join_voices","left_voices","join_emojis","left_emojis","join_videos","left_videos","join_files","left_files"))v.put(P+f," ".repeat(65536));
  for(String f:List.of("join_favorites","left_favorites"))v.put(P+f,"0".repeat(65535)+"1");for(String f:List.of("join_text","left_text"))v.put(P+f,"x".repeat(32768));for(String f:List.of("join_card_title","left_card_title"))v.put(P+f,"x".repeat(4096));for(String f:List.of("join_card_desc","left_card_desc"))v.put(P+f,"x".repeat(8192));
  for(String f:List.of("leave_notice_text","invite_notice_text"))v.put(P+f,"x".repeat(32768));v.put(P+"notice_scope","x".repeat(16));v.put(P+"wxid_color","x".repeat(64));v.put(P+"media_sequence","x".repeat(1024));
  GroupLeaveMonitorMedia.validateConfiguration(v);for(var k:GroupLeaveMonitorSettings.ALL_SETTINGS)check(valid(k,v.get(k.id())),"SettingKey accepts "+k.id());
  v.put("foreign.secret","z".repeat(100000));var r=runtime(c,v);Map<?,?> kept=(Map<?,?>)field(r,"fullConfig");check(!kept.containsKey("foreign.secret")&&!kept.containsKey(P+"group_overrides")&&!kept.containsKey(P+"reply_templates"),"only reply scalar subset retained");
  int ts=((Map<?,?>)field(r,"templatesById")).size(),bs=((Map<?,?>)field(r,"bindingsByGroup")).size();check(ts==templates.length()&&ts>1000,"all dense templates retained");check(bs==bindings.length()&&bs>512,"bindings have no arbitrary512 cap");
  long weight=c.bytes.used()-128L*1024;check(weight<16L*1024*1024,"derived16MiB config allowance");
  var seen=new java.util.IdentityHashMap<Object,Boolean>();Map<String,Object> framework=new HashMap<>();for(var k:GroupLeaveMonitorSettings.ALL_SETTINGS)framework.put(k.id(),v.get(k.id()));long recomputed=512;for(Object part:List.of(kept,framework,field(r,"groupOverrides"),field(r,"templatesById"),field(r,"bindingsByGroup")))recomputed+=(Long)call(r,"graphWeight",part,seen);check(recomputed==weight,"full framework and parsed graph charge reproduced");
  long tw=(Long)call(r,"graphWeight",field(r,"templatesById"),new java.util.IdentityHashMap<>()),ow=(Long)call(r,"graphWeight",field(r,"groupOverrides"),new java.util.IdentityHashMap<>()),bw=(Long)call(r,"graphWeight",field(r,"bindingsByGroup"),new java.util.IdentityHashMap<>());check(tw<=24L*262144+512&&ow<=16L*262144+512L*256&&bw<=8L*131072+96,"component graph derivation bounds");
  System.out.println("GRAPH {\"templates\":"+ts+",\"bindings\":"+bs+",\"overrideChars\":"+size(overrides.toString())+",\"templateChars\":"+size(templates.toString())+",\"bindingChars\":"+size(bindings.toString())+",\"estimatedConfigBytes\":"+weight+",\"templateGraphBytes\":"+tw+",\"overrideGraphBytes\":"+ow+",\"bindingGraphBytes\":"+bw+",\"chargedIdentities\":"+seen.size()+"}");r.close();check(c.bytes.used()==0,"large graph cleanup");
 }
 static <T> boolean valid(com.nice.mm.core.config.SettingKey<T> key,Object value){return key.accepts(value);}
 public static void main(String[] args)throws Exception{constructionEnvelope();capacity();orderAndExit();closeAndValues();precedenceAndMentions();rejectionAndRetries();renderCapacity();favoriteCleanup();graph();System.out.println("PASS: "+checks+" reply capacity, cursor, afterExit, complete values, precedence, mentions and dense graph checks; explicit JVM doubles");}
}'''
fixtures['MonitorFavoriteChecks.java'] = r'''import com.nice.mm.runtime.host.payment.*;import com.nice.mm.core.feature.FeatureContext;
public class MonitorFavoriteChecks {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static long permits(String f)throws Exception{var x=PaymentFavoriteSender.class.getDeclaredField(f);x.setAccessible(true);return ((com.nice.mm.core.lifecycle.ResourceBudget)x.get(null)).used();}
 static PaymentFavoriteSender sender(FeatureContext c,PaymentDirectory d)throws Exception{return new PaymentFavoriteSender(c,new android.content.Context(),3180,MonitorFavoriteChecks.class.getClassLoader(),d);}
 public static void main(String[] args)throws Exception{
  android.os.SystemClock.now=0;com.tencent.mm.vfs.z6.exists=false;com.tencent.mm.vfs.z6.fail=false;com.tencent.mm.vfs.z6.bytes=1;PaymentComponentQueue.jobs.clear();
  var c=new FeatureContext();c.featureId="group_leave_monitor";c.holdExits=true;var d=new PaymentDirectory();var s=sender(c,d);
  for(int i=0;i<32;i++)check(s.send("u"+i,"1"),"admit32");check(!s.send("overflow","1"),"reject33");check(permits("MONITOR_DOWNLOADS")==32&&permits("DOWNLOADS")==0,"isolated pending partition");
  c.drain();check(c.heldTasks==32&&PaymentComponentQueue.jobs.isEmpty(),"polls await actual afterExit");c.releaseExits();check(c.heldTasks==0&&PaymentComponentQueue.jobs.size()==32,"poll only after exit");
  com.tencent.mm.vfs.z6.exists=true;PaymentComponentQueue.drain();c.drain();com.tencent.mm.vfs.z6.exists=false;check(permits("MONITOR_DOWNLOADS")==32&&!s.send("overflow2","1"),"terminal tasks keep pending admissions through exit");c.releaseExits();check(permits("MONITOR_DOWNLOADS")==0&&c.maxHeldTasks==32,"strict32 monitor tasks");check(c.plainSubmits==0&&c.exitSubmits==64,"monitor afterExit overload only");c.close();
  c=new FeatureContext();c.featureId="group_leave_monitor";c.holdExits=true;d=new PaymentDirectory();s=sender(c,d);check(s.send("u","1"),"admit close case");c.close();check(permits("MONITOR_DOWNLOADS")==1,"queued task charged after close");c.drain();check(permits("MONITOR_DOWNLOADS")==1,"charged until afterExit");c.releaseExits();check(permits("MONITOR_DOWNLOADS")==0,"queued cancellation cleanup");
  c=new FeatureContext();d=new PaymentDirectory();s=sender(c,d);check(s.send("legacy","1"),"legacy admitted");c.drain();check(c.plainSubmits==1&&c.exitSubmits==0,"legacy still original submit path");c.close();check(permits("DOWNLOADS")==0&&permits("MONITOR_ACTIVE_DOWNLOADS")==0&&permits("MONITOR_VFS_COPIES")==0,"all partitions clear");
  android.os.SystemClock.now=0;PaymentComponentQueue.jobs.clear();c=new FeatureContext();c.featureId="group_leave_monitor";d=new PaymentDirectory();s=sender(c,d);c.reject=true;try{s.send("rejected","1");throw new AssertionError("monitor worker should reject");}catch(java.util.concurrent.RejectedExecutionException expected){}check(permits("MONITOR_DOWNLOADS")==0,"monitor submit rejection releases pending permit");c.close();
  c=new FeatureContext();c.featureId="group_leave_monitor";d=new PaymentDirectory();s=sender(c,d);check(s.send("account","1"),"monitor account case admitted");int downloads=tc2.s2.downloads;d.changed=true;c.drain();check(tc2.s2.downloads==downloads&&permits("MONITOR_DOWNLOADS")==0,"monitor account change prevents native download");c.close();
  c=new FeatureContext();c.featureId="group_leave_monitor";d=new PaymentDirectory();s=sender(c,d);check(s.send("deadline","1"),"monitor deadline admitted");android.os.SystemClock.now=60001;c.drain();check(permits("MONITOR_DOWNLOADS")==0&&tc2.s2.downloads==downloads,"monitor deadline checked at worker entry");c.close();
  android.os.SystemClock.now=0;c=new FeatureContext();c.featureId="group_leave_monitor";d=new PaymentDirectory();s=sender(c,d);check(s.send("callback","1"),"monitor callback admitted");PaymentComponentQueue.reject=true;c.drain();PaymentComponentQueue.reject=false;check(permits("MONITOR_DOWNLOADS")==0,"monitor callback rejection releases reservation");c.close();
  var monitorContext=new FeatureContext();monitorContext.featureId="group_leave_monitor";var legacyContext=new FeatureContext();var monitorSender=sender(monitorContext,new PaymentDirectory());var legacySender=sender(legacyContext,new PaymentDirectory());for(int i=0;i<32;i++){check(monitorSender.send("m"+i,"1"),"monitor partition admit");check(legacySender.send("l"+i,"1"),"legacy partition admit");}check(permits("DOWNLOADS")==32&&permits("MONITOR_DOWNLOADS")==32,"both independent32 partitions simultaneously full");legacyContext.close();check(permits("DOWNLOADS")==0&&permits("MONITOR_DOWNLOADS")==32,"legacy close preserves monitor admission");monitorContext.close();monitorContext.drain();legacyContext.drain();monitorContext.close();check(permits("MONITOR_DOWNLOADS")==0,"parallel partition cleanup");
  System.out.println("PASS: production monitor favorite32/33 boundary, afterExit, terminal retention, queued close, account/deadline/submit/callback rejection, simultaneously full independent partitions and unchanged legacy scheduling; explicit JVM doubles");
 }}'''

sources = [
    'core/src/main/java/com/nice/mm/core/config/BackupPolicy.java',
    'core/src/main/java/com/nice/mm/core/config/SettingKey.java',
    'core/src/main/java/com/nice/mm/core/feature/GroupLeaveMonitorSettings.java',
    'core/src/main/java/com/nice/mm/core/lifecycle/BudgetCache.java',
    'core/src/main/java/com/nice/mm/core/lifecycle/ResourceBudget.java',
    'core/src/main/java/com/nice/mm/core/lifecycle/DeferredCleanup.java',
    'core/src/main/java/com/nice/mm/core/lifecycle/ResourceScope.java',
    'core/src/main/java/com/nice/mm/core/realtail/GroupRealNameTailRules.java',
    'core/src/main/java/com/nice/mm/core/realtail/GroupRealNameTailStore.java',
    'core/src/main/java/com/nice/mm/core/host/HostReflection.java',
    'runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveReplyRuntime.java',
    'runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveReplyCardSender.java',
    'runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveNoticeText.java',
    'runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveLinks.java',
    'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentFavoriteSender.java',
    'runtime/src/main/java/com/nice/mm/runtime/config/GroupLeaveMonitorMedia.java',
]
json_jar = Path('/tmp/join-json-20240303.jar')
if not json_jar.is_file():
    raise FileNotFoundError(json_jar)
with tempfile.TemporaryDirectory(prefix='nice-group-reply-jvm-') as temp:
    tmp = Path(temp)
    java = []
    for name, text in fixtures.items():
        path = tmp / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        java.append(str(path))
    subprocess.run(['javac', '--release', '17', '-cp', str(json_jar), '-d', temp,
                    *java, *[str(root / p) for p in sources]], check=True)
    report = {}
    for main in ['FavoriteChecks', 'ReplyChecks', 'MonitorFavoriteChecks']:
        run = subprocess.run(['java', '-cp', temp + ':' + str(json_jar), main],
                             check=True, text=True, stdout=subprocess.PIPE, timeout=90)
        print(run.stdout, end='')
        report[main] = run.stdout
        for line in run.stdout.splitlines():
            if line.startswith('GRAPH '):
                report['graph'] = json.loads(line[6:])
    if len(sys.argv) > 1:
        Path(sys.argv[1]).write_text(json.dumps(report, indent=2, ensure_ascii=False) + '\n')
