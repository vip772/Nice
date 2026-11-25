package com.nice.mm.runtime;

import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import com.nice.mm.runtime.host.floating.FloatingListPadding;
import com.nice.mm.runtime.host.immersive.ChatInputMessageUnderlay;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Actual underlay restore and padding manager; only its preexisting layout State is injected. */
public final class FloatingUnderlayPaddingChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static final class PaddingList extends LinearLayout {
        boolean failBefore, failAfter;
        PaddingList() { super(new Context()); }
        @Override public void setPadding(int l, int t, int r, int b) {
            if (failBefore) throw new IllegalStateException("underlay before padding write fixture");
            super.setPadding(l, t, r, b);
            if (failAfter) throw new IllegalStateException("underlay after padding write fixture");
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<ViewGroup, Object> states(ChatInputMessageUnderlay owner) throws Exception {
        Field field = ChatInputMessageUnderlay.class.getDeclaredField("states");
        field.setAccessible(true);
        return (Map<ViewGroup, Object>) field.get(owner);
    }

    private static PaddingList register(ChatInputMessageUnderlay owner, ViewGroup scroll,
                                        Map<ViewGroup, Object> states) throws Exception {
        PaddingList list = new PaddingList();
        list.setPadding(1, 2, 3, 7);
        Class<?> type = Class.forName(ChatInputMessageUnderlay.class.getName() + "$State");
        Constructor<?> constructor = type.getDeclaredConstructor(View.class, ViewGroup.class, int.class, boolean.class);
        constructor.setAccessible(true);
        // Geometry is deliberately unexpanded; this test isolates real restore bookkeeping,
        // shared padding and clip restoration, not target resolution or native measurement.
        Object state = constructor.newInstance(new View(new Context()), list, 0, true);
        Field appliedClip = type.getDeclaredField("appliedClip");
        appliedClip.setAccessible(true);
        appliedClip.setBoolean(state, false);
        states.put(scroll, state);
        FloatingListPadding.set(owner, list, 70);
        list.setClipToPadding(false);
        return list;
    }

    private static void run() throws Exception {
        for (boolean all : new boolean[]{false, true})
            for (boolean after : new boolean[]{false, true})
                for (boolean shared : new boolean[]{false, true})
                    for (boolean nativeLater : new boolean[]{false, true}) {
                        ChatInputMessageUnderlay owner = new ChatInputMessageUnderlay();
                        Map<ViewGroup, Object> states = states(owner);
                        Map<ViewGroup, PaddingList> lists = new IdentityHashMap<>();
                        List<ViewGroup> retained = new ArrayList<>();
                        for (int i = 0; i < (all ? 4 : 1); i++) {
                            ViewGroup scroll = new LinearLayout(new Context());
                            retained.add(scroll);
                            lists.put(scroll, register(owner, scroll, states));
                        }
                        // Fail the first actual iteration item so batch isolation is deterministic.
                        ViewGroup brokenScroll = states.keySet().iterator().next();
                        PaddingList broken = lists.get(brokenScroll);
                        Object other = new Object();
                        if (shared) FloatingListPadding.set(other, broken, 50);
                        broken.failBefore = !after;
                        broken.failAfter = after;
                        boolean failed = false;
                        try {
                            if (all) owner.restoreAll(); else owner.restore(brokenScroll);
                        } catch (IllegalStateException expected) { failed = true; }
                        check(failed && states.containsKey(brokenScroll),
                                "failed underlay restore retains the exact state for retry");
                        for (ViewGroup scroll : retained) if (scroll != brokenScroll) {
                            PaddingList healthy = lists.get(scroll);
                            check(healthy.getPaddingBottom() == 7 && healthy.getClipToPadding() && !states.containsKey(scroll),
                                    "restoreAll isolates a failed list and restores every healthy list");
                        }
                        broken.failBefore = broken.failAfter = false;
                        if (nativeLater) broken.setPadding(1, 2, 3, 99);
                        owner.restoreAll();
                        check(states.isEmpty() && broken.getClipToPadding(),
                                "successful retry removes the retained state only after clip restoration");
                        check(broken.getPaddingBottom() == (nativeLater ? 99 : shared ? 57 : 7),
                                "underlay retry preserves the remaining owner or native later write");
                        if (shared) FloatingListPadding.release(other, broken);
                        check(broken.getPaddingBottom() == (nativeLater ? 99 : 7),
                                "last owner restores the original baseline after underlay failure");
                    }
        System.out.println("PASS actual underlay restore: 16 before/after-write single/batch scenarios, retained state, healthy-list isolation, shared owner and native later write");
    }

    public static void main(String[] args) throws Exception {
        Exception[] failure = {null};
        Looper.onMain(() -> {
            try { run(); } catch (Exception error) { failure[0] = error; }
        });
        if (failure[0] != null) throw failure[0];
    }
}
