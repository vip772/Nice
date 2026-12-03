"""Additional JVM bodies for byte-to-drawable timing tests; no Android pixel/ART claims."""
def extend(fixtures):
    f = dict(fixtures)
    def add(path, text):
        at=f[path].rfind('}')
        f[path]=f[path][:at]+text+f[path][at:]
    f['android/graphics/Bitmap.java']='''package android.graphics;
public class Bitmap {public int width=16,height=16,color;private boolean recycled;
 public Bitmap(int w,int h,int c){width=w;height=h;color=c;}
 public int getWidth(){return width;}public int getHeight(){return height;}
 public boolean isRecycled(){return recycled;}public void recycle(){recycled=true;}
 public int getByteCount(){return width*height*4;}}
'''
    f['android/graphics/BitmapFactory.java']='''package android.graphics;
public class BitmapFactory {
 public static class Options {public boolean inJustDecodeBounds;public int outWidth,outHeight,inSampleSize=1;}
 public static Bitmap decodeByteArray(byte[] bytes,int offset,int length,Options opts){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Decode on main");
  try {java.awt.image.BufferedImage image=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes,offset,length));
   if(image==null)return null;opts.outWidth=image.getWidth();opts.outHeight=image.getHeight();
   return opts.inJustDecodeBounds?null:new Bitmap(Math.max(1,image.getWidth()/opts.inSampleSize),Math.max(1,image.getHeight()/opts.inSampleSize),image.getRGB(0,0));
  }catch(java.io.IOException error){return null;}}
}
'''
    f['android/graphics/RectF.java']='''package android.graphics;public class RectF {public float left,top,right,bottom;
 public RectF(){}public RectF(float a,float b,float c,float d){set(a,b,c,d);}public boolean isEmpty(){return right<=left||bottom<=top;}public void set(float a,float b,float c,float d){left=a;top=b;right=c;bottom=d;}}
'''
    f['android/graphics/Rect.java']='''package android.graphics;public class Rect {public int left,top,right,bottom;public Rect(){}public Rect(int a,int b,int c,int d){set(a,b,c,d);}public void set(int a,int b,int c,int d){left=a;top=b;right=c;bottom=d;}public int width(){return right-left;}public int height(){return bottom-top;}}
'''
    f['android/graphics/Paint.java']='''package android.graphics;public class Paint {public static final int ANTI_ALIAS_FLAG=1,FILTER_BITMAP_FLAG=2,DITHER_FLAG=4;private int alpha;
 public Paint(){}public Paint(int flags){}public void setAlpha(int value){alpha=value;}public int getAlpha(){return alpha;}}
'''
    add('android/graphics/drawable/Drawable.java','''
 public interface Callback {}
 private Callback callback;public Callback getCallback(){return callback;}public void setCallback(Callback value){callback=value;}
''')
    # Earlier icon fixtures already own the bounds/invalidator declarations.
    # Only supply the missing API; never shadow their existing stateful bounds.
    if ' getBounds()' not in f['android/graphics/drawable/Drawable.java']:
        add('android/graphics/drawable/Drawable.java', 'public android.graphics.Rect getBounds(){return new android.graphics.Rect();}')
    if ' invalidateSelf()' not in f['android/graphics/drawable/Drawable.java']:
        add('android/graphics/drawable/Drawable.java', 'public void invalidateSelf(){}')
    add('android/view/View.java','''
 private android.content.res.ColorStateList backgroundTintList;private android.graphics.PorterDuff.Mode backgroundTintMode;
 public android.content.res.ColorStateList getBackgroundTintList(){return backgroundTintList;}
 public void setBackgroundTintList(android.content.res.ColorStateList value){backgroundTintList=value;}
 public android.graphics.PorterDuff.Mode getBackgroundTintMode(){return backgroundTintMode;}
 public void setBackgroundTintMode(android.graphics.PorterDuff.Mode value){backgroundTintMode=value;}
 public int getMinimumWidth(){return 0;}public void setMinimumWidth(int value){}public void setMinimumHeight(int value){}
 public boolean isLaidOut(){return true;}public void getLocationOnScreen(int[] position){position[0]=left;position[1]=top;}
 public android.view.animation.Animation getAnimation(){return null;}
 public android.graphics.drawable.Drawable getForeground(){return null;}public void setForeground(android.graphics.drawable.Drawable value){}
 public void setBackgroundDrawable(android.graphics.drawable.Drawable value){setBackground(value);}
 public void setBackgroundColor(int value){}
 protected void onLayout(boolean changed,int l,int t,int r,int b){}protected void onMeasure(int w,int h){}
 public boolean dispatchTouchEvent(android.view.MotionEvent event){return true;}
''')
    f['android/view/View.java']=f['android/view/View.java'].replace('implements ViewParent','implements ViewParent, android.graphics.drawable.Drawable.Callback').replace('background=value;','background=value;if(value!=null)value.setCallback(this);')
    add('android/app/Activity.java','''
 public <T extends android.view.View>T findViewById(int id){return window.decor.findViewById(id);}
 protected void onCreate(android.os.Bundle state){}protected void onDestroy(){}public void onWindowFocusChanged(boolean value){}
''')
    add('android/view/Window.java','''
 private int statusBarColor=0xff123456,navigationBarColor=0xff654321,navigationBarDividerColor;private boolean navigationBarContrastEnforced=true;
 public int getStatusBarColor(){return statusBarColor;}public void setStatusBarColor(int value){statusBarColor=value;}
 public int getNavigationBarColor(){return navigationBarColor;}public void setNavigationBarColor(int value){navigationBarColor=value;}
 public int getNavigationBarDividerColor(){return navigationBarDividerColor;}public void setNavigationBarDividerColor(int value){navigationBarDividerColor=value;}
 public boolean isNavigationBarContrastEnforced(){return navigationBarContrastEnforced;}public void setNavigationBarContrastEnforced(boolean value){navigationBarContrastEnforced=value;}
''')
    add('android/widget/ImageView.java','public void setImageBitmap(android.graphics.Bitmap value){}')
    add('android/content/res/Resources.java','''
 public Theme newTheme(){return new Theme();}public static class Theme {public boolean resolveAttribute(int id,android.util.TypedValue out,boolean refs){out.data=0xff222222;return true;}}
''')
    add('android/content/Context.java','public android.content.res.Resources.Theme getTheme(){return new android.content.res.Resources.Theme();}')
    add('android/content/ContentResolver.java','''
 public static final java.util.Map<String,byte[]> images=new java.util.concurrent.ConcurrentHashMap<>();
 public static final java.util.concurrent.atomic.AtomicInteger reads=new java.util.concurrent.atomic.AtomicInteger();
 public static volatile java.util.concurrent.CountDownLatch entered,release;
 public java.io.InputStream openInputStream(android.net.Uri uri) throws java.io.IOException {
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Image read on main");
  reads.incrementAndGet();byte[] bytes=images.get(uri.toString());
  var signal=entered;var gate=release;if(signal!=null&&gate!=null){entered=null;signal.countDown();try{gate.await();}catch(InterruptedException error){Thread.currentThread().interrupt();}}
  return bytes==null?null:new java.io.ByteArrayInputStream(bytes);
 }
''')
    f['android/net/Uri.java']='''package android.net;public class Uri {
 private final String value;public Uri(){this("");}private Uri(String value){this.value=value;}
 public static Uri parse(String value){return new Uri(value);}public String toString(){return value;}
 public Builder buildUpon(){return new Builder(value);}public static class Builder {String value;Builder(String value){this.value=value;}
 public Builder path(String next){int start=value.indexOf("://");int slash=value.indexOf('/',start+3);if(slash>=0)value=value.substring(0,slash);value+="/"+next.replaceAll("^/+","");return this;}
 public Builder appendPath(String next){value+=(value.endsWith("/")?"":"/")+next;return this;}
 public Uri build(){return new Uri(value);}}}
'''
    add('com/tencent/mm/ui/LauncherUI.java','public int tab;public int getCurrentTabIndex(){return tab;}')
    f['com/tencent/mm/ui/chatting/component/v2.java']='package com.tencent.mm.ui.chatting.component;public class v2 {public void y0(){}}'
    f['android/util/TypedValue.java']='package android.util;public class TypedValue {public int data,type;public static final int TYPE_FIRST_COLOR_INT=28,TYPE_LAST_COLOR_INT=31;}'
    add('android/view/View.java','public int[] getDrawableState(){return new int[0];}')
    add('android/graphics/drawable/Drawable.java','public boolean setState(int[] state){return false;}')
    f['com/tencent/mm/ui/conversation/MainUI.java'] = 'package com.tencent.mm.ui.conversation;public class MainUI {public android.view.View root;public android.app.Activity activity;public android.view.View getView(){return root;}public android.app.Activity getActivity(){return activity;}public void onViewCreated(android.view.View v,android.os.Bundle b){root=v;}}'
    f['com/tencent/mm/view/x2c/X2CRecyclerView.java'] = 'package com.tencent.mm.view.x2c;public class X2CRecyclerView extends androidx.recyclerview.widget.RecyclerView {public X2CRecyclerView(android.content.Context c){super(c);}}'
    f['com/tencent/mm/view/recyclerview/WxRecyclerView.java'] = 'package com.tencent.mm.view.recyclerview;public class WxRecyclerView extends com.tencent.mm.view.x2c.X2CRecyclerView {public WxRecyclerView(android.content.Context c){super(c);}}'
    f['com/tencent/mm/ui/conversation/recycler/ConversationRecyclerView.java'] = 'package com.tencent.mm.ui.conversation.recycler;public class ConversationRecyclerView extends com.tencent.mm.view.recyclerview.WxRecyclerView {public ConversationRecyclerView(android.content.Context c){super(c);}public boolean dispatchTouchEvent(android.view.MotionEvent event){return super.dispatchTouchEvent(event);}}'
    f['com/tencent/mm/ui/widget/listview/PullDownListView.java'] = 'package com.tencent.mm.ui.widget.listview;public class PullDownListView extends android.widget.ListView {public PullDownListView(android.content.Context c){super(c);}}'
    for path, package, name in [
        ('com/tencent/mm/ui/contact/address/MvvmAddressUIFragment.java','com.tencent.mm.ui.contact.address','MvvmAddressUIFragment'),
        ('com/tencent/mm/ui/FindMoreFriendsUI.java','com.tencent.mm.ui','FindMoreFriendsUI'),
        ('com/tencent/mm/ui/MoreTabUI.java','com.tencent.mm.ui','MoreTabUI')]:
        f[path]='package '+package+';public class '+name+' {public android.view.View root;public android.app.Activity activity;public android.view.View getView(){return root;}public android.app.Activity getActivity(){return activity;}}'

    f['android/widget/AdapterView.java'] = f['android/widget/AdapterView.java'].replace('extends android.view.View {', 'extends android.view.ViewGroup {')
    f['android/widget/ListAdapter.java'] = f['android/widget/ListAdapter.java'].replace('interface ListAdapter {}', 'interface ListAdapter extends Adapter {}')
    add('android/widget/AdapterView.java', 'public android.widget.Adapter getAdapter(){return null;}')
    add('android/widget/AbsListView.java', 'private android.graphics.drawable.Drawable selector;public android.graphics.drawable.Drawable getSelector(){return selector;}public void setSelector(android.graphics.drawable.Drawable value){selector=value;}')
    return f
