package com.nice.mm.runtime.plugin;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Per-plugin private data, input files and bounded cache; no arbitrary filesystem paths. */
public final class PluginFiles {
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
            root=base.resolve(owner.id);
            if(Files.isSymbolicLink(base) || Files.isSymbolicLink(root))throw new IOException("Plugin root symlink");
            Files.createDirectories(root);
            if(!root.toRealPath().getParent().equals(base.toRealPath())) throw new IOException("Plugin data path");
            root=root.toRealPath();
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
    public byte[] read(String relative) throws IOException {
        Path file=child(root(),relative);
        try(InputStream input=Files.newInputStream(file)) {return limited(input,32*1024*1024);}
    }
    public String text(String relative) throws IOException {return new String(read(relative),StandardCharsets.UTF_8);}
    public void write(String relative,byte[] bytes) throws IOException {
        owner.requireWorker();
        if(bytes==null || bytes.length>32*1024*1024) throw new IOException("Plugin file size");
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
        int count=0;long bytes=0;
        Path base=root();
        try(var paths=Files.walk(base)) {
            Iterator<Path> iterator=paths.iterator();
            while(iterator.hasNext()) {
                Path file=iterator.next();
                if(base.relativize(file).getNameCount()>8 || ++count>256 || Files.isSymbolicLink(file)) throw new IOException("Plugin file count or symlink");
                if(Files.isRegularFile(file) && !file.equals(replacing)) bytes+=Files.size(file);
            }
        }
        Path parent=replacing;
        while(!Files.exists(parent) && parent.startsWith(base)) {count++;parent=parent.getParent();}
        if(count>256)throw new IOException("Plugin file count capacity");
        if(bytes+size>64L*1024*1024) throw new IOException("Plugin storage capacity");
    }
    public String get(String key,String fallback) throws IOException {
        checkKey(key);
        Path file=child(root(),"config.properties");
        if(!Files.exists(file)) return fallback;
        Properties properties=new Properties();
        try(InputStream input=Files.newInputStream(file)) {
            properties.load(new StringReader(new String(limited(input,65536),StandardCharsets.UTF_8)));
        }
        return properties.getProperty(key,fallback);
    }
    public void put(String key,String value) throws IOException {
        checkKey(key);
        if(value==null || value.length()>8192) throw new IOException("Plugin setting capacity");
        Properties properties=new Properties();
        Path file=child(root(),"config.properties");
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