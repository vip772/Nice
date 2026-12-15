package com.nice.mm.runtime;

import android.app.Activity;
import android.os.Handler;
import android.view.ContextMenu;
import android.view.MenuItem;
import android.view.View;
import com.nice.mm.core.feature.CustomFriendAvatarSettings;
import com.nice.mm.runtime.host.HostDirectory;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static com.nice.mm.runtime.CustomAvatarChecks.*;

/** Production menu/registry/resources; Android Menu and contact database transport are explicit doubles. */
public final class AvatarMenuChecks {
    private static final int AVATAR = 0x7A1001;
    private static final Method CREATE;
    private static final Method CLICK;
    private static final Method DISMISS;
    private static final Class<?> MENU_OWNER = MODERN ? com.tencent.mm.ui.conversation.x3.class : com.tencent.mm.ui.conversation.s3.class;
    private static final Class<?> CLICK_OWNER = MODERN ? com.tencent.mm.ui.conversation.v3.class : com.tencent.mm.ui.conversation.q3.class;
    static {
        try {
            CREATE = MENU_OWNER.getDeclaredMethod("onCreateContextMenu", ContextMenu.class, View.class, ContextMenu.ContextMenuInfo.class);
            CLICK = CLICK_OWNER.getDeclaredMethod("onMMMenuItemSelected", MenuItem.class, int.class);
            DISMISS = MENU_OWNER.getDeclaredMethod("onDismiss");
        } catch (Exception error) { throw new ExceptionInInitializerError(error); }
    }
    private static MenuItem item(int id, int group) {
        return (MenuItem) Proxy.newProxyInstance(AvatarMenuChecks.class.getClassLoader(), new Class<?>[]{MenuItem.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getItemId" -> id;
            case "getGroupId" -> group;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "menu-item-" + id;
            default -> throw new AssertionError(method);
        });
    }
    private static final class Menu {
        Activity activity; // Real ContextMenu/context retains its live Activity; not a production strong reference.
        final List<MenuItem> rows = new ArrayList<>();
        final MenuItem nativeRow = item(17, 3);
        final ContextMenu value = (ContextMenu) Proxy.newProxyInstance(AvatarMenuChecks.class.getClassLoader(), new Class<?>[]{ContextMenu.class}, (proxy, method, args) -> switch (method.getName()) {
            case "size" -> rows.size();
            case "getItem" -> rows.get((Integer) args[0]);
            case "add" -> { MenuItem added = item((Integer) args[1], (Integer) args[0]); rows.add(0, added); yield added; }
            case "removeItem" -> { rows.removeIf(row -> row.getItemId() == (Integer) args[0]); yield null; }
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "fixture-menu";
            default -> throw new AssertionError(method);
        });
        Menu() { rows.add(nativeRow); }
        MenuItem avatar() { return rows.stream().filter(row -> row.getItemId() == AVATAR).findFirst().orElse(null); }
    }
    private record Owner(Object target, Activity activity) {}
    private static Owner owner(String id) throws Exception {
        Object target = MENU_OWNER.getConstructor().newInstance();
        Activity activity = new Activity();
        MENU_OWNER.getField("g").set(target, id);
        MENU_OWNER.getField("f").set(target, activity);
        return new Owner(target, activity);
    }
    private static void open(Run run, Owner owner, Menu menu) throws Throwable {
        menu.activity = owner.activity;
        invoke(CREATE, owner.target, new Object[]{menu.value, new View(APP), null}, true, 1, args -> null);
        run.settle();
    }
    private static void resetDirectory() {
        HostDirectory.rows = List.of("friend", "room@chatroom");
        HostDirectory.nullCursor = false;
        if (HostDirectory.queryRelease != null) HostDirectory.queryRelease.countDown();
        HostDirectory.queryEntered = null; HostDirectory.queryRelease = null;
        HostDirectory.fullQueries = 0; HostDirectory.targetQueries = 0; HostDirectory.closedCursors = 0;
    }
    private static void accountAndLease() throws Throwable {
        try (Run run = new Run()) {
            int opens = android.content.ContentResolver.opens;
            HostDirectory.db = null;
            run.values.put(CustomFriendAvatarSettings.ENABLED.id(), true);
            run.registry.apply(run.values, ENV);
            check(run.registry.waitingForHost() && "WAITING".equals(run.registry.states().get(ID)), "account wait is not an install failure");
            check(HOOKS.isEmpty() && budget(run.services,"capabilityLeases")==0 && budget(run.services,"cacheBytes")==0
                && Handler.pending()==0 && opens==android.content.ContentResolver.opens, "account wait has no image I/O, hooks, menu cleanup or lease debt");
            HostDirectory.db = new HostDirectory.Db();
            run.flush(); run.healthy();
            var old = run.feature;
            var recoveries = new java.util.concurrent.atomic.AtomicInteger();
            run.services.setRecovery(recoveries::incrementAndGet);
            HostDirectory.db = new HostDirectory.Db();
            for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(new Activity());
            run.settle();
            check(!old.isActive() && recoveries.get()==1 && HOOKS.isEmpty(), "account change invalidates old menu and requests recovery once");
            run.flush(); run.healthy();
            check(run.feature != old && budget(run.services,"capabilityLeases")==1, "new account installs with a single directory lease");
            var reader = run.feature;
            var entered = new java.util.concurrent.CountDownLatch(1);
            var release = new java.util.concurrent.CountDownLatch(1);
            HostDirectory.queryRelease=release; HostDirectory.queryEntered=entered;
            try {
                for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(new Activity());
                check(entered.await(5, java.util.concurrent.TimeUnit.SECONDS), "second account reader entered");
                run.values.put(CustomFriendAvatarSettings.ENABLED.id(), false);
                run.registry.apply(run.values, ENV); Handler.drain();
                run.values.put(CustomFriendAvatarSettings.ENABLED.id(), true);
                run.registry.apply(run.values, ENV);
                check(!reader.isActive() && run.feature==reader && HOOKS.isEmpty(), "old reader blocks reopening");
                check(budget(run.services,"capabilityLeases")==1 && budget(run.services,"cacheBytes")==8L*1024*1024,
                    "uncooperative reader retains directory and state, not released images");
            } finally { release.countDown(); }
            run.settle(); run.flush(); run.healthy();
            check(run.feature!=reader && budget(run.services,"capabilityLeases")==1, "actual exit permits clean reinstallation");
        } finally { HostDirectory.db = new HostDirectory.Db(); resetDirectory(); }
        System.out.println("PASS initial WAITING before image I/O, account replacement, canceled directory lease/state charges and re-entry after actual exit");
    }
    private static void startupFailure() throws Throwable {
        HostDirectory.nullCursor = true;
        try (Run run = new Run()) {
            run.enable(true);
            check("ENABLED".equals(run.registry.states().get(ID)), "menu cursor unavailable must not roll back avatar feature");
            check(!run.errors.isEmpty(), "initial menu query failure remains reported");
            var view = image(); bind(run, view, "friend", .1f, args -> null);
            check(view.getDrawable() != view.nativeImage, "legacy avatar remains effective during menu query failure");
            var modern = worker(run, "friend", .1f, 0, new CustomAvatarChecks.ChattingScope());
            var canvas = new android.graphics.Canvas();
            invoke(draw(), modern, new Object[]{canvas}, true, 0, args -> null);
            check(canvas.bitmapDraws == 1, "modern avatar remains effective during menu query failure");
            Menu menu = new Menu(); var friend = owner("friend"); open(run, friend, menu);
            check(menu.avatar() == null && menu.rows.contains(menu.nativeRow), "unavailable menu remains native-only");
            resetDirectory(); run.errors.clear();
            for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(friend.activity);
            run.settle();
            check(menu.avatar() != null, "initial query failure recovers current menu without reinstalling avatar feature");
            java.lang.ref.Reference.reachabilityFence(friend); // Android retains a live Activity; this transport double must too.
            run.healthy();
        } finally { resetDirectory(); }
    }
    private static void snapshotBounds(Run run) throws Exception {
        Object runtime = owned(run.feature, Class.forName("com.nice.mm.runtime.host.avatar.CustomAvatarRuntime"));
        Object menu = field(runtime, "menu");
        var ids = (java.util.Set<?>) field(field(menu, "snapshot"), "ids");
        check(ids.size() <= 4096 && ids.stream().mapToInt(id -> ((String) id).length()).sum() <= 512 * 1024,
            "fallback keeps the original snapshot count/text budget");
    }
    private static void boundedDirectory() throws Throwable {
        var rows = new ArrayList<String>();
        for (int index = 0; index < 4095; index++) rows.add(String.format("contact-%04d", index));
        rows.add("friend"); HostDirectory.rows = rows;
        try (Run run = new Run()) {
            run.enable(true); run.healthy();
            Menu menu = new Menu(); open(run, owner("friend"), menu);
            check(menu.avatar() != null && HostDirectory.targetQueries == 0, "exactly 4096 contacts retain synchronous snapshot eligibility");
        } finally { resetDirectory(); }
        rows.add(0, "contact-extra-0"); rows.add(0, "contact-extra-1"); HostDirectory.rows = rows;
        try (Run run = new Run()) {
            run.enable(true); run.healthy();
            Menu menu = new Menu(); open(run, owner("friend"), menu);
            check(menu.avatar() != null, "friend beyond snapshot count limit retains menu eligibility");
            snapshotBounds(run);
            check(HostDirectory.targetQueries > 0, "overflow target uses bounded worker lookup");
            HostDirectory.rows = List.of();
            for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(new Activity());
            run.settle(); check(menu.avatar() == null, "overflow result removed after contact deletion");
            run.healthy();
        } finally { resetDirectory(); }
        rows.clear();
        for (int index = 0; index < 1024; index++) rows.add(String.format("long-%04d-", index) + "x".repeat(502));
        HostDirectory.rows = rows;
        try (Run run = new Run()) {
            run.enable(true); run.healthy();
            Menu menu = new Menu(); open(run, owner(rows.get(1023)), menu);
            check(menu.avatar() != null && HostDirectory.targetQueries == 0, "exactly 512Ki UTF-16 units fit the snapshot");
        } finally { resetDirectory(); }
        rows.add("long-overflow-" + "x".repeat(498));
        String last = rows.get(rows.size() - 1); HostDirectory.rows = rows;
        try (Run run = new Run()) {
            run.enable(true); run.healthy();
            Menu menu = new Menu(); open(run, owner(last), menu);
            check(menu.avatar() != null, "target beyond snapshot character limit retains menu eligibility");
            snapshotBounds(run);
            run.healthy();
        } finally { resetDirectory(); }
    }
    private static void malformedDirectory() throws Throwable {
        HostDirectory.rows = java.util.Arrays.asList(null, "", " bad ", "bad\nidentity", "x".repeat(513), "friend", "room@chatroom");
        try (Run run = new Run()) {
            run.enable(true); run.healthy();
            Menu menu = new Menu(); open(run, owner("friend"), menu);
            check(menu.avatar() != null, "malformed unrelated contact does not disable valid friend or avatar feature");
            check(HostDirectory.closedCursors > 0, "menu cursors closed on every read");
            run.healthy();
        } finally { resetDirectory(); }
    }
    private static void changedTargetDuringQuery() throws Throwable {
        var rows = new ArrayList<String>();
        for (int index = 0; index < 4097; index++) rows.add(String.format("contact-%04d", index));
        rows.add("late-a"); rows.add("late-b"); HostDirectory.rows = rows;
        try (Run run = new Run()) {
            run.enable(true); run.healthy();
            Menu first = new Menu(); Menu second = new Menu();
            var entered = new java.util.concurrent.CountDownLatch(1);
            var release = new java.util.concurrent.CountDownLatch(1);
            HostDirectory.queryEntered = entered; HostDirectory.queryRelease = release;
            var firstOwner = owner("late-a"); first.activity = firstOwner.activity;
            var secondOwner = owner("late-b"); second.activity = secondOwner.activity;
            invoke(CREATE, firstOwner.target, new Object[]{first.value, new View(APP), null}, true, 1, args -> null);
            try {
                check(entered.await(10, java.util.concurrent.TimeUnit.SECONDS), "worker menu query entered");
                invoke(CREATE, secondOwner.target, new Object[]{second.value, new View(APP), null}, true, 1, args -> null);
            } finally { release.countDown(); }
            run.settle();
            check(first.avatar() == null && second.avatar() != null, "coalesced in-flight menu target change validates the current target without second long press");
            run.healthy();
            run.enable(false);
            check(second.avatar() == null && Handler.pending() == 0, "changed-target menu and queued updates released on close");
        } finally { resetDirectory(); }
    }
    private static void stableMenuIdentity() throws Throwable {
        resetDirectory();
        try (Run run = new Run()) {
            run.enable(true); run.healthy();
            Menu menu = new Menu(); var friend = owner("friend"); menu.activity = friend.activity;
            invoke(CREATE, friend.target, new Object[]{menu.value, new View(APP), null}, true, 1, args -> null);
            MenuItem selected = menu.avatar();
            check(selected != null, "preloaded friend has an immediate menu item");
            run.settle();
            check(menu.avatar() == selected, "unchanged first refresh preserves the exact native MenuItem identity");
            for (int cycle = 0; cycle < 20; cycle++) {
                for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(friend.activity);
                run.settle();
                check(menu.avatar() == selected, "unchanged resumed refresh preserves the selected menu item");
            }
            invoke(DISMISS, friend.target, new Object[]{}, true, 1, args -> null);
            invoke(CLICK, CLICK_OWNER.getConstructor().newInstance(), new Object[]{selected, 0}, true, 0, args -> null);
            run.healthy();
        } finally { resetDirectory(); }
    }
    public static void main(String[] args) throws Throwable {
        switch (args[0]) {
            case "startup" -> startupFailure();
            case "capacity" -> boundedDirectory();
            case "malformed" -> malformedDirectory();
            case "identity" -> stableMenuIdentity();
            default -> throw new AssertionError("unknown menu regression");
        }
        System.out.println("PASS menu regression " + args[0]);
    }
    public static void run() throws Throwable {
        accountAndLease(); startupFailure(); boundedDirectory(); malformedDirectory(); changedTargetDuringQuery(); stableMenuIdentity();
        System.out.println("PASS menu startup null-cursor isolation/core-avatar continuity/recovery, count and text bounds with exact-target fallback, malformed rows and in-flight current-target replacement; transport/scheduling are JVM doubles");
        HostDirectory.rows = List.of("friend", "room@chatroom");
        try (Run run = new Run()) {
            run.enable(true);
            Menu first = new Menu(); var friend = owner("friend"); open(run, friend, first);
            check(first.avatar() != null && first.rows.get(0) == first.avatar(), "first menu shows eligible friend at front");
            check(first.avatar().getGroupId() == 3 && first.rows.contains(first.nativeRow), "native menu group/items preserved");
            Object click = CLICK_OWNER.getConstructor().newInstance();
            invoke(CLICK, click, new Object[]{item(AVATAR, 3), 0}, true, 1, args -> null);
            invoke(DISMISS, friend.target, new Object[]{}, true, 1, args -> null);
            MenuItem selected = first.avatar();
            invoke(CLICK, click, new Object[]{selected, 0}, true, 0, args -> null);
            invoke(CLICK, click, new Object[]{selected, 0}, true, 1, args -> null);
            Menu group = new Menu(); open(run, owner("room@chatroom"), group);
            check(group.avatar() != null, "existing group eligible");
            Menu other = new Menu(); open(run, owner("stranger"), other);
            check(other.avatar() == null && group.avatar() == null, "unmatched target native-only and preceding owned row removed");
            HostDirectory.rows = List.of("friend", "new-friend");
            Menu fresh = new Menu(); open(run, owner("new-friend"), fresh);
            check(fresh.avatar() != null, "asynchronous current-menu refresh admits newly added friend without second long press");
            HostDirectory.rows = List.of("friend");
            for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(friend.activity);
            run.settle(); check(fresh.avatar() == null, "removed friend disappears from current menu");
            open(run, friend, first); check(first.avatar() != null, "friend menu restored before query failure");
            HostDirectory.rows = null; // Deterministic database outage: real query adapter throws.
            for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(friend.activity);
            run.settle(); check(first.avatar() == null && !run.errors.isEmpty(), "query failure clears stale eligibility and current owned row");
            run.errors.clear(); HostDirectory.rows = List.of("friend", "room@chatroom");
            for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(friend.activity);
            run.settle(); check(first.avatar() != null, "successful query recovers current menu");
            IllegalStateException nativeError = new IllegalStateException("native menu error");
            try { invoke(CREATE, friend.target, new Object[]{first.value, new View(APP), null}, true, 1, args -> { throw nativeError; }); throw new AssertionError("native error swallowed"); }
            catch (IllegalStateException actual) { check(actual == nativeError, "same native create error escapes"); }
            run.enable(false); check(first.avatar() == null && first.rows.contains(first.nativeRow), "close removes only owned menu row");
            check(APP.lifecycles.isEmpty() && Handler.pending() == 0, "close unregisters menu lifecycle and callbacks");
        } finally { HostDirectory.rows = List.of("friend", "room@chatroom"); }
        try (Run run = new Run()) {
            run.values.put(CustomFriendAvatarSettings.CONVERSATION_MENU.id(), false); run.enable(true);
            Menu menu = new Menu(); open(run, owner("friend"), menu); check(menu.avatar() == null, "menu switch independent from avatar display");
        }
        System.out.println("PASS actual menu first-show friend/group, owned identity/one-shot click, late snapshot refresh/removal/outage recovery, native failure and independent close; route launch/Android rendering pending device");
    }
}
