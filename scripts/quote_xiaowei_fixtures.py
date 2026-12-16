"""Exact image-Finish contract doubles; native scheduling and upload are deliberately synthetic."""

FIXTURES = {
    'android/content/Context.java': 'package android.content; public class Context {}',
    'android/app/Application.java': '''package android.app; public class Application extends android.content.Context {
public ClassLoader getClassLoader(){return getClass().getClassLoader();}}''',
    'android/os/Looper.java': '''package android.os; public class Looper {
private static final Looper MAIN=new Looper();public static boolean onMain;
public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return onMain?MAIN:null;}}''',
    'android/os/Handler.java': '''package android.os; public class Handler {
private static final java.util.ArrayDeque<Runnable> QUEUE=new java.util.ArrayDeque<>();
public static boolean reject;public Handler(Looper ignored){}
public boolean post(Runnable r){if(reject)return false;QUEUE.addLast(r);return true;}
public static void drain(){boolean old=Looper.onMain;Looper.onMain=true;try{
for(int i=0;!QUEUE.isEmpty();i++){if(i>32)throw new AssertionError("unbounded main loop");QUEUE.removeFirst().run();}
}finally{Looper.onMain=old;}}}''',
    'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;
public final class FeatureContext {
public boolean active=true;public int recoveries;public final java.util.List<Throwable> errors=new java.util.ArrayList<>();
private final java.util.ArrayDeque<Runnable> work=new java.util.ArrayDeque<>();
public com.nice.mm.core.host.HostProfile hostProfile(){return com.nice.mm.core.host.HostProfile.V8080_3220;}
public boolean isActive(){return active;}public void report(Throwable e){if(active)errors.add(e);}
public void reportCleanup(Throwable e){errors.add(e);}public void requestCleanup(){recoveries++;}
public java.util.concurrent.Future<?> submit(Runnable r,Runnable exit){
if(!active||work.size()>=2)throw new java.util.concurrent.RejectedExecutionException();
java.util.concurrent.FutureTask<Void> f=new java.util.concurrent.FutureTask<>(()->{if(active)r.run();},null);
work.add(()->{try{f.run();}finally{exit.run();}});return f;}
public java.util.concurrent.Future<?> submit(Runnable r){return submit(r,()->{});}
public void flush(){while(!work.isEmpty())work.removeFirst().run();}}''',
    'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
public final class HostEnvironment {public static void requireWorker(){if(android.os.Looper.onMain)throw new AssertionError("main worker action");}}''',
    'com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiRuntime.java': '''package com.nice.mm.runtime.host.quotexiaowei;
final class QuoteXiaoweiRuntime {interface Sender extends com.nice.mm.core.lifecycle.DeferredCleanup {
void send(String a,String t,String o,java.io.File f,java.util.function.BooleanSupplier c,Runnable d,java.util.function.Consumer<Boolean> q)throws Exception;}}''',
    'fi5/m.java': 'package fi5; public interface m {}',
    'fi5/n0.java': '''package fi5; public final class n0 {
public static final xa0.w MANAGER=new xa0.w();public static final lt5.d5 SENDER=new lt5.d5();
public static m c(Class<?> key){return key==pt.d1.class?MANAGER:key==ep3.c1.class?SENDER:null;}}''',
    'pt/d1.java': 'package pt; public interface d1 extends fi5.m {}',
    'ep3/c1.java': 'package ep3; public interface c1 extends fi5.m {}',
    'w41/l7.java': 'package w41; public class l7 {}',
    'ta0/b.java': 'package ta0; public interface b {void Ke(c event);}',
    'ta0/d.java': '''package ta0; public enum d {Start,Progress,Finish;public static final d f=Finish;}''',
    'ta0/g.java': '''package ta0; public class g {public final String a,c,d,f;
public g(String path,String account,String talker,String id){a=path;c=account;d=talker;f=id;}}''',
    'ta0/c.java': '''package ta0; public class c {public final g a;public final d b;public boolean f;
public c(g params,d stage,boolean success){a=params;b=stage;f=success;}}''',
    'xa0/w.java': '''package xa0; public class w implements pt.d1 {
public boolean failRemove;public final java.util.HashSet<ta0.b> listeners=new java.util.HashSet<>();
public void Mj(ta0.b b){if(!android.os.Looper.onMain)throw new AssertionError("add off main");listeners.add(b);}
public void Tj(ta0.b b){if(!android.os.Looper.onMain)throw new AssertionError("remove off main");
if(failRemove)throw new IllegalStateException("unregister failed");listeners.remove(b);}
public void emit(ta0.c event){boolean old=android.os.Looper.onMain;android.os.Looper.onMain=true;
try{for(ta0.b b:listeners)b.Ke(event);}finally{android.os.Looper.onMain=old;}}}''',
    'lt5/d5.java': '''package lt5; public class d5 implements ep3.c1 {
public static int sends;public static boolean throwAfter;public static ta0.g params;
public void Mj(android.content.Context app,String target,String path,int type,String a,String b,w41.l7 info){
if(android.os.Looper.onMain)throw new AssertionError("send on main");sends++;params=new ta0.g(path,"account-a",target,"native-id");
if(throwAfter)throw new IllegalStateException("accepted then threw");}}''',
}
