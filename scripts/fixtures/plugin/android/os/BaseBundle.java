package android.os;
import java.util.*;
public class BaseBundle {private final Map<String,Object> values=new HashMap<>();
 public void putAll(BaseBundle other){values.putAll(other.values);}
 public void putBoolean(String k,boolean v){values.put(k,v);}
 public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}
 public void putByteArray(String k,byte[] v){values.put(k,v);}
 public byte[] getByteArray(String k){return (byte[])values.get(k);}
 public boolean containsKey(String key){return values.containsKey(key);}
 public void putBinder(String key,IBinder value){values.put(key,value);}public IBinder getBinder(String key){return (IBinder)values.get(key);}
 public void putParcelableArrayList(String key,ArrayList<Bundle> value){values.put(key,value);}@SuppressWarnings("unchecked") public <T>ArrayList<T> getParcelableArrayList(String key){return (ArrayList<T>)values.get(key);}
 public void putString(String key,String value){values.put(key,value);}public String getString(String key,String fallback){return (String)values.getOrDefault(key,fallback);}
 public void putInt(String key,int value){values.put(key,value);}public int getInt(String key){return (int)values.getOrDefault(key,0);}
 public void putParcelable(String key,Object value){values.put(key,value);}@SuppressWarnings("unchecked") public <T>T getParcelable(String key){return (T)values.get(key);}
}
