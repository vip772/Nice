package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.ref.Reference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Owns one 3220 assistant request; shared SDK singletons remain owned by WeChat. */
final class QuoteXiaoweiSession implements DeferredCleanup {
    interface Listener {
        void query(long queryId, long answerId, String traceId);
        void error();
        void cleanupReady();
    }

    private static final String CHATBOT = "com.tencent.wechat.aff.chatbot.";
    private static final String ID = "quote_xiaowei";
    private static final ResourceBudget MAIN = new ResourceBudget(Map.of(ID, 2L));
    private static final long[] IDENTITY_DELAYS = {50, 100, 200, 400, 800, 1600, 3200, 6400};
    private final FeatureContext context;
    private final BooleanSupplier current;
    private final Listener listener;
    private final ClassLoader loader;
    private final KeyedCallbacks main;
    private final ArrayList<AutoCloseable> hooks = new ArrayList<>();
    private final Class<?> observerClass, reportStubClass, completionClass;
    private final Constructor<?> observerConstructor, destructorConstructor, destroyCompletion;
    private final Field voiceSingleton, launchSingleton, reddotSingleton, launchRegistration, launchCreator;
    private final Field voiceNative, nativeHandler, observerIdentity, observerServer;
    private final Field destructorHandler, destructorIdentity, destructorServer, reportStub;
    private final Method attach, holder, detach, start, cancel, roundSid, keySid, alive, destroy, presented, fence;
    private final Object reportMarker, fenceCompletion;
    private AutoCloseable captureHook;
    private Thread constructing, fenceCaller;
    private Object voice, launch, reddot, observer;
    private Reference<?> destructor;
    private final ArrayList<Report> earlyReports = new ArrayList<>();
    private String business = "", reuse = "", instance = "", session = "", trace = "";
    private long round, query, answer, revision = -1, acknowledged = -1;
    private int inFlight, entries, identityRetries;
    private boolean installing = true, started, startInvoked, startReturned, startRejected, verified, shown, reported;
    private volatile boolean closed, failed;
    private boolean captureDone, constructionUnknown, detachRequested, detachReturned;
    private boolean fenceRequested, fenceDone, destructorQueued, observerReleased;
    private boolean picture;
    private boolean launchSeen, cancelRequested, destroyRequested, destroyed, sdkStartFailed, notAlive;
    private volatile boolean hooksClosed;

    QuoteXiaoweiSession(FeatureContext context, Application application, BooleanSupplier current,
                       Listener listener) throws Exception {
        this.context = context;
        this.current = current;
        this.listener = listener;
        if (context.hostProfile() != HostProfile.V8080_3220)
            throw new UnsupportedOperationException("Quote session profile unsupported");
        loader = application.getClassLoader();
        Class<?> voiceClass = type("j3"), launchClass = type("l2"), reddotClass = type("t0");
        observerClass = type("c3");
        Class<?> marker = type("d3"), destructorClass = type("b3");
        completionClass = type("r0");
        if (!marker.isInterface() || marker.getDeclaredMethods().length != 0 || !completionClass.isInterface())
            throw new NoSuchMethodException("Quote callback descriptor");
        exact(completionClass, "complete", false, void.class, boolean.class);
        voiceSingleton = singleton(voiceClass);
        launchSingleton = singleton(launchClass);
        reddotSingleton = singleton(reddotClass);
        Class<?> creator = Class.forName("com.tencent.wechat.zidl2.ZidlStubCreator", false, loader);
        Class<?> canonical = Class.forName("h00.v", false, loader);
        launchRegistration = HostReflection.findField(type("n8"), "a");
        launchCreator = HostReflection.findField(canonical, "a");
        if (!Modifier.isStatic(launchRegistration.getModifiers()) || launchRegistration.getType() != creator
                || !Modifier.isStatic(launchCreator.getModifiers()) || launchCreator.getType() != canonical)
            throw new NoSuchFieldException("Quote canonical launch registration descriptor");
        requireLaunchRegistration();
        Class<?> base = Class.forName("com.tencent.wechat.zidl2.ZidlBaseCaller", false, loader);
        nativeHandler = field(base, "nativeHandler", long.class);
        observerIdentity = field(base, "zidlIdentity", String.class);
        observerServer = field(base, "zidlSvrIdentity", String.class);
        voiceNative = field(voiceClass, "a", type("ZIDL_NvbKk8gPK"));
        observerConstructor = constructor(observerClass, marker);
        destructorConstructor = constructor(destructorClass, Object.class, long.class);
        destructorHandler = field(destructorClass, "c", long.class);
        destructorIdentity = field(destructorClass, "a", String.class);
        destructorServer = field(destructorClass, "b", String.class);
        reportStubClass = type("ZIDL_E4jAvA0rDGB");
        reportStub = field(reportStubClass, "a", marker);
        Class<?> holderClass = Class.forName("com.tencent.wechat.zidl2.ZidlObjHolder2", false, loader);
        holder = exact(Class.forName("com.tencent.wechat.zidl2.ZidlUtil", false, loader),
                "javaObjToJni2", true, holderClass, base);
        attach = exact(voiceClass, "b", false, void.class, observerClass);
        detach = exact(voiceNative.getType(), "ZIDL_D", false, void.class, long.class, holderClass);
        start = exact(voiceClass, "h", false, byte[].class, byte[].class);
        cancel = exact(voiceClass, "d", false, void.class, long.class, int.class);
        roundSid = exact(voiceClass, "g", false, String.class, long.class);
        keySid = exact(launchClass, "j", false, String.class, String.class);
        alive = exact(voiceNative.getType(), "ZIDL_K", false, boolean.class, long.class, byte[].class);
        destroy = exact(launchClass, "c", false, void.class, String.class, String.class, type("i2"));
        destroyCompletion = constructor(Class.forName("h00.g", false, loader), String.class, String.class);
        presented = exact(launchClass, "h", false, void.class, String.class, long.class);
        fence = exact(reddotClass, "e", false, void.class, completionClass);
        reportMarker = newReportMarker(marker);
        fenceCompletion = Proxy.newProxyInstance(loader, new Class<?>[]{completionClass}, (proxy, method, args) -> {
            if (method.getName().equals("complete") && method.getReturnType() == void.class
                    && method.getParameterCount() == 1 && method.getParameterTypes()[0] == boolean.class) {
                fenceComplete();
                return null;
            }
            return objectMethod(proxy, method, args);
        });
        main = new KeyedCallbacks(new MainDispatcher(), MAIN, ID, 1, () -> !hooksClosed, this::error);
        try {
            context.own(this);
            Class<?> callbacks = type("ZIDL__nzUsqdwB");
            hooks.add(context.quoteXiaoweiCleanupModification(
                    exact(callbacks, "ZIDL_A", false, void.class, byte[].class, long.class, int.class, byte[].class),
                    this::launchAction, this::nativeComplete));
            hooks.add(context.quoteXiaoweiCleanupModification(
                    exact(callbacks, "ZIDL_B", false, void.class, byte[].class, long.class),
                    call -> launchTail(call, false), this::nativeComplete));
            hooks.add(context.quoteXiaoweiCleanupModification(
                    exact(callbacks, "ZIDL_C", false, void.class, byte[].class),
                    call -> launchTail(call, true), this::nativeComplete));
            hooks.add(context.quoteXiaoweiCleanupModification(
                    exact(reportStubClass, "ZIDL_A", false, void.class, int.class, byte[].class,
                            long.class, long.class, int.class, long.class, byte[].class),
                    this::report, this::nativeComplete));
            Class<?> destructorBase = Class.forName("com.tencent.wechat.zidl2.DestructorThread$Destructor", false, loader);
            Class<?> destructorList = Class.forName("com.tencent.wechat.zidl2.DestructorThread$DestructorList", false, loader);
            hooks.add(context.quoteXiaoweiCleanupModification(
                    exact(destructorList, "drop", true, void.class, destructorBase),
                    this::dropped, this::nativeComplete));
            captureHook = context.quoteXiaoweiCleanupModification(
                    exact(observerClass, "readyForLifeCycle", false, void.class),
                    this::captureDestructor, () -> captureDone && callbacksIdle());
        } catch (Exception | LinkageError failure) {
            synchronized (this) { closed = true; captureDone = true; }
            main.close();
            signal();
            throw failure;
        } finally {
            synchronized (this) { installing = false; }
            if (closed) signal();
        }
    }

    /** The exit receipt runs after KeyedCallbacks has released its running reservation. */
    private final class MainDispatcher implements KeyedCallbacks.Dispatcher {
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final IdentityHashMap<Runnable, Runnable> queued = new IdentityHashMap<>();
        public boolean enqueue(Runnable action, long delay) {
            Runnable wrapper = () -> {
                try { action.run(); }
                finally {
                    synchronized (queued) { queued.remove(action); }
                    signal();
                }
            };
            synchronized (queued) { queued.put(action, wrapper); }
            try {
                boolean accepted = handler.postDelayed(wrapper, delay);
                if (!accepted) synchronized (queued) { queued.remove(action); }
                return accepted;
            } catch (RuntimeException failure) {
                synchronized (queued) { queued.remove(action); }
                throw failure;
            }
        }
        public void remove(Runnable action) {
            Runnable wrapper;
            synchronized (queued) { wrapper = queued.remove(action); }
            if (wrapper != null) handler.removeCallbacks(wrapper);
        }
    }

    /** Called by the bridge's admitted worker; this method never creates another worker. */
    void start(String operation, QuoteSourceMedia.Input image, String prompt) throws Exception {
        if (!active()) throw new IllegalStateException("Quote round retired");
        synchronized (this) {
            if (started || closed) throw new IllegalStateException("Quote round already started or retired");
            started = true;
            picture = !image.text();
            business = "nice_quote_" + UUID.randomUUID();
            reuse = picture ? image.md5() : UUID.randomUUID().toString();
            entries++;
        }
        try {
            if (!image.text()) {
                preparePicture(image, prompt);
                return;
            }
            byte[] request = request(business, reuse, image, prompt);
            requireLaunchRegistration();
            voice = voiceSingleton.get(null);
            launch = launchSingleton.get(null);
            reddot = reddotSingleton.get(null);
            synchronized (this) { constructing = Thread.currentThread(); constructionUnknown = true; }
            Object created;
            try { created = observerConstructor.newInstance(reportMarker); }
            finally {
                synchronized (this) {
                    constructing = null;
                    captureDone = true;
                    if (destructor != null) constructionUnknown = false;
                }
            }
            synchronized (this) {
                if (observer != created || destructor == null)
                    throw new IllegalStateException("Quote observer lifecycle unavailable");
                constructionUnknown = false;
            }
            closeCapture();
            if (!active()) return;
            HostReflection.invoke(attach, voice, created);
            if (!active()) return;
            synchronized (this) { startInvoked = true; }
            byte[] result = (byte[]) HostReflection.invoke(start, voice, request);
            StartResult parsed = readStart(result);
            synchronized (this) {
                startReturned = true;
                round = parsed.round();
                // 188324c..18832c8 returns this pair before any round/map insertion or worker entry.
                startRejected = parsed.round() == 0 && parsed.error() == 1;
            }
            if (parsed.error() != 0 || parsed.round() <= 0)
                throw new IOException("Quote round rejected by SDK");
            // StartVoiceInput returns its round before EnsureHeadlessSession runs on the SDK thread.
            schedulePresentation();
        } catch (Exception | LinkageError failure) {
            // Image failures propagate synchronously to the worker, preserving the safe UI hint.
            if (!picture) error(failure);
            throw failure;
        } finally {
            synchronized (this) { entries--; captureDone = true; }
            closeCapture();
            signal();
        }
    }

    // 3220 builds the launch context in h00.p.w before h00.n calls l2.k on a worker.
    // Reuse that context without storing account/device fields or scheduling the Flutter route.
    private byte[] pictureConfig(QuoteSourceMedia.Input input, String prompt) throws Exception {
        Class<?> api = Class.forName("uy.l8", false, loader), service = Class.forName("uy.e3", false, loader);
        Method lookup = exact(Class.forName("fi5.n0", false, loader), "c", true,
                Class.forName("fi5.m", false, loader), Class.class);
        Object host = HostReflection.invoke(lookup, null, api);
        if (!service.isInstance(host) || Boolean.TRUE.equals(HostReflection.invoke(
                exact(service, "Kj", false, boolean.class), host)))
            throw new QuoteSourceMedia.ImageFailure("微信图片助手正忙，请稍后重新引用");
        Class<?> manager = Class.forName("h00.p", false, loader), factory = Class.forName("h00.e", false, loader);
        Field provider = HostReflection.findField(manager, "D");
        if (provider.getType() != factory || !Modifier.isStatic(provider.getModifiers()))
            throw new NoSuchFieldException("Quote launch manager descriptor");
        Object instance = HostReflection.invoke(exact(factory, "a", false, manager), provider.get(null));
        Object extra = HostReflection.invoke(exact(manager, "c", false, type("d2")), instance);
        Class<?> configType = type("b2");
        Object config = HostReflection.invoke(exact(configType, "d", false, configType, byte[].class),
                constructor(configType).newInstance(), pictureRequest(business, input, prompt));
        boolean[] present = (boolean[]) field(configType, "v", boolean[].class).get(config);
        if (extra == null || present == null || present.length <= 13) throw new IOException("Quote launch context unavailable");
        field(configType, "s", type("d2")).set(config, extra);
        present[13] = true;
        return (byte[]) HostReflection.invoke(exact(configType, "toByteArray", false, byte[].class), config);
    }

    private void preparePicture(QuoteSourceMedia.Input input, String prompt) throws Exception {
        requireLaunchRegistration();
        byte[] config = pictureConfig(input, prompt);
        Class<?> api = type("l2"), nativeType = type("ZIDL_YYLZF5l5tK");
        Method prepare = exact(api, "k", false, byte[].class, byte[].class);
        Method claim = exact(nativeType, "ZIDL_IB", false, byte[].class, long.class, byte[].class);
        Method submit = exact(nativeType, "ZIDL_KB", false, byte[].class, long.class, byte[].class, long.class, byte[].class);
        Method ready = exact(nativeType, "ZIDL_LB", false, void.class, long.class, byte[].class, byte[].class);
        launch = launchSingleton.get(null);
        voice = voiceSingleton.get(null);
        Object client = field(api, "a", nativeType).get(launch);
        long handle = nativeHandler.getLong(launch);
        if (client == null || handle == 0 || config == null || config.length == 0)
            throw new IOException("Quote picture service unavailable");
        if (!active()) return;
        // The launch callback can run synchronously. Its owner key must already be installed.
        synchronized (this) { startInvoked = true; }
        PictureReceipt launchResult = receipt((byte[]) HostReflection.invoke(prepare, launch, config), false);
        String key = launchResult.key();
        long turn = launchResult.revision();
        synchronized (this) {
            if (!owns(key, true) || turn <= 0 || launchResult.error() != 0 || revision >= 0 && revision != turn)
                throw new IOException("Quote picture launch rejected");
            revision = turn;
        }
        if (!active()) return;
        // Only use a session WeChat attached to this fresh scene-22 key. The host may decline
        // background connection. Never reuse another chat, change experiment flags or launch UI.
        String sid = scalar(HostReflection.invoke(keySid, launch, key), 512);
        if (sid.isBlank()) throw new QuoteSourceMedia.ImageFailure("微信未为本次图片建立后台会话，无法继续处理");
        synchronized (this) { session = sid; }
        if (!active()) return;
        byte[] identity = key.getBytes(StandardCharsets.UTF_8);
        PictureReceipt pending = receipt((byte[]) HostReflection.invoke(claim, client, handle, identity), true);
        if (!pending.pending() || pending.revision() != turn || !sid.equals(pending.key())
                || !sid.equals(HostReflection.invoke(keySid, launch, key)))
            throw new IOException("Quote picture claim mismatch");
        if (!active()) return;
        // The exact-turn reader is armed before start. Let the SDK flush buffered storage IDs.
        HostReflection.invoke(ready, client, handle, identity, sid.getBytes(StandardCharsets.UTF_8));
        synchronized (this) {
            if (destroyed || revision != turn) throw new IOException("Quote picture turn changed");
        }
        if (!active()) return;
        // SubmitTurn owns the CDN wait and recognizes an already carried revision. No retry.
        PictureReceipt submitted = receipt((byte[]) HostReflection.invoke(submit, client, handle, identity, turn, new byte[0]), false);
        if (submitted.revision() != turn || submitted.error() != 0)
            throw new QuoteSourceMedia.ImageFailure("微信未接受本次后台图片请求，请检查微信助手状态");
    }

    private record PictureReceipt(String key, long revision, long error, boolean pending) { }
    // LaunchResult (also returned by SubmitTurn) and LaunchClaimResult have different field 1/5 types.
    private static PictureReceipt receipt(byte[] data, boolean claim) throws IOException {
        if (data == null || data.length == 0 || data.length > 256 * 1024) throw new IOException("Quote picture receipt size");
        Reader reader = new Reader(data);
        String key = "";
        long revision = -1, error = 0;
        boolean pending = false;
        while (reader.position < data.length) {
            int tag = (int) reader.varint();
            if (tag == 16) revision = reader.varint();
            else if (claim && tag == 8) pending = reader.varint() == 1;
            else if (!claim && tag == 32) error = reader.varint();
            else if (tag == (claim ? 42 : 10)) {
                long size = reader.varint();
                if (size < 0 || size > 512 || size > data.length - reader.position) throw new IOException("Quote receipt identity");
                key = new String(data, reader.position, (int) size, StandardCharsets.UTF_8);
                reader.position += (int) size;
            } else reader.skip(tag);
        }
        return new PictureReceipt(key, revision, error, pending);
    }

    void presentationChanged(boolean visible) {
        synchronized (this) { shown = visible; }
        // Hidden windows still need the identity receipt; only actual presentation is gated by shown.
        schedulePresentation();
    }

    synchronized String sid() { return session; }
    synchronized long queryId() { return query; }

    private boolean active() {
        return !closed && !failed && context.isActive() && current.getAsBoolean();
    }

    private Object captureDestructor(FeatureInvocation call) throws Throwable {
        boolean mine;
        synchronized (this) {
            mine = constructing == Thread.currentThread() && observer == null && call.receiver().getClass() == observerClass;
            if (mine) { inFlight++; observer = call.receiver(); }
        }
        if (!mine) return call.proceed();
        try {
            // This is the original readyForLifeCycle body, retaining its sole host-owned phantom.
            Object captured = destructorConstructor.newInstance(observer, nativeHandler.getLong(observer));
            synchronized (this) { destructor = (Reference<?>) captured; }
            destructorHandler.setLong(captured, nativeHandler.getLong(observer));
            destructorIdentity.set(captured, observerIdentity.get(observer));
            destructorServer.set(captured, observerServer.get(observer));
            return null;
        } finally { exit(); }
    }

    private Object launchAction(FeatureInvocation call) throws Throwable {
        String key = bytes(call.argument(0), 160);
        boolean mine;
        synchronized (this) {
            mine = owns(key, true);
            if (mine) inFlight++;
        }
        if (!mine) return call.proceed();
        try {
            long nextRevision = (long) call.argument(1);
            int action = (int) call.argument(2);
            if (action < 0 || action > 3) throw new IOException("Quote launch action unsupported");
            synchronized (this) {
                // Action 3 also belongs to Nice: the host otherwise creates a Flutter placeholder.
                launchSeen = true;
                if (action != 3 && nextRevision >= 0 && nextRevision > revision) revision = nextRevision;
            }
            schedulePresentation();
        } catch (Exception | LinkageError failure) { error(failure); }
        finally { exit(); }
        return null;
    }

    private Object launchTail(FeatureInvocation call, boolean destruction) throws Throwable {
        String key = bytes(call.argument(0), 160);
        boolean mine;
        synchronized (this) {
            mine = owns(key, destruction && startInvoked);
            if (mine) {
                inFlight++;
                if (destruction) {
                    destroyed = true;
                    // Without an owned DestroySession call this is the SDK's failed-start rollback receipt.
                    if (!picture && !verified && !destroyRequested) sdkStartFailed = true;
                }
            }
        }
        if (!mine) return call.proceed();
        try {
            if (destruction && active()) error(new IOException("Quote SDK session ended"));
        } finally { exit(); }
        return null;
    }

    private Object report(FeatureInvocation call) throws Throwable {
        if (reportStub.get(call.receiver()) != reportMarker) return call.proceed();
        synchronized (this) { inFlight++; }
        try {
            // 3220 HeadlessVoice sends query_id_ready=1, answer_first_token=2, answer_complete=3.
            int kind = (int) call.argument(0);
            if (closed || (kind != 1 && kind != 3)) return null;
            String sid = bytes(call.argument(1), 512), nextTrace = bytes(call.argument(6), 256);
            long nextQuery = (long) call.argument(2), nextAnswer = kind == 3 ? (long) call.argument(3) : 0;
            if (kind == 3 && nextAnswer <= 0) return null;
            if (sid.isEmpty() || nextQuery <= 0) return null;
            synchronized (this) {
                // Each private observer receives global reports. Never bind this operation to the first report.
                if (!startInvoked || startRejected) return null;
                if (verified) {
                    if (!session.equals(sid)) return null;
                    acceptReport(new Report(sid, nextQuery, nextAnswer, nextTrace));
                } else {
                    Report next = new Report(sid, nextQuery, nextAnswer, nextTrace);
                    int found = -1;
                    for (int i = 0; i < earlyReports.size(); i++) if (earlyReports.get(i).sid().equals(sid)) { found = i; break; }
                    if (found >= 0) {
                        Report previous = earlyReports.get(found);
                        boolean conflict = previous.conflict() || previous.query() != nextQuery
                                || !previous.trace().isEmpty() && !nextTrace.isEmpty() && !previous.trace().equals(nextTrace);
                        earlyReports.set(found, new Report(sid, previous.query(), nextAnswer > 0 ? nextAnswer : previous.answer(),
                                nextTrace.isEmpty() ? previous.trace() : nextTrace, conflict));
                    }
                    else if (earlyReports.size() < 8) earlyReports.add(next);
                    else throw new IOException("Quote early report capacity exceeded");
                }
            }
            publishQuery();
            if (closed) signal(); else schedulePresentation();
        } catch (Exception | LinkageError failure) { error(failure); }
        finally { exit(); }
        return null;
    }

    private void publishQuery() {
        if (!active()) return;
        long q, a;
        String t;
        synchronized (this) {
            if (closed || failed || !verified || query <= 0 || trace.isEmpty()) return;
            q = query; a = answer; t = trace;
        }
        listener.query(q, a, t);
    }

    private record Report(String sid, long query, long answer, String trace, boolean conflict) {
        Report(String sid, long query, long answer, String trace) { this(sid, query, answer, trace, false); }
    }

    /** Called only while holding this monitor; a report never supplies the session identity. */
    private void acceptReport(Report value) throws IOException {
        if (value.conflict() || query > 0 && query != value.query()
                || !trace.isEmpty() && !value.trace().isEmpty() && !trace.equals(value.trace()))
            throw new IOException("Quote query identity changed");
        query = value.query();
        if (value.answer() > 0) answer = value.answer();
        if (!value.trace().isEmpty()) trace = value.trace();
    }

    /** Empty getters are transient while the SDK startup thread has not bound the round yet. */
    private boolean verifyIdentity() throws Exception {
        String key;
        long token;
        synchronized (this) {
            if (verified) return true;
            if (!startReturned || startRejected || round <= 0 || instance.isEmpty()) return false;
            key = instance; token = round;
        }
        String fromRound = scalar(HostReflection.invoke(roundSid, voice, token), 512);
        String fromKey = scalar(HostReflection.invoke(keySid, launch, key), 512);
        if (fromRound.isEmpty() || fromKey.isEmpty()) return false;
        if (!fromRound.equals(fromKey)) throw new IOException("Quote session identity mismatch");
        synchronized (this) {
            session = fromRound;
            verified = true;
            for (Report value : earlyReports) if (session.equals(value.sid())) acceptReport(value);
            earlyReports.clear();
        }
        return true;
    }

    private void schedulePresentation() {
        if (!closed && !active()) return;
        synchronized (this) {
            if (picture || hooksClosed || sdkStartFailed || !startReturned || round <= 0 || instance.isEmpty()
                    || verified && (closed || !shown || revision < 0 || revision <= acknowledged)) return;
        }
        main.post("present", 0, this::mainTick);
    }

    private void mainTick() {
        if (closed) {
            signal();
            retryIdentity();
            return;
        }
        if (!active()) return;
        String key;
        long next;
        synchronized (this) {
            if (closed || failed || instance.isEmpty()) return;
            key = instance; next = revision; entries++;
        }
        try {
            if (!verifyIdentity()) return;
            publishQuery();
            synchronized (this) {
                if (closed || failed || !shown || next < 0 || next <= acknowledged) return;
                acknowledged = next;
            }
            if (active()) HostReflection.invoke(presented, launch, key, next);
        }
        catch (Exception | LinkageError failure) { error(failure); }
        finally { synchronized (this) { entries--; } retryIdentity(); }
    }

    /** A fixed startup bridge over A3-before-Bind; events can still trigger one fresh check afterwards. */
    private void retryIdentity() {
        long delay;
        synchronized (this) {
            if (picture || hooksClosed || verified || sdkStartFailed || startRejected || instance.isEmpty()) return;
            delay = identityRetries == IDENTITY_DELAYS.length ? -1 : IDENTITY_DELAYS[identityRetries++];
        }
        if (delay < 0) { if (!failed) error(new IOException("Quote SDK startup identity unavailable")); return; }
        main.post("present", delay, this::mainTick);
    }

    private Object dropped(FeatureInvocation call) throws Throwable {
        boolean mine;
        synchronized (this) {
            mine = destructor != null && call.argument(0) == destructor;
            if (mine) inFlight++;
        }
        if (!mine) return call.proceed();
        try {
            Object result = call.proceed();
            // The host reaches drop only after destruct() returned normally, then removes its list entry.
            synchronized (this) { observerReleased = true; observer = null; }
            return result;
        } finally { exit(); }
    }

    private void fenceComplete() {
        synchronized (this) {
            if (!fenceRequested || fenceDone) return;
            inFlight++;
        }
        try {
            // The JNI lambda invokes this inline. A nil-service fallback runs on the caller and is no fence.
            if (Thread.currentThread() == fenceCaller) {
                error(new IOException("Quote observer fence did not enter SDK dispatch"));
                return;
            }
            synchronized (this) { fenceDone = true; }
        } finally { exit(); }
    }

    @Override public void close() {
        synchronized (this) { closed = true; shown = false; if (!started) captureDone = true; }
        if (!ControlScheduler.isControlThread()) { signal(); return; }
        synchronized (this) { if (installing || entries != 0 || constructing != null) return; }
        closeCapture();
        try {
            boolean detachNow;
            synchronized (this) { detachNow = observer != null && !detachRequested; if (detachNow) detachRequested = true; }
            if (detachNow) {
                Object nativeApi = voiceNative.get(voice);
                Object held = HostReflection.invoke(holder, null, observer);
                HostReflection.invoke(detach, nativeApi, nativeHandler.getLong(voice), held);
                synchronized (this) { detachReturned = true; }
            }
            boolean fenceNow;
            synchronized (this) {
                fenceNow = detachReturned && !fenceRequested;
                if (fenceNow) { fenceRequested = true; fenceCaller = Thread.currentThread(); }
            }
            if (fenceNow) HostReflection.invoke(fence, reddot, fenceCompletion);
            boolean enqueue;
            synchronized (this) {
                enqueue = fenceDone && destructor != null && !destructorQueued;
                if (enqueue) destructorQueued = true;
            }
            if (enqueue && !destructor.enqueue()) throw new IOException("Quote observer destructor was already enqueued");
            boolean destroyNow;
            long cancelRound;
            boolean startupGone;
            synchronized (this) { startupGone = sdkStartFailed; }
            if (!picture && !startupGone) verifyIdentity();
            synchronized (this) {
                // An accepted but unbound SDK startup thread can still create its core session after cancel.
                // Retain the tail until a real identity or native failure receipt arrives.
                // PrepareLaunch has no voice round. Destroy only the key captured from our own
                // synchronous response or launch callback, even when no transport was attached.
                destroyNow = !destroyRequested && !destroyed && (verified || picture && !instance.isEmpty());
                cancelRound = verified && !cancelRequested ? round : 0;
                if (cancelRound > 0) cancelRequested = true;
                if (destroyNow) destroyRequested = true;
            }
            if (destroyNow) {
                if (cancelRound > 0) {
                    try { HostReflection.invoke(cancel, voice, cancelRound, 1); } // PageExit, not generation completion.
                    catch (Exception | LinkageError failure) { error(failure); }
                }
                HostReflection.invoke(destroy, launch, business, reuse, destroyCompletion.newInstance(business, reuse));
            }
            String ownedSid;
            synchronized (this) { ownedSid = session; }
            boolean checkAlive;
            synchronized (this) { checkAlive = destroyed && !notAlive && !ownedSid.isEmpty(); }
            if (checkAlive) {
                Object nativeApi = voiceNative.get(voice);
                boolean stillAlive = (boolean) HostReflection.invoke(alive, nativeApi,
                        nativeHandler.getLong(voice), ownedSid.getBytes(StandardCharsets.UTF_8));
                if (!stillAlive) synchronized (this) { notAlive = true; }
            }
            boolean retry, stopMain;
            synchronized (this) {
                retry = !picture && !verified && !sdkStartFailed && startReturned && !startRejected && !instance.isEmpty();
                stopMain = picture || verified || sdkStartFailed || !startInvoked || startRejected;
            }
            if (retry && main.outstandingCount() == 0) retryIdentity();
            if (stopMain) main.close();
            if (nativeComplete()) closeHooks();
        } catch (Exception | LinkageError failure) { error(failure); }
    }

    private synchronized boolean callbacksIdle() { return inFlight == 0; }

    private boolean nativeComplete() {
        boolean complete;
        synchronized (this) {
            complete = closed && !installing && entries == 0 && inFlight == 0 && !constructionUnknown && captureDone
                    && (observer == null && destructor == null || observerReleased)
                    && (picture ? instance.isEmpty() || destroyed && (session.isEmpty() || notAlive)
                            : !startInvoked || startRejected || sdkStartFailed && launchSeen || destroyed && notAlive);
        }
        return complete && main.outstandingCount() == 0;
    }

    @Override public boolean cleanupComplete() {
        synchronized (this) { if (!hooksClosed || captureHook != null) return false; }
        return nativeComplete();
    }

    private void closeCapture() {
        AutoCloseable closing;
        synchronized (this) { if (!captureDone || inFlight != 0) return; closing = captureHook; }
        if (closing == null) return;
        try {
            closing.close();
            if (closing instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
            synchronized (this) { if (captureHook == closing) captureHook = null; }
        } catch (Exception failure) { error(failure); }
    }

    private void closeHooks() throws Exception {
        for (AutoCloseable hook : hooks) {
            hook.close();
            if (hook instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
        }
        synchronized (this) { hooksClosed = true; }
    }

    private void exit() {
        synchronized (this) { inFlight--; }
        signal();
    }

    private void signal() {
        try { listener.cleanupReady(); }
        catch (RuntimeException failure) { context.reportCleanup(failure); }
    }

    private void error(Throwable failure) {
        boolean notify;
        synchronized (this) { failed = true; notify = !reported; reported = true; }
        if (notify) {
            context.reportCleanup(failure);
            try { listener.error(); } catch (RuntimeException callbackFailure) { context.reportCleanup(callbackFailure); }
        }
        signal();
    }

    private boolean owns(String key, boolean bind) {
        if (!instance.isEmpty()) return instance.equals(key);
        if (!bind || !ownedKey(business, key)) return false;
        instance = key;
        return true;
    }

    static boolean ownedKey(String business, String key) {
        if (business == null || business.isEmpty() || key == null || !key.startsWith(business + "_")) return false;
        String suffix = key.substring(business.length() + 1);
        if (suffix.isEmpty() || suffix.length() > 20) return false;
        for (int i = 0; i < suffix.length(); i++) if (suffix.charAt(i) < '0' || suffix.charAt(i) > '9') return false;
        try { Long.parseUnsignedLong(suffix); return true; }
        catch (NumberFormatException invalid) { return false; }
    }

    /** Only a text round takes j3.h. Keep the quoted message separate from the actual instruction. */
    static byte[] request(String business, String reuse, QuoteSourceMedia.Input input, String prompt) throws IOException {
        if (business == null || business.isBlank() || reuse == null || reuse.isBlank()
                || input == null || !input.text() || input.quotedText().isBlank() || input.quotedText().length() > 8192
                || prompt == null || prompt.isBlank() || prompt.length() > 2048)
            throw new IOException("Quote text request unavailable");
        String question = "引用原文：\n" + input.quotedText() + "\n\n我的指令：\n" + prompt;
        byte[] text = new Writer().text(1, question).bytes();
        byte[] items = new Writer().message(1, new Writer().message(10, text).bytes()).bytes();
        return new Writer().text(1, business).text(2, reuse).number(3, 6).number(4, 2)
                .message(8, items).number(13, 1).bytes();
    }

    /** Native b2 launch version 1, image editor scene 22, initial y1 with x1.g (2). */
    static byte[] pictureRequest(String business, QuoteSourceMedia.Input input, String prompt) throws Exception {
        if (input == null || input.text() || input.localImage().isBlank() || input.md5().isBlank()
                || prompt == null || prompt.isBlank() || prompt.length() > 2304)
            throw new IOException("Quote picture request unavailable");
        String extra = new JSONObject().put("image_edit_ask_msg", new JSONObject()
                .put("image_msg", new JSONObject().put("md5", input.md5()))).toString();
        byte[] image = new Writer().text(2, extra).message(11, new Writer().text(1, input.localImage()).bytes()).bytes();
        byte[] text = new Writer().message(10, new Writer().text(1, prompt).bytes()).bytes();
        byte[] items = new Writer().message(1, image).message(1, text).number(2, 2).bytes();
        return new Writer().number(1, 1).text(2, business).text(3, input.md5()).number(4, 22)
                .message(5, items).text(8, "{}").bytes();
    }
    record StartResult(long round, int error) { }

    static StartResult readStart(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0 || bytes.length > 4096) throw new IOException("Quote start result capacity");
        Reader reader = new Reader(bytes);
        long round = 0;
        int error = 0;
        while (reader.position < bytes.length) {
            int tag = (int) reader.varint();
            if (tag >>> 3 == 0) throw new IOException("Quote start result field number");
            if (tag == 8) round = reader.varint();
            else if (tag == 16) error = (int) reader.varint();
            else reader.skip(tag);
        }
        return new StartResult(round, error);
    }

    private static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private void varint(long value) {
            while ((value & ~127L) != 0) { out.write((int) value & 127 | 128); value >>>= 7; }
            out.write((int) value);
        }
        Writer number(int field, long value) { varint((long) field << 3); varint(value); return this; }
        Writer text(int field, String value) { return message(field, value.getBytes(StandardCharsets.UTF_8)); }
        Writer message(int field, byte[] value) {
            varint((long) field << 3 | 2); varint(value.length); out.write(value, 0, value.length); return this;
        }
        byte[] bytes() { return out.toByteArray(); }
    }

    private static final class Reader {
        final byte[] data;
        int position;
        Reader(byte[] data) { this.data = data; }
        long varint() throws IOException {
            long value = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                if (position == data.length) throw new IOException("Quote start result truncated");
                int next = data[position++] & 255;
                if (shift == 63 && (next & 254) != 0) throw new IOException("Quote start result overflow");
                value |= (long) (next & 127) << shift;
                if ((next & 128) == 0) return value;
            }
            throw new IOException("Quote start result overflow");
        }
        void skip(int tag) throws IOException {
            long length;
            switch (tag & 7) {
                case 0 -> { varint(); return; }
                case 1 -> length = 8;
                case 2 -> length = varint();
                case 5 -> length = 4;
                default -> throw new IOException("Quote start result wire type");
            }
            if (tag >>> 3 == 0 || length < 0 || length > data.length - position)
                throw new IOException("Quote start result length");
            position += (int) length;
        }
    }

    private Class<?> type(String name) throws ClassNotFoundException { return Class.forName(CHATBOT + name, false, loader); }
    /** 3220 casts d3 to ia3.y5 in the original JNI callback, including after our hook detaches. */
    private Object newReportMarker(Class<?> marker) throws Exception {
        Class<?> owner = Class.forName("ia3.a6", false, loader);
        Class<?> target = Class.forName("ia3.y5", false, loader);
        Field instance = HostReflection.findField(owner, "a");
        if (!marker.isAssignableFrom(target) || instance.getType() != owner || !Modifier.isStatic(instance.getModifiers()))
            throw new NoSuchFieldException("Quote report owner descriptor");
        Object chain = instance.get(null);
        if (chain == null) throw new IllegalStateException("Quote report owner unavailable");
        // Match ia3.l2.c(). Only the owner is shared. Each round needs its own marker identity.
        return constructor(target, owner).newInstance(chain);
    }
    private void requireLaunchRegistration() throws Exception {
        Object registered = launchRegistration.get(null);
        if (registered == null || registered != launchCreator.get(null))
            throw new IllegalStateException("Quote host launch receiver not ready");
    }
    private static Constructor<?> constructor(Class<?> owner, Class<?>... args) throws Exception {
        Constructor<?> value = owner.getDeclaredConstructor(args); value.setAccessible(true); return value;
    }
    private static Field singleton(Class<?> owner) throws Exception {
        Field value = HostReflection.findField(owner, "b");
        if (value.getType() != owner || !Modifier.isStatic(value.getModifiers()))
            throw new NoSuchFieldException("Quote singleton descriptor");
        return value;
    }
    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field value = HostReflection.findField(owner, name);
        if (value.getType() != type || Modifier.isStatic(value.getModifiers()))
            throw new NoSuchFieldException("Quote field descriptor");
        return value;
    }
    private static Method exact(Class<?> owner, String name, boolean isStatic, Class<?> result, Class<?>... args) throws Exception {
        Method value = HostReflection.findMethod(owner, name, args);
        if (Modifier.isStatic(value.getModifiers()) != isStatic || value.getReturnType() != result)
            throw new NoSuchMethodException("Quote method descriptor");
        return value;
    }
    private static String bytes(Object value, int maximum) {
        if (!(value instanceof byte[] bytes) || bytes.length > maximum) return "";
        return new String(bytes, StandardCharsets.UTF_8);
    }
    private static String scalar(Object value, int maximum) {
        return value instanceof String text && text.length() <= maximum ? text : "";
    }
    private static Object objectMethod(Object proxy, Method method, Object[] args) {
        return switch (method.getName()) {
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> args != null && args.length == 1 && proxy == args[0];
            case "toString" -> "QuoteOwnedCallback";
            default -> throw new UnsupportedOperationException("Quote callback method unsupported");
        };
    }
}
