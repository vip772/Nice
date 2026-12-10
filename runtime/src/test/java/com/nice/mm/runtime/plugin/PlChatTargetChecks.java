package com.nice.mm.runtime.plugin;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Handler;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.tencent.mm.ui.LauncherUI;
import com.tencent.mm.ui.MMFragment;
import com.tencent.mm.ui.chatting.ChattingUI;
import com.tencent.mm.ui.chatting.ChattingUIFragment;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** Real script, lifecycle state and adapter over deterministic activity/looper doubles. */
public final class PlChatTargetChecks {
    private static CompletableFuture<Object> request(PluginOwner owner, String callback) {
        var result = new CompletableFuture<Object>();
        owner.execute(() -> {
            try { result.complete(owner.invoke(callback, null, true, 2000)); }
            catch (Throwable failure) { result.completeExceptionally(failure); }
        });
        return result;
    }
    private static void awaitPost() throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (Handler.queuedPosts() == 0 && System.nanoTime() < end) Thread.sleep(1);
        check(Handler.queuedPosts() == 1);
    }
    private static Object workerRead(PluginOwner owner) throws Exception {
        var result = request(owner, "target");
        awaitPost();
        Handler.drainPosts();
        return result.get(3, TimeUnit.SECONDS);
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        var app = new Application();
        var owner = new PluginOwner(feature, app, "pl-chat-target", root, (id, state) -> {});
        var other = new PluginOwner(feature, app, "pl-chat-plain", root, (id, state) -> {});
        var recovery = HostRecoverySignals.open(app, () -> false, () -> {});
        LauncherUI launcher = new LauncherUI();
        ChattingUI standalone = new ChattingUI();
        ChattingUIFragment embedded = new ChattingUIFragment();
        embedded.talker = "\u3000room-fixture@chatroom\u00a0";
        launcher.setIntent(new Intent().putExtra("Chat_User", "intent-fallback"));
        launcher.fragment = embedded;
        var deviceFragment = new ChattingUIFragment();
        deviceFragment.talker = "direct-fixture";
        standalone.fragment = deviceFragment;
        standalone.setIntent(new Intent().putExtra("Contact_Username", "unused-if-fragment"));
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    String target(event) { return getTargetTalker(); }
                    String expectCapacity(event) {
                        try { getTargetTalker(); return "accepted"; }
                        catch (IllegalArgumentException expected) { return expected.getMessage(); }
                    }
                    String expectDeadline(event) {
                        try { getTargetTalker(); return "accepted"; }
                        catch (java.util.concurrent.TimeoutException expected) { return "timed out"; }
                    }
                    String expectRejectedPost(event) {
                        try { getTargetTalker(); return "accepted"; }
                        catch (IllegalStateException expected) { return expected.getMessage(); }
                    }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            other.start("""
                    String getTargetTalker() { return "plain"; }
                    String target(event) { return getTargetTalker(); }
                    """);
            HostScriptChecks.awaitRunning(other, errors);
            Handler.deferPosts = true;
            check("".equals(request(owner, "target").get(3, TimeUnit.SECONDS)) && Handler.queuedPosts() == 0);
            recovery.onActivityResumed(launcher);
            check("room-fixture@chatroom".equals(workerRead(owner)) && embedded.reads == 1);
            check("room-fixture@chatroom".equals(owner.synchronous("target", null)) && Handler.queuedPosts() == 0);
            check("plain".equals(other.synchronous("target", null)));
            launcher.fragment = new MMFragment();
            check("intent-fallback".equals(workerRead(owner)) && embedded.reads == 2);
            launcher.setIntent(null);
            check("".equals(workerRead(owner)));
            recovery.onActivityResumed(standalone);
            recovery.onActivityPaused(launcher); // A late pause from the old page must not clear the new page.
            check("direct-fixture".equals(workerRead(owner)));
            deviceFragment.talker = "x".repeat(513);
            check("Talker identity capacity".equals(owner.synchronous("expectCapacity", null)));
            standalone.fragment = null;
            standalone.setIntent(new Intent().putExtra("Chat_User", " \u00a0\u3000")
                    .putExtra("Chat_UserName", " winner ").putExtra("Contact_User", "later").putExtra("Contact_Username", "last"));
            check("winner".equals(workerRead(owner)));
            standalone.setIntent(new Intent().putExtra("Contact_User", "\u3000").putExtra("Contact_Username", "last"));
            check("last".equals(workerRead(owner)));
            Activity finishing = new Activity() { @Override public boolean isFinishing() { return true; } };
            finishing.setIntent(new Intent().putExtra("Chat_User", "not-live"));
            recovery.onActivityResumed(finishing);
            check("".equals(workerRead(owner)));
            recovery.onActivityResumed(standalone);
            var acrossPause = request(owner, "target");
            awaitPost();
            recovery.onActivityPaused(standalone);
            Handler.drainPosts();
            check("".equals(acrossPause.get(3, TimeUnit.SECONDS)));
            recovery.onActivityResumed(launcher);
            launcher.fragment = embedded;
            Handler.rejectPosts = true;
            check("UI dispatch rejected".equals(request(owner, "expectRejectedPost").get(3, TimeUnit.SECONDS)));
            Handler.rejectPosts = false;
            int before = embedded.reads;
            var timeout = request(owner, "expectDeadline");
            awaitPost();
            check("timed out".equals(timeout.get(3, TimeUnit.SECONDS)));
            Handler.drainPosts();
            check(embedded.reads == before);
            check("room-fixture@chatroom".equals(workerRead(owner)) && embedded.reads == before + 1);
            var closing = request(owner, "target");
            awaitPost();
            owner.close();
            check(!owner.cleanupComplete());
            Handler.drainPosts();
            try { closing.get(3, TimeUnit.SECONDS); throw new AssertionError("Closed owner delivered target"); }
            catch (ExecutionException expected) { }
            check(embedded.reads == before + 1 && other.active() && errors.isEmpty());
        } finally {
            Handler.rejectPosts = false;
            Handler.deferPosts = false;
            owner.close(); other.close();
            Handler.drainPosts();
            HostScriptChecks.awaitOwnerExit(owner);
            HostScriptChecks.awaitOwnerExit(other);
            recovery.close();
        }
        check(HostRecoverySignals.resumedActivity() == null);
        System.out.println("PASS PL getTargetTalker: actual BeanShell and lifecycle adapter, current fragment/intent, no stale result, main/worker scopes, timeout/reject and close (platform doubles)");
    }
}
