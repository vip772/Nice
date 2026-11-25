package com.nice.mm.runtime;

import android.app.Activity;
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
import androidx.appcompat.widget.ActionBarContainer;
import androidx.appcompat.widget.Toolbar;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FloatingChatHeaderSettings;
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
        final ColorDrawable headerBackground = new ColorDrawable(0xffeeeeee);
        final ColorDrawable toolbarBackground = new ColorDrawable(0xffededed);
        final ColorDrawable rootBackground = new ColorDrawable(0xffececec);
        Tree() {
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
            LinearLayout v = new LinearLayout(activity); v.width = 48; v.height = 48;
            v.setLayoutParams(new RelativeLayout.LayoutParams(48, 48));
            ImageView icon = new ImageView(activity); icon.width = 24; icon.height = 24; icon.left = 12;
            v.addView(icon, new LinearLayout.LayoutParams(24, 24)); return v;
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
                if (part.equals("left")) ((ViewGroup) replacement).getChildAt(0).left += 24;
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
    public static void main(String[] args) throws Exception {
        defaultsAndTransitions(); replacements(); unsupportedRecovery(); nativeWritesSurviveClose(); Handler.drain();
    }
}
