package com.nice.mm.core;
import com.nice.mm.core.host.*;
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
    public static void main(String[] args) throws Exception {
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
        System.out.println("PASS: host domains lazy/share/last release/reopen/failure quarantine/close-install race; DEX fast path/cache/capacity/signature/ambiguity/negative cache/worker guard/close-scan race");
    }
}
