"""Minimal Android span and overlay state for the host-bound mention callbacks."""


def render_doubles(f):
    f['android/text/Spanned.java']='''package android.text;public interface Spanned extends CharSequence {
        <T> T[] getSpans(int start,int end,Class<T> type);int getSpanStart(Object o);int getSpanEnd(Object o);}'''
    f['android/text/SpannableStringBuilder.java']='''package android.text;
        public class SpannableStringBuilder implements Spanned {
          private final String text;
          private final java.util.Map<Object,int[]> spans=new java.util.LinkedHashMap<>();
          public SpannableStringBuilder(CharSequence value){text=value.toString();
              if(value instanceof SpannableStringBuilder other)spans.putAll(other.spans);}
          public int length(){return text.length();}public String toString(){return text;}
          public char charAt(int i){return text.charAt(i);}public CharSequence subSequence(int a,int b){return text.substring(a,b);}
          public int getSpanStart(Object o){return spans.containsKey(o)?spans.get(o)[0]:-1;}
          public int getSpanEnd(Object o){return spans.containsKey(o)?spans.get(o)[1]:-1;}
          public void setSpan(Object o,int a,int b,int flags){if(a<0||b>length()||b<=a)throw new AssertionError("span");spans.put(o,new int[]{a,b});}
          public void removeSpan(Object o){spans.remove(o);}
          public <T>T[] getSpans(int a,int b,Class<T> type){return spans.keySet().stream()
              .filter(o->type.isInstance(o)&&getSpanEnd(o)>=a&&getSpanStart(o)<=b).map(type::cast)
              .toArray(n->(T[])java.lang.reflect.Array.newInstance(type,n));}
        }'''
    f['android/text/style/ForegroundColorSpan.java']='package android.text.style;public class ForegroundColorSpan {public ForegroundColorSpan(int value){}}'
    f['android/text/style/ClickableSpan.java']='''package android.text.style;public abstract class ClickableSpan {
        public abstract void onClick(android.view.View view);public void updateDrawState(android.text.TextPaint paint){} }'''
    f['android/graphics/Color.java']=f['android/graphics/Color.java'].replace('class Color {','''class Color {
        public static int alpha(int c){return c>>>24;}public static int red(int c){return c>>>16&255;}
        public static int green(int c){return c>>>8&255;}public static int blue(int c){return c&255;}
        public static int argb(int a,int r,int g,int b){return (a<<24)|(r<<16)|(g<<8)|b;}''')
    f['android/graphics/Paint.java']=f['android/graphics/Paint.java'].replace('class Paint {','''class Paint {
        public static class FontMetrics{public float ascent=-8,descent=2;}
        public FontMetrics getFontMetrics(){return new FontMetrics();}public float measureText(String s){return 5*s.length();}''').replace(
            'void setShader(Shader s){}','Shader setShader(Shader s){return s;}')
    f['android/graphics/Rect.java']=f['android/graphics/Rect.java'].replace('class Rect {','class Rect {public float exactCenterX(){return (left+right)*0.5f;}')
    f['android/graphics/drawable/Drawable.java']=f['android/graphics/drawable/Drawable.java'].replace('class Drawable {','class Drawable {public void invalidateSelf(){}')
    f['android/view/View.java']=f['android/view/View.java'].replace('public interface OnAttachStateChangeListener', '''
        public interface OnLayoutChangeListener{void onLayoutChange(View v,int l,int t,int r,int b,int a,int c,int d,int e);}
        public final java.util.Set<OnLayoutChangeListener> layoutHooks=new java.util.HashSet<>();
        public void addOnLayoutChangeListener(OnLayoutChangeListener l){layoutHooks.add(l);}
        public void removeOnLayoutChangeListener(OnLayoutChangeListener l){layoutHooks.remove(l);}
        public interface OnAttachStateChangeListener''')
    f['android/view/ViewGroupOverlay.java']='''package android.view;import android.graphics.drawable.Drawable;
        public class ViewGroupOverlay {
            public final java.util.Set<Drawable> decorations=new java.util.HashSet<>();
            public void add(Drawable d){decorations.add(d);}public void remove(Drawable d){decorations.remove(d);}
        }'''
    f['android/view/ViewGroup.java']=f['android/view/ViewGroup.java'].replace('extends View {','''extends View {
        private final ViewGroupOverlay overlay=new ViewGroupOverlay();public ViewGroupOverlay getOverlay(){return overlay;}''')
