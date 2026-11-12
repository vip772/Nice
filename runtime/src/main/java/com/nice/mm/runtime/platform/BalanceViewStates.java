package com.nice.mm.runtime.platform;

import android.view.View;
import com.nice.mm.core.feature.FeatureContext;
import java.lang.ref.WeakReference;

/** Fixed-capacity weak UI state owned by one enable generation; never retains a screen. */
public final class BalanceViewStates implements AutoCloseable {
    public static final int CAPACITY = 64;
    public static final int MAX_TEXT_LENGTH = 256;
    public static final class State {
        private final WeakReference<View> view;
        public boolean textSizeReady;
        public String target;
        public String original;
        public String rendered;
        private State(View view) { this.view = new WeakReference<>(view); }
    }
    private final State[] states = new State[CAPACITY];
    private boolean closed;

    public BalanceViewStates(FeatureContext context) throws Exception {
        // Reserve the full fixed table and maximum text payload before exposing it to callbacks.
        context.<String, BalanceViewStates>cache().put("balance-view-states", this, 128L * 1024);
        context.own(this);
    }
    /** Read-only lookup does not allocate or consume a slot. */
    public synchronized State find(View view) {
        if (closed || view == null) return null;
        for (State state : states) if (state != null && state.view.get() == view) return state;
        return null;
    }
    public synchronized State state(View view) {
        if (closed || view == null) return null;
        int empty = -1;
        for (int index = 0; index < states.length; index++) {
            State state = states[index];
            if (state == null || state.view.get() == null) {
                states[index] = null;
                if (empty < 0) empty = index;
            } else if (state.view.get() == view) return state;
        }
        if (empty < 0) return null;
        State result = new State(view);
        states[empty] = result;
        return result;
    }
    public synchronized int size() {
        int count = 0;
        for (State state : states) if (state != null && state.view.get() != null) count++;
        return count;
    }
    @Override public synchronized void close() {
        closed = true;
        java.util.Arrays.fill(states, null);
    }
}