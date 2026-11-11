package com.nice.mm.core.feature;
/** Synchronous invocation scope. Host objects must not escape into unowned work. */
public interface FeatureInvocation {
    /** Only valid in successful after-call observers. */
    default Object result() { throw new IllegalStateException("Invocation result unavailable"); }
    Object receiver();
    Object argument(int index);
    int argumentCount();
    void argument(int index, Object value);
    Object proceed() throws Throwable;
    Object proceedWith(Object receiver, Object[] arguments) throws Throwable;
}
