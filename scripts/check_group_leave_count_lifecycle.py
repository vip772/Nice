"""Production invitation-count lifecycle regression using SQLite and Android doubles."""
from pathlib import Path
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "scripts/fixtures/group_leave_count"
ANDROID = Path(os.environ.get("ANDROID_JAR", "/tmp/nice-android37-sdk/android.jar"))
if not ANDROID.exists():
    ANDROID = Path("/usr/lib/android-sdk/platforms/android-36/android.jar")
SDK = Path(os.environ.get("NICE_CLASSES_DIR", "/tmp/nice-friend-direct-native-panels-sdk-final-r3-20261202/sdk"))
API102 = Path(os.environ.get("NICE_API102_JAR", "/tmp/nice-stage2/api102.jar"))
KOTLIN = Path(os.environ.get("NICE_KOTLIN_STDLIB", "/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar"))
DEXMAKER = Path("/tmp/nice-local-checks/com/linkedin/dexmaker/dexmaker/2.28.3/dexmaker-2.28.3.jar")

for dependency in (ANDROID, SDK, API102, KOTLIN, DEXMAKER):
    if not dependency.exists():
        raise SystemExit(f"Missing fixture dependency: {dependency}")

with tempfile.TemporaryDirectory(prefix="nice-group-count-lifecycle-") as temp:
    work = Path(temp)
    core_out = work / "core"
    fixture_out = work / "fixture"
    core_out.mkdir()
    fixture_out.mkdir()
    sdk_jars = [Path("/tmp/join-json-20240303.jar"), *list(SDK.glob("*.jar"))]
    deps = ":".join(map(str, [ANDROID, SDK, API102, KOTLIN, DEXMAKER, *sdk_jars]))
    core_sources = sorted((ROOT / "core/src/main/java").rglob("*.java"))
    subprocess.run(
        ["javac", "--release", "17", "-cp", deps, "-d", str(core_out), *map(str, core_sources)],
        cwd=ROOT, check=True,
    )
    production = [
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/config/ConfigStore.java",
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/config/ConfigProvider.java",
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/config/GroupLeaveInviteCountStore.java",
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/config/PaymentMediaStore.java",
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/config/PaymentBackupArchive.java",
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/config/GroupLeaveMonitorConfig.java",
    ]
    fixture_sources = sorted(FIXTURE.rglob("*.java"))
    cp = ":".join(map(str, [fixture_out, core_out, *sdk_jars, ANDROID, SDK, API102, KOTLIN, DEXMAKER]))
    subprocess.run(
        ["javac", "--release", "17", "-sourcepath", "", "-cp", cp, "-d", str(fixture_out),
         *map(str, fixture_sources), *map(str, production)],
        cwd=ROOT, check=True,
    )
    runtime_cp = ":".join(map(str, [fixture_out, core_out, *sdk_jars, ANDROID, SDK, API102, KOTLIN, DEXMAKER]))
    subprocess.run(
        ["java", "-Xmx384m", f"-Dnice.sqlite.worker={FIXTURE / 'sqlite_worker.py'}",
         "-cp", runtime_cp, "com.nice.mm.runtime.config.GroupLeaveCountLifecycleChecks"],
        cwd=ROOT, check=True, timeout=90,
    )

    # Compile the real notice runtime against a small explicit host/API double set.
    notice_fixture = ROOT / "scripts/fixtures/group_leave_notice"
    notice_out = work / "notice"
    notice_out.mkdir()
    notice_sources = sorted(notice_fixture.rglob("*.java"))
    notice_sources += [
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveNoticeRuntime.java",
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveNoticeText.java",
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveLinks.java",
    ]
    notice_cp = ":".join(map(str, [notice_out, core_out, ANDROID, SDK, API102, KOTLIN, DEXMAKER, *sdk_jars]))
    subprocess.run(
        ["javac", "--release", "17", "-sourcepath", "", "-cp", notice_cp, "-d", str(notice_out),
         *map(str, notice_sources)],
        cwd=ROOT, check=True,
    )
    subprocess.run(
        ["java", "-cp", ":".join(map(str, [notice_out, core_out, ANDROID, SDK])),
         "com.nice.mm.runtime.host.groupleave.GroupLeaveNoticeCapacityChecks"],
        cwd=ROOT, check=True, timeout=30,
    )

    # The snapshot diagnostic is deliberately isolated from configuration failure handling.
    host_runtime = (ROOT / "runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java").read_text()
    assert 'reportError("group_leave_monitor.cleanup"' in host_runtime
    assert host_runtime.index('features.apply(configuration, environment);') < host_runtime.index(
        'reportError("group_leave_monitor.cleanup"')
    print("PASS HostRuntime applies the snapshot before reporting cleanup debt")
