package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Intent;
import android.os.*;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.ScriptPluginSettings;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.zip.ZipFile;

/** Production settings adapter; provider, Android pending intent and OpenSDK are explicit doubles. */
public final class PluginManagementChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private record Reply(int code, Bundle data) { }
    private static Reply request(PluginManagement management, int action, String id) throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        AtomicReference<Reply> value = new AtomicReference<>();
        Bundle data = new Bundle(); data.putInt("action", action); data.putString("id", id);
        data.putParcelable("reply", new ResultReceiver(null) {
            @Override protected void onReceiveResult(int code, Bundle result) {
                value.set(new Reply(code, result)); ready.countDown();
            }
        });
        management.request(data);
        check(ready.await(5, TimeUnit.SECONDS));
        return value.get();
    }
    public static void main(String[] args) throws Exception {
        Looper.getMainLooper();
        Path root = Files.createTempDirectory("nice-management-adapter-");
        System.setProperty("nice.plugin.test.files", root.toString());
        Path directory = Files.createDirectory(root.resolve("plugins"));
        Path demo = Files.createDirectory(directory.resolve("demo"));
        Files.writeString(demo.resolve("main.java"), "void onLoad(){}");
        Files.write(demo.resolve("helper.dex"), new byte[] {1, 2, 3});
        AtomicReference<Map<String, Object>> configuration = new AtomicReference<>(ConfigSchema.standard().defaults());
        ContentResolver.snapshot = () -> {
            try {
                Bundle result = new Bundle(); result.putBoolean("ok", true);
                result.putByteArray("config", ConfigCodec.encode(ConfigSchema.standard(), configuration.get(), true));
                return result;
            } catch (Exception failure) { throw new AssertionError(failure); }
        };
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        // The default constructor must resolve the host Context, including a private profile.
        for (String user : List.of("owner", "private-profile")) {
            Path media = root.resolve(user).resolve("Android/media/com.tencent.mm");
            Application app = new Application() {
                @Override public java.io.File[] getExternalMediaDirs() {
                    return new java.io.File[]{media.toFile()};
                }
            };
            Path expected = media.resolve("Nice/脚本插件");
            check(HostPluginRuntime.directory(app).equals(expected));
            check(!Files.exists(expected));
            try (PluginManagement management = new PluginManagement(app, errors::add)) {
                // No platform storage lookup or directory creation on the settings-entry constructor.
                check(!Files.exists(expected));
                Reply list = request(management, PluginProtocol.LIST, "");
                check(list.code == 0 && list.data.getString("directory", "").equals(expected.toString()));
                check(list.data.getParcelableArrayList("plugins").isEmpty() && Files.isDirectory(expected));
                Path plugin = Files.createDirectory(expected.resolve("profile_demo"));
                Files.writeString(plugin.resolve("main.java"), "void onLoad(){}");
                check(request(management, PluginProtocol.LIST, "").data.getParcelableArrayList("plugins").size() == 1);
                check(request(management, PluginProtocol.DELETE, "profile_demo").code == 0 && !Files.exists(plugin));
            }
        }
        for (java.io.File[] unavailable : new java.io.File[][]{null, new java.io.File[0], new java.io.File[]{null, root.toFile()}}) {
            Application app = new Application() {
                @Override public java.io.File[] getExternalMediaDirs() { return unavailable; }
            };
            try { HostPluginRuntime.directory(app); throw new AssertionError("No cross-profile/volume fallback"); }
            catch (IllegalStateException expected) { }
        }
        check(errors.isEmpty());
        System.out.println("PASS Context-owned owner/private-profile plugin management: fresh-directory LIST, visible root, independent files/delete, unavailable primary rejected without cross-user fallback");
        try (PluginManagement management = new PluginManagement(new Application(), errors::add, directory)) {
            Reply list = request(management, PluginProtocol.LIST, "");
            check(list.code == 0 && list.data.getParcelableArrayList("plugins").size() == 1);
            Path rejected = Files.createDirectory(directory.resolve("wrong-mode"));
            Files.writeString(rejected.resolve("main.java"), "nice.usePlCompatibility();\nvoid onLoad() {}");
            Files.writeString(rejected.resolve("info.prop"), "runtime=host\napi=2\nprocess=appbrand\n");
            Reply mixed = request(management, PluginProtocol.LIST, "");
            ArrayList<Bundle> entries = mixed.data.getParcelableArrayList("plugins");
            check(mixed.code == 0 && entries.size() == 2
                    && entries.get(0).getString("state", "").equals("STOPPED")
                    && entries.get(1).getString("state", "").equals("PL_MODE_UNSUPPORTED"));
            check(request(management, PluginProtocol.DELETE, "wrong-mode").code == 0 && !Files.exists(rejected));
            System.out.println("PASS disabled-platform catalog reports only the unsupported marked entry");
            for (int cycle = 0; cycle < 4; cycle++) {
                Reply share = request(management, PluginProtocol.SHARE, "demo");
                if (share.code != 0) { for (Throwable failure : errors) failure.printStackTrace(); throw new AssertionError("share cycle " + cycle + " code " + share.code); }
                PendingIntent pending = share.data.getParcelable("share");
                check(pending.intent.className.equals("com.tencent.mm.ui.transmit.SelectConversationUI"));
                Intent next = pending.intent.getExtras().getParcelable("Select_Conv_NextStep");
                check(next.className.equals("com.tencent.mm.ui.transmit.SendAppMessageWrapperUI"));
                Path archive = Path.of(next.getExtras().getString("file", ""));
                try (ZipFile zip = new ZipFile(archive.toFile())) { check(zip.getEntry("demo/helper.dex") != null); }
                check(next.getExtras().getString("SendAppMessageWrapper_AppId", "").equals("wx4310bbd51be7d979"));
            }
            check(request(management, PluginProtocol.SHARE, "demo").code == 5);
            check(Files.exists(demo.resolve("main.java")));
            var selected = new HashMap<>(configuration.get());
            selected.put(ScriptPluginSettings.SELECTED.id(), "demo"); configuration.set(selected);
            check(request(management, PluginProtocol.DELETE, "demo").code != 0);
            check(Files.exists(demo));
            configuration.set(ConfigSchema.standard().defaults());
            check(request(management, PluginProtocol.DELETE, "demo").code == 0);
            check(!Files.exists(demo));
            check(request(management, PluginProtocol.DELETE, "../outside").code != 0);
            // Stale archive cache is reclaimed only on a new user request, without idle timers.
            Files.createDirectory(demo); Files.writeString(demo.resolve("main.java"), "void onLoad(){}");
            Path cache = root.resolve("cache/nice-plugin-shares");
            try (var files = Files.newDirectoryStream(cache)) {
                for (Path file : files) Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(0));
            }
            check(request(management, PluginProtocol.SHARE, "demo").code == 0);
            try (var files = Files.list(cache)) { check(files.count() == 1); }
            // Close exactly after Android creates the launch handle but before it reaches Nice.
            AtomicReference<PendingIntent> abandoned = new AtomicReference<>();
            CountDownLatch created = new CountDownLatch(1);
            AtomicInteger replies = new AtomicInteger();
            PendingIntent.onCreated = pending -> {
                abandoned.set(pending);
                management.close();
                created.countDown();
            };
            Bundle sharing = new Bundle();
            sharing.putInt("action", PluginProtocol.SHARE); sharing.putString("id", "demo");
            sharing.putParcelable("reply", new ResultReceiver(null) {
                @Override protected void onReceiveResult(int code, Bundle result) { replies.incrementAndGet(); }
            });
            management.request(sharing);
            check(created.await(5, TimeUnit.SECONDS));
            check(abandoned.get().cancelled.await(5, TimeUnit.SECONDS));
            check(replies.get() == 0);
        } finally {
            PendingIntent.onCreated = null;
            ContentResolver.snapshot = null; System.clearProperty("nice.plugin.test.files");
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("PASS production management with platform off: list/delete and selected refusal; native file selector/wrapper intent, full attachment ZIP, four-archive cache refusal, lazy expiry and undelivered launch cancellation on close; explicit provider/OpenSDK/PendingIntent doubles, no sends");
    }
}
