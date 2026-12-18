package com.nice.mm.runtime;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FloatingChatFooterSettings;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import com.tencent.mm.pluginsdk.ui.ChatFooterPanel;
import com.tencent.mm.pluginsdk.ui.chat.AppPanel;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom;
import com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout;
import com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.Callable;

/** Production footer and actual registry; Android RenderNode/layout and native animation bodies are explicit doubles. */
public final class FloatingFooterRenderingChecks {
    private static final String FOOTER = "floating_chat_footer";
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static Object field(Object owner, String name) throws Exception {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) try {
            Field member = type.getDeclaredField(name); member.setAccessible(true); return member.get(owner);
        } catch (NoSuchFieldException ignored) { }
        throw new NoSuchFieldException(name);
    }
    private static Object call(Object owner, String name, Object... args) throws Exception {
        Method method = Arrays.stream(owner.getClass().getDeclaredMethods())
            .filter(m -> m.getName().equals(name) && m.getParameterCount() == args.length).findFirst().orElseThrow();
        method.setAccessible(true);
        try { return method.invoke(owner, args); }
        catch (InvocationTargetException error) {
            if (error.getCause() instanceof Exception next) throw next;
            if (error.getCause() instanceof Error next) throw next;
            throw error;
        }
    }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void main(Action action) throws Exception {
        Throwable[] failure = {null};
        Looper.onMain(() -> { try { action.run(); } catch (Throwable next) { failure[0] = next; } });
        if (failure[0] instanceof Exception next) throw next;
        if (failure[0] instanceof Error next) throw next;
    }
    private static final class Session implements AutoCloseable {
        final Object delegate;
        final Object owner;
        Session(boolean above) throws Exception {
            Class<?> type = Class.forName("com.nice.mm.runtime.FloatingInstallerChecks$Session");
            Constructor<?> constructor = type.getDeclaredConstructor(); constructor.setAccessible(true);
            delegate = constructor.newInstance();
            values().put(FloatingChatFooterSettings.PANEL_ABOVE.id(), above);
            call(delegate, "set", FOOTER, true); call(delegate, "enabled", FOOTER);
            Method get = FloatingInstallerChecks.class.getDeclaredMethod("owner", FeatureContext.class, String.class);
            get.setAccessible(true);
            owner = get.invoke(null, ((Map<?, ?>) field(delegate, "contexts")).get(FOOTER), "FloatingChatFooter");
        }
        @SuppressWarnings("unchecked") Map<String, Object> values() throws Exception { return (Map<String, Object>) field(delegate, "values"); }
        void palette(boolean enabled, boolean surfaces) throws Exception {
            Map<String, Object> config = new HashMap<>();
            for (var key : MonetSettings.ALL_SETTINGS) config.put(key.id(), key.defaultValue());
            config.put(MonetSettings.ENABLED.id(), enabled); config.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            config.put(MonetSettings.SEED.id(), "#007F6E"); config.put(MonetSettings.SURFACES.id(), surfaces);
            MonetUiTheme.configure((android.app.Application) field(delegate, "app"), config);
        }
        public void close() throws Exception {
            ((AutoCloseable) delegate).close(); MonetUiTheme.clear();
            check(((List<?>) field(delegate, "errors")).isEmpty(), "Footer emitted no isolated runtime errors");
        }
    }
    private static Object nativeCall(Method method, Object receiver, Object[] args, Callable<Object> body) throws Exception {
        Method invoke = FloatingInstallerChecks.class.getDeclaredMethod("invoke", Method.class, Object.class, Object[].class, Callable.class);
        invoke.setAccessible(true);
        try { return invoke.invoke(null, method, receiver, args, body); }
        catch (InvocationTargetException error) {
            if (error.getCause() instanceof Exception next) throw next;
            if (error.getCause() instanceof Error next) throw next;
            throw error;
        }
    }
    // Retained3180 t8: Footer -> bfp RelativeLayout -> bl8 LinearLayout -> ssr / Bottom FrameLayout.
    private static final class Tree {
        final Activity activity = new Activity();
        final ChattingUILayout layout = new ChattingUILayout(activity, null);
        final ChattingScrollLayout scroll = new ChattingScrollLayout(activity);
        final ChatFooter footer = new ChatFooter(activity, null) {
            @Override public void getLocationInWindow(int[] out) {
                super.getLocationInWindow(out);
                out[1] += Math.round(getTranslationY());
            }
        };
        final RelativeLayout root = new RelativeLayout(activity);
        int inputClips, panelClips, panelReads, panelWrites;
        int inputBackgrounds, appBackgrounds, emojiBackgrounds;
        final LinearLayout input = new LinearLayout(activity) {
            @Override public Drawable getBackground() { inputBackgrounds++; return super.getBackground(); }
            @Override public boolean getClipBounds(Rect out) {
                inputClips++;
                return super.getClipBounds(out);
            }
        };
        final LinearLayout inputBody = new LinearLayout(activity);
        final ChatFooterBottom panel = new ChatFooterBottom(activity) {
            @Override public boolean getClipBounds(Rect out) {
                panelClips++;
                return super.getClipBounds(out);
            }
            @Override public ViewGroup.LayoutParams getLayoutParams() {
                panelReads++;
                return super.getLayoutParams();
            }
            @Override public void setLayoutParams(ViewGroup.LayoutParams value) {
                panelWrites++;
                super.setLayoutParams(value);
            }
        };
        final AppPanel app = new AppPanel(activity) {
            @Override public Drawable getBackground() { appBackgrounds++; return super.getBackground(); }
        };
        final ColorDrawable inputNative, appNative;
        boolean above;
        final float footerElevation = footer.getElevation(), panelElevation = panel.getElevation();
        Tree(boolean dark) {
            activity.getResources().getConfiguration().uiMode = dark ? Configuration.UI_MODE_NIGHT_YES : 0;
            layout.setLayoutParams(new RelativeLayout.LayoutParams(300, 800));
            layout.addView(scroll, new LinearLayout.LayoutParams(300, 800)); scroll.height = 800;
            scroll.addView(footer, new FrameLayout.LayoutParams(300, 100));
            footer.addView(root, new LinearLayout.LayoutParams(300, 100));
            input.setId(0x7f0a0f94); inputBody.setId(0x7f0a0f97);
            root.addView(input, new RelativeLayout.LayoutParams(300, 100)); input.height = 100;
            input.addView(inputBody, new LinearLayout.LayoutParams(300, 100)); inputBody.height = 100;
            input.addView(panel, new LinearLayout.LayoutParams(300, 900)); panel.setId(0x7f0a0e40); panel.setVisibility(View.GONE);
            panel.addView(app, new FrameLayout.LayoutParams(300, 900)); footer.app = app; app.setVisibility(View.GONE);
            inputNative = new ColorDrawable(dark ? 0xff1e1e1e : 0xfff7f7f7);
            appNative = new ColorDrawable(dark ? 0xff242424 : 0xfff7f7f7);
            input.setBackground(inputNative); app.setBackground(appNative); // Actual t8 ssr has no background.
            footer.rootInsets(new android.view.WindowInsets(24, 0, 0));
        }
        void attach() throws Exception {
            main(() -> nativeCall(ChatFooter.class.getDeclaredMethod("onAttachedToWindow"), footer, new Object[0], () -> null));
        }
        void frame() throws Exception {
            main(() -> {
                for (var listener : List.copyOf(footer.getViewTreeObserver().pre)) listener.onPreDraw();
            });
        }
        ChatFooterPanel lazyEmoji() {
            ChatFooterPanel emoji = new ChatFooterPanel(activity) {
                @Override public Drawable getBackground() { emojiBackgrounds++; return super.getBackground(); }
            };
            emoji.setBackground(new ColorDrawable(inputNative.getColor()));
            emoji.setVisibility(View.VISIBLE); emoji.setAlpha(0f);
            panel.addView(emoji, new FrameLayout.LayoutParams(300, 580)); footer.f = emoji;
            return emoji;
        }
        void shells() {
            check(!above || footer.getElevation() == footerElevation && !footer.getClipToOutline(),
                "Native fade placeholder must not cast a full-height Footer card shadow or clip its children");
            check(panel.getElevation() == panelElevation && !panel.getClipToOutline(),
                "VISIBLE Bottom shell without content must not draw its own card border/shadow");
        }
    }
    private static void inputAndFade() throws Exception {
        for (boolean above : new boolean[]{true, false}) for (int cycle = 0; cycle < 20; cycle++) {
            try (Session session = new Session(above)) {
                Tree tree = new Tree(false); tree.above = above; tree.attach();
                View inputCard = above ? tree.input : tree.footer;
                tree.shells();
                check(inputCard.getElevation() == 4f && inputCard.getClipToOutline(), "Only the input-only native subtree owns the composer card");
                Outline outline = new Outline(); inputCard.getOutlineProvider().getOutline(inputCard, outline); Rect rect = new Rect();
                check(outline.getRect(rect) && rect.bottom == inputCard.getHeight(), "GONE panel's retained bounds do not shorten the input outline");
                check(outline.getAlpha() == 0f, "Native clipping retains its rounded outline with zero platform shadow opacity");
                check(tree.scroll.getOverlay().drawables.size() == 1, "Shown input owns one external-only shadow");
                Method switcher = ChatFooter.class.getDeclaredMethod("s2", int.class, boolean.class, int.class);
                main(() -> nativeCall(switcher, tree.footer, new Object[]{3, true, -1}, () -> {
                    tree.footer.s2(3, true, -1); tree.panel.setVisibility(View.VISIBLE); tree.app.setVisibility(View.VISIBLE); tree.app.setAlpha(1f); return null;
                }));
                tree.frame(); tree.shells();
                check(tree.app.getElevation() == (above ? 4f : 0f) && tree.app.getClipToOutline() == above, "Actual app content carries its own native alpha-governed decoration");
                main(() -> nativeCall(switcher, tree.footer, new Object[]{2, true, -1}, () -> {
                    tree.footer.s2(2, true, -1); tree.panel.setVisibility(View.VISIBLE); tree.app.setAlpha(0.5f); return null;
                }));
                tree.frame(); tree.shells(); check(tree.app.getAlpha() == 0.5f, "Original fade alpha remains native-owned");
                tree.app.setAlpha(0f); tree.frame(); tree.shells();
                check(tree.app.getAlpha() == 0f && tree.panel.getVisibility() == View.VISIBLE,
                    "Gap phase retains native Bottom geometry while every content decoration is transparent");
                // Native u2/v2 constructs before its own fade-in. This deliberately later
                // field assignment also probes replacement discovery after s2 has returned.
                ChatFooterPanel[] emoji = {null}; main(() -> { tree.app.setVisibility(View.GONE); emoji[0] = tree.lazyEmoji(); });
                tree.frame(); tree.shells();
                check(emoji[0].getAlpha() == 0f && emoji[0].getElevation() == (above ? 4f : 0f) && emoji[0].getClipToOutline() == above,
                    "Lazy fade-end content is decorated before first recording, without inventing an alpha animation");
                emoji[0].setAlpha(0.5f); tree.frame(); tree.shells();
                check(emoji[0].getAlpha() == 0.5f, "New content decoration follows the unchanged native fade");
                emoji[0].setAlpha(1f); tree.frame();
                check(tree.footer.switches == 2, "Both native switches execute exactly once");
                call(session.delegate, "disableAll");
                check(inputCard.getElevation() == 0f && tree.app.getElevation() == 0f && emoji[0].getElevation() == 0f,
                    "Closing restores exact independent input/panel decoration properties");
                check(emoji[0].getAlpha() == 1f && tree.app.getVisibility() == View.GONE, "Closing preserves newer native animation and visibility state");
                check(tree.scroll.getOverlay().drawables.isEmpty(), "Closing releases every input and panel shadow overlay");
            }
        }
        System.out.println("PASS40 above/below native fade stage cycles: shell gap, lazy content, original alpha/visibility, host-once and independent close; RenderNode bodies are doubles");
    }
    private static void firstCardColor() throws Exception {
        for (boolean above : new boolean[]{true, false}) for (boolean dark : new boolean[]{false, true}) for (int cycle = 0; cycle < 20; cycle++) {
            try (Session session = new Session(above)) {
                session.palette(true, true); Tree tree = new Tree(dark); tree.above = above; tree.attach();
                var palette = MonetUiTheme.current(tree.activity);
                int expected = palette.color(MonetPalette.Role.SURFACE, tree.inputNative.getColor());
                check(((ColorDrawable) tree.input.getBackground()).getColor() == expected,
                    "Actual bl8 fill in either mode uses the floating chrome surface before first draw");
                ChatFooterPanel[] emoji = {null}; main(() -> emoji[0] = tree.lazyEmoji()); tree.frame();
                int expectedPanel = above ? palette.nativeBackgroundColor(tree.inputNative.getColor()) : tree.inputNative.getColor();
                check(((ColorDrawable) emoji[0].getBackground()).getColor() == expectedPanel,
                    "Lazy panel preserves its independent role or remains native in below mode");
                session.palette(true, false); tree.frame();
                check(tree.input.getBackground() == tree.inputNative, "Surface switch returns original native card background identity");
                session.palette(true, true); tree.frame();
                check(((ColorDrawable) tree.input.getBackground()).getColor() == expected, "Palette refresh does not capture a prior mapped pixel as native");
                Drawable later = new Drawable(); tree.input.setBackground(later); tree.frame();
                check(tree.input.getBackground() == later, "Unknown artwork/native drawable is preserved without scalar replacement");
                call(session.delegate, "disableAll");
                check(tree.input.getBackground() == later && tree.app.getBackground() == tree.appNative,
                    "Close preserves a newer native artwork write and restores untouched original fills");
            }
        }
        System.out.println("PASS80 above/below light/dark composer surface, lazy content, live surface gate and native/unknown restore; no ART or pixel claim");
    }
    private static void nativeInPlace() throws Exception {
        for (boolean frame : new boolean[]{false, true}) try (Session session = new Session(true)) {
            session.palette(true, true); Tree tree = new Tree(false); tree.attach();
            ColorDrawable written = (ColorDrawable) tree.input.getBackground();
            written.setColor(0xffededed); written.setAlpha(73);
            final int nativeColor=written.getColor(),nativeAlpha=written.getAlpha();
            if (frame) {
                tree.frame(); session.palette(true, false); tree.frame();
                check(tree.input.getBackground() == written && written.getColor() == nativeColor && written.getAlpha() == nativeAlpha,
                    "Palette off preserves same-object native fill and alpha instead of resurrecting the first baseline");
                session.palette(true, true); tree.frame();
            }
            call(session.delegate, "disableAll");
            check(tree.input.getBackground() == written && written.getColor() == nativeColor && written.getAlpha() == nativeAlpha,
                "Close preserves an in-place native ColorDrawable write with or without another frame; frame=" + frame
                    + " same=" + (tree.input.getBackground() == written) + " color=" + Integer.toHexString(((ColorDrawable)tree.input.getBackground()).getColor())
                    + " written=" + Integer.toHexString(written.getColor()) + " alpha=" + written.getAlpha());
        }
        try (Session session = new Session(true)) {
            session.palette(true, true); Tree tree = new Tree(false); tree.attach();
            tree.input.getBackground().setAlpha(63); int alpha=tree.input.getBackground().getAlpha(); tree.frame();
            session.palette(true, false); tree.frame();
            check(tree.input.getBackground() == tree.inputNative && tree.inputNative.getAlpha() == alpha && (tree.inputNative.getColor() & 0xffffff) == 0xf7f7f7,
                "Native-only alpha update survives palette off without retaining a mapped RGB");
        }
        try (Session session = new Session(true)) {
            session.palette(true, true); Tree tree = new Tree(false);
            android.graphics.drawable.GradientDrawable gradient = new android.graphics.drawable.GradientDrawable();
            gradient.setColor(0xfff7f7f7); tree.input.setBackground(gradient); tree.attach();
            check(tree.input.getBackground() == gradient, "Gradient and stateful/unknown renderer identity is never flattened to a scalar card");
        }
        System.out.println("PASS native in-place scalar writes, alpha-only writes, no-frame close and unknown Gradient preservation");
    }
    private static void replacedPanelOwnership() throws Exception {
        for (int cycle = 0; cycle < 20; cycle++) try (Session session = new Session(true)) {
            session.palette(true, true); Tree tree = new Tree(false); tree.attach();
            ColorDrawable firstMapped = (ColorDrawable) tree.app.getBackground();
            firstMapped.setColor(0xffe9e9e9); firstMapped.setAlpha(83);
            int firstNative = firstMapped.getColor();
            AppPanel second = new AppPanel(tree.activity);
            ColorDrawable secondNative = new ColorDrawable(0xfff7f7f7);
            second.setBackground(secondNative);
            main(() -> {
                tree.panel.addView(second, new FrameLayout.LayoutParams(300, 700));
                tree.footer.app = second;
            });
            tree.frame();
            check(tree.app.getBackground() == firstMapped && firstMapped.getColor() == firstNative,
                "Replacing a card preserves the last in-place native write before retiring its ownership");
            check(tree.app.getElevation() == 0f && !tree.app.getClipToOutline() && second.getElevation() == 4f,
                "Replacement restores the exact former card decoration before claiming the new panel");
            firstMapped.setColor(0xffededed); firstMapped.setAlpha(91);
            int afterRetirement = firstMapped.getColor();
            tree.frame();
            check(firstMapped.getColor() == afterRetirement, "Retired native panel remains independent of live Footer frames");
            main(() -> tree.footer.app = tree.app);
            tree.frame();
            check(second.getBackground() == secondNative && second.getElevation() == 0f && !second.getClipToOutline(),
                "A to B to A reuse releases B and its original background without stale decoration");
            session.palette(true, false); tree.frame();
            check(tree.app.getBackground() == firstMapped && firstMapped.getColor() == afterRetirement,
                "Reused A captures the latest native baseline instead of a previously mapped pixel");
            session.palette(true, true); tree.frame();
            main(() -> tree.footer.app = null); tree.frame();
            check(tree.app.getBackground() == firstMapped && tree.app.getElevation() == 0f,
                "Clearing the native panel field retires its former card immediately");
            firstMapped.setColor(0xffdedede); int finalNative = firstMapped.getColor();
            call(session.delegate, "disableAll");
            check(tree.app.getBackground() == firstMapped && firstMapped.getColor() == finalNative,
                "Closing after replacement and field clear cannot overwrite a retired panel's later native write");
        }
        System.out.println("PASS20 replaced/cleared native panels: A-B-A, decoration release, same-object writes before/after retirement and close");
    }
    private static final class FailingRestorePanel extends AppPanel {
        boolean failRestore;
        FailingRestorePanel(android.content.Context context) { super(context); }
        @Override public void setBackground(Drawable next) {
            super.setBackground(next);
            if (failRestore) throw new IllegalStateException("Panel background restore-after-write fixture");
        }
    }
    private static void restoredCardReturnsAfterFailure() throws Exception {
        try (Session session = new Session(true)) {
            session.palette(true, true); Tree tree = new Tree(false);
            FailingRestorePanel first = new FailingRestorePanel(tree.activity);
            ColorDrawable nativeFill = new ColorDrawable(0xfff7f7f7); first.setBackground(nativeFill);
            tree.panel.addView(first, new FrameLayout.LayoutParams(300, 580)); tree.footer.app = first;
            tree.attach(); tree.frame();
            check(first.getBackground() != nativeFill, "Failure fixture has a real mapped background to restore");
            Object state = ((List<?>) field(session.owner, "states")).get(0);
            AppPanel second = new AppPanel(tree.activity);
            tree.panel.addView(second, new FrameLayout.LayoutParams(300, 580));
            main(() -> {
                first.failRestore = true; tree.footer.app = second;
                boolean failed = false;
                try { call(session.owner, "refreshCards", state); }
                catch (IllegalStateException expected) { failed = true; }
                check(failed, "A to B reaches actual ledger restoration failure after shadow retirement");
                first.failRestore = false; tree.footer.app = first;
                call(session.owner, "refreshCards", state);
                call(session.owner, "refreshCards", state);
            });
            check(first.getClipToOutline() && first.getElevation() == 4f,
                "A returning after failed retirement acquires a usable shadow rather than reusing a closed one");
            call(session.delegate, "disableAll");
            check(tree.scroll.getOverlay().drawables.isEmpty(), "A-B-A failed retirement closes every retained overlay");
        }
        System.out.println("PASS native A-B-A after ledger restore failure: closed shadow discarded only after successful removal, returning card resumes and closes cleanly");
    }
    private static void shadowRetirementReturnsAfterFailure() throws Exception {
        for (String failure : new String[]{"failRemove", "failRemoveAfterRemove"})
            try (Session session = new Session(true)) {
                session.palette(true, true); Tree tree = new Tree(false); tree.attach();
                Object state = ((List<?>) field(session.owner, "states")).get(0);
                AppPanel second = new AppPanel(tree.activity);
                tree.panel.addView(second, new FrameLayout.LayoutParams(300, 500));
                main(() -> {
                    tree.panel.setVisibility(View.VISIBLE); tree.app.setVisibility(View.VISIBLE);
                    tree.app.layout(0, 0, 300, 500);
                    call(session.owner, "refreshCards", state);
                    Object card = ((List<?>) field(state, "cards")).stream().filter(value -> {
                        try { return ((java.lang.ref.WeakReference<?>) field(value, "view")).get() == tree.app; }
                        catch (Exception error) { throw new AssertionError(error); }
                    }).findFirst().orElseThrow();
                    DeferredCleanup original = (DeferredCleanup) field(card, "shadow");
                    android.view.ViewGroupOverlay overlay = tree.scroll.getOverlay();
                    check(overlay.drawables.contains(original), "Original panel owns an installed shadow before replacement");
                    int count = overlay.drawables.size(), adds = overlay.adds;
                    Field flag = android.view.ViewOverlay.class.getDeclaredField(failure);
                    flag.setBoolean(overlay, true);
                    try {
                        tree.footer.app = second;
                        boolean failed = false;
                        try { call(session.owner, "refreshCards", state); }
                        catch (IllegalStateException expected) { failed = true; }
                        check(failed && !original.cleanupComplete(), "Failed retirement retains exact original shadow debt: " + failure);
                        check(overlay.adds == adds, "Pending removal cannot install a replacement shadow");
                        tree.footer.app = tree.app;
                        failed = false;
                        try { call(session.owner, "refreshCards", state); }
                        catch (IllegalStateException expected) { failed = true; }
                        check(failed && overlay.adds == adds && !original.cleanupComplete(),
                            "Returning A cannot bypass unsettled removal or duplicate its overlay");
                    } finally { flag.setBoolean(overlay, false); }
                    call(session.owner, "refreshCards", state);
                    check(original.cleanupComplete() && !overlay.drawables.contains(original) && overlay.drawables.size() == count,
                        "Returning A retries old removal before installing exactly one usable successor");
                    int resumedAdds = overlay.adds;
                    call(session.owner, "refreshCards", state);
                    check(overlay.adds == resumedAdds && overlay.drawables.size() == count,
                        "Stable refresh reuses the successor after retirement retry");
                });
                call(session.delegate, "disableAll");
                check(tree.scroll.getOverlay().drawables.isEmpty(), "A-B-A after shadow removal failure closes all overlays");
            }
        System.out.println("PASS2 actual Footer A-B-A shadow retirement failures: before/after removal, old debt retained, same-view retry, no duplicate overlay and clean close");
    }
    private static void shadowCleanupDebt() throws Exception {
        for (boolean above : new boolean[]{true, false})
            for (String failure : new String[]{"failRemove", "failRemoveAfterRemove"})
                try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
                    session.values.put(FloatingChatFooterSettings.PANEL_ABOVE.id(), above);
                    session.set(FOOTER, true); session.enabled(FOOTER);
                    Object owner = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
                    Tree tree = new Tree(false); tree.above = above; tree.attach();
                    check(tree.scroll.getOverlay().drawables.size() == 1, "Production footer owns its shadow before close");
                    Field flag = android.view.ViewOverlay.class.getDeclaredField(failure);
                    flag.setBoolean(tree.scroll.getOverlay(), true);
                    try {
                        session.set(FOOTER, false); Handler.drain();
                        check(!(Boolean) call(owner, "cleanupComplete"), "Failed overlay removal retains deferred Footer cleanup debt");
                        check(session.handles().used() > 0, "Failed overlay removal retains its original resource reservation");
                    } finally { flag.setBoolean(tree.scroll.getOverlay(), false); }
                    session.disableAll();
                    check((Boolean) call(owner, "cleanupComplete") && tree.scroll.getOverlay().drawables.isEmpty(),
                        "Explicit registry retry releases exact prior overlay before retiring its Footer generation");
                    check(session.handles().used() == 0, "Overlay retry returns the retained reservation");
                }
        System.out.println("PASS4 actual Footer registry shadow cleanup failures: before/after removal, retained generation/budget and explicit zero-residue retry");
    }
    private static void dispatchLayout(View view) {
        for (var listener : view.layouts) {
            listener.onLayoutChange(view, view.getLeft(), view.getTop(), view.getRight(), view.getBottom(),
                view.getLeft(), view.getTop(), view.getRight(), view.getBottom());
        }
    }
    // Android dispatches child layout before its parent. Each visible shadow samples
    // its own clip and its ancestor clips once per walk of the native card chain.
    private static void abovePanelInputLayouts() throws Exception {
        boolean singlePass = true;
        for (int type : new int[]{2, 3}) try (Session session = new Session(true)) {
            Tree tree = new Tree(false);
            tree.footer.rootInsets(new android.view.WindowInsets(24, 0, 200));
            tree.attach();
            Method switcher = ChatFooter.class.getDeclaredMethod("s2", int.class, boolean.class, int.class);
            main(() -> nativeCall(switcher, tree.footer, new Object[]{type, true, -1}, () -> {
                tree.footer.s2(type, true, -1);
                tree.panel.setVisibility(View.VISIBLE);
                if (type == 2) tree.lazyEmoji().setAlpha(1f);
                else tree.app.setVisibility(View.VISIBLE);
                return null;
            }));
            tree.frame();
            check(tree.panel.getLayoutParams().height == 380, "Open panel respects the IME and input row");
            tree.inputClips = tree.panelClips = tree.panelReads = tree.panelWrites = 0;
            for (int pass = 0; pass < 20; pass++) {
                main(() -> { dispatchLayout(tree.root); dispatchLayout(tree.footer); });
                tree.frame();
            }
            System.out.printf("Above type=%d, 20 layout pairs + pre-draws, input/panel clip reads=%d/%d, panel params reads/writes=%d/%d%n",
                type, tree.inputClips, tree.panelClips, tree.panelReads, tree.panelWrites);
            singlePass &= tree.inputClips == 20 && tree.panelClips == 20 && tree.panelReads <= 20 && tree.panelWrites == 0;
            tree.inputBackgrounds = tree.emojiBackgrounds = tree.appBackgrounds = tree.panelReads = 0;
            for (int pass = 0; pass < 20; pass++) tree.frame();
            int panelBackgrounds = type == 2 ? tree.emojiBackgrounds : tree.appBackgrounds;
            System.out.printf("Above type=%d, 20 pre-draws without layout, input/panel background reads=%d/%d%n",
                type, tree.inputBackgrounds, panelBackgrounds);
            singlePass &= tree.inputBackgrounds == 20 && panelBackgrounds == 20 && tree.panelReads == 0;
            main(() -> {
                tree.input.height = 140;
                tree.footer.rootInsets(new android.view.WindowInsets(24, 0, 180));
                dispatchLayout(tree.root);
                dispatchLayout(tree.footer);
            });
            var margins = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
            check(margins.topMargin == -148 && tree.panel.getLayoutParams().height == 360 && tree.app.p0 == 360,
                "Wrapped input and IME resize synchronously even with unchanged outer bounds");
            tree.panelReads = 0;
            tree.frame();
            singlePass &= tree.panelReads == 0 && tree.panelWrites == 1;
            main(() -> {
                tree.input.height = 100;
                tree.footer.rootInsets(new android.view.WindowInsets(24, 16, 160));
                dispatchLayout(tree.root);
            });
            tree.frame();
            check(margins.topMargin == -124 && margins.bottomMargin == 24 && tree.panel.getLayoutParams().height == 420,
                "Root-only layout, navigation and IME changes use the same final geometry");
            tree.footer.rootInsets(new android.view.WindowInsets(24, 16, 0));
            tree.frame();
            check(tree.panel.getLayoutParams().height == 580 && tree.app.p0 == 580,
                "IME-only change reuses the uncapped native height");
            call(session.delegate, "disableAll");
            check(tree.panel.getParent() == tree.input && tree.app.p0 == 900 && tree.scroll.getOverlay().drawables.isEmpty(),
                "Disabling restores native panel ownership, dimensions and overlays");
        }
        check(singlePass, "Input must not repeat card walks, stable background reads or panel sizing in a single traversal");
    }
    private static void aboveMarginNativeRewrite() throws Exception {
        try (Session session = new Session(true)) {
            Tree tree = new Tree(false); tree.attach(); tree.frame();
            var original = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
            check(original.leftMargin == 12 && original.rightMargin == 12 && original.topMargin == -108 && original.bottomMargin == 8,
                "Measured input row and configured side/gap establish the above-panel geometry");
            var nativeReplacement = new ViewGroup.MarginLayoutParams(300, 100);
            nativeReplacement.leftMargin = 1; nativeReplacement.rightMargin = 2;
            nativeReplacement.topMargin = 3; nativeReplacement.bottomMargin = -320;
            tree.footer.setLayoutParams(nativeReplacement);
            tree.frame();
            check(nativeReplacement.leftMargin == 12 && nativeReplacement.rightMargin == 12 &&
                    nativeReplacement.topMargin == -108 && nativeReplacement.bottomMargin == 8,
                "Native late margins cannot bypass the active geometry when bounds and insets are unchanged");
            call(session.delegate, "disableAll");
            var restored = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
            check(restored.leftMargin == 1 && restored.rightMargin == 2 && restored.topMargin == 3 && restored.bottomMargin == -320,
                "Closing releases all four margins to the latest native values");
        }
        System.out.println("PASS above-panel geometry after a native layout-parameter replacement without another layout");
    }

    private static void followPublishedHeader() throws Exception {
        var fills = com.nice.mm.runtime.host.floating.FloatingChromeFill.INSTANCE;
        for (boolean above : new boolean[]{false, true}) try (Session session = new Session(above)) {
            Tree tree = new Tree(false); tree.above = above; tree.attach();
            Tree peer = new Tree(false); peer.above = above; peer.attach();
            Object owner = new Object(), peerOwner = new Object();
            main(() -> {
                fills.publish(owner, tree.layout, 0xffeedacd);
                fills.publish(peerOwner, peer.layout, 0xffd0e0f0);
            });
            try {
                tree.frame(); peer.frame();
                check(((ColorDrawable) tree.input.getBackground()).getColor() == 0xffeedacd &&
                    ((ColorDrawable) peer.input.getBackground()).getColor() == 0xffd0e0f0,
                    "Each composer draws the exact actual title RGB from its own chat layout");
                main(() -> fills.remove(owner));
                tree.frame(); peer.frame();
                check(tree.input.getBackground() == tree.inputNative &&
                    ((ColorDrawable) peer.input.getBackground()).getColor() == 0xffd0e0f0,
                    "Header close returns the original fill without affecting a peer layout");
            } finally { main(() -> { fills.remove(owner); fills.remove(peerOwner); }); }
        }
        System.out.println("PASS composer exact title fill, both panel modes and isolation across live chat layouts");
    }

    private static final class Viewport {
        final com.tencent.mm.ui.chatting.view.MMChattingListView wrapper;
        final androidx.recyclerview.widget.RecyclerView recycler;
        int paddingWrites, scrolls;
        boolean atBottom = true;

        Viewport(Tree tree) {
            wrapper = new com.tencent.mm.ui.chatting.view.MMChattingListView(tree.activity);
            recycler = new androidx.recyclerview.widget.RecyclerView(tree.activity) {
                @Override public void getLocationInWindow(int[] out) {
                    out[0] = 0; out[1] = Math.round(wrapper.getTranslationY());
                }
                @Override public void setPadding(int l, int t, int r, int b) {
                    super.setPadding(l, t, r, b); paddingWrites++;
                }
                @Override public boolean canScrollVertically(int direction) { return direction > 0 && !atBottom; }
                @Override public void scrollBy(int x, int y) { scrolls++; }
            };
            var content = new com.tencent.mm.pluginsdk.ui.chat.ChattingContent(tree.activity);
            tree.scroll.addView(content, new FrameLayout.LayoutParams(300, 800));
            content.addView(wrapper, new FrameLayout.LayoutParams(300, 800));
            wrapper.addView(recycler, new FrameLayout.LayoutParams(300, 800));
            recycler.height = 800; recycler.setPadding(0, 0, 0, 7); tree.footer.top = 700;
        }
    }

    private static void actualListClearance() throws Exception {
        Object immersive = new Object();
        for (boolean above : new boolean[]{false, true}) {
            for (int cycle = 0; cycle < 20; cycle++) try (Session session = new Session(above)) {
                Tree tree = new Tree(false); Viewport viewport = new Viewport(tree);
                View recycler = viewport.recycler;
                tree.attach(); tree.frame();
                check(recycler.getPaddingBottom() == 107 && viewport.scrolls == 1,
                    "Both modes reserve viewport/card overlap and preserve a list already at its end");
                tree.frame();
                check(viewport.scrolls == 1, "Steady frames do not scroll or feed owned padding into baseline");
                main(() -> com.nice.mm.runtime.host.floating.FloatingListPadding.set(immersive, recycler, 120));
                tree.frame();
                check(recycler.getPaddingBottom() == 127, "Immersive and footer reserve max, not sum");
                main(() -> com.nice.mm.runtime.host.floating.FloatingListPadding.release(immersive, recycler));
                viewport.atBottom = false;
                main(() -> {
                    tree.footer.top = 650;
                    for (var listener : tree.footer.layouts) listener.onLayoutChange(tree.footer, 0, 650, 300, 750, 0, 700, 300, 800);
                });
                check(recycler.getPaddingBottom() == 107, "Child layout does not write padding before the whole viewport is placed");
                tree.frame();
                check(recycler.getPaddingBottom() == 157 && viewport.scrolls == 1,
                    "Pre-draw reserves grown overlap without jumping while reading history");
                tree.footer.top = 820; tree.frame();
                check(recycler.getPaddingBottom() == 7, "No overlap leaves native spacing only");
                call(session.delegate, "disableAll");
                check(recycler.getPaddingBottom() == 7, "Footer closes only its list claim");
            }
        }
        System.out.println("PASS actual footer/list clearance both modes x20: one post-layout sample, steady no-scroll, shared max, reading history and close");
    }

    // A stable viewport with a short list exercises 3180's padding -> bottomSpace -> wrapper Y link.
    // No device timing claim: model just these native inputs around the actual Footer owner.
    private static void listPaddingDoesNotChaseNativeOffset() throws Exception {
        for (boolean above : new boolean[]{true, false}) try (Session session = new Session(above)) {
            Tree tree = new Tree(false);
            Viewport viewport = new Viewport(tree);
            var wrapper = viewport.wrapper;
            var recycler = viewport.recycler;
            tree.attach(); tree.frame();
            check(recycler.getPaddingBottom() == 107, "Closed keyboard reserves 100px above native base");
            int initialWrites = viewport.paddingWrites, initialScrolls = viewport.scrolls;
            int[] pads = new int[8];
            main(() -> tree.footer.setTranslationY(-300));
            for (int i = 0; i < pads.length; i++) {
                // getBottomSpace() at the last visible item and ChattingScrollLayout.c().
                int slack = Math.max(0, 800 - recycler.getPaddingBottom() - 553);
                main(() -> wrapper.setTranslationY(Math.min(0, tree.footer.getTranslationY() + slack)));
                tree.frame(); pads[i] = recycler.getPaddingBottom();
            }
            check(Arrays.stream(pads).allMatch(pad -> pad == 107)
                    && viewport.paddingWrites == initialWrites && viewport.scrolls == initialScrolls,
                "Fixed input and IME must not feed native short-list offset back into padding: " + Arrays.toString(pads));
            check(553 + wrapper.getTranslationY() <= 400, "Native slack remains blank above the floating input");
            // When native scrolling independently adds an offset, preserve that component.
            main(() -> { tree.scroll.b(300, false, 0, 24); wrapper.setTranslationY(-276); });
            tree.frame();
            check(recycler.getPaddingBottom() == 131, "Native inter-translation is not mistaken for padding feedback");
            int afterOffset = viewport.paddingWrites;
            main(() -> wrapper.setTranslationY(-160.25f)); tree.frame();
            check(viewport.paddingWrites == afterOffset, "A fractional native compensation frame cannot rewrite stable padding");
            call(session.delegate, "disableAll");
            check(recycler.getPaddingBottom() == 7, "Closing restores the original native padding");
        }
        System.out.println("PASS physical Footer owner with native short-list feedback model, both panel modes: stable padding, no extra scrolls, independent native offset and restore");
    }

    private static void editorFillFollowsOuterCard() throws Exception {
        for (boolean above : new boolean[]{true, false}) for (int i = 0; i < 20; i++) {
            var tree = new Tree(i % 2 == 0);
            var editor = new LinearLayout(tree.activity);
            editor.setId(0x7f0a1c39); // Native t8/d9e, not the voice button or editor control.
            var nativeFill = new ColorDrawable(0xff1e1e1e);
            editor.setBackground(nativeFill);
            editor.setPadding(3, 5, 7, 11);
            tree.inputBody.addView(editor);
            try (Session session = new Session(above)) {
                tree.attach(); tree.frame();
                Drawable clear = editor.getBackground();
                check(clear != nativeFill && clear.getOpacity() == android.graphics.PixelFormat.TRANSPARENT,
                        "Native inner fill must not paint over the outer rounded card");
                check(tree.input.getBackground() == tree.inputNative && editor.getParent() == tree.inputBody,
                        "Outer fill and native editors keep their identities");
                check(editor.getPaddingLeft() == 3 && editor.getPaddingTop() == 5
                        && editor.getPaddingRight() == 7 && editor.getPaddingBottom() == 11,
                        "Background handoff does not change editor geometry");
                var newer = new ColorDrawable(0xff191919);
                main(() -> editor.setBackground(newer)); // Native C(...) replaces the inner drawable.
                tree.frame(); tree.frame();
                check(editor.getBackground() == clear, "Late native writes reuse one clear renderer");
                if (i % 2 != 0) {
                    main(() -> editor.setBackground(null));
                    tree.frame();
                }
                call(session.delegate, "disableAll");
                check(editor.getBackground() == (i % 2 == 0 ? newer : null),
                        "Closing preserves the most recent native background, including null");
            }
        }
        System.out.println("PASS actual floating input d9e fill: 40 cycles, late native writes, stable marker and restoration");
    }

    public static void main(String[] args) throws Exception {
        abovePanelInputLayouts(); editorFillFollowsOuterCard(); listPaddingDoesNotChaseNativeOffset(); actualListClearance(); inputAndFade(); aboveMarginNativeRewrite(); firstCardColor(); followPublishedHeader(); nativeInPlace(); replacedPanelOwnership(); restoredCardReturnsAfterFailure(); shadowRetirementReturnsAfterFailure(); shadowCleanupDebt(); Handler.drain();
    }
}
