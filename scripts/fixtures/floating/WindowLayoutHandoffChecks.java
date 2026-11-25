package com.nice.mm.runtime.host;

import android.view.View;

/** Actual shared layout coordinator; Android setters/Looper are explicit JVM bodies. */
public final class WindowLayoutHandoffChecks {
    private static final int STABLE = View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
    private static final int FULL = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
    private static final int NAV = View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
    private static final int ALL = STABLE | FULL | NAV;
    private static final int LIGHT = 8192;
    private static final int TAG = 0x7e0f4e43;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static final class FlagView extends View {
        boolean failBefore, failAfter;
        int writes;
        FlagView() { super(new android.content.Context()); }
        @Override public void setSystemUiVisibility(int flags) {
            if (failBefore) throw new IllegalStateException("fixture before write");
            super.setSystemUiVisibility(flags);
            writes++;
            if (failAfter) throw new IllegalStateException("fixture after write");
        }
    }
    private static void expectFailure(Runnable action) {
        try { action.run(); throw new AssertionError("setter failure swallowed"); }
        catch (IllegalStateException expected) { /* Retained production state is checked by retry. */ }
    }
    private static void orders() {
        int[][] permutations = {{0,1,2},{0,2,1},{1,0,2},{1,2,0},{2,0,1},{2,1,0}};
        for (int[] enable : permutations) for (int[] disable : permutations) {
            for (int base : new int[]{0, LIGHT, LIGHT | STABLE, ALL}) {
                FlagView view = new FlagView(); view.setSystemUiVisibility(base);
                for (int cycle = 0; cycle < 20; cycle++) {
                    Object[] owners = {new Object(), new Object(), new Object()};
                    for (int owner : enable) WindowLayoutHandoff.claim(view, owners[owner], ALL);
                    check(view.getSystemUiVisibility() == (base | ALL), "all three active owners hold layout");
                    int writes = view.writes;
                    for (int owner : enable) WindowLayoutHandoff.claim(view, owners[owner], ALL);
                    check(view.writes == writes, "stable repeated claims do not write the setter");
                    for (int i = 0; i < disable.length; i++) {
                        WindowLayoutHandoff.release(view, owners[disable[i]]);
                        check(view.getSystemUiVisibility() == (i == 2 ? base : base | ALL),
                                "all enable/close permutations retain live owner and final native baseline");
                    }
                    check(view.getTag(TAG) == null, "last successful release removes shared state");
                }
            }
        }
    }
    private static void partialAndNativeWrites() {
        FlagView view = new FlagView(); view.setSystemUiVisibility(LIGHT);
        Object first = new Object(), second = new Object();
        WindowLayoutHandoff.claim(view, first, STABLE | FULL);
        WindowLayoutHandoff.claim(view, second, NAV);
        WindowLayoutHandoff.release(view, first);
        check(view.getSystemUiVisibility() == (LIGHT | NAV), "disjoint bits retire independently");
        WindowLayoutHandoff.release(view, second);
        check(view.getSystemUiVisibility() == LIGHT, "disjoint final restore");
        for (boolean firstClosesFirst : new boolean[]{true, false}) {
            WindowLayoutHandoff.claim(view, first, ALL);
            WindowLayoutHandoff.claim(view, second, ALL);
            // A native writer clears FULL and changes unrelated light-bar flags.
            view.setSystemUiVisibility((ALL & ~FULL) | 16);
            WindowLayoutHandoff.release(view, firstClosesFirst ? first : second);
            check(view.getSystemUiVisibility() == (ALL | 16), "live owner retains layout, unrelated native flags preserved");
            WindowLayoutHandoff.release(view, firstClosesFirst ? second : first);
            check(view.getSystemUiVisibility() == 16, "last release restores observed native layout baseline");
            // A new generation starts from the new native flags, not a retired record.
            WindowLayoutHandoff.claim(view, first, ALL);
            WindowLayoutHandoff.release(view, first);
            check(view.getSystemUiVisibility() == 16 && view.getTag(TAG) == null, "no stale cross-generation claims");
        }
    }
    private static void setterFailures() {
        for (boolean after : new boolean[]{false, true}) {
            FlagView view = new FlagView(); view.setSystemUiVisibility(LIGHT);
            Object owner = new Object();
            view.failBefore = !after; view.failAfter = after;
            expectFailure(() -> WindowLayoutHandoff.claim(view, owner, ALL));
            check(view.getTag(TAG) != null, "failed claim remains available for cleanup");
            view.failBefore = view.failAfter = false;
            WindowLayoutHandoff.release(view, owner);
            check(view.getSystemUiVisibility() == LIGHT && view.getTag(TAG) == null,
                    "failed claim, including after-write exception, restores native flags");

            WindowLayoutHandoff.claim(view, owner, ALL);
            view.failBefore = !after; view.failAfter = after;
            expectFailure(() -> WindowLayoutHandoff.release(view, owner));
            check(view.getTag(TAG) != null, "failed release retains exact owner claim");
            view.failBefore = view.failAfter = false;
            Object next = new Object(); WindowLayoutHandoff.claim(view, next, ALL);
            WindowLayoutHandoff.release(view, owner);
            check(view.getSystemUiVisibility() == (LIGHT | ALL), "retry preserves concurrent live owner");
            WindowLayoutHandoff.release(view, next);
            check(view.getSystemUiVisibility() == LIGHT && view.getTag(TAG) == null,
                    "failed release then new claimant still restores original native flags");
        }
    }
    public static void run() {
        orders(); partialAndNativeWrites(); setterFailures();
        System.out.println("PASS production WindowLayoutHandoff: 2880 three-owner cycles, all enable/close permutations, stable no-write, native rebase and before/after setter failures");
    }
}
