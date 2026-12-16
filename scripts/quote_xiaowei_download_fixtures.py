"""Reduced contracts from the offline 8.0.80/3220 classes11.dex inspection.

The relevant descriptors are l0.b, l0.a(String,String,String,String,long,k0), the empty
k0 interface, and uy.b(AtomicBoolean,String[],CountDownLatch). ZIDL_F2KhLrsEK.ZIDL_AX
decodes UTF-8, casts k0 to uy.b, sets success/path, then calls CountDownLatch.countDown.
These are small protocol substitutes, not copied host class bodies. The request is
entirely fake; completion does not establish release of the native holder's JNI tail.
"""

FIXTURES = {
    'android/app/Application.java': '''package android.app;
public class Application {public ClassLoader getClassLoader(){return getClass().getClassLoader();}}''',
    'com/nice/mm/core/host/HostProfile.java': '''package com.nice.mm.core.host;
public enum HostProfile {V8080_3220,V8078_3180}''',
    'com/nice/mm/core/lifecycle/BudgetCache.java': '''package com.nice.mm.core.lifecycle;
public class BudgetCache<K,V> {public V get(K key){return null;}public void put(K key,V value,long bytes){}}''',
    'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;
import com.nice.mm.core.host.HostProfile;
public final class FeatureContext {
public boolean active=true;public HostProfile profile=HostProfile.V8080_3220;public int reports;
public boolean isActive(){return active;}public HostProfile hostProfile(){return profile;}
public void reportCleanup(Throwable failure){reports++;}
public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return new com.nice.mm.core.lifecycle.BudgetCache<>();}}''',
    'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
public final class HostEnvironment {public static boolean worker=true;
public static void requireWorker(){if(!worker)throw new IllegalStateException("main thread");}}''',
    'com/tencent/wechat/aff/chatbot/k0.java': '''package com.tencent.wechat.aff.chatbot;
public interface k0 {}''',
    'uy/b.java': '''package uy;
public final class b implements com.tencent.wechat.aff.chatbot.k0 {
public final java.util.concurrent.atomic.AtomicBoolean a;public final String[] b;
public final java.util.concurrent.CountDownLatch c;
public b(java.util.concurrent.atomic.AtomicBoolean flag,String[] path,java.util.concurrent.CountDownLatch done){
a=flag;b=path;c=done;}}''',
    'com/tencent/wechat/aff/chatbot/l0.java': '''package com.tencent.wechat.aff.chatbot;
public final class l0 {
public static l0 b=new l0();public static java.util.function.Consumer<Request> action=request->{};
public static Request last;public static int calls;
public static final class Request {
public final String url,fileId,aesKey,fileType;public final long msgSvrId;public final k0 callback;
Request(String u,String id,String key,String type,long svr,k0 holder){
url=u;fileId=id;aesKey=key;fileType=type;msgSvrId=svr;callback=holder;}
public void finish(boolean success,String path){
// Bytecode-equivalent order of the concrete JNI callback's relevant operations.
String decoded=new String(path.getBytes(java.nio.charset.StandardCharsets.UTF_8),java.nio.charset.StandardCharsets.UTF_8);
uy.b holder=(uy.b)callback;holder.a.set(success);holder.b[0]=decoded;holder.c.countDown();}}
public void a(String url,String id,String aes,String type,long msgSvrId,k0 completion){
calls++;last=new Request(url,id,aes,type,msgSvrId,completion);action.accept(last);}
public static void reset(){calls=0;last=null;b=new l0();action=request->{};}}
''',
}
