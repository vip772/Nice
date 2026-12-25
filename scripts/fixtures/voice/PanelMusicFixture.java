package fixture;

import com.nice.mm.runtime.host.home.QQMusicClient;
import com.nice.mm.runtime.host.home.QQMusicSearchResult;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLStreamHandler;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Only installed in the isolated VoicePanelChecks JVM. No real QQ requests or user data. */
public final class PanelMusicFixture extends URLStreamHandler {
    public enum Mode { NORMAL, HIGH, HIGH_INVALID, HOME, SMART, EMPTY, MISSING, UNAVAILABLE, TOO_LARGE, EXACT, STREAM_OVERFLOW, SHORT, LOOP, DOWNGRADE }
    public volatile Mode mode = Mode.NORMAL;
    public volatile Runnable reading;
    public volatile boolean failDisconnect;
    public final AtomicInteger opened = new AtomicInteger();
    public final AtomicInteger active = new AtomicInteger();
    public final AtomicInteger downloads = new AtomicInteger();
    public int highRequests, highDownloads;
    public volatile String keyword;
    public volatile String requestedMid;
    public static final String AUDIO = "https://audio.invalid/song";
    private static final int LIMIT = 10 * 1024 * 1024;

    public void install() {
        URL.setURLStreamHandlerFactory(protocol -> switch (protocol) {
            case "https", "http" -> this;
            default -> null;
        });
    }

    public void checkHomeSearch() {
        mode = Mode.HOME;
        var client = new QQMusicClient((address, body, headers) -> {
            try { return response(new URL(address), body); }
            catch (java.net.MalformedURLException e) { throw new AssertionError(e); }
        });
        if (!(client.search("首页") instanceof QQMusicSearchResult.Success result) ||
                !result.getTrack().getTitle().equals("曲目0") || !result.getTrack().getSinger().equals("甲") ||
                !result.getTrack().getPlayUrl().equals(AUDIO) || !result.getTrack().getLyric().equals("line"))
            throw new AssertionError("Homepage single-track search");
        mode = Mode.NORMAL;
        System.out.println("PASS homepage single-track QQ query, first artist and lyrics (HTTP double)");
    }

    private String search(URL url) {
        if (mode == Mode.MISSING || mode == Mode.SMART) return "{}";
        var request = new JSONObject(URLDecoder.decode(url.getQuery().substring(5), UTF_8));
        var params = request.getJSONObject("req").getJSONObject("param");
        if (params.getInt("num_per_page") != (mode == Mode.HOME ? 10 : 20)) throw new AssertionError("Search count");
        keyword = params.getString("query");
        var list = new JSONArray();
        if (mode != Mode.EMPTY) {
            if (mode != Mode.HOME) list.put(new JSONObject());
            for (int i = 0; i < 24; i++) {
                var song = new JSONObject().put("name", "曲目" + i).put("mid", "track" + i).put("id", 100 + i)
                        .put("singer", new JSONArray().put(new JSONObject().put("name", "甲")).put(new JSONObject().put("name", "乙")))
                        .put("file", new JSONObject().put("media_mid", "media" + i));
                list.put(song);
                if (i == 0) list.put(song);
            }
        }
        return "{req:{data:{body:{song:{list:" + list + "}}}}}";
    }

    private String response(URL url, String body) {
        if (url.getPath().contains("smartbox")) return mode == Mode.SMART
                ? "{data:{song:{itemlist:[{name:'候选',mid:'smart',singer:'丙'}]}}}" : "{}";
        if (url.getPath().contains("lyric")) return "{lyric:'line'}";
        if (url.getQuery() != null) {
            if (url.getQuery().contains("get_song_detail"))
                return "{req:{data:{track_info:{id:42,mid:'smart',file:{media_mid:'extra'}}}}}";
            return search(url);
        }
        var req = new JSONObject(body).getJSONObject("request");
        if (mode == Mode.UNAVAILABLE) return "{}";
        return switch (req.getString("method")) {
            case "UrlGetVkey" -> {
                String name = req.getJSONObject("param").getJSONArray("filename").getString(0);
                if (!name.startsWith("M800")) throw new AssertionError("Unexpected file request");
                highRequests++;
                yield mode == Mode.HIGH || mode == Mode.HIGH_INVALID ?
                    "{request:{data:{midurlinfo:[{flowurl:'M800media0.mp3'}]}}}" : "{}";
            }
            case "Obtain" -> "{request:{data:{tracks:[{control:{ppurl:'fixture'}}]}}}";
            case "CgiGetTempVkey" -> {
                requestedMid = req.getJSONObject("param").getJSONArray("songlist").getJSONObject(0).getString("songMID");
                yield "{request:{data:{data:{Yun:{purl:'" + AUDIO + "'}}}}}";
            }
            default -> throw new AssertionError("Unexpected music request");
        };
    }

    @Override protected HttpURLConnection openConnection(URL url) {
        opened.incrementAndGet();
        active.incrementAndGet();
        return new HttpURLConnection(url) {
            final ByteArrayOutputStream body = new ByteArrayOutputStream();
            final boolean high = url.getHost().equals("sjy.stream.qqmusic.qq.com");
            final boolean audio = high || url.getHost().equals("audio.invalid");
            boolean closed;
            @Override public void connect() {}
            @Override public boolean usingProxy() { return false; }
            @Override public synchronized void disconnect() {
                if (failDisconnect) throw new IllegalStateException("disconnect fixture");
                if (!closed) active.decrementAndGet();
                closed = true;
            }
            @Override public ByteArrayOutputStream getOutputStream() { return body; }
            @Override public int getResponseCode() {
                if (!audio) return 200;
                downloads.incrementAndGet();
                if (high) highDownloads++;
                return mode == Mode.LOOP || url.getPath().equals("/song") ? 302 : 200;
            }
            @Override public String getHeaderField(String key) {
                if (!key.equals("Location")) return null;
                return mode == Mode.DOWNGRADE ? "http://audio.invalid/track" : "/track";
            }
            @Override public long getContentLengthLong() {
                if (audio && mode == Mode.TOO_LARGE) return LIMIT + 1L;
                if (audio && mode == Mode.EXACT) return LIMIT;
                if (audio && mode == Mode.SHORT) return 200L;
                return -1L;
            }
            @Override public InputStream getInputStream() {
                if (!audio) return new ByteArrayInputStream(response(url, body.toString(UTF_8)).getBytes(UTF_8));
                if (high && mode == Mode.HIGH_INVALID) return new ByteArrayInputStream("not audio".getBytes(UTF_8));
                if (mode == Mode.TOO_LARGE) throw new AssertionError("Should reject before reading");
                if (mode == Mode.EXACT) return new ByteArrayInputStream(new byte[LIMIT]);
                if (mode == Mode.STREAM_OVERFLOW) return new ByteArrayInputStream(new byte[LIMIT + 1]);
                if (reading != null) reading.run();
                return new ByteArrayInputStream("ID3 fixture audio".getBytes(UTF_8));
            }
        };
    }
}
