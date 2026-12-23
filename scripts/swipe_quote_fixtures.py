"""Retained 3180 declarations with explicit test-only Android/host bodies for swipe checks."""

def extend(fixtures):
    result = dict(fixtures)
    result['android/app/Application.java'] = result['android/app/Application.java'].replace(
        'private final java.util.Set<ActivityLifecycleCallbacks> callbacks=new java.util.HashSet<>();',
        'public final java.util.Set<ActivityLifecycleCallbacks> lifecycle=new java.util.concurrent.CopyOnWriteArraySet<>();public boolean failUnregister;').replace('callbacks.', 'lifecycle.').replace('unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){', 'unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){if(failUnregister)throw new IllegalStateException("fixture unregister");').replace('Application extends android.content.Context {', 'Application extends android.content.ContextWrapper {public Application(){super(new android.content.Context());}')
    result['android/app/Activity.java'] = result['android/app/Activity.java'].replace('private CharSequence title="";',
        'public static final int RESULT_OK=-1;public boolean finished;public void finish(){finished=true;}public void setResult(int code,android.content.Intent data){}private CharSequence title="";')
    result['android/content/Intent.java'] = result['android/content/Intent.java'].replace(
        'private android.os.Bundle extras=', 'public String className;private final java.util.Map<String,Object> values=new java.util.HashMap<>();private android.os.Bundle extras=').replace(
        'setClassName(String owner,String name){return this;}', 'setClassName(String owner,String name){className=name;return this;}').replace(
        'public String getStringExtra', '''public Intent putExtra(String key,boolean value){values.put(key,value);return this;}
 public Intent putExtra(String key,int value){values.put(key,value);return this;}public Intent putExtra(String key,long value){values.put(key,value);return this;}
 public boolean getBooleanExtra(String key,boolean fallback){return values.containsKey(key)?(boolean)values.get(key):fallback;}
 public int getIntExtra(String key,int fallback){return values.containsKey(key)?(int)values.get(key):fallback;}
 public long getLongExtra(String key,long fallback){return values.containsKey(key)?(long)values.get(key):fallback;}
 public Intent putStringArrayListExtra(String key,java.util.ArrayList<String> value){values.put(key,value);return this;}
 public String getStringExtra''')
    result['com/tencent/mm/storage/e9.java'] = result['com/tencent/mm/storage/e9.java'].replace('public class e9 {', 'public class e9 {public String field_imgPath="";')
    result['com/tencent/mm/storage/f9.java'] = result['com/tencent/mm/storage/f9.java'].replace('public class f9 {',
        '''public class f9 {public static e9 byServerId;
 public e9 O3(String talker,long id){if(byServerId!=null && (!talker.equals("room@chatroom") || id!=103))
 throw new AssertionError("Expected server ID lookup in the source chat");return byServerId;}''')
    result['androidx/recyclerview/widget/RecyclerView.java'] = '''package androidx.recyclerview.widget;
 public class RecyclerView extends android.view.ViewGroup {public RecyclerView(android.content.Context c){super(c);}
 public boolean onInterceptTouchEvent(android.view.MotionEvent e){return false;}public boolean onTouchEvent(android.view.MotionEvent e){return false;}}'''
    result['p95/i.java'] = 'package p95;public class i {}'
    # Retained 3180 declares V1 but neither legacy setLastQuoteMsgInfo nor setLastQuoteMsgId.
    # Legacy setters are isolated in SwipeQuoteChecks.LegacyQuoteFooter instead.
    result['com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;
 public class ChatFooter extends android.view.View {public ChatFooter(android.content.Context c){super(c);}
 public long quote;public void onAttachedToWindow(){}public void onDetachedFromWindow(){}public void V1(String talker,long id,p95.i info){quote=id;}
 public void setMsgQuoteRlVisibility(int value){}public void setMode(int value){}public void U0(boolean value){}public void setToSendTextColor(boolean value){}
 }'''
    result['com/tencent/mm/ui/transmit/MsgRetransmitUI.java'] = 'package com.tencent.mm.ui.transmit;public class MsgRetransmitUI extends android.app.Activity {public void i7(String value){}}'
    result['com/tencent/mm/ui/chatting/ChattingUIFragment.java'] = '''package com.tencent.mm.ui.chatting;
 public class ChattingUIFragment {public String talker="room@chatroom";public String getStringExtra(String key){return talker;}public void a1(){}public void c1(){}}'''
    result['l51/l0.java'] = '''package l51;public class l0 {public static String image="";
 public String C2(com.tencent.mm.storage.e9 message){return message.field_msgId==91?image:"";}}'''
    result['l51/b1.java'] = 'package l51;public class b1 {public static l0 ej(){return new l0();}}'
    result['rn3/u0.java'] = 'package rn3;public interface u0 {}'
    result['wb0/b.java'] = '''package wb0;public class b implements rn3.u0 {public static String voicePath="";public static boolean voicePathFails;public String Dj(com.tencent.mm.storage.e9 message,String name,boolean write){if(write)throw new AssertionError("Read only");if(voicePathFails)throw new IllegalStateException("Path fixture");return voicePath;}
 public static String imagePath="";public String tj(String token,boolean original){return original && token.equals("test-image")?imagePath:"";}}'''
    result['ab5/q.java'] = 'package ab5;public interface q {}'
    result['qi0/d.java'] = 'package qi0;public class d implements ab5.q {public static String videoPath="";public String kj(String token){return videoPath;}}'
    # Preserve the payment/media fixture's real declared methods when sharing this graph.
    if 'com/tencent/mm/vfs/z6.java' not in result:
        result['com/tencent/mm/vfs/z6.java'] = '''package com.tencent.mm.vfs;public class z6 {
 public static java.io.InputStream E(String path){return null;}}'''
    else:
        # The picture token is a lookup key, not a readable virtual file.
        result['com/tencent/mm/vfs/z6.java'] = result['com/tencent/mm/vfs/z6.java'].replace(
            'InputStream E(String p){', 'InputStream E(String p){if("test-image".equals(p))return null;')
    result['v61/c1.java'] = 'package v61;public class c1 {public android.content.ContentValues b(){return new android.content.ContentValues();}}'
    info = 'android/content/pm/PackageInfo.java'
    if 'String versionName' not in result[info]:
        result[info] = result[info].replace('public class PackageInfo {',
                                            'public class PackageInfo {public String versionName="8.0.78";')
    result['android/view/MotionEvent.java'] = '''package android.view;public class MotionEvent {
 public static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;private final int action;private final long time;private final float x,y;
 public MotionEvent(int action,long time,float x,float y){this.action=action;this.time=time;this.x=x;this.y=y;}
 public int getActionMasked(){return action;}public long getEventTime(){return time;}public float getX(){return x;}public float getY(){return y;}public float getRawX(){return x;}public float getRawY(){return y;}}
'''
    result['com/tencent/mm/pluginsdk/ui/tools/ChattingRecyclerView.java'] = """package com.tencent.mm.pluginsdk.ui.tools;
 public class ChattingRecyclerView extends androidx.recyclerview.widget.RecyclerView {public ChattingRecyclerView(android.content.Context c){super(c);}}"""
    result['android/animation/Animator.java'] = """package android.animation;
 public abstract class Animator {
  public interface AnimatorListener {void onAnimationEnd(Animator a);}
  private final java.util.List<AnimatorListener> listeners=new java.util.ArrayList<>();
  public void addListener(AnimatorListener listener){listeners.add(listener);}
  protected void end(){for(var listener:listeners)listener.onAnimationEnd(this);}
  public abstract void cancel();
 }"""
    result['android/animation/AnimatorListenerAdapter.java'] = """package android.animation;
 public abstract class AnimatorListenerAdapter implements Animator.AnimatorListener {public void onAnimationEnd(Animator a){}}
 """
    result['android/animation/ValueAnimator.java'] = """package android.animation;
 public final class ValueAnimator extends Animator {
  public interface AnimatorUpdateListener {void onAnimationUpdate(ValueAnimator frame);}
  public static boolean fixtureManual;
  private static final java.util.List<ValueAnimator> running=new java.util.ArrayList<>();
  private AnimatorUpdateListener update;
  private float fraction;
  public static ValueAnimator ofFloat(float... values){return new ValueAnimator();}
  public ValueAnimator setDuration(long value){return this;}
  public void addUpdateListener(AnimatorUpdateListener listener){update=listener;}
  public float getAnimatedFraction(){return fraction;}
  public boolean isStarted(){return running.contains(this);}
  public void setCurrentFraction(float value){fraction=value;if(update!=null)update.onAnimationUpdate(this);}
  @Override public void end(){running.remove(this);super.end();}
  public void start(){running.add(this);if(!fixtureManual)fixtureFrame(1f);}
  public static void fixtureFrame(float fraction){
   for(var animator:java.util.List.copyOf(running)){
    animator.fraction=fraction;if(animator.update!=null)animator.update.onAnimationUpdate(animator);
    if(fraction>=1f&&running.remove(animator))animator.end();
   }
  }
  public void cancel(){if(running.remove(this))end();}
 }"""
    result['android/view/ViewPropertyAnimator.java'] = '''package android.view;public class ViewPropertyAnimator {
 private final View view;public ViewPropertyAnimator(View view){this.view=view;}public void cancel(){}public ViewPropertyAnimator translationX(float value){view.setTranslationX(value);return this;}
 public ViewPropertyAnimator alpha(float value){view.setAlpha(value);return this;}public ViewPropertyAnimator setDuration(long value){return this;}public ViewPropertyAnimator withEndAction(Runnable action){action.run();return this;}public void start(){}}
'''
    result['android/view/View.java'] = result['android/view/View.java'].replace('public class View implements ViewParent {', '''public class View implements ViewParent {
 private float elevation;
 public void setElevation(float value){elevation=value;}
 public float getElevation(){return elevation;}
 public ViewPropertyAnimator animate(){return new ViewPropertyAnimator(this);}public boolean performHapticFeedback(int value){return true;}
 public void requestDisallowInterceptTouchEvent(boolean value){}public View getRootView(){View root=this;while(root.getParent() instanceof View p)root=p;return root;}
 public boolean isFocusableInTouchMode(){return true;}public void setFocusableInTouchMode(boolean value){}public boolean requestFocusFromTouch(){return true;}
 public boolean requestFocus(){return true;}public boolean hasFocus(){return true;}
''')
    result['android/view/ViewParent.java'] = 'package android.view;public interface ViewParent {default void requestDisallowInterceptTouchEvent(boolean value){}}'
    result['android/content/Context.java'] = result['android/content/Context.java'].replace('public class Context {', 'public class Context {public <T>T getSystemService(Class<T> type){return null;}')
    result['android/view/inputmethod/InputMethodManager.java'] = 'package android.view.inputmethod;public class InputMethodManager {public boolean showSoftInput(android.view.View view,int flags){return true;}}'
    result['android/widget/Toast.java'] = 'package android.widget;public class Toast {public static final int LENGTH_SHORT=0;public static Toast makeText(android.content.Context c,CharSequence s,int d){return new Toast();}public void show(){}}'
    # Match the real Android hierarchy: Kotlin's inferred Activity/Application common type is ContextWrapper.
    result['android/app/AlertDialog.java'] = """package android.app;
 public class AlertDialog implements android.content.DialogInterface {
  private final Activity activity;public android.view.View content;private boolean showing;
  private android.content.DialogInterface.OnShowListener show;private android.content.DialogInterface.OnDismissListener dismiss;
  public AlertDialog(Activity a){activity=a;}public static class Builder {private final Activity a;public Builder(android.content.Context c){a=(Activity)c;}public AlertDialog create(){return new AlertDialog(a);}}
  public void setOnShowListener(android.content.DialogInterface.OnShowListener v){show=v;}public void setOnDismissListener(android.content.DialogInterface.OnDismissListener v){dismiss=v;}
  public void setContentView(android.view.View v,android.view.ViewGroup.LayoutParams p){content=v;v.setLayoutParams(p);}public android.view.Window getWindow(){return activity.getWindow();}
  public void setCancelable(boolean v){}public void setCanceledOnTouchOutside(boolean v){}public boolean isShowing(){return showing;}
  public void show(){showing=true;if(show!=null)show.onShow(this);}public void dismiss(){showing=false;if(dismiss!=null)dismiss.onDismiss(this);}public void cancel(){dismiss();}
 }"""
    result['android/content/DialogInterface.java'] = """package android.content;public interface DialogInterface {
 void dismiss();void cancel();interface OnShowListener {void onShow(DialogInterface dialog);}interface OnDismissListener {void onDismiss(DialogInterface dialog);}}"""
    result['android/view/Window.java'] = result['android/view/Window.java'].replace('public class Window {',
        'public class Window {public void setBackgroundDrawable(android.graphics.drawable.Drawable d){}public void clearFlags(int f){}public void setLayout(int w,int h){}')
    result['android/app/Activity.java'] = result['android/app/Activity.java'].replace('super(new android.content.Context());', 'super(new android.content.Context());window.decor=new android.view.View(this);')
    result['android/widget/FrameLayout.java'] = result['android/widget/FrameLayout.java'].replace('public int gravity;', 'public int gravity;public LayoutParams(int a,int b,int g){super(a,b);gravity=g;}')
    result['android/graphics/Paint.java'] = """package android.graphics;public class Paint {
 public static final int ANTI_ALIAS_FLAG=1;public enum Style {STROKE,FILL}public enum Cap {ROUND,BUTT}public Paint(){}public Paint(int f){}
 public void setColor(int c){}public void setStyle(Style s){}public void setStrokeWidth(float v){}public void setStrokeCap(Cap c){}public void setShader(Shader s){}public Shader getShader(){return null;}}"""
    result['android/graphics/Path.java'] = 'package android.graphics;public class Path {public Path(){}public void moveTo(float a,float b){}public void cubicTo(float a,float b,float c,float d,float e,float f){}}'
    result['android/graphics/drawable/GradientDrawable.java'] = result['android/graphics/drawable/GradientDrawable.java'].replace('public class GradientDrawable extends Drawable {', 'public class GradientDrawable extends Drawable {public static final int OVAL=1;public enum Orientation {TL_BR}public GradientDrawable(){}public GradientDrawable(Orientation o,int[] c){}public void setStroke(int w,int c){}')
    result['android/graphics/drawable/ColorDrawable.java'] = 'package android.graphics.drawable;public class ColorDrawable extends Drawable {public ColorDrawable(int c){}}'
    result['android/graphics/drawable/RippleDrawable.java'] = 'package android.graphics.drawable;public class RippleDrawable extends Drawable {public RippleDrawable(android.content.res.ColorStateList c,Drawable d,Drawable m){}}'
    result['android/content/res/ColorStateList.java'] = 'package android.content.res;public class ColorStateList {private final int color;public ColorStateList(int c){color=c;}public int getDefaultColor(){return color;}public static ColorStateList valueOf(int c){return new ColorStateList(c);}}'
    result['android/graphics/Color.java'] = result['android/graphics/Color.java'].replace('public class Color {', 'public class Color {public static final int WHITE=-1;')
    result['v61/d1.java'] = """package v61;public class d1 {
 public static String lastName,recipient;public static int duration;public static volatile int removed;public static boolean failFinish,failRemove,switchBeforeFinish;public static final java.util.List<String> order=new java.util.ArrayList<>();
 public static String h(String talker,String prefix){recipient=talker;order.add("start");lastName=prefix+java.util.UUID.randomUUID();return lastName;}
 public static boolean u(String name,int value,int scene,com.tencent.mm.storage.e9 message,String source){order.add("finish");duration=value;if(switchBeforeFinish)b41.y1.current="other-account";return !failFinish;}
 public static boolean b(String name){if(failRemove)return false;order.add("remove");try{java.nio.file.Files.deleteIfExists(java.nio.file.Path.of(System.getProperty("nice.install.files"),name));}catch(Exception e){throw new AssertionError(e);}removed++;return true;}
 public static c1 k(String name){return new c1();}}"""
    result['pv/p0.java'] = 'package pv;public class p0 {public String ej(ou5.x key,String name,boolean create){v61.d1.order.add(create?"path-create":"path-read");return java.nio.file.Path.of(System.getProperty("nice.install.files"),name).toString();}}'
    result['v61/o.java'] = 'package v61;public class o extends com.tencent.mm.modelbase.m1 {public static boolean cdn;public static String name;public o(String path,int type){if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new IllegalStateException("Native timer requires Looper");cdn=false;name=path;v61.d1.order.add("normal");}public o(String path,boolean flag){if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new IllegalStateException("Native timer requires Looper");cdn=true;name=path;v61.d1.order.add("cdn");}}'
    result['ph5/n0.java'] = result['ph5/n0.java'].replace('throw new AssertionError("No host service lookup during installation");', 'if(type==rn3.u0.class)return new wb0.b();if(type==ab5.q.class)return new qi0.d();if(type==qv.h1.class)return new pv.p0();throw new AssertionError("Unselected host service");')
    result['android/os/Handler.java'] = result['android/os/Handler.java'].replace('new java.util.HashSet<>()', 'java.util.concurrent.ConcurrentHashMap.newKeySet()')
    result['android/media/MediaMetadataRetriever.java'] = 'package android.media;public class MediaMetadataRetriever {public static final int METADATA_KEY_DURATION=9;public void setDataSource(String p){}public String extractMetadata(int key){return null;}public void release(){}}'
    return result
