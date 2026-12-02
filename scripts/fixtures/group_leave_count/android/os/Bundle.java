package android.os;
import java.util.*;
public class Bundle {
 private final Map<String,Object> values=new HashMap<>();
 public void putString(String k,String v){values.put(k,v);} public String getString(String k){return (String)values.get(k);}
 public String getString(String k,String d){return values.containsKey(k)?(String)values.get(k):d;}
 public void putByteArray(String k,byte[] v){values.put(k,v);} public byte[] getByteArray(String k){return (byte[])values.get(k);}
 public void putBoolean(String k,boolean v){values.put(k,v);} public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));} public boolean getBoolean(String k,boolean d){return values.containsKey(k)?getBoolean(k):d;}
 public void putInt(String k,int v){values.put(k,v);} public int getInt(String k){return getInt(k,0);} public int getInt(String k,int d){Object v=values.get(k);return v instanceof Number n?n.intValue():d;}
 public void putLong(String k,long v){values.put(k,v);} public long getLong(String k){Object v=values.get(k);return v instanceof Number n?n.longValue():0L;}
 public void putBundle(String k,Bundle v){values.put(k,v);} public Bundle getBundle(String k){return (Bundle)values.get(k);}
 public Object get(String k){return values.get(k);} public boolean containsKey(String k){return values.containsKey(k);} public Set<String> keySet(){return values.keySet();} public int size(){return values.size();}
}