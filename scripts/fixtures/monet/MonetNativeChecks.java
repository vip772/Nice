package com.nice.mm.runtime.host.monet;

import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.ui.TabIconView;
import com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout;
import com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout;
import com.tencent.mm.ui.chatting.ChattingImageBGView;
import com.tencent.mm.ui.widget.MMSwitchBtn;
import com.tencent.mm.ui.widget.imageview.WeImageView;
import com.tencent.neattextview.textview.view.NeatTextView;
import fixture.Hooks;

import java.lang.reflect.Method;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Behavior doubles for the exact, verified 微信3180 direct-paint controls. */
final class MonetNativeChecks {
    private static final int NATIVE_GREEN = 0xff07c160;
    private static final int NATIVE_SURFACE = 0xffffffff;
    private static final int CHAT_BACKGROUND_ID = 0x7f0a0f66;
    private static final int CHAT_MASK_ID = 0x7f0a0867;
    private static final Method SWITCH_TOGGLE, SWITCH_OFF_COLOR, SWITCH_ENABLED, WE_ICON_COLOR, NEAT_TEXT, CHAT_BITMAP, STATUS_WRITE;

    static {
        try {
            SWITCH_TOGGLE = MMSwitchBtn.class.getMethod("a", boolean.class);
            SWITCH_OFF_COLOR = MMSwitchBtn.class.getMethod("setOffColor", int.class);
            SWITCH_ENABLED = MMSwitchBtn.class.getMethod("setEnabled", boolean.class);
            WE_ICON_COLOR = WeImageView.class.getMethod("setIconColor", int.class);
            NEAT_TEXT = NeatTextView.class.getMethod("setTextColor", int.class);
            CHAT_BITMAP = ChattingImageBGView.class.getMethod("setImageBitmap", Bitmap.class);
            STATUS_WRITE = DrawStatusBarFrameLayout.class.getMethod("T", int.class, boolean.class, boolean.class);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private MonetNativeChecks() { }

    static void run() throws Throwable {
        try (var c = new MonetRuntimeChecks.Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
            c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);

            var statusFrame = new DrawStatusBarFrameLayout(c.activity);
            statusFrame.T(0xffededed, false, true);
            c.root.addView(statusFrame);
            var edgeFrame = new EdgeToEdgeWrapperLayout(c.activity);
            edgeFrame.T(0xffededed, false, true);
            c.root.addView(edgeFrame);
            var surface = new View(c.activity);
            surface.setBackground(new ColorDrawable(NATIVE_SURFACE));
            c.root.addView(surface);

            var switchView = new MMSwitchBtn(c.activity);
            c.root.addView(switchView);
            var icon = new WeImageView(c.activity);
            icon.setIconColor(NATIVE_GREEN);
            c.root.addView(icon);
            var photo = new WeImageView(c.activity);
            photo.setImageBitmap(new Bitmap());
            photo.setIconColor(NATIVE_GREEN);
            c.root.addView(photo);
            var neatText = new NeatTextView(c.activity);
            neatText.setBackground(new ColorDrawable(NATIVE_SURFACE));
            neatText.setTextColor(0xff000000);
            c.root.addView(neatText);

            var tabBitmap = new Bitmap();
            var tabIcon = new TabIconView(c.activity);
            tabIcon.setImageBitmap(tabBitmap);
            c.root.addView(tabIcon);

            var chatRoot = new android.view.ViewGroup(c.activity);
            chatRoot.setId(0x7f0a0f67);
            var chatBackground = new ChattingImageBGView(c.activity);
            chatBackground.setId(CHAT_BACKGROUND_ID);
            var chatMedia = new Bitmap();
            chatBackground.setImageBitmap(chatMedia);
            chatRoot.addView(chatBackground);
            var chatMask = new ImageView(c.activity);
            chatMask.setId(CHAT_MASK_ID);
            chatMask.setBackground(new ColorDrawable(0x99000000));
            chatRoot.addView(chatMask);
            c.root.addView(chatRoot);

            c.enable();
            check("ENABLED".equals(c.registry.states().get(MonetSettings.ID)), "native view adapter installation succeeds");
            check(!Hooks.installed.containsKey(SWITCH_TOGGLE), "MMSwitchBtn business status must not be intercepted as a color setter");
            check(Hooks.installed.containsKey(SWITCH_OFF_COLOR), "MMSwitchBtn off-color setter is explicitly managed");
            check(Hooks.installed.containsKey(SWITCH_ENABLED), "MMSwitchBtn enabled-state setter is explicitly managed");
            check(Hooks.installed.containsKey(WE_ICON_COLOR), "WeImageView icon-color setter is explicitly managed");
            check(Hooks.installed.containsKey(NEAT_TEXT), "NeatTextView direct-canvas text setter is explicitly managed");
            check(!Hooks.installed.containsKey(CHAT_BITMAP), "ChattingImageBGView wallpaper bitmap setter must stay outside color interception");
            check(Hooks.installed.containsKey(STATUS_WRITE), "verified native status painter writer is observed");
            int statusColor = MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.STATUS_BAR);
            check(statusFrame.backgroundColor() == statusColor && edgeFrame.backgroundColor() == statusColor,
                    "opaque regular and edge-to-edge status paints both follow status role");
            int navigationColor = MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.NAVIGATION_BAR);
            check(edgeFrame.navigationColor() == navigationColor, "edge navigation painter receives separate semantic role");
            edgeFrame.setNavigationBarBackgroundColor(0xfff7f7f7);
            check(edgeFrame.navigationColor() == navigationColor, "late navigation painter update recolors synchronously");
            edgeFrame.setNavigationBarBackgroundColor(0x33000000);
            check(edgeFrame.navigationColor() == 0x33000000, "navigation scrim retains native alpha");
            edgeFrame.setNavigationBarBackgroundColor(0xfff7f7f7);
            c.activity.getWindow().setNavigationBarColor(0);
            c.root.setSystemUiVisibility(c.root.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            edgeFrame.y = 0;
            edgeFrame.setNavigationBarBackgroundColor(0xffededed);
            check((c.root.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) == 0,
                    "zero-area native rectangle preserves transparent-window icon policy");
            edgeFrame.y = 24;
            edgeFrame.setNavigationBarBackgroundColor(0xfff7f7f7);
            check((c.root.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) != 0,
                    "visible light native rectangle pairs dark navigation icons");
            MonetSurfaceHandoff.suspendBars(c.activity);
            check(edgeFrame.navigationColor() == 0xfff7f7f7, "immersive handoff restores latest native navigation color");
            edgeFrame.setNavigationBarBackgroundColor(0xffdddddd);
            check(edgeFrame.navigationColor() == 0xffdddddd, "suspended navigation writer remains host-owned");
            MonetSurfaceHandoff.resumeBars(c.activity); c.pump();
            check(edgeFrame.navigationColor() == navigationColor, "resume rethemes native navigation rectangle");
            int writes = Hooks.calls.getOrDefault(STATUS_WRITE, 0);
            statusFrame.T(0xffededed, false, true);
            check(Hooks.calls.getOrDefault(STATUS_WRITE, 0) == writes + 1 && statusFrame.backgroundColor() == statusColor,
                    "late native status writer runs once then refreshes managed paint");
            check(c.resources.modifying.used() == c.resources.definition.budget().modifyingTargets(),
                    "all exact modifiers are owned and charged to the declared modifier budget");
            check(Hooks.installed.size() == c.resources.modifying.used() + c.resources.definition.budget().afterTargets(),
                    "every physical modifier/observer target is declared and no unbudgeted target is installed");

            check(switchView.B != 0x1a000000, "MMSwitchBtn direct-paint off state uses themed role");
            check(switchView.C != NATIVE_GREEN, "MMSwitchBtn checked track receives the primary role");
            check(icon.getIconColor() == MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.PRIMARY),
                    "WeImageView direct icon tint uses the primary role");
            check(photo.getIconColor() == NATIVE_GREEN, "bitmap-backed WeImageView retains the original paint input");
            photo.setIconColor(0xff06ae56);
            check(photo.getIconColor() == 0xff06ae56, "a late WeImageView bitmap color write passes through unchanged");
            check(neatText.getCurrentTextColor() == MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.ON_SURFACE),
                    "NeatTextView's actual Canvas foreground is themed");
            check(neatText.getWrappedTextView().getTextColors().getDefaultColor() == neatText.getCurrentTextColor(),
                    "wrapped accessibility/layout TextView stays synchronized with Canvas foreground");
            check(tabIcon.getImageBitmap() == tabBitmap && tabIcon.tintCalls == 0,
                    "pre-rendered tab bitmaps must never be recolored or replaced");
            check(chatBackground.getImageBitmap() == chatMedia && chatBackground.getImageTintList() == null
                            && chatBackground.imageCalls == 1,
                    "ChattingImageBGView custom wallpaper bitmap is excluded from color tinting");
            edgeFrame.T(0xffededed, true, true);
            check(edgeFrame.backgroundColor() == 0xffededed,
                    "foreground overlay mode retains native background for edge-to-edge contrast");
            edgeFrame.T(0xffededed, false, true);
            check(edgeFrame.backgroundColor() == statusColor, "native mode transition reapplies status surface");
            check(MonetRuntimeChecks.color(chatMask) == 0x99000000, "native wallpaper scrim retains original color and alpha");

            int mappedOff = switchView.B, mappedOn = switchView.C;
            check(mappedOff != 0x1a000000 && mappedOn != NATIVE_GREEN,
                    "MMSwitchBtn direct-paint off/on tracks receive theme roles");
            int nativeToggleCalls = Hooks.calls.getOrDefault(SWITCH_TOGGLE, 0);
            switchView.a(true);
            check(Hooks.calls.getOrDefault(SWITCH_TOGGLE, 0) == nativeToggleCalls + 1
                            && switchView.checked && switchView.changes == 1,
                    "native switch toggle callback/state runs once without semantic interception");
            check(switchView.B == mappedOff && switchView.C == mappedOn,
                    "checked transition changes selection only; both managed paint colors remain stable");
            switchView.setOffColor(0xffededed);
            check(switchView.B != 0xffededed,
                    "late off-color resource rewrite is converted to the same palette role");
            switchView.setEnabled(false);
            check(!switchView.isEnabled(), "disabled behavior remains host-owned");

            int calls = icon.calls;
            icon.setIconColor(0xff06ae56);
            check(icon.calls == calls + 1
                            && icon.getIconColor() == MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.PRIMARY),
                    "late WeImageView icon updates recolor after one host call");

            int neatCalls = neatText.calls;
            neatText.setTextColor(0xff000000);
            check(neatText.calls == neatCalls + 1
                            && neatText.getCurrentTextColor() == MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.ON_SURFACE),
                    "late NeatTextView update reaches both direct canvas and wrapped TextView");

            c.disable();
            check(switchView.B == 0xffededed && switchView.C == NATIVE_GREEN && switchView.checked
                            && !switchView.isEnabled(),
                    "disable restores only switch color fields and leaves host state intact");
            check(icon.getIconColor() == 0xff06ae56, "disable compare-restores the last native WeImageView icon color");
            check(neatText.getCurrentTextColor() == 0xff000000
                            && neatText.getWrappedTextView().getTextColors().getDefaultColor() == 0xff000000,
                    "disable restores both NeatTextView foreground consumers");
            check(tabIcon.getImageBitmap() == tabBitmap && chatBackground.getImageBitmap() == chatMedia,
                    "close never rewrites opaque tab/chat media");
            check(edgeFrame.navigationColor() == 0xffdddddd, "disable restores latest navigation baseline after handoff");
            check(statusFrame.backgroundColor() == 0xffededed && edgeFrame.backgroundColor() == 0xffededed,
                    "disable compare-restores native status paints");
        }
        System.out.println("PASS exact 3180 direct-paint controls: MMSwitch state/click/enabled, Neat canvas/wrapper, WeImage, opaque bitmap exclusions and reversible close");
        trustedBubbleResources();
        reloadedBubbleResource();
        independentChatResources();
        MonetMissedSurfaceChecks.run();
        MonetChatPresentationChecks.run();
        chatImageHandoff();
        nativeTabPaints();
        nativeRepaintSignals();
        navigationModes();
        MonetNavigationBackgroundChecks.run();
    }

    private static void navigationModes() {
        for (boolean dark : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            custom(c); c.configuration.put(MonetSettings.MODE.id(), dark ? MonetSettings.DARK : MonetSettings.LIGHT);
            c.activity.getWindow().setNavigationBarColor(0);
            int original = dark ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0;
            c.root.setSystemUiVisibility(original);
            var edge = new EdgeToEdgeWrapperLayout(c.activity); c.root.addView(edge);
            c.enable();
            int wanted = MonetPalette.custom(0xff6750a4, dark).color(MonetPalette.Role.NAVIGATION_BAR);
            check(edge.navigationColor() == wanted, "light/dark native navigation role");
            check((c.root.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
                    == (dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR), "light/dark native navigation icon contrast");
            edge.y = 0; edge.setNavigationBarBackgroundColor(0xffededed);
            check((c.root.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) == original,
                    "navigation rectangle disappearance restores native icon flags");
            edge.fixtureInsets(20, 0); edge.z = 20; edge.setNavigationBarBackgroundColor(0xffededed);
            check((c.root.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
                    == (dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR), "landscape left navigation rectangle pairs icons");
            edge.fixtureInsets(0, 20); edge.A = 20; edge.setNavigationBarBackgroundColor(0xffededed);
            check(edge.navigationColor() == wanted, "landscape right navigation rectangle stays themed");
            c.disable();
            check(edge.navigationColor() == 0xffededed &&
                    (c.root.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) == original,
                    "light/dark disable restores native paint and flags");
        }
        System.out.println("PASS native navigation light/dark, zero-area, left/right geometry, icon pairing and compare restoration");
    }
    private static void nativeRepaintSignals() {
        try(var c=new MonetRuntimeChecks.Case()) {
            custom(c);var palette=MonetPalette.custom(0xff6750a4,false);
            var chat=new android.view.ViewGroup(c.app);chat.setId(0x7f0a0f67);c.root.addView(chat);
            var image=new ChattingImageBGView(c.app);image.setId(CHAT_BACKGROUND_ID);image.setImageDrawable(new ColorDrawable(0xffededed));chat.addView(image);
            c.enable();int loads=c.app.getResources().drawableLoads;
            var fallback=new com.tencent.mm.ui.chatting.component.v2();
            fallback.nativeFallback=color->image.setImageDrawable(new ColorDrawable(color));
            fallback.A0(0xffededed);
            check(fallback.fallbackCalls==1 && ((ColorDrawable)image.getDrawable()).getColor()==0xffededed,
                    "chat native fallback success executes once before queued styling");
            check(android.view.ViewTreeObserver.pending()==1,"fallback success schedules one bounded known-window refresh");
            c.pump();
            check(((ColorDrawable)image.getDrawable()).getColor()==palette.color(MonetPalette.Role.BACKGROUND),
                    "v2.A0 successful native rewrite reaches the actual chat image fallback");
            var activity=new com.tencent.mm.ui.MMActivity(c.app);c.app.resume(activity);c.pump();
            activity.setActionbarColor(0xffededed);
            check(activity.actionbar==0xffededed,"action-bar observer preserves the host's actual input state");
            check(android.view.ViewTreeObserver.pending()==2,"controller success coalesces one pre-draw per admitted window");
            c.pump();
            check(((ColorDrawable)activity.getWindow().getDecorView().getBackground()).getColor()==palette.color(MonetPalette.Role.BACKGROUND),
                    "MMActivity action-bar successful rewrite refreshes its admitted window");
            check(c.app.getResources().drawableLoads==loads,"native repaint callbacks perform no resource decode/preload");
            c.app.destroy(activity);c.pump();
        }
        System.out.println("PASS exact native chat/actionbar successful repaint signals preserve host input and execute queued rendering without resource loads");
    }

    private static void custom(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
    }

    private static void trustedBubbleResources() {
        try (var c=new MonetRuntimeChecks.Case()) {
            custom(c);
            var palette=MonetPalette.custom(0xff6750a4,false);
            var chat=new android.view.ViewGroup(c.app);chat.setId(0x7f0a0f67);c.root.addView(chat);
            int[] ids={0x7f0804b5,0x7f08053c};
            var labels=new java.util.ArrayList<NeatTextView>();
            var templates=new java.util.ArrayList<android.graphics.drawable.Drawable>();
            for(int id:ids) {
                var template=c.app.getResources().getDrawable(id,null);templates.add(template);
                var fresh=c.app.getResources().getDrawable(id,null);
                check(template.getConstantState()!=fresh.getConstantState(), "AOSP selectors have separate container states");
                check(template.getCurrent().getConstantState()!=fresh.getCurrent().getConstantState(), "AOSP container mutates each child state");
                check(patch(template)==patch(fresh), "AOSP mutations keep the decoded NinePatch object");
                var label=new NeatTextView(c.app);label.setId(0x7f0a0f77);label.setTextColor(0xff000000);
                label.setPadding(7,8,9,10);label.setBackground(template);chat.addView(label);labels.add(label);
            }
            var unknown=new android.graphics.drawable.NinePatchDrawable("verified-3180-outgoing");
            var unknownLabel=new NeatTextView(c.app);unknownLabel.setBackground(unknown);chat.addView(unknownLabel);
            var outsideTemplate=c.app.getResources().getDrawable(ids[1],null);
            var outside=new NeatTextView(c.app);outside.setBackground(outsideTemplate);c.root.addView(outside);
            var mixed=new android.graphics.drawable.StateListDrawable();
            mixed.addState(new int[]{16842919}, new android.graphics.drawable.NinePatchDrawable("unknown-pressed-state"));
            mixed.addState(new int[0], c.app.getResources().getDrawable(0x7f080495,null));
            var mixedLabel=new NeatTextView(c.app);mixedLabel.setBackground(mixed);chat.addView(mixedLabel);
            c.enable();
            for(int i=0;i<labels.size();i++) {
                var label=labels.get(i);var role=i==0?MonetPalette.Role.BUBBLE_INCOMING:MonetPalette.Role.BUBBLE_OUTGOING;
                check(label.getBackground()!=templates.get(i),"trusted bubble must be cloned before tinting");
                check(label.getBackground().getTintList()!=null && label.getBackground().getTintList().getDefaultColor()==palette.color(role),
                        "verified NinePatch selector receives the exact incoming/outgoing theme role");
                check(templates.get(i).getTintList()==null,"shared original selector state remains untinted");
                check(label.getPaddingLeft()==7 && label.getPaddingTop()==8 && label.getPaddingRight()==9 && label.getPaddingBottom()==10,
                        "bubble tint preserves native stretch geometry and content padding");
                int foreground=label.getCurrentTextColor();
                check(MonetPalette.contrast(foreground,palette.color(role))>=4.5,"actual Neat foreground stays readable on the tinted bubble");
            }
            check(unknownLabel.getBackground()==unknown && unknown.getTintList()==null,"same-looking but untrusted NinePatch never tinted");
            check(outside.getBackground()==outsideTemplate && outsideTemplate.getTintList()==null,"bubble resource identity alone cannot authorize styling outside a chat subtree");
            check(mixedLabel.getBackground()==mixed && mixed.getTintList()==null,"a trusted default cannot authorize tinting an unrelated pressed-state patch");
            c.disable();
            for(int i=0;i<labels.size();i++) {
                check(patch(labels.get(i).getBackground())==patch(templates.get(i))
                        && labels.get(i).getBackground().getTintList()==null,"disable restores the native patch and untinted selector");
                check(labels.get(i).getCurrentTextColor()==0xff000000,"disable restores the original Neat foreground");
            }
        }
        System.out.println("PASS trusted 3180 incoming/outgoing NinePatch selector clones, chat boundary, shared-template identity, padding, contrast and native restoration");
    }

    private static void reloadedBubbleResource() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            final int selectorId = 0x7f0804b5;
            var resources = c.app.getResources();
            var chat = new android.view.ViewGroup(c.activity);
            chat.setId(0x7f0a0f67);
            c.root.addView(chat);
            var bubble = new com.tencent.mm.ui.widget.MMNeat7extView(c.activity);
            bubble.setId(0x7f0a0f77);
            var initial = resources.getDrawable(selectorId);
            bubble.setBackground(initial);
            chat.addView(bubble);
            c.enable();
            c.app.resume(c.activity);
            c.pump();
            check(bubble.getBackground().getTintList() != null, "control selector is themed");

            c.app.stop(c.activity);
            c.pump();
            var replacement = new android.graphics.drawable.StateListDrawable();
            replacement.addState(new int[0], new android.graphics.drawable.NinePatchDrawable("verified-3180-incoming"));
            resources.drawable(selectorId, replacement);
            var reloaded = resources.getDrawable(selectorId);
            check(patch(initial) != patch(reloaded), "fixture models a fresh decode of the same resource ID");
            c.activity.nativeWindowChange = () -> bubble.setBackground(reloaded);
            c.app.activityMultiWindow(c.activity, false);
            c.app.start(c.activity);
            c.app.resume(c.activity);
            c.pump();
            int expected = MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.BUBBLE_INCOMING);
            var tint = bubble.getBackground().getTintList();
            check(tint != null && tint.getDefaultColor() == expected,
                    "same resource ID redecoded during a window transition must retain its bubble role");
        }
    }

    private static void independentChatResources() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            int selectorId = 0x7f0804b5;
            var applicationDrawable = c.app.getResources().getDrawable(selectorId);
            // X2C uses getDrawable(id). Model a separate themed cache for the same selectors.
            var themed = new android.content.res.Resources();
            var windowResources = new android.content.res.Resources() {
                @Override public android.graphics.drawable.Drawable getDrawable(int id, Object theme) {
                    return theme == null ? super.getDrawable(id, null) : themed.getDrawable(id);
                }
            };
            var windowDrawable = windowResources.getDrawable(selectorId);
            check(patch(windowDrawable) != patch(themed.getDrawable(selectorId)), "fixture separates themed and unthemed cache identities");
            check(patch(windowDrawable) != patch(applicationDrawable), "fixture isolates resource decode identity");
            var chat = new com.tencent.mm.ui.chatting.ChattingUI(c.app);
            chat.windowResources = windowResources;
            chat.windowTheme = new android.content.res.Resources.Theme();
            var decor = (android.view.ViewGroup) chat.getWindow().getDecorView();
            var container = new android.view.ViewGroup(chat);
            container.setId(0x7f0a49c5);
            decor.addView(container);
            var layout = new android.view.ViewGroup(chat);
            layout.setId(0x7f0a0f67);
            container.addView(layout);
            var bubble = new com.tencent.mm.ui.widget.MMNeat7extView(chat);
            bubble.setId(0x7f0a0f77);
            bubble.setBackground(windowDrawable);
            layout.addView(bubble);
            var directLayout = new android.view.ViewGroup(c.activity);
            directLayout.setId(0x7f0a0f67);
            c.root.addView(directLayout);
            var direct = new com.tencent.mm.ui.widget.MMNeat7extView(c.activity);
            direct.setId(0x7f0a0f77);
            direct.setBackground(applicationDrawable);
            directLayout.addView(direct);
            c.enable();
            c.app.start(chat);
            c.resources.awaitTasks();
            c.app.stop(chat); // Decode finished but its UI result is still queued.
            c.pump();
            check(bubble.getBackground() == windowDrawable, "late resource completion leaves a stopped window native");
            c.app.start(chat);
            c.app.resume(chat);
            c.pump();
            int expected = MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.BUBBLE_INCOMING);
            checkBubbleTint(bubble, expected, "independent chat resources retain the verified bubble role without a configuration callback");
            checkBubbleTint(direct, expected, "application resources still match the direct route");

            var replacementResources = new android.content.res.Resources();
            chat.windowResources = replacementResources;
            bubble.setBackground(replacementResources.getDrawable(selectorId));
            c.app.resume(chat);
            c.pump();
            checkBubbleTint(bubble, expected, "resource context replacement is picked up on resume without configuration");
            checkBubbleTint(direct, expected, "window resource replacement preserves the application template");
            var loader = new kw5.g();
            loader.cached = windowDrawable;
            var cached = loader.r(chat, bubble, "com.tencent.mm.ui.widget.MMNeat7extView", "@drawable/chatfrom_bg", selectorId);
            check(patch(cached) != patch(replacementResources.getDrawable(selectorId)), "X2C cache returns a clone of the old resource");
            bubble.setBackground(cached);
            c.app.resume(chat);
            c.pump();
            checkBubbleTint(bubble, expected, "verified X2C cache hit retains the bubble role after a resource change");

            c.disable();
            check(bubble.getBackground().getTintList() == null && direct.getBackground().getTintList() == null,
                    "both scopes restore native backgrounds on close");
        }
        System.out.println("PASS independent chat resources, stopped-window completion, context replacement and direct-route coexistence");
    }
    private static void checkBubbleTint(View bubble, int expected, String message) {
        var tint = bubble.getBackground().getTintList();
        check(tint != null && tint.getDefaultColor() == expected, message);
    }
    private static android.graphics.NinePatch patch(android.graphics.drawable.Drawable selector) {
        return ((android.graphics.drawable.NinePatchDrawable) selector.getCurrent()).fixturePatch();
    }

    private static void handoff(String method,View view) throws Throwable {
        try {MonetSurfaceHandoff.class.getMethod(method,View.class).invoke(null,view);}
        catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}
    }

    private static void chatImageHandoff() throws Throwable {
        try(var c=new MonetRuntimeChecks.Case()) {
            custom(c);var palette=MonetPalette.custom(0xff6750a4,false);
            var chat=new android.view.ViewGroup(c.app);chat.setId(0x7f0a0f67);c.root.addView(chat);
            var image=new ChattingImageBGView(c.app);image.setId(CHAT_BACKGROUND_ID);
            var original=new ColorDrawable(0xffededed);image.setImageDrawable(original);chat.addView(image);
            var media=new Bitmap();var other=new ChattingImageBGView(c.app);other.setId(CHAT_BACKGROUND_ID);other.setImageBitmap(media);chat.addView(other);
            var opaque=new ImageView(c.app);opaque.setImageDrawable(new android.graphics.drawable.BitmapDrawable());chat.addView(opaque);
            var pixels=opaque.getDrawable();c.enable();
            check(image.getDrawable() instanceof ColorDrawable && ((ColorDrawable)image.getDrawable()).getColor()==palette.color(MonetPalette.Role.BACKGROUND),
                    "ChattingImageBGView solid fallback is rendered through ImageView content, not just its background");
            check(other.getImageBitmap()==media && other.getImageTintList()==null && opaque.getDrawable()==pixels,
                    "custom wallpaper and unrelated image content stay unchanged");
            handoff("suspendImage",image);
            check(image.getDrawable() instanceof ColorDrawable && ((ColorDrawable)image.getDrawable()).getColor()==0xffededed,
                    "immersive handoff exposes the native fallback before capturing content");
            image.setImageBitmap(media);c.app.resume(c.activity);c.pump();
            check(image.getImageBitmap()==media && image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable,
                    "suspended image content remains owned by immersive");
            image.setImageDrawable(new ColorDrawable(0xffededed));handoff("resumeImage",image);c.pump();
            check(((ColorDrawable)image.getDrawable()).getColor()==palette.color(MonetPalette.Role.BACKGROUND),"resume recolors solid fallback after immersive restoration");
            image.setImageBitmap(media);c.disable();
            check(image.getImageBitmap()==media && image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable,
                    "disable compare-before-write preserves a later native wallpaper bitmap");
        }
        System.out.println("PASS real chat fallback ImageView content, opaque wallpaper protection and image handoff suspend/resume/compare restoration");
    }

    private static void nativeTabPaints() {
        try(var c=new MonetRuntimeChecks.Case()) {
            custom(c);var palette=MonetPalette.custom(0xff6750a4,false);
            var tab=new TabIconView(c.app);var bitmap=new Bitmap();tab.setImageBitmap(bitmap);c.root.addView(tab);c.enable();
            check(tab.m.getColorFilter() instanceof android.graphics.PorterDuffColorFilter && ((android.graphics.PorterDuffColorFilter)tab.m.getColorFilter()).color==palette.color(MonetPalette.Role.PRIMARY),
                    "TabIconView selected bitmap paint receives the primary color filter");
            check(tab.n.getColorFilter() instanceof android.graphics.PorterDuffColorFilter && ((android.graphics.PorterDuffColorFilter)tab.n.getColorFilter()).color==palette.color(MonetPalette.Role.ON_SURFACE_VARIANT),
                    "TabIconView unselected bitmap paint receives the muted foreground role");
            tab.a(1,2,3,false);
            check(tab.initCalls==1 && ((android.graphics.PorterDuffColorFilter)tab.m.getColorFilter()).color==palette.color(MonetPalette.Role.PRIMARY),
                    "native icon reload executes once and its new paint fields are recolored");
            var stable=tab.m.getColorFilter();c.app.resume(c.activity);c.pump();
            check(tab.m.getColorFilter()==stable,"unchanged tab paint filter is not allocated again on resume");
            c.disable();
            check(((android.graphics.PorterDuffColorFilter)tab.m.getColorFilter()).color==0xff07c160
                            && ((android.graphics.PorterDuffColorFilter)tab.n.getColorFilter()).color==0xff666666,
                    "disable restores the latest native reload's selected and unselected paint filters");
            check(tab.getImageBitmap()==bitmap,"paint adaptation never replaces or decodes the icon bitmap");
        }
        System.out.println("PASS native TabIconView paint filters, one-call reload, stable repeated-resume identity and compare restoration without bitmap mutation");
    }
}
