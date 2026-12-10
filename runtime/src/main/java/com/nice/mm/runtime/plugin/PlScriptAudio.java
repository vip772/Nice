package com.nice.mm.runtime.plugin;

import bsh.ExecutionBudget;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import me.yun.silk.AacCodec;
import me.yun.silk.SilkCodec;

/** Bounded local media operations for one explicitly opted-in host interpreter. */
public final class PlScriptAudio {
    private final PluginApi api;
    // Worker-only pointer to the active pipeline or cleanup debt. The owner retains the lease.
    private PlAacEncoder pendingAudio;

    PlScriptAudio(PluginApi api) { this.api = api; }

    public int getFileType(String filePath) {
        checkMediaWorker();
        String input = mediaPath(filePath);
        checkMediaWorker();
        if (input == null) return 0;
        int type;
        try { type = SilkCodec.open().getFileType(input); }
        catch (RuntimeException | LinkageError unavailable) { type = 0; }
        checkMediaWorker();
        return type;
    }

    public Map<String, Integer> getAudioInfo(String filePath) {
        checkMediaWorker();
        String input = mediaPath(filePath);
        checkMediaWorker();
        if (input == null || !audioReady()) return Map.of();
        AacCodec.AudioInfo info;
        try { info = AacCodec.getAudioInfo(input); }
        catch (RuntimeException | LinkageError unavailable) { info = null; }
        checkMediaWorker();
        if (info == null) return Map.of();
        Map<String, Integer> result = new LinkedHashMap<>(2);
        result.put("sampleRate", info.getSampleRate());
        result.put("channelCount", info.getChannelCount());
        return result;
    }

    public long getDuration(String filePath) {
        checkMediaWorker();
        String input = mediaPath(filePath);
        checkMediaWorker();
        if (input == null) return 0L;
        long duration;
        try { duration = SilkCodec.open().getDuration(input); }
        catch (RuntimeException | LinkageError unavailable) { duration = 0L; }
        checkMediaWorker();
        return duration;
    }

    public long getDurationLimited(String filePath) {
        return Math.min(getDuration(filePath), SilkCodec.MAX_DURATION_MS);
    }

    public String getErrorMessage(int code) {
        api.owner.check();
        return switch (code) {
            case 0 -> "成功";
            case -1 -> "无法获取文件扩展名";
            case -2 -> "不支持的音频格式";
            case -3 -> "PCM 转 Silk 需要额外参数";
            case -4 -> "输入已经是 PCM 格式";
            case -5 -> "输入已经是 Silk 格式";
            case -10 -> "输出必须是 .silk 或 .slk";
            case -11 -> "输出必须是 .mp3";
            case -12 -> "输出必须是 .pcm 或 .raw";
            case -13 -> "文件格式与方法不匹配";
            case -301 -> "MP3 解码错误";
            case -302 -> "MP3 文件错误";
            case -401 -> "OGG 解码错误";
            case -402 -> "OGG 文件错误";
            case -501 -> "WAV 解码错误";
            case -502 -> "WAV 文件错误";
            case -601 -> "FLAC 解码错误";
            case -602 -> "FLAC 文件错误";
            case -701, -703 -> "PCM 参数错误";
            case -702 -> "PCM 文件错误";
            case -801 -> "AAC/M4A 解码错误 (文件不存在)";
            case -802 -> "AAC/M4A 解码错误 (未找到音频轨道)";
            case -803 -> "AAC/M4A 解码错误 (格式不支持)";
            case -804 -> "音频解码已取消";
            case -2000 -> "M4A/AAC 转 Silk 错误 (解码失败)";
            default -> AacCodec.getErrorMessage(code);
        };
    }

    public int decodeAacFile(String filePath, String pcmPath) throws Exception {
        checkMediaWorker();
        String input = mediaPath(filePath);
        checkMediaWorker();
        if (input == null) return -801;
        String name = mediaName(pcmPath);
        if (name == null) return -12;
        int code;
        try (AutoCloseable waiting = ExecutionBudget.blocking()) {
            PluginFiles files = api.files();
            Path source = Path.of(input), target = files.mediaOutput(name);
            if (source.equals(target)) code = -12;
            else if (!audioReady()) code = -803;
            else code = files.writeMedia(target, (stage, limit) -> decodeFile(source, stage, limit), this::heldStage);
        } catch (IOException | InvalidPathException | SecurityException unavailable) { code = -12; }
        checkMediaWorker();
        return code;
    }

    private int decodeFile(Path source, Path stage, long limit) {
        PlAacEncoder slot = reserveAudio();
        if (slot == null) return -803;
        int code = -803;
        try { code = slot.decode(source, stage, limit, api.owner::active).getCode(); }
        catch (IOException | RuntimeException | LinkageError unavailable) { code = -803; }
        finally { if (!finishAudio(slot, stage)) code = -803; }
        return code;
    }

    public int encodePcmToAac(String input, String output, int sampleRate, int channels) throws Exception {
        return encodePcm(input, output, sampleRate, channels, false, -11);
    }

    public int pcmToAac(String input, String output, int sampleRate, int channels) throws Exception {
        return encodePcm(input, output, sampleRate, channels, false, -901);
    }

    public int encodePcmToM4a(String input, String output, int sampleRate, int channels) throws Exception {
        return encodePcm(input, output, sampleRate, channels, true, -911);
    }

    public int pcmToM4a(String input, String output, int sampleRate, int channels) throws Exception {
        return encodePcmToM4a(input, output, sampleRate, channels);
    }

    private int encodePcm(String filePath, String destination, int sampleRate, int channels,
                          boolean m4a, int missingOutput) throws Exception {
        checkMediaWorker();
        String input = mediaPath(filePath);
        checkMediaWorker();
        if (input == null) return m4a ? -911 : -901;
        String output = mediaName(destination);
        if (output == null) return missingOutput;
        int rate = sampleRate > 0 ? sampleRate : 44100, count = channels > 0 ? channels : 1;
        int failure = m4a ? -912 : -902;
        int result;
        try (AutoCloseable waiting = ExecutionBudget.blocking()) {
            PluginFiles files = api.files();
            Path source = Path.of(input), target = files.mediaOutput(output);
            if (source.equals(target) || !audioReady()) result = failure;
            else result = files.writeMedia(target,
                    (stage, limit) -> encodeFile(reserveAudio(), source, stage, limit, rate, count, m4a, failure),
                    this::heldStage);
        } catch (IOException | InvalidPathException | SecurityException unavailable) { result = failure; }
        checkMediaWorker();
        return result;
    }

    // PL accepts hz here but uses the decoder's effective rate and one channel for all four forms.
    public int mp4ToAac(String input, String output, int hz) throws Exception {
        return transcode(input, output, false);
    }

    public int mp4ToM4a(String input, String output, int hz) throws Exception {
        return transcode(input, output, true);
    }

    public int m4aToAac(String input, String output, int hz) throws Exception {
        return mp4ToAac(input, output, hz);
    }

    public int m4aToM4a(String input, String output, int hz) throws Exception {
        return mp4ToM4a(input, output, hz);
    }

    private int transcode(String input, String output, boolean m4a) throws Exception {
        checkMediaWorker();
        String source = mediaPath(input);
        checkMediaWorker();
        if (source == null) return -801;
        String name = mediaName(output);
        if (name == null) return m4a ? -911 : -901;
        int failure = m4a ? -1061 : -1051, result;
        try (AutoCloseable waiting = ExecutionBudget.blocking()) {
            PluginFiles files = api.files();
            Path from = Path.of(source), target = files.mediaOutput(name);
            result = from.equals(target) || !audioReady() ? failure : transcodeFile(files, from, target, m4a, failure);
        } catch (IOException | InvalidPathException | SecurityException unavailable) { result = failure; }
        checkMediaWorker();
        return result;
    }

    private int transcodeFile(PluginFiles files, Path from, Path target, boolean m4a, int failure) throws IOException {
        PlAacEncoder slot = reserveAudio();
        if (slot == null) return failure;
        try {
            var pcm = files.stageMediaPcm(target, PlAacEncoder.minimumOutputBytes(m4a));
            slot.ownScratch(pcm.path());
            AacCodec.PcmDecodeResult decoded;
            try { decoded = slot.decode(from, pcm.path(), pcm.limit(), api.owner::active); }
            catch (IOException | RuntimeException | LinkageError unavailable) { return -2803; }
            if (decoded.getCode() != 0) return decoded.getCode() - 2000;
            checkMediaWorker();
            return files.writeMedia(target,
                    (stage, limit) -> encodeFile(slot, pcm.path(), stage, limit, decoded.getSampleRate(), 1,
                            m4a, m4a ? -912 : -902), this::heldStage);
        } finally {
            if (slot.inUse()) finishAudio(slot, null);
        }
    }

    private int encodeFile(PlAacEncoder slot, Path source, Path stage, long limit, int rate, int channels,
                           boolean m4a, int failure) {
        if (slot == null) return failure;
        int result = 0;
        try { slot.encode(source, stage, rate, channels, limit, m4a, api.owner::active); }
        catch (IOException | RuntimeException | LinkageError unavailable) { result = failure; }
        finally { if (!finishAudio(slot, stage)) result = failure; }
        return result;
    }

    private PlAacEncoder reserveAudio() {
        // Reserve before creating native objects. All admitted operations are on this owner's worker.
        try { return pendingAudio = api.owner.own(new PlAacEncoder()); }
        catch (Exception rejected) { return null; }
    }

    private boolean heldStage(Path stage) { return pendingAudio != null && pendingAudio.holdsStage(stage); }

    private boolean finishAudio(PlAacEncoder slot, Path stage) {
        slot.finished(stage);
        return audioReady();
    }

    private boolean audioReady() {
        PlAacEncoder held = pendingAudio;
        if (held == null) return true;
        // Retry before path/quota staging: a failed native stage remains visible to the scan.
        try { api.owner.release(held); }
        catch (Exception | LinkageError failure) { return false; }
        if (!held.cleanupComplete()) return false;
        pendingAudio = null;
        return true;
    }

    private static String mediaName(String value) {
        if (value == null || value.length() > 4096) return null;
        String name = PlScriptCompatibility.trimSpaces(value);
        return name.isEmpty() ? null : name;
    }

    private String mediaPath(String filePath) {
        String name = mediaName(filePath);
        if (name == null) return null;
        try { return api.files().mediaInput(name).toString(); }
        catch (IOException | InvalidPathException | SecurityException unavailable) { return null; }
    }

    private void checkMediaWorker() {
        api.owner.requireEnteredWorker();
        if (Thread.currentThread().isInterrupted()) throw new RejectedExecutionException("Plugin media cancelled");
    }

    public int aacToPcm(String source, String target) throws Exception { return decodeAacFile(source, target); }
    public int m4aToPcm(String source, String target) throws Exception { return decodeAacFile(source, target); }
    public int decodeM4aFile(String source, String target) throws Exception { return decodeAacFile(source, target); }
}
