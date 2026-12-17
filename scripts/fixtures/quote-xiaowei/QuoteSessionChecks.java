package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import android.os.Handler;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.tencent.wechat.aff.chatbot.*;
import com.tencent.wechat.zidl2.DestructorThread;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Synthetic SDK callbacks; tests production ownership, identity and teardown ordering. */
public final class QuoteSessionChecks {
    private static int checks;
    private static final QuoteSourceMedia.Input TEXT = new QuoteSourceMedia.Input(null, null, null, null, null, "hello");
    private static QuoteSourceMedia.Input picture() {
        return new QuoteSourceMedia.Input("preview", "cdn-id", "aes", "md5", "1", null);
    }
    private static final class Events implements QuoteXiaoweiSession.Listener {
        int queries, errors, cleanup; long query, answer; String trace; Runnable onQuery = () -> { }, onCleanup = () -> { };
        public void query(long q, long a, String t) { queries++; query = q; answer = a; trace = t; onQuery.run(); }
        public void error() { errors++; }
        public void cleanupReady() { cleanup++; onCleanup.run(); }
    }
    private record Round(FeatureContext context, Events events, QuoteXiaoweiSession session) { }
    private static void check(boolean condition, String reason) { checks++; if (!condition) throw new AssertionError(reason); }
    private static Round open() throws Exception {
        Host.reset(); DestructorThread.reset();
        FeatureContext context = new FeatureContext(); Events events = new Events();
        QuoteXiaoweiSession session = new QuoteXiaoweiSession(context, new Application(), () -> true, events);
        check(context.ownCount == 1 && context.hookCount() == 6, "partial install has one owner before six hooks");
        return new Round(context, events, session);
    }
    private static void start(Round value) throws Exception { value.session.start("operation", TEXT, "translate"); }
    private static void control(QuoteXiaoweiSession session) {
        boolean old = ControlScheduler.control; ControlScheduler.control = true;
        try { session.close(); } finally { ControlScheduler.control = old; }
    }
    private static void retire(Round value) throws Exception {
        value.session.close(); control(value.session); Host.drainCbt(); control(value.session);
        Host.destroyed(); control(value.session); DestructorThread.drain(); control(value.session);
        Handler.drain(); control(value.session);
        check(value.session.cleanupComplete(), "all observed tails release the owner");
        check(value.context.hookCount() == 0 && DestructorThread.DestructorList.values.isEmpty(), "all hooks and host list entries removed");
        check(b3.created == b3.destroyed, "one destructor per owned observer");
    }
    private static void canonicalPrecondition() throws Exception {
        Host.reset(); FeatureContext context = new FeatureContext(); n8.a = null;
        try { new QuoteXiaoweiSession(context, new Application(), () -> true, new Events()); throw new AssertionError("missing registration accepted"); }
        catch (IllegalStateException expected) { check(context.hookCount() == 0 && j3.starts == 0 && c3.created == 0, "canonical fail before native allocation"); }
        n8.a = () -> null;
        try { new QuoteXiaoweiSession(context, new Application(), () -> true, new Events()); throw new AssertionError("foreign creator accepted"); }
        catch (IllegalStateException expected) { check(context.ownCount == 0, "foreign registration never owned or replaced"); }
        n8.a = h00.v.a;
    }
    private static void earlySignalsAndPresentation() throws Exception {
        Round value = open();
        j3.startAction = request -> {
            Host.report("foreign-before", 99, "trace-foreign");
            Host.report("foreign-before", 100, "changed-foreign");
            Host.report("owned-sid", 41, "trace-owned");
            Host.report("owned-sid", 41, "");
            Host.action(3, 1);
            return Host.result(7, 0);
        };
        start(value);
        check(value.events.errors == 0 && value.events.queries == 0 && Host.launch.originalA == 0, "accepted start awaits asynchronous identity and swallows A3");
        Handler.one();
        check(value.events.errors == 0 && Handler.pending() == 1, "empty getter causes one bounded delayed identity check");
        Host.bind("owned-sid"); Handler.one();
        check(value.events.query == 41 && value.events.trace.equals("trace-owned"), "synchronous early own report survives exact cross-check");
        check(value.session.sid().equals("owned-sid") && l2.presented == 0, "A3 never acknowledges presentation");
        Host.action(0, 2); Handler.drain();
        check(l2.presented == 0, "window must really be shown before presented");
        value.session.presentationChanged(true); Handler.drain();
        check(l2.presented == 1, "shown Nice window acknowledges once");
        Host.action(0, 2); Handler.drain(); check(l2.presented == 1, "duplicate revision not acknowledged");
        value.session.presentationChanged(false); Host.action(1, 3); Handler.drain();
        check(l2.presented == 1, "hidden Nice window does not acknowledge new revision");
        value.session.presentationChanged(true); Handler.drain(); check(l2.presented == 2, "resumed Nice window acknowledges latest revision");
        var report = new com.tencent.wechat.aff.chatbot.ZIDL_E4jAvA0rDGB(j3.observer.marker);
        report.ZIDL_A(2, Host.bytes("owned-sid"), 41, 91, 1, 0, Host.bytes("trace-owned"));
        report.ZIDL_A(3, Host.bytes("foreign"), 41, 91, 9, 0, Host.bytes("trace-owned"));
        check(value.events.answer == 0, "First token and other session cannot mark the answer complete");
        report.ZIDL_A(3, Host.bytes("owned-sid"), 41, 91, 9, 0, Host.bytes(""));
        check(value.events.answer == 91 && value.events.trace.equals("trace-owned"), "Terminal signal retains owned trace");
        Host.report("foreign-after", 501, "wrong");
        check(value.session.queryId() == 41 && value.events.errors == 0, "foreign reports cannot change query identity");
        Host.launch.ZIDL_A(Host.bytes("another_9"), 9, 0, new byte[0]);
        Host.launch.ZIDL_B(Host.bytes("another_9"), 9); Host.launch.ZIDL_C(Host.bytes("another_9"));
        check(Host.launch.originalA == 1 && Host.launch.originalB == 1 && Host.launch.originalC == 1, "foreign launch events preserve original bodies");
        ZIDL_E4jAvA0rDGB other = new ZIDL_E4jAvA0rDGB(new ia3.y5(ia3.a6.a));
        other.ZIDL_A(1, Host.bytes("owned-sid"), 41, 0, 0, 0, Host.bytes("trace-owned"));
        check(other.original == 1, "foreign observer marker passes through");
        retire(value);
        check(j3.cancels == 1 && l2.destroys == 1 && ZIDL_NvbKk8gPK.detaches == 1 && t0.fences == 1, "cleanup entry effects occur once");
        control(value.session); check(j3.cancels == 1 && l2.destroys == 1, "duplicate owner close is idempotent");
    }
    private static void reportAfterTeardown() throws Exception {
        ZIDL_E4jAvA0rDGB previous = null;
        for (int cycle = 0; cycle < 20; cycle++) {
            Round value = open();
            start(value);
            Host.bind("owned"); Host.action(3, 1); Handler.drain();
            var stub = new ZIDL_E4jAvA0rDGB(j3.observer.marker);
            if (previous != null) {
                previous.ZIDL_A(1, Host.bytes("owned"), 77, 0, 0, 0, Host.bytes("prior"));
                check(previous.original == 2 && value.session.queryId() == 0, "retired marker cannot claim a new round");
            }
            stub.ZIDL_A(1, Host.bytes("owned"), 41, 0, 0, 0, Host.bytes("current"));
            check(stub.original == 0 && value.session.queryId() == 41, "own observer handles the bound report");
            retire(value);
            int before = value.events.queries;
            stub.ZIDL_A(1, Host.bytes("owned"), 77, 0, 0, 0, Host.bytes("late"));
            check(stub.original == 1 && value.events.queries == before, "unhooked original accepts a late callback");
            check(((ia3.y5)stub.a).a == ia3.a6.a, "same report owner as the native registration");
            previous = stub;
        }
    }
    private static void closeBeforeBind() throws Exception {
        Round value = open(); start(value); value.session.close(); control(value.session);
        check(j3.cancels == 0 && l2.destroys == 0 && !value.session.cleanupComplete(), "unbound accepted startup is not cancelled or declared released");
        Host.action(3, 1); control(value.session);
        check(Handler.pending() == 1 && j3.cancels == 0, "early A3 schedules one cleanup identity pulse");
        Host.drainCbt(); control(value.session); DestructorThread.drain(); control(value.session);
        Host.bind("late-sid");
        value.events.onCleanup = () -> control(value.session);
        Handler.one();
        check(j3.cancels == 1 && l2.destroys == 1, "postbind pulse cancels and destroys without needing a query");
        Host.destroyed(); control(value.session); Handler.drain(); control(value.session);
        check(value.session.cleanupComplete() && value.context.hookCount() == 0, "close before bind eventually drains every reservation");
    }
    private static void noPresentationAndNoQuery() throws Exception {
        Round value = open(); start(value); Host.action(3, 1); Handler.one();
        Host.bind("no-query"); Handler.one();
        check(value.session.sid().equals("no-query") && value.events.queries == 0, "finite identity retries cover A3-only startup");
        retire(value);
    }
    private static void rejectedStart() throws Exception {
        Round value = open(); j3.startAction = request -> Host.result(0, 1);
        try { start(value); throw new AssertionError("rejection accepted"); } catch (IOException expected) { }
        value.session.close(); control(value.session); Host.drainCbt(); control(value.session); DestructorThread.drain(); control(value.session);
        check(value.session.cleanupComplete() && j3.cancels == 0 && l2.destroys == 0, "proven preentry rejection needs no invented C");
    }
    private static void sdkRollback() throws Exception {
        Round value = open(); start(value); Host.action(3, 1); Host.destroyed();
        value.session.close(); control(value.session); Host.drainCbt(); control(value.session); DestructorThread.drain(); control(value.session);
        check(value.session.cleanupComplete() && l2.destroys == 0, "SDK-owned failure C is a real rollback receipt");
    }
    private static void sdkRollbackBeforeLaunch() throws Exception {
        Round value = open(); start(value); Host.destroyed();
        value.session.close(); control(value.session); Host.drainCbt(); control(value.session); DestructorThread.drain(); control(value.session);
        check(!value.session.cleanupComplete() && value.context.hookCount() == 5, "C before A3 retains launch suppression until its independent thread arrives");
        Host.action(3, 1); control(value.session);
        check(value.session.cleanupComplete() && Host.launch.originalA == 0 && l2.destroys == 0,
                "late A3 is suppressed then native rollback hooks can drain");
    }
    private static void cleanupOrderAndInFlight() throws Exception {
        Round value = open(); start(value); Host.bind("ordered"); Host.action(3, 1); Handler.drain();
        value.session.close(); control(value.session);
        check(b3.destroyed == 0 && !value.session.cleanupComplete(), "detach return does not release observer");
        Host.drainCbt(); control(value.session);
        check(b3.destroyed == 0 && DestructorThread.DestructorList.values.size() == 1, "fence queues the sole phantom but waits for host destructor");
        Host.destroyed();
        b3.beforeDestruct = () -> { control(value.session); check(!value.session.cleanupComplete(), "C and alive false still wait for actual destructor exit"); };
        DestructorThread.drain(); control(value.session);
        check(value.session.cleanupComplete(), "normal host drop completes cleanup");
    }
    private static void mainExitReceipt() throws Exception {
        Round value = open(); start(value); Host.bind("during-main"); Host.action(0, 1);
        value.session.presentationChanged(true);
        l2.onPresented = (key, revision) -> {
            value.session.close(); control(value.session);
            check(!value.session.cleanupComplete(), "control running before main exit cannot close running reservation");
        };
        value.events.onCleanup = () -> { if (ControlScheduler.control) return; control(value.session); };
        Handler.one();
        check(l2.destroys == 1, "dispatcher exit wakes cleanup after main action reservation exits");
        Host.drainCbt(); control(value.session); Host.destroyed(); DestructorThread.drain(); control(value.session);
        check(value.session.cleanupComplete(), "main exit race leaves no reservation");
    }
    private static void partialInstallation() throws Exception {
        for (int target = 0; target < 6; target++) {
            Host.reset(); FeatureContext context = new FeatureContext(); context.failHook = target;
            try { new QuoteXiaoweiSession(context, new Application(), () -> true, new Events()); throw new AssertionError("partial install accepted"); }
            catch (IllegalStateException expected) { }
            QuoteXiaoweiSession saved = (QuoteXiaoweiSession) context.owners.get(0);
            control(saved);
            check(saved.cleanupComplete() && context.hookCount() == 0, "partially installed hook set unwinds without native side effects");
        }
    }
    private static void queueRejection() throws Exception {
        for (int mode = 0; mode < 2; mode++) {
            Round value = open(); start(value); Host.bind("rejected-post");
            Handler.reject = mode == 0; Handler.throwPost = mode == 1; Host.action(3, 1);
            check(value.events.errors == 1 && Handler.pending() == 0, "rejected or throwing platform post retires business and retains no callback");
            Handler.reject = Handler.throwPost = false; retire(value);
        }
    }
    private static void expiredIdentityRemainsCharged() throws Exception {
        Round value = open(); start(value); Host.action(3, 1); Handler.drain();
        check(value.events.errors == 1 && Handler.pending() == 0, "startup probes exhaust after a finite queue");
        value.session.close(); control(value.session); Host.drainCbt(); control(value.session); DestructorThread.drain(); control(value.session);
        check(!value.session.cleanupComplete() && value.context.hookCount() == 5 && j3.cancels == 0 && l2.destroys == 0,
                "unknown unbound startup stays charged without false cancel/destroy completion");
        Host.bind("event-after-expiry"); Host.action(3, 1); control(value.session); Host.destroyed(); control(value.session);
        check(value.session.cleanupComplete(), "a real late identity event can finish cleanup after finite retry exhaustion");
    }
    private static void callbackIdentityMismatch() throws Exception {
        Round value = open(); start(value); j3.sid = "round"; l2.sid = "different-key"; Host.action(3, 1); Handler.one();
        check(value.events.errors == 1 && value.events.queries == 0 && value.session.sid().isEmpty(), "key and round disagreement publishes no identity");
        Host.bind("recovered"); retire(value);
    }
    private static void foreignDestructorAndLifecycle() throws Exception {
        Round value = open();
        c3 other = new c3(new ia3.y5(ia3.a6.a));
        check(b3.created == 1, "foreign readyForLifeCycle keeps its original body");
        com.tencent.wechat.zidl2.DestructorThread.Destructor foreign = DestructorThread.DestructorList.values.iterator().next();
        foreign.enqueue(); DestructorThread.drain();
        check(DestructorThread.DestructorList.drops == 1 && value.context.hookCount() == 6, "foreign destructor drop passes through without owned release");
        start(value); Host.bind("owned-after-foreign"); Host.action(3, 1); Handler.drain(); retire(value);
        check(other.nativeHandler > 0, "foreign observer is not mutated by owned teardown");
    }
    private static void inlineFenceIsNotAnExit() throws Exception {
        Round value = open(); start(value); Host.bind("inline-fallback"); Host.action(3, 1); Handler.drain();
        t0.inline = true; value.session.close(); control(value.session); Host.destroyed(); control(value.session);
        Host.drainCbt(); DestructorThread.drain(); control(value.session);
        check(value.events.errors == 1 && b3.destroyed == 0 && !value.session.cleanupComplete(), "caller-thread fallback cannot authorize observer destruction");
        check(value.context.hookCount() == 5 && DestructorThread.DestructorList.values.size() == 1,
                "an unproved fence remains charged with its sole phantom retained");
    }
    private static void requestShape() throws Exception {
        byte[] request = QuoteXiaoweiSession.request("business", "reuse", TEXT, "translate");
        Map<Integer,List<Object>> config = Host.parse(request);
        check(config.keySet().equals(java.util.Set.of(1,2,3,4,8,13)), "only proven config presence fields are emitted");
        check(config.get(3).get(0).equals(6L) && config.get(4).get(0).equals(2L) && config.get(13).get(0).equals(1L), "scene, policy and text-round type encoded");
        Map<Integer,List<Object>> inputs = Host.parse((byte[]) config.get(8).get(0));
        List<Object> list = inputs.get(1); check(list.size() == 1, "One text item only");
        var text = Host.parse((byte[]) list.get(0));
        check(Host.text(Host.parse((byte[]) text.get(10).get(0)), 1).equals("引用原文：\nhello\n\n我的指令：\ntranslate"),
                "Native text contains both original and prompt");
        var picture = picture();
        try { QuoteXiaoweiSession.request("business", "reuse", picture, "draw cat"); throw new AssertionError(); }
        catch (IOException expected) { checks++; }
        var launch = Host.parse(QuoteXiaoweiSession.pictureRequest("business", picture, "draw cat"));
        check(launch.keySet().equals(java.util.Set.of(1,2,3,4,5,8)) && launch.get(1).get(0).equals(1L)
                && launch.get(4).get(0).equals(22L) && Host.text(launch,3).equals("md5"), "Native image editor scene and key");
        var items = Host.parse((byte[]) launch.get(5).get(0));
        check(items.get(1).size() == 2 && items.get(2).get(0).equals(2L), "Initial image and text only");
        var image = Host.parse((byte[]) items.get(1).get(0));
        var instruction = Host.parse((byte[]) items.get(1).get(1));
        check(Host.text(Host.parse((byte[]) image.get(11).get(0)),1).equals("preview")
                && Host.text(Host.parse((byte[]) instruction.get(10).get(0)),1).equals("draw cat"), "Local image path and instruction");
        String extra = Host.text(image,2);
        check(extra.contains("image_edit_ask_msg") && extra.contains("image_msg") && extra.contains("md5")
                && !extra.contains("cdn-id") && !extra.contains("aes"), "Image request excludes download credentials");
        check(QuoteXiaoweiSession.ownedKey("business", "business_18446744073709551615"), "unsigned key suffix");
        check(!QuoteXiaoweiSession.ownedKey("business", "business_18446744073709551616")
                && !QuoteXiaoweiSession.ownedKey("business", "businessx_9"), "foreign and overflowing keys rejected");
        check(QuoteXiaoweiSession.readStart(Host.result(7,0)).round() == 7, "start result decoding");
        for (byte[] invalid : List.of(new byte[]{0}, new byte[]{8,(byte)128}, new byte[0])) {
            try { QuoteXiaoweiSession.readStart(invalid); throw new AssertionError("invalid result accepted"); }
            catch (IOException expected) { checks++; }
        }
    }
    private static void pictureDispatch() throws Exception {
        for (String mode : List.of("ok", "busy", "missing", "stale", "foreign", "truncated", "retired", "refused", "late", "ok")) {
            Round value = open();
            var ui = fi5.n0.ui; ui.launches = 0; ui.busy = mode.equals("busy");
            ZIDL_YYLZF5l5tK.mode = mode;
            ZIDL_YYLZF5l5tK.claims = ZIDL_YYLZF5l5tK.submits = ZIDL_YYLZF5l5tK.adoptions = 0;
            ZIDL_YYLZF5l5tK.afterClaim = () -> { if (mode.equals("retired")) value.session.close(); };
            boolean rejected = false;
            try { value.session.start("picture", picture(), "change background"); }
            catch (IOException expected) { rejected = true; }
            boolean success = mode.equals("ok") || mode.equals("late");
            check(rejected == (!success && !mode.equals("retired")), "Picture acceptance " + mode);
            if (mode.equals("late")) Host.action(0, 1);
            value.session.presentationChanged(true); Handler.drain();
            check(ui.launches == 0 && Host.launch.originalA == 0 && l2.presented == 0, "No half-screen in " + mode);
            check(j3.starts == 0 && j3.attaches == 0, "No voice or text submit for pictures");
            int expected = success || mode.equals("refused") ? 1 : 0;
            check(ZIDL_YYLZF5l5tK.submits == expected && ZIDL_YYLZF5l5tK.adoptions == expected, "Exact claim only, once");
            check(ZIDL_YYLZF5l5tK.claims == (ui.busy || mode.equals("missing") ? 0 : 1), "No claim without a session");
            Host.launch.ZIDL_A(Host.bytes("foreign_42"), 1, 0, new byte[0]);
            check(Host.launch.originalA == 1, "Unrelated native UI untouched");
            control(value.session);
            if (!ui.busy) {
                check(l2.destroys == 1 && !value.session.cleanupComplete(), "Await image session exit");
                Host.destroyed(); control(value.session);
            }
            check(value.session.cleanupComplete() && value.context.hookCount() == 0 && j3.cancels == 0, "Picture tail releases");
        }
        System.out.println("PASS 3220 picture worker, identity, revision, refusal, no UI, foreign passthrough and retirement");
    }
    public static void main(String[] args) throws Exception {
        pictureDispatch();
        canonicalPrecondition(); requestShape(); earlySignalsAndPresentation(); reportAfterTeardown(); closeBeforeBind(); noPresentationAndNoQuery();
        rejectedStart(); sdkRollback(); sdkRollbackBeforeLaunch(); cleanupOrderAndInFlight(); mainExitReceipt(); partialInstallation();
        queueRejection(); expiredIdentityRemainsCharged(); callbackIdentityMismatch(); foreignDestructorAndLifecycle(); inlineFenceIsNotAnExit();
        System.out.println("PASS QuoteSessionChecks: " + checks + " assertions");
    }
}
