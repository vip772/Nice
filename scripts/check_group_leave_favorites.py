"""Execute current favorite-page production code with real SharedTasks and SQLite.
Android Bundle/Cursor/Html and WeChat reflection targets are explicit JVM doubles.
No Gradle, APK, device, ART or native WCDB is run.
"""
from pathlib import Path
import argparse
import base64
import json
import sqlite3
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FILES = {
    'android/content/Context.java': 'package android.content; public class Context {public Context getApplicationContext(){return this;}}',
    'android/os/ParcelFileDescriptor.java': r'''package android.os;
public class ParcelFileDescriptor implements AutoCloseable {public static int opened,closed;boolean done;public ParcelFileDescriptor(){opened++;}public void close(){if(!done){done=true;closed++;}}}''',
    'com/nice/mm/runtime/host/HostGroupLeaveFavoriteMedia.java': r'''package com.nice.mm.runtime.host;
public final class HostGroupLeaveFavoriteMedia {
 public record MediaData(String dataId,int nativeType,String data,String extension,String owner){}
 public static MediaData last;public static int lastType,calls;public static volatile Runnable hook;public static volatile boolean cleanupFailure;private boolean closed;
 public void close(){if(cleanupFailure)throw new IllegalStateException("Injected unlink failure");closed=true;}public boolean cleanupComplete(){return closed;}
 public HostGroupLeaveFavoriteMedia(android.content.Context context,ClassLoader loader){}
 public android.os.ParcelFileDescriptor open(MediaData data,int type,java.util.function.BooleanSupplier current)throws Exception{
  HostEnvironment.requireWorker();last=data;lastType=type;calls++;Runnable callback=hook;hook=null;if(callback!=null)callback.run();
  return data==null||data.dataId().isEmpty()||!current.getAsBoolean()?null:new android.os.ParcelFileDescriptor();
 }
}''',
    'android/os/Bundle.java': r'''package android.os;
public class Bundle { final java.util.Map<String,Object> v=new java.util.HashMap<>();
 public void putString(String k,String x){v.put(k,x);} public String getString(String k,String d){return (String)v.getOrDefault(k,d);}
 public String getString(String k){return (String)v.get(k);} public void putInt(String k,int x){v.put(k,x);}
 public int getInt(String k){return getInt(k,0);} public int getInt(String k,int d){return (Integer)v.getOrDefault(k,d);}
 public void putLong(String k,long x){v.put(k,x);} public long getLong(String k){return (Long)v.getOrDefault(k,0L);}
 public void putStringArrayList(String k,java.util.ArrayList<String> x){v.put(k,x);}@SuppressWarnings("unchecked")public java.util.ArrayList<String> getStringArrayList(String k){return (java.util.ArrayList<String>)v.get(k);}
 public void putBoolean(String k,boolean x){v.put(k,x);} public boolean getBoolean(String k){return (Boolean)v.getOrDefault(k,false);}
 public void putParcelable(String k,Object x){v.put(k,x);} @SuppressWarnings("unchecked") public <T>T getParcelable(String k){return (T)v.get(k);}
 public void putParcelableArrayList(String k,java.util.ArrayList<?> x){v.put(k,x);}
 @SuppressWarnings("unchecked") public <T>java.util.ArrayList<T> getParcelableArrayList(String k){return (java.util.ArrayList<T>)v.get(k);}
}''',
    'android/os/ResultReceiver.java': r'''package android.os;
public class ResultReceiver {public ResultReceiver(Object h){} public void send(int code,Bundle data){onReceiveResult(code,data);} protected void onReceiveResult(int code,Bundle data){} }''',
    'android/database/Cursor.java': r'''package android.database;
public interface Cursor extends AutoCloseable {boolean moveToNext();long getLong(int n);int getInt(int n);String getString(int n);byte[] getBlob(int n);boolean isNull(int n);void close();}''',
    'android/text/Html.java': r'''package android.text;
public final class Html {public static final int FROM_HTML_MODE_LEGACY=0;public static CharSequence fromHtml(String x,int flags){return x.replaceAll("<[^>]+>","").replace("&amp;","&").replace("&lt;","<").replace("&gt;",">");}}''',
    'com/nice/mm/runtime/host/HostEnvironment.java': r'''package com.nice.mm.runtime.host;
public final class HostEnvironment {public static void requireWorker(){if(!Thread.currentThread().getName().equals("Nice-work"))throw new AssertionError("Not shared worker");}}''',
    'com/nice/mm/runtime/host/HostDirectory.java': r'''package com.nice.mm.runtime.host;
public final class HostDirectory implements AutoCloseable {
 boolean closed;public HostDirectory(ClassLoader l){} public String account(){if(closed)throw new IllegalStateException();return fixture.State.account;}
 public Object databaseIdentity(){if(closed)throw new IllegalStateException();return fixture.State.root;}
 public String displayName(String id){return "Display-"+id;}public String memberDisplayName(String room,String id){return "RoomMember-"+id;}public void close(){closed=true;}}
''',
    'com/nice/mm/core/host/HostReflection.java': r'''package com.nice.mm.core.host;
public final class HostReflection {
 public static java.lang.reflect.Field findField(Class<?> c,String n)throws Exception{for(;c!=null;c=c.getSuperclass())try{var f=c.getDeclaredField(n);f.setAccessible(true);return f;}catch(NoSuchFieldException e){}throw new NoSuchFieldException();}
 public static java.lang.reflect.Method findMethod(Class<?> c,String n,Class<?>...p)throws Exception{for(;c!=null;c=c.getSuperclass())try{var m=c.getDeclaredMethod(n,p);m.setAccessible(true);return m;}catch(NoSuchMethodException e){}throw new NoSuchMethodException();}
 public static Object invoke(java.lang.reflect.Method m,Object o,Object...v)throws Exception{try{return m.invoke(o,v);}catch(java.lang.reflect.InvocationTargetException e){if(e.getCause()instanceof Exception x)throw x;throw e;}}}
''',
    'tc2/h6.java': 'package tc2; public interface h6 {}',
    'tc2/h5.java': 'package tc2; public interface h5 {}',
    'ph5/n0.java': 'package ph5; public final class n0 {public static Object c(Class<?> type){if(type!=tc2.h6.class)throw new AssertionError();return fixture.State.service;}}',
    'com/tencent/mm/plugin/fav/o.java': 'package com.tencent.mm.plugin.fav; public final class o implements tc2.h6 {public tc2.h5 sj(){return fixture.State.storage;}}',
    'qf5/k0.java': 'package qf5; public interface k0 {android.database.Cursor B(String sql,String[] args)throws Exception;}',
    'gd2/d.java': 'package gd2; public final class d implements tc2.h5 {public final qf5.k0 d=new fixture.Db();}',
    'ed2/f.java': 'package ed2; public final class f implements tc2.h5 {public final com.tencent.wcdb.core.Database d=new com.tencent.wcdb.core.Database(); public com.tencent.wcdb.winq.Expression Z0(com.tencent.wcdb.winq.Expression value){return fixture.State.visibility.isEmpty()?null:new com.tencent.wcdb.winq.Expression();}}',
    'com/tencent/wcdb/winq/Expression.java': 'package com.tencent.wcdb.winq; public class Expression {public String getDescription(){return fixture.State.visibility;}}',
    'com/tencent/wcdb/core/Database.java': 'package com.tencent.wcdb.core; public final class Database {public android.database.Cursor query(String sql,Object[] args)throws Exception{return new fixture.Db().B(sql,java.util.Arrays.copyOf(args,args.length,String[].class));}}',
    'com/tencent/wcdb/compat/SQLiteDatabase.java': r'''package com.tencent.wcdb.compat;
public final class SQLiteDatabase {final com.tencent.wcdb.core.Database db;public SQLiteDatabase(com.tencent.wcdb.core.Database db){this.db=db;fixture.State.wraps++;}
public android.database.Cursor rawQuery(String sql,Object[] args)throws Exception{return db.query(sql,args);}public void close(){throw new AssertionError("Borrowed database closed");}}''',
    'fixture/State.java': r'''package fixture;
public final class State {public static volatile String account="wxid_account";public static volatile Object root=new fixture.ContactDb();
public static final com.tencent.mm.plugin.fav.o service=new com.tencent.mm.plugin.fav.o();public static volatile tc2.h5 storage;
public static volatile String visibility="starType IS NULL OR starType<>2";public static String helper,database;public static int queries,wraps,openCursors,closedCursors,favoriteTagQueries,contactTagQueries;
public static volatile boolean failFavoriteTagQueries;public static volatile Runnable afterQuery;public static volatile java.util.concurrent.CountDownLatch entered,gate;
public static final java.util.List<String> sqls=new java.util.ArrayList<>();}
''',
    'fixture/ContactDb.java': r'''package fixture;
public final class ContactDb implements qf5.k0 {
 public android.database.Cursor B(String sql,String[] args){if(sql.contains("FROM FavTagInfo"))State.contactTagQueries++;throw new IllegalStateException("Contact database must not serve favorite metadata");}
}''',
    'fixture/Db.java': r'''package fixture;
public final class Db implements qf5.k0 {
 static Process connection;static java.io.BufferedReader input;static java.io.BufferedWriter output;
 static String encode(String value){return java.util.Base64.getEncoder().encodeToString(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
 public static synchronized java.util.List<String[]> execute(String sql,String...args)throws Exception {
  if(connection==null){connection=new ProcessBuilder("python3","-u",State.helper,State.database).redirectError(ProcessBuilder.Redirect.INHERIT).start();input=connection.inputReader();output=connection.outputWriter();}
  output.write(encode(sql));for(String arg:args){output.write("\t");output.write(encode(arg));}output.newLine();output.flush();
  String header=input.readLine();if(header==null||header.startsWith("ERROR:"))throw new IllegalStateException("SQLite query failed: "+header);
  int size=Integer.parseInt(header);java.util.List<String[]> rows=new java.util.ArrayList<>();for(int n=0;n<size;n++)rows.add(input.readLine().split("\t",-1));return rows;
 }
 public android.database.Cursor B(String sql,String[] args)throws Exception {
  if(sql.toUpperCase(java.util.Locale.US).contains("OFFSET"))throw new AssertionError("Unbounded OFFSET");
  if(sql.startsWith("SELECT localId")){if(!sql.endsWith("LIMIT 21")||sql.contains("xml"))throw new AssertionError("Unbounded keyset query");}
  else if(sql.contains("FROM FavItemInfo")){if(!sql.endsWith("LIMIT 1")||!sql.startsWith("SELECT type FROM")&&(!sql.contains("CASE WHEN length(")||!sql.contains("65536")))throw new AssertionError("Unbounded metadata query");}
  else if(!sql.contains("FROM FavTagInfo")||!sql.endsWith("LIMIT 1"))throw new AssertionError("Unexpected query");
  if(sql.contains("FROM FavTagInfo")){State.favoriteTagQueries++;if(State.failFavoriteTagQueries)throw new IllegalStateException("Injected favorite tag storage failure");}
   State.queries++;State.sqls.add(sql);
  var entered=State.entered;var gate=State.gate;
  if(entered!=null){State.entered=null;entered.countDown();while(true)try{gate.await();break;}catch(InterruptedException ignored){}}
  java.util.List<String[]> rows=execute(sql,args);if(rows.size()>21)throw new AssertionError("SQL bound not enforced");
  Runnable hook=State.afterQuery;State.afterQuery=null;if(hook!=null)hook.run();State.openCursors++;
  return new android.database.Cursor(){int pos=-1;boolean closed;
   public boolean moveToNext(){return ++pos<rows.size();}public long getLong(int i){return Long.parseLong(rows.get(pos)[i].substring(2));}public int getInt(int i){return (int)getLong(i);}
   public boolean isNull(int i){return rows.get(pos)[i].equals("n:");}
   public byte[] getBlob(int i){return java.util.Base64.getDecoder().decode(rows.get(pos)[i].substring(2));}
   public String getString(int i){return new String(getBlob(i),java.nio.charset.StandardCharsets.UTF_8);}
   public void close(){if(!closed){closed=true;State.closedCursors++;}}
  };
 }
}''',
    'FavoritesChecks.java': r'''import android.os.*;import java.util.*;import java.util.concurrent.*;
import com.nice.mm.runtime.host.HostGroupLeaveFavoritesPage;import com.nice.mm.runtime.config.GroupLeaveFavoritesProtocol;import com.nice.mm.core.lifecycle.ResourceBudget;
public final class FavoritesChecks {
 static int checks;static HostGroupLeaveFavoritesPage page;static final BlockingQueue<Reply> replies=new ArrayBlockingQueue<>(8);
 record Reply(int code,Bundle data){} static void check(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 static final ResultReceiver receiver=new ResultReceiver(null){protected void onReceiveResult(int c,Bundle d){replies.add(new Reply(c,d));}};
 static Bundle request(String account,String cursor,int type,String search){Bundle b=new Bundle();b.putInt("version",1);b.putString("account",account);b.putString("cursor",cursor);b.putInt("type",type);b.putString("search",search);b.putParcelable("reply",receiver);return b;}
 static Reply await()throws Exception {Reply r=replies.poll(15,TimeUnit.SECONDS);if(r==null)throw new AssertionError("No reply");return r;}
 static Bundle call(String a,String c,int t,String s)throws Exception{page.request(request(a,c,t,s));Reply r=await();check(r.code()==0,"Reply "+r.code());Bundle b=r.data();check(b.getInt("version")==1,"Version");check(b.getString("account").equals(fixture.State.account),"Account");return b;}
 static List<Bundle> rows(Bundle b){return b.getParcelableArrayList("rows");}
  static ResourceBudget budget(String name)throws Exception{var f=HostGroupLeaveFavoritesPage.class.getDeclaredField(name);f.setAccessible(true);return (ResourceBudget)f.get(null);}
  static ResourceBudget workspace()throws Exception{return budget("PAGE_WORKSPACE");}
  static ResourceBudget metadata()throws Exception{return budget("RETAINED_METADATA");}
  static long metadataUsed()throws Exception{return metadata().used(GroupLeaveFavoritesProtocol.METADATA_PARTITION);}
  static long workspaceUsed()throws Exception{return workspace().used(GroupLeaveFavoritesProtocol.WORKSPACE_PARTITION);}

 static Set<Long> collect(int type,String search)throws Exception{Set<Long> ids=new LinkedHashSet<>();String cursor="";int calls=0,empty=0;do{Bundle b=call(cursor.isEmpty()?"":"wxid_account",cursor,type,search);check(rows(b).size()<=20,"Rows bound");for(Bundle r:rows(b)){long id=Long.parseLong(r.getString("id"));check(ids.add(id),"Duplicate/tied-time keyset");check(r.getString("title").length()<=256&&r.getString("snippet").length()<=512,"Text bound");check(GroupLeaveFavoritesProtocol.validText(r.getString("title"),256),"UTF16");check(r.getLong("updateTime")>=10_000_000_000L,"Seconds normalized");}if(rows(b).isEmpty()&&b.getBoolean("hasMore"))empty++;String next=b.getString("cursor");check(b.getBoolean("hasMore")==!next.isEmpty(),"Cursor/more");check(!next.equals(cursor)||next.isEmpty(),"Progress");cursor=next;check(++calls<100,"Terminates");}while(!cursor.isEmpty());if(!search.isEmpty())check(empty>0,"Filtered empty pages continue");return ids;}
   static void cursorCodec(){
   String ns=UUID.randomUUID().toString();String token=GroupLeaveFavoritesProtocol.encodeCursor(ns,Long.MAX_VALUE,Long.MAX_VALUE);
   check(token.length()<128,"Cursor remains below transport cap");var decoded=GroupLeaveFavoritesProtocol.decodeCursor(token);
   check(decoded!=null&&decoded.namespace().equals(ns)&&decoded.time()==Long.MAX_VALUE&&decoded.id()==Long.MAX_VALUE,"Base36 long cursor round trip");
   check(GroupLeaveFavoritesProtocol.decodeCursor(GroupLeaveFavoritesProtocol.encodeCursor(ns,0,1)).time()==0,"Zero cursor time accepted");
   for(String invalid:new String[]{"",ns+":-1:1",ns+":0:0",ns+":0:-1",ns+":zzzzzzzzzzzzzzzz:1",ns+":0:zzzzzzzzzzzzzzzz",ns+":0:1:extra",ns+":0:",ns+"::1",ns+":00:1",ns+":0:01",ns+":+1:1",ns+":A:1","not-a-namespace:0:1","x".repeat(129)})
    check(GroupLeaveFavoritesProtocol.decodeCursor(invalid)==null,"Malformed or overflowing cursor rejected: "+invalid);
   check(GroupLeaveFavoritesProtocol.decodeCursor(null)==null,"Null cursor rejected");
   for(long[] pair:new long[][]{{-1,1},{0,0},{0,-1}}){boolean rejected=false;try{GroupLeaveFavoritesProtocol.encodeCursor(ns,pair[0],pair[1]);}catch(IllegalArgumentException expected){rejected=true;}check(rejected,"Encoder rejects invalid position");}
  }
  static String rowIds(Bundle b){StringBuilder ids=new StringBuilder();for(Bundle row:rows(b)){if(!ids.isEmpty())ids.append(',');ids.append(row.getString("id"));}return ids.toString();}
  static void replayablePages()throws Exception{Bundle p1=call("","",0,"");String c1=p1.getString("cursor");Bundle p2=call("wxid_account",c1,0,"");String c2=p2.getString("cursor");Bundle p3=call("wxid_account",c2,0,"");String c3=p3.getString("cursor");check(p1.getBoolean("hasMore")&&p2.getBoolean("hasMore")&&p3.getBoolean("hasMore"),"First three pages continue");check(GroupLeaveFavoritesProtocol.decodeCursor(c1)!=null&&GroupLeaveFavoritesProtocol.decodeCursor(c2)!=null,"Earlier positions are encoded keysets");String cursor=c3;Bundle last=p3;int pages=3;while(last.getBoolean("hasMore")){last=call("wxid_account",cursor,0,"");cursor=last.getString("cursor");pages++;check(pages<100,"Last page reachable");}check(pages>3&&!last.getBoolean("hasMore")&&cursor.isEmpty(),"Reach terminal page");Bundle back=call("wxid_account",c2,0,"");check(rowIds(back).equals(rowIds(p3)),"Replay page-three keyset after terminal page");Bundle home=call("wxid_account","",0,"");check(rowIds(home).equals(rowIds(p1))&&home.getString("cursor").equals(c1),"Home keeps query namespace and deterministic first cursor");Bundle backAgain=call("wxid_account",c2,0,"");check(rowIds(backAgain).equals(rowIds(p3)),"Replay prior cursor after home");}
  static Set<Long> expected(boolean core,int type,String search){Set<Long> ids=new HashSet<>();for(long id=1;id<=401;id++){if(id%17==0||core&&id%19==0)continue;int t=(int)(id%8)+1;if(type>0&&t!=type||type==-1&&t<=4)continue;if(!search.isEmpty()&&id!=1)continue;ids.add(id);}return ids;}
 static void drain()throws Exception{var f=HostGroupLeaveFavoritesPage.class.getDeclaredField("TASKS");f.setAccessible(true);Object pool=f.get(null);var e=pool.getClass().getDeclaredField("executor");e.setAccessible(true);CountDownLatch drained=new CountDownLatch(1);((ThreadPoolExecutor)e.get(pool)).execute(drained::countDown);check(drained.await(10,TimeUnit.SECONDS),"Worker drain");}
 static void invalidation(Runnable mutate)throws Exception{Bundle first=call("","",0,"");String cursor=first.getString("cursor");mutate.run();page.request(request("wxid_account",cursor,0,""));check(await().code()==2,"Cursor root invalidation");}
 static void rejectedCursor(String cursor,int type,String search,String label)throws Exception{
   int queries=fixture.State.queries;page.request(request("wxid_account",cursor,type,search));
   check(await().code()==1,label+" returns FAILED");check(fixture.State.queries==queries,label+" does not query");
  }
  static void cursorBindings()throws Exception{
   String original=call("","",0,"").getString("cursor");
   rejectedCursor(UUID.randomUUID()+":0:1",0,"","Unknown namespace");
   rejectedCursor("bad-cursor",0,"","Malformed cursor");
   rejectedCursor(original,1,"","Filter mismatch");rejectedCursor(original,0,"other","Search mismatch");
   Bundle replay=call("wxid_account",original,0,"");
   check(rowIds(replay).equals(rowIds(call("wxid_account",original,0,""))),"Same position is repeatable after failures");
   String typed=call("wxid_account","",1,"").getString("cursor");
   check(!GroupLeaveFavoritesProtocol.decodeCursor(original).namespace().equals(GroupLeaveFavoritesProtocol.decodeCursor(typed).namespace()),"New filter renews namespace");
   rejectedCursor(original,0,"","Expired namespace");
   String searched=call("wxid_account","",0,"needle").getString("cursor");
   check(!GroupLeaveFavoritesProtocol.decodeCursor(typed).namespace().equals(GroupLeaveFavoritesProtocol.decodeCursor(searched).namespace()),"New search renews namespace");
   check(searched.equals(call("wxid_account","",0,"  NEEDLE  ").getString("cursor")),"Normalized search reuses namespace");
   String current=call("wxid_account","",0,"").getString("cursor");String ns=GroupLeaveFavoritesProtocol.decodeCursor(current).namespace();
   Bundle empty=call("wxid_account",GroupLeaveFavoritesProtocol.encodeCursor(ns,0,1),0,"");
   check(rows(empty).isEmpty()&&!empty.getBoolean("hasMore"),"Smallest valid position yields empty terminal page");
   check(!rows(call("wxid_account",current,0,"")).isEmpty(),"Empty terminal page retains session");
   check(rowIds(call("wxid_account",GroupLeaveFavoritesProtocol.encodeCursor(ns,Long.MAX_VALUE,Long.MAX_VALUE),0,"")).equals(rowIds(call("wxid_account","",0,""))),"Maximum cursor numbers bind as SQL long arguments");
  }
  static void accounting(ClassLoader loader)throws Exception{
   check(workspaceUsed()==0&&metadataUsed()==0,"Previous owners fully released");
   try(AutoCloseable held=metadata().reserve(GroupLeaveFavoritesProtocol.METADATA_PARTITION,GroupLeaveFavoritesProtocol.METADATA_BYTES)){
    boolean rejected=false;try{new HostGroupLeaveFavoritesPage(loader);}catch(RejectedExecutionException expected){rejected=true;}
    check(rejected,"Metadata capacity rejects constructor");check(workspaceUsed()==0,"Rejected constructor reserves no workspace");
   }
   fixture.State.storage=new gd2.d();page=new HostGroupLeaveFavoritesPage(loader);
   check(metadataUsed()==GroupLeaveFavoritesProtocol.METADATA_BYTES&&workspaceUsed()==0,"Idle settings owner holds only metadata");
   try(AutoCloseable held=workspace().reserve(GroupLeaveFavoritesProtocol.WORKSPACE_PARTITION,GroupLeaveFavoritesProtocol.WORKSPACE_BYTES)){
    int queries=fixture.State.queries;page.request(request("","",0,""));check(await().code()==3,"Workspace rejection maps to BUSY");drain();
    check(fixture.State.queries==queries&&workspaceUsed()==GroupLeaveFavoritesProtocol.WORKSPACE_BYTES,"Rejected page does not query or release another reservation");
   }
   check(workspaceUsed()==0,"External workspace released");call("","",0,"");drain();
   fixture.State.afterQuery=()->{throw new IllegalStateException("Injected query failure");};page.request(request("","",0,""));
   check(await().code()==1,"Native query failure returns FAILED");drain();check(workspaceUsed()==0,"Failure finally releases workspace");
   fixture.State.entered=new CountDownLatch(1);fixture.State.gate=new CountDownLatch(1);CountDownLatch entered=fixture.State.entered;
   page.request(request("","",0,""));check(entered.await(10,TimeUnit.SECONDS),"Native query entered");
   check(workspaceUsed()==GroupLeaveFavoritesProtocol.WORKSPACE_BYTES,"Running query reserves 2 MiB");
   page.request(request("","",0,""));check(workspaceUsed()==GroupLeaveFavoritesProtocol.WORKSPACE_BYTES,"Queued page reserves no second workspace");
   page.request(request("","",0,""));check(await().code()==3,"Third request BUSY");
   page.close();page.close();check(workspaceUsed()==GroupLeaveFavoritesProtocol.WORKSPACE_BYTES,"Close retains running workspace");
   check(metadataUsed()==GroupLeaveFavoritesProtocol.METADATA_BYTES,"Close retains metadata until actual exit");
   boolean rejected=false;try{new HostGroupLeaveFavoritesPage(loader);}catch(RejectedExecutionException expected){rejected=true;}check(rejected,"Running cancelled query prevents reopen");
   fixture.State.gate.countDown();drain();check(replies.isEmpty(),"Close suppresses running and queued callbacks");
   check(workspaceUsed()==0&&metadataUsed()==0,"Actual exit releases workspace and metadata");
   for(String name:new String[]{"querySession","directory","access","retainedMetadata"}){var field=HostGroupLeaveFavoritesPage.class.getDeclaredField(name);field.setAccessible(true);check(field.get(page)==null,"No retained "+name+" after exit");}
   page=new HostGroupLeaveFavoritesPage(loader);check(!rows(call("","",0,"")).isEmpty(),"Reopen after actual exit");drain();page.close();drain();
   for(int round=0;round<20;round++){page=new HostGroupLeaveFavoritesPage(loader);check(metadataUsed()==GroupLeaveFavoritesProtocol.METADATA_BYTES,"Reopen metadata accounted");page.close();check(workspaceUsed()==0&&metadataUsed()==0,"Idle close releases reservation");}
  }
   static byte[] combine(byte[]...parts){var out=new java.io.ByteArrayOutputStream();for(byte[] p:parts)out.writeBytes(p);return out.toByteArray();}
   static byte[] unsigned(long number){var out=new java.io.ByteArrayOutputStream();do{int b=(int)(number&127);number>>>=7;out.write(b|(number==0?0:128));}while(number!=0);return out.toByteArray();}
   static byte[] text(int field,String value){return message(field,value.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
   static byte[] message(int field,byte[] bytes){return combine(unsigned(((long)field<<3)|2),unsigned(bytes.length),bytes);}
   static byte[] number(int field,long value){return combine(unsigned((long)field<<3),unsigned(value));}
   static void item(int type,String xml,byte[] favorite,byte[] tag,String from,String room)throws Exception{
    fixture.Db.execute("DELETE FROM FavItemInfo WHERE localId>=9000");
    fixture.Db.execute("INSERT INTO FavItemInfo(localId,type,updateTime,xml,fromUser,itemStatus,favProto,tagProto,datatotalsize,realChatName) VALUES(9001,?,20000000,?,?,1,X'"+java.util.HexFormat.of().formatHex(favorite)+"',X'"+java.util.HexFormat.of().formatHex(tag)+"',123456,?)",Integer.toString(type),xml,from,room);
   }
   static Bundle only()throws Exception{Bundle page=call("wxid_account","",0,"");check(rows(page).size()==1,"One fixture metadata row");return rows(page).get(0);}
   static boolean found(String search)throws Exception{return rows(call("wxid_account","",0,search)).size()==1;}
   static void failedMetadata(String label)throws Exception{page.request(request("wxid_account","",0,""));Reply r=await();check(r.code()==1,label+" FAILED");check(r.data()!=null&&r.data().getString("reason").contains("读取额度"),label+" explicit capacity reason");}
   static void metadataChecks(ClassLoader loader)throws Exception{
    fixture.State.storage=new gd2.d();fixture.State.root=new fixture.ContactDb();page=new HostGroupLeaveFavoritesPage(loader);
    fixture.Db.execute("BEGIN");fixture.Db.execute("UPDATE FavItemInfo SET itemStatus=0");
    try{
     byte[] none=new byte[0];
     item(1,"<desc>XML text</desc>",text(7,"Native text"),none,"wxid_sender","room_source@chatroom");
     Bundle row=only();check(row.getString("title").equals("Native text"),"Native text precedes XML");
     check(row.getLong("totalSize")==123456&&row.getLong("updateTime")==20000000000L,"Metadata size and normalized time");
     check(row.getString("snippet").contains("Display-room_source@chatroom")&&row.getString("snippet").contains("Display-wxid_sender / RoomMember-wxid_sender"),"Room/contact/member summary");
     for(int type:new int[]{5,8,19}){byte[] nativeTitle=type==5?message(4,text(1,"Native web title")):text(6,"Native file title");item(type,"<datatitle>XML preferred title</datatitle>",nativeTitle,none,"","");check(only().getString("title").equals("XML preferred title"),"XML-first type "+type);}
     for(int type:new int[]{2,3,4,7,16,17,18,21,32,33}){item(type,"",message(2,combine(text(1,"Native data title"),text(2,"Second title"))),none,"","");check(only().getString("title").equals("Native data title"),"First data title type "+type);}
     item(5,"",message(4,text(1,"Native web title")),none,"","");check(only().getString("title").equals("Native web title"),"3180 web wire path");
     item(6,"",message(3,combine(text(5,"Location POI"),text(4,"Location label"))),none,"","");check(only().getString("title").equals("Location POI"),"Location native nested title");
     item(6,"",combine(text(5,"Top location"),message(3,text(5,"Nested POI"))),none,"","");check(only().getString("title").equals("Top location"),"Location top-level precedence");
     for(int type:new int[]{10,11}){item(type,"",message(10,combine(text(1,"Product title"),text(2,"Product fallback"))),none,"","");check(only().getString("title").equals("Product title"),"Product native title "+type);}
     for(int type:new int[]{12,15}){item(type,"",message(12,text(1,"Card title")),none,"","");check(only().getString("title").equals("Card title"),"Card native title "+type);}
     item(14,"",text(6,"Chat fallback"),none,"wxid_chat_source","");check(only().getString("title").equals("wxid_chat_source"),"Chat fromUser precedes protocol title");
     item(20,"",message(17,combine(text(5,"Finder description"),text(3,"Finder nickname"))),none,"","");check(only().getString("title").equals("Finder description"),"3180 named Finder schema");
     item(24,"",message(18,combine(text(6,"App title"),text(4,"App fallback"))),none,"","");check(only().getString("title").equals("App title"),"3180 app schema");
     item(3,"",message(2,number(10,65001)),none,"","");row=only();check(row.getString("title").equals("语音收藏")&&row.getString("snippet").contains("1分6秒"),"Voice fallback and rounded duration");
     item(1,"<title>XML fallback</title>",none,none,"","");check(only().getString("title").equals("XML fallback"),"Missing native title falls back to XML");
     item(1,"",message(4,text(1,"Readable native fallback")),none,"","");check(only().getString("title").equals("Readable native fallback"),"Longest readable native fallback");
     item(2,"",message(2,combine(text(1,""),text(2,"Second native title"))),none,"","");check(only().getString("title").equals("Second native title"),"Data second-title fallback");
     fixture.Db.execute("INSERT OR REPLACE INTO FavTagInfo VALUES(1,?),(2,?),(3,?)","resolved first tag","resolved second tag","resolved first tag");
     byte[] tags=combine(number(3,1),message(3,combine(unsigned(2),unsigned(3))),text(2,"User defined tag"),text(2,"resolved first tag"));
     item(1,"<taglist><tag>XML must not win</tag></taglist>",text(7,"Tagged favorite"),tags,"","");
     check(only().getStringArrayList("tags").equals(new ArrayList<>(List.of("resolved first tag","resolved second tag","User defined tag"))),"Tag IDs, packed IDs, names, order and dedupe");
     check(found("user defined")&&found("resolved second"),"Native tag search");
      check(fixture.State.contactTagQueries==0&&fixture.State.favoriteTagQueries>0,"3180 FavTagInfo is read from favorite storage, never contact database");
      fixture.State.failFavoriteTagQueries=true;item(1,"",text(7,"Tag storage failure"),tags,"","");page.request(request("wxid_account","",0,""));check(await().code()==1,"Favorite tag database errors propagate instead of silently dropping tags");fixture.State.failFavoriteTagQueries=false;drain();
     item(1,"<taglist><tag>XML tag one</tag><tag>XML tag two</tag><tag>XML tag one</tag></taglist>",text(7,"XML tag fallback"),none,"","");check(only().getStringArrayList("tags").equals(new ArrayList<>(List.of("XML tag one","XML tag two"))),"XML taglist fallback");
     item(1,"<taglist><tag>XML suppressed</tag></taglist>",text(7,"Unreadable user tags"),text(2,"!!!"),"","");check(only().getStringArrayList("tags").isEmpty(),"Present user-defined tag suppresses XML fallback before readability filtering");
     var tagParts=new ArrayList<byte[]>();for(int n=0;n<12;n++)tagParts.add(text(2,"tag-"+n+" "+"长".repeat(30)));tags=combine(tagParts.toArray(byte[][]::new));item(1,"",text(7,"Tag boundaries"),tags,"","");row=only();check(row.getStringArrayList("tags").size()==8&&row.getStringArrayList("tags").stream().allMatch(t->t.length()<=24),"Source eight-tags/24-character display limits");
     check(found("tag-7")&&!found("tag-8"),"Search only selected native eight tags");
     String longTitle="prefix "+"x".repeat(9000)+" native-tail-needle";item(1,"",text(7,longTitle),none,"","");check(only().getString("title").length()==256&&found("native-tail-needle"),"Search full native title beyond display and old 8KiB");
     String longXml="<desc>"+"x".repeat(9000)+" xml-tail-needle</desc>";item(1,longXml,none,none,"","");check(only().getString("title").length()==256&&found("xml-tail-needle"),"Search full XML candidate beyond 8KiB");
     String longTag="tag prefix "+"x".repeat(1000)+" tag-tail-needle";item(1,"",text(7,"Long tag favorite"),text(2,longTag),"","");check(only().getStringArrayList("tags").get(0).length()==24&&found("tag-tail-needle"),"Search full tag before 24-character display crop");
     check(found("9001"),"ID search retained");
     item(1,"<desc>"+"x".repeat(65523)+"</desc>",none,none,"","");check(only().getString("title").length()==256,"Exact 64KiB XML admitted");
     item(1,"<desc>"+"x".repeat(65524)+"</desc>",none,none,"","");failedMetadata("Oversize XML");
     item(1,"<desc>"+"中".repeat(22000)+"</desc>",none,none,"","");failedMetadata("UTF8 bytes counted for XML");
     item(1,"",new byte[65537],none,"","");failedMetadata("Oversize favProto");
     item(1,"",none,new byte[8193],"","");failedMetadata("Oversize tagProto");
     item(1,"",none,none,"x".repeat(65537),"");failedMetadata("Oversize source text");
     item(1,"",new byte[]{58,127,1},none,"","");page.request(request("wxid_account","",0,""));check(await().code()==1,"Malformed selected protobuf rejected");
     item(1,"",combine(text(7,"Known title survives unknown field"),message(100,new byte[]{-1,-1,-1})),none,"","");check(only().getString("title").equals("Known title survives unknown field"),"Unknown graph bytes skipped without parseFrom");
     byte[] many=message(2,text(1,"First data only"));for(int n=0;n<5000;n++)many=combine(many,message(2,new byte[0]));item(2,"",many,none,"","");check(only().getString("title").equals("First data only"),"Repeated data graph is never materialized");
     drain();check(workspaceUsed()==0,"Metadata success/failure releases workspace");
    }finally{fixture.Db.execute("ROLLBACK");page.close();drain();}
   }
   static Bundle mediaRequest(String account,String id,int type){Bundle data=request(account,"",type,"");data.putString("action","openMedia");data.putString("id",id);return data;}
   static void mediaChecks(ClassLoader loader)throws Exception{
    fixture.State.storage=new gd2.d();fixture.State.root=new fixture.ContactDb();page=new HostGroupLeaveFavoritesPage(new android.content.Context(),loader);
    fixture.Db.execute("BEGIN");fixture.Db.execute("UPDATE FavItemInfo SET itemStatus=0");
    try{
     byte[] projection=message(2,combine(text(20,"media-id"),number(15,4),text(1,"Native media title"),text(16,"mp4"),text(17,"wxid_owner")));
     item(4,"",projection,new byte[0],"","");page.request(mediaRequest("wxid_account","9001",4));Reply reply=await();
     check(reply.code()==0&&reply.data().getString("id").equals("9001")&&reply.data().getInt("type")==4,"Media success envelope");
     check(reply.data().getString("account").equals("wxid_account")&&reply.data().getInt("version")==1&&reply.data().getParcelable("descriptor")!=null,"Only descriptor and identity cross transport");drain();
     var actual=com.nice.mm.runtime.host.HostGroupLeaveFavoriteMedia.last;
     check(actual.dataId().equals("media-id")&&actual.nativeType()==4&&actual.data().equals("Native media title")&&actual.extension().equals("mp4")&&actual.owner().equals("wxid_owner"),"Five verified wire scalars reach media helper");
     check(ParcelFileDescriptor.opened==ParcelFileDescriptor.closed,"Host closes descriptor after response");
     page.request(mediaRequest("wxid_account","9001",2));check(await().code()==1,"Favorite media type mismatch rejected");
     page.request(mediaRequest("wxid_account","9002",4));check(await().code()==1,"Unknown media favorite rejected");
     int queries=fixture.State.queries;for(Bundle invalid:new Bundle[]{mediaRequest("","9001",4),mediaRequest("wxid_account","9001",1),mediaRequest("wxid_account","-1",4),mediaRequest("wxid_account","9999999999999999999",4)}){page.request(invalid);check(await().code()==1,"Malformed media request rejected");}check(fixture.State.queries==queries,"Invalid media requests never query");
     fixture.Db.execute("UPDATE FavItemInfo SET itemStatus=0 WHERE localId=9001");page.request(mediaRequest("wxid_account","9001",4));check(await().code()==1,"Invisible media rejected");fixture.Db.execute("UPDATE FavItemInfo SET itemStatus=1 WHERE localId=9001");
     com.nice.mm.runtime.host.HostGroupLeaveFavoriteMedia.hook=()->fixture.State.account="wxid_other";page.request(mediaRequest("wxid_account","9001",4));check(await().code()==2,"Account switch during media I/O");fixture.State.account="wxid_account";drain();check(ParcelFileDescriptor.opened==ParcelFileDescriptor.closed,"Account switch closes local descriptor");
     com.nice.mm.runtime.host.HostGroupLeaveFavoriteMedia.hook=()->{try{fixture.Db.execute("UPDATE FavItemInfo SET itemStatus=0 WHERE localId=9001");}catch(Exception failure){throw new RuntimeException(failure);}};page.request(mediaRequest("wxid_account","9001",4));check(await().code()==1,"Post-I/O favorite visibility rechecked");drain();check(ParcelFileDescriptor.opened==ParcelFileDescriptor.closed,"Visibility change closes descriptor");
     item(4,"",new byte[65537],new byte[0],"","");page.request(mediaRequest("wxid_account","9001",4));check(await().code()==1,"Oversize media protobuf rejected");
     item(4,"",message(2,text(20,"x".repeat(4097))),new byte[0],"","");page.request(mediaRequest("wxid_account","9001",4));check(await().code()==1,"Oversize media scalar rejected");
     item(4,"",projection,new byte[0],"","");
     try(AutoCloseable held=workspace().reserve(GroupLeaveFavoritesProtocol.WORKSPACE_PARTITION,GroupLeaveFavoritesProtocol.WORKSPACE_BYTES)){page.request(mediaRequest("wxid_account","9001",4));check(await().code()==3,"Media uses same workspace admission");}drain();
     fixture.State.storage=new ed2.f();fixture.State.visibility="starType IS NULL OR starType<>2";
     fixture.Db.execute("UPDATE FavItemInfo SET starType=2 WHERE localId=9001");page.request(mediaRequest("wxid_account","9001",4));check(await().code()==1,"Core media respects native migration visibility");
     fixture.Db.execute("UPDATE FavItemInfo SET starType=0 WHERE localId=9001");page.request(mediaRequest("wxid_account","9001",4));check(await().code()==0,"Core media backend descriptor");drain();
     CountDownLatch entered=new CountDownLatch(1),gate=new CountDownLatch(1);
     CountDownLatch cancelEntered=entered,cancelGate=gate;
     com.nice.mm.runtime.host.HostGroupLeaveFavoriteMedia.hook=()->{cancelEntered.countDown();while(true)try{cancelGate.await();break;}catch(InterruptedException ignored){}};
     page.request(mediaRequest("wxid_account","9001",4));check(entered.await(10,TimeUnit.SECONDS),"Media helper entered");page.close();
     check(workspaceUsed()==GroupLeaveFavoritesProtocol.WORKSPACE_BYTES&&metadataUsed()==GroupLeaveFavoritesProtocol.METADATA_BYTES,"Media actual I/O retains both reservations across close");gate.countDown();drain();
     check(replies.isEmpty()&&workspaceUsed()==0&&metadataUsed()==0,"Cancelled media suppresses callback and actual exit releases");
     page=new HostGroupLeaveFavoritesPage(new android.content.Context(),loader);entered=new CountDownLatch(1);gate=new CountDownLatch(1);
     CountDownLatch debtEntered=entered,debtGate=gate;
     com.nice.mm.runtime.host.HostGroupLeaveFavoriteMedia.hook=()->{debtEntered.countDown();while(true)try{debtGate.await();break;}catch(InterruptedException ignored){}};
     page.request(mediaRequest("wxid_account","9001",4));check(entered.await(10,TimeUnit.SECONDS),"Cleanup-debt media helper entered");
     com.nice.mm.runtime.host.HostGroupLeaveFavoriteMedia.cleanupFailure=true;page.close();gate.countDown();drain();
     check(workspaceUsed()==0&&metadataUsed()==GroupLeaveFavoritesProtocol.METADATA_BYTES,"After-exit unlink failure retains metadata but releases workspace");
     var retiredField=HostGroupLeaveFavoritesPage.class.getDeclaredField("RETIRED");retiredField.setAccessible(true);var retired=(java.util.concurrent.atomic.AtomicReference<?>)retiredField.get(null);check(retired.get()==page,"Failed cleanup generation retained after scope is gone");
     boolean rejected=false;try{new HostGroupLeaveFavoritesPage(new android.content.Context(),loader);}catch(RejectedExecutionException expected){rejected=true;}check(rejected&&retired.get()==page,"Reopen retries and cannot bypass failed cleanup debt");
     boolean closeFailed=false;try{page.close();}catch(IllegalStateException expected){closeFailed=true;}check(closeFailed&&metadataUsed()>0,"Repeated explicit close reports failed cleanup without releasing credit");
     com.nice.mm.runtime.host.HostGroupLeaveFavoriteMedia.cleanupFailure=false;HostGroupLeaveFavoritesPage old=page;page=new HostGroupLeaveFavoritesPage(new android.content.Context(),loader);
     check(retired.get()==null&&metadataUsed()==GroupLeaveFavoritesProtocol.METADATA_BYTES,"Successful reopen retires old generation before fresh admission");old.close();check(metadataUsed()==GroupLeaveFavoritesProtocol.METADATA_BYTES,"Old close cannot release new generation metadata");
    }finally{fixture.Db.execute("ROLLBACK");page.close();drain();}
   }
  public static void main(String[] args)throws Exception{
  fixture.State.helper=args[0];fixture.State.database=args[1];ClassLoader loader=FavoritesChecks.class.getClassLoader();cursorCodec();
  for(boolean core:new boolean[]{false,true}){fixture.State.storage=core?new ed2.f():new gd2.d();page=new HostGroupLeaveFavoritesPage(loader);
   check(collect(0,"").equals(expected(core,0,"")),"Native visibility/itemStatus set parity");check(collect(0,"").size()>200,"No total browse cap");
   check(collect(1,"").equals(expected(core,1,"")),"Type filter");check(collect(-1,"").equals(expected(core,-1,"")),"Other filter");
   check(collect(0,"NEEDLE").equals(expected(core,0,"needle")),"Search through all keyset pages");
   replayablePages();cursorBindings();
   if(core){invalidation(()->fixture.State.visibility="");check(collect(0,"").equals(expected(false,0,"")),"Native migration visibility enabled");invalidation(()->fixture.State.visibility="starType IS NULL OR starType<>2");}
   invalidation(()->fixture.State.account="wxid_other");fixture.State.account="wxid_account";
    invalidation(()->fixture.State.root=new Object());invalidation(()->fixture.State.storage=core?new ed2.f():new gd2.d());
   invalidation(()->{try{var field=fixture.State.storage.getClass().getDeclaredField("d");field.setAccessible(true);field.set(fixture.State.storage,core?new com.tencent.wcdb.core.Database():new fixture.Db());}catch(Exception failure){throw new AssertionError(failure);}});
   fixture.State.afterQuery=()->fixture.State.account="wxid_other";page.request(request("wxid_account","",0,""));check(await().code()==2,"Account changes during query");fixture.State.account="wxid_account";
   fixture.State.afterQuery=()->fixture.State.root=new Object();page.request(request("wxid_account","",0,""));check(await().code()==2,"Database changes during query");
   Bundle bad=request("","",0,"");bad.putInt("version",99);int queries=fixture.State.queries;page.request(bad);check(await().code()==1&&fixture.State.queries==queries,"Invalid version no query");
   bad=request("","",0,"x".repeat(129));page.request(bad);check(await().code()==1&&fixture.State.queries==queries,"Search input bound");
   drain();page.close();drain();check(replies.isEmpty(),"No unrelated late reply");
  }
  check(fixture.State.wraps>0,"Core wrapper path executed");
  metadataChecks(loader);
   mediaChecks(loader);
   accounting(loader);
   check(fixture.State.openCursors==fixture.State.closedCursors,"Every cursor closed");
  System.out.println("PASS "+checks+" assertions: current production favorite pages + SharedTasks/TaskOwner; SQLite keysets, native metadata/title/tag search, bounds, descriptor dispatch, identity, busy, close/reopen; Android/host doubles only");
 }
}''',
}


def run(output, classes_dir=None, sdk_dir=None):
    output.mkdir(parents=True, exist_ok=True)
    helper = output / 'query.py'
    helper.write_text('''import sys, sqlite3, base64
with sqlite3.connect(sys.argv[1], isolation_level=None) as db:
    for line in sys.stdin:
        try:
            values=[base64.b64decode(value).decode() for value in line.rstrip("\\n").split("\\t")]
            rows=db.execute(values[0],values[1:]).fetchall()
            print(len(rows))
            for row in rows:
                print("\\t".join("n:" if v is None else "i:"+str(v) if isinstance(v,int) else "b:"+base64.b64encode(v).decode() if isinstance(v,bytes) else "s:"+base64.b64encode(str(v).encode()).decode() for v in row))
            sys.stdout.flush()
        except Exception as error:
            print("ERROR:"+str(error),flush=True)
''')
    database = output / 'favorites.sqlite'
    with sqlite3.connect(database) as db:
        db.execute("CREATE TABLE IF NOT EXISTS FavItemInfo(localId INTEGER PRIMARY KEY,type INTEGER,updateTime INTEGER,xml TEXT,fromUser TEXT,itemStatus INTEGER,starType INTEGER,favProto BLOB,tagProto BLOB,datatotalsize INTEGER,toUser TEXT,realChatName TEXT,sourceId TEXT,ext TEXT,sessionId TEXT,transferCtx TEXT,starBizKey TEXT)")
        db.execute('CREATE TABLE IF NOT EXISTS FavTagInfo(id INTEGER PRIMARY KEY,name TEXT)')
        db.execute('DELETE FROM FavItemInfo')
        for identity in range(1, 402):
            title = 'needle-oldest' if identity == 1 else f'title-{identity}'
            if identity == 3:
                title = '🙂' * 300
            xml = f'<favitem><desc><![CDATA[{title}]]></desc><title>{title}</title><datatitle>{title}</datatitle><taglist><tag>tag-value</tag></taglist></favitem>'
            db.execute('INSERT INTO FavItemInfo(localId,type,updateTime,xml,fromUser,itemStatus,starType) VALUES (?,?,?,?,?,?,?)', (identity, identity % 8 + 1,
                       20_000_000 + identity // 45, xml, 'wxid_source', 0 if identity % 17 == 0 else 1,
                       2 if identity % 19 == 0 else 0))
    source = output / 'src'
    for name, content in FILES.items():
        path = source / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
    production = [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/HostGroupLeaveFavoritesPage.java',
                  ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config/GroupLeaveFavoritesProtocol.java',
                  ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/HostGroupLeaveFavoriteMetadata.java',
                  ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle/SharedTasks.java',
                  ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle/TaskOwner.java',
                  ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle/ResourceBudget.java']
    classes = output / 'classes'
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(classes), *map(str, production),
                    *map(str, source.rglob('*.java'))], check=True)
    result = subprocess.run(['java', '-cp', str(classes), 'FavoritesChecks', str(helper), str(database)],
                            capture_output=True, text=True, timeout=180)
    (output / 'fixture.log').write_text(result.stdout + result.stderr)
    print(result.stdout + result.stderr, end='')
    if result.returncode:
        raise SystemExit(result.returncode)
    (output / 'result.json').write_text(json.dumps({'status': 'passed', 'production': [str(p.relative_to(ROOT)) for p in production],
        'boundary': 'Current production adapter and task lifecycle with Android/host doubles and actual SQLite; not WCDB/Android/ART/device acceptance.'}, indent=2) + '\n')
    if classes_dir is not None:
        ui_output = output / 'ui'
        command = [sys.executable, str(ROOT / 'scripts/check_group_leave_monitor_ui.py'),
                   '--classes-dir', str(classes_dir.resolve()), '--sdk-dir', str((sdk_dir or classes_dir).resolve()),
                   '--output', str(ui_output)]
        ui = subprocess.run(command, timeout=180, check=False, capture_output=True, text=True)
        (output / 'ui-runner.log').write_text(ui.stdout + ui.stderr)
        print(ui.stdout + ui.stderr, end='')
        if ui.returncode: raise SystemExit(ui.returncode)
        result_path = output / 'result.json'
        result = json.loads(result_path.read_text())
        result['uiFocusedResult'] = json.loads((ui_output / 'result.json').read_text())
        result_path.write_text(json.dumps(result, indent=2) + '\n')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path)
    parser.add_argument('--classes-dir', type=Path, help='Fresh current SDK/Compose classes. Runs permanent UI/edit/import fixtures without recompiling production UI.')
    parser.add_argument('--sdk-dir', type=Path, help='SDK artifact directory used with --classes-dir; defaults to the classes directory.')
    args = parser.parse_args()
    if args.output:
        run(args.output.resolve(), args.classes_dir, args.sdk_dir)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-group-leave-favorites-') as temporary:
            run(Path(temporary), args.classes_dir, args.sdk_dir)


if __name__ == '__main__':
    main()
