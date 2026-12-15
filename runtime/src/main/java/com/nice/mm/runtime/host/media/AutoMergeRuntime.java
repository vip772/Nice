package com.nice.mm.runtime.host.media;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.widget.CheckBox;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Uses the host merge click; its sending flag and checkbox must change together. */
public final class AutoMergeRuntime {
    // 3220 counts eligible items asynchronously. A stale run() returns normally, and a hide
    // animation may leave the container visible even when the native count is below three.
    private record RefreshGate(Field ticket, Field count, Field current) {
        boolean eligible(Object task, Activity page) throws IllegalAccessException {
            return ticket.getInt(task) == current.getInt(page) && count.getInt(task) >= 3;
        }
    }
    private record Binding(boolean preview, Method refresh, Field activity, Field container, Field checkbox,
                           Field state, Field adapter, Field media, Field paths, Method type, Field path,
                           RefreshGate gate) { }
    private AutoMergeRuntime() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        MediaBindings.requireHost(context, HostCapability.AUTO_MERGE);
        ClassLoader loader = application.getClassLoader();
        Binding[] bindings = context.hostProfile() == HostProfile.V8080_3220
                ? new Binding[]{resolve(loader, "db3.e0$$e", "db3.a", "l2", "m2", "k2", "v2"),
                                resolve(loader, "db3.s3$$k", null, "V1", "W1", "U1", "x2")}
                : new Binding[]{resolve(loader, "l93.c0$$f", "l93.b0", "j2", "k2", "i2", null),
                                resolve(loader, "l93.q3$$k", null, "U1", "V1", "T1", null)};
        AtomicBoolean reported = new AtomicBoolean();
        for (Binding binding : bindings) context.modify(binding.refresh(), call -> {
            Object result = call.proceed();
            try { apply(context, binding, call.receiver()); }
            catch (Exception failure) { if (reported.compareAndSet(false, true)) context.report(failure); }
            return result;
        });
    }
    private static void apply(FeatureContext context, Binding binding, Object task) throws Exception {
        if (!context.isActive() || Looper.myLooper() != Looper.getMainLooper()
                || !(binding.activity().get(task) instanceof Activity activity)
                || activity.isFinishing() || activity.isDestroyed() || !MediaBindings.chatSend(activity, -1)) return;
        if (binding.gate() != null && !binding.gate().eligible(task, activity)) return;
        View container = (View) binding.container().get(activity);
        CheckBox checkbox = (CheckBox) binding.checkbox().get(activity);
        if (container == null || checkbox == null || container.getVisibility() != View.VISIBLE || !container.isEnabled()
                || !checkbox.isEnabled() || binding.state().getBoolean(activity) || checkbox.isChecked()) return;
        Object listOwner = binding.preview() ? activity : binding.adapter().get(activity);
        if (listOwner == null || !(binding.media().get(listOwner) instanceof List<?> items)) return;
        List<?> paths = binding.preview() ? (List<?>) binding.paths().get(activity) : null;
        // Module traversal budget: at most 100 media and 100 selected paths per native refresh.
        if (items.size() > 100 || paths != null && paths.size() > 100 || binding.preview() && paths == null) return;
        int count = 0;
        for (Object item : items) {
            if (item == null) continue;
            int type = (Integer) MediaBindings.invoke(binding.type(), item);
            if ((type == 1 || type == 2) && (paths == null || paths.contains(binding.path().get(item))) && ++count == 3) break;
        }
        if (count < 3 || !context.isActive()) return;
        if (!container.performClick() || !binding.state().getBoolean(activity) || !checkbox.isChecked())
            throw new IllegalStateException("Host merge state mismatch");
    }
    private static Binding resolve(ClassLoader loader, String taskName, String adapterName, String container,
                                   String checkbox, String state, String revision) throws Exception {
        boolean preview = adapterName == null;
        Class<?> page = MediaBindings.type(loader, "com.tencent.mm.plugin.gallery.ui." + (preview ? "ImagePreviewUI" : "AlbumPreviewUI"));
        Class<?> task = MediaBindings.type(loader, taskName);
        Class<?> media = MediaBindings.type(loader, "com.tencent.mm.plugin.gallery.model.GalleryItem$MediaItem");
        Field adapter = preview ? null : MediaBindings.field(page, "m", MediaBindings.type(loader, adapterName));
        RefreshGate gate = revision == null ? null : new RefreshGate(MediaBindings.field(task, "e", int.class),
                MediaBindings.field(task, "f", int.class), MediaBindings.field(page, revision, int.class));
        // This abstract host API is invoked on concrete media objects; it is not a Hook target.
        Method mediaType = media.getDeclaredMethod("getType");
        if (mediaType.getReturnType() != int.class || java.lang.reflect.Modifier.isStatic(mediaType.getModifiers()))
            throw new NoSuchMethodException("Media type accessor declaration");
        mediaType.setAccessible(true);
        return new Binding(preview, MediaBindings.method(task, "run", void.class), MediaBindings.field(task, "d", page),
                MediaBindings.field(page, container, View.class), MediaBindings.field(page, checkbox, CheckBox.class),
                MediaBindings.field(page, state, boolean.class), adapter,
                MediaBindings.field(preview ? page : adapter.getType(), preview ? "n" : "g", List.class),
                preview ? MediaBindings.field(page, "m", List.class) : null,
                mediaType, MediaBindings.field(media, "e", String.class), gate);
    }
}
