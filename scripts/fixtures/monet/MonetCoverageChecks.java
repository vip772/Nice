package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;

import java.util.ArrayList;
import java.util.concurrent.RejectedExecutionException;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.color;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.text;

/** Production journal coverage checks; Android classes are declaration and state doubles only. */
final class MonetCoverageChecks {
    private static final int NATIVE_SURFACE = 0xffffffff;
    private static final int NATIVE_TEXT = 0xff000000;
    private static final int CUSTOM_TEXT = 0xff174b90;
    private static final int CUSTOM_HINT = 0xff87315f;

    private MonetCoverageChecks() { }

    public static void main(String[] args) throws Throwable {
        run();
    }

    static void run() throws Throwable {
        unchangedViewsDoNotStarveEligibleTail();
        MonetNativeChecks.run();
        nativeInPlaceBackgroundRewrite();
    }

    private static void nativeInPlaceBackgroundRewrite() {
        try(var c=new MonetRuntimeChecks.Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(),MonetSettings.CUSTOM);
            c.configuration.put(MonetSettings.MODE.id(),MonetSettings.LIGHT);
            var rewritten=new android.view.View(c.app);rewritten.setBackground(new ColorDrawable(0xffffffff));
            var foreign=new android.view.View(c.app);foreign.setBackground(new ColorDrawable(0xffffffff));
            c.root.addView(rewritten);c.root.addView(foreign);c.enable();
            ((ColorDrawable)rewritten.getBackground()).setColor(0xffededed);
            c.app.resume(c.activity);c.pump();
            check(color(rewritten)==MonetPalette.custom(0xff6750a4,false).color(MonetPalette.Role.BACKGROUND),
                    "native ColorDrawable in-place color writes are recognized on the next owned refresh");
            ((ColorDrawable)foreign.getBackground()).setColor(0xff123456);
            c.disable();
            check(color(rewritten)==0xffededed,"disable restores the latest native in-place neutral background");
            check(color(foreign)==0xff123456,"compare restore never overwrites a host's later in-place business-color change");
        }
        System.out.println("PASS ColorDrawable in-place native rewrite refresh and color-aware compare restoration preserve later host writes");
    }

    private static void unchangedViewsDoNotStarveEligibleTail() {
        try (var c = new MonetRuntimeChecks.Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
            c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
            var palette = MonetPalette.custom(0xff6750a4, false);
            var unchangedText = new ArrayList<TextView>();
            var untouchedMedia = new ArrayList<ImageView>();
            var media = new ArrayList<BitmapDrawable>();
            for (int i = 0; i < 1100; i++) {
                var label = new TextView(c.activity);
                label.setTextColor(CUSTOM_TEXT);
                label.setHintTextColor(CUSTOM_HINT);
                label.fixtureOffscreen = i >= 100;
                unchangedText.add(label);
                c.root.addView(label);
            }
            for (int i = 0; i < 30; i++) {
                c.root.addView(new ViewGroup(c.activity));
                var image = new ImageView(c.activity);
                var bitmap = new BitmapDrawable();
                image.setBackground(bitmap);
                untouchedMedia.add(image);
                media.add(bitmap);
                c.root.addView(image);
            }
            var tail = new TextView(c.activity);
            tail.setTextColor(NATIVE_TEXT);
            tail.setBackground(new ColorDrawable(NATIVE_SURFACE));
            c.root.addView(tail);

            c.enable();
            check("ENABLED".equals(c.registry.states().get(MonetSettings.ID)), "production installer enabled");
            check(color(c.root) == palette.color(MonetPalette.Role.BACKGROUND), "first eligible surface mapped");
            for (TextView label : unchangedText) {
                check(text(label) == CUSTOM_TEXT && label.getHintTextColors().getDefaultColor() == CUSTOM_HINT,
                        "non-theme business colors untouched");
            }
            for (int i = 0; i < media.size(); i++) {
                check(untouchedMedia.get(i).getBackground() == media.get(i), "untinted media must retain identity");
            }
            var budget = c.resources.definition.budget();
            check(budget.cacheBytes() == 4 * 1024 * 1024, "journal bytes must not be raised to hide starvation");
            long refusals = c.resources.errors.stream().filter(RejectedExecutionException.class::isInstance).count();
            System.out.printf("Journal probe: children=%d bytes=%d/%d entries=%d rejected=%d tail=%08x/%08x%n",
                    c.root.getChildCount(), c.resources.cacheBytes.used(), budget.cacheBytes(),
                    c.resources.cacheEntries.used(), refusals, color(tail), text(tail));
            check(color(tail) == palette.color(MonetPalette.Role.SURFACE)
                            && text(tail) == palette.color(MonetPalette.Role.ON_SURFACE) && refusals == 0,
                    "non-mutating nodes must not consume the write budget or starve a later eligible foreground/background pair");
            c.disable();
            check(color(tail) == NATIVE_SURFACE && text(tail) == NATIVE_TEXT,
                    "the last reached foreground and background are restored on disable");
            check(c.resources.cacheBytes.used() == 0 && c.resources.cacheEntries.used() == 0,
                    "all view claims and retained write weights are released on disable");
        }
        System.out.println("PASS no-op labels, empty containers and untinted images leave room for the last eligible view under 4 MiB");
    }
}
