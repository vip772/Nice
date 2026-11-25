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
''')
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
    f['android/view/ViewOverlay.java'] = '''package android.view;public class ViewOverlay {public final java.util.Set<android.graphics.drawable.Drawable> drawables=new java.util.HashSet<>();public void add(android.graphics.drawable.Drawable d){drawables.add(d);}public void remove(android.graphics.drawable.Drawable d){drawables.remove(d);}}'''
    f['android/view/ViewGroupOverlay.java'] = '''package android.view;public class ViewGroupOverlay extends ViewOverlay {public final java.util.Set<View> views=new java.util.HashSet<>();public void add(View v){views.add(v);}public void remove(View v){views.remove(v);}}'''
    f['android/graphics/Outline.java'] = '''package android.graphics;public class Outline {private final Rect rect=new Rect();public void setRoundRect(int l,int t,int r,int b,float radius){rect.left=l;rect.top=t;rect.right=r;rect.bottom=b;}public boolean getRect(Rect out){out.left=rect.left;out.top=rect.top;out.right=rect.right;out.bottom=rect.bottom;return true;}public float getRadius(){return 0;}}'''
    f['android/view/WindowInsets.java'] = '''package android.view;public class WindowInsets {public final int status,nav,ime;public WindowInsets(int s,int n,int i){status=s;nav=n;ime=i;}public int getSystemWindowInsetTop(){return status;}public android.graphics.Insets getInsets(int type){return android.graphics.Insets.of(0,(type&1)!=0?status:0,0,(type&4)!=0?ime:(type&2)!=0?nav:0);}public android.graphics.Insets getInsetsIgnoringVisibility(int type){return getInsets(type);}public static final class Type {public static int statusBars(){return 1;}public static int navigationBars(){return 2;}public static int ime(){return 4;}}}'''
    f['android/graphics/Insets.java'] = '''package android.graphics;public class Insets {public final int left,top,right,bottom;private Insets(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}public static Insets of(int l,int t,int r,int b){return new Insets(l,t,r,b);}}'''
    f['android/widget/FrameLayout.java'] = '''package android.widget;public class FrameLayout extends android.view.ViewGroup {public FrameLayout(android.content.Context c){super(c);}public static class LayoutParams extends android.view.ViewGroup.MarginLayoutParams {public int gravity;public LayoutParams(int w,int h){super(w,h);}public LayoutParams(int w,int h,int g){super(w,h);gravity=g;}}}'''
    f['android/widget/RelativeLayout.java'] = '''package android.widget;public class RelativeLayout extends android.view.ViewGroup {public RelativeLayout(android.content.Context c){super(c);}public static class LayoutParams extends android.view.ViewGroup.MarginLayoutParams {private final int[] rules=new int[22];public LayoutParams(int w,int h){super(w,h);}public int[] getRules(){return rules;}public int getRule(int i){return rules[i];}public void addRule(int i,int v){rules[i]=v;}public void addRule(int i){rules[i]=-1;}}}'''
    f['android/widget/LinearLayout.java'] = f['android/widget/LinearLayout.java'].replace('public void setGravity(int gravity){}', 'private int gravity;public void setGravity(int value){gravity=value;}public int getGravity(){return gravity;}')
    add('android/graphics/drawable/ColorDrawable.java', 'public int getColor(){return 0xffeeeeee;}')
    f['android/animation/StateListAnimator.java'] = 'package android.animation;public class StateListAnimator {}'
    add('android/animation/ValueAnimator.java', 'public interface AnimatorUpdateListener {void onAnimationUpdate(ValueAnimator animator);}')
    # The inherited general Android database fixture includes an unused WCDB overload.
    f['com/tencent/wcdb/support/CancellationSignal.java'] = 'package com.tencent.wcdb.support;public class CancellationSignal {}'
    # A plain Paint carries a nonzero native alpha so restoration exercises actual writes.
    f['android/graphics/Paint.java'] = '''package android.graphics;public class Paint {public static final int ANTI_ALIAS_FLAG=1,FILTER_BITMAP_FLAG=2,DITHER_FLAG=4;public enum Style {FILL,STROKE}private int alpha=255;public Paint(){}public Paint(int flags){}public int getAlpha(){return alpha;}public void setAlpha(int value){alpha=value;}public void setColor(int c){}public void setStyle(Style s){}public void setStrokeWidth(float v){}public void setShadowLayer(float a,float b,float c,int d){}public void clearShadowLayer(){}}'''
    f['com/tencent/mm/ui/KeyboardLinearLayout.java'] = '''package com.tencent.mm.ui;public class KeyboardLinearLayout extends android.widget.LinearLayout {public KeyboardLinearLayout(android.content.Context c){super(c);}public void onLayout(boolean c,int l,int t,int r,int b){}}'''
    f['com/tencent/mm/ui/BasePanelKeybordLayout.java'] = '''package com.tencent.mm.ui;public class BasePanelKeybordLayout extends KeyboardLinearLayout {public BasePanelKeybordLayout(android.content.Context c){super(c);}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class ChattingUILayout extends com.tencent.mm.ui.BasePanelKeybordLayout {public final android.graphics.Paint paint=new android.graphics.Paint();public ChattingUILayout(android.content.Context c,android.util.AttributeSet a){super(c);}public boolean fitSystemWindows(android.graphics.Rect r){setPadding(getPaddingLeft(),r.top,getPaddingRight(),r.bottom);return true;}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class ChatFooter extends android.widget.LinearLayout {public AppPanel app;public int switches,refreshes,panel=0;public ChatFooter(android.content.Context c,android.util.AttributeSet a){super(c);}public ChatFooter(android.content.Context c,android.util.AttributeSet a,int s){super(c);}public void onAttachedToWindow(){}public void C1(int value){refreshes++;}public void s2(int value,boolean animate,int height){switches++;panel=value;}public void Q(int value,boolean animate,int height){s2(value,animate,height);}public void n2(){}public int getKeyBordHeightPX(){return 900;}public int getYFromBottom(){return 1000;}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/ChatFooterBottom.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class ChatFooterBottom extends android.widget.LinearLayout {public ChatFooterBottom(android.content.Context c){super(c);}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/AppPanel.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class AppPanel extends android.widget.FrameLayout {public int p0=900;public boolean W;public AppPanel(android.content.Context c){super(c);}public void setPortHeighPx(int value){p0=value;W=true;}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/ChattingScrollLayout.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class ChattingScrollLayout extends android.widget.FrameLayout {public ChattingScrollLayout(android.content.Context c){super(c);}public void b(int y,boolean always,int a,int b){}}'''
    f['com/tencent/mm/pluginsdk/ui/chat/b9.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;public class b9 {public ChatFooter footer;public void v(){}}'''
    f['lv5/f0.java'] = 'package lv5;public class f0 {public void b(int a,int b,int c){}}'
    f['com/tencent/mm/ui/tipsbar/ChatTipsBarGroup.java'] = '''package com.tencent.mm.ui.tipsbar;public class ChatTipsBarGroup extends android.widget.RelativeLayout {public final java.util.ArrayList<Object> data=new java.util.ArrayList<>();public ChatTipsBarGroup(android.content.Context c,android.util.AttributeSet a){super(c);}public void setListViewPaddingTop(int value){}}'''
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
    f['com/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout.java'] = '''package com.tencent.mm.ui.statusbar;public class DrawStatusBarFrameLayout extends android.widget.FrameLayout {private int color;public DrawStatusBarFrameLayout(android.content.Context c){super(c);}public void setStatusBarColor(int value){color=value;}public int getStatusBarColor(){return color;}}'''
    f['com/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout.java'] = '''package com.tencent.mm.ui.widget;public class EdgeToEdgeWrapperLayout extends com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout {private int C=0xffededed;public EdgeToEdgeWrapperLayout(android.content.Context c){super(c);}public int getNavigationBarBackgroundColor(){return C;}public void setNavigationBarBackgroundColor(int value){C=value;}}'''
    return f
