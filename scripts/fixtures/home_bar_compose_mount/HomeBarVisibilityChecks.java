package com.nice.mm.host.homebar;

import android.animation.ValueAnimator;
import android.view.View;
import com.nice.mm.runtime.host.homebar.HomeBarUi;

/** Exercises the production visibility controller with deterministic Android property/animator bodies. */
public final class HomeBarVisibilityChecks {
    private static HomeBarUi.State state(boolean recent, boolean scroll) {
        return new HomeBarUi.State(0, 0, 0f, 0, 0, 0, false, recent, scroll);
    }

    private static HomeBarUi.Configuration config(boolean floating, boolean autoHide) {
        return new HomeBarUi.Configuration(floating, autoHide, true, true, false, false, 8, 100);
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }

    private static void shown(View view) {
        check(view.getVisibility() == View.VISIBLE && view.getAlpha() == 1f
                && view.getTranslationY() == 0f && view.getScaleX() == 1f, "View not fully restored");
    }

    private static void hidden(View view) {
        check(view.getVisibility() == View.INVISIBLE && view.getAlpha() == 0f
                && view.getTranslationY() == view.getHeight() && view.getScaleX() < 1f,
                "View not fully hidden");
    }

    public static void main(String[] args) {
        var floating = config(true, true);
        var view = new HomeBarHostView(new android.content.Context(), new HomeBarDrawGuard(() -> true, failure -> {
            throw failure;
        }));
        var visibility = new HomeBarVisibility(view);
        visibility.update(floating, state(false, false), false);
        shown(view);
        check(ValueAnimator.latest == null, "Initial visible state does not allocate or animate");
        visibility.update(config(true, false), state(false, true), true);
        shown(view);
        visibility.update(floating, state(false, true), true);
        var animation = ValueAnimator.latest;
        animation.frame(.5f);
        check(view.getAlpha() == .5f && view.getTranslationY() == view.getHeight() / 2f, "Hide drives real view setters");
        visibility.update(floating, state(false, true), true);
        check(animation.starts == 1, "Equal hide target does not restart");
        visibility.update(floating, state(false, false), true);
        check(view.getAlpha() == .5f && ValueAnimator.latest == animation, "Direction reversal starts at current progress");
        animation.frame(1f);
        shown(view);
        visibility.update(floating, state(false, true), true);
        animation.frame(1f);
        hidden(view);
        visibility.update(floating, state(false, false), true);
        animation.frame(.75f);
        visibility.update(config(true, false), state(true, false), true);
        check(!animation.running, "Opening recent apps stops a running reveal immediately");
        hidden(view);
        visibility.update(floating, state(true, true), true);
        visibility.update(floating, state(false, true), true);
        hidden(view);
        visibility.update(floating, state(false, false), true);
        animation.frame(1f);
        shown(view);
        visibility.update(floating, state(false, true), true);
        visibility.settle();
        hidden(view);
        check(!animation.running, "Backgrounding stops the current animation");
        visibility.update(config(false, true), state(true, true), false);
        shown(view);
        visibility.update(floating, state(false, true), true);
        visibility.close();
        animation.frame(1f);
        shown(view);
        check(!animation.running && animation.listeners() == 0, "Dispose cancels and unregisters owned animation");
        view.fixtureAttached = false;
        try (var beforeAttach = new HomeBarVisibility(view)) {
            beforeAttach.update(floating, state(false, true), true);
            hidden(view);
            check(ValueAnimator.latest == animation, "An unattached view settles without creating an animator");
        }
        System.out.println("PASS native home-bar view visibility: immediate panel priority, scroll reversal, inactive snap and cleanup");
    }
}
