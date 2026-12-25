package me.yun.silk;

import java.util.function.Function;

/** Explicit Android media boundary for the plugin-only behavior check. */
public final class AacCodec {
    public static volatile Function<String, AudioInfo> reader = path -> null;
    public static AudioInfo getAudioInfo(String path) { return reader.apply(path); }
    @FunctionalInterface public interface Decoder { int decode(String input, String output, long limit); }
    public static volatile Decoder decoder = (input, output, limit) -> -803;
    public static String getErrorMessage(int code) { return "错误码: " + code + " → 未知错误"; }
    public static PcmDecodeResult decodeVoiceToMonoPcm(String input, String output, long maxBytes) {
        return new PcmDecodeResult(decoder.decode(input, output, maxBytes));
    }
    public static final class OwnedMonoDecoder implements AutoCloseable {
        public long getAudioBytes() { return 0; }
        public PcmDecodeResult decode(String input, String output, long maxBytes, java.util.function.BooleanSupplier active) {
            return active.getAsBoolean() ? decodeVoiceToMonoPcm(input, output, maxBytes) : new PcmDecodeResult(-804);
        }
        public void close() {}
    }
    public record PcmDecodeResult(int code) { public int getCode() { return code; } public int getSampleRate() { return 44100; } }
    public record AudioInfo(int sampleRate, int channelCount) {
        public int getSampleRate() { return sampleRate; }
        public int getChannelCount() { return channelCount; }
    }
}
