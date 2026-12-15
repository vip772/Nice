package com.nice.mm.runtime.plugin;

import android.app.Activity;
import android.content.Intent;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Read the resumed page on main; nothing but the bounded talker string enters the script. */
final class PlChatTarget {
    private static final String[] INTENT_KEYS = {"Chat_User", "Chat_UserName", "Contact_User", "Contact_Username"};
    private final Access access;

    PlChatTarget(ClassLoader loader, com.nice.mm.core.host.HostProfile profile) {
        access = Access.locate(loader, profile == com.nice.mm.core.host.HostProfile.V8080_3220);
    }
    boolean hasResumed() { return HostRecoverySignals.resumedActivity() != null; }

    String read() throws Exception {
        Activity page = HostRecoverySignals.resumedActivity();
        if (!live(page)) return "";
        String talker = access == null ? "" : access.talker(page);
        if (talker.isEmpty()) {
            Intent intent = page.getIntent();
            if (intent != null) {
                for (String key : INTENT_KEYS) {
                    talker = checked(intent.getStringExtra(key));
                    if (!talker.isEmpty()) break;
                }
            }
        }
        return HostRecoverySignals.resumedActivity() == page && live(page) ? talker : "";
    }
    private static boolean live(Activity page) { return page != null && !page.isDestroyed() && !page.isFinishing(); }
    private static String checked(String value) {
        if (value == null) return "";
        if (value.length() > 512) throw new IllegalArgumentException("Talker identity capacity");
        return PlScriptCompatibility.trimSpaces(value);
    }

    private record Access(Class<?> launcher, Class<?> chatting, Class<?> fragment,
                          Method launcherFragment, Method activityFragment, Method chatExtra) {
        static Access locate(ClassLoader loader, boolean modern) {
            // Same signatures as the existing chat-toolbar locator, with no dependency on its owner.
            try {
                Class<?> launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, loader);
                Class<?> chatting = Class.forName("com.tencent.mm.ui.chatting.ChattingUI", false, loader);
                Class<?> fragment = Class.forName("com.tencent.mm.ui.chatting.ChattingUIFragment", false, loader);
                Class<?> mmFragment = Class.forName("com.tencent.mm.ui.MMFragment", false, loader);
                return new Access(launcher, chatting, fragment,
                        exact(launcher, "getCurrentFragmet", mmFragment),
                        exact(chatting, modern ? "M7" : "o7", fragment),
                        exact(fragment, "getStringExtra", String.class, String.class));
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                return null; // Only the explicit Intent fallback is applicable without the verified fragment ABI.
            }
        }
        private static Method exact(Class<?> owner, String name, Class<?> result, Class<?>... parameters)
                throws NoSuchMethodException {
            Method method = HostReflection.findMethod(owner, name, parameters);
            if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()))
                throw new NoSuchMethodException(name);
            return method;
        }
        String talker(Activity page) throws Exception {
            Object current = launcher.isInstance(page) ? HostReflection.invoke(launcherFragment, page)
                    : chatting.isInstance(page) ? HostReflection.invoke(activityFragment, page) : null;
            return fragment.isInstance(current) ? checked((String) HostReflection.invoke(chatExtra, current, INTENT_KEYS[0])) : "";
        }
    }
}
