package com.nice.mm.runtime;

import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.os.Handler;
import com.nice.mm.core.feature.HomeExtensionSettings;
import com.nice.mm.runtime.host.home.HomeExecutor;
import com.nice.mm.runtime.host.home.HomeHandler;
import com.nice.mm.runtime.host.home.HomeMusicSong;
import com.nice.mm.runtime.host.home.HomeServices;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLDecoder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.net.URLStreamHandler;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.nice.mm.runtime.HomeExtensionChecks.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Run in its own JVM: no live network, host data, Android playback or credentials. */
public final class HomeMusicPlaybackChecks extends URLStreamHandler {
    private static final String STALE = "https://audio.invalid/expired";
    private static final String NEW = "https://audio.invalid/fresh";
    private static final AtomicInteger streams = new AtomicInteger();
    private static final AtomicReference<Throwable> unexpected = new AtomicReference<>();
    private static final AtomicReference<Gate> holdNext = new AtomicReference<>();
    private static final Thread UI = Thread.currentThread();

    private static JSONObject track(String source, String id, String url) {
        return new JSONObject().put("title", "Same title").put("artist", "Artist").put("lyric", "lyric")
            .put("source", source).put("id", id).put("url", url);
    }

    @Override protected URLConnection openConnection(URL url) {
        if (Thread.currentThread() == UI) unexpected.compareAndSet(null, new AssertionError("Network on UI"));
        return new HttpURLConnection(url) {
            final ByteArrayOutputStream body = new ByteArrayOutputStream();
            public void connect() {}
            public void disconnect() {}
            public boolean usingProxy() { return false; }
            public int getResponseCode() { return 200; }
            public ByteArrayOutputStream getOutputStream() { return body; }
            public InputStream getInputStream() {
                try {
                    return new ByteArrayInputStream(response(url, body.toString(UTF_8)).getBytes(UTF_8));
                } catch (Throwable failure) {
                    // A production resolver may convert a request failure to null.
                    unexpected.compareAndSet(null, failure);
                    throw failure;
                }
            }
        };
    }

    private static void await(CountDownLatch latch) {
        try { check(latch.await(6, TimeUnit.SECONDS), "Worker barrier timed out"); }
        catch (InterruptedException e) { throw new AssertionError(e); }
    }
    private static final class Gate implements AutoCloseable {
        final CountDownLatch entered = new CountDownLatch(1), resume = new CountDownLatch(1);
        Gate() { holdNext.set(this); }
        public void close() { resume.countDown(); }
    }
    private static String response(URL url, String body) {
        String q = url.getQuery();
        switch (url.getHost()) {
            case "music-api.gdstudio.xyz":
                if (q.contains("id=43&")) return "{url:'" + NEW + "/43',br:128}";
                check(q.contains("id=42&"), "Original aggregate ID");
                streams.incrementAndGet();
                Gate gate = holdNext.getAndSet(null);
                if (gate != null) {
                    gate.entered.countDown(); await(gate.resume);
                    return "{url:'" + NEW + "/late',br:128}";
                }
                if (q.contains("br=320")) return "{url:'" + NEW + "/high',br:320}";
                return new JSONObject().put("url", NEW).put("br", 128).toString();
            case "a.aa.cab":
                return "{data:{mid:'match',music:'" + NEW + "/aggregate'}}";
            case "interface3.music.163.com":
                check(q.contains("id=41&"), "Original NetEase ID");
                return "{data:[{url:'" + NEW + "/163'}]}";
            case "api.kuwo.cn":
                check(q.contains("mid=44&"), "Original Kuwo ID");
                return "{data:{url:'" + NEW + "/kuwo'}}";
            case "oiapi.net":
                check(url.getPath().endsWith("/MiGu_Music"), "Original service");
                if (q.contains("limit=")) return "{code:1,data:[{contentId:999},{contentId:45}]}";
                check(q.contains("&n=2&"), "Migu exact match, not first result");
                return "{code:1,data:{contentId:45,url:'" + NEW + "/migu'}}";
            case "u.y.qq.com":
                if (q != null) {
                    var req = new JSONObject(URLDecoder.decode(q.substring(5), UTF_8)).getJSONObject("req");
                    check(req.getString("method").equals("get_song_detail") &&
                        req.getJSONObject("param").getString("song_mid").equals("mid-46"), "QQ by MID, not title");
                    return "{req:{data:{track_info:{id:46,mid:'mid-46',file:{media_mid:'fixture'}}}}}";
                }
                var request = new JSONObject(body).getJSONObject("request");
                if (request.getString("method").equals("Obtain"))
                    return "{request:{data:{tracks:[{control:{ppurl:'fixture'}}]}}}";
                check(request.getJSONObject("param").getJSONArray("songlist").getJSONObject(0)
                    .getString("songMID").equals("mid-46"), "QQ stream must keep MID");
                return "{request:{data:{data:{Yun:{purl:'" + NEW + "/qq'}}}}}";
            default: throw new AssertionError("Unexpected request: " + url.getHost());
        }
    }
    private static Object enable(Session s, JSONArray favorites) throws Exception {
        s.values.put(HomeExtensionSettings.MUSIC.id(), true);
        s.values.put(HomeExtensionSettings.MUSIC_FAVORITES.id(), favorites.toString());
        s.enable(true);
        return call(active(), "getMusic");
    }
    private static void settle() throws Exception {
        HomeExecutor worker = (HomeExecutor) call(active(), "getWorker");
        waitFor(worker::cleanupComplete);
        Handler.drain();
        if (unexpected.get() != null) throw new AssertionError(unexpected.get());
    }
    private static MediaPlayer prepared(String url) throws Exception {
        settle();
        var player = MediaPlayer.latest;
        check(player != null && !player.closed && url.equals(player.url), "Expected " + url);
        player.ready(); Handler.drain();
        check(player.started, "Player started");
        return player;
    }
    public static void main(String[] args) throws Exception {
        var api = new HomeMusicPlaybackChecks();
        URL.setURLStreamHandlerFactory(protocol -> switch (protocol) {
            case "http", "https" -> api;
            default -> null;
        });
        try (var s = new Session()) {
            String favorites = new JSONArray().put(track("聚合网易云", "42", STALE)).toString();
            s.values.put(HomeExtensionSettings.MUSIC.id(), true);
            s.values.put(HomeExtensionSettings.MUSIC_FAVORITES.id(), favorites);
            s.enable(true);
            Object music = call(active(), "getMusic");
            SharedPreferences prefs = (SharedPreferences) call(active(), "getPreferences");
            call(music, "next", s.app);
            waitFor(() -> MediaPlayer.latest != null);
            MediaPlayer first = MediaPlayer.latest;
            if (STALE.equals(first.url)) {
                first.fail(); Handler.drain();
                throw new AssertionError("A saved expired URL reached MediaPlayer; resolutions=" + streams.get()
                    + ", released after error=" + first.closed);
            }
            check(NEW.equals(first.url) && streams.get() == 1, "Resolve by original ID, once");
            first.ready(); Handler.drain();
            check(first.started && NEW.equals(prefs.getString("url", "")), "Playing fresh URL");
            check(favorites.equals(prefs.getString("music_favorites", "")), "No playlist rewrite");
            var saved = call(music, "load", s.app);
            call(music, "play", s.app, saved, false);
            check(!first.started, "Pause");
            call(music, "play", s.app, saved, false);
            call(music, "next", s.app);
            first.finish(); settle();
            check(first.started && streams.get() == 1 && first == MediaPlayer.latest, "Resume and single-track loop");
            first.fail();
            call(music, "next", s.app);
            check(prepared(NEW) != first && first.closed && streams.get() == 2, "Retry after error without search");
        }
        System.out.println("PASS homepage music: expired -> one refresh, unchanged favorites, pause/resume, loop, error/retry");
        sources();
        restoreAndQuality();
        selections();
        capacity();
        check(MediaPlayer.created == MediaPlayer.released, "Every player released");
        check(unexpected.get() == null, "No unexpected network requests");
        System.out.println("PASS homepage music: all players released (" + MediaPlayer.released + ")");
    }

    private static void sources() throws Exception {
        try (var s = new Session()) {
            var favorites = new JSONArray().put(track("QQ音乐", "mid-46", STALE))
                .put(track("网易云", "41", STALE)).put(track("酷我", "44", STALE))
                .put(track("咪咕", "45", STALE)).put(track("聚合QQ", "match", STALE))
                .put(track("聚合网易云", "42", "")).put(track("QQ音乐", "", NEW + "/legacy"));
            var music = enable(s, favorites);
            var prefs = (SharedPreferences) call(active(), "getPreferences");
            int index = 0;
            for (String suffix : new String[]{"/qq", "/163", "/kuwo", "/migu", "/aggregate", "", "/legacy"}) {
                call(music, "next", s.app);
                prepared(NEW + suffix);
                var expected = favorites.getJSONObject(index++);
                check(expected.getString("source").equals(prefs.getString("source", "")) &&
                    expected.getString("id").equals(prefs.getString("source_id", "")), "Same provider and ID");
            }
            check(favorites.toString().equals(prefs.getString("music_favorites", "")), "Original collection intact");
        }
        System.out.println("PASS homepage music: six source routes, empty URL, legacy URL-only record");
    }
    private static void restoreAndQuality() throws Exception {
        for (String url : new String[]{STALE, ""}) try (var s = new Session()) {
            s.values.put(HomeExtensionSettings.URL.id(), url);
            s.values.put(HomeExtensionSettings.SOURCE.id(), "聚合网易云");
            s.values.put(HomeExtensionSettings.SOURCE_ID.id(), "42");
            s.values.put(HomeExtensionSettings.LYRIC.id(), "lyric");
            var music = enable(s, new JSONArray());
            var song = call(music, "cachedSong", s.app);
            check(song != null, "Recover ID even with no saved URL");
            call(music, "play", s.app, song, false);
            MediaPlayer normal = prepared(NEW);
            normal.position = 15500;
            call(music, "requestStream", song, 1);
            MediaPlayer high = prepared(NEW + "/high");
            check(normal.closed && high.position == 15500, "Quality change retains playback position");
            call(music, "requestStream", song, 2); // Provider returns only 128 kbps.
            settle();
            check(high == MediaPlayer.latest && high.started, "Keep playing if requested quality unavailable");
            var mismatch = new HomeMusicSong("Same title", "Artist", STALE, "", "", "聚合QQ", "other");
            call(music, "play", s.app, mismatch, false);
            settle();
            check(high == MediaPlayer.latest && high.started, "Reject different MID, never fall back to stale URL");
            var fresh = new HomeMusicSong("Search", "Artist", NEW + "/instant", "", "", "QQ音乐", "instant");
            call(music, "play", s.app, fresh, true);
            check((NEW + "/instant").equals(MediaPlayer.latest.url), "Search result skips redundant fetch");
            MediaPlayer.latest.fail(); settle();
            var prefs = (SharedPreferences) call(active(), "getPreferences");
            check((NEW + "/high").equals(prefs.getString("url", "")), "Failed prepare does not replace last song");
        }
        System.out.println("PASS homepage music: restored song, quality and position, wrong MID, immediate search, failed prepare");
    }

    private static void selections() throws Exception {
        try (var s = new Session()) {
            var music = enable(s, new JSONArray().put(track("聚合网易云", "42", STALE))
                .put(track("聚合网易云", "43", STALE)));
            int before = MediaPlayer.created;
            try (var gate = new Gate()) {
                call(music, "next", s.app);
                await(gate.entered);
                call(music, "next", s.app);
                call(music, "previous", s.app);
                waitFor(() -> MediaPlayer.created > before);
            }
            settle();
            var old = MediaPlayer.latest;
            check(NEW.equals(old.url) && MediaPlayer.created == before + 1, "A/B/A ignores original A");
            call(music, "next", s.app);
            old.ready();
            check(old.closed && !old.started, "Older preparation cannot start over pending B");
            var latest = prepared(NEW + "/43");
            old.finish(); old.fail(); settle();
            check(latest == MediaPlayer.latest && latest.started, "Late completion/error cannot advance or stop B");
            call(music, "previous", s.app);
            settle();
            var preparing = MediaPlayer.latest;
            call(music, "stopAtTimer");
            preparing.ready();
            check(preparing.closed && !preparing.started, "Timer releases preparing player");
        }
        try (var s = new Session()) {
            var music = enable(s, new JSONArray().put(track("聚合网易云", "42", STALE)));
            int before = MediaPlayer.created, requests = streams.get();
            try (var gate = new Gate()) {
                call(music, "next", s.app);
                await(gate.entered);
                call(music, "next", s.app);
                call(music, "stopAtTimer");
            }
            settle();
            check(MediaPlayer.created == before && streams.get() == requests + 1, "Timer invalidates pending result");
            try (var gate = new Gate()) {
                call(music, "next", s.app);
                await(gate.entered);
                var prefs = (SharedPreferences) call(active(), "getPreferences");
                for (boolean on : new boolean[]{false, true}) {
                    s.values.put(HomeExtensionSettings.MUSIC.id(), on);
                    s.registry.apply(s.values, 3180);
                    HomeServices.configure(s.values);
                    Handler.drain();
                    check(prefs.getBoolean("music", !on) == on, "Live music switch applied");
                }
            }
            settle();
            check(MediaPlayer.created == before, "No playback after music off/on");
            call(call(active(), "getMusic"), "next", s.app);
            prepared(NEW);
        }
        System.out.println("PASS homepage music: A/B/A, superseded player, timer and disable/re-enable during I/O");
    }
    private static void capacity() throws Exception {
        try (var s = new Session()) {
            var music = enable(s, new JSONArray().put(track("聚合网易云", "42", STALE)));
            var worker = (HomeExecutor) call(active(), "getWorker");
            var main = (HomeHandler) call(active(), "getMain");
            settle();
            int before = MediaPlayer.created, requests = streams.get();
            var unblock = new CountDownLatch(1);
            try {
                for (int i = 0; i < 24; i++) worker.execute(() -> { await(unblock); return kotlin.Unit.INSTANCE; });
                call(music, "next", s.app);
            } finally { unblock.countDown(); }
            settle();
            check(streams.get() == requests && MediaPlayer.created == before, "Full worker rejects playback");
            for (int i = 0; i < 64; i++)
                check(main.postDelayed(new Runnable() { public void run() {} }, 1L), "64 callback slots");
            call(music, "next", s.app);
            settle();
            Handler.expire();
            check(streams.get() == requests + 1 && MediaPlayer.created == before, "Full callback queue rejects result");
            call(music, "next", s.app);
            call(music, "next", s.app);
            prepared(NEW);
            check(streams.get() == requests + 2, "Retry and coalesce same pending track");
        }
        System.out.println("PASS homepage music: 24 worker slots, 64 callbacks, rejection/retry and duplicate coalescing");
    }
}
