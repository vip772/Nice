package com.nice.mm.runtime.host.monet;

import android.graphics.ColorMatrixColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView;
import com.tencent.mm.ui.ProfileDispatchTouchEventLayout;
import com.tencent.mm.ui.widget.MMNeat7extView;
import com.tencent.mm.ui.widget.listview.PullDownListView;
import com.tencent.mm.view.TouchableLayout;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Exercises the real installer and renderer against explicit platform/host doubles. */
final class MonetChatPresentationChecks {
    private static final int CARD = 0x7f0a0f6d, TRANSFER = 0x7f0803c4, DONE = 0x7f0803c9;
    private static final int STANDARD_CARD = 0x7f0804b6, ENVELOPE = 0x7f0810ea, ART = 0x7f0812a6;

    public static void main(String[] args) {
        switch (args[0]) {
            case "me" -> { meLayers(); redecodedMePatch(); }
            case "layout" -> layout(false);
            case "cards" -> layout(true);
            case "layout-batch", "layout-offscreen", "layout-quota" -> {
                try { MonetChatLayoutBatchChecks.main(args); }
                catch (Exception failure) { throw new AssertionError(failure); }
            }
            default -> throw new IllegalArgumentException("unexpected test");
        }
    }

    static void run() {
        meLayers();
        redecodedMePatch();
        layout(false);
        layout(true);
        MonetChatLayoutBatchChecks.run();
    }

    private static MonetPalette configure(MonetRuntimeChecks.Case c, boolean dark) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), dark ? MonetSettings.DARK : MonetSettings.LIGHT);
        return MonetPalette.custom(0xff6750a4, dark);
    }

    private static void redecodedMePatch() {
        try (var c = new MonetRuntimeChecks.Case()) {
            var palette = configure(c, false);
            var page = new ProfileDispatchTouchEventLayout(c.app);
            page.setId(0x7f0a5403);
            var host = new TouchableLayout(c.app);
            host.setId(0x7f0a6c40);
            var list = new PullDownListView(c.app);
            list.setId(android.R.id.list);
            page.addView(host);
            host.addView(list);
            c.root.addView(page);
            int drawableId = 0x7f08118a;
            var resources = c.app.getResources();
            list.setBackgroundResource(drawableId);
            var firstPatch = ((NinePatchDrawable) list.getBackground()).fixturePatch();
            c.enable();
            check(list.getBackground().getTintList() != null, "control Me patch has the native transparency-preserving tint");

            resources.drawable(drawableId, new NinePatchDrawable("verified-3180-me-light"));
            var reloaded = (NinePatchDrawable) resources.getDrawable(drawableId);
            check(reloaded.fixturePatch() != firstPatch, "fixture uses a fresh decode of the same Me resource ID");
            list.setBackground(reloaded);
            c.app.configure();
            c.pump();
            var tint = list.getBackground().getTintList();
            check(tint != null && tint.getDefaultColor() == palette.color(Role.BACKGROUND),
                    "same Me resource ID redecoded with unchanged uiMode must retain its background tint");
        }
    }

    private static void meLayers() {
        for (boolean dark : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            var palette = configure(c, dark);
            var page = new ProfileDispatchTouchEventLayout(c.app);
            page.setId(0x7f0a5403);
            var host = new TouchableLayout(c.app);
            host.setId(0x7f0a6c40);
            var list = new PullDownListView(c.app);
            list.setId(android.R.id.list);
            var gray = new View(c.app);
            gray.setId(0x7f0a55b9);
            int nativeGray = dark ? 0xff111111 : 0xffededed;
            gray.setBackgroundColor(nativeGray);
            page.addView(gray);
            page.addView(host);
            host.addView(list);
            c.root.addView(page);
            c.app.getResources().drawable(0x7f08118c, new NinePatchDrawable("story-light"));
            c.app.getResources().drawable(0x7f08118d, new NinePatchDrawable("story-dark"));
            int story = dark ? 0x7f08118d : 0x7f08118c;
            list.setBackgroundResource(story);
            list.setPadding(1, 2, 3, 4);
            c.enable();
            check(host.getBackground() instanceof ColorDrawable fill && fill.getColor() == palette.color(Role.BACKGROUND),
                    "transparent list parent must cover the underlying gray");
            check(MonetRuntimeChecks.color(gray) == palette.color(Role.BACKGROUND), "separate story backdrop is themed");
            check(MonetRuntimeChecks.filter(list.getBackground()) instanceof ColorMatrixColorFilter, "hg patch keeps two-color geometry");
            var matrix = ((ColorMatrixColorFilter) MonetRuntimeChecks.filter(list.getBackground())).matrix;
            check(mapGray(matrix, dark ? 25 : 255) == palette.color(Role.SURFACE), "hg upper band surface color");
            check(mapGray(matrix, dark ? 17 : 237) == palette.color(Role.BACKGROUND) && matrix[18] == 1,
                    "hg lower band background color, preserve alpha");
            check(list.getPaddingBottom() == 4, "list padding preserved");
            list.setBackground(null);
            c.pump();
            check(list.getBackground() == null && host.getBackground() != null, "story null remains transparent");
            MonetSurfaceHandoff.suspendBackground(list);
            check(host.getBackground() == null, "handoff yields the separate layer");
            MonetSurfaceHandoff.resumeBackground(list);
            c.pump();
            check(host.getBackground() != null, "handoff restores the separate layer");
            list.setBackgroundResource(story);
            c.pump();
            c.disable();
            check(host.getBackground() == null && list.getBackground() instanceof NinePatchDrawable
                    && MonetRuntimeChecks.filter(list.getBackground()) == null && MonetRuntimeChecks.color(gray) == nativeGray,
                    "disable restores newest native layers");
        }
        System.out.println("PASS Me story light/dark layers, both bands, null transition and immersive handoff");
    }

    private static int mapGray(float[] matrix, int input) {
        int color = 0xff000000;
        for (int i = 0; i < 3; i++) color |= Math.round(matrix[6 * i] * input + matrix[5 * i + 4]) << (16 - 8 * i);
        return color;
    }

    private static void layout(boolean includeCards) {
        try (var c = new MonetRuntimeChecks.Case()) {
            var palette = configure(c, false);
            var list = new ChattingRecyclerView(c.app);
            list.setId(0x7f0a0f67);
            c.root.addView(list);
            var res = c.app.getResources();
            res.drawable(TRANSFER, selector("transfer"));
            res.drawable(DONE, selector("done"));
            res.drawable(0x7f080011, selector("aa"));
            res.drawable(STANDARD_CARD, selector("card"));
            res.drawable(ENVELOPE, new NinePatchDrawable("envelope"));
            res.drawable(ART, new BitmapDrawable());
            var bubble = new MMNeat7extView(c.app);
            bubble.setId(0x7f0a0f77);
            var original = new GradientDrawable();
            original.setCornerRadius(4);
            original.setColor(0xff95ec69);
            bubble.setBackground(original);
            var transfer = new ViewGroup(c.app);
            transfer.setId(CARD);
            addId(c, transfer, 0x7f0a05e0);
            addId(c, transfer, 0x7f0a05e3);
            var ordinaryPacket = new ViewGroup(c.app);
            ordinaryPacket.setId(CARD);
            addId(c, ordinaryPacket, 0x7f0a05be);
            addId(c, ordinaryPacket, 0x7f0a05cb);
            var decoy = new ViewGroup(c.app);
            decoy.setId(CARD);
            var sharedCard = new ViewGroup(c.app);
            var envelope = new ViewGroup(c.app);
            envelope.setId(0x7f0a05c5);
            var back = new ImageView(c.app);
            back.setId(0x7f0a05c0);
            var art = new ImageView(c.app);
            art.setId(0x7f0a05c2);
            var imageContent = new BitmapDrawable();
            art.setImageDrawable(imageContent);
            envelope.addView(back);
            envelope.addView(art);
            c.enable();
            check(c.registry.states().get(MonetSettings.ID).equals("ENABLED"), "installer succeeds");
            int loads = res.drawableLoads;
            int[] layouts = {0};
            list.nativeLayout = () -> {
                layouts[0]++;
                list.addView(bubble);
                if (!includeCards) return;
                for (var row : new ViewGroup[]{transfer, ordinaryPacket, decoy, sharedCard, envelope}) list.addView(row);
                transfer.setBackgroundResource(TRANSFER);
                ordinaryPacket.setBackgroundResource(TRANSFER);
                decoy.setBackgroundResource(TRANSFER);
                sharedCard.setBackgroundResource(STANDARD_CARD);
                back.setBackgroundResource(ENVELOPE);
                art.setBackgroundResource(ART);
            };
            list.onLayout(true, 0, 0, 100, 100); // Deliberately do not run any pre-draw or handler callback.
            check(layouts[0] == 1, "native layout executed once");
            if (!includeCards) {
                check(((GradientDrawable) bubble.getBackground()).getColor().getDefaultColor() == palette.color(Role.BUBBLE_OUTGOING),
                        "newly attached bubble is colored before layout returns");
                check(res.drawableLoads == loads, "layout performs no resource decode");
                return;
            }
            check(res.drawableLoads == loads + 6, "only the native bind loads drawables");
            check(transfer.getBackground().getTintList() != null && ordinaryPacket.getBackground().getTintList() != null,
                    "verified transfer and ordinary packet containers are themed");
            check(decoy.getBackground().getTintList() == null, "same ID and resource alone do not authorize payment styling");
            check(sharedCard.getBackground().getTintList().getDefaultColor() == palette.color(Role.BUBBLE_INCOMING),
                    "shared app-message card selector is themed");
            check(back.getBackground().getTintList() != null, "illustrated packet back layer is themed");
            check(MonetRuntimeChecks.filter(art.getBackground()) instanceof PorterDuffColorFilter blend
                    && blend.mode == PorterDuff.Mode.SRC_ATOP && art.getDrawable() == imageContent,
                    "verified cover receives a blend; independent image content is unchanged");
            check(sharedCard.getBackground().getTintList().isStateful(), "shared card keeps a distinct pressed appearance");
            int before = transfer.getBackground().getTintList().getDefaultColor();
            list.nativeLayout = () -> {
                transfer.setBackgroundResource(DONE);
                ordinaryPacket.setBackgroundResource(0x7f080011);
            };
            list.onLayout(false, 0, 0, 100, 100);
            check(transfer.getBackground().getTintList().getDefaultColor() != before, "payment state colors remain distinct");
            check(ordinaryPacket.getBackground().getTintList().getDefaultColor() == before,
                    "AA uses its own verified selector in the payment container");
            var unknown = new BitmapDrawable();
            art.setBackground(unknown);
            c.disable();
            check(transfer.getBackground().getTintList() == null
                    && ((NinePatchDrawable) transfer.getBackground().getCurrent()).resource.startsWith("done"),
                    "restore latest native selector, not the previous payment state");
            check(art.getBackground() == unknown && art.getDrawable() == imageContent, "restore never overwrites a later host background");
        }
        System.out.println("PASS verified payment and general card skins, artwork and native rebind/restore");
    }

    private static void addId(MonetRuntimeChecks.Case c, ViewGroup group, int id) {
        var marker = new View(c.app);
        marker.setId(id);
        group.addView(marker);
    }

    private static StateListDrawable selector(String name) {
        var shape = new StateListDrawable();
        shape.addState(new int[]{android.R.attr.state_pressed}, new NinePatchDrawable(name + "-pressed"));
        shape.addState(new int[0], new NinePatchDrawable(name + "-normal"));
        return shape;
    }
}
