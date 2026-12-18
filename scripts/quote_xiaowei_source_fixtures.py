"""The exact 3220 source/descriptor contracts, with native storage and decode bodies replaced."""
from quote_xiaowei_runtime_fixtures import fixtures


def source_fixtures():
    values = fixtures(include_queue=False)
    values.pop('com/nice/mm/runtime/host/quotexiaowei/QuoteSourceMedia.java')
    values.pop('com/nice/mm/runtime/host/quotexiaowei/QuoteImageSender.java')
    values.pop('com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiBridge.java')
    values['com/nice/mm/core/feature/FeatureContext.java'] = values[
        'com/nice/mm/core/feature/FeatureContext.java'].replace('public boolean isActive()', '''
 public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return cache(null);}
public <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
com.nice.mm.core.host.CapabilityKey<T> key,com.nice.mm.core.lifecycle.DeferredCleanup owner){
return new com.nice.mm.core.host.CapabilityLease<T>() {
@SuppressWarnings("unchecked") public T get(){return (T)new com.nice.mm.runtime.host.HostDirectory();}public void close(){}};}
public boolean isActive()''')
    values.update({
        'android/view/View.java': '''package android.view;public class View {
public Object tag;public boolean shown=true;public Object getTag(){return tag;}public boolean isShown(){return shown;}}''',
        'android/graphics/Bitmap.java': 'package android.graphics;public class Bitmap {}',
        'android/graphics/BitmapFactory.java': '''package android.graphics;public class BitmapFactory {
public static int width=100,height=50;public static class Options {public boolean inJustDecodeBounds;public int outWidth,outHeight;}
public static Bitmap decodeFile(String p,Options o){if(!o.inJustDecodeBounds)throw new AssertionError("full decode");
try(var input=new java.io.FileInputStream(p)){
 if(input.read()!='I'||input.read()!='M'||input.read()!='G'){o.outWidth=o.outHeight=-1;return null;}
}catch(java.io.IOException error){throw new AssertionError(error);}
o.outWidth=width;o.outHeight=height;return null;}}''',
        'com/nice/mm/runtime/host/HostDirectory.java': '''package com.nice.mm.runtime.host;public class HostDirectory implements AutoCloseable {
public static Object DB=new Object();public static String account="account-a";
public String account(){return account;}public Object databaseIdentity(){return DB;}public void close(){}}''',
        'com/nice/mm/runtime/host/HostDomains.java': '''package com.nice.mm.runtime.host;public final class HostDomains {
public static final com.nice.mm.core.host.CapabilityKey<HostDirectory> DIRECTORY=new com.nice.mm.core.host.CapabilityKey<>("host.directory",HostDirectory.class);}''',
        'com/nice/mm/runtime/platform/MessageStorage.java': '''package com.nice.mm.runtime.platform;public class MessageStorage {
public MessageStorage(ClassLoader l,com.nice.mm.core.host.HostProfile p){}public Object get(){return new com.tencent.mm.storage.g9();}}''',
        'zp0/j1.java': '''package zp0;public class j1 {public static boolean mediaReady=true;
public static class Storage {public Object f=com.nice.mm.runtime.host.HostDirectory.DB;public boolean m(){return mediaReady;}}
public static Storage x(){return new Storage();}public static boolean a(){return true;}}''',
        'w41/z1.java': '''package w41;public class z1 {public static String u(){return com.nice.mm.runtime.host.HostDirectory.account;}}''',
        'com/tencent/mm/storage/f9.java': '''package com.tencent.mm.storage;public class f9 {
public long field_msgId=10,field_msgSvrId=20;public int field_type=3,field_isSend=0,F;
public String field_talker="fixed@chatroom",field_content="sender:\\n<msg><img /></msg>";}''',
        'com/tencent/mm/storage/g9.java': '''package com.tencent.mm.storage;public class g9 {
public static f9 row;public f9 U3(String talker,long server){return row;}
public f9 O3(String talker,long sequence){throw new AssertionError("8080 O3 is sequence, not server-ID");}}''',
        'com/tencent/mm/storage/ca.java': '''package com.tencent.mm.storage;public class ca {public f9 a;}''',
        'com/tencent/mm/pluginsdk/ui/chat/f5.java': '''package com.tencent.mm.pluginsdk.ui.chat;public interface f5 {String c();}''',
        'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java': '''package com.tencent.mm.pluginsdk.ui.chat;public class ChatFooter {
public android.view.View N=new android.view.View();public f5 A3=()->"fixed@chatroom";
public boolean Q0(String text,Integer flags,java.util.HashMap<?,?> source){return true;}}''',
        'g61/a0.java': '''package g61;public class a0 {
public long a,b,o,q;public String e;public boolean ready;public boolean l(){return ready;}}''',
        'jv5/e0.java': 'package jv5;public enum e0 {g}',
        'ep3/u0.java': 'package ep3;public interface u0 extends fi5.m {}',
        'mc0/b.java': '''package mc0;public class b implements ep3.u0 {
public String Mj(com.tencent.mm.storage.f9 row,jv5.e0 kind,String name,String a,String b){
 if(row!=com.tencent.mm.storage.g9.row||kind!=jv5.e0.g||!a.isEmpty()||!b.isEmpty())throw new AssertionError();
 return name;}}''',
        'com/tencent/mm/plugin/msg/MsgIdTalker.java': '''package com.tencent.mm.plugin.msg;
public record MsgIdTalker(long id,String talker){}''',
        'com/tencent/mm/modelbase/n1.java': 'package com.tencent.mm.modelbase;public class n1 {}',
        'ma0/y.java': 'package ma0;public interface y extends fi5.m {}',
        'ma0/x.java': 'package ma0;public interface x {}',
        'la0/e.java': 'package la0;public class e implements ma0.y {public ma0.x Hj(){return g61.j.queue;}}',
        'ma0/w.java': '''package ma0;public interface w {
 void d(long i,long m,String t,int k,int scene,Object tag,int a,int b,String msg,com.tencent.mm.modelbase.n1 task);
 void l(long i,long m,String t,int k,int scene,Object tag);
 void o(long i,long m,String t,int k,int scene,Object tag,int a,int b,com.tencent.mm.modelbase.n1 task);}''',
        'g61/j.java': '''package g61;import com.tencent.mm.plugin.msg.MsgIdTalker;
public class j implements ma0.x {
 public static final j queue=new j();public int code,mode,adds,removes;public long id;
 public MsgIdTalker source;public Object tag;public ma0.w listener;
 public int b(long i,MsgIdTalker s,int k,Object token,int scene,ma0.w w,int delay,boolean urgent){
  if(s.id()!=10||!s.talker().equals("fixed@chatroom")||i!=71||urgent||delay!=0)throw new AssertionError();
  id=i;source=s;mode=k;tag=token;listener=w;adds++;return code;}
 public boolean g(long i,MsgIdTalker s,int k,ma0.w w){
  if(w!=listener||i!=id||s!=source||k!=mode)throw new AssertionError("removed another listener");
  removes++;return true;}
 public void done(int error){listener.d(id,source.id(),source.talker(),mode,0,tag,0,error,null,null);}}''',
        'g61/a1.java': '''package g61;public class a1 {public static boolean available=true;public static k0 Hj(){return available?new k0():null;}}''',
        'g61/k0.java': '''package g61;public class k0 {public static String path;public static Runnable read=()->{};
public static a0 normal=new a0(),hd;
public a0 K3(String talker,long server){if(server!=20||!talker.equals("fixed@chatroom"))throw new AssertionError();return normal;}
public a0 u3(Long id){if(id!=normal.q)throw new AssertionError();return hd;}
public String M2(com.tencent.mm.storage.f9 row){read.run();return path;}}''',
        'com/tencent/mm/vfs/z6.java': '''package com.tencent.mm.vfs;public class z6 {
public static byte[] logical;public static long bytes;public static int opens;public static boolean missing;
public static Runnable onOpen=()->{};
public static java.io.InputStream E(String path)throws Exception {
com.nice.mm.runtime.host.HostEnvironment.requireWorker();opens++;onOpen.run();
if(missing)throw new java.io.FileNotFoundException();
return logical==null?new java.io.FileInputStream(path):new java.io.ByteArrayInputStream(logical);}
public static boolean j(String path){return new java.io.File(path).isFile();}
public static long k(String path){return bytes!=0?bytes:new java.io.File(path).length();}}''',
        'com/tencent/mm/graphics/e.java': '''package com.tencent.mm.graphics;public class e {
public static int width=640;public static Runnable onBounds=()->{};
public static android.graphics.Bitmap d(String path,android.graphics.BitmapFactory.Options o){
 if(!o.inJustDecodeBounds)throw new AssertionError("host pixel decode");
 o.outWidth=width;o.outHeight=480;onBounds.run();return null;}}''',
        'fi5/m.java': 'package fi5;public interface m {}',
        'fi5/n0.java': '''package fi5;public class n0 {
public static m c(Class<?> key){
if(key==ma0.y.class)return new la0.e();if(key==ep3.u0.class)return new mc0.b();
if(key!=u72.v.class)throw new AssertionError("service key");return new r72.z();}}''',
        'u72/v.java': 'package u72;public interface v extends fi5.m {}',
        'r72/z.java': '''package r72;public class z implements u72.v {
public static int calls,code;public static byte[] output={'I','M','G',9};public static Runnable during=()->{};
public int Rj(String source,String target,int scene)throws Exception{
 if(scene!=1||source.equals(target)||android.os.Looper.onMain)throw new AssertionError("unsafe conversion");
 calls++;java.nio.file.Files.write(java.nio.file.Path.of(target),output);during.run();return code;}}''',
        'y95/a.java': '''package y95;public class a {
public static String big="big-file",mid="mid-file",key="aes-key",md5="0123456789abcdef0123456789abcdef";
public static String seen;public a(){}public a fromXml(String raw){seen=raw;return this;}
public String j(){return big;}public String k(){return mid;}public String getAeskey(){return key;}public String getMd5(){return md5;}}''',
    })
    return values
