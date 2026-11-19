package com.tencent.mm.sdk.event;

/** The host declares the final dispatcher on the common base, not on its event subclasses. */
public class IEvent {
    public final boolean e() { return publish(); }
    protected boolean publish() { return true; }
}
