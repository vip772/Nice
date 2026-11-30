package com.nice.mm.runtime.host.monet;

import android.app.Activity;
import android.view.View;
import java.lang.ref.WeakReference;

/**
 * Per-surface handover between two independent owners. Tags contain no strong page/owner reference.
 * The immersive owner suspends BEFORE capturing native colors, and resumes AFTER restoration.
 */
public final class MonetSurfaceHandoff {
    private static final int TAG = 0x7e0f4e42;

    public interface BackgroundRestore {
        default boolean transparentChrome() { return false; }
        boolean rebase(View view, android.graphics.drawable.Drawable previous, android.graphics.drawable.Drawable next);
        default android.graphics.drawable.Drawable logicalBackground(View view, android.graphics.drawable.Drawable displayed) {
            return displayed;
        }
    }

    interface Owner {
        void releaseBackground(View view);
        void releaseBars(Activity activity);
        default void releaseNavigationBackground(Activity activity) { }
        default void releaseImage(View view) { }
        void refresh(View view);
    }

    private static final class Token {
        WeakReference<Owner> owner = new WeakReference<>(null);
        boolean background;
        boolean bars;
        boolean image;
        java.util.WeakHashMap<Object, Boolean> backgroundClaims;
        java.util.WeakHashMap<Object, Boolean> barClaims;
        java.util.WeakHashMap<Object, Boolean> navigationBackgroundClaims;
        boolean navigationBackgroundHeld() {
            return navigationBackgroundClaims != null && !navigationBackgroundClaims.isEmpty();
        }
        WeakReference<BackgroundRestore> backgroundRestore = new WeakReference<>(null);
        WeakReference<Runnable> backgroundObserver = new WeakReference<>(null);
        boolean backgroundHeld() { return background || backgroundClaims != null && !backgroundClaims.isEmpty(); }
        boolean barsHeld() { return bars || barClaims != null && !barClaims.isEmpty(); }
    }

    private MonetSurfaceHandoff() { }

    private static Token token(View view) {
        Object existing = view.getTag(TAG);
        if (existing instanceof Token value) return value;
        Token value = new Token();
        view.setTag(TAG, value);
        return value;
    }

    static boolean bind(View view, Owner owner) {
        Token token = token(view);
        if (token.owner.get() != owner) token.owner = new WeakReference<>(owner);
        return !token.backgroundHeld();
    }

    static boolean backgroundSuspended(View view) {
        return view.getTag(TAG) instanceof Token token && token.backgroundHeld();
    }

    static boolean barsSuspended(View view) {
        return view.getTag(TAG) instanceof Token token && token.barsHeld();
    }

    static boolean navigationBackgroundSuspended(View view) {
        return view.getTag(TAG) instanceof Token token && token.navigationBackgroundHeld();
    }

    static void unbind(View view, Owner owner) {
        if (!(view.getTag(TAG) instanceof Token token) || token.owner.get() != owner) return;
        token.owner.clear();
        clearIfIdle(view, token);
    }

    /** Weak callback from an immersive surface snapshot; floating owners may only rebase it by identity. */
    public static void bindBackgroundRestore(View view, BackgroundRestore restore) {
        Token token = token(view);
        if (token.backgroundRestore.get() == restore) return;
        token.backgroundRestore = new WeakReference<>(java.util.Objects.requireNonNull(restore));
        Runnable observer = token.backgroundObserver.get();
        if (observer != null) observer.run();
    }

    public static void unbindBackgroundRestore(View view, BackgroundRestore restore) {
        if (!(view.getTag(TAG) instanceof Token token) || token.backgroundRestore.get() != restore) return;
        token.backgroundRestore.clear();
        Runnable observer = token.backgroundObserver.get();
        if (observer != null) observer.run();
        clearIfIdle(view, token);
    }

    public static boolean rebaseBackgroundRestore(View view, android.graphics.drawable.Drawable previous,
                                                   android.graphics.drawable.Drawable next) {
        if (!(view.getTag(TAG) instanceof Token token)) return false;
        BackgroundRestore restore = token.backgroundRestore.get();
        return restore != null && restore.rebase(view, previous, next);
    }

    /** Actual managed chat-chrome state, not the configured feature switch or a sampled pixel. */
    public static boolean transparentChrome(View view) {
        if (!(view.getTag(TAG) instanceof Token token)) return false;
        BackgroundRestore restore = token.backgroundRestore.get();
        return restore != null && restore.transparentChrome();
    }

    /** One weak style observer per tracked chrome View; no hook, task, polling or global index. */
    public static AutoCloseable observeBackground(View view, Runnable observer) {
        Token token = token(view);
        Runnable previous = token.backgroundObserver.get();
        if (previous != null && previous != observer)
            throw new IllegalStateException("Background style observer already owned");
        token.backgroundObserver = new WeakReference<>(java.util.Objects.requireNonNull(observer));
        WeakReference<View> target = new WeakReference<>(view);
        return () -> {
            View current = target.get();
            if (current == null || token.backgroundObserver.get() != observer) return;
            token.backgroundObserver.clear();
            clearIfIdle(current, token);
        };
    }

    /** Read through an active immersive marker without mistaking it for the native baseline. */
    public static android.graphics.drawable.Drawable logicalBackground(View view) {
        android.graphics.drawable.Drawable displayed = view.getBackground();
        if (!(view.getTag(TAG) instanceof Token token)) return displayed;
        BackgroundRestore restore = token.backgroundRestore.get();
        return restore == null ? displayed : restore.logicalBackground(view, displayed);
    }

    private static void clearIfIdle(View view, Token token) {
        if (!token.backgroundHeld() && !token.barsHeld() && !token.navigationBackgroundHeld()
                && !token.image && token.backgroundRestore.get() == null
                && token.backgroundObserver.get() == null)
            view.setTag(TAG, null);
    }

    public static void suspendBackground(View view) {
        Token token = token(view);
        token.background = true;
        Owner owner = token.owner.get();
        if (owner != null) owner.releaseBackground(view);
    }

    public static void resumeBackground(View view) {
        if (!(view.getTag(TAG) instanceof Token token)) return;
        token.background = false;
        try {
            if (!token.backgroundHeld()) refreshOrClear(view, token);
        } catch (RuntimeException | Error failure) {
            token.background = true;
            throw failure;
        }
    }

    static boolean imageSuspended(View view) {
        return view.getTag(TAG) instanceof Token token && token.image;
    }

    public static void suspendImage(View view) {
        Token token=token(view);token.image=true;
        Owner owner=token.owner.get();if(owner!=null)owner.releaseImage(view);
    }

    public static void resumeImage(View view) {
        if(!(view.getTag(TAG) instanceof Token token))return;
        token.image=false;refreshOrClear(view,token);
    }

    public static void suspendBars(Activity activity) {
        View view = activity.getWindow().getDecorView();
        Token token = token(view);
        token.bars = true;
        Owner owner = token.owner.get();
        if (owner != null) owner.releaseBars(activity);
    }

    public static void resumeBars(Activity activity) {
        View view = activity.getWindow().getDecorView();
        if (!(view.getTag(TAG) instanceof Token token)) return;
        token.bars = false;
        try {
            if (!token.barsHeld()) refreshOrClear(view, token);
        } catch (RuntimeException | Error failure) {
            token.bars = true;
            throw failure;
        }
    }

    /** Counted floating owners coexist with the original immersive boolean holder. */
    public static void claimBackground(View view, Object claimant) {
        Token token = token(view);
        if (token.backgroundClaims == null) token.backgroundClaims = new java.util.WeakHashMap<>();
        if (token.backgroundClaims.containsKey(claimant)) return;
        if (token.backgroundClaims.size() >= 2) throw new IllegalStateException("Background claim capacity");
        token.backgroundClaims.put(java.util.Objects.requireNonNull(claimant), Boolean.TRUE);
        Owner owner = token.owner.get();
        if (owner != null) owner.releaseBackground(view);
    }

    public static void releaseBackground(View view, Object claimant) {
        if (!(view.getTag(TAG) instanceof Token token) || token.backgroundClaims == null) return;
        if (token.backgroundClaims.remove(claimant) == null || token.backgroundHeld()) return;
        try {
            refreshOrClear(view, token);
        } catch (RuntimeException | Error failure) {
            token.backgroundClaims.put(claimant, Boolean.TRUE);
            throw failure;
        }
    }

    public static void claimBars(Activity activity, Object claimant) {
        View view = activity.getWindow().getDecorView();
        Token token = token(view);
        if (token.barClaims == null) token.barClaims = new java.util.WeakHashMap<>();
        if (token.barClaims.containsKey(claimant)) return;
        if (token.barClaims.size() >= 2) throw new IllegalStateException("Bar claim capacity");
        token.barClaims.put(java.util.Objects.requireNonNull(claimant), Boolean.TRUE);
        Owner owner = token.owner.get();
        if (owner != null) owner.releaseBars(activity);
    }

    public static void releaseBars(Activity activity, Object claimant) {
        View view = activity.getWindow().getDecorView();
        if (!(view.getTag(TAG) instanceof Token token) || token.barClaims == null) return;
        if (token.barClaims.remove(claimant) == null || token.barsHeld()) return;
        try {
            refreshOrClear(view, token);
        } catch (RuntimeException | Error failure) {
            token.barClaims.put(claimant, Boolean.TRUE);
            throw failure;
        }
    }

    /** Footer ownership is limited to the native navigation fill; status and Window bars stay managed. */
    public static void claimNavigationBackground(Activity activity, Object claimant) {
        View view = activity.getWindow().getDecorView();
        Token token = token(view);
        if (token.navigationBackgroundClaims == null) token.navigationBackgroundClaims = new java.util.WeakHashMap<>();
        if (token.navigationBackgroundClaims.containsKey(claimant)) return;
        if (token.navigationBackgroundClaims.size() >= 2)
            throw new IllegalStateException("Navigation background claim capacity");
        token.navigationBackgroundClaims.put(java.util.Objects.requireNonNull(claimant), Boolean.TRUE);
        Owner owner = token.owner.get();
        if (owner != null) owner.releaseNavigationBackground(activity);
    }

    public static void releaseNavigationBackground(Activity activity, Object claimant) {
        View view = activity.getWindow().getDecorView();
        if (!(view.getTag(TAG) instanceof Token token) || token.navigationBackgroundClaims == null) return;
        if (token.navigationBackgroundClaims.remove(claimant) == null || token.navigationBackgroundHeld()) return;
        try {
            refreshOrClear(view, token);
        } catch (RuntimeException | Error failure) {
            token.navigationBackgroundClaims.put(claimant, Boolean.TRUE);
            throw failure;
        }
    }

    private static void refreshOrClear(View view, Token token) {
        Owner owner = token.owner.get();
        if (owner != null) owner.refresh(view);
        else if (!token.backgroundHeld() && !token.barsHeld() && !token.navigationBackgroundHeld()
                && !token.image && token.backgroundRestore.get() == null
                && token.backgroundObserver.get() == null)
            view.setTag(TAG, null);
    }
}
