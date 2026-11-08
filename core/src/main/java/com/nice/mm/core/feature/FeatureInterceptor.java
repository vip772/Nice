package com.nice.mm.core.feature;
/** Explicit modification adapter; each target has one feature owner. */
@FunctionalInterface
public interface FeatureInterceptor {
    Object invoke(FeatureInvocation invocation) throws Throwable;
}
