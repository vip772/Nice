package android.content;
public class Intent {
 public static final int FLAG_ACTIVITY_NEW_TASK=0x10000000;
 public static final int FLAG_ACTIVITY_CLEAR_TOP=0x04000000,FLAG_ACTIVITY_SINGLE_TOP=0x20000000;
 public int flags;
 public Intent addFlags(int value){flags|=value;return this;}
 public Intent putExtras(android.os.Bundle values){extras.putAll(values);return this;}
 public Intent putExtra(String key,Object value){extras.putParcelable(key,value);return this;}
 public android.os.Bundle getExtras(){return extras;}
 public String getStringExtra(String key){return extras.getString(key,null);}
 public String packageName,className;private final android.os.Bundle extras=new android.os.Bundle();
 public Intent setClassName(String p,String c){packageName=p;className=c;return this;}
 public Intent putExtra(String key,int value){extras.putInt(key,value);return this;}
 public int getIntExtra(String key,int fallback){return extras.containsKey(key)?extras.getInt(key):fallback;}
}
