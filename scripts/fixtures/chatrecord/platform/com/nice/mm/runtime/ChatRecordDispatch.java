package com.nice.mm.runtime;
/** Reject unexpected unrelated balance-widget dispatch in the chat-only regression. */
public final class ChatRecordDispatch {
    public static void dispatch(java.lang.reflect.Method m, Object receiver, Object... args) {
        throw new AssertionError("Unrelated balance widget dispatched: " + m);
    }
}