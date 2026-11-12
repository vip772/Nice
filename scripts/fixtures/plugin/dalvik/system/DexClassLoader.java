package dalvik.system;
/** Records Android loader construction only, does not execute dex on the JVM. */
public class DexClassLoader extends ClassLoader {
 public static String dex,nativePath;public DexClassLoader(String path,String optimized,String nativeDir,ClassLoader parent){super(parent);dex=path;nativePath=nativeDir;}
}
