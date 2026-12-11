package com.nice.mm.runtime;

import android.media.MediaPlayer;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import com.nice.mm.ForwardVoicePlayer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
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
    public static void main(String[] ignored) throws Throwable {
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
            onUi(() -> player.load(ParcelFileDescriptor.open(clip, ParcelFileDescriptor.MODE_READ_ONLY), 2000, true));
            var favorite = ready(first);
            check(first.released && favorite.starts == 1 && player.getPlaying(), "Existing favorite/forward preview retains autoplay");
        } finally { Files.deleteIfExists(clip.toPath()); }
        check(MediaPlayer.last.released && ParcelFileDescriptor.opened.get() == 0 && Handler.pending() == 0,
                "Window close releases the player, descriptor and callbacks");
        System.out.println("PASS real app player manual playback, capped speed-aware waveform clock, seek/pause, favorite autoplay and cleanup; Android media body is a double");
    }
}
