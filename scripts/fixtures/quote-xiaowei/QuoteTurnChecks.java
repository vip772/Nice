package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.ResultReceiver;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.io.File;
import java.lang.reflect.Executable;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import static com.nice.mm.runtime.config.QuoteXiaoweiProtocol.*;

/** Real registry, turn scopes, runtime, scheduler, and text sender. Native services and Android are doubles. */
public final class QuoteTurnChecks implements FeatureResources {
    private static final String ID = QuoteXiaoweiSettings.ID;
    private final Application app = new Application();
    private final List<Throwable> failures = new CopyOnWriteArrayList<>();
    private final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), this, "com.tencent.mm", failures::add);
    private final Map<String, Object> config = new HashMap<>(ConfigSchema.standard().defaults());
    private final ResourceBudget bytes = new ResourceBudget(Map.of(ID, 262144L));
    private final AtomicBoolean refresh = new AtomicBoolean();
    private final SharedTasks executor = new SharedTasks(1, 4, 4);
    private volatile FeatureInterceptor hook;
    private volatile TaskOwner tasks;
    private volatile FeatureContext turn;
    private volatile TestBridge bridge;
    private int installs, turns, sends;
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public TaskOwner tasks(String id, Consumer<Throwable> errors) { return tasks = executor.open(id, 4, errors); }
    public <K,V> BudgetCache<K,V> cache(String id) { return new BudgetCache<>(bytes, id, 1); }
    public AutoCloseable own(String id, AutoCloseable owner) { return owner; }
    public AutoCloseable observe(Executable target, String id, Consumer<Executable> callback) { throw new AssertionError(); }
    public void requestReinstallation(String id) { check(ID.equals(id)); refresh.set(true); }
    public AutoCloseable modify(Executable target, String id, FeatureInterceptor callback) {
        check(hook == null && ID.equals(id)); hook = callback; installs++;
        return () -> { check(hook == callback); hook = null; };
    }
    private static final class Call implements FeatureInvocation {
        final Object[] args = {"小薇 分析", 1, new HashMap<>()};
        int calls;
        public Object receiver() { return this; }
        public int argumentCount() { return args.length; }
        public Object argument(int i) { return args[i]; }
        public void argument(int i,Object value) { args[i] = value; }
        public Object proceed() { calls++; return true; }
        public Object proceedWith(Object receiver, Object[] args) { throw new AssertionError(); }
    }
    private static final class TestBridge implements QuoteXiaoweiRuntime.Bridge {
        volatile Listener callback;
        volatile boolean closed, held;
        public void start(String id, QuoteSourceMedia.Input input, String prompt, Listener listener) { callback = listener; }
        public void close() { closed = true; }
        public boolean cleanupComplete() { return closed && !held; }
    }
    private final class Images implements QuoteXiaoweiRuntime.Sender {
        boolean closed;
        public void send(String account,String who,String op,File image,BooleanSupplier current,Runnable dispatch,Consumer<Boolean> reply) {
            check(current.getAsBoolean() && who.equals("fixed@chatroom")); dispatch.run(); sends++; reply.accept(true);
        }
        public void close() { closed = true; }
        public boolean cleanupComplete() { return closed; }
    }
    private void install(FeatureContext owner) throws Exception {
        var entry = new QuoteXiaoweiRuntime.Entry(owner, app);
        owner.quoteXiaoweiTurns(child -> {
            var runtime = new QuoteXiaoweiRuntime(child, app, ignored -> bridge = new TestBridge(), new Images());
            runtime.install(entry); turn = child; turns++;
        });
    }
    private void apply(ControlScheduler control) throws Exception {
        var done = new CountDownLatch(1);
        control.submit(null, () -> {
            try { registry.apply(config, HostCapabilityManifest.environment(HostProfile.V8080_3220)); }
            finally { done.countDown(); }
        });
        check(done.await(4, TimeUnit.SECONDS));
        if (!failures.isEmpty()) throw new AssertionError(failures.get(0));
    }
    private void flush() {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (tasks.size() != 0 && System.nanoTime() < until) Thread.yield();
        check(tasks.size() == 0);
    }
    private static final class Page extends ResultReceiver {
        volatile Bundle state;
        Page() { super(null); }
        @Override protected void onReceiveResult(int code, Bundle data) { if (code == STATE) state = data; }
    }
    private void run(ControlScheduler control) throws Throwable {
        var definition = FeatureDefinitions.all().stream().filter(d -> ID.equals(d.id())).findFirst().orElseThrow();
        registry.register(definition, this::install); config.put(QuoteXiaoweiSettings.ENABLED.id(), true);
        apply(control); var installed = hook;
        for (int i = 0; i < 60; i++) {
            var previous = turn; var command = new Call();
            QuoteSourceMedia.textSource = i % 3 == 0;
            check(installed == hook && previous.isActive() && Boolean.TRUE.equals(hook.invoke(command)));
            flush(); Handler.drain();
            check(command.calls == 1 && command.argument(0).equals("小薇分析") && app.launches == i + 1);
            var old = bridge; var page = new Page();
            var channel = (ResultReceiver) app.launched.extras.getParcelable(EXTRA);
            var identity = new Bundle(); identity.putString(OPERATION, app.launched.extras.getString(OPERATION));
            identity.putInt(VERSION_KEY, VERSION); identity.putParcelable(REPLY, page);
            channel.send(CONNECT, identity); flush();
            old.callback.text("answer", i % 3 == 0);
            if (i % 3 == 2) {
                old.callback.imagePending();
                old.callback.result(new File(Application.root, "result.image").getPath()); flush();
                check(page.state.getInt(STATUS,-1) == READY);
            } else check(page.state.getInt(TEXT_REPLY, 0) == 1);
            identity.putInt(REVISION, page.state.getInt(REVISION, -1));
            identity.putInt(TEXT_REPLY, page.state.getInt(TEXT_REPLY, 0));
            channel.send(SEND, identity); flush(); check(page.state.getInt(STATUS, -1) == SENT);
            old.held = i % 3 == 0;
            channel.send(CLOSE, identity); check(!previous.isActive() && refresh.getAndSet(false));
            apply(control);
            if (old.held) {
                check(installationsUnchanged(installed, previous) && bytes.used() == 262144);
                Call blocked = new Call(); hook.invoke(blocked); check(blocked.calls == 0);
                QuoteSourceMedia.quoted = false; Call plain = new Call(); hook.invoke(plain); check(plain.calls == 1);
                QuoteSourceMedia.quoted = true; old.held = false; previous.requestCleanup();
            }
            // Only real exit receipts drive refresh. No timer or externally supplied config change.
            for (int n = 0; n < 4 && refresh.getAndSet(false); n++) apply(control);
            check(hook == installed && old.closed && turn != previous && turn.isActive() && turns == i+2);
            previous.requestReinstallation(); old.callback.text("late",true); channel.send(CLOSE, identity);
            check(turn.isActive() && hook == installed && installs == 1 && app.lifecycle != null);
        }
        check(sends == 20 && com.tencent.mm.modelbase.s1.count == 40);
        config.put(QuoteXiaoweiSettings.ENABLED.id(), false); apply(control); apply(control);
        check(hook == null && app.lifecycle == null && !turn.isActive() && bytes.used() == 0);
        Call plain = new Call(); installed.invoke(plain); check(plain.calls == 1);
    }
    private boolean installationsUnchanged(FeatureInterceptor installed, FeatureContext previous) {
        return installed == hook && installs == 1 && turn == previous && !turn.isActive();
    }
    public static void main(String[] args) throws Throwable {
        Application.root = new File(args[0]); check(Application.root.mkdirs());
        Files.write(new File(Application.root, "result.image").toPath(), new byte[]{1, 2, 3});
        var test = new QuoteTurnChecks();
        try (var control = new ControlScheduler(2, () -> {}, test.failures::add)) { test.run(control); }
        finally { test.registry.close(); test.executor.close(); }
        System.out.println("PASS one subscription, 60 consecutive turns (20 text / 20 analysis / 20 edit), delayed release and stale callbacks; host doubles");
    }
}
