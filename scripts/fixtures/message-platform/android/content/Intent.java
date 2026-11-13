package android.content;public class Intent {
 private android.os.Bundle extras=new android.os.Bundle();public static final int FLAG_ACTIVITY_NEW_TASK=268435456;
 public Intent setClassName(String owner,String name){return this;}public Intent addFlags(int flags){return this;}
 public Intent putExtras(android.os.Bundle value){extras=value;return this;}public android.os.Bundle getExtras(){return extras;}
 public Intent putExtra(String key,android.os.Parcelable value){extras.putParcelable(key,value);return this;}
 public Intent putExtra(String key,String value){extras.putString(key,value);return this;}
 public String getStringExtra(String key){return extras.getString(key);}public <T extends android.os.Parcelable>T getParcelableExtra(String key){return extras.getParcelable(key);}
}