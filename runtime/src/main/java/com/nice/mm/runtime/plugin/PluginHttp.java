package com.nice.mm.runtime.plugin;

import java.io.*;
import java.net.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.*;

/** Synchronous worker-only HTTP. Owned cancellation disconnects the live request. */
public final class PluginHttp {
    private final PluginOwner owner;
    private final PluginFiles files;
    PluginHttp(PluginOwner owner,PluginFiles files){this.owner=owner;this.files=files;}
    public Map<String,Object> request(String url,String method,Map<String,String> headers,String body) throws Exception {
        owner.requireWorker();
        if(body!=null && body.getBytes(StandardCharsets.UTF_8).length>1024*1024) throw new IOException("HTTP request capacity");
        return exchange(url,method,headers,body,1024*1024,null);
    }
    public String download(String url,Map<String,String> headers,String relative) throws Exception {
        owner.requireWorker();
        exchange(url,"GET",headers,null,32*1024*1024,relative);
        return files.path(relative);
    }
    private Map<String,Object> exchange(String address,String method,Map<String,String> headers,String body,int max,String file) throws Exception {
        if(address==null || address.length()>4096 || !Set.of("GET","POST","PUT","DELETE").contains(method)
                || headers==null || headers.size()>32) throw new IllegalArgumentException("HTTP arguments");
        HttpURLConnection connection=open(address);
        AutoCloseable cancellation=connection::disconnect;
        owner.own(cancellation);
        try (AutoCloseable waiting=bsh.ExecutionBudget.blocking()) {
            connection.setConnectTimeout(10000);connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(false);connection.setRequestMethod(method);
            for(var header:headers.entrySet()) {
                if(header.getKey()==null || header.getValue()==null || header.getKey().length()>128 || header.getValue().length()>8192
                        || header.getKey().matches("(?s).*[\\r\\n].*") || header.getValue().matches("(?s).*[\\r\\n].*"))
                    throw new IOException("HTTP header capacity");
                connection.setRequestProperty(header.getKey(),header.getValue());
            }
            owner.check();
            if(body!=null) {
                connection.setDoOutput(true);
                byte[] data=body.getBytes(StandardCharsets.UTF_8);connection.setFixedLengthStreamingMode(data.length);
                try(OutputStream output=connection.getOutputStream()){output.write(data);}
            }
            int code=connection.getResponseCode();
            long length=connection.getContentLengthLong();
            if(length>max)throw new IOException("HTTP response capacity");
            byte[] response;
            InputStream stream=code>=400?connection.getErrorStream():connection.getInputStream();
            try(InputStream input=stream) {response=input==null?new byte[0]:PluginFiles.limited(input,max);}
            owner.check();
            if(file!=null) {
                if(code<200 || code>=300)throw new IOException("Download HTTP status");
                files.write(file,response);
            }
            return Map.of("status",code,"body",file==null?new String(response,StandardCharsets.UTF_8):"",
                    "contentType",Objects.toString(connection.getContentType(),""));
        } finally {owner.release(cancellation);}
    }

    private static final Pattern CHARSET = Pattern.compile("(?i)(?:^|;)\\s*charset\\s*=\\s*(\"[^\"]+\"|[^;\\s]+)");

    Object exchangePl(PlScriptHttp.Request request) throws Exception {
        return exchangePl(request, System.nanoTime() + 3L * request.timeoutMillis() * 1_000_000L, false, 0);
    }

    File exchangePlImage(String address, String name, int sequence, long deadline) throws Exception {
        var request = new PlScriptHttp.Request("Image", address, name, Map.of(), Map.of(), 300_000, 0);
        return (File) exchangePl(request, deadline, true, sequence);
    }

    private Object exchangePl(PlScriptHttp.Request request, long deadline, boolean image, int sequence) throws Exception {
        owner.requireEnteredWorker();
        checkPlIo(deadline);
        HttpURLConnection connection = open(request.address());
        AutoCloseable cancellation = connection::disconnect;
        owner.own(cancellation);
        try {
            int timeout = (int) Math.max(1, Math.min(request.timeoutMillis(), TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())));
            connection.setConnectTimeout(image ? Math.min(30_000, timeout) : timeout);
            connection.setReadTimeout(timeout);
            connection.setInstanceFollowRedirects(false); // Don't forward script credentials to a redirected URL.
            connection.setUseCaches(false);
            connection.setRequestMethod(request.post() ? "POST" : "GET");
            boolean transparentGzip = true;
            for (var header : request.headers().entrySet()) {
                String name = header.getKey();
                if (!name.equalsIgnoreCase("Content-Type")) connection.setRequestProperty(name, header.getValue());
                if (name.equalsIgnoreCase("Accept-Encoding") || name.equalsIgnoreCase("Range")) transparentGzip = false;
            }
            if (transparentGzip) connection.setRequestProperty("Accept-Encoding", "gzip");
            String urlPath = connection.getURL().getPath();
            Path target = image ? PlScriptHttp.imageTarget(files, urlPath, request.path(), sequence)
                    : request.download() ? files.downloadTarget(request.path(), urlPath) : null;
            if (request.post()) {
                String contentType = request.contentType();
                String declared = declaredCharset(contentType);
                byte[] data = PlScriptHttp.encodeBody(request, declared == null ? StandardCharsets.UTF_8 : Charset.forName(declared));
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(data.length);
                connection.setRequestProperty("Content-Type", declared == null ? contentType + "; charset=utf-8" : contentType);
                checkPlIo(deadline);
                try (OutputStream output = connection.getOutputStream()) { output.write(data); }
            }
            checkPlIo(deadline);
            int status = connection.getResponseCode();
            if (status < 0) throw new IOException("PL HTTP response status");
            if (image && (status < 200 || status >= 300)) throw new IOException("PL image HTTP status");
            long length = status == 304 ? 0 : connection.getContentLengthLong();
            boolean gzip = status != 304 && transparentGzip && "gzip".equalsIgnoreCase(connection.getContentEncoding());
            int max = target == null ? PlScriptHttp.TEXT_BYTES : PluginFiles.MAX_FILE_BYTES;
            if (length > max) throw new IOException("PL HTTP response capacity");
            InputStream raw = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            try (InputStream limited = new FilterInputStream(raw == null ? new ByteArrayInputStream(new byte[0]) : raw) {
                private int rawBytes;
                private boolean closed;
                private void consumed(int bytes) throws IOException {
                    if (bytes > max - rawBytes) throw new IOException("PL HTTP wire capacity");
                    rawBytes += bytes;
                }
                @Override public int read() throws IOException {
                    checkPlIo(deadline);
                    int value = super.read();
                    if (value != -1) consumed(1);
                    return value;
                }
                @Override public int read(byte[] bytes, int off, int len) throws IOException {
                    checkPlIo(deadline);
                    int read = super.read(bytes, off, len);
                    if (read > 0) consumed(read);
                    return read;
                }
                @Override public void close() throws IOException {
                    if (!closed) { closed = true; super.close(); }
                }
            }; InputStream input = gzip ? new GZIPInputStream(limited) : limited) {
                if (target != null) {
                    files.writeDownload(target, input, gzip ? -1 : length);
                    return target.toFile();
                }
                byte[] result = PluginFiles.limited(input, PlScriptHttp.TEXT_BYTES);
                if (!gzip && length >= 0 && result.length != length) throw new IOException("PL HTTP response truncated");
                checkPlIo(deadline);
                return decodeText(result, connection.getContentType());
            }
        } finally { owner.release(cancellation); }
    }

    private void checkPlIo(long deadline) throws IOException {
        owner.check();
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("PL HTTP cancelled");
        if (deadline - System.nanoTime() <= 0) throw new SocketTimeoutException("PL HTTP deadline");
    }

    private static String declaredCharset(String contentType) {
        if (contentType == null || contentType.length() > 4096) return null;
        var match = CHARSET.matcher(contentType);
        if (!match.find()) return null;
        String value = match.group(1);
        return value.startsWith("\"") ? value.substring(1, value.length() - 1) : value;
    }

    private static String decodeText(byte[] result, String contentType) {
        String charset = declaredCharset(contentType);
        int n = result.length, skip = 0;
        if (n >= 4 && result[0] == 0 && result[1] == 0 && result[2] == (byte) 0xfe && result[3] == (byte) 0xff) {
            charset = "UTF-32BE"; skip = 4;
        } else if (n >= 4 && result[0] == (byte) 0xff && result[1] == (byte) 0xfe && result[2] == 0 && result[3] == 0) {
            charset = "UTF-32LE"; skip = 4;
        } else if (n >= 3 && result[0] == (byte) 0xef && result[1] == (byte) 0xbb && result[2] == (byte) 0xbf) {
            charset = "UTF-8"; skip = 3;
        } else if (n >= 2 && result[0] == (byte) 0xfe && result[1] == (byte) 0xff) {
            charset = "UTF-16BE"; skip = 2;
        } else if (n >= 2 && result[0] == (byte) 0xff && result[1] == (byte) 0xfe) {
            charset = "UTF-16LE"; skip = 2;
        }
        Charset encoding = StandardCharsets.UTF_8;
        if (charset != null) try { encoding = Charset.forName(charset); }
        catch (IllegalArgumentException ignored) { /* Source defaults to UTF-8 if no usable response charset exists. */ }
        return new String(result, skip, n - skip, encoding);
    }

    private static HttpURLConnection open(String address) throws IOException {
        URL url = new URL(address);
        if (!Set.of("http", "https").contains(url.getProtocol()) || url.getUserInfo() != null) throw new IOException("HTTP URL scheme");
        return (HttpURLConnection) url.openConnection();
    }
}
