package com.nice.mm.runtime;

import android.media.MediaPlayer;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import com.nice.mm.ForwardVoicePlayer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import static com.nice.mm.VoicePlaybackPanelKt.voiceBeatLevel;
import static com.nice.mm.runtime.ForwardChecks.*;

/** Actual player logic with the documented MediaPlayer callbacks and start/speed contract. */
public final class ForwardVoicePlayerChecks {
    static MediaPlayer ready(MediaPlayer previous) throws Throwable {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (true) {
            Handler.drain();
            var media = MediaPlayer.last;
            if (media != null && media != previous && media.prepareCalls == 1) {
                onUi(media::completePreparation);
                return media;
            }
            check(System.nanoTime() < deadline, "MediaPlayer preparation reached the main lane");
            Thread.sleep(1);
        }
    }
    private static void beatLevels() {
        var envelope = new float[]{0f, .25f, 1f, 0f};
        check(voiceBeatLevel(envelope, 0f) == 0f && voiceBeatLevel(envelope, 1f) == 0f,
                "The real silent ends remain silent");
        check(voiceBeatLevel(envelope, .375f) == .5f && voiceBeatLevel(envelope, .625f) == 1f,
                "Quiet and loud PCM peaks produce different vertical levels");
        check(Math.abs(voiceBeatLevel(envelope, .5f) - Math.sqrt(.625f)) < 1e-6,
                "Neighboring PCM levels interpolate continuously between bins");
        var shortClip = new float[]{.25f};
        check(voiceBeatLevel(shortClip, 0f) == .5f && voiceBeatLevel(shortClip, 1f) == .5f,
                "A one-bin recording does not invent motion");
    }
    public static void main(String[] ignored) throws Throwable {
        beatLevels();
        var clip = Files.createTempFile(Path.of(System.getProperty("nice.install.files")), "player", ".amr").toFile();
        try (var player = new ForwardVoicePlayer()) {
            onUi(() -> player.load(ParcelFileDescriptor.open(clip, ParcelFileDescriptor.MODE_READ_ONLY), 2000, false));
            var first = ready(null);
            check(player.getPrepared() && player.getDuration() == 2320 && !player.getPlaying() && first.starts == 0,
                    "Prepare automatically without audible start; use the media duration");
            onUi(() -> player.selectRate(1.5f));
            check(first.speedStarts == 0 && !player.getPlaying(), "While paused, changing speed cannot start playback");
            onUi(player::toggle);
            check(player.getPlaying() && first.speedStarts == 1 && first.starts == 0 && first.speed == 1.5f,
                    "Play starts directly at the selected speed");
            onUi(() -> {
                long beforeSeek = SystemClock.uptimeMillis();
                player.seekTo(1100);
                int reads = first.positionReads;
                long frame = SystemClock.uptimeMillis() + 100;
                check(player.waveformPosition(beforeSeek) == 1100f, "Seek starts the waveform at the new cursor immediately");
                check(player.waveformPosition(frame) >= 1250f && player.waveformPosition(frame) <= 1475f,
                        "The waveform moves between ticks at applied 1.5x speed");
                check(player.waveformPosition(frame + 2000) == 1475f && first.positionReads == reads,
                        "Frame drawing is capped at one tick and never calls the media backend");
                player.seekTo(2300);
                check(player.waveformPosition(frame + 2000) == 2320f, "Waveform cannot pass actual duration");
                check(first.position == 2300 && player.getPosition() == 2300, "Player seek and media position agree");
                first.position = 2310;
                player.visible(false);
                check(player.waveformPosition(frame + 2000) == 2310f, "Pause samples once and stops the waveform immediately");
            });
            check(!player.getPlaying() && first.pauses == 1, "Losing foreground stops updates and pauses playback");
            onUi(() -> {
                player.visible(true); first.rejectSpeed = true; player.selectRate(2.0f); player.toggle();
            });
            check(first.starts == 1 && player.getRateUnavailable() && player.getRate() == 1.5f,
                    "A failed speed change falls back to the applied rate and reports it");
            onUi(first::completePlayback);
            check(!player.getPlaying() && player.getPosition() == 0 && first.position == 0,
                    "Natural completion exits the playing-only beat state and resets progress");
            onUi(() -> player.load(ParcelFileDescriptor.open(clip, ParcelFileDescriptor.MODE_READ_ONLY), 2000, true));
            var favorite = ready(first);
            check(first.released && favorite.starts == 1 && player.getPlaying(), "Existing favorite/forward preview retains autoplay");
        } finally { Files.deleteIfExists(clip.toPath()); }
        check(MediaPlayer.last.released && ParcelFileDescriptor.opened.get() == 0 && Handler.pending() == 0,
                "Window close releases the player, descriptor and callbacks");
        System.out.println("PASS real app player manual playback, PCM beat levels, capped speed-aware clock, seek/pause/completion, favorite autoplay and cleanup; Android media body is a double");
    }
}
