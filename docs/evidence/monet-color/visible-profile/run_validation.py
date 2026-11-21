"""Reproduce source-only 1.0.95 checks and retained old-production failures; no Gradle/APK/device/CI."""
from pathlib import Path
import concurrent.futures
import datetime
import hashlib
import json
import os
import subprocess
import time

ROOT = Path(__file__).resolve().parents[4]
OUT = Path(__file__).resolve().parent / "final"
SDK_WORK = Path("/tmp/nice-visible-profile-final-1095")
BASELINE = "c0dbde8ae686b94a9fc21b1c04f1d459f0d133ad"


def inputs():
    selected = []
    for folder in ("core", "runtime", "app", "script-engine", "scripts"):
        for path in (ROOT / folder).rglob("*"):
            if path.is_file() and path.suffix in {".java", ".kt", ".kts", ".py", ".xml", ".pro"} and "build" not in path.parts:
                selected.append(path)
    selected += list((ROOT / "docs/evidence").rglob("*3180*.json"))
    selected += list(Path(__file__).resolve().parent.glob("*.py"))
    return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest()
            for path in sorted(set(selected))}


def run(name, commands, expected=None, env=None):
    start = time.monotonic()
    codes = []
    log_path = OUT / (name + ".log")
    with log_path.open("w") as log:
        for command in commands:
            print("COMMAND " + json.dumps(command, ensure_ascii=False), file=log, flush=True)
            result = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT,
                                    env={**os.environ, **(env or {})})
            codes.append(result.returncode)
            print("EXIT " + str(result.returncode), file=log, flush=True)
            if result.returncode:
                break
    text = log_path.read_text()
    passed = codes and all(code == 0 for code in codes) and len(codes) == len(commands)
    if expected:
        passed = codes == [1] and "java.lang.AssertionError:" in text and expected in text
    print(name + ": " + ("PASS" if passed else "FAIL") + " " + repr(codes), flush=True)
    return {"name": name, "commands": commands, "environment": env or {}, "exitCodes": codes,
            "expectedOldFailure": expected, "passed": bool(passed),
            "elapsedSeconds": round(time.monotonic() - start, 3), "log": log_path.name}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    before = inputs()
    (OUT / "inputs-before.json").write_text(json.dumps(before, indent=2) + "\n")
    started = datetime.datetime.now(datetime.timezone.utc).isoformat()
    checks = [
        ("project", [["python3", "-B", "scripts/check_project.py"]], None, None),
        ("sdk-and-sharing", [["python3", "-B", "scripts/check_immersive_first_chat.py"],
                             ["python3", "-B", "scripts/check_monet_tab_sharing.py", "--work", str(SDK_WORK)]],
         None, {"NICE_CHAT_WORK": str(SDK_WORK)}),
        ("profile-extension", [["python3", "-B", "scripts/check_profile_extension.py"]], None, None),
        ("host-chat-entry", [["python3", "-B", "docs/evidence/monet-color/visible-profile/verify_chat_entry_3180.py"]], None, None),
        ("host-svg", [["python3", "-B", "docs/evidence/monet-color/visible-profile/verify_svg_3180.py", "--check-aosp"]], None, None),
        ("host-profile", [["python3", "-B", "docs/evidence/monet-color/visible-profile/verify_profile_contracts.py",
                           "--apk", "/storage/emulated/0/微信/微信8078.apk", "--dex", "/tmp/wechat8078_dex/classes8.dex",
                           "--output", "/tmp/nice-visible-profile-contracts-final.json"]], None, None),
        ("old-animation", [["python3", "-B", "scripts/check_monet.py", "--production-revision", BASELINE, "--translated-entry", "animation"]], "first off-window recording", None),
        ("old-reuse", [["python3", "-B", "scripts/check_monet.py", "--production-revision", BASELINE, "--translated-entry", "reuse"]], "cached reopen/rebind", None),
        ("old-quota", [["python3", "-B", "scripts/check_monet.py", "--production-revision", BASELINE, "--translated-entry", "quota"]], "real layout retries", None),
        ("old-profile", [["python3", "-B", "scripts/check_monet.py", "--production-revision", BASELINE, "--profile-bands"]], "friend-profile list must theme", None),
    ]
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as executor:
        results = list(executor.map(lambda item: run(*item), checks))
    after = inputs()
    (OUT / "inputs-after.json").write_text(json.dumps(after, indent=2) + "\n")
    changed = sorted(path for path in set(before) | set(after) if before.get(path) != after.get(path))
    record = {"startedAt": started, "finishedAt": datetime.datetime.now(datetime.timezone.utc).isoformat(),
              "baseline": BASELINE, "inputCount": len(before), "changedInputs": changed, "results": results,
              "allPassed": not changed and all(item["passed"] for item in results),
              "boundaries": ["JVM Android/native doubles", "SDK/API102 type checking", "Static current APK contracts",
                             "No Gradle/APK build", "No phone/CI operations", "ART/R8/pixels/device performance pending"]}
    (OUT / "validation.json").write_text(json.dumps(record, ensure_ascii=False, indent=2) + "\n")
    print("INPUT DRIFT " + repr(changed), flush=True)
    return 0 if record["allPassed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
