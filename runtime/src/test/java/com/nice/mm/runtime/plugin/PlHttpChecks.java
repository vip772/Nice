package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.os.Looper;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;

/** Loopback only. The prelude, BeanShell callbacks, owner, network and private storage are production code. */
public final class PlHttpChecks {
    private static final String KEY = "nice.plugin.test.http.late";
    private static final String SCRIPT = """
            nice.usePlCompatibility();
            ArrayList out = new ArrayList();
            Consumer consumer = new Consumer() { void accept(Object value) { out.add(value); } };
            PluginCallBack.HttpCallback text = new PluginCallBack.HttpCallback() {
              void onSuccess(int status, String value) { out.add(status + ":" + value); }
              void onError(Exception error) { out.add(error.getMessage()); }
            };
            PluginCallBack.DownloadCallback file = new PluginCallBack.DownloadCallback() {
              void onSuccess(File value) { out.add(value); }
              void onError(Exception error) { out.add(error.getMessage()); }
            };
            List drain(event) { List value = new ArrayList(out); out.clear(); return value; }
            int batch(String base) {
              Map header = new LinkedHashMap(); header.put(" X-Plugin ", "test");
              Map param = new LinkedHashMap(); param.put(" key ", "wrong"); param.put("key", "值 +!~");
              param.put("", "ignored"); param.put(7, null);
              get(base + "/body", null, consumer);
              get(base + "/bad", null, 4L, consumer);
              get(base + "/bad", null, text);
              get(base + "/charset", null, 4L, text);
              post(base + "/echo", param, header, consumer);
              Map json = new LinkedHashMap(header); json.put("content-type", "application/json");
              post(base + "/echo", param, json, 4L, consumer);
              post(base + "/echo", null, header, text);
              post(base + "/echo", param, json, 4L, text);
              download(base + "/body", "a/b/body.txt", null, consumer);
              download(base + "/f%2B.txt", "guessed/", null, 4L, consumer);
              download(base + "/bad", "typed", null, file);
              download(base + "/empty", "empty.bin", null, 4L, file);
              param.clear(); json.clear(); header.clear();
              return out.size();
            }
            void failures(String base) {
              get("file:///tmp/no", null, consumer);
              get(base + "/big", null, text);
              get(base + "/redirect", null, consumer);
              get(base + "/gzip", null, consumer);
              get(base + "/slow", null, 0L, text);
              Map newline = new HashMap(); newline.put("X-Key", "bad\\nheader");
              post(base + "/echo", null, newline, text);
              download(base + "/body", "../outside.txt", null, consumer);
              download(base + "/body", "config.properties", null, file);
              download(base + "/body", "link/out.txt", null, file);
              download(base + "/short", "a/b/body.txt", null, file);
              download(base + "/short", "residue/new/file.txt", null, consumer);
              download(base + "/body", "config.properties/", null, consumer);
              get(base + "/body", null, (Consumer) null);
            }
            String settingsAddress;
            void setSettingsAddress(String base) { settingsAddress = base; }
            void openSettings() { once(settingsAddress); }
            void media(String base) {
              downloadImage(base + "/img.webp", consumer);
              downloadImage(base + "/img.webp", "folder/:name", consumer);
              downloadImage(base + "/bad", "failure", consumer);
              List urls = new ArrayList(); urls.add(null); urls.add(" ");
              urls.add(base + "/img.webp"); urls.add(base + "/bad"); urls.add(base + "/body");
              downloadImages(urls, consumer);
              downloadImages(urls, "p/f", consumer);
              urls.clear();
              downloadImages(Collections.nCopies(33, base + "/never"), consumer);
              downloadImages(null, consumer);
            }
            void once(String base) { get(base + "/body", null, consumer); }
            void late(String base) {
              Consumer marker = new Consumer() { void accept(value) { System.setProperty("nice.plugin.test.http.late", "fired"); } };
              download(base + "/hold", "a/b/body.txt", null, 2L, marker);
              get(base + "/never", null, marker);
            }
            """;

    public static void main(String[] args) throws Throwable {
        Looper.getMainLooper();
        Path root = Files.createTempDirectory("nice-pl-http-");
        System.setProperty("nice.plugin.test.files", root.toString());
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        var registry = new FeatureRegistry(ConfigSchema.standard(), new PluginCapabilitiesChecks.Resources(), "com.tencent.mm", errors::add);
        AtomicReference<FeatureContext> feature = new AtomicReference<>();
        registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals("script_plugins")).findFirst().orElseThrow(), feature::set);
        registry.apply(Map.of(ScriptPluginSettings.ENABLED.id(), true), 3180L);
        CountDownLatch held = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger never = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/body", x -> reply(x, 200, "hello"));
        server.createContext("/img.webp", x -> reply(x, 200, "picture"));
        server.createContext("/bad", x -> reply(x, 404, "not found"));
        server.createContext("/f+", x -> reply(x, 200, "guessed"));
        server.createContext("/empty", x -> { x.sendResponseHeaders(204, -1); x.close(); });
        server.createContext("/charset", x -> {
            x.getResponseHeaders().set("Content-Type", "text/plain; charset=\"ISO-8859-1\"");
            reply(x, 200, new byte[]{(byte) 0xe9});
        });
        server.createContext("/echo", x -> {
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            reply(x, 201, x.getRequestMethod() + "|" + x.getRequestHeaders().getFirst("Content-Type")
                    + "|" + x.getRequestHeaders().getFirst("X-Plugin") + "|" + body);
        });
        server.createContext("/redirect", x -> { x.getResponseHeaders().set("Location", "/never"); reply(x, 302, "redirect"); });
        server.createContext("/never", x -> { never.incrementAndGet(); reply(x, 200, "unexpected"); });
        server.createContext("/gzip", x -> {
            x.getResponseHeaders().set("Content-Encoding", "gzip");
            x.sendResponseHeaders(200, 0);
            try (var gzip = new GZIPOutputStream(x.getResponseBody())) {
                gzip.write(new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf, 'o', 'k'});
            } finally { x.close(); }
        });
        server.createContext("/big", x -> { x.sendResponseHeaders(200, 1024 * 1024 + 1); x.close(); });
        server.createContext("/short", x -> { x.sendResponseHeaders(200, 15); x.getResponseBody().write(1); x.close(); });
        server.createContext("/slow", x -> {
            try { Thread.sleep(1150); reply(x, 200, "too late"); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            catch (IOException disconnected) { /* expected on timeout */ }
            finally { x.close(); }
        });
        server.createContext("/hold", x -> {
            x.sendResponseHeaders(200, 4096); x.getResponseBody().write(2); x.getResponseBody().flush(); held.countDown();
            try { release.await(5, TimeUnit.SECONDS); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            finally { x.close(); }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        PluginOwner owner = launch(feature.get(), root, errors);
        try {
            same(0, call(owner,"batch",origin));
            List<?> out = (List<?>) call(owner,"drain",null);
            same(12, out.size());
            same(List.of("hello", "not found", "200:not found", "200:é"), out.subList(0,4));
            same("POST|application/x-www-form-urlencoded; charset=UTF-8|test|key=%E5%80%BC%20%2B!~&7=", out.get(4));
            same("POST|application/json; charset=utf-8|test|{\"key\":\"值 +!~\",\"7\":\"\"}", out.get(5));
            same("200:POST|application/x-www-form-urlencoded; charset=UTF-8|test|", out.get(6));
            same("200:" + out.get(5), out.get(7));
            Path data = new Application().getFilesDir().toPath().resolve("nice-plugins/pl-http");
            file(out.get(8), data.resolve("a/b/body.txt"), "hello");
            file(out.get(9), data.resolve("guessed/f+.txt"), "guessed");
            file(out.get(10), data.resolve("typed/bad"), "not found");
            file(out.get(11), data.resolve("empty.bin"), "");
            Files.createSymbolicLink(data.resolve("link"), root);
            call(owner,"failures",origin);
            out = (List<?>) call(owner,"drain",null);
            same(12, out.size());
            same(null, out.get(0)); same("GET failed: " + origin + "/big", out.get(1));
            same("redirect",out.get(2)); same("ok",out.get(3)); same("GET failed: " + origin + "/slow", out.get(4));
            same("POST failed: " + origin + "/echo", out.get(5)); same(null, out.get(6));
            same(List.of("Download failed: " + origin + "/body", "Download failed: " + origin + "/body",
                    "Download failed: " + origin + "/short"), out.subList(7,10));
            same(null,out.get(10)); same(null,out.get(11)); same(0,never.get());
            same("hello", Files.readString(data.resolve("a/b/body.txt")));
            same(false, Files.exists(data.resolve("residue"))); same(false,Files.exists(data.resolve("config.properties")));
            Files.delete(data.resolve("link"));
            call(owner, "media", origin);
            out = (List<?>) call(owner, "drain", null);
            same(7, out.size());
            File defaultImage = (File) out.get(0);
            same(true, defaultImage.getName().matches("image_[0-9]+[.]webp"));
            file(defaultImage, data.resolve("Image").resolve(defaultImage.getName()), "picture");
            file(out.get(1), data.resolve("Image/folder_name.webp"), "picture");
            same(null, out.get(2)); same(false, Files.exists(data.resolve("Image/failure.png")));
            List<?> plainImages = (List<?>) out.get(3);
            same(2, plainImages.size());
            same("picture", Files.readString(((File) plainImages.get(0)).toPath()));
            same("hello", Files.readString(((File) plainImages.get(1)).toPath()));
            List<?> namedImages = (List<?>) out.get(4);
            same(2, namedImages.size());
            file(namedImages.get(0), data.resolve("Image/p_f_1.webp"), "picture");
            file(namedImages.get(1), data.resolve("Image/p_f_3.png"), "hello");
            same(false, Files.exists(data.resolve("Image/p_f_2.png")));
            same(List.of(), out.get(5)); same(List.of(),out.get(6)); same(0,never.get());
            call(owner, "setSettingsAddress", origin);
            same(true, owner.openPlSettings());
            same(List.of("hello"), call(owner, "drain", null));
            verifyDiskBoundary(owner, data);

            same(1000, PlScriptHttp.prepare("GET",origin,null,null,null,Long.MIN_VALUE).timeoutMillis());
            same(300000, PlScriptHttp.prepare("GET",origin,null,null,null,Long.MAX_VALUE).timeoutMillis());
            AtomicInteger runs = new AtomicInteger();
            PluginCapabilitiesChecks.work(owner, () -> {
                owner.enqueuePlHttp(1280 * 1024, runs::incrementAndGet);
                owner.enqueuePlHttp(1, () -> { throw new AssertionError("payload rejected job executed"); });
                for (int i = 0; i < 16; i++) owner.enqueuePlHttp(0, runs::incrementAndGet);
                same(16, owner.runtimeStatus().get("queued"));
            });
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (runs.get() < 16 && System.nanoTime() < end) Thread.sleep(2);
            same(16, runs.get());
            same(List.of("PL HTTP payload capacity", "PL HTTP worker capacity"), errors.stream().map(Throwable::getMessage).toList());
            errors.clear();
            System.clearProperty(KEY);
            call(owner, "late", origin);
            if (!held.await(3, TimeUnit.SECONDS)) throw new AssertionError("download never entered");
            same(1, owner.runtimeStatus().get("resources"));
            Thread closer = new Thread(owner::close);
            closer.setDaemon(true); closer.start();
            end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (owner.active() && System.nanoTime() < end) Thread.sleep(2);
            same(false, owner.active());
            release.countDown(); closer.join(4000); same(false, closer.isAlive());
            HostScriptChecks.awaitOwnerExit(owner);
            same(null, System.getProperty(KEY)); same(0, never.get());
            same("hello", Files.readString(data.resolve("a/b/body.txt")));
            try (var paths = Files.walk(data)) { same(false, paths.anyMatch(p -> p.getFileName().toString().endsWith(".tmp"))); }
            for (int i = 0; i < 20; i++) {
                PluginOwner restarted = launch(feature.get(), root, errors);
                try {
                    call(restarted, "once", origin);
                    same(List.of("hello"), call(restarted, "drain", null));
                    same(0,restarted.runtimeStatus().get("resources"));
                } finally { restarted.close(); HostScriptChecks.awaitOwnerExit(restarted); }
            }
            same(List.of(), new ArrayList<>(errors));
        } finally { release.countDown(); owner.close(); server.stop(0); }
        System.out.println("PASS PL HTTP 12 and image 4 overloads, real loopback, UI submission, callback isolation, staged disk boundaries, 20 restart rounds");
    }

    private static void verifyDiskBoundary(PluginOwner owner, Path data) throws Exception {
        PluginCapabilitiesChecks.work(owner, () -> {
            long used = 0;
            try (var paths = Files.walk(data)) {
                for (Path file : paths.toList()) if (Files.isRegularFile(file)) used += Files.size(file);
            }
            long single = 32L * 1024 * 1024;
            Path a = data.resolve("padding-a"), b = data.resolve("padding-b");
            try (var file = new java.io.RandomAccessFile(a.toFile(), "rw")) { file.setLength(single); }
            try (var file = new java.io.RandomAccessFile(b.toFile(), "rw")) { file.setLength(single - used - 1); }
            PluginFiles files = new PluginFiles(owner);
            try {
                Path original = files.downloadTarget("a/b/body.txt", "/unused");
                PluginCapabilitiesChecks.reject(() -> files.writeDownload(original, new java.io.ByteArrayInputStream(new byte[2]), 2));
                same("hello", Files.readString(original));
                Path exact = files.downloadTarget("peak.bin", "/unused");
                files.writeDownload(exact, new java.io.ByteArrayInputStream(new byte[1]), 1);
                same(1L, Files.size(exact));
                PluginCapabilitiesChecks.reject(() -> files.writeDownload(exact, new java.io.ByteArrayInputStream(new byte[1]), 1));
                Files.delete(exact);
            } finally { Files.delete(a); Files.delete(b); }
        });
    }

    private static void reply(HttpExchange exchange, int status, String text) throws IOException {
        reply(exchange, status, text.getBytes(StandardCharsets.UTF_8));
    }
    private static void reply(HttpExchange exchange, int status, byte[] bytes) throws IOException {
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) { output.write(bytes); }
        finally { exchange.close(); }
    }
    private static PluginOwner launch(FeatureContext feature, Path root, List<Throwable> errors) throws Exception {
        PluginOwner owner = new PluginOwner(feature, new Application(), "pl-http", root, (id, state) -> {});
        owner.start(SCRIPT);
        HostScriptChecks.awaitRunning(owner, errors);
        return owner;
    }
    private static Object call(PluginOwner owner, String name, Object argument) throws Exception {
        var result = new AtomicReference<>();
        PluginCapabilitiesChecks.work(owner, () -> result.set(owner.invoke(name, argument, true, 2000)));
        return result.get();
    }
    private static void file(Object value, Path target, String content) throws IOException {
        same(target.toRealPath(), ((File) value).toPath().toRealPath());
        same(content, Files.readString(target));
    }
    private static void same(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("expected " + expected + ", got " + actual);
    }
}
