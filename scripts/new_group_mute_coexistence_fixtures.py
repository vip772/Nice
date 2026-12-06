"""Explicit ordinary create-scene and Handler ABI for the real profile join observer.
The host body invokes u1.t so new-group-mute and the existing outer observer nest naturally.
"""
FIXTURES = {
'android/os/Handler.java': '''package android.os;
public class Handler {private static final java.util.ArrayDeque<Runnable> jobs=new java.util.ArrayDeque<>();
 public Handler(Looper l){} public boolean postDelayed(Runnable r,long d){jobs.addLast(r);return true;}
 public void removeCallbacks(Runnable r){jobs.remove(r);} public static void drain(){int count=0;while(!jobs.isEmpty()){
 if(++count>1000)throw new AssertionError("unbounded Handler work");jobs.removeFirst().run();}} }''',
'com/tencent/mm/network/s.java': 'package com.tencent.mm.network; public interface s{}',
'com/tencent/mm/network/y0.java': 'package com.tencent.mm.network; public interface y0{}',
'com/tencent/mm/modelbase/u0.java': 'package com.tencent.mm.modelbase; public interface u0{}',
'qn/o.java': '''package qn;
import java.util.*;import fixture.*;
public final class o {
 public final Holder e=new Holder();private final String room;
 public o(String room){this.room=room;e.a.a.f.add(new Member("other"));e.b.a.i.text=room;
 e.b.a.g=1;e.b.a.h.add(new Member("other"));}
 public static final class Member {public pc5.q16 d=new pc5.q16();public int e;public Member(String v){d.text=v;}}
 public static final class Request {public List<Member> f=new ArrayList<>();}
 public static final class RequestWrapper {public Request a=new Request();}
 public static final class Response {public pc5.q16 i=new pc5.q16();public int g;public List<Member> h=new ArrayList<>();}
 public static final class ResponseWrapper {public Response a=new Response();public int getRetCode(){return 0;}}
 public static final class Holder {public RequestWrapper a=new RequestWrapper();public ResponseWrapper b=new ResponseWrapper();}
 public int doScene(com.tencent.mm.network.s net,com.tencent.mm.modelbase.u0 callback){return (int)DensityHooks.call(o.class,"doScene",this,
 new Class<?>[]{com.tencent.mm.network.s.class,com.tencent.mm.modelbase.u0.class},new Object[]{net,callback},args->1);}
 public void onGYNetEnd(int id,int type,int code,String message,com.tencent.mm.network.y0 packet,byte[] bytes){
 DensityHooks.callVoid(o.class,"onGYNetEnd",this,new Class<?>[]{int.class,int.class,int.class,String.class,com.tencent.mm.network.y0.class,byte[].class},
 new Object[]{id,type,code,message,packet,bytes},args->{if(type==0&&code==0)b41.u1.t(room,new ArrayList<>(List.of("self","other")),"self");return null;});}
}''',
}
