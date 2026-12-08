package com.nice.mm.runtime.host.home;

import android.graphics.Color;
import android.graphics.Paint;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;

/** A local glyph halo when a module label has no known opaque backing. Never samples user images. */
public final class HomeForeground {
    private HomeForeground() { }

    public static int halo(int foreground) {
        return MonetPalette.contrast(Color.BLACK, foreground | 0xff000000) >= 4.5
                ? Color.BLACK : Color.WHITE;
    }

    public static void label(TextView label, boolean exposed) {
        label.setShadowLayer(exposed ? 2 * label.getResources().getDisplayMetrics().density : 0,
                0, 0, exposed ? halo(label.getCurrentTextColor()) : Color.TRANSPARENT);
    }

    /** The caller clears the shared paint after drawing only its foreground. */
    public static void paint(Paint paint, boolean exposed, float radius) {
        if (exposed) paint.setShadowLayer(radius, 0, 0, halo(paint.getColor()));
        else paint.clearShadowLayer();
    }
}
