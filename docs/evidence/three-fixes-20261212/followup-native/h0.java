package com.tencent.mm.plugin.taskbar.ui;

import android.content.SharedPreferences;
import android.view.View;
import com.tencent.mars.xlog.Log;
import com.tencent.mm.sdk.platformtools.a3;
import e36.t0;
import q36.b;
import wo4.c;

/* loaded from: /tmp/wechat8078_dex/classes16.dex */
public class h0 implements Runnable {
    public final /* synthetic */ boolean d;
    public final /* synthetic */ int e;
    public final /* synthetic */ b0 f;

    public h0(b0 b0Var, boolean z, int i) {
        this.f = b0Var;
        this.d = z;
        this.e = i;
    }

    @Override // java.lang.Runnable
    public void run() {
        Log.i("MicroMsg.TaskBarAnimController", "openHeader isVisibleHeader: %b, headerOpen: %b", new Object[]{Boolean.valueOf(this.f.k()), Boolean.valueOf(this.f.P)});
        if (this.d || this.f.k()) {
            boolean z = false;
            if (this.d) {
                this.f.p0 = false;
                Log.i("MicroMsg.TaskBarAnimController", "openHeader checkCloseHeaderWhenScrollingByAnim set false");
            }
            b0 b0Var = this.f;
            if (b0Var.R1) {
                b0Var.getClass();
            }
            b0 b0Var2 = this.f;
            b0Var2.x0 = true;
            b0Var2.I = false;
            b0Var2.f.a().removeCallbacks(this.f.l1);
            View a2 = this.f.f.a();
            b0 b0Var3 = this.f;
            g0 g0Var = new g0(this);
            b0Var3.l1 = g0Var;
            a2.post(g0Var);
            b0 b0Var4 = this.f;
            if (!b0Var4.N) {
                Log.i("MicroMsg.TaskBarAnimController", "checkAndStartPerformanceMonitor not enableNativeBackground not need to monitor");
                return;
            }
            SharedPreferences e = a3.e();
            if (e != null) {
                long j = e.getLong("monitory_last_check_time", -1L);
                if (c.d == 0) {
                    c.d = e.getInt("current_app_fps", 0);
                }
                if (j == -1 || c.d <= 45 || System.currentTimeMillis() - j > 3600000) {
                    e.edit().putLong("monitory_last_check_time", System.currentTimeMillis()).apply();
                    z = true;
                }
                Log.i("MicroMsg.DynamicBackgroundConfig", "needMonitorFps needCheck: %b", new Object[]{Boolean.valueOf(z)});
            }
            if (!z) {
                Log.i("MicroMsg.TaskBarAnimController", "checkAndStartPerformanceMonitor no need to check");
                return;
            }
            Log.i("MicroMsg.TaskBarAnimController", "checkAndStartPerformanceMonitor hasStartMonitor: %b, hasDelayStopMonitor: %b", new Object[]{Boolean.valueOf(b0Var4.E), Boolean.valueOf(b0Var4.F)});
            if (b0Var4.E || b0Var4.F) {
                return;
            }
            b0Var4.E = true;
            b bVar = b0Var4.C;
            if (bVar != null) {
                bVar.c();
            }
            b0Var4.C = new c0(b0Var4);
            Log.i("MicroMsg.TaskBarAnimController", "execute startMonitorRunnable");
            t0.d.h(b0Var4.C, "AppBrandDesktopPerformanceMonitor");
        }
    }
}
