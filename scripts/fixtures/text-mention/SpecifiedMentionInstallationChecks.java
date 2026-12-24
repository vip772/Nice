package com.nice.mm.runtime;

import android.app.Application;
import android.app.Activity;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.Toast;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.host.*;
import com.tencent.mm.pluginsdk.model.app.k0;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.storage.*;
import com.tencent.mm.ui.chatting.component.*;
import com.tencent.mm.ui.chatting.viewitems.o0;
import com.tencent.mm.ui.chatting.viewitems.r0;
import java.io.StringReader;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;
import static com.nice.mm.runtime.GameEmojiChecks.check;
import static com.nice.mm.runtime.GameEmojiChecks.invoke;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.config.EmojiChoiceProtocol.*;

/** Real registry, runtimes and Hook/choice owners. Host bodies, scheduling and IPC are explicit doubles. */
public final class SpecifiedMentionInstallationChecks {
    private static final String ROOM = "room@chatroom", OTHER = "other@chatroom", SELF = "fixture-account";
    private static final String ALT = "fixture-guest", ONE = "wxid_one", TWO = "wxid_two", LEFT = "wxid_left";
    private static final int APP = 16777265, QUOTE = 822083633;
    private static final String SOURCE = "<msgsource><foo>preserved</foo></msgsource>";
    private static final Constructor<pm> INIT;
    private static final Method RUN, INSERT, SERIALIZE, REPLY, CREATE, CLICK;
    static {
        try {
            INIT = pm.class.getConstructor(om.class, boolean.class, String.class, y3.class, String.class, boolean.class,
                    String.class, String.class, String.class, int.class, Map.class, String.class, String.class,
                    tn3.f4.class, Context.class);
            RUN = pm.class.getMethod("run");
            INSERT = f9.class.getMethod("Bb", e9.class, boolean.class);
            SERIALIZE = vu1.d1.class.getMethod("a", e9.class);
            REPLY = ChatFooter.class.getMethod("V0", String.class, Integer.class, HashMap.class);
            CREATE = o0.class.getMethod("a", kj5.i4.class, View.class, ContextMenu.ContextMenuInfo.class);
            CLICK = r0.class.getMethod("onMMMenuItemSelected", MenuItem.class, int.class);
        } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
    }

    static final class Case implements AutoCloseable {
        final Application app = new Application();
        final Activity activity = new Activity();
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String,Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        final List<e9> stored = new CopyOnWriteArrayList<>();
        final gp0.j1.Store originalStore = gp0.j1.store;
        String config = SpecifiedMentionTargets.decode("").updated(SELF, ROOM, List.of(ONE, LEFT));
        int writes, nativeRuns, nativeReplies, nativeCreates, nativeClicks;
        Case() throws Exception {
            activity.application = app;
            var capabilities = (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
            capabilities.register(HostDomains.DIRECTORY, HostDirectory::new);
            for (var definition : FeatureDefinitions.all()) {
                switch (definition.id()) {
                    case MentionExtensionSettings.ID -> registry.register(definition,
                            context -> com.nice.mm.runtime.features.mention.MentionExtensionFeature.install(context, app));
                    case MessageForwardSettings.ID -> registry.register(definition,
                            context -> com.nice.mm.runtime.features.forward.MessageForwardFeature.install(context, app));
                    default -> { }
                }
            }
            values.replaceAll((key, value) -> value instanceof Boolean ? false : value);
            for (var key : List.of(MentionExtensionSettings.ALL, MentionExtensionSettings.HIDDEN, MentionExtensionSettings.EMOJI,
                    MentionExtensionSettings.HIGHLIGHT, MentionExtensionSettings.NOTICE, MentionExtensionSettings.AVATAR)) values.put(key.id(), false);
            values.put(MentionExtensionSettings.SPECIFIED_TARGETS.id(), config);
            values.put(MentionExtensionSettings.COMMAND.id(), "#aa");
            contextAccount(SELF, originalStore);
            HostDirectory.memberIds = List.of(SELF, ONE, TWO);
            HostDirectory.textRead = null;
            k0.xmlSent = 0; dx0.r.reject = false; Toast.shown = 0;
            GameEmojiChecks.reset();
            k0.textSender = (message, room, source) -> {
                var row = row(room, message.xml, APP, source);
                return new android.util.Pair<>(0, store(row));
            };
            ContentResolver.specifiedWrite = data -> {
                var list = SpecifiedMentionTargets.decode(config);
                String account = data.getString("account"), room = data.getString("room");
                check(String.join(",", list.get(account, room)).equals(data.getString("expected")), "Picker CAS request matches its room");
                config = list.updated(account, room, Arrays.asList(data.getStringArray("ids")));
                writes++;
                Bundle reply = new Bundle(); reply.putString("targets", config); reply.putBoolean("ok", true); return reply;
            };
        }
        void contextAccount(String account, gp0.j1.Store store) {
            gp0.j1.store = store;
            HostDirectory.textDatabase = store.f;
            HostDirectory.emojiAccount = account;
        }
        void apply() throws Exception {
            registry.apply(values, 3180);
            Looper.onMain(() -> List.copyOf(app.lifecycle).forEach(callback -> callback.onActivityResumed(activity)));
            settle();
        }
        void mode(boolean extension, boolean hidden, int carrier) throws Exception {
            values.put(MentionExtensionSettings.ENABLED.id(), extension);
            values.put(MentionExtensionSettings.HIDDEN.id(), hidden);
            values.put(TextMentionSettings.CARRIER.id(), carrier);
            apply();
        }
        void forward(boolean enabled) throws Exception {
            values.put(MessageForwardSettings.CHAT_ENABLED.id(), enabled);
            String expected = enabled ? "ENABLED" : "DISABLED";
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            // A disabled forward owner may still be retiring its asynchronous disk worker.
            while (true) {
                apply();
                String actual = registry.states().get(MessageForwardSettings.ID);
                check(errors.isEmpty(), "Forward transition to " + expected + " reported " + errors);
                if (expected.equals(actual)) return;
                check(System.nanoTime() < deadline, "Forward did not reach " + expected + ": " + registry.states());
                Thread.sleep(2);
            }
        }
        void settle() throws Exception {
            Handler.drain();
            var shared = (SharedTasks) field(services, RuntimeServices.class, "tasks");
            TaskOwner owner;
            synchronized (shared) { owner = (TaskOwner) ((Map<?, ?>) field(shared, SharedTasks.class, "owners")).get(MentionExtensionSettings.ID); }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (owner != null && owner.size() > 0 && System.nanoTime() < deadline) Thread.sleep(2);
            check(owner == null || owner.size() == 0, "Resource owner actually exited");
            Handler.drain();
        }
        pm make(String text) { return make(ROOM, ROOM, text, 0, null, false); }
        pm make(String room, String target, String text, int flags, Map<String,String> source, boolean local) {
            var composer = new om();
            var work = new pm(composer, local, "", null, "", false, room, target, text, flags, source, null, null, null, app);
            invoke(INIT, work, new Object[]{composer,local,"",null,"",false,room,target,text,flags,source,null,null,null,app}, a -> null);
            return work;
        }
        long store(e9 row) {
            return ((Number)invoke(INSERT, new f9(), new Object[]{row,true}, a -> {
                row.field_msgId = 501 + stored.size(); stored.add(row); return row.field_msgId;
            })).longValue();
        }
        void send(pm work) {
            dispatch(work, () -> store(row(work.m, work.n, 1, "")));
        }
        void dispatch(pm work, Runnable nativeSend) {
            invoke(RUN, work, new Object[0], a -> { nativeRuns++; nativeSend.run(); return null; });
        }
        void quote(String room, String text, boolean visible) {
            var footer = new ChatFooter(app); footer.e4 = () -> room;
            var tag = new ba(); tag.a = row(room, "referenced body", 1, SOURCE); footer.L.setTag(tag);
            if (!visible) footer.L.setVisibility(View.GONE);
            var manual = new HashMap<>(Map.of("atuserlist", "<![CDATA[wxid_manual]]>"));
            Object result = invoke(REPLY, footer, new Object[]{text,1,manual}, a -> {
                nativeReplies++;
                if (!visible) return false;
                store(row(room, text, QUOTE, SOURCE));
                return true;
            });
            check(Boolean.valueOf(visible).equals(result) && tag.a.G.equals(SOURCE), "Native quote result and referenced source untouched");
        }
        kj5.i4 menu(String room) {
            var menu = new kj5.i4(app);
            populate(menu, room, 1);
            return menu;
        }
        void populate(kj5.i4 menu, String room, int nativeId) {
            var view = new View(app);
            view.setTag(row(room, "message menu", 1, ""));
            invoke(CREATE, new o0(), new Object[]{menu,view,null}, a -> { nativeCreates++; menu.add(0,nativeId,0,"Native item"); return null; });
        }
        void click(MenuItem item) {
            invoke(CLICK, new r0(), new Object[]{item,0}, a -> { nativeClicks++; return null; });
            Handler.drain();
        }
        e9 last() { return stored.get(stored.size() - 1); }
        private void awaitRelease() throws Exception {
            var handles = (ResourceBudget) field(services, RuntimeServices.class, "handles");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            // ForwardDisk stays charged until its asynchronous cleanup and worker exit finish.
            while (true) {
                registry.close();
                Handler.drain();
                if (handles.used() == 0) return;
                if (System.nanoTime() >= deadline) throw new AssertionError("Deferred handles not released: total="
                        + handles.used() + ", forward=" + handles.used(MessageForwardSettings.ID)
                        + ", mention=" + handles.used(MentionExtensionSettings.ID) + ", native=" + nativeHooks.size());
                Thread.sleep(2);
            }
        }
        @Override public void close() throws Exception {
            try {
                try { awaitRelease(); } finally { services.close(); }
                released(services);
            } finally {
                gp0.j1.store = originalStore; HostDirectory.textDatabase = null; HostDirectory.emojiAccount = SELF;
                HostDirectory.textRead = null; k0.textSender = null; ContentResolver.specifiedWrite = null;
            }
        }
    }
    private static e9 row(String room, String body, int type, String source) {
        var row = new e9(); row.field_talker = room; row.field_content = body; row.field_isSend = 1;
        row.field_type = type; row.r3(source); return row;
    }
    private static String serialized(e9 row) {
        return (String) invoke(SERIALIZE, null, new Object[]{row}, a -> SOURCE);
    }
    private static void users(String source, String... expected) {
        check(MentionPolicy.users(source).equals(List.of(expected)), "Expected exact message source users: " + List.of(expected));
    }
    private static MenuItem specified(kj5.i4 menu) {
        return menu.d.stream().filter(i -> i.getTitle().toString().equals("艾特文本")).findFirst().orElse(null);
    }

    static void sending() throws Exception {
        try (var s = new Case()) {
            s.mode(false,true,3); check(!nativeHooks.containsKey(RUN) && specified(s.menu(ROOM)) == null, "Total switch owns installation");
            s.mode(true,false,3); check(!nativeHooks.containsKey(RUN), "Hidden switch required");
            s.mode(true,true,0); check(!nativeHooks.containsKey(RUN), "Carrier 3 required");
            var old = s.make("queued before enable");
            s.mode(true,true,3); s.send(old); check(s.nativeRuns == 1, "Unmarked work remains native after enable");
            String text = "原样 <&> @名称\n回车\r 结束";
            var manual = new HashMap<>(Map.of("atuserlist", "<![CDATA[wxid_manual,wxid_one,wxid_manual]]>"));
            s.send(s.make(ROOM,ROOM,text,1,manual,false));
            var app = s.last();
            check(app.field_type == APP && k0.xmlSent == 1 && s.nativeRuns == 1, "Only AppMsg sender handled ordinary text");
            var parsed = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(app.field_content)));
            for (String field : List.of("title", "des", "content"))
                check(parsed.getElementsByTagName(field).item(0).getTextContent().equals(text), "Exact body in " + field);
            check(parsed.getElementsByTagName("type").item(0).getTextContent().equals("1"), "AppMsg interior type 1");
            users(app.G, "wxid_manual", ONE, LEFT); users(serialized(app),"wxid_manual", ONE, LEFT);
            check(manual.size() == 1 && manual.get("atuserlist").contains("wxid_manual,wxid_one,wxid_manual"), "Host map untouched");
            s.quote(ROOM,"native quote",true);
            var quote = s.last();
            check(quote.field_type == QUOTE && quote.field_content.equals("native quote") && quote.G.contains("<foo>preserved</foo>"), "Original reply route and outgoing metadata");
            users(quote.G,"wxid_manual",ONE,LEFT); users(serialized(quote),"wxid_manual",ONE,LEFT);
            s.quote(OTHER,"no targets",true); users(s.last().G);
            s.quote(ROOM,"no visible reply",false); check(s.nativeReplies == 3, "Only host owns reply result");
            users(serialized(row(ROOM,"different local ID",QUOTE,SOURCE)));
            for (var work : List.of(s.make(OTHER,OTHER,"no list",0,manual,false), s.make(ROOM,OTHER,"redirect",0,null,false),
                    s.make("private","private","private",0,null,false), s.make(ROOM,ROOM,"local-only",0,null,true),
                    s.make(ROOM,ROOM,"art-smiley scheduled later",4,null,false))) {
                s.send(work); check(s.last().field_type == 1 && s.last().field_content.equals(work.n), "Native special/no-target path");
            }
            var detached = s.make("detached chat"); detached.u.d = null; s.send(detached);
            var stale = s.make("old account work"); s.contextAccount(ALT,new gp0.j1.Store()); s.send(stale); users(s.last().G);
            users(serialized(app));
            s.contextAccount(SELF,s.originalStore);
            dx0.r.reject = true; s.send(s.make("preflight fails")); dx0.r.reject = false;
            check(s.last().field_type == 1, "Parse failure before claiming routes native once");
            int plain = s.nativeRuns, apps = k0.xmlSent;
            k0.textSender = (message, room, source) -> { throw new IllegalStateException("uncertain send fixture"); };
            s.send(s.make("unknown result")); Handler.drain();
            check(k0.xmlSent == apps + 1 && s.nativeRuns == plain && Toast.shown == 1, "Unknown outcome is reported, never replayed");
            k0.textSender = (message, room, source) -> new android.util.Pair<>(0, 880L);
            s.send(s.make("returned ID without insert callback"));
            var returned = row(ROOM,"",APP,""); returned.field_msgId = 880L;
            users(serialized(returned),ONE,LEFT);
            s.mode(false,true,3); users(serialized(returned));
            check(s.errors.size() == 1, "Only injected send failure: " + s.errors);
        }
    }

    static void hiddenAndSpecified() throws Exception {
        try (var s = new Case()) {
            s.values.put(MentionExtensionSettings.ALL.id(), true);
            s.mode(true, true, 3);
            var manual = Map.of("atuserlist", TWO + "," + ONE + "," + TWO);
            String text = "手写 @wxid_left 保留，@乙\u2005正文 <&> @甲\u2005";
            s.send(s.make(ROOM, ROOM, text, 1, manual, false));
            var app = s.last();
            check(app.field_type == APP && k0.xmlSent == 1 && s.nativeRuns == 0 && s.stored.size() == 1,
                    "combined send claims the worker once");
            var xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(app.field_content)));
            for (String field : List.of("title", "des", "content"))
                check(xml.getElementsByTagName(field).item(0).getTextContent().equals("手写 @wxid_left 保留，正文 <&> "),
                        "only manual tokens removed in " + field);
            users(app.G, TWO, ONE, LEFT);
            users(serialized(app), TWO, ONE, LEFT);
            s.send(s.make(ROOM, ROOM, "@甲\u2005", 1, Map.of("atuserlist", ONE), false));
            check(s.last().field_content.contains("<title>\u200B</title>"), "manual-only body keeps a placeholder");
            users(s.last().G, ONE, LEFT);
            s.send(s.make("原样 @wxid_one 别名 a@example.com"));
            check(s.last().field_content.contains("<title>原样 @wxid_one 别名 a@example.com</title>"),
                    "saved recipients never authorize text removal");
            users(s.last().G, ONE, LEFT);
            s.quote(ROOM, "@甲\u2005引用", true);
            check(s.last().field_content.equals("@甲\u2005引用") && s.nativeReplies == 1, "native reply body retained");
            users(serialized(s.last()), "wxid_manual", ONE, LEFT);
            s.send(s.make("#aa 全体"));
            check(s.nativeRuns == 1 && s.last().field_content.contains("<title>全体</title>"), "command keeps its own route");
            users(s.last().G, ONE, TWO);

            var one = Map.of("atuserlist", TWO);
            var work = s.make(OTHER, OTHER, "@乙\u2005无名单", 1, one, false);
            var plain = row(OTHER, work.n, 1, MentionPolicy.merge(SOURCE, List.of(TWO)));
            s.dispatch(work, () -> s.store(plain));
            check(s.nativeRuns == 2 && s.stored.size() == 6 && k0.xmlSent == 5 && s.last() != plain &&
                    s.last().field_content.contains("<title>无名单</title>") && s.last().field_content.contains("<type>57</type>"),
                    "room without targets falls through to one hidden insert");
            users(serialized(s.last()), TWO);
            check(s.last().G.contains("<foo>preserved</foo>") && s.errors.isEmpty(), "source metadata preserved " + s.errors);
            var original = k0.textSender;
            k0.textSender = (message, room, source) -> {
                original.send(message, room, source);
                throw new IllegalStateException("fixture after nested row");
            };
            long id = s.store(plain);
            check(s.stored.size() == 7 && s.last() != plain && id == s.last().field_msgId && s.errors.size() == 1,
                    "post-insert failure never replays the visible row");
            s.send(s.make(ROOM, ROOM, text, 1, manual, false));
            check(s.stored.size() == 8 && s.nativeRuns == 2 && s.errors.size() == 2, "combined send never replayed");
            users(serialized(s.last()), TWO, ONE, LEFT);
            s.mode(true, false, 3);
            s.store(plain);
            check(s.last() == plain && !nativeHooks.containsKey(RUN), "hidden off restores native manual text");
        }
    }
    static void queueCapacity() throws Exception {
        try (var s = new Case()) {
            s.mode(true,true,3);
            var pending = new ArrayList<pm>();
            for (int n=0; n<16; n++) pending.add(s.make("queued " + n));
            var overflow = s.make("overflow stays native");
            s.send(pending.get(0));
            check(s.last().field_type == APP && s.nativeRuns == 0, "Earliest accepted work is retained");
            var replacement = s.make("reuse released admission slot");
            s.send(overflow);
            check(s.last().field_type == 1 && s.last().field_content.equals("overflow stays native")
                    && s.nativeRuns == 1, "Capacity refusal is native even after a slot opens");
            for (int n=1; n<pending.size(); n++) {
                s.send(pending.get(n));
                check(s.last().field_type == APP, "Capacity preserves accepted worker " + n);
            }
            s.send(replacement);
            users(s.last().G, ONE, LEFT);
            check(k0.xmlSent == 17 && s.nativeRuns == 1, "Accepted workers and the reused slot send once");
            var retired = s.make("queued by the previous generation");
            s.mode(false,true,3); s.mode(true,true,3);
            s.send(retired);
            check(s.last().field_type == 1 && k0.xmlSent == 17 && s.nativeRuns == 2
                    && s.errors.isEmpty(), "Retired generation remains native after immediate reopen");
        }
    }

    private static final class Page extends ResultReceiver {
        final ResultReceiver host;
        final List<Integer> codes = new CopyOnWriteArrayList<>();
        Bundle roster;
        Page() {
            super(null);
            check(Context.launched != null && Context.launched.getBooleanExtra(SPECIFIED,false), "Specified picker route, not emoji");
            host = Context.launched.getParcelableExtra("choice");
        }
        @Override protected void onReceiveResult(int code, Bundle data) { if (code == ROSTER) roster = data; codes.add(code); }
        void load() { var data = new Bundle(); data.putParcelable("dismiss", this); host.send(ATTACHED,data); host.send(LOAD,null); }
        void save(int... rows) { var data = new Bundle(); data.putIntArray(INDEXES,rows); host.send(SAVE_SPECIFIED,data); }
    }
    static void picker() throws Exception {
        try (var s = new Case()) {
            s.mode(true,true,3);
            check(specified(s.menu("private")) == null, "No private-chat menu item");
            var menu = s.menu(ROOM); var item = specified(menu);
            check(item != null && menu.size() == 2 && menu.d.get(0).getItemId() == 1, "Native item plus exactly one specified item");
            s.click(menu.d.get(0)); check(s.nativeClicks == 1, "Native click passes through exactly once");
            s.click(item); var page = new Page(); page.load(); s.settle();
            check(page.codes.equals(List.of(ROSTER)) && Arrays.equals(page.roster.getIntArray(INITIAL),new int[]{0}) &&
                    page.roster.getStringArray(AVATARS).length == 2 && s.writes == 1, "Load prunes only departed IDs, projects avatars and restores selection");
            usersFromConfig(s.config,ONE);
            page.save(1); s.settle(); usersFromConfig(s.config,TWO);
            page.save(0); s.settle(); check(s.writes == 2 && s.nativeClicks == 1 && k0.xmlSent == 0 && s.stored.isEmpty(), "Save once, no message or native click");
            s.send(s.make("uses new selection")); users(s.last().G,TWO);
            s.click(specified(s.menu(ROOM))); var clearing = new Page(); clearing.load(); s.settle(); clearing.save(); s.settle();
            usersFromConfig(s.config);
            s.send(s.make("cleared")); check(s.last().field_type == 1, "After clearing use native text");
            s.click(specified(s.menu(ROOM))); var late = new Page(); late.load(); s.settle();
            s.mode(false,true,3); late.save(0); s.settle();
            check(late.codes.contains(DISMISS) && s.writes == 3 && s.errors.isEmpty(), "Late saving ignored after close: " + s.errors);
        }
    }
    private static void usersFromConfig(String config,String... ids) {
        check(SpecifiedMentionTargets.decode(config).get(SELF,ROOM).equals(List.of(ids)), "Only the expected group selection is persisted");
    }

    static void menuOwnership() throws Exception {
        try (var s = new Case()) {
            s.mode(true,true,3);
            var menu = s.menu(ROOM);
            var item = specified(menu);
            check(item != null && item.getIcon() != null, "Group menu contains the specified item and icon");
            s.populate(menu, ROOM, 2);
            check(menu.size() == 3 && specified(menu) == item, "Menu rebuild does not duplicate the specified item");
            var foreign = new kj5.i4(s.app).add(0, item.getItemId(), 0, "Other owner");
            s.click(foreign);
            check(s.nativeClicks == 1, "A same-ID item from another owner passes through");
            s.click(item);
            var page = new Page(); page.load(); s.settle();
            check(page.codes.equals(List.of(ROSTER)) && s.nativeClicks == 1, "Foreign click leaves the specified item usable");
            page.save(0); s.settle();
            var occupied = new kj5.i4(s.app);
            s.populate(occupied, ROOM, item.getItemId());
            check(occupied.size() == 1 && specified(occupied) == null, "Do not duplicate an occupied ID");
            s.click(occupied.getItem(0));
            check(s.nativeClicks == 2 && s.errors.isEmpty(), "Occupied ID remains owned by the original consumer");
        }
    }

    static void pickerAccount() throws Exception {
        try (var s = new Case()) {
            s.mode(true,true,3);
            s.click(specified(s.menu(ROOM))); var old = new Page(); old.load(); s.settle();
            check(old.codes.equals(List.of(ROSTER)) && s.writes == 1, "Old account roster loads and prunes");
            s.contextAccount(ALT,new gp0.j1.Store()); HostDirectory.memberIds = List.of(ALT,ONE,TWO);
            old.save(1); s.settle();
            check(s.writes == 1, "Old picker cannot save after switching accounts");
            s.send(s.make("new account without targets"));
            check(s.last().field_type == 1, "The new account does not use the old list");
            s.click(specified(s.menu(ROOM))); var fresh = new Page(); fresh.load(); s.settle();
            check(fresh.codes.equals(List.of(ROSTER)) && fresh.roster.getIntArray(INITIAL).length == 0, "New account starts with no selection");
            fresh.save(1); s.settle(); usersFromConfig(s.config,ONE);
            check(SpecifiedMentionTargets.decode(s.config).get(ALT,ROOM).equals(List.of(TWO)) && s.writes == 2 && s.errors.isEmpty(),
                    "The new picker writes only its own account list");
        }
    }

    static void coexistence() throws Exception {
        for (boolean forwardFirst : new boolean[]{false,true}) try (var s = new Case()) {
            if (forwardFirst) { s.forward(true); s.mode(true,true,3); }
            else { s.mode(true,true,3); s.forward(true); }
            var physicalCreate = nativeHooks.get(CREATE); var physicalClick = nativeHooks.get(CLICK);
            check(physicalCreate!=null && physicalClick!=null && s.registry.states().get(MessageForwardSettings.ID).equals("ENABLED"), "Real forward owner installed: " + s.errors);
            for (int n=0; n<20; n++) {
                check(specified(s.menu(ROOM))!=null, "Both owners can build a menu");
                s.mode(false,true,3);
                check(nativeHooks.get(CREATE)==physicalCreate && nativeHooks.get(CLICK)==physicalClick && specified(s.menu(ROOM))==null,
                        "Forward keeps its sole physical hooks when mention closes");
                s.mode(true,true,3); s.forward(false);
                check(nativeHooks.get(CREATE)==physicalCreate && nativeHooks.get(CLICK)==physicalClick && specified(s.menu(ROOM))!=null,
                        "Mention keeps its sole physical hooks when forward closes");
                s.forward(true);
            }
            check(s.nativeCreates==60 && s.errors.isEmpty(), "Host creation exactly once, no coexistence errors: " + s.errors);
        }
    }

    static void rollback() throws Exception {
        for (Executable failed : List.of(INIT,RUN,REPLY,CREATE,CLICK)) try (var s = new Case()) {
            failTarget = failed;
            try { s.mode(true,true,3); } finally { failTarget=null; }
            for (var target : List.of(INIT,RUN,REPLY,CREATE,CLICK)) check(!nativeHooks.containsKey(target), "Partial specified install released " + target);
            check(s.errors.size()==1 && nativeHooks.containsKey(INSERT), "Specified failure scoped to that mode");
            s.store(row(ROOM, "@甲\u2005保留", 1, MentionPolicy.merge(SOURCE, List.of(ONE))));
            check(s.last().field_content.contains("<title>保留</title>"), "manual hide survives failed specified install");
            users(s.last().G, ONE);
            s.mode(false,true,3); s.mode(true,true,3);
            failUnhookTarget=RUN;
            try {
                s.mode(false,true,3);
                ResourceBudget handles = (ResourceBudget)field(s.services,RuntimeServices.class,"handles");
                check(nativeHooks.containsKey(RUN) && handles.used(MentionExtensionSettings.ID)>0, "Failed unload retained and accounted");
                var work = s.make("retired owner still inert"); s.send(work); check(s.last().field_type==1,"No retired actions");
            } finally { failUnhookTarget=null; }
            s.apply(); check(nativeHooks.isEmpty(), "Explicit cleanup retry releases targets");
        }
    }
    public static void main(String[] args) throws Exception {
        sending(); hiddenAndSpecified(); queueCapacity(); picker(); menuOwnership(); pickerAccount(); coexistence(); rollback();
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        System.out.println("PASS specified installer, AppMsg/reply, picker, 16-slot admission, old generation, 40 real shared-menu cycles, rollback and failed-cleanup retry");
        System.out.printf("BUDGET features=%d modify=%d handles=%d owned=%d leases=%d cache=%d/%d%n", plan.features(),
                plan.total(FeatureBudget::modifyingTargets),plan.total(FeatureBudget::handles),plan.total(FeatureBudget::ownedHandles),
                plan.total(FeatureBudget::capabilityLeases),plan.total(FeatureBudget::cacheBytes),FeatureResourcePlan.MAX_CACHE_BYTES);
    }
}
