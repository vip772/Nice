"""Real codec and monitor JSON migration/validation; pure JVM, no Android/ART acceptance."""
from pathlib import Path
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]
SOURCE = r'''
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.config.GroupLeaveMonitorConfig;
import java.util.*;
import java.io.*;
import org.json.*;
public final class MonitorMigrationChecks {
    static int checks;
    static final String P = "group_leave_monitor.";
    static void check(boolean value, String why) { checks++; if (!value) throw new AssertionError(why); }
    static void reject(Map<String,Object> value, String why) throws Exception {
        var before = new TreeMap<>(value);
        try { GroupLeaveMonitorConfig.migrate(value); throw new AssertionError("Accepted "+why); }
        catch (IOException expected) { checks++; }
        check(value.equals(before), "failure leaves original snapshot: "+why);
    }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var oldSchema = RetiredGroupLeaveSettings.archiveSchema(schema);
        var original = new TreeMap<String,Object>(oldSchema.defaults());
        original.put(P+"join_text", "TEXT %userName%");
        original.put(P+"delay_seconds", 27);
        original.put(P+"prompt_delay_ms", 1234);
        original.put(P+"group_overrides", "{\"g@chatroom\":{\"promptType\":\"both\",\"joinText\":\"GROUP\",\"joinImages\":[\"nice-media:"+"a".repeat(64)+"\"],\"mediaMode\":\"custom\",\"delayMode\":\"custom\",\"promptDelayMs\":11}}");
        original.put(P+"reply_templates", "[{\"id\":\"t\",\"name\":\"T\",\"enabled\":false,\"joinEnabled\":false,\"joinText\":\"TEMPLATE\",\"leftFiles\":[],\"joinFavorites\":\"7|7\",\"fileDelayMs\":22}]");
        original.put(P+"reply_template_bindings", "[{\"groupId\":\"g@chatroom\",\"label\":\"G\",\"templateId\":\"t\"}]");
        for (boolean backup : new boolean[]{false,true}) {
            var decoded = ConfigCodec.decode(schema, ConfigCodec.encode(oldSchema, original, backup), backup);
            var before = new TreeMap<>(decoded);
            var migrated = GroupLeaveMonitorConfig.migrate(decoded);
            check(decoded.equals(before), "migration is nonmutating");
            check(migrated.get(P+"delay_seconds").equals(27) && migrated.get(P+"join_text").equals("TEXT %userName%"), "keep global live fields");
            check(!migrated.containsKey(P+"prompt_delay_ms"), "drop old scalar");
            var group = new JSONObject((String)migrated.get(P+"group_overrides")).getJSONObject("g@chatroom");
            check(group.keySet().equals(Set.of("promptType","joinText")) && group.getString("joinText").equals("GROUP"), "drop only retired group fields");
            var template = new JSONArray((String)migrated.get(P+"reply_templates")).getJSONObject(0);
            check(template.keySet().equals(Set.of("id","name","enabled","joinEnabled","joinText")) && !template.getBoolean("enabled"), "keep template identity and disabled flags");
            check(migrated.get(P+"reply_template_bindings").equals(original.get(P+"reply_template_bindings")), "preserve exact bindings");
            check(GroupLeaveMonitorConfig.migrate(migrated).equals(migrated), "idempotent");
            check(ConfigCodec.decode(schema, ConfigCodec.encode(schema,migrated,backup),backup).equals(migrated), "new roundtrip has no retired fields");
        }
        var value = new TreeMap<String,Object>(schema.defaults());
        for (String malformed : List.of("[]", "{", "{} {}", "{\"g\":null}", "{\"g\":{\"joinText\":12}}", "{\"g\":{\"futureUnknown\":true}}", "{\"g\":{\"joinText\":\""+"x".repeat(32769)+"\"}}")) {
            value.put(P+"group_overrides",malformed); reject(value,malformed.substring(0,Math.min(20,malformed.length())));
        }
        value.put(P+"group_overrides","{}");
        for (String malformed : List.of("{}", "[{}]", "[{\"id\":\"a\",\"name\":\"A\",\"enabled\":1}]", "[{\"id\":\"a\",\"name\":\"A\"},{\"id\":\"a\",\"name\":\"B\"}]")) {
            value.put(P+"reply_templates",malformed); reject(value,"bad template");
        }
        value.put(P+"reply_templates","[]");
        String ids=String.join("|",java.util.stream.IntStream.range(0,512).mapToObj(i->"g"+i+"@chatroom").toList());
        value.put(P+"listen_groups",ids);GroupLeaveMonitorConfig.validateConfiguration(value);check(true,"exactly 512 unique rooms");
        value.put(P+"notice_groups","overflow@chatroom");reject(value,"513 union rooms");
        value.put(P+"notice_groups","");value.put(P+"listen_groups","g@chatroom|g@chatroom");reject(value,"duplicate room");
        value.put(P+"listen_groups",false);reject(value,"wrong group-list type");
        check(GroupLeaveMonitorSettings.STATE_HEADROOM_BYTES==876544L,"complete byte components retain original headroom without underdeclaring");
        System.out.println("PASS "+checks+" real codec/JSON migration checks: disk and backup, preserved text/cards/bindings/flags, idempotent nonmutating cleanup, malformed/unknown/type/duplicate/512-513 bounds and retained budget headroom");
    }
}
'''
with tempfile.TemporaryDirectory(prefix='nice-monitor-migration-') as temp:
    out=Path(temp); driver=out/'MonitorMigrationChecks.java';driver.write_text(SOURCE)
    jar=Path('/tmp/join-json-20240303.jar')
    sources=[*map(str,(ROOT/'core/src/main/java').rglob('*.java')),str(ROOT/'runtime/src/main/java/com/nice/mm/runtime/config/GroupLeaveMonitorConfig.java'),str(driver)]
    subprocess.run(['javac','--release','17','-cp',str(jar),'-d',temp,*sources],check=True)
    subprocess.run(['java','-cp',temp+':'+str(jar),'MonitorMigrationChecks'],check=True)