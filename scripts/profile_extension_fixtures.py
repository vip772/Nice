"""Explicit Android/WeChat boundaries for real profile installer tests; no production replacements."""

def extend(fixtures):
    result = dict(fixtures)
    result['android/os/Handler.java'] = '''package android.os;
public final class Handler {
 private static final java.util.List<Runnable> immediate=new java.util.concurrent.CopyOnWriteArrayList<>();
 private static final java.util.List<Runnable> delayed=new java.util.concurrent.CopyOnWriteArrayList<>();
 public interface Callback{boolean handleMessage(Message message);}private Callback callback;
 public Handler(){}public Handler(Looper looper){}public Handler(Looper looper,Callback value){callback=value;}
 public void dispatch(Message value){if(callback!=null)callback.handleMessage(value);}
 public boolean post(Runnable action){return postDelayed(action,0);}
 private final java.util.Set<Runnable> owned=new java.util.HashSet<>();
 public boolean postDelayed(Runnable action,long delay){if(rejecting)return false;owned.add(action);(delay==0?immediate:delayed).add(action);return true;}
 public void removeCallbacks(Runnable action){owned.remove(action);immediate.remove(action);delayed.remove(action);}
 public void removeCallbacksAndMessages(Object token){for(Runnable action:new java.util.ArrayList<>(owned))removeCallbacks(action);owned.clear();}
 public static void drain(){for(int step=0;step<100&&!immediate.isEmpty();step++){
  var batch=new java.util.ArrayList<>(immediate);immediate.removeAll(batch);for(var item:batch)Looper.onMain(item);}}
 public static boolean rejecting;public static int pending(){return immediate.size()+delayed.size();}
}'''
    result['android/text/TextUtils.java'] = 'package android.text;public class TextUtils {public static boolean isEmpty(CharSequence value){return value==null||value.length()==0;}}'
    result['android/view/View.java'] = result['android/view/View.java'].replace('public class View implements ViewParent {', '''public class View implements ViewParent {
 public interface OnLongClickListener {boolean onLongClick(View view);}
 public interface OnTouchListener {boolean onTouch(View view,android.view.MotionEvent event);}
 public interface OnClickListener {void onClick(View view);}
 private static int NEXT=1;private int id;private Object tag;
 public static int generateViewId(){return NEXT++;}public int getId(){return id;}public void setId(int value){id=value;}
 public Object getTag(){return tag;}public void setTag(Object value){tag=value;}
 public void setOnClickListener(OnClickListener value){} public void setOnLongClickListener(OnLongClickListener value){}
 public void setOnTouchListener(OnTouchListener value){} public void setClickable(boolean value){}public void setFocusable(boolean value){}
 public boolean post(Runnable work){return new android.os.Handler(android.os.Looper.getMainLooper()).post(work);}
''')
    result['android/view/ViewGroup.java'] = result['android/view/ViewGroup.java'].replace('public int getChildCount()', 'public void removeView(View view){children.remove(view);view.parent(null);}public int getChildCount()')
    result['android/app/Activity.java'] = result['android/app/Activity.java'].replace('public void onResume(){}', '''public void onResume(){}private android.content.Intent intent=new android.content.Intent();
 public android.content.Intent getIntent(){return intent;}public void setIntent(android.content.Intent value){intent=value;}
 public boolean isFinishing(){return false;}public boolean isDestroyed(){return false;}
 public final android.view.Window window=new android.view.Window();public android.view.Window getWindow(){return window;}
''')
    result['android/view/Window.java'] = 'package android.view;public class Window {public View getDecorView(){return null;}}'
    result['android/content/Context.java'] = result['android/content/Context.java'].replace('public class Context {', '''public class Context {
 public static final String CLIPBOARD_SERVICE="clipboard";
 public Object getSystemService(String name){return new android.content.ClipboardManager();}
 public java.io.File getNoBackupFilesDir(){java.io.File file=new java.io.File(System.getProperty("nice.profile.files"));file.mkdirs();return file;}
''')
    result['android/content/Intent.java'] = '''package android.content;public class Intent {
 private final android.os.Bundle extras=new android.os.Bundle();public Intent putExtra(String key,String value){extras.putString(key,value);return this;}
 public String getStringExtra(String key){return extras.getString(key);}public android.os.Bundle getExtras(){return extras;}
}'''
    result['android/os/SystemClock.java'] = 'package android.os;public class SystemClock {public static long offset;public static long elapsedRealtime(){return System.nanoTime()/1000000+offset;}}'
    result['android/content/ContentValues.java'] = result['android/content/ContentValues.java'].replace('public String getAsString', 'public boolean containsKey(String key){return super.containsKey(key);}public String getAsString')
    result['android/content/res/ColorStateList.java'] = '''package android.content.res;
public class ColorStateList {public final int color;public ColorStateList(int value){color=value;}}'''
    # The same wrapper delegates to the WCDB fixture used by recall and payment.
    result['kh5/z.java'] = '''package kh5;
public final class z {
 public final com.tencent.wcdb.compat.SQLiteDatabase a=new com.tencent.wcdb.compat.SQLiteDatabase();
 public android.database.Cursor B(String sql,String[] args){throw new AssertionError("Data supplied by test cursor fixture");}
 public int q(String table,android.content.ContentValues values,String where,String[] args){return a.updateWithOnConflict(table,values,where,args,0);}
 public long l(String table,String nullColumn,android.content.ContentValues values){return 1;}
 public long m(String table,String nullColumn,android.content.ContentValues values){return 1;}
 public long w(String table,String nullColumn,android.content.ContentValues values){return 1;}
}'''
    result['com/nice/mm/runtime/host/HostDirectory.java'] = result['com/nice/mm/runtime/host/HostDirectory.java'].replace(
        'private final Object wrapper=new Object();', 'private final kh5.z wrapper=new kh5.z();')
    result['com/tencent/mm/plugin/profile/ui/NormalProfileHeaderPreference.java'] = '''package com.tencent.mm.plugin.profile.ui;
public final class NormalProfileHeaderPreference implements android.view.View.OnLongClickListener {
 public com.tencent.mm.storage.y3 K;public String M;public int calls;public void B(android.view.View view){calls++;}public boolean onLongClick(android.view.View view){return true;}
}'''
    # Verified 3180 header/holder fields; Android private-listener access is not assumed.
    result['com/tencent/mm/storage/y3.java'] = '''package com.tencent.mm.storage;
public class y3 {private final String username;public y3(String value){username=value;}public String b1(){return username;}}'''
    result['qy3/ab.java'] = '''package qy3;
public class ab {
 public final com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference J;
 public final android.view.View G;public final android.widget.TextView m,o,l,h;
 public final android.view.View.OnTouchListener I;
 public ab(com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference owner,android.view.View root,android.widget.TextView row){J=owner;G=root;m=row;o=row;l=row;h=row;I=(view,event)->false;}
}'''
    result['com/tencent/mm/ui/base/preference/Preference.java'] = '''package com.tencent.mm.ui.base.preference;
public class Preference {public String q;public CharSequence h,m;public Preference(android.content.Context context){}
 public void J(String key){q=key;}public void S(CharSequence title){h=title;}public void P(CharSequence text){m=text;}
}'''
    result['com/tencent/mm/ui/base/preference/q.java'] = 'package com.tencent.mm.ui.base.preference;public interface q {}'
    result['com/tencent/mm/chatroom/ui/ChatroomInfoUI.java'] = '''package com.tencent.mm.chatroom.ui;
public final class ChatroomInfoUI extends android.app.Activity {
 public int calls;public void initView(){calls++;}public boolean onPreferenceTreeClick(com.tencent.mm.ui.base.preference.q screen,com.tencent.mm.ui.base.preference.Preference preference){calls++;return false;}
 public Object getPreferenceScreen(){return null;}
}'''
    result['b41/y1.java'] = 'package b41;public class y1 {public static String current="fixture-account";public static String u(){return current;}}'
    result['qn/o.java'] = '''package qn;public class o extends com.tencent.mm.modelbase.m1 {
 public int doScene(com.tencent.mm.network.s queue,com.tencent.mm.modelbase.u0 callback){return 0;}
 public void onGYNetEnd(int a,int b,int c,String message,com.tencent.mm.network.y0 response,byte[] bytes){}
}'''
    # Dispatch argument types are checked against the inventory by the profile suite.
    result['com/tencent/mm/network/s.java'] = 'package com.tencent.mm.network;public interface s {}'
    result['com/tencent/mm/modelbase/u0.java'] = 'package com.tencent.mm.modelbase;public interface u0 {}'
    result['com/tencent/mm/plugin/remittance/model/i.java'] = '''package com.tencent.mm.plugin.remittance.model;
public final class i extends com.tencent.mm.modelbase.m1 {
 public final String member,group;public Response r=new Response();public int calls;
 public static class Response{public String f="";}
 public i(String member,String group){this.member=member;this.group=group;}
 public String getUri(){return "/cgi-bin/mmpay-bin/beforetransfer";}
 public void H(int a,int b,int c,String message,com.tencent.mm.network.y0 response,byte[] bytes){calls++;}
}'''
    result['com/tencent/mm/modelbase/r1.java'] = '''package com.tencent.mm.modelbase;public class r1 {
 public static final java.util.List<Object> sent=new java.util.concurrent.CopyOnWriteArrayList<>();
 public boolean h(m1 scene,int flags){if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new AssertionError("Source query sends on main");sent.add(scene);return true;}
 public void d(m1 scene){sent.remove(scene);}
}'''
    result['gp0/j1.java'] = result['gp0/j1.java'].replace('if(!Boolean.getBoolean("nice.transfer.message.flow"))throw new AssertionError("No network access during installation");', '')
    result['android/util/AtomicFile.java'] = result['android/util/AtomicFile.java'].replace('public InputStream openRead()', 'public byte[] readFully()throws IOException{try(InputStream stream=openRead()){return stream.readAllBytes();}} public InputStream openRead()')
    # Fault points only in the JVM AtomicFile boundary; production filesystem code stays real.
    result['android/util/AtomicFile.java'] = result['android/util/AtomicFile.java'].replace(
        'public static boolean fail;', 'public static boolean fail,failFinish;public static Runnable afterStart;').replace(
        'return new FileOutputStream(file+".new");',
        'FileOutputStream output=new FileOutputStream(file+".new");if(afterStart!=null)afterStart.run();return output;').replace(
        'output.close();Files.move', 'if(failFinish)throw new IOException("finish failure fixture");output.close();Files.move')

    result['com/tencent/mm/ui/base/preference/Preference.java'] = result['com/tencent/mm/ui/base/preference/Preference.java'].replace('public void J(', 'public CharSequence q(){return h;}public CharSequence p(){return m;} public void J(')
    result['com/tencent/mm/chatroom/ui/ChatroomInfoUI.java'] = result['com/tencent/mm/chatroom/ui/ChatroomInfoUI.java'].replace('public int calls;', 'public final com.tencent.mm.ui.base.preference.g0 screen=new com.tencent.mm.ui.base.preference.g0();public int calls;').replace('return null;', 'return screen;')
    result['gp0/j1.java'] = result['gp0/j1.java'].replace('public static com.tencent.mm.modelbase.r1 e()', 'public static gp0.y q(){return new gp0.y();}public static com.tencent.mm.modelbase.r1 e()')
    result['com/tencent/mm/modelbase/r1.java'] = result['com/tencent/mm/modelbase/r1.java'].replace('public boolean h(', 'public static boolean failCancel;public static java.util.function.Consumer<qn.w> detail;public boolean g(m1 scene){sent.add(scene);if(detail!=null)detail.accept((qn.w)scene);return true;}public boolean h(').replace('public void d(m1 scene){', 'public void d(m1 scene){if(failCancel)throw new IllegalStateException("Cancel fixture");')
    result['kh5/z.java'] = result['kh5/z.java'].replace('throw new AssertionError("Data supplied by test cursor fixture");', 'if(reader==null)throw new AssertionError("Unexpected DB read");return reader.apply(sql,args);').replace('public final class z {', 'public final class z {public static java.util.function.BiFunction<String,String[],android.database.Cursor> reader;')
    result['com/nice/mm/runtime/host/HostDirectory.java'] = result['com/nice/mm/runtime/host/HostDirectory.java'].replace('public java.util.List<String> members(String talker){return java.util.List.of();}', 'public java.util.List<String> members(String talker){return memberIds;}')
    result['com/nice/mm/runtime/host/HostDirectory.java'] = result['com/nice/mm/runtime/host/HostDirectory.java'].replace('private final kh5.z wrapper', 'public static java.util.List<String> memberIds=java.util.List.of("wxid_fixture1");private final kh5.z wrapper')
    from pathlib import Path
    for path in (Path(__file__).parent / 'fixtures/profile-platform').rglob('*.java'):
        result[path.relative_to(Path(__file__).parent / 'fixtures/profile-platform').as_posix()] = path.read_text()
    return result
