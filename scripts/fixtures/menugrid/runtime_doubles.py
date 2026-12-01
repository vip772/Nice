"""Small Android/3180 declarations for the actual menu-grid runtime JVM fixture.

These doubles model parent ownership, requested sizes, visibility and deterministic
measure specs. They do not model Android drawing, touch dispatch, ART or PopupWindow
implementation. Fault switches are explicit test inputs, not production fallbacks.
"""
SOURCES = {
    'android/util/DisplayMetrics.java': '''package android.util;
public class DisplayMetrics { public int widthPixels=360,heightPixels=600; public float density=1f; }
''',
    'android/content/res/Resources.java': '''package android.content.res;
public class Resources { private final android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();
public android.util.DisplayMetrics getDisplayMetrics(){return metrics;} }
''',
    'android/content/Context.java': '''package android.content;
public class Context { private final android.content.res.Resources resources=new android.content.res.Resources();
public android.content.res.Resources getResources(){return resources;}
public ClassLoader getClassLoader(){return getClass().getClassLoader();} }
''',
    'android/app/Application.java': 'package android.app; public class Application extends android.content.Context {}\n',
    'android/graphics/Rect.java': '''package android.graphics;
public class Rect { public int left,top,right,bottom; public Rect(){} public Rect(int l,int t,int r,int b){set(l,t,r,b);}
public void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}
public boolean isEmpty(){return width()<=0||height()<=0;} public int width(){return right-left;}public int height(){return bottom-top;} }
''',
    'android/os/Looper.java': '''package android.os;
public class Looper { private static final Looper MAIN=new Looper(); private static boolean main;
public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return main?MAIN:null;}
public static void setMain(boolean value){main=value;} }
''',
    'android/os/Handler.java': '''package android.os;
public class Handler { private static final java.util.List<Runnable> queued=new java.util.ArrayList<>();
public Handler(Looper ignored){} public boolean postDelayed(Runnable callback,long delay){queued.add(callback);return true;}
public void removeCallbacks(Runnable callback){queued.removeIf(value->value==callback);}
public static int pending(){return queued.size();}
public static void drain(){if(Looper.myLooper()!=Looper.getMainLooper())throw new AssertionError("Drain must run on fake main");
while(!queued.isEmpty())queued.remove(0).run();} }
''',
    'android/view/ViewParent.java': 'package android.view; public interface ViewParent {}\n',
    'android/view/View.java': '''package android.view;
public class View {
 public static final int VISIBLE=0,INVISIBLE=4,GONE=8;
 public interface OnClickListener{void onClick(View view);}
 private final android.content.Context context; ViewParent parent; private ViewGroup.LayoutParams params=new ViewGroup.LayoutParams(-2,-2);
 private int id,visibility,paddingLeft,paddingRight,paddingTop,paddingBottom,measuredWidth,measuredHeight;
 private boolean horizontal,vertical; private OnClickListener click;
 public final android.graphics.Rect window=new android.graphics.Rect(0,0,360,600);
 public ViewGroup.LayoutParams failOnParams;
 public View(android.content.Context value){context=value;}
 public android.content.Context getContext(){return context;}public android.content.res.Resources getResources(){return context.getResources();}
 public int getId(){return id;}public void setId(int value){id=value;}
 public int getVisibility(){return visibility;}public void setVisibility(int value){visibility=value;}
 public ViewParent getParent(){return parent;}
 public ViewGroup.LayoutParams getLayoutParams(){return params;}
 public void setLayoutParams(ViewGroup.LayoutParams value){if(value==failOnParams)throw new IllegalStateException("Fixture restore LayoutParams failure");params=value;}
 public void setPadding(int l,int t,int r,int b){paddingLeft=l;paddingTop=t;paddingRight=r;paddingBottom=b;}
 public int getPaddingLeft(){return paddingLeft;}public int getPaddingRight(){return paddingRight;}
 public int getPaddingTop(){return paddingTop;}public int getPaddingBottom(){return paddingBottom;}
 public int getMeasuredWidth(){return measuredWidth;}public int getMeasuredHeight(){return measuredHeight;}
 protected final void dimensions(int w,int h,int ws,int hs){measuredWidth=resolve(w,ws);measuredHeight=resolve(h,hs);}
 private int resolve(int natural,int spec){int size=MeasureSpec.getSize(spec),mode=MeasureSpec.getMode(spec);
 return mode==MeasureSpec.EXACTLY?size:mode==MeasureSpec.AT_MOST?Math.min(natural,size):natural;}
 public void measure(int ws,int hs){dimensions(params.width>=0?params.width:80,params.height>=0?params.height:40,ws,hs);}
 public void requestLayout(){}
 public void getWindowVisibleDisplayFrame(android.graphics.Rect rect){rect.set(window.left,window.top,window.right,window.bottom);}
 public boolean isHorizontalScrollBarEnabled(){return horizontal;}public void setHorizontalScrollBarEnabled(boolean value){horizontal=value;}
 public boolean isVerticalScrollBarEnabled(){return vertical;}public void setVerticalScrollBarEnabled(boolean value){vertical=value;}
 public void setOnClickListener(OnClickListener value){click=value;}public boolean performClick(){if(click==null)return false;click.onClick(this);return true;}
 @SuppressWarnings("unchecked") public <T extends View>T findViewById(int value){return id==value?(T)this:null;}
 public static final class MeasureSpec{public static final int UNSPECIFIED=0,EXACTLY=0x40000000,AT_MOST=0x80000000;
 public static int makeMeasureSpec(int size,int mode){return (size&0x3fffffff)|(mode&0xc0000000);}
 public static int getSize(int value){return value&0x3fffffff;}public static int getMode(int value){return value&0xc0000000;}}
}
''',
    'android/view/ViewGroup.java': '''package android.view;
public class ViewGroup extends View implements ViewParent {
 public static class LayoutParams {public static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;public int width,height;
 public LayoutParams(int w,int h){width=w;height=h;}public LayoutParams(LayoutParams value){width=value.width;height=value.height;}}
 private final java.util.List<View> children=new java.util.ArrayList<>();public boolean failNextAdd;
 public ViewGroup(android.content.Context context){super(context);}
 public int getChildCount(){return children.size();}public View getChildAt(int index){return children.get(index);}
 public int indexOfChild(View view){return children.indexOf(view);}
 public void addView(View view){addView(view,children.size(),view.getLayoutParams());}
 public void addView(View view,LayoutParams params){addView(view,children.size(),params);}
 public void addView(View view,int index,LayoutParams params){if(failNextAdd){failNextAdd=false;throw new IllegalStateException("Fixture attach failure");}
 if(view.parent!=null)throw new IllegalStateException("View already parented");view.setLayoutParams(params);children.add(index,view);view.parent=this;}
 public void removeView(View view){if(children.remove(view))view.parent=null;}
 public void removeAllViews(){for(View view:children)view.parent=null;children.clear();}
 @Override public <T extends View>T findViewById(int value){T self=super.findViewById(value);if(self!=null)return self;
 for(View child:children){T found=child.findViewById(value);if(found!=null)return found;}return null;}
 @Override public void measure(int ws,int hs){int w=0,h=0;
 for(View child:children)if(child.getVisibility()!=GONE){child.measure(0,0);w=Math.max(w,child.getMeasuredWidth());h=Math.max(h,child.getMeasuredHeight());}
 LayoutParams lp=getLayoutParams();dimensions(lp.width>=0?lp.width:w+getPaddingLeft()+getPaddingRight(),lp.height>=0?lp.height:h+getPaddingTop()+getPaddingBottom(),ws,hs);}
}
''',
    'android/widget/LinearLayout.java': '''package android.widget;
public class LinearLayout extends android.view.ViewGroup {
 public static final int HORIZONTAL=0,VERTICAL=1;private int orientation,gravity;
 public static class LayoutParams extends android.view.ViewGroup.LayoutParams {
 public LayoutParams(int w,int h){super(w,h);}public LayoutParams(android.view.ViewGroup.LayoutParams value){super(value);}}
 public LinearLayout(android.content.Context context){super(context);}
 public int getOrientation(){return orientation;}public void setOrientation(int value){orientation=value;}
 public int getGravity(){return gravity;}public void setGravity(int value){gravity=value;}
 @Override public void measure(int ws,int hs){int w=0,h=0;
 for(int i=0;i<getChildCount();i++){android.view.View child=getChildAt(i);if(child.getVisibility()==GONE)continue;child.measure(0,0);
 if(orientation==HORIZONTAL){w+=child.getMeasuredWidth();h=Math.max(h,child.getMeasuredHeight());}
 else {w=Math.max(w,child.getMeasuredWidth());h+=child.getMeasuredHeight();}}
 android.view.ViewGroup.LayoutParams lp=getLayoutParams();dimensions(lp.width>=0?lp.width:w+getPaddingLeft()+getPaddingRight(),lp.height>=0?lp.height:h+getPaddingTop()+getPaddingBottom(),ws,hs);}
}
''',
    'android/widget/FrameLayout.java': '''package android.widget;
public class FrameLayout extends android.view.ViewGroup {
 public static class LayoutParams extends android.view.ViewGroup.LayoutParams {public LayoutParams(int w,int h){super(w,h);}}
 public FrameLayout(android.content.Context context){super(context);} }
''',
    'android/widget/ScrollView.java': '''package android.widget;
public class ScrollView extends FrameLayout {private boolean fill;
 public ScrollView(android.content.Context context){super(context);}public boolean isFillViewport(){return fill;}public void setFillViewport(boolean value){fill=value;} }
''',
    'android/widget/PopupWindow.java': '''package android.widget;
public class PopupWindow {private android.view.View content;private int width=180,height=200;
public int nativeShows,lastX,lastY,lastGravity;public android.view.View getContentView(){return content;}
public void setContentView(android.view.View value){content=value;}public int getWidth(){return width;}public void setWidth(int value){width=value;}
public int getHeight(){return height;}public void setHeight(int value){height=value;}
public void showAtLocation(android.view.View anchor,int gravity,int x,int y){nativeShows++;lastX=x;lastY=y;lastGravity=gravity;} }
''',
    'android/view/Gravity.java': '''package android.view;public final class Gravity {
private Gravity(){}public static final int LEFT=3,TOP=48,RIGHT=5,BOTTOM=80,HORIZONTAL_GRAVITY_MASK=7,VERTICAL_GRAVITY_MASK=112;}
''',
    'android/view/Menu.java': 'package android.view;public interface Menu {int size();MenuItem getItem(int index);}\n',
    'android/view/MenuItem.java': 'package android.view;public interface MenuItem {boolean isVisible();}\n',
    'android/view/ContextMenu.java': 'package android.view;public interface ContextMenu {interface ContextMenuInfo{}}\n',
    'kj5/i4.java': '''package kj5;
public class i4 implements android.view.Menu {public final java.util.List<android.view.MenuItem> items=new java.util.ArrayList<>();
public int size(){return items.size();}public android.view.MenuItem getItem(int i){return items.get(i);} }
''',
    'kj5/f5.java': '''package kj5;public class f5 extends android.widget.PopupWindow {
@Override public void setContentView(android.view.View view){super.setContentView(view);} }
''',
    'eu5/Binding.java': 'package eu5;public interface Binding {void bind(android.view.View view,int position,android.view.MenuItem item);}\n',
    'eu5/s0.java': '''package eu5;public class s0 {public Binding t;public kj5.i4 x=new kj5.i4();public kj5.f5 m=new kj5.f5();
public android.view.View f;public boolean F=true;public boolean p(int x,int y){return true;} }
''',
    'com/tencent/mm/ui/chatting/viewitems/o0.java': '''package com.tencent.mm.ui.chatting.viewitems;
public class o0 {public void a(kj5.i4 model,android.view.View anchor,android.view.ContextMenu.ContextMenuInfo info){} }
''',
    'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
public final class HostEnvironment {private HostEnvironment(){}
public static void requireWorker(){if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Install must run off fake main");} }
''',
}
