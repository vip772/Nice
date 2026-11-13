package android.graphics;public class Color {public static final int RED=0xffff0000,TRANSPARENT=0;
 public static int parseColor(String value){return (int)Long.parseLong(value.substring(1),16);}}