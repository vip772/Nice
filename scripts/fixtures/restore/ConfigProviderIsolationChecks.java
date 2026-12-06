import com.nice.mm.core.config.*;
import com.nice.mm.runtime.config.*;
import java.nio.file.*;
import java.util.*;

/** Runs the actual Provider/Store error path. IPC and diagnostics disk are explicit doubles. */
public final class ConfigProviderIsolationChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError("provider isolation"); }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("provider-isolation-");
        try {
            var context = new android.content.Context(root.toFile());
            var provider = new ConfigProvider();
            provider.fixtureContext = context;
            byte[] corrupt = ConfigCodec.encode(ConfigStore.SCHEMA, ConfigStore.SCHEMA.defaults(), false);
            corrupt[corrupt.length - 1] ^= 1;
            Files.write(root.resolve("nice-config-v2.bin"), corrupt);
            TransferRecordStore.allowSnapshots = true;
            var failed = provider.call("snapshot", null, null);
            check(!failed.getBoolean("ok"));
            check("CONFIGURATION_OR_STORAGE_UNAVAILABLE".equals(failed.getString("error")));
            var status = provider.call("status", null, null);
            check(status.getBoolean("ok") && "fixture-available".equals(status.getString("state")));
            check(status.getBundle("transferRecords") != null);
            TransferRecordStore.failSnapshots = true;
            status = provider.call("status", null, null);
            check(status.getBoolean("ok") && "fixture-available".equals(status.getString("state")));
            check(status.getBoolean("transferRecordsUnavailable"));
            check(Arrays.equals(corrupt, Files.readAllBytes(root.resolve("nice-config-v2.bin"))));
            Files.write(root.resolve("nice-config-v2.bin"), ConfigCodec.encode(ConfigStore.SCHEMA, ConfigStore.SCHEMA.defaults(), false));
            check(provider.call("snapshot", null, null).getBoolean("ok"));
            System.out.println("PASS actual ConfigProvider: corrupted configuration failure is explicit/redacted; status survives config and record-store failure; disk retained and recovery works; IPC/diagnostics/SQLite doubles");
        } finally {
            TransferRecordStore.allowSnapshots = false;
            TransferRecordStore.failSnapshots = false;
            try (var paths = Files.walk(root)) { for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path); }
        }
    }
}
