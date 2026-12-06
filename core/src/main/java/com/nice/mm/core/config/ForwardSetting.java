package com.nice.mm.core.config;

import java.util.Objects;

/** A decoded format-3 field unknown to this schema. Never exposed as an executable scalar. */
record ForwardSetting(Object value, BackupPolicy policy) {
    ForwardSetting {
        Objects.requireNonNull(policy);
        if (!(value instanceof Boolean || value instanceof Integer || value instanceof String))
            throw new IllegalArgumentException("Invalid forward setting type");
        if (value instanceof String text && text.length() > ConfigCodec.MAX_BYTES)
            throw new IllegalArgumentException("Forward setting capacity");
    }
    @Override public String toString() { return "ForwardSetting[redacted]"; }
}
