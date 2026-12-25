package me.yun.silk;

import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

/** JNI double only; no decoder is run in the script service tests. */
public final class SilkCodec {
    public static final long MAX_DURATION_MS = 60_000L;
    public static volatile ToLongFunction<String> duration = path -> 0;
    public static volatile ToIntFunction<String> reader = path -> 0;
    public static SilkCodec open() { return new SilkCodec(); }
    public long getDuration(String path) { return duration.applyAsLong(path); }
    public int getFileType(String path) { return reader.applyAsInt(path); }
    // Required only to compile the real AacCodec against the JNI boundary; this suite never invokes them.
    public int mp3ToPcm(String in, String out) { throw unsupported(); }
    public int wavToPcm(String in, String out) { throw unsupported(); }
    public int flacToPcm(String in, String out) { throw unsupported(); }
    public int oggToPcm(String in, String out) { throw unsupported(); }
    public int autoToPcm(String in, String out) { throw unsupported(); }
    public int oggToSilk(String in, String out, int rate) { throw unsupported(); }
    public int autoToSilk(String in, String out, int rate) { throw unsupported(); }
    public int silkToPcm(String in, String out, int rate) { throw unsupported(); }
    public int pcmToPanelSilk(String in, String out, int hz, int limit, java.util.function.BooleanSupplier active) { throw unsupported(); }
    public int pcmToSilk(String in, String out, int rate, int pcmRate, int channels) { throw unsupported(); }
    private static AssertionError unsupported() { return new AssertionError("Unexpected JNI call"); }
}
