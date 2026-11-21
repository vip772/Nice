import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/** Read-only APK resource evidence; Java 17 standard library, no Gradle/APK/device build. */
public class InspectProfilePatchPixels {
    static String quoted(String value) { return "\"" + value + "\""; }
    static String digest(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    static String digestFile(InputStream input) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[1024 * 1024];
        int size;
        while ((size = input.read(buffer)) != -1) digest.update(buffer, 0, size);
        return HexFormat.of().formatHex(digest.digest());
    }
    static String colors(Map<Integer, Integer> colors) {
        StringBuilder out = new StringBuilder("{");
        for (var item : colors.entrySet()) {
            if (out.length() > 1) out.append(',');
            out.append(quoted(String.format("#%08x", item.getKey()))).append(':').append(item.getValue());
        }
        return out.append('}').toString();
    }
    static String pngChunks(byte[] bytes) throws Exception {
        StringBuilder out = new StringBuilder("[");
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        int offset = 8;
        while (offset + 12 <= bytes.length) {
            int length = buffer.getInt(offset);
            String name = new String(bytes, offset + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
            if (length < 0 || offset + 12L + length > bytes.length) throw new IllegalArgumentException("PNG chunk");
            if (name.equals("npTc")) {
                if (out.length() > 1) out.append(',');
                byte[] payload = java.util.Arrays.copyOfRange(bytes, offset + 8, offset + 8 + length);
                out.append("{\"name\":\"npTc\",\"size\":").append(length)
                    .append(",\"sha256\":").append(quoted(digest(payload)))
                    .append(",\"x_divs\":").append(payload[1] & 255)
                    .append(",\"y_divs\":").append(payload[2] & 255)
                    .append(",\"color_slots\":").append(payload[3] & 255).append('}');
            }
            offset += 12 + length;
        }
        return out.append(']').toString();
    }
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("APK path");
        String apkHash;
        try (InputStream in = java.nio.file.Files.newInputStream(java.nio.file.Path.of(args[0]))) {
            apkHash = digestFile(in);
        }
        StringBuilder out = new StringBuilder("{\n  \"scope\":\"Static APK nine-patch pixels; no user image or runtime screenshot.\",\n  \"apk_sha256\":")
            .append(quoted(apkHash)).append(",\n  \"patches\":[\n");
        try (ZipFile zip = new ZipFile(args[0])) {
            String[] names = {"r/z/anz.9.png", "r/z/ao0.9.png", "r/z/ao1.9.png", "r/z/ao2.9.png"};
            for (int n = 0; n < names.length; n++) {
                byte[] bytes;
                try (InputStream in = zip.getInputStream(zip.getEntry(names[n]))) { bytes = in.readAllBytes(); }
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                if (image == null) throw new IllegalArgumentException("Unsupported PNG");
                int pngType = bytes[25] & 255;
                int bitDepth = bytes[24] & 255;
                if (bitDepth != 8) throw new IllegalArgumentException("Expected 8-bit evidence PNG");
                Map<Integer, Integer> histogram = new LinkedHashMap<>();
                StringBuilder rows = new StringBuilder("[");
                String previous = null;
                int from = 0;
                for (int y = 0; y <= image.getHeight(); y++) {
                    Map<Integer, Integer> row = new LinkedHashMap<>();
                    if (y < image.getHeight()) for (int x = 0; x < image.getWidth(); x++) {
                        // Java's CS_GRAY getRGB applies a transfer curve. Use encoded PNG
                        // grey samples directly so 0x19 stays 0x19 (not sRGB 0x58).
                        int color;
                        if (pngType == 0 || pngType == 4) {
                            int gray = image.getRaster().getSample(x, y, 0);
                            int alpha = pngType == 4 ? image.getRaster().getSample(x, y, 1)
                                : image.getColorModel().hasAlpha() ? image.getAlphaRaster().getSample(x, y, 0) : 255;
                            color = (alpha << 24) | (gray << 16) | (gray << 8) | gray;
                        } else color = image.getRGB(x, y);
                        row.merge(color, 1, Integer::sum);
                        histogram.merge(color, 1, Integer::sum);
                    }
                    String current = y < image.getHeight() ? colors(row) : null;
                    if (previous != null && !previous.equals(current)) {
                        if (rows.length() > 1) rows.append(',');
                        rows.append("{\"first_y\":").append(from).append(",\"last_y\":").append(y - 1)
                            .append(",\"colors_per_row\":").append(previous).append('}');
                        from = y;
                    }
                    previous = current;
                }
                rows.append(']');
                if (n != 0) out.append(",\n");
                out.append("    {\"entry\":").append(quoted(names[n])).append(",\"sha256\":").append(quoted(digest(bytes)))
                    .append(",\"width\":").append(image.getWidth()).append(",\"height\":").append(image.getHeight())
                    .append(",\"png_color_type\":").append(pngType).append(",\"png_bit_depth\":").append(bitDepth)
                    .append(",\"argb_histogram\":").append(colors(histogram)).append(",\"row_runs\":").append(rows)
                    .append(",\"nine_patch_chunks\":").append(pngChunks(bytes)).append('}');
            }
        }
        System.out.println(out.append("\n  ]\n}"));
    }
}
