package com.nice.mm.runtime;

import android.media.MediaPlayer;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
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
            onUi(() -> player.seekTo(1100));
            check(first.position == 1100 && player.getPosition() == 1100, "Playback position and media seek agree");
            onUi(() -> player.visible(false));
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
        System.out.println("PASS real app player manual start/pause/seek/speed/failure/foreground, favorite autoplay and cleanup; Android media body is a double");
    }
}
