package android.graphics; public class LinearGradient extends Shader {
 public final int start,end;public final float width;
 public LinearGradient(float x0,float y0,float x1,float y1,int a,int b,TileMode mode){start=a;end=b;width=x1;}
}
