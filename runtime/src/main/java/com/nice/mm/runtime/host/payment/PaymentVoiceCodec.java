package com.nice.mm.runtime.host.payment;

import android.content.Context;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.io.File;
import me.yun.silk.AacCodec;
import me.yun.silk.SilkCodec;

/** Source codec bridge. JNI class names must remain stable for the bundled native implementation. */
final class PaymentVoiceCodec {
    private static final ResourceBudget CONVERSIONS = new ResourceBudget(1, 1, 1);
    private static volatile boolean loaded;
    private final FeatureContext owner;
    private final Context application;
    PaymentVoiceCodec(FeatureContext owner, Context context) {
        this.owner = owner;
        Context app = context.getApplicationContext();
        application = app == null ? context : app;
    }
    private static synchronized SilkCodec loadCodec(String moduleApk) throws Exception {
        if (!loaded) {
            String abi = android.os.Process.is64Bit() ? "arm64-v8a" : "armeabi-v7a";
            System.load(moduleApk + "!/lib/" + abi + "/libsilk_codec.so");
            loaded = true;
        }
        return new SilkCodec();
    }
    record Prepared(File file, int duration, File temporary) implements AutoCloseable {
        @Override public void close() throws Exception {
            if (temporary != null && temporary.exists() && !temporary.delete())
                throw new IllegalStateException("Payment voice temporary cleanup failed");
        }
    }
    Prepared prepare(File source) throws Exception {
        try (AutoCloseable permit = CONVERSIONS.reserve(owner.id(), 1)) {
            if (!owner.isActive()) return null;
            long deadline = android.os.SystemClock.elapsedRealtime() + 60000;
            SilkCodec codec = loadCodec(owner.moduleApkPath());
            long duration = codec.getDuration(source.getAbsolutePath());
            if (!owner.isActive() || Thread.currentThread().isInterrupted() || android.os.SystemClock.elapsedRealtime() >= deadline) return null;
            if (duration <= 0) duration = duration(source);
            if (!owner.isActive() || Thread.currentThread().isInterrupted() || android.os.SystemClock.elapsedRealtime() >= deadline || duration <= 0 || duration > 600000) return null;
            int fileType = codec.getFileType(source.getAbsolutePath());
            if (!owner.isActive() || Thread.currentThread().isInterrupted() || android.os.SystemClock.elapsedRealtime() >= deadline) return null;
            if (fileType == 1) return new Prepared(source, (int)duration, null);
            File target = File.createTempFile("nice_payment_voice_", ".silk", application.getCacheDir());
            boolean retained = false;
            try {
                int result = AacCodec.autoToSilkCompat(source.getAbsolutePath(), target.getAbsolutePath(), codec, 24000);
                if (result != 0 && owner.isActive() && !Thread.currentThread().isInterrupted() && android.os.SystemClock.elapsedRealtime() < deadline)
                    result = AacCodec.mp4ToSilk(source.getAbsolutePath(), target.getAbsolutePath(), codec, 24000);
                if (result != 0 || !owner.isActive() || Thread.currentThread().isInterrupted() || android.os.SystemClock.elapsedRealtime() >= deadline || target.length() <= 0 || target.length() > 10L * 1024 * 1024) return null;
                long actual = codec.getDuration(target.getAbsolutePath());
                if (!owner.isActive() || Thread.currentThread().isInterrupted() || android.os.SystemClock.elapsedRealtime() >= deadline || actual <= 0 || actual > 600000) return null;
                Prepared prepared = new Prepared(target, (int)actual, target);
                retained = true;
                return prepared;
            } finally {
                if (!retained && target.exists() && !target.delete())
                    owner.report(new IllegalStateException("Payment voice temporary cleanup failed"));
            }
        }
    }
    private static long duration(File file) throws Exception {
        android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String value = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            return value == null ? 0 : Long.parseLong(value);
        } finally { retriever.release(); }
    }
}
