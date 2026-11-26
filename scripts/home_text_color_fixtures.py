"""Additional explicit 3180/widget doubles for the production homepage-colour installer."""
def build(work):
    from pathlib import Path
    paths = {}
    paths['android/graphics/Color.java'] = '''package android.graphics;public class Color {
 public static final int RED=0xffff0000,TRANSPARENT=0;
 public static int parseColor(String value){String hex=value.substring(1);long color=Long.parseLong(hex,16);return (int)(hex.length()==6?color|0xff000000L:color);}
}'''
    def add(name, source): paths[name] = source
    add('android/util/LruCache.java', '''package android.util;
public class LruCache<K,V> {
 private final int capacity;private final java.util.LinkedHashMap<K,V> values=new java.util.LinkedHashMap<>(16,.75f,true);
 public LruCache(int maximum){capacity=maximum;}public V get(K key){return values.get(key);}
 public V put(K key,V value){V previous=values.put(key,value);while(values.size()>capacity)values.remove(values.keySet().iterator().next());return previous;}
 public void evictAll(){values.clear();}public int size(){return values.size();}
}''')
    add('android/widget/CompoundButton.java', 'package android.widget;public class CompoundButton extends TextView {public CompoundButton(android.content.Context c){super(c);}}')
    add('androidx/recyclerview/widget/k3.java', 'package androidx.recyclerview.widget;public class k3 {public android.view.View itemView;}')
    add('com/tencent/mm/ui/LauncherUI.java', 'package com.tencent.mm.ui;public class LauncherUI extends android.app.Activity {}')
    add('com/tencent/mm/ui/contact/ContactHeader.java', 'package com.tencent.mm.ui.contact;public class ContactHeader extends android.widget.RelativeLayout {public ContactHeader(android.content.Context c){super(c);}}')
    for owner in ('com.tencent.mm.ui.conversation.o2', 'com.tencent.mm.ui.contact.e', 'com.tencent.mm.ui.base.preference.g0'):
        package, name = owner.rsplit('.', 1)
        add(owner.replace('.', '/')+'.java', f'''package {package};public class {name} implements android.widget.ListAdapter {{
public android.view.View getView(int position,android.view.View convert,android.view.ViewGroup parent){{return convert;}}}}''')
    add('com/tencent/mm/ui/gd.java', '''package com.tencent.mm.ui;public class gd {
public android.view.View onCreateView(String name,android.content.Context c,android.util.AttributeSet attributes){return null;}}''')
    add('jo5/s.java', 'package jo5;public class s {public android.view.View root;}')
    add('jo5/z.java', 'package jo5;public class z {}')
    add('com/tencent/mm/storage/k4.java', 'package com.tencent.mm.storage;public class k4 {}')
    add('jo5/i0.java', '''package jo5;public class i0 {
public final void a(int p,s holder,z item,com.tencent.mm.storage.k4 message){}
public final void b(s holder,android.view.View row){holder.root=row;row.setTag(holder);}}''')
    text = (work/'fixtures/com/tencent/mm/view/recyclerview/WxRecyclerAdapter.java').read_text()
    text = text.replace('public class WxRecyclerAdapter {', '''public class WxRecyclerAdapter {
 public void O(androidx.recyclerview.widget.k3 holder,int p){}
 public void P(androidx.recyclerview.widget.k3 holder,int p,java.util.List<Object> payload){}''')
    add('com/tencent/mm/view/recyclerview/WxRecyclerAdapter.java', text)
    text = (work/'textcolor/src/android/view/View.java').read_text()
    text = text.replace('public Object getTag(int key)', 'public int[] getDrawableState(){return new int[0];}public Object getTag(int key)')
    add('android/view/View.java', text)
    text = (work/'textcolor/src/android/widget/TextView.java').read_text()
    text = text.replace('public float getTextSize()', 'public android.text.Layout getLayout(){return null;}public float getTextSize()')
    add('android/widget/TextView.java', text)
    text = (work/'textcolor/src/android/content/res/ColorStateList.java').read_text()
    text = text.replace('public int getDefaultColor()', 'public int getColorForState(int[] states,int fallback){return color;}public int getDefaultColor()')
    add('android/content/res/ColorStateList.java', text)
    add('com/tencent/mm/ui/base/NoMeasuredTextView.java', '''package com.tencent.mm.ui.base;
public class NoMeasuredTextView extends android.view.View {
 private android.content.res.ColorStateList colors=android.content.res.ColorStateList.valueOf(0xff123456);
 private final android.graphics.Paint paint=new android.graphics.Paint();private CharSequence text="native label";
 public NoMeasuredTextView(android.content.Context c){super(c);}public CharSequence getText(){return text;}
 public void setText(CharSequence value){text=value;}public float getTextSize(){return 16;}
 public android.content.res.ColorStateList getTextColors(){return colors;}public int getCurrentTextColor(){return colors.getDefaultColor();}
 public void setTextColor(android.content.res.ColorStateList value){colors=value;}
 public void setTextColor(int value){colors=android.content.res.ColorStateList.valueOf(value);}
 public android.graphics.Paint getPaint(){return paint;}public android.text.Layout getLayout(){return null;}
}''')
    add('android/widget/ListAdapter.java', 'package android.widget;public interface ListAdapter {}')
    add('android/widget/AdapterView.java', 'package android.widget;public class AdapterView<T> extends android.view.ViewGroup {public AdapterView(android.content.Context c){super(c);}}')
    add('android/widget/ListView.java', '''package android.widget;public class ListView extends AdapterView<Object> {
 public ListView(android.content.Context c){super(c);}private ListAdapter adapter;
 public void setAdapter(ListAdapter value){adapter=value;}public ListAdapter getAdapter(){return adapter;}
 public int getFirstVisiblePosition(){return 0;}public int getHeaderViewsCount(){return 0;}
 public int getFooterViewsCount(){return 0;}public int getCount(){return getChildCount();}
}''')
    add('android/widget/HeaderViewListAdapter.java', 'package android.widget;public class HeaderViewListAdapter implements ListAdapter {private final ListAdapter wrapped;public HeaderViewListAdapter(ListAdapter value){wrapped=value;}public ListAdapter getWrappedAdapter(){return wrapped;}}')
    add('androidx/recyclerview/widget/RecyclerView.java', 'package androidx.recyclerview.widget;public class RecyclerView extends android.view.ViewGroup {public RecyclerView(android.content.Context c){super(c);}}')
    return paths