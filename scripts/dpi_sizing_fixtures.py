"""Smali-backed native pixel/SVG cache boundaries; no real Canvas/ART or device order evidence."""
FIXTURES = {
'android/view/View.java': '''package android.view;
public class View {
 public static final int VISIBLE=0;
 private final int id;
 private int minimum;
 public int searches;
 public View content,icon;
 public View(int id,int minimum){this.id=id;this.minimum=minimum;}
 public int getVisibility(){return VISIBLE;}
 public int getId(){return id;}
 public int getMinimumHeight(){return minimum;}
 public void setMinimumHeight(int height){minimum=height;}
 public View findViewById(int key){
  searches++;
  if(content!=null && content.id==key)return content;
  return icon!=null && icon.id==key?icon:null;
 }
}''',
'android/view/ViewGroup.java': '''package android.view;
public class ViewGroup extends View {public ViewGroup(){super(0,0);}}''',
# g0 passes the recycled root; Preference only inflates when that argument is null.
'com/tencent/mm/ui/base/preference/Preference.java': '''package com.tencent.mm.ui.base.preference;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import fixture.DensityHooks;
public class Preference {
 public static final String BIND="t";
 public static final int LAYOUT=0x7f0e15ac, ROOT=0x7f0a5ba2;
 public int F=LAYOUT;
 public final Context d;
 public final int I;
 public float scale=1f;
 public int inflations,binds;
 public Preference(Context context,int snapshot){d=context;I=snapshot;}
 protected void bind(View row){if(row.content!=null)row.content.setMinimumHeight((int)(I*scale));}
 public View t(View recycled,ViewGroup parent){
  return (View)DensityHooks.call(Preference.class,BIND,this,new Class<?>[]{View.class,ViewGroup.class},
      new Object[]{recycled,parent},args->{
       View row=(View)args[0];
       if(row==null){
        inflations++;
        row=new View(ROOT,d.getResources().getDimensionPixelSize(0x7f0700b3));
        row.content=new View(0x7f0a1633,row.getMinimumHeight());
        row.icon=new View(0x7f0a49b5,row.getMinimumHeight());
       }
       binds++;bind(row);return row;
      });
 }
}''',
'com/tencent/mm/ui/base/preference/IconPreference.java': '''package com.tencent.mm.ui.base.preference;
import android.content.Context;
import android.view.View;
public class IconPreference extends Preference {
 public final int X1,W1;
 public IconPreference(Context owner,int saved,int override){super(owner,saved);X1=saved;W1=override;}
 @Override protected void bind(View row){
  super.bind(row);
  if(row.icon!=null)row.icon.setMinimumHeight(W1==-1?X1:W1);
 }
}''',
'android/graphics/drawable/Drawable.java': '''package android.graphics.drawable;
public class Drawable {private final int width;public Drawable(int w){width=w;}public int getIntrinsicWidth(){return width;}}''',
'ke5/a.java': '''package ke5;
import android.content.Context;import fixture.DensityHooks;import java.util.*;
public class a {
 public static final Map<Integer,Integer> cache=new HashMap<>();public static int nativeCalls;
 public static int f(Context context,int id){return (Integer)DensityHooks.call(a.class,"f",null,new Class<?>[]{Context.class,int.class},new Object[]{context,id},args->{
 nativeCalls++;Context c=(Context)args[0];int key=(Integer)args[1];if(c==null)return 0;
 Integer v=cache.get(key);if(v==null||v<=0){v=c.getResources().getDimensionPixelSize(key);cache.put(key,v);}return v;});}
}''',
'uh5/b.java': '''package uh5;public class b {public static boolean nativeMode;public static boolean b(){return nativeMode;}}''',
# SVG code units (72 legacy vs 24 modern) and cache keys follow th5.a.e, not an alternate renderer.
'th5/a.java': '''package th5;
import android.content.res.Resources;import android.graphics.drawable.Drawable;import fixture.DensityHooks;import java.util.*;
public class a {
 public static volatile Float g,h;public static final Map<Integer,Integer> defaults=new HashMap<>();public static final Map<String,Integer> scaled=new HashMap<>();
 public static boolean f(Resources r,int id){if(id<0)throw new IllegalArgumentException();return id%2==0;}
 public static Drawable e(Resources r,int id,float scale){return (Drawable)DensityHooks.call(a.class,"e",null,
 new Class<?>[]{Resources.class,int.class,float.class},new Object[]{r,id,scale},args->{
 Resources res=(Resources)args[0];int key=(Integer)args[1];float s=(Float)args[2];if(key==0)return null;
 float density=res.getDisplayMetrics().density;boolean modern=f(res,key);int units=modern?1:3,base=modern?24:72;
 if(uh5.b.b())return new Drawable((int)(base/(float)units*density*(s>0?s:1)));
 if(modern){if(h==null)h=density;}else{if(g==null)g=density/3f;}
 float factor=(modern?h:g)*(s>0?s:1);Integer w;
 if(s<=0){w=defaults.get(key);if(w==null){w=(int)(base*factor);defaults.put(key,w);}}
 else {String k=key+"_scale_"+s;w=scaled.get(k);if(w==null){w=(int)(base*factor);scaled.put(k,w);}}
 return new Drawable(w);});}
}''',
}
