"""Run image/file/emoji/voice production adapters for both exact host builds."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
fixtures = {
 'android/content/Context.java': 'package android.content;public class Context{public Context getApplicationContext(){return this;}}',
 'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;public class FeatureContext{public boolean active=true;public boolean isActive(){return active;}
 public void report(Throwable e){}public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return null;}}''',
 'com/nice/mm/core/lifecycle/BudgetCache.java': 'package com.nice.mm.core.lifecycle;public class BudgetCache<K,V>{public V get(K k){return null;}public void put(K k,V v,long s){}}',
 'com/nice/mm/runtime/host/HostEnvironment.java': 'package com.nice.mm.runtime.host;public class HostEnvironment{public static void requireWorker(){}}',
 'com/nice/mm/runtime/host/payment/PaymentVoiceCodec.java': '''package com.nice.mm.runtime.host.payment;public class PaymentVoiceCodec{public static int duration=1000;
 public PaymentVoiceCodec(com.nice.mm.core.feature.FeatureContext c,android.content.Context a){}public record Prepared(java.io.File file,int duration)implements AutoCloseable{public void close(){}}
 public Prepared prepare(java.io.File f){return new Prepared(f,duration);}}''',
 'ph5/n0.java': '''package ph5;public class n0{public static Runnable onGet;public static Object receiver;public static Object c(Class<?> type){if(onGet!=null)onGet.run();return receiver;}}''',
 'rn3/a1.java': 'package rn3;public interface a1{}',
 'b41/k7.java': 'package b41;public class k7{}',
 'qs5/v5.java': '''package qs5;public class v5 implements rn3.a1{public static int calls;public static Object[] last;public static RuntimeException failure;
 public void ij(android.content.Context context,String talker,String path,int flags,String a,String b,b41.k7 forward){calls++;last=new Object[]{context,talker,path,flags,a,b,forward};if(failure!=null)throw failure;}}''',
 'com/tencent/mm/opensdk/modelmsg/WXMediaMessage.java': 'package com.tencent.mm.opensdk.modelmsg;public class WXMediaMessage{public Object mediaObject;public String title,description;public byte[] thumbData;}',
 'com/tencent/mm/opensdk/modelmsg/WXFileObject.java': 'package com.tencent.mm.opensdk.modelmsg;public class WXFileObject{public String filePath;public WXFileObject(String path){filePath=path;}}',
 'com/tencent/mm/opensdk/modelmsg/WXMiniProgramObject.java': 'package com.tencent.mm.opensdk.modelmsg;public class WXMiniProgramObject{public String userName,path,webpageUrl;public int miniprogramType;}',
 'com/tencent/mm/pluginsdk/model/app/k0.java': '''package com.tencent.mm.pluginsdk.model.app;public class k0{public static String target;public static int calls,code;public static Runnable onAllocate;public static RuntimeException failure;
 public static String k(){return System.getProperty("java.io.tmpdir");}public static String f(String directory,String name,String ext){if(onAllocate!=null)onAllocate.run();return target;}
 public static int D(com.tencent.mm.opensdk.modelmsg.WXMediaMessage message,String appid,String name,String recipient,int scene,String id){calls++;last=new Object[]{message,appid,name,recipient,scene,id};if(failure!=null)throw failure;return code;}public static Object[] last;}''',
 'com/tencent/mm/storage/emotion/EmojiInfo.java': '''package com.tencent.mm.storage.emotion;public class EmojiInfo{public String field_md5,field_groupId,field_name,field_content;
 public int field_catalog,field_type,field_size,field_start,field_state,field_reserved4,field_temp;public EmojiInfo(String root){}}''',
 'com/tencent/mm/storage/e9.java': 'package com.tencent.mm.storage;public class e9{}',
 'p95/d.java': 'package p95;public class d{}',
 'com/tencent/mm/feature/emoji/b0.java': 'package com.tencent.mm.feature.emoji;public class b0{public static b72.h value=new b72.h();public b72.h fj(){return value;}}',
 'com/tencent/mm/plugin/emoji/model/EmojiLogic.java': 'package com.tencent.mm.plugin.emoji.model;public class EmojiLogic{public static String p(String base,String group,String md5){return base+md5;}}',
 'b72/h.java': '''package b72;public class h{public static String root;public static int calls;public static Object[] last;public static RuntimeException failure;public static Runnable onLookup;
 public static com.tencent.mm.storage.emotion.EmojiInfo value;public com.tencent.mm.storage.emotion.EmojiInfo N(String md5){if(onLookup!=null)onLookup.run();return value;}
 public String v(){return root;}public void Y(String recipient,com.tencent.mm.storage.emotion.EmojiInfo info,com.tencent.mm.storage.e9 message,p95.d data,int scene){calls++;last=new Object[]{recipient,info,message,data,scene};if(failure!=null)throw failure;}}''',
 'qv/h1.java': 'package qv;public interface h1{}',
 'ou5/x.java': 'package ou5;public class x{public static final x j=new x();}',
 'pv/p0.java': 'package pv;public class p0 implements qv.h1{public static String destination;public String ej(ou5.x resource,String name,boolean create){if(resource!=ou5.x.j||!create)throw new AssertionError();return destination;}}',
 'v61/d1.java': '''package v61;public class d1{public static int starts,finishes,removes;public static boolean accepted=true;public static Runnable onFinish;
 public static String h(String recipient,String prefix){starts++;if(!recipient.equals("talker")||!prefix.equals("silk_"))throw new AssertionError();return "voice";}
 public static boolean u(String name,int duration,int flags,com.tencent.mm.storage.e9 message,String source){finishes++;last=new Object[]{name,duration,flags,message,source};if(onFinish!=null)onFinish.run();return accepted;}
 public static boolean b(String name){removes++;return true;}public static Object[] last;}''',
 'com/tencent/mm/modelbase/m1.java': 'package com.tencent.mm.modelbase;public class m1{}',
 'v61/o.java': 'package v61;public class o extends com.tencent.mm.modelbase.m1{public Object mode;public o(String name,int flag){mode=flag;}public o(String name,boolean cdn){mode=cdn;}}',
 'com/tencent/mm/modelbase/r1.java': 'package com.tencent.mm.modelbase;public class r1{public static int calls;public static Object last;public static boolean accepted=true;public static RuntimeException failure;public boolean h(m1 request,int delay){calls++;last=request;if(failure!=null)throw failure;return accepted;}}',
 'gp0/j1.java': 'package gp0;public class j1{public static com.tencent.mm.modelbase.r1 e(){return new com.tencent.mm.modelbase.r1();}}',
 'MediaSenderChecks.java': '''import java.nio.file.*;import java.util.*;import java.util.concurrent.atomic.*;import com.nice.mm.runtime.host.payment.*;import com.nice.mm.core.feature.FeatureContext;
 public class MediaSenderChecks{static int assertions;static void check(boolean b){assertions++;if(!b)throw new AssertionError("check "+assertions+" "+Thread.currentThread().getStackTrace()[2]);}
 static void reset(){ph5.n0.onGet=null;qs5.v5.calls=0;qs5.v5.failure=null;com.tencent.mm.pluginsdk.model.app.k0.calls=0;com.tencent.mm.pluginsdk.model.app.k0.code=0;com.tencent.mm.pluginsdk.model.app.k0.failure=null;com.tencent.mm.pluginsdk.model.app.k0.onAllocate=null;b72.h.calls=0;b72.h.value=null;b72.h.failure=null;b72.h.onLookup=null;v61.d1.starts=v61.d1.finishes=v61.d1.removes=0;v61.d1.accepted=true;v61.d1.onFinish=null;com.tencent.mm.modelbase.r1.calls=0;com.tencent.mm.modelbase.r1.accepted=true;com.tencent.mm.modelbase.r1.failure=null;PaymentVoiceCodec.duration=1000;}
 public static void main(String[] args)throws Exception{var root=Files.createTempDirectory("media-senders");try{Path input=root.resolve("input.gif");Files.write(input,new byte[]{'G','I','F','8','9','a',1});var loader=MediaSenderChecks.class.getClassLoader();var platform=new android.content.Context();
 for(int cycle=0;cycle<20;cycle++){reset();var owner=new FeatureContext();var image=new PaymentImageSender(owner,platform,3180,loader);ph5.n0.receiver=new qs5.v5();check(image.send("talker",input.toString()));check(qs5.v5.calls==1&&qs5.v5.last[1].equals("talker")&&qs5.v5.last[2].equals(input.toString())&&qs5.v5.last[3].equals(0)&&qs5.v5.last[6]==null);
 check(!image.send("talker",input.toString(),()->false));ph5.n0.onGet=()->owner.active=false;check(!image.send("talker",input.toString()));check(qs5.v5.calls==1);owner.active=true;ph5.n0.onGet=null;
 var failure=new IllegalStateException("native");qs5.v5.failure=failure;try{image.send("talker",input.toString());throw new AssertionError();}catch(IllegalStateException e){check(e==failure);}check(qs5.v5.calls==2);
 var file=new PaymentFileSender(owner,3180,loader);var target=root.resolve("attach"+cycle);com.tencent.mm.pluginsdk.model.app.k0.target=target.toString();check(file.send("talker",input.toString()));check(Files.exists(target));var args0=com.tencent.mm.pluginsdk.model.app.k0.last;check(args0[3].equals("talker")&&args0[4].equals(2)&&((com.tencent.mm.opensdk.modelmsg.WXFileObject)((com.tencent.mm.opensdk.modelmsg.WXMediaMessage)args0[0]).mediaObject).filePath.equals(target.toString()));Files.delete(target);
 com.tencent.mm.pluginsdk.model.app.k0.code=-1;check(!file.send("talker",input.toString()));check(!Files.exists(target));com.tencent.mm.pluginsdk.model.app.k0.code=0;var guard=new AtomicBoolean(true);com.tencent.mm.pluginsdk.model.app.k0.onAllocate=()->guard.set(false);check(!file.send("talker",input.toString(),guard::get));check(!Files.exists(target));com.tencent.mm.pluginsdk.model.app.k0.onAllocate=null;
 b72.h.root=root.resolve("emoji"+cycle).toString();ph5.n0.receiver=new com.tencent.mm.feature.emoji.b0();var emoji=new PaymentEmojiSender(owner,3180,loader);check(emoji.send("talker",input.toString()));var info=(com.tencent.mm.storage.emotion.EmojiInfo)b72.h.last[1];check(info.field_catalog==65&&info.field_type==2&&info.field_size==7&&info.field_temp==1);check(b72.h.last[0].equals("talker")&&b72.h.last[2]==null&&b72.h.last[4].equals(0));check(!emoji.send("talker","not-md5"));b72.h.value=info;check(emoji.send("talker",info.field_md5));guard.set(true);b72.h.onLookup=()->guard.set(false);check(!emoji.send("talker",info.field_md5,guard::get));b72.h.onLookup=null;
 var voice=new PaymentVoiceSender(owner,platform,3180,loader);ph5.n0.receiver=new pv.p0();pv.p0.destination=root.resolve("voice"+cycle).toString();check(voice.send("talker",input.toString()));check(v61.d1.starts==1&&v61.d1.finishes==1&&v61.d1.removes==0&&com.tencent.mm.modelbase.r1.calls==1);check(v61.d1.last[1].equals(1000)&&v61.d1.last[2].equals(0)&&v61.d1.last[3]==null&&((v61.o)com.tencent.mm.modelbase.r1.last).mode.equals(0));Files.delete(Path.of(pv.p0.destination));
 com.tencent.mm.modelbase.r1.accepted=false;check(!voice.send("talker",input.toString()));check(v61.d1.removes==1);Files.delete(Path.of(pv.p0.destination));com.tencent.mm.modelbase.r1.accepted=true;PaymentVoiceCodec.duration=61000;check(voice.send("talker",input.toString()));check(v61.d1.last[1].equals(60000)&&((v61.o)com.tencent.mm.modelbase.r1.last).mode.equals(true));Files.delete(Path.of(pv.p0.destination));
 guard.set(true);v61.d1.onFinish=()->guard.set(false);int calls=com.tencent.mm.modelbase.r1.calls;check(!voice.send("talker",input.toString(),guard::get));check(com.tencent.mm.modelbase.r1.calls==calls&&v61.d1.removes==2);Files.delete(Path.of(pv.p0.destination));owner.active=false;check(!voice.send("talker",input.toString())&&!file.send("talker",input.toString())&&!emoji.send("talker",input.toString()));}
 System.out.println("PASS image/file/emoji/voice "+assertions+" assertions;20 cycles exact native arguments, file collision-safe handoff/decline, emoji import/md5, voice upload/CDN/rollback, owner and operation invalidation; explicit codec/platform/host doubles");
 }finally{try(var walk=Files.walk(root)){for(var p:walk.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}}}
''',
}
for version in (3180, 3220):
    with tempfile.TemporaryDirectory(prefix='nice-media-dual-') as temporary:
        work = Path(temporary)
        sources = []
        for name, text in fixtures.items():
            if version == 3220:
                for old, new in [('3180','3220'),('ph5','fi5'),('rn3','ep3'),('a1','c1'),('qs5','lt5'),('v5','d5'),('b41','w41'),('k7','l7'),(' ij(', ' Mj('),
                                 ('b72','i82'),(' fj(', ' Ij('),(' String v()', ' String w()'),(' void Y(', ' void Z('),('storage.e9','storage.f9'),('storage/e9','storage/f9'),('class e9','class f9'),('p95','ga5'),
                                 ('qv','vv'),('pv','uv'),('ou5','jv5'),(' ej(', ' Hj('),('v61','q71'),('d1','e1'),('modelbase.m1','modelbase.n1'),('modelbase/m1','modelbase/n1'),('class m1','class n1'),('h(m1 ','h(n1 '),
                                 ('modelbase.r1','modelbase.s1'),('modelbase/r1','modelbase/s1'),('class r1','class s1'),('gp0','zp0'),(' int D(', ' int F(')]:
                    name, text = name.replace(old,new), text.replace(old,new)
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            sources.append(path)
        sources += [ROOT / ('runtime/src/main/java/com/nice/mm/runtime/host/payment/' + name + '.java') for name in
                    ('PaymentImageSender','PaymentFileSender','PaymentEmojiSender','PaymentVoiceSender','PaymentNetwork')]
        sources += [ROOT / ('core/src/main/java/com/nice/mm/core/host/' + path) for path in ('HostReflection.java','versions/HostVersions.java')]
        subprocess.run(['javac','--release','17','-d',str(work),*map(str,sources)],cwd=work,check=True)
        subprocess.run(['java','-cp',str(work),'MediaSenderChecks'],check=True,timeout=40)
        print('PASS media build',version,flush=True)
