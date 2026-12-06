"""Explicit 3180 host ABI doubles for new-group-mute production installer tests."""
FIXTURES = {
'fixture/GroupHost.java': '''package fixture;
import java.util.*;import java.util.concurrent.*;import com.tencent.mm.storage.y3;
public final class GroupHost {
 public static String account="self";public static int clock=2000,requests,saves,hostCalls,mode,push;
 public static boolean failHost,failSubmit,failSave,saveZero,createFalse,skipMembership;
 public static Runnable beforeHost=()->{},beforeSubmit=()->{};
 public static final Map<String,List<String>> members=new ConcurrentHashMap<>();
 public static final Map<String,y3> contacts=new ConcurrentHashMap<>();
 public static final RuntimeException FAILURE=new RuntimeException("host sentinel");
 public static void reset(){account="self";clock=2000;requests=0;saves=0;hostCalls=0;mode=0;push=-1;
 failHost=false;failSubmit=false;failSave=false;saveZero=false;createFalse=false;skipMembership=false;
 beforeHost=()->{};beforeSubmit=()->{};members.clear();contacts.clear();}
 public static pc5.yt4 command(String room,int time,String... users){var c=new pc5.yt4();c.Z1=room;c.L1=new pc5.zz();
 for(String user:users){var m=new pc5.a00();m.d=user;m.v=time;c.L1.e.add(m);}return c;}
 public static void contact(String room,int notify){var c=new y3();c.T=notify;c.nickname="unchanged";contacts.put(room,c);}
 public static void sync(pc5.yt4 c){hostCalls++;beforeHost.run();if(failHost)throw FAILURE;
 String room=c.Z1==null||c.Z1.isEmpty()?c.d.text:c.Z1;
 if(!skipMembership&&c.L1!=null){var users=new ArrayList<String>();for(var m:c.L1.e)users.add(m.d);members.put(room,users);}
 contacts.computeIfAbsent(room,r->new y3());}
 public static boolean create(String room,ArrayList<?> users){hostCalls++;beforeHost.run();if(failHost)throw FAILURE;
 if(!skipMembership){var all=new ArrayList<String>(members.getOrDefault(room,List.of()));for(Object user:users)if(!all.contains(user))all.add((String)user);members.put(room,all);}
 contacts.computeIfAbsent(room,r->new y3());return !createFalse;}
 public static void submit(int flag,int value){beforeSubmit.run();requests++;push=value;if(flag!=0)throw new AssertionError("not mute");if(failSubmit)throw FAILURE;}
}''',
'pc5/q16.java':'package pc5;public class q16{public String text;}',
'pc5/a00.java':'package pc5;public class a00{public String d;public int v;}',
'pc5/zz.java':'package pc5;public class zz{public java.util.LinkedList<a00> e=new java.util.LinkedList<>();}',
'pc5/yt4.java':'package pc5;public class yt4{public String Z1;public q16 d;public zz L1;public int i2,h2;}',
'x91/j1.java':'package x91;public class j1{public static String g(pc5.q16 v){return v.text;}}',
'b41/y1.java':'package b41;public class y1{public static String u(){return fixture.GroupHost.account;}}',
'b41/md.java':'package b41;public class md{public static int e(){return fixture.GroupHost.clock;}}',
'b41/u1.java':'''package b41;import java.util.*;import fixture.*;
public class u1 {
 public static List<String> m(String room){return GroupHost.members.get(room);}
 public static boolean t(String room,ArrayList<?> users,String owner){return (boolean)DensityHooks.call(u1.class,"t",null,
 new Class<?>[]{String.class,ArrayList.class,String.class},new Object[]{room,users,owner},args->GroupHost.create((String)args[0],(ArrayList<?>)args[1]));}
}''',
'com/tencent/mm/plugin/messenger/foundation/v.java':'''package com.tencent.mm.plugin.messenger.foundation;import fixture.*;
public class v {public static void b(pc5.yt4 cmd,String old,byte[] raw,boolean getContact,boolean init,int source){
 DensityHooks.callVoid(v.class,"b",null,new Class<?>[]{pc5.yt4.class,String.class,byte[].class,boolean.class,boolean.class,int.class},
 new Object[]{cmd,old,raw,getContact,init,source},args->{GroupHost.sync((pc5.yt4)args[0]);return null;});}}''',
'lp0/a.java':'package lp0;public class a{}',
'ph5/m.java':'package ph5;public class m{}',
'tn3/c4.java':'package tn3;public interface c4{}',
'vf0/e.java':'package vf0;public interface e{}',
'gp0/j1.java':'package gp0;public class j1{public static lp0.a v(Class<?> type){return new com.tencent.mm.plugin.messenger.foundation.h2();}}',
'ph5/n0.java':'package ph5;public class n0{public static m c(Class<?> type){return new uf0.e();}}',
'com/tencent/mm/plugin/messenger/foundation/h2.java':'''package com.tencent.mm.plugin.messenger.foundation;
public class h2 extends lp0.a implements tn3.c4{public com.tencent.mm.storage.j4 cj(){return new com.tencent.mm.storage.j4();}}''',
'com/tencent/mm/contact/s.java':'package com.tencent.mm.contact;public class s{public int T=1;public void K2(int value){T=value;}}',
'com/tencent/mm/storage/y3.java':'''package com.tencent.mm.storage;
public class y3 extends com.tencent.mm.contact.s {public String nickname="unchanged";public y3 r3(){var c=new y3();c.T=T;c.nickname=nickname;return c;}}''',
'com/tencent/mm/storage/j4.java':'''package com.tencent.mm.storage;import fixture.*;
public class j4 {public y3 e0(String room){return GroupHost.contacts.get(room);}
 public int p0(String room,y3 c){GroupHost.saves++;if(GroupHost.failSave)throw GroupHost.FAILURE;if(GroupHost.saveZero)return 0;
 GroupHost.contacts.put(room,c);return 1;}}''',
'od5/e.java':'package od5;public class e{}',
'com/tencent/mm/repairer/config/profile/RepairerConfigChatroomMuteRefineDefault.java':'''package com.tencent.mm.repairer.config.profile;
public class RepairerConfigChatroomMuteRefineDefault extends od5.e{}''',
'lb2/e.java':'package lb2;public class e{public static e g(){return new e();}public int c(od5.e config){return fixture.GroupHost.mode;}}',
'pe5/f.java':'package pe5;public interface f{com.tencent.mm.roomsdk.model.factory.a h(String room,int notify,int push);}',
'uf0/e.java':'''package uf0;public class e extends ph5.m implements vf0.e{
 public pe5.f bj(String room){return (r,n,p)->new com.tencent.mm.roomsdk.model.factory.a(n,p);}}''',
'com/tencent/mm/roomsdk/model/factory/a.java':'''package com.tencent.mm.roomsdk.model.factory;
public class a {private final int notify,push;public a(int n,int p){notify=n;push=p;}public void b(){fixture.GroupHost.submit(notify,push);}}''',
'com/nice/mm/runtime/host/HostEnvironment.java':'''package com.nice.mm.runtime.host;import com.nice.mm.core.host.*;import java.util.*;
public class HostEnvironment {public static boolean mainThread;public static long version=3180;public static String process="com.tencent.mm";
 public static void requireWorker(){if(mainThread)throw new IllegalStateException("worker required");}
 public static HostIdentity capture(android.app.Application app){requireWorker();return new HostIdentity("com.tencent.mm",process,version,0,app.getClassLoader(),List.of(new HostIdentity.Source("base.apk",1,1)));}}''',
}
