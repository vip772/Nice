package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.QuoteXiaoweiSettings;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.xiaowei.QuoteXiaoweiCards;
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;

/** One owned native session and its exact query image; native callbacks only merge scalar state. */
final class QuoteXiaoweiBridge implements QuoteXiaoweiRuntime.Bridge {
    // Includes the bounded SQLite reader/window, card parsing, reflection and callback state.
    static final long STATE_BYTES = QuoteXiaoweiStore.STATE_BYTES + 512L * 1024;
    private static final ResourceBudget DISK = new ResourceBudget(
            Map.of(QuoteXiaoweiSettings.ID, QuoteXiaoweiProtocol.MAX_IMAGE_BYTES));
    private final FeatureContext context;
    private final Application application;
    private final BooleanSupplier current;
    private final BooleanSupplier filesUnused;
    private QuoteXiaoweiSession session;
    private QuoteXiaoweiStore store;
    private QuoteXiaoweiDownload sourceDownload, resultDownload;
    private Method open;
    private Listener listener;
    private String operation, prompt;
    private QuoteSourceMedia.Input input;
    private long query, completedAnswer;
    private String trace;
    private QuoteXiaoweiCards.Image resultImage;
    private QuoteXiaoweiDownload.Result sourceReply, resultReply;
    private File result;
    private AutoCloseable disk;
    private boolean started, nativeStarted, watching, sourceRequested, resultRequested, delivered;
    private boolean closed, failed, submitted, dirty, stopping, cleaned, constructing = true;
    private int workers;

    QuoteXiaoweiBridge(FeatureContext context, Application application, BooleanSupplier current,
            BooleanSupplier filesUnused) throws Exception {
        HostEnvironment.requireWorker();
        this.context = context;
        this.application = application;
        this.current = current;
        this.filesUnused = filesUnused;
        try {
            // Partial installation is owned before resolving any native holder or installing a hook.
            context.own(this);
            context.cache(this).put("bridge", this, STATE_BYTES);
            ClassLoader loader = application.getClassLoader();
            open = HostReflection.findMethod(Class.forName("com.tencent.mm.vfs.z6", false, loader), "E", String.class);
            if (!Modifier.isStatic(open.getModifiers()) || open.getReturnType() != InputStream.class)
                throw new NoSuchMethodException("Quote download cache descriptor");
            sourceDownload = new QuoteXiaoweiDownload(context, application, this::changed);
            resultDownload = new QuoteXiaoweiDownload(context, application, this::changed);
            store = new QuoteXiaoweiStore(context, loader, this::available, new QuoteXiaoweiStore.Listener() {
                public void image(QuoteXiaoweiCards.Image image) {
                    Listener target;
                    synchronized (QuoteXiaoweiBridge.this) {
                        if (!available() || delivered || resultImage != null) return;
                        target = listener;
                    }
                    // Retire the displayed text on the reader worker, before handing off the download.
                    if (target != null) target.imagePending();
                    synchronized (QuoteXiaoweiBridge.this) {
                        if (!available() || delivered || resultImage != null) return;
                        resultImage = image;
                    }
                    changed();
                }
                public void text(String answer, boolean ended) {
                    Listener target;
                    synchronized (QuoteXiaoweiBridge.this) {
                        if (!available() || delivered || resultImage != null) return;
                        target = listener;
                    }
                    if (target != null) target.text(answer, ended);
                }
                public void bound() { progress("已匹配本次图片请求，正在接收回答…"); }
                public void error(Throwable failure) { fail(failure); }
                public void exited() { changed(); }
            });
            session = new QuoteXiaoweiSession(context, application, this::available, new QuoteXiaoweiSession.Listener() {
                public void query(long queryId, long answerId, String traceId) { queryReady(queryId, answerId, traceId); }
                public void error() { fail(new IOException("Quote native request failed")); }
                public void cleanupReady() { changed(); }
            });
        } finally {
            synchronized (this) { constructing = false; }
            if (closed) requestCleanup();
        }
    }

    private synchronized boolean available() {
        return !closed && !failed && context.isActive() && current.getAsBoolean();
    }

    @Override public void start(String operation, QuoteSourceMedia.Input image, String prompt, Listener listener) {
        HostEnvironment.requireWorker();
        synchronized (this) {
            if (started || !available()) throw new RejectedExecutionException("Quote bridge unavailable");
            this.operation = operation;
            this.input = image;
            this.prompt = prompt;
            this.listener = listener;
            started = true;
        }
        changed();
    }

    private void queryReady(long queryId, long answerId, String traceId) {
        boolean conflict;
        synchronized (this) {
            if (!available() || delivered) return;
            conflict = queryId <= 0 || traceId == null || traceId.isBlank() || traceId.length() > 256
                    || query != 0 && (query != queryId || !trace.equals(traceId));
            if (!conflict) {
                query = queryId;
                trace = traceId;
                if (answerId > 0) completedAnswer = answerId;
            }
        }
        if (conflict) fail(new IOException("Quote native query identity changed"));
        else changed();
    }

    private void progress(String message) {
        Listener target;
        synchronized (this) {
            if (!available() || listener == null) return;
            target = listener;
        }
        target.progress(message);
    }

    /** A callback never performs file work, opens the database, waits, or starts another native call. */
    private void changed() {
        boolean cleanup;
        synchronized (this) {
            if (cleaned || constructing) return;
            cleanup = closed || !context.isActive();
            if (!cleanup) {
                if (failed || !started || delivered) return;
                dirty = true;
                if (submitted) return;
                submitted = true;
                workers++;
            }
        }
        if (cleanup) { requestCleanup(); return; }
        try { context.submit(this::advance, this::workerExited); }
        catch (RuntimeException failure) {
            synchronized (this) { workers--; submitted = false; dirty = false; }
            fail(failure);
        }
    }

    private void advance() {
        HostEnvironment.requireWorker();
        synchronized (this) { dirty = false; }
        try {
            if (!available()) return;
            if (!nativeStarted && input.text()) {
                synchronized (this) { nativeStarted = true; }
                progress("正在向微信内置问小薇提交原文和指令…");
                session.start(operation, input, prompt);
                progress("请求已提交，等待问小薇回执…");
            }
            if (!nativeStarted) {
                File original = new File(input.localImage());
                if (original.length() == 0) {
                    QuoteXiaoweiDownload.Result reply;
                    synchronized (this) { reply = sourceReply; sourceReply = null; }
                    if (reply != null) copy(reply, original);
                    else {
                        synchronized (this) {
                            if (sourceRequested) return;
                            sourceRequested = true;
                        }
                        sourceDownload.request("", input.fileId(), input.aesKey(), input.fileType(), 0, value -> {
                            synchronized (QuoteXiaoweiBridge.this) { if (!closed && !failed) sourceReply = value; }
                            changed();
                        });
                        return;
                    }
                } else {
                    QuoteSourceMedia.validate(original);
                }
                if (!available()) return;
                Listener target;
                synchronized (this) { target = listener; nativeStarted = true; }
                if (target != null) target.originalReady();
                if (!available()) return;
                // Normal picture launches have no headless query callback. Arm the reader before
                // dispatch and use a one-round, non-account reference in the assistant-only text.
                String marker = "[请求编号 " + UUID.randomUUID() + "]";
                store.watchPicture(marker);
                watching = true;
                if (!available()) return;
                progress("正在提交图片和要求给微信内置问小薇…");
                session.start(operation, input, prompt + "\n" + marker);
                progress("正在等待微信图片助手接收请求…");
            }
            long qid, ended;
            String traceId;
            synchronized (this) { qid = query; traceId = trace; ended = completedAnswer; }
            if (qid != 0 && !watching && available()) {
                progress("已收到问小薇回执，正在接收回答…");
                watching = true;
                store.watch(qid, traceId);
            }
            if (ended > 0 && input.text() && available()) store.answerComplete(ended);
            QuoteXiaoweiCards.Image image;
            QuoteXiaoweiDownload.Result reply;
            synchronized (this) { image = resultImage; reply = resultReply; resultReply = null; }
            if (reply != null) {
                disk = DISK.reserve(QuoteXiaoweiSettings.ID, QuoteXiaoweiProtocol.MAX_IMAGE_BYTES);
                File folder = new File(application.getCacheDir(), "Nice_quote_xiaowei");
                if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Quote result cache unavailable");
                result = File.createTempFile("result_", ".image", folder);
                copy(reply, result);
                if (!available()) return;
                Listener target;
                synchronized (this) { delivered = true; target = listener; }
                if (target != null) target.result(result.getAbsolutePath());
            } else if (image != null && !resultRequested && available()) {
                resultRequested = true;
                resultDownload.request(image.url(), image.fileId(), image.aesKey(), image.fileType(), 0, value -> {
                    synchronized (QuoteXiaoweiBridge.this) { if (!closed && !failed) resultReply = value; }
                    changed();
                });
            }
        } catch (Exception | LinkageError failure) { fail(failure); }
    }

    private void copy(QuoteXiaoweiDownload.Result reply, File target) throws Exception {
        if (!reply.success() || !available()) throw new IOException("Quote image download unavailable");
        // Only target belongs to this operation. The host cache is borrowed and read-only.
        QuoteSourceMedia.copyImage(open, reply.path(), target, this::available);
        if (!available()) throw new IOException("Quote image retired");
    }

    private void workerExited() {
        boolean again;
        synchronized (this) {
            workers--;
            submitted = false;
            again = dirty && !closed && !failed && !delivered;
        }
        if (again) changed();
        else if (closed || !context.isActive()) requestCleanup();
    }

    private void fail(Throwable failure) {
        Listener target;
        synchronized (this) {
            if (closed || failed) return;
            failed = true;
            dirty = false;
            target = listener;
        }
        context.reportCleanup(failure);
        if (target != null) target.error(failure);
    }

    @Override public void checkImage(String value, boolean manual) {
        QuoteXiaoweiStore reader = store;
        if (reader != null && available()) reader.checkImage(value, manual);
    }
    @Override public void presentationChanged(boolean shown) {
        QuoteXiaoweiSession target = session;
        if (target != null) target.presentationChanged(shown);
    }

    private void requestCleanup() {
        try { context.requestCleanup(); }
        catch (RuntimeException failure) { context.reportCleanup(failure); }
    }

    @Override public void close() {
        boolean first;
        synchronized (this) {
            closed = true;
            dirty = false;
            listener = null;
            if (cleaned || constructing) return;
            if (!ControlScheduler.isControlThread()) { requestCleanup(); return; }
            first = !stopping;
            stopping = true;
        }
        if (first) {
            if (sourceDownload != null) sourceDownload.close();
            if (resultDownload != null) resultDownload.close();
        }
        if (store != null) store.close();
        if (session != null) session.close();
        synchronized (this) { if (workers != 0) return; }
        // Child callbacks can report into this bridge while holding their own queue lock.
        // Closed admission makes the worker count monotonic; never acquire child locks under ours.
        if (sourceDownload != null && !sourceDownload.cleanupComplete()
                || resultDownload != null && !resultDownload.cleanupComplete()
                || store != null && !store.cleanupComplete()
                || session != null && !session.cleanupComplete() || !filesUnused.getAsBoolean()) return;
        try {
            if (result != null && result.exists() && !result.delete()) throw new IOException("Quote result cleanup failed");
            result = null;
            if (disk != null) { disk.close(); disk = null; }
            synchronized (this) {
                sourceReply = null;
                resultReply = null;
                resultImage = null;
                input = null;
                prompt = null;
                cleaned = true;
            }
        } catch (Exception | LinkageError failure) { context.reportCleanup(failure); }
    }

    @Override public synchronized boolean cleanupComplete() { return cleaned; }
}
