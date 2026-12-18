package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.os.ResultReceiver;
import android.widget.Toast;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.QuoteXiaoweiSettings;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.xiaowei.QuoteXiaoweiCommand;
import com.nice.mm.core.xiaowei.QuoteXiaoweiOperation;
import com.nice.mm.core.xiaowei.QuoteXiaoweiOperation.State;
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol;
import com.nice.mm.runtime.config.ReceiverTransport;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import com.nice.mm.runtime.host.payment.PaymentTextSender;
import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One command, fixed account and talker, a Nice comparison page, and one manual send. */
public final class QuoteXiaoweiRuntime implements DeferredCleanup {
    interface Bridge extends DeferredCleanup {
        interface Listener {
            default void originalReady() { }
            default void imagePending() { }
            void progress(String message);
            void text(String answer, boolean ended);
            void result(String path);
            void error(Throwable failure);
        }
        void start(String operation, QuoteSourceMedia.Input image, String prompt, Listener listener) throws Exception;
        default void presentationChanged(boolean shown) { }
        default void checkImage(String value, boolean manual) { }
    }
    @FunctionalInterface interface BridgeFactory { Bridge open(BooleanSupplier current) throws Exception; }
    interface Sender extends DeferredCleanup {
        /** dispatch runs immediately before native entry. Completion also signals the end of file use. */
        void send(String account, String talker, String operation, File image, BooleanSupplier current,
                  Runnable dispatch, Consumer<Boolean> completion) throws Exception;
    }
    static final long STATE_BYTES = 256L * 1024;
    private static final String ID = QuoteXiaoweiSettings.ID;
    private static final ResourceBudget GENERATIONS = new ResourceBudget(Map.of(ID, 1L));
    private static final ResourceBudget MAIN = new ResourceBudget(Map.of(ID, 4L));
    private static final ResourceBudget DISK = new ResourceBudget(Map.of(ID, QuoteXiaoweiProtocol.MAX_IMAGE_BYTES));
    private final FeatureContext context;
    private final Application application;
    private final BridgeFactory bridges;
    private final Sender sender;
    private final IBinder.DeathRecipient pageDeath = this::retire;
    private IBinder windowLifetime;
    private volatile boolean answerComplete, imagePending;
    private final AutoCloseable generation;
    private final KeyedCallbacks main;
    private final Handler handler;
    private volatile QuoteSourceMedia.Original downloading;
    private boolean originalPostPending;
    private final Binder session = new Binder();
    private QuoteSourceMedia media;
    private volatile QuoteXiaoweiOperation operation;
    private volatile Bridge bridge;
    private volatile ResultReceiver page;
    private volatile boolean presented;
    private volatile boolean pageStopped, hostResumed;
    private long connection;
    private long originalSent = -1, resultSent = -1;
    private volatile File original, result;
    private volatile long originalBytes, resultBytes;
    private AutoCloseable disk;
    private volatile String question, answer;
    private volatile String message = "正在准备引用内容";
    private volatile boolean closed, cleaned;
    private int workers;
    private final AtomicBoolean cleanupRequested = new AtomicBoolean();
    private boolean reported, installed;
    private final ResultReceiver commands = new ResultReceiver(null) {
        @Override protected void onReceiveResult(int code, Bundle data) { receive(code, data); }
    };

    QuoteXiaoweiRuntime(FeatureContext context, Application application, BridgeFactory bridges, Sender sender) throws Exception {
        this.context = context;
        this.application = application;
        this.bridges = bridges;
        this.sender = sender;
        generation = GENERATIONS.reserve(ID, 1);
        handler = new Handler(Looper.getMainLooper());
        main = new KeyedCallbacks(new KeyedCallbacks.Dispatcher() {
            public boolean enqueue(Runnable action, long delay) { return handler.postDelayed(action, delay); }
            public void remove(Runnable action) { handler.removeCallbacks(action); }
        }, MAIN, ID, 3, this::active, context::report);
    }

    /** Profile and capability admission precede every native metadata lookup and hook. */
    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        context.requireHostCapability(com.nice.mm.core.host.HostCapability.QUOTE_XIAOWEI);
        if (context.hostProfile() != com.nice.mm.core.host.HostProfile.V8080_3220)
            throw new UnsupportedOperationException("Quote image profile unsupported");
        Entry entry = new Entry(context, application);
        context.quoteXiaoweiTurns(child -> {
            QuoteImageSender sender = new QuoteImageSender(child, application);
            QuoteXiaoweiRuntime runtime = new QuoteXiaoweiRuntime(child, application,
                    current -> new QuoteXiaoweiBridge(child, application, current, sender::cleanupComplete), sender);
            runtime.install(entry);
        });
    }

    /** Keep Q0 installed while an old SDK observer, image sender or worker finishes. */
    static final class Entry {
        private final FeatureContext owner;
        private final Application application;
        private volatile QuoteXiaoweiRuntime turn;
        Entry(FeatureContext owner, Application application) {
            this.owner = owner;
            this.application = application;
        }
        void bind(QuoteXiaoweiRuntime next) throws Exception {
            boolean first = turn == null;
            turn = next;
            if (first) owner.modify(next.media.quote, this::intercept);
        }
        private Object intercept(FeatureInvocation call) throws Throwable {
            QuoteXiaoweiRuntime current = turn;
            if (current.active()) return current.quote(call);
            if (!(call.argument(0) instanceof String text) || !QuoteXiaoweiCommand.matches(text)) return call.proceed();
            boolean quoted;
            try { quoted = current.media.hasQuote(call.receiver()); }
            catch (IllegalAccessException | RuntimeException failure) { current.report(failure); return true; }
            if (!quoted) return call.proceed();
            if (owner.isActive()) {
                try {
                    owner.requestCleanup();
                    if (Looper.myLooper() == Looper.getMainLooper())
                        Toast.makeText(application, "上一次引用正在结束，请稍后重新引用", Toast.LENGTH_SHORT).show();
                } catch (RuntimeException failure) { current.report(failure); }
            }
            return true;
        }
    }

    void install(Entry entry) throws Exception {
        HostEnvironment.requireWorker();
        context.own(this);
        context.cache(this).put("runtime", this, STATE_BYTES);
        media = new QuoteSourceMedia(context, application, this);
        context.listen(() -> {
            var lifecycle = new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityResumed(Activity activity) {
                    hostResumed = true;
                    retireHiddenPage();
                }
                @Override public void onActivityPaused(Activity activity) { hostResumed = false; }
                @Override public void onActivityCreated(Activity activity, Bundle state) { }
                @Override public void onActivityStarted(Activity activity) { }
                @Override public void onActivityStopped(Activity activity) { }
                @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
                @Override public void onActivityDestroyed(Activity activity) { }
            };
            application.registerActivityLifecycleCallbacks(lifecycle);
            return () -> application.unregisterActivityLifecycleCallbacks(lifecycle);
        });
        entry.bind(this);
        installed = true;
    }

    private boolean active() { return !closed && context.isActive(); }
    private boolean current(QuoteXiaoweiOperation expected) {
        return active() && operation == expected && expected.snapshot().state() != State.CLOSED && media.currentIdentity();
    }
    private void report(Throwable failure) {
        synchronized (this) { if (reported) return; reported = true; }
        context.reportCleanup(failure);
    }

    private void notice(String hint) {
        main.post("notice", 0, () -> Toast.makeText(application, hint, Toast.LENGTH_SHORT).show());
    }
    private void busy() {
        var current = operation;
        if (current == null) return;
        notice(switch (current.snapshot().state()) {
            case SENDING -> "上一次结果仍在发送，请勿重复操作";
            case READY, SENT, FAILED, CLOSED -> "请先关闭上一次的 Nice 结果弹窗";
            default -> answerComplete ? "请先关闭上一次的 Nice 回答" : "小薇正在处理上一次引用，请稍候";
        });
    }
    private Object quote(FeatureInvocation call) throws Throwable {
        if (!(call.argument(0) instanceof String text) || !QuoteXiaoweiCommand.matches(text)) return call.proceed();
        if (!active()) return true;
        // Without a visible quotation this is an ordinary message, even if it starts with the name.
        boolean quoted;
        try { quoted = media.hasQuote(call.receiver()); }
        catch (IllegalAccessException | RuntimeException failure) { report(failure); return true; }
        if (!quoted) return call.proceed();
        // Preserve the active turn and consume duplicates before the shared quote send.
        if (operation != null) { busy(); return true; }
        String prompt = QuoteXiaoweiCommand.prompt(text, QuoteXiaoweiProtocol.MAX_PROMPT_CHARS);
        if (prompt == null) { notice("请在“小薇”后输入空格和有效指令，最多 2048 字"); return true; }
        QuoteXiaoweiOperation.Source source = null;
        try { source = media.capture(call.receiver()); }
        catch (Exception | LinkageError failure) { report(failure); }
        if (source == null) {
            if (!media.currentIdentity()) retire();
            else notice("请在当前聊天中重新引用他人发来的普通文字或图片");
            return true;
        }
        QuoteXiaoweiOperation next;
        synchronized (this) {
            if (operation != null || !active()) { busy(); return true; }
            next = new QuoteXiaoweiOperation(UUID.randomUUID().toString(), media.account(), source, prompt);
            operation = next;
        }
        call.argument(0, QuoteXiaoweiCommand.TOKEN + prompt);
        Object consumed;
        try { consumed = call.proceed(); }
        catch (Throwable hostFailure) {
            next.fail();
            message = "引用发送结果未确认，请检查原会话";
            show(next);
            throw hostFailure;
        }
        if (!Boolean.TRUE.equals(consumed)) {
            next.fail();
            message = "引用内容已失效，请重新引用";
            show(next);
            return true;
        }
        show(next);
        if (!submit(() -> prepare(next, null))) fail(next, "引用内容准备繁忙，请关闭弹窗后重试");
        return true;
    }

    private void show(QuoteXiaoweiOperation expected) {
        if (!main.post("open", 0, () -> {
            if (!current(expected)) return;
            try {
                Intent intent = new Intent().setClassName("com.nice.mm", "com.nice.mm.QuoteXiaoweiActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(QuoteXiaoweiProtocol.EXTRA, ReceiverTransport.remote(commands))
                        .putExtra(QuoteXiaoweiProtocol.VERSION_KEY, QuoteXiaoweiProtocol.VERSION)
                        .putExtra(QuoteXiaoweiProtocol.OPERATION, expected.id());
                Bundle extras = new Bundle();
                extras.putBinder("com.nice.mm.HOST_SESSION", session);
                intent.putExtras(extras);
                MonetUiTheme.attach(intent);
                if (!main.post("connect", QuoteXiaoweiProtocol.CONNECT_TIMEOUT_MS, () -> {
                    if (operation == expected && page == null) retire();
                })) { retire(); return; }
                application.startActivity(intent);
            } catch (Exception | LinkageError failure) { report(failure); retire(); }
        })) { report(new RejectedExecutionException("Quote page queue unavailable")); retire(); }
    }

    private void prepare(QuoteXiaoweiOperation expected, QuoteSourceMedia.Original completed) {
        try {
            if (!current(expected) || expected.snapshot().state() != State.PREPARING) return;
            media.requireCurrent();
            if (!expected.source().text() && completed == null) {
                disk = DISK.reserve(ID, QuoteXiaoweiProtocol.MAX_IMAGE_BYTES);
                File folder = new File(application.getCacheDir(), "Nice_quote_xiaowei");
                if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Quote cache unavailable");
                original = File.createTempFile("quote_", ".image", folder);
            }
            QuoteSourceMedia.Input input = media.prepare(expected.source(), original,
                    () -> current(expected) && expected.snapshot().state() == State.PREPARING, completed);
            if (input.download() != null) {
                if (!current(expected) || expected.snapshot().state() != State.PREPARING) return;
                downloading = input.download();
                message = "正在通过微信自动下载原图…";
                deliver(expected, false);
                if (!postOriginal(input.download(), expected)) fail(expected, "微信图片下载队列暂不可用，请稍后重试");
                return;
            }
            if (input.text()) question = input.quotedText();
            else originalBytes = original.length();
            if (!current(expected)) return;
            // Keep a failed operation visible to CONNECT, but stop further image work immediately.
            bridge = bridges.open(() -> current(expected) && switch (expected.snapshot().state()) {
                case PREPARING, PROCESSING, READY -> true;
                default -> false;
            });
            if (!current(expected)) { bridge.close(); return; }
            if (!expected.processing()) return;
            message = input.text() ? "正在准备提问" : originalBytes > 0 ? "小薇正在处理图片" : "正在获取引用图片";
            deliver(expected, true);
            bridge.start(expected.id(), input, expected.prompt(), new Bridge.Listener() {
                public void originalReady() {
                    if (!current(expected) || expected.snapshot().state() != State.PROCESSING) {
                        requestCleanupIfRetired();
                        return;
                    }
                    // The bridge calls this only after copying and validating on its admitted worker.
                    try {
                        media.requireCurrent();
                        QuoteSourceMedia.validate(original);
                        originalBytes = original.length();
                        message = "小薇正在处理图片";
                        deliver(expected, true);
                    } catch (Exception | LinkageError failure) {
                        report(failure);
                        fail(expected, imageHint(failure, "引用原图不可用，请关闭弹窗后重试"));
                    }
                }
                public void imagePending() {
                    synchronized (QuoteXiaoweiRuntime.this) {
                        if (closed || operation != expected || imagePending || !expected.reviseAnswer()) return;
                        imagePending = true;
                        answer = "";
                        answerComplete = false;
                        message = "已找到结果图，正在下载并校验…";
                    }
                    deliver(expected, false);
                }
                public void progress(String text) { publishProgress(expected, text); }
                public void text(String value, boolean ended) {
                    if (!current(expected) || value == null || value.isBlank()) return;
                    if (value.length() > QuoteXiaoweiProtocol.MAX_ANSWER_CHARS) {
                        fail(expected, "小薇回答过长，无法完整显示");
                        return;
                    }
                    synchronized (QuoteXiaoweiRuntime.this) {
                        if (closed || operation != expected || imagePending || !expected.reviseAnswer()) return;
                        answer = value;
                        answerComplete = ended;
                        message = ended ? "小薇已结束文字生成" : expected.source().text()
                                ? "已收到回答，后续内容会继续更新" : "文字可能继续更新，改图请等待图片预览";
                    }
                    deliver(expected, false);
                }
                public void result(String path) {
                    if (!current(expected) || expected.snapshot().state() != State.PROCESSING) {
                        requestCleanupIfRetired();
                        return;
                    }
                    if (!submit(() -> prepared(expected, path))) fail(expected, "结果准备繁忙，请关闭弹窗后重试");
                }
                public void error(Throwable failure) {
                    synchronized (QuoteXiaoweiRuntime.this) {
                        if (closed || operation != expected || expected.snapshot().state() != State.PROCESSING
                                || !expected.fail()) return;
                        message = imageHint(failure, "问小薇未能完成本次请求，请关闭弹窗后重试");
                    }
                    deliver(expected, false);
                    retireHiddenPage();
                    requestCleanupIfRetired();
                }
            });
            bridge.presentationChanged(presented);
        } catch (Exception | LinkageError failure) {
            report(failure);
            fail(expected, imageHint(failure, "引用内容或小薇服务不可用，请关闭弹窗后重试"));
        }
    }

    // The gallery queue is main-thread owned. At most one registration or detach can be pending.
    // Both share the existing four permits with open/connect/notice and keep cleanup charged.
    private boolean postOriginal(QuoteSourceMedia.Original request, QuoteXiaoweiOperation expected) {
        AutoCloseable permit;
        try { permit = MAIN.reserve(ID, 1); }
        catch (RejectedExecutionException full) { report(full); return false; }
        // The gallery may report completion inside add(). Leave the worker slot available for re-read.
        synchronized (this) { originalPostPending = true; }
        try {
            if (handler.post(() -> {
                try {
                    if (expected == null) request.detach();
                    else if (current(expected) && expected.snapshot().state() == State.PREPARING) request.start(success -> {
                        if (!current(expected) || expected.snapshot().state() != State.PREPARING) {
                            requestCleanupIfRetired();
                            return;
                        }
                        if (!success) fail(expected, "微信未能下载原图，请检查网络或图片是否过期");
                        else if (!submit(() -> prepare(expected, request)))
                            fail(expected, "原图读取队列暂忙，请稍后重试");
                    });
                } catch (Exception | LinkageError failure) {
                    report(failure);
                    if (expected != null) fail(expected, "无法启动微信原图下载，请稍后重试");
                } finally {
                    originalPostExited(permit);
                    if (expected != null || !request.attached()) requestCleanupIfRetired();
                }
            })) return true;
        } catch (RuntimeException failure) { report(failure); }
        originalPostExited(permit);
        return false;
    }
    private void originalPostExited(AutoCloseable permit) {
        try { permit.close(); } catch (Exception failure) { report(failure); }
        synchronized (this) { originalPostPending = false; }
    }

    private void publishProgress(QuoteXiaoweiOperation expected, String text) {
        if (text == null || text.isBlank() || text.length() > QuoteXiaoweiProtocol.MAX_MESSAGE_CHARS
                || !current(expected) || expected.snapshot().state() != State.PROCESSING) return;
        synchronized (this) {
            if (operation != expected || closed || answer != null || message.equals(text)
                    || expected.snapshot().state() != State.PROCESSING) return;
            message = text;
        }
        deliver(expected, false);
    }

    private static String imageHint(Throwable failure, String fallback) {
        // Never send a host exception message or file path to the page.
        return failure instanceof QuoteSourceMedia.ImageFailure image ? image.hint : fallback;
    }

    private void prepared(QuoteXiaoweiOperation expected, String path) {
        try {
            if (!current(expected) || expected.snapshot().state() != State.PROCESSING
                    || path == null || path.length() > 4096) return;
            media.requireCurrent();
            File image = new File(path);
            QuoteSourceMedia.validate(image);
            synchronized (this) {
                if (!current(expected) || expected.snapshot().state() != State.PROCESSING) return;
                // The first streamed fragment may precede the image marker. Explicitly clear it on the page.
                if (!expected.source().text()) {
                    answer = "";
                    answerComplete = false;
                }
                result = image;
                resultBytes = image.length();
                if (!expected.ready()) return;
            }
            message = expected.source().text() ? "已收到结果图片，确认后可发送到原会话"
                    : "改图已完成，确认对比后可发送到原会话";
            deliver(expected, true);
        } catch (Exception | LinkageError failure) {
            report(failure);
            fail(expected, imageHint(failure, "改图结果不可用，请关闭弹窗后重试"));
        }
    }

    // A stopped translucent task can stay alive when the user opens WeChat again.
    // Either cross-process notification may arrive first. A pause alone is not a dismissal.
    private void retireHiddenPage() {
        if (!pageStopped || !hostResumed || !active()) return;
        synchronized (this) {
            if (closed || !pageStopped || !hostResumed || page == null || operation == null
                    || operation.snapshot().state() == State.SENDING) return;
            closed = true;
        }
        retire();
    }
    // The Nice process may be frozen with its own timer. Bound an unanswered host request too.
    private void expireSilentTurn(QuoteXiaoweiOperation expected) {
        synchronized (this) {
            if (closed || operation != expected || answerComplete) return;
            State state = expected.snapshot().state();
            if ((state != State.PREPARING && state != State.PROCESSING) || !expected.fail()) return;
            message = imagePending ? "结果图下载超时，本次未发送"
                    : answer != null ? "未收到完整结果，本次未发送"
                    : "等待小薇超过 5 分钟，已结束本次请求，未自动重发";
        }
        deliver(expected, false);
        retire();
    }
    private void receive(int code, Bundle data) {
        QuoteXiaoweiOperation expected = operation;
        if (data == null || expected == null) return;
        try {
            if (!expected.id().equals(data.getString(QuoteXiaoweiProtocol.OPERATION))) return;
            if (code == QuoteXiaoweiProtocol.CLOSE) { retire(); return; }
            if (!current(expected)) { retire(); return; }
            if (data.getInt(QuoteXiaoweiProtocol.VERSION_KEY, 0) != QuoteXiaoweiProtocol.VERSION) return;
            if (code == QuoteXiaoweiProtocol.CONNECT) {
                Object receiver = data.getParcelable(QuoteXiaoweiProtocol.REPLY);
                if (!(receiver instanceof ResultReceiver connected)) return;
                IBinder token = data.getBinder(QuoteXiaoweiProtocol.WINDOW);
                synchronized (this) {
                    if (closed || operation != expected || page != null) return;
                    if (token != null) token.linkToDeath(pageDeath, 0);
                    windowLifetime = token;
                    page = connected;
                    connection++;
                }
                // Reuse the connection slot. The deadline never moves when progress changes.
                if (!main.post("connect", QuoteXiaoweiProtocol.PROCESSING_TIMEOUT_MS, () -> expireSilentTurn(expected))) {
                    retire();
                    return;
                }
                if (!submit(() -> deliver(expected, true))) fail(expected, "会话暂忙，请关闭弹窗后重试");
            } else if (code == QuoteXiaoweiProtocol.PRESENTATION && page != null) {
                int visible = data.getInt(QuoteXiaoweiProtocol.VISIBLE, -1);
                if (visible != 0 && visible != 1) return;
                presented = visible == 1;
                pageStopped = !presented;
                Bridge current = bridge;
                if (current != null) current.presentationChanged(presented);
                if (!presented) retireHiddenPage();
            } else if ((code == QuoteXiaoweiProtocol.ANSWER_DRAWN || code == QuoteXiaoweiProtocol.CHECK_IMAGE)
                    && page != null && !expected.source().text()) {
                String shown;
                synchronized (this) {
                    if (closed || answerComplete || imagePending || expected.snapshot().state() != State.PROCESSING
                            || data.getInt(QuoteXiaoweiProtocol.REVISION, -1) != expected.snapshot().revision()) return;
                    shown = answer;
                }
                Bridge current = bridge;
                if (current != null && shown != null) current.checkImage(shown, code == QuoteXiaoweiProtocol.CHECK_IMAGE);
            } else if (code == QuoteXiaoweiProtocol.SEND && page != null) {
                int revision = data.getInt(QuoteXiaoweiProtocol.REVISION, -1);
                int kind = data.getInt(QuoteXiaoweiProtocol.TEXT_REPLY, 0);
                String selected;
                synchronized (this) {
                    if (closed || operation != expected) return;
                    if (kind == 1) {
                        if (!offersText(expected) || !expected.beginTextSend(expected.id(), revision, media.account())) return;
                        selected = answer;
                    } else {
                        if (kind != 0 || result == null || !expected.beginSend(expected.id(), revision, media.account())) return;
                        selected = null;
                    }
                    message = "正在发送到原会话，请勿重复操作";
                }
                if (!submit(() -> send(expected, selected))) fail(expected, "发送准备繁忙，请先检查原会话");
            }
        } catch (RemoteException deadPage) { retire(); }
        catch (RuntimeException failure) { report(failure); }
    }
    // Picture analysis has no headless answer_complete. The user explicitly chooses the displayed
    // revision while the image reader remains live. Never forward an internal generated-file link.
    private boolean offersText(QuoteXiaoweiOperation expected) {
        return expected.snapshot().state() == State.PROCESSING && !imagePending && result == null
                && (!expected.source().text() || answerComplete) && answer != null && !answer.isBlank()
                && !answer.contains("://wxapp.tc.qq.com/");
    }
    private void sent(QuoteXiaoweiOperation expected, boolean accepted) {
        if (current(expected)) {
            if (accepted && expected.sent()) message = "已交给微信，请在原会话确认发送状态";
            else if (expected.fail()) message = "发送结果未确认，请在原会话检查，勿重复发送";
            else return;
            deliver(expected, false);
        }
        retireHiddenPage();
        requestCleanupIfRetired();
    }
    private void send(QuoteXiaoweiOperation expected, String selected) {
        try {
            if (!current(expected)) return;
            media.requireCurrent();
            if (selected != null) {
                PaymentTextSender text = new PaymentTextSender(context, context.hostProfile().versionCode(),
                        application.getClassLoader());
                deliver(expected, false);
                media.requireCurrent();
                if (!current(expected) || !expected.dispatch()) return;
                sent(expected, text.sendText(expected.source().talker(), selected,
                        () -> current(expected) && expected.snapshot().state() == State.SENDING));
                return;
            }
            File image = result;
            if (image == null) throw new IOException("Quote result unavailable");
            QuoteSourceMedia.validate(image);
            deliver(expected, false);
            sender.send(expected.account(), expected.source().talker(), expected.id(), image,
                    () -> current(expected) && expected.snapshot().state() == State.SENDING,
                    () -> { if (!current(expected) || !expected.dispatch()) throw new RejectedExecutionException("Quote dispatch retired"); },
                    accepted -> sent(expected, accepted));
        } catch (Exception | LinkageError failure) {
            report(failure);
            fail(expected, expected.snapshot().attempted() ? "发送结果未确认，请在原会话检查，勿重复发送"
                    : "发送前检查未通过，请关闭弹窗后重新引用");
        }
    }

    private void fail(QuoteXiaoweiOperation expected, String text) {
        if (!current(expected) || !expected.fail()) return;
        message = text;
        deliver(expected, false);
        // Send preparation can fail before the native completion callback takes ownership.
        retireHiddenPage();
    }

    private void deliver(QuoteXiaoweiOperation expected, boolean includeMedia) {
        ResultReceiver receiver;
        boolean sourceMedia = false, resultMedia = false;
        QuoteXiaoweiOperation.Snapshot snapshot;
        String body, hint;
        boolean ended, textReply;
        synchronized (this) {
            receiver = page;
            snapshot = expected.snapshot();
            body = answer;
            hint = message;
            ended = answerComplete;
            textReply = offersText(expected);
            if (includeMedia && current(expected)) {
                sourceMedia = originalBytes > 0 && originalSent != connection;
                resultMedia = resultBytes > 0 && resultSent != connection;
                if (sourceMedia) originalSent = connection;
                if (resultMedia) resultSent = connection;
            }
        }
        if (receiver == null || operation != expected) return;
        Bundle state = new Bundle();
        state.putInt(QuoteXiaoweiProtocol.VERSION_KEY, QuoteXiaoweiProtocol.VERSION);
        state.putString(QuoteXiaoweiProtocol.OPERATION, expected.id());
        state.putInt(QuoteXiaoweiProtocol.REVISION, snapshot.revision());
        state.putInt(QuoteXiaoweiProtocol.STATUS, snapshot.state().ordinal());
        state.putString(QuoteXiaoweiProtocol.MESSAGE, hint);
        state.putString(QuoteXiaoweiProtocol.PROMPT, expected.prompt());
        state.putInt(QuoteXiaoweiProtocol.TEXT_SOURCE, expected.source().text() ? 1 : 0);
        if (question != null) state.putString(QuoteXiaoweiProtocol.QUESTION, question);
        if (body != null) state.putString(QuoteXiaoweiProtocol.ANSWER, body);
        if (textReply) state.putInt(QuoteXiaoweiProtocol.TEXT_REPLY, 1);
        if (ended) state.putInt(QuoteXiaoweiProtocol.ANSWER_COMPLETE, 1);
        ParcelFileDescriptor source = null, output = null;
        try {
            if (includeMedia && current(expected)) {
                HostEnvironment.requireWorker();
                if (sourceMedia && original != null) {
                    source = ParcelFileDescriptor.open(original, ParcelFileDescriptor.MODE_READ_ONLY);
                    state.putParcelable(QuoteXiaoweiProtocol.ORIGINAL, source);
                    state.putLong(QuoteXiaoweiProtocol.ORIGINAL_BYTES, originalBytes);
                }
                if (resultMedia && result != null) {
                    output = ParcelFileDescriptor.open(result, ParcelFileDescriptor.MODE_READ_ONLY);
                    state.putParcelable(QuoteXiaoweiProtocol.RESULT, output);
                    state.putLong(QuoteXiaoweiProtocol.RESULT_BYTES, resultBytes);
                }
            }
            receiver.send(QuoteXiaoweiProtocol.STATE, state);
        } catch (Exception | LinkageError failure) { report(failure); }
        finally {
            try { if (source != null) source.close(); } catch (IOException failure) { report(failure); }
            try { if (output != null) output.close(); } catch (IOException failure) { report(failure); }
        }
    }

    private boolean submit(Runnable action) {
        synchronized (this) {
            if (!active() || workers >= 2) return false;
            workers++;
        }
        try {
            context.submit(action, () -> {
                synchronized (QuoteXiaoweiRuntime.this) { workers--; }
                requestCleanupIfRetired();
            });
            return true;
        } catch (RuntimeException failure) {
            synchronized (this) { workers--; }
            report(failure);
            requestCleanupIfRetired();
            return false;
        }
    }

    private void retire() {
        close();
        if (context.isActive()) context.requestReinstallation();
    }

    @Override public void close() {
        QuoteXiaoweiOperation expected;
        synchronized (this) { closed = true; expected = operation; }
        if (expected != null && expected.close()) {
            message = "本次引用问小薇已关闭";
            deliver(expected, false);
        }
        IBinder token;
        synchronized (this) {
            token = windowLifetime;
            windowLifetime = null;
            page = null;
            question = null;
            answer = null;
        }
        if (token != null) {
            try { token.unlinkToDeath(pageDeath, 0); }
            catch (RuntimeException failure) { report(failure); }
        }
        main.close();
        if (!ControlScheduler.isControlThread()) { requestCleanupIfRetired(); return; }
        cleanupRequested.set(false);
        // A native sender may still be reading the generated file after the page/feature closed.
        try { sender.close(); } catch (Exception failure) { report(failure); }
        completeCleanup();
    }

    private void closeBridgeIfUnused() {
        Bridge current = bridge;
        if (current != null && sender.cleanupComplete()) {
            try { current.close(); } catch (Exception failure) { report(failure); }
        }
    }

    private void requestCleanupIfRetired() {
        if (!closed && media != null && !media.currentIdentity()) { retire(); return; }
        if (closed && !cleaned && cleanupRequested.compareAndSet(false, true)) {
            try { context.requestCleanup(); }
            catch (RuntimeException failure) { cleanupRequested.set(false); report(failure); }
        }
    }

    private void completeCleanup() {
        synchronized (this) {
            if (!closed || cleaned || workers != 0 || originalPostPending) return;
        }
        QuoteSourceMedia.Original request = downloading;
        if (request != null && request.attached()) {
            if (!postOriginal(request, null)) report(new RejectedExecutionException("Quote image detach unavailable"));
            return;
        }
        downloading = null;
        closeBridgeIfUnused();
        Bridge current = bridge;
        if (!sender.cleanupComplete() || current != null && !current.cleanupComplete()) return;
        try {
            File source = original;
            if (source != null && source.exists() && !source.delete()) throw new IOException("Quote source cleanup failed");
            original = null;
            result = null; // The bridge owns and releases its generated file.
            if (disk != null) { disk.close(); disk = null; }
            generation.close();
            operation = null;
            bridge = null;
            cleaned = true;
            // The directory lease and deferred caches precede this owner in LIFO cleanup.
            // Also release an idle, disabled owner. Never loop on an installation failure.
            if (installed) context.requestCleanup();
        } catch (Exception | LinkageError failure) { report(failure); }
    }

    @Override public boolean cleanupComplete() {
        return cleaned && main.outstandingCount() == 0;
    }
}
