"""Only Android and per-build native boundary declarations for installation checks."""
from pathlib import Path
import re


TYPES = dict(gp0='zp0', b41='w41', u1='v1', y1='z1', q8='r8', n7='o7', s8='t8',
             m1='n1', r1='s1', e9='f9', gk5='wk5', q2='v2', qy3='rz3', y3='z3',
             pc5='gd5', p35='e55', q16='q26', tn3='gp3', cc5='qd5', nv3='mw3', ov3='nw3', gj='Jj')
TOKEN = re.compile(r'\b(' + '|'.join(TYPES) + r')\b')


def modern_abi(text):
    text = text.replace('gp0.j1.Storage', 'zp0.b0')
    return TOKEN.sub(lambda match: TYPES[match[0]], text)


def sources(root: Path, modern=False):
    result = {}
    def java(name, text):
        result[name] = text

    java('android/util/AtomicFile.java', '''package android.util;
import java.io.*;
public final class AtomicFile {
 private final File file; public static volatile boolean failWrite;
 public AtomicFile(File value){file=value;}public File getBaseFile(){return file;}
 public FileInputStream openRead()throws IOException{return new FileInputStream(file);}
 public byte[] readFully()throws IOException{try(var input=openRead()){return input.readAllBytes();}}
 public FileOutputStream startWrite()throws IOException{if(failWrite)throw new IOException("fixture persistence write");file.getParentFile().mkdirs();return new FileOutputStream(new File(file+".new"));}
 public void finishWrite(FileOutputStream output)throws IOException{output.close();java.nio.file.Files.move(new File(file+".new").toPath(),file.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
 public void failWrite(FileOutputStream output){try{output.close();}catch(IOException ignored){}}
}''')
    java('android/net/Uri.java', 'package android.net;public final class Uri {private final String text;private Uri(String value){text=value;}public static Uri parse(String value){return new Uri(value);}public String toString(){return text;}}')
    java('android/content/ContentResolver.java', '''package android.content;public class ContentResolver {
 public android.os.Bundle call(android.net.Uri uri,String method,String argument,android.os.Bundle extras){throw new AssertionError("Editor IPC is outside installation checks");}
}''')
    java('com/nice/mm/runtime/NativeData.java', '''package com.nice.mm.runtime;
import android.database.Cursor;import java.lang.reflect.Proxy;import java.util.*;
public final class NativeData {
 public static volatile String account="wxid_fixture_self";
 public static volatile java.util.concurrent.CountDownLatch readEntered,readRelease;
 public static final List<String> reads=new java.util.concurrent.CopyOnWriteArrayList<>();
 public static Cursor read(String sql,String[] args){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Database read on main");
  reads.add(sql);var entered=readEntered;var release=readRelease;if(entered!=null&&sql.contains("lvbuff")){entered.countDown();try{if(!release.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("Blocked native read not released");}catch(InterruptedException e){Thread.currentThread().interrupt();}}
  Object[][] rows;
  if(sql.contains("FROM userinfo"))rows=new Object[][]{{account}};
  else if(sql.contains("SELECT substr(roomowner"))rows=new Object[][]{{"wxid_fixture_member",null,0L}};
  else if(sql.contains("lvbuff"))rows=new Object[][]{{"","Native nickname",null}};
  else if(sql.contains("FROM rcontact"))rows=new Object[][]{{"Native nickname"}};
  else throw new AssertionError("Unexpected actual directory SQL: "+sql);
  return cursor(rows);
 }
 public static Cursor cursor(Object[][] rows){int[] position={-1};boolean[] closed={false};return (Cursor)Proxy.newProxyInstance(Cursor.class.getClassLoader(),new Class[]{Cursor.class},(self,method,args)->{
  String name=method.getName();if(name.equals("close")){closed[0]=true;return null;}if(name.equals("isClosed"))return closed[0];
  if(name.equals("moveToFirst")){position[0]=0;return rows.length>0;}if(name.equals("moveToNext"))return ++position[0]<rows.length;
  if(name.equals("getCount"))return rows.length;if(name.equals("toString"))return "Native data cursor";
  Object value=rows[position[0]][(Integer)args[0]];
  return switch(name){case "isNull"->value==null;case "getString"->(String)value;case "getBlob"->(byte[])value;case "getLong"->((Number)value).longValue();case "getInt"->((Number)value).intValue();case "getType"->value==null?0:value instanceof byte[]?4:value instanceof String?3:1;default->throw new AssertionError("Unexpected Cursor call: "+name);};
 });}
 public static void reset(){account="wxid_fixture_self";reads.clear();readEntered=null;readRelease=null;gp0.j1.storage=new gp0.j1.Storage();com.tencent.mm.modelbase.r1.sent.clear();com.tencent.mm.modelbase.r1.cancelled.clear();com.tencent.mm.modelbase.r1.failCancel=false;}
}''')
    java('gp0/j1.java', '''package gp0;public final class j1 {
 public static final class Storage {public kh5.z f=new kh5.z();}
 public static volatile Storage storage=new Storage();private static final com.tencent.mm.modelbase.r1 queue=new com.tencent.mm.modelbase.r1();
 public static Storage x(){return storage;}public static com.tencent.mm.modelbase.r1 e(){return queue;}
}''')
    java('kh5/z.java', '''package kh5;public final class z {
 public android.database.Cursor B(String sql,String[] args){return com.nice.mm.runtime.NativeData.read(sql,args);}
}''')
    java('b41/u1.java', 'package b41;public final class u1 {public static String l(String member,String room){return "Native nickname";}}')
    java('b41/y1.java', 'package b41;public final class y1 {public static String u(){return com.nice.mm.runtime.NativeData.account;}}')
    java('b41/s8.java', 'package b41;public interface s8 {void a(String member,String extra,int flags);}')
    java('b41/n7.java', '''package b41;public final class n7 implements s8 {
 public static final java.util.List<String> calls=new java.util.concurrent.CopyOnWriteArrayList<>();
 public void a(String member,String extra,int flags){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper() || !extra.isEmpty() || flags!=0)throw new AssertionError("Contact service arguments or thread");
  calls.add(member);
 }
}''')
    java('b41/q8.java', 'package b41;public final class q8 {public static s8 a(){return new n7();}}')
    java('com/tencent/mm/modelbase/m1.java', 'package com.tencent.mm.modelbase;public class m1 {}')
    java('com/tencent/mm/modelbase/r1.java', '''package com.tencent.mm.modelbase;public final class r1 {
 public static final java.util.List<m1> sent=new java.util.concurrent.CopyOnWriteArrayList<>(),cancelled=new java.util.concurrent.CopyOnWriteArrayList<>();public static volatile boolean failCancel;
 public boolean h(m1 scene,int flags){if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new AssertionError("Native queue send must run on main");if(flags!=0)throw new AssertionError("Native request flags");sent.add(scene);return true;}
 public void d(m1 scene){if(failCancel)throw new IllegalStateException("fixture query cancel");cancelled.add(scene);}
}''')
    java('com/tencent/mm/network/y0.java', 'package com.tencent.mm.network;public interface y0 {}')
    java('com/tencent/mm/plugin/remittance/model/i.java', '''package com.tencent.mm.plugin.remittance.model;public final class i extends com.tencent.mm.modelbase.m1 {
 public static final class Response {public String f="";}
 public final String member,group;public Response r=new Response();public int calls;
 public i(String member,String group){this.member=member;this.group=group;}public String getUri(){return "/cgi-bin/mmpay-bin/beforetransfer";}
 public void H(int a,int b,int c,String text,com.tencent.mm.network.y0 response,byte[] bytes){calls++;}
}''')
    java('com/tencent/mm/storage/e9.java', '''package com.tencent.mm.storage;public final class e9 {
 public int field_isSend;public long field_msgId=1L;public String field_talker="room@chatroom",field_content="wxid_fixture_member:\\nbody";
}''')
    java('com/tencent/mm/ui/chatting/viewitems/h0.java', 'package com.tencent.mm.ui.chatting.viewitems;public final class h0 {public android.widget.TextView userTV;public h0(android.widget.TextView view){userTV=view;}}')
    java('com/tencent/mm/ui/chatting/viewitems/b0.java', 'package com.tencent.mm.ui.chatting.viewitems;public final class b0 {public void p(h0 holder,gk5.d chat,com.tencent.mm.storage.e9 message,String member){}}')
    java('com/tencent/mm/ui/chatting/component/RoomVisibility.java', 'package com.tencent.mm.ui.chatting.component;public interface RoomVisibility {}')
    java('com/tencent/mm/ui/chatting/component/q2.java', 'package com.tencent.mm.ui.chatting.component;public final class q2 implements RoomVisibility {public boolean e=true;public void w0(){}}')
    java('gk5/d.java', 'package gk5;public final class d {public String room="room@chatroom";public final com.tencent.mm.ui.chatting.component.q2 component=new com.tencent.mm.ui.chatting.component.q2();public String x(){return room;}public com.tencent.mm.ui.chatting.component.RoomVisibility a(Class<?> type){return type==com.tencent.mm.ui.chatting.component.RoomVisibility.class?component:null;}}')
    for backend in ('android/database/sqlite', 'com/tencent/wcdb/database', 'com/tencent/wcdb/compat'):
        java(backend+'/SQLiteDatabase.java', '''package '''+backend.replace('/', '.')+''';public class SQLiteDatabase {
 public long insertWithOnConflict(String table,String column,android.content.ContentValues values,int conflict){return 0;}
 public int updateWithOnConflict(String table,android.content.ContentValues values,String where,String[] args,int conflict){return 0;}
 public int delete(String table,String where,String[] args){return 0;}
}''')
    java('pc5/q16.java', 'package pc5;public final class q16 {public String d="";}')
    java('pc5/k4.java', 'package pc5;public final class k4 {public q16 e=new q16(),f=new q16(),h=new q16();public int o;}')
    java('pc5/p35.java', 'package pc5;public final class p35 {}')
    java('tn3/e5.java', 'package tn3;public interface e5 {}')
    java('com/tencent/mm/modelbase/p0.java', 'package com.tencent.mm.modelbase;public final class p0 {public pc5.k4 a=new pc5.k4();}')
    java('com/tencent/mm/modelbase/q0.java', 'package com.tencent.mm.modelbase;public final class q0 {public com.tencent.mm.storage.e9 a=new com.tencent.mm.storage.e9();}')
    java('pc5/cc5.java', 'package pc5;public final class cc5 {public String d="wxid_fixture_pat_sender",e="wxid_fixture_target",f="pat template";public long g=System.currentTimeMillis(),i=1L;}')
    java('ov3/p.java', 'package ov3;public final class p {public String a="cached pat text";}')
    java('nv3/r.java', 'package nv3;public final class r {public ov3.p gj(pc5.cc5 value,String talker){return new ov3.p();}}')
    java('com/tencent/mm/plugin/messenger/foundation/a2.java', 'package com.tencent.mm.plugin.messenger.foundation;public final class a2 {public static com.tencent.mm.modelbase.q0 result=new com.tencent.mm.modelbase.q0();public static com.tencent.mm.modelbase.q0 b(com.tencent.mm.modelbase.p0 value,pc5.p35 sync,tn3.e5 callback){return result;}public void c(pc5.k4 value,Object other,int flags,pc5.p35 sync,tn3.e5 callback){}}')
    java('com/tencent/mm/storage/y3.java', 'package com.tencent.mm.storage;public final class y3 {public String b1(){return "wxid_fixture_profile";}}')
    java('com/tencent/mm/plugin/profile/ui/NormalProfileHeaderPreference.java', '''package com.tencent.mm.plugin.profile.ui;public final class NormalProfileHeaderPreference implements android.view.View.OnLongClickListener {
 public com.tencent.mm.storage.y3 K;public String M;public void B(android.view.View view){}public boolean onLongClick(android.view.View view){return true;}
}''')
    java('qy3/ab.java', '''package qy3;public final class ab {
 public com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference J;public android.view.View G;public android.view.View.OnTouchListener I;public android.widget.TextView m,o,l,h;
}''')
    java('android/os/Bundle.java', (root/'scripts/fixtures/membertitle/installation/Bundle.java').read_text())
    result['AndroidApp.kt'] = '''package android.app
import android.content.Context
import android.os.Bundle
open class Activity : Context() {var isDestroyed=false;var isFinishing=false}
class Application : Context() {
 val callbacks=java.util.concurrent.CopyOnWriteArraySet<ActivityLifecycleCallbacks>()
 fun registerActivityLifecycleCallbacks(value:ActivityLifecycleCallbacks){check(callbacks.add(value))}
 fun unregisterActivityLifecycleCallbacks(value:ActivityLifecycleCallbacks){check(callbacks.remove(value))}
 interface ActivityLifecycleCallbacks {
 fun onActivityCreated(activity:Activity,state:Bundle?);fun onActivityStarted(activity:Activity);fun onActivityResumed(activity:Activity)
 fun onActivityPaused(activity:Activity);fun onActivityStopped(activity:Activity);fun onActivitySaveInstanceState(activity:Activity,state:Bundle);fun onActivityDestroyed(activity:Activity)
 }
}
'''
    result['AndroidContent.kt'] = '''package android.content
open class Context {
 open val classLoader:ClassLoader get()=javaClass.classLoader
 val contentResolver=ContentResolver()
 val filesDir:java.io.File get()=java.io.File(System.getProperty("nice.realtail.files"),"files").apply{mkdirs()}
 val noBackupFilesDir:java.io.File get()=java.io.File(System.getProperty("nice.realtail.files"),"no-backup").apply{mkdirs()}
}
open class ContextWrapper(val baseContext:Context):Context()
class ContentValues
'''
    row = root/'scripts/fixtures/membertitle/rows'
    result['View.kt'] = (row/'View.kt').read_text().replace('open class View {', '''open class View {
 fun interface OnLongClickListener {fun onLongClick(view:View):Boolean}
 fun interface OnTouchListener {fun onTouch(view:View,event:android.view.MotionEvent):Boolean}
 fun interface OnClickListener {fun onClick(view:View)}
''')
    result['TextView.kt'] = (row/'TextView.kt').read_text().replace('class TextView : View() {', '''class TextView : View() {
 var maxWidth=240
  set(value) { write("maxWidth") { field = value } }
 var context=android.content.Context()
 var isAttachedToWindow=true
''')
    for name in ('Build.kt','Movement.kt','Spans.kt','Text.kt'):
        result[name] = (row/name).read_text()
    result['Graphics.kt'] = (root/'scripts/fixtures/real_name_tail/Graphics.kt').read_text()
    if modern:
        del result['com/tencent/mm/ui/chatting/component/RoomVisibility.java']
        java('ho/e.java', 'package ho;public interface e {}')
        java('qk5/o.java', 'package qk5;public interface o extends ho.e {}')
        result['com/tencent/mm/ui/chatting/component/q2.java'] = result['com/tencent/mm/ui/chatting/component/q2.java'].replace('implements RoomVisibility', 'implements qk5.o')
        result['gk5/d.java'] = result['gk5/d.java'].replace('com.tencent.mm.ui.chatting.component.RoomVisibility.class', 'qk5.o.class').replace('com.tencent.mm.ui.chatting.component.RoomVisibility a(', 'ho.e a(')
        result['gp0/j1.java'] = result['gp0/j1.java'].replace('public static final class Storage {public kh5.z f=new kh5.z();}', '').replace('Storage', 'b0')
        java('zp0/b0.java', 'package zp0;public final class b0 {public gg5.k0 f=new ai5.b0();}')
        java('gg5/k0.java', 'package gg5;public interface k0 {android.database.Cursor B(String sql,String[] args);}')
        java('ai5/b0.java', result.pop('kh5/z.java').replace('package kh5;public final class z', 'package ai5;public final class b0 implements gg5.k0'))
        result['b41/u1.java'] = result['b41/u1.java'].replace('String l(', 'String m(')
        # See docs/evidence/profile-extension/8080-getter-repair: the getter is inherited,
        # not the 3180 y3.b1() under a renamed class. modern_abi maps y3 to z3 below.
        java('lm/f2.java', 'package lm;public class f2 {private final String field_username="wxid_fixture_profile";public String a1(){return field_username;}}')
        java('com/tencent/mm/contact/s.java', 'package com.tencent.mm.contact;public class s extends lm.f2 {}')
        java('com/tencent/mm/storage/y3.java', 'package com.tencent.mm.storage;public final class y3 extends com.tencent.mm.contact.s {}')
        header = 'com/tencent/mm/plugin/profile/ui/NormalProfileHeaderPreference.java'
        result[header] = result[header].replace('void B(', 'void x(')
        return {modern_abi(name): modern_abi(text) for name,text in result.items()}
    return result
