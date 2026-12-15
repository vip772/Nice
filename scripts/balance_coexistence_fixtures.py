"""Host/Android declarations for complete mention and recall production installers.
Bodies emulate only the platform boundary; no Nice production installer is substituted.
"""
from pathlib import Path
import re


from text_mention_fixtures import native_types as text_mention_native_types


def extend(fixtures: dict[str, str], root: Path):
    result = dict(fixtures)
    result.update(text_mention_native_types())
    # Plugin transport boundary: type-correct doubles; default-off manual plugins do not bind.
    for name in ("IBinder", "Binder", "Messenger", "Message", "RemoteException"):
        result["android/os/" + name + ".java"] = (root / "scripts/fixtures/plugin/android/os" / (name + ".java")).read_text()
    result["android/content/ServiceConnection.java"] = (root / "scripts/fixtures/plugin/android/content/ServiceConnection.java").read_text()
    handler = result["android/os/Handler.java"]
    handler = handler.replace("public Handler(){}", "public interface Callback{boolean handleMessage(Message message);}private Callback callback;public Handler(Looper looper,Callback callback){this.callback=callback;}public void dispatch(Message message){if(callback!=null)callback.handleMessage(message);}public Handler(){}")
    result["android/os/Handler.java"] = handler
    # Production is compiled against the SDK before the doubles. Preserve Bundle's actual
    # BaseBundle ancestry: data::putString links to BaseBundle.putString in SDK bytecode.
    result["android/os/BaseBundle.java"] = result["android/os/Bundle.java"].replace(
        "public class Bundle {", "public class BaseBundle {"
    ).replace("private final Map<String,Object> values", "protected final Map<String,Object> values")
    result["android/os/Bundle.java"] = """package android.os;import java.util.ArrayList;
public class Bundle extends BaseBundle {
 public void putBinder(String key,IBinder value){values.put(key,value);}
 public IBinder getBinder(String key){return (IBinder)values.get(key);}
 public void putParcelable(String key,Object value){values.put(key,value);}
 public <T>T getParcelable(String key){return (T)values.get(key);}
 public void putParcelableArrayList(String key,ArrayList<Bundle> value){values.put(key,value);}
}"""
    result["android/content/Context.java"] = result["android/content/Context.java"].replace("public class Context {", "public class Context {public static final int BIND_AUTO_CREATE=1;public boolean bindService(Intent intent,ServiceConnection connection,int flags){return false;}public void unbindService(ServiceConnection connection){}")

    result['android/content/Context.java'] = result['android/content/Context.java'].replace(
        'public java.io.File getCacheDir()', 'public java.io.File getDir(String name,int mode){java.io.File dir=new java.io.File(getFilesDir(),name);dir.mkdirs();return dir;}public java.io.File getCacheDir()')
    # HostPluginRuntime uses the Context-owned external-media root; mirror the existing plugin boundary.
    media = next(line for line in (root / 'scripts/fixtures/plugin/android/content/Context.java').read_text().splitlines()
                 if 'getExternalMediaDirs()' in line)
    result['android/content/Context.java'] = result['android/content/Context.java'].replace(
        'public class Context {', 'public class Context {' + media)
    result['android/app/Application.java'] = '''package android.app;
public class Application extends android.content.Context {
 public interface ActivityLifecycleCallbacks {
  void onActivityCreated(Activity a,android.os.Bundle b);void onActivityStarted(Activity a);
  void onActivityResumed(Activity a);void onActivityPaused(Activity a);void onActivityStopped(Activity a);
  void onActivitySaveInstanceState(Activity a,android.os.Bundle b);void onActivityDestroyed(Activity a);
 }
 private final java.util.Set<ActivityLifecycleCallbacks> callbacks=new java.util.HashSet<>();
 public static String getProcessName(){return "com.tencent.mm";}
 public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){callbacks.add(callback);}
 public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){callbacks.remove(callback);}
 public int callbacks(){return callbacks.size();}
}'''
    activity = result['android/app/Activity.java']
    result['android/app/Activity.java'] = activity.replace('public Activity(){', 'public void onResume(){}public Activity(){')
    result['android/os/Binder.java'] = '''package android.os;public class Binder implements IBinder {public boolean alive=true;
 public String getInterfaceDescriptor(){return "fixture";}public boolean pingBinder(){return true;}
 public boolean isBinderAlive(){return true;}public IInterface queryLocalInterface(String descriptor){return null;}
 public void dump(java.io.FileDescriptor fd,String[] args){}public void dumpAsync(java.io.FileDescriptor fd,String[] args){}
 public boolean transact(int code,Parcel data,Parcel reply,int flags){return false;}
 public void linkToDeath(DeathRecipient recipient,int flags){}public boolean unlinkToDeath(DeathRecipient recipient,int flags){return true;}
}'''
    result['android/os/SystemClock.java'] = 'package android.os;public class SystemClock {public static long elapsedRealtime(){return System.nanoTime()/1000000;}}'
    result['android/graphics/Rect.java'] = 'package android.graphics;public class Rect {public int left,right,top,bottom;public Rect(){}public void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}}'
    result['android/graphics/Color.java'] = '''package android.graphics;public class Color {
 public static int parseColor(String value){return (int)Long.parseLong(value.substring(1),16);}
}'''
    result['android/widget/TextView.java'] = result['android/widget/TextView.java'].replace(
        'private CharSequence text=', 'public enum BufferType{NORMAL,SPANNABLE,EDITABLE} private CharSequence text=')
    result['android/view/View.java'] = result['android/view/View.java'].replace(
        'public ViewParent getParent()', 'public boolean onTouchEvent(android.view.MotionEvent event){return false;}public ViewParent getParent()')
    result['com/nice/mm/runtime/host/HostDirectory.java'] = result['com/nice/mm/runtime/host/HostDirectory.java'].replace(
        'public void close()', 'public java.util.List<String> members(String talker){return java.util.List.of();}public void close()')

    # Existing meaningful native mutation fixtures are reused without their unrelated test driver.
    files = ['gp0/RecallDatabase.java', 'lp0/a.java', 'tn3/c4.java',
             'com/tencent/mm/plugin/messenger/foundation/h2.java',
             'com/tencent/mm/storage/e9.java', 'com/tencent/mm/storage/f9.java',
             'com/tencent/mm/modelsimple/b1.java', 'b41/aa.java', 'b41/t.java',
             'rn3/p1.java', 'com/tencent/mm/autogen/events/RevokeNativeMsgEvent.java',
             'com/tencent/mm/sdk/event/IEvent.java',
             'com/tencent/mm/network/y0.java']
    for name in files:
        result[name] = (root / 'runtime/src/test/java' / name).read_text()
    result['com/tencent/mm/storage/e9.java'] = result['com/tencent/mm/storage/e9.java'].replace(
        'public String field_talker', 'public String G;public byte[] field_lvbuffer;public void r3(String value){G=value;}public String field_talker')
    result['com/tencent/mm/storage/f9.java'] = result['com/tencent/mm/storage/f9.java'].replace(
        'public static int updated;', 'public long Bb(e9 message,boolean notify){return 1;}public static int updated;')
    result['gp0/j1.java'] = result['gp0/j1.java'].replace('public static com.tencent.mm.modelbase.r1 e()', '''
 public static final Store store=new Store();
 public static final class Store {public final RecallDatabase f=new RecallDatabase();}
 public static Store x(){return store;}
 public static lp0.a v(Class<?> key){return new com.tencent.mm.plugin.messenger.foundation.h2();}
 public static com.tencent.mm.modelbase.r1 e()''')
    result['com/tencent/mm/modelsimple/d1.java'] = '''package com.tencent.mm.modelsimple;public class d1 {
 public long e;public String f;
 public void J(String a,String b,com.tencent.mm.storage.e9 message,String d){}
 public void onGYNetEnd(int a,int b,int c,String d,com.tencent.mm.network.y0 e,byte[] f){}
}'''
    result['com/tencent/mm/modelsimple/c1.java'] = '''package com.tencent.mm.modelsimple;
public class c1 {public com.tencent.mm.storage.e9 d;public void run(){}}'''
    for name in ['com/tencent/wcdb/database/SQLiteDatabase.java', 'android/database/sqlite/SQLiteDatabase.java']:
        result[name] = result[name].replace('public int updateWithOnConflict(',
            'public int update(String t,android.content.ContentValues v,String w,String[] args){return 1;}public int updateWithOnConflict(')
    result['xw3/l.java'] = 'package xw3;public class l {public void a(String a,String b,String c){}}'
    result['xw3/n.java'] = 'package xw3;public class n {public static n e=new n();public Object get(){return new l();}}'
    result['com/tencent/mm/pluginsdk/model/app/s0.java'] = 'package com.tencent.mm.pluginsdk.model.app;public class s0 {}'
    result['com/tencent/mm/pluginsdk/model/app/k0.java'] = result['com/tencent/mm/pluginsdk/model/app/k0.java'].replace(
        'public static android.util.Pair M(', 'public static boolean U(s0 message){return true;}public static android.util.Pair M(')
    result['vu1/d1.java'] = 'package vu1;public class d1 {public static String a(com.tencent.mm.storage.e9 message){return message.G;}}'
    result['c72/y.java'] = '''package c72;public class y {
 public y(String a,String b,com.tencent.mm.storage.emotion.EmojiInfo c,long d,int e,int f){}
}'''
    result['pc5/kk0.java'] = 'package pc5;public class kk0 {public String p;public int op(int code,Object[] values){return 0;}}'
    result['com/tencent/mm/feature/emoji/b0.java'] = result['com/tencent/mm/feature/emoji/b0.java'].replace(
        'public b72.h fj()', '''public void sj(String talker,com.tencent.mm.storage.emotion.EmojiInfo emoji,
 com.tencent.mm.storage.e9 message,com.tencent.mm.plugin.msg.MsgIdTalker identity,p95.d callback,int flags){}
 public b72.h fj()''')
    result['vv5/s0.java'] = 'package vv5;public class s0 {public android.view.View itemView;}'
    result['vv5/c.java'] = 'package vv5;public class c {}'
    result['am5/d.java'] = 'package am5;public class d extends vv5.c {public hn5.a d;}'
    result['hn5/a.java'] = 'package hn5;public class a {public com.tencent.mm.storage.e9 b;}'
    result['com/tencent/mm/ui/chatting/adapter/k.java'] = '''package com.tencent.mm.ui.chatting.adapter;
public class k {public java.util.List<Object> data=java.util.List.of();public void E0(vv5.s0 holder,int position){}}'''
    result['gk5/d.java'] = 'package gk5;public class d {}'
    result['com/tencent/mm/ui/chatting/viewitems/h0.java'] = '''package com.tencent.mm.ui.chatting.viewitems;
public class h0 {public android.view.View avatarIV,convertView,clickArea;
 public android.view.View getMainContainerView(){return clickArea;}}'''
    result['com/tencent/mm/ui/chatting/viewitems/b0.java'] = '''package com.tencent.mm.ui.chatting.viewitems;
public class b0 {public void o(h0 holder,gk5.d activity,String name,com.tencent.mm.storage.e9 message){}}'''
    result['xl5/g.java'] = '''package xl5;public class g {
 public void h(vv5.s0 holder,vv5.c model,int a,int b,boolean c,java.util.List<Object> d){}}'''
    result['androidx/appcompat/widget/AppCompatTextView.java'] = '''package androidx.appcompat.widget;
public class AppCompatTextView extends android.widget.TextView {
 public AppCompatTextView(android.content.Context context){super(context);}}'''
    result['com/tencent/mm/view/x2c/X2CTextView.java'] = '''package com.tencent.mm.view.x2c;
public class X2CTextView extends androidx.appcompat.widget.AppCompatTextView {
 public X2CTextView(android.content.Context context){super(context);}}'''
    result['com/tencent/neattextview/textview/view/NeatTextView.java'] = '''package com.tencent.neattextview.textview.view;
public class NeatTextView extends android.view.View {
 public NeatTextView(android.content.Context context){super(context);}
 public void b(CharSequence text){}public void c(CharSequence text,android.widget.TextView.BufferType type,Boolean flag){}
 public final void setHint(CharSequence text){}public boolean onTouchEvent(android.view.MotionEvent event){return false;}
}'''
    result['com/tencent/mm/ui/widget/MMNeat7extView.java'] = '''package com.tencent.mm.ui.widget;
public class MMNeat7extView extends com.tencent.neattextview.textview.view.NeatTextView {
 public MMNeat7extView(android.content.Context context){super(context);}
 public void b(CharSequence text){}public void c(CharSequence text,android.widget.TextView.BufferType type,Boolean flag){}
 public boolean onTouchEvent(android.view.MotionEvent event){return false;}
}'''
    content = (root / 'runtime/src/main/java/com/nice/mm/runtime/features/antirecall/RecallContent.java').read_text()
    for name in re.findall(r'^        "([\w.$]+)"', content, re.M):
        package, cls = name.rsplit('.', 1)
        alias = 'ix' if cls == 'if' else cls
        result[package.replace('.', '/') + '/' + alias + '.java'] = (
            'package ' + package + ';public class ' + alias +
            ' extends com.tencent.mm.ui.chatting.viewitems.h0 {public android.view.View b,c,q,e,f;}')
    return result
