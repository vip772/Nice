"""Explicit Android/widget/notification and dual avatar ABI doubles; production installers stay real."""
from pathlib import Path
import ast
from bubble_image_fixtures import SOURCES

ROOT = Path(__file__).resolve().parents[1]

def production_inputs():
    source = ROOT / 'scripts/check_payment_installation_budget.py'
    prefix = []
    for node in ast.parse(source.read_text()).body:
        if isinstance(node, ast.With):
            break
        prefix.append(node)
    namespace = {'__file__': str(source)}
    exec(compile(ast.Module(body=prefix, type_ignores=[]), str(source), 'exec'), namespace)
    return namespace

def build(base):
    out = dict(base)
    platform = ROOT / 'scripts/fixtures/message-platform'
    for path in platform.rglob('*.java'):
        out[path.relative_to(platform).as_posix()] = path.read_text()
    out['android/content/Context.java'] = out['android/content/Context.java'].replace('public class Context {', '''public class Context {
      public static android.content.Intent launched;public void startActivity(android.content.Intent value){launched=value;}
      public android.content.res.Resources getResources(){return new android.content.res.Resources();}
    ''')
    out.update(SOURCES)
    out['android/view/ViewParent.java'] = 'package android.view;public interface ViewParent {ViewParent getParent();}'
    out['android/os/Looper.java'] = '''package android.os;public final class Looper {
      private static final Looper MAIN=new Looper();private static final ThreadLocal<Boolean> main=ThreadLocal.withInitial(()->false);
      public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return main.get()?MAIN:null;}
      public static void onMain(Runnable r){boolean old=main.get();main.set(true);try{r.run();}finally{main.set(old);}}}'''
    out['android/os/Handler.java'] = '''package android.os;public final class Handler {
      private static final java.util.Queue<Runnable> queue=new java.util.concurrent.ConcurrentLinkedQueue<>();public static boolean rejecting;
      public Handler(){}public Handler(Looper l){}public boolean post(Runnable r){return postDelayed(r,0);}
      public boolean postDelayed(Runnable r,long delay){if(rejecting)return false;queue.add(r);return true;}
      public void removeCallbacks(Runnable r){queue.removeIf(v->v==r);}public void removeCallbacksAndMessages(Object token){queue.clear();}
      public static int pending(){return queue.size();}public static void drain(){int n=0;Runnable r;while((r=queue.poll())!=null){if(++n>10000)throw new AssertionError("unbounded UI scheduling");Looper.onMain(r);}}}'''
    out['android/app/Application.java'] = '''package android.app;public class Application extends android.content.Context {
      public static String getProcessName(){return "com.tencent.mm";}public final java.util.Set<ActivityLifecycleCallbacks> lifecycles=new java.util.HashSet<>();
      public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks value){lifecycles.add(value);}public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks value){lifecycles.remove(value);}
      public interface ActivityLifecycleCallbacks {void onActivityCreated(Activity a,android.os.Bundle b);void onActivityStarted(Activity a);void onActivityResumed(Activity a);void onActivityPaused(Activity a);void onActivityStopped(Activity a);void onActivitySaveInstanceState(Activity a,android.os.Bundle b);void onActivityDestroyed(Activity a);}}
    '''
    out['android/app/Activity.java'] = '''package android.app;public class Activity extends android.content.Context {
      public boolean finishing,destroyed;public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}}
    '''
    out['android/graphics/Bitmap.java'] = '''package android.graphics;public final class Bitmap implements android.os.Parcelable {
      public enum Config{ARGB_8888}private final int width,height;private boolean recycled;public int fixtureAllocation;public static final java.util.List<Bitmap> created=new java.util.concurrent.CopyOnWriteArrayList<>();
      public Bitmap(int w,int h,int color){width=w;height=h;created.add(this);}public int getWidth(){return width;}public int getHeight(){return height;}
      public int getAllocationByteCount(){return fixtureAllocation>0?fixtureAllocation:width*height*4;}public boolean isRecycled(){return recycled;}public void recycle(){recycled=true;}
      public static Bitmap createBitmap(int w,int h,Config c){return new Bitmap(w,h,0);}public static Bitmap createBitmap(Bitmap b){return b;}public Bitmap copy(Config config,boolean mutable){return new Bitmap(width,height,0);}
      public static Bitmap createBitmap(Bitmap b,int x,int y,int w,int h){return new Bitmap(w,h,0);}public static Bitmap createScaledBitmap(Bitmap b,int w,int h,boolean filter){return new Bitmap(w,h,0);}
      public int getDensity(){return 160;}public void setDensity(int n){}public void writeToParcel(android.os.Parcel p,int f){}public int describeContents(){return 0;}}
    '''
    out['android/graphics/BitmapFactory.java'] = '''package android.graphics;public final class BitmapFactory {
      public static volatile int size=4,calls;public static volatile boolean oversize;public static volatile java.util.concurrent.CountDownLatch entered,release;
      public static final class Options{public boolean inJustDecodeBounds;public int outWidth,outHeight;public Bitmap.Config inPreferredConfig;}
      public static Bitmap decodeStream(java.io.InputStream in,Rect p,Options o){
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("avatar decode on UI");calls++;
        java.util.concurrent.CountDownLatch e=entered,r=release;if(e!=null){e.countDown();boolean interrupted=false;while(true)try{if(!r.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("decode fixture gate timeout");break;}catch(InterruptedException t){interrupted=true;}if(interrupted)Thread.currentThread().interrupt();}
        Bitmap b=new Bitmap(size,size,0);if(oversize)b.fixtureAllocation=4194305;return b;}}
    '''
    out['android/graphics/Paint.java'] = '''package android.graphics;public class Paint{public static final int ANTI_ALIAS_FLAG=1,FILTER_BITMAP_FLAG=2;private int alpha=255;private Shader shader;
      public Paint(){}public Paint(int n){}public Shader setShader(Shader s){shader=s;return s;}public Shader getShader(){return shader;}public int getAlpha(){return alpha;}
      public ColorFilter getColorFilter(){return null;}public void setAlpha(int n){alpha=n;}}
    '''
    out['android/graphics/Shader.java']='package android.graphics;public class Shader{public enum TileMode{CLAMP}}'
    out['android/graphics/BitmapShader.java']='package android.graphics;public class BitmapShader extends Shader{public final Bitmap source;public BitmapShader(Bitmap b,TileMode x,TileMode y){source=b;}}'
    out['android/graphics/Canvas.java'] = '''package android.graphics;public class Canvas{public static volatile boolean fail;public static volatile java.util.concurrent.CountDownLatch entered,release;public static final java.util.List<Float> radii=new java.util.concurrent.CopyOnWriteArrayList<>();public int bitmapDraws,patchDraws,lastAlpha;public ColorFilter lastFilter;public Bitmap lastBitmap;
      public Canvas(){}public Canvas(Bitmap b){}public void drawRoundRect(float a,float b,float c,float d,float x,float y,Paint p){java.util.concurrent.CountDownLatch e=entered,r=release;if(e!=null){e.countDown();boolean interrupted=false;while(true)try{if(!r.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("round fixture gate timeout");break;}catch(InterruptedException t){interrupted=true;}if(interrupted)Thread.currentThread().interrupt();}radii.add(x);}
      public void drawBitmap(Bitmap b,Rect s,Rect bounds,Paint p){if(fail)throw new IllegalStateException("fixture draw refusal");if(b.isRecycled())throw new AssertionError("recycled output");bitmapDraws++;lastBitmap=b;lastAlpha=p.getAlpha();lastFilter=p.getColorFilter();}}'''
    out['android/graphics/drawable/Drawable.java']='''package android.graphics.drawable;public class Drawable{private final android.graphics.Rect bounds=new android.graphics.Rect(0,0,48,48);public int invalidations;public void draw(android.graphics.Canvas c){}public android.graphics.Rect getBounds(){return bounds;}public void invalidateSelf(){invalidations++;}public boolean getPadding(android.graphics.Rect r){return false;}public int getAlpha(){return 255;}public boolean setState(int[] s){return false;}}'''
    out['android/graphics/drawable/BitmapDrawable.java']='''package android.graphics.drawable;public class BitmapDrawable extends Drawable{public final android.graphics.Bitmap bitmap;public BitmapDrawable(){bitmap=null;}public BitmapDrawable(android.graphics.Bitmap b){bitmap=b;}public android.graphics.Bitmap getBitmap(){return bitmap;}}'''
    out['android/widget/ImageView.java']='''package android.widget;public class ImageView extends android.view.View{
      private android.graphics.drawable.Drawable image;public boolean failRestore,failAfterWrite;public android.graphics.drawable.Drawable nativeImage;public static java.util.function.BiConsumer<ImageView,android.graphics.drawable.Drawable> setterObserver;
      public ImageView(android.content.Context c){super(c);}public android.graphics.drawable.Drawable getDrawable(){return image;}
      public void setImageDrawable(android.graphics.drawable.Drawable d){if(failRestore&&d==nativeImage)throw new IllegalStateException("fixture image restore refusal");image=d;if(setterObserver!=null)setterObserver.accept(this,d);}
      public void setImageBitmap(android.graphics.Bitmap b){image=new android.graphics.drawable.BitmapDrawable(b);if(setterObserver!=null)setterObserver.accept(this,image);if(failAfterWrite){failAfterWrite=false;throw new IllegalStateException("fixture image post-write failure");}}}'''
    out['android/content/ContentResolver.java']='''package android.content;public class ContentResolver{
      public static int opens;public java.io.InputStream openInputStream(android.net.Uri u)throws java.io.IOException{
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("avatar attachment I/O on UI");opens++;return new java.io.ByteArrayInputStream(new byte[]{1,2,3});}
      public android.os.Bundle call(android.net.Uri u,String m,String a,android.os.Bundle b){return new android.os.Bundle();}}'''
    out['android/net/Uri.java']='''package android.net;public class Uri{private final String value;private Uri(String v){value=v;}public static Uri parse(String v){return new Uri(v);}public static String encode(String v){return v.replace("@","%40");}public String getLastPathSegment(){return value.substring(value.lastIndexOf('/')+1);}public String toString(){return value;}public Builder buildUpon(){return new Builder(value);}public static class Builder{private String v;public Builder(String s){v=s;}public Builder path(String s){int i=v.indexOf('/',v.indexOf("://")+3);v=(i<0?v:v.substring(0,i))+s;return this;}public Builder appendPath(String s){v+="/"+s;return this;}public Uri build(){return parse(v);}}}'''
    # Android Notification and Intent remain ABI doubles; no OS notification is sent.
    out['android/content/Intent.java']='''package android.content;public class Intent implements android.os.Parcelable {
      public static final String EXTRA_SHORTCUT_ICON="android.intent.extra.shortcut.ICON";public static final int FLAG_ACTIVITY_NEW_TASK=268435456,FLAG_ACTIVITY_CLEAR_TOP=67108864;
      private final java.util.Map<String,Object> extras=new java.util.HashMap<>();public Intent(){}public Intent(String s){}public Intent setComponent(ComponentName n){return this;}public Intent setClassName(String a,String b){return this;}public Intent addFlags(int f){return this;}
      public Intent putExtra(String k,android.os.Parcelable v){extras.put(k,v);return this;}public Intent putExtra(String k,String v){extras.put(k,v);return this;}public Intent putExtra(String k,int v){extras.put(k,v);return this;}public Intent putExtra(String k,boolean v){extras.put(k,v);return this;}
      public android.os.Parcelable getParcelableExtra(String k){return (android.os.Parcelable)extras.get(k);}public String getStringExtra(String k){return (String)extras.get(k);}public boolean hasExtra(String k){return extras.containsKey(k);}public void writeToParcel(android.os.Parcel p,int f){}public int describeContents(){return 0;}}'''
    out['android/graphics/drawable/Icon.java']='''package android.graphics.drawable;public class Icon implements android.os.Parcelable {public android.graphics.Bitmap bitmap;public static Icon createWithBitmap(android.graphics.Bitmap b){Icon i=new Icon();i.bitmap=b;return i;}public void writeToParcel(android.os.Parcel p,int f){}public int describeContents(){return 0;}}'''
    out['android/app/Notification.java']='''package android.app;public class Notification implements Cloneable,android.os.Parcelable {
      public static final String EXTRA_LARGE_ICON="android.largeIcon";public android.graphics.Bitmap largeIcon;public android.graphics.drawable.Icon mLargeIcon;public android.os.Bundle extras=new android.os.Bundle();public String fixtureContent="native";
      public Notification clone(){Notification n=new Notification();n.largeIcon=largeIcon;n.mLargeIcon=mLargeIcon;n.extras=new android.os.Bundle(extras);n.fixtureContent=fixtureContent;return n;}public void writeToParcel(android.os.Parcel p,int f){}public int describeContents(){return 0;}}'''
    out['android/app/NotificationManager.java']='''package android.app;public class NotificationManager {public static final java.util.List<Notification> delivered=new java.util.concurrent.CopyOnWriteArrayList<>();public void notify(int id,Notification n){delivered.add(n);}public void notify(String tag,int id,Notification n){delivered.add(n);}}'''
    out['com/tencent/mm/pluginsdk/ui/u.java']='''package com.tencent.mm.pluginsdk.ui;public class u{public static float restoredRadius;public static String restoredId;public static boolean restoredForce;public static void b(android.widget.ImageView v,String id,float r,boolean force){restoredRadius=r;restoredId=id;restoredForce=force;v.setImageDrawable(v.nativeImage);}}'''
    out['com/tencent/mm/sdk/coroutines/LifecycleScope.java']='package com.tencent.mm.sdk.coroutines;public class LifecycleScope{}'
    out['kotlin/jvm/internal/i.java']='package kotlin.jvm.internal;public final class i{}'
    out['ds1/e.java']='''package ds1;public class e extends android.graphics.drawable.Drawable{
      public e(com.tencent.mm.sdk.coroutines.LifecycleScope s,String id,float r,boolean b,String value,int mask,kotlin.jvm.internal.i i){}
      public static void c(e d,com.tencent.mm.sdk.coroutines.LifecycleScope s,String id,float r,boolean b,String value,int mask,Object marker){}
      public void draw(android.graphics.Canvas c){}}'''
    out['su1/c.java']='''package su1;public class c{public static android.content.Intent f(android.content.Context c,String id,boolean b,String value){return null;}}'''
    out['tm/a.java']='package tm;public class a{public String o;}'
    out['com/tencent/mm/booter/notification/NotificationItem.java']='''package com.tencent.mm.booter.notification;public class NotificationItem{public String h;public android.app.Notification f;public void a(android.content.Context c){}}'''
    out['com/tencent/mm/booter/notification/e0.java']='''package com.tencent.mm.booter.notification;public class e0{public android.app.Notification b(tm.a p){return null;}}'''
    out['com/tencent/mm/ui/conversation/s3.java']='''package com.tencent.mm.ui.conversation;public class s3{public String g;public android.app.Activity f;public void onDismiss(){}public void onCreateContextMenu(android.view.ContextMenu m,android.view.View v,android.view.ContextMenu.ContextMenuInfo i){}}'''
    out['com/tencent/mm/ui/conversation/q3.java']='''package com.tencent.mm.ui.conversation;public class q3{public s3 d;public void onMMMenuItemSelected(android.view.MenuItem m,int index){}}'''
    # Expose both shapes together. A wrong-profile lookup can succeed, but its hooks must not fire.
    out['kotlin/jvm/internal/j.java']='package kotlin.jvm.internal;public final class j{}'
    out['at1/e.java']=out['ds1/e.java'].replace('package ds1;', 'package at1;').replace('kotlin.jvm.internal.i ', 'kotlin.jvm.internal.j ')
    out['xv1/c.java']=out['su1/c.java'].replace('package su1;', 'package xv1;')
    out['wm/a.java']='package wm;public class a{public String o;}'
    builder='com/tencent/mm/booter/notification/e0.java'
    out[builder]=out[builder].replace('class e0{', 'class e0{public android.app.Notification b(wm.a p){return null;}')
    conversation='com/tencent/mm/ui/conversation/'
    out[conversation+'x3.java']=out[conversation+'s3.java'].replace('class s3', 'class x3')
    out[conversation+'v3.java']=out[conversation+'q3.java'].replace('class q3', 'class v3').replace('s3 d;', 'x3 d;')
    out['com/nice/mm/runtime/host/HostDirectory.java']='''package com.nice.mm.runtime.host;public final class HostDirectory implements AutoCloseable{
      public static volatile java.util.List<String> rows=java.util.List.of("friend","room@chatroom");
      public static volatile boolean nullCursor;public static volatile int fullQueries,targetQueries,closedCursors;
      public static volatile java.util.concurrent.CountDownLatch queryEntered,queryRelease;
      private static void queryGate(){
        var entered=queryEntered; var release=queryRelease;
        if(entered==null)return;
        queryEntered=null;entered.countDown();boolean interrupted=false;
        try{while(true)try{
          if(!release.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("menu query fixture timeout");
          return;
        }catch(InterruptedException cancellation){interrupted=true;}}
        finally{if(interrupted)Thread.currentThread().interrupt();}
      }
      public static final class Db{public android.database.Cursor B(String sql,String[] args)throws Exception{if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("menu query on UI");if(args.length==0)fullQueries++;else targetQueries++;queryGate();if(nullCursor)return null;java.util.List<String> data=args.length==0?rows:rows.stream().filter(id->args[0].equals(id)).limit(1).toList();int[] position={-1};return (android.database.Cursor)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{android.database.Cursor.class},(p,m,a)->switch(m.getName()){case "moveToNext"->++position[0]<data.size();case "moveToFirst"->{position[0]=0;yield !data.isEmpty();}case "getString"->data.get(position[0]);case "close"->{closedCursors++;yield null;}case "getCount"->data.size();default->throw new AssertionError(m);});}}
      public static volatile Db db=new Db();public Object databaseIdentity(){if(db==null)throw new com.nice.mm.core.host.HostNotReadyException();return db;}public String account(){return "fixture-account";}public Object writeDatabaseIdentity(){return db;}public void close(){}public String avatarUrl(String id){return "";}public String displayName(String id){return id;}}
    '''
    # Preserve the SDK's BaseBundle ancestry rather than executing android.jar stubs.
    out['android/os/BaseBundle.java'] = '''package android.os;public class BaseBundle {
      private final java.util.Map<String,Object> values=new java.util.HashMap<>();
      public void putString(String k,String v){values.put(k,v);}public String getString(String k){return (String)values.get(k);}public String getString(String k,String d){return values.containsKey(k)?getString(k):d;}
      public void putInt(String k,int v){values.put(k,v);}public int getInt(String k){return values.containsKey(k)?(Integer)values.get(k):0;}
      public void putLong(String k,long v){values.put(k,v);}public long getLong(String k){return values.containsKey(k)?(Long)values.get(k):0L;}
      public void putBoolean(String k,boolean v){values.put(k,v);}public boolean getBoolean(String k){return getBoolean(k,false);}public boolean getBoolean(String k,boolean fallback){Object value=values.get(k);return value instanceof Boolean?(Boolean)value:fallback;}
      public Object get(String k){return values.get(k);}public boolean containsKey(String k){return values.containsKey(k);}public void clear(){values.clear();}}
    '''
    # Bundle copy must copy keys, matching Notification.clone's extras ownership boundary.
    bundle=out['android/os/Bundle.java']
    if 'Bundle(Bundle' not in bundle:
        bundle=bundle.replace('public class Bundle', 'public class Bundle',1)
        opening=bundle.index('{',bundle.index('class Bundle'))+1
        bundle=bundle[:opening]+'''public Bundle(){}public Bundle(Bundle other){for(Class<?> c=Bundle.class;c!=null;c=c.getSuperclass())for(java.lang.reflect.Field f:c.getDeclaredFields())if(java.util.Map.class.isAssignableFrom(f.getType()))try{f.setAccessible(true);((java.util.Map)f.get(this)).putAll((java.util.Map)f.get(other));}catch(Exception e){throw new AssertionError(e);}}'''+ bundle[opening:]
    out['android/os/Bundle.java']=bundle
    return out
