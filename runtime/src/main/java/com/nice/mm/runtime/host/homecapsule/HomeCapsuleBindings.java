package com.nice.mm.runtime.host.homecapsule;

import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Exact native row endpoints. Recycler types stay in the host's class loader. */
final class HomeCapsuleBindings {
    final Method[] listBindings;
    final Method recyclerBinding;
    final int rowId, folderRowId;
    private final Field itemView, holderAdapter, holderRecycler;
    private final Method recyclerAdapter;
    private final Class<?> recyclerType, adapterType;

    HomeCapsuleBindings(ClassLoader loader, HostProfile profile) throws ReflectiveOperationException {
        boolean v8080 = profile == HostProfile.V8080_3220;
        if (!v8080 && profile != HostProfile.V8078_3180) throw new IllegalArgumentException("Homepage profile unavailable");
        rowId = v8080 ? 0x7f0a16bf : 0x7f0a16a8;
        folderRowId = v8080 ? 0x7f0a16c0 : 0x7f0a16a9;
        String[] names = v8080 ? new String[]{"cp5.a1"} : new String[]{"jo5.y0", "com.tencent.mm.ui.conversation.o2"};
        listBindings = new Method[names.length];
        for (int i = 0; i < names.length; i++)
            listBindings[i] = method(type(loader, names[i]), "getView", View.class, int.class, View.class, ViewGroup.class);
        if (v8080) {
            Class<?> holder = type(loader, "qw5.s0");
            recyclerBinding = method(type(loader, "ip5.o"), "h", void.class, holder, type(loader, "qw5.c"),
                    int.class, int.class, boolean.class, List.class);
            itemView = HostReflection.findField(holder, "itemView");
            holderAdapter = HostReflection.findField(holder, "f");
            holderRecycler = HostReflection.findField(holder, "m");
            recyclerType = type(loader, "com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView");
            adapterType = type(loader, "ip5.v");
            recyclerAdapter = HostReflection.findMethod(recyclerType, "getAdapter");
            if (!View.class.isAssignableFrom(itemView.getType()) || !ViewGroup.class.isAssignableFrom(recyclerType)
                    || !holderAdapter.getType().isAssignableFrom(adapterType)
                    || !holderRecycler.getType().isAssignableFrom(recyclerType))
                throw new NoSuchFieldException("Homepage recycler owner declaration");
        } else {
            recyclerBinding = null; itemView = null; holderAdapter = null; holderRecycler = null;
            recyclerType = null; adapterType = null; recyclerAdapter = null;
        }
    }
    boolean recycler(View view) { return recyclerType != null && recyclerType.isInstance(view); }
    View row(Object holder) throws IllegalAccessException { return (View) itemView.get(holder); }
    ViewGroup list(Object holder) throws IllegalAccessException { return (ViewGroup) holderRecycler.get(holder); }
    Object adapter(Object holder) throws IllegalAccessException { return holderAdapter.get(holder); }
    Object adapter(ViewGroup list) throws ReflectiveOperationException { return recyclerAdapter.invoke(list); }
    boolean supportsAdapter(Object adapter) { return adapterType != null && adapterType.isInstance(adapter); }
    int position(ViewGroup list, View row) {
        // ip5.o.h writes this exact position tag after binding; AndroidX position APIs are obfuscated.
        Object position = row.getTag(0x7f0a16b3);
        return position instanceof Integer value ? value : -1;
    }
    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }
    private static Method method(Class<?> owner, String name, Class<?> result, Class<?>... args) throws ReflectiveOperationException {
        Method method = HostReflection.findMethod(owner, name, args);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()) || Modifier.isAbstract(method.getModifiers()))
            throw new NoSuchMethodException("Homepage row binding declaration");
        return method;
    }
}
