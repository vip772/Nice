package com.nice.mm.core.license;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.regex.Pattern;

/** Verifies an offline, device-bound Nice license without network access. */
public final class OfflineLicenseVerifier {
    private static final Pattern DEVICE = Pattern.compile("[0-9a-f]{64}");
    /** Only this exact signed NICE1 expiry denotes a permanent grant (9999-12-31T23:59:59.999Z). */
    public static final long PERMANENT_EXPIRY = 253_402_300_799_999L;
    private static final long MAX_FUTURE_ISSUE_SKEW_MS = 5 * 60 * 1000L;
    private static final String PREFIX = "NICE1";
    private static final String PUBLIC_KEY_DER_BASE64 = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE89oepaQqjfDjY3OKq/bIpWyLAF07U0e0H48+bPH2cQT8netgNOg9iEZyZ3iMQXv62Tg9pB/CpcKid7zm33qvRw==";
    private OfflineLicenseVerifier() { }

    public enum Failure { NONE, MALFORMED, WRONG_DEVICE, NOT_YET_VALID, EXPIRED, BAD_SIGNATURE }
    public static String publicKeyDerBase64() { return PUBLIC_KEY_DER_BASE64; }
    public record Result(boolean authorized, long expiresAtMillis, Failure failure) { }

    public static Result verify(String code, String expectedDevice, long nowMillis, String publicKeyDerBase64) {
        if (code == null || code.length() > 1400 || expectedDevice == null || !DEVICE.matcher(expectedDevice).matches())
            return denied(Failure.MALFORMED);
        String[] fields = code.trim().split("\\.", -1);
        if (fields.length != 5 || !PREFIX.equals(fields[0]) || !DEVICE.matcher(fields[1]).matches())
            return denied(Failure.MALFORMED);
        final long issuedAt;
        final long expiresAt;
        final byte[] signatureBytes;
        try {
            issuedAt = Long.parseLong(fields[2]);
            expiresAt = Long.parseLong(fields[3]);
            signatureBytes = Base64.getUrlDecoder().decode(fields[4]);
        } catch (IllegalArgumentException malformed) {
            return denied(Failure.MALFORMED);
        }
        if (!fields[1].equals(expectedDevice)) return denied(Failure.WRONG_DEVICE);
        if (issuedAt < 0 || expiresAt <= issuedAt) return denied(Failure.MALFORMED);
        if (issuedAt > nowMillis && issuedAt - nowMillis > MAX_FUTURE_ISSUE_SKEW_MS)
            return denied(Failure.NOT_YET_VALID);
        if (expiresAt != PERMANENT_EXPIRY && expiresAt <= nowMillis) return denied(Failure.EXPIRED);
        try {
            byte[] publicKey = Base64.getDecoder().decode(publicKeyDerBase64);
            var key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(publicKey));
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(key);
            verifier.update(payload(fields[1], issuedAt, expiresAt));
            if (!verifier.verify(signatureBytes)) return denied(Failure.BAD_SIGNATURE);
            return new Result(true, expiresAt, Failure.NONE);
        } catch (Exception invalidKeyOrSignature) {
            return denied(Failure.BAD_SIGNATURE);
        }
    }

    public static Result verify(String code, String expectedDevice, long nowMillis) {
        return verify(code, expectedDevice, nowMillis, PUBLIC_KEY_DER_BASE64);
    }

    public static byte[] payload(String deviceId, long issuedAtMillis, long expiresAtMillis) {
        return ("NICE-OFFLINE-LICENSE-V1\n" + deviceId + "\n" + issuedAtMillis + "\n" + expiresAtMillis)
                .getBytes(StandardCharsets.UTF_8);
    }

    private static Result denied(Failure failure) { return new Result(false, 0, failure); }
}