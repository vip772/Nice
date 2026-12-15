package com.nice.mm.runtime.host.grouphistory;

import android.app.Activity;
import android.content.Context;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.HostProfile;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Exact 3180/3220 declarations resolved once on the control worker. */
final class GroupMemberHistoryTargets {
    static final String PROFILE = "com.tencent.mm.plugin.profile.ui.ContactInfoUI";
    static final String HISTORY = "com.tencent.mm.chatroom.ui.SelectedMemberChattingRecordUI";
    final Class<?> profile, screenType, preference, history;
    final Method initialize, click, screen, find, add, remove, count, item, notifyChanged;
    final Method setKey, setTitle, setSummary, chatEnter, chatExit, chatExtra;
    final Constructor<?> create;
    final Field key, title;

    GroupMemberHistoryTargets(ClassLoader loader) throws Exception {
        this(loader, HostProfile.V8078_3180);
    }
    GroupMemberHistoryTargets(ClassLoader loader, HostProfile hostProfile) throws Exception {
        boolean modern = switch (hostProfile) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new IllegalArgumentException("Unsupported group history profile");
        };
        profile = Class.forName(PROFILE, false, loader);
        history = Class.forName(HISTORY, false, loader);
        if (!Activity.class.isAssignableFrom(profile) || !Activity.class.isAssignableFrom(history))
            throw new IllegalStateException("Group history Activity contract unavailable");
        preference = Class.forName("com.tencent.mm.ui.base.preference.Preference", false, loader);
        screenType = Class.forName("com.tencent.mm.ui.base.preference.g0", false, loader);
        Class<?> contract = Class.forName("com.tencent.mm.ui.base.preference.q", false, loader);
        Class<?> chat = Class.forName("com.tencent.mm.ui.chatting.ChattingUIFragment", false, loader);
        chatEnter = method(chat, modern ? "Z0" : "a1", void.class);
        chatExit = method(chat, "c1", void.class);
        chatExtra = method(chat, "getStringExtra", String.class, String.class);
        initialize = method(profile, "initView", void.class);
        click = method(profile, "onPreferenceTreeClick", boolean.class, contract, preference);
        screen = method(profile, "getPreferenceScreen", contract);
        find = method(screenType, "h", preference, String.class);
        add = method(screenType, "d", void.class, preference, int.class);
        remove = method(screenType, "u", boolean.class, preference);
        count = method(screenType, "getCount", int.class);
        item = method(screenType, "getItem", Object.class, int.class);
        notifyChanged = method(screenType, "notifyDataSetChanged", void.class);
        setKey = method(preference, modern ? "H" : "J", void.class, String.class);
        setTitle = method(preference, modern ? "R" : "S", void.class, CharSequence.class);
        setSummary = method(preference, modern ? "N" : "P", void.class, CharSequence.class);
        create = preference.getDeclaredConstructor(Context.class);
        create.setAccessible(true);
        key = HostReflection.findField(preference, "q");
        title = HostReflection.findField(preference, "h");
        if (key.getType() != String.class || title.getType() != CharSequence.class)
            throw new IllegalStateException("Group history Preference fields unavailable");
    }
    private static Method method(Class<?> owner, String name, Class<?> result, Class<?>... parameters) throws Exception {
        Method method = HostReflection.findMethod(owner, name, parameters);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()))
            throw new IllegalStateException("Group history method contract unavailable");
        return method;
    }
    String key(Object pref) throws Exception {
        return preference.isInstance(pref) && key.get(pref) instanceof String value ? value : "";
    }
    String title(Object pref) throws Exception {
        return preference.isInstance(pref) && title.get(pref) instanceof CharSequence value ? value.toString() : "";
    }
    Object find(Object owner) throws Exception {
        return HostReflection.invoke(find, owner, GroupMemberHistoryRuntime.KEY);
    }
}
