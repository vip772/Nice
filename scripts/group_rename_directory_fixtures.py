"""Narrow account/query/ContentValues doubles; no claim about SQLite/ART or native readiness."""
def build():
    return {
'android/content/ContentValues.java': '''package android.content;
import java.util.*;
public final class ContentValues {
 private final Map<String,Object> values=new HashMap<>();
 public Object get(String key){return values.get(key);}
 public boolean containsKey(String key){return values.containsKey(key);}
 public String getAsString(String key){Object value=get(key);return value==null?null:value.toString();}
 public void put(String key,String value){values.put(key,value);}
 public void put(String key,byte[] value){values.put(key,value);}
}''',
'android/database/Cursor.java': '''package android.database;
public interface Cursor extends AutoCloseable {
 int FIELD_TYPE_BLOB=4, FIELD_TYPE_STRING=3;
 boolean moveToFirst();boolean isNull(int index);String getString(int index);byte[] getBlob(int index);int getType(int index);void close();
}''',
'kh5/f.java': '''package kh5; public final class f { public Object a,b; }''',
'kh5/b0.java': '''package kh5;
import android.database.Cursor;
public final class b0 {
 public final f b=new f();public Object[] columns;public volatile int queries,closes;
 public Cursor B(String sql,String[] args){queries++;return new Cursor(){
  public boolean moveToFirst(){return columns!=null;}public boolean isNull(int i){return columns[i]==null;}
  public String getString(int i){return (String)columns[i];}public byte[] getBlob(int i){return (byte[])columns[i];}
  public int getType(int i){return columns[i] instanceof byte[]?FIELD_TYPE_BLOB:FIELD_TYPE_STRING;}
  public void close(){closes++;}
 };}
}''',
'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
public final class HostEnvironment { public static void requireWorker(){} }''',
'com/nice/mm/runtime/host/HostDirectory.java': '''package com.nice.mm.runtime.host;
public final class HostDirectory implements AutoCloseable {
 public String currentAccount="account-1";public kh5.b0 wrapper=new kh5.b0();
 public java.util.List<String> groups(){return java.util.List.of("r@chatroom");}
 public String avatarUrl(String id){return "";}public void close(){}
 public String account(){return currentAccount;}public Object databaseIdentity(){return wrapper;}
 public Object writeDatabaseIdentity(){return wrapper.b.a!=null?wrapper.b.a:wrapper.b.b;}
}''',
    }
