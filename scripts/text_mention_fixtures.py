"""The verified text-worker/PPC/repair descriptors with synthetic native bodies."""


def native_types():
    return {
        'com/tencent/mm/ui/chatting/component/om.java': '''package com.tencent.mm.ui.chatting.component;
public class om {public void Q(int request,int result,android.content.Intent intent){}}
''',
        'com/tencent/mm/ui/chatting/component/pm.java': '''package com.tencent.mm.ui.chatting.component;
public class pm implements Runnable {
    public final String m,n; public final int o; public final java.util.Map<String,String> p;
    public pm(om composer,boolean local,String name,com.tencent.mm.storage.y3 contact,String suffix,boolean trace,
              String current,String room,String body,int flags,java.util.Map<String,String> source,
              String quote,String biz,tn3.f4 ticket,android.content.Context context){m=room;n=body;o=flags;p=source;}
    public void run(){}
}
''',
        'tn3/f4.java': 'package tn3;public class f4 {}',
        'r96/l.java': 'package r96;public interface l {}',
        'ph0/f.java': '''package ph0;
public class f {public final String a,b; public final java.util.Map<String,String> g;
    public f(String room,String text,java.util.Map<String,String> source){a=room;b=text;g=source;}}
''',
        'qh0/p.java': '''package qh0;
public class p {public final ph0.f i; public p(ph0.f args){i=args;}
    public Object C(r96.l callback,kotlin.coroutines.Continuation<?> continuation){return null;}}
''',
        'v51/r1.java': '''package v51;
public class r1 {public String b,d; public Object h;
    public r1(String room,String text,Object source){b=room;d=text;h=source;}}
''',
        'lf5/z.java': 'package lf5;public class z {}',
        'of5/b.java': 'package of5;public class b {}',
        'x51/q.java': '''package x51;
public class q {private final v51.r1 params; public q(v51.r1 params){this.params=params;}
    public v51.r1 j(){return params;}
    public Object i(lf5.z state,of5.b input,kotlin.coroutines.Continuation<?> continuation){return null;}}
''',
    }


def extend(fixtures):
    fixtures = dict(fixtures)
    key = 'com/nice/mm/runtime/host/HostDirectory.java'
    anchor = 'public java.util.List<String> members(String talker){return memberIds;}'
    assert anchor in fixtures[key]
    fixtures[key] = fixtures[key].replace(anchor, anchor + '''
 public static volatile Runnable textRead;
 public static volatile Object textDatabase;
 public static final java.util.concurrent.atomic.AtomicInteger textLoads=new java.util.concurrent.atomic.AtomicInteger();
 public java.util.List<String> members(Object db,String room){
   if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper() || db!=databaseIdentity() || !room.endsWith("@chatroom"))
      throw new AssertionError("Text roster must use the captured database on its native worker");
   textLoads.incrementAndGet(); Runnable action=textRead; if(action!=null)action.run(); return memberIds;
 }
''').replace('databaseIdentity(){return wrapper;}',
             'databaseIdentity(){return textDatabase==null?wrapper:textDatabase;}')
    key = 'android/widget/Toast.java'
    fixtures[key] = fixtures[key].replace('public void show(){}', 'public static int shown;public void show(){shown++;}')
    return fixtures
