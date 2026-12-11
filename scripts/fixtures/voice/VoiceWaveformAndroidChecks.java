package com.nice.mm;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;
import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Independent app_process check of the production waveform decoder; does not start or inject Nice/WeChat. */
public final class VoiceWaveformAndroidChecks {
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void analyze(Handler handler, File file, boolean silent, boolean unlink) throws Exception {
        try (var fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) {
            if (unlink) check(file.delete(), "synthetic source can be unlinked after open");
            long offset = Os.lseek(fd.getFileDescriptor(), 11, OsConstants.SEEK_SET);
            var done = new CountDownLatch(1);
            var result = new AtomicReference<float[]>();
            var pending = VoiceWaveform.INSTANCE.request(fd, 2000, handler, (request, peaks) -> {
                result.set(peaks); done.countDown();
                return kotlin.Unit.INSTANCE;
            });
            check(pending != null, "one preview has decode capacity");
            try (pending) {
                check(done.await(24, TimeUnit.SECONDS), "bounded background analysis completes");
                check(Os.lseek(fd.getFileDescriptor(), 0, OsConstants.SEEK_CUR) == offset,
                        "analysis neither seeks nor closes the original playback fd");
            }
            float[] peaks = result.get();
            check(peaks != null && peaks.length >= 30 && peaks.length <= 48, file.getName() + " has audio bins");
            float peak = 0f, head = 0f, middle = 0f, tail = 0f;
            for (int i = 0; i < peaks.length; i++) {
                peak = Math.max(peak, peaks[i]);
                if (i < peaks.length / 5) head = Math.max(head, peaks[i]);
                else if (i > peaks.length * 2 / 5 && i < peaks.length * 3 / 5) middle = Math.max(middle, peaks[i]);
                else if (i > peaks.length * 4 / 5) tail = Math.max(tail, peaks[i]);
                if (silent) check(peaks[i] == 0f, "actual silence is a zero waveform, not an error");
            }
            // Lossy codecs may place the global peak in an adjacent bin; test the quiet/low/high order.
            if (!silent) check(peak == 1f && middle < head && head < tail,
                    "normalized waveform follows the synthetic envelope: " + head + "/" + middle + "/" + tail);
            System.out.println("PASS " + file.getName() + " bins=" + peaks.length
                    + " head/mid/tail=" + head + "/" + middle + "/" + tail + " offset=" + offset);
        }
    }

    static void checkCapacity(Handler handler, File file) throws Exception {
        // Occupy the real worker deterministically without adding a hook or test API to production.
        var workerField = VoiceWaveform.class.getDeclaredField("workers");
        workerField.setAccessible(true);
        var worker = (java.util.concurrent.ThreadPoolExecutor) workerField.get(null);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        worker.execute(() -> {
            entered.countDown();
            try { release.await(10, TimeUnit.SECONDS); }
            catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
        });
        try (var fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) {
            check(entered.await(5, TimeUnit.SECONDS), "the real waveform worker is occupied");
            var callbacks = new java.util.concurrent.atomic.AtomicInteger();
            kotlin.jvm.functions.Function2<VoiceWaveform.Request, float[], kotlin.Unit> unexpected = (request, peaks) -> {
                callbacks.incrementAndGet(); return kotlin.Unit.INSTANCE;
            };
            var queued = VoiceWaveform.INSTANCE.request(fd, 2000, handler, unexpected);
            check(queued != null && worker.getQueue().size() == 1, "one replacement may queue");
            check(VoiceWaveform.INSTANCE.request(fd, 2000, handler, unexpected) == null, "third request is rejected");
            queued.close();
            check(worker.getQueue().isEmpty() && Os.fstat(fd.getFileDescriptor()).st_size > 0,
                    "cancel removes the queued job without closing the caller fd");
            release.countDown();
            analyze(handler, file, true, false);
            check(callbacks.get() == 0, "rejected and canceled work do not publish");
            System.out.println("PASS capacity: third request rejected, queued cancellation frees slot, later decode recovers");
        } finally { release.countDown(); }
    }

    public static void main(String[] args) {
        try { run(args); }
        catch (Throwable failure) { failure.printStackTrace(System.err); System.exit(1); }
        System.exit(0); // CLI fixture only; do not wait for the app worker's idle timeout.
    }

    private static void run(String[] args) throws Exception {
        check(args.length >= 1, "usage: VoiceWaveformAndroidChecks fixture-directory [optional --compressed-only] [compressed fixture filenames]");
        var thread = new HandlerThread("waveform-test-callback");
        thread.start();
        try {
            var handler = new Handler(thread.getLooper());
            var directory = new File(args[0]);
            boolean compressedOnly = args.length > 1 && args[1].equals("--compressed-only");
            if (!compressedOnly) {
                analyze(handler, new File(directory, "shape.wav"), false, true);
                checkCapacity(handler, new File(directory, "silent.wav"));
            }
            for (int i = compressedOnly ? 2 : 1; i < args.length; i++) {
                System.out.println("Checking " + args[i]);
                analyze(handler, new File(directory, args[i]), false, false);
            }
        } finally {
            thread.quitSafely();
            thread.join(5000);
        }
    }
}
