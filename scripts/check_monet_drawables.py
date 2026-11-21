"""Run the production Drawable adapter with explicit JVM doubles and check SDK signatures."""
import argparse
import os
from pathlib import Path
import runpy
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "scripts/fixtures/monet_drawables"
ADAPTER = ROOT / "runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetDrawableTheme.java"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or "/usr/lib/android-sdk")
    parser.add_argument("--android-jar", type=Path,
                        default=sdk / "platforms/android-36/android.jar")
    args = parser.parse_args()
    if not args.android_jar.is_file():
        parser.error("real Android SDK android.jar is required (pass --android-jar)")
    with tempfile.TemporaryDirectory(prefix="nice-monet-drawables-") as temporary:
        root = Path(temporary)
        sdk_output = root / "sdk"
        jvm_output = root / "jvm"
        sdk_output.mkdir()
        jvm_output.mkdir()
        javac = ["javac", "--release", "17", "-encoding", "UTF-8"]
        subprocess.run([*javac, "-cp", str(args.android_jar), "-d", str(sdk_output), str(ADAPTER)], check=True)
        print("PASS production Drawable adapter compiles against Android SDK", flush=True)
        fixtures = runpy.run_path(str(FIXTURE / "platform.py"))
        run_jvm(root, jvm_output, javac, fixtures["SOURCES"], "MonetDrawableChecks")
        legacy_output = root / "legacy"
        legacy_output.mkdir()
        run_jvm(root, legacy_output, javac, fixtures["LEGACY_SOURCES"], "MonetLegacyGradientChecks")
    print("SDK signatures and JVM Drawable properties passed. Android ART and rendering remain unverified.")


def run_jvm(root, output, javac, platform, test):
    sources = []
    for name, text in platform.items():
        path = root / output.name / "src" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        sources.append(str(path))
    subprocess.run([*javac, "-d", str(output), str(ADAPTER), *sources, str(FIXTURE / f"{test}.java")], check=True)
    subprocess.run(["java", "-ea", "-cp", str(output), f"com.nice.mm.runtime.host.monet.{test}"], check=True)


if __name__ == "__main__":
    main()
