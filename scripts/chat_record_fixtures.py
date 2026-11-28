"""Explicit JVM platform/host doubles used only by check_chat_records.py."""

def extend(fixtures, root):
    f = dict(fixtures)
    base = root / 'scripts/fixtures/chatrecord/platform'
    for p in base.rglob('*.java'):
        f[p.relative_to(base).as_posix()] = p.read_text()
    key = 'android/widget/TextView.java'
    f[key] = f[key].replace('public class TextView extends', 'public class TextView extends', 1).replace(
        'private int maxWidth=',
        'private CharSequence hint;public CharSequence getHint(){return hint;}public void setHint(CharSequence value){hint=value;}private int maxWidth=')
    key = 'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'
    f[key] = f[key].replace('public int switches,',
        'public android.widget.TextView input;public void setHint(CharSequence value){input.setHint(value);}public int switches,')
    key = 'com/tencent/mm/storage/e9.java'
    assert 'public class e9 {' in f[key]
    f[key] = f[key].replace('public class e9 {', '''public class e9 {
 public boolean o;public int field_status;
 public void b1(String value){field_content=value;o=true;com.nice.mm.runtime.ChatRecordWrites.setters++;com.nice.mm.runtime.ChatRecordDb.trace.add("b1");}
 public android.content.ContentValues convertTo(){android.content.ContentValues values=new android.content.ContentValues();if(o)values.put("content",field_content);return values;}
 public void convertFrom(android.database.Cursor cursor){
  field_msgId=cursor.getLong(cursor.getColumnIndexOrThrow("msgId"));field_msgSvrId=cursor.getLong(cursor.getColumnIndexOrThrow("msgSvrId"));
  field_type=cursor.getInt(cursor.getColumnIndexOrThrow("type"));field_isSend=cursor.getInt(cursor.getColumnIndexOrThrow("isSend"));
  field_createTime=cursor.getLong(cursor.getColumnIndexOrThrow("createTime"));field_talker=cursor.getString(cursor.getColumnIndexOrThrow("talker"));
  field_content=cursor.getString(cursor.getColumnIndexOrThrow("content"));int status=cursor.getColumnIndex("status");if(status>=0)field_status=cursor.getInt(status);
  int reserved=cursor.getColumnIndex("reserved");if(reserved>=0)field_reserved=cursor.getString(reserved);o=false;
  com.nice.mm.runtime.ChatRecordWrites.decodes++;com.nice.mm.runtime.ChatRecordDb.trace.add("convertFrom");
 }
''', 1)
    key = 'com/tencent/mm/storage/f9.java'
    f[key] = '''package com.tencent.mm.storage;
public class f9 extends qf5.s0 {
 public final String fixtureAccount;public static int updated;
 public f9(){this(com.nice.mm.runtime.host.HostDirectory.currentAccount);}public f9(String account){fixtureAccount=account;}
 public int Ic(long id,e9 message){return com.nice.mm.runtime.ChatRecordWrites.legacySave(this,id,message);}
 public int Qc(long id,e9 message,boolean flag){updated++;return com.nice.mm.runtime.ChatRecordWrites.legacySave(this,id,message);}
 public String Za(String talker){return com.nice.mm.runtime.ChatRecordDb.partitionForTalker.getOrDefault(talker,"message");}
 public e9 O3(String talker,long id){return com.nice.mm.runtime.ChatRecordDb.forAccount(fixtureAccount).table(Za(talker)).values().stream()
  .filter(m->m.field_msgSvrId==id&&m.field_talker.equals(talker)).findFirst().map(com.nice.mm.runtime.ChatRecordDb::copy).orElse(null);}
 public void Z0(vn3.l0 event){com.nice.mm.runtime.ChatRecordWrites.messageNotify(this,event);}
 public long Bb(e9 message,boolean notify){return 1;}public long yb(e9 message){return 73;}
}'''
    key = 'com/tencent/mm/plugin/messenger/foundation/h2.java'
    assert 'return new com.tencent.mm.storage.f9();' in f[key]
    f[key] = f[key].replace('return new com.tencent.mm.storage.f9();', 'return com.nice.mm.runtime.ChatRecordWrites.storage();')
    key = 'com/tencent/wcdb/database/SQLiteDatabase.java'
    original = 'public int updateWithOnConflict(String t,ContentValues v,String w,String[] a,int c){return 1;}'
    assert original in f[key], 'WCDB fixture signature changed'
    f[key] = f[key].replace(original, 'public int updateWithOnConflict(String t,ContentValues v,String w,String[] a,int c){return com.nice.mm.runtime.ChatRecordWrites.update(this,t,v,w,a,c);}')
    f[key] = f[key].replace('public class SQLiteDatabase {', 'public class SQLiteDatabase {public String fixtureAccount=com.nice.mm.runtime.host.HostDirectory.currentAccount;')
    assert 'public String fixtureAccount=' in f[key]
    key = 'android/content/Context.java'
    f[key] = f[key].replace('public Context getApplicationContext()', 'public java.io.File getDatabasePath(String name){return new java.io.File(getFilesDir(),name);}public Context getApplicationContext()')
    key = 'android/content/ContentValues.java'
    f[key] = f[key].replace('public boolean containsKey', 'public void put(String k,String v){super.put(k,v);}public void put(String k,Integer v){super.put(k,v);}public void put(String k,Long v){super.put(k,v);}public Long getAsLong(String k){Object v=get(k);return v==null?null:Long.valueOf(v.toString());}public boolean containsKey')
    for key in ('com/robinhood/ticker/TickerView.java', 'com/tencent/mm/plugin/wallet_core/ui/view/WcPayMoneyLoadingView.java'):
        f[key] = fixtures[key].replace('com.nice.mm.runtime.CustomBalanceRuntimeChecks.dispatch', 'com.nice.mm.runtime.ChatRecordDispatch.dispatch')
    key = 'android/content/res/Resources.java'
    f[key] = f[key].replace('name.equals("icons_filled_share")', '(name.equals("icons_filled_share")||name.equals("icons_filled_edit_photo_pencil"))')
    key = 'android/view/Window.java'
    f[key] = f[key].replace('public class Window {', 'public class Window {public void setGravity(int value){}public void setSoftInputMode(int value){}')
    return f