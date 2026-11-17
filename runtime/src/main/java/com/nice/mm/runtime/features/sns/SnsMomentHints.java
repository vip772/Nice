package com.nice.mm.runtime.features.sns;

import android.content.ContentValues;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.SnsWire;

/** Adds the reference caption hint in the same write that preserves a cached post. */
final class SnsMomentHints {
    record Retained(ContentValues values, boolean hinted) { }

    private SnsMomentHints() { }

    /** Null means pass through; no storage reads or mutation of caller-owned values/bytes. */
    static Retained retain(FeatureContext context, ContentValues original, String mark, Integer knownType) {
        if (!context.isActive() || original == null || !Integer.valueOf(0).equals(integer(original, "sourceType"))) return null;
        Integer type = integer(original, "type");
        if (type == null) type = knownType;
        if (type != null && !SnsAntiRecallFeature.supported(type)) return null;
        ContentValues copy = new ContentValues(original);
        copy.remove("sourceType");
        copy.remove("field_sourceType");
        boolean hinted = false;
        // convertTo has a verified receiver type. Untyped partial backend writes preserve
        // visibility only: discovering their old type must not add I/O to a hot callback.
        if (type != null) {
            hinted = text(copy, "contentDesc", mark);
            hinted |= text(copy, "field_contentDesc", mark);
            hinted |= content(copy, "content", mark);
            hinted |= content(copy, "field_content", mark);
        }
        return context.isActive() ? new Retained(copy, hinted) : null;
    }

    /** Only converted, source-less caption writes need the read-only publication path. */
    static boolean hinted(FeatureContext context, ContentValues values, String mark) {
        if (!context.isActive() || values == null || value(values, "sourceType") != null) return false;
        Integer type = integer(values, "type");
        if (type != null && !SnsAntiRecallFeature.supported(type)) return false;
        Object content = value(values, "content");
        if (!(content instanceof byte[] bytes)) return false;
        SnsWire wire = SnsWire.parse(bytes);
        String caption = wire == null ? null : wire.text(5);
        return context.isActive() && caption != null && caption.startsWith(mark);
    }

    static long postId(ContentValues values, String where, String[] arguments) {
        Object raw = value(values, "snsId");
        if (raw == null && "snsId=?".equals(where) && arguments != null && arguments.length == 1)
            raw = arguments[0];
        if (raw instanceof Number number) return number.longValue();
        if (raw instanceof String text) try { return Long.parseLong(text); }
        catch (NumberFormatException malformed) { return 0; }
        return 0;
    }

    private static boolean text(ContentValues values, String key, String mark) {
        Object value = values.get(key);
        if (!(value instanceof String before) || before.length() > SnsWire.MAX_BYTES) return false;
        String after = SnsSnapshotCodec.prefix(before, mark);
        if (!after.equals(before)) values.put(key, after);
        return true;
    }

    private static boolean content(ContentValues values, String key, String mark) {
        Object value = values.get(key);
        if (!(value instanceof byte[] before)) return false;
        SnsWire wire = SnsWire.parse(before);
        if (wire == null) return false;
        String text = wire.text(5);
        if (text == null) {
            // Media posts can omit the caption. Invalid UTF-8 or ambiguous fields stay intact.
            if (wire.contains(5)) return false;
            text = "";
        }
        String next = SnsSnapshotCodec.prefix(text, mark);
        if (next.equals(text)) return true;
        byte[] after = wire.withText(5, next);
        if (after == null) return false;
        values.put(key, after);
        return true;
    }

    private static Object value(ContentValues values, String key) {
        Object value = values.get(key);
        return value == null ? values.get("field_" + key) : value;
    }

    private static Integer integer(ContentValues values, String key) {
        Object value = value(values, key);
        if (value instanceof Number number) return number.intValue();
        if (value instanceof String text) try { return Integer.valueOf(text); }
        catch (NumberFormatException malformed) { return null; }
        return null;
    }
}
