package com.nice.mm.runtime.features.mention;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.MentionPolicy;
import com.nice.mm.runtime.host.mention.NativeTextMentionSource;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;
import static com.nice.mm.runtime.host.mention.NativeTextMentionSource.AT_LIST;

/** Per host runtime: prioritize the explicit command and identify our own native text construction. */
public final class TextMentionRouting {
    private record Command(FeatureContext owner, String value) { }
    private record Text(String room, String body) { }
    private volatile Command command;
    private final ThreadLocal<Text> automatic = new ThreadLocal<>();

    void ownCommand(FeatureContext owner, String value) throws Exception {
        var entry = new Command(owner, value);
        owner.own(() -> { if (command == entry) command = null; });
        command = entry;
    }

    boolean hasCommand(String body) {
        Command current = command;
        return current != null && current.owner().isActive() && body.startsWith(current.value()) &&
                MentionPolicy.body(body, current.value()) != null;
    }

    boolean automatic(String room, String body) {
        Text current = automatic.get();
        return current != null && current.room().equals(room) && current.body().equals(body);
    }

    Object withSource(FeatureInvocation call, Object source, Object room, Object body) throws Throwable {
        if (!(source instanceof NativeTextMentionSource automaticSource) || !automaticSource.containsKey(AT_LIST) ||
                !(room instanceof String talker) || !(body instanceof String text)) return call.proceed();
        Text previous = automatic.get();
        automatic.set(new Text(talker, text));
        try { return call.proceed(); }
        finally { if (previous == null) automatic.remove(); else automatic.set(previous); }
    }

    /** Deferred native paths still retain the source after the automatic feature closes. */
    void installProvenance(FeatureContext context, ClassLoader loader) throws Exception {
        var repair = type(loader, "qh0.p");
        var input = type(loader, "ph0.f");
        var build = repair.getDeclaredMethod("C", type(loader, "r96.l"), type(loader, "kotlin.coroutines.Continuation"));
        if (Modifier.isStatic(build.getModifiers()) || build.getReturnType() != Object.class)
            throw new NoSuchMethodException("Repair text construction descriptor");
        var params = field(repair, "i", input);
        var room = field(input, "a", String.class);
        var body = field(input, "b", String.class);
        var source = field(input, "g", Map.class);
        var stage = type(loader, "x51.q");
        var builder = type(loader, "v51.r1");
        var insert = stage.getDeclaredMethod("i", type(loader, "lf5.z"), type(loader, "of5.b"),
                type(loader, "kotlin.coroutines.Continuation"));
        var stageParams = stage.getDeclaredMethod("j");
        if (Modifier.isStatic(insert.getModifiers()) || insert.getReturnType() != Object.class ||
                Modifier.isStatic(stageParams.getModifiers()) || stageParams.getReturnType() != builder)
            throw new NoSuchMethodException("PPC text insertion descriptor");
        var ppcRoom = field(builder, "b", String.class);
        var ppcBody = field(builder, "d", String.class);
        var ppcSource = field(builder, "h", Object.class);
        context.modify(build, call -> {
            Object value = params.get(call.receiver());
            Object map = source.get(value);
            return map instanceof NativeTextMentionSource ? withSource(call, map, room.get(value), body.get(value)) : call.proceed();
        });
        // PPC builds the native row in x51.o, then inserts it here, possibly on another thread.
        context.modify(insert, call -> {
            Object value;
            Object map;
            try {
                value = stageParams.invoke(call.receiver());
                map = ppcSource.get(value);
            } catch (ReflectiveOperationException failure) {
                context.report(failure);
                return call.proceed();
            }
            return map instanceof NativeTextMentionSource ? withSource(call, map, ppcRoom.get(value), ppcBody.get(value)) : call.proceed();
        });
    }

    static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

    static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = owner.getDeclaredField(name);
        if (field.getType() != type || Modifier.isStatic(field.getModifiers()))
            throw new NoSuchFieldException("Text send descriptor");
        field.setAccessible(true);
        return field;
    }
}
