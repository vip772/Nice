package android.content;

/** Action ABI double: HashMap's erased put(Object,Object):Object is not Android's typed void overload. */
public class ContentValues extends java.util.HashMap<String,Object> {
    public void put(String key,String value){super.put(key,value);}
    public void put(String key,Integer value){super.put(key,value);}
    public String getAsString(String key){Object value=get(key);return value==null?null:value.toString();}
    public Integer getAsInteger(String key){Object value=get(key);return value==null?null:Integer.valueOf(value.toString());}
}
