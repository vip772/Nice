package com.nice.mm.core.feature;
/** Synchronous invocation scope. Host objects must not escape into unowned work. */
public interface FeatureInvocation {
    Object receiver();
    Object argument(int index);
    int argumentCount();
    void argument(int index, Object value);
    Object proceed() throws Throwable;
    Object proceedWith(Object receiver, Object[] arguments) throws Throwable;
}
