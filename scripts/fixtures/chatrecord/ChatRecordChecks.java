package com.nice.mm.runtime;

import android.app.Application;
import android.content.ContentValues;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.*;
import com.nice.mm.runtime.host.inputhint.InputHintRuntime;
import com.nice.mm.runtime.host.editmsg.EditMessageRuntime;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.storage.e9;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Actual production owners/registry/shared chains; host, Android and SQL bodies are explicit doubles. */
public final class ChatRecordChecks {
    static final String HINT = "input_hint", EDIT = "edit_message";
    static int assertions;
    static void check(boolean value, String text) {
        assertions++;
        if (!value) throw new AssertionError(text);
    }
    static Object field(Object owner, String name) throws Exception {
        return FloatingInstallerChecks.field(owner, name);
    }
    static Object call(Object owner, String name, Object... args) throws Exception {
        for (Method m : owner.getClass().getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
            m.setAccessible(true);
            try { return m.invoke(owner, args); }
            catch (InvocationTargetException e) {
                if (e.getCause() instanceof Exception error) throw error;
                if (e.getCause() instanceof Error error) throw error;
                throw e;
            }
        }
        throw new NoSuchMethodException(name);
    }
    static void onMain(Runnable action) { Looper.onMain(action); }
    static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }
    static final class Session implements AutoCloseable {
        final Application app = new Application();
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services;
        final FeatureRegistry registry;
        final Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        final Map<String, FeatureContext> contexts = new HashMap<>();
        final int[] recoveryRequests = {0};
        Session() throws Exception { this(false); }
        Session(boolean bindings) throws Exception {
            ChatRecordWrites.invocation = (method, receiver, args, body) ->
                    FloatingInstallerChecks.hooks.containsKey(method) ? nativeCall(method, receiver, args, body) : body.call();
            Files.createDirectories(Path.of(System.getProperty("nice.install.files")));
            Method api = FloatingInstallerChecks.class.getDeclaredMethod("api"); api.setAccessible(true);
            services = new RuntimeServices((XposedInterface) api.invoke(null), errors::add);
            // The control-worker scheduler is a boundary double; tests explicitly reapply the registry.
            services.setRecovery(() -> recoveryRequests[0]++);
            ((HostCapabilities) field(services, "capabilities")).register(HostDomains.DIRECTORY, HostDirectory::new);
            registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
            if (bindings) {
                RuntimeFeatures.register(registry, app);
                Map<String, FeatureRegistry.Installer> installers = (Map<String, FeatureRegistry.Installer>) field(registry, "installers");
                for (String id : List.of(HINT, EDIT)) {
                    var original = installers.get(id);
                    installers.put(id, c -> { contexts.put(id, c); original.install(c); });
                }
                return;
            }
            for (String id : List.of(HINT, EDIT)) registry.register(definition(id), c -> {
                contexts.put(id, c);
                if (id.equals(HINT)) InputHintRuntime.install(c, app); else EditMessageRuntime.install(c, app);
            });
        }
        void set(String id, boolean enabled) throws Exception {
            values.put(definition(id).enabled().id(), enabled); registry.apply(values, 3180); settle();
        }
        void settle() throws Exception {
            SharedTasks tasks = (SharedTasks) field(services, "tasks");
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            for (int stable = 0; stable < 3;) {
                Handler.drain();
                List<TaskOwner> owners;
                synchronized (tasks) { owners = ((Map<?, ?>) field(tasks, "owners")).values().stream().map(o -> (TaskOwner) o).toList(); }
                if (owners.stream().allMatch(o -> o.size() == 0)) stable++; else stable = 0;
                check(System.nanoTime() < end, "Worker settles"); Thread.sleep(2);
            }
            Handler.drain();
        }
        Object owner(String id) throws Exception {
            return FloatingInstallerChecks.owner(contexts.get(id), id.equals(HINT) ? "InputHintRuntime" : "EditMessageRuntime");
        }
        void healthy(String id) {
            for (Throwable error : errors) error.printStackTrace();
            check("ENABLED".equals(registry.states().get(id)), "Actual installer enabled: " + registry.states() + errors);
            check(errors.isEmpty(), "No hidden install/callback error: " + errors);
        }
        @Override public void close() throws Exception {
            values.put(InputHintSettings.ENABLED.id(), false); values.put(EditMessageSettings.ENABLED.id(), false);
            for (int i = 0; i < 10; i++) { registry.apply(values, 3180); settle(); }
            registry.close(); settle(); services.close();
            check(FloatingInstallerChecks.hooks.isEmpty(), "All physical hooks released");
            for (String n : List.of("handles", "ownedHandles", "capabilityLeases"))
                check(((ResourceBudget) field(services, n)).used() == 0, "No retained " + n);
            check(Handler.pending() == 0 && app.callbacks() == 0, "No UI/recovery callbacks retained");
        }
    }
    static void reset() {
        ChatRecordDb.reset(); ChatRecordWrites.reset(); HostDirectory.reset();
        android.database.sqlite.SQLiteDatabase.reset();
    }
    static e9 row(long id, int type, String content) {
        e9 r = new e9(); r.field_msgId = id; r.field_msgSvrId = id + 1000; r.field_talker = "room@chatroom";
        r.field_type = type; r.field_content = content; r.field_isSend = 1; r.field_createTime = System.currentTimeMillis();
        HostDirectory.db.seed("message", r, true); return r;
    }
    static Object nativeCall(Method method, Object receiver, Object[] args, Callable<Object> body) throws Throwable {
        return FloatingInstallerChecks.invoke(method, receiver, args, body);
    }
    static void hintAndStatistics() throws Throwable {
        reset(); row(1, 1, "A😀"); row(2, 47, "emoji"); row(3, 1, "seconds").field_createTime /= 1000;
        row(4, 1, "incoming").field_isSend = 0;
        for (e9 message : new ArrayList<>(ChatRecordDb.rows.values()))
            HostDirectory.db.seed("message_shard", ChatRecordDb.copy(message), false); // Independent duplicate rows count once.
        try (Session s = new Session()) {
            s.set(HINT, true); s.healthy(HINT);
            Object runtime = s.owner(HINT), snapshot = field(runtime, "snapshot");
            check((Long) call(snapshot, "getTotalMessages") == 3, "Outgoing/day/seconds/table dedup");
            check((Long) call(snapshot, "getTextCharacters") == 9, "Unicode code points, not UTF-16 units");
            ChatFooter footer = new ChatFooter(s.app, null); footer.input = new TextView(s.app); footer.input.setHint("native");
            Method attach = ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
            Throwable[] failure = {null};
            onMain(() -> { try { nativeCall(attach, footer, new Object[0], () -> null); } catch (Throwable t) { failure[0] = t; } });
            if (failure[0] != null) throw failure[0];
            s.settle(); check(footer.input.getHint().toString().equals("今日已发3条"), "Actual footer callback applies template");
            var database = new com.tencent.wcdb.database.SQLiteDatabase();
            Method update = database.getClass().getDeclaredMethod("updateWithOnConflict", String.class, ContentValues.class, String.class, String[].class, int.class);
            for (String table : List.of("message", "message_shard")) {
                HostDirectory.db.table(table).get(1L).field_isSend = 0;
                HostDirectory.db.table(table).get(3L).field_isSend = 0;
            } // The bulk host-change fixture explicitly updates both independent table copies.
            ContentValues v = new ContentValues(); v.put("msgId", 1L);
            nativeCall(update, database, new Object[]{"message", v, "talker=?", new String[]{"room@chatroom"}, 0}, () -> 2);
            s.settle(); check((Long) call(field(runtime, "snapshot"), "getTotalMessages") == 1, "Multi-row update reloads, not one ID");
            onMain(() -> footer.input.setHint("native later"));
            s.set(HINT, false); check(footer.input.getHint().toString().equals("native later"), "Disable protects native later write");
            s.set(HINT, true); s.healthy(HINT); onMain(() -> { try { nativeCall(attach, footer, new Object[0], () -> null); } catch (Throwable t) { throw new RuntimeException(t); } });
            s.settle(); s.set(HINT, false); check(footer.input.getHint().toString().equals("native later"), "Disable restores captured hint");
        }
        System.out.println("PASS real input installer/template/statistics/bulk/native-write protection");
    }
    static void colorOnlyReload() throws Exception {
        reset();
        try (Session s = new Session()) {
            s.values.put(InputHintSettings.STATISTICS.id(), false);
            s.values.put(InputHintSettings.TEMPLATE.id(), InputHintSettings.VARIABLES.stream()
                    .map(v -> "${" + v + "}").collect(java.util.stream.Collectors.joining("/")));
            s.set(HINT, true);
            var activity = new android.app.Activity();
            var footer = new ChatFooter(activity, null);
            footer.input = new TextView(activity); footer.input.setHint("native colors");
            ((android.view.ViewGroup)activity.getWindow().getDecorView()).addView(footer);
            Object installed = s.owner(HINT);
            for (int round = 0; round < 20; round++) {
                for (int i = 0; i < InputHintSettings.COLORS.size(); i++)
                    s.values.put(InputHintSettings.COLORS.get(i).id(), String.format(java.util.Locale.ROOT, "#FF%06X", round * 256 + i / 2 + 1));
                s.registry.apply(s.values, 3180);
                InputHintRuntime.configure(s.values); s.settle();
                check(installed == s.owner(HINT), "Presentation changes retain the installed statistics/hook owner");
                onMain(() -> s.app.resume(activity)); s.settle(); s.healthy(HINT);
                var hint = (android.text.Spanned)footer.input.getHint();
                var spans = hint.getSpans(0, hint.length(), android.text.style.ForegroundColorSpan.class);
                check(hint.toString().equals("0/0/0/0/0/0/0") && spans.length == 7, "All seven variables retain styled ranges after color-only reload");
                for (int i = 0; i < spans.length; i++) {
                    int start = hint.getSpanStart(spans[i]);
                    check(spans[i].getForegroundColor() == (0xFF000000 | (round * 256 + start / 2 + 1)),
                            "Each color config reaches the matching variable, including same-text updates");
                }
            }
            String originalTemplate = (String)s.values.get(InputHintSettings.TEMPLATE.id());
            s.values.put(InputHintSettings.TEMPLATE.id(), "changed ${totalMsg}");
            InputHintRuntime.configure(s.values);
            s.values.put(InputHintSettings.TEMPLATE.id(), originalTemplate);
            InputHintRuntime.configure(s.values); s.settle();
            check(footer.input.getHint().toString().equals("0/0/0/0/0/0/0"), "A-B-A config burst publishes only the latest template");
            s.values.put(InputHintSettings.TEMPLATE.id(), "new ${totalMsg}");
            Handler.rejecting = true;
            try { InputHintRuntime.configure(s.values); } finally { Handler.rejecting = false; }
            check(!s.errors.isEmpty() && s.errors.stream().allMatch(t -> t instanceof java.util.concurrent.RejectedExecutionException),
                    "Queue refusal is explicitly reported, not a silent success");
            s.errors.clear();
            InputHintRuntime.configure(s.values); s.settle();
            check(footer.input.getHint().toString().equals("new 0") && installed == s.owner(HINT),
                    "Identical config retries after queue refusal and updates an existing input without reattach");
            s.set(HINT, false);
            int pending = Handler.pending(); InputHintRuntime.configure(s.values);
            check(Handler.pending() == pending, "Late config cannot enqueue into the closed generation");
            check(footer.input.getHint().toString().equals("native colors"), "Color reload preserves original hint through cleanup");
        }
        System.out.println("PASS seven variable colors, 20 color-only reloads, resume recovery and original-hint cleanup; JVM spans, not native pixels");
    }
    static void edits() throws Exception {
        reset(); e9 text = row(91, 1, "sender:\nold"); text.field_isSend = 0;
        try (Session s = new Session()) {
            s.set(EDIT, true); s.healthy(EDIT); Object repository = field(s.owner(EDIT), "repository");
            Object result = call(repository, "saveWithResult", 91L, "new😀", "", null);
            check((Boolean) call(result, "getSuccess") && !((Boolean) call(result, "getRequiresReload")), "Native message save and notification");
            check(text.field_content.equals("sender:\nnew😀"), "Incoming group prefix retained");
            call(repository, "saveWithResult", 91L, "again", "", null);
            check(android.database.sqlite.SQLiteDatabase.originals.values().contains("sender:\nold"), "First original never overwritten");
            result = call(repository, "restoreWithResult", 91L, null);
            check((Boolean) call(result, "getSuccess") && text.field_content.equals("sender:\nold"), "Restore uses first original");
            check(android.database.sqlite.SQLiteDatabase.originals.isEmpty(), "Successful restore removes journal entry");
            e9 empty = row(90,1,"");
            call(repository,"saveWithResult",90L,"nonempty","",null);
            result=call(repository,"restoreWithResult",90L,null);
            check((Boolean)call(result,"getSuccess")&&empty.field_content.isEmpty(),"Empty first original can be restored");
            e9 failed = row(89,1,"journal-first");
            android.database.sqlite.SQLiteDatabase.failInsert=true;
            try {call(repository,"saveWithResult",89L,"never","",null);throw new AssertionError("Failed journal accepted write");}
            catch(IllegalStateException expected){check(failed.field_content.equals("journal-first"),"Journal failure prevents host write");}
            finally{android.database.sqlite.SQLiteDatabase.failInsert=false;}
            ChatRecordWrites.notifyFails = true;
            result = call(repository, "saveWithResult", 91L, "fallback", "", null);
            check((Boolean) call(result, "getSuccess") && (Boolean) call(result, "getRequiresReload"), "Committed content with failed native notification explains reload");
            ChatRecordDb.concurrentWrite = true;
                        result = call(repository, "saveWithResult", 91L, "do not overwrite", "", null);
            check(!((Boolean) call(result, "getSuccess")) && text.field_content.equals("native concurrent change"), "Fallback compare-and-write protects concurrent host content");
            e9 transfer = row(92, 419430449, "<msg><appmsg><type>2000</type><title>￥1.00</title><wcpayinfo><total_fee>100</total_fee><feedesc>￥1.00</feedesc></wcpayinfo></appmsg></msg>");
            result = call(repository, "saveWithResult", 92L, "12.30", "", null);
            check((Boolean) call(result, "getSuccess") && transfer.field_content.contains("1230") && transfer.field_content.contains("￥12.30"), "Transfer local display amount conversion");
            result = call(repository, "saveWithResult", 92L, "-1", "", null);
            check(!((Boolean) call(result, "getSuccess")), "Negative transfer amount rejected");
            e9 quote = row(93, 822083633, "<msg><appmsg><title>reply</title><type>57</type><refermsg><type>1</type><svrid>1091</svrid><content>old</content></refermsg></appmsg></msg>");
            result = call(repository, "saveWithResult", 93L, "A<&", "B<&", null);
            check((Boolean) call(result, "getSuccess") && quote.field_content.contains("A&lt;&amp;") && quote.field_content.contains("B&lt;&amp;"), "Quote XML escaping and referenced text");
            android.database.sqlite.SQLiteDatabase.extraCount = 8192;
            e9 full = row(94, 1, "capacity-original");
            try { call(repository, "saveWithResult", 94L, "changed", "", null); throw new AssertionError("Full journal accepted edit"); }
            catch (IllegalStateException expected) { check(full.field_content.equals("capacity-original"), "Capacity refusal precedes message write"); }
            android.database.sqlite.SQLiteDatabase.extraCount = 0;
        }
        System.out.println("PASS native/fallback edit, prefix, first-original restore, quote/transfer and capacity refusal");
    }
    static void menus() throws Throwable {
        reset(); e9 message = row(91, 1, "menu text");
        try (Session s = new Session()) {
            s.set(EDIT, true); s.healthy(EDIT);
            Method create = com.tencent.mm.ui.chatting.viewitems.o0.class.getDeclaredMethod("a", kj5.i4.class, View.class, android.view.ContextMenu.ContextMenuInfo.class);
            Method select = com.tencent.mm.ui.chatting.viewitems.r0.class.getDeclaredMethod("onMMMenuItemSelected", android.view.MenuItem.class, int.class);
            e9 visible = ChatRecordDb.copy(message);
            check(visible != message, "Menu message is detached from persisted SQL row");
            for (Object tag : new Object[]{visible, new com.tencent.mm.ui.chatting.viewitems.ps(visible)})
            for (int anchor : new int[]{0, 0x48435250, 0x48434657}) {
                kj5.i4 menu = new kj5.i4(s.app); if (anchor != 0) menu.add(0, anchor, 0, "anchor");
                android.app.Activity activity = new android.app.Activity(); View view = new View(activity); view.setTag(tag);
                view.getResources().shareIcon=54321;
                Throwable[] failure = {null}; onMain(() -> { try { nativeCall(create, new com.tencent.mm.ui.chatting.viewitems.o0(), new Object[]{menu, view, null}, () -> null); } catch (Throwable t) { failure[0] = t; } });
                if (failure[0] != null) throw failure[0];
                var edit = menu.findItem(0x4E434544); check(edit != null && edit.getTitle().equals("修改"), "Actual menu item and title");
                check(menu.getItem(anchor == 0 ? 0 : 1) == edit, "Actual source menu ordering");
                check(menu.iconCalls==1 && menu.icons.get(0x4E434544)==54321,"Exact CharSequence native icon overload used");
                var foreign = new kj5.i4(s.app).add(0, 0x4E434544, 0, "foreign");
                int[] nativeCount = {0}; nativeCall(select, new com.tencent.mm.ui.chatting.viewitems.r0(), new Object[]{foreign, 0}, () -> { nativeCount[0]++; return null; });
                check(nativeCount[0] == 1 && field(s.owner(EDIT), "dialog") == null, "Foreign same ID is not consumed; host executes once");
                onMain(() -> { try { nativeCall(select,new com.tencent.mm.ui.chatting.viewitems.r0(),new Object[]{edit,0},()->{nativeCount[0]++;return null;}); }catch(Throwable t){throw new RuntimeException(t);} });
                s.settle();Object editor=field(s.owner(EDIT),"dialog");
                check(editor!=null && ((android.app.Dialog)field(editor,"dialog")).isShowing(),"Own selection reaches production dialog after native cleanup");
                onMain(() -> {try {call(editor,"close");}catch(Exception e){throw new RuntimeException(e);}});
                check(nativeCount[0]==2 && field(s.owner(EDIT),"dialog")==null,"Dialog dismiss releases runtime reference");
            }
        }
        System.out.println("PASS actual edit menu ordering, item identity and native cleanup");
    }
    static void lifecycles() throws Exception {
        for (String first : List.of(HINT, EDIT)) for (boolean closeFirst : new boolean[]{true, false}) {
            String second = first.equals(HINT) ? EDIT : HINT;
            try (Session s = new Session()) {
                s.values.put(InputHintSettings.STATISTICS.id(), false);
                for (int i = 0; i < 20; i++) {
                    s.set(first, true); s.healthy(first); s.set(second, true); s.healthy(second);
                    s.set(closeFirst ? first : second, false); s.healthy(closeFirst ? second : first);
                    s.set(closeFirst ? second : first, false);
                    check(FloatingInstallerChecks.hooks.isEmpty(), "20-cycle dual-owner release");
                }
            }
        }
        System.out.println("PASS 80 paired cycles, both enable/disable orders and managed resource release");
    }

    static void staticField(String name, Object value) throws Exception {
        Field f = FloatingInstallerChecks.class.getDeclaredField(name); f.setAccessible(true); f.set(null, value);
    }
    static int attempts() throws Exception {
        Field f = FloatingInstallerChecks.class.getDeclaredField("attempts"); f.setAccessible(true); return f.getInt(null);
    }
    static void rollbackAndLimits() throws Exception {
        for (String id : List.of(HINT, EDIT)) {
            int targets = id.equals(HINT) ? 11 : 2;
            for (int target = 1; target <= targets; target++) {
                reset();
                try (Session s = new Session()) {
                    staticField("failAt", attempts() + target);
                    s.set(id, true);
                    check(!"ENABLED".equals(s.registry.states().get(id)), "Partial native install must fail closed");
                    staticField("failAt", -1); s.set(id, false);
                    check(FloatingInstallerChecks.hooks.isEmpty(), "Partial install rolls back all physical hooks");
                    check(((ResourceBudget) field(s.services, "handles")).used() == 0, "Failed install returns handles");
                } finally { staticField("failAt", -1); }
            }
            reset();
            try (Session s = new Session()) {
                var handles = (ResourceBudget) field(s.services, "handles");
                long limit = definition(id).budget().handles();
                AutoCloseable occupied = handles.reserve(id, 1);
                // With one slot unavailable a full installer cannot silently exceed its declaration.
                s.set(id, true);
                check(!"ENABLED".equals(s.registry.states().get(id)), "Exact declaration capacity refusal");
                s.set(id, false); check(handles.used(id) == 1, "Rejected acquisition returns all but preexisting permit");
                occupied.close(); s.errors.clear(); s.set(id, true); s.healthy(id);
                check(handles.used(id) == limit, "Actual installer reaches exact declared handle count");
                Method held = (Method) FloatingInstallerChecks.hooks.keySet().stream().filter(m -> id.equals(EDIT)
                    ? m.getDeclaringClass().getName().endsWith(".o0") : m.getName().equals("setHint")).findFirst().orElseThrow();
                staticField("failedUnhook", held); s.set(id, false);
                check(handles.used(id) > 0 && FloatingInstallerChecks.hooks.containsKey(held), "Unhook failure stays charged");
                staticField("failedUnhook", null); s.errors.clear(); s.set(id, false);
                check(handles.used(id) == 0 && FloatingInstallerChecks.hooks.isEmpty(), "Cleanup retry releases retained resources");
            } finally { staticField("failedUnhook", null); }
        }
        reset();
        try (Session s = new Session()) {
            s.set(EDIT, true); s.healthy(EDIT); Object repository = field(s.owner(EDIT), "repository");
            android.database.sqlite.SQLiteDatabase.extraCount = 8191;
            e9 last = row(95, 1, "last");
            check((Boolean)call(call(repository, "saveWithResult", 95L, "ok", "", null), "getSuccess"), "8192nd journal record accepted");
            e9 beyond = row(96, 1, "beyond");
            try { call(repository, "saveWithResult", 96L, "no", "", null); throw new AssertionError("8193rd record accepted"); }
            catch (IllegalStateException expected) { check(beyond.field_content.equals("beyond"), "8193rd record rejected before write"); }
            android.database.sqlite.SQLiteDatabase.extraCount = 0;
            android.database.sqlite.SQLiteDatabase.originals.clear();
            android.database.sqlite.SQLiteDatabase.extraBytes = 64L*1024*1024 - last.field_content.length()*2L;
            call(repository, "saveWithResult", 95L, "ok2", "", null);
            try { call(repository, "saveWithResult", 96L, "no", "", null); throw new AssertionError("Journal byte overflow accepted"); }
            catch (IllegalStateException expected) { check(beyond.field_content.equals("beyond"), "Exact byte limit/refusal preserves originals"); }
            android.database.sqlite.SQLiteDatabase.extraBytes = 0;
        }
        System.out.println("PASS 13 physical install failure points, exact handles/journal bounds, failed-unhook accounting and retry");
    }
    static void sharedConsumers() throws Throwable {
        reset();
        Method attach = ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
        for (String other : List.of("floating_chat_header", "floating_chat_footer", "four_page_immersive", "swipe_quote")) {
            for (boolean hintFirst : new boolean[]{true, false}) for (int cycle=0;cycle<20;cycle++) {
                try (Session s = new Session()) {
                    s.values.put(InputHintSettings.STATISTICS.id(), false);
                    FeatureContext[] peer = {null}; int[] peerCalls = {0};
                    s.registry.register(definition(other), c -> { peer[0] = c; c.modify(attach, invocation -> { Object v = invocation.proceed(); peerCalls[0]++; return v; }); });
                    s.set(hintFirst ? HINT : other, true); s.set(hintFirst ? other : HINT, true);
                    s.healthy(HINT); s.healthy(other);
                    for (boolean closeHint : new boolean[]{true, false}) {
                        int[] host = {0}; nativeCall(attach, new ChatFooter(s.app, null), new Object[0], () -> { host[0]++; return null; });
                        check(host[0] == 1 && peerCalls[0] > 0, "Shared footer host once and peer visible: " + other);
                        s.set(closeHint ? HINT : other, false);
                        check(FloatingInstallerChecks.hooks.containsKey(attach), "Surviving footer owner keeps physical hook");
                        s.set(closeHint ? HINT : other, true);
                    }
                    s.set(other, false); s.set(HINT, false);
                }
            }
        }
        Method menu = com.tencent.mm.ui.chatting.viewitems.o0.class.getDeclaredMethod("a", kj5.i4.class, View.class, android.view.ContextMenu.ContextMenuInfo.class);
        Method selected = com.tencent.mm.ui.chatting.viewitems.r0.class.getDeclaredMethod("onMMMenuItemSelected", android.view.MenuItem.class, int.class);
        for (String other : List.of("message_forward", "script_plugins", "conversation_analysis")) for (boolean editFirst : new boolean[]{true, false}) for (int cycle=0;cycle<20;cycle++) {
            try (Session s = new Session()) {
                int[] callbacks = {0};
                s.registry.register(definition(other), c -> {
                    for (Method target : List.of(menu, selected)) c.modify(target, invocation -> { Object v = invocation.proceed(); callbacks[0]++; return v; });
                });
                if (other.equals("message_forward")) s.values.put(MessageForwardSettings.CHAT_ENABLED.id(), true);
                s.set(editFirst ? EDIT : other, true); s.set(editFirst ? other : EDIT, true);
                s.healthy(EDIT); s.healthy(other);
                for (Method target : List.of(menu, selected)) {
                    int[] host = {0}; nativeCall(target, target.getDeclaringClass().getConstructor().newInstance(),
                        target == menu ? new Object[]{null,null,null} : new Object[]{null,0}, () -> {host[0]++; return null;});
                    check(host[0] == 1, "Shared menu host once: " + other);
                }
                check(callbacks[0] == 2, "Both menu targets reach peer");
                s.set(EDIT, false); check(FloatingInstallerChecks.hooks.containsKey(menu), "Peer menu survives editor close");
                s.set(EDIT, true); s.set(other, false); check(FloatingInstallerChecks.hooks.containsKey(menu), "Editor menu survives peer close");
                if (other.equals("message_forward")) { s.values.put(MessageForwardSettings.CHAT_ENABLED.id(), false); s.registry.apply(s.values,3180); }
                s.set(other, false);
            }
        }
        System.out.println("PASS all four direct Footer and three direct menu peer adapter contracts, both orders; peer business bodies are doubles");
    }

    static void configurationAndGeneration() throws Exception {
        reset(); row(1, 1, "initial");
        try (Session s = new Session(true)) {
            s.registry.apply(s.values, 3180); s.settle();
            check(FloatingInstallerChecks.hooks.isEmpty(), "Production bindings default off");
            s.set(HINT, true); s.set(EDIT, true); s.healthy(HINT); s.healthy(EDIT);
            Object first = s.owner(HINT);
            s.registry.apply(s.values, 3180); s.settle();
            check(s.owner(HINT) == first, "Unchanged config preserves production installation");
            s.values.put(InputHintSettings.TEMPLATE.id(), "count=${totalMsg}");
            s.registry.apply(s.values, 3180); InputHintRuntime.configure(s.values); s.settle();
            s.healthy(HINT); s.healthy(EDIT);
            check(s.owner(HINT) == first, "Template presentation change retains the actual installed statistics owner");
            HostDirectory.switchAccount("second-account");
            Object stale = s.owner(HINT), statistics = field(stale, "statistics");
            call(statistics, "request", 0L); s.settle();
            check(s.registry.needsRecovery(), "Account generation invalidates context");
            s.errors.clear(); s.registry.apply(s.values,3180); s.settle(); s.healthy(HINT); s.healthy(EDIT);
            check(s.owner(HINT) != stale, "Account change obtains a fresh statistics owner");
            for (int i=0;i<20;i++) { s.set(HINT,false); s.set(HINT,true); s.healthy(HINT); }
        }
        reset(); row(1,1,"in-flight");
        try (Session s = new Session()) {
            CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
            ChatRecordDb.entered = entered; ChatRecordDb.release = release;
            try {
                s.values.put(InputHintSettings.ENABLED.id(),true); s.registry.apply(s.values,3180);
                check(entered.await(5,TimeUnit.SECONDS),"Statistics query entered");
                Object old = s.owner(HINT), statistics = field(old,"statistics");
                for(long id=1;id<=257;id++) call(statistics,"request",id);
                check((Boolean)field(statistics,"full") && ((Set<?>)field(statistics,"pending")).isEmpty(),"Pending overflow becomes one full reload");
                s.values.put(InputHintSettings.ENABLED.id(),false);s.registry.apply(s.values,3180); Handler.drain();
                check(!(Boolean)call(statistics,"idle"),"Cancellation does not pretend worker exited");
                check(((ResourceBudget)field(s.services,"ownedHandles")).used(HINT)>0,"In-flight owner remains charged");
                s.values.put(InputHintSettings.ENABLED.id(),true);s.registry.apply(s.values,3180);
                check(!"ENABLED".equals(s.registry.states().get(HINT)),"Old generation blocks premature reinstall");
                ChatRecordDb.entered=null;ChatRecordDb.release=null;release.countDown();s.settle();
                check((Long)call(field(old,"snapshot"),"getTotalMessages")==0L,"Old worker cannot publish late statistics");
                s.errors.clear();s.registry.apply(s.values,3180);s.settle();s.healthy(HINT);
                check(s.owner(HINT)!=old,"Reopen after worker exit uses fresh generation");
            } finally { ChatRecordDb.entered=null;ChatRecordDb.release=null;release.countDown(); }
        }
        System.out.println("PASS actual RuntimeFeatures/config bindings, account refresh, 20 statistics-on cycles, in-flight close/accounting/late isolation");
    }

    static void statisticsCapacity() throws Exception {
        reset();
        for (int i=1;i<=InputHintSettings.MAX_MESSAGES;i++) row(i,1,"x");
        try(Session s=new Session()) {
            s.set(HINT,true);s.healthy(HINT);Object owner=s.owner(HINT), statistics=field(owner,"statistics");
            Object snapshot=field(owner,"snapshot");
            check((Long)call(snapshot,"getTotalMessages")==65536L,"Exact contribution capacity accepted");
            row(65537,1,"overflow");call(statistics,"request",0L);s.settle();
            check(!s.errors.isEmpty() && field(owner,"snapshot")==snapshot,"Overflow rejects partial publication and preserves previous snapshot");
            ChatRecordDb.rows.remove(65537L);ChatRecordDb.rows.remove(1L);s.errors.clear();
            call(statistics,"request",0L);s.settle();s.healthy(HINT);
            check((Long)call(field(owner,"snapshot"),"getTotalMessages")==65535L,"Capacity recovery recomputes exact totals");
        }
        ChatRecordDb.rows.clear();
        System.out.println("PASS 65536 exact contributions, overflow no partial publish and retry recovery");
    }
    static void editStatisticsNotifications() throws Exception {
        for (boolean fallback : new boolean[]{false, true}) {
            reset();
            e9 message = row(71, 1, "old");
            ChatRecordWrites.notifyFails = fallback;
            try (Session s = new Session(true)) {
                s.set(HINT, true); s.set(EDIT, true);
                s.healthy(HINT); s.healthy(EDIT);
                Object repository = field(s.owner(EDIT), "repository");
                Object result = call(repository, "saveWithResult", 71L, "new😀text", "", null);
                s.settle();
                Object snapshot = field(s.owner(HINT), "snapshot");
                check((Boolean) call(result, "getSuccess"), "Co-enabled editor save succeeds");
                check((Long) call(snapshot, "getTotalMessages") == 1L &&
                        (Long) call(snapshot, "getTextCharacters") == 8L,
                        "Editor write -> shared WCDB observer -> exact updated statistics, not another sent message");
                result = call(repository, "restoreWithResult", 71L, null);
                s.settle(); snapshot = field(s.owner(HINT), "snapshot");
                check((Boolean) call(result, "getSuccess") &&
                        (Long) call(snapshot, "getTextCharacters") == 3L,
                        "Restore propagates through shared observer with both native and fallback write doubles");
                if (fallback) {
                    check(s.errors.size() == 2 && s.errors.stream().allMatch(t -> t instanceof IllegalStateException),
                            "Both committed writes report their injected native-notification failures");
                    s.errors.clear();
                }
                s.set(EDIT, false); s.healthy(HINT);
            }
        }
        System.out.println("PASS editor save/restore -> shared WCDB -> input statistics; native write/SQL bodies are explicit doubles");
    }
    static void inputHintStartup() throws Exception {
        for (int round = 0; round < 20; round++) {
            reset();
            try (Session s = new Session()) {
                var waiting = new com.nice.mm.core.host.HostNotReadyException();
                HostDirectory.identityFailure = waiting;
                s.set(HINT, true);
                check("WAITING".equals(s.registry.states().get(HINT)), "Database-not-ready before input UI ownership must remain WAITING: " + s.registry.states() + s.errors);
                check(s.errors.isEmpty(), "Expected input startup wait produces no lifecycle error");
                check(FloatingInstallerChecks.hooks.isEmpty() && s.app.callbacks() == 0 && Handler.pending() == 0,
                        "Waiting does not install hooks, retain callbacks or require asynchronous UI rollback");
                for (String n : List.of("handles", "ownedHandles", "capabilityLeases"))
                    check(((ResourceBudget) field(s.services, n)).used() == 0, "Waiting returns all " + n);
                HostDirectory.identityFailure = null;
                s.registry.apply(s.values, 3180); s.settle(); s.healthy(HINT);
                s.set(HINT, false);
                HostDirectory.identityFailure = waiting;
                s.values.put(InputHintSettings.STATISTICS.id(), false);
                s.set(HINT, true); s.healthy(HINT);
                check(field(s.owner(HINT), "statistics") == null, "Statistics-off hint never requires the database");
                s.set(HINT, false);
            } finally { HostDirectory.identityFailure = null; }
        }
        reset();
        try (Session s = new Session()) {
            var failure = new IllegalStateException("fixture ordinary identity failure");
            HostDirectory.identityFailure = failure;
            s.set(HINT, true);
            check("FAILED".equals(s.registry.states().get(HINT)) && s.errors.contains(failure),
                    "Ordinary identity error remains FAILED and keeps exact error identity");
            HostDirectory.identityFailure = null; s.errors.clear();
            s.registry.apply(s.values, 3180); s.settle(); s.healthy(HINT);
        } finally { HostDirectory.identityFailure = null; }
        System.out.println("PASS 20 real input-installer cold waits/recovery/statistics-off cycles, zero resource residue; ordinary identity failure remains visible");
    }
    public static void main(String[] args) throws Throwable {
        if (args.length > 0 && args[0].equals("input-startup")) { inputHintStartup(); return; }
        inputHintStartup(); hintAndStatistics(); colorOnlyReload(); edits(); menus(); lifecycles(); rollbackAndLimits(); sharedConsumers(); configurationAndGeneration(); statisticsCapacity(); editStatisticsNotifications();
        System.out.println("PASS chat record production checks: " + assertions + " assertions; platform/host/SQL are doubles");
    }
}
