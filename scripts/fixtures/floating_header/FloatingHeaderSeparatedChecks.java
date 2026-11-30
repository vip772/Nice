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
    public static void main(String[] args) throws Exception {
        if (args.length != 0 && args[0].equals("frame")) { firstFrameAdmission(); return; }
        if (args.length != 0 && args[0].equals("native-fill")) { nativeFillWithoutDrawing(); return; }
        if (args.length != 0 && args[0].equals("shadow")) { outerShadowContract(); return; }
        if (args.length != 0 && args[0].equals("theme")) { themedReentry(); defaultChromeSurface(); return; }
        if (args.length != 0 && args[0].equals("unread")) { unreadCountPresentation(); return; }
        nativeStatusChrome(); defaultsAndTransitions(); replacements(); unsupportedRecovery(); nativeWritesSurviveClose();
        themedReentry(); defaultChromeSurface(); unreadCountPresentation(); immersiveChrome(); logicalImmersiveChrome(); nativeFillWithoutDrawing(); outerShadowContract(); firstFrameAdmission(); Handler.drain();
    }
}
