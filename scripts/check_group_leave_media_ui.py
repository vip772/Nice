"""Compile the actual favorite-media UI against SDK 37/Compose, then exercise its loader.

The JVM run replaces only platform/transport boundaries. It does not render Compose,
run Binder, allocate native bitmaps, or claim measurements of Android codec memory.
No Gradle, APK, device operation, sleep, or polling is used.
"""
from pathlib import Path
import hashlib
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / "scripts/fixtures/group_leave_media_ui"
LIBS = Path(os.environ.get("NICE_KOTLIN_LIBS", "/tmp/pl-kotlin-libs"))
ANDROID = Path(os.environ.get("NICE_ANDROID_JAR", "/tmp/nice-android37-sdk/android.jar"))
SOURCE = ROOT / "app/src/main/java/com/nice/mm/ui/GroupLeaveFavoriteMedia.kt"
JAVA = [ROOT / "core/src/main/java/com/nice/mm/core/lifecycle" / (name + ".java")
        for name in ("SharedTasks", "TaskOwner", "ResourceBudget")]
JAVA.append(ROOT / "runtime/src/main/java/com/nice/mm/runtime/config/GroupLeaveFavoritesProtocol.java")
INPUTS = [SOURCE, *JAVA, *sorted(FIXTURES.rglob("*.kt"))]
BEFORE = {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in INPUTS}


def run(command, **kwargs):
    try:
        subprocess.run(list(map(str, command)), check=True, **kwargs)
    except subprocess.CalledProcessError as failure:
        raise SystemExit(failure.returncode) from None


assert ANDROID.is_file(), f"Missing SDK 37 android.jar: {ANDROID}"
compiler_jars = [LIBS / name for name in (
    "kotlin-compiler-embeddable-2.4.0.jar", "kotlin-stdlib-2.4.0.jar",
    "kotlin-script-runtime-2.4.0.jar", "kotlin-daemon-embeddable-2.4.0.jar",
    "annotations-13.0.jar", "kotlin-reflect-1.6.10.jar", "kotlinx-coroutines-core-jvm-1.8.0.jar")]
assert all(path.is_file() for path in compiler_jars), "Missing explicit Kotlin compiler dependencies"
plugin = LIBS / "kotlin-compose-compiler-plugin-embeddable-2.4.0.jar"
assert plugin.is_file(), "Missing Compose compiler plugin"
deps = sorted(Path("/root/.gradle/caches/9.7.0/transforms").glob("*/transformed/*/jars/classes.jar"))
assert any("nice-material3-android-" in str(path) for path in deps), "Missing cached Compose artifacts"
deps.extend([ANDROID, LIBS / "kotlin-stdlib-2.4.0.jar"])
compiler = ["java", "-Xmx512m", "-cp", ":".join(map(str, compiler_jars)),
            "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17"]

with tempfile.TemporaryDirectory(prefix="nice-group-leave-media-ui-") as temporary:
    work = Path(temporary)
    sdk = work / "sdk"
    runtime = work / "runtime"
    sdk.mkdir()
    runtime.mkdir()
    run(["javac", "--release", "17", "-d", sdk, *JAVA], timeout=60)
    sdk_cp = ":".join(map(str, [sdk, *deps]))
    run([*compiler, "-Xplugin=" + str(plugin), "-classpath", sdk_cp, "-d", sdk,
         SOURCE, *sorted((FIXTURES / "sdk").glob("*.kt"))], timeout=90)
    print("PASS actual GroupLeaveFavoriteMedia.kt SDK37/Compose compilation; actual SharedTasks, TaskOwner, ResourceBudget and favorites protocol", flush=True)
    runtime_cp = ":".join(map(str, [runtime, sdk, *deps]))
    run([*compiler, "-Xfriend-paths=" + str(sdk), "-classpath", runtime_cp, "-d", runtime,
         *sorted((FIXTURES / "runtime").rglob("*.kt"))], timeout=90)
    run(["java", "-ea", "-Xmx256m", "-cp", runtime_cp,
         "com.nice.mm.ui.GroupLeaveMediaUiChecksKt"], timeout=60)

AFTER = {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in INPUTS}
assert BEFORE == AFTER, "Production/test inputs changed during the suite; results cannot certify the new inputs"
print("PASS frozen media UI inputs unchanged; SHA256 " + BEFORE[str(SOURCE.relative_to(ROOT))], flush=True)
print("BOUNDARY explicit JVM platform/transport doubles; no Android rendering, native decode/player, Binder, ART/R8 or measured RAM evidence", flush=True)
