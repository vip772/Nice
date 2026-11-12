package com.nice.mm.runtime.plugin;

import android.os.Build;
import dalvik.system.DexClassLoader;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipFile;

/** Android dex-backed archives and loader-owned JNI libraries. Class/So unload requires process restart. */
public final class PluginCode {
    private final PluginOwner owner;
    private final PluginFiles files;
    private final Map<String,ClassLoader> loaders=new HashMap<>();
    PluginCode(PluginOwner owner,PluginFiles files){this.owner=owner;this.files=files;}
    public ClassLoader load(String relative,String nativeDirectory) throws Exception {
        owner.requireWorker();

        Path input=PluginFiles.child(owner.directory.toRealPath(),relative);
        if(!Files.isRegularFile(input) || Files.size(input)>16*1024*1024)throw new IOException("Plugin code size");
        byte[] bytes;
        try(InputStream stream=Files.newInputStream(input)){bytes=PluginFiles.limited(stream,16*1024*1024);}
        boolean dex=bytes.length>8 && bytes[0]=='d' && bytes[1]=='e' && bytes[2]=='x' && bytes[3]=='\n';
        if(!dex) {
            try(ZipFile zip=new ZipFile(input.toFile())) {
                var entry=zip.getEntry("classes.dex");
                if(entry==null || entry.getSize()>16*1024*1024)throw new IOException("Dex-backed Jar required");
                try(InputStream stream=zip.getInputStream(entry)){PluginFiles.limited(stream,16*1024*1024);}
            }
        }
        String hash=hex(MessageDigest.getInstance("SHA-256").digest(bytes));
        String key=hash+":"+Objects.toString(nativeDirectory,"");
        ClassLoader cached=loaders.get(key);if(cached!=null)return cached;
        if(loaders.size()>=4)throw new IOException("Plugin loader capacity");
        String relativeOutput="code/"+hash+(dex?".dex":".jar");
        Path output=Path.of(files.path(relativeOutput));
        if(!Files.exists(output)) {
            files.quota(output,bytes.length);
            Files.createDirectories(output.getParent());
            // Android 14 requires marking read-only before writing the dynamic code bytes.
            try(OutputStream stream=Files.newOutputStream(output,StandardOpenOption.CREATE_NEW)) {
                if(!output.toFile().setReadOnly())throw new IOException("Code read-only mode rejected");
                stream.write(bytes);
            }
        }
        if(!output.toFile().setReadOnly())throw new IOException("Code cache permissions");
        if(!Arrays.equals(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(output)),MessageDigest.getInstance("SHA-256").digest(bytes)))
            throw new IOException("Code cache digest mismatch");
        String nativePath=null;
        if(nativeDirectory!=null && !nativeDirectory.isEmpty()) {
            Path source=PluginFiles.child(owner.directory.toRealPath(),nativeDirectory);
            Path target=Path.of(files.path("native/"+hash));Files.createDirectories(target);
            int count=0;
            try(var paths=Files.newDirectoryStream(source,"*.so")) {
                for(Path library:paths) {
                    if(++count>8 || Files.isSymbolicLink(library))throw new IOException("Native library capacity");
                    byte[] elf;
                    try(InputStream stream=Files.newInputStream(library)){elf=PluginFiles.limited(stream,16*1024*1024);}
                    validateElf(elf);
                    Path destination=target.resolve(library.getFileName());
                    if(!Files.exists(destination)) {
                        files.quota(destination,elf.length);
                        try(OutputStream stream=Files.newOutputStream(destination,StandardOpenOption.CREATE_NEW)) {
                            if(!destination.toFile().setReadOnly())throw new IOException("Library read-only mode");
                            stream.write(elf);
                        }
                    }
                    if(!Arrays.equals(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(destination)),MessageDigest.getInstance("SHA-256").digest(elf)))throw new IOException("Native library cache mismatch");
                    if(!destination.toFile().setReadOnly())throw new IOException("Native library permissions");
                }
            }
            if(count==0)throw new IOException("Native libraries unavailable");
            nativePath=target.toString();
        }
        ClassLoader parent=new ClassLoader(PluginCode.class.getClassLoader()) {
            @Override protected Class<?> findClass(String name) throws ClassNotFoundException {return owner.application.getClassLoader().loadClass(name);}
        };
        Path optimized=owner.application.getCodeCacheDir().toPath().resolve("nice-plugin-opt").resolve(owner.id);
        Files.createDirectories(optimized);
        ClassLoader loader=new DexClassLoader(output.toString(),optimized.toString(),nativePath,parent);
        loaders.put(key,loader);return loader;
    }
    /** The initializer must call System.loadLibrary from a class defined by the returned loader. */
    public void initializeJni(ClassLoader loader,String className,String method) throws Exception {
        owner.requireWorker();
        if(!loaders.containsValue(loader))throw new IllegalArgumentException("Foreign native loader");
        Class<?> type=Class.forName(className,true,loader);
        if(type.getClassLoader()!=loader)throw new IOException("JNI caller must belong to plugin loader");
        var init=type.getDeclaredMethod(method);
        if(!java.lang.reflect.Modifier.isStatic(init.getModifiers()) || init.getReturnType()!=void.class)
            throw new IOException("JNI initializer signature");
        init.setAccessible(true);init.invoke(null);
    }
    static void validateElf(byte[] elf) throws IOException {
        if(elf.length<20 || elf[0]!=0x7f || elf[1]!='E' || elf[2]!='L' || elf[3]!='F' || elf[5]!=1 || (elf[4]!=1 && elf[4]!=2))
            throw new IOException("Native ELF format");
        boolean bit64=android.os.Process.is64Bit();
        if((elf[4]==2)!=bit64)throw new IOException("Native ELF bitness");
        int machine=(elf[18]&255)|((elf[19]&255)<<8);
        String[] supported=bit64?Build.SUPPORTED_64_BIT_ABIS:Build.SUPPORTED_32_BIT_ABIS;
        if(supported.length==0)throw new IOException("Native ABI unavailable");
        String abi=supported[0];
        int expected=abi.startsWith("arm64")?183:abi.startsWith("armeabi")?40:abi.equals("x86_64")?62:abi.equals("x86")?3:-1;
        if(machine!=expected)throw new IOException("Native ELF architecture");
    }
    private static String hex(byte[] bytes){StringBuilder result=new StringBuilder();for(byte b:bytes)result.append(String.format(Locale.ROOT,"%02x",b&255));return result.toString();}
    void clear(){loaders.clear();}
}