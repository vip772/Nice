package com.nice.mm.core.lifecycle;
import java.util.concurrent.RejectedExecutionException;
/** Shared retained-data estimate for one state owner. Not a JVM heap measurement. */
public final class StateCapacity {
    private final long limit;
    private long used;
    private final StateCapacity parent;
    public StateCapacity(long limit) { this(limit,null); }
    public StateCapacity(long limit,StateCapacity parent) { if(limit<1)throw new IllegalArgumentException();this.limit=limit;this.parent=parent; }
    public synchronized void replace(long previous,long next) {
        if(previous<0 || previous>used || next<0 || next>limit-used+previous)
            throw new RejectedExecutionException("State byte capacity unavailable");
        if(parent!=null)parent.replace(previous,next);
        used=used-previous+next;
    }
    public synchronized long used(){return used;}
}
