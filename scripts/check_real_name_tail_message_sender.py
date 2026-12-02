"""Run only the production group AddMsg sender resolver's standalone JVM checks.

No scheduler suite, Android/device operations, Gradle, APK build, or network access.
"""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
production = root / "core/src/main/java/com/nice/mm/core/realtail/GroupRealNameTailMessageSender.java"
checks = root / "core/src/test/java/com/nice/mm/core/GroupRealNameTailMessageSenderChecks.java"
if not production.is_file() or not checks.is_file():
    raise SystemExit("Missing realtail message sender production/check sources")

with tempfile.TemporaryDirectory(prefix="nice-realtail-message-sender-") as temporary:
    subprocess.run(
        ["javac", "--release", "17", "-encoding", "UTF-8", "-d", temporary,
         str(production), str(checks)],
        check=True, timeout=30,
    )
    subprocess.run(
        ["java", "-Xmx64m", "-cp", temporary,
         "com.nice.mm.core.GroupRealNameTailMessageSenderChecks"],
        check=True, timeout=30,
    )
print("PASS realtail message sender standalone JDK17 compilation and targeted checks", flush=True)
