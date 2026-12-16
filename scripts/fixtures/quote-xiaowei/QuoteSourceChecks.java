package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.io.File;
import java.io.IOException;

public final class QuoteSourceChecks {
    private static int assertions;
    private static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }
    @FunctionalInterface interface Action { void run() throws Exception; }
    private static void reject(Action work, String reason) throws Exception {
        try { work.run(); throw new AssertionError(reason); }
        catch (IOException expected) { assertions++; }
    }
    public static void main(String[] args) throws Exception {
        File folder = new File(args[0]); check(folder.mkdirs(), "Source fixture folder");
        File nativeImage = new File(folder, "native.image");
        java.nio.file.Files.write(nativeImage.toPath(), new byte[]{1,2,3,4});
        g61.k0.path = nativeImage.getAbsolutePath();
        var context = new FeatureContext();
        var owner = new DeferredCleanup() { public void close() { } public boolean cleanupComplete() { return true; } };
        var media = new QuoteSourceMedia(context, new Application(), owner);
        var footer = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter();
        var tag = new com.tencent.mm.storage.ca();
        tag.a = new com.tencent.mm.storage.f9(); footer.N.tag = tag;
        com.tencent.mm.storage.g9.row = tag.a;
        var source = media.capture(footer);
        check(source != null && source.localId() == 10 && source.serverId() == 20 && source.talker().equals("fixed@chatroom"),
                "Capture reads only exact native scalar identity");
        File own = new File(folder, "own.image");
        var input = media.prepare(source, own, () -> true);
        check(input.fileId().equals("big-file") && input.aesKey().equals("aes-key")
                && input.md5().equals(y95.a.md5) && input.fileType().equals("1")
                && y95.a.seen.equals("<msg><img /></msg>"), "Native XML parser maps big descriptor/type and strips group sender prefix");
        check(own.length() == 4 && nativeImage.length() == 4 && !own.equals(nativeImage), "Read-only source becomes a distinct bounded feature copy");
        check(input.toString().equals("QuoteImageInput"), "Descriptor string cannot expose CDN credentials");
        y95.a.big = "";
        input = media.prepare(source, own, () -> true);
        check(input.fileId().equals("mid-file") && input.fileType().equals("2"), "Compressed descriptor fallback uses native mid ID and type");
        File remote = new File(folder, "remote.image");
        check(remote.createNewFile(), "Remote destination is an empty feature file");
        g61.k0.path = null;
        input = media.prepare(source, remote, () -> true);
        check(input.fileId().equals("mid-file") && input.fileType().equals("2")
                && input.localImage().equals(remote.getAbsolutePath()) && remote.length() == 0,
                "Native null cache result carries an exact download descriptor without publishing bytes");
        y95.a.big = "big-file";
        input = media.prepare(source, remote, () -> true);
        check(input.fileId().equals("big-file") && input.fileType().equals("1") && remote.length() == 0,
                "Remote original uses type one and leaves destination empty");
        reject(() -> media.prepare(source, own, () -> true), "Uncached source cannot reuse a nonempty destination");
        g61.a1.available = false;
        reject(() -> media.prepare(source, remote, () -> true), "Missing image storage is not a cache miss");
        g61.a1.available = true;
        zp0.j1.mediaReady = false;
        reject(() -> media.prepare(source, remote, () -> true), "Unavailable media storage is not a cache miss");
        zp0.j1.mediaReady = true;
        g61.k0.path = " ";
        reject(() -> media.prepare(source, remote, () -> true), "Blank path is not a proven cache miss");
        g61.k0.path = new File(folder, "missing.image").getAbsolutePath();
        reject(() -> media.prepare(source, remote, () -> true), "Nonempty broken cache path cannot silently download");
        g61.k0.path = null;
        reject(() -> media.prepare(source, remote, () -> false), "Retired remote source cannot be returned");
        java.util.concurrent.atomic.AtomicBoolean live = new java.util.concurrent.atomic.AtomicBoolean(true);
        g61.k0.read = () -> live.set(false);
        reject(() -> media.prepare(source, remote, live::get), "Retirement during native cache lookup cannot publish descriptor");
        g61.k0.read = () -> zp0.j1.mediaReady = false;
        reject(() -> media.prepare(source, remote, () -> true), "Media storage loss during lookup cannot become a cache miss");
        zp0.j1.mediaReady = true;
        g61.k0.read = () -> {};
        y95.a.key = "";
        reject(() -> media.prepare(source, remote, () -> true), "Remote fallback must still validate native descriptor");
        y95.a.key = "aes-key";
        g61.k0.path = nativeImage.getAbsolutePath();
        y95.a.key = ""; reject(() -> media.prepare(source, own, () -> true), "Missing AES key must reject"); y95.a.key = "aes-key";
        y95.a.md5 = "bad"; reject(() -> media.prepare(source, own, () -> true), "Malformed MD5 must reject"); y95.a.md5 = "0123456789abcdef0123456789abcdef";
        tag.a.field_msgId = 11; reject(() -> media.prepare(source, own, () -> true), "Server lookup must still match local ID"); tag.a.field_msgId = 10;
        tag.a.field_talker = "another"; reject(() -> media.prepare(source, own, () -> true), "Server lookup must match original talker"); tag.a.field_talker = "fixed@chatroom";
        tag.a.F = 4; check(media.capture(footer) == null, "Recalled original never captured");
        reject(() -> media.prepare(source, own, () -> true), "Recalled source cannot be prepared"); tag.a.F = 0;
        tag.a.field_isSend = 1; check(media.capture(footer) == null, "Only another person's source qualifies"); tag.a.field_isSend = 0;
        android.graphics.BitmapFactory.width = 17000;
        reject(() -> media.prepare(source, own, () -> true), "Oversized source dimensions reject before pixel decoding");
        android.graphics.BitmapFactory.width = 100;
        reject(() -> QuoteSourceMedia.copy(new java.io.ByteArrayInputStream(new byte[]{1}), own, () -> false), "Canceled copy never publishes");
        g61.k0.path = null;
        g61.k0.read = () -> com.nice.mm.runtime.host.HostDirectory.account = "account-b";
        try { media.prepare(source, remote, () -> true); throw new AssertionError("Account swap must reject remote descriptor"); }
        catch (IllegalStateException expected) { assertions++; }
        check(!media.currentIdentity() && media.capture(footer) == null, "Account swap invalidates captured source");
        System.out.println("PASS production source adapter: " + assertions + " assertions; native XML/storage/decode are doubles");
    }
}
