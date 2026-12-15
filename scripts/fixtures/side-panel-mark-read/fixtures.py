"""Explicit Android/WeChat/owner boundaries for real PanelMarkRead Kotlin execution."""
JAVA = {
'android/content/Context.java': '''package android.content;public class Context {public static final String NOTIFICATION_SERVICE="notification";public final android.app.NotificationManager notifications=new android.app.NotificationManager();public Object getSystemService(String key){return notifications;}public ClassLoader getClassLoader(){return getClass().getClassLoader();}}''',
'android/app/Application.java': 'package android.app;public class Application extends android.content.Context {}',
'android/content/ContentValues.java': '''package android.content;public class ContentValues {public final java.util.Map<String,Object> values=new java.util.LinkedHashMap<>();public void put(String k,Integer v){values.put(k,v);}public void put(String k,String v){values.put(k,v);}public int size(){return values.size();}}''',
'android/app/NotificationManager.java': 'package android.app;public class NotificationManager {public int cancellations;public void cancelAll(){cancellations++;}}',
'android/widget/Toast.java': '''package android.widget;public class Toast {public static final int LENGTH_SHORT=0;public static final java.util.List<String> shown=new java.util.ArrayList<>();private final String text;private Toast(String t){text=t;}public static Toast makeText(android.content.Context c,CharSequence t,int d){return new Toast(t.toString());}public void show(){shown.add(text);}}''',
'android/database/Cursor.java': '''package android.database;public interface Cursor extends java.io.Closeable {boolean moveToNext();String[] getColumnNames();String getString(int i);int getColumnIndexOrThrow(String name);void close();}''',
'lp0/a.java': 'package lp0;public interface a {}',
'tn3/c4.java': 'package tn3;public interface c4 extends lp0.a {}',
'gp0/j1.java': '''package gp0;public class j1 {public static lp0.a current;public static final java.util.List<Class<?>> keys=new java.util.ArrayList<>();public static int roots;public static lp0.a v(Class<?> key){keys.add(key);if(key!=tn3.c4.class)throw new AssertionError("wrong service key");return current;}public static Object x(){roots++;return new AccountStorage();}public static final class AccountStorage {public Object database=new Object();}}''',
'com/tencent/mm/storage/l4.java': '''package com.tencent.mm.storage;public class l4 {public final java.util.List<String> calls=new java.util.ArrayList<>();public boolean success=true;public RuntimeException failure;public boolean b0(String id){calls.add(id);if(failure!=null)throw failure;return success;}}''',
'com/tencent/mm/storage/e9.java': 'package com.tencent.mm.storage;public class e9 {public String field_content="sender:5:0";}',
'eq0/a.java': 'package eq0;public interface a {}',
'gp3/c4.java': 'package gp3;public interface c4 extends eq0.a {}',
'zp0/j1.java': '''package zp0;public class j1 {public static eq0.a current;public static int calls;
 public static eq0.a v(Class<?> key){if(key!=gp3.c4.class)throw new AssertionError("wrong service key");calls++;return current;}}''',
'com/tencent/mm/storage/m4.java': '''package com.tencent.mm.storage;public class m4 {
 public final java.util.List<String> calls=new java.util.ArrayList<>();public boolean success=true;
 public boolean b0(String id){calls.add(id);return success;}}''',
'lm/d8.java': '''package lm;public class d8 {
 public long field_msgId=7L;public String field_content="sender:5:0";public boolean o;
 public void a1(String text){field_content=text;o=true;}
 public String serialized(){return o?field_content:null;}}''',
# The same name is the old storage and the new message. Both sets of declarations are present;
# the selected service and calls must still match the correct profile.
'com/tencent/mm/storage/f9.java': '''package com.tencent.mm.storage;public class f9 extends lm.d8 {
 public int setterCalls;public boolean failSetter;
 @Override public void a1(String text){setterCalls++;super.a1(text);if(failSetter)throw new IllegalStateException("after set");}
 public final e9 message=new e9();public int writes;public boolean success=true;public String written;
 public String Za(String id){return "message";}public e9 get(long id){return message;}
 public int set(long id,e9 m){writes++;written=m.field_content;return success?1:0;}}''',
'com/tencent/mm/storage/g9.java': '''package com.tencent.mm.storage;public class g9 {
 public final f9 message=new f9();public int writes;public String written;public boolean success=true,fail;
 public String mb(String id){return "message";}
 public f9 U3(String user,long server){if(!user.equals("friend")||server!=17L)throw new AssertionError("wrong lookup");return message;}
 public f9 O3(String user,long sequence){throw new AssertionError("sequence is not server id");}
 public int Qd(long id,f9 m){if(id!=7L||m!=message)throw new AssertionError("wrong record");writes++;
  if(fail)throw new IllegalStateException("save"); if(!success)return 0;written=m.serialized();return 1;}}''',
'com/tencent/mm/plugin/messenger/foundation/h2.java': '''package com.tencent.mm.plugin.messenger.foundation;
public class h2 implements tn3.c4,gp3.c4 {
 public com.tencent.mm.storage.l4 conversations=new com.tencent.mm.storage.l4();public final com.tencent.mm.storage.f9 messages=new com.tencent.mm.storage.f9();
 public com.tencent.mm.storage.l4 ej(){return conversations;}public com.tencent.mm.storage.f9 lj(){return messages;}
 public final com.tencent.mm.storage.m4 modernConversations=new com.tencent.mm.storage.m4();public final com.tencent.mm.storage.g9 modernMessages=new com.tencent.mm.storage.g9();
 public com.tencent.mm.storage.m4 Hj(){return modernConversations;}public com.tencent.mm.storage.g9 Oj(){return modernMessages;}}''',
'com/nice/mm/runtime/host/sidepanel/FixtureDb.java': '''package com.nice.mm.runtime.host.sidepanel;
public class FixtureDb {public final java.util.List<java.util.Map<String,String>> conversations=new java.util.ArrayList<>(),voices=new java.util.ArrayList<>();public record Write(String table,java.util.Map<String,Object> values,String where,String[] args){}public final java.util.List<Write> writes=new java.util.ArrayList<>();public boolean failWrites;public int opens,closes;
public Runnable afterRead=()->{};
public android.database.Cursor B(String sql,String[] args){opens++;var rows=sql.startsWith("SELECT msgId")?voices:conversations;String[] columns=sql.substring(7,sql.indexOf(" FROM ")).split(",");return new android.database.Cursor(){int i=-1;public boolean moveToNext(){return ++i<rows.size();}public String[] getColumnNames(){return columns;}public int getColumnIndexOrThrow(String n){for(int j=0;j<columns.length;j++)if(columns[j].equals(n))return j;throw new AssertionError(n);}public String getString(int j){return rows.get(i).getOrDefault(columns[j],"");}public void close(){closes++;afterRead.run();}};}
public int updateWithOnConflict(String table,android.content.ContentValues values,String where,String[] args,int conflict){writes.add(new Write(table,new java.util.LinkedHashMap<>(values.values),where,args));return failWrites?0:1;}}
''',
}

OWNER = '''package com.nice.mm.runtime.host.sidepanel
import java.util.concurrent.atomic.AtomicBoolean
class PanelServices {
 val application = android.app.Application()
 val directory = Directory()
 val feature = Feature()
 val main = Main()
 val worker = Worker()
 var active = true
 fun isActive() = active
 var action: () -> Unit = {}
 fun clearUnread() = action()
 companion object { val currentWork = ThreadLocal<PanelServices>() }
 // EXTRACTED_REQUEST
}
class Directory {var db = FixtureDb();fun databaseIdentity(): Any = db;fun writeDatabaseIdentity(): Any = db}
class Main {fun post(r: Runnable): Boolean {r.run();return true}}
class Feature {var profile=com.nice.mm.core.host.HostProfile.V8078_3180;fun hostProfile()=profile
 val errors=ArrayList<Throwable>();fun report(t:Throwable){errors.add(t)};fun capability(key:Any)=Lease()}
class Lease {fun get()=Dex()}
class Dex {fun locate(query:com.nice.mm.core.host.DexQuery, unused:Any?):java.lang.reflect.Method = com.tencent.mm.storage.l4::class.java.getDeclaredMethod("b0",String::class.java)}
class Worker {var reject=false;val queued=ArrayList<()->Unit>();fun tryExecute(action:()->Unit):Boolean {if(reject)return false;queued.add(action);return true};fun drain(){while(queued.isNotEmpty())queued.removeAt(0)()}}
class ExecutorProbe(val owner:PanelServices) {val tasks=TaskBoundary()
 // EXTRACTED_EXECUTOR
}
class TaskBoundary {var reject=false;val queued=ArrayList<()->Unit>();fun submit(action:()->Unit){if(reject)throw java.util.concurrent.RejectedExecutionException();queued.add(action)}}
'''
