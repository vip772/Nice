package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.NinePatchDrawable;
import android.view.ViewGroup;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.ui.ProfileDispatchTouchEventLayout;
import com.tencent.mm.ui.widget.MMNeat7extView;
import com.tencent.mm.ui.widget.listview.PullDownListView;
import com.tencent.mm.view.TouchableLayout;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Native resource and geometry contracts modeled on WeChat 3180. */
final class MonetMissedSurfaceChecks {
    private static final int ME_LIGHT = 0x7f08118a, ME_DARK = 0x7f08118b;
    private static final int INCOMING = 0x7f0804c8, OUTGOING = 0x7f080546;
    private static final int BUBBLE = 0x7f0a0f77;

    private MonetMissedSurfaceChecks() { }

    public static void main(String[] args) {
        if ("me".equals(args[0])) meBackground();
        else if ("chat".equals(args[0])) chatBubbles();
        else throw new IllegalArgumentException("unknown surface check");
    }

    static void run() {
        meBackground();
        chatBubbles();
    }

    private static MonetPalette configure(MonetRuntimeChecks.Case c, boolean dark) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), dark ? MonetSettings.DARK : MonetSettings.LIGHT);
        return MonetPalette.custom(0xff6750a4, dark);
    }

    private static void meBackground() {
        for (int i = 0; i < 20; i++) {
            boolean dark = (i & 1) != 0;
            boolean immersiveFirst = (i & 2) != 0;
            try (var c = new MonetRuntimeChecks.Case()) {
                var palette = configure(c, dark);
                var page = new ProfileDispatchTouchEventLayout(c.app);
                page.setId(0x7f0a5403);
                var container = new TouchableLayout(c.app);
                var list = new PullDownListView(c.app);
                list.setId(android.R.id.list);
                var unrelated = new PullDownListView(c.app);
                unrelated.setId(android.R.id.list);
                c.root.addView(page);
                page.addView(container);
                container.addView(list);
                c.root.addView(unrelated);
                int resource = dark ? ME_DARK : ME_LIGHT;
                var nativePatch = (NinePatchDrawable)c.app.getResources().getDrawable(resource);
                var otherPatch = c.app.getResources().getDrawable(resource);
                list.setBackground(nativePatch);
                list.setPadding(1, 2, 3, 4);
                unrelated.setBackground(otherPatch);
                var image = new BitmapDrawable();
                if (immersiveFirst) {
                    MonetSurfaceHandoff.suspendBackground(list);
                    list.setBackground(image);
                }
                c.enable();
                if (immersiveFirst) {
                    check(list.getBackground() == image, "Monet never takes an already suspended list");
                    list.setBackground(nativePatch);
                    MonetSurfaceHandoff.resumeBackground(list);
                    c.pump();
                }
                check(list.getBackground() != nativePatch && list.getBackground() instanceof NinePatchDrawable,
                        "the Me fill must clone the exact native NinePatch");
                check(list.getBackground().getTintList().getDefaultColor() == palette.color(Role.BACKGROUND),
                        "the Me fill uses the background role");
                check(list.getPaddingBottom() == 4 && nativePatch.getTintList() == null,
                        "cloning keeps padding and leaves the host template intact");
                check(unrelated.getBackground() == otherPatch, "the same list class and patch outside the Me page are not styled");
                MonetSurfaceHandoff.suspendBackground(list);
                check(list.getBackground().getTintList() == null, "handoff exposes untinted fill");
                list.setBackground(image);
                c.disable();
                check(list.getBackground() == image, "closing Monet never replaces immersive content");
                list.setBackground(nativePatch);
                MonetSurfaceHandoff.resumeBackground(list);
                c.pump();
                check(list.getBackground() == nativePatch, "late handoff cannot revive the closed generation");
            }
        }
        System.out.println("PASS 20 Me fill cases: light/dark, exact list hierarchy, padding, both handoff orders and native restore");
    }

    private static void chatBubbles() {
        for (boolean dark : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            var palette = configure(c, dark);
            c.configuration.put(MonetSettings.SURFACES.id(), false);
            var res = c.app.getResources();
            res.getDisplayMetrics().density = 2.625f;
            int radius = Math.round(4 * res.getDisplayMetrics().density);
            int from = dark ? 0xff2c2c2c : 0xffffffff;
            int to = dark ? 0xff3eb575 : 0xff95ec69;
            res.drawable(INCOMING, rounded(from, radius));
            res.drawable(OUTGOING, rounded(to, radius));
            var chat = new ViewGroup(c.app);
            chat.setId(0x7f0a0f67);
            c.root.addView(chat);
            var incoming = bubble(c, chat, INCOMING);
            var outgoing = bubble(c, chat, OUTGOING);
            var outside = bubble(c, c.root, INCOMING);
            var media = new BitmapDrawable();
            var photo = new MMNeat7extView(c.app);
            photo.setId(BUBBLE);
            photo.setBackground(media);
            chat.addView(photo);
            c.enable();
            check(fill(outgoing) == palette.color(Role.BUBBLE_OUTGOING), "ordinary outgoing bubble gets its theme role");
            check(fill(incoming) == palette.color(Role.BUBBLE_INCOMING), "ordinary incoming bubble gets its theme role");
            check(((GradientDrawable)incoming.getBackground()).getCornerRadius() == radius, "preserve native rounded shape at fractional DPI");
            check(fill(outside) == from && photo.getBackground() == media, "exclude out-of-chat shapes and media");
            check(MonetPalette.contrast(outgoing.getCurrentTextColor(), fill(outgoing)) >= 4.5, "outgoing text remains readable");
            int resumes = c.app.resumeCount;
            incoming.setBackgroundResource(OUTGOING);
            int loads = res.drawableLoads;
            c.root.getViewTreeObserver().draw();
            check(fill(incoming) == palette.color(Role.BUBBLE_OUTGOING) && c.app.resumeCount == resumes,
                    "native rebind updates bubble role before the next draw without a new resume");
            check(res.drawableLoads == loads, "predraw must not reload native drawable resources");
            outgoing.setBackgroundResource(0x7f080497);
            c.root.getViewTreeObserver().draw();
            check(outgoing.getBackground().getTintList().getDefaultColor() == palette.color(Role.BUBBLE_OUTGOING),
                    "verified alternate nine-patch follows the same role");
            c.disable();
            check(fill(incoming) == to && outgoing.getBackground().getTintList() == null, "disable restores latest native shape and patch");
            c.configuration.put(MonetSettings.BUBBLES.id(), false);
            c.enable();
            check(fill(incoming) == to && outgoing.getBackground().getTintList() == null, "the bubble switch remains independent");
        }
        System.out.println("PASS WeChat 3180 rounded receive/send bubbles: light/dark, fractional DPI, rebind, exclusions and restore");
    }

    private static MMNeat7extView bubble(MonetRuntimeChecks.Case c, ViewGroup root, int bg) {
        var view = new MMNeat7extView(c.app);
        view.setId(BUBBLE);
        view.setBackgroundResource(bg);
        root.addView(view);
        return view;
    }

    private static int fill(MMNeat7extView view) {
        return ((GradientDrawable)view.getBackground()).getColor().getDefaultColor();
    }

    private static GradientDrawable rounded(int color, int radius) {
        var bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(radius);
        return bg;
    }
}
