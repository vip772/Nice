package com.nice.mm.runtime.plugin;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/** Per-plugin private data, input files and bounded cache; no arbitrary filesystem paths. */
public final class PluginFiles {
    static final int MAX_FILE_BYTES = 32 * 1024 * 1024;
    private static final long MAX_STORAGE_BYTES = 64L * 1024 * 1024;
    private static final int MAX_FILE_NODES = 256;
    private static final String SETTINGS_FILE = "config.properties";
    private final PluginOwner owner;
    private Path root;
    private final Map<String,byte[]> cache = new LinkedHashMap<>(16,0.75f,true);
    private int cacheBytes;
    PluginFiles(PluginOwner owner) { this.owner=owner; }
    Path root() throws IOException {
        owner.requireWorker();
        if(root==null) {
            Path base=owner.application.getFilesDir().toPath().resolve("nice-plugins");
            Files.createDirectories(base);
            Path candidate=base.resolve(owner.id);
            if(Files.isSymbolicLink(base) || Files.isSymbolicLink(candidate))throw new IOException("Plugin root symlink");
            Files.createDirectories(candidate);
            Path canonical=candidate.toRealPath();
            if(!canonical.getParent().equals(base.toRealPath())) throw new IOException("Plugin data path");
            root=canonical;
        }
        return root;
    }
    static Path child(Path base,String relative) throws IOException {
        if(relative==null || relative.isEmpty() || relative.length()>240 || relative.contains("\\") || relative.contains(":"))
            throw new IOException("Plugin relative path");
        Path requested=Path.of(relative);
        if(requested.isAbsolute())throw new IOException("Plugin absolute path");
        Path path=base.resolve(requested).normalize();
        if(path.getNameCount()-base.getNameCount()>8)throw new IOException("Plugin path depth");
        if(!path.startsWith(base) || path.equals(base)) throw new IOException("Plugin path escape");
        Path walk=path;
        while(walk!=null && walk.startsWith(base)) {
            if(Files.isSymbolicLink(walk)) throw new IOException("Plugin symlink");
            walk=walk.getParent();
        }
        return path;
    }
    public String path(String relative) throws IOException { return child(root(),relative).toString(); }
    /** Relative paths and paths already issued by this plugin's private file facade only. */
    Path mediaInput(String name) throws IOException {
        Path path = mediaPath(name);
        var attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || attributes.size() > MAX_FILE_BYTES)
            throw new IOException("Plugin media file size or type");
        return path;
    }
    private Path mediaPath(String name) throws IOException {
        Path base = root();
        Path requested = Path.of(name);
        if (requested.isAbsolute()) {
            if (!requested.startsWith(base)) throw new IOException("Plugin media outside private root");
            requested = base.relativize(requested);
        }
        return child(base, requested.toString());
    }
    Path mediaOutput(String name) throws IOException {
        Path target = mediaPath(name);
        if (target.equals(root().resolve(SETTINGS_FILE)) || !Files.isDirectory(target.getParent(), LinkOption.NOFOLLOW_LINKS)
                || (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS))) {
            throw new IOException("Plugin media output path");
        }
        return target;
    }
    record MediaScratch(Path path, long limit) {}

    // Count both stages and the old destination before decoding. The existing writeMedia check
    // later measures the actual scratch bytes, so the two stages never have separate disk budgets.
    MediaScratch stageMediaPcm(Path target, long minimumOutputBytes) throws IOException {
        owner.requireEnteredWorker();
        Usage existing = storageUsage(root(), null);
        long limit = Math.min(MAX_FILE_BYTES, MAX_STORAGE_BYTES - existing.bytes() - minimumOutputBytes);
        if (existing.nodes() + 2 > MAX_FILE_NODES || limit < 2) throw new IOException("PL transcode storage capacity");
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("PL media cancelled");
        return new MediaScratch(Files.createTempFile(target.getParent(), ".nice-media-pcm-", ".tmp"), limit);
    }

    @FunctionalInterface interface MediaWriter {
        int write(Path temporary, long limit);
    }
    /** The owner worker exclusively stages one output, including the old destination in the peak quota. */
    int writeMedia(Path target, MediaWriter writer) throws IOException {
        return writeMedia(target, writer, path -> false);
    }

    // A failed native muxer may still own an open FD. Keep its stage visible to the private disk quota
    // until the registered owner releases that muxer and deletes the stage, never publish it.
    int writeMedia(Path target, MediaWriter writer, java.util.function.Predicate<Path> heldStage) throws IOException {
        owner.requireEnteredWorker();
        Usage usage = storageUsage(root(), null);
        long maxBytes = Math.min(MAX_FILE_BYTES, MAX_STORAGE_BYTES - usage.bytes());
        if (usage.nodes() >= MAX_FILE_NODES || maxBytes < 2) throw new IOException("Plugin media storage capacity");
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Plugin media cancelled");
        Path temporary = Files.createTempFile(target.getParent(), ".nice-media-", ".tmp");
        try {
            int result = writer.write(temporary, maxBytes);
            if (result != 0) return result;
            var attributes = Files.readAttributes(temporary, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile() || attributes.size() == 0 || attributes.size() > maxBytes)
                throw new IOException("Plugin media output size or type");
            owner.check();
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Plugin media cancelled");
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return 0;
        } finally {
            if (!heldStage.test(temporary)) Files.deleteIfExists(temporary);
        }
    }
    Path downloadTarget(String name, String urlPath) throws IOException {
        Path base = root();
        Path raw = name.equals(".") || Path.of(name).equals(base) ? base : mediaPath(name);
        String last = raw.getFileName().toString();
        if (name.endsWith("/") || Files.isDirectory(raw, LinkOption.NOFOLLOW_LINKS)
                || (!Files.exists(raw, LinkOption.NOFOLLOW_LINKS) && (last.indexOf('.') < 0 || last.endsWith(".")))) {
            String guessed = urlLastSegment(urlPath);
            if (PlScriptSettings.isBlank(guessed)) guessed = "download_" + System.currentTimeMillis();
            if (guessed.contains("/") || guessed.equals(".") || guessed.equals(".."))
                throw new IOException("PL download filename");
            raw = child(base, base.relativize(raw.resolve(guessed)).toString());
        }
        if (raw.startsWith(base.resolve(SETTINGS_FILE)) || (Files.exists(raw, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(raw, LinkOption.NOFOLLOW_LINKS))) throw new IOException("PL download target");
        return raw;
    }

    static String urlLastSegment(String urlPath) throws IOException {
        int end = urlPath.length();
        while (end > 0 && urlPath.charAt(end - 1) == '/') end--;
        int slash = urlPath.lastIndexOf('/', end - 1);
        return java.net.URLDecoder.decode(urlPath.substring(slash + 1, end).replace("+", "%2B"), "UTF-8");
    }

    /** Streams in the owner worker. Counts the previous destination, staged file and new directories at peak. */
    void writeDownload(Path target, InputStream input, long expectedLength) throws IOException {
        owner.requireEnteredWorker();
        Usage usage = storageUsage(root(), null);
        long max = Math.min(MAX_FILE_BYTES, MAX_STORAGE_BYTES - usage.bytes());
        ArrayDeque<Path> missing = new ArrayDeque<>();
        Path parent = target.getParent();
        for (; !Files.exists(parent, LinkOption.NOFOLLOW_LINKS); parent = parent.getParent()) missing.push(parent);
        if (!Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS) || usage.nodes() + missing.size() + 1 > MAX_FILE_NODES
                || max < 0 || expectedLength > max) throw new IOException("PL download storage capacity");
        ArrayDeque<Path> created = new ArrayDeque<>();
        Path temporary = null;
        try {
            owner.check();
            while (!missing.isEmpty()) {
                Path directory = missing.pop();
                Files.createDirectory(directory);
                created.push(directory);
            }
            temporary = Files.createTempFile(target.getParent(), ".nice-http-", ".tmp");
            long bytes = 0;
            byte[] buffer = new byte[8192];
            try (InputStream source = input; OutputStream output = Files.newOutputStream(temporary)) {
                int read;
                while ((read = source.read(buffer)) != -1) {
                    if (read > max - bytes) throw new IOException("PL download stream capacity");
                    output.write(buffer, 0, read);
                    bytes += read;
                }
            }
            if (expectedLength >= 0 && bytes != expectedLength) throw new IOException("PL download truncated");
            owner.check();
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("PL download cancelled");
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (Throwable failure) {
            if (temporary != null) try { Files.deleteIfExists(temporary); }
            catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            for (Path directory : created) try { Files.deleteIfExists(directory); }
            catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    public byte[] read(String relative) throws IOException {
        Path file=child(root(),relative);
        try(InputStream input=Files.newInputStream(file)) {return limited(input,MAX_FILE_BYTES);}
    }
    public String text(String relative) throws IOException {return new String(read(relative),StandardCharsets.UTF_8);}
    public void write(String relative,byte[] bytes) throws IOException {
        owner.requireWorker();
        if(bytes==null || bytes.length>MAX_FILE_BYTES) throw new IOException("Plugin file size");
        Path file=child(root(),relative);
        quota(file,bytes.length);
        Files.createDirectories(file.getParent());
        Path temporary=Files.createTempFile(file.getParent(),".nice-", ".tmp");
        try {
            Files.write(temporary,bytes);
            owner.check();
            try {Files.move(temporary,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException unsupported) {Files.move(temporary,file,StandardCopyOption.REPLACE_EXISTING);}
        } finally {Files.deleteIfExists(temporary);}
    }
    public void text(String relative,String text) throws IOException {write(relative,text.getBytes(StandardCharsets.UTF_8));}
    public void delete(String relative) throws IOException {Files.deleteIfExists(child(root(),relative));}
    void quota(Path replacing,long size) throws IOException {
        Path base = root();
        Usage usage = storageUsage(base, replacing);
        int count = usage.nodes();
        Path parent=replacing;
        while(!Files.exists(parent) && parent.startsWith(base)) {count++;parent=parent.getParent();}
        if(count>MAX_FILE_NODES)throw new IOException("Plugin file count capacity");
        if(usage.bytes()+size>MAX_STORAGE_BYTES) throw new IOException("Plugin storage capacity");
    }
    private record Usage(int nodes, long bytes) {}
    private static Usage storageUsage(Path base, Path replacing) throws IOException {
        int count=0;long bytes=0;
        try(var paths=Files.walk(base)) {
            Iterator<Path> iterator=paths.iterator();
            while(iterator.hasNext()) {
                Path file=iterator.next();
                if(base.relativize(file).getNameCount()>8 || ++count>MAX_FILE_NODES || Files.isSymbolicLink(file))
                    throw new IOException("Plugin file count or symlink");
                if(Files.isRegularFile(file) && !file.equals(replacing)) bytes+=Files.size(file);
            }
        } catch (UncheckedIOException unavailable) { throw unavailable.getCause(); }
        return new Usage(count, bytes);
    }
    static final int MAX_SETTING_LENGTH = 8192;
    public String get(String key,String fallback) throws IOException {
        checkKey(key);
        return getSetting(key,fallback);
    }
    // Compatibility callers validate property keys independently; these never become file paths.
    String getSetting(String key,String fallback) throws IOException {
        Path file=child(root(),SETTINGS_FILE);
        if(!Files.exists(file)) return fallback;
        Properties properties=new Properties();
        try(InputStream input=Files.newInputStream(file)) {
            properties.load(new StringReader(new String(limited(input,65536),StandardCharsets.UTF_8)));
        }
        return properties.getProperty(key,fallback);
    }
    public void put(String key,String value) throws IOException {
        checkKey(key);
        putSetting(key,value);
    }
    void requireWorker() { owner.requireWorker(); }
    void putSetting(String key,String value) throws IOException {
        if(value==null || value.length()>MAX_SETTING_LENGTH) throw new IOException("Plugin setting capacity");
        Properties properties=new Properties();
        Path file=child(root(),SETTINGS_FILE);
        if(Files.exists(file)) try(InputStream input=Files.newInputStream(file)) {properties.load(new StringReader(new String(limited(input,65536),StandardCharsets.UTF_8)));}
        properties.setProperty(key,value);
        if(properties.size()>128) throw new IOException("Plugin setting count");
        StringWriter result=new StringWriter();properties.store(result,null);
        if(result.toString().getBytes(StandardCharsets.UTF_8).length>65536) throw new IOException("Plugin configuration size");
        text("config.properties",result.toString());
    }
    private static void checkKey(String key) {
        if(key==null || !key.matches("[A-Za-z0-9_.-]{1,64}")) throw new IllegalArgumentException("Plugin setting key");
    }
    public synchronized byte[] cacheGet(String key) {
        owner.check();byte[] value=cache.get(key);return value==null?null:value.clone();
    }
    public synchronized void cachePut(String key,byte[] bytes) {
        owner.check();checkKey(key);
        if(bytes==null || bytes.length>1024*1024) throw new IllegalArgumentException("Cache value size");
        byte[] previous=cache.remove(key);if(previous!=null)cacheBytes-=previous.length;
        while(!cache.isEmpty() && (cache.size()>=64 || cacheBytes+bytes.length>1024*1024)) {
            var first=cache.entrySet().iterator();var entry=first.next();cacheBytes-=entry.getValue().length;first.remove();
        }
        cache.put(key,bytes.clone());cacheBytes+=bytes.length;
    }
    synchronized void clear() {cache.clear();cacheBytes=0;root=null;}
    static byte[] limited(InputStream input,int max) throws IOException {
        ByteArrayOutputStream output=new ByteArrayOutputStream(Math.min(max,8192));
        byte[] buffer=new byte[8192];int count;
        while((count=input.read(buffer))!=-1) {
            if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Plugin cancelled");
            if(output.size()+count>max) throw new IOException("Plugin stream capacity");
            output.write(buffer,0,count);
        }
        return output.toByteArray();
    }
}