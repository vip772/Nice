package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import bsh.Interpreter;
import com.nice.mm.core.feature.FeatureContext;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.plugin.HostScriptChecks.*;

/** Production BeanShell timers with explicit, deterministically dispatched main-looper messages. */
public final class PlDelayChecks {
    private static final ConcurrentLinkedQueue<String> EVENTS = new ConcurrentLinkedQueue<>();
    private static volatile CountDownLatch entered, released;
    public static void record(String name) {
        check(Looper.myLooper() == Looper.getMainLooper());
        EVENTS.add(name);
    }
    public static void pause() {
        entered.countDown();
        try { check(released.await(4, TimeUnit.SECONDS)); }
        catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new AssertionError(failure); }
    }
    private static final String SOURCE = """
            nice.usePlCompatibility();
            import com.nice.mm.runtime.plugin.PlDelayChecks;
            void run() { PlDelayChecks.record("direct"); }
            directRunnable = this;
            void onLoad() {
                delay(-12, this);
                int value = 42;
                delay(10, new Runnable() { public void run() { PlDelayChecks.record("captured:" + value); } });
                PlDelayChecks.pause();
            }
            void block() { PlDelayChecks.pause(); }
            void testReject(r) { delay(0, r); }
            void fill() { for (int n=0; n<130; n++) delay(60, this); PlDelayChecks.onFilled(); }
            void add() { delay(0, this); }
            void addNull() { delay(0, null); }
            void addNested() { delay(0, new Runnable() { public void run() { delay(0, directRunnable); } }); }
            void addBroken() {
                delay(0, new Runnable() { public void run() { while (true) {} } });
                delay(0, this);
            }
            """;
    private static final AtomicInteger FILLED = new AtomicInteger();
    public static void onFilled() { FILLED.incrementAndGet(); }

    private static int delayed(PluginOwner owner) { return (int) owner.runtimeStatus().get("delayed"); }
    private static Handler handler(PluginOwner owner) throws Exception {
        var field = PluginOwner.class.getDeclaredField("main");
        field.setAccessible(true);
        return (Handler) field.get(owner);
    }
    private static void preparePause() { entered = new CountDownLatch(1); released = new CountDownLatch(1); }
    private static void waitPaused() throws Exception { check(entered.await(4, TimeUnit.SECONDS)); }
    private static void call(PluginOwner owner, String name) throws Exception {
        owner.execute(() -> owner.invoke(name, null, false, 2000)).get(5, TimeUnit.SECONDS);
        check(owner.active() && owner.state().equals("RUNNING"));
    }
    private static void checkEvent(String expected) {
        String actual = EVENTS.poll();
        if (!expected.equals(actual)) throw new AssertionError("Delay callback: expected " + expected + ", got " + actual);
    }
    private static PluginOwner owner(FeatureContext feature, Path dir, String id) {
        return new PluginOwner(feature, new Application(), id, dir, (ignored, state) -> {});
    }
    static void verify(FeatureContext feature, Path dir, List<Throwable> errors) throws Exception {
        Handler.deferPosts = true;
        PluginOwner owner = owner(feature, dir, "pl-delay");
        try {
            int failures = errors.size();
            preparePause();
            owner.start(SOURCE);
            if (!entered.await(4, TimeUnit.SECONDS)) {
                AssertionError failure = new AssertionError("initial PL timer did not reach its worker barrier: " + owner.state());
                errors.subList(failures, errors.size()).forEach(failure::addSuppressed);
                throw failure;
            }
            Handler main = handler(owner);
            check(main.timers() == 2 && delayed(owner) == 2);
            main.expireThrough(0);
            check(Handler.queuedPosts() == 0 && EVENTS.isEmpty()); // Not RUNNING yet, not even posted.
            released.countDown();
            owner.execute(() -> {}).get(5, TimeUnit.SECONDS);
            awaitRunning(owner, errors);
            Handler.drainPosts(); checkEvent("direct");
            check(main.timers() == 1 && delayed(owner) == 1);
            main.expireThrough(10); Handler.drainPosts(); checkEvent("captured:42");
            check(delayed(owner) == 0 && EVENTS.isEmpty());

            Interpreter foreign = new Interpreter();
            foreign.eval("void run() { throw new AssertionError(); }");
            for (Runnable other : List.of(foreign.getNameSpace().getThis(foreign), (Runnable) () -> { throw new AssertionError(); })) {
                owner.execute(() -> {
                    try { owner.invoke("testReject", other, true, 2000); throw new AssertionError("foreign Runnable admitted"); }
                    catch (PluginOwner.ScriptFailure rejected) {
                        check(rejected.getCause() instanceof bsh.TargetError err && err.getTarget() instanceof IllegalArgumentException);
                    }
                }).get(5, TimeUnit.SECONDS);
                check(owner.active() && main.timers() == 0);
            }
            call(owner, "addNull"); check(main.timers() == 0);
            call(owner, "addNested"); main.expire(); Handler.drainPosts();
            check(main.timers() == 1 && delayed(owner) == 1);
            main.expire(); Handler.drainPosts(); checkEvent("direct");

            for (int i=0; i<20; i++) {
                call(owner, "add");
                preparePause();
                Future<?> busy = owner.execute(() -> owner.invoke("block", null, false, 2000));
                waitPaused();
                main.expire(); Handler.drainPosts();
                check(Handler.queuedPosts() == 0 && delayed(owner) == 1 && EVENTS.isEmpty());
                released.countDown(); busy.get(5, TimeUnit.SECONDS);
                check(Handler.queuedPosts() == 1);
                Handler.drainPosts(); checkEvent("direct"); check(delayed(owner) == 0);
            }
            Handler.rejectTimers = true;
            call(owner, "add"); check(delayed(owner) == 0 && main.timers() == 0);
            Handler.rejectTimers = false;
            call(owner, "add"); Handler.rejectPosts = true;
            main.expire(); check(delayed(owner) == 0 && Handler.queuedPosts() == 0);
            Handler.rejectPosts = false;
            call(owner, "addBroken"); main.expire(); Handler.drainPosts();
            checkEvent("direct"); check(delayed(owner) == 0 && errors.size() == failures + 3);

            call(owner, "fill"); check(FILLED.get() == 1);
            check(delayed(owner) == 128 && main.timers() == 128 && errors.size() == failures + 4);
            for (int i=0; i<16; i++) owner.later("unused", null, 1000);
            try { owner.later("unused", null, 1000); throw new AssertionError("Nice delay quota"); }
            catch (RejectedExecutionException expected) { check(delayed(owner) == 144 && main.timers() == 144); }
            main.expireThrough(60); Runnable dequeued = Handler.takeNextPost(); check(dequeued != null);
            owner.close(); awaitOwnerExit(owner);
            dequeued.run(); // Handler had already delivered this message before cancellation.
            check(Handler.queuedPosts() == 0 && main.timers() == 0 && delayed(owner) == 0 && EVENTS.isEmpty());
        } finally {
            released.countDown(); owner.close(); awaitOwnerExit(owner);
            Handler.rejectTimers = false; Handler.rejectPosts = false;
            Handler.drainPosts(); Handler.deferPosts = false;
        }
        closeInFlight(feature, dir, errors);
        System.out.println("PASS PL delay: documented anonymous Runnable, direct script this, closure/negative/null, main dispatch, 20 actual busy-release cycles, nested schedule, independent 128+16 limits, posting rejection, failure isolation, late-message discard and terminal cleanup with a full worker queue");
    }

    private static void closeInFlight(FeatureContext feature, Path dir, List<Throwable> errors) throws Exception {
        Handler.deferPosts = true;
        PluginOwner retiring = owner(feature, dir, "retiring-delay");
        CountDownLatch workerRelease = new CountDownLatch(1), workerEntered = new CountDownLatch(1);
        ExecutorService control = Executors.newSingleThreadExecutor();
        try {
            preparePause();
            retiring.start("""
                    nice.usePlCompatibility();
                    import com.nice.mm.runtime.plugin.PlDelayChecks;
                    void onLoad() { delay(0, new Runnable() { public void run() { PlDelayChecks.pause(); } }); }
                    """);
            awaitRunning(retiring, errors);
            var handler = handler(retiring);
            handler.expire();
            Future<?> stopper = control.submit(() -> {
                try {
                    waitPaused();
                    retiring.execute(() -> {
                        workerEntered.countDown();
                        boolean done = false;
                        while (!done) try { done = workerRelease.await(4, TimeUnit.SECONDS); check(done); }
                        catch (InterruptedException ignored) { /* Simulate a worker awaiting a real exit. */ }
                    });
                    check(workerEntered.await(4, TimeUnit.SECONDS));
                    for (int i=0; i<16; i++) retiring.execute(() -> { throw new AssertionError("retired queue ran"); });
                    retiring.close();
                    check(!retiring.cleanupComplete() && retiring.runtimeStatus().get("queued").equals(16));
                } catch (Exception failure) { throw new AssertionError(failure); }
                finally { released.countDown(); }
            });
            Handler.drainPosts();
            stopper.get(5, TimeUnit.SECONDS);
            check(!retiring.cleanupComplete() && retiring.runtimeStatus().get("queued").equals(1));
            workerRelease.countDown(); awaitOwnerExit(retiring);
            check(handler.timers() == 0 && Handler.queuedPosts() == 0);
        } finally {
            workerRelease.countDown(); released.countDown(); control.shutdownNow();
            retiring.close(); Handler.drainPosts(); Handler.deferPosts = false; awaitOwnerExit(retiring);
        }
    }
}
