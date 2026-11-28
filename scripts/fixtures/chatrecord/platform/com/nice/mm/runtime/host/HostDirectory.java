package com.nice.mm.runtime.host;
public final class HostDirectory implements AutoCloseable {
 public static String currentAccount="fixture-account";
 public static com.nice.mm.runtime.ChatRecordDb db=new com.nice.mm.runtime.ChatRecordDb();
 public String account(){return currentAccount;}public Object databaseIdentity(){return db;}
 public static final com.tencent.wcdb.database.SQLiteDatabase writer=new com.tencent.wcdb.database.SQLiteDatabase();
 public Object writeDatabaseIdentity(){return writer;}
 public java.util.List<String> groups(){return java.util.List.of();}public String groupForRow(String s){return "room@chatroom";}
 public String displayName(String s){return s;}public String avatarUrl(String s){return "";}
 public String memberDisplayName(String a,String b){return b;}public java.util.List<String> members(String s){return java.util.List.of();}
 public void close(){}
}
