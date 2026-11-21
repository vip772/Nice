package android.os;

import java.util.HashMap;

public final class Bundle {
    private final HashMap<String, Object> fields = new HashMap<>();
    public Object get(String key) { return fields.get(key); }
    public int size() { return fields.size(); }
    public void putString(String key, String value) { fields.put(key, value); }
    public void putBoolean(String key, boolean value) { fields.put(key, value); }
    public boolean getBoolean(String key) { return Boolean.TRUE.equals(get(key)); }
}
