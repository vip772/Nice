package com.tencent.mm.plugin.taskbar.ui;

import com.tencent.mars.xlog.Log;

/* loaded from: /tmp/wechat8078_dex/classes16.dex */
public class g0 implements Runnable {
    public final /* synthetic */ h0 d;

    public g0(h0 h0Var) {
        this.d = h0Var;
    }

    @Override // java.lang.Runnable
    public void run() {
        Log.i("MicroMsg.TaskBarAnimController", "doOpenHeader");
        h0 h0Var = this.d;
        h0Var.f.f.smoothScrollBy(h0Var.f.g.getTop(), h0Var.e);
        h0Var.f.t(4);
        h0Var.f.m(true, false, 0, 0);
    }
}
