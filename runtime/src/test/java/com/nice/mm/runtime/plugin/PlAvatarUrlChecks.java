package com.nice.mm.runtime.plugin;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostDirectory;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** Two real BeanShell signatures; Android and the host database are fixtures. */
public final class PlAvatarUrlChecks {
    private static final String BIG_SQL = "SELECT substr(CASE WHEN reserved1<>'' THEN reserved1 ELSE reserved2 END,1,4097) FROM img_flag WHERE username=? LIMIT 1";
    private static final String SMALL_SQL = "SELECT substr(CASE WHEN reserved2<>'' THEN reserved2 ELSE reserved1 END,1,4097) FROM img_flag WHERE username=? LIMIT 1";

    private static void expect(String message, Work action) throws Throwable {
        try { action.run(); }
        catch (IllegalArgumentException | IllegalStateException expected) {
            if (!message.equals(expected.getMessage())) throw new AssertionError(expected);
            return;
        }
        throw new AssertionError("Expected rejection: " + message);
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        Application app = new Application();
        PluginOwner owner = new PluginOwner(feature, app, "pl-avatar-url", root, (id, state) -> {});
        gp0.j1.Database earlier = gp0.j1.STORE.f;
        gp0.j1.Database db = new gp0.j1.Database();
        gp0.j1.STORE.f = db;
        AtomicInteger queries = new AtomicInteger();
        db.scriptAvatar = (sql, args) -> {
            boolean big = BIG_SQL.equals(sql);
            check((big || SMALL_SQL.equals(sql)) && args.length == 1);
            queries.incrementAndGet();
            if (args[0].equals("missing")) return List.of();
            String value = switch (args[0]) {
                case "both" -> big ? "large" : "small";
                case "only-large" -> "large";
                case "only-small" -> "small";
                case "raw-large" -> big ? " \t " : "small";
                case "raw-small" -> big ? "large" : " ";
                case "null-fields" -> null;
                case "empty-fields" -> "";
                case "at-result-limit" -> "v".repeat(4096);
                case "over-result-limit" -> big ? "v".repeat(4097) : "small";
                case "changed-account" -> { db.accountValue = "other"; yield "small"; }
                case "changed-db" -> { gp0.j1.STORE.f = new gp0.j1.Database(); yield "small"; }
                default -> {
                    check(args[0].equals("u".repeat(512)));
                    yield "id allowed";
                }
            };
            return List.<Object[]>of(new Object[]{value});
        };
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    void noQuery(event) {
                        if (!getAvatarUrl(null).isEmpty() || !getAvatarUrl("\u3000\u00a0", false).isEmpty())
                            throw new AssertionError("blank source contract");
                    }
                    void checkAvatars(event) {
                        if (!getAvatarUrl("both").equals("large") || !getAvatarUrl("both", true).equals("large")
                            || !getAvatarUrl("both", false).equals("small")) throw new AssertionError("preference or arity");
                        if (!getAvatarUrl("only-small").equals("small") || !getAvatarUrl("only-large", false).equals("large"))
                            throw new AssertionError("fallback direction");
                        if (!getAvatarUrl("raw-large").equals(" \t ") || !getAvatarUrl("raw-small", false).equals(" "))
                            throw new AssertionError("raw value was rewritten");
                        if (!getAvatarUrl("missing").isEmpty() || !getAvatarUrl("null-fields", false).isEmpty()
                            || !getAvatarUrl("empty-fields").isEmpty()) throw new AssertionError("no URL contract");
                    }
                    String readAvatar(e) { return getAvatarUrl(e, false); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            PluginData data = bindTestDirectory(owner);
            work(owner, () -> {
                owner.invoke("noQuery", null, true, 2000);
                check(queries.get() == 0 && db.accountReads == 0);
                owner.invoke("checkAvatars", null, true, 2000);
                check(queries.get() == 10 && db.accountReads == 20 && db.closes == 30);
                try (var ordinary = new HostDirectory(app.getClassLoader())) {
                    check("large".equals(ordinary.avatarUrl("both")));
                    check("small".equals(ordinary.avatarUrl("only-small")));
                }
                check("id allowed".equals(data.plAvatarUrl("u".repeat(512), true)));
                int prior = queries.get();
                expect("Directory argument budget", () -> data.plAvatarUrl("u".repeat(513), true));
                check(prior == queries.get());
                check(data.plAvatarUrl("at-result-limit", false).length() == 4096);
                expect("Directory result budget", () -> data.plAvatarUrl("over-result-limit", true));
                check("small".equals(data.plAvatarUrl("over-result-limit", false)));
                expect("Database or account changed during operation", () -> data.plAvatarUrl("changed-account", false));
                db.accountValue = "account";
                check(db.closes == db.accountReads + queries.get());
            });
            int prior = queries.get();
            reject(() -> owner.synchronous("readAvatar", "both"));
            check(prior == queries.get());
            work(owner, () -> {
                expect("Database or account changed during operation", () -> data.plAvatarUrl("changed-db", true));
                check(db.closes == db.accountReads + queries.get());
            });
            check(errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = earlier;
            owner.close();
            HostScriptChecks.awaitOwnerExit(owner);
        }
        System.out.println("PASS PL avatar URL: both real-interpreter overloads, null/empty-only fallback, unchanged directory consumer, result/ID boundaries, worker/cursor/account/DB (doubles)");
    }
}
