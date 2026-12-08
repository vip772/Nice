"""Homepage tests reuse the existing related graph; only Android and host bodies are doubles."""
def extend(fixtures):
    result = dict(fixtures)
    result['android/content/SharedPreferences.java'] = '''package android.content;
public interface SharedPreferences {
 java.util.Map<String,?> getAll();String getString(String k,String d);java.util.Set<String> getStringSet(String k,java.util.Set<String>d);
 int getInt(String k,int d);long getLong(String k,long d);float getFloat(String k,float d);boolean getBoolean(String k,boolean d);boolean contains(String k);
 void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);
 interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String k);}
 Editor edit();interface Editor{Editor putString(String k,String v);Editor putStringSet(String k,java.util.Set<String>v);Editor putInt(String k,int v);Editor putLong(String k,long v);Editor putFloat(String k,float v);Editor putBoolean(String k,boolean v);Editor remove(String k);Editor clear();boolean commit();void apply();}
}'''
    result['android/widget/ListAdapter.java'] = 'package android.widget;public interface ListAdapter {}'
    result['android/graphics/Color.java'] = result['android/graphics/Color.java'].replace('public static int parseColor', 'public static int rgb(int r,int g,int b){return 0xff000000|(r<<16)|(g<<8)|b;}public static int parseColor')
    result['android/view/ViewGroup.java'] = result['android/view/ViewGroup.java'].replace('public void setMarginStart(int value)', 'public void setMargins(int l,int t,int r,int b){leftMargin=l;topMargin=t;rightMargin=r;bottomMargin=b;}public void setMarginStart(int value)')
    result['android/widget/LinearLayout.java'] = result['android/widget/LinearLayout.java'].replace('public int getOrientation()', 'public void setGravity(int gravity){}public int getOrientation()').replace('public LayoutParams(int width, int height) {', 'public LayoutParams(int width,int height,float weight){this(width,height);this.weight=weight;}public LayoutParams(int width, int height) {')
    result['android/widget/BaseAdapter.java'] = result['android/widget/BaseAdapter.java'].replace('class BaseAdapter {','class BaseAdapter implements ListAdapter {public final java.util.Set<android.database.DataSetObserver> observers=new java.util.HashSet<>();public boolean failObserverRegister,failObserverUnregister;public void registerDataSetObserver(android.database.DataSetObserver o){observers.add(o);if(failObserverRegister)throw new IllegalStateException("observer registered then failed");}public void unregisterDataSetObserver(android.database.DataSetObserver o){if(failObserverUnregister)throw new IllegalStateException("observer unregister failure");observers.remove(o);}')
    result['android/database/DataSetObserver.java'] = 'package android.database;public abstract class DataSetObserver {public void onChanged(){}public void onInvalidated(){}}'
    result['android/widget/HeaderViewListAdapter.java'] = 'package android.widget;public class HeaderViewListAdapter implements ListAdapter {private ListAdapter wrapped;public HeaderViewListAdapter(ListAdapter a){wrapped=a;}public ListAdapter getWrappedAdapter(){return wrapped;}}'
    result['android/widget/AbsListView.java'] = '''package android.widget;public abstract class AbsListView extends AdapterView<Object> {
 public AbsListView(android.content.Context c){super(c);}
 public static class LayoutParams extends android.view.ViewGroup.LayoutParams {public LayoutParams(int width,int height){super(width,height);}}
}'''
    result['android/widget/ListView.java'] = '''package android.widget;public class ListView extends AbsListView {
 public int headers,sets;public boolean failRemove;private ListAdapter adapter;public final java.util.List<android.view.View> owned=new java.util.ArrayList<>();
 public ListView(android.content.Context c){super(c);}public int getHeaderViewsCount(){return headers;}
 public void setAdapter(ListAdapter a){sets++;adapter=a;}public ListAdapter getAdapter(){return adapter;}
 public void addHeaderView(android.view.View v,Object data,boolean selectable){headers++;owned.add(v);v.parent(this);}
 public boolean removeHeaderView(android.view.View v){if(failRemove)throw new IllegalStateException("header removal fixture");if(owned.remove(v)){headers--;v.parent(null);return true;}return false;}
}'''
    result['android/widget/RelativeLayout.java'] = '''package android.widget;
import android.content.Context;
import android.view.ViewGroup;
public class RelativeLayout extends ViewGroup {
    public RelativeLayout(Context context) { super(context); }
}'''
    result['com/tencent/mm/plugin/taskbar/ui/s.java'] = 'package com.tencent.mm.plugin.taskbar.ui; public interface s {}'
    result['com/tencent/mm/plugin/taskbar/ui/TaskBarContainer.java'] = '''package com.tencent.mm.plugin.taskbar.ui;
import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;
public class TaskBarContainer extends RelativeLayout implements s {
    public View o, p;
    public TaskBarContainer(Context context) {
        super(context);
        RelativeLayout root = new RelativeLayout(context);
        FrameLayout bottomHost = new FrameLayout(context);
        bottomHost.setId(0x7f0a047a);
        FrameLayout wrapper = new FrameLayout(context);
        RelativeLayout title = new RelativeLayout(context);
        title.setId(0x7f0a1620);
        wrapper.addView(title);
        bottomHost.addView(wrapper);
        root.addView(bottomHost);
        addView(root);
        o = wrapper;
        p = title;
    }
    public void q(int size) {}
}'''
    result['com/tencent/mm/ui/conversation/ConversationListView.java'] = 'package com.tencent.mm.ui.conversation;public class ConversationListView extends android.widget.ListView {public int attaches;public ConversationListView(android.content.Context c){super(c);}public void onAttachedToWindow(){attaches++;}}'
    result['com/tencent/mm/ui/conversation/o2.java'] = '''package com.tencent.mm.ui.conversation;public class o2 extends android.widget.BaseAdapter {
 public android.view.View received;public int calls;public boolean failing;public android.view.View getView(int p,android.view.View v,android.view.ViewGroup parent){calls++;received=v;if(failing)throw new IllegalStateException("host view failure");return v;}}
'''
    result['jo5/y0.java'] = '''package jo5;
public final class y0 extends android.widget.BaseAdapter {
 public android.view.View received;public int calls;public RuntimeException failure;
 public void Y(android.widget.ListView list){list.setAdapter(this);}
 public android.view.View getView(int p,android.view.View v,android.view.ViewGroup parent){calls++;received=v;if(failure!=null)throw failure;return v;}
}'''
    result['jo5/UnreviewedAdapter.java'] = '''package jo5;
public final class UnreviewedAdapter extends android.widget.BaseAdapter {
 public android.view.View getView(int p,android.view.View v,android.view.ViewGroup parent){return v;}
}'''
    result['android/view/View.java'] = result['android/view/View.java'].replace('public ViewPropertyAnimator animate()', '''protected void onAttachedToWindow(){}protected void onDetachedFromWindow(){}
 public boolean hasWindowFocus(){return true;}public void onWindowVisibilityChanged(int v){}public void onWindowFocusChanged(boolean v){}
 public void setImportantForAccessibility(int v){}public void setContentDescription(CharSequence v){description=v;}
 public ViewPropertyAnimator animate()''')
    # setContentDescription may already exist in the common fixture.
    text = result['android/view/View.java']
    if text.count('void setContentDescription(') > 1:
        text = text.replace('public void setContentDescription(CharSequence v){description=v;}','')
    result['android/view/View.java'] = text
    result['android/view/ViewTreeObserver.java'] = result['android/view/ViewTreeObserver.java'].replace('public interface OnPreDrawListener', '''public interface OnScrollChangedListener{void onScrollChanged();}public final java.util.Set<OnScrollChangedListener> scroll=new java.util.HashSet<>();
 public void addOnScrollChangedListener(OnScrollChangedListener v){scroll.add(v);}public void removeOnScrollChangedListener(OnScrollChangedListener v){scroll.remove(v);}
 public interface OnPreDrawListener''')
    result['android/os/Handler.java'] = result['android/os/Handler.java'].replace('Looper.onMain(item);','{for(var h:ALL)h.owned.remove(item);Looper.onMain(item);}')
    result['android/os/Handler.java'] = result['android/os/Handler.java'].replace('public Handler(){}','private static final java.util.Set<Handler> ALL=java.util.concurrent.ConcurrentHashMap.newKeySet();public Handler(){ALL.add(this);}')
    result['android/os/Handler.java'] = result['android/os/Handler.java'].replace('public Handler(Looper looper){}','public Handler(Looper looper){ALL.add(this);}')
    result['android/content/ContentResolver.java'] = result['android/content/ContentResolver.java'].replace('public static final java.util.Set<String> records', '''public static volatile boolean homeFail;public static final java.util.Map<String,Object> home=new java.util.concurrent.ConcurrentHashMap<>();public static final java.util.concurrent.atomic.AtomicInteger homeWrites=new java.util.concurrent.atomic.AtomicInteger();
 public static final java.util.Set<String> records''').replace('if(method.equals("transfer-record")){', '''if(method.equals("home-update")){homeWrites.incrementAndGet();if(homeFail)throw new IllegalStateException("provider outage");for(String key:data.keySet())home.put(key,data.get(key));}else if(method.equals("transfer-record")){''')
    result['android/util/LruCache.java'] = '''package android.util;public class LruCache<K,V> {private final java.util.LinkedHashMap<K,V> data=new java.util.LinkedHashMap<>();public LruCache(int n){}protected int sizeOf(K k,V v){return 1;}public V get(K k){return data.get(k);}public V put(K k,V v){return data.put(k,v);}public void evictAll(){data.clear();}}'''
    result['android/graphics/Rect.java'] = result.get('android/graphics/Rect.java', 'package android.graphics;public class Rect {public int left,top,right,bottom;public Rect(){}}')
    result['android/location/LocationListener.java'] = 'package android.location;public interface LocationListener {}'
    result['android/location/LocationManager.java'] = '''package android.location;public class LocationManager {public boolean failRemove;public int removals;public void removeUpdates(LocationListener listener){if(failRemove)throw new IllegalStateException("location unregister failed");removals++;}}'''
    result['android/view/ViewTreeObserver.java'] = result['android/view/ViewTreeObserver.java'].replace('public class ViewTreeObserver {', 'public class ViewTreeObserver {public interface OnWindowFocusChangeListener{void onWindowFocusChanged(boolean focus);}public void addOnWindowFocusChangeListener(OnWindowFocusChangeListener v){}public void removeOnWindowFocusChangeListener(OnWindowFocusChangeListener v){}')
    result['android/widget/SeekBar.java'] = '''package android.widget;public class SeekBar extends ProgressBar {public int maximum,progress;public interface OnSeekBarChangeListener{void onProgressChanged(SeekBar v,int p,boolean user);void onStartTrackingTouch(SeekBar v);void onStopTrackingTouch(SeekBar v);}public SeekBar(android.content.Context c){super(c);}public void setMax(int n){maximum=n;}public int getMax(){return maximum;}public void setProgress(int n){progress=n;}public int getProgress(){return progress;}public void setProgressBackgroundTintList(android.content.res.ColorStateList c){}public void setOnSeekBarChangeListener(OnSeekBarChangeListener l){}}'''
    result['android/view/View.java'] = result['android/view/View.java'].replace('public boolean hasWindowFocus(){return true;}', 'public boolean windowFocus=true;public boolean hasWindowFocus(){return windowFocus;}public boolean getGlobalVisibleRect(android.graphics.Rect area){return isShown();}')
    result['android/view/ViewTreeObserver.java'] = result['android/view/ViewTreeObserver.java'].replace('public void addOnWindowFocusChangeListener(OnWindowFocusChangeListener v){}public void removeOnWindowFocusChangeListener(OnWindowFocusChangeListener v){}', 'public final java.util.Set<OnWindowFocusChangeListener> focus=new java.util.HashSet<>();public void addOnWindowFocusChangeListener(OnWindowFocusChangeListener v){focus.add(v);}public void removeOnWindowFocusChangeListener(OnWindowFocusChangeListener v){focus.remove(v);}')
    result['com/tencent/mm/ui/LauncherUI.java'] = 'package com.tencent.mm.ui;public class LauncherUI extends android.app.Activity {public static LauncherUI instance;public static LauncherUI getInstance(){return instance;}public void onCreate(android.os.Bundle b){}public void onPause(){}public void onResume(){}public void onDestroy(){}public void onWindowFocusChanged(boolean f){}}'
    result['android/view/View.java'] = result['android/view/View.java'].replace('public boolean postDelayed(', 'public void postOnAnimation(Runnable callback){post(callback);}public boolean postDelayed(')
    result['android/view/View.java'] = result['android/view/View.java'].replace('public class View implements ViewParent {', 'public class View implements ViewParent {protected void onDraw(android.graphics.Canvas c){}public void dispatchDraw(android.graphics.Canvas c){}public int getSystemUiVisibility(){return 0;}public void setSystemUiVisibility(int value){}')
    result['android/content/BroadcastReceiver.java'] = 'package android.content;public abstract class BroadcastReceiver {public BroadcastReceiver(){}public abstract void onReceive(Context context,Intent intent);}'
    result['com/tencent/mm/plugin/setting/ui/setting_new/MainSettingsUI.java'] = 'package com.tencent.mm.plugin.setting.ui.setting_new;public class MainSettingsUI extends android.app.Activity {}'
    result['com/tencent/mm/plugin/mall/ui/MallIndexUIv2.java'] = 'package com.tencent.mm.plugin.mall.ui;public class MallIndexUIv2 extends android.app.Activity {}'
    result['android/content/Intent.java'] = result['android/content/Intent.java'].replace('public Intent setClassName(String owner,String name)', 'public Intent setClassName(Context owner,String name){return setClassName(owner.getPackageName(),name);}public Intent setClassName(String owner,String name)')
    result['com/tencent/mm/ui/chatting/component/v2.java'] = 'package com.tencent.mm.ui.chatting.component;public class v2 {public void y0(){}}'
    # EntryLifecycleSharingChecks is part of the existing home fixture graph.
    # Reuse its exact native declarations without replacing existing functional bodies.
    from check_entry_lifecycle_sharing import FIXTURES as entry_declarations
    for name in ('com/tencent/mm/ui/MoreTabUI.java', 'com/tencent/mm/ui/conversation/MainUI.java',
                 'com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java', 'com/tencent/mm/ui/KeyboardLinearLayout.java'):
        result.setdefault(name, entry_declarations[name])
    result['android/widget/TextView.java'] = result['android/widget/TextView.java'].replace(
        'public class TextView extends android.view.View {',
        'public class TextView extends android.view.View {public float shadowRadius;public int shadowColor;public void setShadowLayer(float radius,float dx,float dy,int color){shadowRadius=radius;shadowColor=color;}')
    return result
