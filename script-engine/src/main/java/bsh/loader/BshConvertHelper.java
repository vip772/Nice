package bsh.loader;
import java.io.IOException;
/** Nice scripts are interpreted; arbitrary JVM/Dex/So loading is not part of the isolated API. */
public class BshConvertHelper {
    public ClassLoader createCustomLoader(byte[] bytes, ClassLoader parent) { throw new UnsupportedOperationException("Generated classes unavailable"); }
    public ClassLoader convertClassToLoader(String name, byte[] code, ClassLoader parent) throws IOException { throw new IOException("Generated classes unavailable"); }
    public ClassLoader convertDexToLoader(String path, ClassLoader parent) throws IOException { throw new IOException("Dex loading unavailable"); }
    public ClassLoader convertJarToLoader(String path, ClassLoader parent) throws IOException { throw new IOException("Jar loading unavailable"); }
    public ClassLoader convertAarToLoader(String path, ClassLoader parent) throws IOException { throw new IOException("Aar loading unavailable"); }
}
