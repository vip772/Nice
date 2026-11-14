package com.nice.mm.runtime;

import android.os.Handler;
import com.nice.mm.runtime.host.forward.ForwardVoices;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static com.nice.mm.runtime.ForwardChecks.*;

/** Real voice owner/worker/queue, with native timer and path bodies replaced by reviewed fixtures. */
public final class ForwardVoiceChecks {
    private static boolean send(ForwardVoices voices, String source, int duration) throws Exception {
        var result = new AtomicBoolean();
        var failure = new AtomicReference<Throwable>();
        var worker = new Thread(() -> {
            try { result.set(voices.send("friend", source, duration)); }
            catch (Throwable error) { failure.set(error); }
        });
        worker.start();
        while (worker.isAlive()) { Handler.drain(); worker.join(2); }
        if (failure.get() != null) throw new AssertionError(failure.get());
        return result.get();
    }

    private static void removed(int expected) throws Exception {
        for (int attempt = 0; attempt < 200 && v61.d1.removed < expected; attempt++) Thread.sleep(2);
        check(v61.d1.removed == expected, "Voice rollback completes once");
    }

    public static void main(String[] args) throws Exception {
        try (var s = new Session(false)) {
            s.enable(); s.healthy();
            var voices = s.host.getVoices();
            var source = Path.of(System.getProperty("nice.install.files"), "forward-source.amr");
            Files.write(source, new byte[] {35, 33, 65, 77, 82, 10});
            try {
                for (int duration : new int[] {1, 60_000, 60_001}) {
                    v61.d1.order.clear();
                    check(send(voices, source.toString(), duration), "Looper-bound request accepted");
                    check(v61.d1.order.equals(List.of("start", "path-create", "finish", duration > 60_000 ? "cdn" : "normal")), "File/register/construct order");
                    check(v61.d1.duration == Math.min(duration, 60_000), "Display duration bounded");
                    var destination = Path.of(System.getProperty("nice.install.files"), v61.o.name);
                    check(java.util.Arrays.equals(Files.readAllBytes(source), Files.readAllBytes(destination)), "Copied voice unchanged");
                    Files.delete(destination);
                }
                Files.write(source, new byte[460_000]);
                check(send(voices, source.toString(), 1000) && v61.o.cdn, "Large voice selects CDN");
                Files.delete(Path.of(System.getProperty("nice.install.files"), v61.o.name));
                int before = v61.d1.removed;
                v61.d1.failFinish = true;
                try { check(!send(voices, source.toString(), 1000), "Finish refusal"); }
                finally { v61.d1.failFinish = false; }
                removed(before + 1);
                com.tencent.mm.modelbase.r1.failing = true;
                try { check(!send(voices, source.toString(), 1000), "Queue refusal"); }
                finally { com.tencent.mm.modelbase.r1.failing = false; }
                removed(before + 2);
                Handler.rejecting = true;
                try { check(!send(voices, source.toString(), 1000), "UI queue refusal"); }
                finally { Handler.rejecting = false; }
                removed(before + 3); s.errors.clear();
                var worker = new Thread(() -> voices.send("friend", source.toString(), 1000));
                worker.start();
                for (int attempt = 0; attempt < 500 && Handler.pending() == 0; attempt++) Thread.sleep(2);
                worker.interrupt(); worker.join(2000); Handler.drain();
                check(!worker.isAlive(), "Interrupted wait exits and queued constructor stays canceled");
                removed(before + 4);
                wb0.b.voicePath = source.toString();
                check(voices.resolvePath(new com.tencent.mm.storage.e9(), "absent").equals(source.toString()), "Original message path preferred");
                wb0.b.voicePathFails = true;
                var fallback = Path.of(System.getProperty("nice.install.files"), "legacy"); Files.write(fallback, new byte[] {1});
                try { check(voices.resolvePath(new com.tencent.mm.storage.e9(), "legacy").equals(fallback.toString()), "Legacy path fallback"); }
                finally { Files.delete(fallback); wb0.b.voicePathFails = false; wb0.b.voicePath = ""; }
                s.healthy();
            } finally { Files.deleteIfExists(source); }
        }
        System.out.println("PASS production forward voice: UI Looper construction, worker-only network/file work, durations/CDN, queue/finish/rejection/interrupt rollback, original-message path and fallback");
    }
}
