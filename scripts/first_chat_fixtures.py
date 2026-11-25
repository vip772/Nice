"""Contextual JVM chat view bodies; constructor signatures match retained 3180 declarations.
These are explicit host doubles, not Android drawing or native Hook execution.
"""

def extend(fixtures):
    result = dict(fixtures)
    result['android/view/View.java'] = result['android/view/View.java'].replace(
        'public boolean getGlobalVisibleRect(android.graphics.Rect area){return isShown();}',
        'public boolean getGlobalVisibleRect(android.graphics.Rect area){area.left=0;area.top=0;area.right=getWidth();area.bottom=getHeight();return isShown();}')
    # SDK bytecode reads this field at runtime. A final fixture constant would inline it
    # into drivers and prevent API-level branches from being tested honestly.
    result['android/os/Build.java'] = result['android/os/Build.java'].replace(
        'public static final int SDK_INT=', 'public static int SDK_INT=')
    view = result['android/view/View.java']
    view = view.replace(
        'public int getSystemUiVisibility(){return 0;}public void setSystemUiVisibility(int value){}',
        'private int systemUiVisibility;public int getSystemUiVisibility(){return systemUiVisibility;}public void setSystemUiVisibility(int value){systemUiVisibility=value;}')
    view = view.replace(
        'public android.graphics.drawable.Drawable getForeground(){return null;}public void setForeground(android.graphics.drawable.Drawable value){}',
        'private android.graphics.drawable.Drawable foreground;public android.graphics.drawable.Drawable getForeground(){return foreground;}public void setForeground(android.graphics.drawable.Drawable value){foreground=value;}')
    view = view.replace('public int getMinimumHeight(){return 0;}',
                        'private int minimumHeight;public int getMinimumHeight(){return minimumHeight;}')
    view = view.replace(
        'public int getMinimumWidth(){return 0;}public void setMinimumWidth(int value){}public void setMinimumHeight(int value){}',
        'private int minimumWidth;public int getMinimumWidth(){return minimumWidth;}public void setMinimumWidth(int value){minimumWidth=value;}public void setMinimumHeight(int value){minimumHeight=value;}')
    at = view.rfind('}')
    result['android/view/View.java'] = view[:at] + '''
 public static final int SYSTEM_UI_FLAG_LAYOUT_STABLE=256,SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION=512,SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN=1024;
 private android.view.ViewOutlineProvider outlineProvider;
 public android.view.ViewOutlineProvider getOutlineProvider(){return outlineProvider;}
 public void setOutlineProvider(android.view.ViewOutlineProvider value){outlineProvider=value;}
 private android.animation.StateListAnimator stateListAnimator;
 public android.animation.StateListAnimator getStateListAnimator(){return stateListAnimator;}
 public void setStateListAnimator(android.animation.StateListAnimator value){stateListAnimator=value;}
 private boolean clipToOutline,fitsSystemWindows;private float elevation,translationZ;
 public boolean getClipToOutline(){return clipToOutline;}public void setClipToOutline(boolean value){clipToOutline=value;}
 public boolean getFitsSystemWindows(){return fitsSystemWindows;}public void setFitsSystemWindows(boolean value){fitsSystemWindows=value;}
 public float getElevation(){return elevation;}public void setElevation(float value){elevation=value;}
 public float getTranslationZ(){return translationZ;}public void setTranslationZ(float value){translationZ=value;}
''' + view[at:]
    window = result['android/view/Window.java']
    at = window.rfind('}')
    result['android/view/Window.java'] = window[:at] + '''
 private boolean decorFits=true,statusBarContrastEnforced=true;
 public android.content.Context getContext(){return decor.getContext();}
 public boolean decorFitsSystemWindows(){return decorFits;}
 public void setDecorFitsSystemWindows(boolean value){decorFits=value;}
 public boolean isStatusBarContrastEnforced(){return statusBarContrastEnforced;}
 public void setStatusBarContrastEnforced(boolean value){statusBarContrastEnforced=value;}
''' + window[at:]
    image = result['android/widget/ImageView.java']
    at = image.rfind('}')
    result['android/widget/ImageView.java'] = image[:at] + '''
 public enum ScaleType {MATRIX,FIT_XY,FIT_START,FIT_CENTER,FIT_END,CENTER,CENTER_CROP,CENTER_INSIDE}
 private ScaleType scaleType=ScaleType.FIT_CENTER;
 public ScaleType getScaleType(){return scaleType;}public void setScaleType(ScaleType value){scaleType=value;}
''' + image[at:]
    result['android/widget/Adapter.java'] = '''package android.widget;
public interface Adapter {
 default int getCount(){return 0;}default Object getItem(int position){return null;}
 default long getItemId(int position){return position;}default boolean isEmpty(){return getCount()==0;}
 default boolean hasStableIds(){return false;}default int getItemViewType(int position){return 0;}
 default int getViewTypeCount(){return 1;}
 default android.view.View getView(int position,android.view.View recycled,android.view.ViewGroup parent){return recycled;}
 default void registerDataSetObserver(android.database.DataSetObserver observer){}
 default void unregisterDataSetObserver(android.database.DataSetObserver observer){}
}
'''
    result['com/tencent/mm/ui/chatting/component/v2.java'] = '''package com.tencent.mm.ui.chatting.component;
public class v2 {public android.widget.ImageView f;public void y0(){}}
'''
    result['com/tencent/mm/ui/chatting/ChattingImageBGView.java'] = '''package com.tencent.mm.ui.chatting;
public class ChattingImageBGView extends android.widget.ImageView {
 public ChattingImageBGView(android.content.Context c,android.util.AttributeSet attrs){super(c);}
 public ChattingImageBGView(android.content.Context c,android.util.AttributeSet attrs,int style){super(c);}
 protected void onLayout(boolean changed,int l,int t,int r,int b){}
}
'''
    result['com/tencent/mm/ui/tools/TestTimeForChatting.java'] = '''package com.tencent.mm.ui.tools;
public class TestTimeForChatting extends android.widget.FrameLayout {
 public TestTimeForChatting(android.content.Context c){super(c);}
 public TestTimeForChatting(android.content.Context c,android.util.AttributeSet attrs){super(c);}
}
'''
    result['com/tencent/mm/ui/widget/SwipeBackLayout.java'] = '''package com.tencent.mm.ui.widget;
public class SwipeBackLayout extends android.widget.FrameLayout {
 public android.view.View target;
 public SwipeBackLayout(android.content.Context c,android.util.AttributeSet attrs){super(c);}
 public SwipeBackLayout(android.content.Context c,android.util.AttributeSet attrs,int style){super(c);}
 public android.view.View getTargetContentView(){return target;}
 protected void onLayout(boolean changed,int l,int t,int r,int b){}
}
'''
    # Explicit internal Window declarations/bodies for the already-existing source-31 hook.
    result['com/android/internal/policy/PhoneWindow.java'] = '''package com.android.internal.policy;
public class PhoneWindow extends android.view.Window {
 public PhoneWindow(android.app.Activity activity){decor=new android.view.View(activity);}
 @Override public void setStatusBarColor(int value){super.setStatusBarColor(value);}
 @Override public void setNavigationBarColor(int value){super.setNavigationBarColor(value);}
}
'''
    result['com/tencent/mm/ui/chatting/ChattingUI.java'] = '''package com.tencent.mm.ui.chatting;
public class ChattingUI extends android.app.Activity {}
'''
    return result
