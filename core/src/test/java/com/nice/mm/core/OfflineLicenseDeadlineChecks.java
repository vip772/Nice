package com.nice.mm.core;

import com.nice.mm.core.license.OfflineLicenseDeadline;
import com.nice.mm.core.license.OfflineLicenseReceipt;
import com.nice.mm.core.license.OfflineLicenseVerifier;
import java.util.Arrays;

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
        long marker = java.time.Instant.parse("9999-12-31T23:59:59.999Z").toEpochMilli();
        check(marker == OfflineLicenseVerifier.PERMANENT_EXPIRY, "signed permanent expiry");
        long permanent = OfflineLicenseDeadline.elapsedDeadline(true, marker, verified, start);
        check(permanent == OfflineLicenseDeadline.PERMANENT_DEADLINE, "permanent is not a finite deadline");
        check(OfflineLicenseDeadline.active(true, permanent, Long.MAX_VALUE), "permanent survives elapsed time");
        check(!OfflineLicenseDeadline.active(false, permanent, start), "denial overrides permanent");
        check(OfflineLicenseDeadline.remaining(true, permanent, start) == 0, "no permanent timer");
        check(OfflineLicenseDeadline.elapsedDeadline(false, marker, verified, start) == 0, "marker cannot authorize");
        check(OfflineLicenseDeadline.elapsedDeadline(true, marker, -1, start) == 0, "invalid verification time denied");
        check(OfflineLicenseDeadline.elapsedDeadline(true, marker, verified, -1) == 0, "invalid request time denied");
        check(!OfflineLicenseDeadline.active(true, Long.MAX_VALUE, Long.MAX_VALUE), "saturation remains finite");
        for (long finite : new long[] {marker - 1, marker + 1}) {
            long at = OfflineLicenseDeadline.elapsedDeadline(true, finite, verified, start);
            check(at == start + (finite - verified) && !OfflineLicenseDeadline.active(true, at, at),
                    "adjacent expiry still finite");
        }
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
        checkActivationReceipt(verified);
    }

    private static void checkActivationReceipt(long activated) {
        int before = assertions;
        String current = "fixture-one";
        String renewal = "fixture-two";
        byte[] receipt = OfflineLicenseReceipt.encode(current, activated);
        long later = activated + 60_000L;
        check(receipt.length == OfflineLicenseReceipt.SIZE, "fixed-length receipt");
        check(OfflineLicenseReceipt.activatedAt(receipt, current, activated) == activated, "first activation");
        check(OfflineLicenseReceipt.activatedAt(receipt, current, later) == activated, "refresh preserves time");
        check(OfflineLicenseReceipt.activatedAt(receipt, renewal, later) == 0L, "no stale time on renewal");
        check(OfflineLicenseReceipt.activatedAt(OfflineLicenseReceipt.encode(renewal, later), renewal, later)
                == later, "renewal records its own time");
        check(OfflineLicenseReceipt.activatedAt(receipt, current, activated - 1) == 0L, "future timestamp");
        check(OfflineLicenseReceipt.activatedAt(OfflineLicenseReceipt.encode(current, -1L), current, later)
                == 0L, "invalid timestamp");
        for (int length : new int[] {0, receipt.length - 1, receipt.length + 1}) {
            check(OfflineLicenseReceipt.activatedAt(Arrays.copyOf(receipt, length), current, later) == 0L,
                    "missing or malformed receipt");
        }
        receipt[Long.BYTES - 1] ^= 1;
        check(OfflineLicenseReceipt.activatedAt(receipt, current, later) == 0L, "corrupt activation time");
        System.out.println("PASS offline-license activation receipt: " + (assertions - before) + " assertions");
    }
}
