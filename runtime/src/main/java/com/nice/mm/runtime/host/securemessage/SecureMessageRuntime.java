package com.nice.mm.runtime.host.securemessage;

import android.app.Application;
import android.os.Looper;
import android.view.ContextMenu;
import android.view.View;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.SecureMessageSettings;
import com.nice.mm.core.feature.SecureMessageSource;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.message.WeChatMessageTypes;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 3180 and 3220 policy contracts. Only metadata is retained; no messages, views, workers or queues. */
public final class SecureMessageRuntime {
    private final FeatureContext feature;
    private final ClassLoader loader;
    private final boolean modern, send, anti, text, image, video, emoji;
    private final Class<?> message;
    private final Field source, type, direction;
    private final Method setter;

    private SecureMessageRuntime(FeatureContext feature, ClassLoader loader) throws Exception {
        this.feature = feature;
        this.loader = loader;
        modern = feature.hostProfile() == HostProfile.V8080_3220;
        send = feature.setting(SecureMessageSettings.ENABLED);
        anti = feature.setting(SecureMessageSettings.ANTI);
        text = send && feature.setting(SecureMessageSettings.TEXT);
        image = send && feature.setting(SecureMessageSettings.IMAGE);
        video = send && feature.setting(SecureMessageSettings.VIDEO);
        emoji = send && feature.setting(SecureMessageSettings.EMOJI);
        message = type(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9");
        source = field(message, "G", String.class);
        if (!source.getDeclaringClass().getName().equals(modern ? "lm.d8" : "im.c8"))
            throw new NoSuchFieldException("MsgSource declaring class");
        type = field(message, "field_type", int.class);
        direction = field(message, "field_isSend", int.class);
        setter = method(message, "r3", void.class, false, String.class);
    }

    public static void install(FeatureContext feature, Application application) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new IllegalStateException("Secure message installation requires worker");
        if (feature.hostProfile() != HostProfile.V8078_3180 && feature.hostProfile() != HostProfile.V8080_3220)
            throw new UnsupportedOperationException("Secure message host profile unsupported");
        new SecureMessageRuntime(feature, application.getClassLoader()).install();
    }

    private void install() throws Exception {
        // Any required member/install failure escapes: FeatureController rolls back the entire generation.
        if (anti || anySend()) installInsert();
        if (anySend()) installSource();
        if (anti || emoji) {
            // Preserve pl's one recognised sfn check and outgoing-emoji fallback, not every boolean policy reader.
            Method check = method(type(modern ? "w41.oa" : "b41.ma"), "C", boolean.class, true, message);
            feature.modify(check, call -> {
                Object value = call.argument(0);
                if (anti && message.isInstance(value)) return false;
                if (message.isInstance(value) && direction.getInt(value) == 1
                        && type.getInt(value) == WeChatMessageTypes.EMOJI
                        && !SecureMessageSource.containsMarker((String) source.get(value))) return true;
                return call.proceed();
            });
        }
        if (anti) installMenu();
        if (image || video || emoji) installMedia();
    }

    private void installSource() throws Exception {
        feature.modify(setter, call -> {
            Object receiver = call.receiver();
            if (selected(receiver)) {
                String old = (String) call.argument(0);
                call.argument(0, SecureMessageSource.addMarker(old));
            }
            return call.proceed();
        });
        Method builder = method(type(modern ? "aw1.d1" : "vu1.d1"), "a", String.class, false, message);
        feature.modify(builder, call -> {
            Object result = call.proceed();
            return feature.isActive() && selected(call.argument(0))
                    ? SecureMessageSource.addMarker((String) result) : result;
        });
    }

    private boolean anySend() { return text || image || video || emoji; }

    private void installInsert() throws Exception {
        Method insert = modern
                ? method(type("com.tencent.mm.storage.g9"), "a", long.class, false,
                        message, boolean.class, boolean.class)
                : method(type("com.tencent.mm.storage.f9"), "Bb", long.class, false, message, boolean.class);
        feature.modify(insert, call -> {
            Object value = call.argument(0);
            if (message.isInstance(value)) {
                String old = (String) source.get(value);
                if (selected(value)) write(value, SecureMessageSource.addMarker(old));
                else if (anti && direction.getInt(value) != 1) write(value, SecureMessageSource.stripMarker(old));
            }
            return call.proceed();
        });
    }

    private void installMenu() throws Exception {
        Class<?> tag = type(modern ? "com.tencent.mm.ui.chatting.viewitems.ws" : "com.tencent.mm.ui.chatting.viewitems.ps");
        Method tagMessage = method(tag, "c", message, false);
        Method menu = method(type("com.tencent.mm.ui.chatting.viewitems.o0"), "a", void.class, false,
                type(modern ? "ak5.h4" : "kj5.i4"), View.class, ContextMenu.ContextMenuInfo.class);
        // Match the actual cache invalidated by r3; 3220 s2 is unrelated sysmsg data.
        Field parsed = field(message, modern ? "t2" : "s2",
                type(modern ? "com.tencent.mm.storage.d9" : "com.tencent.mm.storage.c9"));
        feature.modify(menu, call -> {
            Object value = call.argument(1) instanceof View row ? row.getTag() : null;
            if (tag.isInstance(value)) value = HostReflection.invoke(tagMessage, value);
            if (!message.isInstance(value)) return call.proceed();
            String old = (String) source.get(value);
            Object previousParsed = parsed.get(value);
            String stripped = SecureMessageSource.stripMarker(old);
            if (java.util.Objects.equals(old, stripped)) return call.proceed();
            // Stack-local pairing works on exceptions, nesting and close-during-call; no retained host objects.
            source.set(value, stripped);
            parsed.set(value, null);
            Throwable primary = null;
            try { return call.proceed(); }
            catch (Throwable failure) { primary = failure; throw failure; }
            finally {
                try { source.set(value, old); parsed.set(value, previousParsed); }
                catch (Exception failure) {
                    feature.reportCleanup(failure);
                    if (primary != null) primary.addSuppressed(failure);
                    else throw failure;
                }
            }
        });
    }

    @FunctionalInterface
    private interface MediaMarker {
        void apply(Object body) throws Exception;
    }

    private void installMedia() throws Exception {
        // l.a() -> o.a -> m.a. The scene may still replace MsgSource before this point.
        Class<?> wrapper = type("com.tencent.mm.modelbase.m");
        Field payload = field(wrapper, "a", type("com.tencent.mm.protobuf.f"));
        Map<Class<?>, MediaMarker> targets = new HashMap<>();
        if (image) installImages(targets);
        if (video) installVideos(targets);
        if (emoji) installEmoji(targets);
        Map<Class<?>, MediaMarker> selected = Map.copyOf(targets);
        feature.modify(method(wrapper, "toProtoBuf", byte[].class, false), call -> {
            Object body = payload.get(call.receiver());
            MediaMarker marker = body == null ? null : selected.get(body.getClass());
            if (marker != null) marker.apply(body);
            return call.proceed();
        });
    }

    private void installImages(Map<Class<?>, MediaMarker> targets) throws Exception {
        Class<?> prepare = type(modern ? "eb0.d" : "oa0.d");
        Field holder = field(prepare, "f", type(modern ? "ra0.a" : "ba0.a"));
        Field upload = field(holder.getType(), "d", type(modern ? "ma0.i0" : "w90.i0"));
        Field uploadSource = field(upload.getType(), "f", String.class);
        feature.modify(method(prepare, "invokeSuspend", Object.class, false, Object.class), call -> {
            Object result = call.proceed();
            if (feature.isActive()) {
                Object args = holder.get(call.receiver());
                Object params = args == null ? null : upload.get(args);
                if (params != null) mark(uploadSource, params);
            }
            return result;
        });
        request(targets, modern ? "gd5.ut" : "pc5.ot", "i");
        Class<?> imageRequest = type(modern ? "gd5.o37" : "pc5.v27"), pb = type("com.tencent.mm.protobuf.e");
        if (imageRequest.getSuperclass() != pb) throw new NoSuchMethodException("PB3 image parent");
        Method get = method(pb, "getString", String.class, false, int.class);
        Method set = method(pb, "set", void.class, false, int.class, Object.class);
        // Protocol tag 10 is indexed at 9. Keep direct PB3 size and write calls covered too.
        MediaMarker patch = body -> {
            String old = (String) HostReflection.invoke(get, body, 9);
            if (!SecureMessageSource.containsMarker(old))
                HostReflection.invoke(set, body, 9, SecureMessageSource.addMarker(old));
        };
        targets.put(imageRequest, patch);
        for (Method target : List.of(method(pb, "computeSize", int.class, false),
                method(pb, "writeFields", void.class, false, type(modern ? "me6.f" : "zc6.f")))) {
            feature.modify(target, call -> {
                Object receiver = call.receiver();
                if (receiver != null && receiver.getClass() == imageRequest) patch.apply(receiver);
                return call.proceed();
            });
        }
    }

    private void videoSource(Method target) throws Exception {
        feature.modify(target, call -> {
            Object result = call.proceed();
            return feature.isActive() ? SecureMessageSource.addMarker((String) result) : result;
        });
    }
    private void installVideos(Map<Class<?>, MediaMarker> targets) throws Exception {
        if (modern) {
            // 3220 moved the uploadvideo request to mj0.m0, with one source builder.
            videoSource(method(type("fj0.s3"), "a", String.class, true, type("n71.u1")));
            request(targets, "gd5.a47", "t");
            return;
        }
        Class<?> info = type("s61.v2");
        videoSource(method(type("qi0.o3"), "a", String.class, true, info));
        videoSource(method(type("s61.q1"), "I", String.class, false, info));
        request(targets, "pc5.h37", "t");
        request(targets, "pc5.q76", "p");
    }

    private void installEmoji(Map<Class<?>, MediaMarker> targets) throws Exception {
        Class<?> batch = type(modern ? "gd5.c37" : "pc5.h27");
        Field items = field(batch, "e", java.util.LinkedList.class);
        Class<?> item = type(modern ? "gd5.el0" : "pc5.kk0");
        MediaMarker patch = serializer(item, "p");
        // doScene can rebuild p for a later chunk. Use the final batch, not its initial first item.
        targets.put(batch, body -> {
            if (items.get(body) instanceof List<?> list) {
                for (Object entry : list) {
                    if (entry != null && entry.getClass() == item) patch.apply(entry);
                }
            }
        });
    }

    private void request(Map<Class<?>, MediaMarker> targets, String className, String fieldName) throws Exception {
        Class<?> owner = type(className);
        targets.put(owner, serializer(owner, fieldName));
    }

    private MediaMarker serializer(Class<?> owner, String fieldName) throws Exception {
        Field value = field(owner, fieldName, String.class);
        MediaMarker patch = body -> mark(value, body);
        // Direct serialization and the shared mention encoder can still supply a later source.
        feature.modify(method(owner, "op", int.class, false, int.class, Object[].class), call -> {
            int operation = (Integer) call.argument(0);
            if (operation == 0 || operation == 1) patch.apply(call.receiver());
            return call.proceed();
        });
        return patch;
    }

    private void mark(Field field, Object receiver) throws Exception {
        String old = (String) field.get(receiver);
        if (!SecureMessageSource.containsMarker(old)) field.set(receiver, SecureMessageSource.addMarker(old));
    }

    private void write(Object value, String next) throws Exception {
        if (!java.util.Objects.equals(source.get(value), next)) HostReflection.invoke(setter, value, next);
    }

    private boolean selected(Object value) throws IllegalAccessException {
        if (!send || !message.isInstance(value) || direction.getInt(value) != 1) return false;
        int normalized = WeChatMessageTypes.INSTANCE.normalize(type.getInt(value));
        return switch (normalized) {
            case WeChatMessageTypes.TEXT -> text;
            case WeChatMessageTypes.IMAGE -> image;
            case WeChatMessageTypes.VIDEO, 62 -> video;
            case WeChatMessageTypes.EMOJI -> emoji;
            default -> false;
        };
    }

    private Class<?> type(String name) throws ClassNotFoundException { return Class.forName(name, false, loader); }
    private static Field field(Class<?> owner, String name, Class<?> expected) throws NoSuchFieldException {
        Field result = HostReflection.findField(owner, name);
        if (result.getType() != expected || Modifier.isStatic(result.getModifiers())) throw new NoSuchFieldException(name);
        return result;
    }
    private static Method method(Class<?> owner, String name, Class<?> returns, boolean isStatic,
                                 Class<?>... parameters) throws NoSuchMethodException {
        Method result = owner.getDeclaredMethod(name, parameters);
        if (result.getReturnType() != returns || Modifier.isStatic(result.getModifiers()) != isStatic
                || Modifier.isAbstract(result.getModifiers())) throw new NoSuchMethodException(name);
        result.setAccessible(true);
        return result;
    }
}
