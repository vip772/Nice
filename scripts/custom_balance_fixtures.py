"""Explicit Android/WeChat declarations for JVM tests of the real balance installer.
The API102/native entry chain and widgets are fixtures; production code is never replaced.
"""


def fixtures():
    return {
        'android/content/ContextWrapper.java': '''package android.content;
public class ContextWrapper extends Context {private final Context base;
 public ContextWrapper(Context base){this.base=base;}public Context getBaseContext(){return base;}}
''',
        'android/app/Activity.java': '''package android.app;
public class Activity extends android.content.ContextWrapper {private CharSequence title="";
 public Activity(){super(new android.content.Context());}public CharSequence getTitle(){return title;}
 public void setTitle(CharSequence value){title=value;}}
''',
        'android/view/ViewParent.java': 'package android.view;public interface ViewParent {}',
        'android/view/View.java': '''package android.view;
public class View implements ViewParent {private final android.content.Context context;private ViewParent parent;
 private CharSequence description;
 public View(android.content.Context context){this.context=context;}
 public android.content.Context getContext(){return context;}
 public ViewParent getParent(){return parent;}public void parent(ViewParent value){parent=value;}
 public CharSequence getContentDescription(){return description;}public void setContentDescription(CharSequence value){description=value;}}
''',
        'android/view/ViewGroup.java': '''package android.view;
public class ViewGroup extends View {private final java.util.List<View> children=new java.util.ArrayList<>();
 public ViewGroup(android.content.Context context){super(context);}public int getChildCount(){return children.size();}
 public View getChildAt(int index){return children.get(index);}public void addView(View child){children.add(child);child.parent(this);}}
''',
        'android/widget/FrameLayout.java': 'package android.widget;public class FrameLayout extends android.view.ViewGroup {public FrameLayout(android.content.Context context){super(context);}}',
        'android/widget/LinearLayout.java': 'package android.widget;public class LinearLayout extends android.view.ViewGroup {public LinearLayout(android.content.Context context){super(context);}}',
        'android/widget/TextView.java': '''package android.widget;
public class TextView extends android.view.View {private CharSequence text="";public TextView(android.content.Context context){super(context);}
 public CharSequence getText(){return text;}public void setText(CharSequence value){text=value;}}
''',
        'android/animation/ValueAnimator.java': '''package android.animation;
public class ValueAnimator {private boolean started;public int ends;public float fraction;
 public boolean isStarted(){return started;}public void start(){started=true;}
 public void end(){ends++;started=false;}public void setCurrentFraction(float value){fraction=value;}}
''',
        'com/robinhood/ticker/TickerView.java': '''package com.robinhood.ticker;
public class TickerView extends android.view.View {
 public android.animation.ValueAnimator animator=new android.animation.ValueAnimator();private String text="";
 public int textCalls,sizeCalls;public boolean failNext,animated;public float size;
 public TickerView(android.content.Context context){super(context);}
 public void setText(String value){try{
  com.nice.mm.runtime.CustomBalanceRuntimeChecks.dispatch(getClass().getDeclaredMethod("d",String.class,boolean.class),this,value,true);
 }catch(RuntimeException failure){throw failure;}catch(Throwable failure){throw new AssertionError(failure);}}
 public void d(String value,boolean animate){textCalls++;animated=animate;if(failNext){failNext=false;throw new IllegalArgumentException("host failure");}text=value;}
 public void setTextSize(float value){sizeCalls++;size=value;}public String getText(){return text;}}
''',
        'com/tencent/mm/plugin/wallet_core/ui/view/WcPayMoneyLoadingView.java': '''package com.tencent.mm.plugin.wallet_core.ui.view;
public class WcPayMoneyLoadingView extends android.widget.FrameLayout {
 public final com.robinhood.ticker.TickerView ticker;public int calls;
 public WcPayMoneyLoadingView(android.content.Context context){super(context);ticker=new com.robinhood.ticker.TickerView(context);addView(ticker);}
 private void nest(String name,Class<?>[] types,Object...args){try{
  com.nice.mm.runtime.CustomBalanceRuntimeChecks.dispatch(getClass().getDeclaredMethod(name,types),this,args);
 }catch(Throwable failure){throw new AssertionError(failure);}}
 public void setMoney(String value){calls++;nest("e",new Class[]{String.class,boolean.class},value,true);}
 public void setFirstMoney(String value){calls++;nest("setMoney",new Class[]{String.class},value);}
 public void setNewMoney(String value){calls++;nest("setMoney",new Class[]{String.class},value);}
 public void e(String value,boolean animate){calls++;nest("f",new Class[]{String.class,boolean.class,boolean.class,boolean.class},value,animate,false,false);}
 public void g(String value,boolean animate){calls++;nest("e",new Class[]{String.class,boolean.class},value,animate);}
 public void f(String value,boolean a,boolean b,boolean c){calls++;try{
  com.nice.mm.runtime.CustomBalanceRuntimeChecks.dispatch(ticker.getClass().getDeclaredMethod("setText",String.class),ticker,value);
 }catch(Throwable failure){throw new AssertionError(failure);}}
}
''',
        'com/tencent/mm/plugin/mall/ui/MallWalletSectionCellView.java': '''package com.tencent.mm.plugin.mall.ui;
public class MallWalletSectionCellView extends android.widget.LinearLayout {
 public String amount;public int calls;public MallWalletSectionCellView(android.content.Context context){super(context);}
 public void c(pc5.zr6 item,org.json.JSONObject json,boolean a,String value,boolean b,ad1.z0 c,com.tencent.mm.plugin.wallet_core.utils.j2 d){calls++;amount=value;}}
''',
        'pc5/zr6.java': 'package pc5;public class zr6 {public String i;public zr6(String value){i=value;}}',
        'ad1/z0.java': 'package ad1;public interface z0 {}',
        'com/tencent/mm/plugin/wallet_core/utils/j2.java': 'package com.tencent.mm.plugin.wallet_core.utils;public class j2 {}',
        'com/tencent/kinda/framework/WxCrossServices.java': '''package com.tencent.kinda.framework;
public class WxCrossServices {public long cents;public int calls;
 public boolean startLqtDetailUseCaseWithBalanceInMMProcess(android.content.Context context,long amount){calls++;cents=amount;return true;}}
''',
    }
