package com.nice.mm.core.feature;
import java.util.concurrent.Callable;
/** A synchronous, thread-confined override; scopes must never escape the call. */
@SuppressWarnings("try")
public interface ScopedHook extends AutoCloseable {
    <T> T call(FeatureInterceptor interceptor, Callable<T> work) throws Exception;
}
