package com.nice.mm.runtime.host;

import android.os.Looper;
import android.view.View;
import android.view.Window;
import java.util.WeakHashMap;

/** Transparent status-bar ownership shared by the floating header and immersive renderer. */
public final class WindowStatusBarHandoff {
    private static final int TAG = 0x7e0f4e46;
    private static final class State {
        int base, applied, writing;
        final WeakHashMap<Object, Boolean> claims = new WeakHashMap<>(2);
        State(int color) { base = applied = color; }
    }
    private WindowStatusBarHandoff() { }

    public static void claim(Window window, Object owner) {
        requireMain();
        java.util.Objects.requireNonNull(owner);
        State state = state(window);
        if (!state.claims.containsKey(owner) && state.claims.size() >= 2)
            throw new IllegalStateException("Status bar owner capacity");
        observe(window, state);
        state.claims.put(owner, Boolean.TRUE);
        apply(window, state, 0);
    }

    public static void release(Window window, Object owner) {
        requireMain();
        State state = tagged(window);
        if (state == null || !state.claims.containsKey(owner)) return;
        observe(window, state);
        apply(window, state, state.claims.size() > 1 ? 0 : state.base);
        state.claims.remove(owner);
        if (state.claims.isEmpty()) window.getDecorView().setTag(TAG, null);
    }

    /** Existing immersive PhoneWindow interception records a native color before coercing it. */
    public static void rememberNativeColor(Window window, int color) {
        requireMain();
        State state = tagged(window);
        if (state != null && state.writing == 0) state.base = color;
    }

    /** Our final restoration must pass through the existing immersive setter hook unchanged. */
    public static boolean isWriting(Window window) {
        State state = tagged(window);
        return state != null && state.writing != 0;
    }

    private static State tagged(Window window) {
        return window.getDecorView().getTag(TAG) instanceof State state ? state : null;
    }
    private static State state(Window window) {
        State state = tagged(window);
        if (state != null) return state;
        state = new State(window.getStatusBarColor());
        window.getDecorView().setTag(TAG, state);
        return state;
    }
    private static void observe(Window window, State state) {
        int current = window.getStatusBarColor();
        if (current != state.applied) state.base = current;
    }
    private static void apply(Window window, State state, int desired) {
        state.writing++;
        try {
            if (window.getStatusBarColor() != desired) window.setStatusBarColor(desired);
            state.applied = desired;
        } catch (RuntimeException | Error failure) {
            try { state.applied = window.getStatusBarColor(); }
            catch (RuntimeException | Error readFailure) { failure.addSuppressed(readFailure); }
            throw failure;
        } finally {
            state.writing--;
        }
    }
    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("Status bar ownership requires main thread");
    }
}
