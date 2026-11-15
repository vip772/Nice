"""3180 exact declarations with explicit JVM Android/menu/process bodies; never kills a device."""

def extend(fixtures):
    result = dict(fixtures)
    result['android/util/SparseArray.java'] = '''package android.util;
public class SparseArray<T> {
 private final java.util.TreeMap<Integer,T> values=new java.util.TreeMap<>();
 public SparseArray(){}public SparseArray(int capacity){}
 public int size(){return values.size();}public T get(int key){return values.get(key);}
 public void put(int key,T value){values.put(key,value);}public void clear(){values.clear();}
 public int keyAt(int index){return new java.util.ArrayList<>(values.keySet()).get(index);}
 public T valueAt(int index){return values.get(keyAt(index));}public void removeAt(int index){values.remove(keyAt(index));}
 public int indexOfValue(T value){int i=0;for(T item:values.values()){if(item==value)return i;i++;}return -1;}
}'''
    result['android/widget/BaseAdapter.java'] = '''package android.widget;
public class BaseAdapter {public int changes;public boolean failing;
 public void notifyDataSetChanged(){changes++;if(failing)throw new IllegalStateException("refresh fixture");}}
'''
    result['android/os/Process.java'] = '''package android.os;
public final class Process {
 public static int kills,lastPid;public static boolean failing,returns;public static Runnable beforeReturn;
 public static class Stopped extends Error {private static final long serialVersionUID=1L;}
 public static int myPid(){return 3180;}
 public static void killProcess(int pid){kills++;lastPid=pid;if(failing)throw new SecurityException("kill fixture");
   if(!returns)throw new Stopped();if(beforeReturn!=null)beforeReturn.run();}
}'''
    result['com/tencent/mm/ui/ug.java'] = '''package com.tencent.mm.ui;
public class ug {public final String a,e;public final int b,c,d;
 public ug(int id,String title,String unused,int icon,int color){a=title;e="";b=icon;c=id;d=color;}}
'''
    result['com/tencent/mm/ui/tg.java'] = '''package com.tencent.mm.ui;
public class tg {public boolean a;public final ug b;public tg(ug item){b=item;}}
'''
    result['com/tencent/mm/ui/rg.java'] = 'package com.tencent.mm.ui;public class rg extends android.widget.BaseAdapter {}'
    result['com/tencent/mm/ui/tools/hd.java'] = '''package com.tencent.mm.ui.tools;
public class hd {public int shows,dismisses;public boolean failShow,failDismiss;
 public boolean d(int offset){shows++;if(failShow)throw new IllegalStateException("show fixture");return true;}
 public void a(){dismisses++;if(failDismiss)throw new IllegalStateException("dismiss fixture");}}
'''
    result['com/tencent/mm/ui/wg.java'] = '''package com.tencent.mm.ui;
public class wg extends com.tencent.mm.ui.tools.hd {
 public android.util.SparseArray<tg> s;public rg r=new rg();public int clicks,lastId;
 public wg(android.util.SparseArray<tg> items){s=items;}
 public void onItemClick(android.widget.AdapterView<?> parent,android.view.View view,int position,long id){clicks++;lastId=s.get(position).b.c;}}
'''
    return result
