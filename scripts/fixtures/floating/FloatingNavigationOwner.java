package com.nice.mm.runtime.host.monet;

import android.app.Activity;
import android.view.View;
import com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout;

/** Explicit Monet owner-contract double; real footer, ledger and handoff are exercised by the driver.
 * Models the native/palette comparison and release/refresh ordering, not real MonetServices or ART.
 */
public final class FloatingNavigationOwner implements MonetSurfaceHandoff.Owner {
    private final Activity activity;
    private final EdgeToEdgeWrapperLayout wrapper;
    private final int nativeColor, paletteColor;
    public int releases, refreshes;
    public boolean failRelease, failAfterRelease;
    private boolean enabled = true;

    public FloatingNavigationOwner(Activity activity, EdgeToEdgeWrapperLayout wrapper, int nativeColor, int paletteColor) {
        this.activity = activity;
        this.wrapper = wrapper;
        this.nativeColor = nativeColor;
        this.paletteColor = paletteColor;
        MonetSurfaceHandoff.bind(activity.getWindow().getDecorView(), this);
        refresh(activity.getWindow().getDecorView());
    }

    @Override public void releaseBackground(View view) { }
    @Override public void releaseBars(Activity owner) { throw new AssertionError("Footer must not claim top/window bars"); }
    @Override public void releaseNavigationBackground(Activity owner) {
        releases++;
        if (failRelease) throw new IllegalStateException("Monet bar-release fixture");
        if (wrapper.getNavigationBarBackgroundColor() == paletteColor)
            wrapper.setNavigationBarBackgroundColor(nativeColor);
        if (failAfterRelease) throw new IllegalStateException("Monet partial bar-release fixture");
    }
    @Override public void refresh(View view) {
        refreshes++;
        if (enabled && !MonetSurfaceHandoff.navigationBackgroundSuspended(activity.getWindow().getDecorView()) &&
                wrapper.getNavigationBarBackgroundColor() >>> 24 == 255)
            wrapper.setNavigationBarBackgroundColor(paletteColor);
    }
    public boolean suspended() { return MonetSurfaceHandoff.navigationBackgroundSuspended(activity.getWindow().getDecorView()); }
    public void stop() {
        enabled = false;
        if (wrapper.getNavigationBarBackgroundColor() == paletteColor)
            wrapper.setNavigationBarBackgroundColor(nativeColor);
        MonetSurfaceHandoff.unbind(activity.getWindow().getDecorView(), this);
    }
}
