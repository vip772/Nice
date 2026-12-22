package com.nice.mm.core.license;

/** Converts signed wall-clock expiry into a process-local monotonic deadline. */
public final class OfflineLicenseDeadline {
    private OfflineLicenseDeadline() { }
    public static long elapsedDeadline(boolean authorized, long expiresAtMillis, long verifiedAtMillis, long elapsedNowMillis) {
        if (!authorized || expiresAtMillis <= verifiedAtMillis || verifiedAtMillis < 0 || elapsedNowMillis < 0) return 0L;
        long remaining = expiresAtMillis - verifiedAtMillis;
        return remaining > Long.MAX_VALUE - elapsedNowMillis ? Long.MAX_VALUE : elapsedNowMillis + remaining;
    }
    /** During a provider process lifetime even a stalled wall clock must consume license time. */
    public static long effectiveTime(long wall, long persisted, long lastEffective, long lastElapsed, long elapsed) {
        long floor = Math.max(wall, persisted);
        if (lastEffective <= 0 || elapsed <= lastElapsed) return Math.max(floor, lastEffective);
        long delta = elapsed - lastElapsed;
        long advanced = delta > Long.MAX_VALUE - lastEffective ? Long.MAX_VALUE : lastEffective + delta;
        return Math.max(floor, advanced);
    }
    public static boolean active(boolean authorized, long deadlineElapsedMillis, long elapsedNowMillis) {
        return authorized && deadlineElapsedMillis > 0 && elapsedNowMillis < deadlineElapsedMillis;
    }
    public static long remaining(boolean authorized, long deadlineElapsedMillis, long elapsedNowMillis) {
        return active(authorized, deadlineElapsedMillis, elapsedNowMillis) ? deadlineElapsedMillis - elapsedNowMillis : 0L;
    }
}
