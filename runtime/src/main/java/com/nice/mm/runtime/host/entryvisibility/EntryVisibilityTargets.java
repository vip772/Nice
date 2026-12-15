package com.nice.mm.runtime.host.entryvisibility;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.View;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.HostProfile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Set;

/** Exact per-build declarations, resolved once on the installer worker. */
final class EntryVisibilityTargets {
    static final String ME = "com.tencent.mm.ui.MoreTabUI";
    static final String FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter";
    static final String SPEECH = "com.tencent.mm.pluginsdk.ui.SpeechInputLayout";
    static final int RIGHT_VOICE_ID = 0x7f0a64c1;
    volatile Me me;
    volatile Voice voice;
    volatile Computer computer;
    private final ClassLoader loader;
    private final boolean v8080;

    EntryVisibilityTargets(ClassLoader loader, HostProfile profile) {
        if (profile != HostProfile.V8078_3180 && profile != HostProfile.V8080_3220)
            throw new IllegalStateException("Hidden entries host profile unavailable");
        this.loader = loader;
        v8080 = profile == HostProfile.V8080_3220;
    }
    void resolve(boolean meEnabled, boolean voiceEnabled, boolean computerEnabled) throws Exception {
        if (meEnabled && me == null) me = new Me(loader);
        if (voiceEnabled && voice == null) voice = new Voice(loader, v8080);
        if (computerEnabled && computer == null) computer = new Computer(loader, v8080);
    }

    static final class Me {
        final Class<?> adapter, fragment;
        final Method rebuild, created, resume, currentLauncher, home, tabs;
        final Field hidden, adapterField, pages;
        Me(ClassLoader loader) throws Exception {
            adapter = type(loader, "com.tencent.mm.ui.base.preference.g0");
            fragment = type(loader, ME);
            rebuild = method(adapter, "q", void.class);
            hidden = HostReflection.findField(adapter, "g");
            require(!Modifier.isStatic(hidden.getModifiers()) && Set.class.isAssignableFrom(hidden.getType()));
            adapterField = HostReflection.findField(fragment, "s");
            require(!Modifier.isStatic(adapterField.getModifiers()) && adapterField.getType().isAssignableFrom(adapter));
            created = method(fragment, "onActivityCreated", void.class, Bundle.class);
            resume = method(fragment, "onResume", void.class);
            Class<?> launcher = type(loader, "com.tencent.mm.ui.LauncherUI");
            Class<?> homeUi = type(loader, "com.tencent.mm.ui.HomeUI");
            Class<?> mainTabs = type(loader, "com.tencent.mm.ui.MainTabUI");
            require(Activity.class.isAssignableFrom(launcher));
            currentLauncher = HostReflection.findMethod(launcher, "getInstance");
            require(Modifier.isStatic(currentLauncher.getModifiers()) && currentLauncher.getReturnType() == launcher);
            home = method(launcher, "getHomeUI", homeUi);
            tabs = method(homeUi, "getMainTabUI", mainTabs);
            pages = HostReflection.findField(mainTabs, "o");
            require(!Modifier.isStatic(pages.getModifiers()) && Map.class.isAssignableFrom(pages.getType()));
        }
    }

    static final class Voice {
        final Class<?> footer, speech;
        final Method initialize, attached, status, window;
        final int rightVoiceId;
        Voice(ClassLoader loader, boolean v8080) throws Exception {
            footer = type(loader, FOOTER);
            speech = type(loader, SPEECH);
            require(View.class.isAssignableFrom(footer) && View.class.isAssignableFrom(speech));
            initialize = method(footer, v8080 ? "U0" : "Z0", void.class, Context.class, AttributeSet.class);
            attached = method(footer, "onAttachedToWindow", void.class);
            status = v8080 ? method(speech, "c", void.class, int.class, int.class)
                    : method(speech, "c", void.class, int.class);
            window = method(speech, "onWindowVisibilityChanged", void.class, int.class);
            rightVoiceId = v8080 ? 0x7f0a6372 : RIGHT_VOICE_ID;
        }
    }

    static final class Computer {
        final Class<?> banner, main;
        final Method refresh, visibility, resume, rebuild;
        final Field icon, helper;
        final Field[] rows;
        final int normalIcon, lockedIcon;
        Computer(ClassLoader loader, boolean v8080) throws Exception {
            banner = type(loader, "com.tencent.mm.ui.conversation.banner.l0");
            refresh = method(banner, "i", boolean.class);
            visibility = method(banner, "k", void.class, int.class);
            icon = viewField(banner, "p");
            rows = new Field[] {viewField(banner, "n"), viewField(banner, "f"), viewField(banner, "h")};
            main = type(loader, "com.tencent.mm.ui.conversation.MainUI");
            resume = method(main, "onResume", void.class);
            helper = HostReflection.findField(main, v8080 ? "w" : "x");
            require(!Modifier.isStatic(helper.getModifiers()));
            rebuild = method(helper.getType(), "h", void.class);
            normalIcon = v8080 ? 0x7f110295 : 0x7f11028b;
            lockedIcon = v8080 ? 0x7f110293 : 0x7f110289;
        }
        boolean computerIcon(Object tag) {
            return Integer.valueOf(normalIcon).equals(tag) || Integer.valueOf(lockedIcon).equals(tag);
        }
    }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }
    private static Field viewField(Class<?> owner, String name) throws Exception {
        Field field = HostReflection.findField(owner, name);
        require(!Modifier.isStatic(field.getModifiers()) && View.class.isAssignableFrom(field.getType()));
        return field;
    }
    private static Method method(Class<?> owner, String name, Class<?> result, Class<?>... args) throws Exception {
        Method method = HostReflection.findMethod(owner, name, args);
        require(!Modifier.isStatic(method.getModifiers()) && !Modifier.isAbstract(method.getModifiers())
                && method.getReturnType() == result);
        return method;
    }
    private static void require(boolean condition) {
        if (!condition) throw new IllegalStateException("Hidden entries native declaration mismatch");
    }
}
