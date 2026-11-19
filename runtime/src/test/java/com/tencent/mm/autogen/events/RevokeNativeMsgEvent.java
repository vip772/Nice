package com.tencent.mm.autogen.events;

public class RevokeNativeMsgEvent extends com.tencent.mm.sdk.event.IEvent {
    public static int published;
    @Override protected boolean publish() { published++; return true; }
}