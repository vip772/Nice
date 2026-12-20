package com.nice.mm.runtime;

import static com.nice.mm.runtime.ImmersiveRuntimeRegressionChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.field;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import com.nice.mm.runtime.host.monet.MonetSurfaceHandoff;
import com.tencent.mm.pluginsdk.ui.SpeechInputLayout;
import com.tencent.mm.pluginsdk.ui.chat.*;
import com.tencent.mm.ui.KeyboardLinearLayout;
import com.tencent.mm.emoji.panel.EmojiPanelGroupView;
import com.tencent.mm.emoji.panel.EmojiPanelRecyclerView;
import com.tencent.mm.view.SmileyPanelImpl;
import java.lang.reflect.Method;
import java.util.Map;

/** Real immersive registration, mount, layout observers and release on explicit JVM view bodies. */
public final class ImmersiveFooterLayoutChecks {
    private static final Object[] BOUNDS = {false, 0, 0, 300, 80};

    private static class Counter extends FrameLayout {
        int children, parents, writes;
        Counter(Context context) { super(context); }
        @Override public View getChildAt(int i) { children++; return super.getChildAt(i); }
        @Override public ViewParent getParent() { parents++; return super.getParent(); }
        @Override public void setBackground(Drawable value) { writes++; super.setBackground(value); }
        @Override public void setForeground(Drawable value) { writes++; super.setForeground(value); }
        void reset() { children = parents = writes = 0; }
    }
    // SmileyPanelImpl.<init> and the native background setters use different fields on 3220.
    private static final class LegacyManager {
        public View l, m, p;
        public androidx.recyclerview.widget.RecyclerView f, o;
    }
    private static final class ModernManager {
        public final Object l = new Object(); // drag controller
        public View m, n, q;
        public androidx.recyclerview.widget.RecyclerView g, p;
    }
    private static final class EmojiTree {
        final SmileyPanelImpl panel;
        final View tab;
        final Counter wrapper, page, cell;
        final EmojiPanelGroupView groups;
        final EmojiPanelRecyclerView items;
        final androidx.recyclerview.widget.RecyclerView tabs;
        final ColorDrawable pressed = new ColorDrawable(0xff675321);
        final ColorDrawable front = new ColorDrawable(0xff123765);
        Counter backdrop;
        EmojiTree(Context context) {
            panel = new SmileyPanelImpl(context);
            wrapper = new Counter(context);
            tab = new View(context);
            tabs = new androidx.recyclerview.widget.RecyclerView(context);
            wrapper.addView(tab); wrapper.addView(tabs); panel.addView(wrapper);
            groups = new EmojiPanelGroupView(context);
            page = new Counter(context);
            items = new EmojiPanelRecyclerView(context);
            cell = new Counter(context);
            cell.setBackground(pressed); cell.setForeground(front); cell.reset();
            items.addView(cell); page.addView(items); groups.addView(page);
            if ("V8080_3220".equals(System.getProperty("nice.profile"))) {
                var manager = new ModernManager();
                manager.m = wrapper; manager.n = tab; manager.g = groups; manager.p = tabs;
                panel.f = manager;
            } else {
                var manager = new LegacyManager();
                manager.l = wrapper; manager.m = tab; manager.f = groups; manager.o = tabs;
                panel.f = manager;
            }
            replaceBody(context);
        }
        void replaceBody(Context context) {
            if (backdrop != null) { backdrop.removeView(groups); panel.removeView(backdrop); }
            backdrop = new Counter(context);
            backdrop.addView(groups); panel.addView(backdrop);
            if (panel.f instanceof ModernManager m) m.q = backdrop;
            else ((LegacyManager) panel.f).p = backdrop;
        }
        void checkNativeContent() {
            check(cell.writes == 0 && cell.getBackground() == pressed && cell.getForeground() == front,
                    "native cell drawables must survive footer layout, writes=" + cell.writes);
            for (View view : new View[]{tabs, groups, page, items, cell}) {
                check(!MonetSurfaceHandoff.transparentChrome(view), "adapter content claimed: " + view.getClass());
            }
        }
    }
    private static final class ToolHolder { public String p = "file"; }
    private static final class ToolIcon extends ImageView {
        int assignments;
        ToolIcon(Context c) { super(c); }
        @Override public android.content.res.Resources getResources() {
            return new android.content.res.Resources() {
                @Override public int getIdentifier(String name, String type, String owner) {
                    if ("raw".equals(type) && "icons_filled_folder".equals(name)) return 201;
                    if ("raw".equals(type) && "icons_filled_favorites".equals(name)) return 202;
                    if ("raw".equals(type) && "icons_outlined_transfer".equals(name)) return 203;
                    return super.getIdentifier(name, type, owner);
                }
            };
        }
        @Override public void setImageResource(int id) { assignments++; super.setImageResource(id); }
    }
    private static final class Group extends Counter implements com.nice.mm.runtime.host.groupbar.GroupBarSurface.Root {
        Group(Context c) { super(c); }
    }
    private static final class Home extends Counter implements com.nice.mm.runtime.host.home.HomeExtensionSurface.Root {
        Home(Context c) { super(c); }
    }
    private static final class Side extends Counter implements com.nice.mm.runtime.host.sidepanel.PanelSurface.Root {
        Side(Context c) { super(c); }
    }

    private static Method layout(Class<?> owner) throws Exception {
        return owner.getDeclaredMethod("onLayout", boolean.class, int.class, int.class, int.class, int.class);
    }

    private static boolean feedback(View v) {
        return v.getBackground().getClass().getSimpleName().equals("BackgroundBeautyFeedbackDrawable");
    }

    private static void checkEmptyWalk(Object renderer) throws Exception {
        Object walk = field(renderer, renderer.getClass(), "availableFooterWalk");
        check(walk != null && (int) field(walk, walk.getClass(), "size") == 0, "walk released");
        for (View node : (View[]) field(walk, walk.getClass(), "nodes")) {
            check(node == null, "no page references retained by the reusable queue");
        }
    }

    private static void checkInterruptedWalk(Object renderer, ChatFooter footer, Method inner) throws Exception {
        var failure = new IllegalStateException("foreground write");
        var view = new Counter(footer.getContext()) {
            boolean fail = true;
            @Override public void setForeground(Drawable value) {
                if (fail) { fail = false; throw failure; }
                super.setForeground(value);
            }
        };
        footer.addView(view);
        // Exercise the walk directly so the expected exception does not close the feature owner.
        android.os.Looper.onMain(() -> {
            try {
                Object state = call(renderer, "ensureState", footer.getContext());
                call(renderer, "applyChatFooterTransparency", state, footer);
                throw new AssertionError("expected injected foreground failure");
            } catch (Exception error) {
                if (error != failure) throw new AssertionError(error);
            }
        });
        checkEmptyWalk(renderer);
        hook(inner, footer, BOUNDS, null);
        check(MonetSurfaceHandoff.transparentChrome(view) && view.getForeground() != null,
                "next layout prepares the interrupted surface");
        checkEmptyWalk(renderer);
    }

    @SuppressWarnings("unchecked")
    private static void run(boolean custom) throws Exception {
        try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
            var page = new ImmersiveFirstChatChecks.Page(s.app);
            var activity = page.activity;
            com.tencent.mm.ui.LauncherUI.instance = activity;
            s.values.put("four_page_immersive.wechat", image(121));
            if (custom) s.values.put("four_page_immersive.chat", image(122));
            s.enable(true);
            awaitWorker(s.owner);
            Object renderer = runtime(s);
            // The resources double has no APK. Supply only the resolved native IDs.
            var ids = (Map<String, Integer>) field(renderer, renderer.getClass(), "resourceIds");
            ids.put("p6x", 101); ids.put("sub", 102); ids.put("a10", 103);
            ChattingUILayout layout = new ChattingUILayout(activity);
            ChatFooter footer = new ChatFooter(activity);
            var messages = new Counter(activity);
            messages.addView(new View(activity));
            page.moving.addView(layout); layout.addView(messages); layout.addView(footer);
            ChatFooterBottom panel = new ChatFooterBottom(activity);
            Counter input = new Counter(activity), body = new Counter(activity);
            footer.addView(panel); footer.addView(input); panel.addView(body);
            var app = new AppPanel(activity); var grid = new AppGrid(activity);
            var row = new Counter(activity); var icon = new ToolIcon(activity); icon.setId(103);
            body.addView(app); app.addView(grid); grid.addView(row); row.addView(icon);
            var tree = new EmojiTree(activity);
            var emoji = tree.panel; body.addView(emoji);
            var editor = new EditText(activity); input.addView(editor);
            var nativeFill = new ColorDrawable(0xff123456); editor.setBackground(nativeFill);
            Counter[] protectedRoots = {new Group(activity), new Home(activity), new Side(activity)};
            for (var root : protectedRoots) { input.addView(root); root.addView(new Counter(activity)); }
            Method inner = layout(FrameLayout.class), outer = layout(KeyboardLinearLayout.class);
            page.attach();
            hook(page.component.getClass().getDeclaredMethod("y0"), page.component, new Object[0], null);
            awaitWorker(s.owner);
            check(ImmersiveFirstChatChecks.visible(page.moving) == (custom ? 122 : -1), "correct chat mount");
            messages.reset(); input.reset(); body.reset();
            hook(inner, footer, BOUNDS, null); hook(outer, layout, BOUNDS, null);
            Method repaint = SmileyPanelImpl.class.getDeclaredMethod("setPanelBackgroundColor", int.class);
            hook(repaint, emoji, new Object[]{0}, null);
            if (!custom) {
                tree.checkNativeContent();
                check(!MonetSurfaceHandoff.transparentChrome(tree.tab) && tree.backdrop.writes == 0,
                        "cleared chat background leaves the smiley panel alone");
                check(messages.children + input.children + body.children == 0, "native chat skips traversal");
                check(editor.getBackground() == nativeFill && !MonetSurfaceHandoff.transparentChrome(editor),
                        "home image must leave the native chat footer alone");
                check(s.errors.isEmpty(), s.errors.toString());
                return;
            }
            check(MonetSurfaceHandoff.transparentChrome(editor), "first paint prepared");
            for (var root : protectedRoots) {
                check(root.writes == 0 && !MonetSurfaceHandoff.transparentChrome(root.getChildAt(0)),
                        "foreign surface and descendants are protected");
            }
            Method bind = c.class.getDeclaredMethod("getView", int.class, View.class, ViewGroup.class);
            hook(bind, new c(), new Object[]{0, null, grid}, row);
            check(feedback(row) && !feedback(icon), "only the app-grid item owns pressed feedback");
            var holder = new ToolHolder(); row.setTag(holder);
            var hostIcon = new ColorDrawable(0xff51ab87); icon.setImageDrawable(hostIcon);
            for (int i = 0; i < 20; i++) hook(bind, new c(), new Object[]{0, row, grid}, row);
            check(icon.assignments == 1, "unchanged tool icon assignments=" + icon.assignments);
            holder.p = "favorite"; hook(bind, new c(), new Object[]{1, row, grid}, row);
            check(icon.assignments == 2, "changed tool at same position");
            var laterIcon = new ColorDrawable(0xff987654); icon.setImageDrawable(laterIcon);
            hook(bind, new c(), new Object[]{1, row, grid}, row);
            check(icon.assignments == 3 && icon.getDrawable() != laterIcon, "host rebound tool");
            holder.p = "unmapped"; hook(bind, new c(), new Object[]{1, row, grid}, row);
            check(icon.getDrawable() == laterIcon, "return latest native icon on reuse");
            holder.p = "transfer"; hook(bind, new c(), new Object[]{2, row, grid}, row);
            check(icon.assignments == 4 && icon.getDrawable() != laterIcon, "transfer resource applied");
            hook(bind, new c(), new Object[]{2, row, grid}, row);
            check(icon.assignments == 4, "unchanged transfer binding");
            var newNativeIcon = new ColorDrawable(0xff475812); icon.setImageDrawable(newNativeIcon);
            holder.p = "unmapped"; hook(bind, new c(), new Object[]{3, row, grid}, row);
            check(icon.getDrawable() == newNativeIcon, "leave newer native icon on reuse");
            System.out.println("Mounted " + System.getProperty("nice.profile") + " tab=" +
                    MonetSurfaceHandoff.transparentChrome(tree.tab) + " list=" +
                    MonetSurfaceHandoff.transparentChrome(tree.tabs) + " cell writes=" + tree.cell.writes);
            check(MonetSurfaceHandoff.transparentChrome(tree.tab) &&
                    MonetSurfaceHandoff.transparentChrome(tree.wrapper) &&
                    MonetSurfaceHandoff.transparentChrome(tree.backdrop), "actual tab, wrapper and panel background");
            tree.checkNativeContent();
            int reads = ContentResolver.reads.get();
            for (boolean above : new boolean[]{true, false}) {
                if (!above) { footer.removeView(panel); input.addView(panel); }
                hook(inner, footer, BOUNDS, null);
                input.reset(); body.reset(); messages.reset(); tree.page.reset();
                for (int i = 0; i < 20; i++) {
                    var next = new Counter(activity); tree.items.addView(next);
                    hook(inner, footer, BOUNDS, null); hook(outer, layout, BOUNDS, null);
                    tree.checkNativeContent();
                    check(next.writes == 0, "no foreground or background replacement on recycled emoji");
                    tree.items.removeView(next);
                }
                check(tree.page.children == 0, "no scanning of smiley pages during input or scroll");
                check(input.children == 20 * input.getChildCount() && body.children == 20 * body.getChildCount(),
                        "one footer walk per layout pair in either panel position");
                check(messages.children == 0 && input.parents == 0 && body.parents == 0,
                        "stable layout must not walk messages or recheck every ancestor");
                check(input.writes + body.writes == 0 && reads == ContentResolver.reads.get(),
                        "no stable marker writes or image reloads");
            }
            check(feedback(row) && !feedback(icon), "layout keeps feedback on the bound item only");
            checkEmptyWalk(renderer);
            panel.setVisibility(View.GONE); body.reset(); hook(inner, footer, BOUNDS, null);
            check(body.children == 0, "skip hidden panel descendants");
            tree.replaceBody(activity);
            panel.setVisibility(4); // INVISIBLE can fade in without another layout.
            hook(inner, footer, BOUNDS, null);
            check(MonetSurfaceHandoff.transparentChrome(tree.backdrop), "prepare same-count replacement before fade");
            panel.setVisibility(View.VISIBLE);
            tree.replaceBody(activity);
            hook(repaint, emoji, new Object[]{0}, null);
            check(MonetSurfaceHandoff.transparentChrome(tree.backdrop), "late emoji manager surface");
            tree.checkNativeContent();
            var late = new ColorDrawable(0xff102030); var front = new ColorDrawable(0xff203040);
            editor.setBackground(late); hook(inner, footer, BOUNDS, null);
            var marker = editor.getBackground();
            check(marker != late && MonetSurfaceHandoff.logicalBackground(editor) == late, "retain native replacement");
            editor.setForeground(front); hook(inner, footer, BOUNDS, null);
            check(editor.getForeground() != front && editor.getBackground() == marker, "repair foreground only");
            input.removeView(panel); footer.addView(panel, 0);
            for (int i = 0; i < 260; i++) body.addView(new FrameLayout(activity));
            var speech = new SpeechInputLayout(activity); var mic = new Button(activity); mic.setId(101);
            var mask = new FrameLayout(activity); mask.setId(102); var shadow = new View(activity);
            var speechIcon = new ImageView(activity); var layer = new View(activity);
            input.addView(speech); speech.addView(speechIcon); speech.addView(layer);
            input.addView(mask); mask.addView(shadow); input.addView(mic);
            body.reset(); hook(inner, footer, BOUNDS, null);
            check(body.children < body.getChildCount(), "bounded panel queue");
            check(feedback(mic) && !feedback(speechIcon) && MonetSurfaceHandoff.transparentChrome(layer) &&
                    MonetSurfaceHandoff.transparentChrome(shadow), "large menu preserves voice and speech surfaces");
            checkEmptyWalk(renderer);
            checkInterruptedWalk(renderer, footer, inner);
            check(s.errors.isEmpty(), s.errors.toString());
            s.enable(false);
            tree.checkNativeContent();
            check(!MonetSurfaceHandoff.transparentChrome(tree.tab) &&
                    !MonetSurfaceHandoff.transparentChrome(tree.backdrop), "smiley surfaces released");
            check(editor.getBackground() == late && editor.getForeground() == front &&
                    !MonetSurfaceHandoff.transparentChrome(editor), "release restores latest native drawables");
            check(s.errors.isEmpty(), s.errors.toString());
        } finally { com.tencent.mm.ui.LauncherUI.instance = null; }
    }

    public static void main(String[] args) throws Exception {
        run(false); run(true);
        System.out.println("PASS immersive footer: native control, 40 layout pairs, both positions, hidden panel, " +
                "lazy replacement, protected roots, feedback, bounded grid, voice, queue cleanup, retry and release");
    }
}
