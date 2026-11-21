package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView;
import com.tencent.mm.ui.widget.MMNeat7extView;
import java.util.ArrayList;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** 3180 sf/c0 entry: record off-window, then reveal the cached display list by translation only. */
public final class MonetTranslatedEntryChecks {
    private static final int SEED = 0xff6750a4;

    public static void main(String[] args) throws Exception {
        String suite = args.length == 0 ? "all" : args[0];
        if (suite.equals("all") || suite.equals("animation")) animation();
        if (suite.equals("all") || suite.equals("reuse")) reuse();
        if (suite.equals("all") || suite.equals("quota")) quota();
    }

    private static void settings(MonetRuntimeChecks.Case c, boolean dark) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), dark ? MonetSettings.DARK : MonetSettings.LIGHT);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
    }

    private static int nativeFill(boolean dark, boolean outgoing) {
        return outgoing ? dark ? 0xff3eb575 : 0xff95ec69 : dark ? 0xff2c2c2c : 0xffffffff;
    }

    private static void bind(MMNeat7extView row, boolean dark, boolean outgoing) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(4); shape.setColor(nativeFill(dark, outgoing));
        row.setBackground(shape); row.setTextColor(dark ? 0xffffffff : 0xff000000);
    }

    private static MMNeat7extView row(MonetRuntimeChecks.Case c, boolean dark, boolean outgoing) {
        MMNeat7extView row = new MMNeat7extView(c.activity);
        row.setId(0x7f0a0f77); bind(row, dark, outgoing); return row;
    }

    private static ChattingRecyclerView list(MonetRuntimeChecks.Case c, ViewGroup parent) {
        ChattingRecyclerView list = new ChattingRecyclerView(c.activity);
        list.setId(0x7f0a0f67); parent.addView(list); return list;
    }

    private static int fill(MMNeat7extView row) {
        return ((GradientDrawable) row.getBackground()).getColor().getDefaultColor();
    }

    private static void paired(MMNeat7extView row, boolean dark, boolean outgoing, String reason) {
        MonetPalette palette = MonetPalette.custom(SEED, dark);
        int background = palette.color(outgoing ? Role.BUBBLE_OUTGOING : Role.BUBBLE_INCOMING);
        int foreground = palette.color(outgoing ? Role.ON_BUBBLE_OUTGOING : Role.ON_BUBBLE_INCOMING);
        check(fill(row) == background && row.getCurrentTextColor() == foreground
                && row.getWrappedTextView().getTextColors().getDefaultColor() == foreground, reason);
        check(MonetPalette.contrast(foreground, background) >= 4.5, "paired bubble contrast");
    }

    private static void animation() {
        for (boolean dark : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c, dark);
            ViewGroup translated = new ViewGroup(c.activity);
            translated.setBackground(new ColorDrawable(0xffffffff)); translated.fixtureOffscreen = true;
            c.root.addView(translated);
            ChattingRecyclerView list = list(c, translated); list.fixtureOffscreen = true;
            ArrayList<MMNeat7extView> rows = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                var row = row(c, dark, i % 2 == 1); row.fixtureOffscreen = true;
                list.addView(row); rows.add(row);
            }
            var hidden = row(c, dark, true); hidden.setVisibility(View.INVISIBLE); list.addView(hidden);
            var detached = row(c, dark, true);
            var sibling = new View(c.activity); sibling.setBackground(new ColorDrawable(0xffffffff));
            sibling.fixtureOffscreen = true; translated.addView(sibling);
            c.enable(); int loads = c.app.getResources().drawableLoads;
            list.onLayout(false, 0, 0, 100, 100);
            int[] recordedFill = new int[rows.size()], recordedText = new int[rows.size()];
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i); paired(row, dark, i % 2 == 1, "first off-window recording already has paired colors");
                recordedFill[i] = fill(row); recordedText[i] = row.getCurrentTextColor();
            }
            check(hidden.tags() == 0 && fill(hidden) == nativeFill(dark, true), "INVISIBLE cache remains untouched");
            check(detached.tags() == 0 && fill(detached) == nativeFill(dark, true), "detached prefetch remains untouched");
            check(sibling.tags() == 0 && MonetRuntimeChecks.color(sibling) == 0xffffffff,
                    "unrelated off-window sibling remains untouched");
            check(MonetRuntimeChecks.color(translated) == 0xffffffff, "clipped ancestor is traversed only, not painted");
            int reads = rows.stream().mapToInt(view -> view.fixtureVisibleRectReads).sum();
            // Simulate the native posted callback setting translationX(0). No layout/scroll/setter signal.
            translated.fixtureOffscreen = false; list.fixtureOffscreen = false;
            rows.forEach(view -> view.fixtureOffscreen = false);
            c.root.getViewTreeObserver().draw();
            for (int i = 0; i < rows.size(); i++) {
                check(fill(rows.get(i)) == recordedFill[i] && rows.get(i).getCurrentTextColor() == recordedText[i],
                        "first visible frame reuses the already themed recording without another repaint");
            }
            int backgroundReads = rows.stream().mapToInt(view -> view.fixtureBackgroundReads).sum();
            int parentReads = rows.stream().mapToInt(view -> view.fixtureParentReads).sum();
            for (int frame = 0; frame < 120; frame++) c.root.getViewTreeObserver().draw();
            check(rows.stream().mapToInt(view -> view.fixtureBackgroundReads).sum() == backgroundReads
                    && rows.stream().mapToInt(view -> view.fixtureParentReads).sum() == parentReads,
                    "120 clean frames do not inspect candidate backgrounds or row parent chains");
            check(rows.stream().mapToInt(view -> view.fixtureVisibleRectReads).sum() == reads,
                    "translation reveal and 120 clean frames do not scan prepared rows");
            check(c.app.getResources().drawableLoads == loads && Handler.pending() == 0 && ViewTreeObserver.pending() == 0,
                    "entry preparation does not decode or leave recolor work");
        }
        System.out.println("PASS light/dark off-window entry recordings: both bubble sides, cached translation reveal, hidden/detached/sibling protection and 120 clean frames");
    }

    private static void reuse() {
        for (boolean dark : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c, dark); var list = list(c, c.root); var recycled = row(c, dark, false);
            list.addView(recycled); c.enable(); list.onLayout(false, 0, 0, 100, 100);
            long baselineBytes = c.resources.cacheBytes.used(), baselineEntries = c.resources.cacheEntries.used();
            for (int cycle = 0; cycle < 24; cycle++) {
                boolean outgoing = cycle % 2 == 0;
                list.setVisibility(View.GONE); list.fixtureDetachView(recycled);
                bind(recycled, dark, outgoing); recycled.fixtureOffscreen = true;
                list.fixtureAttachView(recycled); list.fixtureOffscreen = true; list.setVisibility(View.VISIBLE);
                c.root.getViewTreeObserver().draw();
                paired(recycled, dark, outgoing, "cached reopen/rebind must prepare the new side before off-window recording");
                // New message/history insertion has no extra list layout and may be globally clipped by the item animator.
                var inserted = row(c, dark, !outgoing); inserted.fixtureOffscreen = true;
                list.addView(inserted); c.root.getViewTreeObserver().draw();
                paired(inserted, dark, !outgoing, "new/history row prepares before its first animated reveal");
                list.removeView(inserted); Handler.drain();
                check(inserted.tags() == 0 && fill(inserted) == nativeFill(dark, !outgoing), "retired row restores its own direction");
                list.fixtureOffscreen = false; recycled.fixtureOffscreen = false;
                Handler.drain();
                check(c.resources.cacheBytes.used() == baselineBytes && c.resources.cacheEntries.used() == baselineEntries,
                        "24 entry/rebind/insert cycles return to the fixed retained budget without growth");
            }
            c.disable();
            check(recycled.tags() == 0 && fill(recycled) == nativeFill(dark, false), "latest native side restores on disable");
        }
        System.out.println("PASS light/dark 24 reopen/fast-recycle and new/history insert cycles; paired roles, retirement and native restore");
    }

    private static void quota() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c, false); var list = list(c, c.root); c.enable();
            list.onLayout(false, 0, 0, 100, 100); list.fixtureOffscreen = true;
            var rows = new ArrayList<MMNeat7extView>();
            for (int i = 0; i < 120; i++) {
                var row = row(c, false, true); row.fixtureOffscreen = true; list.addView(row); rows.add(row);
            }
            long free = c.resources.definition.budget().cacheBytes() - c.resources.cacheBytes.used();
            try (var held = c.resources.cacheBytes.reserve(MonetSettings.ID, free - 16384)) {
                list.onLayout(false, 0, 0, 100, 100); c.root.getViewTreeObserver().draw();
                check(rows.stream().allMatch(view -> view.tags() == 0 && fill(view) == nativeFill(false, true)),
                        "off-window preparation refuses the entire batch without a colored prefix");
                int reads = rows.stream().mapToInt(view -> view.fixtureBackgroundReads + view.fixtureParentReads).sum();
                for (int i = 0; i < 120; i++) c.root.getViewTreeObserver().draw();
                check(rows.stream().mapToInt(view -> view.fixtureBackgroundReads + view.fixtureParentReads).sum() == reads
                        && Handler.pending() == 0 && ViewTreeObserver.pending() == 0, "refused batch never polls");
            }
            list.onLayout(false, 0, 0, 100, 100);
            rows.forEach(view -> paired(view, false, true, "real layout retries the admitted full off-window batch"));
        }
        System.out.println("PASS translated-entry quota refusal: zero prefix, no polling and real-event retry");
    }
}
