package com.nice.mm.runtime.host.customnotification;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import java.nio.ByteBuffer;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/** Worker-only source DND semantics; unknown values remain unknown and never enable fallback. */
final class CustomNotificationDnd {
    private final CustomNotificationAccount account;
    private final Class<?> contract;
    private final Method service, store, lookup, muted;
    CustomNotificationDnd(FeatureContext feature, CustomNotificationAccount account, ClassLoader loader) throws Exception {
        this.account = account;
        CustomNotificationTargets targets = new CustomNotificationTargets(feature, loader);
        Class<?> type = targets.type("com.tencent.mm.storage.y3");
        contract = targets.type("tn3.c4");
        service = targets.exact("gp0.j1", "v", targets.type("lp0.a"), true, Class.class);
        store = targets.exact("com.tencent.mm.plugin.messenger.foundation.h2", "cj",
                targets.type("com.tencent.mm.storage.j4"), false);
        lookup = targets.exact("com.tencent.mm.storage.j4", "n", type, false, String.class, boolean.class);
        muted = targets.exact("b41.d2", "S", boolean.class, true, type);
    }
    Boolean read(String talker) throws Exception {
        HostEnvironment.requireWorker();
        if (com.nice.mm.core.feature.CustomNotificationSettings.isGroupTalker(talker)) {
            return account.read("SELECT substr(lvbuff,1,262145) FROM rcontact WHERE username=? LIMIT 1", new String[]{talker}, row ->
                    row.moveToFirst() && !row.isNull(0) ? groupState(row.getBlob(0)) : null);
        }
        // d2.s0's native lookup preserves OpenIM/profile semantics used inside d2.S.
        account.verify();
        Object provider = com.nice.mm.core.host.HostReflection.invoke(service, null, contract);
        if (provider == null) return null;
        Object storage = com.nice.mm.core.host.HostReflection.invoke(store, provider);
        if (storage == null) return null;
        Object contact = com.nice.mm.core.host.HostReflection.invoke(lookup, storage, talker, true);
        if (contact == null) return null;
        Boolean result = (Boolean) com.nice.mm.core.host.HostReflection.invoke(muted, null, contact);
        account.verify();
        return result;
    }
    static Boolean groupState(byte[] bytes) {
        if (bytes == null || bytes.length < 2 || bytes.length > 256 * 1024 || bytes[0] != 123 || bytes[bytes.length - 1] != 125) return null;
        try {
            ByteBuffer buffer = ByteBuffer.wrap(bytes); buffer.position(1);
            buffer.getInt(); buffer.getInt(); skipString(buffer); buffer.getLong(); buffer.getInt();
            skipString(buffer); skipString(buffer); buffer.getInt(); buffer.getInt(); skipString(buffer); skipString(buffer);
            return buffer.getInt() == 0;
        } catch (RuntimeException malformed) { return null; }
    }
    private static void skipString(ByteBuffer buffer) {
        int length = buffer.getShort() & 65535;
        if (length > buffer.remaining()) throw new IllegalArgumentException("Notification contact buffer");
        buffer.position(buffer.position() + length);
    }
}
