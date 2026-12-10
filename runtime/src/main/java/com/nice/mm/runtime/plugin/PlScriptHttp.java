package com.nice.mm.runtime.plugin;

import bsh.BshMethod;
import bsh.ExecutionBudget;
import bsh.Primitive;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import me.hd.wauxv.plugin.api.callback.PluginCallBack;

/** PL front-end only: retain bounded argument snapshots and invoke only the originating interpreter. */
public final class PlScriptHttp {
    static final String PRELUDE = """
            import java.util.Map;
            import java.util.List;
            import java.io.File;
            import java.util.function.Consumer;
            import me.hd.wauxv.plugin.api.callback.PluginCallBack;
            void get(String url, Map headerMap, Consumer callback) { __nicePlHttp.get(url, headerMap, 30L, callback); }
            void get(String url, Map headerMap, long timeout, Consumer callback) { __nicePlHttp.get(url, headerMap, timeout, callback); }
            void get(String url, Map headerMap, PluginCallBack.HttpCallback callback) { __nicePlHttp.getTyped(url, headerMap, 30L, callback); }
            void get(String url, Map headerMap, long timeout, PluginCallBack.HttpCallback callback) { __nicePlHttp.getTyped(url, headerMap, timeout, callback); }
            void post(String url, Map paramMap, Map headerMap, Consumer callback) { __nicePlHttp.post(url, paramMap, headerMap, 30L, callback); }
            void post(String url, Map paramMap, Map headerMap, long timeout, Consumer callback) { __nicePlHttp.post(url, paramMap, headerMap, timeout, callback); }
            void post(String url, Map paramMap, Map headerMap, PluginCallBack.HttpCallback callback) { __nicePlHttp.postTyped(url, paramMap, headerMap, 30L, callback); }
            void post(String url, Map paramMap, Map headerMap, long timeout, PluginCallBack.HttpCallback callback) { __nicePlHttp.postTyped(url, paramMap, headerMap, timeout, callback); }
            void download(String url, String path, Map headerMap, Consumer callback) { __nicePlHttp.download(url, path, headerMap, 30L, callback); }
            void download(String url, String path, Map headerMap, long timeout, Consumer callback) { __nicePlHttp.download(url, path, headerMap, timeout, callback); }
            void download(String url, String path, Map headerMap, PluginCallBack.DownloadCallback callback) { __nicePlHttp.downloadTyped(url, path, headerMap, 30L, callback); }
            void download(String url, String path, Map headerMap, long timeout, PluginCallBack.DownloadCallback callback) { __nicePlHttp.downloadTyped(url, path, headerMap, timeout, callback); }
            void downloadImage(String url, Consumer callback) { __nicePlHttp.downloadImage(url, null, callback); }
            void downloadImage(String url, String fileName, Consumer callback) { __nicePlHttp.downloadImage(url, fileName, callback); }
            void downloadImages(List urlList, Consumer callback) { __nicePlHttp.downloadImages(urlList, null, callback); }
            void downloadImages(List urlList, String prefix, Consumer callback) { __nicePlHttp.downloadImages(urlList, prefix, callback); }
            """;
    static final int TEXT_BYTES = 1024 * 1024;
    private static final int HEADER_CHARS = 32 * 1024;
    private static final int PARAM_CHARS = TEXT_BYTES / 2;
    private static final String FORM_TYPE = "application/x-www-form-urlencoded; charset=UTF-8";
    private static final String HEX = "0123456789abcdef";
    private static final String URL_HEX = "0123456789ABCDEF";
    private static final int IMAGE_BATCH_COUNT = 32;
    private static final int IMAGE_NAME_CHARS = 224;
    private static final Set<String> IMAGE_EXTENSIONS = Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp", "mp4");
    private static final Pattern INVALID_NAME = Pattern.compile("[\\\\/:*?\"<>|\\r\\n]+");
    private final PluginOwner owner;
    private final PluginHttp http;

    PlScriptHttp(PluginApi api) {
        owner = api.owner;
        http = api.http();
    }

    public void get(String url, Map<?,?> headers, long timeout, Consumer<?> callback) throws Exception {
        submit("GET", url, null, null, headers, timeout, callback, false);
    }
    public void getTyped(String url, Map<?,?> headers, long timeout, PluginCallBack.HttpCallback callback) throws Exception {
        submit("GET", url, null, null, headers, timeout, callback, true);
    }
    public void post(String url, Map<?,?> params, Map<?,?> headers, long timeout, Consumer<?> callback) throws Exception {
        submit("POST", url, null, params, headers, timeout, callback, false);
    }
    public void postTyped(String url, Map<?,?> params, Map<?,?> headers, long timeout, PluginCallBack.HttpCallback callback) throws Exception {
        submit("POST", url, null, params, headers, timeout, callback, true);
    }
    public void download(String url, String path, Map<?,?> headers, long timeout, Consumer<?> callback) throws Exception {
        submit("Download", url, path, null, headers, timeout, callback, false);
    }
    public void downloadTyped(String url, String path, Map<?,?> headers, long timeout, PluginCallBack.DownloadCallback callback) throws Exception {
        submit("Download", url, path, null, headers, timeout, callback, true);
    }

    public void downloadImage(String url, String fileName, Consumer<?> callback) throws Exception {
        if (callback == null) return;
        BshMethod accept = owner.capturePlWorkerCallback(callback, "accept", File.class);
        String address = validAddress(url) && validImageName(fileName) ? url : null;
        String name = address != null && fileName != null && !PlScriptSettings.isBlank(fileName) ? fileName : null;
        owner.enqueuePlHttp(2 * (length(address) + length(name)), () -> {
            File file = image(address, name, 0, imageDeadline());
            owner.plHttpCallback(accept, file == null ? Primitive.NULL : file);
        });
    }

    public void downloadImages(List<?> urlList, String prefix, Consumer<?> callback) throws Exception {
        if (callback == null) return;
        BshMethod accept = owner.capturePlWorkerCallback(callback, "accept", List.class);
        List<String> addresses = validImageName(prefix) ? imageAddresses(urlList) : List.of();
        String name = prefix != null && validImageName(prefix) && !PlScriptSettings.isBlank(prefix) ? prefix : null;
        int chars = length(name);
        for (String address : addresses) chars += length(address);
        owner.enqueuePlHttp(2 * chars, () -> {
            ArrayList<File> out = new ArrayList<>(addresses.size());
            long deadline = imageDeadline();
            int sequence = 0;
            for (String address : addresses) {
                if (!owner.active() || Thread.currentThread().isInterrupted()) return;
                if (deadline - System.nanoTime() <= 0) break;
                File file = image(address, name, ++sequence, deadline);
                if (file != null) out.add(file);
            }
            owner.plHttpCallback(accept, out);
        });
    }

    private static List<String> imageAddresses(List<?> input) {
        if (input == null) return List.of();
        try {
            int size = input.size();
            if (size > IMAGE_BATCH_COUNT) return List.of();
            ArrayList<String> addresses = new ArrayList<>(size);
            int scanned = 0;
            for (Object value : input) {
                ExecutionBudget.check();
                if (++scanned > IMAGE_BATCH_COUNT) return List.of();
                String address = text(value);
                if (address.length() > 4096) addresses.add(null); // A nonempty but rejected URL still occupies its original index.
                else if (!PlScriptSettings.isBlank(address)) addresses.add(address);
            }
            return addresses;
        } catch (RuntimeException rejected) { return List.of(); }
    }

    private static int length(String value) { return value == null ? 0 : value.length(); }
    private static boolean validImageName(String value) { return length(value) <= IMAGE_NAME_CHARS; }
    private static boolean validAddress(String value) { return value != null && value.length() <= 4096 && !PlScriptSettings.isBlank(value); }
    private static long imageDeadline() { return System.nanoTime() + TimeUnit.SECONDS.toNanos(300); }

    private File image(String address, String name, int sequence, long deadline) {
        if (address == null) return null;
        try { return http.exchangePlImage(address, name, sequence, deadline); }
        catch (Exception failure) { return null; } // No request URL or response bytes in platform logs.
    }

    static Path imageTarget(PluginFiles files, String urlPath, String name, int sequence) throws IOException {
        String urlSegment = PluginFiles.urlLastSegment(urlPath);
        String extension = extension(urlSegment).toLowerCase(Locale.US);
        if (!IMAGE_EXTENSIONS.contains(extension)) extension = "png";
        String raw = name == null ? "image_" + System.currentTimeMillis() + "." + extension
                : sequence == 0 ? name : name + "_" + sequence + "." + extension;
        String cleaned = INVALID_NAME.matcher(raw).replaceAll("_");
        if (PlScriptSettings.isBlank(extension(cleaned))) cleaned += "." + extension;
        return PluginFiles.child(files.root(), "Image/" + cleaned);
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1);
    }

    private void submit(String operation, String url, String path, Map<?,?> params, Map<?,?> headers,
                        long timeout, Object callback, boolean typed) throws Exception {
        if (callback == null) return;
        boolean download = operation.equals("Download");
        Class<?> valueType = download ? File.class : String.class;
        BshMethod success = !typed ? owner.capturePlWorkerCallback(callback, "accept", valueType)
                : download ? owner.capturePlWorkerCallback(callback, "onSuccess", File.class)
                : owner.capturePlWorkerCallback(callback, "onSuccess", int.class, String.class);
        BshMethod error = typed ? owner.capturePlWorkerCallback(callback, "onError", Exception.class) : null;
        Request request = prepare(operation, url, path, params, headers, timeout);
        String failureAddress = typed ? messageAddress(url) : null;
        int payload = request != null ? request.payload() : failureAddress == null ? 0 : 2 * failureAddress.length();
        owner.enqueuePlHttp(payload, () -> {
            Object response = null;
            if (request != null) try {
                response = http.exchangePl(request);
            } catch (Exception failure) {
                // Do not give platform exceptions (which may contain URLs, credentials or bodies) to logging.
            }
            if (response == null) {
                if (error == null) owner.plHttpCallback(success, Primitive.NULL);
                else owner.plHttpCallback(error, new Exception(operation + " failed: " + failureAddress));
            } else if (typed && !download) {
                // pl's typed text wrapper delivers the literal 200 for every non-null body, not wire status.
                owner.plHttpCallback(success, new Primitive(200), response);
            } else owner.plHttpCallback(success, response);
        });
    }

    private static String messageAddress(String url) {
        return url == null || url.length() <= 4096 ? String.valueOf(url) : "[URL exceeds capacity]";
    }

    record Request(String operation, String address, String path, Map<String,String> headers,
                   Map<String,String> params, int timeoutMillis, int payload) {
        boolean download() { return operation.equals("Download"); }
        boolean post() { return operation.equals("POST"); }
        String contentType() {
            for (var header : headers.entrySet())
                if (header.getKey().equalsIgnoreCase("Content-Type"))
                    return PlScriptSettings.isBlank(header.getValue()) ? FORM_TYPE : header.getValue();
            return FORM_TYPE;
        }
    }

    static Request prepare(String operation, String url, String path, Map<?,?> params, Map<?,?> headers,
                           long timeout) {
        if (!validAddress(url)
                || (operation.equals("Download") && (path == null || path.length() > 4096 || PlScriptSettings.isBlank(path))))
            return null;
        try {
            Normalized h = normalize(headers, 32, HEADER_CHARS, true);
            Normalized p = normalize(params, 128, PARAM_CHARS, false);
            int chars = url.length() + (path == null ? 0 : path.length()) + h.chars() + p.chars();
            return new Request(operation, url, path, h.values(), p.values(),
                    (int) (Math.max(1, Math.min(300, timeout)) * 1000), chars * 2);
        } catch (RuntimeException rejected) { return null; }
    }

    private record Normalized(Map<String,String> values, int chars) {}

    private static Normalized normalize(Map<?,?> input, int maxEntries, int maxChars, boolean headers) {
        if (input == null || input.isEmpty()) return new Normalized(Map.of(), 0);
        if (input.size() > maxEntries) throw new IllegalArgumentException("PL HTTP argument count");
        Map<String,String> values = new LinkedHashMap<>();
        int scanned = 0, chars = 0;
        for (var entry : input.entrySet()) {
            ExecutionBudget.check();
            if (++scanned > maxEntries) throw new IllegalArgumentException("PL HTTP argument count");
            String rawKey = text(entry.getKey());
            if (rawKey.length() > maxChars - chars) throw new IllegalArgumentException("PL HTTP argument length");
            chars += rawKey.length();
            String name = trim(rawKey);
            if (name.isEmpty()) continue;
            String value = text(entry.getValue());
            if (value.length() > maxChars - chars
                    || (headers && (name.length() > 128 || value.length() > 8192 || newline(name) || newline(value))))
                throw new IllegalArgumentException("PL HTTP argument length");
            chars += value.length();
            values.put(name, value);
        }
        return new Normalized(values, chars);
    }

    private static String text(Object value) { return value == null ? "" : value.toString(); }
    private static boolean newline(String text) { return text.indexOf('\r') >= 0 || text.indexOf('\n') >= 0; }
    private static String trim(String key) {
        int start = 0, end = key.length();
        while (start < end && space(key.charAt(start))) start++;
        while (start < end && space(key.charAt(end - 1))) end--;
        return key.substring(start, end);
    }
    private static boolean space(char c) { return Character.isWhitespace(c) || Character.isSpaceChar(c); }

    static byte[] encodeBody(Request request, Charset charset) throws IOException {
        if (request.params().isEmpty()) return new byte[0];
        boolean json = request.contentType().toLowerCase(Locale.US).contains("application/json");
        StringBuilder body = new StringBuilder();
        if (json) body.append('{');
        boolean first = true;
        for (var entry : request.params().entrySet()) {
            if (!first) body.append(json ? ',' : '&');
            first = false;
            if (json) {
                quote(body, entry.getKey()); body.append(':'); quote(body, entry.getValue());
            } else {
                appendForm(body, entry.getKey()); body.append('='); appendForm(body, entry.getValue());
            }
            if (body.length() > TEXT_BYTES) throw new IOException("PL HTTP request capacity");
        }
        if (json) body.append('}');
        byte[] data = body.toString().getBytes(charset);
        if (data.length > TEXT_BYTES) throw new IOException("PL HTTP request capacity");
        return data;
    }

    private static void appendForm(StringBuilder body, String text) throws IOException {
        // Uri.encode's punctuation and %20 for spaces; never build an over-limit encoded value.
        for (byte encoded : text.getBytes(StandardCharsets.UTF_8)) {
            int b = encoded & 255;
            boolean safe = (b >= 'A' && b <= 'Z') || (b >= 'a' && b <= 'z') || (b >= '0' && b <= '9')
                    || "_-!.~'()*".indexOf(b) >= 0;
            if (body.length() > TEXT_BYTES - (safe ? 1 : 3)) throw new IOException("PL HTTP request capacity");
            if (safe) body.append((char) b);
            else body.append('%').append(URL_HEX.charAt(b >>> 4)).append(URL_HEX.charAt(b & 15));
        }
    }

    private static void quote(StringBuilder body, String text) throws IOException {
        body.append('"');
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '"', '\\', '/' -> body.append('\\').append(ch);
                case '\b' -> body.append("\\b");
                case '\f' -> body.append("\\f");
                case '\n' -> body.append("\\n");
                case '\r' -> body.append("\\r");
                case '\t' -> body.append("\\t");
                default -> {
                    if (ch < 0x20) body.append("\\u00").append(HEX.charAt(ch >>> 4)).append(HEX.charAt(ch & 15));
                    else body.append(ch);
                }
            }
            if (body.length() > TEXT_BYTES) throw new IOException("PL HTTP request capacity");
        }
        body.append('"');
    }
}
