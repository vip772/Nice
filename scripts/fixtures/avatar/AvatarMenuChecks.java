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
    static {
        try {
            CREATE = com.tencent.mm.ui.conversation.s3.class.getMethod("onCreateContextMenu", ContextMenu.class, View.class, ContextMenu.ContextMenuInfo.class);
            CLICK = com.tencent.mm.ui.conversation.q3.class.getMethod("onMMMenuItemSelected", MenuItem.class, int.class);
            DISMISS = com.tencent.mm.ui.conversation.s3.class.getMethod("onDismiss");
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
    private static com.tencent.mm.ui.conversation.s3 owner(String id) {
        var owner = new com.tencent.mm.ui.conversation.s3(); owner.g = id; owner.f = new Activity(); return owner;
    }
    private static void open(Run run, com.tencent.mm.ui.conversation.s3 owner, Menu menu) throws Throwable {
        invoke(CREATE, owner, new Object[]{menu.value, new View(APP), null}, true, 1, args -> null);
        run.settle();
    }
    public static void run() throws Throwable {
        HostDirectory.rows = List.of("friend", "room@chatroom");
        try (Run run = new Run()) {
            run.enable(true);
            Menu first = new Menu(); var friend = owner("friend"); open(run, friend, first);
            check(first.avatar() != null && first.rows.get(0) == first.avatar(), "first menu shows eligible friend at front");
            check(first.avatar().getGroupId() == 3 && first.rows.contains(first.nativeRow), "native menu group/items preserved");
            invoke(CLICK, new com.tencent.mm.ui.conversation.q3(), new Object[]{item(AVATAR, 3), 0}, true, 1, args -> null);
            invoke(DISMISS, friend, new Object[]{}, true, 1, args -> null);
            MenuItem selected = first.avatar();
            invoke(CLICK, new com.tencent.mm.ui.conversation.q3(), new Object[]{selected, 0}, true, 0, args -> null);
            invoke(CLICK, new com.tencent.mm.ui.conversation.q3(), new Object[]{selected, 0}, true, 1, args -> null);
            Menu group = new Menu(); open(run, owner("room@chatroom"), group);
            check(group.avatar() != null, "existing group eligible");
            Menu other = new Menu(); open(run, owner("stranger"), other);
            check(other.avatar() == null && group.avatar() == null, "unmatched target native-only and preceding owned row removed");
            HostDirectory.rows = List.of("friend", "new-friend");
            Menu fresh = new Menu(); open(run, owner("new-friend"), fresh);
            check(fresh.avatar() != null, "asynchronous current-menu refresh admits newly added friend without second long press");
            HostDirectory.rows = List.of("friend");
            for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(friend.f);
            run.settle(); check(fresh.avatar() == null, "removed friend disappears from current menu");
            open(run, friend, first); check(first.avatar() != null, "friend menu restored before query failure");
            HostDirectory.rows = null; // Deterministic database outage: real query adapter throws.
            for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(friend.f);
            run.settle(); check(first.avatar() == null && !run.errors.isEmpty(), "query failure clears stale eligibility and current owned row");
            run.errors.clear(); HostDirectory.rows = List.of("friend", "room@chatroom");
            for (var callback : List.copyOf(APP.lifecycles)) callback.onActivityResumed(friend.f);
            run.settle(); check(first.avatar() != null, "successful query recovers current menu");
            IllegalStateException nativeError = new IllegalStateException("native menu error");
            try { invoke(CREATE, friend, new Object[]{first.value, new View(APP), null}, true, 1, args -> { throw nativeError; }); throw new AssertionError("native error swallowed"); }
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
