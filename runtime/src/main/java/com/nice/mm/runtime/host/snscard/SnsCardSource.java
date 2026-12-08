package com.nice.mm.runtime.host.snscard;

import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.platform.ListCardVisuals;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Exact 3180 Improve timeline contract. All members resolve on the installation worker. */
final class SnsCardSource {
    static final String MAIN = "com.tencent.mm.plugin.sns.ui.improve.component.ImproveMainUIC";
    static final String CONVERTER = "com.tencent.mm.plugin.sns.ui.improve.component.y0";
    static final String ADAPTER = "com.tencent.mm.plugin.sns.ui.improve.component.h2";
    static final String LIST = "com.tencent.mm.plugin.sns.ui.improve.view.ImproveRecyclerView";
    private final Class<?> itemType, modelType, holderType, adapterType, listType, recycler;
    private final Field main, row, list, item, rows, model, author;
    private final Method adapter, holder, position, headers, listAdapter;
    final Method bind, childAdded, recycle, committed;

    SnsCardSource(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> converter = Class.forName(CONVERTER, false, loader);
        Class<?> mainType = Class.forName(MAIN, false, loader);
        adapterType = Class.forName(ADAPTER, false, loader);
        listType = Class.forName(LIST, false, loader);
        itemType = Class.forName("lk4.b", false, loader);
        modelType = Class.forName("im.t6", false, loader);
        holderType = Class.forName("vv5.s0", false, loader);
        recycler = Class.forName("androidx.recyclerview.widget.RecyclerView", false, loader);
        main = HostReflection.findField(converter, "e");
        row = HostReflection.findField(holderType, "itemView");
        list = HostReflection.findField(holderType, "m");
        item = HostReflection.findField(holderType, "i");
        rows = HostReflection.findField(adapterType, "data");
        model = HostReflection.findField(itemType, "d");
        author = HostReflection.findField(modelType, "field_userName");
        adapter = HostReflection.findMethod(mainType, "L7");
        holder = HostReflection.findMethod(recycler, "x0", View.class);
        listAdapter = HostReflection.findMethod(recycler, "getAdapter");
        position = HostReflection.findMethod(holderType, "getAdapterPosition");
        headers = HostReflection.findMethod(adapterType, "m0");
        bind = converter.getDeclaredMethod("h", holderType, Class.forName("vv5.c", false, loader),
                int.class, int.class, boolean.class, List.class);
        childAdded = listType.getDeclaredMethod("onViewAdded", View.class);
        Class<?> recyclerAdapter = Class.forName("com.tencent.mm.view.recyclerview.WxRecyclerAdapter", false, loader);
        recycle = recyclerAdapter.getDeclaredMethod("onViewRecycled", row.getDeclaringClass());
        committed = adapterType.getDeclaredMethod("q", Class.forName("zs3.s1", false, loader));
        if (main.getType() != mainType || row.getType() != View.class || list.getType() != recycler
                || !ViewGroup.class.isAssignableFrom(listType) || !List.class.isAssignableFrom(rows.getType())
                || !modelType.isAssignableFrom(model.getType()) || author.getType() != String.class
                || adapter.getReturnType() != adapterType || holder.getReturnType() != row.getDeclaringClass()
                || !adapterType.getMethod(recycle.getName(), recycle.getParameterTypes()).equals(recycle)
                || position.getReturnType() != int.class || headers.getReturnType() != int.class)
            throw new NoSuchFieldException("Moments card memory contract");
        for (Method method : new Method[]{bind, childAdded, recycle, committed})
            if (method.getReturnType() != void.class || Modifier.isStatic(method.getModifiers())
                    || Modifier.isAbstract(method.getModifiers())) throw new NoSuchMethodException("Moments card binding contract");
    }

    boolean isAdapter(Object value) { return adapterType.isInstance(value); }
    boolean isItem(Object value) { return itemType.isInstance(value); }
    boolean isRecycler(View view) { return recycler.isInstance(view); }
    Object listAdapter(ViewGroup list) throws Exception { return HostReflection.invoke(listAdapter, list); }
    boolean isList(View view) { return listType.isInstance(view); }
    View row(Object value) throws IllegalAccessException { return (View) row.get(value); }
    ViewGroup list(Object value) throws IllegalAccessException { return (ViewGroup) list.get(value); }
    Object adapter(Object converter) throws Exception { return HostReflection.invoke(adapter, main.get(converter)); }
    Object holder(ViewGroup parent, View child) throws Exception { return HostReflection.invoke(holder, parent, child); }
    int position(Object holder, Object adapter) throws Exception {
        int actual = ((Number) HostReflection.invoke(position, holder)).intValue();
        return actual < 0 ? -1 : actual - ((Number) HostReflection.invoke(headers, adapter)).intValue();
    }
    Object item(Object holder) throws IllegalAccessException { return holderType.isInstance(holder) ? item.get(holder) : null; }

    List<?> rows(Object value) throws IllegalAccessException {
        Object data = adapterType.isInstance(value) ? rows.get(value) : null;
        if (!(data instanceof List<?> result)) throw new IllegalStateException("Moments render sequence unavailable");
        return result;
    }
    int edges(List<?> values, int index, Object expected) throws IllegalAccessException {
        if (index < 0 || index >= values.size() || values.get(index) != expected) return -1;
        String name = author(expected);
        if (name == null) return ListCardVisuals.SINGLE;
        int result = 0;
        if (index == 0 || !name.equals(author(values.get(index - 1)))) result |= ListCardVisuals.FIRST;
        if (index + 1 == values.size() || !name.equals(author(values.get(index + 1)))) result |= ListCardVisuals.LAST;
        return result;
    }
    private String author(Object value) throws IllegalAccessException {
        if (!itemType.isInstance(value)) return null; // Header/loading/unknown rows break groups.
        Object info = model.get(value);
        if (!modelType.isInstance(info)) return null;
        String name = (String) author.get(info); // Scalar field only: no lazy protobuf, storage, nickname or SQL.
        return name == null || name.length() > 256 || name.isBlank() ? null : name;
    }
}
