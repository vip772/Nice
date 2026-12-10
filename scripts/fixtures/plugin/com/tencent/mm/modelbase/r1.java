package com.tencent.mm.modelbase;
public class r1 {
    public volatile int calls, lastFlag;
    public volatile boolean accepted = true;
    public volatile Runnable beforeReturn;
    public m1 last;
    public boolean h(m1 request, int flags) {
        last = request;
        lastFlag = flags;
        calls++;
        Runnable callback = beforeReturn;
        if (callback != null) callback.run();
        return accepted;
    }
}
