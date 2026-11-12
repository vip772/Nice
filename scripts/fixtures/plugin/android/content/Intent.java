package android.content;
public class Intent {
 public String packageName,className;private final android.os.Bundle extras=new android.os.Bundle();
 public Intent setClassName(String p,String c){packageName=p;className=c;return this;}
 public Intent putExtra(String key,int value){extras.putInt(key,value);return this;}
 public int getIntExtra(String key,int fallback){return extras.containsKey(key)?extras.getInt(key):fallback;}
}
