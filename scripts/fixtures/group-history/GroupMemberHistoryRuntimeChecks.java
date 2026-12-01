package com.nice.mm.runtime;

import android.app.Application;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.grouphistory.GroupMemberHistoryFeature;
import com.nice.mm.runtime.features.profile.ProfileExtensionFeature;
import com.tencent.mm.plugin.profile.ui.ContactInfoUI;
import com.tencent.mm.ui.base.preference.Preference;
import com.tencent.mm.ui.chatting.ChattingUIFragment;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Actual installer, registry, budgets and hook managers; only platform/native bodies are fixtures. */
public final class GroupMemberHistoryRuntimeChecks {
    private static final String ID = GroupMemberHistorySettings.ID;
    private static final String KEY = "nice_group_member_history";
    private static final Application APP = new Application();
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }
    private static Object invoke(Method target, Object receiver, Object... args) throws Throwable {
        var hook = nativeHooks.get(target);
        if (hook == null) return original(target, receiver, args);
        return invokeHook(hook, target, receiver, args);
    }
    private static Object invokeHook(XposedInterface.Hooker hook, Method target, Object receiver, Object... args) throws Throwable {
        int[] count = {0};
        var chain = (XposedInterface.Chain) Proxy.newProxyInstance(
                GroupMemberHistoryRuntimeChecks.class.getClassLoader(), new Class<?>[]{XposedInterface.Chain.class},
                (self, method, values) -> switch (method.getName()) {
                    case "getArgs" -> Arrays.asList(args);
                    case "getThisObject" -> receiver;
                    case "proceed", "proceedWith" -> {
                        check(++count[0] == 1, "host executes at most once");
                        Object next = method.getName().equals("proceedWith") ? values[0] : receiver;
                        Object[] arguments = values == null || values.length == 0 ? args : (Object[]) values[values.length - 1];
                        yield original(target, next, arguments);
                    }
                    default -> throw new AssertionError(method);
                });
        return hook.intercept(chain);
    }
    private static Object original(Method target, Object receiver, Object[] args) throws Throwable {
        try { return target.invoke(receiver, args); }
        catch (InvocationTargetException error) { throw error.getCause(); }
    }
    private static Object main(Method method, Object receiver, Object... args) throws Throwable {
        Object[] value = {null}; Throwable[] error = {null};
        Looper.onMain(() -> { try { value[0] = invoke(method, receiver, args); } catch (Throwable t) { error[0] = t; } });
        if (error[0] != null) throw error[0];
        return value[0];
    }
    private static final Method INIT, CLICK, ENTER, EXIT;
    static {
        try {
            INIT = ContactInfoUI.class.getMethod("initView");
            CLICK = ContactInfoUI.class.getMethod("onPreferenceTreeClick", com.tencent.mm.ui.base.preference.q.class, Preference.class);
            ENTER = ChattingUIFragment.class.getMethod("a1");
            EXIT = ChattingUIFragment.class.getMethod("c1");
        } catch (Exception error) { throw new ExceptionInInitializerError(error); }
    }
    private static ContactInfoUI page(String member) {
        var page = new ContactInfoUI();
        page.setIntent(new Intent().putExtra("Contact_ChatRoomId", "room@chatroom").putExtra("Contact_User", member));
        return page;
    }
    private static final class Session implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final ConfigSchema schema = ConfigSchema.standard();
        final Map<String, Object> values = new HashMap<>(schema.defaults());
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        // Narrow real-manager peer subscriptions, not a replacement notification installer.
        final int[] peerEvents = new int[2];
        Session() {
            registry.register(definition(CustomNotificationSettings.ID), c -> {
                c.after(ENTER, call -> peerEvents[0]++);
                c.after(EXIT, call -> peerEvents[1]++);
            });
            registry.register(definition(ID), c -> GroupMemberHistoryFeature.install(c, APP));
            registry.register(definition(ProfileExtensionSettings.ID), c -> ProfileExtensionFeature.install(c, APP));
        }
        void apply() { registry.apply(values, 3180); }
        void enabled(boolean enabled) { values.put(GroupMemberHistorySettings.ENABLED.id(), enabled); apply(); }
        void settle() { Handler.drain(); apply(); Handler.drain(); apply(); }
        public void close() throws Exception {
            registry.close(); Handler.drain(); registry.close(); Handler.drain(); registry.close();
            services.close();
            check(nativeHooks.isEmpty(), "all physical hooks released");
            check(budget(services, RuntimeServices.class, "handles") == 0, "handles released");
            check(budget(services, RuntimeServices.class, "cacheBytes") == 0, "cache weight released");
            check(budget(services, RuntimeServices.class, "cacheEntries") == 0, "cache entries released");
        }
    }
    private static void behavior() throws Throwable {
        try (var s = new Session()) {
            s.apply(); check(nativeHooks.isEmpty(), "default-off has no runtime hooks");
            s.enabled(true); check(nativeHooks.size() == 4, "two modifiers and two shared chat observers installed");
            var handles = (ResourceBudget) field(s.services, RuntimeServices.class, "handles");
            check(handles.used(ID) == 5 && handles.used("chat_binding_observers") == 2 && handles.used() == 7,
                    "five feature handles plus two separately charged physical observer hooks");
            var chat = new ChattingUIFragment(); main(ENTER, chat);
            var page = page("member1");
            var anchor = new Preference(APP); anchor.J("contact_info_sns"); anchor.S("朋友圈");
            page.screen.entries.clear();page.screen.entries.add(anchor);
            main(INIT, page);
            var row = page.screen.h(KEY);
            check(row != null && page.screen.entries.get(0) == row, "entry inserted before business row");
            main(INIT, page); check(page.screen.entries.size() == 2, "repeated init reuses row");
            check(Boolean.TRUE.equals(main(CLICK, page, page.screen, row)), "own click consumed");
            check(page.clickCalls == 0, "own click does not run unrelated host click");
            check(page.launched != null && page.launched.component.getName().endsWith("SelectedMemberChattingRecordUI"), "native history Activity");
            check("room@chatroom".equals(page.launched.getStringExtra("RoomInfo_Id")) &&
                    "member1".equals(page.launched.getStringExtra("room_member")) &&
                    "查看群成员消息历史".equals(page.launched.getStringExtra("title")), "source Intent extras preserved");
            main(CLICK, page, page.screen, anchor); check(page.clickCalls == 1, "other click passes once");
            main(EXIT, chat); var outside = page("member2"); main(INIT, outside);
            check(outside.screen.h(KEY) == null, "source current-chat gate rejects after chat exit");
            main(ENTER, chat);
            var fail = page("member3");fail.failInit = true;
            try { main(INIT, fail); throw new AssertionError("host failure expected"); }
            catch (IllegalArgumentException expected) { }
            check(fail.screen.h(KEY) == null, "no injection after failed native init");
            var list = new android.widget.ListView(page);list.adapter = page.screen;page.window.decor = list;
            main(INIT, page);check(page.screen.h(KEY) == row, "native adapter path reuses same entry");
            var oldScreen = page.screen; page.window.decor = null;
            page.screen = new com.tencent.mm.ui.base.preference.g0();main(INIT, page);
            check(oldScreen.h(KEY) == null && page.screen.h(KEY) != null, "screen rebuild retires only its old row");
            s.enabled(false);
            check(budget(s.services, RuntimeServices.class, "cacheBytes") == GroupMemberHistorySettings.STATE_BYTES, "UI debt stays charged before main cleanup");
            s.settle();check(page.screen.h(KEY) == null, "disable removes owned entry");
            check(s.errors.isEmpty(), "normal behavior errors: " + s.errors);
        }
        System.out.println("PASS real installer default-off, source gate, injection/rebuild, both preference paths, click extras and failure propagation");
    }
    private static void coexistence() throws Throwable {
        for (boolean profileFirst : new boolean[]{false, true}) try (var s = new Session()) {
            if (profileFirst) {s.values.put(ProfileExtensionSettings.SHOW_ID.id(), true);s.apply();}
            s.enabled(true);
            s.values.put(ProfileExtensionSettings.SHOW_ID.id(), true);s.apply();
            var chat = new ChattingUIFragment(); main(ENTER, chat);
            var page = page("member1");main(INIT, page);
            var room = new com.tencent.mm.chatroom.ui.ChatroomInfoUI();
            room.setIntent(new Intent().putExtra("RoomInfo_Id", "room@chatroom"));
            main(room.getClass().getMethod("initView"), room);Handler.drain();
            check(page.screen.h(KEY) != null && ((com.tencent.mm.ui.base.preference.g0) room.getPreferenceScreen()).h("nice_profile_id") != null,
                    "ContactInfoUI history and ChatroomInfoUI ID independently injected");
            for (int i=0;i<20;i++) {
                s.enabled(false);s.settle();
                check(nativeHooks.containsKey(room.getClass().getMethod("initView")), "profile hook survives history close");
                s.enabled(true);main(ENTER, chat);main(INIT, page);
                check(page.screen.h(KEY) != null, "history reopens after generation cleanup");
            }
            s.values.put(ProfileExtensionSettings.SHOW_ID.id(), false);s.apply();s.settle();
            check(page.screen.h(KEY) != null && nativeHooks.containsKey(INIT), "history survives profile close");
            check(s.errors.isEmpty(), "coexistence errors: " + s.errors);
        }
        System.out.println("PASS real ProfileExtension installer coexistence, both enable orders and 40 history disable/re-enable cycles");
    }
    private static void generationsAndSharing() throws Throwable {
        for (boolean peerFirst : new boolean[]{false, true}) try (var s = new Session()) {
            if (peerFirst) { s.values.put(CustomNotificationSettings.ENABLED.id(), true); s.apply(); }
            s.enabled(true);
            s.values.put(CustomNotificationSettings.ENABLED.id(), true); s.apply();
            check(nativeHooks.size() == 4, "peer after subscriptions reuse the same two physical chat hooks");
            var chat = new ChattingUIFragment(); main(ENTER, chat);
            check(chat.enter == 1 && s.peerEvents[0] == 1, "shared observer chain executes host and peer once");
            var page = page("first"); main(INIT, page);
            var staleInit = nativeHooks.get(INIT);
            var staleClick = nativeHooks.get(CLICK);
            var staleRow = page.screen.h(KEY);
            s.enabled(false); s.settle();
            main(EXIT, chat); main(ENTER, chat);
            check(s.peerEvents[0] == 2 && s.peerEvents[1] == 1, "peer observers survive history close");
            s.enabled(true); main(ENTER, chat); main(INIT, page);
            var newRow = page.screen.h(KEY);
            check(newRow != null && newRow != staleRow, "new generation owns a fresh row");
            Throwable[] error = {null};
            Looper.onMain(() -> { try {
                var ignored = page("late"); invokeHook(staleInit, INIT, ignored);
                check(ignored.screen.h(KEY) == null, "late old-generation init cannot inject");
                invokeHook(staleClick, CLICK, page, page.screen, staleRow);
                check(page.launched == null && page.screen.h(KEY) == newRow,
                        "late click neither launches nor removes the new generation row");
            } catch (Throwable t) { error[0] = t; } });
            if (error[0] != null) throw error[0];
            int attemptsBefore = attempts;
            s.values.put(ConfigSchema.LOGGING_ENABLED.id(), true); s.apply();
            check(attempts == attemptsBefore && page.screen.h(KEY) == newRow,
                    "unrelated configuration does not reinstall history");
            s.values.put(CustomNotificationSettings.ENABLED.id(), false); s.apply();
            main(EXIT, chat); main(ENTER, chat);
            check(nativeHooks.size() == 4 && s.peerEvents[1] == 1, "history survives peer close without invoking a retired subscription");
            chat.talker = "other@chatroom"; main(ENTER, chat);
            page.setIntent(new Intent().putExtra("Contact_ChatRoomId", "other@chatroom").putExtra("Contact_User", "second"));
            main(CLICK, page, page.screen, newRow);
            check("other@chatroom".equals(page.launched.getStringExtra("RoomInfo_Id")) &&
                    "second".equals(page.launched.getStringExtra("room_member")), "click reads current identity, not a captured member/account snapshot");
            s.registry.apply(s.values, 1); Handler.drain(); s.registry.apply(s.values, 1);
            check(nativeHooks.isEmpty(), "unsupported host version uninstalls native hooks");
            s.apply(); main(ENTER, chat);
            var restored = com.nice.mm.core.config.ConfigCodec.decode(s.schema,
                    com.nice.mm.core.config.ConfigCodec.encode(s.schema, s.values, true), true);
            s.enabled(false); s.settle(); s.values.clear(); s.values.putAll(restored); s.apply();
            chat.talker = "room@chatroom"; main(ENTER, chat); var restoredPage = page("restored"); main(INIT, restoredPage);
            check(restoredPage.screen.h(KEY) != null, "real restored backup reactivates the production installer");
            check(s.errors.isEmpty(), "generation/sharing errors: " + s.errors);
        }
        System.out.println("PASS real-manager shared chat subscriptions both orders, stale callbacks, unrelated config, current identity, host-version gate and restored installer");
    }
    private static void failures() throws Throwable {
        for (int stage=1;stage<=4;stage++) {
            attempts=0;failAt=stage;
            try (var s = new Session()) {
                s.enabled(true);s.values.put(GroupMemberHistorySettings.ENABLED.id(), false);s.settle();
                check(nativeHooks.isEmpty(), "partial installation rollback at hook " + stage);
            } finally { failAt=-1; }
        }
        try (var s = new Session()) {
            s.enabled(true);main(ENTER, new ChattingUIFragment());
            var page=page("member");main(INIT,page);page.screen.failRemove=true;
            s.enabled(false);Handler.drain();s.apply();
            check(budget(s.services, RuntimeServices.class, "cacheBytes") == GroupMemberHistorySettings.STATE_BYTES, "failed cleanup retains weighted state");
            s.enabled(true);check(nativeHooks.isEmpty(), "new generation cannot bypass old UI debt");
            page.screen.failRemove=false;s.settle();s.apply();
            main(ENTER,new ChattingUIFragment());main(INIT,page);
            check(page.screen.h(KEY)!=null && nativeHooks.size()==4, "cleanup retry allows fresh generation");
        }
        try (var s = new Session()) {
            var bytes=(ResourceBudget)field(s.services,RuntimeServices.class,"cacheBytes");
            try(var permit=bytes.reserve(ID,GroupMemberHistorySettings.STATE_BYTES)) {
                s.enabled(true);check(nativeHooks.isEmpty(),"cache capacity rejection precedes native hooks");
                s.values.put(GroupMemberHistorySettings.ENABLED.id(),false);s.settle();
            }
        }
        try (var s = new Session()) {
            s.enabled(true);main(ENTER,new ChattingUIFragment());
            List<ContactInfoUI> retained = new ArrayList<>();
            for(int i=0;i<33;i++){var p=page("member"+i);retained.add(p);main(INIT,p);}
            check(retained.subList(0,32).stream().allMatch(p->p.screen.h(KEY)!=null) && retained.get(32).screen.h(KEY)==null,
                    "32 weak profile owners at capacity; extra profile rejected without evicting entries");
            s.enabled(false);s.settle();check(retained.stream().allMatch(p->p.screen.h(KEY)==null),"capacity path releases every accepted row");
        }
        try (var s = new Session()) {
            s.enabled(true); main(ENTER, new ChattingUIFragment());
            var page = page("inserted-then-failed"); page.screen.failAfterAdd = true;
            main(INIT, page);
            check(page.screen.h(KEY) != null, "native insertion can fail after attaching the row");
            Handler.rejecting = true;
            try {
                s.enabled(false);
                check(budget(s.services, RuntimeServices.class, "cacheBytes") == GroupMemberHistorySettings.STATE_BYTES &&
                        page.screen.h(KEY) != null, "rejected main queue retains UI ownership and weighted debt");
            } finally { Handler.rejecting = false; }
            s.settle(); check(page.screen.h(KEY) == null, "retry removes partially inserted owned row");
        }
        System.out.println("PASS hook install rollback 1..4, partial native insertion, rejected cleanup queue, deferred debt/retry, reopen gating and real capacity rejection");
    }
    public static void main(String[] args) throws Throwable {
        behavior();coexistence();generationsAndSharing();failures();
        System.out.println("PASS group history runtime production checks; native/Android boundaries remain fixtures, not ART/device acceptance");
    }
}