import me.yun.silk.SilkCodec;

/** Host-JVM JNI check. Encode synthetic SILK with known packet sizes, never user audio. */
public final class PacketTiming {
    private static native byte[] packet(int hz, int frames, int seed);

    public static void main(String[] args) {
        System.loadLibrary("nice_panel_silk");
        var codec = new SilkCodec();
        int tested = 0;
        for (int hz : new int[]{8000, 12000, 16000, 24000}) {
            for (int frames = 1; frames <= 5; frames++) {
                for (int seed = 0; seed < 10; seed++) {
                    byte[] data = packet(hz, frames, seed);
                    int actual = codec.packetFrames(data, data.length);
                    if (actual != frames) throw new AssertionError(hz + ": expected " + frames + ", got " + actual);
                    tested++;
                }
            }
        }
        byte[] buffer = new byte[1025];
        if (codec.packetFrames(buffer, 3) != 0 || codec.packetFrames(buffer, 1025) != 0 ||
                codec.packetFrames(new byte[4], 5) != 0) throw new AssertionError("Invalid length");
        System.out.println("PASS JNI: " + tested + " synthetic packets, 8/12/16/24 kHz input, 1-5 frames, length bounds");
    }
}
