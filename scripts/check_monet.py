"""Run real Monet/core lifecycle code against explicit JVM Android/host doubles; no Gradle/APK."""
from pathlib import Path
import argparse
import importlib.util
import io
import subprocess
import sys
import tempfile
import zipfile

sys.dont_write_bytecode = True

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "scripts/fixtures/monet"
CORE = Path("core/src/main/java")
RUNTIME = Path("runtime/src/main/java/com/nice/mm/runtime")
PRODUCTION = (CORE, RUNTIME / "host/monet", RUNTIME / "features/monet/MonetFeature.java")
spec = importlib.util.spec_from_file_location("nice_monet_platform", FIXTURE / "platform.py")
platform = importlib.util.module_from_spec(spec)
spec.loader.exec_module(platform)


def production_root(output, revision):
    if revision is None:
        print("Production sources: working tree", flush=True)
        return ROOT
    commit = subprocess.check_output(
        ["git", "rev-parse", "--verify", "--end-of-options", revision + "^{commit}"],
        cwd=ROOT, text=True,
    ).strip()
    archive = subprocess.check_output(
        ["git", "archive", "--format=zip", commit, "--", *map(str, PRODUCTION)], cwd=ROOT,
    )
    snapshot = output / "production"
    with zipfile.ZipFile(io.BytesIO(archive)) as source:
        for member in source.infolist():
            path = Path(member.filename)
            if path.suffix != ".java" or member.is_dir():
                continue
            if path.is_absolute() or ".." in path.parts:
                raise ValueError(f"Invalid production archive entry: {path}")
            target = snapshot / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(source.read(member))
    print(f"Production sources: Git {commit} (archived core/runtime; current JVM fixtures)", flush=True)
    return snapshot


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--production-revision", help="compile actual production code from this Git commit")
    suites = parser.add_mutually_exclusive_group()
    suites.add_argument("--window-only", action="store_true", help="run only the window ownership regressions")
    suites.add_argument("--coverage-only", action="store_true", help="run only the native coverage and resource regressions")
    suites.add_argument("--stability", choices=("all", "first-draw", "rebind", "retire", "clipped"), help="run timing and recycling regressions independently")
    suites.add_argument("--missed-surface", choices=("me", "chat"), help="run a single verified host surface regression")
    suites.add_argument("--chat-presentation", choices=("me", "layout", "cards", "layout-batch", "layout-offscreen", "layout-quota"), help="run a single chat presentation regression")
    suites.add_argument("--performance", choices=("all", "cold-window", "neutral", "retire", "queue", "clips", "image", "setter", "attach", "bars", "partial", "hidden-scroll"), help="run bounded-work and cold-window regressions; not device frame measurements")
    suites.add_argument("--first-visible", choices=("all", "late", "hidden", "quota", "boundaries"), help="sample draw colors after the entire native pre-draw dispatch")
    options = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="nice-monet-jvm-") as temporary:
        output = Path(temporary)
        generated = output / "stubs"
        for name, source in platform.SOURCES.items():
            path = generated / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding="utf-8")
        production = production_root(output, options.production_revision)
        sources = sorted((production / CORE).rglob("*.java"))
        sources += sorted((production / PRODUCTION[1]).glob("*.java"))
        sources += [production / PRODUCTION[2]]
        sources += sorted(generated.rglob("*.java"))
        sources += sorted(FIXTURE.glob("*.java"))
        sources += [ROOT / "core/src/test/java/com/nice/mm/core/MonetSettingChecks.java"]
        arguments = output / "javac.args"
        arguments.write_text("\n".join('"' + str(path) + '"' for path in sources), encoding="utf-8")
        subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(output),
                        "@" + str(arguments)], check=True)
        java = ["java", "-ea", "-cp", str(output)]
        if not options.window_only:
            subprocess.run(java + ["com.nice.mm.core.MonetSettingChecks", "--registered"], check=True)
        if options.chat_presentation:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetChatPresentationChecks", options.chat_presentation]).returncode
        if options.performance:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetPerformanceChecks", options.performance]).returncode
        if options.first_visible:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetFirstVisibleChecks", options.first_visible]).returncode
        if options.missed_surface:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetMissedSurfaceChecks", options.missed_surface]).returncode
        if options.coverage_only:
            result = subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetCoverageChecks"])
            if result.returncode:
                return result.returncode
            print("PASS Monet coverage/resource checks against production code; Android/ART/rendering/performance remain unverified")
            return 0
        if options.stability:
            arguments = [] if options.stability == "all" else [options.stability]
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetStabilityChecks", *arguments]).returncode
        window_args = ["--window-only"] if options.window_only else []
        result = subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetRuntimeChecks", *window_args])
        if result.returncode:
            return result.returncode
        if not options.window_only:
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetPerformanceChecks", "all"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetFirstVisibleChecks", "all"], check=True)
    print("PASS Monet JVM checks against production code; Android/ART/rendering/performance remain unverified")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
