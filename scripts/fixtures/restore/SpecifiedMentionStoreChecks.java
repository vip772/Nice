import android.content.ContentResolver;
import android.content.Context;
import android.os.Binder;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.feature.MentionExtensionSettings;
import com.nice.mm.core.feature.SpecifiedMentionTargets;
import com.nice.mm.core.feature.TextMentionSettings;
import com.nice.mm.runtime.config.ConfigProvider;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.config.SpecifiedMentionConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Real specified transaction, host snapshot and disk commits. JVM substitutes Binder and AtomicFile. */
public final class SpecifiedMentionStoreChecks {
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    private static void rejects(Runnable work) {
        try { work.run(); throw new AssertionError("Unexpectedly accepted specified write"); }
        catch (IllegalStateException | SecurityException expected) { /* Explicit rejection. */ }
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("specified-store-");
        String room = "123@chatroom", other = "456@chatroom", a = "acct_a", b = "acct_b";
        var before = List.of("wxid_a");
        try {
            Context context = new Context(root.toFile());
            var store = new ConfigStore(context);
            var provider = new ConfigProvider(); provider.fixtureContext = context;
            ContentResolver.fixtureProvider = provider;
            Binder.fixtureUid = 101;
            rejects(() -> SpecifiedMentionConfig.update(context, a, room, List.of(), before));
            store.updateAll(Map.of(MentionExtensionSettings.ENABLED.id(), true, MentionExtensionSettings.HIDDEN.id(), true,
                    TextMentionSettings.CARRIER.id(), 3));
            var lists = SpecifiedMentionConfig.update(context, a, room, List.of(), List.of("", "wxid_a", "wxid_a"));
            check(lists.get(a,room).equals(before), "Authoritative save normalizes entries");
            SpecifiedMentionConfig.update(context, b, room, List.of(), List.of("wxid_b"));
            SpecifiedMentionConfig.update(context, a, other, List.of(), List.of("wxid_c"));
            rejects(() -> SpecifiedMentionConfig.update(context, a, room, List.of(), List.of("wxid_stale")));
            android.util.AtomicFile.fail = true;
            try { rejects(() -> SpecifiedMentionConfig.update(context, a, room, before, List.of("wxid_failed"))); }
            finally { android.util.AtomicFile.fail = false; }
            var snapshot = provider.call("snapshot", null, null);
            check(snapshot.getBoolean("ok"), "Host snapshot available");
            var host = ConfigCodec.decode(ConfigStore.SCHEMA, snapshot.getByteArray("config"), true);
            lists = SpecifiedMentionTargets.decode((String) host.get(MentionExtensionSettings.SPECIFIED_TARGETS.id()));
            check(lists.get(a,room).equals(before) && lists.get(b,room).equals(List.of("wxid_b")) &&
                    lists.get(a,other).equals(List.of("wxid_c")), "Atomic failure and conflicts preserve all accounts and groups");
            check(Boolean.FALSE.equals(host.get(TextMentionSettings.ENABLED.id())), "Specified mode does not enable legacy all-recipient behavior");
            Binder.fixtureUid = 199;
            rejects(() -> SpecifiedMentionConfig.update(context, a, room, before, List.of()));
            Binder.fixtureUid = 101;
            store.update(MentionExtensionSettings.HIDDEN.id(), false);
            rejects(() -> SpecifiedMentionConfig.update(context, a, room, before, List.of()));
            store.update(MentionExtensionSettings.HIDDEN.id(), true);
            lists = SpecifiedMentionConfig.update(context, a, room, before, List.of());
            check(lists.get(a,room).isEmpty() && lists.get(b,room).equals(List.of("wxid_b")), "Clear only the selected scope");
            System.out.println("PASS real specified client/provider/ConfigStore, host snapshot, disabled/unauthorized/conflict/AtomicFile refusal and retained account/group scopes");
        } finally {
            ContentResolver.fixtureProvider = null; Binder.fixtureUid = 100;
            try (var paths = Files.walk(root)) { for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
        }
    }
}
