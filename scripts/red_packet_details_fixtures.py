"""Red-packet detail Android/3180 ABI doubles; never production compilation inputs."""
FIXTURES = {
'android/os/Looper.java': '''package android.os;public final class Looper {
 private static final Looper MAIN=new Looper();public static boolean main=true;
 public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return main?MAIN:null;}}''',
'android/os/Handler.java': '''package android.os;import java.util.*;public class Handler {
 private static final List<Runnable> work=new ArrayList<>();public static boolean reject;
 public Handler(Looper ignored){}public boolean post(Runnable r){if(reject)return false;work.add(r);return true;}
 public boolean postDelayed(Runnable r,long delay){return post(r);}public void removeCallbacks(Runnable r){work.remove(r);}
 public static void drain(){boolean old=Looper.main;Looper.main=true;try{int count=0;while(!work.isEmpty()){if(++count>10000)throw new AssertionError("queue loop");work.remove(0).run();}}finally{Looper.main=old;}}
 public static int pending(){return work.size();}}''',
'android/content/res/Resources.java': '''package android.content.res;public class Resources {
 public static int timeId=2131379870;public int getIdentifier(String name,String kind,String pkg){return name.equals("j6q")?timeId:0;}}''',
'android/content/Context.java': '''package android.content;public class Context {
 private final android.content.res.Resources resources=new android.content.res.Resources();
 public android.content.res.Resources getResources(){return resources;}public String getPackageName(){return "com.tencent.mm";}
 public ClassLoader getClassLoader(){return getClass().getClassLoader();}}''',
'android/app/Application.java':'package android.app;public class Application extends android.content.Context {}',
'android/view/View.java': '''package android.view;public class View {
 public static final int VISIBLE=0,GONE=8;public int id,visibility;public boolean rejectPost;public final android.content.Context context=new android.content.Context();
 public int getVisibility(){return visibility;}public android.content.Context getContext(){return context;}
 public android.content.res.Resources getResources(){return context.getResources();}
 @SuppressWarnings("unchecked") public <T extends View>T findViewById(int wanted){return id==wanted?(T)this:null;}
 public boolean post(Runnable r){return !rejectPost&&new android.os.Handler(android.os.Looper.getMainLooper()).post(r);}
 public boolean removeCallbacks(Runnable r){new android.os.Handler(android.os.Looper.getMainLooper()).removeCallbacks(r);return true;}}''',
'android/view/ViewGroup.java': '''package android.view;import java.util.*;public class ViewGroup extends View {
 public final List<View> children=new ArrayList<>();public void addView(View v){children.add(v);}public int getChildCount(){return children.size();}
 public View getChildAt(int i){return children.get(i);}@Override public <T extends View>T findViewById(int id){T own=super.findViewById(id);if(own!=null)return own;for(View child:children){T value=child.findViewById(id);if(value!=null)return value;}return null;}}''',
'android/widget/TextView.java': '''package android.widget;public class TextView extends android.view.View {
 private CharSequence text="";public boolean failSet;public int writes;public Runnable onWrite;
 public CharSequence getText(){return text;}public void setText(CharSequence value){if(failSet)throw new IllegalStateException("text fixture");writes++;text=value;if(onWrite!=null){Runnable action=onWrite;onWrite=null;action.run();}}}''',
'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;import com.nice.mm.core.host.*;import java.util.*;
public class HostEnvironment {public static long version=3180;public static String process="com.tencent.mm";public static ClassLoader loader=HostEnvironment.class.getClassLoader();
 public static void requireWorker(){if(android.os.Looper.main)throw new IllegalStateException("worker required");}
 public static HostIdentity capture(android.app.Application app){return new HostIdentity("com.tencent.mm",process,version,0,loader,List.of(new HostIdentity.Source("base.apk",1,1)));}}''',
'vv5/c.java':'package vv5;public interface c {}',
'vv5/s0.java': '''package vv5;import android.view.*;import android.widget.*;public class s0 {
 public View itemView;public boolean getters=true,setters=true;public s0(View root){itemView=root;}
 public View s(int id){return getters?itemView.findViewById(id):null;}
 public s0 v(int id,CharSequence text){if(!setters)throw new IllegalStateException("setter disabled");TextView t=itemView.findViewById(id);if(t!=null)t.setText(text);return this;}}''',
'com/tencent/mm/plugin/luckymoney/model/j5.java':'package com.tencent.mm.plugin.luckymoney.model;public class j5 {public String g;public j5(String time){g=time;}}',
'com/tencent/mm/plugin/luckymoney/ui/p3.java':'package com.tencent.mm.plugin.luckymoney.ui;public class p3 implements vv5.c {public com.tencent.mm.plugin.luckymoney.model.j5 d;public p3(String time){d=new com.tencent.mm.plugin.luckymoney.model.j5(time);}}',
'com/tencent/mm/plugin/luckymoney/model/o5.java': '''package com.tencent.mm.plugin.luckymoney.model;public class o5 {
 public static String f(android.content.Context c,long time){return (String)fixture.DensityHooks.call(o5.class,"f",null,new Class<?>[]{android.content.Context.class,long.class},new Object[]{c,time},a->"native-minute");}}''',
'com/tencent/mm/plugin/luckymoney/ui/t3.java': '''package com.tencent.mm.plugin.luckymoney.ui;import fixture.*;import java.util.*;public class t3 {
 public void h(vv5.s0 holder,vv5.c record,int first,int second,boolean changed,List<?> payload){DensityHooks.callVoid(t3.class,"h",this,
 new Class<?>[]{vv5.s0.class,vv5.c.class,int.class,int.class,boolean.class,List.class},new Object[]{holder,record,first,second,changed,payload},args->{
 long time=Long.parseLong(((p3)args[1]).d.g)*1000;
 String formatted=com.tencent.mm.plugin.luckymoney.model.o5.f(new android.content.Context(),time);
 android.widget.TextView view=((vv5.s0)args[0]).itemView.findViewById(2131379870);if(view!=null)view.setText(formatted);return null;});}}''',
}
for name in ('h6', 'x5'):
    FIXTURES[f'com/tencent/mm/plugin/luckymoney/model/{name}.java'] = f'''package com.tencent.mm.plugin.luckymoney.model;import org.json.*;import fixture.*;public class {name} {{
 public String title;public void onGYNetEnd(int code,String error,JSONObject json){{DensityHooks.callVoid({name}.class,"onGYNetEnd",this,
 new Class<?>[]{{int.class,String.class,JSONObject.class}},new Object[]{{code,error,json}},a->{{title=((JSONObject)a[2]).optString("headTitle");return null;}});}}}}
'''

FIXTURES['com/tencent/mm/plugin/luckymoney/model/AltDetails.java'] = 'package com.tencent.mm.plugin.luckymoney.model;public class AltDetails {\n public String cgi(){return "/cgi-bin/mmpay-bin/qrydetailwxhb";}\n public void onGYNetEnd(int code,String error,org.json.JSONObject json){}\n public static String format(android.content.Context c,long timestamp){return "native";}\n}'
FIXTURES['com/tencent/mm/plugin/luckymoney/model/h6.java'] = FIXTURES['com/tencent/mm/plugin/luckymoney/model/h6.java'].replace('public String title;', 'public String title;public String sendId="synthetic";')
