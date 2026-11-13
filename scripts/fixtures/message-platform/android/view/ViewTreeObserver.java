package android.view;public class ViewTreeObserver {
 public interface OnPreDrawListener{boolean onPreDraw();}public interface OnGlobalLayoutListener{void onGlobalLayout();}
 public final java.util.Set<OnPreDrawListener> pre=new java.util.HashSet<>();public final java.util.Set<OnGlobalLayoutListener> global=new java.util.HashSet<>();
 public boolean isAlive(){return true;}public void addOnPreDrawListener(OnPreDrawListener value){pre.add(value);}public void removeOnPreDrawListener(OnPreDrawListener value){pre.remove(value);}
 public void addOnGlobalLayoutListener(OnGlobalLayoutListener value){global.add(value);}public void removeOnGlobalLayoutListener(OnGlobalLayoutListener value){global.remove(value);}
}