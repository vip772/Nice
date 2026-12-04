package com.nice.mm.runtime.host.media;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;

/** 3180 native VAS half-screen shell around the unchanged gallery, not a second media picker. */
public final class HalfScreenAlbumRuntime {
    private static final String ALBUM = "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI";
    private static final String SHELL = "com.tencent.mm.ui.halfscreen.HalfScreenTransparentActivity";
    private static final String MARKER = "com.nice.mm.half_screen_album";
    private HalfScreenAlbumRuntime() { }

    public static void install(FeatureContext context, Application application) throws Exception {
        MediaBindings.requireHost(application);
        ClassLoader loader = application.getClassLoader();
        Class<?> fragment = MediaBindings.type(loader, "androidx.fragment.app.Fragment");
        Class<?> launcher = MediaBindings.type(loader, "hc5.l");
        Class<?> dialog = MediaBindings.type(loader, "com.tencent.mm.ui.halfscreen.MMHalfScreenDialogFragment");
        Class<?> param = MediaBindings.type(loader, "tp5.a");
        MediaBindings.type(loader, SHELL);
        Method entry = MediaBindings.method(MediaBindings.type(loader, "com.tencent.mm.ui.chatting.v4"),
                "c", void.class, int.class);
        Method select = MediaBindings.method(MediaBindings.type(loader, "com.tencent.mm.ui.chatting.k4"),
                "Y", void.class, boolean.class, int.class, int.class, int.class, int.class,
                String.class, String.class, Intent.class);
        Class<?> chatting = MediaBindings.type(loader, "gk5.d");
        Class<?> components = MediaBindings.type(loader, "com.tencent.mm.ui.chatting.manager.c");
        Class<?> sender = MediaBindings.type(loader, "com.tencent.mm.ui.chatting.component.hm");
        Class<?> senderContract = MediaBindings.type(loader, "ak5.x1");
        Field chattingContext = MediaBindings.field(select.getDeclaringClass(), "j", chatting);
        Field componentRegistry = MediaBindings.field(chatting, "c", components);
        Method component = MediaBindings.method(components, "a", MediaBindings.type(loader, "eo.e"), Class.class);
        Method registerAlbum = MediaBindings.method(sender, "w0", void.class, String.class);
        Method launch = staticMethod(launcher, "j", void.class, Context.class, String.class, String.class,
                Intent.class, Bundle.class);
        Method launchResult = staticMethod(launcher, "p", void.class, fragment, String.class, String.class,
                Intent.class, int.class);
        Method height = MediaBindings.method(dialog, "C0", int.class);
        Method fullHeight = MediaBindings.method(dialog, "K0", int.class);
        Method dialogIntent = MediaBindings.method(dialog, "getIntent", Intent.class);
        Method dialogContext = HostReflection.findMethod(fragment, "getContext");
        Method navigationHeight = staticMethod(MediaBindings.type(loader, "com.tencent.mm.ui.gl"),
                "c", int.class, Context.class);
        Constructor<?> create = param.getDeclaredConstructor();
        Field extras = MediaBindings.field(param, "d", Bundle.class);
        Method activityName = MediaBindings.method(param, "t", void.class, String.class);
        Method requestCode = MediaBindings.method(param, "z", void.class, int.class);
        Method orientation = MediaBindings.method(param, "w", void.class, int.class);
        Method pack = staticMethod(MediaBindings.type(loader, "rp5.e"), "a", void.class, Bundle.class, param);
        AtomicBoolean reported = new AtomicBoolean();
        // Synchronous attachment-entry scope only. No Activity, View or Intent escapes a callback.
        ThreadLocal<Boolean> albumEntry = new ThreadLocal<>();
        context.modify(entry, call -> {
            if (!Integer.valueOf(1).equals(call.argument(0))) return call.proceed();
            Boolean previous = albumEntry.get();
            albumEntry.set(Boolean.TRUE);
            try { return call.proceed(); }
            finally { if (previous == null) albumEntry.remove(); else albumEntry.set(previous); }
        });
        context.modify(select, call -> {
            if (Boolean.TRUE.equals(albumEntry.get()) && call.argument(7) instanceof Intent intent
                    && call.argument(6) instanceof String talker && !talker.isBlank()) {
                // v4 skips w0 when the new picker is selected. Its callback map is not the old
                // AlbumResultDispatcher; register the unchanged session before choosing old Y(false).
                if (Boolean.TRUE.equals(call.argument(0)) && Integer.valueOf(-1).equals(call.argument(1))) {
                    String session = intent.getStringExtra("album_query_session_id");
                    if (session == null || session.isBlank()) return call.proceed();
                    try {
                        Object owner = chattingContext.get(call.receiver());
                        Object registry = componentRegistry.get(owner);
                        Object sendComponent = HostReflection.invoke(component, registry, senderContract);
                        HostReflection.invoke(registerAlbum, sendComponent, session);
                    } catch (Exception failure) {
                        if (reported.compareAndSet(false, true)) context.report(failure);
                        return call.proceed();
                    }
                }
                if (!context.isActive()) return call.proceed();
                Intent copy = new Intent(intent);
                copy.putExtra(MARKER, true);
                // The old gallery retains automatic original/merge and native session result handling.
                call.argument(0, false);
                call.argument(7, copy);
            }
            return call.proceed();
        });
        for (Method target : new Method[]{launch, launchResult}) context.modify(target, call -> {
            if (call.argument(3) instanceof Intent intent && intent.getBooleanExtra(MARKER, false)
                    && "gallery".equals(call.argument(1)) && ".ui.AlbumPreviewUI".equals(call.argument(2))) {
                Intent wrapper = null;
                try {
                    Object nativeParam = create.newInstance();
                    extras.set(nativeParam, new Bundle(intent.getExtras()));
                    HostReflection.invoke(activityName, nativeParam, ALBUM);
                    HostReflection.invoke(requestCode, nativeParam, target == launchResult ? (Integer) call.argument(4) : -1);
                    HostReflection.invoke(orientation, nativeParam, 1);
                    Bundle payload = new Bundle();
                    HostReflection.invoke(pack, null, payload, nativeParam);
                    wrapper = new Intent();
                    wrapper.putExtra("INTENT_KEY_HALFSCREEN_BUNDLE", payload);
                    // The shell must be a real transparent Activity, not embedded into the chat's VAS stack.
                    wrapper.putExtra("KEY_VAS_START_MODE", 0);
                } catch (Exception failure) {
                    // Preparation failed before launching anything: use the intact full-screen native path.
                    if (reported.compareAndSet(false, true)) context.report(failure);
                }
                if (wrapper != null && context.isActive()) {
                    call.argument(2, SHELL);
                    call.argument(3, wrapper);
                }
            }
            // Launch exceptions propagate. Never retry an operation which might already have launched.
            return call.proceed();
        });
        context.modify(height, call -> {
            Intent intent = (Intent) HostReflection.invoke(dialogIntent, call.receiver());
            if (intent == null || !intent.getBooleanExtra(MARKER, false)) return call.proceed();
            int available = (Integer) HostReflection.invoke(fullHeight, call.receiver());
            Context owner = (Context) HostReflection.invoke(dialogContext, call.receiver());
            int navigation = (Integer) HostReflection.invoke(navigationHeight, null, owner);
            return Math.max(1, available / 2 - navigation);
        });
    }

    private static Method staticMethod(Class<?> type, String name, Class<?> result, Class<?>... parameters)
            throws ReflectiveOperationException {
        Method method = type.getDeclaredMethod(name, parameters);
        if (!Modifier.isStatic(method.getModifiers()) || Modifier.isAbstract(method.getModifiers())
                || method.getReturnType() != result) throw new NoSuchMethodException("Half album static declaration");
        method.setAccessible(true);
        return method;
    }
}
