package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import android.os.Handler;
import com.nice.mm.core.feature.FeatureContext;
import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Production sender, independently named 3220 event/queue fixtures, no native image upload. */
public final class QuoteImageSenderChecks {
    private static int assertions;
    private static void check(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }
    private static void finish(boolean accepted) { fi5.n0.MANAGER.emit(new ta0.c(lt5.d5.params, ta0.d.Finish, accepted)); }
    public static void main(String[] args) throws Exception {
        File image = new File(args[0]);
        java.nio.file.Files.write(image.toPath(), new byte[]{1, 2, 3});
        for (int cycle = 0; cycle < 20; cycle++) {
            FeatureContext context = new FeatureContext();
            var sender = new QuoteImageSender(context, new Application());
            var results = new ArrayList<Boolean>();
            var entries = new AtomicInteger();
            int before = lt5.d5.sends;
            sender.send("account-a", "fixed@chatroom", "op-" + cycle, image, () -> context.active, entries::incrementAndGet, results::add);
            check(fi5.n0.MANAGER.listeners.isEmpty() && entries.get() == 0, "Register is queued and no send occurs early");
            Handler.drain();
            check(fi5.n0.MANAGER.listeners.size() == 1 && entries.get() == 0, "Listener installed on main before worker send");
            context.flush();
            check(lt5.d5.sends == before + 1 && entries.get() == 1 && results.isEmpty(), "Void entry is not completion");
            fi5.n0.MANAGER.emit(new ta0.c(new ta0.g("other-path", "account-a", "fixed@chatroom", "alien"), ta0.d.Finish, true));
            fi5.n0.MANAGER.emit(new ta0.c(new ta0.g(image.getAbsolutePath(), "account-b", "fixed@chatroom", "alien"), ta0.d.Finish, true));
            fi5.n0.MANAGER.emit(new ta0.c(new ta0.g(image.getAbsolutePath(), "account-a", "front-chat", "alien"), ta0.d.Finish, true));
            check(results.isEmpty(), "Foreign file/account/talker completions are isolated");
            sender.close();
            context.active = false;
            check(!sender.cleanupComplete() && image.isFile() && fi5.n0.MANAGER.listeners.size() == 1,
                    "Close retains native-pending file lease and listener");
            finish(cycle % 2 == 0);
            finish(true);
            check(results.size() == 1 && results.get(0) == (cycle % 2 == 0), "Exact Finish completes once");
            check(!sender.cleanupComplete(), "Finish cannot claim asynchronous listener removal complete");
            Handler.drain();
            check(sender.cleanupComplete() && fi5.n0.MANAGER.listeners.isEmpty() && context.recoveries > 0,
                    "Late completion unlinks on next main turn and signals inactive cleanup");
        }
        {
            FeatureContext context = new FeatureContext();
            var sender = new QuoteImageSender(context, new Application());
            var results = new ArrayList<Boolean>();
            int before = lt5.d5.sends;
            sender.send("account-a", "private-friend", "cancel", image, () -> context.active, () -> { }, results::add);
            Handler.drain();
            sender.close(); context.active = false;
            context.flush(); Handler.drain();
            check(lt5.d5.sends == before && results.equals(java.util.List.of(false)) && sender.cleanupComplete(),
                    "Queued worker canceled before entry releases its unused native lease");
        }
        {
            FeatureContext context = new FeatureContext();
            var sender = new QuoteImageSender(context, new Application());
            var results = new ArrayList<Boolean>();
            lt5.d5.throwAfter = true;
            sender.send("account-a", "private-friend", "unknown", image, () -> true, () -> { }, results::add);
            Handler.drain(); context.flush();
            sender.close();
            check(results.equals(java.util.List.of(false)) && !sender.cleanupComplete(), "Throw after entry is unknown and remains charged");
            fi5.n0.MANAGER.failRemove = true;
            finish(true); Handler.drain();
            check(results.size() == 1 && !sender.cleanupComplete(), "Late Finish never turns unknown send into replay; failed removal retains ownership");
            fi5.n0.MANAGER.failRemove = false;
            sender.close(); Handler.drain();
            check(sender.cleanupComplete(), "Explicit close retries failed unregister without resend");
            lt5.d5.throwAfter = false;
        }
        {
            FeatureContext context = new FeatureContext();
            var sender = new QuoteImageSender(context, new Application());
            Handler.reject = true;
            try {
                sender.send("account-a", "private-friend", "reject", image, () -> true, () -> { }, value -> { });
                throw new AssertionError("Expected main queue rejection");
            } catch (java.util.concurrent.RejectedExecutionException expected) {
                sender.close(); check(sender.cleanupComplete(), "Queue rejection returns unaccepted resources");
            } finally { Handler.reject = false; }
        }
        System.out.println("PASS production image sender: " + assertions + " assertions; Android/host bodies are doubles");
    }
}
