package android.content.res;
public class ColorStateList {
 public int[][] mStateSpecs; public int[] mColors; public final int color;
 public ColorStateList(int value){this(new int[][]{new int[0]},new int[]{value});}
 public ColorStateList(int[][] states,int[] colors){mStateSpecs=states;mColors=colors;color=colors[0];}
 public int getDefaultColor(){return color;} public static ColorStateList valueOf(int value){return new ColorStateList(value);}
}
