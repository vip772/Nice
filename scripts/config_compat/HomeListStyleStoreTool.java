import android.content.Context;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.config.HomeBarIconMedia;
import com.nice.mm.runtime.config.PaymentMediaStore;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** Same helper compiled with each revision's unmodified core/store/archive/media code. */
public final class HomeListStyleStoreTool {
    private static final String ENABLED = "home_capsule_list.enabled";
    private static final String STYLE = "home_capsule_list.style";
    private static final String SHADOW = "home_capsule_list.shadow";
    private static final String GLASS = "home_capsule_list.glass";
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        String action = args[0];
        Path root = Path.of(args[1]);
        var context = new Context(root.toFile());
        var store = new ConfigStore(context);
        boolean enabled = Boolean.parseBoolean(args[5]);
        int style = Integer.parseInt(args[6]);
        boolean previous = action.endsWith("previous");
        check(ConfigStore.SCHEMA.keys().stream().anyMatch(k -> k.id().equals(STYLE)) != previous,
                "Wrong production schema revision");
        if (action.startsWith("create")) {
            var values = new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());
            values.put(ENABLED, enabled);
            if (!previous) values.put(STYLE, style);
            values.put(SHADOW, 4);
            values.put(GLASS, true);
            values.put(ConfigSchema.LOGGING_ENABLED.id(), true);
            values.put("input_hint.template", "规则${totalMsg}\n名单😀");
            for (var slot : FloatingHomeBarSettings.SLOTS) {
                Path image = root.resolve("source-" + slot.index() + ".png");
                // Explicit PNG double payload; not a real Android decoder or user's media.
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
            if (!args[4].equals("local")) {
                try (var input = Files.newInputStream(Path.of(args[2]))) { store.restore(input); }
            }
            var values = store.read();
            if (previous) {
                check(Boolean.valueOf(enabled).equals(values.get(ENABLED)), "Old enabled");
                check(Integer.valueOf(4).equals(values.get(SHADOW)), "Old shadow");
                check(Boolean.TRUE.equals(values.get(GLASS)), "Old glass");
                store.update(ENABLED, !enabled);
                store.update(SHADOW, 1);
                store.update(GLASS, false);
                store.update(ConfigSchema.LOGGING_ENABLED.id(), false);
                store.update(FloatingHomeBarSettings.SLOTS.get(0).label().id(), "旧版已编辑");
            } else {
                boolean upgrade = action.equals("verify-upgrade");
                check(Boolean.valueOf(upgrade ? enabled : !enabled).equals(values.get(ENABLED)), "Enabled roundtrip");
                check(Integer.valueOf(upgrade ? 0 : style).equals(values.get(STYLE)), "Style default/preservation");
                check(Integer.valueOf(upgrade ? 4 : 1).equals(values.get(SHADOW)), "Shadow edit");
                check(Boolean.valueOf(upgrade).equals(values.get(GLASS)), "Glass edit");
                check(Boolean.valueOf(upgrade).equals(values.get(ConfigSchema.LOGGING_ENABLED.id())), "Logging edit");
                check("规则${totalMsg}\n名单😀".equals(values.get("input_hint.template")), "Unicode preserved");
                check((upgrade ? "图标0" : "旧版已编辑").equals(
                        values.get(FloatingHomeBarSettings.SLOTS.get(0).label().id())), "Label edit");
                for (int invalid : new int[]{-1, 2}) {
                    try { store.update(STYLE, invalid); throw new AssertionError("Invalid style accepted"); }
                    catch (IllegalArgumentException expected) { }
                    check(values.equals(store.read()), "Rejected update changed storage");
                }
            }
        }
        Map<String,Object> finalValues = store.read();
        check(Boolean.FALSE.equals(finalValues.get(FloatingHomeBarSettings.CUSTOM_ICONS.id())), "Disabled icon setting");
        var media = new PaymentMediaStore(context);
        var files = media.referenced(finalValues);
        check(files.size() == 4, "Four disabled attachments retained");
        for (var entry : files.entrySet()) {
            media.verify(entry.getKey(), entry.getValue());
            HomeBarIconMedia.validate(entry.getValue());
        }
        try (var output = Files.newOutputStream(Path.of(args[3]))) { store.exportBackup(output); }
    }
}
