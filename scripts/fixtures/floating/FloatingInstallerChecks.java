package com.nice.mm.runtime;

import android.app.Activity;
import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import androidx.appcompat.widget.ActionBarContainer;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.floating.FloatingExtensionFeature;
import com.nice.mm.runtime.host.HostDomains;
import com.tencent.mm.pluginsdk.ui.chat.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;

/** Actual production installers and owners. Only Android, host and API102 entry bodies are doubles. */
public final class FloatingInstallerChecks {
    private static final String HEADER = "floating_chat_header", FOOTER = "floating_chat_footer";
    static final Map<Executable, XposedInterface.Hooker> hooks = new LinkedHashMap<>();
    private static int attempts, failAt = -1;
    static Executable failedUnhook;
    private static int installerCases, failureCases, recoveryCases;

    private static void check(boolean value, String text) { if (!value) throw new AssertionError(text); }
    @FunctionalInterface private interface Action { void run() throws Throwable; }
    private static void main(Action action) throws Exception {
        Throwable[] failure = {null};
        Looper.onMain(() -> { try { action.run(); } catch (Throwable next) { failure[0] = next; } });
        if (failure[0] instanceof Exception next) throw next;
        if (failure[0] instanceof Error next) throw next;
    }
    private static Object proxy(Class<?> type, InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
    private static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, args) -> {
            if (!method.getName().equals("hook")) throw new AssertionError(method);
            Executable target = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (!operation.getName().equals("intercept")) return builder;
                if (++attempts == failAt) throw new IllegalStateException("native install fixture");
                check(!hooks.containsKey(target), "No duplicate native hook " + target);
                hooks.put(target, (XposedInterface.Hooker) values[0]);
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (target.equals(failedUnhook)) throw new IllegalStateException("native unhook fixture");
                        hooks.remove(target);
                    }
                    if (event.getName().equals("getExecutable")) return target;
                    return null;
                });
            });
        });
    }
    static Object field(Object owner, String name) throws Exception {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try { Field f = type.getDeclaredField(name); f.setAccessible(true); return f.get(owner); }
            catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
    private static Object call(Object owner, String name, Object... args) throws Exception {
        Method found = null;
        for (Method method : owner.getClass().getDeclaredMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            boolean matches = true;
            for (int i = 0; i < args.length; i++) if (args[i] != null && !method.getParameterTypes()[i].isInstance(args[i]) &&
                    !(method.getParameterTypes()[i].isPrimitive() && args[i] instanceof Number)) matches = false;
            if (matches) { check(found == null, "Unambiguous production method " + name); found = method; }
        }
        if (found == null) throw new NoSuchMethodException(name);
        found.setAccessible(true);
        try { return found.invoke(owner, args); }
        catch (InvocationTargetException next) {
            if (next.getCause() instanceof Exception failure) throw failure;
            if (next.getCause() instanceof Error failure) throw failure;
            throw next;
        }
    }
    static Object owner(FeatureContext context, String suffix) throws Exception {
        Object session = field(context, "session"), scope = field(session, "resources");
        for (Object wrapper : (Iterable<?>) field(scope, "resources")) {
            for (Field member : wrapper.getClass().getDeclaredFields()) {
                member.setAccessible(true);
                Object resource = member.get(wrapper);
                if (resource != null && resource.getClass().getName().endsWith(suffix)) return resource;
            }
        }
        throw new AssertionError("Actual installed owner not held in FeatureContext: " + suffix);
    }
    static Object invoke(Method method, Object receiver, Object[] args, Callable<Object> body) throws Throwable {
        return invokeWithArguments(method, receiver, args, ignored -> body.call());
    }
    @FunctionalInterface interface HostBody { Object apply(Object[] arguments) throws Throwable; }
    static Object invokeWithArguments(Method method, Object receiver, Object[] args, HostBody body) throws Throwable {
        XposedInterface.Hooker hook = hooks.get(method);
        check(hook != null, "Exact native target installed " + method);
        int[] calls = {0};
        var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, event, values) -> switch (event.getName()) {
            case "getThisObject" -> receiver;
            case "getArgs" -> Arrays.asList(args);
            case "proceed", "proceedWith" -> {
                check(++calls[0] == 1, "Host executes at most once");
                Object[] actual = values == null || values.length == 0 ? args : (Object[]) values[values.length - 1];
                yield body.apply(actual);
            }
            default -> throw new AssertionError(event);
        });
        return hook.intercept(chain);
    }
    private static List<String> locate(DexQuery query) {
        return List.of(switch (query.id()) {
            case "floating_header.tips_expand" -> "Lcom/tencent/mm/ui/tipsbar/g;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V";
            case "floating_header.tips_fold" -> "Lcom/tencent/mm/ui/tipsbar/j;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V";
            case "floating_header.tips_count" -> "Lcom/tencent/mm/ui/tipsbar/n;->F()I";
            case "floating_footer.refresh" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->C1(I)V";
            case "floating_footer.switch" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->s2(IZI)V";
            case "floating_footer.config" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->Q(IZI)V";
            case "floating_footer.keyboard" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->n2()V";
            case "floating_footer.scroll" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChattingScrollLayout;->b(IZII)V";
            case "floating_footer.fullscreen" -> "Lcom/tencent/mm/pluginsdk/ui/chat/b9;->v()V";
            case "floating_footer.drag" -> "Llv5/f0;->b(III)V";
            default -> throw new AssertionError("Unexpected DEX discovery " + query.id());
        });
    }
    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }
    static final class Session implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        final Map<String, FeatureContext> contexts = new HashMap<>();
        final Application app = new Application();
        Session() throws Exception {
            ((HostCapabilities) field(services, "capabilities")).register(HostDomains.DEX, () -> new DexLocator(
                new HostIdentity("com.tencent.mm", "com.tencent.mm", 3180, 1, getClass().getClassLoader(),
                    List.of(new HostIdentity.Source("floating-fixture.dex", 1, 1))),
                source -> new DexLocator.Backend() {
                    public List<String> methods(DexQuery query) { return locate(query); }
                    public void close() { }
                }, () -> { }, 32));
            for (String id : List.of(HEADER, FOOTER)) registry.register(definition(id), context -> {
                contexts.put(id, context);
                if (id.equals(HEADER)) FloatingExtensionFeature.installHeader(context, app);
                else FloatingExtensionFeature.installFooter(context, app);
            });
        }
        void apply() { registry.apply(values, 3180); }
        void set(String id, boolean enabled) { values.put(definition(id).enabled().id(), enabled); apply(); }
        void enabled(String id) { check("ENABLED".equals(registry.states().get(id)), "Installer enabled " + registry.states() + errors); }
        ResourceBudget handles() throws Exception { return (ResourceBudget) field(services, "handles"); }
        void disableAll() {
            values.put(definition(HEADER).enabled().id(), false); values.put(definition(FOOTER).enabled().id(), false);
            for (int i = 0; i < 20; i++) {
                registry.apply(values, 3180); Handler.drain();
                if (registry.states().values().stream().allMatch("DISABLED"::equals)) return;
            }
            throw new AssertionError("Cleanup did not finish " + registry.states() + errors);
        }
        public void close() throws Exception {
            failAt = -1; failedUnhook = null;
            disableAll(); registry.close(); Handler.drain(); services.close();
            check(hooks.isEmpty() && handles().used() == 0, "All native targets and handle reservations released");
            check(((ResourceBudget) field(services, "ownedHandles")).used() == 0, "Owner and DEX handle reservations released");
            check(((ResourceBudget) field(services, "capabilityLeases")).used() == 0, "DEX lease released");
            check(Handler.pending() == 0, "No queued work survives owner cleanup");
        }
    }

    private static void installedCounts() throws Exception {
        for (String first : List.of(HEADER, FOOTER)) {
            String second = first.equals(HEADER) ? FOOTER : HEADER;
            for (boolean firstClosesFirst : new boolean[]{true, false}) {
                for (int cycle = 0; cycle < 20; cycle++) try (Session session = new Session()) {
                    check(hooks.isEmpty(), "Default-off installs nothing");
                    session.set(first, true); session.enabled(first);
                    check(hooks.size() == (first.equals(HEADER) ? 11 : 13), "Exact single native count");
                    check(session.handles().used(first) == (first.equals(HEADER) ? 13 : 16), "Exact single per-owner handles");
                    check(session.handles().used("floating_surface_sharing") == (first.equals(HEADER) ? 3 : 4)
                            && session.handles().used() == (first.equals(HEADER) ? 16 : 20),
                        "Single owner handles plus exact shared physical handles");
                    session.set(second, true); session.enabled(second);
                    check(hooks.size() == 22, "Combined Header11+Footer13-2shared =22 physical hooks");
                    check(session.handles().used(HEADER) == 13 && session.handles().used(FOOTER) == 16,
                        "Actual production Header13/Footer16 owner handle reservations");
                    check(session.handles().used("floating_surface_sharing") == 5 && session.handles().used() == 34,
                        "Five shared physical handles plus29 owner handles");
                    String closes = firstClosesFirst ? first : second, remains = closes.equals(HEADER) ? FOOTER : HEADER;
                    session.set(closes, false); Handler.drain(); session.set(closes, false);
                    check(hooks.size() == (remains.equals(HEADER) ? 11 : 13), "Closing one owner retains exact other target set");
                    session.enabled(remains);
                    installerCases++;
                }
            }
        }
        System.out.println("PASS actual installers:80 combined two-enable/two-close order cycles; Header11 physical/13 owner+3 shared=16 general handles; Footer13 physical/16 owner+4 shared=20 general handles; combined22 physical/29 owner+5 shared=34 general handles");
    }
    private static void installationFailures() throws Exception {
        for (String id : List.of(HEADER, FOOTER)) for (int failure = 1; failure <= (id.equals(HEADER) ? 11 : 13); failure++) {
            try (Session session = new Session()) {
                attempts = 0; failAt = failure;
                session.set(id, true); failAt = -1;
                check("FAILED".equals(session.registry.states().get(id)) && !session.errors.isEmpty(),
                    "Actual installer rejects failing physical position " + id + ":" + failure);
                session.disableAll();
                check(hooks.isEmpty() && session.handles().used() == 0, "Failed installer rolls back every target/owner");
                failureCases++;
            } finally { failAt = -1; }
        }
        for (String first : List.of(HEADER, FOOTER)) for (int failure = 1; failure <= 22; failure++) {
            try (Session session = new Session()) {
                attempts = 0; failAt = failure;
                session.set(first, true); session.set(first.equals(HEADER) ? FOOTER : HEADER, true); failAt = -1;
                // A failed first owner may be retried by registry.apply when the second flag changes;
                // the exact throwing attempt must still be reported and never leave duplicate targets.
                check(!session.errors.isEmpty(), "Every combined physical position exercised " + failure);
                session.disableAll();
                check(hooks.isEmpty() && session.handles().used() == 0, "Combined failure cleanup zero");
                failureCases++;
            } finally { failAt = -1; }
        }
        System.out.println("PASS68 actual native-install failure positions:24 single +44 two-order combined; all released to zero");
    }
    private static void unhookRetries() throws Exception {
        for (String id : List.of(HEADER, FOOTER)) try (Session session = new Session()) {
            session.set(id, true); session.enabled(id);
            failedUnhook = hooks.keySet().iterator().next();
            session.set(id, false); Handler.drain();
            check(hooks.size() == 1 && session.handles().used() > 0 && "FAILED".equals(session.registry.states().get(id)),
                "Failed unhook remains owned and charged");
            failedUnhook = null; session.disableAll();
            check(hooks.isEmpty() && session.handles().used() == 0, "Explicit close retries same native resource");
            recoveryCases++;
        } finally { failedUnhook = null; }
    }
    private static void headerRestoreRetry() throws Exception {
        try (Session session = new Session()) {
            session.set(HEADER, true); session.enabled(HEADER);
            Object owner = owner(session.contexts.get(HEADER), "FloatingChatHeader");
            Activity activity = new Activity();
            RelativeLayout root = new RelativeLayout(activity);
            ChattingUILayout layout = new ChattingUILayout(activity, null);
            ActionBarContainer header = new ActionBarContainer(activity);
            LinearLayout.LayoutParams original = new LinearLayout.LayoutParams(300, 66);
            original.topMargin = 17; original.leftMargin = 3;
            root.addView(layout, new RelativeLayout.LayoutParams(300, 800)); layout.addView(header, original);
            main(() -> call(owner, "performReparent", layout, header));
            check(header.getParent() == root, "Production performs actual header reparent");
            layout.failNextAdd = true;
            main(() -> ((AutoCloseable) owner).close());
            check(header.getParent() == null && layout.addFailures == 1 && !((DeferredCleanup) owner).cleanupComplete(),
                "First restore add failure keeps exact production owner incomplete");
            main(() -> ((AutoCloseable) owner).close()); Handler.drain();
            check(header.getParent() == layout && header.getLayoutParams() == original && layout.indexOfChild(header) == 0,
                "Actual restoreReparent retries failed add, not only policy predicate");
            recoveryCases++;
        }
        System.out.println("PASS actual header restoreReparent parent.addView failure retains move state and succeeds on next close");
    }
    private static final class FooterTree {
        final Activity activity = new Activity();
        final ChattingUILayout layout = new ChattingUILayout(activity, null);
        final ChattingScrollLayout scroll = new ChattingScrollLayout(activity);
        final ChatFooter footer = new ChatFooter(activity, null);
        final RelativeLayout root = new RelativeLayout(activity);
        final LinearLayout input = new LinearLayout(activity);
        final ChatFooterBottom panel = new ChatFooterBottom(activity);
        final AppPanel app = new AppPanel(activity);
        final View body = new View(activity);
        final LinearLayout.LayoutParams originalPanel = new LinearLayout.LayoutParams(300, 900);
        final int panelId = 121;
        FooterTree() {
            layout.setLayoutParams(new RelativeLayout.LayoutParams(300, 800));
            layout.addView(scroll, new LinearLayout.LayoutParams(300, 800)); scroll.height = 800;
            scroll.addView(footer, new FrameLayout.LayoutParams(300, 100));
            footer.addView(root, new LinearLayout.LayoutParams(300, 100));
            root.addView(input, new RelativeLayout.LayoutParams(300, 100)); input.height = 100;
            View inputRow = new View(activity); inputRow.height = 100;
            input.addView(inputRow, new LinearLayout.LayoutParams(300, 100));
            input.addView(panel, originalPanel); panel.setId(panelId);
            panel.addView(app, new LinearLayout.LayoutParams(300, 900));
            app.addView(body, new FrameLayout.LayoutParams(300, 900)); footer.app = app;
            footer.rootInsets(new android.view.WindowInsets(24, 0, 0));
        }
        void attach() throws Exception {
            Method attached = ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
            main(() -> invoke(attached, footer, new Object[0], () -> null));
        }
    }
    private static void footerRestore() throws Exception {
        for (boolean above : new boolean[]{true, false}) for (int cycle = 0; cycle < 20; cycle++) try (Session session = new Session()) {
            session.values.put(FloatingChatFooterSettings.PANEL_ABOVE.id(), above);
            session.set(FOOTER, true); session.enabled(FOOTER);
            FooterTree tree = new FooterTree(); tree.attach();
            check(session.errors.isEmpty(), "Actual footer attach styling had no isolated runtime errors " + session.errors);
            if (above) {
                check(tree.panel.getParent() == tree.root && tree.panel.getVisibility() == View.GONE,
                    "Above panel actually moved and initially hidden");
                check(tree.app.p0 == 580 && tree.app.W && tree.body.getLayoutParams().height == 580,
                    "Real footer caps AppPanel height and owns both native fields/body geometry");
            } else check(tree.panel.getParent() == tree.input, "Below mode keeps native panel parent");
            session.disableAll();
            check(tree.panel.getParent() == tree.input && tree.panel.getLayoutParams() == tree.originalPanel &&
                    tree.input.indexOfChild(tree.panel) == 1 && tree.panel.getId() == tree.panelId,
                "Native panel exact parent,index,id and original params identity restored");
            check(tree.app.p0 == 900 && !tree.app.W && tree.body.getLayoutParams().height == 900,
                "Native AppPanel portHeight,dirty flag and body height restored");
            check(tree.footer.attaches.isEmpty() && tree.footer.layouts.isEmpty() && tree.footer.getViewTreeObserver().pre.isEmpty(),
                "All footer listeners removed");
            recoveryCases++;
        }
        try (Session session = new Session()) {
            session.set(FOOTER, true); FooterTree tree = new FooterTree(); tree.attach();
            tree.footer.failDetach = true;
            session.set(FOOTER, false); Handler.drain();
            check(session.handles().used(FOOTER) > 0 && !tree.footer.attaches.isEmpty(),
                "Failed native listener cleanup preserves charged owner and exact listeners");
            tree.footer.failDetach = false; session.disableAll();
            check(tree.footer.attaches.isEmpty() && tree.footer.layouts.isEmpty(), "Footer listener close retries exact failed records");
            recoveryCases++;
        }
        System.out.println("PASS40 actual footer above/below attach/close geometries and fields; listener failure retry; native unhook debt/retry");
    }
    private static void footerWrapperRestore() throws Exception {
        for (boolean above : new boolean[]{true, false}) for (boolean hostWrites : new boolean[]{true, false}) {
            for (int cycle = 0; cycle < 20; cycle++) try (Session session = new Session()) {
                session.values.put(FloatingChatFooterSettings.PANEL_ABOVE.id(), above);
                session.set(FOOTER, true); session.enabled(FOOTER);
                FooterTree tree = new FooterTree();
                var wrapper = new com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout(tree.activity);
                int original = 0xff345678, nativeAfter = 0xff654321;
                wrapper.setNavigationBarBackgroundColor(original);
                wrapper.setPadding(3, 41, 5, 30);
                wrapper.addView(tree.layout, tree.layout.getLayoutParams());
                tree.attach();
                check(session.errors.isEmpty(), "Real wrapper present: no isolated footer attach errors " + session.errors);
                check(wrapper.getNavigationBarBackgroundColor() == 0 && wrapper.getPaddingBottom() == 0,
                    "Actual footer suppresses wrapper C navigation color and bottom inset");
                check(wrapper.getPaddingLeft() == 3 && wrapper.getPaddingTop() == 41 && wrapper.getPaddingRight() == 5,
                    "Footer leaves top and side wrapper insets intact");
                check(tree.layout.paint.getAlpha() == 0, "Native ChattingUILayout strip suppressed");
                if (hostWrites) wrapper.setNavigationBarBackgroundColor(nativeAfter);
                session.disableAll();
                check(wrapper.getNavigationBarBackgroundColor() == (hostWrites ? nativeAfter : original),
                    "C compare restoration preserves native later writes or restores original color");
                check(wrapper.getPaddingLeft() == 3 && wrapper.getPaddingTop() == 41 &&
                        wrapper.getPaddingRight() == 5 && wrapper.getPaddingBottom() == 30,
                    "Original wrapper padding restored exactly");
                check(tree.layout.paint.getAlpha() == 255, "Native strip Paint restored");
                recoveryCases++;
            }
        }
        System.out.println("PASS80 actual footer wrapper attach/close: above/below, C field, top inset isolation, native later writes and Paint restore");
    }
    private static void footerNavigationHandoff() throws Exception {
        int nativeColor = 0xff123456, paletteColor = 0xffabcdef;
        for (boolean monetFirst : new boolean[]{true, false}) for (boolean footerClosesFirst : new boolean[]{true, false}) {
            for (int cycle = 0; cycle < 20; cycle++) try (Session session = new Session()) {
                session.set(FOOTER, true); session.enabled(FOOTER);
                FooterTree tree = new FooterTree();
                var wrapper = new com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout(tree.activity);
                wrapper.setNavigationBarBackgroundColor(nativeColor);
                wrapper.addView(tree.layout, tree.layout.getLayoutParams());
                com.nice.mm.runtime.host.monet.FloatingNavigationOwner monet;
                if (monetFirst) {
                    monet = new com.nice.mm.runtime.host.monet.FloatingNavigationOwner(tree.activity, wrapper, nativeColor, paletteColor);
                    tree.attach();
                } else {
                    tree.attach();
                    monet = new com.nice.mm.runtime.host.monet.FloatingNavigationOwner(tree.activity, wrapper, nativeColor, paletteColor);
                }
                check(session.errors.isEmpty() && monet.suspended() && wrapper.getNavigationBarBackgroundColor() == 0,
                    "Actual footer owns native color only after a successful bar handoff");
                if (footerClosesFirst) {
                    session.disableAll();
                    check(!monet.suspended() && wrapper.getNavigationBarBackgroundColor() == paletteColor,
                        "Remaining Monet owner refreshes after footer restoration");
                    monet.stop();
                } else {
                    monet.stop(); session.disableAll();
                }
                check(wrapper.getNavigationBarBackgroundColor() == nativeColor && !monet.suspended(),
                    "Both enable/close orders preserve the native baseline, never a captured palette");
                recoveryCases++;
            }
        }
        for (boolean partial : new boolean[]{false, true}) try (Session session = new Session()) {
            session.set(FOOTER, true); session.enabled(FOOTER);
            FooterTree tree = new FooterTree();
            var wrapper = new com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout(tree.activity);
            wrapper.setNavigationBarBackgroundColor(nativeColor);
            wrapper.addView(tree.layout, tree.layout.getLayoutParams());
            var monet = new com.nice.mm.runtime.host.monet.FloatingNavigationOwner(tree.activity, wrapper, nativeColor, paletteColor);
            monet.failRelease = !partial; monet.failAfterRelease = partial; tree.attach();
            check(monet.suspended() && session.errors.size() == 1 && tree.layout.paint.getAlpha() == 255,
                "Failed bar handoff remains owned without changing native Paint");
            monet.failRelease = false; monet.failAfterRelease = false; tree.attach();
            check(monet.releases == 1 && wrapper.getNavigationBarBackgroundColor() == (partial ? nativeColor : paletteColor) &&
                    tree.layout.paint.getAlpha() == 255,
                "Failed generation cannot recapture partially handed-back colors on a later attach");
            session.disableAll(); monet.stop();
            check(!monet.suspended() && wrapper.getNavigationBarBackgroundColor() == nativeColor,
                "Failed claim cleans up before a new generation may retry");
            session.set(FOOTER, true); session.enabled(FOOTER);
            var next = new com.nice.mm.runtime.host.monet.FloatingNavigationOwner(tree.activity, wrapper, nativeColor, paletteColor);
            tree.attach();
            check(next.suspended() && wrapper.getNavigationBarBackgroundColor() == 0,
                "Fresh generation retries handoff after failed claim cleanup");
            session.disableAll(); next.stop();
            check(wrapper.getNavigationBarBackgroundColor() == nativeColor, "New generation preserves the native baseline");
            recoveryCases++;
        }
        try (Session session = new Session()) {
            session.set(FOOTER, true); session.enabled(FOOTER);
            Object owner = owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            FooterTree tree = new FooterTree();
            var wrapper = new com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout(tree.activity);
            wrapper.setNavigationBarBackgroundColor(nativeColor);
            wrapper.addView(tree.layout, tree.layout.getLayoutParams());
            var monet = new com.nice.mm.runtime.host.monet.FloatingNavigationOwner(tree.activity, wrapper, nativeColor, paletteColor);
            tree.attach();
            Object record = null;
            for (Object next : (Iterable<?>) field(owner, "fields"))
                if (((Field) field(next, "field")).getName().equals("C")) record = next;
            check(record != null, "Actual C recovery record exists");
            Field member = record.getClass().getDeclaredField("field"); member.setAccessible(true);
            Field correct = (Field) member.get(record);
            // Inject an incompatible reflective handle to make the actual C restore fail once.
            member.set(record, AppPanel.class.getDeclaredField("p0"));
            main(() -> ((AutoCloseable) owner).close());
            check(!((DeferredCleanup) owner).cleanupComplete() && monet.suspended() &&
                    wrapper.getNavigationBarBackgroundColor() == 0,
                "Pending native-field restore retains the bar claim instead of refreshing Monet early");
            member.set(record, correct);
            main(() -> ((AutoCloseable) owner).close()); Handler.drain();
            check(((DeferredCleanup) owner).cleanupComplete() && !monet.suspended() &&
                    wrapper.getNavigationBarBackgroundColor() == paletteColor,
                "Exact restore retry completes before remaining Monet owner refreshes");
            monet.stop();
            check(wrapper.getNavigationBarBackgroundColor() == nativeColor, "Final native baseline survives restore failure");
            recoveryCases++;
        }
        System.out.println("PASS83 footer navigation-handoff cases:80 enable/close orders, failed/partial claim isolation with fresh-generation retry, failed C restore retry; explicit Monet owner-contract double");
    }
    public static void main(String[] args) throws Exception {
        check(Looper.myLooper() == null, "Installers run on worker fixture");
        installedCounts(); installationFailures(); unhookRetries(); headerRestoreRetry(); footerRestore(); footerWrapperRestore(); footerNavigationHandoff();
        System.out.println("PASS actual floating installers:cycles=" + installerCases + " installFailures=" + failureCases + " restoreCases=" + recoveryCases);
    }
}
