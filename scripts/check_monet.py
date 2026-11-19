"""Run real Monet/core lifecycle code against explicit JVM Android/host doubles; no Gradle/APK."""
from pathlib import Path
import importlib.util
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "scripts/fixtures/monet"
spec = importlib.util.spec_from_file_location("nice_monet_platform", FIXTURE / "platform.py")
platform = importlib.util.module_from_spec(spec)
spec.loader.exec_module(platform)

with tempfile.TemporaryDirectory(prefix="nice-monet-jvm-") as temporary:
    output = Path(temporary)
    generated = output / "stubs"
    for name, source in platform.SOURCES.items():
        path = generated / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source, encoding="utf-8")
    production = ROOT / "runtime/src/main/java/com/nice/mm/runtime"
    sources = list((ROOT / "core/src/main/java").rglob("*.java"))
    sources += list((production / "host/monet").glob("*.java"))
    sources += [production / "features/monet/MonetFeature.java"]
    sources += list(generated.rglob("*.java"))
    sources += [FIXTURE / "MonetRuntimeChecks.java", ROOT / "core/src/test/java/com/nice/mm/core/MonetSettingChecks.java"]
    arguments = output / "javac.args"
    arguments.write_text("\n".join('"' + str(path) + '"' for path in sources), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(output), "@" + str(arguments)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(output), "com.nice.mm.core.MonetSettingChecks", "--registered"], check=True)
    subprocess.run(["java", "-ea", "-cp", str(output), "com.nice.mm.runtime.host.monet.MonetRuntimeChecks"], check=True)
print("PASS Monet production install/ownership/colour/handoff JVM checks; Android/ART/rendering/performance remain unverified")
