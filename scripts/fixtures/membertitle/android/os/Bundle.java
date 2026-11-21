package android.os;

import java.util.HashMap;
import java.util.Map;

/** Minimal typed Bundle operations for the JVM configuration protocol fixture. */
public final class Bundle {
    private final Map<String, Object> values = new HashMap<>();

    public int size() { return values.size(); }
    public Object get(String key) { return values.get(key); }
    public void putString(String key, String value) { values.put(key, value); }
    public void putBoolean(String key, boolean value) { values.put(key, value); }
    public void putInt(String key, int value) { values.put(key, value); }
    public void remove(String key) { values.remove(key); }
}
