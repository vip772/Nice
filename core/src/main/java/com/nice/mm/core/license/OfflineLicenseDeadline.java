package com.nice.mm.core.license;

/** Converts signed wall-clock expiry into a process-local monotonic deadline. */
public final class OfflineLicenseDeadline {
    /** Process-local only. Zero is denied; positive values, including saturation, are finite. */
    public static final long PERMANENT_DEADLINE = Long.MIN_VALUE;

    private OfflineLicenseDeadline() { }
    public static long elapsedDeadline(boolean authorized, long expiresAtMillis, long verifiedAtMillis, long elapsedNowMillis) {
        if (!authorized || verifiedAtMillis < 0 || elapsedNowMillis < 0) return 0L;
        if (expiresAtMillis == OfflineLicenseVerifier.PERMANENT_EXPIRY) return PERMANENT_DEADLINE;
        if (expiresAtMillis <= verifiedAtMillis) return 0L;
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
        return authorized && elapsedNowMillis >= 0
                && (deadlineElapsedMillis == PERMANENT_DEADLINE || elapsedNowMillis < deadlineElapsedMillis);
    }
    /** Delay for finite timers only. Permanent and inactive grants have no timer. */
    public static long remaining(boolean authorized, long deadlineElapsedMillis, long elapsedNowMillis) {
        return deadlineElapsedMillis > 0 && active(authorized, deadlineElapsedMillis, elapsedNowMillis)
                ? deadlineElapsedMillis - elapsedNowMillis : 0L;
    }
}
