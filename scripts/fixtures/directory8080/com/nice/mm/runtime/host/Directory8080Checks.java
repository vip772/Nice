package com.nice.mm.runtime.host;

import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostProfile;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

public final class Directory8080Checks {
    private static int assertions;
    private static void check(boolean condition) {
        assertions++;
        if (!condition) throw new AssertionError("directory assertion " + assertions);
    }
    private interface Action { void run() throws Exception; }
    private static void rejects(Class<? extends Throwable> type, Action action) throws Exception {
        try { action.run(); }
        catch (Throwable failure) { check(type.isInstance(failure)); return; }
        throw new AssertionError("Expected " + type.getSimpleName());
    }
    public static void main(String[] arguments) throws Exception {
        ClassLoader loader = Directory8080Checks.class.getClassLoader();
        Thread.currentThread().setName("main");
        rejects(IllegalStateException.class, () -> new HostDirectory(loader, HostProfile.V8080_3220));
        Thread.currentThread().setName("directory-worker");
        rejects(UnsupportedOperationException.class, () -> new HostDirectory(loader, HostProfile.UNKNOWN));
        // The old constructor remains an explicit 8078 compatibility entry.
        try (HostDirectory legacy = new HostDirectory(loader)) {
            check(legacy.account().equals("alice"));
            check(legacy.displayName("friend").equals("已备注"));
            check(legacy.members("room@chatroom").size() == 301);
        }
        for (int cycle = 0; cycle < 20; cycle++) {
            zp0.j1.storage = null;
            HostDirectory directory = new HostDirectory(loader, HostProfile.V8080_3220);
            rejects(HostNotReadyException.class, directory::account);
            zp0.j1.storage = new zp0.b0();
            rejects(HostNotReadyException.class, directory::databaseIdentity);
            ai5.b0 wrapper = new ai5.b0();
            zp0.j1.storage.f = wrapper;
            check(directory.databaseIdentity() == wrapper);
            check(directory.writeDatabaseIdentity() == wrapper.a);
            check(directory.account().equals("alice"));
            check(directory.scriptAccountAlias().equals(new HostDirectory.ScriptAccount("alice", "SelfAlias")));
            check(directory.displayName("friend").equals("已备注"));
            check(directory.avatarUrl("friend").equals("https://example.invalid/friend"));
            check(directory.members("room@chatroom").size() == 301
                    && directory.members("room@chatroom").get(299).equals("member0299"));
            check(directory.scriptUnreadCount(wrapper, "friend", () -> {}) == 3);
            check(directory.scriptUnreadCount(wrapper, null, () -> {}) == 3);
            check(directory.analysisSummary("room@chatroom", 0, 3000, "alice", "message").get("periodTotal").equals(2L));
            check(directory.analysisMessages("room@chatroom", 0, 3000, 10, "message").size() == 2);
            rejects(IllegalArgumentException.class, () -> directory.analysisRanking("room@chatroom", 0, 3000, "alice", "message\" --"));
            HostDirectory.ContactPage page = directory.contactsAfter("", true);
            int friend = page.ids().indexOf("friend");
            check(friend >= 0 && page.names().get(friend).equals("已备注"));
            check(page.labels().contains("工作标签") && page.more());
            w41.v1.result = " 群内名称 ";
            check(directory.memberDisplayName("room@chatroom", "member0001").equals("群内名称"));
            check(w41.v1.member.equals("member0001") && w41.v1.room.equals("room@chatroom"));
            w41.v1.fail = true;
            check(directory.memberDisplayName("room@chatroom", "member0001").equals("成员本名1"));
            w41.v1.fail = false;
            rejects(IllegalArgumentException.class, () -> directory.displayName("x".repeat(513)));
            wrapper.delegate.accountOverride = "bob";
            check(directory.account().equals("bob"));
            ai5.b0 replacement = new ai5.b0();
            zp0.j1.storage.f = replacement;
            check(directory.databaseIdentity() == replacement && directory.account().equals("alice"));
            rejects(IllegalStateException.class, () -> directory.scriptAvatarUrl(wrapper, "friend", true));
            check(wrapper.delegate.opened.get() == wrapper.delegate.closed.get());
            ai5.d0 alternate = new ai5.d0();
            zp0.j1.storage.f = alternate;
            rejects(HostNotReadyException.class, directory::writeDatabaseIdentity);
            alternate.b.b = new Object();
            check(directory.writeDatabaseIdentity() == alternate.b.b);
            alternate.b.a = new Object();
            check(directory.writeDatabaseIdentity() == alternate.b.a);
            zp0.j1.storage.f = replacement;
            Thread.currentThread().setName("main");
            rejects(IllegalStateException.class, directory::account);
            Thread.currentThread().setName("directory-worker");
            directory.close();
            directory.close();
            rejects(RejectedExecutionException.class, directory::databaseIdentity);
            rejects(RejectedExecutionException.class, directory::account);
            check(replacement.delegate.opened.get() == replacement.delegate.closed.get());
        }
        System.out.println("PASS " + assertions + " assertions: real HostDirectory 8078 retention; 8080 exact bindings, "
                + "account/alias/contact/avatar/roster/labels/unread/message SQL, 20 reopen cycles, database/account "
                + "changes, unavailable storage, argument limit, cursor closure, worker and close rejection.");
    }
}
