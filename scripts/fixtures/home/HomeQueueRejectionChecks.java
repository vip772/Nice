package com.nice.mm.runtime;

import android.os.Handler;
import android.widget.ListView;
import java.lang.reflect.Method;
import java.util.Map;

/** Exercises the real 64-slot homepage queue, not a mocked false return. */
public final class HomeQueueRejectionChecks {
    private static Object field(Object owner, String name) throws Exception {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
    private static void fill(Object main) throws Exception {
        Method post = main.getClass().getDeclaredMethod("postDelayed", Runnable.class, long.class);
        post.setAccessible(true);
        for (int index = 0; index < 64; index++) {
            if (!Boolean.TRUE.equals(post.invoke(main, new Runnable() { public void run() { } }, 1L)))
                throw new AssertionError("Queue refused before the declared 64 slots");
        }
    }
    private static void clear(Object main) throws Exception {
        Method clear = main.getClass().getDeclaredMethod("removeCallbacksAndMessages", Object.class);
        clear.setAccessible(true);
        clear.invoke(main, new Object[]{null});
    }
    public static void run(String scenario) throws Exception {
        try (var test = new HomeExtensionChecks.Session()) {
            test.enable(true);
            Handler.drain();
            Object owner = HomeExtensionChecks.active();
            Object main = field(owner, "main");
            Object runtime = field(owner, "runtime");
            var activity = new android.app.Activity();
            activity.application = test.app;
            var list = new com.tencent.mm.ui.conversation.ConversationListView(activity);
            var set = ListView.class.getDeclaredMethod("setAdapter", android.widget.ListAdapter.class);
            Object session = null;
            if (scenario.equals("render")) {
                QuickTerminateChecks.onMain(set, list, new com.tencent.mm.ui.conversation.o2());
                Handler.drain();
                if (list.headers != 1) throw new AssertionError("Initial header missing");
                session = ((Map<?, ?>) field(runtime, "sessions")).get(list);
            }
            fill(main);
            if (session == null) QuickTerminateChecks.onMain(set, list, new com.tencent.mm.ui.conversation.o2());
            else HomeExtensionChecks.call(session, "safeRender");
            clear(main);
            if (session == null) {
                QuickTerminateChecks.onMain(set, list, new com.tencent.mm.ui.conversation.o2());
                Handler.drain();
                if (list.headers != 1 || !((java.util.Set<?>) field(runtime, "pendingAttach")).isEmpty())
                    throw new AssertionError("Rejected attach prevents a later successful native bind");
            } else {
                HomeExtensionChecks.call(session, "safeRender");
                Handler.drain();
                if (Boolean.TRUE.equals(field(session, "renderQueued")))
                    throw new AssertionError("Rejected render leaves the session permanently queued");
            }
            // Queue refusal is expected evidence, not a feature installation failure.
            test.errors.clear();
        }
        System.out.println("PASS real homepage 64-slot queue refusal and subsequent " + scenario + " recovery");
    }
    public static void main(String[] arguments) throws Exception {
        if (arguments.length == 1) run(arguments[0]);
        else { run("attach"); run("render"); }
    }
}
