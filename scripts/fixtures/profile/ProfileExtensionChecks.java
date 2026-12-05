package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.app.Application;
import android.os.Handler;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.runtime.features.antirecall.AntiRecallFeature;
import com.nice.mm.runtime.features.balance.CustomBalanceFeature;
import com.nice.mm.runtime.features.mention.MentionExtensionFeature;
import com.nice.mm.runtime.features.message.MessageDetailsFeature;
import com.nice.mm.runtime.features.profile.ProfileExtensionFeature;
import com.nice.mm.runtime.features.transfer.AutoTransferFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Actual production installer/controller/services. Android, host bodies and native hook entry are
 * fixtures.
 */
public final class ProfileExtensionChecks {
    private static final String ID = ProfileExtensionSettings.ID;
    private static final Application APP = new Application();
    // This fixture supplies exactly these seven installers and their native dependencies.
    // New features have dedicated coexistence suites; adding metadata cannot invent their bodies here.
    private static final List<String> OTHERS = List.of(
            "mention_extension", "anti_recall", "auto_redpacket", "auto_transfer",
            "custom_balance", "script_plugins", "message_details");

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void configure(Map<String, Object> values, String id, boolean enabled) {
        switch (id) {
            case "mention_extension" -> {
                values.put(MentionExtensionSettings.ENABLED.id(), enabled);
                for (var key :
                        List.of(
                                MentionExtensionSettings.ALL,
                                MentionExtensionSettings.HIDDEN,
                                MentionExtensionSettings.EMOJI,
                                MentionExtensionSettings.HIGHLIGHT,
                                MentionExtensionSettings.NOTICE,
                                MentionExtensionSettings.AVATAR)) values.put(key.id(), enabled);
            }
            case "anti_recall" -> {
                values.put(AntiRecallSettings.ENABLED.id(), enabled);
                values.put(AntiRecallSettings.KEEP_SELF.id(), true);
                values.put(AntiRecallSettings.NOTICE.id(), true);
                values.put(AntiRecallSettings.NOTICE_MARKER.id(), true);
            }
            case "auto_redpacket" ->
                    values.putAll(
                            AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", enabled)));
            case "auto_transfer" ->
                    values.putAll(
                            AutoTransferSettings.patch(
                                    values, Map.of("transfer_auto_enable", enabled)));
            case "custom_balance" -> {
                values.put(CustomBalanceSettings.BALANCE_ENABLED.id(), enabled);
                values.put(CustomBalanceSettings.LQT_ENABLED.id(), enabled);
                values.put(CustomBalanceSettings.BALANCE_MODE.id(), "increase");
                values.put(CustomBalanceSettings.BALANCE_AMOUNT.id(), "10.00");
            }
            case "message_details" -> {
                values.put(MessageDetailsSettings.ENABLED.id(), enabled);
                values.put(MessageDetailsSettings.FORMAT.id(), "${time} | ${type}");
            }
            case "script_plugins" -> values.put(ScriptPluginSettings.ENABLED.id(), enabled);
            case "profile_extension" ->
                    ProfileExtensionSettings.ACTIVATION_SWITCHES.forEach(
                            key -> values.put(key.id(), enabled));
            default -> throw new AssertionError(id);
        }
    }

    private static final class Session implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final ConfigSchema schema = ConfigSchema.standard();
        final Map<String, Object> values = new HashMap<>(schema.defaults());
        final java.util.Set<Executable> failedUnhooks = new java.util.HashSet<>();
        final io.github.libxposed.api.XposedInterface nativeApi = api();
        final io.github.libxposed.api.XposedInterface faultApi =
                (io.github.libxposed.api.XposedInterface)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {io.github.libxposed.api.XposedInterface.class},
                                (self, method, args) -> {
                                    try {
                                        Object value = method.invoke(nativeApi, args);
                                        if (!method.getName().equals("hook")) return value;
                                        Executable target = (Executable) args[0];
                                        return Proxy.newProxyInstance(
                                                getClass().getClassLoader(),
                                                new Class<?>[] {
                                                    io.github.libxposed.api.XposedInterface
                                                            .HookBuilder.class
                                                },
                                                (builder, operation, arguments) -> {
                                                    Object result =
                                                            operation.invoke(value, arguments);
                                                    if (!operation.getName().equals("intercept"))
                                                        return builder;
                                                    return Proxy.newProxyInstance(
                                                            getClass().getClassLoader(),
                                                            new Class<?>[] {
                                                                io.github.libxposed.api
                                                                        .XposedInterface.HookHandle
                                                                        .class
                                                            },
                                                            (handle, event, parameters) -> {
                                                                if (event.getName().equals("unhook")
                                                                        && failedUnhooks.contains(
                                                                                target))
                                                                    throw new IllegalStateException(
                                                                            "Owned unhook fixture");
                                                                return event.invoke(
                                                                        result, parameters);
                                                            });
                                                });
                                    } catch (InvocationTargetException failure) {
                                        throw failure.getCause();
                                    }
                                });
        final RuntimeServices services = new RuntimeServices(faultApi, errors::add);
        final FeatureRegistry registry =
                new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        FeatureContext profile;
        int recovery;
        final boolean adapterOnly;
        com.nice.mm.runtime.host.profile.ProfileResources adapter;

        Session() throws Exception {
            this(false);
        }

        Session(boolean only) throws Exception {
            adapterOnly = only;
            var capabilities =
                    (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
            capabilities.register(
                    HostDomains.DIRECTORY,
                    () -> HostDirectory.class.getDeclaredConstructor().newInstance());
            services.setRecovery(() -> recovery++);
            for (var definition : FeatureDefinitions.all())
                if (definition.id().equals(ID) || OTHERS.contains(definition.id())) switch (definition.id()) {
                    case "mention_extension" ->
                            registry.register(
                                    definition, c -> MentionExtensionFeature.install(c, APP));
                    case "anti_recall" ->
                            registry.register(definition, c -> AntiRecallFeature.install(c, APP));
                    case "auto_redpacket" ->
                            install(services, registry, definition, values, new boolean[1]);
                    case "auto_transfer" ->
                            registry.register(definition, c -> AutoTransferFeature.install(c, APP));
                    case "custom_balance" ->
                            registry.register(
                                    definition, c -> CustomBalanceFeature.install(c, APP));
                    case "script_plugins" ->
                            registry.register(
                                    definition,
                                    c ->
                                            com.nice.mm.runtime.features.plugin.ScriptPluginFeature
                                                    .install(c, APP));
                    case "message_details" ->
                            registry.register(definition, c -> MessageDetailsFeature.install(c, APP));
                    case "profile_extension" ->
                            registry.register(
                                    definition,
                                    c -> {
                                        profile = c;
                                        if (adapterOnly)
                                            adapter =
                                                    new com.nice.mm.runtime.host.profile
                                                            .ProfileResources(c);
                                        else ProfileExtensionFeature.install(c, APP);
                                    });
                    default -> throw new AssertionError(definition.id());
                }
        }

        void awaitTasks() throws Exception {
            var shared =
                    (com.nice.mm.core.lifecycle.SharedTasks)
                            field(services, RuntimeServices.class, "tasks");
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            while (true) {
                List<com.nice.mm.core.lifecycle.TaskOwner> owners;
                synchronized (shared) {
                    owners =
                            ((Map<?, ?>) field(shared, shared.getClass(), "owners"))
                                    .values().stream()
                                            .map(v -> (com.nice.mm.core.lifecycle.TaskOwner) v)
                                            .toList();
                }
                if (owners.stream().allMatch(owner -> owner.size() == 0)) return;
                check(System.nanoTime() < deadline, "Owned work exits");
                Thread.sleep(1);
            }
        }

        void apply() throws Exception {
            registry.apply(values, 3180);
            awaitTasks();
            Handler.drain();
            registry.apply(values, 3180);
            awaitTasks();
            Handler.drain();
        }

        void set(String id, boolean value) throws Exception {
            configure(values, id, value);
            apply();
        }

        void others(boolean value) throws Exception {
            OTHERS.forEach(id -> configure(values, id, value));
            apply();
        }

        void healthy() {
            check(errors.isEmpty(), "Unexpected errors " + errors + " states=" + registry.states());
            for (var d : FeatureDefinitions.all())
                if (d.id().equals(ID) || OTHERS.contains(d.id())) check(
                        registry.states()
                                .get(d.id())
                                .equals(d.enabledIn(values) ? "ENABLED" : "DISABLED"),
                        "State " + d.id() + registry.states());
        }

        public void close() throws Exception {
            registry.close();
            awaitTasks();
            Handler.drain();
            registry.close();
            Handler.drain();
            registry.close();
            services.close();
            released(services);
            check(
                    budget(services, RuntimeServices.class, "cacheBytes") == 0,
                    "Cache bytes released");
            check(
                    budget(services, RuntimeServices.class, "cacheEntries") == 0,
                    "Cache entries released");
            check(
                    budget(
                                    null,
                                    com.nice.mm.runtime.host.profile.ProfileResources.class,
                                    "WORK_BYTES")
                            == 0,
                    "Work payload bytes released");
            check(Handler.pending() == 0, "Main queue released");
            check(APP.callbacks() == 0, "Lifecycle listeners released");
        }
    }

    private static void retains(
            Map<Executable, io.github.libxposed.api.XposedInterface.Hooker> previous) {
        previous.forEach(
                (target, hook) ->
                        check(
                                nativeHooks.get(target) == hook,
                                "Unrelated native handle replaced " + target));
    }

    private static void switches() throws Throwable {
        int[] counts = {3, 1, 2, 7, 1};
        for (int bit = 0; bit < 5; bit++)
            try (var s = new Session()) {
                s.apply();
                s.healthy();
                check(nativeHooks.isEmpty(), "All off");
                s.values.put(ProfileExtensionSettings.ACTIVATION_SWITCHES.get(bit).id(), true);
                s.apply();
                s.healthy();
                check(
                        nativeHooks.size() == counts[bit],
                        "Single subfeature target count " + bit + "=" + nativeHooks.size());
                var old = new HashMap<>(nativeHooks);
                s.values.put(ConfigSchema.LOGGING_ENABLED.id(), true);
                s.apply();
                s.healthy();
                retains(old);
                s.set(ID, false);
                s.healthy();
                check(nativeHooks.isEmpty(), "Close single switch");
            }
        System.out.println(
                "PASS all default-off and five independent subfeature installers, no-op general"
                        + " config, exact selected targets 3/1/2/7/1");
    }

    private static void coexistence() throws Throwable {
        for (boolean profileFirst : new boolean[] {false, true})
            for (boolean profileClosesFirst : new boolean[] {false, true})
                try (var s = new Session()) {
                    if (profileFirst) s.set(ID, true);
                    else s.others(true);
                    s.healthy();
                    var previous = new HashMap<>(nativeHooks);
                    if (profileFirst) s.others(true);
                    else s.set(ID, true);
                    s.healthy();
                    retains(previous);
                    check(nativeHooks.size() == 90, "Existing 80 plus profile 10");
                    if (profileClosesFirst) s.set(ID, false);
                    else s.others(false);
                    s.healthy();
                    check(
                            nativeHooks.size() == (profileClosesFirst ? 80 : 10),
                            "Independent close");
                    if (profileClosesFirst) s.others(false);
                    else s.set(ID, false);
                    s.healthy();
                    for (int cycle = 0; cycle < 20; cycle++) {
                        s.set(ID, true);
                        s.healthy();
                        s.set(ID, false);
                        s.healthy();
                        check(nativeHooks.isEmpty(), "Repeated close");
                    }
                }
        System.out.println(
                "PASS existing 80 + profile 10 physical targets; both enable/close orders, 80"
                        + " profile reopen cycles; ownership/cache/main queues released");
    }

    private static void rollback() throws Throwable {
        for (int position = 1; position <= 10; position++)
            try (var s = new Session()) {
                s.others(true);
                s.healthy();
                var baseline = new HashMap<>(nativeHooks);
                configure(s.values, ID, true);
                attempts = 0;
                failAt = position;
                try {
                    s.registry.apply(s.values, 3180);
                    s.awaitTasks();
                    Handler.drain();
                } finally {
                    failAt = -1;
                }
                check(
                        s.registry.states().get(ID).equals("FAILED"),
                        "Install failure surfaced at " + position);
                check(nativeHooks.equals(baseline), "Rollback preserves existing 80");
                s.errors.clear();
                s.apply();
                s.healthy();
                check(nativeHooks.size() == 90, "Explicit install retry");
            } finally {
                failAt = -1;
            }
        System.out.println(
                "PASS each of 10 profile native-install failure positions rolls back independently"
                        + " and explicit retry succeeds");
    }

    private static void reverseFailures() throws Throwable {
        for (String id : OTHERS) {
            try (var s = new Session()) {
                s.set(ID, true);
                s.healthy();
                var baseline = new HashMap<>(nativeHooks);
                configure(s.values, id, true);
                failTarget =
                        switch (id) {
                            case "mention_extension" ->
                                    Class.forName("com.tencent.mm.storage.f9")
                                            .getDeclaredMethod(
                                                    "Bb",
                                                    Class.forName("com.tencent.mm.storage.e9"),
                                                    boolean.class);
                            case "anti_recall" ->
                                    Class.forName("b41.t")
                                            .getDeclaredMethod(
                                                    "c",
                                                    String.class,
                                                    long.class,
                                                    Class.forName("com.tencent.mm.modelbase.p0"),
                                                    String.class,
                                                    String.class,
                                                    String.class);
                            case "auto_redpacket" ->
                                    Class.forName("com.tencent.wcdb.core.Handle")
                                            .getDeclaredMethod(
                                                    "preparedWithMainStatement", String.class);
                            case "auto_transfer" ->
                                    Class.forName("com.tencent.mm.plugin.remittance.model.h1")
                                            .getDeclaredMethod(
                                                    "onGYNetEnd",
                                                    int.class,
                                                    String.class,
                                                    org.json.JSONObject.class);
                            case "script_plugins" ->
                                    Class.forName("com.tencent.mm.plugin.messenger.foundation.a2")
                                            .getDeclaredMethod(
                                                    "b",
                                                    Class.forName("com.tencent.mm.modelbase.p0"),
                                                    Class.forName("pc5.p35"),
                                                    Class.forName("tn3.e5"));
                            case "message_details" ->
                                    android.view.ViewGroup.class.getDeclaredMethod("dispatchTouchEvent", android.view.MotionEvent.class);
                            case "custom_balance" ->
                                    Class.forName("com.robinhood.ticker.TickerView")
                                            .getDeclaredMethod("setText", String.class);
                            default -> throw new AssertionError(id);
                        };
                try {
                    s.apply();
                } finally {
                    failTarget = null;
                }
                check(
                        s.registry.states().get(id).equals("FAILED"),
                        "Existing install failure surfaced " + id);
                check(
                        s.registry.states().get(ID).equals("ENABLED")
                                && nativeHooks.equals(baseline),
                        "Failed existing installer retains active profile");
                s.errors.clear();
                s.apply();
                s.healthy();
                retains(baseline);
            } finally {
                failAt = -1;
                failTarget = null;
            }
        }
        System.out.println(
                "PASS reverse installation failures of all seven existing features preserve active"
                        + " profile targets/state; explicit retries retain profile handles");
    }

    /**
     * API102 boundary: reviewed detail requests may skip the original; all paths run it at most
     * once.
     */
    private static Object dispatch(Method target, Object receiver, Object... arguments)
            throws Throwable {
        int[] calls = {0};
        var chain =
                (io.github.libxposed.api.XposedInterface.Chain)
                        Proxy.newProxyInstance(
                                ProfileExtensionChecks.class.getClassLoader(),
                                new Class<?>[] {
                                    io.github.libxposed.api.XposedInterface.Chain.class
                                },
                                (self, method, values) -> {
                                    return switch (method.getName()) {
                                        case "getArgs" -> java.util.Arrays.asList(arguments);
                                        case "getThisObject" -> receiver;
                                        case "proceed", "proceedWith" -> {
                                            check(
                                                    ++calls[0] == 1,
                                                    "Native body executes at most once");
                                            Object[] next =
                                                    values == null || values.length == 0
                                                            ? arguments
                                                            : (Object[]) values[values.length - 1];
                                            try {
                                                yield target.invoke(
                                                        method.getName().equals("proceedWith")
                                                                ? values[0]
                                                                : receiver,
                                                        next);
                                            } catch (InvocationTargetException failure) {
                                                throw failure.getCause();
                                            }
                                        }
                                        default -> throw new AssertionError(method);
                                    };
                                });
        var hook = nativeHooks.get(target);
        if (hook != null) return hook.intercept(chain);
        try {
            return target.invoke(receiver, arguments);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }

    private static final long JOIN = 1_700_000_000L;

    private static android.database.Cursor cursor(List<String> columns, List<List<Object>> rows) {
        int[] position = {-1};
        boolean[] closed = {false};
        return (android.database.Cursor)
                Proxy.newProxyInstance(
                        ProfileExtensionChecks.class.getClassLoader(),
                        new Class<?>[] {android.database.Cursor.class},
                        (owner, method, args) -> {
                            String name = method.getName();
                            if (name.equals("close")) {
                                closed[0] = true;
                                return null;
                            }
                            if (name.equals("isClosed")) return closed[0];
                            if (name.equals("moveToNext")) return ++position[0] < rows.size();
                            if (name.equals("moveToFirst")) {
                                position[0] = 0;
                                return !rows.isEmpty();
                            }
                            if (name.equals("getColumnCount")) return columns.size();
                            if (name.equals("getColumnName")) return columns.get((Integer) args[0]);
                            if (name.equals("getColumnIndexOrThrow")
                                    || name.equals("getColumnIndex")) {
                                int n = columns.indexOf((String) args[0]);
                                if (n < 0 && name.endsWith("OrThrow"))
                                    throw new IllegalArgumentException();
                                return n;
                            }
                            if (name.equals("getCount")) return rows.size();
                            Object value = rows.get(position[0]).get((Integer) args[0]);
                            return switch (name) {
                                case "isNull" -> value == null;
                                case "getType" ->
                                        value == null
                                                ? 0
                                                : value instanceof Number
                                                        ? 1
                                                        : value instanceof byte[] ? 4 : 3;
                                case "getLong" -> ((Number) value).longValue();
                                case "getInt" -> ((Number) value).intValue();
                                case "getString" -> value == null ? null : value.toString();
                                case "getBlob" -> (byte[]) value;
                                default -> throw new AssertionError(method);
                            };
                        });
    }

    private static byte[] roomData() {
        var out = new java.io.ByteArrayOutputStream();
        var row = new java.io.ByteArrayOutputStream();
        putText(row, 1, "wxid_fixture1");
        putText(row, 4, "wxid_inviter");
        putVar(row, 48);
        putVar(row, JOIN);
        putVar(out, 10);
        putVar(out, row.size());
        out.writeBytes(row.toByteArray());
        return out.toByteArray();
    }

    private static void putVar(java.io.ByteArrayOutputStream out, long value) {
        while (value > 127) {
            out.write((int) (value & 127) | 128);
            value >>>= 7;
        }
        out.write((int) value);
    }

    private static void putText(java.io.ByteArrayOutputStream out, int field, String text) {
        byte[] value = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        putVar(out, (field << 3) | 2);
        putVar(out, value.length);
        out.writeBytes(value);
    }

    private static void setupReader() {
        kh5.z.reader =
                (sql, args) -> {
                    check(
                            android.os.Looper.myLooper() != android.os.Looper.getMainLooper(),
                            "No database read on main");
                    if (sql.equals("PRAGMA table_info(rcontact)"))
                        return cursor(
                                List.of("name"),
                                List.of(List.of("createTime"), List.of("talkerAddTime")));
                    if (sql.startsWith("SELECT createTime"))
                        return cursor(List.of("createTime"), List.of(List.of(JOIN)));
                    if (sql.equals("PRAGMA table_info(chatroom)"))
                        return cursor(List.of("name"), List.of(List.of("roomdata")));
                    if (sql.startsWith("SELECT roomdata"))
                        return cursor(List.of("roomdata"), List.of(List.of(roomData())));
                    if (sql.startsWith("SELECT name FROM sqlite_master"))
                        return cursor(List.of("name"), List.of());
                    throw new AssertionError("Unexpected SQL " + sql);
                };
    }

    private record Page(
            android.app.Activity activity,
            android.widget.LinearLayout root,
            com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference header) {}

    private static Page page(boolean group) {
        var activity = new android.app.Activity();
        activity.setIntent(new android.content.Intent().putExtra("Contact_User", "wxid_fixture1"));
        if (group) activity.getIntent().putExtra("Contact_ChatRoomId", "room@chatroom");
        var root = new android.widget.LinearLayout(activity);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        var header = new com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference();
        var template = new android.widget.TextView(activity);
        template.setText("原生资料");
        template.setOnLongClickListener(header);
        template.setLayoutParams(new android.widget.LinearLayout.LayoutParams(100, 20));
        root.addView(template);
        return new Page(activity, root, header);
    }

    private static void bind(Page page) throws Throwable {
        dispatch(
                page.header.getClass().getDeclaredMethod("B", android.view.View.class),
                page.header,
                page.root);
    }

    private static List<String> texts(Page page) {
        var rows = new ArrayList<String>();
        for (int i = 0; i < page.root.getChildCount(); i++)
            rows.add(((android.widget.TextView) page.root.getChildAt(i)).getText().toString());
        return rows;
    }

    private static void bindMain(Page page) throws Throwable {
        Throwable[] error = {null};
        android.os.Looper.onMain(
                () -> {
                    try {
                        bind(page);
                    } catch (Throwable failure) {
                        error[0] = failure;
                    }
                });
        if (error[0] != null) throw error[0];
    }

    private static void detailResponse(qn.w scene) {
        try {
            scene.d.b.a.f.e.add(new qn.w.Row("wxid_fixture1", (int) JOIN));
            check(scene.d.a.a.e == 0, "Source detail request field e=0");
            var callback =
                    scene.getClass()
                            .getDeclaredMethod(
                                    "onGYNetEnd",
                                    int.class,
                                    int.class,
                                    int.class,
                                    String.class,
                                    com.tencent.mm.network.y0.class,
                                    byte[].class);
            dispatch(callback, scene, 0, 0, 0, "", null, new byte[0]);
            check(
                    scene.hostCalls == 0 && scene.e.calls == 1,
                    "Only owned detail callback bypasses native processing and notifies completion"
                            + " once");
        } catch (Throwable failure) {
            throw new AssertionError(failure);
        }
    }

    private static void business() throws Throwable {
        setupReader();
        com.tencent.mm.modelbase.r1.detail = ProfileExtensionChecks::detailResponse;
        try (var s = new Session()) {
            s.values.put(ProfileExtensionSettings.SHOW_ID.id(), true);
            s.values.put(ProfileExtensionSettings.ADD_TIME.id(), true);
            s.values.put(ProfileExtensionSettings.INVITER.id(), true);
            s.apply();
            s.healthy();
            var page = page(true);
            bindMain(page);
            s.awaitTasks();
            Handler.drain();
            check(
                    texts(page).stream().anyMatch(t -> t.equals("微信 ID：wxid_fixture1")),
                    "Contact ID row");
            check(
                    texts(page).stream().anyMatch(t -> t.startsWith("添加时间：")),
                    "Contact seconds converted and displayed");
            check(texts(page).contains("邀请人：wxid_inviter"), "Native roomdata inviter");
            int count = page.root.getChildCount();
            var unchanged = page.root.getChildAt(1);
            bindMain(page);
            check(
                    page.root.getChildCount() == count && page.root.getChildAt(1) == unchanged,
                    "Unchanged native rebind keeps existing rows without layout churn");
            var group = new com.tencent.mm.chatroom.ui.ChatroomInfoUI();
            group.setIntent(new android.content.Intent().putExtra("RoomInfo_Id", "room@chatroom"));
            var decor = new android.widget.LinearLayout(group);
            decor.setOrientation(android.widget.LinearLayout.VERTICAL);
            var container = new android.widget.LinearLayout(group);
            container.setOrientation(android.widget.LinearLayout.VERTICAL);
            var title = new android.widget.TextView(group);
            title.setText("微信 ID：room@chatroom");
            var sibling = new android.widget.TextView(group);
            sibling.setText("原生群设置");
            int[] nativeClicks = {0};
            android.view.View.OnClickListener parentListener = view -> nativeClicks[0]++;
            android.view.View.OnClickListener siblingListener = view -> nativeClicks[0] += 10;
            container.setOnClickListener(parentListener);
            sibling.setOnClickListener(siblingListener);
            decor.addView(container);
            container.addView(title);
            container.addView(sibling);
            group.window.decor = decor;
            dispatch(group.getClass().getDeclaredMethod("initView"), group);
            Handler.drain();
            check(
                    group.screen.h("nice_profile_id") != null && group.screen.notifications == 1,
                    "Group Preference ID inserted with one native notification");
            var ownClick = title.mListenerInfo.mOnClickListener;
            check(
                    ownClick != null && title.isClickable() && title.getFocusable() == 0,
                    "Rendered ID title has bounded fallback click");
            check(
                    container.mListenerInfo.mOnClickListener == parentListener
                            && sibling.mListenerInfo.mOnClickListener == siblingListener
                            && decor.mListenerInfo.mOnClickListener == null,
                    "Rendered ID binding leaves parents, sibling and list unchanged");
            ownClick.onClick(title);
            check(
                    android.content.ClipboardManager.last.text.toString().equals("room@chatroom")
                            && android.widget.Toast.shown > 0,
                    "Rendered ID click copies source ID and shows confirmation");
            dispatch(group.getClass().getDeclaredMethod("initView"), group);
            Handler.drain();
            check(
                    title.mListenerInfo.mOnClickListener == ownClick,
                    "Repeated native bind reuses own click listener");
            var other = new com.tencent.mm.chatroom.ui.ChatroomInfoUI();
            other.setIntent(new android.content.Intent().putExtra("RoomInfo_Id", "other@chatroom"));
            var otherRoot = new android.widget.LinearLayout(other);
            otherRoot.setOrientation(android.widget.LinearLayout.VERTICAL);
            var otherTitle = new android.widget.TextView(other);
            otherTitle.setText("微信 ID：other@chatroom");
            otherRoot.addView(otherTitle);
            other.window.decor = otherRoot;
            dispatch(other.getClass().getDeclaredMethod("initView"), other);
            Handler.drain();
            android.view.View.OnClickListener replacement = view -> nativeClicks[0] += 100;
            otherTitle.setOnClickListener(replacement);
            otherTitle.setFocusable(1);
            int notificationsBeforeClose = group.screen.notifications;
            s.set(ID, false);
            s.healthy();
            check(page.root.getChildCount() == 1, "Close removes module rows");
            check(
                    group.screen.h("nice_profile_id") == null
                            && group.screen.notifications == notificationsBeforeClose + 1,
                    "Close removes own Preference with one native notification");
            check(
                    title.mListenerInfo.mOnClickListener == null
                            && !title.isClickable()
                            && title.getFocusable() == 16,
                    "Close restores original title listener, clickable and focusable-auto flags");
            check(
                    otherTitle.mListenerInfo.mOnClickListener == replacement
                            && otherTitle.isClickable()
                            && otherTitle.getFocusable() == 1,
                    "Close preserves a newer native listener and its flags");
            check(
                    container.mListenerInfo.mOnClickListener == parentListener
                            && sibling.mListenerInfo.mOnClickListener == siblingListener,
                    "Native parent and sibling handlers remain unchanged after close");
        }
        try (var s = new Session()) {
            s.values.put(ProfileExtensionSettings.JOIN_TIME.id(), true);
            s.apply();
            s.healthy();
            var page = page(true);
            bindMain(page);
            s.awaitTasks();
            Handler.drain();
            s.awaitTasks();
            Handler.drain();
            s.healthy();
            check(
                    texts(page).stream().anyMatch(t -> t.startsWith("进群时间：")),
                    "Native join time persisted and rendered");
        }
        com.tencent.mm.modelbase.r1.detail = null;
        System.out.println(
                "PASS actual header rows/refresh/no duplicates, ID Preference insert/remove,"
                    + " rendered ID copy, no parent/sibling mutations and owned listener restore,"
                    + " off-main createTime and roomdata inviter/join time, owned persistent"
                    + " binding");
    }

    /** Host metadata remains usable when private Android listener inspection is unavailable. */
    private static void nativeHeaderBoundary() throws Throwable {
        setupReader();
        com.tencent.mm.modelbase.r1.detail = ProfileExtensionChecks::detailResponse;
        try (var s = new Session()) {
            s.values.put(ProfileExtensionSettings.ADD_TIME.id(), true);
            s.values.put(ProfileExtensionSettings.INVITER.id(), true);
            s.values.put(ProfileExtensionSettings.JOIN_TIME.id(), true);
            s.values.put(ProfileExtensionSettings.REAL_NAME.id(), true);
            s.apply();
            s.healthy();
            var page = page(true);
            page.activity
                    .getIntent()
                    .putExtra("Contact_User", "")
                    .putExtra("Contact_Username", "wxid_wrong_intent");
            page.header.K = new com.tencent.mm.storage.y3("wxid_fixture1");
            page.header.M = "room@chatroom";
            var template = (android.widget.TextView) page.root.getChildAt(0);
            template.setTextColor(0xFFFFFFFF);
            // Explicit boundary: production cannot rely on reading View.mListenerInfo.
            template.setOnLongClickListener(null);
            page.root.setTag(new qy3.ab(page.header, page.root, template));
            bindMain(page);
            check(
                    texts(page).contains("实名尾字：未知"),
                    "Native holder renders real-name unknown before any data response");
            s.awaitTasks();
            Handler.drain();
            s.awaitTasks();
            Handler.drain();
            check(
                    texts(page).stream().anyMatch(t -> t.startsWith("添加时间：")),
                    "Native bound contact overrides blank/stale Intent for contact query and"
                            + " refresh");
            check(
                    texts(page).contains("邀请人：wxid_inviter"),
                    "Native group and member identity drive inviter query and refresh");
            check(
                    texts(page).stream().anyMatch(t -> t.startsWith("进群时间：")),
                    "Native group and member identity drive join time query and refresh");
            for (int i = 1; i < page.root.getChildCount(); i++) {
                var row = (android.widget.TextView) page.root.getChildAt(i);
                check(
                        row.getTextColors() == template.getTextColors(),
                        "Default row color inherits native theme, including dark mode");
                check(
                        row.mListenerInfo.mOnTouchListener == ((qy3.ab) page.root.getTag()).I,
                        "Native holder touch behavior copied without private reflection");
            }
            template.setTextColor(0xFF000000);
            bindMain(page);
            for (int i = 1; i < page.root.getChildCount(); i++)
                check(
                        ((android.widget.TextView) page.root.getChildAt(i)).getTextColors()
                                == template.getTextColors(),
                        "Native theme change refreshes inherited row colors");
            s.healthy();
            s.set(ID, false);
            check(page.root.getChildCount() == 1, "Native holder rows removed on close");
            s.values.put(ProfileExtensionSettings.REAL_NAME.id(), true);
            s.values.put(ProfileExtensionSettings.REAL_COLOR.id(), "#FF123456,#FFABCDEF");
            s.apply();
            bindMain(page);
            check(
                    page.root.getChildCount() == 2
                            && ((android.widget.TextView) page.root.getChildAt(1))
                                            .getPaint()
                                            .getShader()
                                    != null,
                    "Custom gradient retained instead of inheriting theme");
        }
        com.tencent.mm.modelbase.r1.detail = null;
        System.out.println(
                "PASS native holder without private Android listener inspection, bound"
                    + " contact/group identity, synchronous unknown and three asynchronous rows,"
                    + " independent close");
    }

    private static void addTimeFallback() throws Throwable {
        setupReader();
        var normalReader = kh5.z.reader;
        var reads = new ArrayList<String>();
        kh5.z.reader =
                (sql, args) -> {
                    if (sql.startsWith("SELECT createTime")) {
                        reads.add(args[0]);
                        return cursor(List.of("createTime"), List.of(List.of(0L)));
                    }
                    if (sql.startsWith("SELECT talkerAddTime")) {
                        reads.add(args[0]);
                        return cursor(List.of("talkerAddTime"), List.of(List.of(JOIN)));
                    }
                    return normalReader.apply(sql, args);
                };
        try (var s = new Session()) {
            s.values.put(ProfileExtensionSettings.ADD_TIME.id(), true);
            s.apply();
            var page = page(false);
            page.activity
                    .getIntent()
                    .putExtra("Contact_User", "")
                    .putExtra("Contact_Username", " wxid_fixture1 ");
            bindMain(page);
            s.awaitTasks();
            Handler.drain();
            check(
                    texts(page).stream().anyMatch(t -> t.startsWith("添加时间：")),
                    "Valid talkerAddTime used when present createTime has no value");
            check(
                    reads.equals(List.of("wxid_fixture1", "wxid_fixture1")),
                    "Only selected contact queried, at most two date reads");
            int count = reads.size();
            bindMain(page);
            s.awaitTasks();
            Handler.drain();
            check(reads.size() == count, "Successful date remains cached on repeated bind");
            s.healthy();
        } finally {
            kh5.z.reader = normalReader;
        }
        System.out.println(
                "PASS blank primary Intent fallback, createTime=0 uses talkerAddTime,"
                        + " bounded selected-contact query and no repeated date reads");
    }

    private static void realName() throws Throwable {
        com.tencent.mm.modelbase.r1.sent.clear();
        try (var s = new Session()) {
            s.values.put(ProfileExtensionSettings.REAL_NAME.id(), true);
            s.apply();
            s.healthy();
            var page = page(true);
            bindMain(page);
            s.awaitTasks();
            Handler.drain();
            var scene =
                    (com.tencent.mm.plugin.remittance.model.i)
                            com.tencent.mm.modelbase.r1.sent.get(0);
            scene.r.f = "**王";
            var callback =
                    scene.getClass()
                            .getDeclaredMethod(
                                    "H",
                                    int.class,
                                    int.class,
                                    int.class,
                                    String.class,
                                    com.tencent.mm.network.y0.class,
                                    byte[].class);
            dispatch(callback, scene, 0, 0, 0, "", null, new byte[0]);
            s.awaitTasks();
            Handler.drain();
            s.awaitTasks();
            check(scene.calls == 1, "Real name native callback executes once");
            check(texts(page).contains("实名尾字：可能是个王"), "Real name query response rendered");
            s.set(ID, false);
            s.healthy();
            s.values.put(ProfileExtensionSettings.REAL_NAME.id(), true);
            s.apply();
            s.healthy();
            int sent = com.tencent.mm.modelbase.r1.sent.size();
            var reopened = page(true);
            bindMain(reopened);
            s.awaitTasks();
            Handler.drain();
            check(
                    texts(reopened).contains("实名尾字：可能是个王")
                            && com.tencent.mm.modelbase.r1.sent.size() == sent,
                    "Persistent cached masked name after reopen, no duplicate query");
            var fresh = page(false);
            fresh.activity.getIntent().putExtra("Contact_User", "wxid_late1");
            bindMain(fresh);
            s.awaitTasks();
            Handler.drain();
            var late =
                    (com.tencent.mm.plugin.remittance.model.i)
                            com.tencent.mm.modelbase.r1.sent.get(
                                    com.tencent.mm.modelbase.r1.sent.size() - 1);
            s.set(ID, false);
            s.healthy();
            late.r.f = "**李";
            dispatch(callback, late, 0, 0, 0, "", null, new byte[0]);
            Handler.drain();
            check(
                    fresh.root.getChildCount() == 1,
                    "Late real-name callback cannot revive closed rows");
        }
        System.out.println(
                "PASS real-name native response/normalization, persistent cache and reopen, pending"
                        + " cancellation and late-callback isolation");
    }

    private static void faults() throws Throwable {
        var header =
                com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference.class
                        .getDeclaredMethod("B", android.view.View.class);
        try (var s = new Session()) {
            s.others(true);
            s.set(ID, true);
            s.healthy();
            s.failedUnhooks.add(header);
            configure(s.values, ID, false);
            s.registry.apply(s.values, 3180);
            s.awaitTasks();
            Handler.drain();
            check(
                    s.registry.states().get(ID).equals("FAILED") && nativeHooks.size() == 81,
                    "Failed profile unhook keeps only own target plus existing 80");
            var targets =
                    (RuntimeServices.ModificationTargets)
                            field(s.services, RuntimeServices.class, "modifying");
            check(targets.used(ID) == 1, "Failed native unhook retains profile target budget");
            configure(s.values, ID, true);
            s.registry.apply(s.values, 3180);
            s.awaitTasks();
            Handler.drain();
            check(
                    s.registry.states().get(ID).equals("FAILED") && nativeHooks.size() == 81,
                    "Old unhook failure blocks new generation");
            s.failedUnhooks.clear();
            s.errors.clear();
            s.apply();
            s.healthy();
            check(nativeHooks.size() == 90, "Explicit cleanup and reinstall retry");
        }
        var definition =
                FeatureDefinitions.all().stream()
                        .filter(d -> d.id().equals(ID))
                        .findFirst()
                        .orElseThrow();
        try (var s = new Session()) {
            s.others(true);
            var baseline = new HashMap<>(nativeHooks);
            var budget =
                    (com.nice.mm.core.lifecycle.ResourceBudget)
                            field(s.services, RuntimeServices.class, "cacheBytes");
            var permit = budget.reserve(ID, definition.budget().cacheBytes());
            try {
                configure(s.values, ID, true);
                s.registry.apply(s.values, 3180);
                s.awaitTasks();
                Handler.drain();
                check(
                        s.registry.states().get(ID).equals("FAILED")
                                && nativeHooks.equals(baseline),
                        "Profile cache capacity denial rolls back without changing other targets");
            } finally {
                permit.close();
            }
            s.errors.clear();
            s.apply();
            s.healthy();
        }
        try (var s = new Session()) {
            s.others(true);
            s.healthy();
            var otherHandles = new HashMap<>(nativeHooks);
            s.set(ID, true);
            s.healthy();
            var previous = new HashMap<>(nativeHooks);
            s.values.put(ProfileExtensionSettings.PREFIX.id(), "此人姓");
            s.apply();
            s.healthy();
            retains(otherHandles);
            check(
                    nativeHooks.get(header) != previous.get(header),
                    "Own configuration reinstalled own generation");
        }
        try (var s = new Session()) {
            s.values.put(ProfileExtensionSettings.REAL_NAME.id(), true);
            s.apply();
            s.healthy();
            var page = page(false);
            page.activity.getIntent().putExtra("Contact_User", "wxid_cancel1");
            bindMain(page);
            s.awaitTasks();
            Handler.drain();
            com.tencent.mm.modelbase.r1.failCancel = true;
            try {
                configure(s.values, ID, false);
                s.registry.apply(s.values, 3180);
                s.awaitTasks();
                Handler.drain();
                check(
                        s.registry.states().get(ID).equals("FAILED"),
                        "Native cancel failure not reported released");
                configure(s.values, ID, true);
                s.registry.apply(s.values, 3180);
                s.awaitTasks();
                Handler.drain();
                check(
                        s.registry.states().get(ID).equals("FAILED"),
                        "Pending native cancel blocks reinstall");
            } finally {
                com.tencent.mm.modelbase.r1.failCancel = false;
            }
            s.errors.clear();
            s.apply();
            s.healthy();
            b41.y1.current = "other-account";
            try {
                var fresh = page(false);
                fresh.activity.getIntent().putExtra("Contact_User", "wxid_account1");
                int sent = com.tencent.mm.modelbase.r1.sent.size();
                bindMain(fresh);
                s.awaitTasks();
                Handler.drain();
                check(
                        s.recovery > 0 && com.tencent.mm.modelbase.r1.sent.size() == sent,
                        "Account change requests control recovery and sends no stale query");
            } finally {
                b41.y1.current = "fixture-account";
            }
        }
        System.out.println(
                "PASS profile capacity rejection, native-unhook/cancel failure ownership and retry,"
                    + " own config reinstall with other handles retained, account-change recovery");
    }

    private static void bindingRules() throws Throwable {
        var type = Class.forName("com.nice.mm.runtime.features.profile.JoinTimeBindingStore$Group");
        Object state = type.getDeclaredConstructor().newInstance();
        var creation = type.getDeclaredMethod("recordCreation", String.class, java.util.Set.class);
        var reconcile = type.getDeclaredMethod("reconcile", java.util.Set.class, long.class);
        var merge =
                type.getDeclaredMethod("merge", Map.class, kotlin.jvm.functions.Function1.class);
        var initial = type.getDeclaredMethod("bindInitialMembers", long.class);
        var bindings = type.getDeclaredMethod("getBindings");
        var floors = type.getDeclaredMethod("getFloors");
        creation.invoke(state, "creator", Set.of("first"));
        reconcile.invoke(state, Set.of("creator", "first"), JOIN * 1000);
        merge.invoke(
                state,
                Map.of("creator", JOIN * 1000),
                (kotlin.jvm.functions.Function1<String, String>) (id -> "native"));
        initial.invoke(state, JOIN * 1000);
        check(
                ((Map<?, ?>) bindings.invoke(state)).containsKey("first"),
                "New-group initial members bind to creator native time");
        long departure = JOIN * 1000 + 1000;
        reconcile.invoke(state, Set.of("creator"), departure);
        reconcile.invoke(state, Set.of("creator", "first"), departure + 1000);
        merge.invoke(
                state,
                Map.of("first", JOIN * 1000),
                (kotlin.jvm.functions.Function1<String, String>) (id -> "history"));
        check(
                !((Map<?, ?>) bindings.invoke(state)).containsKey("first")
                        && ((Map<?, ?>) floors.invoke(state)).get("first").equals(departure),
                "Departure tombstone prevents old history revival");
        merge.invoke(
                state,
                Map.of("first", departure + 2000),
                (kotlin.jvm.functions.Function1<String, String>) (id -> "server"));
        check(
                ((Map<?, ?>) bindings.invoke(state)).containsKey("first"),
                "New membership accepts time above departure floor");
        System.out.println(
                "PASS original binding rules: creator/initial members, departure tombstone, old"
                        + " history rejection and later rejoin");
    }

    private static void nativeDetailEdges() throws Throwable {
        try (var s = new Session(true)) {
            s.set(ID, true);
            s.healthy();
            var owner = s.profile;
            var type = Class.forName("com.nice.mm.runtime.host.profile.JoinTimeRecovery");
            Object recovery =
                    type.getDeclaredConstructor(
                                    FeatureContext.class,
                                    com.nice.mm.runtime.host.profile.ProfileResources.class)
                            .newInstance(owner, s.adapter);
            owner.own((AutoCloseable) recovery);
            type.getDeclaredMethod("open").invoke(recovery);
            var read = type.getDeclaredMethod("read", ClassLoader.class, String.class);
            var callback =
                    qn.w.class.getDeclaredMethod(
                            "onGYNetEnd",
                            int.class,
                            int.class,
                            int.class,
                            String.class,
                            com.tencent.mm.network.y0.class,
                            byte[].class);
            qn.w[] captured = {null};
            int[] requests = {0};
            com.tencent.mm.modelbase.r1.detail =
                    scene -> {
                        requests[0]++;
                        captured[0] = scene;
                        try {
                            var foreign = new qn.w("foreign@chatroom", 0);
                            dispatch(callback, foreign, 0, 0, 0, "", null, new byte[0]);
                            check(
                                    foreign.hostCalls == 1 && foreign.e.calls == 0,
                                    "Unowned native callback untouched");
                        } catch (Throwable failure) {
                            throw new AssertionError(failure);
                        }
                        detailResponse(scene);
                    };
            try {
                Object first =
                        read.invoke(
                                recovery,
                                ProfileExtensionChecks.class.getClassLoader(),
                                "edge@chatroom");
                check(
                        ((Map<?, ?>) first).get("wxid_fixture1").equals(JOIN * 1000)
                                && requests[0] == 1,
                        "Source native detail seconds converted");
                check(!nativeHooks.containsKey(callback), "Idle native detail hook released");
                read.invoke(
                        recovery, ProfileExtensionChecks.class.getClassLoader(), "edge@chatroom");
                check(requests[0] == 1, "Success cooldown reuses result without request");
                read.invoke(
                        recovery,
                        ProfileExtensionChecks.class.getClassLoader(),
                        "edge@im.chatroom");
                check(requests[0] == 1, "Unsupported international detail path sends no request");
                com.tencent.mm.modelbase.r1.detail =
                        scene -> {
                            requests[0]++;
                            b41.y1.current = "account-changed";
                            detailResponse(scene);
                        };
                Object stale =
                        read.invoke(
                                recovery,
                                ProfileExtensionChecks.class.getClassLoader(),
                                "changed@chatroom");
                check(
                        ((Map<?, ?>) stale).isEmpty(),
                        "Account replacement cannot publish stale native detail");
            } finally {
                com.tencent.mm.modelbase.r1.detail = null;
                b41.y1.current = "fixture-account";
            }
        }
        System.out.println(
                "PASS real native-detail adapter: owned/unowned callback routing, seconds, success"
                        + " cooldown, unsupported group, idle release and account-change discard");
    }

    private static void groupFlows() throws Throwable {
        setupReader();
        try (var s = new Session()) {
            s.values.put(ProfileExtensionSettings.JOIN_TIME.id(), true);
            s.apply();
            s.healthy();
            HostDirectory.memberIds = List.of("fixture-account", "wxid_fixture1");
            var scene = new qn.o();
            scene.e.a.a.f.add(new qn.o.Item("wxid_fixture1"));
            scene.e.b.a.h.add(new qn.o.Item("wxid_fixture1"));
            dispatch(
                    qn.o.class.getDeclaredMethod(
                            "doScene",
                            com.tencent.mm.network.s.class,
                            com.tencent.mm.modelbase.u0.class),
                    scene,
                    null,
                    null);
            dispatch(
                    qn.o.class.getDeclaredMethod(
                            "onGYNetEnd",
                            int.class,
                            int.class,
                            int.class,
                            String.class,
                            com.tencent.mm.network.y0.class,
                            byte[].class),
                    scene,
                    0,
                    0,
                    0,
                    "",
                    null,
                    new byte[0]);
            s.awaitTasks();
            Handler.drain();
            s.healthy();
            check(
                    scene.dispatchCalls == 1 && scene.endCalls == 1,
                    "Creation observer preserves native bodies once");
            var storeType =
                    Class.forName("com.nice.mm.runtime.features.profile.JoinTimeBindingStore");
            var store =
                    storeType
                            .getDeclaredConstructor(
                                    android.content.Context.class, FeatureContext.class)
                            .newInstance(APP, s.profile);
            var read = storeType.getDeclaredMethod("read", String.class, String.class);
            var groupType =
                    Class.forName(
                            "com.nice.mm.runtime.features.profile.JoinTimeBindingStore$Group");
            check(
                    groupType
                            .getDeclaredMethod("getCreator")
                            .invoke(read.invoke(store, "fixture-account", "created@chatroom"))
                            .equals("fixture-account"),
                    "Successful observed create persists creator");
            var capability =
                    (HostCapabilities) field(s.services, RuntimeServices.class, "capabilities");
            try (var directory = capability.acquire(HostDomains.DIRECTORY)) {
                kh5.z wrapper = (kh5.z) directory.get().databaseIdentity();
                for (String method : List.of("q", "l", "m", "w")) {
                    var values = new android.content.ContentValues();
                    values.put("chatroomname", "created@chatroom");
                    values.put("memberlist", "fixture-account;");
                    Method target;
                    Object result;
                    if (method.equals("q")) {
                        target =
                                kh5.z.class.getDeclaredMethod(
                                        method,
                                        String.class,
                                        android.content.ContentValues.class,
                                        String.class,
                                        String[].class);
                        result =
                                dispatch(
                                        target,
                                        wrapper,
                                        "chatroom",
                                        values,
                                        "chatroomname=?",
                                        new String[] {"created@chatroom"});
                    } else {
                        target =
                                kh5.z.class.getDeclaredMethod(
                                        method,
                                        String.class,
                                        String.class,
                                        android.content.ContentValues.class);
                        result = dispatch(target, wrapper, "chatroom", null, values);
                    }
                    check(
                            ((Number) result).longValue() == 1,
                            "Post-write observer preserves native result");
                    s.awaitTasks();
                    Handler.drain();
                    s.healthy();
                    var group = read.invoke(store, "fixture-account", "created@chatroom");
                    check(
                            ((Map<?, ?>) groupType.getDeclaredMethod("getFloors").invoke(group))
                                    .containsKey("wxid_fixture1"),
                            "Each wrapper persists departure floor");
                }
            }
        } finally {
            HostDirectory.memberIds = List.of("wxid_fixture1");
        }
        kh5.z.reader =
                (sql, args) -> {
                    check(
                            android.os.Looper.myLooper() != android.os.Looper.getMainLooper(),
                            "History query off main");
                    if (sql.equals("PRAGMA table_info(chatroom)"))
                        return cursor(List.of("name"), List.of(List.of("roomdata")));
                    if (sql.startsWith("SELECT roomdata"))
                        return cursor(List.of("roomdata"), List.of());
                    if (sql.startsWith("SELECT name FROM sqlite_master"))
                        return cursor(List.of("name"), List.of(List.of("message")));
                    if (sql.equals("PRAGMA table_info(\"message\")"))
                        return cursor(
                                List.of("name"),
                                List.of(
                                        List.of("msgId"),
                                        List.of("msgSvrId"),
                                        List.of("type"),
                                        List.of("status"),
                                        List.of("isSend"),
                                        List.of("createTime"),
                                        List.of("talker"),
                                        List.of("content")));
                    if (sql.startsWith("SELECT type, createTime, content"))
                        return cursor(
                                List.of("type", "createTime", "content"),
                                List.of(List.of(10000, JOIN, "wxid_fixture1 加入了群聊")));
                    throw new AssertionError(sql);
                };
        com.tencent.mm.modelbase.r1.detail = ProfileExtensionChecks::detailResponse;
        try (var s = new Session()) {
            s.values.put(ProfileExtensionSettings.JOIN_TIME.id(), true);
            s.apply();
            s.healthy();
            var page = page(true);
            page.activity.getIntent().putExtra("Contact_ChatRoomId", "history@chatroom");
            bindMain(page);
            s.awaitTasks();
            Handler.drain();
            s.healthy();
            check(
                    texts(page).stream().anyMatch(t -> t.startsWith("进群时间：")),
                    "History-only member time displayed");
        } finally {
            com.tencent.mm.modelbase.r1.detail = null;
            setupReader();
        }
        System.out.println(
                "PASS observed protocol119 creation, all q/l/m/w membership success notifications,"
                        + " unchanged native results, persisted departure floors and history-only"
                        + " display");
    }

    private static void resourceEdges() throws Throwable {
        try (var s = new Session(true)) {
            s.set(ID, true);
            s.healthy();
            for (int index = 0; index < 32; index++)
                check(s.adapter.post("main-" + index, 0, () -> {}), "Main queue within 32");
            check(!s.adapter.post("main-overflow", 0, () -> {}), "Main queue rejects 33rd item");
            check(
                    s.adapter.post("main-0", 0, () -> {}),
                    "Same-key main callback replaces queued work");
            s.errors.clear();
            Handler.drain();
            var entered = new java.util.concurrent.CountDownLatch(1);
            var exit = new java.util.concurrent.CountDownLatch(1);
            s.adapter.execute(
                    () -> {
                        entered.countDown();
                        boolean done = false;
                        while (!done) {
                            try {
                                exit.await();
                                done = true;
                            } catch (InterruptedException ignored) {
                            }
                        }
                    },
                    1024 * 1024);
            check(entered.await(3, java.util.concurrent.TimeUnit.SECONDS), "Serial work entered");
            try {
                for (int i = 0; i < 16; i++) s.adapter.execute(() -> {}, 512);
                boolean rejected = false;
                try {
                    s.adapter.execute(() -> {}, 512);
                } catch (java.util.concurrent.RejectedExecutionException expected) {
                    rejected = true;
                }
                check(rejected, "Serial queued-work capacity 16");
                check(
                        budget(
                                        null,
                                        com.nice.mm.runtime.host.profile.ProfileResources.class,
                                        "WORK_BYTES")
                                == 1024 * 1024 + 16 * 512,
                        "Queued and running capture byte accounting");
                configure(s.values, ID, false);
                s.registry.apply(s.values, 3180);
                Handler.drain();
                check(
                        s.registry.states().get(ID).equals("FAILED"),
                        "Uncooperative work prevents release");
                check(
                        budget(
                                        null,
                                        com.nice.mm.runtime.host.profile.ProfileResources.class,
                                        "WORK_BYTES")
                                == 1024 * 1024,
                        "Close drops queued captures, running capture remains charged");
                configure(s.values, ID, true);
                s.registry.apply(s.values, 3180);
                Handler.drain();
                check(
                        s.registry.states().get(ID).equals("FAILED"),
                        "Running old generation blocks reopen");
            } finally {
                exit.countDown();
            }
            s.awaitTasks();
            s.errors.clear();
            s.apply();
            s.healthy();
            check(
                    budget(
                                    null,
                                    com.nice.mm.runtime.host.profile.ProfileResources.class,
                                    "WORK_BYTES")
                            == 0,
                    "Running bytes released only after actual exit");
            Handler.rejecting = true;
            try {
                configure(s.values, ID, false);
                s.registry.apply(s.values, 3180);
                check(
                        s.registry.states().get(ID).equals("FAILED"),
                        "UI cleanup enqueue rejection retains owner");
            } finally {
                Handler.rejecting = false;
            }
            s.errors.clear();
            s.apply();
            s.healthy();
        }
        System.out.println(
                "PASS production profile adapter: main queue32/serial queue16 denial, payload bytes"
                    + " retained through uncooperative work, old-generation reopen blocked, cleanup"
                    + " enqueue failure retry");
    }

    private static void fileCapacity() throws Exception {
        try (var s = new Session(true)) {
            s.set(ID, true);
            com.nice.mm.runtime.host.profile.ProfileBindingFilesChecks.run(
                    APP, s.profile, () -> {
                        try { s.set(ID, false); }
                        catch (Exception failure) { throw new IllegalStateException(failure); }
                    });
            s.set(ID, true);
            s.healthy();
        }
    }

    public static void main(String[] args) throws Throwable {
        var data = java.nio.file.Files.createTempDirectory("nice-profile-data-");
        System.setProperty("nice.profile.files", data.toString());
        try {
            if (args.length == 1 && args[0].equals("--binding-files")) {
                fileCapacity();
                return;
            }
            switches();
            coexistence();
            rollback();
            reverseFailures();
            nativeHeaderBoundary();
            addTimeFallback();
            business();
            realName();
            faults();
            resourceEdges();
            bindingRules();
            nativeDetailEdges();
            groupFlows();
        } finally {
            try (var files = java.nio.file.Files.walk(data)) {
                for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList())
                    java.nio.file.Files.deleteIfExists(file);
            }
        }
    }
}
