"""Current home-bar owners and central graphics budgets against explicit JVM platform bodies.

The resources suite is JDK-only. The owner/central suites require a completed production
SDK for unchanged dependencies and recompile all current affected production classes.
No Gradle, APK, ART, native pixels or long-term performance result is implied.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import importlib.util
import json
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / "runtime/src/main/java/com/nice/mm/runtime"
FIXTURES = ROOT / "scripts/fixtures/home_bar"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--sdk", type=Path, help="Completed production SDK for unchanged dependencies")
parser.add_argument("--work", type=Path, help="Fresh retained work directory for logs and source hashes")
parser.add_argument("--suite", choices=("resources", "central", "owner", "all"), default="all")
args = parser.parse_args()
if args.suite != "resources":
    parser.error("--sdk is required outside --suite resources") if args.sdk is None else None
    if not (args.sdk / "com/nice/mm/runtime/RuntimeServices.class").is_file():
        parser.error("--sdk must contain a completed production RuntimeServices.class")


def run_command(command, log):
    result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    log.write("COMMAND: " + " ".join(map(str, command)) + "\n" + result.stdout
              + "\nexit: " + str(result.returncode) + "\n")
    log.flush()
    print(result.stdout, end="", flush=True)
    if result.returncode:
        raise subprocess.CalledProcessError(result.returncode, command)


def fixture_inputs():
    # Reuse fixture construction only; never execute its SDK compiler or original drivers.
    source = ROOT / "scripts/check_immersive_first_chat.py"
    nodes = []
    for node in ast.parse(source.read_text()).body:
        if isinstance(node, ast.FunctionDef) and node.name == "sdk_inputs":
            break
        nodes.append(node)
    namespace = {"__file__": str(source)}
    exec(compile(ast.Module(nodes, type_ignores=[]), str(source), "exec"), namespace)
    from floating_install_fixtures import extend
    spec = importlib.util.spec_from_file_location("home_bar_platform", FIXTURES / "platform.py")
    platform = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(platform)
    # Full immersive installation also resolves host declarations omitted by the narrow
    # home-bar fixture. Keep those bodies, but let the home-bar pager/platform win.
    # Never substitute HostDirectory (or any other production class) in this suite.
    fixtures = {name: text for name, text in namespace["fixtures"].items()
                if not name.startswith("com/nice/")}
    fixtures.update(platform.extend(extend(namespace["fixtures"])))
    return fixtures, namespace["libs"], namespace["deps"]


def fingerprints(paths):
    return {str(path.relative_to(ROOT)) if path.is_relative_to(ROOT) else str(path):
            hashlib.sha256(path.read_bytes()).hexdigest() for path in sorted(set(paths))}


def run(work):
    work.mkdir(parents=True, exist_ok=True)
    current = work / "current"
    platform = work / "platform"
    tests = work / "tests"
    native = work / "native"
    for directory in (current, platform, tests, native):
        if directory.exists() and any(directory.iterdir()):
            raise ValueError("Use a fresh --work; this suite never reuses affected production or fixture classes")
        directory.mkdir(parents=True, exist_ok=True)
    core = sorted((ROOT / "core/src/main/java").rglob("*.java"))
    resource_java = [RUNTIME / "host/homebar/HomeBarRenderResources.java",
                     FIXTURES / "HomeBarRenderResourceChecks.java"]
    inputs = [Path(__file__), *core, *resource_java]
    if args.suite == "resources":
        before = fingerprints(inputs)
        with (work / "verification.log").open("w") as log:
            run_command(["javac", "--release", "17", "-Xlint:all,-try", "-Werror", "-d", str(current),
                         *map(str, core + resource_java)], log)
            run_command(["java", "-ea", "-cp", str(current), "com.nice.mm.runtime.HomeBarRenderResourceChecks"], log)
    else:
        fixtures, libs, deps = fixture_inputs()
        java = core + [RUNTIME / name for name in (
            "RuntimeServices.java", "RuntimeFeatures.java", "SharedChatBindings.java", "SharedHomeBarTargets.java",
            "SharedHomeSurfaceTargets.java", "SharedFloatingTargets.java", "SharedEntryLifecycleTargets.java", "config/PaymentMediaStore.java",
            "features/floating/FloatingHomeBarFeature.java",
            "host/HostDomains.java", "host/homebar/HomeBarUi.java", "host/homebar/HomeBarIconLoader.java",
            "host/homebar/HomeBarRenderResources.java",
            "platform/HostRecoverySignals.java")]
        kotlin = sorted((RUNTIME / "host/homebar").glob("*.kt"))
        kotlin += [RUNTIME / "host/floating/FloatingMutationLedger.kt", RUNTIME / "host/NativeFrostHandoff.kt",
                   RUNTIME / "host/immersive/BackgroundBeautyRuntime.kt",
                   ROOT / "app/src/main/java/com/nice/mm/host/homebar/RenderResources.kt",
                   ROOT / "app/src/main/java/com/nice/mm/host/homebar/NativeIconBitmaps.kt"]
        driver_names = ["HomeBarCentralBudgetChecks", "HomeBarAppResourceChecks"]
        if args.suite in ("all", "central"):
            driver_names += ["HomeBarSharedTargetChecks", "HomeSurfaceCoexistenceChecks"]
        if args.suite in ("all", "owner"):
            driver_names.append("HomeBarRuntimeChecks")
        drivers = [FIXTURES / (name + ".java") for name in driver_names]
        fixture_drivers = [ROOT / "runtime/src/test/java/com/nice/mm/runtime" / name for name in
                           ("PaymentInstallationBudgetChecks.java", "TransferInstallationBudgetChecks.java")]
        fixture_drivers.append(ROOT / "scripts/fixtures/balance/CustomBalanceRuntimeChecks.java")
        native_generator = ROOT / "scripts/fixtures/immersive/ImmersiveNativeFixtures.java"
        inventory = ROOT / "docs/evidence/home-side/immersive-install/host-3180-declarations.json"
        inputs += [*java, *kotlin, *drivers, *fixture_drivers, native_generator, inventory,
                   FIXTURES / "platform.py", ROOT / "scripts/floating_install_fixtures.py",
                   ROOT / "scripts/first_chat_fixtures.py"]
        before = fingerprints(inputs)
        sdk_cp = ":".join(map(str, [current, args.sdk, *deps]))
        runtime_cp = ":".join(map(str, [platform, tests, native, current, args.sdk,
                Path(os.environ.get("NICE_TEST_JSON_JAR", "/tmp/join-json-20240303.jar")), *deps]))
        with (work / "verification.log").open("w") as log:
            run_command(["java", "-Xmx512m", "-cp", ":".join(map(str, libs.glob("*.jar"))),
                         "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
                         "-jvm-target", "17", "-Xfriend-paths=" + str(args.sdk),
                         "-classpath", sdk_cp, "-d", str(current),
                         *map(str, kotlin + java)], log)
            run_command(["javac", "--release", "17", "-cp", sdk_cp, "-d", str(current), *map(str, java)], log)
            fixture_paths = []
            for name, text in fixtures.items():
                path = platform / "sources" / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(text)
                fixture_paths.append(path)
            run_command(["javac", "--release", "17", "-cp", runtime_cp, "-d", str(platform),
                         *map(str, [*fixture_paths, *fixture_drivers])], log)
            alias = platform / "com/tencent/mm/ui/chatting/viewitems/ix.class"
            alias.with_name("if.class").write_bytes(alias.read_bytes().replace(b"viewitems/ix", b"viewitems/if"))
            exports = "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED"
            run_command(["javac", "--add-exports", exports, "-cp", runtime_cp, "-d", str(tests),
                         str(native_generator)], log)
            run_command(["java", "--add-exports", exports, "-cp", runtime_cp, "ImmersiveNativeFixtures",
                         str(inventory), str(native)], log)
            run_command(["javac", "--release", "17", "-cp", runtime_cp, "-d", str(tests),
                         *map(str, [*drivers, *resource_java[1:]])], log)
            suites = ["HomeBarRenderResourceChecks", *driver_names]
            for name in suites:
                run_command(["java", "-ea", "-Dnice.install.source=" + str(ROOT / "scripts/check_custom_balance.py"),
                             "-Dnice.install.files=" + str(work / "files"), "-cp", runtime_cp,
                             "com.nice.mm.runtime." + name], log)
    if before != fingerprints(inputs):
        raise ValueError("Affected production/fixture inputs changed during regression; rerun against final source")
    (work / "input-sha256.json").write_text(json.dumps(before, indent=2) + "\n")
    print("PASS home-bar production budget/owner regressions; source hashes retained; explicit JVM host/platform boundaries", flush=True)


if args.work:
    run(args.work)
else:
    with tempfile.TemporaryDirectory(prefix="nice-home-bar-runtime-") as temporary:
        run(Path(temporary))
