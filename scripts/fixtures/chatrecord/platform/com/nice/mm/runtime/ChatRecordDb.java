package com.nice.mm.runtime;
import android.database.Cursor;import android.content.ContentValues;import com.tencent.mm.storage.e9;
import java.util.*;import java.lang.reflect.*;
/** SQL result double, deliberately not a database engine. */
public class ChatRecordDb {
 public static final Map<Long,e9> rows=new LinkedHashMap<>();
 public static volatile java.util.concurrent.CountDownLatch entered,release;
 public static boolean nativeFails, failQuery, failPreview, concurrentWrite;
 public static int queries,closedCursors, writes;public static final List<String> tables=new ArrayList<>(List.of("message"));
 public Cursor B(String sql,String[] args){
  var ready=entered;var wait=release;
  if(ready!=null&&wait!=null){ready.countDown();boolean done=false;while(!done)try{done=wait.await(10,java.util.concurrent.TimeUnit.SECONDS);if(!done)throw new AssertionError("Query release timeout");}catch(InterruptedException ignored){/* Explicit non-cooperative platform query double. */}}
  queries++;if(failQuery)throw new IllegalStateException("query fixture");
  List<Object[]> data=new ArrayList<>();
  if(sql.contains("sqlite_master")){for(String t:tables)data.add(new Object[]{t});}
  else if(sql.startsWith("PRAGMA")){for(String c:"msgId,msgSvrId,type,isSend,createTime,talker,content".split(","))data.add(new Object[]{0,c});}
  else {
   List<e9> selected=new ArrayList<>(rows.values());
   if(sql.contains("isSend=1"))selected.removeIf(m->m.field_isSend!=1||!((m.field_createTime>=Long.parseLong(args[0])&&m.field_createTime<Long.parseLong(args[1]))||(args.length==4&&m.field_createTime>=Long.parseLong(args[2])&&m.field_createTime<Long.parseLong(args[3]))));
   else if(sql.contains("WHERE msgId=?"))selected.removeIf(m->m.field_msgId!=Long.parseLong(args[0]));
   else if(sql.contains("WHERE msgSvrId=?"))selected.removeIf(m->m.field_msgSvrId!=Long.parseLong(args[0])||(args.length>1&&!m.field_talker.equals(args[1])));
   else if(sql.contains("WHERE talker=?")){selected.removeIf(m->!m.field_talker.equals(args[0]));selected.sort(Comparator.comparingLong((e9 m)->m.field_createTime).thenComparingLong(m->m.field_msgId).reversed());}
   if(sql.contains("LIMIT 1")&&selected.size()>1)selected=selected.subList(0,1);
   for(e9 m:selected)data.add(new Object[]{m.field_msgId,m.field_msgSvrId,m.field_type,m.field_isSend,m.field_createTime,m.field_talker,m.field_content});
  }
  return cursor(data);
 }
 public static Cursor cursor(List<Object[]> data){int[] i={-1};boolean[] closed={false};return (Cursor)Proxy.newProxyInstance(Cursor.class.getClassLoader(),new Class[]{Cursor.class},(p,m,a)->switch(m.getName()){
  case "moveToFirst"->{i[0]=0;yield !data.isEmpty();}case "moveToNext"->++i[0]<data.size();case "getCount"->data.size();
  case "getString"->String.valueOf(data.get(i[0])[(Integer)a[0]]);case "getLong"->((Number)data.get(i[0])[(Integer)a[0]]).longValue();case "getInt"->((Number)data.get(i[0])[(Integer)a[0]]).intValue();
  case "close"->{if(!closed[0])closedCursors++;closed[0]=true;yield null;}case "isClosed"->closed[0];default->throw new AssertionError(m);});}
 public int updateWithOnConflict(String table,ContentValues values,String where,String[] args,int conflict){
  if(table.equals("rconversation")){if(failPreview)throw new IllegalStateException("preview fixture");return 1;}
  e9 m=rows.get(Long.parseLong(args[0]));if(m==null)return 0;
  if(concurrentWrite){m.field_content="native concurrent change";concurrentWrite=false;}
  if(args.length>1&&!m.field_content.equals(args[1]))return 0;
  m.field_content=values.getAsString("content");writes++;return 1;
 }
}
