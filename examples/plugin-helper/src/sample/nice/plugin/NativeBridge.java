package sample.nice.plugin;
public final class NativeBridge {
    private NativeBridge(){}
    public static void initialize(){System.loadLibrary("nice_plugin_demo");}
    public static native int value();
}
