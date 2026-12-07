package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetSettings;
import java.util.ArrayList;
import java.util.List;

/** 3180 dco/n14.c swatch contract; native drawing/binding bodies are explicit JVM doubles. */
public final class MonetEditorPaletteChecks {
    private static final int COLOR = 0x7f0a0b2b, RING = 0x7f0a0b2c;
    // n14.c constructor, not a made-up set of theme colors.
    private static final int[] COLORS = {-1, -16777216, -707825, -352965, -17592, -7220480,
            -16535286, -15683841, -15172610, -7054596, -8421505};
    private static int assertions;
    private static void check(boolean value, String reason) {
        assertions++; MonetRuntimeChecks.check(value, reason);
    }
    private static GradientDrawable fill(int color) {
        GradientDrawable shape = new GradientDrawable(); shape.setColor(color); return shape;
    }
    private static int color(View view) {
        return ((GradientDrawable) view.getBackground()).getColor().getDefaultColor();
    }
    private static void palette(boolean dark) {
        try (var c = new MonetRuntimeChecks.Case()) {
            c.app.getResources().getConfiguration().uiMode = dark ? 32 : 16;
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            c.configuration.put(MonetSettings.MODE.id(), dark ? MonetSettings.DARK : MonetSettings.LIGHT);
            FrameLayout bar = new FrameLayout(c.activity); c.root.addView(bar);
            List<View> swatches = new ArrayList<>();
            List<FrameLayout> rings = new ArrayList<>();
            List<Object> backgrounds = new ArrayList<>();
            for (int original : COLORS) {
                FrameLayout ring = new FrameLayout(c.activity); ring.setId(RING);
                ring.setBackground(fill(0xffffffff));
                View swatch = new View(c.activity); swatch.setId(COLOR); swatch.setBackground(fill(original));
                ring.addView(swatch); bar.addView(ring);
                rings.add(ring); swatches.add(swatch); backgrounds.add(swatch.getBackground());
            }
            // Identical native types outside the exact dco IDs keep Monet styling.
            View ordinary = new View(c.activity); ordinary.setBackground(fill(0xffffffff)); bar.addView(ordinary);
            TextView label = new TextView(c.activity); label.setTextColor(0xff000000); bar.addView(label);
            FrameLayout wrongColorType = new FrameLayout(c.activity); wrongColorType.setId(COLOR);
            wrongColorType.setBackground(fill(0xffffffff)); bar.addView(wrongColorType);
            View wrongRingType = new View(c.activity); wrongRingType.setId(RING);
            wrongRingType.setBackground(fill(0xffffffff)); bar.addView(wrongRingType);
            for (int cycle = 0; cycle < 24; cycle++) {
                c.configuration.put(MonetSettings.SEED.id(), cycle % 2 == 0 ? "#6750A4" : "#006C4C");
                c.enable();
                check(color(ordinary) != 0xffffffff, "surrounding editor chrome still receives Monet");
                check(color(wrongColorType) != 0xffffffff && color(wrongRingType) != 0xffffffff,
                        "same resource IDs with wrong native types are not palette boundaries");
                check(label.getTextColors().getDefaultColor() != 0xff000000, "surrounding labels still themed");
                for (int i = 0; i < COLORS.length; i++) {
                    View swatch = swatches.get(i);
                    check(color(swatch) == COLORS[i], "all native swatches, including white/black/grey, remain exact");
                    check(swatch.getBackground() == backgrounds.get(i), "no replacement of native swatch background");
                    check(color(rings.get(i)) == 0xffffffff, "native selection ring stays white");
                    check(swatch.tags() == 0 && rings.get(i).tags() == 0, "no journal or quota acquired for editor content");
                }
                // Recycler native holder rebind writes GradientDrawable.setColor in place.
                View reused = swatches.get(0);
                for (int original : COLORS) {
                    ((GradientDrawable) reused.getBackground()).setColor(original); c.pump();
                    check(color(reused) == original, "native in-place rebind retains selected paint color");
                }
                ((GradientDrawable) reused.getBackground()).setColor(COLORS[0]);
                c.root.removeView(bar); c.root.addView(bar); c.pump();
                check(color(reused) == COLORS[0], "detach/reattach does not theme palette content");
                c.disable();
                check(color(ordinary) == 0xffffffff, "ordinary chrome restores after close");
                check(color(swatches.get(0)) == COLORS[0], "close does not reset business color");
            }
            check(c.resources.errors.isEmpty(), "no editor palette errors");
        }
    }
    public static void main(String[] args) {
        palette(false); palette(true);
        System.out.println("PASS native editor palette " + assertions
                + " assertions; 11 native colors, 48 cycles, theme coexistence, reuse/reattach/cleanup. Not device pixels.");
    }
}
