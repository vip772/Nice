"""Explicit in-memory Android/host doubles; no ART, pixel rendering or device claims."""
SOURCES = {
"fixture/Hooks.java": r'''package fixture;
import com.nice.mm.core.feature.*;
import java.lang.reflect.*;
import java.util.*;
public final class Hooks {
 public interface Body { Object run(Object[] args) throws Throwable; }
 public static final Map<Executable,FeatureInterceptor> installed = new LinkedHashMap<>();
 public static final Map<Executable,Integer> calls = new HashMap<>();
 public static Object call(Class<?> owner,String name,Class<?> parameter,Object receiver,Object input,Body nativeCall) {
  try { Method method=owner.getDeclaredMethod(name,parameter); return invoke(installed.get(method),method,receiver,new Object[]{input},nativeCall); }
  catch (Throwable failure) { return fail(failure); }
 }
 public static Object call0(Class<?> owner,String name,Object receiver,Body nativeCall) {
   try { Method method=owner.getDeclaredMethod(name); return invoke(installed.get(method),method,receiver,new Object[0],nativeCall); }
   catch (Throwable failure) { return fail(failure); }
  }
  public static Object invoke(FeatureInterceptor callback,Executable method,Object receiver,Object[] args,Body body) throws Throwable {
  FeatureInvocation call=new FeatureInvocation(){
   public Object receiver(){return receiver;} public Object argument(int i){return args[i];}
   public int argumentCount(){return args.length;} public void argument(int i,Object v){args[i]=v;}
   public Object proceed() throws Throwable { calls.merge(method,1,Integer::sum);return body.run(args); }
   public Object proceedWith(Object r,Object[] a) throws Throwable { calls.merge(method,1,Integer::sum);return body.run(a); }
  };
  return callback==null?call.proceed():callback.invoke(call);
 }
 public static Object fail(Throwable failure){if(failure instanceof RuntimeException e)throw e;if(failure instanceof Error e)throw e;throw new RuntimeException(failure);}
}''',
"android/R.java":"package android; public final class R {public static final class id {public static final int content=16908290,list=16908298,mask=16908334;}public static final class attr {public static final int state_pressed=16842919,state_focused=16842908,state_selected=16842913;}}",
"android/util/DisplayMetrics.java":"package android.util; public class DisplayMetrics {public float density=1;}",
"android/os/Bundle.java":"package android.os; public class Bundle {}",
"android/os/IBinder.java":"package android.os; public interface IBinder {}",
"android/os/Process.java":"package android.os; public final class Process {public static int myPid(){return 1234;}}",
"android/os/Binder.java":"package android.os; public class Binder implements IBinder {}",
"android/os/Build.java":"package android.os; public final class Build {public static final class VERSION {public static int SDK_INT=31;}}",
"android/os/Looper.java":'''package android.os; public final class Looper {
 private static final Looper MAIN=new Looper(); private static final Thread OWNER=Thread.currentThread();
 public static Looper getMainLooper(){return MAIN;} public static Looper myLooper(){return Thread.currentThread()==OWNER?MAIN:null;}
}''',
"android/os/Handler.java":'''package android.os; import java.util.*; public class Handler {
 private record Item(Handler owner,Runnable run){} private static final ArrayDeque<Item> QUEUE=new ArrayDeque<>();
 public Handler(Looper l){} public boolean post(Runnable r){synchronized(QUEUE){QUEUE.add(new Item(this,r));}return true;}
 public boolean postDelayed(Runnable r,long delay){return post(r);} public void removeCallbacksAndMessages(Object x){synchronized(QUEUE){QUEUE.removeIf(i->i.owner==this);}}
 public void removeCallbacks(Runnable r){synchronized(QUEUE){QUEUE.removeIf(i->i.owner==this&&i.run==r);}}
 public static int pending(){synchronized(QUEUE){return QUEUE.size();}}
 public static boolean step(){Item i;synchronized(QUEUE){i=QUEUE.poll();}if(i==null)return false;i.run.run();return true;}
 public static void drain(){int n=0;while(step())if(++n>10000)throw new AssertionError("unbounded Handler work");}
}''',
"android/content/ComponentCallbacks.java":"package android.content; import android.content.res.Configuration; public interface ComponentCallbacks {void onConfigurationChanged(Configuration c);void onLowMemory();}",
"android/content/Intent.java":'''package android.content; import java.util.HashMap; public class Intent {
  private final HashMap<String,int[]> extras = new HashMap<>();
  public Intent putExtra(String name,int[] value){extras.put(name,value);return this;}
  public int[] getIntArrayExtra(String name){return extras.get(name);}
 }''',
"android/content/res/Configuration.java":"package android.content.res; public class Configuration {public static final int UI_MODE_NIGHT_MASK=48,UI_MODE_NIGHT_YES=32,UI_MODE_NIGHT_NO=16;public int uiMode=16;}",
"android/content/res/ColorStateList.java":'''package android.content.res; public class ColorStateList {
 private final int[][] mStateSpecs;private final int[] mColors;private int[][] mThemeAttrs;private int mChangingConfigurations;
 public static int fixtureAllocations;
 public ColorStateList(int[][] specs,int[] colors){fixtureAllocations++;mStateSpecs=specs;mColors=colors;}public static ColorStateList valueOf(int c){return new ColorStateList(new int[][]{new int[0]},new int[]{c});}
 public boolean isStateful(){return mStateSpecs.length>0&&mStateSpecs[0].length>0;}
  public int getDefaultColor(){for(int i=0;i<mStateSpecs.length;i++)if(mStateSpecs[i].length==0)return mColors[i];return mColors[0];}
  public int getColorForState(int[] states,int fallback){for(int i=0;i<mColors.length;i++)if(matches(mStateSpecs[i],states))return mColors[i];return fallback;}
  public static boolean matches(int[] spec,int[] states){for(int term:spec){boolean found=false;for(int state:states)if(state==Math.abs(term))found=true;if(found!=(term>0))return false;}return true;}
  public int getChangingConfigurations(){return mChangingConfigurations;} public int[] colors(){return mColors.clone();} public int[][] specs(){return mStateSpecs;}
}''',
"android/content/res/Resources.java":'''package android.content.res; import java.util.*;import android.graphics.drawable.*;public class Resources {
  public static class Theme {
    private final java.util.ArrayList<Integer> styles = new java.util.ArrayList<>();
    public void applyStyle(int id,boolean force){styles.add(id);styles.add(force?1:0);}
    @Override public int hashCode(){return styles.hashCode();}
    @Override public boolean equals(Object other){return other instanceof Theme theme && styles.equals(theme.styles);}
  }
  public static class NotFoundException extends RuntimeException {public NotFoundException(String message){super(message);}}
 private final Configuration config=new Configuration();private final Map<String,Integer> ids=new HashMap<>();private final Map<Integer,Integer> colors=new HashMap<>();private final Map<Integer,Drawable.ConstantState> drawables=new HashMap<>();
  public int drawableLoads;public Resources(){var incoming=new NinePatchDrawable("verified-3180-incoming");var outgoing=new NinePatchDrawable("verified-3180-outgoing");var from=new StateListDrawable();from.addState(new int[0],incoming);var to=new StateListDrawable();to.addState(new int[0],outgoing);drawable(0x7f0804b5,from);drawable(0x7f08053c,to);drawable(0x7f080460,incoming);drawable(0x7f080495,outgoing);drawable(0x7f080f80,new NinePatchDrawable("verified-3180-preference-first"));drawable(0x7f080f81,new NinePatchDrawable("verified-3180-preference-middle"));
    drawable(0x7f080461,new NinePatchDrawable("verified-3180-incoming-progress"));
    drawable(0x7f080497,new NinePatchDrawable("verified-3180-outgoing-progress"));
    drawable(0x7f08118a,new NinePatchDrawable("verified-3180-me-light"));
    drawable(0x7f08118b,new NinePatchDrawable("verified-3180-me-dark"));}
   private final android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();
   public android.util.DisplayMetrics getDisplayMetrics(){return metrics;}
  public void drawable(int id,Drawable value){drawables.put(id,value.getConstantState());}public Drawable getDrawable(int id,Object theme){drawableLoads++;var state=drawables.get(id);if(state==null)throw new NotFoundException("unregistered fixture drawable");return state.newDrawable(this);}public Drawable getDrawable(int id){return getDrawable(id,null);}
 public Configuration getConfiguration(){return config;}public int getIdentifier(String n,String t,String p){return ids.getOrDefault(n,0);}
 public int getColor(int id,Object theme){if(!colors.containsKey(id))throw new IllegalArgumentException("missing color");return colors.get(id);}
 public void color(String name,int value){int id=ids.computeIfAbsent(name,n->ids.size()+1);colors.put(id,value);}
}''',
"android/util/Log.java":"package android.util; public final class Log {public static final java.util.List<String> lines=new java.util.ArrayList<>(); public static int i(String tag,String text){lines.add(tag+\" \"+text);return 0;}}",
"android/content/Context.java":'''package android.content; import android.content.res.Resources; public class Context {
 protected Resources resources=new Resources();public Resources getResources(){return resources;}public Resources.Theme getTheme(){return null;}public ClassLoader getClassLoader(){return getClass().getClassLoader();}public Context getApplicationContext(){return this;}
}''',
"android/content/ContextWrapper.java":'''package android.content; public class ContextWrapper extends Context {
 private final Context base;public ContextWrapper(Context b){base=b;} public Context getBaseContext(){return base;}@Override public android.content.res.Resources getResources(){return base.getResources();}@Override public Context getApplicationContext(){return base.getApplicationContext();}
}''',
"android/app/Application.java":'''package android.app; import android.content.*;import android.os.Bundle;import java.util.*; public class Application extends Context {
 public interface ActivityLifecycleCallbacks {void onActivityCreated(Activity a,Bundle b);void onActivityStarted(Activity a);void onActivityResumed(Activity a);void onActivityPaused(Activity a);void onActivityStopped(Activity a);void onActivitySaveInstanceState(Activity a,Bundle b);void onActivityDestroyed(Activity a);}
 public java.io.File fixtureFilesDir; public java.io.File getFilesDir(){return fixtureFilesDir!=null?fixtureFilesDir:new java.io.File(System.getProperty("java.io.tmpdir"), "nice-monet-inactive-fixture");}
 public final List<ActivityLifecycleCallbacks> lifecycles=new ArrayList<>();public final List<ComponentCallbacks> components=new ArrayList<>();
 public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks x){lifecycles.add(x);}public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks x){lifecycles.remove(x);}
 public void registerComponentCallbacks(ComponentCallbacks x){components.add(x);}public void unregisterComponentCallbacks(ComponentCallbacks x){components.remove(x);}
 public int resumeCount;public Runnable beforeDetach;
 public void resume(Activity a){resumeCount++;for(var x:List.copyOf(lifecycles))x.onActivityResumed(a);}public void configure(){for(var x:List.copyOf(components))x.onConfigurationChanged(getResources().getConfiguration());}
 public void start(Activity a){for(var x:List.copyOf(lifecycles))x.onActivityStarted(a);}
 public void activityConfiguration(Activity a){a.onConfigurationChanged(new android.content.res.Configuration());}
 public void activityMultiWindow(Activity a,boolean enabled){a.onMultiWindowModeChanged(enabled);}
 public void stop(Activity a){for(var x:List.copyOf(lifecycles))x.onActivityStopped(a);}
 public void destroy(Activity a){a.destroyed=true;for(var x:List.copyOf(lifecycles))x.onActivityDestroyed(a);if(beforeDetach!=null)beforeDetach.run();a.getWindow().detachDecor();}
}''',
"android/app/Activity.java":'''package android.app; import android.content.Context;import android.content.ContextWrapper;import android.view.View;import android.view.Window;public class Activity extends ContextWrapper {
 private final Application app;private final Window window;public boolean destroyed,finishing;
 public Activity(Application a){this(a,null);}public Activity(Application a,Context decorContext){super(a);app=a;window=new Window(decorContext==null?this:decorContext);}
 public Application getApplication(){return app;}public Window getWindow(){return window;}public boolean isDestroyed(){return destroyed;}public boolean isFinishing(){return finishing;}
 public <T extends View> T findViewById(int id){return window.getDecorView().findViewById(id);}
public void onConfigurationChanged(android.content.res.Configuration configuration){}
 public void onMultiWindowModeChanged(boolean enabled){}

}''',
"android/graphics/ColorFilter.java":"package android.graphics;public class ColorFilter {}",
"android/graphics/ColorMatrixColorFilter.java":"package android.graphics;public class ColorMatrixColorFilter extends ColorFilter {public final float[] matrix;public ColorMatrixColorFilter(float[] v){matrix=v.clone();}}",
"android/graphics/PorterDuff.java":"package android.graphics;public final class PorterDuff {public enum Mode {SRC_IN,SRC_ATOP,MULTIPLY,SCREEN,ADD}}",
"android/graphics/PorterDuffColorFilter.java":"package android.graphics;public class PorterDuffColorFilter extends ColorFilter {public final int color;public final PorterDuff.Mode mode;public PorterDuffColorFilter(int c,PorterDuff.Mode m){color=c;mode=m;}@Override public boolean equals(Object other){return other instanceof PorterDuffColorFilter f&&color==f.color&&mode==f.mode;}@Override public int hashCode(){return color*31+mode.hashCode();}}",
"android/graphics/Bitmap.java":"package android.graphics;public class Bitmap {}",
"android/graphics/Paint.java":"package android.graphics;public class Paint {private int color=0xff000000;public void setAlpha(int value){color=(Math.max(0,Math.min(255,value))<<24)|(color&0xffffff);}public int getAlpha(){return color>>>24;}private ColorFilter filter;public void setColor(int c){color=c;}public int getColor(){return color;}public ColorFilter getColorFilter(){return filter;}public ColorFilter setColorFilter(ColorFilter value){ColorFilter old=filter;filter=value;return old;}}",
"com/tencent/mm/ui/chatting/ChattingUI.java":'''package com.tencent.mm.ui.chatting;public class ChattingUI extends android.app.Activity {
 public ChattingUI(android.app.Application app){super(app);}public Runnable nativeConfiguration=()->{};
 public android.content.res.Resources windowResources;
 public android.content.res.Resources.Theme windowTheme;
 @Override public android.content.res.Resources.Theme getTheme(){return windowTheme==null?super.getTheme():windowTheme;}
 @Override public android.content.res.Resources getResources(){return windowResources==null?super.getResources():windowResources;}
 @Override public void onConfigurationChanged(android.content.res.Configuration c){fixture.Hooks.call(ChattingUI.class,"onConfigurationChanged",android.content.res.Configuration.class,this,c,args->{nativeConfiguration.run();return null;});}
}''',
"com/tencent/mm/plugin/profile/ui/ContactInfoUI.java":'''package com.tencent.mm.plugin.profile.ui;public class ContactInfoUI extends android.app.Activity {
 public ContactInfoUI(android.app.Application app){super(app);}public Runnable nativeConfiguration=()->{};
 @Override public void onConfigurationChanged(android.content.res.Configuration c){fixture.Hooks.call(ContactInfoUI.class,"onConfigurationChanged",android.content.res.Configuration.class,this,c,args->{nativeConfiguration.run();return null;});}
}''',
"com/tencent/mm/ui/LauncherUI.java":'''package com.tencent.mm.ui;public class LauncherUI extends android.app.Activity {
 public static LauncherUI current;
 public LauncherUI(android.app.Application a){this(a,null);}public LauncherUI(android.app.Application a,android.content.Context decorContext){super(a,decorContext);current=this;}
 public static LauncherUI getInstance(){return current;}
 public Runnable nativeWindowChange=()->{};
 @Override public void onConfigurationChanged(android.content.res.Configuration c){fixture.Hooks.call(LauncherUI.class,"onConfigurationChanged",android.content.res.Configuration.class,this,c,args->{nativeWindowChange.run();return null;});}
 @Override public void onMultiWindowModeChanged(boolean enabled){fixture.Hooks.call(LauncherUI.class,"onMultiWindowModeChanged",boolean.class,this,enabled,args->{nativeWindowChange.run();return null;});}
}''',
"com/tencent/mm/app/WeChatSplashActivity.java":"""package com.tencent.mm.app;
public class WeChatSplashActivity extends android.app.Activity {
 public WeChatSplashActivity(android.app.Application app){super(app);}
}""",
"com/tencent/mm/ui/LauncherUIBottomTabView.java":'''package com.tencent.mm.ui;
import android.content.Context;import android.view.ViewGroup;import fixture.Hooks;import java.util.function.IntConsumer;
public class LauncherUIBottomTabView extends ViewGroup {
 public int selected=-1;public RuntimeException selectionFailure;public IntConsumer nativeSelection=index->{};
 public LauncherUIBottomTabView(Context context){super(context);}
 public void setTo(int index){Hooks.call(LauncherUIBottomTabView.class,"setTo",int.class,this,index,a->{
  if(selectionFailure!=null)throw selectionFailure;selected=(Integer)a[0];nativeSelection.accept(selected);return null;
 });}
}''',
"com/tencent/mm/ui/widget/MMSwitchBtn.java":'''package com.tencent.mm.ui.widget;
import android.content.Context;import android.view.View;import fixture.Hooks;
public class MMSwitchBtn extends View {
 public int B=0x1a000000,C=0xff07c160,D=0xffffffff;public boolean checked;public int changes;
 public MMSwitchBtn(Context c){super(c);}
 public void a(boolean value){Hooks.call(MMSwitchBtn.class,"a",boolean.class,this,value,a->{checked=(Boolean)a[0];changes++;invalidate();return null;});}
 public void setCheck(boolean value){Hooks.call(MMSwitchBtn.class,"setCheck",boolean.class,this,value,a->{checked=(Boolean)a[0];changes++;invalidate();return null;});}
 public void setOffColor(int value){Hooks.call(MMSwitchBtn.class,"setOffColor",int.class,this,value,a->{B=(Integer)a[0];changes++;invalidate();return null;});}
 @Override public void setEnabled(boolean value){Hooks.call(MMSwitchBtn.class,"setEnabled",boolean.class,this,value,a->{super.setEnabled((Boolean)a[0]);changes++;invalidate();return null;});}
}''',
"e0/v1.java":'''package e0;
public final class v1 extends android.graphics.drawable.Drawable {
 public final android.graphics.Paint c=new android.graphics.Paint(),d=new android.graphics.Paint();
 public v1(android.content.Context context){c.setColor(0xffffffff);d.setColor(0x14000000);}
 @Override public void setAlpha(int value){c.setAlpha(value);d.setAlpha(value);}
 @Override public void setColorFilter(android.graphics.ColorFilter value){c.setColorFilter(value);d.setColorFilter(value);}
}''',
"nt5/j0.java":"package nt5;public class j0 extends android.graphics.drawable.Drawable {public j0(android.content.Context context){}}",
"nt5/p4.java":'''package nt5;
import android.content.Context;import android.graphics.drawable.Drawable;
public final class p4 extends Drawable {
 public final boolean a,b;public final android.graphics.Paint g=new android.graphics.Paint(),h=new android.graphics.Paint();
 public final int d,e,f,o,p,q;public int boundsRebuilds;public boolean fixtureFailBounds;
 public p4(Context context,boolean a,boolean b){this.a=a;this.b=b;
  d=0xffe5e5e5;e=0xfff2f2f2;f=0xffe5e5e5;o=b?0xffe5e5e5:0xffffffff;p=b?0xffe5e5e5:0xffffffff;q=0x05000000;
  g.setColor(0xfff2f2f2);h.setColor(0x14000000);}
 @Override protected void onBoundsChange(android.graphics.Rect bounds){boundsRebuilds++;if(fixtureFailBounds)throw new IllegalStateException("bounds renderer fixture failure");if(bounds.right<=bounds.left||bounds.bottom<=bounds.top){return;}if(b)g.setColor(a?p:o);else if(a)g.setColor(f);else g.setColor(d);}
  @Override public void setAlpha(int value){g.setAlpha(value);h.setAlpha(value);}
 @Override public void setColorFilter(android.graphics.ColorFilter value){g.setColorFilter(value);h.setColorFilter(value);}
}''',
"com/tencent/mm/ui/widget/imageview/WeImageView.java":'''package com.tencent.mm.ui.widget.imageview;
import android.content.Context;import android.widget.ImageView;import fixture.Hooks;
public class WeImageView extends ImageView {
 public int f=0xff07c160;public boolean n=true;public int calls;
 public WeImageView(Context c){super(c);}
 public int getIconColor(){return f;}
 public void setIconColor(int value){Hooks.call(WeImageView.class,"setIconColor",int.class,this,value,a->{f=(Integer)a[0];n=true;calls++;invalidate();return null;});}
}''',
"com/tencent/mm/ui/TabIconView.java":'''package com.tencent.mm.ui;import android.graphics.*;import fixture.Hooks;public class TabIconView extends android.widget.ImageView {public Paint m=new Paint(),n=new Paint();public int initCalls;public TabIconView(android.content.Context c){super(c);}
 public void a(int normal,int selected,int pressed,boolean care){try{var method=TabIconView.class.getDeclaredMethod("a",int.class,int.class,int.class,boolean.class);Hooks.invoke(Hooks.installed.get(method),method,this,new Object[]{normal,selected,pressed,care},args->{m=new Paint();n=new Paint();m.setColorFilter(new PorterDuffColorFilter(0xff07c160,PorterDuff.Mode.SRC_ATOP));n.setColorFilter(new PorterDuffColorFilter(0xff666666,PorterDuff.Mode.SRC_ATOP));initCalls++;return null;});}catch(Throwable failure){Hooks.fail(failure);}}
}''',
"com/tencent/mm/ui/ha.java":'''package com.tencent.mm.ui;import fixture.Hooks;public class ha {public java.util.function.IntConsumer nativeWrite=i->{};public int calls;public void p0(int color){Hooks.call(ha.class,"p0",int.class,this,color,args->{calls++;nativeWrite.accept((Integer)args[0]);return null;});}}''',
 "androidx/appcompat/widget/ActionBarContainer.java":'''package androidx.appcompat.widget;import android.graphics.drawable.Drawable;public class ActionBarContainer extends android.view.ViewGroup {public Drawable h,i,m;public boolean fixtureFailPrimaryAfterWrite;public ActionBarContainer(android.content.Context c){super(c);}public void setPrimaryBackground(Drawable d){h=d;if(fixtureFailPrimaryAfterWrite)throw new IllegalStateException("partial title write");}public void setStackedBackground(Drawable d){i=d;}public void setSplitBackground(Drawable d){m=d;}}''',
 "com/tencent/mm/ui/MMActivity.java":'''package com.tencent.mm.ui;import fixture.Hooks;public class MMActivity extends android.app.Activity {public int actionbar;private final ha controller=new ha();public MMActivity(android.app.Application a){super(a);controller.nativeWrite=color->{actionbar=color;getWindow().getDecorView().setBackground(new android.graphics.drawable.ColorDrawable(color));};}public void setActionbarColor(int color){controller.p0(color);}}''',
"com/tencent/mm/ui/chatting/component/v2.java":'''package com.tencent.mm.ui.chatting.component;import android.graphics.Bitmap;import fixture.Hooks;public class v2 {public Bitmap e;public int fallbackCalls;public java.util.function.IntConsumer nativeFallback=i->{};public void A0(int color){Hooks.call(v2.class,"A0",int.class,this,color,args->{fallbackCalls++;nativeFallback.accept((Integer)args[0]);return null;});}}''',
"com/tencent/mm/ui/chatting/ChattingImageBGView.java":'''package com.tencent.mm.ui.chatting;
import android.content.Context;import android.graphics.Bitmap;import android.widget.ImageView;import fixture.Hooks;
public class ChattingImageBGView extends ImageView {
 private Bitmap bitmap;public int calls;public ChattingImageBGView(Context c){super(c);}
 public void setImageBitmap(Bitmap value){Hooks.call(ChattingImageBGView.class,"setImageBitmap",Bitmap.class,this,value,a->{bitmap=(Bitmap)a[0];super.setImageBitmap(bitmap);calls++;return null;});}
 public Bitmap getImageBitmap(){return bitmap;}
}''',
"com/tencent/neattextview/textview/view/NeatTextView.java":'''package com.tencent.neattextview.textview.view;
import android.content.Context;import android.content.res.ColorStateList;import android.view.View;import android.widget.TextView;import fixture.Hooks;
public class NeatTextView extends View {
 public ColorStateList i=ColorStateList.valueOf(0xff000000),m,n;public int o=0xff000000;public final TextView f;public int calls;
 public NeatTextView(Context c){super(c);f=new TextView(c);f.setTextColor(o);}
 public int getCurrentTextColor(){return o;}
 public TextView getWrappedTextView(){return f;}
 public final void m(){o=i.getDefaultColor();}
 public void setTextColor(int value){Hooks.call(NeatTextView.class,"setTextColor",int.class,this,value,a->{i=ColorStateList.valueOf((Integer)a[0]);f.setTextColor((Integer)a[0]);m();calls++;invalidate();return null;});}
}''',
"com/tencent/mm/ui/widget/MMNeat7extView.java":"package com.tencent.mm.ui.widget; public class MMNeat7extView extends com.tencent.neattextview.textview.view.NeatTextView {public MMNeat7extView(android.content.Context c){super(c);}}",
"com/tencent/mm/ui/ProfileDispatchTouchEventLayout.java":"package com.tencent.mm.ui; public class ProfileDispatchTouchEventLayout extends android.view.ViewGroup {public ProfileDispatchTouchEventLayout(android.content.Context c){super(c);}}",
"com/tencent/mm/view/TouchableLayout.java":"package com.tencent.mm.view; public class TouchableLayout extends android.view.ViewGroup {public TouchableLayout(android.content.Context c){super(c);}}",
"com/tencent/mm/ui/widget/listview/PullDownListView.java":"package com.tencent.mm.ui.widget.listview; public class PullDownListView extends android.view.ViewGroup {public PullDownListView(android.content.Context c){super(c);}}",
"com/tencent/mm/plugin/wallet/WalletUI.java":'''package com.tencent.mm.plugin.wallet;public class WalletUI extends android.app.Activity {
 public WalletUI(android.app.Application a){super(a);}public WalletUI(android.app.Application a,android.content.Context decorContext){super(a,decorContext);}
}''',
"com/tencent/mm/plugin/wallet/WalletPanel.java":"package com.tencent.mm.plugin.wallet;public class WalletPanel extends android.view.ViewGroup {public WalletPanel(android.content.Context c){super(c);}}",
"com/tencent/mm/plugin/mall/ui/MallIndexUIv2.java":'''package com.tencent.mm.plugin.mall.ui;
 public final class MallIndexUIv2 extends android.app.Activity {
  public MallIndexUIv2(android.app.Application a){super(a);} }''',
"com/tencent/kinda/framework/crossprocess/KindaUseCaseHostActivity.java":'''package com.tencent.kinda.framework.crossprocess;
 public final class KindaUseCaseHostActivity extends android.app.Activity {
  public KindaUseCaseHostActivity(android.app.Application a){super(a);} }''',
"com/tencent/kinda/framework/widget/base/KindaWrapBankEditActivity.java":'''package com.tencent.kinda.framework.widget.base;
 public final class KindaWrapBankEditActivity extends android.app.Activity {
  public KindaWrapBankEditActivity(android.app.Application a){super(a);} }''',
"com/tencent/kinda/framework/widget/base/KindaWrapProfessionActivity.java":'''package com.tencent.kinda.framework.widget.base;
 public final class KindaWrapProfessionActivity extends android.app.Activity {
  public KindaWrapProfessionActivity(android.app.Application a){super(a);} }''',
"android/widget/PopupWindow.java":'''package android.widget; public class PopupWindow {
 public static final class PopupBackgroundView extends android.view.ViewGroup {
  public PopupBackgroundView(android.content.Context c){super(c);} } }''',
"com/tencent/mm/plugin/webview/ui/tools/WebViewKeyboardLinearLayout.java":'''package com.tencent.mm.plugin.webview.ui.tools;
 public final class WebViewKeyboardLinearLayout extends android.widget.LinearLayout {
  public WebViewKeyboardLinearLayout(android.content.Context c){super(c);} }''',
"com/tencent/mm/plugin/webview/ui/tools/MMWebViewUI.java":'''package com.tencent.mm.plugin.webview.ui.tools;
 public final class MMWebViewUI extends android.app.Activity {
  public MMWebViewUI(android.app.Application a){super(a);} }''',
"com/tencent/mm/ui/widget/MMWebView.java":'''package com.tencent.mm.ui.widget;
 public final class MMWebView extends android.view.ViewGroup {
  public MMWebView(android.content.Context c){super(c);} }''',
"android/webkit/WebView.java":"package android.webkit;public class WebView extends android.view.ViewGroup {public WebView(android.content.Context c){super(c);}}",
"fixture/NiceRoots.java":'''package fixture;import android.content.Context;import android.view.ViewGroup;public final class NiceRoots {
 public static final class GroupBar extends ViewGroup implements com.nice.mm.runtime.host.groupbar.GroupBarSurface.Root {public GroupBar(Context c){super(c);}}
 public static final class Home extends ViewGroup implements com.nice.mm.runtime.host.home.HomeExtensionSurface.Root {public Home(Context c){super(c);}}
 public static final class SidePanel extends ViewGroup implements com.nice.mm.runtime.host.sidepanel.PanelSurface.Root {public SidePanel(Context c){super(c);}}
}''',
"android/graphics/drawable/Drawable.java":'''package android.graphics.drawable;import android.content.res.Resources;import android.graphics.Rect;import fixture.Hooks;public class Drawable {
  public interface Callback {void invalidateDrawable(Drawable who);}
  private Callback callback;private Rect bounds=new Rect();public void setCallback(Callback value){callback=value;}public Callback getCallback(){return callback;}public void invalidateSelf(){Hooks.call0(Drawable.class,"invalidateSelf",this,args->{if(callback!=null)callback.invalidateDrawable(this);return null;});}
  public Rect getBounds(){return bounds;}public void setBounds(Rect value){bounds=new Rect(value);onBoundsChange(bounds);}protected void onBoundsChange(Rect bounds){}
 private android.graphics.ColorFilter filter;
 private android.graphics.ColorFilter filter;private android.content.res.ColorStateList tint;public Drawable mutate(){return this;}public ConstantState getConstantState(){return null;}public void setColorFilter(android.graphics.ColorFilter value){filter=value;invalidateSelf();}public android.graphics.ColorFilter getColorFilter(){return filter;}public void setTintList(android.content.res.ColorStateList value){tint=value;invalidateSelf();}public android.content.res.ColorStateList getTintList(){return tint;}private int[] state=new int[0];public Drawable getCurrent(){return this;}public boolean setState(int[] value){state=value.clone();invalidateSelf();return true;}public int[] getState(){return state.clone();}
 public abstract static class ConstantState {public abstract Drawable newDrawable(Resources r);}
}''',
 "android/graphics/drawable/LayerDrawable.java":"package android.graphics.drawable;public class LayerDrawable extends Drawable {private final Drawable[] children;public LayerDrawable(Drawable[] values){children=values.clone();}public int getNumberOfLayers(){return children.length;}public Drawable getDrawable(int index){return children[index];}}",
"android/graphics/drawable/DrawableContainer.java":'''package android.graphics.drawable;
 public class DrawableContainer extends Drawable {
  public abstract static class DrawableContainerState extends ConstantState {
   public abstract int getChildCount();public abstract Drawable getChild(int index);
  }
 }''',
 "android/graphics/NinePatch.java":"package android.graphics; public final class NinePatch {}",
"android/graphics/drawable/StateListDrawable.java":'''package android.graphics.drawable;import android.content.res.Resources;import java.util.*;public class StateListDrawable extends DrawableContainer {
 private final List<int[]> specs=new ArrayList<>();private final List<Drawable> states=new ArrayList<>();private ConstantState constant;private int selected;
 public void addState(int[] spec,Drawable value){specs.add(spec.clone());states.add(value);constant=null;}
 public int getStateCount(){return states.size();}public Drawable getStateDrawable(int index){return states.get(index);}public int[] getStateSet(int index){return specs.get(index).clone();}public Drawable getCurrent(){return states.isEmpty()?this:states.get(selected);}
 public boolean setState(int[] current){super.setState(current);for(int i=0;i<specs.size();i++){boolean matches=true;for(int s:specs.get(i)){boolean found=false;for(int c:current)if(c==Math.abs(s))found=true;if(s>0?!found:found)matches=false;}if(matches){selected=i;break;}}return true;}
 @Override public ConstantState getConstantState(){if(constant==null){var specCopy=new ArrayList<int[]>();var stateCopy=new ArrayList<ConstantState>();for(int i=0;i<states.size();i++){specCopy.add(specs.get(i).clone());stateCopy.add(states.get(i).getConstantState());}constant=new DrawableContainerState(){public int getChildCount(){return states.size();}public Drawable getChild(int index){return states.get(index);}public Drawable newDrawable(Resources r){var copy=new StateListDrawable();for(int i=0;i<stateCopy.size();i++){if(stateCopy.get(i)==null)return null;copy.addState(specCopy.get(i),stateCopy.get(i).newDrawable(r).mutate());}return copy;}};}return constant;}
}''',
"android/graphics/drawable/ColorDrawable.java":'''package android.graphics.drawable;public class ColorDrawable extends Drawable {
 private int color;public ColorDrawable(int c){color=c;}public int getColor(){return color;}public void setColor(int c){color=c;}
 @Override public ConstantState getConstantState(){final int c=color;return new ConstantState(){public Drawable newDrawable(android.content.res.Resources r){return new ColorDrawable(c);}};}
}''',
"android/graphics/drawable/GradientDrawable.java":'''package android.graphics.drawable;import android.content.res.ColorStateList;public class GradientDrawable extends Drawable {
  public static final int RECTANGLE=0;
  private float radius;
  public void setCornerRadius(float value){radius=value;}public float getCornerRadius(){return radius;}
  public float[] getCornerRadii(){return null;}public int getShape(){return RECTANGLE;}
  public void setColor(int color){setColor(ColorStateList.valueOf(color));}
 private ColorStateList fill=ColorStateList.valueOf(0xffffffff);private int[] gradient;public ColorStateList getColor(){return fill;}public void setColor(ColorStateList c){fill=c;}public int[] getColors(){return gradient==null?null:gradient.clone();}public void setColors(int[] values){gradient=values.clone();}
 @Override public ConstantState getConstantState(){var c=fill;var savedRadius=radius;var colors=getColors();return new ConstantState(){public Drawable newDrawable(android.content.res.Resources r){var d=new GradientDrawable();d.setColor(c);d.setCornerRadius(savedRadius);if(colors!=null)d.setColors(colors);return d;}};}
}''',
"android/graphics/drawable/BitmapDrawable.java":'''package android.graphics.drawable;
 public class BitmapDrawable extends Drawable {
   private int mTargetDensity = 160;
   public void setTargetDensity(int value){mTargetDensity=value;}
  private final android.graphics.Bitmap bitmap;
  public BitmapDrawable(){this(new android.graphics.Bitmap());}private BitmapDrawable(android.graphics.Bitmap value){bitmap=value;}
  public android.graphics.Bitmap getBitmap(){return bitmap;}
  public ConstantState getConstantState(){return new ConstantState(){public Drawable newDrawable(android.content.res.Resources r){return new BitmapDrawable(bitmap);}};}
 }''',
 "android/graphics/drawable/NinePatchDrawable.java":'''package android.graphics.drawable;
 import android.content.res.Resources;import android.graphics.NinePatch;
 public class NinePatchDrawable extends Drawable {
  private NinePatchState mNinePatchState;private boolean mutated;public final String resource;
  private static final class NinePatchState extends ConstantState {
   private final String name;private final NinePatch mNinePatch;
   NinePatchState(String resource,NinePatch patch){name=resource;mNinePatch=patch;}
   public Drawable newDrawable(Resources resources){return new NinePatchDrawable(name,this);}
  }
  public NinePatchDrawable(){this("unknown");}
  public NinePatchDrawable(String name){this(name,new NinePatchState(name,new NinePatch()));}
  private NinePatchDrawable(String name,NinePatchState state){resource=name;mNinePatchState=state;}
  public NinePatch fixturePatch(){return mNinePatchState.mNinePatch;}
  @Override public Drawable mutate(){if(!mutated){mNinePatchState=new NinePatchState(resource,fixturePatch());mutated=true;}return this;}
  @Override public ConstantState getConstantState(){return mNinePatchState;}
 }''',
"android/view/SurfaceView.java":"package android.view;public class SurfaceView extends View {public SurfaceView(android.content.Context c){super(c);}}",
"android/view/TextureView.java":"package android.view;public class TextureView extends View {public TextureView(android.content.Context c){super(c);}}",
"android/graphics/Rect.java":"package android.graphics; public class Rect {public int left,top,right,bottom;public Rect(){}public Rect(int l,int t,int r,int b){set(l,t,r,b);}public void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}}",
"android/graphics/RectF.java":"package android.graphics; public class RectF {public float left,top,right,bottom;public RectF(){}public RectF(Rect r){left=r.left;top=r.top;right=r.right;bottom=r.bottom;}public RectF(RectF r){left=r.left;top=r.top;right=r.right;bottom=r.bottom;}public RectF(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}public float width(){return right-left;}public float height(){return bottom-top;}public void inset(float x,float y){left+=x;right-=x;top+=y;bottom-=y;}}",
 "android/view/ViewTreeObserver.java":'''package android.view; import java.util.*; public final class ViewTreeObserver {
  public interface OnPreDrawListener {boolean onPreDraw();}
   public interface OnDrawListener {void onDraw();}
   private final List<OnDrawListener> drawListeners=new ArrayList<>();
   public Runnable fixtureRecord=()->{};
   public void addOnDrawListener(OnDrawListener listener){drawListeners.add(listener);}
   public void removeOnDrawListener(OnDrawListener listener){drawListeners.remove(listener);}
   public final void dispatchOnDraw(){fixture.Hooks.call0(ViewTreeObserver.class,"dispatchOnDraw",this,args->{for(var listener:List.copyOf(drawListeners))listener.onDraw();return null;});}
  public interface OnScrollChangedListener {void onScrollChanged();}
  public interface OnGlobalLayoutListener {void onGlobalLayout();}
  private final List<OnScrollChangedListener> scroll=new ArrayList<>();
  private final List<OnGlobalLayoutListener> layout=new ArrayList<>();
  public void addOnScrollChangedListener(OnScrollChangedListener l){scroll.add(l);}
  public void removeOnScrollChangedListener(OnScrollChangedListener l){scroll.remove(l);}
  public void addOnGlobalLayoutListener(OnGlobalLayoutListener l){layout.add(l);}
  public void removeOnGlobalLayoutListener(OnGlobalLayoutListener l){layout.remove(l);}
  public void scroll(){List.copyOf(scroll).forEach(OnScrollChangedListener::onScrollChanged);}
  public void layout(){List.copyOf(layout).forEach(OnGlobalLayoutListener::onGlobalLayout);}
  public int visibilityWatches(){return scroll.size()+layout.size();}
  private static final Set<ViewTreeObserver> PENDING=new LinkedHashSet<>();
  private final List<OnPreDrawListener> listeners=new ArrayList<>();
  public boolean isAlive(){return true;}
  public void addOnPreDrawListener(OnPreDrawListener listener){listeners.add(listener);PENDING.add(this);}
  public void removeOnPreDrawListener(OnPreDrawListener listener){listeners.remove(listener);if(listeners.isEmpty())PENDING.remove(this);}
  public static int pending(){return PENDING.stream().mapToInt(o->o.listeners.size()).sum();}
  public final boolean dispatchOnPreDraw(){try{
   var method=ViewTreeObserver.class.getDeclaredMethod("dispatchOnPreDraw");
   return (Boolean)fixture.Hooks.invoke(fixture.Hooks.installed.get(method),method,this,new Object[0],args->{
    boolean cancelled=false;for(var listener:List.copyOf(listeners))cancelled|=!listener.onPreDraw();return cancelled;
   });
  }catch(Throwable failure){return (Boolean)fixture.Hooks.fail(failure);}}
  public void draw(){if(dispatchOnPreDraw())throw new AssertionError("draw must not be blocked");dispatchOnDraw();fixtureRecord.run();}
  public static void drawAll(){for(var observer:List.copyOf(PENDING))observer.draw();}
 }''',
 "android/widget/AdapterView.java":"package android.widget; public class AdapterView<T> extends android.view.ViewGroup {public AdapterView(android.content.Context context){super(context);}}",

"androidx/recyclerview/widget/RecyclerView.java":"package androidx.recyclerview.widget; public class RecyclerView extends android.view.ViewGroup {public RecyclerView(android.content.Context context){super(context);}}",
"androidx/recyclerview/widget/DerivedRecyclerView.java":"package androidx.recyclerview.widget; public class DerivedRecyclerView extends RecyclerView { public DerivedRecyclerView(android.content.Context context){super(context);} }",
"android/view/ViewParent.java":"package android.view; public interface ViewParent {}",
"android/view/View.java":'''package android.view;import android.content.*;import android.content.res.*;import android.graphics.drawable.*;import java.util.*;import fixture.Hooks;public class View implements Drawable.Callback {
 public static final int SYSTEM_UI_FLAG_LIGHT_STATUS_BAR=8192,SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR=16;
 public static final int VISIBLE=0,INVISIBLE=4,GONE=8;
 private final Context context;private final Map<Integer,Object> tags=new HashMap<>();private Drawable background,foreground;private ColorStateList tint,foregroundTint;private ViewGroup parent;
 private android.os.IBinder windowToken;private int id=-1,l,t,r,b,visibility=VISIBLE,systemUiFlags;private boolean enabled=true;
 public boolean failBackground,fixtureFailBackgroundAfterWrite;public View(Context c){context=c;}public Context getContext(){return context;}public Resources getResources(){return context.getResources();}
 public int fixtureMonetStateWrites,fixtureParentReads,fixtureBackgroundReads,fixtureInvalidations;
 public Object getTag(int key){return tags.get(key);}public void setTag(int key,Object value){if(value==null)tags.remove(key);else {tags.put(key,value);if(key==0x7e0f4e41)fixtureMonetStateWrites++;}}public int tags(){return tags.size();}
 public static int fixtureParentReadsTotal;public ViewParent getParent(){fixtureParentReads++;fixtureParentReadsTotal++;return parent;} public android.graphics.PorterDuff.Mode fixtureTintMode; public android.graphics.PorterDuff.Mode getBackgroundTintMode(){return fixtureTintMode;} public android.graphics.PorterDuff.Mode getForegroundTintMode(){return fixtureTintMode;} public void setBackgroundTintMode(android.graphics.PorterDuff.Mode mode){fixtureTintMode=mode;}public void parent(ViewGroup p){parent=p;}public Drawable getBackground(){fixtureBackgroundReads++;return background;}
 public interface OnLayoutChangeListener {void onLayoutChange(View v,int l,int t,int r,int b,int pl,int pt,int pr,int pb);}
 private final List<OnLayoutChangeListener> layouts=new ArrayList<>();
 public void addOnLayoutChangeListener(OnLayoutChangeListener listener){layouts.add(listener);}
 public void removeOnLayoutChangeListener(OnLayoutChangeListener listener){layouts.remove(listener);}
 public int fixtureLayoutWatches(){return layouts.size();}
 public void fixtureResize(int width,int height,int oldWidth,int oldHeight){for(var listener:List.copyOf(layouts))listener.onLayoutChange(this,0,0,width,height,0,0,oldWidth,oldHeight);}
 public void fixtureReplaceBackground(Drawable value){if(background!=null)background.setCallback(null);background=value;if(value!=null)value.setCallback(this);}
 public void setBackground(Drawable value){Hooks.call(View.class,"setBackground",Drawable.class,this,value,a->{setBackgroundDrawable((Drawable)a[0]);return null;});}
 public void setBackgroundDrawable(Drawable value){Hooks.call(View.class,"setBackgroundDrawable",Drawable.class,this,value,a->{if(failBackground)throw new IllegalStateException("background fixture failure");if(background!=null)background.setCallback(null);background=(Drawable)a[0];if(background!=null)background.setCallback(this);if(fixtureFailBackgroundAfterWrite)throw new IllegalStateException("partial background write");return null;});}
 public void setBackgroundColor(int value){Hooks.call(View.class,"setBackgroundColor",int.class,this,value,a->{if(background instanceof ColorDrawable color)color.setColor((Integer)a[0]);else background=new ColorDrawable((Integer)a[0]);return null;});}
 public void setBackgroundResource(int id){Hooks.call(View.class,"setBackgroundResource",int.class,this,id,a->{setBackground((Integer)a[0]==0?null:getResources().getDrawable((Integer)a[0]));return null;});}
 public void setPadding(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}public int getPaddingLeft(){return l;}public int getPaddingTop(){return t;}public int getPaddingRight(){return r;}public int getPaddingBottom(){return b;}
 public ColorStateList getBackgroundTintList(){return tint;}public void setBackgroundTintList(ColorStateList c){Hooks.call(View.class,"setBackgroundTintList",ColorStateList.class,this,c,a->{tint=(ColorStateList)a[0];return null;});}
  public Drawable getForeground(){return foreground;}public boolean fixtureFailForegroundAfterWrite;
  public void setForeground(Drawable value){Hooks.call(View.class,"setForeground",Drawable.class,this,value,a->{if(foreground!=null)foreground.setCallback(null);foreground=(Drawable)a[0];if(foreground!=null)foreground.setCallback(this);if(fixtureFailForegroundAfterWrite)throw new IllegalStateException("partial foreground write");return null;});}
  public ColorStateList getForegroundTintList(){return foregroundTint;}public void setForegroundTintList(ColorStateList value){Hooks.call(View.class,"setForegroundTintList",ColorStateList.class,this,value,a->{foregroundTint=(ColorStateList)a[0];return null;});}
 public void setSystemUiVisibility(int flags){systemUiFlags=flags;}public int getSystemUiVisibility(){return systemUiFlags;}
 public int[] getDrawableState(){return new int[]{enabled?16842910:-16842910};}public void invalidate(){fixtureInvalidations++;}public void setId(int id){this.id=id;}public int getId(){return id;}
 @SuppressWarnings("unchecked") public final <T extends View>T findViewById(int id){return (T)findViewTraversal(id);}
 protected View findViewTraversal(int id){return this.id==id?this:null;}
 private final ViewTreeObserver observer=new ViewTreeObserver();public boolean fixtureOffscreen;public int fixtureVisibleRectReads;
 public ViewTreeObserver getViewTreeObserver(){return getRootView().observer;}
 public boolean getGlobalVisibleRect(android.graphics.Rect bounds){fixtureVisibleRectReads++;return isShown()&&!fixtureOffscreen;}
 public int getMeasuredWidth(){return 1080;}public int getMeasuredHeight(){return 1920;}public void postInvalidateOnAnimation(){} public void invalidateDrawable(Drawable who){invalidate();}
 public static int fixtureRootReads;public View getRootView(){fixtureRootReads++;View root=this;while(root.parent!=null)root=root.parent;return root;}
 private ViewGroup.LayoutParams layoutParams; public ViewGroup.LayoutParams getLayoutParams(){return layoutParams;} public void setLayoutParams(ViewGroup.LayoutParams value){layoutParams=value;} public Display getDisplay(){return isAttachedToWindow()?Display.DEFAULT:null;}
 public android.os.IBinder getWindowToken(){return getRootView().windowToken;}
 void setWindowToken(android.os.IBinder token){windowToken=token;}
 public boolean isAttachedToWindow(){return getWindowToken()!=null;}
 public boolean isEnabled(){return enabled;}public void setEnabled(boolean value){enabled=value;}public int getVisibility(){return visibility;}public void setVisibility(int visibility){Hooks.call(View.class,"setVisibility",int.class,this,visibility,a->{this.visibility=(Integer)a[0];return null;});}
 public boolean isShown(){for(View v=this;v!=null;v=v.parent)if(v.visibility!=VISIBLE)return false;return isAttachedToWindow();}
}''',
"android/view/ViewGroup.java":'''package android.view;import android.content.Context;import java.util.*;import fixture.Hooks;public class ViewGroup extends View implements ViewParent {
 public static class LayoutParams {public int width,height;public LayoutParams(int w,int h){width=w;height=h;}}
  private final List<View> children=new ArrayList<>();public ViewGroup(Context c){super(c);}
 public void addView(View v){if(v.getParent()!=null)throw new IllegalStateException("child already attached");children.add(v);v.parent(this);onViewAdded(v);}
 public void onViewAdded(View v){Hooks.call(ViewGroup.class,"onViewAdded",View.class,this,v,a->null);}
 public void removeView(View v){if(children.remove(v)){v.parent(null);onViewRemoved(v);}}
 public void fixtureAttachView(View v){attachViewToParent(v,-1,new LayoutParams(100,100));}
  protected void attachViewToParent(View child,int index,LayoutParams params){try{var method=ViewGroup.class.getDeclaredMethod("attachViewToParent",View.class,int.class,LayoutParams.class);Hooks.invoke(Hooks.installed.get(method),method,this,new Object[]{child,index,params},a->{View v=(View)a[0];if(v.getParent()!=null)throw new IllegalStateException("child already attached");int at=(Integer)a[1];children.add(at<0?children.size():at,v);v.parent(this);return null;});}catch(Throwable failure){Hooks.fail(failure);}}
 public void fixtureDetachView(View v){if(children.remove(v))v.parent(null);}
 public void onViewRemoved(View v){Hooks.call(ViewGroup.class,"onViewRemoved",View.class,this,v,a->null);}
 public int fixtureChildCountReads;
 public int getChildCount(){fixtureChildCountReads++;return children.size();}public View getChildAt(int i){return children.get(i);}
 @Override protected View findViewTraversal(int id){View own=super.findViewTraversal(id);if(own!=null)return own;for(View child:children){View match=child.findViewTraversal(id);if(match!=null)return match;}return null;}
}''',
"android/view/Window.java":'''package android.view;public class Window {
 private final ViewGroup decor;public android.content.Context getContext(){return decor.getContext();}private int status=0xffededed,nav=0xffededed;public boolean failStatus,failNavigation;
 public Window(android.content.Context decorContext){decor=new ViewGroup(decorContext);decor.setWindowToken(new android.os.Binder());}
 public View peekDecorView(){return decor;}public void detachDecor(){decor.setWindowToken(null);}
 public View getDecorView(){return decor;}public int getStatusBarColor(){return status;}public int getNavigationBarColor(){return nav;}public void setStatusBarColor(int c){if(failStatus)throw new IllegalStateException("status fixture failure");status=c;}public void setNavigationBarColor(int c){if(failNavigation)throw new IllegalStateException("navigation fixture failure");nav=c;}
}''',
"android/view/Display.java":"package android.view;public final class Display {public static final Display DEFAULT=new Display();public int getDisplayId(){return 0;}}",
 "android/view/WindowManager.java":"package android.view;public interface WindowManager {public static class LayoutParams extends ViewGroup.LayoutParams {public static final int FIRST_SUB_WINDOW=1000,LAST_SUB_WINDOW=1999,TYPE_APPLICATION_PANEL=1000;public int type=TYPE_APPLICATION_PANEL;public android.os.IBinder token;public LayoutParams(){super(-1,-1);}}}",
 "android/view/WindowManagerGlobal.java":'''package android.view;import java.util.*;public final class WindowManagerGlobal {
 private static final WindowManagerGlobal INSTANCE=new WindowManagerGlobal();private final List<View> roots=new ArrayList<>();
 public static WindowManagerGlobal getInstance(){return INSTANCE;}public ArrayList<View> getWindowViews(){return new ArrayList<>(roots);}
 public void fixtureAdd(View root){if(!roots.contains(root))roots.add(root);}public void fixtureRemove(View root){roots.remove(root);}
 }''',
 "android/view/WindowManagerImpl.java":'''package android.view;import fixture.Hooks;public final class WindowManagerImpl {
 private final Window mParentWindow;public boolean fixtureDeferAttach;public RuntimeException fixtureAddFailure,fixtureRemoveFailure;
 public WindowManagerImpl(Window parent){mParentWindow=parent;} public void fixtureAttach(View root){root.setWindowToken(new android.os.Binder());}
 public void addView(View view,ViewGroup.LayoutParams params){try{var method=WindowManagerImpl.class.getDeclaredMethod("addView",View.class,ViewGroup.LayoutParams.class);Hooks.invoke(Hooks.installed.get(method),method,this,new Object[]{view,params},a->{if(fixtureAddFailure!=null)throw fixtureAddFailure;((View)a[0]).setLayoutParams((ViewGroup.LayoutParams)a[1]);if(!fixtureDeferAttach)((View)a[0]).setWindowToken(new android.os.Binder());WindowManagerGlobal.getInstance().fixtureAdd((View)a[0]);return null;});}catch(Throwable failure){Hooks.fail(failure);}}
 public void removeView(View view){remove("removeView",view);}public void removeViewImmediate(View view){remove("removeViewImmediate",view);}
 private void remove(String name,View view){Hooks.call(WindowManagerImpl.class,name,View.class,this,view,a->{if(fixtureRemoveFailure!=null)throw fixtureRemoveFailure;((View)a[0]).setWindowToken(null);WindowManagerGlobal.getInstance().fixtureRemove((View)a[0]);return null;});}
}''',
"th5/b.java":'''package th5;public class b extends android.graphics.drawable.Drawable {
 public final android.graphics.Paint d=new android.graphics.Paint();
 public void setColorFilter(android.graphics.ColorFilter filter){d.setColorFilter(filter);}
 public void setAlpha(int alpha){d.setAlpha(alpha);}
}''',
"th5/d.java":"package th5;public class d extends b {}",
"android/widget/LinearLayout.java":"package android.widget; public class LinearLayout extends android.view.ViewGroup {public LinearLayout(android.content.Context c){super(c);}}",
"android/widget/RelativeLayout.java":"package android.widget; public class RelativeLayout extends android.view.ViewGroup {public RelativeLayout(android.content.Context c){super(c);}}",
"com/tencent/mm/wallet_core/keyboard/WcPayKeyboard.java":"""package com.tencent.mm.wallet_core.keyboard; import android.content.Context; import android.graphics.drawable.ColorDrawable; import android.widget.LinearLayout; import android.view.View; import fixture.Hooks; public class WcPayKeyboard extends LinearLayout { public final LinearLayout w; public WcPayKeyboard(Context c){super(c);w=new LinearLayout(c);w.setBackground(new ColorDrawable(0xfff7f7f7));w.setVisibility(View.GONE);addView(w);} public void u(){Hooks.call0(WcPayKeyboard.class,\"u\",this,a->{setVisibility(View.VISIBLE);w.setVisibility(View.GONE);return null;});} public void v(){Hooks.call0(WcPayKeyboard.class,\"v\",this,a->{setVisibility(View.VISIBLE);w.setVisibility(View.VISIBLE);return null;});} }""",
"android/animation/Animator.java":"package android.animation; public class Animator {}",
"android/view/animation/Animation.java":"package android.view.animation; public class Animation {}",
"gy5/g.java":"package gy5; public class g {public final com.tencent.mm.wallet_core.keyboard.WcPayKeyboard e; public g(com.tencent.mm.wallet_core.keyboard.WcPayKeyboard keyboard){e=keyboard;}}",
  "gy5/g.java":"package gy5; public class g {public final com.tencent.mm.wallet_core.keyboard.WcPayKeyboard e; public g(com.tencent.mm.wallet_core.keyboard.WcPayKeyboard keyboard){e=keyboard;}}",
  "gy5/e.java":"package gy5; import android.animation.Animator; import android.view.View; import fixture.Hooks; public class e {public final g d; public e(g bridge){d=bridge;} public void onAnimationStart(Animator animator){try{var m=e.class.getDeclaredMethod(\"onAnimationStart\",Animator.class);Hooks.invoke(Hooks.installed.get(m),m,this,new Object[]{animator},a->{d.e.w.setVisibility(View.VISIBLE);return null;});}catch(Throwable failure){Hooks.fail(failure);}}}",
  "gy5/j.java":"package gy5; import android.view.View; import android.view.animation.Animation; import fixture.Hooks; public class j {public final com.tencent.mm.wallet_core.keyboard.WcPayKeyboard b; public j(com.tencent.mm.wallet_core.keyboard.WcPayKeyboard keyboard){b=keyboard;} public void onAnimationStart(Animation animation){try{var m=j.class.getDeclaredMethod(\"onAnimationStart\",Animation.class);Hooks.invoke(Hooks.installed.get(m),m,this,new Object[]{animation},a->{b.w.setVisibility(View.VISIBLE);return null;});}catch(Throwable failure){Hooks.fail(failure);}}}",
 "com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java":'''package com.tencent.mm.pluginsdk.ui.chat;
public class ChatFooter extends android.widget.FrameLayout {
 public android.widget.Button button;
 public AppPanel h;
 public ChatFooter(android.content.Context c){super(c);button=new android.widget.Button(c);button.setId(0x7f0a7199);addView(button);h=new AppPanel(c);h.setId(0x7f0a0ef2);h.setBackground(new android.graphics.drawable.ColorDrawable(0xffededed));h.setVisibility(android.view.View.GONE);addView(h);}
 public void setAppPanelVisible(int visibility){try{var method=ChatFooter.class.getDeclaredMethod("setAppPanelVisible",int.class);fixture.Hooks.invoke(fixture.Hooks.installed.get(method),method,this,new Object[]{visibility},args->{if(h!=null)h.setVisibility((Integer)args[0]);return null;});}catch(Throwable failure){fixture.Hooks.fail(failure);}}
}''',
"com/tencent/mm/pluginsdk/ui/chat/AppPanel.java":"package com.tencent.mm.pluginsdk.ui.chat; public class AppPanel extends android.widget.LinearLayout { public AppPanel(android.content.Context c){super(c);} }",
"com/tencent/mm/pluginsdk/ui/ChatFooterPanel.java":'''package com.tencent.mm.pluginsdk.ui;
import fixture.Hooks;
public abstract class ChatFooterPanel extends android.widget.LinearLayout {
 public ChatFooterPanel(android.content.Context c){super(c);}
 @Override public void setVisibility(int visibility){try{var method=ChatFooterPanel.class.getDeclaredMethod("setVisibility",int.class);Hooks.invoke(Hooks.installed.get(method),method,this,new Object[]{visibility},args->{super.setVisibility((Integer)args[0]);return null;});}catch(Throwable failure){Hooks.fail(failure);}}
}''',
"com/tencent/mm/api/SmileyPanel.java":"package com.tencent.mm.api; public abstract class SmileyPanel extends com.tencent.mm.pluginsdk.ui.ChatFooterPanel { public SmileyPanel(android.content.Context c){super(c);} }",
"com/tencent/mm/view/SmileyPanelImpl.java":"package com.tencent.mm.view; public class SmileyPanelImpl extends com.tencent.mm.api.SmileyPanel { public SmileyPanelImpl(android.content.Context c){super(c);} @Override public void setVisibility(int visibility){super.setVisibility(visibility);} }",
"com/tencent/mm/pluginsdk/ui/tools/ChattingRecyclerView.java":'''
package com.tencent.mm.pluginsdk.ui.tools;
 import fixture.Hooks;
 public class ChattingRecyclerView extends android.view.ViewGroup {
  public Runnable nativeLayout = () -> {};
  public ChattingRecyclerView(android.content.Context c){super(c);}
  public void onLayout(boolean changed,int l,int t,int r,int b){
   try {
    var m=ChattingRecyclerView.class.getDeclaredMethod("onLayout",boolean.class,int.class,int.class,int.class,int.class);
    Hooks.invoke(Hooks.installed.get(m),m,this,new Object[]{changed,l,t,r,b},args->{nativeLayout.run();return null;});
   } catch(Throwable error){Hooks.fail(error);}
  }
 }''',
"android/widget/TextView.java":'''package android.widget;import android.content.Context;import android.content.res.ColorStateList;import fixture.Hooks;public class TextView extends android.view.View {
 private ColorStateList text=ColorStateList.valueOf(0xff000000),hint=ColorStateList.valueOf(0xff999999),link=ColorStateList.valueOf(0xff576b95),compound;public boolean failText;
 public TextView(Context c){super(c);} public android.text.method.MovementMethod getMovementMethod(){return null;}
  public ColorStateList getLinkTextColors(){return link;}public void setLinkTextColor(int color){Hooks.call(TextView.class,"setLinkTextColor",int.class,this,color,a->{link=ColorStateList.valueOf((Integer)a[0]);return null;});}
  public void setLinkTextColor(ColorStateList value){Hooks.call(TextView.class,"setLinkTextColor",ColorStateList.class,this,value,a->{link=(ColorStateList)a[0];return null;});}
  public ColorStateList getCompoundDrawableTintList(){return compound;}public void setCompoundDrawableTintList(ColorStateList value){Hooks.call(TextView.class,"setCompoundDrawableTintList",ColorStateList.class,this,value,a->{compound=(ColorStateList)a[0];return null;});}
  public ColorStateList getTextColors(){return text;}public ColorStateList getHintTextColors(){return hint;}
 public void setTextColor(int c){Hooks.call(TextView.class,"setTextColor",int.class,this,c,a->{if(failText)throw new IllegalStateException("text fixture failure");text=ColorStateList.valueOf((Integer)a[0]);return null;});}
 public void setTextColor(ColorStateList c){Hooks.call(TextView.class,"setTextColor",ColorStateList.class,this,c,a->{if(failText)throw new IllegalStateException("text fixture failure");text=(ColorStateList)a[0];return null;});}
 public void setHintTextColor(int c){Hooks.call(TextView.class,"setHintTextColor",int.class,this,c,a->{hint=ColorStateList.valueOf((Integer)a[0]);return null;});}
 public void setHintTextColor(ColorStateList c){Hooks.call(TextView.class,"setHintTextColor",ColorStateList.class,this,c,a->{hint=(ColorStateList)a[0];return null;});}
}''',
"android/widget/ImageView.java":'''package android.widget;import android.content.Context;import android.content.res.ColorStateList;import android.graphics.Bitmap;import android.graphics.drawable.Drawable;import fixture.Hooks;public class ImageView extends android.view.View {
   public void setImageResource(int id){Hooks.call(ImageView.class,"setImageResource",int.class,this,id,a->{drawable=getResources().getDrawable((Integer)a[0]);imageCalls++;return null;});}
 private ColorStateList tint;private Drawable drawable;private Bitmap bitmap;public int tintCalls,imageCalls;public ImageView(Context c){super(c);}public ColorStateList getImageTintList(){return tint;}public void setImageTintList(ColorStateList c){Hooks.call(ImageView.class,"setImageTintList",ColorStateList.class,this,c,a->{tint=(ColorStateList)a[0];tintCalls++;return null;});}
  public boolean fixtureFailImageAfterWrite; public Drawable getDrawable(){return drawable;}public void setImageDrawable(Drawable value){Hooks.call(ImageView.class,"setImageDrawable",Drawable.class,this,value,a->{if(drawable!=null)drawable.setCallback(null);drawable=(Drawable)a[0];if(drawable!=null)drawable.setCallback(this);imageCalls++;if(fixtureFailImageAfterWrite)throw new IllegalStateException("partial image write");return null;});}
  public void setImageBitmap(Bitmap value){Hooks.call(ImageView.class,"setImageBitmap",Bitmap.class,this,value,a->{bitmap=(Bitmap)a[0];drawable=bitmap==null?null:new android.graphics.drawable.BitmapDrawable();imageCalls++;return null;});}public Bitmap getImageBitmap(){return bitmap;}
}''',
 "android/widget/Button.java":"package android.widget;public class Button extends TextView {public Button(android.content.Context c){super(c);}}",
 "android/widget/CompoundButton.java":'''package android.widget;import android.content.Context;import android.content.res.ColorStateList;import fixture.Hooks;public class CompoundButton extends TextView {
 private ColorStateList tint;public CompoundButton(Context c){super(c);}public ColorStateList getButtonTintList(){return tint;}public void setButtonTintList(ColorStateList c){Hooks.call(CompoundButton.class,"setButtonTintList",ColorStateList.class,this,c,a->{tint=(ColorStateList)a[0];return null;});}
}''',
"android/widget/ProgressBar.java":'''package android.widget;import android.content.Context;import android.content.res.ColorStateList;import fixture.Hooks;public class ProgressBar extends android.view.View {
  private ColorStateList indeterminate; public ColorStateList getIndeterminateTintList(){return indeterminate;} public void setIndeterminateTintList(ColorStateList value){Hooks.call(ProgressBar.class,"setIndeterminateTintList",ColorStateList.class,this,value,a->{indeterminate=(ColorStateList)a[0];return null;});}
 private ColorStateList tint,background;public ProgressBar(Context c){super(c);}public ColorStateList getProgressTintList(){return tint;}public ColorStateList getProgressBackgroundTintList(){return background;}
 public void setProgressTintList(ColorStateList c){Hooks.call(ProgressBar.class,"setProgressTintList",ColorStateList.class,this,c,a->{tint=(ColorStateList)a[0];return null;});}
 public void setProgressBackgroundTintList(ColorStateList c){Hooks.call(ProgressBar.class,"setProgressBackgroundTintList",ColorStateList.class,this,c,a->{background=(ColorStateList)a[0];return null;});}
}''',
"android/widget/SeekBar.java":'''package android.widget;import android.content.Context;import android.content.res.ColorStateList;import fixture.Hooks;public class SeekBar extends ProgressBar {
 private ColorStateList thumb;public SeekBar(Context c){super(c);}public ColorStateList getThumbTintList(){return thumb;}public void setThumbTintList(ColorStateList c){Hooks.call(SeekBar.class,"setThumbTintList",ColorStateList.class,this,c,a->{thumb=(ColorStateList)a[0];return null;});}
}''',
"android/widget/Switch.java":'''package android.widget;import android.content.Context;import android.content.res.ColorStateList;import fixture.Hooks;public class Switch extends CompoundButton {
 private ColorStateList thumb,track;public Switch(Context c){super(c);}public ColorStateList getThumbTintList(){return thumb;}public ColorStateList getTrackTintList(){return track;}
 public void setThumbTintList(ColorStateList c){Hooks.call(Switch.class,"setThumbTintList",ColorStateList.class,this,c,a->{thumb=(ColorStateList)a[0];return null;});}
 public void setTrackTintList(ColorStateList c){Hooks.call(Switch.class,"setTrackTintList",ColorStateList.class,this,c,a->{track=(ColorStateList)a[0];return null;});}
}''',
}
for package, kind in [("groupbar", "GroupBar"), ("home", "HomeExtension"), ("sidepanel", "Panel")]:
    SOURCES[f"com/nice/mm/runtime/host/{package}/{kind}Surface.java"] = f'''package com.nice.mm.runtime.host.{package};
public final class {kind}Surface {{ public interface Root {{}} public static boolean contains(android.view.View v){{while(v!=null){{if(v instanceof Root)return true;v=v.getParent() instanceof android.view.View parent?parent:null;}}return false;}} }}'''

SOURCES["com/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout.java"] = '''package com.tencent.mm.ui.statusbar; public class DrawStatusBarFrameLayout extends android.view.ViewGroup {public static boolean v=true;private int i=0xffededed,h=24,m;private boolean n;private android.graphics.Paint g=new android.graphics.Paint();public int original=0xffededed;public DrawStatusBarFrameLayout(android.content.Context c){super(c);}public void T(int color,boolean foreground,boolean overlay){try{var m=DrawStatusBarFrameLayout.class.getDeclaredMethod("T",int.class,boolean.class,boolean.class);fixture.Hooks.invoke(fixture.Hooks.installed.get(m),m,this,new Object[]{color,foreground,overlay},a->{original=(Integer)a[0];i=original;n=(Boolean)a[1];return null;});}catch(Throwable t){if(t instanceof RuntimeException e)throw e;if(t instanceof Error e)throw e;throw new RuntimeException(t);}}public int backgroundColor(){return i;}public boolean foregroundMode(){return n;}}'''
SOURCES["com/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout.java"] = """package com.tencent.mm.ui.widget;
public class EdgeToEdgeWrapperLayout extends com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout {
 private int C=0xffededed; public int y=24,z,A; private e3.d B=new e3.d(); public EdgeToEdgeWrapperLayout(android.content.Context c){super(c);}
 public int navigationColor(){return C;} public void fixtureInsets(int left,int right){B.a=left;B.c=right;}
 public void setNavigationBarBackgroundColor(int color){fixture.Hooks.call(EdgeToEdgeWrapperLayout.class,"setNavigationBarBackgroundColor",int.class,this,color,a->{C=(Integer)a[0];return null;});}
}"""

# Reuse the independently verified Android drawable API doubles, preserving the host,
# Intent int[] transport and all Monet fixture counters above. No production substitution.
import importlib.util as _importlib
from pathlib import Path as _Path
_spec = _importlib.spec_from_file_location("nice_drawable_api_doubles", _Path(__file__).parents[1] / "monet_drawables/platform.py")
_drawable_platform = _importlib.module_from_spec(_spec)
_spec.loader.exec_module(_drawable_platform)
for _name, _source in _drawable_platform.SOURCES.items():
    if (_name.startswith("android/graphics/drawable/") and not _name.endswith("BitmapDrawable.java")) or _name in ("android/graphics/Rect.java", "android/util/StateSet.java"):
        SOURCES[_name] = _source
_d = "android/graphics/drawable/Drawable.java"
SOURCES[_d] = SOURCES[_d].replace("public void setBounds(Rect value) { bounds = new Rect(value); }", "public void setBounds(Rect value) { Rect old = bounds; bounds = new Rect(value); if (old.left != bounds.left || old.top != bounds.top || old.right != bounds.right || old.bottom != bounds.bottom) onBoundsChange(bounds); } protected void onBoundsChange(Rect value) {}")
SOURCES[_d] = SOURCES[_d].replace("public abstract Drawable newDrawable();", "public Drawable newDrawable() { return newDrawable(null); } public Drawable newDrawable(android.content.res.Resources resources) { return newDrawable(); }")
SOURCES[_d] = SOURCES[_d].replace("public void invalidateSelf() { if (callback != null) callback.invalidateDrawable(this); }", "public boolean fixtureFailInvalidation; public void invalidateSelf() { fixture.Hooks.call0(Drawable.class, \"invalidateSelf\", this, args -> { if(fixtureFailInvalidation)throw new IllegalStateException(\"drawable invalidation fixture failure\"); if(callback != null) callback.invalidateDrawable(this); return null; }); }")
SOURCES[_d] = SOURCES[_d].replace("private ColorFilter filter;", "private ColorFilter filter; private android.content.res.ColorStateList tint; public void setTintList(android.content.res.ColorStateList value) { tint=value; invalidateSelf(); } public android.content.res.ColorStateList getTintList() { return tint; }")
_c = "android/graphics/drawable/ColorDrawable.java"
SOURCES[_c] = SOURCES[_c].replace("public class ColorDrawable extends Drawable {", "public class ColorDrawable extends Drawable { public boolean fixtureFailColor;")
SOURCES[_c] = SOURCES[_c].replace("public void setColor(int color) {", "public void setColor(int color) { if(fixtureFailColor)throw new IllegalStateException(\"color setter fixture failure\");")
_g = "android/graphics/drawable/GradientDrawable.java"
SOURCES[_g] = SOURCES[_g].replace("public class GradientDrawable extends Drawable {", "public class GradientDrawable extends Drawable { public static final int RECTANGLE=0; public int getShape(){return RECTANGLE;} public float[] getCornerRadii(){return null;} public float getCornerRadius(){return mGradientState.radius;} public void setCornerRadius(float value){mGradientState.radius=value;} public void setColor(int color){setColor(ColorStateList.valueOf(color));} public int[] getColors(){if(mGradientState.mGradientColors==null)return null; int[] colors=new int[mGradientState.mGradientColors.length]; for(int i=0;i<colors.length;i++)colors[i]=mGradientState.mGradientColors[i].getDefaultColor();return colors;} public void setColors(int[] colors){ColorStateList[] list=new ColorStateList[colors.length];for(int i=0;i<colors.length;i++)list[i]=ColorStateList.valueOf(colors[i]);setTestStops(list,null);}")
SOURCES["android/graphics/drawable/VectorDrawable.java"] = "package android.graphics.drawable;public class VectorDrawable extends Drawable {public ConstantState getConstantState(){return new ConstantState(){public Drawable newDrawable(){return new VectorDrawable();}};}}"
SOURCES["android/text/method/MovementMethod.java"] = "package android.text.method;public interface MovementMethod {}"
SOURCES["com/nice/mm/runtime/host/groupbar/GroupBarServices.java"] = "package com.nice.mm.runtime.host.groupbar;public class GroupBarServices {public static void refreshTheme(){}}"
SOURCES["com/nice/mm/runtime/host/home/HomeServices.java"] = "package com.nice.mm.runtime.host.home;public class HomeServices {public static void refreshTheme(){}}"
SOURCES["com/nice/mm/runtime/host/sidepanel/PanelServices.java"] = "package com.nice.mm.runtime.host.sidepanel;public class PanelServices {public static void refreshTheme(){}}"

SOURCES["e3/d.java"] = "package e3; public final class d {public int a,c;}"

SOURCES["kw5/g.java"] = """package kw5;
import android.content.Context;
import android.view.View;
import android.graphics.drawable.Drawable;
public final class g {
    public Drawable cached;
    public final Drawable r(Context context, View view, String attribute, String name, int id) {
        try {
            var method = g.class.getDeclaredMethod("r", Context.class, View.class, String.class, String.class, int.class);
            return (Drawable) fixture.Hooks.invoke(fixture.Hooks.installed.get(method), method, this,
                    new Object[]{context, view, attribute, name, id}, args -> cached.getConstantState().newDrawable());
        } catch (Throwable failure) { return (Drawable) fixture.Hooks.fail(failure); }
    }
}
"""

SOURCES["android/widget/FrameLayout.java"] = '''package android.widget; public class FrameLayout extends android.view.ViewGroup { public FrameLayout(android.content.Context context) {super(context);} }'''

SOURCES["com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java"] = "package com.tencent.mm.pluginsdk.ui.chat; public class ChattingUILayout extends android.view.ViewGroup { public ChattingUILayout(android.content.Context c){super(c);} }"

# Color/filter state propagation follows AOSP16 rather than a generic Drawable field.
_background_spec = _importlib.spec_from_file_location("nice_native_background_doubles", _Path(__file__).with_name("native_backgrounds.py"))
_background_platform = _importlib.module_from_spec(_background_spec)
_background_spec.loader.exec_module(_background_platform)
_background_platform.upgrade(SOURCES)
_attach_spec = _importlib.spec_from_file_location("nice_native_attach_doubles", _Path(__file__).with_name("native_attach.py"))
_attach_platform = _importlib.module_from_spec(_attach_spec)
_attach_spec.loader.exec_module(_attach_platform)
_attach_platform.upgrade(SOURCES)

# Minimal native View/TextView APIs for edit-menu identity, feedback and click regressions.
# These operate only in the JVM doubles; no Android menu or text-editing implementation is simulated.
_view = "android/view/View.java"
_view_api = "public interface OnLayoutChangeListener"
assert _view_api in SOURCES[_view]
SOURCES[_view] = SOURCES[_view].replace(_view_api, """private Object unkeyedTag;
 public Object getTag(){return unkeyedTag;} public void setTag(Object value){unkeyedTag=value;}
 public interface OnClickListener {void onClick(View view);}
 private OnClickListener click; private boolean pressed;
 public void setOnClickListener(OnClickListener value){click=value;}
 public boolean performClick(){if(click==null)return false;click.onClick(this);return true;}
 public boolean isPressed(){return pressed;}
 public void setPressed(boolean value){pressed=value;if(background!=null)background.setState(getDrawableState());invalidate();}
 public interface OnLayoutChangeListener""")
_state_api = "public int[] getDrawableState(){return new int[]{enabled?16842910:-16842910};}"
assert _state_api in SOURCES[_view]
SOURCES[_view] = SOURCES[_view].replace(_state_api,
    "public int[] getDrawableState(){return pressed?new int[]{enabled?16842910:-16842910,16842919}:new int[]{enabled?16842910:-16842910};}")
_textview = "android/widget/TextView.java"
_text_api = "public TextView(Context c){super(c);}"
assert _text_api in SOURCES[_textview]
SOURCES[_textview] = SOURCES[_textview].replace(_text_api,
    "private CharSequence content=\"\";public void setText(CharSequence value){content=value;}public CharSequence getText(){return content;}" + _text_api)

# Exact 3180 XML-constructor declaration. Attribute resolution and ART remain explicit doubles.
SOURCES["android/util/AttributeSet.java"] = """package android.util;public interface AttributeSet {int getAttributeResourceValue(String namespace,String name,int fallback);}"""
SOURCES["fixture/XmlBubbleAttributes.java"] = """package fixture;
public final class XmlBubbleAttributes implements android.util.AttributeSet {
 public final int resource,viewId;public final android.graphics.drawable.Drawable drawable;
 public XmlBubbleAttributes(int resource,int viewId,android.graphics.drawable.Drawable drawable){this.resource=resource;this.viewId=viewId;this.drawable=drawable;}
 public int getAttributeResourceValue(String namespace,String name,int fallback){if(!namespace.equals("http://schemas.android.com/apk/res/android"))return fallback;return name.equals("background")?resource:name.equals("id")?viewId:fallback;}
}"""
SOURCES["com/tencent/mm/ui/widget/MMNeat7extView.java"] = """package com.tencent.mm.ui.widget;
public class MMNeat7extView extends com.tencent.neattextview.textview.view.NeatTextView {
 public MMNeat7extView(android.content.Context c){super(c);}
 public MMNeat7extView(android.content.Context c,android.util.AttributeSet attrs){super(c);
  try{var ctor=MMNeat7extView.class.getDeclaredConstructor(android.content.Context.class,android.util.AttributeSet.class);
   fixture.Hooks.invoke(fixture.Hooks.installed.get(ctor),ctor,this,new Object[]{c,attrs},args->{
    if(attrs instanceof fixture.XmlBubbleAttributes xml){setId(xml.viewId);setBackground(xml.drawable);}return null;});
  }catch(Throwable failure){fixture.Hooks.fail(failure);}
 }
}
"""
