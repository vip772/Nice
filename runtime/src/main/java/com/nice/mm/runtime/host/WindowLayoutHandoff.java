package com.nice.mm.runtime.host;

import android.os.Looper;
import android.view.View;
import java.util.WeakHashMap;

/** Shared ownership for edge-to-edge layout bits used by immersive and floating UI. */
public final class WindowLayoutHandoff {
    private static final int TAG = 0x7e0f4e43;
    private static final int LAYOUT_BITS = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;

    private static final class State {
        int base;
        int applied;
        int mask;
        final WeakHashMap<Object, Integer> claims = new WeakHashMap<>(2);
        State(int flags) { base = applied = flags; }
    }

    private WindowLayoutHandoff() { }

    public static void claim(View decor, Object owner, int bits) {
        requireMain();
        if (owner == null || bits == 0 || (bits & ~LAYOUT_BITS) != 0)
            throw new IllegalArgumentException("Invalid window layout claim");
        State state = state(decor);
        if (!state.claims.containsKey(owner) && state.claims.size() >= 3)
            throw new IllegalStateException("Window layout owner capacity");
        int current = decor.getSystemUiVisibility();
        observe(state, current);
        int added = bits & ~state.mask;
        state.base = (state.base & ~added) | (current & added);
        state.applied = (state.applied & ~added) | (current & added);
        state.mask |= bits;
        state.claims.merge(owner, bits, (before, next) -> before | next);
        apply(decor, state, current, state.base | claimed(state, null));
    }

    public static void release(View decor, Object owner) {
        requireMain();
        State state = taggedState(decor);
        if (state == null || !state.claims.containsKey(owner)) return;
        int current = decor.getSystemUiVisibility();
        observe(state, current);
        apply(decor, state, current, state.base | claimed(state, owner));
        state.claims.remove(owner);
        if (state.claims.isEmpty()) decor.setTag(TAG, null);
    }

    private static State state(View decor) {
        State state = taggedState(decor);
        if (state != null) return state;
        state = new State(decor.getSystemUiVisibility());
        decor.setTag(TAG, state);
        return state;
    }

    private static State taggedState(View decor) {
        return decor.getTag(TAG) instanceof State state ? state : null;
    }

    private static void observe(State state, int current) {
        int changed = (current ^ state.applied) & state.mask;
        state.base = (state.base & ~changed) | (current & changed);
    }

    private static int claimed(State state, Object except) {
        int bits = 0;
        for (var claim : state.claims.entrySet()) {
            if (claim.getKey() != except) bits |= claim.getValue();
        }
        return bits;
    }

    private static void apply(View decor, State state, int current, int requested) {
        int desired = (current & ~state.mask) | (requested & state.mask);
        try {
            if (current != desired) decor.setSystemUiVisibility(desired);
        } catch (RuntimeException | Error failure) {
            // A setter may fail after writing. Keep that write attributed to us so a
            // retry cannot mistake it for a new native baseline and leak layout bits.
            try { state.applied = decor.getSystemUiVisibility() & state.mask; }
            catch (RuntimeException | Error readFailure) { failure.addSuppressed(readFailure); }
            throw failure;
        }
        state.applied = desired & state.mask;
    }

    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("Window layout ownership requires main thread");
    }
}
