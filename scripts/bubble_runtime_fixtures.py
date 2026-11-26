"""Explicit Android/media doubles for current production bubble runtime tests, not ART/pixel evidence."""
from bubble_image_fixtures import SOURCES

def build(work):
    base=work/'fixtures'
    text=work/'textcolor/src'
    out={k:v for k,v in SOURCES.items() if k not in ('android/os/Looper.java','android/graphics/Paint.java','android/graphics/drawable/Drawable.java')}
    out['android/graphics/Bitmap.java']=out['android/graphics/Bitmap.java'].replace('public int getWidth()', 'public int fixtureAllocation;public int getAllocationByteCount(){return fixtureAllocation>0?fixtureAllocation:width*height*4;}public int getWidth()')
    out['android/graphics/BitmapFactory.java']=out['android/graphics/BitmapFactory.java'].replace('return fixture;', 'return fixture!=null?fixture:new Bitmap(4,4,Color.WHITE);')
    out['android/graphics/Color.java']=out['android/graphics/Color.java'].replace('public static int alpha', 'public static int rgb(int r,int g,int b){return 0xff000000|r<<16|g<<8|b;}public static int parseColor(String v){long n=Long.parseLong(v.substring(1),16);return (int)(v.length()==7?n|0xff000000L:n);}public static int alpha')
    paint=(text/'android/graphics/Paint.java').read_text()
    paint=paint.replace('public class Paint {', 'public class Paint {public static final int ANTI_ALIAS_FLAG=1,FILTER_BITMAP_FLAG=2;public int linkColor;private int alpha=255;private ColorFilter filter;public Paint(){}public Paint(int flags){}public void setAlpha(int value){alpha=value;}public int getAlpha(){return alpha;}public ColorFilter setColorFilter(ColorFilter value){ColorFilter old=filter;filter=value;return old;}public ColorFilter getColorFilter(){return filter;}')
    out['android/graphics/Paint.java']=paint
    drawable=SOURCES['android/graphics/drawable/Drawable.java'].replace('abstract class Drawable','class Drawable').replace('public abstract void draw(Canvas canvas);','public void draw(Canvas canvas){}').replace('public abstract void setAlpha(int value);','public void setAlpha(int value){}').replace('public abstract void setColorFilter(ColorFilter f);','public void setColorFilter(ColorFilter f){}').replace('public abstract int getOpacity();','public int getOpacity(){return -3;}').replace('public Rect getBounds()', 'public int getIntrinsicWidth(){return 0;}public int getIntrinsicHeight(){return 0;}public void setBounds(int a,int b,int c,int d){bounds.left=a;bounds.top=b;bounds.right=c;bounds.bottom=d;}public Rect getBounds()')
    out['android/graphics/drawable/Drawable.java']=drawable
    view=(text/'android/view/View.java').read_text().replace('public int getPaddingLeft()', 'public int[] getDrawableState(){return new int[0];}public int getPaddingLeft()')
    out['android/view/View.java']=view
    for name in ('android/widget/TextView.java','android/content/res/ColorStateList.java'):
        out[name]=(text/name).read_text()
    out['android/content/res/Resources.java']='''package android.content.res;public class Resources {
      public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();}
      public static int mode;public Configuration getConfiguration(){Configuration c=new Configuration();c.uiMode=mode;return c;}
      public int getIdentifier(String name,String type,String owner){return 0x7f000000|(name.hashCode()&0xfffff);}}
    '''
    out['android/net/Uri.java']='''package android.net;public class Uri {
      private final String value;private Uri(String v){value=v;}public static Uri parse(String v){return new Uri(v);}
      public String toString(){return value;}public String getLastPathSegment(){return value.substring(value.lastIndexOf('/')+1);}
      public Builder buildUpon(){return new Builder(value);}public static class Builder {
       private String value;public Builder(){value="";}public Builder(String v){value=v;}
       public Builder path(String p){int slash=value.indexOf('/',value.indexOf("://")+3);value=(slash>=0?value.substring(0,slash):value)+p;return this;}
       public Builder appendPath(String p){value+="/"+p;return this;}public Uri build(){return new Uri(value);}}
    }'''
    resolver=(base/'android/content/ContentResolver.java').read_text().replace('public class ContentResolver {','''public class ContentResolver {
      public static final java.util.Map<String,byte[]> media=new java.util.HashMap<>();public static int opens;
      public java.io.InputStream openInputStream(android.net.Uri uri)throws java.io.IOException {
       opens++;byte[] bytes=media.get(uri.getLastPathSegment());if(bytes==null)throw new java.io.FileNotFoundException("fixture missing");
       return new java.io.ByteArrayInputStream(bytes);}
    ''')
    out['android/content/ContentResolver.java']=resolver
    out['com/tencent/mm/ui/chatting/viewitems/BubbleHolder.java']='''package com.tencent.mm.ui.chatting.viewitems;
      public class BubbleHolder {public android.view.View clickArea;public android.view.View body;public android.view.View getMainContainerView(){return clickArea;}}'''
    out['com/nice/mm/runtime/BubbleItem.java']='''package com.nice.mm.runtime;public class BubbleItem extends vv5.c {public com.tencent.mm.storage.e9 message;public BubbleItem(com.tencent.mm.storage.e9 m){message=m;}}'''
    out['com/tencent/mm/ui/widget/MMNeat7extView.java']='''package com.tencent.mm.ui.widget;public class MMNeat7extView extends android.widget.TextView {
      public MMNeat7extView(android.content.Context c){super(c);}public android.widget.TextView getWrappedTextView(){return this;}}
    '''
    return out
