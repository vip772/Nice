package com.nice.mm.runtime.features.antirecall;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostProfile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import static com.nice.mm.runtime.features.antirecall.RecallAccess.*;
/** Keep the successful server revoke and scene completion; isolate local destructive calls. */
final class SelfRecallProtection {
    private record Target(long id, String talker) { }
    private final FeatureContext context;
    private final RecallNotices notices;
    private final ThreadLocal<Target> active = new ThreadLocal<>();
    private final Field id, talker;
    SelfRecallProtection(FeatureContext context, ClassLoader loader, RecallNotices notices) throws Exception {
        this.context = context; this.notices = notices;
        boolean modern = context.hostProfile() == HostProfile.V8080_3220;
        Class<?> message = Class.forName(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9", false, loader);
        id = field(message, "field_msgId"); talker = field(message, "field_talker");
        Class<?> scene = Class.forName("com.tencent.mm.modelsimple.d1", false, loader);
        Field sceneId = field(scene, "e"), sceneTalker = field(scene, "f");
        // Resolve every required descriptor before acquiring hooks. Session rollback handles partial installs.
        Method callback = method(scene, "onGYNetEnd", int.class, int.class, int.class, String.class,
                Class.forName("com.tencent.mm.network.y0", false, loader), byte[].class);
        Method wording = method(scene, "J", String.class, String.class, message, String.class);
        Method media = modern
                ? method(Class.forName("w41.ba", false, loader), "g", message, boolean.class, Class.forName("w41.ja", false, loader))
                : method(Class.forName("b41.aa", false, loader), "f", message, boolean.class);
        Method processing = method(Class.forName(modern ? "ep3.r1" : "rn3.p1", false, loader), "d", message);
        Class<?> storage = Class.forName(modern ? "com.tencent.mm.storage.g9" : "com.tencent.mm.storage.f9", false, loader);
        Method update = method(storage, modern ? "Sd" : "Qc", long.class, message, boolean.class);
        Method late = method(Class.forName("com.tencent.mm.modelsimple.b1", false, loader), "run");
        if (sceneId.getType() != long.class || sceneTalker.getType() != String.class
                || callback.getReturnType() != void.class || wording.getReturnType() != void.class
                || media.getReturnType() != void.class || processing.getReturnType() != void.class
                || update.getReturnType() != int.class) throw new NoSuchMethodException("Self recall descriptor");
        context.modify(processing, call -> active.get() != null && matches(call.argument(0)) ? null : call.proceed());
        context.modify(wording, call -> active.get() != null && matches(call.argument(2)) ? null : call.proceed());
        context.modify(media, call -> active.get() != null && matches(call.argument(0)) ? null : call.proceed());
        context.modify(update, call -> {
            Target target = active.get();
            return target != null && ((Number) call.argument(0)).longValue() == target.id() ? 1 : call.proceed();
        });
        // Both methods only mutate the message in memory. Prevent subsequent event consumers from seeing a revoked copy.
        context.modify(method(message, modern ? "j1" : "k1", int.class), call -> active.get() != null && matches(call.receiver()) ? null : call.proceed());
        context.modify(method(message, "setType", int.class), call -> active.get() != null && matches(call.receiver()) ? null : call.proceed());
        context.modify(method(message, "v3"), call -> active.get() != null && matches(call.receiver()) ? null : call.proceed());
        Class<?> event = Class.forName("com.tencent.mm.autogen.events.RevokeNativeMsgEvent", false, loader);
        Method publish = method(event, "e");
        context.modify(publish, call -> active.get() != null && event.isInstance(call.receiver()) ? false : call.proceed());
        // This runnable exists only to replace an already revoked record after the native delay.
        Field delayedMessage = field(late.getDeclaringClass(), "d");
        context.modify(late, call -> {
            Object value = delayedMessage.get(call.receiver());
            return value != null && id.getLong(value) > 0 ? null : call.proceed();
        });
        // Preserve video retry submission and native completion; protect only its local mutations.
        Class<?> videoRetry = Class.forName("com.tencent.mm.modelsimple.c1", false, loader);
        Field retryMessage = field(videoRetry, "d");
        context.modify(method(videoRetry, "run"), call -> {
            Object value = retryMessage.get(call.receiver());
            if (value == null) return call.proceed();
            long localId = id.getLong(value);
            String room = (String) talker.get(value);
            if (localId <= 0 || room == null || room.isBlank()) return call.proceed();
            Target previous = active.get(); active.set(new Target(localId, room));
            try { return call.proceed(); }
            finally { if (previous == null) active.remove(); else active.set(previous); }
        });
        installDatabaseGuard(loader);
        context.modify(callback, call -> {
            if (((Number) call.argument(1)).intValue() != 0 || ((Number) call.argument(2)).intValue() != 0)
                return call.proceed();
            long localId = sceneId.getLong(call.receiver());
            String room = (String) sceneTalker.get(call.receiver());
            if (localId <= 0 || room == null || room.isBlank()) return call.proceed();
            Target previous = active.get(); active.set(new Target(localId, room));
            try {
                Object result = call.proceed();
                if (notices != null) {
                    try { notices.enqueueLocal(room, localId, "你撤回了一条消息"); }
                    catch (Throwable failure) { report(context, failure); }
                }
                return result;
            } finally { if (previous == null) active.remove(); else active.set(previous); }
        });
    }
    private boolean matches(Object value) throws IllegalAccessException {
        Target target = active.get();
        return target != null && value != null && id.getDeclaringClass().isInstance(value) &&
                id.getLong(value) == target.id() && target.talker().equals(talker.get(value));
    }
    private void installDatabaseGuard(ClassLoader loader) throws Exception {
        for (String name : new String[]{"com.tencent.wcdb.database.SQLiteDatabase", "android.database.sqlite.SQLiteDatabase"}) {
            Class<?> db = Class.forName(name, false, loader);
            for (Method update : db.getDeclaredMethods()) {
                if (update.getReturnType() != int.class ||
                        !(update.getName().equals("update") || update.getName().equals("updateWithOnConflict"))) continue;
                Class<?>[] parameters = update.getParameterTypes();
                if (parameters.length < 4 || parameters[0] != String.class ||
                        parameters[1] != android.content.ContentValues.class || parameters[2] != String.class ||
                        parameters[3] != String[].class) continue;
                context.modify(update, call -> {
                    Target target = active.get();
                    if (target == null) return call.proceed();
                    String table = (String) call.argument(0), where = (String) call.argument(2);
                    String[] values = (String[]) call.argument(3);
                    if (table != null && (table.equals("message") || table.startsWith("message_")) &&
                            where != null && where.replace(" ", "").equalsIgnoreCase("msgId=?") &&
                            values != null && values.length == 1 && values[0].equals(Long.toString(target.id()))) return 1;
                    return call.proceed();
                });
            }
        }
    }
}
