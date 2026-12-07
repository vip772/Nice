package com.nice.mm.runtime;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.appcompat.widget.ActionBarContainer;
import androidx.appcompat.widget.Toolbar;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FloatingChatHeaderSettings;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import com.nice.mm.runtime.host.monet.MonetColorPolicy;
import com.nice.mm.runtime.host.monet.MonetSurfaceHandoff;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout;
import java.lang.reflect.*;
import java.util.*;

/** Real production installer/owner; Android layout and host bodies are explicitly JVM doubles. */
public final class FloatingHeaderSeparatedChecks {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static Object field(Object owner, String name) throws Exception {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) try {
            Field f = type.getDeclaredField(name); f.setAccessible(true); return f.get(owner);
        } catch (NoSuchFieldException ignored) { }
        throw new NoSuchFieldException(name);
    }
    private static Object call(Object owner, String name, Object... args) throws Exception {
        Method method = Arrays.stream(owner.getClass().getDeclaredMethods())
            .filter(m -> m.getName().equals(name) && m.getParameterCount() == args.length).findFirst().orElseThrow();
        method.setAccessible(true);
        try { return method.invoke(owner, args); } catch (InvocationTargetException error) {
            if (error.getCause() instanceof Exception next) throw next;
            if (error.getCause() instanceof Error next) throw next;
            throw error;
        }
    }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void main(Action action) throws Exception {
        Throwable[] errors = {null};
        Looper.onMain(() -> { try { action.run(); } catch (Throwable error) { errors[0] = error; } });
        if (errors[0] instanceof Exception next) throw next;
        if (errors[0] instanceof Error next) throw next;
    }
    private static final class Session implements AutoCloseable {
        final Object delegate;
        final Object owner;
        Session(String style) throws Exception {
            Class<?> type = Class.forName("com.nice.mm.runtime.FloatingInstallerChecks$Session");
            Constructor<?> constructor = type.getDeclaredConstructor(); constructor.setAccessible(true);
            delegate = constructor.newInstance();
            if (style != null) values().put(FloatingChatHeaderSettings.LAYOUT_STYLE.id(), style);
            call(delegate, "set", "floating_chat_header", true);
            call(delegate, "enabled", "floating_chat_header");
            Method getOwner = FloatingInstallerChecks.class.getDeclaredMethod("owner", FeatureContext.class, String.class);
            getOwner.setAccessible(true);
            owner = getOwner.invoke(null, ((Map<?, ?>) field(delegate, "contexts")).get("floating_chat_header"), "FloatingChatHeader");
        }
        @SuppressWarnings("unchecked") Map<String, Object> values() throws Exception { return (Map<String, Object>) field(delegate, "values"); }
        void style(String value) throws Exception {
            Field style = owner.getClass().getDeclaredField("headerLayoutStyleName"); style.setAccessible(true); style.set(owner, value);
        }
        void apply(Tree tree) throws Exception { main(() -> call(owner, "applyHeaderStyle", tree.layout, tree.header)); }
        Object state(Tree tree) throws Exception { return ((Map<?, ?>) field(owner, "separatedHeaderStates")).get(tree.layout); }
        public void close() throws Exception {
            ((AutoCloseable) delegate).close();
            check(((List<?>) field(delegate, "errors")).isEmpty(), "Header emitted no isolated errors");
        }
    }
    // Shape from retained3180 ss.xml -> bb.xml -> ba.xml/bl.xml; location/measure are explicit doubles.
    private static final class Tree {
        final Activity activity = new Activity();
        final RelativeLayout container = new RelativeLayout(activity);
        final ChattingUILayout layout = new ChattingUILayout(activity, null);
        final ActionBarContainer header = new ActionBarContainer(activity);
        final Toolbar toolbar = new Toolbar(activity);
        final RelativeLayout root = new RelativeLayout(activity);
        View left, title, right;
        final ColorDrawable headerBackground;
        final ColorDrawable toolbarBackground = new ColorDrawable(0xffededed);
        final ColorDrawable rootBackground = new ColorDrawable(0xffececec);
        Tree() { this(0xffeeeeee); }
        Tree(int nativeFill) {
            headerBackground = new ColorDrawable(nativeFill);
            container.addView(layout, new RelativeLayout.LayoutParams(400, 800));
            container.addView(header, new RelativeLayout.LayoutParams(400, 48));
            header.addView(toolbar, new FrameLayout.LayoutParams(400, 48));
            toolbar.addView(root, new ViewGroup.LayoutParams(400, 48));
            for (View view : List.of(header, toolbar, root)) { view.width = 400; view.height = 48; }
            header.setBackground(headerBackground); toolbar.setBackground(toolbarBackground); root.setBackground(rootBackground);
            title = title(); left = left(); right = right();
            root.addView(title, title.getLayoutParams()); root.addView(left, left.getLayoutParams()); root.addView(right, right.getLayoutParams());
        }
        View left() {
            LinearLayout v = new LinearLayout(activity); v.width = 80; v.height = 48;
            v.setLayoutParams(new RelativeLayout.LayoutParams(80, 48));
            LinearLayout up = new LinearLayout(activity); up.setId(0x7f0a0158); up.setClickable(true);
            up.width = 80; up.height = 48;
            ImageView icon = new ImageView(activity); icon.setId(0x7f0a05f7); icon.width = 24; icon.height = 24; icon.left = 12;
            up.addView(icon, new LinearLayout.LayoutParams(24, 24));
            TextView count = new TextView(activity); count.setId(0x7f0a6ec8); count.setText("12"); count.setVisibility(View.GONE);
            up.addView(count, new LinearLayout.LayoutParams(32, 24));
            TextView other = new TextView(activity); other.setId(0x7f0a0001); other.setText("send");
            up.addView(other, new LinearLayout.LayoutParams(24, 48));
            v.addView(up, new LinearLayout.LayoutParams(80, 48)); return v;
        }
        View title() {
            LinearLayout v = new LinearLayout(activity); v.width = 200; v.height = 48; v.left = 100;
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(200, 48); lp.addRule(13); v.setLayoutParams(lp); return v;
        }
        View right() {
            LinearLayout v = new LinearLayout(activity); v.width = 48; v.height = 48; v.left = 352;
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(48, 48); lp.addRule(11); v.setLayoutParams(lp);
            LinearLayout menu = new LinearLayout(activity); menu.width = 48; menu.height = 48; menu.left = 352;
            View action = new View(activity); action.width = 48; action.height = 48; action.left = 352;
            menu.addView(action, new LinearLayout.LayoutParams(48, 48)); v.addView(menu, new LinearLayout.LayoutParams(48, 48)); return v;
        }
        void restore() {
            check(root.getChildCount() == 3, "Decoration removed, only native three children remain");
            check(header.getBackground() == headerBackground && toolbar.getBackground() == toolbarBackground && root.getBackground() == rootBackground,
                "Native header/toolbar/root background identities restored");
            for (View view : List.of(root, left, title, right)) check(view.layouts.isEmpty() && view.attaches.isEmpty(), "Exact native listeners released");
        }
    }
    private static void cards(Object state) throws Exception {
        check(state != null, "Explicit SEPARATED enters the production split branch");
        Object decoration = field(state, "decoration");
        RectF left = (RectF) field(decoration, "leftRect"), title = (RectF) field(decoration, "titleRect"), right = (RectF) field(decoration, "rightRect");
        check(!left.isEmpty() && !title.isEmpty() && !right.isEmpty(), "All three actual production card rectangles are nonempty");
        check(left.right < title.left && title.right < right.left, "Three cards have visible configured component gaps");
        check(Math.abs(title.centerX() - (((View) field(state, "root")).getWidth() / 2f + left.top)) < 0.01f, "Title card remains centered in the actual root");
    }
    private static void defaultsAndTransitions() throws Exception {
        check("INTEGRATED".equals(FloatingChatHeaderSettings.LAYOUT_STYLE.defaultValue()), "Reference-compatible default remains INTEGRATED");
        try (Session session = new Session(null)) {
            Tree tree = new Tree(); session.apply(tree);
            check(session.state(tree) == null && tree.header.getClipToOutline(), "Default one-piece style is intentional");
            session.style("SEPARATED"); session.apply(tree); cards(session.state(tree));
            session.style("INTEGRATED"); session.apply(tree);
            check(session.state(tree) == null && tree.root.getChildCount() == 3 && tree.header.getClipToOutline(), "Separated to integrated removes split layer");
            session.style("SEPARATED"); session.apply(tree); cards(session.state(tree));
            session.style("bad-style"); session.apply(tree);
            check(session.state(tree) == null && tree.header.getClipToOutline(), "Invalid style safely uses integrated fallback");
        }
        System.out.println("PASS actual header default/integrated/separated/invalid style transitions");
    }
    // This explicit JVM ViewGroup does not synthesize Android subtree detach dispatch.
    // Deliver only callbacks actually registered on the native view and its children.
    private static void detached(View view) {
        for (var listener : List.copyOf(view.attaches)) listener.onViewDetachedFromWindow(view);
        if (view instanceof ViewGroup group)
            for (int index = 0; index < group.getChildCount(); index++) detached(group.getChildAt(index));
    }
    private static List<Integer> geometry(View view) {
        return List.of(view.getLeft(), view.getTop(), view.getWidth(), view.getHeight());
    }
    private static void replacements() throws Exception {
        for (String part : List.of("left", "title", "right")) for (int cycle = 0; cycle < 20; cycle++) {
            Tree tree = new Tree();
            Runnable[] late = {null}, retired = {null};
            try (Session session = new Session("SEPARATED")) {
                session.apply(tree); Object before = session.state(tree); cards(before);
                List<Integer> rootGeometry = geometry(tree.root), layoutGeometry = geometry(tree.layout);
                View old = (View) field(tree, part);
                Object oldDecoration = field(before, "decoration");
                float oldCardLeft = ((RectF) field(oldDecoration, part.equals("right") ? "rightRect" : "leftRect")).left;
                View replacement = switch (part) { case "left" -> tree.left(); case "title" -> tree.title(); default -> tree.right(); };
                if (part.equals("left")) replacement.findViewById(0x7f0a05f7).left += 24;
                if (part.equals("right")) ((ViewGroup) ((ViewGroup) replacement).getChildAt(0)).getChildAt(0).left -= 48;
                Field member = Tree.class.getDeclaredField(part); member.setAccessible(true);
                main(() -> {
                    int index = tree.root.indexOfChild(old); tree.root.removeView(old);
                    member.set(tree, replacement);
                    tree.root.addView(replacement, index, replacement.getLayoutParams());
                    detached(old);
                    retired[0] = (Runnable) field(before, "updateRunnable");
                });
                // No applyHeaderStyle, onLayout hook, private update call, or geometry event:
                // registered native detach callbacks must enqueue the actual production rebuild.
                Handler.drain();
                Object after = session.state(tree);
                check(after != null && after != before && field(after, part) == replacement,
                    "Native " + part + " replacement rebuilds through registered detach callbacks without reapply or geometry change");
                check(rootGeometry.equals(geometry(tree.root)) && layoutGeometry.equals(geometry(tree.layout)),
                    "Native replacement preserves root and ChattingUILayout geometry");
                if (!part.equals("title")) {
                    float newCardLeft = ((RectF) field(field(after, "decoration"), part.equals("right") ? "rightRect" : "leftRect")).left;
                    check(newCardLeft == oldCardLeft + (part.equals("left") ? 24f : -48f), "Rendered " + part + " card follows replacement native geometry");
                }
                check(!replacement.layouts.isEmpty() && !replacement.attaches.isEmpty(),
                    "Replacement native " + part + " receives layout and detach observation");
                check(old.layouts.isEmpty() && old.attaches.isEmpty(), "Detached native part has no retained listeners");
                check(tree.root.getChildCount() == 4, "Native part replacement keeps exactly one decoration layer");
                cards(after);
                check(retired[0] != null, "Native detach queued the retired state's actual production update");
                main(retired[0]::run);
                check(session.state(tree) == after && tree.root.getChildCount() == 4,
                    "Late retired-state callback cannot replace the current decoration");
                main(() -> {
                    for (var listener : List.copyOf(replacement.attaches)) listener.onViewAttachedToWindow(replacement);
                    late[0] = (Runnable) field(after, "updateRunnable");
                });
                check(late[0] != null, "Registered native attach callback queues actual production update before close");
            }
            main(late[0]::run);
            tree.restore();
        }
        System.out.println("PASS60 actual registered native left/title/right detach replacements without reapply or outer geometry change; three-card geometry, retired callbacks and close restoration");
    }
    private static void unsupportedRecovery() throws Exception {
        Tree tree = new Tree();
        try (Session session = new Session("SEPARATED")) {
            tree.root.removeView(tree.title); session.apply(tree);
            check(session.state(tree) == null && tree.header.getClipToOutline(), "Unrecognized layout preserves integrated safe fallback");
            tree.root.addView(tree.title, 0, tree.title.getLayoutParams()); session.apply(tree); cards(session.state(tree));
            check(tree.root.getChildCount() == 4, "Supported structure returning installs exactly one split decoration");
            tree.root.removeView(tree.title); session.apply(tree);
            check(session.state(tree) == null && tree.header.getClipToOutline(), "Lost native part retires existing split state and safely falls back");
            check(tree.title.layouts.isEmpty(), "Retired missing title releases its exact listener");
            tree.root.addView(tree.title, 0, tree.title.getLayoutParams()); session.apply(tree); cards(session.state(tree));
        }
        tree.restore();
        System.out.println("PASS actual unsupported split fallback then native structure recovery");
    }
    private static void nativeWritesSurviveClose() throws Exception {
        Tree tree = new Tree();
        ColorDrawable nativeAfter = new ColorDrawable(0xff123456);
        try (Session session = new Session("SEPARATED")) {
            session.apply(tree); cards(session.state(tree));
            tree.header.setBackground(nativeAfter);
        }
        check(tree.header.getBackground() == nativeAfter, "Host background written after split application survives close");
        check(tree.toolbar.getBackground() == tree.toolbarBackground && tree.root.getBackground() == tree.rootBackground,
            "Unchanged sibling background baselines still restore");
        check(tree.root.getChildCount() == 3 && tree.root.layouts.isEmpty(), "Native later write does not retain split layer/listeners");
        System.out.println("PASS separated-header close preserves native later background writes");
    }
    private static void unreadCountPresentation() throws Exception {
        for (int cycle = 0; cycle < 20; cycle++) {
            Tree tree = new Tree();
            TextView count = tree.left.findViewById(0x7f0a6ec8);
            View up = tree.left.findViewById(0x7f0a0158), icon = tree.left.findViewById(0x7f0a05f7);
            View other = ((ViewGroup) up).getChildAt(2);
            float nativeAlpha = cycle % 2 == 0 ? 1f : 0.75f;
            count.setAlpha(nativeAlpha);
            try (Session session = new Session("SEPARATED")) {
                session.apply(tree);
                check(count.getAlpha() == 0f && count.getVisibility() == View.GONE, "Hidden native count is suppressed before its later visible update");
                main(() -> { count.setText("99+"); count.setVisibility(View.VISIBLE); });
                check(count.getAlpha() == 0f && count.getText().toString().equals("99+"), "Late native unread update remains undrawn without losing its content or visibility");
                check(up.isClickable() && up.getAlpha() == 1f && icon.getAlpha() == 1f && other.getAlpha() == 1f,
                    "Exact count isolation preserves native return hit target, arrow and other left text");
                session.style("INTEGRATED"); session.apply(tree);
                check(count.getAlpha() == nativeAlpha && count.getVisibility() == View.VISIBLE && count.getText().toString().equals("99+"),
                    "Integrated transition restores native alpha and retains newer native unread state");
                session.style("SEPARATED"); session.apply(tree);
                check(count.getAlpha() == 0f, "Re-entering split suppresses only exact native count");
                if (cycle % 2 != 0) count.setAlpha(0.4f);
            }
            check(count.getAlpha() == (cycle % 2 == 0 ? nativeAlpha : 0.4f), "Close restores count alpha while preserving a later native alpha write");
            check(count.getVisibility() == View.VISIBLE && count.getText().toString().equals("99+"), "Close never rolls back native unread business state");
            tree.restore();
        }
        System.out.println("PASS20 exact native unread-count split/integrated/re-entry/close cycles, late visibility, native text and alpha preservation; return target untouched");
    }
    // Only the native handoff body is a double. The production handoff/ledger and
    // module snapshot/renderer execute unchanged, including native-original capture.
    private static Object nativeBackgroundOwner(Tree tree) throws Exception {
        Class<?> ownerType = Class.forName("com.nice.mm.runtime.host.monet.MonetSurfaceHandoff$Owner");
        Object owner = Proxy.newProxyInstance(ownerType.getClassLoader(), new Class<?>[]{ownerType}, (p, method, args) -> {
            if (method.getName().equals("releaseBackground")) {
                View view = (View) args[0];
                if (view == tree.header) view.setBackground(tree.headerBackground);
                else if (view == tree.toolbar) view.setBackground(tree.toolbarBackground);
                else if (view == tree.root) view.setBackground(tree.rootBackground);
            }
            return null;
        });
        Method bind = MonetSurfaceHandoff.class.getDeclaredMethod("bind", View.class, ownerType); bind.setAccessible(true);
        for (View view : List.of(tree.header, tree.toolbar, tree.root)) bind.invoke(null, view, owner);
        return owner;
    }
    private static void themedReentry() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            Tree tree = new Tree();
            tree.activity.getResources().getConfiguration().uiMode = dark ? Configuration.UI_MODE_NIGHT_YES : 0;
            Map<String, Object> config = new HashMap<>();
            for (var key : MonetSettings.ALL_SETTINGS) config.put(key.id(), key.defaultValue());
            config.put(MonetSettings.ENABLED.id(), true); config.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            config.put(MonetSettings.SEED.id(), "#007F6E");
            try (Session session = new Session("SEPARATED")) {
                MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"), config);
                int nativeColor = tree.headerBackground.getColor();
                int themed = MonetColorPolicy.map(nativeColor, MonetColorPolicy.Use.BACKGROUND,
                    MonetPalette.custom(0xff007f6e, dark), true, true, true, true);
                Object nativeOwner = nativeBackgroundOwner(tree);
                // Simulate the first-entry native background already themed before floating claims it.
                tree.header.setBackground(new ColorDrawable(themed));
                for (int cycle = 0; cycle < 20; cycle++) {
                    session.apply(tree); Object state = session.state(tree); cards(state);
                    check((Integer) field(state, "surfaceColor") == nativeColor, "Every entry saves native baseline after handoff, even first themed entry");
                    Object decoration = field(state, "decoration");
                    check((Integer) field(decoration, "surfaceColor") == themed, "Every split entry renders current Monet color independently of restored native pixels");
                    var fills = com.nice.mm.runtime.host.floating.FloatingChromeFill.INSTANCE;
                    check(Objects.equals(fills.color(tree.layout), themed), "The consumer receives the actual rendered title fill, including non-default sampled colors");
                    Canvas canvas = new Canvas(); main(() -> call(decoration, "onDraw", canvas));
                    check(Collections.frequency(canvas.fills, themed) == 3, "Production onDraw submits each palette card fill once; exterior shadows never paint its interior");
                    // Native detach/re-entry follows registered listeners; no private refresh call.
                    main(() -> detached(tree.root));
                    check(session.state(tree) == null, "Native detach retires split state");
                    check(tree.header.getBackground() == tree.headerBackground, "Detach returns original native background before re-entry");
                    // Keep explicit handoff owner alive across the entire native entry sequence.
                    check(nativeOwner != null, "Native owner retained during fixture lifecycle");
                }
                Handler.drain();
                session.apply(tree);
                config.put(MonetSettings.SURFACES.id(), false);
                MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"), config);
                session.apply(tree);
                check((Integer) field(field(session.state(tree), "decoration"), "surfaceColor") == nativeColor,
                    "Turning surfaces off uses native baseline, not a previously sampled themed color");
                MonetUiTheme.clear(); session.apply(tree);
                check((Integer) field(field(session.state(tree), "decoration"), "surfaceColor") == nativeColor, "Monet disabled preserves independent floating header");
            } finally { MonetUiTheme.clear(); }
            tree.restore();
        }
        System.out.println("PASS40 first-themed/native-restored split re-entries in light/dark, production draw inputs, surface gate, independent disabled fallback and native restore; no device pixel claim");
    }
    private static void defaultChromeSurface() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            Tree tree = new Tree(dark ? 0xff242424 : 0xffffffff);
            tree.activity.getResources().getConfiguration().uiMode = dark ? Configuration.UI_MODE_NIGHT_YES : 0;
            int composer = dark ? 0xff1e1e1e : 0xfff7f7f7;
            Map<String, Object> config = new HashMap<>();
            for (var key : MonetSettings.ALL_SETTINGS) config.put(key.id(), key.defaultValue());
            config.put(MonetSettings.ENABLED.id(), true); config.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            config.put(MonetSettings.SEED.id(), "#007F6E");
            try (Session session = new Session("SEPARATED")) {
                for (boolean surfaces : new boolean[]{true, false}) {
                    config.put(MonetSettings.SURFACES.id(), surfaces);
                    MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"), config);
                    session.apply(tree);
                    int expected = MonetUiTheme.current(tree.activity).color(MonetPalette.Role.SURFACE, composer);
                    check((Integer) field(field(session.state(tree), "decoration"), "surfaceColor") == expected,
                        "Default split title and native composer use the same surface in light and dark");
                }
            } finally { MonetUiTheme.clear(); }
            tree.restore();
        }
        System.out.println("PASS default light/dark split-header surface matches composer with surfaces on/off and restores native background");
    }

    private static void immersiveChrome() throws Exception {
        for (boolean immersiveFirst : new boolean[]{false, true}) {
            Tree tree = new Tree();
            var restore = new MonetSurfaceHandoff.BackgroundRestore() {
                public boolean rebase(View v, android.graphics.drawable.Drawable before, android.graphics.drawable.Drawable next) { return false; }
                public boolean transparentChrome() { return true; }
            };
            if (immersiveFirst) main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
            try (Session session = new Session("SEPARATED")) {
                session.apply(tree);
                if (!immersiveFirst) main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
                for (int cycle=0; cycle<20; cycle++) {
                    main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
                    session.apply(tree);
                    check((Integer)field(field(session.state(tree),"decoration"),"surfaceColor")==0,
                        "Actual managed immersive chrome must not become an opaque fallback card");
                    main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(tree.header, restore));
                    session.apply(tree);
                    check((Integer)field(field(session.state(tree),"decoration"),"surfaceColor")!=0,
                        "Independent native card fill returns when immersive releases chrome");
                }
            }
            tree.restore();
        }
        View view = new View(new Activity());
        int[] changes={0}; Runnable observer=()->changes[0]++;
        var restore = new MonetSurfaceHandoff.BackgroundRestore() {
            public boolean rebase(View v, android.graphics.drawable.Drawable a, android.graphics.drawable.Drawable b) { return false; }
            public boolean transparentChrome() { return true; }
        };
        try (var lease=MonetSurfaceHandoff.observeBackground(view,observer)) {
            MonetSurfaceHandoff.bindBackgroundRestore(view,restore);
            MonetSurfaceHandoff.bindBackgroundRestore(view,restore);
            check(changes[0]==1 && MonetSurfaceHandoff.transparentChrome(view),"One notification per actual acquisition");
            try { MonetSurfaceHandoff.observeBackground(view,()->{}); throw new AssertionError("duplicate observer"); }
            catch (IllegalStateException expected) { }
            MonetSurfaceHandoff.unbindBackgroundRestore(view,restore);
            check(changes[0]==2 && !MonetSurfaceHandoff.transparentChrome(view),"Release notifies surviving style owner");
        }
        check(view.getTag(0x7e0f4e42)==null,"Observer close returns otherwise idle native tag");
        MonetSurfaceHandoff.bindBackgroundRestore(view,restore);
        MonetSurfaceHandoff.unbindBackgroundRestore(view,restore);
        check(changes[0]==2,"Closed observer cannot be called by later generations");
        System.out.println("PASS managed immersive/header chrome: both orders x20, transparent split draw input, native fill on release, bounded observer refusal/idempotence/close; peer marker and Android bodies are JVM doubles, not ART/pixels");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void logicalImmersiveChrome() throws Exception {
        for (boolean immersiveFirst : new boolean[]{false, true}) {
            Tree tree = new Tree();
            var nativeBackground = tree.header.getBackground();
            Class<?> snapshotType = Class.forName("com.nice.mm.runtime.host.immersive.BackgroundBeautyRuntime$SurfaceSnapshot");
            Constructor<?> snapshotConstructor = snapshotType.getDeclaredConstructor(View.class);
            snapshotConstructor.setAccessible(true);
            Object snapshot = null;
            try (Session session = new Session("SEPARATED")) {
                if (!immersiveFirst) session.apply(tree);
                snapshot = snapshotConstructor.newInstance(tree.header);
                Field applied = snapshotType.getDeclaredField("appliedBackground"); applied.setAccessible(true);
                var marker = new ColorDrawable(0);
                applied.set(snapshot, marker);
                Field registered = snapshotType.getDeclaredField("backgroundRestoreRegistered"); registered.setAccessible(true);
                registered.setBoolean(snapshot, true);
                Field slot = snapshotType.getDeclaredField("slot"); slot.setAccessible(true);
                slot.set(snapshot, Enum.valueOf((Class) slot.getType(), "CHAT"));
                Object activeSnapshot = snapshot;
                main(() -> {
                    tree.header.setBackground(marker);
                    MonetSurfaceHandoff.bindBackgroundRestore(tree.header, (MonetSurfaceHandoff.BackgroundRestore) activeSnapshot);
                });
                for (int cycle = 0; cycle < 20; cycle++) {
                    session.apply(tree);
                    Object state = session.state(tree);
                    Object headerVisual = ((List<?>)field(state, "visualStates")).stream().filter(value -> {
                        try { return field(value, "view") == tree.header; }
                        catch (Exception error) { throw new AssertionError(error); }
                    }).findFirst().orElseThrow();
                    check(field(headerVisual, "background") == nativeBackground,
                        "Split baseline is native logical fill, never an immersive marker");
                    check(tree.header.getBackground() == marker,
                        "Split application preserves physical immersive marker");
                    main(() -> call(session.owner, "removeSeparatedHeader", tree.layout));
                    check(tree.header.getBackground() == marker && MonetSurfaceHandoff.logicalBackground(tree.header) == nativeBackground,
                        "Split disposal restores logical baseline without replacing live marker");
                }
            } finally {
                if (snapshot != null) {
                    Object activeSnapshot = snapshot;
                    main(() -> {
                        MonetSurfaceHandoff.unbindBackgroundRestore(tree.header, (MonetSurfaceHandoff.BackgroundRestore) activeSnapshot);
                        tree.header.setBackground(nativeBackground);
                    });
                }
                tree.restore();
            }
        }
        System.out.println("PASS actual immersive SurfaceSnapshot with split header: both enable orders x20, logical native baseline, physical marker retention and live disposal restore; Android drawing bodies remain JVM doubles");
    }

    private static void nativeStatusChrome() throws Exception {
        for(boolean edge : new boolean[]{false,true}) {
            var wrapper=edge ? new com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout(new Activity())
                : new com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout(new Activity());
            wrapper.i=0xffeeeeee;wrapper.m=0xffdddddd;wrapper.K(24);
            try(Session session=new Session("SEPARATED")) {
                main(()->call(session.owner,"neutralizeWrapper",wrapper));
                check(wrapper.i==0 && wrapper.m==0 && wrapper.n && wrapper.getPaddingTop()==0,"Both native status drawing modes neutralized without a nonexistent getter");
                int writes=wrapper.modeWrites;
                for(int frame=0;frame<20;frame++) {
                    main(()->{wrapper.K(24);call(session.owner,"neutralizeWrapper",wrapper);});
                    check(wrapper.getPaddingTop()==0 && wrapper.modeWrites==writes,"Native inset reapply keeps zero padding with no repeated mode mutation");
                }
                main(()->{wrapper.i=0xffaabbcc;wrapper.m=0xff112233;call(session.owner,"neutralizeWrapper",wrapper);});
                check(wrapper.i==0 && wrapper.m==0,"Late native colors cleared before drawing");
                main(()->call(session.owner,"releaseStatusWrapper",wrapper));
                check(wrapper.i==0xffaabbcc && wrapper.m==0xff112233 && !wrapper.n,"Release restores latest native color/mode");
            }
        }
        System.out.println("PASS exact3180 base/edge status fields, both draw modes, native inset replay x20 without mode toggling, native color rebase and scoped restore; Android bodies JVM doubles, not ART/pixels; sporadic device flicker not uniquely attributed");
    }
    private static void nativeFillWithoutDrawing() throws Exception {
        Tree tree = new Tree(0xffe6dbc8);
        int[] draws = {0};
        ActionBarContainer header = new ActionBarContainer(tree.activity) {
            @Override public void draw(Canvas canvas) { draws[0]++; super.draw(canvas); }
        };
        tree.header.removeView(tree.toolbar);
        tree.container.removeView(tree.header);
        header.addView(tree.toolbar, new FrameLayout.LayoutParams(400, 48));
        tree.container.addView(header, new RelativeLayout.LayoutParams(400, 48));
        header.width = 400; header.height = 48;
        header.setBackground(new ColorDrawable(0));
        MonetSurfaceHandoff.BackgroundRestore restore = new MonetSurfaceHandoff.BackgroundRestore() {
            public boolean rebase(View view, android.graphics.drawable.Drawable previous, android.graphics.drawable.Drawable next) { return false; }
            public android.graphics.drawable.Drawable logicalBackground(View view, android.graphics.drawable.Drawable displayed) { return tree.headerBackground; }
        };
        main(() -> MonetSurfaceHandoff.bindBackgroundRestore(header, restore));
        try (Session session = new Session("SEPARATED")) {
            for (int cycle = 0; cycle < 20; cycle++) {
                main(() -> call(session.owner, "applyHeaderStyle", tree.layout, header));
                check(draws[0] == 0, "Reconciliation reads native logical fill; never draws the live header or allocates a sampling bitmap");
                check((Integer)field(session.state(tree), "surfaceColor") == 0xffe6dbc8,
                    "Header fill comes from the saved native logical ColorDrawable, not a transition marker pixel");
                main(() -> call(session.owner, "removeSeparatedHeader", tree.layout));
            }
        } finally { main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(header, restore)); }
        System.out.println("PASS20 native logical-fill captures through marker without live View.draw or sampling bitmap; supported production call path, not device flicker attribution");
    }

    private static void outerShadowContract() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            Tree tree = new Tree();
            tree.activity.getResources().getConfiguration().uiMode = dark ? Configuration.UI_MODE_NIGHT_YES : 0x10; // Android UI_MODE_NIGHT_NO; fixture omits this constant.
            try (Session session = new Session("SEPARATED")) {
                session.apply(tree);
                Object decoration = field(session.state(tree), "decoration");
                Canvas canvas = new Canvas(); main(() -> call(decoration, "onDraw", canvas));
                check(canvas.shadowDraws == 0, "Header uses the accepted input card's exterior-only soft edges, not a full-card shadow layer");
                long shadows = canvas.draws.stream().filter(d -> d[1] >= 2 && d[1] <= 9).count();
                check(shadows == 24, "Three cards each use the same bounded eight edge layers as the input shadow");
                check(canvas.draws.stream().filter(d -> d[1] >= 2 && d[1] <= 9).allMatch(d -> d[2] == 3),
                    "All three actual rounded card interiors are excluded before any shadow draw");
                check(canvas.clips == 0, "Shadow clip is restored before card fill and stroke");
                check(canvas.draws.stream().skip(24).allMatch(d -> d[2] == 0), "Card fills never inherit the exterior clip");
                Object workspace = field(decoration, "shadowLayers");
                for (int frame = 0; frame < 40; frame++) {
                    session.apply(tree);
                    Canvas stable = new Canvas(); main(() -> call(decoration, "onDraw", stable));
                    check(field(decoration, "shadowLayers") == workspace, "Stable renders retain bounded workspace");
                    check(stable.draws.size() == canvas.draws.size() && stable.shadowDraws == 0, "Stable drawing command count does not grow");
                }
                Canvas failed = new Canvas(); failed.failAtDraw = 0;
                try { main(() -> call(decoration, "onDraw", failed)); throw new AssertionError("expected canvas failure"); }
                catch (IllegalStateException expected) { check(failed.clips == 0, "Canvas failure restores the inherited clip"); }
            }
        }
        System.out.println("PASS header exterior-only shadow: light/dark, 3x8 cached edge layers, rounded interior exclusion, stable 80 frames and Canvas failure unwind; JVM drawing commands, not hardware pixels or search-entry flicker proof");
    }

    private static void firstFrameAdmission() throws Exception {
        for (int round = 0; round < 20; round++) try (Session session = new Session("SEPARATED")) {
            Tree tree = new Tree();
            main(() -> {
                // Launcher-style embedded title: real production code queues its reparent
                // outside pre-draw, not a fixture timer or a fabricated search animation.
                tree.container.removeView(tree.header);
                tree.layout.addView(tree.header, new android.widget.LinearLayout.LayoutParams(400, 48));
                call(session.owner, "trackLayout", tree.layout);
                Object tracker = ((Map<?, ?>) field(session.owner, "layoutTrackers")).get(tree.layout);
                android.view.ViewTreeObserver.OnPreDrawListener first =
                    (android.view.ViewTreeObserver.OnPreDrawListener) field(tracker, "oneShotPreDraw");
                check(first != null && !first.onPreDraw(), "Queued production reparent cannot admit the old native frame");
                check(field(tracker, "oneShotPreDraw") == null && field(tracker, "reparentRunnable") != null,
                    "First listener removed; only the existing one-shot reparent is queued");
                Handler.drain();
                check(tree.header.getParent() == tree.container, "Production reparent reaches its native root");
                call(session.owner, "scheduleReconcile", tree.layout, 1);
                android.view.ViewTreeObserver.OnPreDrawListener splitFrame =
                    (android.view.ViewTreeObserver.OnPreDrawListener) field(tracker, "oneShotPreDraw");
                check(splitFrame != null && !splitFrame.onPreDraw(),
                    "New split decoration waits for Android layout instead of submitting an unlaid-out frame");
                Object state = session.state(tree);
                View layer = (View) field(state, "decorationLayer"), decoration = (View) field(state, "decoration");
                layer.fixtureLayoutComplete(); decoration.fixtureLayoutComplete();
                call(session.owner, "scheduleReconcile", tree.layout, 1);
                android.view.ViewTreeObserver.OnPreDrawListener settled =
                    (android.view.ViewTreeObserver.OnPreDrawListener) field(tracker, "oneShotPreDraw");
                check(settled.onPreDraw(), "Unchanged settled decoration admits drawing immediately");
                check(field(tracker, "oneShotPreDraw") == null && field(tracker, "reparentRunnable") == null,
                    "No steady-state draw cancellation or retry listener");
            });
        }
        System.out.println("PASS20 production pre-draw admission: queued reparent/new decoration withheld, settled frame admitted and one-shot cleanup; Android layout-flag doubles, not search-device root-cause evidence");
    }
    private static int backgroundColor(View view) {
        if (view.getBackground() instanceof ColorDrawable color) return color.getColor();
        if (view.getBackground() instanceof android.graphics.drawable.GradientDrawable gradient)
            return gradient.getColor().getDefaultColor();
        throw new AssertionError("Expected inspectable header fill: " + view.getBackground());
    }

    private static Map<String, Object> customSurfaceConfig(boolean surfaces, String seed) {
        Map<String, Object> config = new HashMap<>();
        for (var key : MonetSettings.ALL_SETTINGS) config.put(key.id(), key.defaultValue());
        config.put(MonetSettings.ENABLED.id(), true);
        config.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        config.put(MonetSettings.SEED.id(), seed);
        config.put(MonetSettings.SURFACES.id(), surfaces);
        return config;
    }

    private static void integratedHeaderNeutralSurface() throws Exception {
        final int nativeNeutral = 0xffeeeeee;
        Tree tree = new Tree(nativeNeutral);
        try (Session session = new Session("INTEGRATED")) {
            for (boolean surfaces : new boolean[]{true, false}) {
                Map<String, Object> config = customSurfaceConfig(surfaces, "#007F6E");
                MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"), config);
                int expected = surfaces
                    ? MonetUiTheme.current(tree.activity).nativeBackgroundColor(nativeNeutral)
                    : 0xfff7f7f7;
                session.apply(tree);
                check(backgroundColor(tree.header) == expected,
                    "Integrated neutral #EEEEEE header uses Monet mapped native BACKGROUND/SURFACE when enabled and light Nice fallback when disabled");
                var cached = tree.header.getBackground();
                for (int cycle = 0; cycle < 10; cycle++) {
                    MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"), config);
                    session.apply(tree);
                    check(tree.header.getBackground() == cached && backgroundColor(tree.header) == expected,
                        "Repeated equal theme publication reuses the cached fill and retains original source-role mapping");
                }
            }
            Map<String, Object> changed = customSurfaceConfig(true, "#9C4141");
            MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"), changed);
            int expectedChanged = MonetUiTheme.current(tree.activity).nativeBackgroundColor(nativeNeutral);
            session.apply(tree);
            check(backgroundColor(tree.header) == expectedChanged,
                "Theme change remaps the saved #EEEEEE native source instead of recoloring the prior generated fill");
            for (int cycle = 0; cycle < 10; cycle++) {
                session.apply(tree);
                check(backgroundColor(tree.header) == expectedChanged,
                    "Theme reapply remains stable after source-role capture");
            }

            tree.activity.getResources().getConfiguration().uiMode = Configuration.UI_MODE_NIGHT_YES;
            session.apply(tree);
            tree.activity.getResources().getConfiguration().uiMode = Configuration.UI_MODE_NIGHT_NO;
            session.apply(tree);
            check(backgroundColor(tree.header) == expectedChanged,
                "Light-to-dark-to-light retains the original neutral source for theme mapping");

            Tree custom = new Tree(0xffc04010);
            var customBackground = custom.header.getBackground();
            session.apply(custom);
            check(custom.header.getBackground() == customBackground && backgroundColor(custom.header) == 0xffc04010,
                "Non-neutral native ColorDrawable remains untouched");
            Tree drawable = new Tree();
            var supplied = new android.graphics.drawable.GradientDrawable();
            supplied.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            supplied.setColor(0xffefcdab);
            drawable.header.setBackground(supplied);
            session.apply(drawable);
            check(drawable.header.getBackground() == supplied,
                "Caller-supplied non-ColorDrawable background remains untouched");
        } finally { MonetUiTheme.clear(); }
        tree.restore();
        System.out.println("PASS integrated neutral #EEEEEE surface mapping on/off, repeated theme cache reuse, changed-theme source-role remap and custom fill preservation");
    }

    private static Object callOnMain(Object owner, String name, Object... args) throws Exception {
        Object[] result = {null};
        main(() -> result[0] = call(owner, name, args));
        return result[0];
    }

    private static LinearLayout announcementCard(Tree tree, int background) {
        LinearLayout card = new LinearLayout(tree.activity);
        card.setId(0x7f0a0f6a); card.width = 360; card.height = 56;
        card.setBackground(new ColorDrawable(background));
        LinearLayout row = new LinearLayout(tree.activity);
        ImageView icon = new ImageView(tree.activity); icon.setId(0x7f0a021c);
        TextView text = new TextView(tree.activity); text.setId(0x7f0a021a); text.setText("group announcement");
        row.addView(icon, new LinearLayout.LayoutParams(24, 24));
        row.addView(text, new LinearLayout.LayoutParams(240, 48));
        card.addView(row, new LinearLayout.LayoutParams(360, 56));
        tree.container.addView(card, new RelativeLayout.LayoutParams(360, 56));
        return card;
    }

    private static MonetSurfaceHandoff.BackgroundRestore transparentChrome() {
        return new MonetSurfaceHandoff.BackgroundRestore() {
            public boolean rebase(View v, android.graphics.drawable.Drawable before, android.graphics.drawable.Drawable next) { return false; }
            public boolean transparentChrome() { return true; }
        };
    }

    // Native3180 s3 -> hyi(afn/a07) -> m98 -> xr(bce) and xq's independent b75 line.
    private static LinearLayout nativeAnnouncement(Activity activity, boolean legacy) {
        LinearLayout root = new LinearLayout(activity);
        root.setId(0x7f0a0f6a); root.setOrientation(LinearLayout.VERTICAL); root.width = 360; root.height = 56;
        root.setBackground(legacy ? new ColorDrawable(0xffededed) : nativeShape(0xffffffff));
        LinearLayout line = new LinearLayout(activity); line.setOrientation(LinearLayout.HORIZONTAL);
        line.width = 360; line.height = 56;
        if (legacy) line.setBackground(nativeShape(0xfff7f7f7));
        LinearLayout content = new LinearLayout(activity); content.setOrientation(LinearLayout.HORIZONTAL);
        ImageView icon = new ImageView(activity); icon.setId(0x7f0a021c);
        TextView text = new TextView(activity); text.setId(0x7f0a021a); text.setText("fixture notice");
        content.addView(icon, new LinearLayout.LayoutParams(24, 24));
        content.addView(text, new LinearLayout.LayoutParams(240, 48));
        line.addView(content, new LinearLayout.LayoutParams(300, 56));
        ImageView arrow = new ImageView(activity); arrow.setId(0x7f0a5ac8);
        line.addView(arrow, new LinearLayout.LayoutParams(10, 20));
        root.addView(line, new LinearLayout.LayoutParams(360, 56));
        if (legacy) {
            View divider = new View(activity); divider.setBackground(new ColorDrawable(0x1a000000));
            root.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        return root;
    }

    private static android.graphics.drawable.GradientDrawable nativeShape(int color) {
        var drawable = new android.graphics.drawable.GradientDrawable(); drawable.setColor(color); return drawable;
    }

    private static void announcementNativeLayers() throws Exception {
        for (boolean surfaces : new boolean[]{false, true}) for (int night : new int[]{Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES}) {
            Tree tree = new Tree(); tree.activity.getResources().getConfiguration().uiMode = night;
            var group = new com.tencent.mm.ui.tipsbar.ChatTipsBarGroup(tree.activity, null);
            group.width = 360; group.height = 80;
            FrameLayout shell = new FrameLayout(tree.activity);
            RelativeLayout body = new RelativeLayout(tree.activity); body.setId(0x7f0a3ee3); body.width = 360; body.height = 80;
            body.setBackground(nativeShape(0xffededed));
            var recycler = new com.tencent.mm.view.recyclerview.MaxHeightWxRecyclerView(tree.activity);
            recycler.setId(0x7f0a5c00); recycler.width = 360; recycler.height = 56;
            LinearLayout row = nativeAnnouncement(tree.activity, false);
            LinearLayout warning = new LinearLayout(tree.activity); var semantic = nativeShape(0xffffdddd); warning.setBackground(semantic);
            recycler.addView(row, new ViewGroup.LayoutParams(360, 56));
            recycler.addView(warning, new ViewGroup.LayoutParams(360, 56));
            body.addView(recycler, new RelativeLayout.LayoutParams(360, 56));
            shell.addView(body, new FrameLayout.LayoutParams(360, 80));
            group.addView(shell, new FrameLayout.LayoutParams(360, 80));
            tree.layout.addView(group, new RelativeLayout.LayoutParams(360, 80));
            android.graphics.drawable.Drawable lastNative = body.getBackground();
            try (Session session = new Session("INTEGRATED")) {
                MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"), customSurfaceConfig(surfaces, "#007F6E"));
                callOnMain(session.owner, "trackLayout", tree.layout);
                callOnMain(session.owner, "registerTipsGroupOwnership", tree.layout, group);
                callOnMain(session.owner, "applyTipsBarCardStyle", group);
                callOnMain(session.owner, "applyPinnedTipsBarLayout", group);
                int expected = surfaces ? MonetUiTheme.current(tree.activity).nativeBackgroundColor(0xffededed)
                    : night == Configuration.UI_MODE_NIGHT_YES ? 0xff1e1e1e : 0xfff7f7f7;
                check(backgroundColor(body) == expected,
                    "Native s3 hyi gray fill is normalized behind the verified xr announcement row");
                check(warning.getBackground() == semantic, "Other Tips retain their independent semantic fill");
                for (int cycle = 0; cycle < 20; cycle++) {
                    // Native c() writes afn; native d() writes a07 before the already-installed g/j callbacks.
                    lastNative = cycle % 2 == 0 ? nativeShape(0xffededed) : new ColorDrawable(0xffededed);
                    body.setBackground(lastNative);
                    callOnMain(session.owner, "onTipsAnimationFrame", group);
                    check(backgroundColor(body) == expected, "Existing animation callback repairs the native c/d late fill");
                    var stable = body.getBackground();
                    callOnMain(session.owner, "onTipsAnimationFrame", group);
                    check(body.getBackground() == stable, "Unchanged animation frame keeps the same generated background");
                }
                MonetSurfaceHandoff.BackgroundRestore transparent = transparentChrome();
                main(() -> MonetSurfaceHandoff.bindBackgroundRestore(group, transparent));
                callOnMain(session.owner, "applyTipsBarCardStyle", group);
                callOnMain(session.owner, "applyPinnedTipsBarLayout", group);
                check(backgroundColor(body) == 0 && backgroundColor(row) == 0,
                    "Exact hyi and xr layers both preserve managed transparency");
                main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(group, transparent));
                callOnMain(session.owner, "applyTipsBarCardStyle", group);
                callOnMain(session.owner, "applyPinnedTipsBarLayout", group);
                check(backgroundColor(body) == expected, "Ending managed transparency remaps the saved native hyi fill");
                recycler.removeView(row);
                var nativeAfterReplacement = new ColorDrawable(0xffededed); body.setBackground(nativeAfterReplacement);
                callOnMain(session.owner, "onTipsAnimationFrame", group);
                check(body.getBackground() == nativeAfterReplacement,
                    "A cached announcement moved out of its recycler cannot authorize later background writes");
                lastNative = nativeAfterReplacement;
                check(warning.getBackground() == semantic, "Native mode changes and transparency preserve warning color");
            } finally { MonetUiTheme.clear(); }
            check(body.getBackground() == lastNative, "Closing preserves the latest native hyi background identity");
            tree.restore();
        }
        System.out.println("PASS native3180 s3/hyi/xr layered fills, light/dark Monet, 80 native mode overwrites, stable frames, row replacement and close restoration");
    }

    private static void announcementLegacyLayers() throws Exception {
        Tree tree = new Tree(); LinearLayout card = nativeAnnouncement(tree.activity, true);
        LinearLayout line = (LinearLayout) card.getChildAt(0); View divider = card.getChildAt(1);
        var originalRoot = card.getBackground(); var originalLine = line.getBackground(); var originalDivider = divider.getBackground();
        View icon = card.findViewById(0x7f0a021c), text = card.findViewById(0x7f0a021a), arrow = card.findViewById(0x7f0a5ac8);
        tree.container.addView(card, new RelativeLayout.LayoutParams(360, 57));
        try (Session session = new Session("INTEGRATED")) {
            for (boolean surfaces : new boolean[]{false, true}) {
                MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"), customSurfaceConfig(surfaces, "#007F6E"));
                callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card);
                int expected = surfaces ? MonetUiTheme.current(tree.activity).nativeBackgroundColor(0xfff7f7f7) : 0xfff7f7f7;
                check(backgroundColor(line) == expected, "Verified xq b75 inner line follows its native neutral surface role");
                check(divider.getBackground() == originalDivider, "Opaque xq retains its native separator");
                MonetSurfaceHandoff.BackgroundRestore transparent = transparentChrome();
                main(() -> MonetSurfaceHandoff.bindBackgroundRestore(card, transparent));
                callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card);
                check(backgroundColor(card) == 0 && backgroundColor(line) == 0 && divider.getBackground() == null,
                    "Transparent xq clears both independent fill layers and the exact neutral separator");
                main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(card, transparent));
                callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card);
                check(backgroundColor(line) == expected && divider.getBackground() == originalDivider,
                    "Ending xq transparency restores the native separator and maps the saved line fill");
            }
            var semantic = nativeShape(0xffffbb00); line.setBackground(semantic);
            callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card);
            check(line.getBackground() == semantic, "An explicit non-neutral line is preserved");
            line.setBackground(originalLine);
            arrow.setId(0x7f0a0002);
            callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card);
            check(line.getBackground() == originalLine, "Unknown inner hierarchy cannot authorize descendant styling");
            arrow.setId(0x7f0a5ac8);
            check(card.findViewById(0x7f0a021c) == icon && card.findViewById(0x7f0a021a) == text &&
                    card.findViewById(0x7f0a5ac8) == arrow,
                "Native icon, text and arrow identities survive every layer change");
        } finally { MonetUiTheme.clear(); }
        check(card.getBackground() == originalRoot && line.getBackground() == originalLine && divider.getBackground() == originalDivider,
            "Closing restores both original xq fills and separator identities");
        tree.restore();
        System.out.println("PASS native3180 xq/b75/neutral-divider transparency, theme pairing, exact hierarchy gate, semantic preservation and close restoration");
    }

    private static void announcementSurfaceAndShadow() throws Exception {
        Tree tree = new Tree();
        LinearLayout card = announcementCard(tree, 0xffededed);
        ColorDrawable original = (ColorDrawable) card.getBackground();
        View.OnClickListener click = ignored -> { };
        card.setOnClickListener(click);
        ImageView nativeIcon = card.findViewById(0x7f0a021c);
        TextView nativeText = card.findViewById(0x7f0a021a);
        try (Session session = new Session("INTEGRATED")) {
            Map<String, Object> config = customSurfaceConfig(true, "#007F6E");
            MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"), config);
            boolean transparent = (Boolean) callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card);
            int expected = MonetUiTheme.current(tree.activity).nativeBackgroundColor(0xffededed);
            check(!transparent && backgroundColor(card) == expected,
                "Only verified bkd announcement neutral maps from #EDEDED through the enabled Monet surface role");
            check(tree.header.getBackground() == tree.headerBackground,
                "Announcement surface mapping does not recolor unrelated native header chrome");

            for (boolean surfaces : new boolean[]{false, true}) {
                MonetUiTheme.configure((android.app.Application) field(session.delegate, "app"),
                    customSurfaceConfig(surfaces, "#007F6E"));
                for (int night : new int[]{Configuration.UI_MODE_NIGHT_YES, Configuration.UI_MODE_NIGHT_NO}) {
                    tree.activity.getResources().getConfiguration().uiMode = night;
                    callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card);
                    int mapped = surfaces ? MonetUiTheme.current(tree.activity).nativeBackgroundColor(0xffededed)
                        : night == Configuration.UI_MODE_NIGHT_YES ? 0xff1e1e1e : 0xfff7f7f7;
                    check(backgroundColor(card) == mapped, "Announcement maps its saved neutral source across light/dark and surface settings");
                    var fill = card.getBackground();
                    callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card);
                    check(card.getBackground() == fill, "Equal announcement reapplication reuses the generated fill");
                }
            }
            LinearLayout ordinary = new LinearLayout(tree.activity);
            ColorDrawable ordinaryFill = new ColorDrawable(0xffededed); ordinary.setBackground(ordinaryFill);
            callOnMain(session.owner, "applyCardStyle", ordinary, false, false);
            check(ordinary.getBackground() == ordinaryFill, "Ordinary neutral widgets retain the existing native fill rule");
            LinearLayout semantic = announcementCard(tree, 0xffffbb00);
            var semanticFill = semantic.getBackground();
            callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, semantic);
            check(semantic.getBackground() == semanticFill, "Announcement semantic yellow is not normalized as a neutral surface");
            check(card.findViewById(0x7f0a021c) == nativeIcon && card.findViewById(0x7f0a021a) == nativeText &&
                    nativeText.getText().toString().equals("group announcement") && card.mListenerInfo.mOnClickListener == click,
                "Announcement styling preserves native icon/text identities and click listener");
            MonetSurfaceHandoff.BackgroundRestore noticeRestore = transparentChrome();
            main(() -> MonetSurfaceHandoff.bindBackgroundRestore(card, noticeRestore));
            check((Boolean) callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card),
                "Transparent announcement handoff is read from the exact native card");
            callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, card, true, 56);
            List<?> slots = (List<?>) field(session.owner, "headerVisualSlots");
            check(slots.size() == 1 && tree.container.getOverlay().drawables.size() == 1,
                "A transparent announcement owns one exterior-only visual slot");
            ViewOutlineProvider outline = card.getOutlineProvider();
            android.graphics.Outline nativeOutline = new android.graphics.Outline();
            outline.getOutline(card, nativeOutline);
            check(nativeOutline.getAlpha() == 0f && card.getClipToOutline() && card.getElevation() == 4f,
                "Externalized announcement shadow suppresses platform projection while preserving rounded clipping/elevation");

            MonetSurfaceHandoff.BackgroundRestore headerRestore = transparentChrome();
            main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, headerRestore));
            session.apply(tree);
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 2,
                "A transparent title and announcement coexist within the same shared visual-slot budget");
            session.style("SEPARATED"); session.apply(tree);
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 2 &&
                    tree.container.getOverlay().drawables.size() == 1,
                "Switching title to separated mode retires only its own shadow and preserves the announcement owner");
            session.style("INTEGRATED"); session.apply(tree);
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 2 &&
                    tree.container.getOverlay().drawables.size() == 2,
                "Switching title back restores its shadow without replacing the announcement slot");

            main(() -> {
                MonetSurfaceHandoff.unbindBackgroundRestore(card, noticeRestore);
                callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, card);
                callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, card, false, 56);
            });
            android.graphics.Outline restoredOutline = new android.graphics.Outline();
            card.getOutlineProvider().getOutline(card, restoredOutline);
            check(restoredOutline.getAlpha() == 1f && tree.container.getOverlay().drawables.size() == 1 &&
                    ((List<?>) field(session.owner, "headerVisualSlots")).size() == 1,
                "Ending the transparent announcement handoff restores native platform shadow and releases only its slot");
            main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(tree.header, headerRestore));
        } finally { MonetUiTheme.clear(); }
        check(card.getBackground() == original && tree.container.getOverlay().drawables.isEmpty(),
            "Closing the floating owner restores native announcement fill and removes all owned shadows");
        tree.restore();
        System.out.println("PASS announcement xq/xr surface map, transparent exterior shadow, title coexistence, handoff restore and cleanup");
    }

    private static void announcementTipGroupAndCapacity() throws Exception {
        Tree tree = new Tree();
        com.tencent.mm.ui.tipsbar.ChatTipsBarGroup group =
            new com.tencent.mm.ui.tipsbar.ChatTipsBarGroup(tree.activity, null);
        group.width = 360; group.height = 220; group.setBackground(new ColorDrawable(0x00000000));
        RelativeLayout body = new RelativeLayout(tree.activity); body.width = 360; body.height = 220;
        com.tencent.mm.view.recyclerview.MaxHeightWxRecyclerView recycler =
            new com.tencent.mm.view.recyclerview.MaxHeightWxRecyclerView(tree.activity);
        recycler.setId(0x7f0a0001); recycler.width = 360; recycler.height = 80;
        LinearLayout row = announcementCardDetached(tree.activity, 0xffededed);
        recycler.addView(row, new ViewGroup.LayoutParams(360, 56));
        body.addView(recycler, new RelativeLayout.LayoutParams(360, 80));
        group.addView(body, new FrameLayout.LayoutParams(360, 220));
        tree.layout.addView(group, new RelativeLayout.LayoutParams(360, 220));
        MonetSurfaceHandoff.BackgroundRestore groupRestore = transparentChrome();
        main(() -> MonetSurfaceHandoff.bindBackgroundRestore(group, groupRestore));
        try (Session session = new Session("INTEGRATED")) {
            main(() -> callOnMain(session.owner, "applyTipsBarCardStyle", group));
            ViewOutlineProvider outline = group.getOutlineProvider();
            android.graphics.Outline value = new android.graphics.Outline();
            outline.getOutline(group, value);
            check(value.getAlpha() == 0f,
                "Transparent verified announcement suppresses the native Tips-group platform shadow");
            main(() -> callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, group, true, 72));
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 1,
                "ChatTipsBarGroup containing the verified announcement uses an exterior shadow slot");
            tree.activity.getResources().getConfiguration().uiMode = Configuration.UI_MODE_NIGHT_YES;
            callOnMain(session.owner, "applyTipsBarCardStyle", group);
            callOnMain(session.owner, "applyPinnedTipsBarLayout", group);
            check(backgroundColor(group) == 0 && backgroundColor(body) == 0 && backgroundColor(row) == 0,
                "Dark-mode Tips group, hyi shell and announcement row retain the transparent handoff");
            tree.activity.getResources().getConfiguration().uiMode = Configuration.UI_MODE_NIGHT_NO;
            callOnMain(session.owner, "setTipsBarCardOutline", group, 18);
            Object drawable = tree.layout.getOverlay().drawables.iterator().next();
            RectF rect = (RectF) field(drawable, "cardRect");
            check(rect.height() == 18f,
                "Announcement shadow follows the group's live folded outline height");
            recycler.removeView(row);
            callOnMain(session.owner, "runReconciliation", tree.layout, 0);
            check(tree.layout.getOverlay().drawables.isEmpty() &&
                    ((List<?>) field(session.owner, "headerVisualSlots")).isEmpty(),
                "Removing the actual verified row retires the announcement shadow in the existing reconciliation event");
            android.graphics.Outline withoutRow = new android.graphics.Outline();
            group.getOutlineProvider().getOutline(group, withoutRow);
            check(withoutRow.getAlpha() == 1f, "Removing the announcement row restores platform projection");
            recycler.addView(row, new ViewGroup.LayoutParams(360, 56));
            callOnMain(session.owner, "applyTipsBarCardStyle", group);
            callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, group, true, 72);
            main(() -> {
                MonetSurfaceHandoff.unbindBackgroundRestore(group, groupRestore);
                callOnMain(session.owner, "applyTipsBarCardStyle", group);
                callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, group, false, 72);
            });
            android.graphics.Outline restored = new android.graphics.Outline();
            group.getOutlineProvider().getOutline(group, restored);
            check(restored.getAlpha() == 1f && tree.layout.getOverlay().drawables.isEmpty() &&
                    ((List<?>) field(session.owner, "headerVisualSlots")).isEmpty(),
                "Ending the transparent Tips-group handoff restores platform outline and releases its shadow");
        }

        Tree capacityTree = new Tree();
        try (Session session = new Session("INTEGRATED")) {
            MonetSurfaceHandoff.BackgroundRestore headerRestore = transparentChrome();
            main(() -> MonetSurfaceHandoff.bindBackgroundRestore(capacityTree.header, headerRestore));
            session.apply(capacityTree);
            List<LinearLayout> cards = new ArrayList<>();
            List<MonetSurfaceHandoff.BackgroundRestore> restores = new ArrayList<>();
            for (int index = 0; index < 31; index++) {
                LinearLayout notice = announcementCard(capacityTree, 0xffededed); cards.add(notice);
                MonetSurfaceHandoff.BackgroundRestore restore = transparentChrome(); restores.add(restore);
                main(() -> MonetSurfaceHandoff.bindBackgroundRestore(notice, restore));
                callOnMain(session.owner, "applyAnnouncementCardStyle", capacityTree.layout, notice);
                callOnMain(session.owner, "updateAnnouncementShadow", capacityTree.layout, notice, true, 56);
            }
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 32,
                "Announcement claims share the existing integrated/separated 32-slot cap");
            LinearLayout overflow = announcementCard(capacityTree, 0xffededed);
            ColorDrawable nativeFill = (ColorDrawable) overflow.getBackground();
            MonetSurfaceHandoff.BackgroundRestore overflowRestore = transparentChrome();
            main(() -> MonetSurfaceHandoff.bindBackgroundRestore(overflow, overflowRestore));
            try {
                callOnMain(session.owner, "applyAnnouncementCardStyle", capacityTree.layout, overflow);
                throw new AssertionError("33rd shared visual slot must be rejected");
            } catch (IllegalStateException failure) {
                check(overflow.getBackground() == nativeFill && !overflow.getClipToOutline(),
                    "Capacity rejection occurs before announcement fill/outline mutations and restores no partial visual");
            }
            Object noticeSlot = ((List<?>) field(session.owner, "headerVisualSlots")).get(1);
            cards.get(0).setVisibility(View.GONE);
            capacityTree.container.getOverlay().failRemove = true;
            try { callOnMain(session.owner, "runReconciliation", capacityTree.layout, 0); throw new AssertionError("remove debt must be retained"); }
            catch (IllegalStateException expected) {
                check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 32 && (Boolean) field(noticeSlot, "retiring"),
                    "Failed announcement shadow removal stays charged in the shared slot budget");
            }
            capacityTree.container.getOverlay().failRemove = false;
            callOnMain(session.owner, "runReconciliation", capacityTree.layout, 0);
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 31,
                "Successful retirement retry returns exactly the announcement-owned slot");
            main(() -> {
                MonetSurfaceHandoff.unbindBackgroundRestore(capacityTree.header, headerRestore);
                MonetSurfaceHandoff.unbindBackgroundRestore(overflow, overflowRestore);
                for (int index = 0; index < cards.size(); index++)
                    MonetSurfaceHandoff.unbindBackgroundRestore(cards.get(index), restores.get(index));
            });
        }
        check(capacityTree.container.getOverlay().drawables.isEmpty(), "Capacity fixture cleanup retires every accepted shadow");
        capacityTree.restore();
        System.out.println("PASS ChatTipsBarGroup folded-height/announcement retirement and shared 32-slot overflow/failed-remove retry");
    }

    private static void announcementShellMigrationAndPartialAdd() throws Exception {
        Tree tree = new Tree();
        LinearLayout shell = new LinearLayout(tree.activity); shell.width = 360; shell.height = 56;
        shell.setBackground(new ColorDrawable(0xffededed));
        LinearLayout body = announcementCardDetached(tree.activity, 0xffededed);
        shell.addView(body, new LinearLayout.LayoutParams(360, 56));
        tree.layout.addView(shell, new RelativeLayout.LayoutParams(360, 56));
        MonetSurfaceHandoff.BackgroundRestore restore = transparentChrome();
        main(() -> MonetSurfaceHandoff.bindBackgroundRestore(body, restore));
        try (Session session = new Session("INTEGRATED")) {
            callOnMain(session.owner, "trackLayout", tree.layout);
            tree.activity.getResources().getConfiguration().uiMode = Configuration.UI_MODE_NIGHT_YES;
            check((Boolean) callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, shell) &&
                    backgroundColor(shell) == 0 && backgroundColor(body) == 0,
                "Verified linear shell remains transparent when only its announcement body holds the handoff");
            tree.layout.getOverlay().failAddAfterAdd = true;
            try {
                callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, shell, true, 56);
                throw new AssertionError("partial overlay add must propagate");
            } catch (IllegalStateException expected) {
                check(tree.layout.getOverlay().drawables.size() == 1 &&
                        ((List<?>) field(session.owner, "headerVisualSlots")).size() == 1,
                    "Partially added announcement shadow retains its charged ownership slot");
                Canvas hidden = new Canvas(); tree.layout.getOverlay().drawables.iterator().next().draw(hidden);
                check(hidden.draws.isEmpty(), "Partially added announcement shadow is hidden pending retirement");
            }
            tree.layout.getOverlay().failAddAfterAdd = false;
            callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, shell);
            callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, shell, true, 56);
            check(tree.layout.getOverlay().drawables.size() == 1 &&
                    ((List<?>) field(session.owner, "headerVisualSlots")).size() == 1,
                "Retry retires the exact partial add before recreating one announcement shadow");
            RelativeLayout nextHost = new RelativeLayout(tree.activity);
            tree.layout.removeView(shell); nextHost.addView(shell, new RelativeLayout.LayoutParams(360, 56));
            callOnMain(session.owner, "applyAnnouncementCardStyle", tree.layout, shell);
            callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, shell, true, 56);
            check(tree.layout.getOverlay().drawables.isEmpty() && nextHost.getOverlay().drawables.size() == 1,
                "Announcement migration retires its old host overlay before moving the shadow");
            main(() -> detached(shell));
            check(nextHost.getOverlay().drawables.isEmpty() &&
                    ((List<?>) field(session.owner, "headerVisualSlots")).isEmpty(),
                "Registered native detach listener retires the migrated announcement shadow");
        } finally { main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(body, restore)); }
        System.out.println("PASS verified announcement shell-only handoff, partial overlay add/retry, migration and registered detach cleanup");
    }

    private static LinearLayout announcementCardDetached(Activity activity, int background) {
        LinearLayout card = new LinearLayout(activity);
        card.setId(0x7f0a0f6a); card.width = 360; card.height = 56;
        card.setBackground(new ColorDrawable(background));
        LinearLayout row = new LinearLayout(activity);
        ImageView icon = new ImageView(activity); icon.setId(0x7f0a021c);
        TextView text = new TextView(activity); text.setId(0x7f0a021a); text.setText("group announcement");
        row.addView(icon, new LinearLayout.LayoutParams(24, 24));
        row.addView(text, new LinearLayout.LayoutParams(240, 48));
        card.addView(row, new LinearLayout.LayoutParams(360, 56));
        return card;
    }

    private static void integratedTransparentHeaderShadow() throws Exception {
        Tree tree = new Tree();
        tree.header.setTranslationZ(3.5f);
        MonetSurfaceHandoff.BackgroundRestore restore = new MonetSurfaceHandoff.BackgroundRestore() {
            public boolean rebase(View v, android.graphics.drawable.Drawable before, android.graphics.drawable.Drawable next) { return false; }
            public boolean transparentChrome() { return true; }
        };
        main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
        try (Session session = new Session("INTEGRATED")) {
            session.apply(tree);
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 1, "Integrated transparent header reserves one shared visual slot");
            ViewOutlineProvider provider = tree.header.getOutlineProvider();
            android.graphics.Outline outline = new android.graphics.Outline();
            provider.getOutline(tree.header, outline);
            check(outline.getAlpha() == 0f, "Transparent integrated header suppresses platform shadow via outline alpha");
            check(tree.header.getClipToOutline() && tree.header.getElevation() == 4f && tree.header.getTranslationZ() == 3.5f,
                "Transparent header preserves rounded clipping, configured elevation and native translationZ");
            check(tree.container.getOverlay().drawables.size() == 1, "One external shadow is owned by the existing header parent overlay");
            android.graphics.drawable.Drawable drawable = tree.container.getOverlay().drawables.iterator().next();
            Canvas canvas = new Canvas(); drawable.draw(canvas);
            check(canvas.draws.size() == 8 && canvas.clips == 0, "External rounded shadow renders eight clipped exterior layers and restores Canvas state");
            check(canvas.draws.stream().allMatch(row -> row[2] == 1), "Every shadow edge excludes only the card's rounded interior");
            View widget = tree.left;
            main(() -> call(session.owner, "applyCardStyle", widget, false, false));
            android.graphics.Outline widgetOutline = new android.graphics.Outline();
            widget.getOutlineProvider().getOutline(widget, widgetOutline);
            check(widgetOutline.getAlpha() == 1f && tree.container.getOverlay().drawables.size() == 1,
                "Widget/native shadow remains platform-owned; no exterior overlay is added");
            main(() -> {
                MonetSurfaceHandoff.unbindBackgroundRestore(tree.header, restore);
                call(session.owner, "applyHeaderStyle", tree.layout, tree.header);
            });
            android.graphics.Outline opaqueOutline = new android.graphics.Outline();
            tree.header.getOutlineProvider().getOutline(tree.header, opaqueOutline);
            check(opaqueOutline.getAlpha() == 1f && tree.container.getOverlay().drawables.isEmpty(),
                "Transparent-to-opaque cache mode transition restores platform shadow and releases overlay");
            check(((List<?>) field(session.owner, "headerVisualSlots")).isEmpty(), "Successful mode transition releases its shared slot");
            main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
            main(() -> call(session.owner, "applyHeaderStyle", tree.layout, tree.header));
            check(tree.header.getOutlineProvider() != provider && tree.container.getOverlay().drawables.size() == 1,
                "Opaque-to-transparent mode transition rebuilds the cached outline provider");
        }
        main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(tree.header, restore));
        tree.restore();
        System.out.println("PASS integrated transparent/opaque outline-cache modes, preserved clip/elevation/Z, widget native shadow and rounded-interior external shadow");
    }

    private static void integratedHeaderMigrationAndDetach() throws Exception {
        Tree tree = new Tree();
        RelativeLayout nextHost = new RelativeLayout(tree.activity);
        // Keep the header independently parented, as for a window-level ActionBarContainer.
        MonetSurfaceHandoff.BackgroundRestore restore = new MonetSurfaceHandoff.BackgroundRestore() {
            public boolean rebase(View v, android.graphics.drawable.Drawable before, android.graphics.drawable.Drawable next) { return false; }
            public boolean transparentChrome() { return true; }
        };
        main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
        try (Session session = new Session("INTEGRATED")) {
            main(() -> {
                call(session.owner, "trackLayout", tree.layout);
                Object tracker = ((Map<?, ?>) field(session.owner, "layoutTrackers")).get(tree.layout);
                call(session.owner, "observeTrackedView", tracker, tree.header, 1, true);
            });
            session.apply(tree);
            android.view.ViewGroupOverlay oldOverlay = tree.container.getOverlay();
            tree.container.removeView(tree.header);
            nextHost.addView(tree.header, new RelativeLayout.LayoutParams(400, 48));
            main(() -> call(session.owner, "applyHeaderStyle", tree.layout, tree.header));
            check(oldOverlay.drawables.isEmpty() && nextHost.getOverlay().drawables.size() == 1,
                "Host migration retires exact prior overlay before installing the new host shadow");
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 1,
                "Host migration replaces rather than duplicates the shared layout slot");
            main(() -> detached(tree.header));
            check(nextHost.getOverlay().drawables.isEmpty() && ((List<?>) field(session.owner, "headerVisualSlots")).isEmpty(),
                "Header detach hides/removes its shadow and releases the slot");
        }
        main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(tree.header, restore));
        System.out.println("PASS integrated header host migration, exact-old-overlay retirement and detach cleanup");
    }

    private static void integratedHeaderCapacityAndRemovalDebt() throws Exception {
        try (Session session = new Session("INTEGRATED")) {
            List<Tree> trees = new ArrayList<>();
            List<MonetSurfaceHandoff.BackgroundRestore> restores = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                Tree tree = new Tree(); trees.add(tree);
                var restore = new MonetSurfaceHandoff.BackgroundRestore() {
                    public boolean rebase(View v, android.graphics.drawable.Drawable before, android.graphics.drawable.Drawable next) { return false; }
                    public boolean transparentChrome() { return true; }
                };
                restores.add(restore); main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
                session.apply(tree);
            }
            session.style("SEPARATED");
            for (int i = 16; i < 32; i++) {
                Tree tree = new Tree(); trees.add(tree);
                var restore = new MonetSurfaceHandoff.BackgroundRestore() {
                    public boolean rebase(View v, android.graphics.drawable.Drawable before, android.graphics.drawable.Drawable next) { return false; }
                    public boolean transparentChrome() { return true; }
                };
                restores.add(restore); main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
                session.apply(tree);
            }
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 32,
                "Integrated and separated visuals share exactly 32 slots");
            session.style("INTEGRATED");
            session.apply(trees.get(16));
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 32 &&
                trees.get(16).container.getOverlay().drawables.size() == 1,
                "Split-to-integrated transition retires before reserving, preserving the shared cap");
            session.style("SEPARATED");
            Tree overflow = new Tree();
            var overflowRestore = new MonetSurfaceHandoff.BackgroundRestore() {
                public boolean rebase(View v, android.graphics.drawable.Drawable before, android.graphics.drawable.Drawable next) { return false; }
                public boolean transparentChrome() { return true; }
            };
            main(() -> MonetSurfaceHandoff.bindBackgroundRestore(overflow.header, overflowRestore));
            try { session.apply(overflow); throw new AssertionError("33rd integrated/separated visual must be refused"); }
            catch (IllegalStateException expected) {
                check(expected.getMessage().contains("capacity"), "Only a real shared-capacity refusal is accepted");
            }
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 32,
                "Rejected 33rd visual never acquires a slot");
            main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(overflow.header, overflowRestore));
            for (int i = 0; i < trees.size(); i++)
                MonetSurfaceHandoff.unbindBackgroundRestore(trees.get(i).header, restores.get(i));
        }
        System.out.println("PASS shared 32-slot visual admission");
    }

    private static void splitHeaderParentRemovalDebt() throws Exception {
        for (int failMode : new int[]{1, 2}) {
            Tree tree = new Tree();
            FrameLayout migratedParent = new FrameLayout(tree.activity);
            Session session = new Session("SEPARATED");
            session.apply(tree);
            Object state = session.state(tree);
            View layer = (View) field(state, "decorationLayer");
            Object slot = ((List<?>) field(session.owner, "headerVisualSlots")).get(0);
            check(((java.lang.ref.WeakReference<?>) field(slot, "split")).get() == state,
                "Live split slot weakly references its active state");
            main(() -> {
                tree.root.removeView(layer);
                migratedParent.addView(layer, 0, new FrameLayout.LayoutParams(-1, -1));
            });
            check(layer.getParent() == migratedParent, "Split decoration is deliberately migrated to a different actual parent");
            migratedParent.fixtureFailRemove = failMode;
            try {
                main(() -> call(session.owner, "removeSeparatedHeader", tree.layout));
                throw new AssertionError("migrated layer native removal must throw in the configured mode");
            } catch (IllegalStateException expected) {
                check(((List<?>) field(session.owner, "headerVisualSlots")).contains(slot) && field(slot, "retiringSplit") == state,
                    "Before/after-mutation removal throw retains exact strong retiring split state and shared slot");
                check(!(boolean) call(session.owner, "cleanupComplete"),
                    "Failed split parent removal cannot report cleanup complete");
                check(layer.getVisibility() == View.INVISIBLE, "Split layer is hidden before parent removal retry");
            }
            if (failMode == 1) {
                main(() -> call(session.owner, "close"));
                check(!(boolean) call(session.owner, "cleanupComplete") &&
                    ((List<?>) field(session.owner, "headerVisualSlots")).contains(slot),
                    "Persistent pre-remove failure remains accounted through close");
            }
            migratedParent.fixtureFailRemove = 0;
            if (failMode == 2) main(() -> call(session.owner, "removeSeparatedHeader", tree.layout));
            else main(() -> call(session.owner, "close"));
            if (failMode == 2) main(() -> call(session.owner, "close"));
            check((boolean) call(session.owner, "cleanupComplete") && layer.getParent() == null &&
                !((List<?>) field(session.owner, "headerVisualSlots")).contains(slot),
                "Retry removes from the actual migrated parent and releases state only after completion");
            check(tree.header.getBackground() == tree.headerBackground &&
                tree.toolbar.getBackground() == tree.toolbarBackground && tree.root.getBackground() == tree.rootBackground,
                "Successful retry restores exact native header, toolbar and root visual baselines");
            session.close();
        }
        System.out.println("PASS split parent migration removal debt before/after native mutation; strong slot retention, hidden failure state, cleanup gate, retry and native visual restore");
    }

    private static void integratedHeaderRemovalFailureDebt() throws Exception {
        Tree tree = new Tree();
        MonetSurfaceHandoff.BackgroundRestore restore = new MonetSurfaceHandoff.BackgroundRestore() {
            public boolean rebase(View v, android.graphics.drawable.Drawable before, android.graphics.drawable.Drawable next) { return false; }
            public boolean transparentChrome() { return true; }
        };
        main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
        Session session = new Session("INTEGRATED");
        session.apply(tree);
        android.view.ViewOverlay overlay = tree.container.getOverlay();
        overlay.failRemove = true;
        main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(tree.header, restore));
        try {
            main(() -> call(session.owner, "applyHeaderStyle", tree.layout, tree.header));
            throw new AssertionError("failed native overlay removal must propagate");
        } catch (IllegalStateException expected) {
            check(overlay.drawables.size() == 1, "Failed removal leaves exact native overlay owned");
            check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 1,
                "Failed removal remains charged to shared capacity");
            Canvas hidden = new Canvas(); overlay.drawables.iterator().next().draw(hidden);
            check(hidden.draws.isEmpty(), "Retirement debt is hidden before removal retry");
        }
        overlay.failRemove = false;
        main(() -> call(session.owner, "applyHeaderStyle", tree.layout, tree.header));
        check(overlay.drawables.isEmpty() && ((List<?>) field(session.owner, "headerVisualSlots")).isEmpty(),
            "Successful retry removes old overlay and releases its slot");
        main(() -> MonetSurfaceHandoff.bindBackgroundRestore(tree.header, restore));
        session.apply(tree);
        overlay.failRemove = true;
        main(() -> call(session.owner, "close"));
        check(!(boolean) call(session.owner, "cleanupComplete"), "Cleanup reports incomplete while exact overlay removal is indebted");
        check(((List<?>) field(session.owner, "headerVisualSlots")).size() == 1,
            "Close retains failed shadow slot rather than releasing capacity early");
        overlay.failRemove = false;
        main(() -> call(session.owner, "close"));
        check((boolean) call(session.owner, "cleanupComplete") && overlay.drawables.isEmpty() &&
            ((List<?>) field(session.owner, "headerVisualSlots")).isEmpty(), "Close retry clears debt before reporting completion");
        session.close();
        System.out.println("PASS integrated shadow removal failure: hidden debt retains slot, blocks cleanupComplete, explicit retry clears exact overlay");
    }


    /** Native s3 shell with an s4 pinned row; deliberately contains no bkd announcement. */
    private static void pinnedTipsTransparency() throws Exception {
        for (int target = 0; target < 3; target++) for (int cycle = 0; cycle < 8; cycle++) {
            Tree tree = new Tree();
            var group = new com.tencent.mm.ui.tipsbar.ChatTipsBarGroup(tree.activity, null);
            group.width = 360; group.height = 80;
            FrameLayout inflated = new FrameLayout(tree.activity);
            inflated.width = 360; inflated.height = 80;
            RelativeLayout body = new RelativeLayout(tree.activity); body.setId(0x7f0a3ee3);
            body.width = 360; body.height = 80; body.setBackground(new ColorDrawable(0xffededed));
            var recycler = new com.tencent.mm.view.recyclerview.MaxHeightWxRecyclerView(tree.activity);
            recycler.setId(0x7f0a5c00); recycler.width = 360; recycler.height = 56;
            FrameLayout row = new FrameLayout(tree.activity); row.width = 360; row.height = 56;
            LinearLayout line = new LinearLayout(tree.activity); line.setOrientation(LinearLayout.HORIZONTAL);
            ImageView icon = new ImageView(tree.activity);
            TextView label = new TextView(tree.activity); label.setId(0x7f0a6d4d); label.setText("Native pinned summary");
            line.addView(icon, new LinearLayout.LayoutParams(24, 24));
            line.addView(label, new LinearLayout.LayoutParams(0, 56, 1f));
            row.addView(line, new FrameLayout.LayoutParams(360, 56));
            recycler.addView(row, new ViewGroup.LayoutParams(360, 56));
            body.addView(recycler, new RelativeLayout.LayoutParams(360, 56));
            inflated.addView(body, new FrameLayout.LayoutParams(360, 80));
            group.addView(inflated, new FrameLayout.LayoutParams(360, 80));
            tree.layout.addView(group, new RelativeLayout.LayoutParams(360, 80));
            View claimView = target == 0 ? group : target == 1 ? body : recycler;
            MonetSurfaceHandoff.BackgroundRestore restore = transparentChrome();
            try (Session session = new Session("INTEGRATED")) {
                callOnMain(session.owner, "trackLayout", tree.layout);
                callOnMain(session.owner, "registerTipsGroupOwnership", tree.layout, group);
                check(callOnMain(session.owner, "announcementBody", group) == null,
                    "Native s4 pinned row is not misidentified as xr/bkd announcement");
                // Both orders: floating first / immersive claim first.
                if (cycle % 2 == 0) callOnMain(session.owner, "applyTipsBarCardStyle", group);
                main(() -> MonetSurfaceHandoff.bindBackgroundRestore(claimView, restore));
                callOnMain(session.owner, "applyTipsBarCardStyle", group);
                callOnMain(session.owner, "applyPinnedTipsBarLayout", group);
                android.graphics.Outline outline = new android.graphics.Outline();
                group.getOutlineProvider().getOutline(group, outline);
                check(outline.getAlpha() == 0f,
                    "Transparent native s3 with only s4 pinned rows must suppress the platform interior shadow");
                check(backgroundColor(group) == 0 && backgroundColor(body) == 0,
                    "Pinned shell obeys its own explicit transparent claim, independently of announcement presence");
                Object tracker = ((Map<?, ?>) field(session.owner, "layoutTrackers")).get(tree.layout);
                Object listeners = ((Map<?, ?>) field(tracker, "observedViews")).get(claimView);
                check(listeners != null && field(listeners, "backgroundLease") != null,
                    "Every accepted pinned claim layer observes bind/unbind through its existing tracker");
                callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, group, true, 56);
                check(tree.layout.getOverlay().drawables.size() == 1,
                    "Pinned group uses the same bounded exterior-only shadow owner");
                for (int frame = 0; frame < 20; frame++) {
                    // Verified native c/d write on hyi; the real existing animation entry handles it.
                    body.setBackground(new ColorDrawable(0xffededed));
                    callOnMain(session.owner, "onTipsAnimationFrame", group);
                    check(backgroundColor(body) == 0,
                        "Native pinned hyi rewrite is restored by the existing animation event, without bkd gating");
                }
                check(row.getParent() == recycler && label.getParent() == line &&
                        label.getText().toString().equals("Native pinned summary"),
                    "Pinned row identity/content and native layout ownership remain unchanged");
                if (cycle % 2 == 0) {
                    main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(claimView, restore));
                    callOnMain(session.owner, "applyTipsBarCardStyle", group);
                    callOnMain(session.owner, "updateAnnouncementShadow", tree.layout, group, false, 56);
                    group.getOutlineProvider().getOutline(group, outline);
                    check(outline.getAlpha() == 1f && tree.layout.getOverlay().drawables.isEmpty(),
                        "Disabling immersive first restores platform projection and releases only the pinned shadow: target=" + target + ",cycle=" + cycle + ",alpha=" + outline.getAlpha() + ",overlays=" + tree.layout.getOverlay().drawables.size());
                } else {
                    main(() -> call(session.owner, "close"));
                    check(MonetSurfaceHandoff.transparentChrome(claimView) && tree.layout.getOverlay().drawables.isEmpty(),
                        "Disabling floating first keeps the independent immersive claim");
                    main(() -> MonetSurfaceHandoff.unbindBackgroundRestore(claimView, restore));
                }
            }
            tree.restore();
        }
        System.out.println("PASS native s3/s4 pinned shell: 24 cycles, three explicit claim layers, both enable/disable orders, 480 native fill rewrites, no announcement dependency; JVM only");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 0 && args[0].equals("pinned-shell")) { pinnedTipsTransparency(); return; }
        if (args.length != 0 && args[0].equals("announcement")) {
            pinnedTipsTransparency();
            announcementNativeLayers();
            announcementLegacyLayers();
            announcementTipGroupAndCapacity();
            announcementSurfaceAndShadow();
            announcementShellMigrationAndPartialAdd();
            return;
        }
        if (args.length != 0 && args[0].equals("header-shadow")) {
            integratedTransparentHeaderShadow();
            integratedHeaderNeutralSurface();
            splitHeaderParentRemovalDebt();
            integratedHeaderMigrationAndDetach();
            integratedHeaderCapacityAndRemovalDebt();
            integratedHeaderRemovalFailureDebt();
            return;
        }
        if (args.length != 0 && args[0].equals("frame")) { firstFrameAdmission(); return; }
        if (args.length != 0 && args[0].equals("native-fill")) { nativeFillWithoutDrawing(); return; }
        if (args.length != 0 && args[0].equals("shadow")) { outerShadowContract(); return; }
        if (args.length != 0 && args[0].equals("theme")) { themedReentry(); defaultChromeSurface(); return; }
        if (args.length != 0 && args[0].equals("unread")) { unreadCountPresentation(); return; }
        nativeStatusChrome(); defaultsAndTransitions(); replacements(); unsupportedRecovery(); nativeWritesSurviveClose();
        themedReentry(); defaultChromeSurface(); unreadCountPresentation(); immersiveChrome(); logicalImmersiveChrome(); nativeFillWithoutDrawing(); outerShadowContract(); firstFrameAdmission();
        integratedTransparentHeaderShadow(); integratedHeaderNeutralSurface(); splitHeaderParentRemovalDebt();
        integratedHeaderMigrationAndDetach(); integratedHeaderCapacityAndRemovalDebt(); integratedHeaderRemovalFailureDebt();
        pinnedTipsTransparency(); announcementNativeLayers(); announcementLegacyLayers();
        announcementTipGroupAndCapacity(); announcementSurfaceAndShadow(); announcementShellMigrationAndPartialAdd(); Handler.drain();
    }
}
