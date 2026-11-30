"""Explicit 3180 platform bodies for the production home-bar owner regressions.

AndroidX pager bodies implement only the observed lifecycle calls required by the
owner tests. They are host doubles, not Android/ART validation.
"""


def extend(fixtures):
    result = {name: text for name, text in fixtures.items()
              if name.startswith(("android/", "androidx/")) or name == "com/tencent/wcdb/support/CancellationSignal.java"}

    def add(name, members):
        source = result[name]
        at = source.rfind("}")
        result[name] = source[:at] + members + source[at:]

    add("android/app/Application.java", "public void start(Activity activity){for(var callback:lifecycleSnapshot())callback.onActivityStarted(activity);}")
    result["android/graphics/Bitmap.java"] = result["android/graphics/Bitmap.java"].replace(
        "public void recycle(){recycled=true;}",
        'public void recycle(){fixtureRecycleCalls++;if(fixtureRefuseRecycle)throw new IllegalStateException("bitmap recycle fixture");recycled=true;}')
    add("android/graphics/Bitmap.java", """
 public enum Config {ARGB_8888}
 public volatile boolean fixtureRefuseRecycle;public volatile int fixtureRecycleCalls;public int fixtureAllocation;
 public int getAllocationByteCount(){return fixtureAllocation>0?fixtureAllocation:getByteCount();}
 public static Bitmap createBitmap(int width,int height,Config config){return new Bitmap(width,height,0);}
""")
    result["android/graphics/BitmapFactory.java"] = result["android/graphics/BitmapFactory.java"].replace(
        "public boolean inJustDecodeBounds;",
        "public boolean inJustDecodeBounds,inScaled=true;public String outMimeType;public Bitmap.Config inPreferredConfig;")
    # Descriptor decoding is a controlled platform double, not a PNG codec. Each plan
    # exposes only bounds, the returned bitmap, and an interruption-resistant decode gate.
    add("android/graphics/BitmapFactory.java", """
 public static final class DescriptorImage {
  public final int width,height;public final Bitmap bitmap;public String mime="image/png";
  public final java.util.concurrent.atomic.AtomicInteger boundsCalls=new java.util.concurrent.atomic.AtomicInteger(),decodeCalls=new java.util.concurrent.atomic.AtomicInteger();
  public final java.util.concurrent.CountDownLatch decodeEntered=new java.util.concurrent.CountDownLatch(1);
  public volatile java.util.concurrent.CountDownLatch decodeRelease;
  public DescriptorImage(int width,int height,Bitmap bitmap){this.width=width;this.height=height;this.bitmap=bitmap;}
 }
 public static Bitmap decodeFileDescriptor(java.io.FileDescriptor descriptor,Rect padding,Options options){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Descriptor decode on main");
  DescriptorImage image=android.os.ParcelFileDescriptor.fixtureImage(descriptor);
  options.outWidth=image.width;options.outHeight=image.height;options.outMimeType=image.mime;
  if(options.inJustDecodeBounds){image.boundsCalls.incrementAndGet();return null;}
  if(options.inScaled||options.inPreferredConfig!=Bitmap.Config.ARGB_8888)throw new AssertionError("Unscaled ARGB8888 decode required");
  image.decodeCalls.incrementAndGet();image.decodeEntered.countDown();
  var gate=image.decodeRelease;boolean interrupted=false;
  if(gate!=null){for(;;){try{gate.await();break;}catch(InterruptedException failure){interrupted=true;}}}
  if(interrupted)Thread.currentThread().interrupt();return image.bitmap;
 }
""")
    add("android/content/ContentResolver.java", """
 public static final java.util.Map<String,android.graphics.BitmapFactory.DescriptorImage> descriptorImages=new java.util.concurrent.ConcurrentHashMap<>();
 public android.os.ParcelFileDescriptor openFileDescriptor(android.net.Uri uri,String mode)throws java.io.FileNotFoundException{
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Descriptor open on main");
  if(!"r".equals(mode))throw new AssertionError("Read-only icon descriptor required");
  var image=descriptorImages.get(uri.toString());if(image==null)throw new java.io.FileNotFoundException("Unregistered icon fixture");
  return new android.os.ParcelFileDescriptor(image);
 }
""")
    result["android/os/ParcelFileDescriptor.java"] = """package android.os;
 public final class ParcelFileDescriptor implements java.io.Closeable,android.os.Parcelable {
  public static final int MODE_READ_ONLY=0x10000000;
  public int describeContents(){return 1;}public void writeToParcel(android.os.Parcel parcel,int flags){}
  public static final java.util.concurrent.atomic.AtomicInteger opened=new java.util.concurrent.atomic.AtomicInteger(),fixtureOpened=new java.util.concurrent.atomic.AtomicInteger(),fixtureClosed=new java.util.concurrent.atomic.AtomicInteger();
  private static final java.util.Map<java.io.FileDescriptor,android.graphics.BitmapFactory.DescriptorImage> images=java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());
  private final java.io.FileDescriptor descriptor;private java.io.RandomAccessFile file;private boolean complete;
  public ParcelFileDescriptor(android.graphics.BitmapFactory.DescriptorImage image){descriptor=new java.io.FileDescriptor();images.put(descriptor,image);opened.incrementAndGet();fixtureOpened.incrementAndGet();}
  private ParcelFileDescriptor(java.io.File path)throws java.io.IOException{file=new java.io.RandomAccessFile(path,"r");descriptor=file.getFD();opened.incrementAndGet();}
  public java.io.FileDescriptor getFileDescriptor(){if(complete)throw new AssertionError("Closed descriptor");return descriptor;}
  public static android.graphics.BitmapFactory.DescriptorImage fixtureImage(java.io.FileDescriptor descriptor){var image=images.get(descriptor);if(image==null)throw new AssertionError("Unknown or closed descriptor");return image;}
  public static ParcelFileDescriptor open(java.io.File path,int mode)throws java.io.IOException{if(mode!=MODE_READ_ONLY)throw new AssertionError("Read only");return new ParcelFileDescriptor(path);}
  public void close()throws java.io.IOException{if(!complete){if(file!=null)file.close();complete=true;if(images.remove(descriptor)!=null)fixtureClosed.incrementAndGet();opened.decrementAndGet();}}
 }
"""
    add("android/view/WindowInsets.java", "public int getSystemWindowInsetBottom(){return nav;}")
    result["android/util/DisplayMetrics.java"] = """package android.util;
public class DisplayMetrics {public float density=1,scaledDensity=1;public int widthPixels=1080,heightPixels=2400;}"""

    result["android/view/WindowMetrics.java"] = """package android.view;
public class WindowMetrics { public android.graphics.Rect bounds=new android.graphics.Rect(0,0,1080,2400);
 public android.graphics.Rect getBounds(){return bounds;} }"""
    result["android/view/Display.java"] = """package android.view;
public class Display { public int width=1440,height=3120,reads;
 public void getRealMetrics(android.util.DisplayMetrics out){reads++;out.widthPixels=width;out.heightPixels=height;} }"""
    result["android/view/WindowManager.java"] = """package android.view;
public interface WindowManager { WindowMetrics getCurrentWindowMetrics(); Display getDefaultDisplay(); }"""
    add("android/app/Activity.java", """
 public final android.view.WindowMetrics metrics=new android.view.WindowMetrics();
 public final android.view.Display display=new android.view.Display();
 public boolean multiWindow; public int windowReads;
 public boolean isInMultiWindowMode(){return multiWindow;}
 public android.view.WindowManager getWindowManager(){return new android.view.WindowManager(){
  public android.view.WindowMetrics getCurrentWindowMetrics(){windowReads++;return metrics;}
  public android.view.Display getDefaultDisplay(){return display;}
 };}
""")
    activity = result["android/app/Activity.java"]
    at = activity.rfind("}")
    result["android/app/Activity.java"] = activity[:at] + "public boolean windowFocus=true;public boolean hasWindowFocus(){return windowFocus;}" + activity[at:]
    view = result["android/view/View.java"]
    at = view.rfind("}")
    result["android/view/View.java"] = view[:at] + """
 public float getZ(){return getElevation()+getTranslationZ();}
 public void setZ(float value){setTranslationZ(value-getElevation());}
""" + view[at:]
    result["android/view/ViewGroup.java"] = result["android/view/ViewGroup.java"].replace(
        "children.add(index,value);", "children.add(index<0?children.size():index,value);")

    result["com/tencent/mm/ui/PagerTrace.java"] = r'''package com.tencent.mm.ui;
public final class PagerTrace {
 public static final java.util.List<String> events=new java.util.ArrayList<>();
 public static boolean failFragmentClearOnce,failSavedStateClearOnce,failAttachAfterInstallOnce;
 public static int detachCalls,attachCalls;
 public interface NativeCall {Object run(Object[] arguments)throws Throwable;}
 public interface Dispatcher {Object invoke(java.lang.reflect.Method target,Object receiver,Object[] arguments,NativeCall host)throws Throwable;}
 public static Dispatcher dispatcher;
 public static Object invoke(java.lang.reflect.Method target,Object receiver,Object[] arguments,NativeCall host){
  try{return dispatcher==null?host.run(arguments):dispatcher.invoke(target,receiver,arguments,host);}
  catch(Throwable failure){if(failure instanceof RuntimeException value)throw value;if(failure instanceof Error value)throw value;throw new IllegalStateException(failure);}
 }
 public static void reset(){events.clear();failFragmentClearOnce=false;failSavedStateClearOnce=false;failAttachAfterInstallOnce=false;detachCalls=0;attachCalls=0;}
 private PagerTrace(){}
}'''
    result["androidx/fragment/app/Fragment.java"] = r'''package androidx.fragment.app;
public class Fragment {public final int logicalIndex;private boolean added=true;public Fragment(int index){logicalIndex=index;}public boolean isAdded(){return added;}public void setAdded(boolean value){added=value;}@Override public boolean equals(Object value){return this==value;}@Override public String toString(){return "fragment:"+logicalIndex;}}'''
    result["androidx/fragment/app/Fragment$SavedState.java"] = r'''package androidx.fragment.app;
public final class Fragment$SavedState {public final int logicalIndex;public Fragment$SavedState(int index){logicalIndex=index;}}'''
    result["androidx/fragment/app/i2.java"] = r'''package androidx.fragment.app;
public final class i2 {public i2 j(Fragment fragment){com.tencent.mm.ui.PagerTrace.events.add("transaction-remove:"+fragment.logicalIndex);return this;}public void g(){com.tencent.mm.ui.PagerTrace.events.add("transaction-commit");}}'''
    result["androidx/fragment/app/FragmentManager.java"] = r'''package androidx.fragment.app;
public final class FragmentManager {public i2 beginTransaction(){com.tencent.mm.ui.PagerTrace.events.add("begin-transaction");return new i2();}public Fragment$SavedState saveFragmentInstanceState(Fragment fragment){return new Fragment$SavedState(fragment.logicalIndex);}}'''
    result["androidx/viewpager/widget/a.java"] = r'''package androidx.viewpager.widget;
public abstract class a {public abstract int getCount();}'''
    result["androidx/fragment/app/e2.java"] = r'''package androidx.fragment.app;
import android.view.ViewGroup;import java.util.ArrayList;
public abstract class e2 extends androidx.viewpager.widget.a {
 private i2 mCurTransaction;
 private Fragment mCurrentPrimaryItem;
 private boolean mExecutingFinishUpdate;
 private final FragmentManager mFragmentManager;
 private final ArrayList<Fragment> mFragments=new TrackedList<>("fragments");
 private final ArrayList<Fragment$SavedState> mSavedState=new TrackedList<>("saved-state");
 public e2(FragmentManager manager,int behavior){mFragmentManager=manager;}
 public abstract Fragment getItem(int position);
 public Object instantiateItem(ViewGroup container,int position){
   if(position<mFragments.size()&&mFragments.get(position)!=null)return mFragments.get(position);
  while(mFragments.size()<=position)mFragments.add(null);
  java.lang.reflect.Method target;try{target=getClass().getDeclaredMethod("getItem",Integer.TYPE);}catch(Exception failure){throw new IllegalStateException(failure);}Fragment fragment=(Fragment)com.tencent.mm.ui.PagerTrace.invoke(target,this,new Object[]{position},args->getItem((Integer)args[0]));mFragments.set(position,fragment);
  com.tencent.mm.ui.PagerTrace.events.add("instantiate:"+fragment.logicalIndex);return fragment;
 }
 public void destroyItem(ViewGroup container,int position,Object object){
  Fragment fragment=(Fragment)object;
  com.tencent.mm.ui.PagerTrace.events.add("destroyItem:"+fragment.logicalIndex);
  if(mCurTransaction==null)mCurTransaction=mFragmentManager.beginTransaction();
  while(mSavedState.size()<=position)mSavedState.add(null);
  mSavedState.set(position,fragment.isAdded()?mFragmentManager.saveFragmentInstanceState(fragment):null);
  while(mFragments.size()<=position)mFragments.add(null);
  mFragments.set(position,null);mCurTransaction.j(fragment);
  if(fragment.equals(mCurrentPrimaryItem))mCurrentPrimaryItem=null;
 }
 public void finishUpdate(ViewGroup container){
  if(mCurTransaction!=null&&!mExecutingFinishUpdate){
   mExecutingFinishUpdate=true;try{mCurTransaction.g();}finally{mExecutingFinishUpdate=false;}
   mCurTransaction=null;
  }
  com.tencent.mm.ui.PagerTrace.events.add("finishUpdate");
 }
 private static final class TrackedList<E> extends ArrayList<E> {
  private final String label;TrackedList(String name){label=name;}
  @Override public void clear(){
   if(label.equals("fragments")&&com.tencent.mm.ui.PagerTrace.failFragmentClearOnce){com.tencent.mm.ui.PagerTrace.failFragmentClearOnce=false;throw new IllegalStateException("fragment cache clear fixture");}
   if(label.equals("saved-state")&&com.tencent.mm.ui.PagerTrace.failSavedStateClearOnce){com.tencent.mm.ui.PagerTrace.failSavedStateClearOnce=false;throw new IllegalStateException("saved state clear fixture");}
   com.tencent.mm.ui.PagerTrace.events.add("clear:"+label);super.clear();
  }
 }
}'''
    result["androidx/viewpager/widget/ViewPager.java"] = r'''package androidx.viewpager.widget;
import android.content.Context;import android.view.ViewGroup;import java.util.ArrayList;
public class ViewPager extends ViewGroup {
 private a adapter;private int currentItem;private final ArrayList<Object> live=new ArrayList<>();
 public ViewPager(Context context){super(context);}
 public a getAdapter(){return adapter;}
 public void setAdapter(a next){
  if(next==adapter)return;
  if(next==null){com.tencent.mm.ui.PagerTrace.detachCalls++;com.tencent.mm.ui.PagerTrace.events.add("setAdapter:null:begin");
   if(adapter instanceof androidx.fragment.app.e2 old){for(int i=live.size()-1;i>=0;i--)old.destroyItem(this,i,live.get(i));old.finishUpdate(this);}
   live.clear();adapter=null;currentItem=0;com.tencent.mm.ui.PagerTrace.events.add("setAdapter:null:done");return;
  }
  adapter=next;live.clear();java.lang.reflect.Method countMethod;try{countMethod=next.getClass().getDeclaredMethod("getCount");}catch(Exception failure){throw new IllegalStateException(failure);}int count=((Number)com.tencent.mm.ui.PagerTrace.invoke(countMethod,next,new Object[0],args->next.getCount())).intValue();
  if(count<0||count>8)throw new IllegalStateException("fixture adapter count");
  if(next instanceof androidx.fragment.app.e2 state){for(int i=0;i<count;i++)live.add(state.instantiateItem(this,i));state.finishUpdate(this);}
  com.tencent.mm.ui.PagerTrace.attachCalls++;com.tencent.mm.ui.PagerTrace.events.add("setAdapter:restore:"+count);
  if(com.tencent.mm.ui.PagerTrace.failAttachAfterInstallOnce){com.tencent.mm.ui.PagerTrace.failAttachAfterInstallOnce=false;throw new IllegalStateException("attach completed then reported failure fixture");}
 }
 public int getCurrentItem(){return currentItem;}
 public void setCurrentItem(int value,boolean smooth){java.lang.reflect.Method target;try{target=androidx.viewpager.widget.ViewPager.class.getDeclaredMethod("setCurrentItem",Integer.TYPE,Boolean.TYPE);}catch(Exception failure){throw new IllegalStateException(failure);}com.tencent.mm.ui.PagerTrace.invoke(target,this,new Object[]{value,smooth},args->{setCurrentNative((Integer)args[0],(Boolean)args[1]);return null;});}
  private void setCurrentNative(int value,boolean smooth){if(adapter!=null&&(value<0||value>=adapter.getCount()))throw new IndexOutOfBoundsException("pager item "+value);currentItem=value;notifyPageSelected();}
  private void notifyPageSelected(){if(adapter instanceof com.tencent.mm.ui.MainTabUI$TabsAdapter tabs){try{java.lang.reflect.Method selected=tabs.getClass().getDeclaredMethod("onPageSelected",Integer.TYPE);com.tencent.mm.ui.PagerTrace.invoke(selected,tabs,new Object[]{currentItem},args->{tabs.onPageSelected((Integer)args[0]);return null;});}catch(Exception failure){throw new IllegalStateException(failure);}}}
  public java.util.List<Integer> liveLogicalPages(){java.util.ArrayList<Integer> result=new java.util.ArrayList<>();for(Object item:live)result.add(((androidx.fragment.app.Fragment)item).logicalIndex);return java.util.List.copyOf(result);}

 public void setCurrentItemNotify(int value,boolean smooth){setCurrentItem(value,smooth);}
}'''
    result["androidx/fragment/app/FragmentActivity.java"] = r'''package androidx.fragment.app;
public class FragmentActivity extends android.app.Activity {private final FragmentManager manager=new FragmentManager();public FragmentManager getSupportFragmentManager(){return manager;}}'''
    result["com/tencent/mm/ui/MMFragmentActivity.java"] = r'''package com.tencent.mm.ui;
public class MMFragmentActivity extends androidx.fragment.app.FragmentActivity {}'''
    result["com/tencent/mm/ui/mogic/WxViewPager.java"] = r'''package com.tencent.mm.ui.mogic;
public class WxViewPager extends androidx.viewpager.widget.ViewPager {public WxViewPager(android.content.Context c){super(c);}public void setCurrentItemNotify(int i,boolean smooth){super.setCurrentItemNotify(i,smooth);}}'''
    result["com/tencent/mm/ui/base/CustomViewPager.java"] = r'''package com.tencent.mm.ui.base;
public class CustomViewPager extends com.tencent.mm.ui.mogic.WxViewPager {public CustomViewPager(android.content.Context c){super(c);}public boolean dispatchTouchEvent(android.view.MotionEvent event){return false;}}'''
    result["com/tencent/mm/ui/TabIconView.java"] = r'''package com.tencent.mm.ui;
public class TabIconView extends android.view.View {public TabIconView(android.content.Context c){super(c);}}'''
    result["com/tencent/mm/ui/LauncherUIBottomTabView.java"] = r'''package com.tencent.mm.ui;
public class LauncherUIBottomTabView extends android.widget.LinearLayout {
 public static int failRemovalAt;private int removals;
 @Override public void removeView(android.view.View child){if(++removals==failRemovalAt){failRemovalAt=0;throw new IllegalStateException("partial native child removal fixture");}super.removeView(child);}
 private android.view.View.OnClickListener click;public int unread,contactUnread,finderUnread;public boolean finderDot;
 public LauncherUIBottomTabView(android.content.Context c){super(c);}
 public void k(int value){unread=value;}public void i(int value){contactUnread=value;}public void j(int value){finderUnread=value;}public void f(boolean value){finderDot=value;}
  public int getMainTabUnread(){return unread;}public int getContactTabUnread(){return contactUnread;}public int getFriendTabUnread(){return finderUnread;}public boolean getShowFriendPoint(){return finderDot;}
 public void click(android.view.View.OnClickListener value){click=value;}public android.view.View.OnClickListener click(){return click;}
}'''
    result["com/tencent/mm/ui/FrostedContentView.java"] = r'''package com.tencent.mm.ui;
public class FrostedContentView extends android.view.View {
 private boolean f;private int g,h,i,m;public int nativeCalls;public boolean failBeforeWrite,failAfterWrite;
 private static final java.lang.reflect.Method GET=target("getFrostedEnabled"),SET=target("setFrostedEnabled",Boolean.TYPE);
 private static java.lang.reflect.Method target(String name,Class<?>... types){try{return FrostedContentView.class.getDeclaredMethod(name,types);}catch(Exception failure){throw new IllegalStateException(failure);}}
 public FrostedContentView(android.content.Context c){super(c);}
 public void a(boolean enabled,int radius,float color){nativeCalls++;setFrostedEnabled(enabled);g=radius;h=Float.floatToIntBits(color);}
 public boolean getFrostedEnabled(){return (Boolean)PagerTrace.invoke(GET,this,new Object[0],args->f);}
 public void setFrostedEnabled(boolean v){PagerTrace.invoke(SET,this,new Object[]{v},args->{if(failBeforeWrite){failBeforeWrite=false;throw new IllegalStateException("frost before write");}f=(Boolean)args[0];if(failAfterWrite){failAfterWrite=false;throw new IllegalStateException("frost after write");}return null;});}
 public boolean rawEnabled(){return f;}
 public int getBlurRadius(){return g;}public void setBlurRadius(int v){g=v;}
 public int getFrostedColor(){return h;}public void setFrostedColor(int v){h=v;}
 public int getTopBlurAreaHeight(){return i;}public void setTopBlurAreaHeight(int v){i=v;}
 public int getBottomBlurAreaHeight(){return m;}public void setBottomBlurAreaHeight(int v){m=v;}
 public void nativeState(boolean enabled,int radius,int color,int top,int bottom){f=enabled;g=radius;h=color;i=top;m=bottom;}
}'''
    result["com/tencent/mm/plugin/taskbar/ui/l0.java"] = r'''package com.tencent.mm.plugin.taskbar.ui;
public class l0 {public final b0 d;public int starts,ends;public l0(b0 value){d=value;}public void onAnimationStart(android.animation.Animator value){starts++;}public void onAnimationEnd(android.animation.Animator value){ends++;}}'''
    result["com/tencent/mm/plugin/taskbar/ui/b0.java"] = r'''package com.tencent.mm.plugin.taskbar.ui;
 public class b0 {public final android.content.Context d;public boolean P;public int closes,opens;public b0(android.content.Context value){d=value;}
  public void m(boolean open,boolean drag,int reason,int source){if(!open){n(drag);return;}P=true;opens++;}
  public void n(boolean value){P=false;closes++;}
 }'''
    add("android/widget/AbsListView.java", "public int getFirstVisiblePosition(){return 0;}")
    result["com/tencent/mm/ui/conversation/ConversationListView.java"] = r'''package com.tencent.mm.ui.conversation;
public class ConversationListView extends android.widget.AbsListView {public int scrolls,states;public ConversationListView(android.content.Context c){super(c);}public void onScroll(android.widget.AbsListView view,int first,int visible,int total){scrolls++;}public void onScroll(android.view.View view,int first,int visible,int total){}public void onScrollStateChanged(android.widget.AbsListView view,int state){states++;}}'''
    result["androidx/recyclerview/widget/RecyclerView.java"] = r'''package androidx.recyclerview.widget;
public class RecyclerView extends android.view.ViewGroup {public int scrollState;public int getScrollState(){return scrollState;}public RecyclerView(android.content.Context c){super(c);}}'''
    result["po5/y.java"] = r'''package po5;
public class y {public int scrolls,states;public void onScrolled(androidx.recyclerview.widget.RecyclerView view,int dx,int dy){scrolls++;}public void onScrollStateChanged(androidx.recyclerview.widget.RecyclerView view,int state){states++;}}'''
    result["com/tencent/mm/ui/conversation/recycler/ConversationRecyclerView.java"] = r'''package com.tencent.mm.ui.conversation.recycler;
public class ConversationRecyclerView extends androidx.recyclerview.widget.RecyclerView {public int first;public ConversationRecyclerView(android.content.Context c){super(c);}public int getFirstVisiblePosition(){return first;}public void first(int value){first=value;}}'''
    result["com/tencent/mm/ui/HomeUI.java"] = r'''package com.tencent.mm.ui;
public class HomeUI {private final MainTabUI mainTab;public HomeUI(MainTabUI tab){mainTab=tab;}public MainTabUI getMainTabUI(){return mainTab;}}'''
    result["com/tencent/mm/ui/LauncherUI.java"] = r'''package com.tencent.mm.ui;
public class LauncherUI extends MMFragmentActivity {public static LauncherUI getInstance(){return null;}private final HomeUI home;public LauncherUI(){home=new HomeUI(new MainTabUI(this));}public HomeUI getHomeUI(){return home;}public int getCurrentTabIndex(){return home.getMainTabUI().i();}public void onCreate(android.os.Bundle state){}public void onPause(){}public void onResume(){}public void onDestroy(){}public void onWindowFocusChanged(boolean focused){}}'''
    result["com/tencent/mm/ui/MainTabUI.java"] = r'''package com.tencent.mm.ui;
import android.view.View;import android.view.ViewGroup;import android.widget.FrameLayout;import java.util.HashMap;
public class MainTabUI {
 public final MMFragmentActivity a;private com.tencent.mm.ui.base.CustomViewPager mViewPager;private MainTabUI$TabsAdapter mTabsAdapter;public final HashMap<Integer,Object> o=new HashMap<>();
 public int nativeChanges;
 public final java.util.List<View> nativePages=new java.util.ArrayList<>();
 public MainTabUI(MMFragmentActivity activity){a=activity;}
 public void d(){
  ViewGroup content=(ViewGroup)a.getWindow().getDecorView();mViewPager=new com.tencent.mm.ui.base.CustomViewPager(a);content.addView(mViewPager);
  for(View page:nativePages)mViewPager.addView(page);
  LauncherUIBottomTabView bottom=new LauncherUIBottomTabView(a);content.addView(bottom);
  for(int i=0;i<4;i++){android.widget.FrameLayout tab=new android.widget.FrameLayout(a);tab.setTag(i);tab.addView(new TabIconView(a));bottom.addView(tab);}
  bottom.click(v->nativeChanges++);mTabsAdapter=new MainTabUI$TabsAdapter(this,a,mViewPager);
 }
 public void a(int logical){nativeChanges++;mViewPager.setCurrentItem(logical,false);}public void a(int logical,boolean animated){}public void a(long logical){}
 public void b(int a,int b){}public void c(int value){}public int i(){return mViewPager==null?0:mViewPager.getCurrentItem();}
 public androidx.fragment.app.Fragment page(int logical){return (androidx.fragment.app.Fragment)o.computeIfAbsent(logical,k->new androidx.fragment.app.Fragment(logical));}
}'''
    result["com/tencent/mm/ui/MainTabUI$TabsAdapter.java"] = r'''package com.tencent.mm.ui;
public class MainTabUI$TabsAdapter extends androidx.fragment.app.e2 {
 private final com.tencent.mm.ui.MainTabUI this$0;private final com.tencent.mm.ui.mogic.WxViewPager mViewPager;
 public MainTabUI$TabsAdapter(com.tencent.mm.ui.MainTabUI owner,androidx.fragment.app.FragmentActivity activity,com.tencent.mm.ui.mogic.WxViewPager pager){super(activity.getSupportFragmentManager(),0);this$0=owner;mViewPager=pager;pager.setAdapter(this);}
 public int getCount(){return 4;}public androidx.fragment.app.Fragment getItem(int position){return this$0.page(position);}
 public void onPageScrolled(int position,float offset,int pixels){}public void onPageSelected(int position){}public void onPageSelected(long position){}
 public void onTabClick(int logical){java.lang.reflect.Method target;try{target=getClass().getDeclaredMethod("onTabClick",Integer.TYPE);}catch(Exception failure){throw new IllegalStateException(failure);}com.tencent.mm.ui.PagerTrace.invoke(target,this,new Object[]{logical},args->{this$0.a((Integer)args[0]);return null;});}
}'''

    # The host's renderer is an explicit app/UI boundary double. It tracks configuration,
    # lifecycle and a real production resource reservation, but does not render pixels.
    result["com/nice/mm/host/homebar/ComposeHomeBar.java"] = r'''package com.nice.mm.host.homebar;
import android.app.Activity;import android.view.View;import android.widget.FrameLayout;import com.nice.mm.runtime.host.homebar.HomeBarUi;import java.util.List;
public final class ComposeHomeBar {
 public static final java.util.List<Renderer> created=new java.util.ArrayList<>();
 public static boolean useAppGraphics,failMountOnce,failAttachAfterWriteOnce,failReserveOnce;public static Runnable reenterPositionOnce;
 public static Renderer create(Activity activity,View pager,List<HomeBarUi.Tab> tabs,HomeBarUi.Configuration config,HomeBarUi.State state,HomeBarUi.Callbacks callbacks)throws Exception{if(failReserveOnce){failReserveOnce=false;callbacks.reserve(136L*1024*1024);throw new AssertionError("Expected home-bar graphics reservation refusal");}Renderer renderer=new Renderer(activity,tabs,config,state,callbacks);if (useAppGraphics) {
   renderer.graphics=new RenderResources(callbacks);renderer.graphics.ensureGraphics(pager,activity,tabs.size());renderer.charge=renderer.graphics;
  } else renderer.charge=callbacks.reserve(256);created.add(renderer);return renderer;}
 public static void reset(){created.clear();useAppGraphics=false;failMountOnce=false;failAttachAfterWriteOnce=false;reenterPositionOnce=null;}
 public static final class Renderer implements HomeBarUi {
  public final Activity activity;public final List<Tab> tabs;public final Callbacks callbacks;public final FrameLayout view;public Configuration configuration;public State state;public int lifecycle,configureCalls,updateCalls,iconUpdates,closeCalls,mountedCalls,nativeChildrenAtFailedMount=-1,nativeVisibilityAtFailedMount=-1;public boolean closed,failCloseOnce,throwCloseOnce,compositionReady,deferCloseUntilSignal;public AutoCloseable charge;public RenderResources graphics;
  Renderer(Activity a,List<Tab> t,Configuration c,State s,Callbacks cb){activity=a;tabs=List.copyOf(t);configuration=c;state=s;callbacks=cb;view=new FrameLayout(a){
   @Override public void parent(android.view.ViewParent value){super.parent(value);if(value!=null&&failAttachAfterWriteOnce){failAttachAfterWriteOnce=false;throw new IllegalStateException("Compose attach after parent write fixture");}}
  };}
  public View view(){return view;}
  public void mounted(){mountedCalls++;if(view.getParent()==null)throw new AssertionError("Composition requires a parent");if(reenterPositionOnce!=null){Runnable callback=reenterPositionOnce;reenterPositionOnce=null;callback.run();}if(failMountOnce){failMountOnce=false;android.view.ViewGroup decor=(android.view.ViewGroup)activity.getWindow().getDecorView();for(int i=0;i<decor.getChildCount();i++){if(decor.getChildAt(i) instanceof com.tencent.mm.ui.LauncherUIBottomTabView bottom){nativeChildrenAtFailedMount=bottom.getChildCount();nativeVisibilityAtFailedMount=bottom.getVisibility();}}throw new IllegalStateException("Compose mount fixture");}compositionReady=true;}
  public void configure(Configuration value){configuration=value;configureCalls++;}public void update(State value){state=value;updateCalls++;}public void updateIcons(java.util.Map<String,HomeBarUi.IconBitmap> icons){iconUpdates++;HomeBarUi.releaseIcons(icons);}public void lifecycle(int value){lifecycle=value;}
  public void close()throws Exception{closeCalls++;if(closed)return;if(throwCloseOnce){throwCloseOnce=false;throw new IllegalStateException("retiring renderer cleanup fixture");}if(failCloseOnce){failCloseOnce=false;return;}if(deferCloseUntilSignal)return;if(charge!=null){charge.close();charge=null;}closed=true;}
  public void finishClose(){deferCloseUntilSignal=false;callbacks.cleanupReady();}
  public boolean cleanupComplete(){return closed;}
 }
 private ComposeHomeBar(){}
}'''
    # Exact retained 3180 signatures; bodies below are explicit adapter doubles.
    for owner in ("com.tencent.mm.ui.contact.e", "com.tencent.mm.ui.base.preference.g0"):
        package, name = owner.rsplit(".", 1)
        result[owner.replace(".", "/") + ".java"] = (
            "package " + package + "; public class " + name + " {"
            " public android.view.View getView(int index, android.view.View recycled, android.view.ViewGroup parent) {return recycled;}"
            " public android.view.View getView(long index, android.view.View recycled, android.view.ViewGroup parent) {return recycled;} }"
        )
    return result
