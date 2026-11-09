package com.nice.mm.core.host;
import java.util.Objects;
/** Typed domain identifier; never include account data. */
public record CapabilityKey<T extends AutoCloseable>(String id, Class<T> type) {
    public CapabilityKey {
        Objects.requireNonNull(id); Objects.requireNonNull(type);
        if (!id.matches("[a-z][a-z0-9_.]{0,95}")) throw new IllegalArgumentException("Capability id");
    }
}
