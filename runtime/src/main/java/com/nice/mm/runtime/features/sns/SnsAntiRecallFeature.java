package com.nice.mm.runtime.features.sns;

import android.app.Application;
import android.content.ContentValues;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.SnsAntiRecallSettings;
import com.nice.mm.core.feature.SnsRecallSql;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.SharedDatabaseQueries;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;

/** 3180 cache preservation with configurable hints; list absence never becomes a deletion signal. */
public final class SnsAntiRecallFeature {
    private static final Set<Integer> TYPES = Set.of(1,2,3,4,5,9,10,12,13,14,15,18,19,26,28,30,34,36,41,42,47,54);
    private static final String[] BACKENDS = {"com.tencent.wcdb.database.SQLiteDatabase",
            "com.tencent.wcdb.compat.SQLiteDatabase", "android.database.sqlite.SQLiteDatabase"};
    private final FeatureContext context;
    private final boolean moments, comments;
    private final String momentMark, commentMark;
    private final SnsSnapshotCodec codec;
    private final ThreadLocal<SnsSnapshotCodec.Deletion> deletion = new ThreadLocal<>();
    private final ThreadLocal<Object> replacingRow = new ThreadLocal<>();
    private final Class<?> info;
    private final Field attrs, kind, snsId;
    static boolean supported(int type) { return TYPES.contains(type); }

    private SnsAntiRecallFeature(FeatureContext context, ClassLoader loader) throws Exception {
        this.context = context;
        moments = context.setting(SnsAntiRecallSettings.ENABLED);
        comments = context.setting(SnsAntiRecallSettings.COMMENT_ENABLED);
        momentMark = SnsAntiRecallSettings.normalizeMarkText(context.setting(SnsAntiRecallSettings.CUSTOM_MARK_ENABLED)
                ? context.setting(SnsAntiRecallSettings.CUSTOM_MARK_TEXT) : SnsAntiRecallSettings.DEFAULT_MARK_TEXT);
        commentMark = SnsAntiRecallSettings.normalizeMarkText(context.setting(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_ENABLED)
                ? context.setting(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_TEXT) : SnsAntiRecallSettings.DEFAULT_MARK_TEXT);
        codec = comments ? new SnsSnapshotCodec(context, loader) : null;
        info = Class.forName("com.tencent.mm.plugin.sns.storage.SnsInfo", false, loader);
        attrs = typedField(info, "field_attrBuf", byte[].class);
        kind = typedField(info, "field_type", int.class);
        snsId = typedField(info, "field_snsId", long.class);
    }
    public static void install(FeatureContext context, Application application) throws Exception {
        install(context, application.getClassLoader());
    }
    public static void install(FeatureContext context, ClassLoader loader) throws Exception {
        SnsAntiRecallFeature feature = new SnsAntiRecallFeature(context, loader);
        if (!feature.moments) {
            feature.start(loader);
            return;
        }
        // p4.Jj and account-dependent adapters throw b41.c before native account initialization.
        // Waiting must reach the registry so its bounded startup retries can install the full chain.
        Method ready = HostReflection.findMethod(Class.forName("gp0.j1", false, loader), "a");
        if (ready.getReturnType() != boolean.class || !Modifier.isStatic(ready.getModifiers()))
            throw new NoSuchMethodException("SNS account readiness");
        Class<?> notReady = Class.forName("b41.c", false, loader);
        if (!RuntimeException.class.isAssignableFrom(notReady))
            throw new NoSuchMethodException("SNS account-not-ready contract");
        try {
            if (!Boolean.TRUE.equals(HostReflection.invoke(ready, null))) throw new HostNotReadyException();
            feature.start(loader);
        } catch (RuntimeException failure) {
            // Preserve every other failure. The account can disappear between the check and Jj().
            if (failure.getClass() != notReady) throw failure;
            HostNotReadyException waiting = new HostNotReadyException();
            waiting.initCause(failure);
            throw waiting;
        }
    }
    private void start(ClassLoader loader) throws Exception {
        if (comments) {
            installCommentSignals(loader);
            installCommentReplacement(loader);
            Method setter = exact(info, "setAttrBuf", void.class, byte[].class);
            context.modify(setter, call -> {
                if (info.isInstance(call.receiver()) && TYPES.contains(kind.getInt(call.receiver()))) {
                    byte[] old = (byte[]) attrs.get(call.receiver()), next = (byte[]) call.argument(0);
                    byte[] merged = codec.merge(old, next, commentMark, deletion.get(), replacingRow.get() == call.receiver());
                    if (merged != null && context.isActive()) call.argument(0, merged);
                }
                return call.proceed();
            });
        }
        if (moments) {
            installPostSignal(loader);
            // convertTo is inherited from the verified im.ua SnsInfo base. Guard receiver type.
            Method convert = exact(info, "convertTo", ContentValues.class);
            context.modify(convert, call -> {
                Object result = call.proceed();
                if (!info.isInstance(call.receiver()) || !context.isActive() ||
                        !TYPES.contains(kind.getInt(call.receiver())) || snsId.getLong(call.receiver()) == 0) return result;
                return preserveVisibility((ContentValues) result);
            });
            installDatabase(loader);
            if (context.setting(SnsAntiRecallSettings.FORCE_LEGACY_PROFILE)) {
                // Both anchors and this exact descriptor verified in the official 3180 DEX.
                Method legacy = exact(Class.forName("hi4.b", false, loader), "c", boolean.class);
                context.modify(legacy, call -> false);
            }
        }
    }
    private void installPostSignal(ClassLoader loader) throws Exception {
        SnsDeletedPosts posts = new SnsDeletedPosts(context, loader, momentMark);
        installRefreshChecks(loader, posts);
        Class<?> action = Class.forName("pc5.af6", false, loader);
        Class<?> bundle = Class.forName("pc5.bf6", false, loader);
        Field current = typedField(bundle, "f", action);
        Field actionType = typedField(action, "h", int.class);
        Method incoming = exact(Class.forName("com.tencent.mm.plugin.sns.model.f3", false, loader), "R", boolean.class,
                bundle, action, long.class, long.class, String.class,
                Class.forName("com.tencent.mm.sdk.platformtools.q3", false, loader));
        Field delayed = HostReflection.findField(Class.forName(
                "com.tencent.mm.plugin.sns.ui.improve.component.data.ImproveDataUIC", false, loader), "u");
        if (delayed.getType() != java.util.ArrayList.class || !Modifier.isStatic(delayed.getModifiers()))
            throw new NoSuchFieldException("SNS delayed deletion list");
        context.modify(incoming, call -> {
            Object value = call.argument(0) == null ? null : current.get(call.argument(0));
            long id = ((Number) call.argument(2)).longValue();
            boolean confirmed = value != null && actionType.getInt(value) == 11 && id != 0;
            Object result = call.proceed(); // Preserve the native notification-table bookkeeping.
            if (confirmed && Boolean.TRUE.equals(result) && context.isActive()) {
                Object list = delayed.get(null);
                if (list instanceof java.util.ArrayList<?> items) items.removeIf(item -> Long.valueOf(id).equals(item));
                posts.enqueue(id);
            }
            return result;
        });
    }
    private void installRefreshChecks(ClassLoader loader, SnsDeletedPosts posts) throws Exception {
        var checks = new com.nice.mm.runtime.host.sns.SnsDetailChecks(context, loader, posts::enqueue, posts::unavailable, posts::visible);
        ThreadLocal<Set<Long>> refreshing = new ThreadLocal<>();
        Method insert = HostReflection.findMethod(Class.forName("com.tencent.mm.plugin.sns.model.w5", false, loader),
                "h", String.class, int.class, java.util.LinkedList.class, String.class);
        if (insert.getReturnType() != void.class || !Modifier.isStatic(insert.getModifiers()))
            throw new NoSuchMethodException("SNS refresh contract");
        context.modify(insert, call -> {
            Set<Long> previous = refreshing.get();
            Set<Long> missing = new java.util.LinkedHashSet<>();
            refreshing.set(missing);
            boolean completed = false;
            try {
                Object result = call.proceed(); completed = true; return result;
            } finally {
                if (previous == null) refreshing.remove(); else refreshing.set(previous);
                if (completed && context.isActive()) for (long id : missing) checks.missing(id);
            }
        });
        Method remove = exact(info, "removeSourceFlag", void.class, int.class);
        context.modify(remove, call -> {
            Set<Long> scope = refreshing.get();
            if (scope != null && scope.size() < 32 && supported(kind.getInt(call.receiver()))) {
                long id = snsId.getLong(call.receiver());
                if (id != 0) scope.add(id);
            }
            return call.proceed();
        });
    }
    private void installCommentReplacement(ClassLoader loader) throws Exception {
        Class<?> object = Class.forName("com.tencent.mm.protocal.protobuf.SnsObject", false, loader);
        Method replace = HostReflection.findMethod(
                Class.forName("com.tencent.mm.plugin.sns.model.w5", false, loader),
                "o", info, object, String.class, int.class);
        if (replace.getReturnType() != long.class || !Modifier.isStatic(replace.getModifiers()))
            throw new NoSuchMethodException("SNS object replacement contract");
        context.modify(replace, call -> {
            Object previous = replacingRow.get();
            replacingRow.set(call.argument(0));
            try {
                return call.proceed();
            } finally {
                if (previous == null) replacingRow.remove(); else replacingRow.set(previous);
            }
        });
    }

    private void installCommentSignals(ClassLoader loader) throws Exception {
        Class<?> action = Class.forName("pc5.af6", false, loader);
        Class<?> bundle = Class.forName("pc5.bf6", false, loader);
        Field current = typedField(bundle, "f", action);
        Field actionType = typedField(action, "h", int.class), commentId = typedField(action, "p", int.class);
        Class<?> sync = Class.forName("com.tencent.mm.plugin.sns.model.f3", false, loader);
        Method incoming = exact(sync, "L", boolean.class, bundle, action, long.class, long.class,
                String.class, Class.forName("com.tencent.mm.sdk.platformtools.q3", false, loader));
        context.modify(incoming, call -> {
            Object value = call.argument(0) == null ? null : current.get(call.argument(0));
            long id = ((Number) call.argument(2)).longValue();
            int comment = value == null ? 0 : commentId.getInt(value);
            if (value == null || actionType.getInt(value) != 9 || id == 0 || comment <= 0) return call.proceed();
            return inDeletion(new SnsSnapshotCodec.Deletion(id, comment), call);
        });
        Class<?> scene = Class.forName("com.tencent.mm.plugin.sns.model.r2", false, loader);
        Class<?> node = Class.forName("pc5.uf6", false, loader);
        Field operation = typedField(scene, "f", int.class), post = typedField(scene, "g", long.class);
        Field target = typedField(scene, "i", node), targetId = typedField(node, "m", int.class);
        Method response = exact(scene, "onGYNetEnd", void.class, int.class, int.class, int.class,
                String.class, Class.forName("com.tencent.mm.network.y0", false, loader), byte[].class);
        context.modify(response, call -> {
            if (((Number) call.argument(1)).intValue() != 0 || ((Number) call.argument(2)).intValue() != 0 ||
                    operation.getInt(call.receiver()) != 4) return call.proceed();
            Object value = target.get(call.receiver());
            long id = post.getLong(call.receiver());
            int comment = value == null ? 0 : targetId.getInt(value);
            if (id == 0 || comment <= 0) return call.proceed();
            return inDeletion(new SnsSnapshotCodec.Deletion(id, comment), call);
        });
    }
    private Object inDeletion(SnsSnapshotCodec.Deletion next, com.nice.mm.core.feature.FeatureInvocation call) throws Throwable {
        SnsSnapshotCodec.Deletion previous = deletion.get();
        deletion.set(next);
        try { return call.proceed(); }
        finally { if (previous == null) deletion.remove(); else deletion.set(previous); }
    }
    private void installDatabase(ClassLoader loader) throws Exception {
        int queries = 0, writes = 0;
        for (String backend : BACKENDS) {
            Class<?> database;
            try { database = Class.forName(backend, false, loader); }
            catch (ClassNotFoundException absent) { continue; }
            for (Method method : database.getDeclaredMethods()) {
                if (SharedDatabaseQueries.accepts(method, context.id())) {
                    int index = method.getName().equals("rawQuery") ? 0 : 1;
                    method.setAccessible(true);
                    context.modify(method, call -> {
                        String original = (String) call.argument(index);
                        String rewritten = SnsRecallSql.rewrite(original);
                        if (rewritten != null && !rewritten.equals(original)) call.argument(index, rewritten);
                        return call.proceed();
                    });
                    queries++;
                }
            }
            Method update = exact(database, "updateWithOnConflict", int.class,
                    String.class, ContentValues.class, String.class, String[].class, int.class);
            context.modify(update, call -> {
                if ("SnsInfo".equalsIgnoreCase((String) call.argument(0))) {
                    ContentValues values = (ContentValues) call.argument(1);
                    ContentValues next = preserveVisibility(values);
                    if (next != values && context.isActive()) {
                        if (next.size() == 0) return 0; // No SQL update is needed after the sole visibility mutation is removed.
                        call.argument(1, next);
                    }
                }
                return call.proceed();
            });
            writes++;
        }
        if (queries == 0 || writes == 0) throw new IllegalStateException("SNS database entry unavailable");
    }
    private ContentValues preserveVisibility(ContentValues original) {
        if (original == null) return null;
        Integer source = integer(original, "sourceType");
        if (source == null || source != 0) return original;
        Integer type = integer(original, "type");
        if (type != null && !TYPES.contains(type)) return original;
        ContentValues copy = new ContentValues(original);
        copy.remove("sourceType"); copy.remove("field_sourceType");
        return copy;
    }
    private static Integer integer(ContentValues values, String key) {
        Object result = values.get(key);
        if (result == null) result = values.get("field_" + key);
        if (result instanceof Number number) return number.intValue();
        if (result instanceof String text) try { return Integer.valueOf(text); }
        catch (NumberFormatException malformed) { return null; }
        return null;
    }
    private static Method exact(Class<?> type, String name, Class<?> returns, Class<?>... parameters) throws Exception {
        Method method = HostReflection.findMethod(type, name, parameters);
        if (method.getReturnType() != returns || Modifier.isStatic(method.getModifiers()) || Modifier.isAbstract(method.getModifiers()))
            throw new NoSuchMethodException("SNS native descriptor");
        return method;
    }
    private static Field typedField(Class<?> type, String name, Class<?> expected) throws Exception {
        Field field = HostReflection.findField(type, name);
        if (field.getType() != expected || Modifier.isStatic(field.getModifiers())) throw new NoSuchFieldException("SNS native field");
        return field;
    }
}
