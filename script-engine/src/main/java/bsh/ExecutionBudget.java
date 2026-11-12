package bsh;

import java.util.function.BooleanSupplier;

/** Cooperative interpreter limit. It cannot preempt a blocking Java or JNI method. */
public final class ExecutionBudget implements AutoCloseable {
    private static final ThreadLocal<ExecutionBudget> CURRENT = new ThreadLocal<>();
    private final ExecutionBudget previous;
    private long deadline;
    private final BooleanSupplier active;
    private int steps;
    private ExecutionBudget(long millis, BooleanSupplier active) {
        previous = CURRENT.get();
        deadline = System.nanoTime() + millis * 1_000_000L;
        this.active = active;
        CURRENT.set(this);
    }
    public static ExecutionBudget enter(long millis, BooleanSupplier active) {
        return new ExecutionBudget(millis, active);
    }
    /** Excludes a reviewed blocking adapter from wall time, never from steps or cancellation. */
    public static AutoCloseable blocking() {
        ExecutionBudget budget = CURRENT.get();
        long start = System.nanoTime();
        return () -> { if (budget != null) budget.deadline += System.nanoTime() - start; };
    }
    public static void check() {
        ExecutionBudget budget = CURRENT.get();
        if (budget == null) return;
        if (++budget.steps > 200000 || (budget.steps & 31) == 0) {
            if (budget.steps > 200000 || System.nanoTime() > budget.deadline
                    || Thread.currentThread().isInterrupted() || !budget.active.getAsBoolean())
                throw new LimitExceeded();
        }
    }
    public static void checkDepth(int depth) { if (CURRENT.get() != null && depth > 64) throw new LimitExceeded(); }
    @Override public void close() {
        if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
    }
    public static final class LimitExceeded extends Error {
        private static final long serialVersionUID = 1L;
        LimitExceeded() { super("Plugin cooperative execution limit", null, false, false); }
    }
}
