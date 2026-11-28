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
    key = 'com/tencent/mm/storage/f9.java'
    f[key] = f[key].replace('public class f9 {', '''public class f9 {
 public e9 O3(String talker,long id){return com.nice.mm.runtime.ChatRecordDb.rows.values().stream().filter(m->m.field_msgSvrId==id&&m.field_talker.equals(talker)).findFirst().orElse(null);}
 public int Ic(long id,e9 message){if(com.nice.mm.runtime.ChatRecordDb.nativeFails)return 0;com.nice.mm.runtime.ChatRecordDb.rows.put(id,message);return 1;}
''') if 'O3(' not in f[key] else f[key].replace('public e9 O3(String talker,long id){return null;}', '''public e9 O3(String talker,long id){return com.nice.mm.runtime.ChatRecordDb.rows.values().stream().filter(m->m.field_msgSvrId==id&&m.field_talker.equals(talker)).findFirst().orElse(null);}
 public int Ic(long id,e9 message){if(com.nice.mm.runtime.ChatRecordDb.nativeFails)return 0;com.nice.mm.runtime.ChatRecordDb.rows.put(id,message);return 1;}''')
    f[key] = f[key].replace('com.nice.mm.runtime.ChatRecordDb.rows.put(id,message);return 1;',
                            'return com.nice.mm.runtime.ChatRecordWrites.save(id,message);')
    key = 'com/tencent/wcdb/database/SQLiteDatabase.java'
    original = 'public int updateWithOnConflict(String t,ContentValues v,String w,String[] a,int c){return 1;}'
    assert original in f[key], 'WCDB fixture signature changed'
    f[key] = f[key].replace(original, 'public int updateWithOnConflict(String t,ContentValues v,String w,String[] a,int c){return com.nice.mm.runtime.ChatRecordWrites.update(this,t,v,w,a,c);}')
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