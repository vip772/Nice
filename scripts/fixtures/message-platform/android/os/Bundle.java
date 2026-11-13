package android.os;public class Bundle extends BaseBundle implements Parcelable {
 private final java.util.Map<String,Object> extra=new java.util.HashMap<>();
 public void putBinder(String key,IBinder value){extra.put(key,value);}public IBinder getBinder(String key){return (IBinder)extra.get(key);}
 public void putParcelable(String key,Parcelable value){extra.put(key,value);}public <T extends Parcelable>T getParcelable(String key){return (T)extra.get(key);}
 public void putParcelableArrayList(String key,java.util.ArrayList<Bundle> value){extra.put(key,value);}
 public void putStringArrayList(String key,java.util.ArrayList<String> value){extra.put(key,value);}public java.util.ArrayList<String> getStringArrayList(String key){return (java.util.ArrayList<String>)extra.get(key);}
 public int getInt(String key,int fallback){return containsKey(key)?getInt(key):fallback;}
 public void writeToParcel(Parcel out,int flags){out.value=this;}public int describeContents(){return 0;}
}