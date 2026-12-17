package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

public final class QuoteSourceChecks {
    private static int assertions;
    private static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }
    @FunctionalInterface interface Action { void run() throws Exception; }
    private static void reject(Action work, String reason) throws Exception {
        try { work.run(); throw new AssertionError(reason); }
        catch (IOException expected) { assertions++; }
    }
    private static void imageFailure(Action work, String hint) throws Exception {
        try { work.run(); throw new AssertionError("Expected image failure: " + hint); }
        catch (QuoteSourceMedia.ImageFailure expected) {
            check(expected.hint.contains(hint), "Wrong failure hint: " + expected.hint);
        }
    }
    private static void gallery(QuoteSourceMedia media, com.nice.mm.core.xiaowei.QuoteXiaoweiOperation.Source source,
                                File original, File destination) throws Exception {
        var normal = g61.k0.normal;
        normal.a = 71; normal.q = 72; normal.o = 10; normal.b = 20;
        var hd = g61.k0.hd = new g61.a0();
        hd.a = 72; hd.e = original.getAbsolutePath();
        var queue = g61.j.queue;
        var results = new java.util.ArrayList<Boolean>();
        g61.k0.path = original.getAbsolutePath();
        var request = media.prepare(source, destination, () -> true).download();
        check(request != null && destination.length() == 0, "Incomplete HD record wins over a cached compressed copy");
        request.start(results::add);
        check(queue.mode == 1 && queue.adds == 1 && request.attached(), "Gallery takes the NORMAL record ID with HD mode");
        queue.listener.o(71, 10, source.talker(), 1, 0, request, 1, 2, null);
        queue.listener.d(71, 10, source.talker(), 1, 0, new Object(), 0, 0, null, null);
        queue.listener.d(72, 10, source.talker(), 1, 0, request, 0, 0, null, null);
        queue.listener.l(71, 11, source.talker(), 1, 0, request);
        queue.listener.l(71, 10, "other", 1, 0, request);
        queue.listener.l(71, 10, source.talker(), 0, 0, request);
        check(results.isEmpty() && request.attached(), "Ignore progress and foreign callbacks");
        queue.done(0); queue.done(0);
        check(results.equals(java.util.List.of(true)) && !request.attached(), "Only one owned completion");
        imageFailure(() -> media.prepare(source, destination, () -> true, request), "完整原图");
        hd.ready = true; normal.o++;
        imageFailure(() -> media.prepare(source, destination, () -> true, request), "记录不匹配");
        normal.o--; normal.b++;
        imageFailure(() -> media.prepare(source, destination, () -> true, request), "记录不匹配");
        normal.b--; normal.a++;
        imageFailure(() -> media.prepare(source, destination, () -> true, request), "已变化");
        normal.a--; normal.q++;
        imageFailure(() -> media.prepare(source, destination, () -> true, request), "已变化");
        normal.q--; String digest = y95.a.md5; y95.a.md5 = "a".repeat(32);
        imageFailure(() -> media.prepare(source, destination, () -> true, request), "已变化");
        y95.a.md5 = digest; com.tencent.mm.storage.g9.row.F = 4;
        reject(() -> media.prepare(source, destination, () -> true, request), "Recall during download");
        com.tencent.mm.storage.g9.row.F = 0;
        g61.k0.path = null;
        check(media.prepare(source, destination, () -> true, request).download() == null
                && Files.mismatch(original.toPath(), destination.toPath()) == -1, "Re-read HD even if M2 cannot read the normal record");
        check(media.prepare(source, destination, () -> true).download() == null && queue.adds == 1, "Cached HD skips registration");
        Files.delete(destination.toPath()); normal.q = 0;
        for (int code : new int[]{-1, -2, -3, -4}) {
            results.clear(); queue.code = code;
            var direct = media.prepare(source, destination, () -> true).download();
            direct.start(results::add);
            check(queue.mode == 0 && !direct.attached() && results.equals(java.util.List.of(code == -2)),
                    "Unlinked original uses the primary record, only completed tasks permit a re-read");
        }
        queue.code = 0; results.clear();
        var cancel = media.prepare(source, destination, () -> true).download();
        cancel.start(results::add); queue.listener.l(71, 10, source.talker(), 0, 0, cancel);
        check(results.equals(java.util.List.of(false)), "Native cancellation is terminal");
        var error = media.prepare(source, destination, () -> true).download();
        error.start(results::add); queue.done(-1);
        check(results.equals(java.util.List.of(false, false)), "Native error code is terminal");
        var closing = media.prepare(source, destination, () -> true).download();
        closing.start(results::add); closing.detach(); closing.detach(); queue.done(0);
        check(!closing.attached() && queue.removes == 1 && results.size() == 2, "Only own listener removed and late success ignored");
        g61.k0.normal = new g61.a0(); g61.k0.hd = null;
    }

    public static void main(String[] args) throws Exception {
        File folder = new File(args[0]); check(folder.mkdirs(), "Source fixture folder");
        File nativeImage = new File(folder, "native.image");
        byte[] plain = {'I','M','G',4};
        Files.write(nativeImage.toPath(), plain);
        g61.k0.path = nativeImage.getAbsolutePath();
        var context = new FeatureContext();
        var owner = new DeferredCleanup() { public void close() { } public boolean cleanupComplete() { return true; } };
        var media = new QuoteSourceMedia(context, new Application(), owner);
        var footer = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter();
        var tag = new com.tencent.mm.storage.ca();
        tag.a = new com.tencent.mm.storage.f9(); footer.N.tag = tag;
        com.tencent.mm.storage.g9.row = tag.a;
        tag.a.field_type = 1;
        tag.a.field_content = "wxid_sender:\nfirst line\nsecond line";
        footer.N.shown = false;
        check(!media.hasQuote(footer) && media.capture(footer) == null, "Hidden quote tag is an ordinary message");
        footer.N.shown = true;
        check(media.hasQuote(footer), "Visible quote enters source verification");
        var group = media.capture(footer);
        check(group.text() && media.prepare(group, null, () -> true).quotedText().equals("first line\nsecond line"),
                "Only the group sender prefix is removed");
        tag.a.field_isSend = 1; check(media.capture(footer) == null, "Reject own text"); tag.a.field_isSend = 0;
        tag.a.F = 4; reject(() -> media.prepare(group, null, () -> true), "Recall during read"); tag.a.F = 0;
        tag.a.field_content = "sender:\n   "; reject(() -> media.prepare(group, null, () -> true), "Empty quote");
        tag.a.field_content = "x".repeat(8193); reject(() -> media.prepare(group, null, () -> true), "Overlong quote");
        tag.a.field_type = 3; reject(() -> media.prepare(group, null, () -> true), "Row type changed");
        footer.A3 = () -> tag.a.field_talker;
        for (String excluded : new String[]{"weixin", "gh_account", "filehelper", "user@special"}) {
            tag.a.field_talker = excluded; tag.a.field_type = 1;
            check(media.capture(footer) == null, "Special or system account rejected");
        }
        tag.a.field_talker = "private"; tag.a.field_content = "title:\nhello";
        var direct = media.capture(footer);
        check(media.prepare(direct, null, () -> true).quotedText().equals(tag.a.field_content), "Private text kept intact");
        tag.a.field_type = 3; tag.a.field_content = "sender:\n<msg><img /></msg>";
        check(!media.capture(footer).text(), "Private image is a picture source");
        tag.a.field_talker = "fixed@chatroom"; footer.A3 = () -> "fixed@chatroom";
        var source = media.capture(footer);
        check(source != null && source.localId() == 10 && source.serverId() == 20 && source.talker().equals("fixed@chatroom"),
                "Capture reads only exact native scalar identity");
        File own = new File(folder, "own.image");
        var input = media.prepare(source, own, () -> true);
        check(input.fileId().equals("big-file") && input.aesKey().equals("aes-key")
                && input.md5().equals(y95.a.md5) && input.fileType().equals("1")
                && y95.a.seen.equals("<msg><img /></msg>"), "Native XML parser maps big descriptor/type and strips group sender prefix");
        check(own.length() == 4 && nativeImage.length() == 4 && !own.equals(nativeImage), "Read-only source becomes a distinct bounded feature copy");
        check(input.toString().equals("QuoteInput"), "Descriptor string cannot expose CDN credentials");
        byte[] wxam = {'w','x','g','f',0,0,0,1};
        Files.write(nativeImage.toPath(), wxam);
        input = media.prepare(source, own, () -> true);
        check(r72.z.calls == 1 && Arrays.equals(Files.readAllBytes(own.toPath()), r72.z.output)
                && Arrays.equals(Files.readAllBytes(nativeImage.toPath()), wxam), "Convert wxgf to a readable preview without touching the host cache");
        check(input.fileId().equals("big-file") && input.md5().equals(y95.a.md5), "Conversion preserves original edit identity");
        com.tencent.mm.vfs.z6.logical = new byte[]{'I','M','G',7};
        media.prepare(source, own, () -> true);
        check(Arrays.equals(Files.readAllBytes(own.toPath()), com.tencent.mm.vfs.z6.logical) && r72.z.calls == 1,
                "Read the VFS image even when a physical file exists at the same path");
        com.tencent.mm.vfs.z6.logical = null;
        com.tencent.mm.graphics.e.width = 16385;
        imageFailure(() -> media.prepare(source, own, () -> true), "尺寸超过限制");
        com.tencent.mm.graphics.e.width = 640;
        com.tencent.mm.vfs.z6.bytes = 16L * 1024 * 1024 + 1;
        imageFailure(() -> media.prepare(source, own, () -> true), "16 MiB");
        com.tencent.mm.vfs.z6.bytes = 0;
        var active = new java.util.concurrent.atomic.AtomicBoolean(true);
        com.tencent.mm.graphics.e.onBounds = () -> active.set(false);
        reject(() -> media.prepare(source, own, active::get), "Retirement during wxgf header read prevents conversion");
        check(r72.z.calls == 1, "Only admitted, current wxgf inputs reach conversion");
        com.tencent.mm.graphics.e.onBounds = () -> {};
        active.set(true); r72.z.during = () -> active.set(false);
        reject(() -> media.prepare(source, own, active::get), "Retired conversion cannot publish its output");
        check(!own.exists(), "Retired conversion output removed");
        r72.z.during = () -> { throw new IllegalStateException("private host error"); };
        imageFailure(() -> media.prepare(source, own, () -> true), "转换失败");
        check(!own.exists(), "Conversion exception discards partial output");
        r72.z.during = () -> {};
        r72.z.output = new byte[0];
        imageFailure(() -> media.prepare(source, own, () -> true), "转换失败");
        r72.z.output = new byte[]{0,1,2};
        imageFailure(() -> media.prepare(source, own, () -> true), "无法识别图片格式");
        check(!own.exists(), "Successful return with unreadable bytes cannot publish");
        r72.z.output = plain;
        com.tencent.mm.vfs.z6.bytes = QuoteXiaoweiProtocol.MAX_IMAGE_BYTES;
        media.prepare(source, own, () -> true);
        check(Arrays.equals(Files.readAllBytes(own.toPath()), plain), "Exact input limit accepted");
        com.tencent.mm.vfs.z6.bytes = 0;
        r72.z.during = () -> {
            try (var output = new java.io.RandomAccessFile(own, "rw")) {
                output.setLength(QuoteXiaoweiProtocol.MAX_IMAGE_BYTES + 1);
            } catch (IOException failure) { throw new AssertionError(failure); }
        };
        imageFailure(() -> media.prepare(source, own, () -> true), "16 MiB");
        check(!own.exists() && Arrays.equals(Files.readAllBytes(nativeImage.toPath()), wxam), "Oversized output discarded without deleting host media");
        r72.z.during = () -> {};
        Files.write(nativeImage.toPath(), new byte[]{'w','x','g'});
        imageFailure(() -> media.prepare(source, own, () -> true), "无法识别图片格式");
        Files.write(nativeImage.toPath(), plain);
        com.tencent.mm.vfs.z6.missing = true;
        media.prepare(source, own, () -> true);
        check(Arrays.equals(Files.readAllBytes(own.toPath()), plain), "Unmapped readable download falls back to its plain file");
        com.tencent.mm.vfs.z6.missing = false;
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
        gallery(media, source, nativeImage, new File(folder, "gallery.image"));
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
        android.graphics.BitmapFactory.width = 8000;
        android.graphics.BitmapFactory.height = 4000;
        media.prepare(source, own, () -> true);
        check(own.length() == plain.length, "Exact pixel limit accepted");
        android.graphics.BitmapFactory.height++;
        imageFailure(() -> media.prepare(source, own, () -> true), "尺寸超过限制");
        android.graphics.BitmapFactory.height = 50;
        android.graphics.BitmapFactory.width = 17000;
        imageFailure(() -> media.prepare(source, own, () -> true), "尺寸超过限制");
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
