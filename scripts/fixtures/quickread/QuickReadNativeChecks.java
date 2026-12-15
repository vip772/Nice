package com.nice.mm.runtime;

import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ChatUtilityRuntimeChecks.cursor;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.quickread.NotificationReadAccess;
import com.tencent.mm.storage.f9;
import com.tencent.mm.storage.g9;
import com.tencent.mm.storage.m4;
import com.tencent.wcdb.compat.SQLiteDatabase;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class QuickReadNativeChecks {
    public static void run() throws Exception {
        try (var s = new Session(true); var directory = new HostDirectory()) {
            var context = new AtomicReference<FeatureContext>();
            s.registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals(QuickReadSettings.ID))
                    .findFirst().orElseThrow(), context::set);
            s.values.put(QuickReadSettings.ENABLED.id(), true);
            s.apply();
            var writes = new AtomicInteger();
            SQLiteDatabase.updateCheck = v -> { writes.incrementAndGet(); return "voice:3200:1".equals(v.getAsString("content")); };
            kh5.z.reader = (sql, args) -> {
                if (sql.startsWith("SELECT username")) return cursor(new Object[]{"c",1,0,0,0,0,34,0,"voice:3200:0"});
                if (sql.startsWith("SELECT msgId,msgSvrId")) return cursor(new Object[]{7L,55L,34,0,"voice:3200:0"});
                throw new AssertionError(sql);
            };
            for (boolean reject : new boolean[]{false, true}) for (boolean dirty : new boolean[]{false, true}) {
                g9.message = new f9(); g9.message.o = dirty; g9.reject = reject; g9.saves = 0;
                writes.set(0); m4.marked.clear();
                check(NotificationReadAccess.markRead(context.get(), directory, getLoader(), "c", () -> true), "Mark once");
                check(g9.saves == 1 && writes.get() == (reject ? 2 : 1) && m4.marked.equals(java.util.List.of("c")),
                        "Native write or content-checked fallback and conversation");
                if (reject) check(!g9.message.field_content.endsWith(":1") && g9.message.o == dirty, "Restore value and dirty flag");
                try {
                    NotificationReadAccess.markRead(context.get(), directory, getLoader(), "c", () -> false);
                    throw new AssertionError("Expired action accepted");
                } catch (IllegalStateException expected) { check(g9.saves == 1 && m4.marked.size() == 1, "No stale write"); }
            }
        } finally { kh5.z.reader = null; SQLiteDatabase.updateCheck = null; }
        System.out.println("PASS 3220 voice dirty-bit handling, failed-write restore and stale notification action");
    }
    private static ClassLoader getLoader() { return QuickReadNativeChecks.class.getClassLoader(); }
}
