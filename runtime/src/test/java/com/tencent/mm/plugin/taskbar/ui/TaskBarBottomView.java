package com.tencent.mm.plugin.taskbar.ui;

import android.content.Context;
import android.view.View;
import com.nice.mm.runtime.RuntimeHookChecks;

/** 3180 painter declaration and isolated host color-write body for pinned-group regressions. */
public class TaskBarBottomView extends View {
    private int d = 0xffd8d8d8;
    public int nativeWrites;

    public TaskBarBottomView(Context context) {
        super(context);
        setId(0x7f0a0478);
    }

    public void setDrawColor(int color) {
        try {
            var method = TaskBarBottomView.class.getDeclaredMethod("setDrawColor", int.class);
            RuntimeHookChecks.nativeFixture(method, this, new Object[]{color});
        } catch (Throwable failure) {
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof Error error) throw error;
            throw new RuntimeException(failure);
        }
    }

    public void nativeSetDrawColor(int color) {
        d = color;
        nativeWrites++;
    }

    public int fixtureColor() { return d; }
}
