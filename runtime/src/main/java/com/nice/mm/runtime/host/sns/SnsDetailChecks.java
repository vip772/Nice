package com.nice.mm.runtime.host.sns;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.SnsWire;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.runtime.host.snsfake.LocalPostIds;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.IntPredicate;
import java.util.function.LongConsumer;

/** Bounded native object-detail verification; a missing timeline entry alone never proves deletion. */
public final class SnsDetailChecks implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private static final int MAX_PENDING = 2, MAX_WAITING = 32, MAX_RECENT = 32;
    private final FeatureContext context;
    private final LongConsumer deleted, unavailable, visible, retained;
    private final IntPredicate supported;
    private final Constructor<?> constructor;
    private final Method queue, send, cancel, account, forbidAccess;
    private final Field network, response, payload, object, objectId, deleteFlag;
    private final String initialAccount;
    private final BudgetCache<Long, Long> recent;
    private final BudgetCache<Long, Long> viewed;
    private final long[] viewedOrder = new long[64];
    private int viewedNext;
    private final Handler deadlines = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Long> waiting = new ArrayDeque<>();
    private final IdentityHashMap<Object, Pending> pending = new IdentityHashMap<>();
    private volatile boolean closed;
    private final boolean current;
    private boolean pumping, cleanupQueued, cleaned;
    private final Runnable dispatchCall = this::dispatch;
    private static final Handler CLEANUP = new Handler(Looper.getMainLooper());
    private record Pending(long id, Runnable timeout) { }

    public SnsDetailChecks(FeatureContext context, ClassLoader loader, LongConsumer deleted,
                           LongConsumer unavailable, LongConsumer visible, LongConsumer retained,
                           IntPredicate supported) throws Exception {
        this.context = context; this.deleted = deleted; this.unavailable = unavailable;
        this.visible = visible; this.retained = retained; this.supported = supported;
        current = switch (context.hostProfile()) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("SNS detail profile unsupported");
        };
        Class<?> scene = Class.forName("com.tencent.mm.plugin.sns.model.q2", false, loader);
        Class<?> base = Class.forName(current ? "com.tencent.mm.modelbase.n1" : "com.tencent.mm.modelbase.m1", false, loader);
        Class<?> queues = Class.forName(current ? "com.tencent.mm.modelbase.s1" : "com.tencent.mm.modelbase.r1", false, loader);
        constructor = scene.getDeclaredConstructor(long.class, boolean.class, boolean.class);
        constructor.setAccessible(true);
        queue = HostReflection.findMethod(Class.forName(current ? "zp0.j1" : "gp0.j1", false, loader), "e");
        account = HostReflection.findMethod(Class.forName(current ? "w41.z1" : "b41.y1", false, loader), "u");
        send = HostReflection.findMethod(queues, "h", base, int.class);
        cancel = HostReflection.findMethod(queues, "d", base);
        if (!base.isAssignableFrom(scene) || queue.getReturnType() != queues || send.getReturnType() != boolean.class ||
                account.getReturnType() != String.class || !Modifier.isStatic(queue.getModifiers()) ||
                !Modifier.isStatic(account.getModifiers())) throw new NoSuchMethodException("SNS detail dispatch contract");
        network = field(scene, "d", "com.tencent.mm.modelbase.o");
        response = field(network.getType(), "b", "com.tencent.mm.modelbase.n");
        payload = HostReflection.findField(response.getType(), "a");
        Class<?> result = Class.forName(current ? "gd5.zh6" : "pc5.gh6", false, loader);
        object = field(result, "d", "com.tencent.mm.protocal.protobuf.SnsObject");
        forbidAccess = HostReflection.findMethod(scene, "I", int.class, int.class);
        if (forbidAccess.getReturnType() != boolean.class || Modifier.isStatic(forbidAccess.getModifiers()))
            throw new NoSuchMethodException("SNS native access discriminator");
        objectId = HostReflection.findField(object.getType(), "Id");
        deleteFlag = HostReflection.findField(object.getType(), "DeleteFlag");
        if (objectId.getType() != long.class || deleteFlag.getType() != int.class)
            throw new NoSuchFieldException("SNS detail response identity");
        initialAccount = (String) HostReflection.invoke(account, null);
        if (initialAccount == null || initialAccount.isBlank()) throw new com.nice.mm.core.host.HostNotReadyException();
        recent = context.cache();
        viewed = context.cache();
        context.own(this);
        installTimeline(loader);
        installListReloads(loader);
        Method completion = HostReflection.findMethod(scene, "onGYNetEnd", int.class, int.class, int.class,
                String.class, Class.forName("com.tencent.mm.network.y0", false, loader), byte[].class);
        if (completion.getReturnType() != void.class || Modifier.isStatic(completion.getModifiers()))
            throw new NoSuchMethodException("SNS detail callback");
        // Read only our own scene's scalar status before native consumers can mutate its response.
        context.modify(completion, call -> {
            Pending owned;
            synchronized (waiting) { owned = pending.get(call.receiver()); }
            int status = 0;
            int errorType = ((Number) call.argument(1)).intValue();
            int errorCode = ((Number) call.argument(2)).intValue();
            if (owned != null && sameAccount()) {
                Object envelope = response.get(network.get(call.receiver()));
                Object data = envelope == null ? null : payload.get(envelope);
                if (result.isInstance(data)) {
                    Object row = object.get(data);
                    long id = row == null ? 0 : objectId.getLong(row);
                    boolean success = errorType == 0 && errorCode == 0;
                    // Defer access status to native q2.I; an error without a reason is not proof of inaccessibility.
                    // Transport/local errors never change cached availability or deletion state.
                    if ((success || errorType == 4) && (id == 0 || id == owned.id())) {
                        if (success && id == owned.id() && deleteFlag.getInt(row) == 1) status = 2;
                        else if (Boolean.TRUE.equals(HostReflection.invoke(
                                forbidAccess, call.receiver(), errorType, errorCode))) status = 1;
                        else if (success && id == owned.id()) status = 3;
                    }
                }
            }
            Object nativeResult;
            try { nativeResult = call.proceed(); }
            finally { if (owned != null) finish(call.receiver(), owned); }
            if (owned != null && context.isActive() && !closed && sameAccount() && !local(owned.id())) {
                if (status == 2) deleted.accept(owned.id());
                else if (status == 1) unavailable.accept(owned.id());
                else if (status == 3) visible.accept(owned.id());
            }
            return nativeResult;
        });
    }
    private void installTimeline(ClassLoader loader) throws Exception {
        Class<?> info = Class.forName("com.tencent.mm.plugin.sns.storage.SnsInfo", false, loader);
        Field rowId = HostReflection.findField(info, "field_snsId");
        Field rowType = HostReflection.findField(info, "field_type");
        Field rowContent = HostReflection.findField(info, "field_content");
        Method ad = HostReflection.findMethod(info, "isAd");
        if (ad.getReturnType() != boolean.class || Modifier.isStatic(ad.getModifiers()))
            throw new NoSuchMethodException("SNS advertisement discriminator");
        Method timeline = HostReflection.findMethod(info, "getTimeLine");
        if (!timeline.getReturnType().getName().equals("com.tencent.mm.protocal.protobuf.TimeLineObject"))
            throw new NoSuchMethodException("SNS timeline reader");
        context.after(timeline, call -> {
            try {
                long id = rowId.getLong(call.receiver());
                byte[] bytes = (byte[]) rowContent.get(call.receiver());
                if (id == 0 || rowType.getInt(call.receiver()) <= 0 || bytes == null || bytes.length == 0 ||
                        Boolean.TRUE.equals(HostReflection.invoke(ad, call.receiver()))) return;
                viewed(id);
            } catch (Exception failure) { context.report(failure); }
        });
        installImproveBindings(loader);
        Class<?> scene = Class.forName("com.tencent.mm.plugin.sns.model.l3", false, loader);
        Field firstPage = HostReflection.findField(scene, "e");
        Method list = HostReflection.findMethod(scene, "I");
        if (firstPage.getType() != boolean.class || !list.getReturnType().getName().equals(current ? "gd5.gj6" : "pc5.ni6"))
            throw new NoSuchFieldException("SNS first-page response");
        Field objects = HostReflection.findField(list.getReturnType(), "f");
        Method end = HostReflection.findMethod(scene, "onGYNetEnd", int.class, int.class, int.class,
                String.class, Class.forName("com.tencent.mm.network.y0", false, loader), byte[].class);
        context.after(end, call -> {
            try {
                if (((Number) call.argument(1)).intValue() != 0 || ((Number) call.argument(2)).intValue() != 0 ||
                        !firstPage.getBoolean(call.receiver()) || !sameAccount()) return;
                Object data = HostReflection.invoke(list, call.receiver());
                Object raw = data == null ? null : objects.get(data);
                if (!(raw instanceof List<?> rows) || rows.size() > 1024) return;
                Set<Long> present = new HashSet<>();
                for (Object row : rows) if (objectId.getDeclaringClass().isInstance(row)) present.add(objectId.getLong(row));
                // Republish any configured hint already in storage before a detail request or its
                // cooldown can leave the active Improve row stale. The worker only publishes when
                // the reread body has the exact configured status prefix.
                for (long id : recentViewedFirst()) if (id != 0 && !present.contains(id) && !local(id)) {
                    try { retained.accept(id); }
                    catch (RuntimeException failure) { context.report(failure); }
                    missing(id);
                }
            } catch (Exception failure) { context.report(failure); }
        });
    }
    private void installImproveBindings(ClassLoader loader) throws Exception {
        Class<?> improved = Class.forName(current ? "cl4.p" : "jk4.p", false, loader);
        Class<?> item = Class.forName(current ? "el4.b" : "lk4.b", false, loader);
        Class<?> measure = Class.forName(current ? "yk4.o2" : "fk4.m2", false, loader);
        Field model = field(item, "d", current ? "cl4.p" : "jk4.p");
        Field bound = field(measure, "p0", current ? "el4.b" : "lk4.b");
        Field content = field(improved, "field_content", "[B");
        Method id = HostReflection.findMethod(improved, current ? "x0" : "s0");
        Method type = HostReflection.findMethod(improved, "getType");
        Method ad = HostReflection.findMethod(improved, "isAd");
        Method changed = HostReflection.findMethod(measure, "p", item);
        if (id.getReturnType() != long.class || type.getReturnType() != int.class ||
                ad.getReturnType() != boolean.class || changed.getReturnType() != boolean.class ||
                Modifier.isStatic(id.getModifiers()) || Modifier.isStatic(type.getModifiers()) ||
                Modifier.isStatic(ad.getModifiers()) || Modifier.isStatic(changed.getModifiers()))
            throw new NoSuchMethodException("SNS Improve item change contract");
        // Native h() asks p() before replacing p0. p() only compares identity/createTime;
        // even a null-payload content notification can therefore leave s()->t() uncalled.
        // Register the row at this bind boundary instead of the independent i1() lazy.
        context.modify(changed, call -> {
            Object result = call.proceed();
            if (closed || !context.isActive()) return result;
            try {
                Object next = model.get(call.argument(0));
                if (next == null) return result;
                int nextType = ((Number) HostReflection.invoke(type, next)).intValue();
                if (nextType <= 0 || Boolean.TRUE.equals(HostReflection.invoke(ad, next))) return result;
                long nextId = ((Number) HostReflection.invoke(id, next)).longValue();
                viewed(nextId);
                if (!Boolean.FALSE.equals(result) || nextId == 0 || !supported.test(nextType)) return result;
                Object previousItem = bound.get(call.receiver());
                Object previous = previousItem == null ? null : model.get(previousItem);
                if (previous == null || ((Number) HostReflection.invoke(id, previous)).longValue() != nextId ||
                        Boolean.TRUE.equals(HostReflection.invoke(ad, previous))) return result;
                byte[] before = (byte[]) content.get(previous), after = (byte[]) content.get(next);
                if (before != null && after != null && before.length <= SnsWire.MAX_BYTES &&
                        after.length <= SnsWire.MAX_BYTES && !Arrays.equals(before, after) && context.isActive())
                    return true; // Let native h()->s()->t() rebuild the caption and its layout once.
            } catch (Exception failure) { context.report(failure); }
            return result;
        });
    }

    private void installListReloads(ClassLoader loader) throws Exception {
        Class<?> adapter = Class.forName("com.tencent.mm.plugin.sns.ui.improve.component.h2", false, loader);
        Class<?> change = Class.forName(current ? "yt3.r1" : "zs3.s1", false, loader);
        Class<?> submitType = Class.forName(current ? "yt3.k0" : "zs3.l0", false, loader);
        Class<?> snsSource = Class.forName(current ? "el4.e" : "lk4.e", false, loader);
        Field liveList = field(adapter, "I", "com.tencent.mm.plugin.mvvmlist.MvvmList");
        Class<?> list = liveList.getType();
        Field source = field(list, "d", current ? "zt3.f" : "at3.f");
        Field currentLoad = field(list, "z", "java.util.concurrent.atomic.AtomicInteger");
        Field snapshotLoad = field(list, current ? "r" : "q", "int");
        Field changeLoad = field(change, "f", "int");
        Field submitTypes = field(change, "d", "java.util.List");
        Field refreshAll = HostReflection.findField(submitType, "h");
        Field firstCreate = HostReflection.findField(submitType, "m");
        Method committed = HostReflection.findMethod(adapter, current ? "n" : "q", change);
        if (committed.getReturnType() != void.class || Modifier.isStatic(committed.getModifiers()) ||
                !source.getType().isAssignableFrom(snsSource) || refreshAll.getType() != submitType ||
                firstCreate.getType() != submitType || !Modifier.isStatic(refreshAll.getModifiers()) ||
                !Modifier.isStatic(firstCreate.getModifiers()))
            throw new NoSuchMethodException("SNS committed list reload contract");
        Object refresh = refreshAll.get(null), initial = firstCreate.get(null);
        // C can return without committing a stale load/version. The SNS adapter callback
        // runs only after C has installed the snapshot and advanced its UI version.
        context.after(committed, call -> {
            try {
                if (closed || !context.isActive()) return;
                Object value = call.argument(0);
                Object kinds = submitTypes.get(value);
                if (!(kinds instanceof List<?> types) || (!types.contains(refresh) && !types.contains(initial))) return;
                Object owner = liveList.get(call.receiver());
                if (owner == null || !snsSource.isInstance(source.get(owner))) return;
                int load = changeLoad.getInt(value);
                if (load != ((java.util.concurrent.atomic.AtomicInteger) currentLoad.get(owner)).get() ||
                        load != snapshotLoad.getInt(owner) || !sameAccount()) return;
                // An UPDATE sent between T7's DB read and snapshot installation may have
                // been discarded. Reread existing hints after the real reload; ordinary
                // Update submissions never enter this path, so publication cannot loop.
                for (long id : recentViewedFirst()) if (id != 0 && !local(id)) retained.accept(id);
            } catch (Exception failure) { context.report(failure); }
        });
    }

    private long[] recentViewedFirst() {
        synchronized (waiting) {
            long[] ids = new long[viewedOrder.length];
            // viewedNext always points at the oldest/next-to-evict slot; walk backward so
            // capacity and recent-request limits favor the newest retained view registrations.
            for (int index = 0; index < ids.length; index++)
                ids[index] = viewedOrder[(viewedNext - 1 - index + viewedOrder.length * 2) % viewedOrder.length];
            return ids;
        }
    }

    private boolean local(long id) { return LocalPostIds.contains(initialAccount, id); }

    private void viewed(long id) throws Exception {
        if (id == 0 || local(id)) return;
        synchronized (waiting) {
            if (closed || !context.isActive() || viewed.get(id) != null) return;
            if (viewedOrder[viewedNext] != 0) viewed.remove(viewedOrder[viewedNext]);
            viewed.put(id, SystemClock.elapsedRealtime(), 256);
            viewedOrder[viewedNext] = id;
            viewedNext = (viewedNext + 1) % viewedOrder.length;
        }
    }

    private static Field field(Class<?> type, String name, String expected) throws Exception {
        Field found = HostReflection.findField(type, name);
        if (!found.getType().getName().equals(expected) || Modifier.isStatic(found.getModifiers()))
            throw new NoSuchFieldException("SNS detail field descriptor");
        return found;
    }
    private boolean sameAccount() throws Exception {
        if (!initialAccount.equals(HostReflection.invoke(account, null))) {
            context.requestReinstallation(); return false;
        }
        return true;
    }
    public void missing(long id) {
        if (id == 0 || !context.isActive() || local(id)) return;
        synchronized (waiting) {
            if (closed || waiting.contains(id) || pending.values().stream().anyMatch(p -> p.id() == id)) return;
            Long at = recent.get(id);
            long now = SystemClock.elapsedRealtime();
            if (at != null && now - at < 60_000L) return;
            if (waiting.size() >= MAX_WAITING) return;
            try {
                recent.removeIf((key, time) -> now - time >= 60_000L);
                if (at != null) recent.remove(id);
                if (recent.size() >= MAX_RECENT) return;
                recent.put(id, now, 256);
            } catch (Exception rejected) { context.report(rejected); return; }
            waiting.addLast(id);
        }
        pump();
    }
    private void pump() {
        synchronized (waiting) {
            if (closed || pumping || waiting.isEmpty() || pending.size() >= MAX_PENDING || !context.isActive()) return;
            pumping = true;
        }
        if (!deadlines.post(dispatchCall)) {
            synchronized (waiting) { pumping = false; waiting.clear(); }
            context.report(new IllegalStateException("SNS detail dispatch refused"));
        }
    }
    private void dispatch() {
        try {
            while (context.isActive()) {
                Long id;
                synchronized (waiting) {
                    if (closed || pending.size() >= MAX_PENDING) return;
                    id = waiting.pollFirst();
                }
                if (id == null || !sameAccount()) return;
                if (local(id)) continue; // Owner may have restored its IDs while this was queued.
                Object scene = constructor.newInstance(id, false, false);
                Runnable timeout = () -> timeout(scene);
                Pending request = new Pending(id, timeout);
                synchronized (waiting) {
                    if (closed || !context.isActive()) return;
                    pending.put(scene, request);
                }
                if (!deadlines.postDelayed(timeout, 15_000L)) {
                    finish(scene, request);
                    throw new IllegalStateException("SNS deadline refused");
                }
                if (!context.isActive() || closed || !sameAccount() || local(id) ||
                        !Boolean.TRUE.equals(HostReflection.invoke(send, HostReflection.invoke(queue, null), scene, 0))) {
                    finish(scene, request);
                }
            }
        } catch (Exception failure) { context.report(failure); }
        finally { synchronized (waiting) { pumping = false; } pump(); }
    }
    private void timeout(Object scene) {
        if (!context.isActive() || closed) return;
        Pending request;
        synchronized (waiting) { request = pending.get(scene); }
        if (request == null) return;
        try { HostReflection.invoke(cancel, HostReflection.invoke(queue, null), scene); finish(scene, request); }
        catch (Exception failure) { context.report(failure); }
    }
    private void finish(Object scene, Pending request) {
        synchronized (waiting) { if (!pending.remove(scene, request)) return; }
        deadlines.removeCallbacks(request.timeout());
        pump();
    }
    @Override public void close() throws Exception {
        closed = true;
        deadlines.removeCallbacks(dispatchCall);
        synchronized (waiting) {
            waiting.clear();
            if (pending.isEmpty()) { cleaned = true; return; }
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            synchronized (waiting) { if (cleanupQueued || cleaned) return; cleanupQueued = true; }
            if (!CLEANUP.post(this::closeOnMain)) {
                synchronized (waiting) { cleanupQueued = false; }
                throw new IllegalStateException("SNS detail cleanup dispatch refused");
            }
            return;
        }
        closeOnMain();
    }
    private void closeOnMain() {
        List<Map.Entry<Object, Pending>> copy;
        deadlines.removeCallbacks(dispatchCall);
        synchronized (waiting) {
            closed = true; waiting.clear(); copy = new ArrayList<>(pending.size());
            pending.forEach((scene, request) -> copy.add(Map.entry(scene, request)));
        }
        Exception failed = null;
        for (var entry : copy) {
            deadlines.removeCallbacks(entry.getValue().timeout());
            try {
                HostReflection.invoke(cancel, HostReflection.invoke(queue, null), entry.getKey());
                synchronized (waiting) { pending.remove(entry.getKey()); }
            } catch (Exception failure) { if (failed == null) failed = failure; else failed.addSuppressed(failure); }
        }
        synchronized (waiting) { cleanupQueued = false; cleaned = pending.isEmpty(); }
        if (failed != null) context.report(failed);
    }
    @Override public boolean cleanupComplete() { synchronized (waiting) { return cleaned && pending.isEmpty(); } }
}
