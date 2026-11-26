package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetSettings;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.*;

/** Existing explicit foreground-owner protocol, entered after real Monet invalidation. */
public final class MonetRetiredForegroundChecks {
    private static final int NATIVE_TEXT = 0xff000000;
    private static final int NATIVE_LINK = 0xff576b95;
    private static final int CUSTOM = 0xff315579;

    public static void main(String[] args) throws Throwable {
        check(Looper.myLooper() == Looper.getMainLooper(), "main fixture thread initialized");
        try (Case c = new Case()) {
            TextView view = new TextView(c.activity);
            view.setTextColor(NATIVE_TEXT);
            view.setLinkTextColor(NATIVE_LINK);
            c.root.addView(view);
            c.app.resume(c.activity);
            c.enable();
            int mappedText = view.getTextColors().getDefaultColor();
            int mappedLink = view.getLinkTextColors().getDefaultColor();
            check(mappedText != NATIVE_TEXT, "real Monet mapped text before retirement");
            check(mappedLink != NATIVE_LINK, "real Monet mapped link before retirement");
            System.out.printf("MAPPED text=%08x link=%08x%n", mappedText, mappedLink);

            Throwable[] failures = {null};
            Thread control = new Thread(() -> {
                try {
                    c.configuration.put(MonetSettings.ENABLED.id(), false);
                    c.registry.apply(c.configuration, 3180);
                } catch (Throwable failure) { failures[0] = failure; }
            }, "review-retired-monet-control");
            control.start();
            control.join(10000);
            check(!control.isAlive(), "control close returned without waiting for main cleanup");
            if (failures[0] != null) throw failures[0];
            check(Handler.pending() > 0, "production main cleanup remains queued");
            check(view.getTextColors().getDefaultColor() == mappedText,
                    "target is still mapped before its queued restoration");
            System.out.println("WINDOW closed registry=" + c.registry.states().get(MonetSettings.ID)
                    + " pending=" + Handler.pending());

            // Identical to the endpoint owner protocol in MonetTextColorHandoffChecks:
            // release, capture native baseline, protect, write explicit text/link.
            MonetServices.releaseForeground(view);
            ColorStateList baselineText = view.getTextColors();
            ColorStateList baselineLink = view.getLinkTextColors();
            System.out.printf("CAPTURE text=%08x link=%08x%n", baselineText.getDefaultColor(), baselineLink.getDefaultColor());
            MonetUiTheme.protectForeground(view, true);
            view.setTextColor(CUSTOM);
            view.setLinkTextColor(CUSTOM);
            Handler.drain();
            check(view.getTextColors().getDefaultColor() == CUSTOM,
                    "retired Monet preserves the later explicit foreground write");

            // Explicit owner now closes, preserving native writes by the usual comparisons.
            if (view.getTextColors().getDefaultColor() == CUSTOM) view.setTextColor(baselineText);
            if (view.getLinkTextColors().getDefaultColor() == CUSTOM) view.setLinkTextColor(baselineLink);
            MonetUiTheme.protectForeground(view, false);
            MonetServices.refreshForeground(view);
            c.registry.apply(c.configuration, 3180);
            Handler.drain();
            System.out.printf("FINAL text=%08x link=%08x expectedText=%08x expectedLink=%08x%n",
                    view.getTextColors().getDefaultColor(), view.getLinkTextColors().getDefaultColor(), NATIVE_TEXT, NATIVE_LINK);
            check(view.getTextColors().getDefaultColor() == NATIVE_TEXT,
                    "both owners closed: original native text must survive late handoff");
            check(view.getLinkTextColors().getDefaultColor() == NATIVE_LINK,
                    "both owners closed: original native link must survive late handoff");
        }
        System.out.println("PASS retired Monet foreground handoff restores both native baselines");
    }
}
