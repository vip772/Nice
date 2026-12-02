"""Compile only the production realtail core and run deterministic JVM behavior checks.

The virtual clock/request adapter covers scheduler and storage rules, not native WeChat,
Android/R8, UI spans, disk ownership, or device performance. No Gradle/APK work occurs.
"""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
production = sorted((root / "core/src/main/java/com/nice/mm/core/realtail").glob("*.java"))
checks = root / "core/src/test/java/com/nice/mm/core/GroupRealNameTailChecks.java"
if not production or not checks.is_file():
    raise SystemExit("Missing realtail production/check sources")

with tempfile.TemporaryDirectory(prefix="nice-realtail-core-") as temporary:
    subprocess.run(
        ["javac", "--release", "17", "-encoding", "UTF-8", "-d", temporary,
         *map(str, production), str(checks)],
        check=True, timeout=60,
    )
    subprocess.run(
        ["java", "-Xmx128m", "-cp", temporary, "com.nice.mm.core.GroupRealNameTailChecks"],
        check=True, timeout=60,
    )
print("PASS realtail production core standalone JDK17 compilation and behavioral checks", flush=True)
