"""Compile and exercise the real RuntimeFeatures binding table with Java 17.

The production core sources and RuntimeFeatures.java are compiled into a fresh temporary
output. Runtime installer/platform classes are generated as narrow Java stubs only so this
check does not require Android, Gradle, an APK, or runtime host code. The real
FeatureDefinitions, FeatureResourcePlan, FeatureRegistry, and RuntimeFeatures.register
execute in the driver. ``--source-ref`` reads a Git snapshot without checking it out; the
known member-statistics snapshot fails while FeatureDefinitions initializes because its
resource envelope is already over the admission ceiling, which is reported explicitly.
"""
from __future__ import annotations

import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
CORE = ROOT / "core/src/main/java"
RUNTIME_FEATURES = "runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java"


DRIVER = r'''package com.nice.mm.runtime;

import android.app.Application;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.FeatureResourcePlan;
import com.nice.mm.core.feature.FeatureResources;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.TaskOwner;
import java.lang.reflect.Field;
import java.lang.reflect.Executable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class FeatureBindingChecks {
    private FeatureBindingChecks() { }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static final class NoopResources implements FeatureResources {
        private static UnsupportedOperationException unavailable() {
            return new UnsupportedOperationException("business installer executed in default-off check");
        }
        @Override public TaskOwner tasks(String feature, Consumer<Throwable> errors) { throw unavailable(); }
        @Override public <K, V> BudgetCache<K, V> cache(String feature) { throw unavailable(); }
        @Override public AutoCloseable own(String feature, AutoCloseable handle) { throw unavailable(); }
        @Override public AutoCloseable observe(Executable method, String feature,
                                               Consumer<Executable> callback) { throw unavailable(); }
    }

    private static FeatureRegistry registry() {
        return FeatureRegistry.withFeatureErrors(ConfigSchema.standard(), new NoopResources(),
                "com.tencent.mm", (feature, failure) -> { throw new AssertionError(failure); });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ?> privateMap(FeatureRegistry registry, String name) throws Exception {
        Field field = FeatureRegistry.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<String, ?>) field.get(registry);
    }

    private static void checkEnvelope() {
        FeatureResourcePlan plan = new FeatureResourcePlan(FeatureDefinitions.all());
        System.out.println("Resource totals: modifyingTargets=" + plan.total(FeatureBudget::modifyingTargets)
                + " handles=" + plan.total(FeatureBudget::handles)
                + " ownedHandles=" + plan.total(FeatureBudget::ownedHandles)
                + " observations=" + plan.total(FeatureBudget::observations)
                + " taskSlots=" + plan.total(FeatureBudget::taskSlots)
                + " cacheEntries=" + plan.total(FeatureBudget::cacheEntries)
                + " cacheBytes=" + plan.total(FeatureBudget::cacheBytes)
                + " capabilityLeases=" + plan.total(FeatureBudget::capabilityLeases)
                + " afterTargets=" + plan.total(FeatureBudget::afterTargets)
                + " scopedTargets=" + plan.total(FeatureBudget::scopedTargets));
    }

    private static void positive() throws Exception {
        FeatureRegistry registry = registry();
        try {
            RuntimeFeatures.register(registry, new Application());
            List<String> expected = FeatureDefinitions.all().stream()
                    .map(FeatureDefinition::id).toList();
            Map<String, ?> definitions = privateMap(registry, "definitions");
            Map<String, ?> installers = privateMap(registry, "installers");
            check(definitions.size() == expected.size(), "definition count changed");
            check(definitions.keySet().equals(Set.copyOf(expected)), "definition IDs differ");
            check(installers.keySet().equals(definitions.keySet()), "installer IDs differ");
            List<String> expectedOrder = new ArrayList<>();
            expectedOrder.add(com.nice.mm.core.feature.DpiSettings.ID);
            expectedOrder.add(FloatingHomeBarSettings.ID);
            expectedOrder.addAll(expected.stream()
                    .filter(id -> !id.equals(FloatingHomeBarSettings.ID) && !id.equals(com.nice.mm.core.feature.DpiSettings.ID)).toList());
            check(new ArrayList<>(definitions.keySet()).equals(expectedOrder),
                    "home-bar registration order changed");
            check(StubCalls.count() == 0, "register executed an installer");

            Map<String,Object> defaults = ConfigSchema.standard().defaults();
            registry.apply(defaults, 3180L);
            List<String> required = FeatureDefinitions.all().stream()
                    .filter(definition -> definition.requiresInstallation(defaults))
                    .map(FeatureDefinition::id).toList();
            List<String> visible = FeatureDefinitions.all().stream()
                    .filter(definition -> definition.enabledIn(defaults))
                    .map(FeatureDefinition::id).toList();
            check(StubCalls.count() == required.size(), "required base/default-on installer count differs");
            check(registry.states().entrySet().stream().allMatch(entry -> (required.contains(entry.getKey()) ? "ENABLED" : "DISABLED").equals(entry.getValue())),
                    "required base/default-on installation states differ");
            check(visible.equals(List.of(com.nice.mm.core.feature.QuickSettingsSettings.ID)),
                    "only the requested settings shortcut is visibly default-on");
            FeatureDefinition toolbar = FeatureDefinitions.all().stream()
                    .filter(definition -> definition.id().equals(com.nice.mm.core.feature.ChatToolbarSettings.ID)).findFirst().orElseThrow();
            check(!toolbar.enabledIn(defaults) && toolbar.requiresInstallation(defaults),
                    "toolbar retains source base footer hooks while visible buttons remain default-off");
            if (defaults.containsKey("mention_text.enabled")) {
                Map<String,Object> both = new java.util.HashMap<>(defaults);
                both.put("mention_text.enabled", true);
                both.put("mention_extension.enabled", true);
                registry.apply(both, 3180L);
                check("ENABLED".equals(registry.states().get("mention_text"))
                        && "ENABLED".equals(registry.states().get("mention_extension")), "Both mention owners installed");
                check(StubCalls.mentionCalls() == 2, "The real binding passes one router to both owners");
            }
            checkEnvelope();
            System.out.println("PASS real RuntimeFeatures.register: definitions/installers exact, DPI before home-bar, remaining order preserved, required source base hooks and declared default-on installers execute");
        } finally {
            registry.close();
        }
    }

    private static void expectBindingRejection() throws Exception {
        FeatureRegistry registry = registry();
        try {
            try {
                RuntimeFeatures.register(registry, new Application());
                throw new AssertionError("binding mismatch was accepted");
            } catch (IllegalStateException expected) {
                check("Feature bindings incomplete".equals(expected.getMessage()),
                        "wrong binding rejection: " + expected.getMessage());
                check(StubCalls.count() == 0, "binding rejection executed an installer");
                System.out.println("PASS negative binding registration rejected: " + expected.getMessage());
            }
        } finally {
            registry.close();
        }
    }

    public static void main(String[] args) throws Exception {
        boolean sourceSnapshot = args.length > 0 && "source-ref".equals(args[0]);
        try {
            Class.forName("com.nice.mm.core.feature.FeatureDefinitions", true,
                    FeatureBindingChecks.class.getClassLoader());
        } catch (ExceptionInInitializerError failure) {
            Throwable cause = failure.getCause();
            if (sourceSnapshot && cause instanceof IllegalArgumentException
                    && String.valueOf(cause.getMessage()).contains("Declared runtime envelope exceeded")) {
                System.out.println("EXPECTED source-ref resource envelope rejection before binding validation: "
                        + cause.getMessage());
                return;
            }
            throw failure;
        }
        if (args.length > 0 && "negative".equals(args[0])) expectBindingRejection();
        else positive();
    }
}
'''

STUB_CALLS = r'''package com.nice.mm.runtime;
public final class StubCalls {
    private static int count, mentionCalls;
    private static Object mentionRouting;
    private StubCalls() { }
    public static synchronized void hit(String ignored) { count++; }
    public static synchronized int count() { return count; }
    public static synchronized void mention(Object routing) {
        if (routing == null || (mentionRouting != null && mentionRouting != routing))
            throw new AssertionError("Distinct routers for mention owners");
        mentionRouting = routing;
        mentionCalls++;
        count++;
    }
    public static synchronized int mentionCalls() { return mentionCalls; }
}
'''

APPLICATION = r'''package android.app;
public class Application {
    public ClassLoader getClassLoader() { return ClassLoader.getSystemClassLoader(); }
}
'''


def git_bytes(root: Path, revision: str, path: str) -> bytes:
    return subprocess.check_output(["git", "show", f"{revision}:{path}"], cwd=root)


def production_sources(root: Path, revision: str | None) -> dict[str, bytes]:
    if revision is None:
        return {
            str(path.relative_to(root)): path.read_bytes()
            for path in sorted(CORE.rglob("*.java"))
        }
    names = subprocess.check_output(
        ["git", "ls-tree", "-r", "--name-only", revision, "core/src/main/java"],
        cwd=root, text=True).splitlines()
    return {name: git_bytes(root, revision, name) for name in names if name.endswith(".java")}


def runtime_source(root: Path, revision: str | None) -> bytes:
    return (git_bytes(root, revision, RUNTIME_FEATURES)
            if revision is not None else (root / RUNTIME_FEATURES).read_bytes())


def entry_spans(source: str) -> list[tuple[int, int]]:
    """Return complete Map.entry(...) blocks in the RuntimeFeatures map."""
    marker = source.index("Map.ofEntries(")
    spans = []
    cursor = marker
    while True:
        start = source.find("Map.entry(", cursor)
        if start < 0:
            break
        depth = 0
        quote = None
        escaped = False
        end = None
        for index in range(start, len(source)):
            char = source[index]
            if quote is not None:
                if escaped:
                    escaped = False
                elif char == "\\":
                    escaped = True
                elif char == quote:
                    quote = None
                continue
            if char in "\"'":
                quote = char
            elif char == "(":
                depth += 1
            elif char == ")":
                depth -= 1
                if depth == 0:
                    end = index + 1
                    break
        if end is None:
            raise RuntimeError("unterminated RuntimeFeatures Map.entry")
        line_start = source.rfind("\n", 0, start) + 1
        line_end = source.find("\n", end)
        if line_end < 0:
            line_end = len(source)
        else:
            line_end += 1
        spans.append((line_start, line_end))
        cursor = end
    if not spans:
        raise RuntimeError("RuntimeFeatures has no Map.entry binding")
    return spans


def remove_one_binding(source: str) -> str:
    start, end = entry_spans(source)[0]
    return source[:start] + source[end:]


def add_one_binding(source: str) -> str:
    marker = source.index("Map.ofEntries(") + len("Map.ofEntries(")
    return source[:marker] + '\n                Map.entry("extra_binding", context -> { }),\n' + source[marker:]


def runtime_bindings(source: str) -> list[tuple[str, str]]:
    return re.findall(
        r"(?<!new )(?<![A-Za-z0-9_.])(com\.nice\.mm\.runtime\.features\.[A-Za-z0-9_.]+)\.([A-Za-z0-9_]+)\s*\(",
        source,
    )


def write_stubs(work: Path, source: str) -> list[Path]:
    paths: list[Path] = []

    def write(relative: str, text: str) -> None:
        path = work / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        paths.append(path)

    write("android/app/Application.java", APPLICATION)
    write("com/nice/mm/runtime/StubCalls.java", STUB_CALLS)
    mention_package = "com.nice.mm.runtime.features.mention"
    mention_owner = mention_package + ".TextMentionRouting"
    uses_mention_routing = f"new {mention_owner}(" in source
    if uses_mention_routing:
        write(mention_owner.replace('.', '/') + '.java',
              f'package {mention_package}; public final class TextMentionRouting {{ }}')
    grouped: dict[str, set[str]] = {}
    for fqcn, method in runtime_bindings(source):
        grouped.setdefault(fqcn, set()).add(method)
    for fqcn, methods in sorted(grouped.items()):
        package, _, simple = fqcn.rpartition(".")
        overloads = []
        for method in sorted(methods):
            overloads.append(f'''    public static void {method}(FeatureContext context) {{
        StubCalls.hit("{fqcn}.{method}");
    }}
    public static void {method}(FeatureContext context, Application application) {{
        StubCalls.hit("{fqcn}.{method}");
    }}
    public static void {method}(FeatureContext context, ClassLoader loader) {{
        StubCalls.hit("{fqcn}.{method}");
    }}''')
            if uses_mention_routing and package == mention_package and simple in ('MentionExtensionFeature', 'TextMentionFeature'):
                overloads.append(f'''    public static void {method}(FeatureContext context, Application application, TextMentionRouting routing) {{
        StubCalls.mention(routing);
    }}''')
        body = f'''package {package};
import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.StubCalls;
public final class {simple} {{
    private {simple}() {{ }}
{chr(10).join(overloads)}
}}
'''
        write(str(Path(*package.split(".")) / (simple + ".java")), body)
    return paths


def source_fingerprint(core: dict[str, bytes], runtime: bytes) -> str:
    entries = dict(core)
    entries[RUNTIME_FEATURES] = runtime
    digest = hashlib.sha256()
    for name, data in sorted(entries.items()):
        digest.update(name.encode())
        digest.update(b"\0")
        digest.update(data)
        digest.update(b"\0")
    return digest.hexdigest()


def working_fingerprint(root: Path) -> str:
    entries = {
        str(path.relative_to(root)): path.read_bytes()
        for path in sorted(CORE.rglob("*.java"))
    }
    entries[RUNTIME_FEATURES] = (root / RUNTIME_FEATURES).read_bytes()
    return source_fingerprint(entries, entries.pop(RUNTIME_FEATURES))


def compile_and_run(core: dict[str, bytes], runtime: bytes, mode: str,
                    source_ref: bool = False) -> None:
    with tempfile.TemporaryDirectory(prefix="nice-feature-bindings-") as temporary:
        work = Path(temporary)
        source_root = work / "sources"
        classes = work / "classes"
        classes.mkdir()
        paths: list[Path] = []
        for name, data in core.items():
            path = source_root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            paths.append(path)
        runtime_path = source_root / RUNTIME_FEATURES
        runtime_path.parent.mkdir(parents=True, exist_ok=True)
        runtime_path.write_bytes(runtime)
        paths.append(runtime_path)
        stubs = write_stubs(source_root, runtime.decode("utf-8"))
        driver_path = source_root / "com/nice/mm/runtime/FeatureBindingChecks.java"
        driver_path.parent.mkdir(parents=True, exist_ok=True)
        driver_path.write_text(DRIVER, encoding="utf-8")
        paths.extend(stubs)
        paths.append(driver_path)
        subprocess.run([
            "javac", "--release", "17", "-encoding", "UTF-8", "-Xlint:all", "-Werror",
            "-d", str(classes), *map(str, sorted(paths))
        ], check=True, timeout=120)
        command = ["java", "-ea", "-cp", str(classes), "com.nice.mm.runtime.FeatureBindingChecks"]
        if source_ref:
            command.append("source-ref")
        elif mode == "negative":
            command.append("negative")
        subprocess.run(command, check=True, timeout=30)


def run() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-ref", help="compile a Git snapshot without checking it out")
    args = parser.parse_args()
    revision = args.source_ref
    core = production_sources(ROOT, revision)
    runtime = runtime_source(ROOT, revision)
    if revision is not None:
        compile_and_run(core, runtime, "positive", source_ref=True)
        return

    before = source_fingerprint(core, runtime)
    compile_and_run(core, runtime, "positive")
    current_text = runtime.decode("utf-8")
    compile_and_run(core, remove_one_binding(current_text).encode("utf-8"), "negative")
    compile_and_run(core, add_one_binding(current_text).encode("utf-8"), "negative")

    # The production inputs are never written by this check; compare the original
    # snapshot with a fresh working-tree read after all isolated compilations.
    after = working_fingerprint(ROOT)
    if before != after:
        raise RuntimeError("production inputs changed during binding regression")
    print("PASS feature binding regression: positive/default-off plus missing and extra binding rejection")


if __name__ == "__main__":
    run()
