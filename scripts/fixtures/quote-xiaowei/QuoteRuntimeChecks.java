package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import com.tencent.mm.modelbase.s1;
import android.os.Bundle;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.os.ResultReceiver;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Real operation owner; UI Binder, media storage, and native bridge are explicit JVM doubles. */
public final class QuoteRuntimeChecks {
    private static int assertions;
    private static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }
    private static final class Bridge implements QuoteXiaoweiRuntime.Bridge {
        Listener listener;
        BooleanSupplier current;
        QuoteSourceMedia.Input input;
        String prompt, operation;
        boolean closed;
        int starts, presentations;
        boolean shown;
        public void start(String op, QuoteSourceMedia.Input media, String text, Listener callback) {
            operation = op; input = media; prompt = text; listener = callback; starts++;
        }
        public void close() { closed = true; }
        public void presentationChanged(boolean visible) { shown = visible; presentations++; }
        public boolean cleanupComplete() { return closed; }
    }
    private static final class Sender implements QuoteXiaoweiRuntime.Sender {
        String account, talker, operation;
        File file;
        Consumer<Boolean> completion;
        boolean closed, pending;
        int sends;
        public void send(String a, String t, String o, File f, BooleanSupplier current, Runnable dispatch, Consumer<Boolean> reply) {
            if (!current.getAsBoolean()) throw new AssertionError("Stale send entered");
            dispatch.run(); account = a; talker = t; operation = o; file = f;
            completion = reply; pending = true; sends++;
        }
        void finish(boolean success) { pending = false; completion.accept(success); }
        public void close() { closed = true; }
        public boolean cleanupComplete() { return closed && !pending; }
    }
    private static final class Page extends ResultReceiver {
        final List<Bundle> states = new ArrayList<>();
        int source, result;
        Page() { super(null); }
        @Override protected void onReceiveResult(int code, Bundle data) {
            check(code == QuoteXiaoweiProtocol.STATE, "Only state messages enter the page");
            states.add(data);
            if (data.getParcelable(QuoteXiaoweiProtocol.ORIGINAL) instanceof ParcelFileDescriptor pfd) {
                check(data.getLong(QuoteXiaoweiProtocol.ORIGINAL_BYTES) == pfd.file.length(), "Accurate source PFD bytes"); source++;
            }
            if (data.getParcelable(QuoteXiaoweiProtocol.RESULT) instanceof ParcelFileDescriptor pfd) {
                check(data.getLong(QuoteXiaoweiProtocol.RESULT_BYTES) == pfd.file.length(), "Accurate result PFD bytes"); result++;
            }
        }
        Bundle last() { return states.get(states.size() - 1); }
    }
    private static final class Call implements FeatureInvocation {
        final Object[] arguments;
        int calls;
        boolean consumed = true;
        Runnable firstArgument;
        Call(String text) { arguments = new Object[]{text, null, null}; }
        public Object receiver() { return this; }
        public Object argument(int i) {
            if (i == 0 && firstArgument != null) {
                Runnable entered = firstArgument; firstArgument = null; entered.run();
            }
            return arguments[i];
        }
        public int argumentCount() { return arguments.length; }
        public void argument(int i, Object value) { arguments[i] = value; }
        public Object proceed() { calls++; return consumed; }
        public Object proceedWith(Object receiver, Object[] args) { throw new AssertionError(); }
    }
    private static Bundle request(String op) {
        Bundle data = new Bundle(); data.putString(QuoteXiaoweiProtocol.OPERATION, op);
        data.putInt(QuoteXiaoweiProtocol.VERSION_KEY, QuoteXiaoweiProtocol.VERSION); return data;
    }
    private static void controlClose(QuoteXiaoweiRuntime runtime) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        try (ControlScheduler control = new ControlScheduler(1, () -> { }, failure -> { throw new AssertionError(failure); })) {
            control.submit(null, () -> { try { runtime.close(); } finally { done.countDown(); } });
            check(done.await(3, TimeUnit.SECONDS), "Control cleanup completes without another private executor");
        }
    }

    private static void imageFailures() throws Throwable {
        for (String stage : List.of("prepare", "conversion", "host", "originalReady", "lateOriginalReady")) {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, current -> { bridge.current = current; return bridge; }, sender);
            runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            QuoteSourceMedia.failPrepare = stage.equals("prepare");
            context.interceptor.invoke(new Call("小薇 改色")); Handler.drain(); context.flush();
            QuoteSourceMedia.failPrepare = false;
            String operation = app.launched.extras.getString(QuoteXiaoweiProtocol.OPERATION);
            ResultReceiver commands = (ResultReceiver) app.launched.extras.getParcelable(QuoteXiaoweiProtocol.EXTRA);
            Page page = new Page(); Bundle connect = request(operation); connect.putParcelable(QuoteXiaoweiProtocol.REPLY, page);
            commands.send(QuoteXiaoweiProtocol.CONNECT, connect); context.flush();
            String expected;
            switch (stage) {
                case "prepare" -> {
                    check(bridge.starts == 0 && page.source == 0, "A local failure before CONNECT never exposes the file or opens a request");
                    expected = "无法识别图片格式";
                }
                case "conversion" -> {
                    bridge.listener.error(new QuoteSourceMedia.ImageFailure("微信图片格式转换失败"));
                    expected = "微信图片格式转换失败";
                }
                case "originalReady" -> {
                    java.nio.file.Files.delete(new File(bridge.input.localImage()).toPath());
                    bridge.listener.originalReady();
                    expected = "引用原图不可用，请关闭弹窗后重试";
                }
                case "lateOriginalReady" -> {
                    bridge.listener.error(new QuoteSourceMedia.ImageFailure("wxgf 转换失败"));
                    context.flush();
                    int before = page.source;
                    bridge.listener.originalReady();
                    context.flush();
                    check(page.source == before && page.last().getInt(QuoteXiaoweiProtocol.STATUS, -1)
                            == QuoteXiaoweiProtocol.FAILED, "Late source-ready callback cannot revive failed UI state");
                    expected = "wxgf 转换失败";
                }
                default -> {
                    bridge.listener.error(new java.io.IOException("private host message and /cache/example.image"));
                    expected = "问小薇未能完成本次请求，请关闭弹窗后重试";
                }
            }
            check(page.last().getInt(QuoteXiaoweiProtocol.STATUS, -1) == QuoteXiaoweiProtocol.FAILED
                    && expected.equals(page.last().getString(QuoteXiaoweiProtocol.MESSAGE)), "Only the safe hint reaches the page: " + stage);
            check(bridge.current == null || !bridge.current.getAsBoolean(), "Failure stops bridge work before the page's CLOSE receipt");
            commands.send(QuoteXiaoweiProtocol.SEND, request(operation)); context.flush();
            check(page.result == 0 && sender.sends == 0, "Failed operation never publishes or sends an edited image");
            commands.send(QuoteXiaoweiProtocol.CLOSE, request(operation)); controlClose(runtime);
            check(runtime.cleanupComplete(), "Image failure releases the generation and file reservation");
        }
    }

    private static void galleryDownloads() throws Throwable {
        for (String stage : List.of("success", "immediate", "failed", "beforeStart", "close", "retryDetach", "account")) {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender);
            runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            var request = QuoteSourceMedia.pending = new QuoteSourceMedia.Original();
            request.immediate = stage.equals("immediate");
            context.interceptor.invoke(new Call("小薇 改色")); Handler.drain(); context.flush();
            String id = app.launched.extras.getString(QuoteXiaoweiProtocol.OPERATION);
            ResultReceiver commands = (ResultReceiver) app.launched.extras.getParcelable(QuoteXiaoweiProtocol.EXTRA);
            Page page = new Page(); Bundle connect = request(id); connect.putParcelable(QuoteXiaoweiProtocol.REPLY, page);
            commands.send(QuoteXiaoweiProtocol.CONNECT, connect);
            check(bridge.starts == 0 && request.starts == 0, "Worker never touches the gallery queue or starts upload first");
            if (stage.equals("beforeStart")) {
                commands.send(QuoteXiaoweiProtocol.CLOSE, request(id)); controlClose(runtime);
                check(!runtime.cleanupComplete(), "Posted start remains charged until it exits");
            }
            Handler.drain(); context.flush();
            if (stage.equals("beforeStart")) {
                check(request.starts == 0 && bridge.starts == 0, "A retired registration cannot start");
            } else {
                check(request.starts == 1, "Single gallery registration");
                if (!request.immediate) check(page.source == 0 && page.last().getString(QuoteXiaoweiProtocol.MESSAGE)
                        .contains("自动下载原图"), "Panel reports gallery download without exposing an empty file");
                if (stage.equals("success")) request.finish(true);
                if (stage.equals("failed")) request.finish(false);
                if (stage.equals("account")) { QuoteSourceMedia.current = false; request.finish(true); }
                context.flush();
                boolean success = request.immediate || stage.equals("success");
                check(bridge.starts == (success ? 1 : 0) && request.reads == bridge.starts, "Only successful current completion re-reads once");
                if (success) check(page.source == 1 && new File(bridge.input.localImage()).length() == 3, "Preview and upload share the prepared file");
                if (stage.equals("failed")) check(page.last().getInt(QuoteXiaoweiProtocol.STATUS, -1) == QuoteXiaoweiProtocol.FAILED,
                        "A rejected download reports failure without upload");
                commands.send(QuoteXiaoweiProtocol.CLOSE, request(id));
                if (request.attached()) {
                    request.failDetach = stage.equals("retryDetach");
                    controlClose(runtime); controlClose(runtime);
                    check(!runtime.cleanupComplete(), "Retain generation until gallery detaches");
                    Handler.drain();
                    if (request.failDetach) {
                        check(!runtime.cleanupComplete() && request.attached(), "Detach failure stays charged");
                        request.failDetach = false; controlClose(runtime); Handler.drain();
                    }
                    check(!request.attached() && request.removals == (stage.equals("retryDetach") ? 2 : 1), "One detach at a time");
                    request.finish(true); context.flush();
                    check(bridge.starts == 0 && request.reads == 0, "Late gallery success is inert");
                }
            }
            controlClose(runtime);
            check(runtime.cleanupComplete() && sender.sends == 0, "Closing always releases gallery ownership without sending");
            QuoteSourceMedia.pending = null; QuoteSourceMedia.current = true;
        }
    }

    private static void returnToChat() throws Throwable {
        var app = new Application();
        var host = new android.app.Activity();
        var rejected = new FeatureContext();
        rejected.refuseListener = true;
        var partial = new QuoteXiaoweiRuntime(rejected, app, ignored -> new Bridge(), new Sender());
        try { partial.install(new QuoteXiaoweiRuntime.Entry(rejected, app)); throw new AssertionError("Expected registration refusal"); }
        catch (java.util.concurrent.RejectedExecutionException expected) {
            check(app.lifecycle == null && rejected.interceptor == null, "Refused owner leaves no registration or hook");
        }
        controlClose(partial);
        for (int cycle = 0; cycle < 20; cycle++) {
            var context = new FeatureContext(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender);
            runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            var lifecycle = app.lifecycle;
            Call command = new Call("小薇 把背景去掉");
            context.interceptor.invoke(command); Handler.drain(); context.flush();
            ResultReceiver commands = (ResultReceiver) app.launched.extras.getParcelable(QuoteXiaoweiProtocol.EXTRA);
            Page page = new Page(); Bundle connect = request(bridge.operation); connect.putParcelable(QuoteXiaoweiProtocol.REPLY, page);
            commands.send(QuoteXiaoweiProtocol.CONNECT, connect); context.flush();
            Bundle visible = request(bridge.operation); visible.putInt(QuoteXiaoweiProtocol.VISIBLE, 1);
            Bundle hidden = request(bridge.operation); hidden.putInt(QuoteXiaoweiProtocol.VISIBLE, 0);
            commands.send(QuoteXiaoweiProtocol.PRESENTATION, visible);
            Handler.expire(QuoteXiaoweiProtocol.CONNECT_TIMEOUT_MS);
            check(context.active && command.calls == 1 && bridge.starts == 1, "One connected request per generation");
            check(command.argument(0).equals("小薇把背景去掉") && bridge.prompt.equals("把背景去掉"),
                    "Only the assistant receives the bare instruction");
            switch (cycle % 4) {
                case 0 -> {
                    commands.send(QuoteXiaoweiProtocol.PRESENTATION, hidden);
                    check(context.active, "Home without a host return retains the request");
                    lifecycle.onActivityResumed(host);
                }
                case 1 -> {
                    lifecycle.onActivityResumed(host);
                    check(context.active, "A visible Nice window still owns the operation");
                    commands.send(QuoteXiaoweiProtocol.PRESENTATION, hidden);
                }
                case 2 -> {
                    bridge.listener.progress("progress");
                    Handler.expire(QuoteXiaoweiProtocol.PROCESSING_TIMEOUT_MS);
                    check(page.states.stream().anyMatch(state -> state.getInt(QuoteXiaoweiProtocol.STATUS,-1) == QuoteXiaoweiProtocol.FAILED),
                            "A frozen page cannot leave an unanswered turn running forever");
                }
                default -> {
                    commands.send(QuoteXiaoweiProtocol.PRESENTATION, hidden);
                    commands.send(QuoteXiaoweiProtocol.PRESENTATION, visible);
                    lifecycle.onActivityResumed(host); lifecycle.onActivityPaused(host);
                    bridge.listener.text("reply", true); bridge.listener.progress("stale"); Handler.expire();
                    check(context.active && !"stale".equals(page.last().getString(QuoteXiaoweiProtocol.MESSAGE)),
                            "Returning to Nice preserves the reply over timeout and late progress");
                    commands.send(QuoteXiaoweiProtocol.CLOSE, request(bridge.operation));
                }
            }
            check(!context.active && page.last().getInt(QuoteXiaoweiProtocol.STATUS, -1) == QuoteXiaoweiProtocol.CLOSED,
                    "Disconnected host turn stops before next quote");
            int delivered = page.states.size(); bridge.listener.text("late", false); lifecycle.onActivityResumed(host);
            check(delivered == page.states.size() && sender.sends == 0 && bridge.starts == 1, "No replay or ghost result");
            if (cycle == 0) {
                app.detachFailure = true;
                try { context.releaseListener(); throw new AssertionError("Expected failed unregister"); }
                catch (IllegalStateException expected) { check(app.lifecycle == lifecycle, "Retain listener for cleanup retry"); }
                app.detachFailure = false;
            }
            context.releaseListener(); controlClose(runtime);
            check(runtime.cleanupComplete() && bridge.closed && app.lifecycle == null, "Full release before next quote");
        }
    }
    private static void hiddenSendCompletion() throws Throwable {
        for (String outcome : List.of("preflight", "rejected", "sent")) {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender);
            runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            context.interceptor.invoke(new Call("小薇 把背景去掉")); Handler.drain(); context.flush();
            ResultReceiver commands = (ResultReceiver) app.launched.extras.getParcelable(QuoteXiaoweiProtocol.EXTRA);
            Page page = new Page(); Bundle connect = request(bridge.operation);
            connect.putParcelable(QuoteXiaoweiProtocol.REPLY, page);
            commands.send(QuoteXiaoweiProtocol.CONNECT, connect); context.flush();
            Bundle visible = request(bridge.operation); visible.putInt(QuoteXiaoweiProtocol.VISIBLE, 1);
            commands.send(QuoteXiaoweiProtocol.PRESENTATION, visible);
            File output = new File(Application.root, outcome + ".image");
            java.nio.file.Files.write(output.toPath(), new byte[]{4,5,6,7});
            bridge.listener.result(output.getAbsolutePath()); context.flush();
            Bundle send = request(bridge.operation);
            send.putInt(QuoteXiaoweiProtocol.REVISION, page.last().getInt(QuoteXiaoweiProtocol.REVISION, -1));
            commands.send(QuoteXiaoweiProtocol.SEND, send);
            Bundle hidden = request(bridge.operation); hidden.putInt(QuoteXiaoweiProtocol.VISIBLE, 0);
            commands.send(QuoteXiaoweiProtocol.PRESENTATION, hidden);
            app.lifecycle.onActivityResumed(new android.app.Activity());
            check(context.active, "Returning during send must wait for the worker");
            if (outcome.equals("preflight")) {
                java.nio.file.Files.delete(output.toPath());
                context.flush();
                check(sender.sends == 0 && context.errors.size() == 1, "Missing output fails before native dispatch");
            } else {
                context.flush();
                check(context.active && sender.pending && sender.sends == 1, "Wait for the exact native result");
                sender.finish(outcome.equals("sent"));
            }
            check(!context.active && page.last().getInt(QuoteXiaoweiProtocol.STATUS, -1) == QuoteXiaoweiProtocol.CLOSED,
                    "Hidden send must retire without a page close after " + outcome);
            context.releaseListener(); controlClose(runtime);
            check(runtime.cleanupComplete() && bridge.closed && app.lifecycle == null, "Send releases its generation");
        }
    }
    private static void sendAnswers() throws Throwable {
        for (boolean quotedText : new boolean[]{true, false}) {
            for (String mode : List.of("ok", "closed", "account", "rejected", "unknown", "attachment")) {
                var app = new Application(); var context = new FeatureContext(); var bridge = new Bridge(); var sender = new Sender();
                var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender); runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
                QuoteSourceMedia.textSource = quotedText;
                Call call = new Call("小薇 分析");
                Object at = call.arguments[2] = new java.util.HashMap<>();
                context.interceptor.invoke(call); Handler.drain(); context.flush();
                check(call.calls == 1 && call.arguments[2] == at && call.argument(0).equals("小薇分析"), "Original quote keeps its arguments");
                var commands = (ResultReceiver) app.launched.extras.getParcelable(QuoteXiaoweiProtocol.EXTRA);
                Page page = new Page(); Bundle connect = request(bridge.operation); connect.putParcelable(QuoteXiaoweiProtocol.REPLY, page);
                commands.send(QuoteXiaoweiProtocol.CONNECT, connect); context.flush();
                int before = s1.count;
                bridge.listener.text("first", false);
                Bundle stale = request(bridge.operation); stale.putInt(QuoteXiaoweiProtocol.TEXT_REPLY, 1);
                stale.putInt(QuoteXiaoweiProtocol.REVISION, page.last().getInt(QuoteXiaoweiProtocol.REVISION, -1));
                if (quotedText) commands.send(QuoteXiaoweiProtocol.SEND, stale);
                bridge.listener.text("https://wxapp.tc.qq.com/example", quotedText);
                check(page.last().getInt(QuoteXiaoweiProtocol.TEXT_REPLY,0)==0, "No internal link offered");
                bridge.listener.text("answer @visible", quotedText);
                commands.send(QuoteXiaoweiProtocol.SEND, stale); context.flush();
                check(page.last().getInt(QuoteXiaoweiProtocol.TEXT_REPLY,0)==1 && s1.count == before, "Offer only the displayed revision");
                Bundle send = request(bridge.operation); send.putInt(QuoteXiaoweiProtocol.REVISION, page.last().getInt(QuoteXiaoweiProtocol.REVISION, -1));
                commands.send(QuoteXiaoweiProtocol.SEND, send); context.flush();
                check(s1.count == before && sender.sends == 0, "Wrong result kind cannot be substituted");
                send.putInt(QuoteXiaoweiProtocol.TEXT_REPLY, 1); send.putString(QuoteXiaoweiProtocol.ANSWER, "forged");
                if (mode.equals("attachment")) bridge.listener.imagePending();
                if (mode.equals("account")) zp0.j1.before = () -> QuoteSourceMedia.current = false;
                s1.reject = mode.equals("rejected"); s1.uncertain = mode.equals("unknown");
                commands.send(QuoteXiaoweiProtocol.SEND, send); commands.send(QuoteXiaoweiProtocol.SEND, send);
                if (mode.equals("closed")) commands.send(QuoteXiaoweiProtocol.CLOSE, request(bridge.operation));
                bridge.listener.text("late", true); context.flush();
                commands.send(QuoteXiaoweiProtocol.SEND, send); context.flush();
                boolean dispatch = mode.equals("ok") || s1.reject || s1.uncertain;
                check(sender.sends == 0 && s1.count == before + (dispatch ? 1 : 0), "Exactly one plain request or none: " + mode);
                if (dispatch) {
                    check("fixed@chatroom".equals(s1.last.talker) && "answer @visible".equals(s1.last.text), "Host-owned payload and talker");
                    check(page.last().getInt(QuoteXiaoweiProtocol.STATUS,-1) == (mode.equals("ok") ? QuoteXiaoweiProtocol.SENT : QuoteXiaoweiProtocol.FAILED), "Queue outcome");
                }
                commands.send(QuoteXiaoweiProtocol.CLOSE, request(bridge.operation)); controlClose(runtime);
                check(runtime.cleanupComplete(), "Text releases after worker exit");
                zp0.j1.before = null; QuoteSourceMedia.current = true; QuoteSourceMedia.textSource = false;
                s1.reject = false; s1.uncertain = false; s1.last = null;
            }
        }
    }
    public static void main(String[] args) throws Throwable {
        Application.root = new File(args[0]); check(Application.root.mkdirs(), "Fixture media directory");
        sendAnswers();
        imageFailures();
        galleryDownloads();
        returnToChat();
        hiddenSendCompletion();
        for (int cycle = 0; cycle < 20; cycle++) {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender); runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            Call command = new Call("小薇 第二次引用");
            context.interceptor.invoke(command); Handler.drain(); context.flush();
            check(command.calls == 1 && bridge.starts == 1 && app.launches == 1, "Previous retirement permits next turn");
            ResultReceiver commands = (ResultReceiver) app.launched.extras.getParcelable(QuoteXiaoweiProtocol.EXTRA);
            android.os.Binder token = new android.os.Binder();
            if (cycle % 3 != 0) {
                Bundle connect = request(bridge.operation);
                connect.putBinder(QuoteXiaoweiProtocol.WINDOW, token);
                connect.putParcelable(QuoteXiaoweiProtocol.REPLY, new Page());
                commands.send(QuoteXiaoweiProtocol.CONNECT, connect); context.flush(); Handler.expire(QuoteXiaoweiProtocol.CONNECT_TIMEOUT_MS);
                check(context.active && token.death != null, "Connection disarms timeout and tracks only this window");
                if (cycle % 3 == 1) token.death.binderDied();
                else commands.send(QuoteXiaoweiProtocol.CLOSE, request(bridge.operation));
            } else Handler.expire();
            check(!context.active && token.death == null, "Disconnected page or death retires the turn");
            controlClose(runtime);
            check(runtime.cleanupComplete() && context.errors.isEmpty() && sender.sends == 0, "Reclaim orphan before reinstallation");
        }
        {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender); runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            QuoteSourceMedia.textSource = true;
            Call command = new Call("小薇 翻译");
            context.interceptor.invoke(command); Handler.drain(); context.flush();
            QuoteSourceMedia.textSource = false;
            check(command.calls == 1 && command.argument(0).equals("小薇翻译") && bridge.input.text() && bridge.prompt.equals("翻译"),
                    "Compact text in chat, quoted text and instruction reach assistant");
            ResultReceiver commands = (ResultReceiver) app.launched.extras.getParcelable(QuoteXiaoweiProtocol.EXTRA);
            Page page = new Page(); Bundle connect = request(bridge.operation); connect.putParcelable(QuoteXiaoweiProtocol.REPLY, page);
            commands.send(QuoteXiaoweiProtocol.CONNECT, connect); context.flush();
            bridge.listener.text("first", false); bridge.listener.text("first and last", true); context.flush();
            check(page.last().getString(QuoteXiaoweiProtocol.MESSAGE).equals("小薇已结束文字生成"), "Completion is separate from the first chunk");
            check(page.last().getInt(QuoteXiaoweiProtocol.ANSWER_COMPLETE, 0) == 1, "Explicit text completion");
            check(page.source == 0 && page.result == 0 && page.last().getInt(QuoteXiaoweiProtocol.TEXT_SOURCE, 0) == 1
                    && "original sentence".equals(page.last().getString(QuoteXiaoweiProtocol.QUESTION))
                    && "first and last".equals(page.last().getString(QuoteXiaoweiProtocol.ANSWER)), "Text-only updates carry no image");
            Bundle send = request(bridge.operation); send.putInt(QuoteXiaoweiProtocol.REVISION, page.last().getInt(QuoteXiaoweiProtocol.REVISION, -1));
            commands.send(QuoteXiaoweiProtocol.SEND, send); context.flush();
            commands.send(QuoteXiaoweiProtocol.CLOSE, request(bridge.operation)); controlClose(runtime);
            bridge.listener.text("late", false); context.flush();
            check(sender.sends == 0 && runtime.cleanupComplete(), "Text cannot send an image or revive a closed owner");
        }
        for (int cycle = 0; cycle < 20; cycle++) {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender); runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            Call ordinary = new Call("普通引用");
            check(Boolean.TRUE.equals(context.interceptor.invoke(ordinary)) && ordinary.calls == 1, "Ordinary quote goes through once");
            Call command = new Call("小薇 保留人物\n改成蓝色");
            check(Boolean.TRUE.equals(context.interceptor.invoke(command)) && command.calls == 1
                    && command.argument(0).equals("小薇保留人物\n改成蓝色"), "Chat preserves full multiline instruction without the separator");
            Call full = new Call("小薇 后续问题");
            check(Boolean.TRUE.equals(context.interceptor.invoke(full)) && full.calls == 0, "Full operation refuses without leaking the question");
            Handler.drain(); context.flush();
            check(app.launches == 1 && bridge.starts == 1 && bridge.prompt.equals("保留人物\n改成蓝色")
                    && bridge.input.fileId().equals("file-id"), "One operation sends full problem and native CDN descriptor to the bridge");
            ResultReceiver commands = (ResultReceiver) app.launched.extras.getParcelable(QuoteXiaoweiProtocol.EXTRA);
            Page page = new Page(); Bundle connect = request(bridge.operation); connect.putParcelable(QuoteXiaoweiProtocol.REPLY, page);
            commands.send(QuoteXiaoweiProtocol.CONNECT, connect); context.flush();
            check(page.source == 1 && page.last().getInt(QuoteXiaoweiProtocol.STATUS, -1) == QuoteXiaoweiProtocol.PROCESSING,
                    "Nice page receives the original while processing");
            Bundle drawn = request(bridge.operation); drawn.putInt(QuoteXiaoweiProtocol.VISIBLE, 1);
            commands.send(QuoteXiaoweiProtocol.PRESENTATION, drawn);
            check(bridge.shown, "Only the explicit Nice draw receipt presents the owned bridge");
            drawn.putInt(QuoteXiaoweiProtocol.VISIBLE, 0);
            commands.send(QuoteXiaoweiProtocol.PRESENTATION, drawn);
            check(!bridge.shown, "A stopped window hides the presentation without starting or sending work");
            File output = new File(Application.root, "result-" + cycle + ".image");
            java.nio.file.Files.write(output.toPath(), new byte[]{4,5,6,7});
            bridge.listener.text("early fragment", false); context.flush();
            int partial = page.last().getInt(QuoteXiaoweiProtocol.REVISION, -1);
            bridge.listener.imagePending(); bridge.listener.text("late", true);
            check(page.last().getInt(QuoteXiaoweiProtocol.REVISION, -1) > partial
                    && page.last().getString(QuoteXiaoweiProtocol.MESSAGE).contains("下载")
                    && page.last().getString(QuoteXiaoweiProtocol.ANSWER).isEmpty(), "Image invalidates stale prose before download");
            bridge.listener.result(output.getAbsolutePath()); context.flush();
            check("".equals(page.last().getString(QuoteXiaoweiProtocol.ANSWER)), "Ready image clears previously streamed prose");
            Bundle ready = page.last(); int revision = ready.getInt(QuoteXiaoweiProtocol.REVISION, -1);
            check(page.source == 1 && page.result == 1 && ready.getInt(QuoteXiaoweiProtocol.STATUS, -1) == QuoteXiaoweiProtocol.READY,
                    "The same connection receives each PFD once");
            File duplicate = new File(Application.root, "duplicate-" + cycle + ".image");
            java.nio.file.Files.write(duplicate.toPath(), new byte[]{8,9});
            bridge.listener.result(duplicate.getAbsolutePath()); context.flush();
            Bundle foreign = request("foreign"); foreign.putInt(QuoteXiaoweiProtocol.REVISION, revision);
            commands.send(QuoteXiaoweiProtocol.SEND, foreign); context.flush();
            Bundle stale = request(bridge.operation); stale.putInt(QuoteXiaoweiProtocol.REVISION, revision - 1);
            commands.send(QuoteXiaoweiProtocol.SEND, stale); context.flush();
            check(sender.sends == 0, "Foreign operation and stale revision cannot send");
            Bundle send = request(bridge.operation); send.putInt(QuoteXiaoweiProtocol.REVISION, revision);
            commands.send(QuoteXiaoweiProtocol.SEND, send); commands.send(QuoteXiaoweiProtocol.SEND, send); context.flush();
            app.lifecycle.onActivityResumed(new android.app.Activity()); Handler.expire();
            check(context.active && sender.pending, "Hidden window and deadline never cancel an entered send");
            check(sender.sends == 1 && sender.account.equals("account-a") && sender.talker.equals("fixed@chatroom")
                    && sender.operation.equals(bridge.operation) && sender.file.equals(output),
                    "Double tap sends the first accepted result once to the fixed account and original talker");
            File source = new File(bridge.input.localImage());
            commands.send(QuoteXiaoweiProtocol.CLOSE, request(bridge.operation));
            check(!context.active && source.isFile() && !runtime.cleanupComplete(), "Binder close invalidates before filesystem release");
            controlClose(runtime);
            check(source.isFile() && !bridge.closed && !runtime.cleanupComplete(), "Native pending keeps the bridge output and original accounted");
            sender.finish(true); controlClose(runtime);
            check(!source.exists() && bridge.closed && runtime.cleanupComplete(), "Late native Finish triggers control-owned final cleanup");
            bridge.listener.result(output.getAbsolutePath()); context.flush();
            check(sender.sends == 1, "Late bridge result never revives or repeats a send");
        }
        {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender); runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            context.interceptor.invoke(new Call("小薇 改色")); Handler.drain(); context.flush();
            QuoteSourceMedia.current = false;
            bridge.listener.result("old-account.image");
            controlClose(runtime);
            check(!context.active && bridge.closed && sender.sends == 0 && runtime.cleanupComplete(), "Account change retires old callbacks and sends CLOSED");
            QuoteSourceMedia.current = true;
        }
        {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender); runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            for (String plain : List.of("#小薇 修改", "小薇把背景去掉", "小薇", "普通引用")) {
                Call ordinary = new Call(plain); context.interceptor.invoke(ordinary);
                check(ordinary.calls == 1 && ordinary.argument(0).equals(plain), "Non-command keeps native text");
            }
            QuoteSourceMedia.quoted = false;
            Call unquoted = new Call("小薇 普通聊天"); context.interceptor.invoke(unquoted);
            check(unquoted.calls == 1 && unquoted.argument(0).equals("小薇 普通聊天") && app.launches == 0,
                    "Unquoted name is not a command");
            QuoteSourceMedia.quoted = true;
            QuoteSourceMedia.eligible = false;
            Call unsupported = new Call("小薇 改色");
            check(Boolean.TRUE.equals(context.interceptor.invoke(unsupported)) && unsupported.calls == 0 && bridge.starts == 0,
                    "Unavailable source is consumed without sending full text");
            Handler.drain();
            check(android.widget.Toast.last.contains("他人"), "Source rejection does not claim another operation");
            QuoteSourceMedia.eligible = true;
            Call blank = new Call("小薇 "); context.interceptor.invoke(blank); Handler.drain();
            check(blank.calls == 0 && android.widget.Toast.last.contains("指令"), "Empty command has its own reason");
            context.active = false; controlClose(runtime);
            check(runtime.cleanupComplete(), "Empty operation releases on feature close");
        }
        {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender); runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            context.active = false;
            Call disabled = new Call("小薇 入场前已停用");
            disabled.firstArgument = () -> { throw new AssertionError("Disabled generation must bypass the callback"); };
            check(Boolean.TRUE.equals(context.interceptor.invoke(disabled)) && disabled.calls == 1,
                    "A generation disabled before callback entry leaves the original chain intact");
            controlClose(runtime);
        }
        {
            var context = new FeatureContext(); var app = new Application(); var bridge = new Bridge(); var sender = new Sender();
            var runtime = new QuoteXiaoweiRuntime(context, app, ignored -> bridge, sender); runtime.install(new QuoteXiaoweiRuntime.Entry(context, app));
            CountDownLatch entered = new CountDownLatch(1), closed = new CountDownLatch(1);
            try (ControlScheduler control = new ControlScheduler(1, () -> { }, context::reportCleanup)) {
                control.submit(null, () -> {
                    try {
                        if (!entered.await(3, TimeUnit.SECONDS)) throw new AssertionError("Quote callback never entered");
                        context.active = false;
                        runtime.close();
                    } catch (InterruptedException failure) { throw new AssertionError(failure); }
                    finally { closed.countDown(); }
                });
                Call retiring = new Call("小薇 入场后关闭时不能发送完整问题");
                retiring.firstArgument = () -> {
                    entered.countDown();
                    try {
                        if (!closed.await(3, TimeUnit.SECONDS)) throw new AssertionError("Control close did not finish");
                    } catch (InterruptedException failure) { throw new AssertionError(failure); }
                };
                check(Boolean.TRUE.equals(context.interceptor.invoke(retiring)) && retiring.calls == 0,
                        "A recognized command whose admitted callback races with close never reaches native full-text send");
                Handler.drain(); context.flush();
                check(runtime.cleanupComplete() && context.errors.isEmpty() && app.launches == 0 && bridge.starts == 0 && sender.sends == 0,
                        "Control close during admitted command entry leaves no page, bridge work or image send");
            }
        }
        System.out.println("PASS production operation runtime: " + assertions + " assertions; UI/media/SDK are doubles");
    }
}
