import com.nice.mm.core.config.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Compiled against the selected historical production code, without changing its reader. */
public final class TargetCodecTool {
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        boolean backup = Boolean.parseBoolean(args[1]);
        if (args[0].equals("schema")) {
            var lines = new ArrayList<String>();
            for (var key : schema.keys()) lines.add(key.id() + "\t" + key.type().getSimpleName() + "\t" + key.backupPolicy());
            Files.write(Path.of(args[2]), lines);
            return;
        }
        if (args[0].equals("write")) {
            var properties = new Properties();
            try (var input = Files.newInputStream(Path.of(args[2]))) { properties.load(input); }
            var values = new TreeMap<String,Object>();
            for (var key : schema.keys()) if (properties.containsKey(key.id())) {
                String text = properties.getProperty(key.id());
                Object value;
                if (key.type() == Boolean.class) {
                    if (!text.equals("true") && !text.equals("false")) throw new IOException("Invalid boolean");
                    value = Boolean.valueOf(text);
                } else if (key.type() == Integer.class) value = Integer.valueOf(text);
                else value = text;
                values.put(key.id(), value);
            }
            if (values.size() != properties.size()) throw new IOException("Unsupported historical field");
            Files.write(Path.of(args[3]), ConfigCodec.encode(schema, values, backup));
        } else if (args[0].equals("edit")) {
            byte[] bytes;
            try (var input = Files.newInputStream(Path.of(args[2]))) { bytes = ConfigCodec.readBounded(input); }
            var values = new TreeMap<>(ConfigCodec.decode(schema, bytes, backup));
            values.put(ConfigSchema.LOGGING_ENABLED.id(), false);
            Files.write(Path.of(args[3]), ConfigCodec.encode(schema, values, backup));
        } else if (args[0].equals("read")) {
            byte[] bytes;
            try (var input = Files.newInputStream(Path.of(args[2]))) { bytes = ConfigCodec.readBounded(input); }
            var values = ConfigCodec.decode(schema, bytes, backup);
            var properties = new Properties();
            for (var key : schema.keys()) if (!backup || key.backupPolicy() == BackupPolicy.INCLUDE)
                properties.setProperty(key.id(), String.valueOf(values.get(key.id())));
            try (var output = Files.newOutputStream(Path.of(args[3]))) { properties.store(output, null); }
        } else throw new IOException("Unsupported action");
    }
}
