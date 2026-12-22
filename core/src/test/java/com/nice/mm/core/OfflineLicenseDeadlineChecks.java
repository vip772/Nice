package com.nice.mm.core;

import com.nice.mm.core.license.OfflineLicenseDeadline;

public final class OfflineLicenseDeadlineChecks {
    private static int assertions;
    private static void check(boolean condition, String name) { assertions++; if (!condition) throw new AssertionError(name); }
    public static void main(String[] args) {
        long start = 4_000_000L, verified = 2_000_000_000_000L, expires = verified + 86_400_000L;
        long deadline = OfflineLicenseDeadline.elapsedDeadline(true, expires, verified, start);
        check(deadline == start + 86_400_000L, "wall-to-monotonic deadline");
        check(OfflineLicenseDeadline.active(true, deadline, deadline - 1), "active before expiry");
        check(!OfflineLicenseDeadline.active(true, deadline, deadline), "deny at exact expiry");
        check(!OfflineLicenseDeadline.active(true, deadline, deadline + 50_000), "deny after expiry");
        check(OfflineLicenseDeadline.remaining(true, deadline, start) == 86_400_000L, "remaining duration");
        check(OfflineLicenseDeadline.remaining(true, deadline, deadline) == 0, "no negative remaining");
        check(OfflineLicenseDeadline.elapsedDeadline(false, expires, verified, start) == 0, "unauthorized has no deadline");
        check(OfflineLicenseDeadline.elapsedDeadline(true, verified, verified, start) == 0, "non-positive duration denied");
        check(OfflineLicenseDeadline.elapsedDeadline(true, expires, verified, -1) == 0, "invalid monotonic clock denied");
        check(OfflineLicenseDeadline.elapsedDeadline(true, Long.MAX_VALUE, verified, Long.MAX_VALUE - 2) == Long.MAX_VALUE, "overflow saturates");
        check(OfflineLicenseDeadline.elapsedDeadline(true, 1, 2, 0) == 0, "invalid signed time denied");
        long moved = OfflineLicenseDeadline.effectiveTime(verified - 200, verified, verified, start, start + 50);
        check(moved == verified + 50, "rollback cannot stop elapsed consumption");
        check(OfflineLicenseDeadline.effectiveTime(verified, moved, moved, start + 50, deadline) == expires,
                "a frozen clock reaches the original expiry across repeated refreshes");
        check(OfflineLicenseDeadline.effectiveTime(verified - 1, verified, 0, 0, start) == verified,
                "cold process uses the persisted floor without charging previous uptime");
        check(OfflineLicenseDeadline.effectiveTime(expires, verified, verified, start, start + 1) == expires,
                "newer wall clock takes precedence");
        check(OfflineLicenseDeadline.effectiveTime(1, 1, Long.MAX_VALUE - 1, start, start + 4) == Long.MAX_VALUE,
                "clock progression saturates");
        System.out.println("PASS monotonic offline-license deadline: " + assertions + " assertions");
    }
}
