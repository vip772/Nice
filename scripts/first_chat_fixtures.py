"""Contextual JVM chat view bodies; constructor signatures match retained 3180 declarations.
These are explicit host doubles, not Android drawing or native Hook execution.
"""

def extend(fixtures):
    result = dict(fixtures)
    result['android/view/View.java'] = result['android/view/View.java'].replace(
        'public boolean getGlobalVisibleRect(android.graphics.Rect area){return isShown();}',
        'public boolean getGlobalVisibleRect(android.graphics.Rect area){area.left=0;area.top=0;area.right=getWidth();area.bottom=getHeight();return isShown();}')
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
    return result
