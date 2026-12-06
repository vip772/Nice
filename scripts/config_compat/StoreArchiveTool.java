import android.content.Context;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.runtime.config.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Compiled separately with each revision's real store/archive/media code. Platform APIs are doubles. */
public final class StoreArchiveTool { private static final String FEATURE = System.getProperty("nice.compat.feature", "disable_hot_update.enabled");
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Historical store/archive round trip");
    }
    public static void main(String[] args) throws Exception {
        var context = new Context(Path.of(args[1]).toFile());
        var store = new ConfigStore(context);
        String action = args[0];
        if (action.equals("create")) {
            var values = new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());
            values.put(FEATURE, Boolean.valueOf(args[3]));
            values.put(ConfigSchema.LOGGING_ENABLED.id(), true);
            values.put("input_hint.template", "规则${totalMsg}\n名单😀");
            for (var slot : FloatingHomeBarSettings.SLOTS) {
                Path image = Path.of(args[1], "source-" + slot.index() + ".png");
                try (var output = new DataOutputStream(Files.newOutputStream(image))) {
                    output.write(new byte[]{(byte)137,80,78,71,13,10,26,10});
                    output.writeInt(64); output.writeInt(32); output.writeInt(0x7f123450 + slot.index());
                }
                values.put(slot.icon().id(), HomeBarIconMedia.importDocument(context,
                        android.net.Uri.parse(image.toUri().toString())));
                values.put(slot.label().id(), "图标" + slot.index());
            }
            values.put(FloatingHomeBarSettings.CUSTOM_ICONS.id(), false);
            store.updateAll(values);
        } else {
            if (!action.endsWith("-local")) try (var input = Files.newInputStream(Path.of(args[2]))) { store.restore(input); }
            if ((action.equals("edit") || action.equals("edit-local"))) {
                check(ConfigStore.SCHEMA.keys().stream().noneMatch(key -> key.id().equals(FEATURE)));
                store.update(ConfigSchema.LOGGING_ENABLED.id(), false);
                store.update(FloatingHomeBarSettings.SLOTS.get(0).label().id(), "旧版已编辑");
            } else if ((action.equals("verify") || action.equals("verify-local"))) {
                var values = store.read();
                check(Boolean.valueOf(args[4]).equals(values.get(FEATURE)));
                check(Boolean.FALSE.equals(values.get(ConfigSchema.LOGGING_ENABLED.id())));
                check("规则${totalMsg}\n名单😀".equals(values.get("input_hint.template")));
                check("旧版已编辑".equals(values.get(FloatingHomeBarSettings.SLOTS.get(0).label().id())));
                check(Boolean.FALSE.equals(values.get(FloatingHomeBarSettings.CUSTOM_ICONS.id())));
                var media = new PaymentMediaStore(context);
                var files = media.referenced(values);
                check(files.size() == 4);
                for (var entry : files.entrySet()) {
                    media.verify(entry.getKey(), entry.getValue());
                    HomeBarIconMedia.validate(entry.getValue());
                }
            } else throw new IllegalArgumentException("Unsupported action");
        }
        Path output = Path.of(args[action.equals("create") ? 2 : 3]);
        try (var stream = Files.newOutputStream(output)) { store.exportBackup(stream); }
    }
}
