package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.app.PendingIntent;
import android.app.ActivityOptions;
import android.os.Build;
import android.content.Intent;
import android.os.Bundle;
import android.os.ResultReceiver;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.core.plugin.PluginArchive;
import com.nice.mm.core.plugin.PluginCatalog;
import com.nice.mm.runtime.config.ConfigStore;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** Settings-session adapter, available with the platform off. One worker and at most one queued request. */
public final class PluginManagement implements AutoCloseable {
    private final Application application;
    private final Consumer<Throwable> errors;
    private final SharedTasks tasks = new SharedTasks(1, 2, 1);
    private final TaskOwner owner;
    private volatile boolean closed;
    private final Path directory;

    public PluginManagement(Application application, Consumer<Throwable> errors) {
        this(application, errors, null);
    }

    PluginManagement(Application application, Consumer<Throwable> errors, Path directory) {
        this.application = application;
        this.errors = errors;
        this.directory = directory;
        owner = tasks.open("settings.plugin-management", 2, errors);
    }

    @SuppressWarnings("deprecation")
    public void request(Bundle data) {
        ResultReceiver reply = data == null ? null : data.getParcelable("reply");
        if (reply == null || closed) return;
        int action = data.getInt("action");
        String id = data.getString("id", "");
        boolean needsId = action == PluginProtocol.DELETE || action == PluginProtocol.SHARE
                || action == PluginProtocol.OPEN_SETTINGS;
        if (!needsId && action != PluginProtocol.LIST && action != PluginProtocol.UNWATCH
                || !id.isEmpty() && !ScriptPluginSettings.validId(id) || needsId && id.isEmpty()) {
            reply.send(1, null);
            return;
        }
        if (action == PluginProtocol.UNWATCH || action == PluginProtocol.OPEN_SETTINGS
                || action == PluginProtocol.LIST && HostPluginRuntime.installed()) {
            HostPluginRuntime.request(data);
            return;
        }
        try {
            owner.submit(() -> {
                if (closed) return;
                try {
                    if (action == PluginProtocol.SHARE) {
                        Bundle result = share(id);
                        PendingIntent launch = result.getParcelable("share");
                        boolean delivered = false;
                        try {
                            if (!closed) { reply.send(0, result); delivered = true; }
                        } finally {
                            if (!delivered && launch != null) launch.cancel();
                        }
                        return;
                    }
                    Map<String, Object> configuration = configuration();
                    if (action == PluginProtocol.DELETE) {
                        if (ScriptPluginSettings.selected((String) configuration.get(ScriptPluginSettings.SELECTED.id())).contains(id)) {
                            reply.send(1, null);
                            return;
                        }
                        if (HostPluginRuntime.installed()) {
                            HostPluginRuntime.request(data);
                            return;
                        }
                        if (!HostPluginRuntime.attachmentsReleased()) { reply.send(3, null); return; }
                        PluginArchive.delete(directory(), id);
                    }
                    if (action == PluginProtocol.DELETE) {
                        Bundle result = new Bundle();
                        result.putString("deleted", id);
                        if (!closed) reply.send(0, result);
                    } else if (!closed) reply.send(0, snapshot(configuration));
                } catch (ShareCapacityException capacity) {
                    if (!closed) reply.send(5, null);
                } catch (IOException | RuntimeException failure) {
                    errors.accept(failure);
                    if (!closed) reply.send(action == PluginProtocol.DELETE ? 4 : 1, null);
                }
            });
        } catch (RuntimeException rejected) { reply.send(2, null); }
    }

    // Resolve only inside a management worker, including when the plugin platform is disabled.
    private Path directory() {
        return directory != null ? directory : HostPluginRuntime.directory(application);
    }
    private Map<String, Object> configuration() throws IOException {
        Bundle snapshot = application.getContentResolver().call(ConfigStore.URI, "snapshot", null, null);
        if (snapshot == null || !snapshot.getBoolean("ok") || snapshot.getByteArray("config") == null)
            throw new IOException("Plugin configuration unavailable");
        return ConfigCodec.decode(ConfigStore.SCHEMA, snapshot.getByteArray("config"), true);
    }

    private Bundle snapshot(Map<String, Object> configuration) throws IOException {
        Bundle result = new Bundle();
        result.putString("state", "READY");
        Path root = directory();
        result.putString("directory", root.toString());
        ArrayList<Bundle> plugins = new ArrayList<>();
        Set<String> selected = ScriptPluginSettings.selected((String) configuration.get(ScriptPluginSettings.SELECTED.id()));
        Set<String> missing = new TreeSet<>(selected);
        boolean released = HostPluginRuntime.attachmentsReleased();
        for (var entry : PluginCatalog.scan(root)) {
            Bundle item = new Bundle();
            item.putString("id", entry.id());
            item.putString("name", entry.name());
            item.putString("version", entry.version());
            item.putString("author", entry.author());
            item.putString("description", entry.description());
            item.putString("state", !released ? "STOPPING" : entry.plModeUnsupported() ? "PL_MODE_UNSUPPORTED"
                    : Boolean.TRUE.equals(configuration.get(ScriptPluginSettings.ENABLED.id())) && selected.contains(entry.id())
                            ? "UNAVAILABLE" : "STOPPED");
            missing.remove(entry.id());
            plugins.add(item);
        }
        for (String id : missing) {
            Bundle item = new Bundle();
            item.putString("id", id);
            item.putString("name", id);
            item.putString("state", "MISSING");
            plugins.add(item);
        }
        result.putParcelableArrayList("plugins", plugins);
        return result;
    }

    private static final class ShareCapacityException extends IOException {
        private static final long serialVersionUID = 1L;
    }

    private Bundle share(String id) throws IOException {
        Path cache = application.getCacheDir().toPath().resolve("nice-plugin-shares");
        if (Files.isSymbolicLink(cache)) throw new IOException("Plugin share cache link");
        Files.createDirectories(cache);
        // Keep accepted archives for the native sender. No timers or deletion while a new share starts.
        // At most four 32-MiB archives; expired files are reclaimed on the next explicit share.
        int count = 0;
        long now = System.currentTimeMillis();
        try (var entries = Files.newDirectoryStream(cache)) {
            for (Path file : entries) {
                if (++count > 4) throw new ShareCapacityException();
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Plugin share cache type");
                if (now - Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS).toMillis() >= 86400000L) {
                    Files.delete(file);
                    count--;
                }
            }
        }
        if (count >= 4) throw new ShareCapacityException();
        Path archive = cache.resolve(id + "-" + UUID.randomUUID() + ".zip");
        PluginArchive.zip(directory(), id, archive);
        try {
            if (closed || Thread.currentThread().isInterrupted()) throw new IOException("Plugin share cancelled");
            Intent intent = fileShareIntent(application.getClassLoader(), archive);
            // The visible Nice Activity sends this host-created intent, including Android BAL opt-in.
            ActivityOptions options = ActivityOptions.makeBasic();
            if (Build.VERSION.SDK_INT >= 36) options.setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS);
            else if (Build.VERSION.SDK_INT >= 35) options.setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            PendingIntent launch = PendingIntent.getActivity(application, archive.hashCode(), intent,
                    PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_IMMUTABLE, options.toBundle());
            Bundle result = new Bundle();
            result.putParcelable("share", launch);
            return result;
        } catch (IOException | RuntimeException failure) {
            Files.deleteIfExists(archive);
            throw failure;
        }
    }

    /** Exact 3180 ShareImgUI file branch: WXFileObject -> selector -> wrapper confirmation. */
    static Intent fileShareIntent(ClassLoader loader, Path archive) throws IOException {
        try {
            Class<?> fileType = Class.forName("com.tencent.mm.opensdk.modelmsg.WXFileObject", false, loader);
            Class<?> messageType = Class.forName("com.tencent.mm.opensdk.modelmsg.WXMediaMessage", false, loader);
            Class<?> requestType = Class.forName("com.tencent.mm.opensdk.modelmsg.SendMessageToWX$Req", false, loader);
            Object file = fileType.getConstructor(String.class).newInstance(archive.toString());
            Object message = messageType.getConstructor().newInstance();
            messageType.getField("mediaObject").set(message, file);
            messageType.getField("title").set(message, archive.getFileName().toString());
            Object request = requestType.getConstructor().newInstance();
            requestType.getField("message").set(request, message);
            Bundle data = new Bundle();
            requestType.getMethod("toBundle", Bundle.class).invoke(request, data);
            data.putInt("_mmessage_sdkVersion", 0x26082900);
            data.putString("_mmessage_appPackage", "com.tencent.mm.openapi");
            data.putString("SendAppMessageWrapper_AppId", "wx4310bbd51be7d979");
            Intent next = new Intent().setClassName("com.tencent.mm", "com.tencent.mm.ui.transmit.SendAppMessageWrapperUI")
                    .putExtras(data).putExtra("animation_pop_in", true);
            return new Intent().setClassName("com.tencent.mm", "com.tencent.mm.ui.transmit.SelectConversationUI")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("Select_Conv_NextStep", next);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            throw new IOException("Plugin native file share unavailable", failure);
        }
    }

    @Override public void close() {
        closed = true;
        owner.close();
        tasks.close();
    }
}
