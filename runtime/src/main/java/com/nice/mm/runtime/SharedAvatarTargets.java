package com.nice.mm.runtime;
import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.*;
import java.util.Arrays;
import java.util.function.Consumer;
/** Seven contracts per host. The avatar installers select one ABI before subscribing. */
final class SharedAvatarTargets {
    private final SharedChatBindings shared;
    SharedAvatarTargets(SharedChatBindings.Installer installer, ResourceBudget handles, Consumer<Throwable> errors) {
        shared = new SharedChatBindings(installer, handles, errors, SharedAvatarTargets::accepts, 7,
                SharedAvatarTargets::order);
    }
    static boolean accepts(Executable target, String owner) {
        boolean notification = owner.equals("custom_notification");
        boolean customAvatar = owner.equals("custom_friend_avatar");
        if (!owner.equals("round_avatar") && !customAvatar && !notification) return false;
        String type = target.getDeclaringClass().getName();
        String[] args = Arrays.stream(target.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        if (target instanceof Method method && !Modifier.isStatic(method.getModifiers())) {
            if ((notification || customAvatar) && type.equals("com.tencent.mm.booter.notification.NotificationItem"))
                return method.getName().equals("a") && method.getReturnType() == void.class
                        && Arrays.equals(args, new String[]{"android.content.Context"});
            if ((notification || customAvatar) && type.equals("com.tencent.mm.booter.notification.e0"))
                return method.getName().equals("b") && method.getReturnType().getName().equals("android.app.Notification")
                        && (Arrays.equals(args, new String[]{"tm.a"})
                        || Arrays.equals(args, new String[]{"wm.a"}));
            if (type.equals("android.app.NotificationManager")) return method.getReturnType() == void.class
                    && method.getName().equals("notify") && (Arrays.equals(args, new String[]{"int", "android.app.Notification"})
                    || Arrays.equals(args, new String[]{"java.lang.String", "int", "android.app.Notification"}));
        }
        if (notification) return false;
        boolean worker = type.equals("ds1.e") || type.equals("at1.e");
        if (target instanceof Constructor<?>) return worker && Arrays.equals(args,
                new String[]{"com.tencent.mm.sdk.coroutines.LifecycleScope", "java.lang.String", "float", "boolean",
                        "java.lang.String", "int", type.equals("at1.e") ? "kotlin.jvm.internal.j" : "kotlin.jvm.internal.i"});
        if (!(target instanceof Method method) || method.getReturnType() != void.class
                || !Modifier.isStatic(method.getModifiers())) return false;
        return type.equals("com.tencent.mm.pluginsdk.ui.u") && method.getName().equals("b") && Arrays.equals(args,
                new String[]{"android.widget.ImageView", "java.lang.String", "float", "boolean"})
                || worker && method.getName().equals("c") && Arrays.equals(args,
                new String[]{type, "com.tencent.mm.sdk.coroutines.LifecycleScope", "java.lang.String", "float",
                        "boolean", "java.lang.String", "int", "java.lang.Object"})
                && target.getParameterTypes()[0] == target.getDeclaringClass();
    }
    private static int order(Executable target, String owner) {
        // Notify: notification ownership, custom replacement, then final shape. A consumed native
        // notification never reaches avatar callbacks; module publications still pass both avatars.
        if (owner.equals("custom_notification")) return 0;
        boolean posting = target.getDeclaringClass().getName().equals("android.app.NotificationManager");
        return 1 + (owner.equals("round_avatar") == posting ? 1 : 0);
    }
    AutoCloseable subscribe(Executable target, String owner, FeatureInterceptor callback) throws Exception {
        return shared.subscribe(target, owner, callback);
    }
}
