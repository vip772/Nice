package com.nice.mm.runtime.host.entryvisibility;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.View;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Set;

/** Exact 8.0.78 declarations from the source port; resolved once on the installer worker. */
final class EntryVisibilityTargets {
    static final String ME = "com.tencent.mm.ui.MoreTabUI";
    static final String FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter";
    static final String SPEECH = "com.tencent.mm.pluginsdk.ui.SpeechInputLayout";
    static final int RIGHT_VOICE_ID = 0x7f0a64c1;
    volatile Me me;
    volatile Voice voice;
    volatile Computer computer;
    private final ClassLoader loader;

    EntryVisibilityTargets(ClassLoader loader) { this.loader = loader; }
    void resolve(boolean meEnabled, boolean voiceEnabled, boolean computerEnabled) throws Exception {
        if (meEnabled && me == null) me = new Me(loader);
        if (voiceEnabled && voice == null) voice = new Voice(loader);
        if (computerEnabled && computer == null) computer = new Computer(loader);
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
        Voice(ClassLoader loader) throws Exception {
            footer = type(loader, FOOTER);
            speech = type(loader, SPEECH);
            require(View.class.isAssignableFrom(footer) && View.class.isAssignableFrom(speech));
            initialize = method(footer, "Z0", void.class, Context.class, AttributeSet.class);
            attached = method(footer, "onAttachedToWindow", void.class);
            status = method(speech, "c", void.class, int.class);
            window = method(speech, "onWindowVisibilityChanged", void.class, int.class);
        }
    }

    static final class Computer {
        final Class<?> banner, main;
        final Method refresh, visibility, resume, rebuild;
        final Field icon, helper;
        final Field[] rows;
        Computer(ClassLoader loader) throws Exception {
            banner = type(loader, "com.tencent.mm.ui.conversation.banner.l0");
            refresh = method(banner, "i", boolean.class);
            visibility = method(banner, "k", void.class, int.class);
            icon = viewField(banner, "p");
            rows = new Field[] {viewField(banner, "n"), viewField(banner, "f"), viewField(banner, "h")};
            main = type(loader, "com.tencent.mm.ui.conversation.MainUI");
            resume = method(main, "onResume", void.class);
            helper = HostReflection.findField(main, "x");
            require(!Modifier.isStatic(helper.getModifiers()));
            rebuild = method(helper.getType(), "h", void.class);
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
    static boolean computerIcon(Object tag) {
        return Integer.valueOf(0x7f11028b).equals(tag) || Integer.valueOf(0x7f110289).equals(tag);
    }
}
