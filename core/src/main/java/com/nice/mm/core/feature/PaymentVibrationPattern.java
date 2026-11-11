package com.nice.mm.core.feature;

/** Shared validation for persisted settings, preview and host delivery. */
public final class PaymentVibrationPattern {
    private PaymentVibrationPattern() { }

    public static boolean valid(String text) {
        try { parse(text); return true; }
        catch (IllegalArgumentException failure) { return false; }
    }

    public static long[] parse(String text) {
        if (text == null || text.length() > 160) throw new IllegalArgumentException("Invalid vibration pattern");
        String[] parts = text.split(",", -1);
        if (parts.length < 2 || parts.length > 16) throw new IllegalArgumentException("Invalid vibration steps");
        long[] result = new long[parts.length];
        long total = 0;
        boolean vibrates = false;
        for (int index = 0; index < parts.length; index++) {
            String part = parts[index].trim();
            if (!part.matches("[0-9]{1,4}")) throw new IllegalArgumentException("Invalid vibration duration");
            result[index] = Long.parseLong(part);
            if (result[index] > 5000) throw new IllegalArgumentException("Vibration duration exceeded");
            total += result[index];
            if (index % 2 == 1 && result[index] > 0) vibrates = true;
        }
        if (!vibrates || total > 10000) throw new IllegalArgumentException("Invalid vibration length");
        return result;
    }
}