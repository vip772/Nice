package com.nice.mm.runtime.host.monet;

import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.os.Handler;
import android.graphics.drawable.ColorDrawable;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import java.lang.reflect.Field;
import java.util.List;

/** Actual owner with explicit JVM renderer doubles, not HWUI pixels or ART Hook evidence. */
public final class MonetFooterPaletteChecks {
    private static void check(boolean value, String reason) { MonetRuntimeChecks.check(value, reason); }
    private static void field(Object object, String name, Object value) throws Exception {
        Field field = object.getClass().getDeclaredField(name); field.setAccessible(true); field.set(object, value);
    }
    private static MonetPalette configure(MonetRuntimeChecks.Case c, boolean night) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
        c.configuration.put(MonetSettings.MODE.id(), night ? MonetSettings.DARK : MonetSettings.LIGHT);
        return MonetPalette.custom(MonetPalette.parseSeed("#6750A4"), night);
    }
    private static View input(com.tencent.mm.pluginsdk.ui.chat.ChatFooter footer, Drawable drawable) {
        View input = new android.widget.LinearLayout(footer.getContext()); input.setId(0x7f0a1c39);
        input.setBackground(drawable); footer.addView(input); return input;
    }
    private static int blend(int base, int foreground, int amount) {
        int rgb=0;
        for(int shift=0;shift<24;shift+=8) rgb|=(((100-amount)*(base>>>shift&255)+amount*(foreground>>>shift&255)+50)/100)<<shift;
        return rgb;
    }
    private static void inputAndPress() throws Throwable {
        for(boolean night:List.of(false,true)) try(var c=new MonetRuntimeChecks.Case()) {
            MonetPalette palette=configure(c,night);
            c.app.resume(c.activity);
            var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity); c.root.addView(footer);
            var inputPanel=new e0.v1(c.activity); inputPanel.c.setColor(night?0xff292929:0xffffffff);
            inputPanel.d.setColor(night?0x0dffffff:0x14000000);
            View input=input(footer,inputPanel);
            int originalStroke=inputPanel.d.getColor(), originalFill=inputPanel.c.getColor();
            for(int cycle=0;cycle<24;cycle++) {
                c.enable();
                check((inputPanel.c.getColor()&0xffffff)==(palette.color(MonetPalette.Role.SURFACE)&0xffffff),"v1 input uses shared SURFACE in light/dark");
                check(inputPanel.d.getColor()==originalStroke,"v1 keeps native stroke, including alpha");
                for(boolean round:List.of(false,true)) for(boolean pressed:List.of(false,true)) {
                    var panel=new nt5.p4(c.activity,pressed,round);
                    if(night) { field(panel,"d",0xff292929); field(panel,"e",0xff222222);field(panel,"f",0x1affffff);field(panel,"o",0xff2c2c2c);field(panel,"p",0x1affffff); }
                    panel.setBounds(new Rect(0,0,240,48));
                    int nativeAlpha=panel.g.getAlpha(),stroke=panel.h.getColor(), shadow=panel.q;
                    Drawable background=!round&&!pressed?new LayerDrawable(new Drawable[]{panel,new nt5.j0(c.activity)}):panel;
                    footer.button.setBackground(background); c.pump();
                    int rgb=pressed&&night?palette.color(MonetPalette.Role.ON_SURFACE)&0xffffff
                            :blend(palette.color(MonetPalette.Role.SURFACE),palette.color(MonetPalette.Role.ON_SURFACE),pressed?10:0);
                    int actual=round?(pressed?panel.p:panel.o):pressed?panel.f:panel.d;
                    check((actual&0xffffff)==rgb,"voice normal/press uses accurate surface pair, round="+round+" pressed="+pressed+" dark="+night);
                    check(panel.g.getAlpha()==nativeAlpha,"rebuilding fill does not override original native alpha");
                    check(panel.h.getColor()==stroke&&panel.q==shadow,"p4 native stroke/shadow unchanged");
                    footer.button.setBackground(new android.graphics.drawable.ColorDrawable(0xff123456)); c.pump();
                    check(panel.d==(night?0xff292929:0xffe5e5e5)&&panel.f==(night?0x1affffff:0xffe5e5e5),"mode replacement restores old self-drawn fields");
                }
                c.disable();
                check(inputPanel.c.getColor()==originalFill&&inputPanel.d.getColor()==originalStroke,"input close restores exact source fill/stroke");
            }
        }
        System.out.println("PASS footer light/dark, 24 enable/close cycles, four native p4 branch modes, input fill/stroke and old background replacement");
    }
    private static void alpha() throws Throwable {
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);
            var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new nt5.p4(c.activity,true,true);panel.setBounds(new Rect(0,0,240,48));panel.setAlpha(67);
            var inputPanel=new e0.v1(c.activity);inputPanel.setAlpha(83);input(footer,inputPanel);
            footer.button.setBackground(panel);c.enable();
            check(panel.g.getAlpha()==67&&panel.h.getAlpha()==67,"p4 bounds rebuild preserves native animation alpha");
            check(inputPanel.c.getAlpha()==83&&inputPanel.d.getAlpha()==83,"v1 fill color preserves native animation alpha");
            panel.setAlpha(109);inputPanel.setAlpha(127);c.disable();
            check(panel.g.getAlpha()==109&&panel.h.getAlpha()==109,"p4 close keeps later native alpha");
            check(inputPanel.c.getAlpha()==127&&inputPanel.d.getAlpha()==127,"v1 close keeps later native alpha");
        }
        System.out.println("PASS footer Paint.setColor realistic ARGB, native animation alpha and latest-alpha close");
    }
    private static void unknown() throws Throwable {
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);
            var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new nt5.p4(c.activity,true,false);field(panel,"f",0xff345678);panel.setBounds(new Rect(0,0,240,48));footer.button.setBackground(panel);
            var foreign=new e0.v1(c.activity);foreign.c.setColor(0xff345678);input(footer,foreign);
            var gray=new e0.v1(c.activity);gray.c.setColor(0xff555555);input(footer,gray);
            var grayButton=new nt5.p4(c.activity,true,false);field(grayButton,"f",0xff555555);grayButton.setBounds(new Rect(0,0,240,48));View grayView=input(footer,grayButton);grayView.setId(0x7f0a7199);
            var tintPanel=new e0.v1(c.activity);View tinted=input(footer,tintPanel);tinted.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff345678));
            var filtered=new e0.v1(c.activity);var filter=new PorterDuffColorFilter(0xff345678,PorterDuff.Mode.SRC_ATOP);filtered.setColorFilter(filter);input(footer,filtered);
            var wrongId=new e0.v1(c.activity);View other=input(footer,wrongId);other.setId(77);
            var wrongType=new e0.v1(c.activity);View plain=new View(c.activity);plain.setId(0x7f0a1c39);plain.setBackground(wrongType);footer.addView(plain);
            c.enable();
            check(panel.f==0xff345678&&foreign.c.getColor()==0xff345678&&gray.c.getColor()==0xff555555&&grayButton.f==0xff555555,"custom non-neutral and neutral-gray fills unchanged");
            check(tintPanel.c.getColor()==0xffffffff&&filtered.c.getColor()==0xffffffff&&filtered.c.getColorFilter()==filter&&wrongId.c.getColor()==0xffffffff&&wrongType.c.getColor()==0xffffffff,"tint/filter/unknown ID/type remain native");
            c.disable();
        }
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new e0.v1(c.activity);input(footer,panel);c.enable();panel.c.setColor(0xff345678);c.disable();
            check(panel.c.getColor()==0xff345678,"input comparison restore preserves later native/custom writes");
        }
        System.out.println("PASS footer unknown fills/IDs, native tint/filter and compare-restore isolation");
    }
    private static void sameViewModes() throws Throwable {
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var original=new e0.v1(c.activity);View view=input(footer,original);c.enable();
            for(int cycle=0;cycle<24;cycle++) {
                var voice=new nt5.p4(c.activity,true,false);voice.setBounds(new Rect(0,0,240,48));
                view.setId(0x7f0a7199);view.setBackground(voice);c.pump();
                check(original.c.getColor()==0xffffffff,"same View invalid ID/type switch restores previous input snapshot");
                check(voice.f==0xffe5e5e5,"LinearLayout cannot impersonate p6x Button even with exact ID and p4");
                view.setId(0x7f0a1c39);view.setBackground(original);c.pump();
                check(voice.f==0xffe5e5e5,"same View type switch restores previous p4 snapshot before input owns charge");
                check(original.c.getColor()!=0xffffffff,"same View input mode reclaims its single native charge");
            }
            c.disable();check(original.c.getColor()==0xffffffff,"same View final close restores native fill");
        }
        System.out.println("PASS 24 same-View p4/v1 ID switches, mutually exclusive paid snapshots and final close");
    }
    private static final class FailurePaint extends Paint {
        boolean fail;
        @Override public void setColor(int value) { if(fail) throw new IllegalStateException("footer fill fixture failure"); super.setColor(value); }
    }
    private static void quotaAndFailure() throws Throwable {
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);c.enable();
            long available=c.resources.definition.budget().cacheBytes()-c.resources.cacheBytes.used();
            var pressure=c.resources.cacheBytes.reserve(MonetSettings.ID,available);
            var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new e0.v1(c.activity);View input=input(footer,panel);c.pump();
            check(panel.c.getColor()==0xffffffff&&input.tags()==0,"full shared 4MiB refuses new footer input before native fill ownership");
            pressure.close();input.setBackground(panel);c.pump();
            check(panel.c.getColor()!=0xffffffff,"later genuine background event admits input after budget pressure releases");
            c.disable();check(panel.c.getColor()==0xffffffff,"post-pressure close restores native fill");
        }
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new e0.v1(c.activity);var fill=new FailurePaint();fill.setColor(0xffffffff);field(panel,"c",fill);input(footer,panel);c.enable();
            check(fill.getColor()!=0xffffffff,"failure case owns input RGB first");
            fill.fail=true;c.disable();
            long retained=c.resources.owned.used();int failedColor=fill.getColor();
            fill.fail=false;c.disable();check(fill.getColor()==0xffffffff,"later lifecycle retries failed input restore");
            check(retained>0&&failedColor!=0xffffffff,"failed input compare-restore retains owner and snapshot: owned="+retained+" color="+Integer.toHexString(failedColor));
        }
        System.out.println("PASS shared 4MiB admission denial, later native retry, failed input close retains paid snapshot and lifecycle recovery");
    }
    private record FirstFooter(com.tencent.mm.pluginsdk.ui.chat.ChatFooter view, nt5.p4 voice, e0.v1 panel, View input) { }
    private static FirstFooter firstFooter(MonetRuntimeChecks.Case c, boolean night) throws Exception {
        var footer = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);
        var voice = new nt5.p4(c.activity, false, true);
        field(voice, "o", night ? 0xff2c2c2c : 0xffffffff);
        voice.setBounds(new Rect(0, 0, 240, 48));
        footer.button.setBackground(voice);
        var panel = new e0.v1(c.activity); panel.c.setColor(night ? 0xff292929 : 0xffffffff);
        View input = input(footer, panel);
        return new FirstFooter(footer, voice, panel, input);
    }
    private static void clipped(View view, boolean value) {
        view.fixtureOffscreen = value;
        if (view instanceof ViewGroup group)
            for (int index = 0; index < group.getChildCount(); index++) clipped(group.getChildAt(index), value);
    }
    private static int reads(FirstFooter footer) {
        return footer.view.fixtureParentReads + footer.view.fixtureBackgroundReads + footer.view.fixtureVisibleRectReads
                + footer.view.button.fixtureParentReads + footer.view.button.fixtureBackgroundReads + footer.view.button.fixtureVisibleRectReads
                + footer.input.fixtureParentReads + footer.input.fixtureBackgroundReads + footer.input.fixtureVisibleRectReads;
    }
    private static void paired(FirstFooter footer, MonetPalette palette, String reason) {
        int expected = palette.color(MonetPalette.Role.SURFACE) & 0xffffff;
        check((footer.voice.o & 0xffffff) == expected && (footer.panel.c.getColor() & 0xffffff) == expected,
                reason + " voice=#" + Integer.toHexString(footer.voice.o) + " input=#" + Integer.toHexString(footer.panel.c.getColor()));
    }
    private static void nativeFooter(FirstFooter footer, boolean night, String reason) {
        check(footer.voice.o == (night ? 0xff2c2c2c : 0xffffffff)
                && footer.panel.c.getColor() == (night ? 0xff292929 : 0xffffffff)
                && footer.view.button.tags() == 0 && footer.input.tags() == 0, reason);
    }
    private static ViewGroup chat(MonetRuntimeChecks.Case c) {
        var chat = new com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout(c.activity);
        c.root.addView(chat); return chat;
    }
    private static void firstFrame() throws Throwable {
        for (boolean night : List.of(false, true)) for (boolean bubbles : List.of(false, true))
                for (boolean wrapped : List.of(false, true)) try (var c = new MonetRuntimeChecks.Case()) {
            MonetPalette palette = configure(c, night);
            c.configuration.put(MonetSettings.BUBBLES.id(), bubbles);
            c.app.resume(c.activity); var chat = chat(c); c.enable();
            long baseline = c.resources.cacheBytes.used(); int loads = c.app.getResources().drawableLoads;
            for (int cycle = 0; cycle < 20; cycle++) {
                FirstFooter footer = firstFooter(c, night);
                ViewGroup mount = wrapped ? new ViewGroup(c.activity) : footer.view;
                var sibling = new View(c.activity); sibling.setBackground(new ColorDrawable(0xffffffff));
                if (wrapped) { mount.setBackground(new ColorDrawable(0xffededed)); mount.addView(footer.view); mount.addView(sibling); }
                var hidden = new android.widget.LinearLayout(c.activity); hidden.setVisibility(View.GONE);
                var hiddenPanel = new e0.v1(c.activity); input(footer.view, hiddenPanel).setVisibility(View.GONE);
                footer.view.addView(hidden);
                clipped(mount, true); chat.addView(mount);
                c.root.getViewTreeObserver().draw();
                // Native render-node input is sampled before any translation, new layout or setter.
                paired(footer, palette, "first clipped ChatFooter recording already has paired p4/v1 colors; wrapped=" + wrapped
                        + " bubbles=" + bubbles + " dark=" + night + " cycle=" + cycle);
                check(hiddenPanel.c.getColor() == 0xffffffff, "hidden input is never admitted by footer reveal");
                if (wrapped) check(MonetRuntimeChecks.color(mount) == 0xffededed && MonetRuntimeChecks.color(sibling) == 0xffffffff
                        && sibling.tags() == 0, "only exact footer path crosses the clipped wrapper; unrelated sibling and ancestor stay native");
                int reads = reads(footer); clipped(mount, false);
                for (int frame = 0; frame < 120; frame++) c.root.getViewTreeObserver().draw();
                check(reads(footer) == reads && Handler.pending() == 0 && ViewTreeObserver.pending() == 0,
                        "translation reveal and 120 clean frames do not scan or retry native footer");
                chat.removeView(mount); Handler.drain();
                nativeFooter(footer, night, "detached footer restores its original native fill");
                check(c.resources.cacheBytes.used() == baseline, "20 cold first-record/retirement cycles leave no retained footer charge");
            }
            check(c.app.getResources().drawableLoads == loads, "footer first recording never decodes resources");
        }
        System.out.println("PASS160 exact ChatFooter first recordings: light/dark, bubbles on/off, direct/wrapped clipped mount, no native layout; hidden/sibling isolation, 120 clean frames and close");
        firstFrameDirectWrites(); firstFrameMergedAncestorWrites(); firstFrameWithoutBubbles(); firstFrameBoundaries(); firstFrameQuota(); firstFrameTraversal();
    }
    private static void firstFrameWithoutBubbles() throws Throwable {
        try (var c = new MonetRuntimeChecks.Case()) {
            MonetPalette palette = configure(c, false); c.configuration.put(MonetSettings.BUBBLES.id(), false);
            c.app.resume(c.activity); var chat = chat(c); c.enable();
            var mount = new ViewGroup(c.activity);
            var list = new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(c.activity); list.setId(0x7f0a0f67);
            for (int index = 0; index < 5000; index++) list.addView(new View(c.activity));
            FirstFooter footer = firstFooter(c, false); mount.addView(list); mount.addView(footer.view);
            clipped(mount, true); chat.addView(mount); c.root.getViewTreeObserver().draw();
            paired(footer, palette, "surface-only footer probe must not traverse 5000 unrelated clipped message rows");
            c.disable(); nativeFooter(footer, false, "large-list surface-only footer restores normally");
        }
        System.out.println("PASS footer first recording with bubbles off and 5000 clipped message rows without spending the probe on rows");
    }
    private static void firstFrameDirectWrites() throws Throwable {
        for (boolean night : List.of(false, true)) try (var c = new MonetRuntimeChecks.Case()) {
            MonetPalette palette = configure(c, night); c.app.resume(c.activity); var chat = chat(c); c.enable();
            FirstFooter previous = firstFooter(c, night); chat.addView(previous.view); c.root.getViewTreeObserver().draw();
            clipped(previous.view, true);
            var voice = new nt5.p4(c.activity, false, true); field(voice, "o", night ? 0xff2c2c2c : 0xffffffff);
            voice.setBounds(new Rect(0, 0, 240, 48));
            var panel = new e0.v1(c.activity); panel.c.setColor(night ? 0xff292929 : 0xffffffff);
            previous.view.button.setBackground(voice); previous.input.setBackground(panel);
            FirstFooter replacement = new FirstFooter(previous.view, voice, panel, previous.input);
            c.root.getViewTreeObserver().draw();
            paired(replacement, palette, "direct native p6x/d9e setter events retain footer reveal without a mount hint");
            check(previous.voice.o == (night ? 0xff2c2c2c : 0xffffffff)
                    && previous.panel.c.getColor() == (night ? 0xff292929 : 0xffffffff),
                    "replaced original native drawables restore before ownership moves");
            c.disable(); nativeFooter(replacement, night, "direct dirty footer restores its latest native fill");
        }
        System.out.println("PASS direct clipped p6x/d9e native background writes after mount-hint consumption, old drawable recovery and latest close");
    }
    private static void firstFrameMergedAncestorWrites() throws Throwable {
        for (boolean night : List.of(false, true)) for (boolean bubbles : List.of(false, true))
                for (boolean ancestorFirst : List.of(false, true)) try (var c = new MonetRuntimeChecks.Case()) {
            MonetPalette palette = configure(c, night); c.configuration.put(MonetSettings.BUBBLES.id(), bubbles);
            c.app.resume(c.activity); var chat = chat(c); c.enable();
            var wrapper = new ViewGroup(c.activity);
            var sibling = new View(c.activity); sibling.setBackground(new ColorDrawable(0xffffffff));
            FirstFooter previous = firstFooter(c, night); wrapper.addView(previous.view); wrapper.addView(sibling);
            clipped(wrapper, true); chat.addView(wrapper); c.root.getViewTreeObserver().draw();
            paired(previous, palette, "initial clipped Footer mount prepares its native fills");
            Field installed = MonetServices.class.getDeclaredField("installed"); installed.setAccessible(true);
            Object service = installed.get(null);
            Field windows = MonetServices.class.getDeclaredField("windows"); windows.setAccessible(true);
            for (Object window : (List<?>) windows.get(service)) {
                Field pending = window.getClass().getDeclaredField("pendingChatMount"); pending.setAccessible(true);
                check(pending.get(window) == null, "native first recording has consumed the original mount hint");
            }
            var voice = new nt5.p4(c.activity, false, true); field(voice, "o", night ? 0xff2c2c2c : 0xffffffff);
            voice.setBounds(new Rect(0, 0, 240, 48));
            var panel = new e0.v1(c.activity); panel.c.setColor(night ? 0xff292929 : 0xffffffff);
            if (ancestorFirst) wrapper.setBackground(new ColorDrawable(0xffededed));
            previous.view.button.setBackground(voice); previous.input.setBackground(panel);
            if (!ancestorFirst) wrapper.setBackground(new ColorDrawable(0xffededed));
            FirstFooter replacement = new FirstFooter(previous.view, voice, panel, previous.input);
            c.root.getViewTreeObserver().draw();
            paired(replacement, palette, "native p6x/d9e writes merged into a clipped ancestor retain the exact Footer route; ancestorFirst="
                    + ancestorFirst + " bubbles=" + bubbles + " dark=" + night);
            check(MonetRuntimeChecks.color(wrapper) == 0xffededed && MonetRuntimeChecks.color(sibling) == 0xffffffff
                    && sibling.tags() == 0, "a later Footer hint cannot authorize clipped wrapper/sibling backgrounds");
            check(previous.voice.o == (night ? 0xff2c2c2c : 0xffffffff)
                    && previous.panel.c.getColor() == (night ? 0xff292929 : 0xffffffff),
                    "merged native writes restore old drawable fields before acquiring replacements");
            int reads = reads(replacement);
            for (int frame = 0; frame < 120; frame++) c.root.getViewTreeObserver().draw();
            check(reads(replacement) == reads && Handler.pending() == 0 && ViewTreeObserver.pending() == 0,
                    "merged Footer background events do not leave clean-frame scanning or retries");
            c.disable(); nativeFooter(replacement, night, "merged dirty Footer restores its latest native fill on close");
        }
        System.out.println("PASS8 consumed-mount Footer native writes merged into clipped ancestors: both event orders, light/dark, bubbles gates, sibling isolation and clean-frame idle");
    }
    private static void firstFrameBoundaries() throws Throwable {
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c, false); c.app.resume(c.activity); var chat = chat(c); c.enable();
            FirstFooter detached = firstFooter(c, false), outside = firstFooter(c, false), hidden = firstFooter(c, false);
            FirstFooter foreign = firstFooter(c, false), stopped = firstFooter(c, false);
            clipped(detached.view, true); clipped(outside.view, true); c.root.addView(outside.view);
            var hiddenParent = new ViewGroup(c.activity); hiddenParent.setVisibility(View.GONE); hiddenParent.addView(hidden.view);
            clipped(hiddenParent, true); chat.addView(hiddenParent);
            var foreignParent = new android.webkit.WebView(c.activity); foreignParent.addView(foreign.view);
            clipped(foreignParent, true); chat.addView(foreignParent);
            var wrong = new ViewGroup(c.activity); var wrongVoice = new nt5.p4(c.activity, false, true);
            wrongVoice.setBounds(new Rect(0, 0, 240, 48)); int wrongNativeFill = wrongVoice.o;
            var wrongButton = new android.widget.Button(c.activity); wrongButton.setId(0x7f0a7199); wrongButton.setBackground(wrongVoice);
            wrong.addView(wrongButton); clipped(wrong, true); chat.addView(wrong);
            c.root.getViewTreeObserver().draw();
            nativeFooter(detached, false, "detached footer never inherits a registered window");
            nativeFooter(outside, false, "same native Footer class outside real chat never receives offscreen admission");
            nativeFooter(hidden, false, "hidden parent prevents footer first-record eligibility");
            nativeFooter(foreign, false, "foreign WebView parent prevents footer first-record eligibility");
            check(wrongVoice.o == wrongNativeFill && wrongButton.tags() == 0, "exact p6x/p4 without actual ChatFooter ancestor stays native");
            c.app.stop(c.activity); clipped(stopped.view, true); chat.addView(stopped.view); c.root.getViewTreeObserver().draw();
            nativeFooter(stopped, false, "stopped registered window cannot admit a later footer mount");
        }
        System.out.println("PASS footer first-record detached/outside-chat/hidden-parent/foreign-parent/wrong-host/stopped-window boundaries");
    }
    private static void firstFrameQuota() throws Throwable {
        try (var c = new MonetRuntimeChecks.Case()) {
            MonetPalette palette = configure(c, false); c.app.resume(c.activity); var chat = chat(c); c.enable();
            var mount = new ViewGroup(c.activity); FirstFooter footer = firstFooter(c, false); mount.addView(footer.view);
            clipped(mount, true);
            long free = c.resources.definition.budget().cacheBytes() - c.resources.cacheBytes.used();
            try (var pressure = c.resources.cacheBytes.reserve(MonetSettings.ID, free - 1152)) {
                chat.addView(mount); c.root.getViewTreeObserver().draw();
                nativeFooter(footer, false, "4MiB refusal rejects both p4/v1 together before any colored prefix");
                int reads = reads(footer);
                for (int frame = 0; frame < 120; frame++) c.root.getViewTreeObserver().draw();
                check(reads(footer) == reads && Handler.pending() == 0 && ViewTreeObserver.pending() == 0,
                        "footer admission refusal cannot poll on clean frames");
            }
            c.root.fixtureResize(800, 1200, 1080, 1920); c.root.getViewTreeObserver().draw();
            paired(footer, palette, "next real decor event retries complete retained footer mount after pressure release");
            c.disable(); nativeFooter(footer, false, "quota-recovered footer compares/restores on close");
        }
        System.out.println("PASS footer shared 4MiB whole-batch refusal, no polling, native-event retry and close");
    }
    private static void firstFrameTraversal() throws Throwable {
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c, false); c.app.resume(c.activity); var chat = chat(c); c.enable();
            var mount = new ViewGroup(c.activity);
            for (int index = 0; index < 2200; index++) mount.addView(new View(c.activity));
            FirstFooter footer = firstFooter(c, false); mount.addView(footer.view); clipped(mount, true);
            chat.addView(mount); c.root.getViewTreeObserver().draw();
            nativeFooter(footer, false, "mount probe plus footer path plus color traversal beyond 4096 refuses all native fills");
            int reads = reads(footer);
            for (int frame = 0; frame < 120; frame++) c.root.getViewTreeObserver().draw();
            check(reads(footer) == reads && Handler.pending() == 0 && ViewTreeObserver.pending() == 0,
                    "4096 traversal refusal creates no clean-frame retries");
            c.disable(); nativeFooter(footer, false, "over-limit traversal acquires no footer write to restore");
        }
        System.out.println("PASS footer mount discovery/path and color walk share the existing 4096-node cap");
    }
    public static void main(String[] args) throws Throwable {
        if(args.length==0||args[0].equals("first-frame"))firstFrame();
        if(args.length==0||args[0].equals("pair"))inputAndPress();
        if(args.length==0||args[0].equals("alpha"))alpha();
        if(args.length==0||args[0].equals("unknown")) { unknown(); sameViewModes(); }
        if(args.length==0||args[0].equals("quota"))quotaAndFailure();
    }
}
