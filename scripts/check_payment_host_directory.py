"""Run real HostDirectory with bounded read-only host/Android doubles."""
from pathlib import Path
import subprocess
import tempfile
root=Path(__file__).resolve().parents[1]
fixtures={
'android/database/Cursor.java':'''package android.database; public interface Cursor extends AutoCloseable {boolean moveToFirst();boolean moveToNext();boolean isNull(int i);String getString(int i);byte[] getBlob(int i);void close();}''',
'com/nice/mm/runtime/host/HostEnvironment.java':'''package com.nice.mm.runtime.host;public class HostEnvironment {public static boolean main;public static void requireWorker(){if(main)throw new IllegalStateException("main");}}''',
'b41/u1.java':'''package b41; public class u1 {public static String name="";public static boolean fail;public static String l(String member,String group){if(!member.equals("bob")||!group.equals("group@chatroom"))throw new AssertionError("order");if(fail)throw new IllegalStateException();return name;}}''',
'gp0/j1.java':'''package gp0; public class j1 {public static final Storage storage=new Storage();public static Storage x(){return storage;}public static class Storage {public kh5.z f=new kh5.z();}public static class DB {public boolean noRoomData;public int opened,closed;public String members="alice;bob",names="甲;乙";public byte[] room;public android.database.Cursor B(String sql,String[] args){if(noRoomData&&sql.contains("substr(roomdata"))throw new IllegalStateException("missing column");opened++;Object[] values;if(sql.contains("userinfo"))values=new Object[]{"self"};else if(sql.contains("rcontact"))values=new Object[]{"联系人"};else if(sql.contains("substr(memberlist"))values=new Object[]{room,members,names};else values=new Object[]{"group@chatroom"};return new android.database.Cursor(){boolean done;public boolean moveToFirst(){return true;}public boolean moveToNext(){if(done)return false;done=true;return true;}public boolean isNull(int i){return values[i]==null;}public String getString(int i){return (String)values[i];}public byte[] getBlob(int i){return (byte[])values[i];}public void close(){closed++;}};}}}''',
'kh5/z.java':'package kh5;public class z extends gp0.j1.DB {public Object a=new Object();}',
'com/nice/mm/runtime/host/DirectoryChecks.java':'''package com.nice.mm.runtime.host;public class DirectoryChecks {static void check(boolean b){if(!b)throw new AssertionError();}public static void main(String[] args)throws Exception{var d=new HostDirectory(DirectoryChecks.class.getClassLoader());var db=gp0.j1.storage.f;check(d.databaseIdentity()==db);check(d.writeDatabaseIdentity()==db.a);check(d.account().equals("self"));check(d.displayName("bob").equals("联系人"));b41.u1.name=" 原生群名 ";check(d.memberDisplayName("group@chatroom","bob").equals("原生群名"));b41.u1.name="bob";check(d.memberDisplayName("group@chatroom","bob").equals("乙"));b41.u1.fail=true;check(d.memberDisplayName("group@chatroom","bob").equals("乙"));db.noRoomData=true;check(d.memberDisplayName("group@chatroom","bob").equals("乙"));db.names="错位";check(d.memberDisplayName("group@chatroom","bob").equals("联系人"));check(db.opened==db.closed);HostEnvironment.main=true;try{d.account();throw new AssertionError();}catch(IllegalStateException expected){}HostEnvironment.main=false;d.close();d.close();try{d.displayName("bob");throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}check(db.opened==db.closed);System.out.println("PASS: real directory native signature/order/trim, host failure fallback, absent roomdata, aligned names, contact fallback, all cursors closed, main/closed rejection");}}'''
}
with tempfile.TemporaryDirectory(prefix='nice-host-directory-') as tmp:
 sources=[]
 for name,content in fixtures.items():
  p=Path(tmp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content);sources.append(p)
 sources += list((root/'core/src/main/java').rglob('*.java'))
 sources += [root/'runtime/src/main/java/com/nice/mm/runtime/host'/name for name in ('HostDirectory.java','RoomMemberNames.java')]
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-cp',tmp,'com.nice.mm.runtime.host.DirectoryChecks'],check=True,timeout=15)
