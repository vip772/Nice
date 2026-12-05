"""Smali-backed native pixel/SVG cache boundaries; no real Canvas/ART or device order evidence."""
FIXTURES = {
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
