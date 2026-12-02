package android.os;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/** Controllable Android scheduling boundary. Delayed callbacks are never drained early. */
public final class ManualMainQueue {
    private record Entry(Handler owner, Runnable action, long due, long sequence) { }
    private static final PriorityQueue<Entry> queue = new PriorityQueue<>(Comparator.comparingLong(Entry::due).thenComparingLong(Entry::sequence));
    private static long now = 1_000_000L;
    private static long sequence;
    private static int rejectedPosts;
    private ManualMainQueue() { }
    static synchronized boolean enqueue(Handler owner, Runnable action, long delay) {
        if (rejectedPosts > 0) { rejectedPosts--; return false; }
        queue.add(new Entry(owner, action, Math.addExact(now, Math.max(0L, delay)), sequence++));
        return true;
    }
    static synchronized void remove(Handler owner, Runnable action) {
        queue.removeIf(entry -> entry.owner == owner && entry.action == action);
    }
    public static synchronized long now() { return now; }
    public static synchronized int pendingCount() { return queue.size(); }
    public static synchronized long nextDue() { return queue.isEmpty() ? Long.MAX_VALUE : queue.element().due; }
    public static synchronized List<Runnable> capture() {
        List<Entry> ordered = new ArrayList<>(queue);
        ordered.sort(Comparator.comparingLong(Entry::due).thenComparingLong(Entry::sequence));
        return ordered.stream().map(Entry::action).toList();
    }
    public static synchronized void rejectNextPosts(int count) {
        if (count < 0) throw new IllegalArgumentException("negative rejection count");
        rejectedPosts = count;
    }
    public static int runReady() {
        requireMain();
        int delivered = 0;
        for (;;) {
            Entry entry;
            synchronized (ManualMainQueue.class) {
                if (queue.isEmpty() || queue.element().due > now) return delivered;
                if (delivered == 2048) throw new AssertionError("Unbounded immediate main callbacks");
                entry = queue.remove();
            }
            entry.action.run();
            delivered++;
        }
    }
    public static int advanceBy(long millis) {
        requireMain();
        if (millis < 0) throw new IllegalArgumentException("negative time advance");
        synchronized (ManualMainQueue.class) { now = Math.addExact(now, millis); }
        return runReady();
    }
    public static synchronized void reset() {
        requireMain();
        if (!queue.isEmpty()) throw new AssertionError("Previous scenario still owns main callbacks");
        now = 1_000_000L; sequence = 0; rejectedPosts = 0;
    }
    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new AssertionError("Main callbacks delivered on a worker");
    }
}
