"""Run real group-tail rows/spans and shared title/name production code on the JVM.

No Gradle, APK, device, copied production helpers, or production replacements.
Only Android graphics/text boundaries use observable doubles. The HostDirectory
record is compiled from its complete real source against the Android SDK.
Default: group-tail rows/spans, shared surface, unchanged title-row regression.
"""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[1]
LIBS = Path(os.environ.get("NICE_KOTLIN_LIBS", "/tmp/pl-kotlin-libs"))
COMPILER_JARS = (
    "kotlin-stdlib-2.4.0.jar",
    "kotlin-compiler-embeddable-2.4.0.jar",
    "kotlin-build-tools-api-2.4.0.jar",
    "kotlin-script-runtime-2.4.0.jar",
    "kotlin-daemon-embeddable-2.4.0.jar",
    "kotlin-reflect-1.6.10.jar",
    "kotlinx-coroutines-core-jvm-1.8.0.jar",
    "annotations-23.0.0.jar",
)


def service_sdk():
    """Compile the actual group service dependency slice against Android SDK/API102."""
    host = ROOT / "runtime/src/main/java/com/nice/mm/runtime/host"
    java = sorted((ROOT / "core/src/main/java").rglob("*.java")) + [
        host / "HostDirectory.java", host / "HostEnvironment.java", host / "RoomMemberNames.java",
        host / "HostDomains.java", host / "homebar/HomeBarRenderResources.java",
        host / "payment/PaymentMessagePayload.java", host.parent / "config/ContactDirectoryProtocol.java",
        host.parent / "config/EmojiChoiceProtocol.java", host / "versions/HostBuildProfiles.java",
        *sorted((host / "versions").glob("v*/HostBuildEvidence.java")),
    ]
    kotlin = sorted((host / "realtail").glob("*.kt")) + [
        host / "chatname/ChatNameSurface.kt", host / "membertitle/MemberTitleContract.kt",
        host / "membertitle/MemberTitleRows.kt", host / "membertitle/MemberTitleBadgeSpan.kt",
        host.parent / "features/realtail/GroupRealNameTailFeature.kt",
    ]
    sdk = Path(os.environ.get("ANDROID_JAR", "/usr/lib/android-sdk/platforms/android-36/android.jar"))
    api = Path(os.environ.get("NICE_API102_JAR", "/tmp/nice-stage2/api102.jar"))
    deps = [sdk, api, LIBS / COMPILER_JARS[0]]
    required = [*java, *kotlin, *deps, *(LIBS / name for name in COMPILER_JARS)]
    missing = [str(path) for path in required if not path.is_file()]
    if missing:
        raise FileNotFoundError("Required service inputs missing:\n" + "\n".join(missing))
    compiler = os.pathsep.join(str(LIBS / name) for name in COMPILER_JARS)
    with tempfile.TemporaryDirectory(prefix="nice-real-name-tail-sdk-") as output:
        classpath = os.pathsep.join(map(str, [output, *deps]))
        subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-classpath", classpath,
                        "-d", output, *map(str, java)], check=True, timeout=120)
        subprocess.run(["java", "-Xmx384m", "-cp", compiler,
                        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-nowarn", "-no-stdlib", "-no-reflect",
                        "-jvm-target", "17", "-classpath", classpath, "-d", output,
                        *map(str, kotlin)], check=True, timeout=120)
    print(f"PASS actual group-tail service dependency slice SDK/API102 compile: {len(java)} Java + {len(kotlin)} Kotlin; no substitutes or behavior acceptance")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--surface", action="store_true", help="Run the real shared title/tail surface checks only")
    modes.add_argument("--tail-rows", action="store_true", help="Run real group-tail rows and span checks only")
    modes.add_argument("--title-regression", action="store_true", help="Run the existing unchanged member-title row checks only")
    modes.add_argument("--service-sdk", action="store_true", help="Compile the actual service dependency slice with Android SDK/API102, without fixture substitutes")
    modes.add_argument("--installation", action="store_true", help="Run actual RuntimeFeatures/RuntimeServices installers with native/platform boundaries")
    parser.add_argument("--modern", action="store_true", help="Use only the 3220 native installation fixture")
    parser.add_argument("--candidate", action="store_true", help="Preflight only the unpublished 3220 tail capability")
    parser.add_argument("--compile-only", action="store_true", help="Compile the selected production/check sources without running them")
    args = parser.parse_args()
    if (args.modern and not args.installation) or (args.candidate and not args.modern):
        parser.error("--candidate requires --modern, and --modern requires --installation")
    if args.service_sdk:
        service_sdk()
        return
    if args.installation:
        import importlib.util
        path = ROOT / "scripts/fixtures/real_name_tail/installation/run_installation.py"
        spec = importlib.util.spec_from_file_location("real_tail_installation", path)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        module.run(ROOT, LIBS, COMPILER_JARS, args.compile_only, args.modern, args.candidate)
        return
    surface = not (args.title_regression or args.tail_rows)
    title = not (args.surface or args.tail_rows)
    tail_rows = not (args.surface or args.title_regression)
    host = ROOT / "runtime/src/main/java/com/nice/mm/runtime/host"
    production = [
        host / "chatname/ChatNameSurface.kt",
        host / "membertitle/MemberTitleRows.kt",
        host / "membertitle/MemberTitleBadgeSpan.kt",
    ]
    row_fixtures = ROOT / "scripts/fixtures/membertitle/rows"
    tail_fixtures = ROOT / "scripts/fixtures/real_name_tail"
    fixtures = sorted(path for path in row_fixtures.glob("*.kt")
                      if path.name not in ("MemberTitleRowsChecks.kt", "Graphics.kt"))
    fixtures.append(tail_fixtures / "Graphics.kt")
    host_java = []
    sdk = Path(os.environ.get("ANDROID_JAR", "/usr/lib/android-sdk/platforms/android-36/android.jar"))
    if tail_rows:
        production.extend([host / "realtail/RealNameTailRows.kt", host / "realtail/RealNameTailSpan.kt"])
        fixtures.extend([tail_fixtures / "RealNameTailRowsChecks.kt", tail_fixtures / "RealNameTailSpanChecks.kt"])
        host_java.extend([host / "HostDirectory.java", host / "HostEnvironment.java", host / "RoomMemberNames.java",
                          host.parent / "config/ContactDirectoryProtocol.java", host.parent / "config/EmojiChoiceProtocol.java",
                          host / "versions/HostBuildProfiles.java", *sorted((host / "versions").glob("v*/HostBuildEvidence.java"))])
    if surface:
        fixtures.append(tail_fixtures / "ChatNameSurfaceChecks.kt")
    if title:
        fixtures.append(row_fixtures / "MemberTitleRowsChecks.kt")
    required = [*(LIBS / name for name in COMPILER_JARS), *production, *fixtures, *host_java]
    if tail_rows:
        required.append(sdk)
    missing = [str(path) for path in required if not path.is_file()]
    if missing:
        raise FileNotFoundError("Required inputs missing:\n" + "\n".join(missing))
    compiler = os.pathsep.join(str(LIBS / name) for name in COMPILER_JARS)
    core = sorted((ROOT / "core/src/main/java").rglob("*.java"))
    with tempfile.TemporaryDirectory(prefix="nice-real-name-tail-") as directory:
        classpath = os.pathsep.join((directory, str(LIBS / COMPILER_JARS[0])))
        compile_classpath = os.pathsep.join((classpath, str(sdk))) if tail_rows else classpath
        javac = ["javac", "--release", "17", "-encoding", "UTF-8", "-d", directory]
        if tail_rows:
            javac.extend(["-classpath", str(sdk)])
        subprocess.run([*javac, *map(str, core + host_java)], check=True, timeout=120)
        subprocess.run([
            "java", "-Xmx384m", "-cp", compiler,
            "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-nowarn", "-no-stdlib", "-no-reflect",
            "-jvm-target", "17", "-classpath", compile_classpath, "-d", directory,
            *map(str, production + fixtures),
        ], check=True, timeout=120)
        if args.compile_only:
            print("PASS selected real chat-name production and checks compiled with Android JVM doubles; behavior not run")
            return
        if tail_rows:
            subprocess.run(["java", "-cp", classpath, "com.nice.mm.runtime.host.realtail.RealNameTailRowsChecksKt"], check=True, timeout=45)
        if surface:
            subprocess.run(["java", "-cp", classpath, "com.nice.mm.runtime.host.chatname.ChatNameSurfaceChecksKt"], check=True, timeout=45)
        if title:
            subprocess.run(["java", "-cp", classpath, "com.nice.mm.runtime.host.membertitle.MemberTitleRowsChecksKt"], check=True, timeout=45)
    print("PASS selected real group-tail/shared-name JVM checks; SDK used for compile-time host record only, no ART/pixel or device acceptance")


if __name__ == "__main__":
    main()
