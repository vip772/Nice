package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.xiaowei.QuoteXiaoweiCards;
import com.nice.mm.runtime.host.HostEnvironment;
import com.tencent.mm.vfs.z6;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class QuoteBridgeChecks {
    private static int checks, bridgeStorePeak, sharedHandoffPeak;
    private static File root;
    private static void check(boolean value, String reason) {
        checks++;
        if (!value) throw new AssertionError(reason);
    }
    private static void control(QuoteXiaoweiBridge bridge) { HostEnvironment.in("control", bridge::close); }
    private static File image(File folder, String name, int payload) throws Exception {
        File file = new File(folder, name);
        Files.write(file.toPath(), new byte[]{'I', 'M', 'G', (byte) payload});
        return file;
    }
    private static void reset() {
        QuoteXiaoweiDownload.all.clear();
        QuoteXiaoweiSession.failConstruction = false;
        QuoteXiaoweiSession.queryOnStart = false;
        QuoteXiaoweiSession.constructing = () -> {};
        QuoteXiaoweiStore.onWatch = () -> {};
        z6.onOpen = () -> {};
        z6.opens = 0;
        r72.z.calls = r72.z.code = 0;
        r72.z.during = () -> {};
    }
    private static final class Fixture {
        final FeatureContext context = new FeatureContext();
        final AtomicBoolean current = new AtomicBoolean(true), unused = new AtomicBoolean(false);
        final List<String> events = new ArrayList<>();
        final List<String> progress = new ArrayList<>();
        final File folder, original, cachedSource, cachedResult;
        final QuoteXiaoweiBridge bridge;
        final QuoteXiaoweiDownload source, output;
        final QuoteXiaoweiSession session;
        final QuoteXiaoweiStore store;
        File result;
        int errors, originals, pendingImages;
        Fixture(String name, boolean cached) throws Exception {
            reset();
            folder = new File(root, name);
            check(folder.mkdirs(), "Fixture folder");
            original = new File(folder, "original.image");
            if (cached) Files.write(original.toPath(), new byte[]{'I', 'M', 'G', 1});
            else check(original.createNewFile(), "Empty remote destination");
            cachedSource = image(folder, "host-source.image", 2);
            cachedResult = image(folder, "host-result.image", 3);
            HostEnvironment.lane = "worker";
            bridge = new QuoteXiaoweiBridge(context, new Application(folder), current::get, unused::get);
            HostEnvironment.lane = "test";
            source = QuoteXiaoweiDownload.all.get(0);
            output = QuoteXiaoweiDownload.all.get(1);
            session = QuoteXiaoweiSession.last;
            store = QuoteXiaoweiStore.last;
        }
        String answer;
        void start() { start(false); }
        void start(boolean text) {
            HostEnvironment.in("worker", () -> bridge.start("owned-operation",
                    text ? new QuoteSourceMedia.Input(null, null, null, null, null, "quoted text")
                         : new QuoteSourceMedia.Input(original.getAbsolutePath(), "source-file", "source-key",
                            "0123456789abcdef0123456789abcdef", "1"), "make it blue",
                    new QuoteXiaoweiRuntime.Bridge.Listener() {
                        public void originalReady() {
                            HostEnvironment.requireWorker();
                            check(original.length() > 0 && session.starts == 0, "Original bytes precede native start");
                            originals++;
                            events.add("original");
                        }
                        public void imagePending() { pendingImages++; answer = null; }
                        public void text(String value, boolean ended) { answer = value; }
                        public void progress(String message) { progress.add(message); }
                        public void result(String path) {
                            HostEnvironment.requireWorker();
                            result = new File(path);
                            events.add("result");
                        }
                        public void error(Throwable failure) {
                            check(context.errors.contains(failure), "Forward the reported cause to the owner");
                            errors++;
                        }
                    }));
        }
        void query() {
            if (store.marker == null) session.report(71, "owned-trace");
            else {
                check(store.query == 0 && !store.marker.isBlank() && session.sent.endsWith(store.marker),
                        "Picture matches only its own armed uplink");
                store.bind(71, "owned-trace");
            }
            context.flush();
            check(store.watches == 1 && store.query == 71 && store.trace.equals("owned-trace"), "Store gets exact query and trace");
        }
        void resultDescriptor() {
            store.emit(new QuoteXiaoweiCards.Image("https://example.invalid/result", "result-file", "result-key", "2", 71, 91));
            context.one(); // Only the store read has returned. The download worker is still queued.
            check(pendingImages == 1 && answer == null && output.calls == 0,
                    "Revoke the old text as soon as the store reports an image, before the next worker");
            context.flush();
            check(output.calls == 1, "One result download after the worker image signal");
        }
        void finish() {
            unused.set(true);
            session.ack();
            control(bridge);
            context.flush();
            control(bridge);
            context.scopeClose();
            context.scopeClose();
            check(bridge.cleanupComplete() && context.bytes.used() == 0, "Real completion releases bridge and its deferred cache weight");
            if (!folder.getName().equals("peak")) bridgeStorePeak = Math.max(bridgeStorePeak, context.peak);
        }
    }

    private static void remoteAndBorrowedFile() throws Exception {
        Fixture f = new Fixture("remote", false);
        f.start();
        check(f.context.queued() == 1 && f.source.calls == 0, "Start only admits a worker");
        f.context.one();
        check(f.source.calls == 1 && f.source.fileType.equals("1") && f.session.starts == 0, "Remote original uses exact type and waits");
        f.source.finish(true, f.cachedSource.getAbsolutePath());
        check(f.original.length() == 0 && f.originals == 0 && z6.opens == 0, "Native source callback does no file copy or publish");
        f.context.flush();
        check(Arrays.equals(Files.readAllBytes(f.original.toPath()), Files.readAllBytes(f.cachedSource.toPath())), "Worker copied the actual source bytes");
        check(f.originals == 1 && f.session.starts == 1 && f.events.equals(List.of("original")), "Source ready precedes one native start");
        check(f.progress.equals(List.of("正在提交图片和要求给微信内置问小薇…", "正在等待微信图片助手接收请求…")),
                "Progress distinguishes native request submission from its later query receipt");
        f.query();
        check(f.progress.get(2).equals("已匹配本次图片请求，正在接收回答…"), "Query receipt advances the visible operation stage");
        f.store.listener.text("image analysis", false);
        check("image analysis".equals(f.answer) && f.output.calls == 0, "Image analysis does not request image download");
        f.context.flush();
        check(f.store.watches == 1 && f.errors == 0, "Identical query signal is idempotent");
        f.resultDescriptor();
        check(f.pendingImages == 1 && f.answer == null, "The image stage supersedes the partial text before download");
        int opens = z6.opens;
        f.output.finish(true, f.cachedResult.getAbsolutePath());
        check(f.result == null && z6.opens == opens, "Result callback only schedules the worker");
        f.context.flush();
        check(f.result != null && !f.result.equals(f.cachedResult) && f.result.isFile(), "Result is an owned feature file");
        check(Arrays.equals(Files.readAllBytes(f.result.toPath()), Files.readAllBytes(f.cachedResult.toPath())), "Result preview uses actual downloaded bytes");
        check(f.events.equals(List.of("original", "result")) && f.session.pending, "Image readiness does not end the native query");
        File owned = f.result;
        f.context.scopeClose();
        check(!f.bridge.cleanupComplete() && owned.isFile(), "Independent scope close cannot delete a file still borrowed by sender");
        f.session.ack();
        control(f.bridge);
        check(!f.bridge.cleanupComplete() && owned.isFile(), "Native query/download completion still waits for sender file use");
        f.unused.set(true);
        control(f.bridge);
        check(f.bridge.cleanupComplete() && !owned.exists(), "Sender completion permits owned result deletion");
        check(f.original.isFile() && f.cachedSource.isFile() && f.cachedResult.isFile(), "Bridge does not delete original or host cache files");
        f.finish();
    }

    private static void convertedDownloads() throws Exception {
        byte[] wxam = {'w','x','g','f',0,0,0,1};
        Fixture f = new Fixture("wxam", false);
        Files.write(f.cachedSource.toPath(), wxam);
        Files.write(f.cachedResult.toPath(), wxam);
        f.start(); f.context.flush();
        f.source.finish(true, f.cachedSource.getAbsolutePath()); f.context.flush();
        check(r72.z.calls == 1 && f.originals == 1 && f.session.starts == 1
                && Arrays.equals(Files.readAllBytes(f.original.toPath()), r72.z.output), "Convert source before native entry");
        f.query(); f.resultDescriptor();
        f.output.finish(true, f.cachedResult.getAbsolutePath()); f.context.flush();
        check(r72.z.calls == 2 && f.errors == 0 && f.events.equals(List.of("original", "result"))
                && Arrays.equals(Files.readAllBytes(f.result.toPath()), r72.z.output), "Both downloads use the production media reader");
        f.finish();
        check(!f.result.exists() && Arrays.equals(Files.readAllBytes(f.cachedSource.toPath()), wxam)
                && Arrays.equals(Files.readAllBytes(f.cachedResult.toPath()), wxam), "Only operation-owned bytes are removed");

        Fixture failed = new Fixture("wxam-failure", true);
        failed.start(); failed.context.flush(); failed.query(); failed.resultDescriptor();
        Files.write(failed.cachedResult.toPath(), wxam);
        r72.z.code = -10;
        failed.output.finish(true, failed.cachedResult.getAbsolutePath()); failed.context.flush();
        File[] files = new File(failed.folder, "Nice_quote_xiaowei").listFiles();
        check(failed.result == null && failed.errors == 1 && failed.output.calls == 1 && r72.z.calls == 1
                && failed.context.errors.get(0) instanceof QuoteSourceMedia.ImageFailure
                && files != null && files.length == 0, "Nonzero result rejects even decodable output and discards it immediately");
        failed.finish();

        Fixture retired = new Fixture("wxam-retired", false);
        retired.start(); retired.context.flush();
        Files.write(retired.cachedSource.toPath(), wxam);
        r72.z.during = () -> control(retired.bridge);
        retired.source.finish(true, retired.cachedSource.getAbsolutePath()); retired.context.flush();
        check(r72.z.calls == 1 && retired.originals == 0 && retired.session.starts == 0 && retired.errors == 0
                && !retired.original.exists() && retired.cachedSource.isFile(), "Close during conversion prevents native start and publication");
        retired.finish();
    }

    private static void unknownOriginalClose() throws Exception {
        Fixture f = new Fixture("unknown-source", false);
        f.start(); f.context.flush();
        HostEnvironment.in("callback", f.bridge::close);
        check(f.source.closes == 0 && !f.bridge.cleanupComplete() && f.context.cleanupRequests > 0, "Callback close only requests control cleanup");
        f.unused.set(true);
        control(f.bridge);
        check(f.source.closed && f.source.pending && !f.bridge.cleanupComplete(), "Unknown original request remains charged after close");
        f.source.finish(true, f.cachedSource.getAbsolutePath());
        check(f.original.length() == 0 && f.session.starts == 0 && f.context.queued() == 0, "Late retired callback never copies or starts native work");
        control(f.bridge);
        check(f.bridge.cleanupComplete() && f.cachedSource.isFile(), "Exact late completion drains and preserves host cache");
        f.finish();
    }

    private static void enteredDownloadFailure() throws Exception {
        Fixture f = new Fixture("entered-throw", false);
        f.source.throwRequest = true;
        f.start(); f.context.flush();
        check(f.errors == 1 && f.source.calls == 1 && f.source.pending, "Entered native exception reports once and stays pending");
        f.unused.set(true);
        control(f.bridge);
        check(!f.bridge.cleanupComplete(), "Throw after entry is not native completion");
        f.source.finish(false, "");
        f.finish();
    }

    private static void closeDuringCopy() throws Exception {
        Fixture f = new Fixture("copy-close", true);
        f.start(); f.context.flush(); f.query(); f.resultDescriptor();
        f.session.ack();
        f.unused.set(true);
        final boolean[] observed = {false};
        z6.onOpen = () -> {
            control(f.bridge);
            File[] own = new File(f.folder, "Nice_quote_xiaowei").listFiles();
            check(!f.bridge.cleanupComplete() && own != null && own.length == 1 && own[0].exists(), "Control close waits for the actual copy worker to exit");
            observed[0] = true;
        };
        f.output.finish(true, f.cachedResult.getAbsolutePath());
        f.context.flush();
        check(observed[0] && f.result == null, "Interrupted copy never publishes a result");
        control(f.bridge);
        File[] own = new File(f.folder, "Nice_quote_xiaowei").listFiles();
        check(f.bridge.cleanupComplete() && own != null && own.length == 0, "Exited copy's partial owned result is removed");
        check(f.cachedResult.isFile() && f.original.isFile(), "Close racing copy preserves borrowed files");
        z6.onOpen = () -> {};
        f.finish();
    }

    private static void constructorAndAdmissionFailure() throws Exception {
        Fixture f = new Fixture("constructor-base", true);
        f.finish();
        reset();
        FeatureContext context = new FeatureContext();
        QuoteXiaoweiSession.failConstruction = true;
        HostEnvironment.lane = "worker";
        try {
            new QuoteXiaoweiBridge(context, new Application(f.folder), () -> true, () -> true);
            throw new AssertionError("Session constructor should fail");
        } catch (IllegalStateException expected) { checks++; }
        finally { HostEnvironment.lane = "test"; }
        check(context.owned.size() == 2 && context.bytes.used() == QuoteXiaoweiBridge.STATE_BYTES, "Partial constructor remains reachable and charged");
        context.scopeClose(); context.scopeClose();
        check(context.bytes.used() == 0 && QuoteXiaoweiDownload.all.stream().allMatch(v -> v.closed), "Partial construction cleans previously acquired children");

        reset();
        FeatureContext racing = new FeatureContext();
        QuoteXiaoweiSession.constructing = racing::scopeClose;
        HostEnvironment.lane = "worker";
        QuoteXiaoweiBridge bridge;
        try { bridge = new QuoteXiaoweiBridge(racing, new Application(f.folder), () -> true, () -> true); }
        finally { HostEnvironment.lane = "test"; }
        check(!bridge.cleanupComplete() && racing.bytes.used() > 0 && racing.cleanupRequests > 0, "Scope close cannot finish cleanup before constructor exits");
        racing.scopeClose(); racing.scopeClose();
        check(bridge.cleanupComplete() && racing.bytes.used() == 0 && QuoteXiaoweiSession.last.closed, "Constructor tail triggers cleanup of its final assigned session");

        Fixture rejected = new Fixture("rejected-worker", true);
        rejected.context.reject = true;
        rejected.start();
        check(rejected.errors == 1 && rejected.context.outstanding == 0 && rejected.session.starts == 0, "Worker rejection leaves no phantom worker or native request");
        rejected.finish();
    }

    private static void identityAndFailure() throws Exception {
        Fixture f = new Fixture("query-conflict", true);
        f.start(true); f.context.flush();
        check(f.originals == 0 && f.source.calls == 0 && f.session.starts == 1 && f.store.watches == 0
                && f.session.sent.equals("make it blue"), "Text round skips original and waits for query");
        f.query(); f.session.report(71, "owned-trace"); f.context.flush();
        check(f.store.watches == 1 && f.store.marker == null && f.errors == 0, "Duplicate text report is idempotent");
        f.session.listener.query(71, 91, "owned-trace"); f.context.flush();
        check(f.store.ended == 91 && f.store.watches == 1, "Exact terminal receipt reaches existing reader");
        f.store.listener.text("first", false); f.store.listener.text("first and second", false);
        check(f.answer.equals("first and second") && f.output.calls == 0, "Text stream updates do not request images");
        f.session.report(72, "foreign-trace");
        f.context.flush();
        check(f.errors == 1 && f.store.watches == 1 && f.output.calls == 0, "Changed query identity fails instead of observing another query");
        f.finish();

        f.finish();
        f.store.listener.text("late", false);
        check(f.answer.equals("first and second"), "Text callback after retirement ignored");
        Fixture bad = new Fixture("result-failure", true);
        bad.start(); bad.context.flush(); bad.query(); bad.resultDescriptor();
        bad.output.finish(false, ""); bad.context.flush();
        check(bad.errors == 1 && bad.result == null, "Failed result completion cannot publish an image");
        bad.finish();

        Fixture corrupt = new Fixture("invalid-source", false);
        corrupt.start(); corrupt.context.flush();
        Files.write(corrupt.cachedSource.toPath(), new byte[]{1,2,3});
        corrupt.source.finish(true, corrupt.cachedSource.getAbsolutePath()); corrupt.context.flush();
        check(corrupt.errors == 1 && corrupt.originals == 0 && corrupt.session.starts == 0
                && corrupt.source.calls == 1, "Invalid downloaded original is never published, submitted or retried");
        corrupt.finish();
    }

    private static void retiredQueuedTaskExit() throws Exception {
        Fixture queued = new Fixture("queued-retired", false);
        queued.start();
        check(queued.context.queued() == 1 && queued.context.outstanding == 1, "Initial bridge task is admitted before invalidation");
        queued.unused.set(true);
        queued.context.scopeClose();
        check(!queued.bridge.cleanupComplete() && queued.context.bytes.used() == QuoteXiaoweiBridge.STATE_BYTES,
                "Invalidated queued task keeps its bridge state charged until afterExit");
        int cleanups = queued.context.cleanupRequests;
        queued.context.one();
        check(queued.context.skipped == 1 && queued.context.entered == 0 && queued.context.exited == 1
                && queued.context.outstanding == 0, "Inactive admitted task skips its body and still signals exactly one afterExit");
        check(queued.context.cleanupRequests > cleanups && queued.context.queued() == 0,
                "Skipped bridge task asks control cleanup without requeueing business work");
        check(queued.source.calls == 0 && queued.session.starts == 0 && queued.original.length() == 0,
                "Invalidated queued original task performs no I/O or native entry");
        queued.finish();

        Fixture reply = new Fixture("queued-result-retired", true);
        reply.start(); reply.context.flush(); reply.query(); reply.resultDescriptor();
        reply.output.finish(true, reply.cachedResult.getAbsolutePath());
        check(reply.context.queued() == 1, "Downloaded result queues one copy worker");
        reply.unused.set(true);
        reply.session.ack();
        reply.context.scopeClose();
        check(!reply.bridge.cleanupComplete(), "Closed bridge still owns its admitted result-copy task");
        int exited = reply.context.exited;
        int opens = z6.opens;
        reply.context.flush();
        check(reply.context.skipped == 1 && reply.context.exited == exited + 1 && reply.context.outstanding == 0,
                "Invalidated result-copy task leaves owner accounting through afterExit");
        check(reply.result == null && z6.opens == opens && reply.cachedResult.isFile(),
                "Retired queued result is never copied/published or deleted from host cache");
        reply.finish();
    }

    private static void admittedHandoffPeak() throws Exception {
        Fixture f = new Fixture("peak", true);
        // Image launch arms its reader before entering the native service.
        // The existing second pool worker may run Bridge while Runtime.prepare still owns its
        // first slot. Store.watch admits its initial read; a CONNECT can admit Runtime's second job.
        QuoteXiaoweiStore.onWatch = () -> f.context.submit(() -> {}, () -> {});
        f.context.submit(() -> { f.start(); f.context.one(); }, () -> {});
        f.context.flush();
        sharedHandoffPeak = f.context.peak;
        check(sharedHandoffPeak == 4 && f.context.outstanding == 0, "Reachable Runtime/Bridge/Store/CONNECT handoff needs four shared slots");
        QuoteXiaoweiStore.onWatch = () -> {};
        f.finish();
    }

    private static void childCleanupOutsideBridgeLock() throws Exception {
        Fixture f = new Fixture("child-lock", true);
        f.start(); f.context.flush();
        int[] queried = {0};
        f.session.cleanupProbe = () -> {
            queried[0]++;
            check(!Thread.holdsLock(f.bridge), "Child queue state is never queried under the bridge monitor");
        };
        f.finish();
        check(queried[0] > 0, "Closed bridge really checked child completion before releasing its weight");
    }

    public static void main(String[] args) throws Exception {
        root = new File(args[0]);
        check(root.mkdirs(), "Bridge fixture root");
        remoteAndBorrowedFile(); convertedDownloads(); unknownOriginalClose(); enteredDownloadFailure(); closeDuringCopy();
        constructorAndAdmissionFailure(); identityAndFailure(); retiredQueuedTaskExit(); admittedHandoffPeak();
        childCleanupOutsideBridgeLock();
        System.out.println("PASS production bridge checks=" + checks + " bridgeStorePeak=" + bridgeStorePeak
                + " sharedHandoffPeak=" + sharedHandoffPeak);
    }
}
