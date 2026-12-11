package com.nice.mm.runtime.host.mention;

import java.util.HashMap;
import java.util.Map;

/** A single native send argument, not a cache. The 3180 text encoders require HashMap. */
public final class NativeTextMentionSource extends HashMap<String, String> {
    public static final String AT_LIST = "atuserlist";
    private static final long serialVersionUID = 1L;
    private final transient Object generation;

    public NativeTextMentionSource(Map<String, String> original, Object generation) {
        super(original);
        this.generation = generation;
    }

    public boolean belongsTo(Object owner) { return generation == owner; }
}
