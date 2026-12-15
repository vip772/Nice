"""3180 and 3220 declarations with explicit JVM Android/menu/process bodies; never kills a device."""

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
    result['com/tencent/mm/ui/rg.java'] = """package com.tencent.mm.ui;
public class rg extends android.widget.BaseAdapter {
 public final wg d;public int renders;public boolean failRender,omitIcon,wrongIcon,nullDrawable,failTint;
 public rg(wg helper){d=helper;}
 public android.view.View getView(int position,android.view.View unused,android.view.ViewGroup parent){
  renders++;if(failRender)throw new IllegalStateException("render fixture");
  var context=new android.content.Context();var row=new android.widget.FrameLayout(context);
  var label=new android.widget.TextView(context);label.setId(0x7f0a6b08);label.setText(d.s.get(position).b.a);row.addView(label);
  if(!omitIcon){android.view.View icon=wrongIcon?new android.view.View(context):new android.widget.ImageView(context);icon.setId(0x7f0a38f8);
   if(icon instanceof android.widget.ImageView image){image.failTint=failTint;if(!nullDrawable)image.setImageResource(d.s.get(position).b.b);}row.addView(icon);}
  return row;
 }
}"""
    result['com/tencent/mm/ui/tools/hd.java'] = '''package com.tencent.mm.ui.tools;
public class hd {public int shows,dismisses;public boolean failShow,failDismiss;
 public boolean d(int offset){shows++;if(failShow)throw new IllegalStateException("show fixture");return true;}
 public void a(){dismisses++;if(failDismiss)throw new IllegalStateException("dismiss fixture");}}
'''
    result['com/tencent/mm/ui/wg.java'] = '''package com.tencent.mm.ui;
public class wg extends com.tencent.mm.ui.tools.hd {
 public android.util.SparseArray<tg> s;public rg r=new rg(this);public int clicks,lastId;
 public android.content.Context t;
 public wg(android.util.SparseArray<tg> items){s=items;}
 public void onItemClick(android.widget.AdapterView<?> parent,android.view.View view,int position,long id){clicks++;lastId=s.get(position).b.c;}}
'''
    result['android/graphics/PorterDuff.java'] = 'package android.graphics;public class PorterDuff {public enum Mode {SRC_IN}}'
    result['android/graphics/drawable/Drawable.java'] = result['android/graphics/drawable/Drawable.java'].replace('public class Drawable {', """public class Drawable {
 public static class State {public int tint=0xff222222;}
 private State state=new State();public boolean mutated;public int tintWrites;
 public Drawable(){}public Drawable(State shared){state=shared;}
 public Drawable mutate(){if(!mutated){State copy=new State();copy.tint=state.tint;state=copy;mutated=true;}return this;}
 public void setTint(int color){state.tint=color;tintWrites++;}public int tint(){return state.tint;}
""")
    result['android/widget/ImageView.java'] = """package android.widget;
public class ImageView extends android.view.View {
 public static final android.graphics.drawable.Drawable.State SHARED=new android.graphics.drawable.Drawable.State();
 private android.graphics.drawable.Drawable drawable;private android.content.res.ColorStateList tint;
 public android.graphics.PorterDuff.Mode mode,filterMode;public int filter,tintWrites;public boolean failTint;
 public ImageView(android.content.Context context){super(context);}
 public void setImageResource(int resource){drawable=new android.graphics.drawable.Drawable(SHARED);}
 public void setImageDrawable(android.graphics.drawable.Drawable value){drawable=value;}
 public android.graphics.drawable.Drawable getDrawable(){return drawable;}
 public void setImageTintList(android.content.res.ColorStateList value){if(failTint)throw new IllegalStateException("tint fixture");tint=value;tintWrites++;}
 public android.content.res.ColorStateList getImageTintList(){return tint;}
 public void setImageTintMode(android.graphics.PorterDuff.Mode value){mode=value;}
 public void setColorFilter(int color,android.graphics.PorterDuff.Mode value){filter=color;filterMode=value;}
}
"""
    # Explicit platform doubles for the vector drawable and settings-launch boundary.
    result['android/content/ActivityNotFoundException.java'] = '''package android.content;
public class ActivityNotFoundException extends RuntimeException {private static final long serialVersionUID=1L;}'''
    result['com/nice/mm/runtime/entry/SettingsEntry.java'] = """package com.nice.mm.runtime.entry;
public final class SettingsEntry {public static int opens;public static boolean available=true;
 public static boolean failLaunch;public static boolean isReady(){return available;}
 public static boolean openSettings(){if(!available)return false;if(failLaunch)throw new android.content.ActivityNotFoundException();opens++;return true;}}"""
    result['android/graphics/ColorFilter.java'] = 'package android.graphics;public class ColorFilter {}'
    result['android/graphics/PixelFormat.java'] = 'package android.graphics;public class PixelFormat {public static final int TRANSLUCENT=-3;}'
    result['android/graphics/Rect.java'] = result['android/graphics/Rect.java'].replace('public int width()',
        'public float exactCenterX(){return (left+right)/2f;}public float exactCenterY(){return (top+bottom)/2f;}public int width()')
    result['android/graphics/drawable/Drawable.java'] = result['android/graphics/drawable/Drawable.java'].replace(
        'public void setBounds(int a,int b,int c,int d){}',
        'private final android.graphics.Rect bounds=new android.graphics.Rect();public android.graphics.Rect getBounds(){return bounds;}public void setBounds(int a,int b,int c,int d){bounds.set(a,b,c,d);}')
    result['android/graphics/drawable/Drawable.java'] = result['android/graphics/drawable/Drawable.java'].replace(
        'public class Drawable {', 'public class Drawable {public void invalidateSelf(){}public void setAlpha(int a){}public void setColorFilter(android.graphics.ColorFilter f){}public int getOpacity(){return -3;}')
    result['android/graphics/Paint.java'] = result['android/graphics/Paint.java'].replace(
        'public class Paint {', 'public class Paint {public enum Join {ROUND}public void setStrokeJoin(Join j){}public void setAlpha(int a){}public android.graphics.ColorFilter setColorFilter(android.graphics.ColorFilter f){return f;}')
    result['android/graphics/Path.java'] = result['android/graphics/Path.java'].replace(
        'public void moveTo(float a,float b){}', 'public final java.util.List<float[]> points=new java.util.ArrayList<>();public void moveTo(float a,float b){points.add(new float[]{a,b});}public void lineTo(float a,float b){points.add(new float[]{a,b});}')
    result['android/graphics/Canvas.java'] = """package android.graphics;public class Canvas {
 public int saves,restores,circles,paths;public float x,y,radius,sx,sy;
 public int save(){return ++saves;}public void restoreToCount(int value){restores++;}
 public void translate(float a,float b){}public void scale(float a,float b){sx=a;sy=b;}
 public void drawCircle(float a,float b,float c,Paint p){circles++;x=a;y=b;radius=c;}
 public void drawPath(Path p,Paint paint){paths++;if(p.points.size()!=4)throw new AssertionError("N path");}}
"""
    view = result['android/view/View.java']
    if 'getTag(int ' not in view:
        view = view.replace('public class View {', 'public class View {\n private final java.util.Map<Integer,Object> keyedTags = new java.util.HashMap<>();\n public Object getTag(int key){return keyedTags.get(key);}\n public void setTag(int key,Object value){keyedTags.put(key,value);}')
    result['android/view/View.java'] = view
    result['android/graphics/Bitmap.java'] = """package android.graphics;
public class Bitmap {
 public enum Config {ARGB_8888}
 private final int width,height;
 public Bitmap(int width,int height){this.width=width;this.height=height;}
 public int getWidth(){return width;} public int getHeight(){return height;}
 public int getAllocationByteCount(){return width*height*4;} public void recycle(){}
}"""
    result['android/graphics/BitmapFactory.java'] = """package android.graphics;
public class BitmapFactory {
 public static boolean decodedOffMain; public static int plusDecodes;
 public static class Options {
  public int outWidth,outHeight,inSampleSize=1; public String outMimeType;
  public boolean inJustDecodeBounds,inScaled; public Bitmap.Config inPreferredConfig;
 }
 public static Bitmap decodeByteArray(byte[] b,int offset,int length,Options options) {
  if(options.inJustDecodeBounds){options.outMimeType="image/png";options.outWidth=options.outHeight=b[offset]==7?128:4096;return null;}
  decodedOffMain=android.os.Looper.myLooper()!=android.os.Looper.getMainLooper();plusDecodes++;
  return new Bitmap(128/options.inSampleSize,128/options.inSampleSize);
 }
}"""
    key = 'android/content/pm/PackageInfo.java'
    if 'packageName' not in result[key]:
        result[key] = result[key].rstrip().removesuffix('}') + ' public String packageName;}'
    key = 'android/content/pm/PackageManager.java'
    result[key] = result[key].rstrip().removesuffix('}') + (
        ' public PackageInfo getPackageArchiveInfo(String name,int flags){return new PackageInfo();}}')
    return result


def version8080(fixtures):
    """Separate class generation: 8080 reuses wg/ug names for different schema roles."""
    result = dict(fixtures)
    for name in ('com/tencent/mm/ui/ug.java', 'com/tencent/mm/ui/tg.java', 'com/tencent/mm/ui/rg.java',
                 'com/tencent/mm/ui/wg.java', 'com/tencent/mm/ui/tools/hd.java'):
        result.pop(name, None)
    result['com/tencent/mm/ui/xg.java'] = '''package com.tencent.mm.ui;
public class xg {public final String a,e;public final int b,c,d;
 public xg(int id,String title,String unused,int icon,int color){a=title;e="";b=icon;c=id;d=color;}}'''
    result['com/tencent/mm/ui/wg.java'] = '''package com.tencent.mm.ui;
public class wg {public boolean a;public final xg b;public wg(xg item){b=item;}}'''
    result['com/tencent/mm/ui/tools/kd.java'] = '''package com.tencent.mm.ui.tools;
public class kd {public int shows,dismisses;public boolean failShow,failDismiss;
 public boolean d(int offset){shows++;if(failShow)throw new IllegalStateException("8080 show fixture");return true;}
 public boolean d(String wrong){return true;}
 public void a(){dismisses++;if(failDismiss)throw new IllegalStateException("8080 dismiss fixture");}}'''
    result['com/tencent/mm/ui/zg.java'] = '''package com.tencent.mm.ui;
public class zg extends com.tencent.mm.ui.tools.kd {
 public android.util.SparseArray<wg> s;public ug r=new ug(this);public int clicks,lastId;
 public zg(android.util.SparseArray<wg> items){s=items;}
 public void onItemClick(android.widget.AdapterView<?> parent,android.view.View view,int position,long id){clicks++;lastId=s.get(position).b.c;}
 public void onItemClick(android.view.View wrong){} }'''
    result['com/tencent/mm/ui/ug.java'] = '''package com.tencent.mm.ui;
public class ug extends android.widget.BaseAdapter {
 public final zg d;public int renders;public boolean failRender,omitIcon,reuseView;
 public ug(zg helper){d=helper;}
 public android.view.View getView(int position,android.view.View previous,android.view.ViewGroup parent){
   renders++;if(failRender)throw new IllegalStateException("8080 render fixture");
   var context=new android.content.Context();
   // Optional stress path: reuse the row container, replace child views, retain keyed tags.
   var row=reuseView && previous instanceof android.widget.FrameLayout old ? old : new android.widget.FrameLayout(context);
   if(row == previous)row.removeAllViews();
  var label=new android.widget.TextView(context);label.setId(0x7f0a6ab5);label.setText(d.s.get(position).b.a);row.addView(label);
  if(!omitIcon){var icon=new android.widget.ImageView(context);icon.setId(0x7f0a3896);icon.setImageResource(d.s.get(position).b.b);row.addView(icon);}
  return row;
 } }'''
    return result
