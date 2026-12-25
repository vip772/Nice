"""Execute production content selection/badge lifecycle against explicit Java view doubles.
No Android renderer/emulator: this verifies selection, timing and cleanup, not pixels.
"""
from pathlib import Path
import subprocess
import tempfile
import re
root = Path(__file__).resolve().parents[1]
content = root / 'runtime/src/main/java/com/nice/mm/runtime/features/antirecall/RecallContent.java'
badge = root / 'runtime/src/main/java/com/nice/mm/runtime/platform/RecallBadge.java'
motion = badge.with_name('RecallMotion.java')
core = root / 'core/src/main/java/com/nice/mm/core'
settings = [core / name for name in ('feature/AntiRecallSettings.java', 'config/SettingKey.java', 'config/BackupPolicy.java', 'lifecycle/DeferredCleanup.java')]
fixtures = {
'android/os/Looper.java': 'package android.os; public class Looper {public static Looper getMainLooper(){return null;}public static Looper myLooper(){return null;}}',
'android/view/animation/AnimationUtils.java': 'package android.view.animation; public class AnimationUtils { public static long now; public static long currentAnimationTimeMillis(){return now;} }',
'android/graphics/Matrix.java': 'package android.graphics;public class Matrix {public float degrees;public void setRotate(float v){degrees=v;}}',
'android/graphics/Shader.java': 'package android.graphics; public class Shader { public static float angle; public void setLocalMatrix(Matrix m){angle=m.degrees;} }',
'android/graphics/SweepGradient.java': 'package android.graphics; public class SweepGradient extends Shader { public static int builds;public static int[] last; public SweepGradient(float x,float y,int[] c,float[] t){builds++;last=c;} }',
'android/graphics/Path.java': """package android.graphics; public class Path {
 public int points; public float x,y; public static int builds; public Path(){builds++;}
 public void rewind(){points=0;} public void close(){} public void moveTo(float a,float b){lineTo(a,b);}
 public void lineTo(float a,float b){if(!Float.isFinite(a+b))throw new AssertionError(); x=a;y=b;points++;}
}""",
'android/graphics/Rect.java': '''package android.graphics; public class Rect { public int left,right; public void set(int l,int t,int r,int b){left=l;right=r;} public int width(){return right-left;} }''',
'android/graphics/Canvas.java': '''package android.graphics; public class Canvas { public int lines,paths,circles; public float x,y,lastX,lastY;
 public void drawPath(Path p,Paint paint){if(p.points<2||p.points>192)throw new AssertionError();paths++;lastX=p.x;lastY=p.y;}
 public void drawCircle(float a,float b,float r,Paint p){circles++;lastX=a;lastY=b;}
 public int save(){return 1;} public void translate(float a,float b){x=a;y=b;} public void scale(float a,float b){} public void drawLine(float a,float b,float c,float d,Paint p){lines++;} public void drawRoundRect(float a,float b,float c,float d,float e,float f,Paint p){lines++;} public void restoreToCount(int n){} }''',
'android/graphics/Color.java': 'package android.graphics; public class Color { public static int parseColor(String s){return (int)Long.parseLong(s.substring(1),16);} public static int rgb(int a,int b,int c){return 0;} }',
'android/graphics/ColorFilter.java': 'package android.graphics; public class ColorFilter {}',
'android/graphics/PixelFormat.java': 'package android.graphics; public class PixelFormat { public static final int TRANSLUCENT=1; }',
'android/graphics/Paint.java': '''package android.graphics; public class Paint { public static final int ANTI_ALIAS_FLAG=1; public enum Style{STROKE,FILL} public Shader setShader(Shader s){return s;} public enum Cap{ROUND} public enum Join{ROUND} public Paint(int n){} public void setColor(int n){} public void setStyle(Style s){} public void setStrokeCap(Cap c){} public void setStrokeJoin(Join j){} public void setStrokeWidth(float n){} public void setAlpha(int n){} public void setColorFilter(ColorFilter f){} }''',
'android/graphics/drawable/Drawable.java': '''package android.graphics.drawable; public abstract class Drawable { public abstract void draw(android.graphics.Canvas c); public abstract void setAlpha(int a); public abstract void setColorFilter(android.graphics.ColorFilter f); public abstract int getOpacity(); public void setBounds(int a,int b,int c,int d){} public int invalidations; public void invalidateSelf(){invalidations++;} }''',
'android/content/res/Resources.java': '''package android.content.res; public class Resources { public static class Metrics{ public float density=1; } public Metrics getDisplayMetrics(){return new Metrics();} }''',
'android/view/ViewParent.java': 'package android.view; public interface ViewParent { ViewParent getParent(); }',
'android/view/View.java': '''package android.view;
import java.util.*;
public class View implements ViewParent {
 public static final int VISIBLE=0; public int width=300,height=80,visibility=0,x; public boolean attached=true; public float alpha=1; public ViewParent parent;
 public final Set<Runnable> frames=new LinkedHashSet<>();
 public void postOnAnimation(Runnable r){if(!frames.add(r))throw new AssertionError("frame duplicated");}
 public boolean removeCallbacks(Runnable r){return frames.remove(r);}
 public final Set<OnLayoutChangeListener> layouts=new HashSet<>(); public final Set<OnAttachStateChangeListener> attaches=new HashSet<>();
 public interface OnLayoutChangeListener{ void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob); }
 public interface OnAttachStateChangeListener{void onViewAttachedToWindow(View v);void onViewDetachedFromWindow(View v);}
 public int getWidth(){return width;} public int getHeight(){return height;} public int getVisibility(){return visibility;} public int windowVisibility;public int getWindowVisibility(){return windowVisibility;} public ViewParent getParent(){return parent;}
 public float getAlpha(){return alpha;} public void setAlpha(float n){alpha=n;} public boolean isAttachedToWindow(){return attached;} public boolean isShown(){return attached&&visibility==0;}
 public android.content.res.Resources getResources(){return new android.content.res.Resources();}
 public void addOnLayoutChangeListener(OnLayoutChangeListener l){layouts.add(l);} public void removeOnLayoutChangeListener(OnLayoutChangeListener l){layouts.remove(l);}
 public void addOnAttachStateChangeListener(OnAttachStateChangeListener l){attaches.add(l);} public void removeOnAttachStateChangeListener(OnAttachStateChangeListener l){attaches.remove(l);}
 public void getLocationOnScreen(int[] a){a[0]=x;a[1]=0;} public ViewGroup.LayoutParams getLayoutParams(){return null;} public CharSequence getContentDescription(){return null;}
 public void layout(){for(var l:List.copyOf(layouts)) l.onLayoutChange(this,0,0,width,height,0,0,0,0);}
}''',
'android/view/ViewGroup.java': '''package android.view; public class ViewGroup extends View {
 public static class LayoutParams{public int width;}
 public static class Overlay{ public final java.util.Set<android.graphics.drawable.Drawable> items=new java.util.HashSet<>(); public void add(android.graphics.drawable.Drawable d){items.add(d);} public boolean failOnce;
 public void remove(android.graphics.drawable.Drawable d){
  if(failOnce){failOnce=false;throw new IllegalStateException("overlay cleanup");}items.remove(d);
 } }
 public final Overlay overlay=new Overlay(); public Overlay getOverlay(){return overlay;} public int getPaddingLeft(){return 0;} public int getPaddingRight(){return 0;} public int getChildCount(){return 0;}
 public void offsetDescendantRectToMyCoords(View v,android.graphics.Rect r){r.left+=v.x;r.right+=v.x;}
}''',
'android/widget/TextView.java': 'package android.widget; public class TextView extends android.view.View {}',
'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature; public class FeatureContext implements AutoCloseable { public boolean active=true; public <V> V setting(com.nice.mm.core.config.SettingKey<V> k){return k.defaultValue();} private final java.util.List<AutoCloseable> owned=new java.util.ArrayList<>(); public void own(AutoCloseable c){owned.add(c);} public <K,V> Cache<K,V> cache(){return new Cache<>();}
 public <K,V> Cache<K,V> cache(com.nice.mm.core.lifecycle.DeferredCleanup owner){return cache();}
 public void requestCleanup(){} public void reportCleanup(Throwable t){throw new AssertionError(t);}  public static class Cache<K,V>{public void put(K k,V v,long n){}} public boolean isActive(){return active;} public void report(Throwable t){throw new AssertionError(t);} public void close() throws Exception {active=false;for(int i=owned.size()-1;i>=0;i--)owned.get(i).close();} }''',
'com/nice/mm/runtime/platform/FeatureUi.java': 'package com.nice.mm.runtime.platform; public class FeatureUi { public boolean post(Runnable work){work.run();return true;} public void cleanup(Runnable r){r.run();} }',
'com/nice/mm/runtime/platform/RecallRecords.java': 'package com.nice.mm.runtime.platform; public class RecallRecords { public boolean contains(String t,long i,long s){return i==42;} }',
'com/nice/mm/runtime/features/antirecall/RecallAccess.java': '''package com.nice.mm.runtime.features.antirecall; import java.lang.reflect.*; class RecallAccess {static Method method(Class<?> c,String n)throws Exception{return c.getDeclaredMethod(n);} static Field field(Class<?> c,String n)throws Exception{for(;c!=null;c=c.getSuperclass()){try{return c.getDeclaredField(n);}catch(NoSuchFieldException e){}}throw new NoSuchFieldException(n);} static Object invoke(Method m,Object o)throws Exception{return m.invoke(o);} }''',
'com/tencent/mm/ui/chatting/viewitems/h0.java': '''package com.tencent.mm.ui.chatting.viewitems; public class h0 {public android.view.View clickArea,convertView,avatarIV,timeTV,userTV; public android.view.View getMainContainerView(){return clickArea;} }''',
'com/nice/mm/runtime/features/antirecall/RecallViewChecks.java': '''package com.nice.mm.runtime.features.antirecall;
import android.view.*; import com.nice.mm.runtime.platform.*; import com.nice.mm.core.feature.FeatureContext;
public class RecallViewChecks {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static View child(ViewGroup root,int w,int x){View v=new View();v.parent=root;v.width=w;v.x=x;return v;}
 public static void main(String[] args)throws Exception{
  FeatureContext context=new FeatureContext(); RecallContent select=new RecallContent(context,RecallViewChecks.class.getClassLoader());
  ViewGroup row=new ViewGroup();row.width=1000; var holder=new com.tencent.mm.ui.chatting.viewitems.ae();
  holder.clickArea=child(row,1000,0);holder.b=child(row,300,600);holder.avatarIV=child(row,60,930);
  check(select.select(holder,row)==holder.b,"full-width click must use virtual text getter");
  holder.clickArea=child(row,250,600);check(select.select(holder,row)==holder.clickArea,"valid click priority");
  holder.clickArea.parent=new ViewGroup();check(select.select(holder,row)==holder.b,"foreign click rejected");
  holder.b.visibility=8;check(select.select(holder,row)==null,"hidden content rejected, avatar excluded");holder.b.visibility=0;
  var card=new com.tencent.mm.ui.chatting.viewitems.bf();card.c=child(row,330,500);check(select.select(card,row)==card.c,"known card fallback");
  var generic=new com.tencent.mm.ui.chatting.viewitems.fl();generic.b=child(row,340,500);check(select.select(generic,row)==generic.b,"field fallback");
  RecallBadge badge=new RecallBadge(context,new FeatureUi(),new RecallRecords());
  holder.b.height=0;badge.bind(row,holder,select::select,"room",42,91,true);
  check(row.overlay.items.isEmpty()&&row.layouts.size()==1,"unlaid recalled row keeps one layout retry");
  holder.b.height=80;row.layout();check(row.overlay.items.size()==1&&holder.b.alpha==.5f,"first layout mounts marker and dims content");
  var drawable=row.overlay.items.iterator().next();var canvas=new android.graphics.Canvas();drawable.draw(canvas);check(canvas.lines>0,"marker issues drawing commands");
  badge.bind(row,holder,select::select,"room",42,91,true);check(row.overlay.items.iterator().next()==drawable&&holder.b.alpha==.5f,"payload rebind reuses marker without repeated dim");
  View old=holder.b;holder.b=child(row,320,550);row.layout();check(old.alpha==1&&old.layouts.isEmpty()&&holder.b.alpha==.5f,"content replacement restores prior target");
  badge.bind(row,holder,select::select,"room",43,92,true);check(row.overlay.items.isEmpty()&&holder.b.alpha==1&&row.layouts.isEmpty(),"row reuse clears recalled visuals");
   check(row.attaches.size()==1&&row.attaches.contains(drawable),"unmarked recycle retains the same attach observer for live marks");
   badge.bind(row,holder,select::select,"room",42,91,true);
   check(row.overlay.items.contains(drawable),"recalled bind reuses the retained drawable");
   holder.b.setAlpha(.8f);badge.bind(row,holder,select::select,"room",43,92,true);
   check(holder.b.alpha==.8f&&row.overlay.items.isEmpty(),"recycling preserves a native late alpha write");
   holder.b.setAlpha(1f);badge.bind(row,holder,select::select,"room",42,91,true);context.close();check(row.overlay.items.isEmpty()&&holder.b.alpha==1&&row.layouts.isEmpty()&&row.attaches.isEmpty(),"close releases visuals and listeners");
  System.out.println("PASS: production PL content selection, virtual getter, invalid click, card/field fallbacks, initial zero layout, drawing commands, payload reuse, content replacement, row reuse, close cleanup (view doubles, not Android pixels)");
 }
}'''
}
def holders(modern):
    text = content.read_text().split('String[] HOLDERS_3220 = {')[int(modern)]
    if modern:
        names = [ ('com.tencent.mm.ui.chatting.viewitems.' if prefix else '') + name
                  for prefix, name in re.findall(r'(ROW \+ )?"([\w.$]+)"', text) ]
    else:
        names = re.findall(r'^        "([\w.$]+)"', text, re.M)
    assert len(names) == len(set(names)) == 80
    return names


def view_sources(modern):
    sources = fixtures.copy()
    if modern:
        test = 'com/nice/mm/runtime/features/antirecall/RecallViewChecks.java'
        sources[test] = sources[test].replace('viewitems.ae()', 'viewitems.be()').replace(
            'viewitems.bf()', 'viewitems.cf()').replace('viewitems.fl()', 'viewitems.hl()')
    profile = 'V8080_3220' if modern else 'V8078_3180'
    sources['com/nice/mm/core/host/HostProfile.java'] = 'package com.nice.mm.core.host; public enum HostProfile { V8078_3180, V8080_3220 }'
    context = 'com/nice/mm/core/feature/FeatureContext.java'
    sources[context] = sources[context].replace('public boolean active=true;',
        'public com.nice.mm.core.host.HostProfile hostProfile(){return com.nice.mm.core.host.HostProfile.' + profile + ';} public boolean active=true;')
    for name in holders(modern):
        package, cls = name.rsplit('.', 1)
        override = 'public android.view.View getMainContainerView(){return b;}' if cls == ('be' if modern else 'ae') else ''
        # DEX allows Java keywords as class names. Compile an equal-length alias, then rename its class descriptor.
        source_cls = 'ix' if cls == 'if' else cls
        fields = 'b,c,q,f' if modern and cls == 'id' else 'b,c,q,e,f'
        sources[package.replace('.', '/')+'/'+source_cls+'.java'] = f'package {package}; public class {source_cls} extends com.tencent.mm.ui.chatting.viewitems.h0 {{public android.view.View {fields}; {override}}}'
    return sources


def fix_alias(output):
    alias = output / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))


if __name__ == '__main__':
    for modern in (False, True):
        with tempfile.TemporaryDirectory(prefix='nice-recall-views-') as directory:
            print('Checking recall views', '3220' if modern else '3180', flush=True)
            work = Path(directory)
            paths = []
            for name, source in view_sources(modern).items():
                path = work / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(source)
                paths.append(path)
            output = work / 'classes'
            subprocess.run(['javac', '--release', '17', '-d', str(output), str(content), str(badge), str(motion), *map(str, settings), *map(str, paths)], check=True)
            if not modern:
                fix_alias(output)
            subprocess.run(['java', '-cp', str(output), 'com.nice.mm.runtime.features.antirecall.RecallViewChecks'], check=True)
