package com.nice.mm.runtime.host.homecapsule;

import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.HostProfile;
import java.lang.reflect.Field;
import java.util.List;

/** Reads the same in-memory render sequence as 3180 y0.getView; never calls getItem/storage. */
final class HomeConversationGroups {
    static final int FIRST = 1, LAST = 2, SINGLE = FIRST | LAST;
    private final Class<?> adapterType;
    private final Field source, entries, pinned;
    private Class<?> recyclerType;
    private Field recyclerSource, recyclerEntries;

    HomeConversationGroups(ClassLoader loader) throws ReflectiveOperationException {
        this(loader, HostProfile.V8078_3180);
    }
    HomeConversationGroups(ClassLoader loader, HostProfile profile) throws ReflectiveOperationException {
        boolean v8080 = profile == HostProfile.V8080_3220;
        if (!v8080 && profile != HostProfile.V8078_3180) throw new IllegalArgumentException("Homepage profile unavailable");
        adapterType = Class.forName(v8080 ? "cp5.a1" : "jo5.y0", false, loader);
        source = HostReflection.findField(adapterType, v8080 ? "r" : "q");
        entries = HostReflection.findField(Class.forName(v8080 ? "cp5.f" : "jo5.f", false, loader), "d");
        pinned = HostReflection.findField(Class.forName(v8080 ? "cp5.a0" : "jo5.z", false, loader), "q");
        if (v8080) {
            recyclerType = Class.forName("ip5.v", false, loader);
            recyclerSource = HostReflection.findField(recyclerType, "I");
            recyclerEntries = HostReflection.findField(recyclerSource.getType(), "r");
            if (!List.class.isAssignableFrom(recyclerEntries.getType())) throw new NoSuchFieldException("Homepage recycler render sequence");
        }
        if (pinned.getType() != boolean.class || !List.class.isAssignableFrom(entries.getType()))
            throw new NoSuchFieldException("Homepage render sequence");
    }

    boolean supports(Object adapter) { return adapterType.isInstance(adapter) || recyclerType != null && recyclerType.isInstance(adapter); }

    int edges(Object adapter, int position) throws IllegalAccessException {
        // The adapter may be installed before its first snapshot, or layout may still
        // expose positions from the previous snapshot. Neither invalidates the owner.
        boolean recycler = recyclerType != null && recyclerType.isInstance(adapter);
        Object data = (recycler ? recyclerSource : source).get(adapter);
        Object value = data == null ? null : (recycler ? recyclerEntries : entries).get(data);
        if (!(value instanceof List<?> rows) || position < 0 || position >= rows.size()) return SINGLE;
        Object current = rows.get(position);
        if (!pinned.getDeclaringClass().isInstance(current)) return SINGLE;
        boolean top = pinned.getBoolean(current);
        int edges = 0;
        if (position == 0 || !sameGroup(rows.get(position - 1), top)) edges |= FIRST;
        if (position + 1 == rows.size() || !sameGroup(rows.get(position + 1), top)) edges |= LAST;
        return edges;
    }

    private boolean sameGroup(Object entry, boolean top) throws IllegalAccessException {
        return pinned.getDeclaringClass().isInstance(entry) && pinned.getBoolean(entry) == top;
    }
}
