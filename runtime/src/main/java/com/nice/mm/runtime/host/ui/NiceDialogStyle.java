package com.nice.mm.runtime.host.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.Window;
import android.widget.Button;

import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.runtime.host.monet.MonetUiTheme;

/** Visuals for Nice-owned views only. No host-window scanning, listeners or retained contexts. */
public final class NiceDialogStyle {
    private NiceDialogStyle() {}

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static int mix(int a, int b, float amount) {
        return Color.rgb(Math.round(Color.red(a) * (1 - amount) + Color.red(b) * amount),
                Math.round(Color.green(a) * (1 - amount) + Color.green(b) * amount),
                Math.round(Color.blue(a) * (1 - amount) + Color.blue(b) * amount));
    }

    private static GradientDrawable solid(int color, float radius) {
        GradientDrawable layer = new GradientDrawable();
        layer.setCornerRadius(radius);
        layer.setColor(color);
        return layer;
    }

    private static Drawable frame(Context context, int surface) {
        boolean dark = Color.luminance(surface) < .35;
        int ink = dark ? Color.WHITE : Color.BLACK;
        int accent = MonetUiTheme.color(context, Role.PRIMARY, dark ? 0xffffb866 : 0xff8b5000);
        int outline = MonetUiTheme.color(context, Role.OUTLINE, mix(surface, ink, .45f));
        int outer = mix(mix(surface, outline, .52f), accent, .32f);
        int cut = mix(surface, ink, dark ? .15f : .06f);
        int radius = dp(context, 28), rim = dp(context, 2), inset = rim + dp(context, 1);
        GradientDrawable face = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] { mix(surface, accent, .07f), surface, mix(surface, ink, .035f) });
        face.setCornerRadius(radius - inset);
        LayerDrawable layers = new LayerDrawable(new Drawable[] {
                solid(outer, radius), solid(cut, radius - rim), face });
        layers.setPaddingMode(LayerDrawable.PADDING_MODE_STACK);
        layers.setLayerInset(1, rim, rim, rim, rim);
        layers.setLayerInset(2, inset, inset, inset, inset);
        return layers;
    }

    public static void panel(View view, int surface) {
        view.setBackground(frame(view.getContext(), surface));
        view.setClipToOutline(true);
        view.setElevation(dp(view.getContext(), 12));
    }

    public static void pill(View view, int fill) {
        int radius = dp(view.getContext(), 48);
        int ink = Color.luminance(fill) < .35 ? 0x24ffffff : 0x16000000;
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(ink), solid(fill, radius), null));
        view.setElevation(dp(view.getContext(), 2));
    }

    /** Preserve the platform's theme pairing, window insets, custom views and list callbacks. */
    public static void alert(AlertDialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;
        Context context = dialog.getContext();
        TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(android.R.attr.colorBackground, value, true)
                || value.type < TypedValue.TYPE_FIRST_COLOR_INT || value.type > TypedValue.TYPE_LAST_COLOR_INT) return;
        int surface = value.data;
        Rect pad = new Rect();
        Drawable background = window.getDecorView().getBackground();
        if (background != null) background.getPadding(pad);
        window.setBackgroundDrawable(new InsetDrawable(frame(context, surface), pad.left, pad.top, pad.right, pad.bottom));
        window.setElevation(dp(context, 12));
        for (int id : new int[] { DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE }) {
            Button button = dialog.getButton(id);
            if (button == null || button.getVisibility() != View.VISIBLE) continue;
            int tint = MonetUiTheme.color(context, Role.PRIMARY, button.getCurrentTextColor());
            int fill = mix(surface, tint, id == DialogInterface.BUTTON_POSITIVE ? .17f : .06f);
            pill(button, fill);
            button.setMinHeight(dp(context, 48));
        }
    }
}
