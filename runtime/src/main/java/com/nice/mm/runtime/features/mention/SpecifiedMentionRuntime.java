package com.nice.mm.runtime.features.mention;

import android.app.Application;
import android.content.Context;
import android.os.Looper;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.ContextMenu;
import android.view.MenuItem;
import android.view.View;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.MentionExtensionSettings;
import com.nice.mm.core.feature.MentionPolicy;
import com.nice.mm.core.feature.SpecifiedMentionTargets;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.runtime.config.EmojiChoiceProtocol;
import com.nice.mm.runtime.config.SpecifiedMentionConfig;
import com.nice.mm.runtime.platform.FeatureUi;
import java.lang.ref.WeakReference;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Arrays;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.IntStream;

/** Specified mentions under the existing mention-extension owner, for host 3180 only. */
final class SpecifiedMentionRuntime implements AutoCloseable {
    private static final int MENU_ID = 0x4e4d4154;
    private static final int TEXT_APP_ROW = 16777265, QUOTE_ROW = 822083633;
    private static final int ART_SMILEY_FLAG = 4, MAX_QUEUED_WORKERS = MentionExtensionSettings.SPECIFIED_WORKERS;
    private static final long SOURCE_TTL = 120_000, ROSTER_TTL = 30_000;
    private record Account(String id, WeakReference<Object> storage) { }
    private record Membership(Account account, String room, Set<String> members, long expires) { }
    private record Selection(WeakReference<MenuItem> item, String room, WeakReference<Object> storage) { }
    private record Key(String account, String room, long id, int type) { }
    private record Prepared(Send send, Object appMessage, String source) { }
    private record Send(Account account, String room, int type, List<String> users, long expires) { }
    private final FeatureContext context;
    private final Application app;
    private final WeChatMentionApi api;
    private final FeatureUi ui;
    private final MessageSnapshot.Reader reader;
    private final String allCommand;
    private BudgetCache<Key, Send> pending;
    private static final class SendScope {
        final Send send;
        Object row;
        long rowId;
        SendScope(Send send) { this.send = send; }
    }
    private final List<AutoCloseable> subscriptions = new ArrayList<>(5);
    // Only admission tokens are retained, never the text or a strong worker/View reference.
    private record Queued(WeakReference<Object> worker, WeakReference<Object> storage) { }
    private final Queued[] queued = new Queued[MAX_QUEUED_WORKERS];
    private final Object writeLock = new Object();
    private final ThreadLocal<SendScope> sending = new ThreadLocal<>();
    private volatile boolean ready;
    private volatile SpecifiedMentionTargets targets;
    private volatile Account account;
    private volatile Membership membership;
    private volatile Selection menuSelection;
    private Field room, body, source, footerQuote, footerContext, quoteMessage;
    private Field local, flags, requestedRoom, workerComposer, composerContext;
    private Method footerTalker, setSource;

    SpecifiedMentionRuntime(FeatureContext context, Application app, WeChatMentionApi api,
                            FeatureUi ui, MessageSnapshot.Reader reader, String allCommand) {
        this.context = context;
        this.app = app;
        this.api = api;
        this.ui = ui;
        this.reader = reader;
        this.allCommand = allCommand;
        targets = SpecifiedMentionTargets.decode(context.setting(MentionExtensionSettings.SPECIFIED_TARGETS));
    }

    void install(HostReflection access) throws Exception {
        boolean modern = api.modern;
        Class<?> worker = access.type(modern ? "com.tencent.mm.ui.chatting.component.an" : "com.tencent.mm.ui.chatting.component.pm");
        room = access.field(worker, "m");
        body = access.field(worker, "n");
        source = access.field(worker, "p");
        Method run = access.method(worker, "run");
        Class<?> composer = access.type(modern ? "com.tencent.mm.ui.chatting.component.zm" : "com.tencent.mm.ui.chatting.component.om");
        local = access.field(worker, "d");
        flags = access.field(worker, "o");
        requestedRoom = access.field(worker, "i");
        workerComposer = access.field(worker, "u");
        composerContext = access.field(composer, "d");
        var constructor = worker.getDeclaredConstructor(composer, boolean.class, String.class,
                access.type(modern ? "com.tencent.mm.storage.z3" : "com.tencent.mm.storage.y3"), String.class, boolean.class, String.class,
                String.class, String.class, int.class, Map.class, String.class, String.class,
                access.type(modern ? "gp3.f4" : "tn3.f4"), Context.class);
        constructor.setAccessible(true);
        Class<?> footer = access.type("com.tencent.mm.pluginsdk.ui.chat.ChatFooter");
        footerQuote = access.field(footer, modern ? "N" : "L");
        footerContext = access.field(footer, modern ? "A3" : "e4");
        footerTalker = access.method(access.type(modern ? "com.tencent.mm.pluginsdk.ui.chat.f5" : "com.tencent.mm.pluginsdk.ui.chat.n5"), "c");
        Method quote = access.method(footer, modern ? "Q0" : "V0", String.class, Integer.class, access.type("java.util.HashMap"));
        quoteMessage = access.field(access.type(modern ? "com.tencent.mm.storage.ca" : "com.tencent.mm.storage.ba"), "a");
        setSource = access.method(api.messageType(), "r3", String.class);
        if (room.getType() != String.class || body.getType() != String.class || source.getType() != Map.class ||
                local.getType() != boolean.class || flags.getType() != int.class || requestedRoom.getType() != String.class ||
                workerComposer.getType() != composer || !Runnable.class.isAssignableFrom(worker) ||
                !composerContext.getType().getName().equals(modern ? "wk5.d" : "gk5.d") || quoteMessage.getType() != api.messageType() ||
                !View.class.isAssignableFrom(footerQuote.getType()) || footerContext.getType() != footerTalker.getDeclaringClass() ||
                Modifier.isStatic(run.getModifiers()) || run.getReturnType() != void.class ||
                Modifier.isStatic(quote.getModifiers()) || quote.getReturnType() != boolean.class ||
                footerTalker.getReturnType() != String.class || setSource.getReturnType() != void.class)
            throw new NoSuchMethodException("Specified mention host descriptor");
        Class<?> tag = access.type(modern ? "com.tencent.mm.ui.chatting.viewitems.ws" : "com.tencent.mm.ui.chatting.viewitems.ps");
        Method message = access.method(tag, "c");
        Class<?> menu = access.type(modern ? "ak5.h4" : "kj5.i4");
        Method add = access.method(menu, "add", int.class, int.class, int.class, CharSequence.class);
        Method create = access.method(access.type("com.tencent.mm.ui.chatting.viewitems.o0"), "a", menu,
                View.class, ContextMenu.ContextMenuInfo.class);
        Method click = access.method(access.type("com.tencent.mm.ui.chatting.viewitems.r0"),
                "onMMMenuItemSelected", MenuItem.class, int.class);
        if (message.getReturnType() != api.messageType() || add.getReturnType() != MenuItem.class ||
                create.getReturnType() != void.class || click.getReturnType() != void.class)
            throw new NoSuchMethodException("Specified mention menu descriptor");
        context.own(this);
        pending = context.cache();
        modify(constructor, call -> {
            Object result = call.proceed();
            try { enqueueWorker(call.receiver()); }
            catch (Exception failure) { context.report(failure); }
            return result;
        });
        modify(run, this::ordinary);
        modify(quote, this::quote);
        modify(create, call -> {
            Object result = call.proceed();
            if (isReady()) addMenu(call, message, add);
            return result;
        });
        modify(click, this::menuClick);
        ready = true;
        try {
            context.submit(() -> { try { readAccount(); } catch (Exception failure) { context.report(failure); } });
        } catch (RejectedExecutionException rejected) { context.report(rejected); }
    }

    private void modify(Executable method, FeatureInterceptor action) throws Exception {
        subscriptions.add(context.specifiedMentionModification(method,
                call -> isReady() ? action.invoke(call) : call.proceed()));
    }

    boolean isReady() { return ready && context.isActive(); }

    private void addMenu(FeatureInvocation call, Method message, Method add) {
        Selection previous = menuSelection;
        menuSelection = null;
        try {
            if (!(call.argument(0) instanceof ContextMenu menu) || !(call.argument(1) instanceof View view)) return;
            Object tag = view.getTag();
            if (tag == null) return;
            Object nativeMessage = api.messageType().isInstance(tag) ? tag :
                    message.getDeclaringClass().isInstance(tag) ? HostReflection.invoke(message, tag) : null;
            if (nativeMessage == null) return;
            String talker = reader.talker(nativeMessage);
            if (!SpecifiedMentionTargets.isRoom(talker)) return;
            Object storage = api.storageIdentity();
            if (storage == null) return;
            MenuItem existing = menu.findItem(MENU_ID);
            if (existing != null) {
                if (previous != null && existing == previous.item().get() && talker.equals(previous.room()) &&
                        storage == previous.storage().get()) menuSelection = previous;
                return;
            }
            MenuItem item = (MenuItem) HostReflection.invoke(add, menu, 0, MENU_ID, 0, "艾特文本");
            int size = Math.round(24 * view.getResources().getDisplayMetrics().density);
            item.setIcon(new MentionIcon(size));
            menuSelection = new Selection(new WeakReference<>(item), talker, new WeakReference<>(storage));
        } catch (Exception failure) { context.report(failure); }
    }

    private Object menuClick(FeatureInvocation call) throws Throwable {
        if (!(call.argument(0) instanceof MenuItem item) || item.getItemId() != MENU_ID) return call.proceed();
        Selection selection = menuSelection;
        if (selection == null || selection.item().get() != item || !isReady()) return call.proceed();
        menuSelection = null;
        if (!ui.specifiedChoices(() -> roster(selection)))
            ui.notice("群成员选择正在处理，请稍后再试");
        return null;
    }

    private Account readAccount() throws Exception {
        var directory = api.directory();
        Object db = directory.databaseIdentity();
        String id = directory.account();
        if (!context.isActive() || directory.databaseIdentity() != db)
            throw new IllegalStateException("Specified mention account changed");
        Account current = account;
        if (current != null && current.storage().get() == db && current.id().equals(id)) return current;
        Account next = new Account(id, new WeakReference<>(db));
        membership = null;
        account = next;
        return next;
    }

    private boolean sameAccount(Account owner) {
        if (owner == null || account != owner || !isReady()) return false;
        try {
            Object db = owner.storage().get();
            return db != null && db == api.storageIdentity();
        } catch (Exception failure) { return false; }
    }

    private FeatureUi.SpecifiedRoster roster(Selection selection) throws Exception {
        String talker = selection.room();
        Account owner = readAccount();
        if (owner.storage().get() != selection.storage().get())
            throw new IllegalStateException("Specified picker account changed");
        var directory = api.directory();
        Object db = directory.databaseIdentity();
        List<String> members = directory.members(db, talker);
        if (!members.contains(owner.id()) || !sameAccount(owner)) throw new IllegalStateException("Unavailable group roster");
        List<String> eligible = MentionPolicy.completeRecipients(members, owner.id());
        Set<String> current = Set.copyOf(eligible);
        List<String> saved = targets.get(owner.id(), talker);
        List<String> selected = SpecifiedMentionTargets.current(saved, current);
        if (!saved.equals(selected)) persist(owner, talker, saved, selected);
        membership = new Membership(owner, talker, current, SystemClock.elapsedRealtime() + ROSTER_TTL);
        Runnable checkOwner = () -> {
            if (!context.isActive() || account != owner) throw new RejectedExecutionException("Specified picker retired");
        };
        var names = directory.emojiMemberNames(db, talker, eligible, checkOwner);
        var avatars = directory.specifiedMemberAvatars(db, eligible, checkOwner);
        Set<String> selectedSet = Set.copyOf(selected);
        int[] initial = IntStream.range(0, eligible.size()).filter(i -> selectedSet.contains(eligible.get(i))).toArray();
        if (!sameAccount(owner)) throw new IllegalStateException("Specified picker account changed");
        return new FeatureUi.SpecifiedRoster(names.labels(), names.aliases(), avatars, initial,
                rows -> save(owner, talker, eligible, selected, rows));
    }

    private void save(Account owner, String talker, List<String> eligible, List<String> expected, int[] rows) {
        try {
            context.submit(() -> {
                try {
                    if (!sameAccount(owner)) return;
                    List<String> chosen = EmojiChoiceProtocol.selected(eligible, rows);
                    var directory = api.directory();
                    var members = directory.members(directory.databaseIdentity(), talker);
                    if (!members.contains(owner.id()) || !sameAccount(owner))
                        throw new IllegalStateException("Specified picker room changed");
                    persist(owner, talker, expected, SpecifiedMentionTargets.current(chosen, Set.copyOf(members)));
                } catch (Exception failure) { context.report(failure); ui.notice("保存艾特名单失败，原配置未更改"); }
            });
        } catch (RejectedExecutionException full) { ui.notice("保存艾特名单繁忙，请重试"); }
    }

    private void persist(Account owner, String talker, List<String> expected, List<String> chosen) {
        // Roster pruning and picker saves can finish on different workers. Publish in write order.
        synchronized (writeLock) {
            if (!sameAccount(owner)) throw new IllegalStateException("Specified picker retired");
            var saved = SpecifiedMentionConfig.update(app, owner.id(), talker, expected, chosen);
            if (sameAccount(owner)) targets = saved;
        }
    }

    private List<String> users(Account owner, String talker) {
        var lists = targets;
        if (lists == null || !SpecifiedMentionTargets.isRoom(talker) || !sameAccount(owner)) return List.of();
        var saved = lists.get(owner.id(), talker);
        var cached = membership;
        return cached != null && cached.account() == owner && cached.room().equals(talker) &&
                cached.expires() > SystemClock.elapsedRealtime() ? SpecifiedMentionTargets.current(saved, cached.members()) : saved;
    }

    private boolean ordinaryRoom(Object worker, String talker) throws IllegalAccessException {
        return SpecifiedMentionTargets.isRoom(talker) && talker.equals(requestedRoom.get(worker)) &&
                !local.getBoolean(worker) && (flags.getInt(worker) & ART_SMILEY_FLAG) == 0;
    }

    private void enqueueWorker(Object worker) throws Exception {
        var snapshot = targets;
        if (!isReady() || snapshot == null || snapshot.isEmpty() || !ordinaryRoom(worker, (String) room.get(worker))) return;
        Object storage = api.storageIdentity();
        if (storage == null) return;
        synchronized (queued) {
            if (!isReady()) return;
            for (int i = 0; i < queued.length; i++) {
                if (queued[i] == null || queued[i].worker().get() == null) {
                    queued[i] = new Queued(new WeakReference<>(worker), new WeakReference<>(storage));
                    return;
                }
            }
        }
    }

    private WeakReference<Object> takeWorker(Object worker) {
        synchronized (queued) {
            for (int i = 0; i < queued.length; i++) {
                Queued entry = queued[i];
                if (entry != null && entry.worker().get() == worker) {
                    queued[i] = null;
                    return entry.storage();
                }
            }
        }
        return null;
    }

    private static List<String> manualUsers(Object source) {
        Object value = source instanceof Map<?, ?> map ? map.get("atuserlist") : null;
        return value instanceof String at && at.length() <= 131000
                ? MentionPolicy.users("<atuserlist>" + at + "</atuserlist>") : List.of();
    }

    private Prepared prepare(Object worker, WeakReference<Object> storage) throws Exception {
        if (storage == null || Looper.myLooper() == Looper.getMainLooper() ||
                composerContext.get(workerComposer.get(worker)) == null) return null;
        Object db = storage.get();
        if (db == null || api.storageIdentity() != db) return null;
        String talker = (String) room.get(worker), text = (String) body.get(worker);
        if (text == null || text.isEmpty() || text.length() > 32768 ||
                allCommand != null && MentionPolicy.body(text, allCommand) != null) return null;
        Account owner = account;
        if (!sameAccount(owner)) owner = readAccount();
        if (owner.storage().get() != db) return null;
        List<String> saved = users(owner, talker);
        if (saved.isEmpty()) return null;
        var combined = new LinkedHashSet<>(manualUsers(source.get(worker)));
        combined.addAll(saved);
        var recipients = List.copyOf(combined);
        String xmlSource = MentionPolicy.merge(null, recipients);
        Object parsed = api.parseXmlAppMsg(MentionPolicy.specifiedTextXml(text, xmlSource));
        if (parsed == null || !sameAccount(owner)) return null;
        return new Prepared(new Send(owner, talker, TEXT_APP_ROW, recipients, expiry()), parsed, xmlSource);
    }

    private Object ordinary(FeatureInvocation call) throws Throwable {
        if (sending.get() != null) return call.proceed();
        WeakReference<Object> storage = takeWorker(call.receiver());
        if (storage == null) return call.proceed();
        Prepared prepared = null;
        try { prepared = prepare(call.receiver(), storage); }
        catch (Exception | LinkageError failure) { context.report(failure); }
        if (prepared == null || !live(prepared.send())) return call.proceed();
        Send send = prepared.send();
        // Claim this worker invocation after preflight. Never replay the original after invoking the sender.
        var scope = new SendScope(send);
        sending.set(scope);
        try {
            long id = api.sendXmlAppMsg(send.room(), prepared.appMessage(), prepared.source());
            if (id > 0) {
                if (id != scope.rowId) remember(send, id);
            } else ui.notice("艾特文本未确认送出，请先检查会话");
        } catch (Exception | LinkageError failure) {
            context.report(failure);
            ui.notice("艾特文本发送结果未确认，请先检查会话");
        } finally { sending.remove(); }
        return null;
    }

    private Object quote(FeatureInvocation call) throws Throwable {
        if (sending.get() != null || !(call.argument(0) instanceof String text) || text.isEmpty()) return call.proceed();
        Send send = null;
        try {
            Object footer = call.receiver();
            if (footerQuote.get(footer) instanceof View quote && quote.isShown()) {
                Object tag = quote.getTag();
                if (quoteMessage.getDeclaringClass().isInstance(tag) && quoteMessage.get(tag) != null) {
                    String talker = (String) HostReflection.invoke(footerTalker, footerContext.get(footer));
                    Account owner = account;
                    List<String> users = users(owner, talker);
                    if (!users.isEmpty()) {
                        var combined = new LinkedHashSet<>(manualUsers(call.argument(2)));
                        combined.addAll(users);
                        send = new Send(owner, talker, QUOTE_ROW, List.copyOf(combined), expiry());
                    }
                }
            }
        } catch (Exception failure) { context.report(failure); }
        if (send == null) return call.proceed();
        sending.set(new SendScope(send));
        try { return call.proceed(); } finally { sending.remove(); }
    }

    private static long expiry() { return SystemClock.elapsedRealtime() + SOURCE_TTL; }
    private boolean live(Send send) { return send.expires() > SystemClock.elapsedRealtime() && sameAccount(send.account()); }
    private static boolean matches(Send send, MessageSnapshot message) {
        return message.direction() == 1 && message.type() == send.type() && message.talker().equals(send.room());
    }

    boolean beforeInsert(Object nativeMessage, MessageSnapshot message) {
        var scope = sending.get();
        if (scope == null || scope.row != null || !matches(scope.send, message) || !live(scope.send)) return false;
        scope.row = nativeMessage;
        try {
            // For native quotes the quoted item's own source is kept untouched; write only the outgoing row.
            String old = reader.msgSource(nativeMessage);
            String next = merge(old, scope.send.users());
            if (!next.equals(old)) HostReflection.invoke(setSource, nativeMessage, next);
        } catch (Exception failure) { context.report(failure); }
        return true;
    }

    void afterInsert(Object result) {
        var scope = sending.get();
        if (scope != null && result instanceof Number id && id.longValue() > 0) {
            scope.rowId = id.longValue();
            remember(scope.send, scope.rowId);
        }
    }

    String sourceFor(MessageSnapshot message, String serialized, Object nativeMessage) {
        if (!isReady() || message.direction() != 1 || message.type() != TEXT_APP_ROW && message.type() != QUOTE_ROW)
            return serialized;
        var owner = account;
        if (owner == null) return serialized;
        var scope = sending.get();
        Send send = scope != null && scope.row == nativeMessage ? scope.send
                : pending.get(new Key(owner.id(), message.talker(), message.id(), message.type()));
        if (send == null || !live(send)) return serialized;
        try { return merge(merge(serialized, MentionPolicy.users(reader.msgSource(nativeMessage))), send.users()); }
        catch (RuntimeException | IllegalAccessException failure) { context.report(failure); return serialized; }
    }

    private void remember(Send send, long id) {
        if (!live(send)) return;
        try {
            long now = SystemClock.elapsedRealtime();
            var key = new Key(send.account().id(), send.room(), id, send.type());
            synchronized (pending) {
                pending.removeIf((ignored, value) -> value.expires() <= now || value.account() != send.account());
                // The insertion and its outer send can both return the same outgoing row.
                if (pending.get(key) != null) return;
                long weight = 256;
                for (String idValue : send.users()) weight += 48L + idValue.length() * 2L;
                pending.put(key, send, weight);
            }
        } catch (Exception failure) { context.report(failure); }
    }

    private static String merge(String original, List<String> extra) {
        if (extra.isEmpty()) return original;
        LinkedHashSet<String> combined = new LinkedHashSet<>(MentionPolicy.users(original));
        combined.addAll(extra);
        return MentionPolicy.merge(original, List.copyOf(combined));
    }

    @Override public void close() {
        ready = false;
        account = null;
        membership = null;
        menuSelection = null;
        targets = null;
        synchronized (queued) { Arrays.fill(queued, null); }
        for (int i = subscriptions.size() - 1; i >= 0; i--) {
            try { subscriptions.get(i).close(); }
            catch (Exception failure) { context.report(failure); }
        }
        subscriptions.clear();
        if (pending != null) pending.close();
    }

    private static final class MentionIcon extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;
        MentionIcon(int size) {
            this.size = size;
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(0xff444444);
        }
        @Override public void draw(Canvas canvas) {
            var box = getBounds();
            paint.setTextSize(box.height() * .80f);
            canvas.drawText("@", box.exactCenterX(), box.exactCenterY() - (paint.ascent() + paint.descent()) * .5f, paint);
        }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int value) { paint.setAlpha(value); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter value) { paint.setColorFilter(value); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
