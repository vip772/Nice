"""Explicit Android/WeChat density-boundary doubles; not ART, AssetManager or WebView tests."""
FIXTURES = {
'android/os/Looper.java': '''package android.os;
public final class Looper { private static final Looper MAIN = new Looper();
 public static Looper myLooper(){return null;} public static Looper getMainLooper(){return MAIN;} }''',
'android/util/DisplayMetrics.java': '''package android.util;
public class DisplayMetrics {
 public int densityDpi=480,widthPixels=1080,heightPixels=2400;
 public float density=3f,scaledDensity=3.6f,xdpi=440f,ydpi=441f;
 public void setTo(DisplayMetrics v){densityDpi=v.densityDpi;density=v.density;scaledDensity=v.scaledDensity;
 widthPixels=v.widthPixels;heightPixels=v.heightPixels;xdpi=v.xdpi;ydpi=v.ydpi;}
}''',
'android/content/res/Configuration.java': '''package android.content.res;
public class Configuration {
 public int densityDpi=480,screenWidthDp=360,screenHeightDp=800,smallestScreenWidthDp=360,uiMode=32,orientation=1;
 public float fontScale=1.2f;
 public Configuration(){} public Configuration(Configuration v){setTo(v);}
 public void setTo(Configuration v){densityDpi=v.densityDpi;screenWidthDp=v.screenWidthDp;screenHeightDp=v.screenHeightDp;
 smallestScreenWidthDp=v.smallestScreenWidthDp;uiMode=v.uiMode;fontScale=v.fontScale;orientation=v.orientation;}
}''',
'android/content/res/CompatibilityInfo.java': 'package android.content.res; public class CompatibilityInfo {}',
'android/content/res/ResourcesImpl.java': '''package android.content.res;
import android.util.DisplayMetrics;import fixture.DensityHooks;
public class ResourcesImpl {
 public final Configuration config=new Configuration(); public final DisplayMetrics metrics=new DisplayMetrics(); public int updates;
 public void updateConfiguration(Configuration c,DisplayMetrics m,CompatibilityInfo i){DensityHooks.callVoid(ResourcesImpl.class,"updateConfiguration",this,
 new Class<?>[]{Configuration.class,DisplayMetrics.class,CompatibilityInfo.class},new Object[]{c,m,i},args->{
 updates++; if(args[0]!=null)config.setTo((Configuration)args[0]);if(args[1]!=null)metrics.setTo((DisplayMetrics)args[1]);return null;});}
}''',
'android/content/res/Resources.java': '''package android.content.res;
import android.util.DisplayMetrics;import fixture.DensityHooks;
public class Resources {
 public final ResourcesImpl impl=new ResourcesImpl();
 public DisplayMetrics getDisplayMetrics(){return (DisplayMetrics)DensityHooks.call(Resources.class,"getDisplayMetrics",this,new Class<?>[]{},new Object[]{},args->impl.metrics);}
 public Configuration getConfiguration(){return (Configuration)DensityHooks.call(Resources.class,"getConfiguration",this,new Class<?>[]{},new Object[]{},args->impl.config);}
 public int getDimensionPixelSize(int id){if(id<=0)throw new IllegalArgumentException();return Math.round(id*impl.metrics.density); }
 public void updateConfiguration(Configuration c,DisplayMetrics m){DensityHooks.callVoid(Resources.class,"updateConfiguration",this,
 new Class<?>[]{Configuration.class,DisplayMetrics.class},new Object[]{c,m},args->{impl.updateConfiguration((Configuration)args[0],(DisplayMetrics)args[1],null);return null;});}
}''',
'android/app/Application.java': '''package android.app;
import android.content.res.Resources;
public class Application { public final Resources resources=new Resources();
 public ClassLoader getClassLoader(){return getClass().getClassLoader();} public Resources getResources(){return resources;} }''',
'android/view/Display.java': '''package android.view;
import android.util.DisplayMetrics;import fixture.DensityHooks;
public class Display {
 public static int deviceDpi=480;
 private static DisplayMetrics device(){DisplayMetrics v=new DisplayMetrics();v.densityDpi=deviceDpi;v.density=deviceDpi/160f;v.scaledDensity=v.density*1.2f;return v;}
 public void getMetrics(DisplayMetrics m){DensityHooks.callVoid(Display.class,"getMetrics",this,new Class<?>[]{DisplayMetrics.class},new Object[]{m},a->{((DisplayMetrics)a[0]).setTo(device());return null;});}
 public void getRealMetrics(DisplayMetrics m){DensityHooks.callVoid(Display.class,"getRealMetrics",this,new Class<?>[]{DisplayMetrics.class},new Object[]{m},a->{((DisplayMetrics)a[0]).setTo(device());return null;});}
}''',
'com/tencent/mm/ui/gk.java': '''package com.tencent.mm.ui;
public class gk {public static android.util.DisplayMetrics u(){android.util.DisplayMetrics m=new android.util.DisplayMetrics();new android.view.Display().getMetrics(m);return m;}}''',
'le5/f.java': '''package le5;
import android.content.res.Configuration;import android.util.DisplayMetrics;import fixture.DensityHooks;
public class f {
 public static final DisplayMetrics saved=new DisplayMetrics();
 // Only the Smali-verified physical-density predicate/listener path, not the unrelated font migration branches.
 public static int recordedDpi, densityWrites, exitRequests;
 public void l(Configuration c,DisplayMetrics m){int old=recordedDpi;com.tencent.mm.ui.gk.u();int current=com.tencent.mm.ui.gk.u().densityDpi;
  if(old==0){recordedDpi=current;densityWrites++;}
  if(old!=0 && old!=current){recordedDpi=current;densityWrites++;exitRequests++;}}
 public DisplayMetrics e(){return (DisplayMetrics)DensityHooks.call(f.class,"e",this,new Class<?>[]{},new Object[]{},a->saved);}
 public static DisplayMetrics d(){return (DisplayMetrics)DensityHooks.call(f.class,"d",null,new Class<?>[]{},new Object[]{},a->{DisplayMetrics v=new DisplayMetrics();v.setTo(saved);return v;});}
 public Configuration b(Configuration c){return (Configuration)DensityHooks.call(f.class,"b",this,new Class<?>[]{Configuration.class},new Object[]{c},a->{Configuration copy=new Configuration((Configuration)a[0]);copy.densityDpi=e().densityDpi;return copy;});}
}''',
'le5/j.java': '''package le5; import android.content.res.Resources;import android.util.DisplayMetrics;import fixture.DensityHooks;
public class j extends Resources {
 public void updateConfiguration(android.content.res.Configuration c,DisplayMetrics m){f manager=new f();c=manager.b(c);m=manager.e();super.updateConfiguration(c,m);manager.l(c,m);}
 public DisplayMetrics getDisplayMetrics(){return (DisplayMetrics)DensityHooks.call(j.class,"getDisplayMetrics",this,new Class<?>[]{},new Object[]{},a->new f().e());} }''',
'com/tencent/mm/plugin/appbrand/widget/a.java': '''package com.tencent.mm.plugin.appbrand.widget;
import android.content.res.*;import android.util.DisplayMetrics;import fixture.DensityHooks;
public class a extends Resources {
 public DisplayMetrics getDisplayMetrics(){return (DisplayMetrics)DensityHooks.call(a.class,"getDisplayMetrics",this,new Class<?>[]{},new Object[]{},v->super.getDisplayMetrics());}
 public Configuration getConfiguration(){return (Configuration)DensityHooks.call(a.class,"getConfiguration",this,new Class<?>[]{},new Object[]{},v->super.getConfiguration());}
}''',
'com/tencent/mm/plugin/appbrand/ui/w9.java': '''package com.tencent.mm.plugin.appbrand.ui;
import android.content.res.*;import android.util.DisplayMetrics;import fixture.DensityHooks;
public final class w9 extends com.tencent.mm.plugin.appbrand.widget.a {
 public DisplayMetrics cached=new DisplayMetrics();public Configuration configuration=new Configuration();
 public DisplayMetrics getDisplayMetrics(){return (DisplayMetrics)DensityHooks.call(w9.class,"getDisplayMetrics",this,new Class<?>[]{},new Object[]{},v->cached);}
 public Configuration getConfiguration(){return (Configuration)DensityHooks.call(w9.class,"getConfiguration",this,new Class<?>[]{},new Object[]{},v->configuration);}
 public void c(Configuration cfg,DisplayMetrics m,boolean force){DensityHooks.callVoid(w9.class,"c",this,new Class<?>[]{Configuration.class,DisplayMetrics.class,boolean.class},new Object[]{cfg,m,force},v->{cached=le5.f.d();configuration=new Configuration((Configuration)v[0]);configuration.densityDpi=cached.densityDpi;super.updateConfiguration(configuration,cached);return null;});}
 public void updateConfiguration(Configuration cfg,DisplayMetrics m){c(cfg,m,true);}
}''',
'xc1/f.java': '''package xc1;
import android.content.res.Configuration;import android.util.DisplayMetrics;import fixture.DensityHooks;
public class f { public DisplayMetrics a(DisplayMetrics m,Configuration c){return (DisplayMetrics)DensityHooks.call(f.class,"a",this,new Class<?>[]{DisplayMetrics.class,Configuration.class},new Object[]{m,c},v->{DisplayMetrics copy=new DisplayMetrics();copy.setTo((DisplayMetrics)v[0]);copy.densityDpi=560;copy.density=3.5f;copy.scaledDensity=4.2f;return copy;});} }''',
}

# Native return bodies are explicit doubles; signatures and raw Display read are verified in 3180.
FIXTURES['com/tencent/mm/plugin/appbrand/platform/window/activity/r0.java'] = """package com.tencent.mm.plugin.appbrand.platform.window.activity;
import android.util.DisplayMetrics;
import fixture.DensityHooks;
public final class r0 {
 public static DisplayMetrics D(android.app.Activity activity, boolean subtractNavigation) {
  return (DisplayMetrics) DensityHooks.call(r0.class, "D", null,
   new Class<?>[]{android.app.Activity.class, boolean.class}, new Object[]{activity, subtractNavigation}, args -> {
    DisplayMetrics result = new DisplayMetrics(); new android.view.Display().getRealMetrics(result); return result;
   });
 }
}"""
FIXTURES['com/tencent/mm/plugin/appbrand/widget/halfscreen/f.java'] = """package com.tencent.mm.plugin.appbrand.widget.halfscreen;
import android.util.DisplayMetrics;
import fixture.DensityHooks;
public final class f {
 public static DisplayMetrics saved;
 public DisplayMetrics getVDisplayMetrics() {
  return (DisplayMetrics) DensityHooks.call(f.class, "getVDisplayMetrics", this,
   new Class<?>[]{}, new Object[]{}, args -> {
    DisplayMetrics result = new DisplayMetrics(); new android.view.Display().getRealMetrics(result);
    result.widthPixels = 640; result.heightPixels = 900; saved = result; return result;
   });
 }
}"""

# Precise 3180 alternate-window/Pinus boundary doubles. Kernel classes are deliberately
# loaded child-first, because the host loader cannot resolve the installed XWeb core.
FIXTURES.update({
'af/g.java': """package af;
import android.util.DisplayMetrics;
import fixture.DensityHooks;
public abstract class g {
 public final DisplayMetrics saved = new DisplayMetrics();
 public final DisplayMetrics getDisplayMetrics() {
  return (DisplayMetrics) DensityHooks.call(g.class, "getDisplayMetrics", this, new Class<?>[]{}, new Object[]{}, args -> saved);
 }
 public DisplayMetrics getVDisplayMetrics(boolean wide) {
  return (DisplayMetrics) DensityHooks.call(g.class, "getVDisplayMetrics", this, new Class<?>[]{boolean.class}, new Object[]{wide}, args -> {
   DisplayMetrics result=new DisplayMetrics();result.setTo(saved);result.widthPixels=wide?1280:640;result.heightPixels=900;return result;
  });
 }
}
""",
'n76/k.java': """package n76;public final class k {public static final l a=new l();}
""",
'n76/l.java': """package n76;
import fixture.DensityHooks;
public class l {
 public ClassLoader c=new fixture.PinusClassLoader();
 public int calls;
 public synchronized ClassLoader b() {
  return (ClassLoader) DensityHooks.call(l.class,"b",this,new Class<?>[]{},new Object[]{},args->{calls++;return c;});
 }
}
""",
'fixture/PinusClassLoader.java': """package fixture;
public final class PinusClassLoader extends ClassLoader {
 public PinusClassLoader(){super(PinusClassLoader.class.getClassLoader());}
 @Override protected synchronized Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
  if(!name.equals("org.chromium.ui.display.PhysicalDisplayAndroid"))return super.loadClass(name,resolve);
  Class<?> type=findLoadedClass(name);
  if(type==null)try(var input=getParent().getResourceAsStream(name.replace('.','/')+".class")){
   if(input==null)throw new ClassNotFoundException(name);
   byte[] bytes=input.readAllBytes();type=defineClass(name,bytes,0,bytes.length);
  }catch(java.io.IOException failure){throw new ClassNotFoundException(name,failure);}
  if(resolve)resolveClass(type);return type;
 }
}
""",
'org/chromium/ui/display/PhysicalDisplayAndroid.java': """package org.chromium.ui.display;
import fixture.DensityHooks;
/** The scale getter is the actual kernel contract; no native Chromium/UI is simulated. */
public final class PhysicalDisplayAndroid {
 public static float sForcedDIPScale;
 public static float getForcedDIPScale(){
  return (Float)DensityHooks.call(PhysicalDisplayAndroid.class,"getForcedDIPScale",null,new Class<?>[]{},new Object[]{},args->sForcedDIPScale);
 }
}
""",
})
