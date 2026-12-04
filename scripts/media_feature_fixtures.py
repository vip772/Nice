"""Android/3180 method-body fixtures for real media installers, not production replacements."""
from pathlib import Path

def extend(fixtures):
    result = dict(fixtures)
    result['android/app/Activity.java'] = result['android/app/Activity.java'].replace('public void onResume(){}', '''public void onResume(){}
 public final java.util.Map<Integer,android.view.View> views=new java.util.HashMap<>();
 public <T extends android.view.View>T findViewById(int id){return (T)views.get(id);}
''')
    result['android/view/View.java'] = result['android/view/View.java'].replace('public boolean failDetach;', '''public boolean failDetach;
 private boolean enabled=true;public boolean isEnabled(){return enabled;}public void setEnabled(boolean value){enabled=value;}
 public boolean hasOnClickListeners(){return mListenerInfo.mOnClickListener!=null;}
 public int clicks;public boolean performClick(){if(mListenerInfo.mOnClickListener==null)return false;clicks++;mListenerInfo.mOnClickListener.onClick(this);return true;}
''')
    result['android/content/res/Resources.java'] = result['android/content/res/Resources.java'].replace('return 0;', 'return name.equals("cnb")?101:name.equals("p1o")?102:0;')
    result['com/nice/mm/runtime/host/HostDirectory.java'] = result['com/nice/mm/runtime/host/HostDirectory.java'].replace('return "fixture-account";', 'if(unavailable)throw new IllegalStateException("Account fixture");return currentAccount;').replace('public final class HostDirectory implements AutoCloseable {', '''public final class HostDirectory implements AutoCloseable {
 public static String currentAccount="fixture-account";public static boolean unavailable;
''')
    result['gp0/j1.java'] = result['gp0/j1.java'].replace('public static Object v(Class<?> key)', 'public static lp0.a v(Class<?> key)')
    result['tn3/c4.java'] = 'package tn3;public interface c4 extends lp0.a {}'
    result['lp0/a.java'] = 'package lp0;public interface a {}'
    result['pc5/k4.java'] = result['pc5/k4.java'].replace('public int m,o;', 'public int g,m,o;public long r;')
    result['com/tencent/mm/storage/e9.java'] = result['com/tencent/mm/storage/e9.java'].replace('public class e9 {', 'public class e9 {public String field_imgPath="";')
    result['com/tencent/mm/storage/f9.java'] = result['com/tencent/mm/storage/f9.java'].replace('public class f9 {', '''public class f9 {
 public static final java.util.Map<Long,e9> messages=new java.util.concurrent.ConcurrentHashMap<>();
 public static final java.util.Map<String,String> tableByTalker=new java.util.concurrent.ConcurrentHashMap<>();
 public static int reads;public static String partition="message";
 public e9 O3(String talker,long id){reads++;e9 value=messages.get(id);return value!=null&&talker.equals(value.field_talker)?value:null;}
''')
    result['com/tencent/mm/storage/f9.java'] = result['com/tencent/mm/storage/f9.java'].replace(
        'public String Za(String talker) { return "message"; }',
        'public String Za(String talker) { return tableByTalker.getOrDefault(talker, partition); }')

    result['com/tencent/mm/pluginsdk/model/app/k0.java'] = result['com/tencent/mm/pluginsdk/model/app/k0.java'].replace('public class k0 {', '''public class k0 {
 public static int initialized;
 public static String s(long id,String talker,String xml,String path){initialized++;d value=new d();value.field_msgInfoId=id;value.field_msgInfoTalker=talker;k04.l0.record=value;return "initialized";}
''')
    result['com/tencent/mm/modelbase/q0.java'] = 'package com.tencent.mm.modelbase;public class q0 {public final com.tencent.mm.storage.e9 a;public q0(){a=null;}public q0(com.tencent.mm.storage.e9 value,boolean flag){a=value;}}'
    result['com/tencent/mm/plugin/messenger/foundation/a2.java'] = '''package com.tencent.mm.plugin.messenger.foundation;
public class a2 {
 public static java.util.function.Function<com.tencent.mm.modelbase.p0,com.tencent.mm.modelbase.q0> wrapped;
 public static java.util.function.Function<com.tencent.mm.modelbase.p0,com.tencent.mm.modelbase.q0> observer;
 public static int bCalls;
 public static com.tencent.mm.modelbase.q0 b(com.tencent.mm.modelbase.p0 message,pc5.p35 sync,tn3.e5 callback){
  bCalls++;if(observer!=null)return observer.apply(message);return wrapped==null?null:wrapped.apply(message);
 }
 public void c(pc5.k4 message,Object extra,int source,pc5.p35 sync,tn3.e5 callback){b(new com.tencent.mm.modelbase.p0(message),sync,callback);}
}'''
    result['android/content/Intent.java'] = result['android/content/Intent.java'].replace('public String getStringExtra', 'public Intent putExtra(String key,boolean value){extras.putBoolean(key,value);return this;}public Intent putExtra(String key,int value){extras.putInt(key,value);return this;}public int getIntExtra(String key,int fallback){return extras.containsKey(key)?extras.getInt(key):fallback;}public boolean getBooleanExtra(String key,boolean fallback){return extras.getBoolean(key,fallback);}public String getStringExtra')
    result['com/tencent/mm/modelbase/p0.java'] = result['com/tencent/mm/modelbase/p0.java'].replace('public p0(pc5.k4 value)', 'public p0(){}public p0(pc5.k4 value)')
    result["android/content/pm/PackageInfo.java"] = result["android/content/pm/PackageInfo.java"].replace("public class PackageInfo {", "public class PackageInfo {public String versionName=\"8.0.78\";")
    result['android/content/ContentValues.java'] = result['android/content/ContentValues.java'].replace('public String getAsString', 'public Long getAsLong(String key){Object value=get(key);return value==null?null:((Number)value).longValue();}public String getAsString')
    result['android/util/Xml.java'] = 'package android.util;public class Xml {public static org.xmlpull.v1.XmlPullParser newPullParser(){return new org.kxml2.io.KXmlParser();}}'
    original_video = result['s61/v2.java']
    original_video_store = result['s61/d3.java']
    original_vfs = result['com/tencent/mm/vfs/z6.java']
    base = Path(__file__).parent / 'fixtures/media-platform'
    for path in base.rglob('*.java'):
        result[path.relative_to(base).as_posix()] = path.read_text()
    result['com/tencent/mm/vfs/z6.java'] = original_vfs.replace('public class z6 {', 'public class z6 {public static long size;public static long l(String path){return size;}')
    result['s61/d3.java'] = original_video_store.replace('public class d3 {', 'public class d3 {public static final v2 info=new v2();public static int downloads;public static int K(String path){downloads++;return 0;}').replace('return null;', 'return info;')
    result['s61/v2.java'] = original_video.replace('public class v2 {', 'public class v2 {public v2(){talker="";}public final android.content.ContentValues values=new android.content.ContentValues();public android.content.ContentValues b(){return values;}')
    result['androidx/recyclerview/widget/RecyclerView.java'] = '''package androidx.recyclerview.widget;
public class RecyclerView extends android.view.ViewGroup {public RecyclerView(android.content.Context c){super(c);}public boolean onTouchEvent(android.view.MotionEvent e){return false;}}'''
    return result
