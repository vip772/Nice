package com.nice.mm.core;
import com.nice.mm.core.host.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public final class DexExactMethodsChecks {
    public static void first(int value) { }
    public void second(String value, int number) { }
    public static int wrongReturn() { return 0; }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private interface Action { void run() throws Exception; }
    private static void reject(Action action) throws Exception {
        try { action.run(); throw new AssertionError("Accepted invalid query/result"); }
        catch (IllegalArgumentException | IllegalStateException | NoSuchMethodException | RejectedExecutionException expected) { }
    }
    private static final String BASE = "Lcom/nice/mm/core/DexExactMethodsChecks;->";
    private static final List<String> FOUND = List.of(BASE+"first(I)V", BASE+"second(Ljava/lang/String;I)V");
    private static HostIdentity identity() {
        return new HostIdentity("host", "host", 3180, 1, DexExactMethodsChecks.class.getClassLoader(),
                List.of(new HostIdentity.Source("base.apk", 1, 1), new HostIdentity.Source("split.apk", 1, 1)));
    }
    private static DexLocator locator(int capacity, AtomicInteger opened, AtomicInteger closed, List<String> found) {
        return new DexLocator(identity(), source -> {
            opened.incrementAndGet();
            return new DexLocator.Backend() {
                public List<String> methods(DexQuery query) {
                    check(query.exactAnchors() && query.anyParameters());
                    return found;
                }
                public void close() { closed.incrementAndGet(); }
            };
        }, () -> { }, capacity);
    }
    public static void main(String[] args) throws Exception {
        var query = DexQuery.exactMethods("test.exact", 1, List.of("tag", "key"), "void");
        check(query.exactAnchors() && query.anyParameters());
        check(!query.equals(new DexQuery("test.exact", 1, List.of("tag", "key"), "", "void", List.of(), 0)));
        check(MethodDescriptor.matches(DexExactMethodsChecks.class.getMethod("second", String.class, int.class), query));
        reject(() -> DexQuery.exactMethods("test.empty", 1, List.of(), "void"));
        AtomicInteger opened = new AtomicInteger(), closed = new AtomicInteger();
        var locator = locator(2, opened, closed, List.of(FOUND.get(0), FOUND.get(1), FOUND.get(0), BASE+"wrongReturn()I"));
        check(locator.locateAll(query).size() == 2 && opened.get() == 2 && closed.get() == 2);
        check(locator.locateAll(query).size() == 2 && opened.get() == 2);
        reject(() -> locator.locate(query, null)); // Still ambiguous through the unique API, including a cached list.
        reject(() -> locator.locateAll(new DexQuery("test.strict", 1, List.of("tag"), "", "void", List.of(), 0)));
        reject(() -> locator.locateAll(DexQuery.exactMethods("test.full", 1, List.of("key"), "void")));
        locator.close(); reject(() -> locator.locateAll(query));
        var tooSmall = locator(1, opened, closed, FOUND);
        reject(() -> tooSmall.locateAll(query)); int scans = opened.get();
        reject(() -> tooSmall.locateAll(query)); check(opened.get() == scans); tooSmall.close();
        var tooMany = locator(32, opened, closed, Collections.nCopies(17, FOUND.get(0)));
        reject(() -> tooMany.locateAll(query)); tooMany.close();
        var empty = locator(2, opened, closed, List.of());
        reject(() -> empty.locateAll(query)); scans = opened.get();
        reject(() -> empty.locateAll(query)); check(opened.get() == scans); empty.close();
        var workerOnly = new DexLocator(identity(), source -> { throw new AssertionError(); },
                () -> { throw new IllegalStateException(); }, 2);
        reject(() -> workerOnly.locateAll(query)); workerOnly.close();
        var entered = new CountDownLatch(1); var finish = new CountDownLatch(1);
        var raced = new DexLocator(identity(), source -> new DexLocator.Backend() {
            public List<String> methods(DexQuery ignored) throws Exception { entered.countDown(); finish.await(); return FOUND; }
            public void close() { closed.incrementAndGet(); }
        }, () -> { }, 4);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try { raced.locateAll(query); error.set(new AssertionError("Published closed scan")); }
            catch (InterruptedException | RejectedExecutionException expected) { }
            catch (Throwable failure) { error.set(failure); }
        });
        worker.start(); check(entered.await(3, TimeUnit.SECONDS));
        reject(() -> raced.locateAll(query)); raced.close(); finish.countDown(); worker.join(3000);
        check(!worker.isAlive() && error.get() == null);
        System.out.println("PASS exact multi DEX query identity/signatures/split dedup/cache/unique ambiguity/capacity/negative cache/worker/close-race; backend is a double");
    }
}
