package android.content.res;public class Resources {
 public static final Configuration CONFIG=new Configuration();public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();}
 public Configuration getConfiguration(){return CONFIG;}
 public int getIdentifier(String name,String type,String owner){return switch(name){case "bkl"->10;case "bs3"->11;case "bjx"->12;case "bj2"->13;default->0;};}
}
