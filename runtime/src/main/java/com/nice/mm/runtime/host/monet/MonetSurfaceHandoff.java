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

    interface Owner {
        void releaseBackground(View view);
        void releaseBars(Activity activity);
        default void releaseImage(View view) { }
        void refresh(View view);
    }

    private static final class Token {
        WeakReference<Owner> owner = new WeakReference<>(null);
        boolean background;
        boolean bars;
        boolean image;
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
        return !token.background;
    }

    static boolean backgroundSuspended(View view) {
        return view.getTag(TAG) instanceof Token token && token.background;
    }

    static boolean barsSuspended(View view) {
        return view.getTag(TAG) instanceof Token token && token.bars;
    }

    static void unbind(View view, Owner owner) {
        if (!(view.getTag(TAG) instanceof Token token) || token.owner.get() != owner) return;
        token.owner.clear();
        if (!token.background && !token.bars && !token.image) view.setTag(TAG, null);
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
        refreshOrClear(view, token);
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
        refreshOrClear(view, token);
    }

    private static void refreshOrClear(View view, Token token) {
        Owner owner = token.owner.get();
        if (owner != null) owner.refresh(view);
        else if (!token.background && !token.bars && !token.image) view.setTag(TAG, null);
    }
}
