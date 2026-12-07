package com.nice.mm.runtime.host.homecapsule;

import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Field;
import java.util.List;

/** Reads the same in-memory render sequence as 3180 y0.getView; never calls getItem/storage. */
final class HomeConversationGroups {
    static final int FIRST = 1, LAST = 2, SINGLE = FIRST | LAST;
    private final Class<?> adapterType;
    private final Field source, entries, pinned;

    HomeConversationGroups(ClassLoader loader) throws ReflectiveOperationException {
        adapterType = Class.forName("jo5.y0", false, loader);
        source = HostReflection.findField(adapterType, "q");
        entries = HostReflection.findField(Class.forName("jo5.f", false, loader), "d");
        pinned = HostReflection.findField(Class.forName("jo5.z", false, loader), "q");
        if (pinned.getType() != boolean.class || !List.class.isAssignableFrom(entries.getType()))
            throw new NoSuchFieldException("Homepage render sequence");
    }

    int edges(Object adapter, int position) throws IllegalAccessException {
        // Other adapters may read a live database cursor in getItem. Do not probe them on UI.
        // Capsule mode retains its legacy adapter; card mode fails closed on an unverified source.
        if (!adapterType.isInstance(adapter))
            throw new IllegalStateException("Unsupported homepage card source");
        Object data = source.get(adapter);
        Object value = data == null ? null : entries.get(data);
        if (!(value instanceof List<?> rows) || position < 0 || position >= rows.size())
            throw new IllegalStateException("Unavailable homepage card position");
        boolean top = pinned.getBoolean(rows.get(position));
        int edges = 0;
        if (position == 0 || pinned.getBoolean(rows.get(position - 1)) != top) edges |= FIRST;
        if (position + 1 == rows.size() || pinned.getBoolean(rows.get(position + 1)) != top) edges |= LAST;
        return edges;
    }
}
