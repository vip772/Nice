package com.nice.mm.runtime;

import android.util.SparseArray;
import android.view.View;
import com.nice.mm.core.feature.FeatureInvocation;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicBoolean;

/** Identity of a rendered 3180 or 3220 plus-menu row, not a script callback or a view owner. */
public final class PlusMenuRowStamp {
    private static final int TAG = 0x7e0f4731;
    private final WeakReference<Object> helper, row;
    private final Field positions;
    private final AtomicBoolean registered;

    private PlusMenuRowStamp(Object helper, Object row, Field positions, AtomicBoolean registered) {
        this.helper = new WeakReference<>(helper);
        this.row = new WeakReference<>(row);
        this.positions = positions;
        this.registered = registered;
    }

    public static void bind(View view, Object helper, Object row, Field positions, AtomicBoolean registered) {
        // The actual owner may run after an observer that recorded only the row identity.
        if (view.getTag(TAG) instanceof PlusMenuRowStamp stamp && stamp.helper.get() == helper
                && stamp.row.get() == row && (registered == null || stamp.registered != null)) return;
        view.setTag(TAG, new PlusMenuRowStamp(helper, row, positions, registered));
    }

    /** Rebind an old stamped view when only the pre-existing menu contributors remain. */
    public static void refresh(View view, Object helper, SparseArray<?> rows, int position, Field positions) {
        if (!(view.getTag(TAG) instanceof PlusMenuRowStamp stamp)) return;
        Object row = rows == null ? null : rows.get(position);
        if (row == null) view.setTag(TAG, null);
        else if (stamp.helper.get() != helper || stamp.row.get() != row) bind(view, helper, row, positions, null);
    }

    /** Runs outside feature ordering: an old view cannot select a different row by its former position. */
    static boolean stale(FeatureInvocation call) {
        if (!(call.argument(1) instanceof View view) || !(view.getTag(TAG) instanceof PlusMenuRowStamp stamp)) return false;
        if (stamp.registered != null && !stamp.registered.get()) return true;
        Object receiver = call.receiver(), expected = stamp.row.get();
        if (receiver == null || receiver != stamp.helper.get() || expected == null) return true;
        try {
            return !(stamp.positions.get(receiver) instanceof SparseArray<?> rows)
                    || rows.get((Integer) call.argument(2)) != expected;
        } catch (IllegalAccessException inconsistentBinding) {
            return true;
        }
    }
}
