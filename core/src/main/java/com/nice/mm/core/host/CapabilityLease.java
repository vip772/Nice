package com.nice.mm.core.host;
/** Feature-owned lease, not ownership of the shared service. */
@SuppressWarnings("try")
public interface CapabilityLease<T> extends AutoCloseable {
    T get();
    @Override void close() throws Exception;
}
