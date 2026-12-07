package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;

/** Native 3180 bk6/cdk resource contracts; Android drawing and interception remain JVM doubles. */
public final class MonetGalleryChecks {
    private static final int GALLERY = 0x7f0a17af, BACKDROP = 0x7f0a348c;
    private static final int WHITE = 0xffffffff, BLACK = 0xff000000;
    private static int assertions;
    private static void check(boolean value, String reason) {
        assertions++;
        MonetRuntimeChecks.check(value, reason);
    }
    private static GradientDrawable fill(int color) {
        GradientDrawable result = new GradientDrawable(); result.setColor(color); return result;
    }
    private static int fillColor(View view) {
        if (view.getBackground() instanceof ColorDrawable color) return color.getColor();
        return ((GradientDrawable) view.getBackground()).getColor().getDefaultColor();
    }
    private static void composition(boolean hostDark, String mode, int cycle) {
        try (var c = new MonetRuntimeChecks.Case()) {
            c.app.getResources().getConfiguration().uiMode = hostDark ? 32 : 16;
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
            c.configuration.put(MonetSettings.MODE.id(), mode);
            // bk6: exact RelativeLayout cn9 contains black ght and transparent controller chrome.
            RelativeLayout gallery = new RelativeLayout(c.activity); gallery.setId(GALLERY);
            ImageView backdrop = new ImageView(c.activity); backdrop.setId(BACKDROP);
            ColorDrawable originalBackdrop = new ColorDrawable(BLACK); backdrop.setBackground(originalBackdrop);
            gallery.addView(backdrop);
            RelativeLayout chrome = new RelativeLayout(c.activity); chrome.setId(0x7f0a17bd);
            gallery.addView(chrome);
            RelativeLayout seek = new RelativeLayout(c.activity); chrome.addView(seek);
            ImageView play = new ImageView(c.activity); play.setId(0x7f0a5282);
            play.setImageTintList(android.content.res.ColorStateList.valueOf(WHITE)); seek.addView(play);
            TextView time = new TextView(c.activity); time.setId(0x7f0a5286); time.setTextColor(WHITE);
            time.setText("00:00"); seek.addView(time);
            FrameLayout tracks = new FrameLayout(c.activity); seek.addView(tracks);
            ImageView buffered = new ImageView(c.activity); buffered.setId(0x7f0a52b5);
            buffered.setBackground(fill(0x4dffffff)); tracks.addView(buffered);
            ImageView progress = new ImageView(c.activity); progress.setId(0x7f0a52b6);
            progress.setBackground(fill(WHITE)); tracks.addView(progress);
            c.root.addView(gallery);
            // Identical Android types outside cn9 must continue to receive ordinary Monet treatment.
            RelativeLayout ordinary = new RelativeLayout(c.activity); ordinary.setId(GALLERY + 1);
            ordinary.setBackground(new ColorDrawable(BLACK)); c.root.addView(ordinary);
            FrameLayout wrongType = new FrameLayout(c.activity); wrongType.setId(GALLERY);
            wrongType.setBackground(new ColorDrawable(BLACK)); c.root.addView(wrongType);
            RelativeLayout dialog = new RelativeLayout(c.activity); dialog.setBackground(new ColorDrawable(BLACK));
            c.root.addView(dialog);
            var originalProgress = progress.getBackground(); var originalBuffered = buffered.getBackground();
            var originalText = time.getTextColors(); var originalTint = play.getImageTintList();
            c.enable();
            check(fillColor(backdrop) == BLACK && backdrop.getBackground() == originalBackdrop,
                    "Native gallery black backdrop is content-owned, not a Monet SURFACE");
            check(fillColor(progress) == WHITE && progress.getBackground() == originalProgress,
                    "Native player white progress foreground remains paired with its dark composition");
            check(fillColor(buffered) == 0x4dffffff && buffered.getBackground() == originalBuffered,
                    "Buffered track alpha and original drawable identity remain intact");
            check(time.getTextColors() == originalText && play.getImageTintList() == originalTint,
                    "Player label and button foreground state is not recolored independently of media");
            check(fillColor(ordinary) != BLACK && fillColor(wrongType) != BLACK && fillColor(dialog) != BLACK,
                    "Protection is exact cn9 RelativeLayout, not the Activity, all RelativeLayouts or a cached type");
            check(MonetPalette.contrast(fillColor(progress), fillColor(backdrop)) == 21.0,
                    "Resource-defined opaque control/backdrop contrast is retained (not an arbitrary video-pixel guarantee)");
            // Rebinding and cached detach/reinsert must stay under the same structural boundary.
            backdrop.setBackground(new ColorDrawable(BLACK)); progress.setBackground(fill(WHITE));
            c.root.removeView(gallery); c.root.addView(gallery); c.pump();
            check(fillColor(backdrop) == BLACK && fillColor(progress) == WHITE,
                    "Native rebind and cached reattach do not acquire media presentation colors");
            c.disable();
            check(fillColor(backdrop) == BLACK && fillColor(progress) == WHITE,
                    "Monet disable leaves the host's latest media writes untouched");
            c.enable(); c.pump();
            check(fillColor(backdrop) == BLACK && fillColor(progress) == WHITE,
                    "Monet reenable keeps the content boundary independently of cycle " + cycle);
            c.disable();
        }
    }
    public static void main(String[] args) {
        for (boolean dark : new boolean[]{false, true})
            for (String mode : new String[]{MonetSettings.LIGHT, MonetSettings.DARK, MonetSettings.AUTO})
                for (int cycle = 0; cycle < 4; cycle++) composition(dark, mode, cycle);
        Handler.drain();
        System.out.println("PASS gallery native composition: " + assertions
                + " assertions, 24 mode/host cycles, exact root vs same-type/id controls, rebind/reattach, independent dialogs and close; JVM only");
    }
}
