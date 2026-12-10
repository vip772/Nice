package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import com.nice.mm.core.feature.FeatureContext;
import com.tencent.mm.boot.BuildConfig;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** Production lookup over synthetic loaders/files and a real opt-in BeanShell interpreter. */
public final class PlClientVersionChecks {
    private static ClassLoader loader(String description, boolean hasBoot) {
        return new ClassLoader(PlClientVersionChecks.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!hasBoot && name.equals("com.tencent.mm.boot.BuildConfig")) throw new ClassNotFoundException(name);
                return super.loadClass(name, resolve);
            }
            @Override public String toString() {
                if (description == null) throw new AssertionError("Inspected loader without needing the fallback");
                return description;
            }
        };
    }
    private static Application application(Path root, ClassLoader loader) {
        return new Application() {
            @Override public ClassLoader getClassLoader() { return loader; }
            @Override public File getFilesDir() {
                if (root == null) throw new AssertionError("Opened Tinker without needing the fallback");
                return root.resolve("files").toFile();
            }
            @Override public PackageManager getPackageManager() {
                return new PackageManager() {
                    @Override public PackageInfo getPackageInfo(String packageName, int flags) {
                        PackageInfo info = new PackageInfo();
                        info.versionName = "8.0.78-fixture";
                        info.versionCode = 3180;
                        return info;
                    }
                };
            }
        };
    }
    private static void value(String expected, Path root, ClassLoader loader) {
        String found = PlClientVersion.read(application(root, loader), () -> {});
        if (!expected.equals(found)) throw new AssertionError("Synthetic client version: " + found + " != " + expected);
    }
    private static Path tinker(Path parent, String name) throws Exception {
        return Files.createDirectories(parent.resolve(name).resolve("tinker"));
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        Path tree = Files.createDirectory(root.resolve("pl-client-version"));
        ClassLoader boot = loader(null, true), noVersion = loader("HostLoader without metadata", false);
        try {
            BuildConfig.set(" 0x28004e01 ", "non-arm", 3100L, "legacy");
            value("0x28004e01", null, boot);
            BuildConfig.set("", "  client-main ", 3100L, "legacy");
            value("client-main", null, boot);
            BuildConfig.set(null, null, 4_294_967_295L, "legacy");
            value("4294967295", null, boot);
            BuildConfig.set(null, null, null, " framed ");
            value("framed", null, boot);
            BuildConfig.set(" ", "ignored-after-first-field", 3100L, "legacy");
            value("0x2a", null, loader("active patch.client.ver = 0x2a, CLIENT_VERSION: 99", true));
            BuildConfig.set("x".repeat(129), null, null, null);
            value("", null, boot);
            BuildConfig.set(null, null, null, null);
            value("12801", null, loader("active clientVersion : 12801)", false));
            value("", null, loader("x".repeat(16385) + " CLIENT_VERSION=1", false));
            value("", null, loader("CLIENT_VERSION=" + "1".repeat(129), false));
            value("", tree.resolve("no-private-tree"), noVersion);

            Path normal = tinker(tree, "normal");
            Files.writeString(normal.resolve("old.properties"), "client.ver : 0x1a\r\n");
            Path patch = Files.createDirectory(normal.resolve("patch-fixture"));
            Path metadata = patch.resolve("current.meta");
            Files.writeString(metadata, "client.ver=90\npatch.client.ver = 0x4433 \n");
            value("0x4433", normal.getParent(), noVersion);
            Files.writeString(metadata, "patch.client.ver=   \npatch.client.ver=not-first\n");
            value("0x1a", normal.getParent(), noVersion);
            Files.writeString(metadata, "patch.client.ver=\npatch.client.ver: source-fallback\r");
            value("source-fallback", normal.getParent(), noVersion);
            Files.delete(metadata);
            Path external = Files.createDirectory(tree.resolve("outside"));
            Path externalMeta = Files.writeString(external.resolve("outside.meta"), "patch.client.ver=foreign");
            Files.createSymbolicLink(normal.resolve("link.meta"), externalMeta);
            Files.createSymbolicLink(normal.resolve("linked-patch"), external);
            Files.writeString(patch.resolve("ignored.bin"), "patch.client.ver=ignored-extension");
            value("0x1a", normal.getParent(), noVersion);
            Path linkedRoot = Files.createDirectory(tree.resolve("unsafe-root"));
            Files.createSymbolicLink(linkedRoot.resolve("tinker"), external);
            value("", linkedRoot, noVersion);
            value("", normal.getParent(), loader("patch.client.ver=" + "1".repeat(129), false));
            var calls = new AtomicInteger();
            try {
                PlClientVersion.read(application(normal.getParent(), noVersion), () -> {
                    if (calls.incrementAndGet() == 3) throw new RejectedExecutionException("fixture disabled");
                });
                throw new AssertionError("Read continued after owner cancellation");
            } catch (RejectedExecutionException expected) { check(calls.get() == 3); }

            Path length = tinker(tree, "file-length");
            Path lengthFile = length.resolve("limit.txt");
            String firstLine = "client.ver=allowed\n";
            Files.writeString(lengthFile, firstLine + "x".repeat(65536 - firstLine.length()));
            value("allowed", length.getParent(), noVersion);
            Files.writeString(lengthFile, firstLine + "x".repeat(65537 - firstLine.length()));
            value("", length.getParent(), noVersion);
            Files.writeString(lengthFile, "client.ver=" + "z".repeat(128));
            value("z".repeat(128), length.getParent(), noVersion);
            Files.writeString(lengthFile, "client.ver=" + "z".repeat(129));
            value("", length.getParent(), noVersion);
            Path total = tinker(tree, "byte-total");
            Files.writeString(total.resolve("base.meta"), firstLine + "x".repeat(65536 - firstLine.length()));
            for (int i = 0; i < 3; i++) Files.writeString(total.resolve("s" + i + ".meta"), "x".repeat(65536));
            value("allowed", total.getParent(), noVersion);
            Files.writeString(total.resolve("extra.meta"), "x");
            value("", total.getParent(), noVersion);
            Path nodes = tinker(tree, "node-total");
            Files.writeString(nodes.resolve("base.txt"), firstLine);
            for (int i = 0; i < 255; i++) Files.createFile(nodes.resolve("skip" + i + ".bin"));
            value("allowed", nodes.getParent(), noVersion);
            Files.createFile(nodes.resolve("last.bin"));
            value("", nodes.getParent(), noVersion);
            Path depth = tinker(tree, "dir-depth");
            Path leaf = Files.createDirectories(depth.resolve("a/b/c/d"));
            Files.writeString(leaf.resolve("base.properties"), firstLine);
            value("allowed", depth.getParent(), noVersion);
            Files.createDirectory(leaf.resolve("too-deep"));
            value("", depth.getParent(), noVersion);

            // Real-interpreter binding, new generation reads new metadata; other bindings and plain mode stay distinct.
            PluginOwner owner = new PluginOwner(feature, application(normal.getParent(), noVersion), "pl-client-version", root, (id, state) -> {});
            PluginOwner plain = new PluginOwner(feature, application(null, boot), "client-plain", root, (id, state) -> {});
            PluginOwner next = new PluginOwner(feature, application(normal.getParent(), noVersion), "pl-client-next", root, (id, state) -> {});
            String script = """
                    nice.usePlCompatibility();
                    void onLoad() {
                        if (!hostVerName.equals("8.0.78-fixture") || hostVerCode != 3180L || !moduleVer.equals(""))
                            throw new AssertionError("separate version metadata");
                    }
                    String client(e) { return hostVerClient; }
                    """;
            try {
                owner.start(script);
                HostScriptChecks.awaitRunning(owner, errors);
                check("0x1a".equals(owner.synchronous("client", null)));
                plain.start("String client(e) { return \"plain\"; }");
                HostScriptChecks.awaitRunning(plain, errors);
                check("plain".equals(plain.synchronous("client", null)));
                Files.writeString(normal.resolve("old.properties"), "client.ver=new-generation");
                next.start(script);
                HostScriptChecks.awaitRunning(next, errors);
                check("new-generation".equals(next.synchronous("client", null)));
                check("0x1a".equals(owner.synchronous("client", null)));
                check(errors.isEmpty());
            } finally {
                owner.close(); plain.close(); next.close();
                HostScriptChecks.awaitOwnerExit(owner);
                HostScriptChecks.awaitOwnerExit(plain);
                HostScriptChecks.awaitOwnerExit(next);
            }
        } finally { BuildConfig.set(null, null, null, null); }
        System.out.println("PASS PL hostVerClient: four fixed Boot fields, lazy loader/patch fallback, source priority, finite traversal/values, symlink exclusion, cancellation and real interpreter generations (synthetic host)");
    }
}
