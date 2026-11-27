package com.nice.mm.runtime;
import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.*;
import java.util.Arrays;
import java.util.function.Consumer;
/** Only the five verified 3180 avatar/notification contracts share; business state stays per owner. */
final class SharedAvatarTargets {
    private final SharedChatBindings shared;
    SharedAvatarTargets(SharedChatBindings.Installer installer, ResourceBudget handles, Consumer<Throwable> errors) {
        shared = new SharedChatBindings(installer, handles, errors, SharedAvatarTargets::accepts, 5,
                SharedAvatarTargets::order);
    }
    static boolean accepts(Executable target, String owner) {
        if (!owner.equals("round_avatar") && !owner.equals("custom_friend_avatar")) return false;
        String type = target.getDeclaringClass().getName();
        String[] args = Arrays.stream(target.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        if (target instanceof Constructor<?>) return type.equals("ds1.e") && Arrays.equals(args,
                new String[]{"com.tencent.mm.sdk.coroutines.LifecycleScope", "java.lang.String", "float", "boolean",
                        "java.lang.String", "int", "kotlin.jvm.internal.i"});
        if (!(target instanceof Method method) || method.getReturnType() != void.class) return false;
        if (type.equals("android.app.NotificationManager")) return !Modifier.isStatic(method.getModifiers())
                && method.getName().equals("notify") && (Arrays.equals(args, new String[]{"int", "android.app.Notification"})
                || Arrays.equals(args, new String[]{"java.lang.String", "int", "android.app.Notification"}));
        if (!Modifier.isStatic(method.getModifiers())) return false;
        return type.equals("com.tencent.mm.pluginsdk.ui.u") && method.getName().equals("b") && Arrays.equals(args,
                new String[]{"android.widget.ImageView", "java.lang.String", "float", "boolean"})
                || type.equals("ds1.e") && method.getName().equals("c") && Arrays.equals(args,
                new String[]{"ds1.e", "com.tencent.mm.sdk.coroutines.LifecycleScope", "java.lang.String", "float",
                        "boolean", "java.lang.String", "int", "java.lang.Object"});
    }
    private static int order(Executable target, String owner) {
        // Radius precedes custom binding; on notify custom replacement precedes final shape.
        boolean posting = target.getDeclaringClass().getName().equals("android.app.NotificationManager");
        return owner.equals("round_avatar") == posting ? 1 : 0;
    }
    AutoCloseable subscribe(Executable target, String owner, FeatureInterceptor callback) throws Exception {
        return shared.subscribe(target, owner, callback);
    }
}
