package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.HostEnvironment;
import com.tencent.wechat.aff.chatbot.l0;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/** Offline request and Java callback ownership checks; the native request body is a double. */
public final class QuoteDownloadChecks {
    private static int checks;
    private static void check(boolean value, String reason) {
        checks++;
        if (!value) throw new AssertionError(reason);
    }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void rejects(Class<? extends Throwable> kind, Action action, String reason) throws Exception {
        try { action.run(); throw new AssertionError(reason + " did not reject"); }
        catch (Throwable error) { check(kind.isInstance(error), reason + " " + error.getClass()); }
    }
    private static QuoteXiaoweiDownload adapter(FeatureContext context, AtomicInteger changed) throws Exception {
        return new QuoteXiaoweiDownload(context, new Application(), changed::incrementAndGet);
    }
    private static Object holderField(l0.Request request, String name) throws Exception {
        Object latch = ((uy.b) request.callback).c;
        var field = latch.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(latch);
    }
    private static void detached(l0.Request request) throws Exception {
        Object latch = ((uy.b) request.callback).c;
        check(java.lang.reflect.Modifier.isStatic(latch.getClass().getModifiers()), "Host holder has no implicit outer owner");
        check(holderField(request, "owner") == null && holderField(request, "completion") == null
                && holderField(request, "nativeCallback") == null && ((String[]) holderField(request, "path"))[0] == null,
                "Host-retained terminal holder cannot keep bridge/context or credentials alive");
    }
    public static void main(String[] args) throws Exception {
        synchronous(); asynchronous(); unknown(); beforeEntry(); exceptions(); boundaries();
        System.out.println("PASS production downloader: " + checks
                + " assertions; reduced Java callback contract, native request is a double");
    }

    private static void synchronous() throws Exception {
        l0.reset();
        FeatureContext context = new FeatureContext();
        AtomicInteger changed = new AtomicInteger();
        QuoteXiaoweiDownload download = adapter(context, changed);
        List<QuoteXiaoweiDownload.Result> values = new ArrayList<>();
        l0.action = request -> {
            check(request.callback instanceof uy.b, "Required concrete holder");
            check(request.url.equals("https://example.invalid/image"), "URL argument");
            check(request.fileId.equals("file"), "File ID argument");
            check(request.aesKey.equals("key"), "AES argument");
            check(request.fileType.equals("2"), "Empty type uses the host default");
            check(request.msgSvrId == 0, "Only the verified zero long argument");
            request.finish(true, "/host/cache/图片.image");
            download.close();
            check(!download.cleanupComplete(), "Synchronous request frame still holds its slot");
        };
        download.request("https://example.invalid/image", "file", "key", "", 0, values::add);
        check(values.size() == 1 && values.get(0).success(), "Synchronous completion delivered");
        check(values.get(0).path().equals("/host/cache/图片.image"), "Borrowed cache path preserves UTF-8");
        check(!values.get(0).toString().contains("/host"), "Diagnostics redact cache path");
        check(download.cleanupComplete(), "Synchronous completion waits for request return");
        check(changed.get() > 0, "Completion signals owner");
        detached(l0.last);
        rejects(RejectedExecutionException.class,
                () -> download.request("u", "f", "k", "2", 0, values::add), "Single use after finish");
    }

    private static void asynchronous() throws Exception {
        l0.reset();
        QuoteXiaoweiDownload download = adapter(new FeatureContext(), new AtomicInteger());
        List<QuoteXiaoweiDownload.Result> values = new ArrayList<>();
        download.request("", "file", "key", "1", 0, value -> {
            values.add(value);
            download.close();
            check(!download.cleanupComplete(), "Callback notification still holds its slot");
        });
        check(values.isEmpty(), "Void dispatch is not success");
        check(l0.last.fileType.equals("1"), "Explicit original-image type preserved");
        rejects(RejectedExecutionException.class,
                () -> download.request("u", "f", "k", "2", 0, values::add), "Pending request never replayed");
        l0.Request completed = l0.last;
        completed.finish(true, "/host/async.image");
        check(values.size() == 1 && values.get(0).success(), "Asynchronous completion delivered");
        check(download.cleanupComplete(), "Java completion exits its local slot");
        detached(completed);
        completed.finish(false, "late");
        check(values.size() == 1, "Duplicate completion ignored");
        check(holderField(completed, "owner") == null, "Duplicate terminal callback cannot restore an owner");
    }

    private static void unknown() throws Exception {
        l0.reset();
        FeatureContext context = new FeatureContext();
        QuoteXiaoweiDownload download = adapter(context, new AtomicInteger());
        List<QuoteXiaoweiDownload.Result> values = new ArrayList<>();
        download.request("url", "", "", "2", 0, values::add);
        download.close();
        download.close();
        check(!download.cleanupComplete(), "Close cannot cancel unknown native work");
        check(holderField(l0.last, "owner") == download, "Unknown native work retains its charged owner");
        check(values.isEmpty(), "Close is not completion");
        l0.last.finish(true, "/host/late.image");
        check(values.isEmpty(), "Retired generation suppresses delivery");
        check(download.cleanupComplete(), "Late exact completion drains the closed Java slot");
        detached(l0.last);
        check(l0.calls == 1, "Close never dispatches again");
        l0.reset();
        context = new FeatureContext();
        download = adapter(context, new AtomicInteger());
        download.request("url", "", "", "2", 0, values::add);
        context.active = false;
        l0.last.finish(true, "/host/inactive.image");
        download.close();
        check(values.isEmpty() && download.cleanupComplete(), "Inactive feature drains without delivery");
    }

    private static void beforeEntry() throws Exception {
        l0.reset();
        QuoteXiaoweiDownload download = adapter(new FeatureContext(), new AtomicInteger());
        download.close();
        check(download.cleanupComplete(), "Idle close releases");
        rejects(RejectedExecutionException.class,
                () -> download.request("url", "", "", "2", 0, value -> {}), "Closed before request");
        check(l0.calls == 0, "Closed request never enters");
        l0.reset();
        QuoteXiaoweiDownload unavailable = adapter(new FeatureContext(), new AtomicInteger());
        l0.b = null;
        rejects(IllegalStateException.class,
                () -> unavailable.request("url", "", "", "2", 0, value -> {}), "Missing singleton before entry");
        unavailable.close();
        check(unavailable.cleanupComplete() && l0.calls == 0, "Pre-entry error has no native request");
    }

    private static void exceptions() throws Exception {
        l0.reset();
        QuoteXiaoweiDownload download = adapter(new FeatureContext(), new AtomicInteger());
        List<QuoteXiaoweiDownload.Result> values = new ArrayList<>();
        l0.action = request -> { throw new IllegalStateException("after entry"); };
        rejects(IllegalStateException.class,
                () -> download.request("url", "", "", "2", 0, values::add), "Entered exception propagates");
        download.close();
        check(!download.cleanupComplete(), "Entered exception remains charged");
        l0.last.finish(true, "/host/after-throw.image");
        check(values.isEmpty() && download.cleanupComplete(), "Entered exception requires the exact late completion");
        detached(l0.last);
        check(l0.calls == 1, "Throwing request never replayed");

        l0.reset();
        FeatureContext context = new FeatureContext();
        QuoteXiaoweiDownload throwing = adapter(context, new AtomicInteger());
        throwing.request("url", "", "", "2", 0, value -> { throw new IllegalStateException("consumer"); });
        l0.last.finish(false, "/host/ignored");
        throwing.close();
        check(throwing.cleanupComplete() && context.reports == 1, "Consumer failure cannot strand Java completion");
    }

    private static void boundaries() throws Exception {
        l0.reset();
        QuoteXiaoweiDownload download = adapter(new FeatureContext(), new AtomicInteger());
        rejects(IllegalArgumentException.class,
                () -> download.request(null, "f", "k", "2", 0, value -> {}), "Null descriptor");
        rejects(IllegalArgumentException.class,
                () -> download.request("", "f", "", "2", 0, value -> {}), "No URL and incomplete CDN descriptor");
        rejects(IllegalArgumentException.class,
                () -> download.request("u", "f", "k", "2", 1, value -> {}), "Unverified long argument");
        rejects(IllegalArgumentException.class,
                () -> download.request("u", "f", "x".repeat(129), "2", 0, value -> {}), "AES key capacity");
        rejects(IllegalArgumentException.class,
                () -> download.request("x".repeat(4097), "f", "k", "2", 0, value -> {}), "URL capacity");
        rejects(IllegalArgumentException.class,
                () -> download.request("u", "f", "k", "x".repeat(33), 0, value -> {}), "Type capacity");
        check(l0.calls == 0, "Invalid descriptors never enter native request");
        List<QuoteXiaoweiDownload.Result> values = new ArrayList<>();
        download.request("u", "", "", "2", 0, values::add);
        l0.last.finish(true, "");
        check(values.size() == 1 && !values.get(0).success() && values.get(0).path().isEmpty(), "Empty success path rejected");
        download.close();
        check(download.cleanupComplete(), "Invalid result remains a terminal completion");

        FeatureContext old = new FeatureContext();
        old.profile = HostProfile.V8078_3180;
        rejects(UnsupportedOperationException.class, () -> adapter(old, new AtomicInteger()), "8078 not admitted");
        HostEnvironment.worker = false;
        try { rejects(IllegalStateException.class,
                () -> adapter(new FeatureContext(), new AtomicInteger()), "Construction requires a worker"); }
        finally { HostEnvironment.worker = true; }
        for (boolean success : new boolean[]{false, true}) {
            l0.reset();
            QuoteXiaoweiDownload item = adapter(new FeatureContext(), new AtomicInteger());
            values.clear();
            item.request("u", "", "", "2", 0, values::add);
            l0.last.finish(success, "/host/cache.image");
            check(values.size() == 1 && values.get(0).success() == success, "Exact success boolean");
            check(success || values.get(0).path().isEmpty(), "Failure never publishes a path");
            item.close();
            check(item.cleanupComplete(), "Success and failure are both terminal");
        }
    }
}
