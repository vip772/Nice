package com.nice.mm.core;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.ResourceScope;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
@SuppressWarnings("try")
public final class HostFoundationChecks {
    public static final class Service implements AutoCloseable {
        int closed;
        public void close() { closed++; }
    }
    public static final class Broken implements AutoCloseable {
        public void close() { throw new IllegalStateException(); }
    }
    public static final class Pending implements DeferredCleanup {
        final AtomicInteger closes = new AtomicInteger();
        final IllegalStateException failure = new IllegalStateException("actual capability close failure");
        volatile boolean ready, broken, complete;
        CountDownLatch closing, finishClosing;
        @Override public void close() throws Exception {
            int attempt = closes.incrementAndGet();
            if (closing != null && attempt == 1) { closing.countDown(); await(finishClosing); }
            if (broken) throw failure;
            if (ready) complete = true;
        }
        @Override public boolean cleanupComplete() { return complete; }
    }
    public static final class Structured implements Runnable {
        public int count;
        public Object owner;
        @Override public void run() { }
    }
    public static String sample(int number) { return Integer.toString(number); }
    public static String other(int number) { return Integer.toString(number); }
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    @FunctionalInterface interface Action { void run() throws Exception; }
    private static void reject(Action action) throws Exception {
        try { action.run(); } catch (Exception expected) { return; }
        throw new AssertionError("Expected rejection");
    }
    private static void await(CountDownLatch latch) throws InterruptedException {
        if (!latch.await(3, TimeUnit.SECONDS)) throw new AssertionError("Timeout");
    }
    private static int leases(HostCapabilities capabilities) throws Exception {
        var field = HostCapabilities.class.getDeclaredField("leases");
        field.setAccessible(true);
        return field.getInt(capabilities);
    }
    private static void deferredCapabilities() throws Exception {
        var key = new CapabilityKey<>("test.deferred", Pending.class);
        var other = new CapabilityKey<>("test.independent", Service.class);
        var capabilities = new HostCapabilities(2, 2);
        AtomicInteger opens = new AtomicInteger();
        capabilities.register(key, () -> { opens.incrementAndGet(); return new Pending(); });
        capabilities.register(other, Service::new);
        var first = capabilities.acquire(key); var last = capabilities.acquire(key);
        Pending value = first.get();
        check(value == last.get() && opens.get() == 1 && leases(capabilities) == 2);
        first.close(); first.close();
        check(((DeferredCleanup) (Object) first).cleanupComplete() && value.closes.get() == 0
                && leases(capabilities) == 1 && capabilities.state(key) == HostCapabilities.State.READY);
        var errors = new ArrayList<Throwable>();
        var scope = new ResourceScope(1, errors::add, true);
        check(scope.own(last)); scope.close();
        DeferredCleanup deferred = (DeferredCleanup) (Object) last;
        check(errors.isEmpty() && scope.size() == 1 && !deferred.cleanupComplete()
                && capabilities.state(key) == HostCapabilities.State.CLOSING && leases(capabilities) == 1);
        reject(last::get); reject(() -> capabilities.acquire(key));
        var independent = capabilities.acquire(other);
        reject(() -> capabilities.acquire(other)); // The pending final lease still occupies its slot.
        independent.close(); scope.close();
        check(errors.isEmpty() && scope.size() == 1 && leases(capabilities) == 1 && value.closes.get() == 2);
        value.ready = true; scope.close(); scope.close();
        check(errors.isEmpty() && scope.size() == 0 && deferred.cleanupComplete() && value.closes.get() == 3
                && leases(capabilities) == 0 && capabilities.state(key) == HostCapabilities.State.IDLE);
        var reopened = capabilities.acquire(key);
        Pending failing = reopened.get();
        check(failing != value && opens.get() == 2);
        failing.broken = true; failing.ready = true;
        var failedScope = new ResourceScope(1, errors::add, true);
        check(failedScope.own(reopened)); failedScope.close();
        check(errors.equals(List.of(failing.failure)) && failedScope.size() == 1
                && !((DeferredCleanup) (Object) reopened).cleanupComplete()
                && capabilities.state(key) == HostCapabilities.State.FAILED && leases(capabilities) == 1);
        reject(() -> capabilities.acquire(key));
        capabilities.acquire(other).close(); // Actual failure remains confined to its own domain.
        failing.broken = false; failedScope.close(); failedScope.close();
        check(errors.equals(List.of(failing.failure)) && failedScope.size() == 0 && failing.cleanupComplete()
                && failing.closes.get() == 2 && capabilities.state(key) == HostCapabilities.State.IDLE
                && leases(capabilities) == 0);
        capabilities.close();
    }
    private static void deferredOrphans() throws Exception {
        var key = new CapabilityKey<>("test.deferred_orphan", Pending.class);
        for (boolean broken : List.of(false, true)) {
            var capabilities = new HostCapabilities(1, 1);
            var entered = new CountDownLatch(1); var proceed = new CountDownLatch(1);
            Pending late = new Pending(); late.broken = broken;
            late.closing = new CountDownLatch(1); late.finishClosing = new CountDownLatch(1);
            capabilities.register(key, () -> { entered.countDown(); await(proceed); return late; });
            var error = new AtomicReference<Throwable>();
            Thread installer = new Thread(() -> {
                try { capabilities.acquire(key); error.set(new AssertionError("Orphan lease escaped shutdown")); }
                catch (java.util.concurrent.RejectedExecutionException expected) { /* Runtime closed during factory open. */ }
                catch (Throwable failure) { error.set(failure); }
            });
            installer.start(); await(entered); capabilities.close(); proceed.countDown();
            try {
                await(late.closing);
                capabilities.close();
                check(late.closes.get() == 1 && leases(capabilities) == 1);
            } finally { late.finishClosing.countDown(); installer.join(3000); }
            check(!installer.isAlive() && (broken ? error.get() == late.failure : error.get() == null)
                    && !late.cleanupComplete() && leases(capabilities) == 1);
            if (broken) {
                try { capabilities.close(); throw new AssertionError("Real orphan close failure suppressed"); }
                catch (IllegalStateException failure) { check(failure == late.failure); }
                late.broken = false;
            } else capabilities.close();
            check(late.closes.get() == 2 && !late.cleanupComplete() && leases(capabilities) == 1);
            late.ready = true; capabilities.close(); capabilities.close();
            check(late.cleanupComplete() && late.closes.get() == 3 && leases(capabilities) == 0);
        }
    }
    public static void main(String[] args) throws Exception {
        deferredCapabilities();
        deferredOrphans();
        var key = new CapabilityKey<>("test.service.v1", Service.class);
        var capabilities = new HostCapabilities(2, 2);
        AtomicInteger opens = new AtomicInteger();
        capabilities.register(key, () -> { opens.incrementAndGet(); return new Service(); });
        check(opens.get() == 0);
        var first = capabilities.acquire(key); var second = capabilities.acquire(key);
        Service service = first.get(); check(service == second.get() && opens.get() == 1);
        reject(() -> capabilities.acquire(key));
        first.close(); first.close(); check(service.closed == 0);
        reject(first::get); second.close(); check(service.closed == 1);
        var reopened = capabilities.acquire(key); check(opens.get() == 2);
        capabilities.close(); reject(reopened::get); reopened.close();
        reject(() -> capabilities.acquire(key));
        var failed = new HostCapabilities(2, 2);
        var brokenKey = new CapabilityKey<>("test.broken", Broken.class);
        failed.register(brokenKey, Broken::new); failed.register(key, Service::new);
        var broken = failed.acquire(brokenKey); reject(broken::close);
        check(failed.state(brokenKey) == HostCapabilities.State.FAILED);
        reject(() -> failed.acquire(brokenKey));
        failed.acquire(key).close(); // Failure is confined to one domain.
        failed.close();
        var racing = new HostCapabilities(1, 2);
        var entered = new CountDownLatch(1); var proceed = new CountDownLatch(1);
        Service late = new Service(); AtomicReference<Throwable> error = new AtomicReference<>();
        racing.register(key, () -> { entered.countDown(); await(proceed); return late; });
        Thread installer = new Thread(() -> {
            try { racing.acquire(key); error.set(new AssertionError("Late install escaped")); }
            catch (java.util.concurrent.RejectedExecutionException expected) { /* Closed during install. */ }
            catch (Throwable failure) { error.set(failure); }
        });
        installer.start(); await(entered); reject(() -> racing.acquire(key));
        racing.close(); proceed.countDown(); installer.join(3000);
        check(!installer.isAlive() && error.get() == null && late.closed == 1);
        ClassLoader loader = HostFoundationChecks.class.getClassLoader();
        String base = "Lcom/nice/mm/core/HostFoundationChecks;->";
        String descriptor = base + "sample(I)Ljava/lang/String;";
        check(MethodDescriptor.resolve(descriptor, loader).getName().equals("sample"));
        reject(() -> MethodDescriptor.resolve(base + "sample(I)J", loader));
        reject(() -> MethodDescriptor.resolve(descriptor + "garbage", loader));
        DexQuery query = new DexQuery("test.method", 1, List.of("anchor"),
                HostFoundationChecks.class.getName(), "java.lang.String", List.of("int"), 8);
        DexQuery structured = new DexQuery("test.structured", 1, List.of(), "", "void",
                List.of("android.animation.ValueAnimator"), 0,
                List.of("Landroid/view/View;->invalidate()V"),
                List.of("android.animation.ValueAnimator$AnimatorUpdateListener"),
                List.of("com.tencent.mm.ui.tipsbar.ChatTipsBarGroup", "int"), 2, 1);
        check(structured.anchors().isEmpty() && structured.invokes().size() == 1
                && structured.interfaces().size() == 1 && structured.fieldTypes().size() == 2);
        reject(() -> new DexQuery("test.empty", 1, List.of(), "", "void", List.of(), 0));
        var structural = new DexQuery("test.structure_guard", 1, List.of(), "", "void", List.of(), 0,
                List.of(), List.of("java.lang.Runnable"), List.of("int", "java.lang.Object"), 2, 1);
        check(MethodDescriptor.matches(Structured.class.getDeclaredMethod("run"), structural));
        check(!MethodDescriptor.matches(Structured.class.getDeclaredMethod("run"),
                new DexQuery("test.structure_guard", 2, List.of(), "", "void", List.of(), 0,
                        List.of(), List.of("java.lang.Runnable"), List.of("int", "int"), 2, 1)));
        check(!MethodDescriptor.matches(Structured.class.getDeclaredMethod("run"),
                new DexQuery("test.structure_guard", 3, List.of(), "", "void", List.of(), 0,
                        List.of(), List.of("java.lang.AutoCloseable"), List.of("int"), 2, 1)));
        check(!structural.equals(new DexQuery("test.structure_guard", 1, List.of(), "", "void", List.of(), 0,
                List.of(), List.of("java.lang.Runnable"), List.of("int", "java.lang.Object"), 3, 1)));
        HostIdentity identity = new HostIdentity("host", "host", 1, 1, loader,
                List.of(new HostIdentity.Source("fixture.apk", 1, 1)));
        AtomicInteger bridges = new AtomicInteger(); AtomicInteger closed = new AtomicInteger();
        DexLocator.Factory factory = source -> {
            bridges.incrementAndGet();
            return new DexLocator.Backend() {
                public List<String> methods(DexQuery request) { return List.of(descriptor); }
                public void close() { closed.incrementAndGet(); }
            };
        };
        var locator = new DexLocator(identity, factory, () -> { }, 1);
        check(locator.locate(query, descriptor).getName().equals("sample") && bridges.get() == 0);
        locator.locate(query, null); locator.locate(query, null);
        check(bridges.get() == 1 && closed.get() == 1);
        reject(() -> locator.locate(new DexQuery("test.second", 1, List.of("a"), "", "void", List.of(), 0), null));
        locator.close(); reject(() -> locator.locate(query, descriptor));
        var ambiguous = new DexLocator(identity, source -> new DexLocator.Backend() {
            public List<String> methods(DexQuery request) { bridges.incrementAndGet(); return List.of(descriptor, base + "other(I)Ljava/lang/String;"); }
            public void close() { closed.incrementAndGet(); }
        }, () -> { }, 2);
        reject(() -> ambiguous.locate(query, null)); int scans = bridges.get();
        reject(() -> ambiguous.locate(query, null)); check(bridges.get() == scans); ambiguous.close();
        var main = new DexLocator(identity, factory, () -> { throw new IllegalStateException(); }, 1);
        reject(() -> main.locate(query, descriptor)); main.close();
        CountDownLatch scanning = new CountDownLatch(1); CountDownLatch finish = new CountDownLatch(1);
        var closing = new DexLocator(identity, source -> new DexLocator.Backend() {
            public List<String> methods(DexQuery request) throws Exception { scanning.countDown(); await(finish); return List.of(descriptor); }
            public void close() { closed.incrementAndGet(); }
        }, () -> { }, 2);
        error.set(null);
        Thread worker = new Thread(() -> {
            try { closing.locate(query, null); error.set(new AssertionError("Closed scan published")); }
            catch (java.util.concurrent.RejectedExecutionException expected) { /* Expected. */ }
            catch (Throwable failure) { error.set(failure); }
        });
        worker.start(); await(scanning); reject(() -> closing.locate(query, null));
        closing.close(); finish.countDown(); worker.join(3000);
        check(!worker.isAlive() && error.get() == null);
        AtomicInteger signals = new AtomicInteger(); AtomicInteger reports = new AtomicInteger();
        var events = new HostEvents<String>(2, failure -> reports.incrementAndGet());
        var subscription = events.subscribe(value -> { signals.incrementAndGet(); throw new IllegalStateException(); });
        var healthy = events.subscribe(value -> signals.incrementAndGet());
        reject(() -> events.subscribe(value -> { }));
        events.publish("snapshot"); check(signals.get() == 2 && reports.get() == 1);
        subscription.close(); subscription.close();
        events.publish("snapshot"); check(signals.get() == 3);
        events.close(); events.publish("snapshot"); check(signals.get() == 3);
        healthy.close(); reject(() -> events.subscribe(value -> { }));
        System.out.println("PASS: host domains lazy/share/deferred final release/error reporting/retry/orphan close-install race and release exclusion; DEX fast path/cache/capacity/signature/ambiguity/negative cache/worker guard/close-scan race");
    }
}
