package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Reviewed exact-target chains; separate owners, one host execution, native failures preserved. */
final class SharedChatBindings {
    @FunctionalInterface
    interface Installer {
        AutoCloseable install(Executable method, FeatureInterceptor interceptor) throws Exception;
    }

    private static final Callback[] EMPTY = new Callback[0];
    private static final class Callback {
        final String feature;
        final FeatureInterceptor action;
        volatile boolean active = true;

        Callback(String feature, FeatureInterceptor action) {
            this.feature = feature;
            this.action = action;
        }
    }

    private static final class Target {
        volatile Callback[] callbacks = EMPTY;
        AutoCloseable hook;
        boolean installing = true;
        boolean closing;
    }

    private final Map<Executable, Target> targets = new HashMap<>();
    private final Installer installer;
    private final ResourceBudget handles;
    private final Consumer<Throwable> errors;
    private final java.util.function.BiPredicate<Executable,String> contract;
    private final int capacity;
    private final java.util.function.ToIntBiFunction<Executable,String> ordering;

    SharedChatBindings(Installer installer, ResourceBudget handles,
                         Consumer<Throwable> errors) {
        this(installer, handles, errors, SharedChatBindings::accepts, 3);
    }
    SharedChatBindings(Installer installer, ResourceBudget handles, Consumer<Throwable> errors,
                       java.util.function.BiPredicate<Executable,String> contract, int capacity) {
        this(installer, handles, errors, contract, capacity, (method, owner) -> order(owner));
    }
    SharedChatBindings(Installer installer, ResourceBudget handles, Consumer<Throwable> errors,
                       java.util.function.BiPredicate<Executable,String> contract, int capacity,
                       java.util.function.ToIntBiFunction<Executable,String> ordering) {
        this.ordering = Objects.requireNonNull(ordering);
        this.installer = installer;
        this.handles = handles;
        this.errors = errors;
        this.contract = contract;
        this.capacity = capacity;
    }

    static boolean accepts(Executable method, String feature) {
        if (!(method instanceof Method target) || java.lang.reflect.Modifier.isStatic(target.getModifiers())
                || target.getReturnType() != void.class) return false;
        String[] args = Arrays.stream(target.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        String owner = target.getDeclaringClass().getName();
        boolean item = owner.equals("xl5.g") && target.getName().equals("h") && Arrays.equals(args,
                new String[]{"vv5.s0", "vv5.c", "int", "int", "boolean", "java.util.List"});
        boolean full = owner.equals("com.tencent.mm.ui.chatting.adapter.k") && target.getName().equals("E0")
                && Arrays.equals(args, new String[]{"vv5.s0", "int"});
        boolean payload = owner.equals("com.tencent.mm.view.recyclerview.WxRecyclerAdapter") && target.getName().equals("F0")
                && Arrays.equals(args, new String[]{"vv5.s0", "int", "java.util.List"});
        boolean item8080 = owner.equals("nm5.g") && target.getName().equals("h") && Arrays.equals(args,
                new String[]{"qw5.s0", "qw5.c", "int", "int", "boolean", "java.util.List"});
        boolean full8080 = owner.equals("com.tencent.mm.ui.chatting.adapter.k") && target.getName().equals("C0")
                && Arrays.equals(args, new String[]{"qw5.s0", "int"});
        boolean payload8080 = owner.equals("com.tencent.mm.view.recyclerview.WxRecyclerAdapter") && target.getName().equals("D0")
                && Arrays.equals(args, new String[]{"qw5.s0", "int", "java.util.List"});
        if (item8080 || full8080 || payload8080) {
            return feature.equals("message_details")
                    || feature.equals("message_text_color") && (full8080 || payload8080)
                    || (feature.equals("swipe_quote") || feature.equals("mention_extension")) && full8080
                    || (feature.equals("message_bubble") || feature.equals("chat_time_style")
                            || feature.equals("anti_recall")) && item8080;
        }
        return feature.equals("message_details") && (item || full || payload)
                || feature.equals("message_text_color") && (full || payload)
                || feature.equals("message_bubble") && item
                || feature.equals("chat_time_style") && item
                || feature.equals("anti_recall") && item
                || feature.equals("mention_extension") && full
                || feature.equals("swipe_quote") && full;
    }

    static int order(String feature) {
        return switch (feature) {
            case "game_emoji_result", "message_details", "message_forward", "conversation_analysis" -> 0;
            case "home_side_panel", "home_extension", "floating_chat_header", "floating_home_bar" -> 0;
            case "pinned_groups", "floating_chat_footer", "home_text_color" -> 1;
            case "four_page_immersive", "swipe_quote", "message_bubble" -> 2;
            // The self-recall gate precedes the VoIP success observer on IEvent.e().
            case "remove_restrictions" -> 4;
            default -> 3;
        };
    }

    AutoCloseable subscribe(Executable method, String feature, FeatureInterceptor action) throws Exception {
        Objects.requireNonNull(action);
        if (!contract.test(method, feature)) throw new IllegalArgumentException("Unsupported chat binding owner or target");
        Callback callback = new Callback(feature, action);
        AutoCloseable permit = handles.reserve(feature, 1);
        Target target = null;
        boolean created = false;
        try {
            Callback[] next;
            Subscription subscription;
            synchronized (targets) {
                target = targets.get(method);
                if (target == null) {
                    if (targets.size() >= capacity) throw new RejectedExecutionException("Chat binding target capacity");
                    target = new Target();
                    targets.put(method, target);
                    created = true;
                } else if (target.installing || target.closing) {
                    throw new RejectedExecutionException("Chat binding target unavailable");
                }
                for (Callback previous : target.callbacks) {
                    if (previous.feature.equals(feature))
                        throw new RejectedExecutionException("Chat binding owner already installed");
                }
                // Allocate before native installation. No fallible registration work follows a new hook.
                next = Arrays.copyOf(target.callbacks, target.callbacks.length + 1);
                next[next.length - 1] = callback;
                // Reviewed outer owners run first regardless of installation order. Game results
                // precede mention selection; chat details enclose swipe and mention row binding.
                Arrays.sort(next, java.util.Comparator.comparingInt(value -> ordering.applyAsInt(method, value.feature)));
                subscription = new Subscription(method, target, callback, permit);
                if (!created) target.callbacks = next;
            }
            if (created) {
                Target installed = target;
                target.hook = installer.install(method, call -> invoke(installed.callbacks, 0, call));
                synchronized (targets) {
                    target.callbacks = next;
                    target.installing = false;
                }
            }
            return subscription;
        } catch (Exception | Error failure) {
            if (created) {
                synchronized (targets) { targets.remove(method, target); }
            }
            permit.close();
            throw failure;
        }
    }

    private final class Subscription implements AutoCloseable {
        private final Executable method;
        private final Target target;
        private final Callback callback;
        private final AutoCloseable permit;
        private boolean closed;

        Subscription(Executable method, Target target, Callback callback,
                     AutoCloseable permit) {
            this.method = method;
            this.target = target;
            this.callback = callback;
            this.permit = permit;
        }

        @Override public synchronized void close() throws Exception {
            if (closed) return;
            boolean last;
            synchronized (targets) {
                callback.active = false;
                Callback[] previous = target.callbacks;
                int index = -1;
                for (int i = 0; i < previous.length; i++) if (previous[i] == callback) { index = i; break; }
                if (index >= 0) {
                    Callback[] remaining = previous.length == 1 ? EMPTY : new Callback[previous.length - 1];
                    System.arraycopy(previous, 0, remaining, 0, index);
                    System.arraycopy(previous, index + 1, remaining, index, previous.length - index - 1);
                    target.callbacks = remaining;
                }
                last = target.callbacks.length == 0;
                if (last) target.closing = true;
            }
            // Native cleanup never holds the map lock. Failure retains the target and permit
            // for this same subscription's close retry; new owners cannot bypass a failed unhook.
            if (last) {
                target.hook.close();
                synchronized (targets) { targets.remove(method, target); }
            }
            permit.close();
            closed = true;
        }
    }

    private Object invoke(Callback[] callbacks, int index, FeatureInvocation nativeCall) throws Throwable {
        if (index == callbacks.length) return nativeCall.proceed();
        Callback callback = callbacks[index];
        if (!callback.active) return invoke(callbacks, index + 1, nativeCall);
        final class Invocation implements FeatureInvocation {
            private boolean proceeded;
            private Object result;
            private Throwable hostFailure;
            private Object[] originalArguments;

            public Object receiver() { return nativeCall.receiver(); }
            public Object argument(int offset) { return nativeCall.argument(offset); }
            public int argumentCount() { return nativeCall.argumentCount(); }
            public void argument(int offset, Object value) {
                if (originalArguments == null) {
                    originalArguments = new Object[argumentCount()];
                    for (int i = 0; i < originalArguments.length; i++) originalArguments[i] = argument(i);
                }
                nativeCall.argument(offset, value);
            }
            public Object result() {
                if (!proceeded || hostFailure != null) throw new IllegalStateException("Chat binding result unavailable");
                return result;
            }
            public Object proceed() throws Throwable {
                if (proceeded) throw new IllegalStateException("Chat binding already proceeded");
                proceeded = true;
                try { return result = invoke(callbacks, index + 1, nativeCall); }
                catch (Throwable failure) { hostFailure = failure; throw failure; }
            }
            public Object proceedWith(Object receiver, Object[] arguments) throws Throwable {
                if (proceeded) throw new IllegalStateException("Chat binding already proceeded");
                if (receiver != receiver() || arguments.length != argumentCount())
                    throw new IllegalArgumentException("Chat binding receiver replacement unsupported");
                for (int i = 0; i < arguments.length; i++) argument(i, arguments[i]);
                return proceed();
            }
            void restoreArguments() {
                if (originalArguments != null) {
                    for (int i = 0; i < originalArguments.length; i++) nativeCall.argument(i, originalArguments[i]);
                }
            }
        }
        Invocation invocation = new Invocation();
        try {
            Object result = callback.action.invoke(invocation);
            if (invocation.hostFailure != null) throw invocation.hostFailure;
            return result;
        }
        catch (Throwable failure) {
            if (invocation.hostFailure != null) throw invocation.hostFailure;
            try { errors.accept(failure); } catch (Throwable ignored) { /* Isolate reporting. */ }
            if (invocation.proceeded) return invocation.result;
            invocation.restoreArguments();
            return invocation.proceed();
        }
    }
}
