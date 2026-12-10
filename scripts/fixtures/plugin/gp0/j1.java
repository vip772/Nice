package gp0;
public class j1 {public static final b0 STORE=new b0();public static b0 x(){return STORE;}
 public static final com.tencent.mm.modelbase.r1 QUEUE=new com.tencent.mm.modelbase.r1();
 public static Runnable afterQueue;public static boolean queueAvailable=true;
 public static com.tencent.mm.modelbase.r1 e(){if(afterQueue!=null)afterQueue.run();return queueAvailable?QUEUE:null;}
 public static final com.tencent.mm.plugin.messenger.foundation.h2 MESSAGE_SERVICE=new com.tencent.mm.plugin.messenger.foundation.h2();
 public static Object v(Class<?> type){return type==tn3.c4.class?MESSAGE_SERVICE:null;}
 public static class Storage {public Database f=new Database();}
 public static class Database implements qf5.k0 {
  public int closes,writes,accountReads,aliasReads;public String accountValue="account",aliasValue;public boolean change;public java.util.List<Object[]> rows=java.util.List.<Object[]>of(new Object[]{1L,"row"});
  public java.util.function.BiFunction<String,String[],java.util.List<Object[]>> scriptContact;
  public java.util.function.BiFunction<String,String[],java.util.List<Object[]>> scriptRoom;
  public java.util.function.BiFunction<String,String[],java.util.List<Object[]>> scriptProfile;
  public java.util.function.BiFunction<String,String[],java.util.List<Object[]>> scriptAvatar;
  public java.util.function.BiFunction<String,String[],java.util.List<Object[]>> scriptLabels;
  public java.util.function.BiFunction<String,String[],java.util.List<Object[]>> scriptUnread;
  public java.util.function.BiFunction<String,String[],java.util.List<Object[]>> scriptContactList;
  public java.util.function.BiFunction<String,String[],java.util.List<Object[]>> scriptMention;
  public java.util.function.BiFunction<String,String[],java.util.List<Object[]>> scriptStored;
  public Runnable afterStoredClose;
  public int storedReads;
  public boolean changeOnContactClose;
  public android.database.Cursor B(String sql,String[] args){
   boolean field=scriptProfile!=null&&(sql.contains("substr(value,1,4097) FROM userinfo WHERE id=? LIMIT 1")
     ||sql.startsWith("SELECT CASE WHEN typeof(lvbuff)='blob'"));
   boolean contactList=scriptContactList!=null&&(sql.contains(" FROM rcontact r LEFT JOIN img_flag i ")
      ||sql.contains(" FROM rcontact r WHERE r.username IN ("));
   boolean isAccount=!field&&!contactList&&sql.contains("userinfo");if(isAccount)accountReads++;
   boolean profile=isAccount&&args.length==2;
   if(profile){
    if(!"2".equals(args[0])||!"42".equals(args[1])||!sql.startsWith("SELECT (SELECT substr(value,1,513) FROM userinfo WHERE id=? LIMIT 1)"))
     throw new AssertionError("Unexpected account alias projection");
    aliasReads++;
   }
   boolean contact=scriptContact!=null&&(sql.endsWith(" FROM rcontact WHERE username=? LIMIT 1")
     ||sql.equals("SELECT substr(memberlist,1,262145) FROM chatroom WHERE chatroomname=? LIMIT 1"));
   boolean schema=scriptRoom!=null&&sql.equals("PRAGMA table_info(chatroom)");
   boolean room=scriptRoom!=null&&(sql.endsWith(" FROM chatroom WHERE chatroomname=? LIMIT 1")
      &&(sql.startsWith("SELECT substr(memberlist,1,262145),")||sql.startsWith("SELECT CASE WHEN length(CAST(memberlist AS BLOB))"))
      ||sql.contains(" FROM rcontact r JOIN chatroom c ON c.rowid="));
   boolean avatar=scriptAvatar!=null&&sql.endsWith(" FROM img_flag WHERE username=? LIMIT 1");
   boolean unread=scriptUnread!=null&&sql.contains(" FROM rconversation WHERE ");
   boolean mention=scriptMention!=null&&(sql.contains("length(CAST(displayname AS BLOB))")
     ||(sql.contains("length(CAST(alias AS BLOB))")&&sql.contains("length(CAST(nickname AS BLOB))")));
   boolean stored=scriptStored!=null&&sql.startsWith("SELECT msgId,msgSvrId,type,isSend,createTime,");
   if(stored)storedReads++;
   java.util.List<Object[]> result=stored?scriptStored.apply(sql,args):mention?scriptMention.apply(sql,args):contactList?scriptContactList.apply(sql,args):unread?scriptUnread.apply(sql,args):scriptLabels!=null&&!isAccount?scriptLabels.apply(sql,args):avatar?scriptAvatar.apply(sql,args):field?scriptProfile.apply(sql,args):schema||room?scriptRoom.apply(sql,args):contact?scriptContact.apply(sql,args):profile?java.util.List.<Object[]>of(new Object[]{accountValue,aliasValue}):
     isAccount?java.util.List.<Object[]>of(new Object[]{accountValue}):rows;
   String[] columns=schema?new String[]{"cid","name"}:profile?new String[]{"value","alias"}:isAccount?new String[]{"value"}:new String[]{"id","body"};
   final int[] pos={-1};return (android.database.Cursor)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{android.database.Cursor.class},(p,m,a)->{
    int col=a!=null&&a.length>0&&a[0] instanceof Integer?(Integer)a[0]:0;
    return switch(m.getName()) {
     case "moveToFirst" -> {pos[0]=0;yield !result.isEmpty();}
     case "moveToNext" -> {pos[0]++;yield pos[0]<result.size();}
     case "getColumnNames" -> columns;
     case "getColumnIndexOrThrow" -> {int index=java.util.Arrays.asList(columns).indexOf(a[0]);if(index<0)throw new IllegalArgumentException();yield index;}
     case "isNull" -> result.get(pos[0])[col]==null;
     case "getType" -> result.get(pos[0])[col]==null?0:result.get(pos[0])[col] instanceof Float || result.get(pos[0])[col] instanceof Double?2:result.get(pos[0])[col] instanceof Number?1:result.get(pos[0])[col] instanceof byte[]?4:3;
     case "getInt" -> ((Number)result.get(pos[0])[col]).intValue();
     case "getLong" -> ((Number)result.get(pos[0])[col]).longValue();
     case "getDouble" -> ((Number)result.get(pos[0])[col]).doubleValue();
     case "getString" -> (String)result.get(pos[0])[col];
     case "getBlob" -> (byte[])result.get(pos[0])[col];
     case "close" -> {closes++;if(stored&&afterStoredClose!=null)afterStoredClose.run();if(change||contact&&changeOnContactClose){change=false;changeOnContactClose=false;STORE.f=new Database();}yield null;}
     default -> throw new UnsupportedOperationException(m.getName());
    };});
  }
 }
}
