package android.text;
import java.util.*;import java.lang.reflect.Array;
public class SpannableStringBuilder implements Spannable,Appendable {
 private final StringBuilder text=new StringBuilder();private final Map<Object,int[]> spans=new LinkedHashMap<>();
 public SpannableStringBuilder(){}public SpannableStringBuilder(CharSequence s){append(s);}
 public int length(){return text.length();}public char charAt(int n){return text.charAt(n);}public CharSequence subSequence(int a,int b){return text.substring(a,b);}public String toString(){return text.toString();}
 public SpannableStringBuilder append(char c){text.append(c);return this;}public SpannableStringBuilder append(CharSequence s){text.append(s);return this;}public SpannableStringBuilder append(CharSequence s,int a,int b){text.append(s,a,b);return this;}
 public void setSpan(Object s,int a,int b,int flags){spans.put(s,new int[]{a,b,flags});}public void removeSpan(Object s){spans.remove(s);}
 public int getSpanStart(Object s){return spans.containsKey(s)?spans.get(s)[0]:-1;}public int getSpanEnd(Object s){return spans.containsKey(s)?spans.get(s)[1]:-1;}public int getSpanFlags(Object s){return spans.containsKey(s)?spans.get(s)[2]:0;}
 @SuppressWarnings("unchecked")public <T>T[] getSpans(int a,int b,Class<T> type){return spans.keySet().stream().filter(type::isInstance).toArray(n->(T[])Array.newInstance(type,n));}
 public int nextSpanTransition(int a,int b,Class c){return b;}
}
