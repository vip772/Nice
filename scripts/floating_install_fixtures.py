"""Explicit platform/3180 bodies for actual floating installer regression tests.

Starts from the current first-chat platform fixture, then adds only declarations and
observable JVM state required by floating production classes. No Nice class is faked.
"""


def extend(fixtures):
    f = {name: text for name, text in fixtures.items()
         if name.startswith(('android/', 'androidx/'))}

    def add(name, text):
        current = f[name]
        at = current.rfind('}')
        f[name] = current[:at] + text + current[at:]

    add('android/view/View.java', '''
 public interface OnLayoutChangeListener {void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob);}
 public final java.util.Set<OnLayoutChangeListener> layouts=new java.util.HashSet<>();
 public void addOnLayoutChangeListener(OnLayoutChangeListener v){layouts.add(v);}
 public void removeOnLayoutChangeListener(OnLayoutChangeListener v){if(failDetach)throw new IllegalStateException("layout detach fixture");layouts.remove(v);}
 public void invalidateOutline(){}public void requestApplyInsets(){}
 public void getLocationInWindow(int[] out){getLocationOnScreen(out);}
 public void setLayerType(int type,android.graphics.Paint paint){}
 public void draw(android.graphics.Canvas canvas){}
 private WindowInsets rootInsets;public WindowInsets getRootWindowInsets(){return rootInsets;}
 public void rootInsets(WindowInsets value){rootInsets=value;}
 public final ViewOverlay floatingOverlay=new ViewOverlay();public ViewOverlay getOverlay(){return floatingOverlay;}
 private int scrollX,scrollY;public int getScrollX(){return scrollX;}public int getScrollY(){return scrollY;}
 public void scrollTo(int x,int y){scrollX=x;scrollY=y;}
 private float scaleX=1f,scaleY=1f,rotation,rotationX,rotationY;
 public float getScaleX(){return scaleX;}public void setScaleX(float v){scaleX=v;}
 public float getScaleY(){return scaleY;}public void setScaleY(float v){scaleY=v;}
 public float getRotation(){return rotation;}public void setRotation(float v){rotation=v;}
 public float getRotationX(){return rotationX;}public void setRotationX(float v){rotationX=v;}
 public float getRotationY(){return rotationY;}public void setRotationY(float v){rotationY=v;}
 private android.graphics.Rect clipBounds;
 public void setClipBounds(android.graphics.Rect r){clipBounds=r==null?null:new android.graphics.Rect(r.left,r.top,r.right,r.bottom);}
 public boolean getClipBounds(android.graphics.Rect out){if(clipBounds==null)return false;out.left=clipBounds.left;out.top=clipBounds.top;out.right=clipBounds.right;out.bottom=clipBounds.bottom;return true;}
''')
    f['android/view/View.java'] = f['android/view/View.java'].replace(
        'public void layout(int a,int b,int c,int d){left=a;top=b;right=c;bottom=d;}',
        'public void layout(int a,int b,int c,int d){left=a;top=b;right=c;bottom=d;width=c-a;height=d-b;}').replace(
        'public void scrollBy(int a,int b){}', 'public void scrollBy(int a,int b){scrollTo(getScrollX()+a,getScrollY()+b);}').replace(
        'public android.view.animation.Animation getAnimation(){return null;}',
        'private android.view.animation.Animation animation;public android.view.animation.Animation getAnimation(){return animation;}public void setAnimation(android.view.animation.Animation v){animation=v;}')
    f['android/view/View.java'] = f['android/view/View.java'].replace(
        'public static final int VISIBLE=0,GONE=8,NO_ID=-1;',
        'public static final int VISIBLE=0,INVISIBLE=4,GONE=8,NO_ID=-1;').replace(
        'public boolean isShown(){return attached&&getVisibility()==0;}',
        'public boolean isShown(){for(View v=this;v!=null;v=v.getParent() instanceof View p?p:null)if(!v.attached||v.getVisibility()!=VISIBLE)return false;return true;}')
    f['android/view/View.java'] = f['android/view/View.java'].replace(
        'public int getPaddingStart() {\n        return 0;\n    }',
        'public int getPaddingStart(){return getPaddingLeft();}').replace(
        'public int getPaddingEnd() {\n        return 0;\n    }',
        'public int getPaddingEnd(){return getPaddingRight();}').replace(
        'public void setPaddingRelative(int a, int b, int c, int d) {}',
        'public void setPaddingRelative(int a,int b,int c,int d){setPadding(a,b,c,d);}')
    add('android/view/ViewGroup.java', '''
 public boolean failNextAdd;public int addFailures;
 @Override public ViewGroupOverlay getOverlay(){return groupOverlay;}
 private final ViewGroupOverlay groupOverlay=new ViewGroupOverlay();
''')
    f['android/view/ViewGroup.java'] = f['android/view/ViewGroup.java'].replace(
        'public void addView(View value,int index){children.add(index,value);value.parent(this);}',
        '''public void addView(View value,int index){
 if(failNextAdd){failNextAdd=false;addFailures++;throw new IllegalStateException("addView fixture");}
 if(value.getParent()!=null)throw new IllegalStateException("View already parented");children.add(index,value);value.parent(this);}
''')
    f['android/view/ViewOutlineProvider.java'] = '''package android.view;public abstract class ViewOutlineProvider {public abstract void getOutline(View v,android.graphics.Outline o);}'''
    f['android/view/ViewOverlay.java'] = '''package android.view;public class ViewOverlay {
 public final java.util.Set<android.graphics.drawable.Drawable> drawables=new java.util.LinkedHashSet<>();
 public boolean failAddBeforeAdd,failAddAfterAdd,failRemove,failRemoveAfterRemove;public int adds,removes;
 public void add(android.graphics.drawable.Drawable d){adds++;if(failAddBeforeAdd)throw new IllegalStateException("overlay before add fixture");drawables.add(d);if(failAddAfterAdd)throw new IllegalStateException("overlay after add fixture");}
 public void remove(android.graphics.drawable.Drawable d){removes++;if(failRemove)throw new IllegalStateException("overlay remove fixture");drawables.remove(d);d.setCallback(null);if(failRemoveAfterRemove)throw new IllegalStateException("overlay after remove fixture");}
}'''
    f['android/view/ViewGroupOverlay.java'] = '''package android.view;public class ViewGroupOverlay extends ViewOverlay {public final java.util.Set<View> views=new java.util.HashSet<>();public void add(View v){views.add(v);}public void remove(View v){views.remove(v);}}'''
    f['android/graphics/Outline.java'] = '''package android.graphics;public class Outline {private final Rect rect=new Rect();private float alpha=1f,radius;public void setAlpha(float v){alpha=v;}public float getAlpha(){return alpha;}public void setRoundRect(int l,int t,int r,int b,float radius){rect.left=l;rect.top=t;rect.right=r;rect.bottom=b;this.radius=radius;}public boolean getRect(Rect out){out.left=rect.left;out.top=rect.top;out.right=rect.right;out.bottom=rect.bottom;return true;}public float getRadius(){return radius;}}'''
    # Canvas only records primitive calls in the driver; it does not rasterize Android pixels.
    f['android/graphics/Path.java'] = '''package android.graphics;public class Path {public enum Direction { CW } public final RectF rect=new RectF();public float radius;public void rewind(){}public void addRoundRect(RectF r,float x,float y,Direction d){rect.set(r.left,r.top,r.right,r.bottom);radius=x;}}'''
    f['android/graphics/Canvas.java'] = '''package android.graphics;public class Canvas {public Canvas(){}public boolean getClipBounds(Rect r){r.left=r.top=Integer.MIN_VALUE;r.right=r.bottom=Integer.MAX_VALUE;return true;}public int save(){return 1;}public boolean clipRect(float l,float t,float r,float b){return l<r&&t<b;}public boolean clipOutPath(Path path){return true;}public void drawRoundRect(RectF r,float rx,float ry,Paint paint){}public void restoreToCount(int count){}}'''
    f['android/view/WindowInsets.java'] = '''package android.view;public class WindowInsets {public final int status,nav,ime;public WindowInsets(int s,int n,int i){status=s;nav=n;ime=i;}public int getSystemWindowInsetTop(){return status;}public android.graphics.Insets getInsets(int type){return android.graphics.Insets.of(0,(type&1)!=0?status:0,0,(type&4)!=0?ime:(type&2)!=0?nav:0);}public android.graphics.Insets getInsetsIgnoringVisibility(int type){return getInsets(type);}public static final class Type {public static int statusBars(){return 1;}public static int navigationBars(){return 2;}public static int ime(){return 4;}}}'''
    f['android/graphics/Insets.java'] = '''package android.graphics;public class Insets {public final int left,top,right,bottom;private Insets(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}public static Insets of(int l,int t,int r,int b){return new Insets(l,t,r,b);}}'''
    f['android/widget/FrameLayout.java'] = '''package android.widget;public class FrameLayout extends android.view.ViewGroup {public FrameLayout(android.content.Context c){super(c);}public static class LayoutParams extends android.view.ViewGroup.MarginLayoutParams {public int gravity;public LayoutParams(int w,int h){super(w,h);}public LayoutParams(int w,int h,int g){super(w,h);gravity=g;}}}'''
    f['android/widget/RelativeLayout.java'] = '''package android.widget;public class RelativeLayout extends android.view.ViewGroup {public RelativeLayout(android.content.Context c){super(c);}public static class LayoutParams extends android.view.ViewGroup.MarginLayoutParams {private final int[] rules=new int[22];public LayoutParams(int w,int h){super(w,h);}public int[] getRules(){return rules;}public int getRule(int i){return rules[i];}public void addRule(int i,int v){rules[i]=v;}public void addRule(int i){rules[i]=-1;}}}'''
    # Preserve system night mode per context instead of replacing it on every read.
    f['android/content/Context.java'] = f['android/content/Context.java'].replace(
        'public android.content.res.Resources getResources(){return new android.content.res.Resources();}',
        'private final android.content.res.Resources resources=new android.content.res.Resources();public android.content.res.Resources getResources(){return resources;}')
    f['android/content/res/Resources.java'] = f['android/content/res/Resources.java'].replace(
        'public Configuration getConfiguration(){return new Configuration();}',
        'private final Configuration config=new Configuration();public Configuration getConfiguration(){return config;}')
    f['android/widget/LinearLayout.java'] = f['android/widget/LinearLayout.java'].replace('public void setGravity(int gravity){}', 'private int gravity;public void setGravity(int value){gravity=value;}public int getGravity(){return gravity;}')
    # Android ColorDrawable keeps base ARGB separately from effective alpha and can
    # be reused in place by View.setBackgroundColor. Copies must retain that state.
    f['android/graphics/drawable/ColorDrawable.java'] = '''package android.graphics.drawable;
public class ColorDrawable extends Drawable {
 private int color,useColor,scale=255;public ColorDrawable(int c){setColor(c);}public int getColor(){return useColor;}
 public void setColor(int c){color=useColor=c;scale=255;}@Override public int getAlpha(){return useColor>>>24;}
 @Override public void setAlpha(int a){scale=a;int effective=((color>>>24)*(a+(a>>7)))>>8;useColor=(color&0xffffff)|(effective<<24);}
 @Override public ConstantState getConstantState(){final int c=color,a=scale;return new ConstantState(){
  @Override public Drawable newDrawable(){ColorDrawable d=new ColorDrawable(c);d.setAlpha(a);return d;}
  @Override public Drawable newDrawable(android.content.res.Resources r){return newDrawable();}
 };}
}'''
    # Replace inherited no-op setters with the stateful declarations below.
    # Keep tint, callback and bounds ownership supplied by the preceding fixtures.
    f['android/graphics/drawable/Drawable.java'] = f['android/graphics/drawable/Drawable.java'].replace(
        'public void setAlpha(int a){}', '').replace(
        'public void setColorFilter(android.graphics.ColorFilter f){}', '')
    add('android/graphics/drawable/Drawable.java', """
 public abstract static class ConstantState {public abstract Drawable newDrawable();public Drawable newDrawable(android.content.res.Resources r){return newDrawable();}}
 public ConstantState getConstantState(){return null;}
 private int alpha=255,level,direction;private int[] drawableState=new int[0];private boolean visible=true;private android.graphics.ColorFilter filter;
 public int getAlpha(){return alpha;}public void setAlpha(int a){alpha=a;}
 public int getLevel(){return level;}public boolean setLevel(int v){level=v;return true;}
 public int getLayoutDirection(){return direction;}public boolean setLayoutDirection(int v){direction=v;return true;}
 public int[] getState(){return drawableState.clone();}
 public boolean isVisible(){return visible;}public boolean setVisible(boolean v,boolean restart){visible=v;return true;}
 public android.graphics.ColorFilter getColorFilter(){return filter;}public void setColorFilter(android.graphics.ColorFilter v){filter=v;}
 """)
    f['android/graphics/drawable/Drawable.java'] = f['android/graphics/drawable/Drawable.java'].replace(
        'public boolean setState(int[] state){return false;}', 'public boolean setState(int[] state){drawableState=state.clone();return true;}').replace(
        'public interface Callback {}',
        '''public interface Callback {default void invalidateDrawable(Drawable d){}default void scheduleDrawable(Drawable d,Runnable r,long at){}default void unscheduleDrawable(Drawable d,Runnable r){}}''').replace(
        'public void invalidateSelf(){}', 'public void invalidateSelf(){if(callback!=null)callback.invalidateDrawable(this);}').replace(
        'public void setBounds(int a,int b,int c,int d){}',
        'private final android.graphics.Rect bounds=new android.graphics.Rect();public void setBounds(int a,int b,int c,int d){bounds.left=a;bounds.top=b;bounds.right=c;bounds.bottom=d;}').replace(
        'public android.graphics.Rect getBounds(){return new android.graphics.Rect();}', 'public android.graphics.Rect getBounds(){return bounds;}')
    add('android/graphics/PixelFormat.java', 'public static final int TRANSPARENT=-2;')
    f['android/animation/StateListAnimator.java'] = 'package android.animation;public class StateListAnimator {}'
    if 'interface AnimatorUpdateListener' not in f['android/animation/ValueAnimator.java']:
        add('android/animation/ValueAnimator.java', 'public interface AnimatorUpdateListener {void onAnimationUpdate(ValueAnimator animator);}')
    # The inherited general Android database fixture includes an unused WCDB overload.
    f['com/tencent/wcdb/support/CancellationSignal.java'] = 'package com.tencent.wcdb.support;public class CancellationSignal {}'
    # A plain Paint carries a nonzero native alpha so restoration exercises actual writes.
    f['android/graphics/Paint.java'] = '''package android.graphics;public class Paint {public static final int ANTI_ALIAS_FLAG=1,FILTER_BITMAP_FLAG=2,DITHER_FLAG=4;public enum Style {FILL,STROKE}private int alpha=255,color;private ColorFilter filter;public Paint(){}public Paint(int flags){}public int getAlpha(){return alpha;}public void setAlpha(int value){alpha=value;}public void setColor(int c){color=c;}public int getColor(){return color;}public ColorFilter setColorFilter(ColorFilter v){ColorFilter old=filter;filter=v;return old;}public ColorFilter getColorFilter(){return filter;}public void setStyle(Style s){}public void setStrokeWidth(float v){}public void setShadowLayer(float a,float b,float c,int d){}public void clearShadowLayer(){}}'''
    # Recovery owns one explicit lifecycle registration. Preserve the shared callback set,
    # and expose only platform failures/events required by the real recovery adapter.
    add('android/app/Application.java', '''
 public boolean failRegisterAfterAdd,failUnregisterOnce;public int lifecycleRegistrations,lifecycleRemovals;
 public java.util.List<ActivityLifecycleCallbacks> lifecycleSnapshot(){return java.util.List.copyOf(lifecycle);}
 public void resume(Activity activity){for(var callback:lifecycleSnapshot())callback.onActivityResumed(activity);}
 public void pause(Activity activity){for(var callback:lifecycleSnapshot())callback.onActivityPaused(activity);}
 public void stop(Activity activity){for(var callback:lifecycleSnapshot())callback.onActivityStopped(activity);}
 public void destroy(Activity activity){for(var callback:lifecycleSnapshot())callback.onActivityDestroyed(activity);}
 ''')
    f['android/app/Application.java'] = f['android/app/Application.java'].replace(
        'registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){lifecycle.add(callback);}',
        'registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){lifecycleRegistrations++;lifecycle.add(callback);if(failRegisterAfterAdd)throw new IllegalStateException("partial lifecycle register fixture");}').replace(
        'unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){',
        'unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){lifecycleRemovals++;if(failUnregister||failUnregisterOnce){failUnregisterOnce=false;throw new IllegalStateException("lifecycle unregister fixture");}')
    # Deterministic Android callback registration order: the runtime signal precedes the
    # late generation. Expose queued runnables solely to replay cancelled/late callbacks.
    f['android/app/Application.java'] = f['android/app/Application.java'].replace(
        'new java.util.HashSet<>()', 'new java.util.LinkedHashSet<>()')
    add('android/os/Handler.java', '''
 public static java.util.List<Runnable> snapshot(){return java.util.List.copyOf(immediate);}
 public static boolean failRemove;
 ''')
    f['android/os/Handler.java'] = f['android/os/Handler.java'].replace(
        'public void removeCallbacks(Runnable action){',
        'public void removeCallbacks(Runnable action){if(failRemove)throw new IllegalStateException("callback remove fixture");')
    # The input scan starts at the actual decor, which is a ViewGroup on Android.
    f['android/app/Activity.java'] = f['android/app/Activity.java'].replace(
        'window.decor=new android.view.View(this);', 'window.decor=new android.widget.FrameLayout(this);')
    f['com/tencent/mm/ui/LauncherUI.java'] = '''package com.tencent.mm.ui;public class LauncherUI extends android.app.Activity {public static LauncherUI instance;public static LauncherUI getInstance(){return instance;}public void onCreate(android.os.Bundle state){}public void onPause(){}public void onResume(){}public void onDestroy(){}public void onWindowFocusChanged(boolean focused){}}'''
    f['com/tencent/mm/ui/KeyboardLinearLayout.java'] = '''package com.tencent.mm.ui;public class KeyboardLinearLayout extends android.widget.LinearLayout {public KeyboardLinearLayout(android.content.Context c){super(c);}public void onLayout(boolean c,int l,int t,int r,int b){}}'''
    f['com/tencent/mm/ui/BasePanelKeybordLayout.java'] = '''package com.tencent.mm.ui;public class BasePanelKeybordLayout extends KeyboardLinearLayout {public BasePanelKeybordLayout(android.content.Context c){super(c);}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class ChattingUILayout extends com.tencent.mm.ui.BasePanelKeybordLayout {public final android.graphics.Paint paint=new android.graphics.Paint();public ChattingUILayout(android.content.Context c,android.util.AttributeSet a){super(c);}public boolean fitSystemWindows(android.graphics.Rect r){setPadding(getPaddingLeft(),r.top,getPaddingRight(),r.bottom);return true;}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class ChatFooter extends android.widget.LinearLayout {public com.tencent.mm.pluginsdk.ui.ChatFooterPanel f;public AppPanel app;public int switches,refreshes,panel=0;public ChatFooter(android.content.Context c,android.util.AttributeSet a){super(c);}public ChatFooter(android.content.Context c,android.util.AttributeSet a,int s){super(c);}public void onAttachedToWindow(){}public void C1(int value){refreshes++;}public void s2(int value,boolean animate,int height){switches++;panel=value;}public void Q(int value,boolean animate,int height){s2(value,animate,height);}public void n2(){}public int getKeyBordHeightPX(){return 900;}public int getPanelType(){return panel;}public int getYFromBottom(){return 1000;}}'''
    f['com/tencent/mm/pluginsdk/ui/ChatFooterPanel.java'] = '''package com.tencent.mm.pluginsdk.ui;public class ChatFooterPanel extends android.widget.LinearLayout {public ChatFooterPanel(android.content.Context c){super(c);}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/ChatFooterBottom.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class ChatFooterBottom extends android.widget.FrameLayout {public ChatFooterBottom(android.content.Context c){super(c);}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/AppPanel.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class AppPanel extends android.widget.FrameLayout {public int p0=900;public boolean W;public AppPanel(android.content.Context c){super(c);}public void setPortHeighPx(int value){p0=value;W=true;}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/ChattingScrollLayout.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class ChattingScrollLayout extends android.widget.FrameLayout {public ChattingScrollLayout(android.content.Context c){super(c);}private int m;private int getInterTranslationY(){return m;}public void b(int y,boolean always,int a,int offset){m=offset;}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/b9.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class b9 {public ChatFooter footer;public void v(){}}'''
    f['lv5/f0.java'] = 'package lv5;public class f0 {public void b(int a,int b,int c){}}'
    f['com/tencent/mm/ui/tipsbar/ChatTipsBarGroup.java'] = '''package com.tencent.mm.ui.tipsbar;public class ChatTipsBarGroup extends android.widget.FrameLayout {public final java.util.ArrayList<Object> data=new java.util.ArrayList<>();public ChatTipsBarGroup(android.content.Context c,android.util.AttributeSet a){super(c);}public void setListViewPaddingTop(int value){}}'''
    f['com/tencent/mm/view/recyclerview/MaxHeightWxRecyclerView.java'] = '''package com.tencent.mm.view.recyclerview;public class MaxHeightWxRecyclerView extends androidx.recyclerview.widget.RecyclerView {public MaxHeightWxRecyclerView(android.content.Context c){super(c);}}'''
    f['com/tencent/mm/ui/tipsbar/g.java'] = '''package com.tencent.mm.ui.tipsbar;public class g implements android.animation.ValueAnimator.AnimatorUpdateListener {public int a;public ChatTipsBarGroup group;public void onAnimationUpdate(android.animation.ValueAnimator animator){}}'''
    f['com/tencent/mm/ui/tipsbar/j.java'] = '''package com.tencent.mm.ui.tipsbar;public class j implements android.animation.ValueAnimator.AnimatorUpdateListener {public int a,b;public ChatTipsBarGroup group;public void onAnimationUpdate(android.animation.ValueAnimator animator){}}'''
    f['com/tencent/mm/ui/tipsbar/n.java'] = '''package com.tencent.mm.ui.tipsbar;public class n {public ChatTipsBarGroup group;public int F(){return group==null?0:group.data.size();}}'''
    f['androidx/appcompat/widget/ActionBarOverlayLayout.java'] = '''package androidx.appcompat.widget;public class ActionBarOverlayLayout extends android.widget.FrameLayout {public boolean n;public ActionBarOverlayLayout(android.content.Context c){super(c);}public void setOverlayMode(boolean value){n=value;}}'''
    f['androidx/appcompat/widget/ActionBarContainer.java'] = '''package androidx.appcompat.widget;public class ActionBarContainer extends android.widget.FrameLayout {public ActionBarContainer(android.content.Context c){super(c);}}'''
    f['com/tencent/mm/ui/conversation/BaseConversationUI.java'] = '''package com.tencent.mm.ui.conversation;public class BaseConversationUI extends android.app.Activity {public void resumeMainFragment(){}}'''
    f['com/tencent/mm/ui/conversation/ConvBoxServiceConversationUI.java'] = '''package com.tencent.mm.ui.conversation;public class ConvBoxServiceConversationUI extends BaseConversationUI {public void onCreate(android.os.Bundle state){}}'''
    f['com/tencent/mm/ui/chatting/ChattingUI.java'] = 'package com.tencent.mm.ui.chatting;public class ChattingUI extends android.app.Activity {}'
    f['com/tencent/mm/ui/chatting/view/MMChattingListView.java'] = '''package com.tencent.mm.ui.chatting.view;public class MMChattingListView extends android.widget.FrameLayout {public MMChattingListView(android.content.Context c){super(c);}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/ChattingContent.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class ChattingContent extends android.widget.FrameLayout {public ChattingContent(android.content.Context c){super(c);}}'''
    f['com/tencent/mm/ui/widget/imageview/WeImageView.java'] = '''package com.tencent.mm.ui.widget.imageview;public class WeImageView extends android.widget.ImageView {public WeImageView(android.content.Context c){super(c);}}'''
    # Real 3180 classes7.dex wrapper contract: the Kotlin property is obfuscated to C.
    # Keep it present so installation cannot silently bypass edge-to-edge resolution.
    f['com/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout.java'] = '''package com.tencent.mm.ui.statusbar;public class DrawStatusBarFrameLayout extends android.widget.FrameLayout {
        public int i,m,h=24;public boolean n;public int modeWrites;
        public DrawStatusBarFrameLayout(android.content.Context c){super(c);}
        public void setStatusBarColor(int value){i=value;m=0xffeeeeee;}
        public void M(boolean overlay){modeWrites++;n=overlay;K(h);}
        public void K(int height){h=height;setPadding(getPaddingLeft(),n?0:h,getPaddingRight(),getPaddingBottom());}
    }'''

    f['com/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout.java'] = '''package com.tencent.mm.ui.widget;public class EdgeToEdgeWrapperLayout extends com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout {
        public enum Strategy {ALWAYS_HIDE,ALWAYS_AVOID}private Strategy D=Strategy.ALWAYS_AVOID;
        private int C=0xffededed;public EdgeToEdgeWrapperLayout(android.content.Context c){super(c);}
        public Strategy getStatusBarStrategy(){return D;}public void setStatusBarStrategy(Strategy next){D=next;}
        public int getNavigationBarBackgroundColor(){return C;}public void setNavigationBarBackgroundColor(int value){C=value;}
        @Override public void K(int height){h=height;setPadding(getPaddingLeft(),D==Strategy.ALWAYS_HIDE?0:h,getPaddingRight(),getPaddingBottom());}
    }'''

    return f
