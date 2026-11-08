package com.nice.mm.core.config;

import java.util.Objects;
import java.util.function.Predicate;

/** Typed definition only; persistence and transport are separate responsibilities. */
public record SettingKey<T>(String id, String featureId, Class<T> type, T defaultValue,
                            int sinceVersion, BackupPolicy backupPolicy, Predicate<T> validator) {
    public SettingKey {
        Objects.requireNonNull(id);
        Objects.requireNonNull(featureId);
        Objects.requireNonNull(type);
        Objects.requireNonNull(backupPolicy);
        Objects.requireNonNull(validator);
        if (id.trim().isEmpty() || featureId.trim().isEmpty() || sinceVersion < 1)
            throw new IllegalArgumentException("Invalid setting metadata");
        if (!type.isInstance(defaultValue) || !validator.test(defaultValue))
            throw new IllegalArgumentException("Invalid default value: " + id);
    }
    public boolean accepts(Object value) {
        return type.isInstance(value) && validator.test(type.cast(value));
    }
}
