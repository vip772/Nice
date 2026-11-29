#!/usr/bin/env python3
"""Independent notification contact/member regressions against current production sources.

No Gradle/APK/device/full-SDK invocation. Android, SettingsModel and the host database
are explicit local doubles. Pure suspend UI functions are copied verbatim into the
same Kotlin compilation unit as their tests; production algorithms are not reimplemented.
Every input, generated source, command, failure and source hash is retained under --work.
"""
from __future__ import annotations

import argparse
import ast
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import sqlite3
import subprocess
import sys
import time
import traceback

ROOT = Path(__file__).resolve().parents[4]
FIXTURE = Path(__file__).resolve().parent
LIBS = Path("/tmp/pl-kotlin-libs")
HOST = "runtime/src/main/java/com/nice/mm/runtime/host/"
APP = "app/src/main/java/com/nice/mm/contacts/"
PROTOCOL = "runtime/src/main/java/com/nice/mm/runtime/config/"

STUBS = {
    "android/database/Cursor.java": """package android.database;
public interface Cursor extends AutoCloseable {
 boolean moveToFirst(); boolean moveToNext(); boolean isNull(int index);
 String getString(int index); byte[] getBlob(int index); void close();
 default int getColumnIndexOrThrow(String name) { throw new UnsupportedOperationException(name); }
 default int getInt(int index) { return Integer.parseInt(getString(index)); }
 default long getLong(int index) { return Long.parseLong(getString(index)); }
}
""",
    "android/os/Bundle.java": """package android.os;
/** Explicit in-memory Bundle double: no Parcel/Binder serialization is claimed. */
public class Bundle {
 private final java.util.Map<String,Object> values = new java.util.HashMap<>();
 public void putInt(String k,int v) { values.put(k,v); }
 public int getInt(String k) { return getInt(k,0); }
 public int getInt(String k,int fallback) { return (Integer)values.getOrDefault(k,fallback); }
 public void putBoolean(String k,boolean v) { values.put(k,v); }
 public boolean getBoolean(String k) { return (Boolean)values.getOrDefault(k,false); }
 public void putString(String k,String v) { values.put(k,v); }
 public String getString(String k) { return (String)values.get(k); }
 public String getString(String k,String fallback) { return (String)values.getOrDefault(k,fallback); }
 public void putParcelable(String k,Object v) { values.put(k,v); }
 @SuppressWarnings("unchecked") public <T> T getParcelable(String k) { return (T)values.get(k); }
 public void putStringArrayList(String k,java.util.ArrayList<String> v) { values.put(k,v); }
 @SuppressWarnings("unchecked") public java.util.ArrayList<String> getStringArrayList(String k) { return (java.util.ArrayList<String>)values.get(k); }
 public <T> void putParcelableArrayList(String k,java.util.ArrayList<T> v) { values.put(k,v); }
 @SuppressWarnings("unchecked") public <T> java.util.ArrayList<T> getParcelableArrayList(String k) { return (java.util.ArrayList<T>)values.get(k); }
 public void remove(String k) { values.remove(k); }
 public boolean containsKey(String k) { return values.containsKey(k); }
}
""",
    "android/os/SystemClock.java": """package android.os;
public final class SystemClock {
 public static volatile long offset;
 public static long elapsedRealtime() { return System.nanoTime()/1000000L + offset; }
}
""",
    "b41/u1.java": """package b41;
public final class u1 {
 public static String l(String member,String group) { return gp0.j1.storage.f.memberName(member,group); }
}
""",
}


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def literal_fixtures(path: Path) -> dict[str, str]:
    """Read only the literal fixture dictionary; never import/execute an old check."""
    tree = ast.parse(path.read_text(encoding="utf-8"), filename=str(path))
    values = [node.value for node in tree.body if isinstance(node, ast.Assign)
              and any(isinstance(target, ast.Name) and target.id == "fixtures" for target in node.targets)]
    if len(values) != 1:
        raise RuntimeError("Expected exactly one literal fixtures dictionary")
    result = ast.literal_eval(values[0])
    if not isinstance(result, dict) or not all(isinstance(k, str) and isinstance(v, str) for k, v in result.items()):
        raise RuntimeError("Fixture dictionary is not pure string data")
    return result


def java_string_assignment(source: str, variable: str, start: int = 0) -> str:
    match = re.search(r"String\s+" + re.escape(variable) + r"\s*=\s*((?:\"(?:[^\"\\]|\\.)*\"\s*\+\s*)*\"(?:[^\"\\]|\\.)*\")\s*;", source[start:])
    if not match:
        raise RuntimeError(f"Cannot identify exact Java literal assignment: {variable}")
    return "".join(json.loads(token) for token in re.findall(r'"(?:[^"\\]|\\.)*"', match.group(1)))


def check_sql(source: str, baseline: str, work: Path) -> dict:
    """Execute captured, unchanged production SQL with SQLite, not a copied predicate."""
    current = java_string_assignment(source, "sql", source.index("public ContactPage contactsAfter"))
    previous = java_string_assignment(baseline, "sql", baseline.index("public ContactPage contactsAfter"))
    if current != previous:
        raise AssertionError("Ordinary v1 SQL changed compared with current HEAD")
    notification = java_string_assignment(source, "notificationSql")
    db = sqlite3.connect(work / "sql-semantics.sqlite")
    db.executescript("""
        CREATE TABLE rcontact(username TEXT,conRemark TEXT,nickname TEXT,alias TEXT,verifyFlag INTEGER,type INTEGER,encryptUsername TEXT DEFAULT 'fixture',contactLabelIds TEXT DEFAULT '');
        CREATE TABLE userinfo(id INTEGER,value TEXT);
        INSERT INTO userinfo VALUES(2,'self');
        CREATE TABLE img_flag(username TEXT,reserved1 TEXT,reserved2 TEXT);
        CREATE TABLE chatroom(chatroomname TEXT);
    """)
    rows = [
        ("friend", "备注甲", "昵称甲", "Alias_Friend", 0, 1),
        ("gh_public", "公众号备注", "公众号昵称", "PublicAlias", 0, 0),
        ("verified", "认证备注", "认证昵称", "VerifiedAlias", 8, 0),
        ("verified_negative", "", "负认证", "NegativeAlias", -1, 0),
        ("friend_verified", "", "好友认证", "", 2, 1),
        ("ordinary@chatroom", "", "群昵称", "GroupAlias", 0, 0),
        ("external@im.chatroom", "群备注", "群原名", "IMAlias", 0, 0),
        ("filehelper", "", "文件助手", "", 0, 1),
        ("stranger", "", "陌生人", "", 0, 0),
        ("x' OR 1=1 --", "注入样例备注", "注入样例昵称", "QuoteAlias", 0, 1),
    ]
    db.executemany("INSERT INTO rcontact(username,conRemark,nickname,alias,verifyFlag,type) VALUES(?,?,?,?,?,?)", rows)
    db.executemany("INSERT INTO chatroom VALUES(?)", [("ordinary@chatroom",), ("external@im.chatroom",)])
    db.execute("INSERT INTO img_flag VALUES(?,?,?)", ("friend", "", "avatar-fallback"))
    ordinary = db.execute(current, ("",)).fetchall()
    scoped = db.execute(notification, ("",)).fetchall()
    ordinary_ids = [row[0] for row in ordinary]
    scoped_rows = {row[0]: row for row in scoped}
    assert len(ordinary[0]) == 3 and all(len(row) == 7 for row in scoped)
    assert ordinary_ids == sorted(["friend", "friend_verified", "ordinary@chatroom", "external@im.chatroom", "x' OR 1=1 --"])
    assert set(scoped_rows) == set(ordinary_ids) | {"gh_public", "verified", "verified_negative"}
    assert scoped_rows["friend"][1:7] == ("备注甲", "avatar-fallback", "备注甲", "昵称甲", "Alias_Friend", "0")
    assert all(scoped_rows[key][6] == "1" for key in ("gh_public", "verified", "verified_negative", "friend_verified"))
    assert scoped_rows["ordinary@chatroom"][6] == "0"
    assert all(row[0] > "friend" for row in db.execute(notification, ("friend",)))
    assert db.execute(notification, ("z' OR 1=1 --",)).fetchall() == []
    # Run the actual batched alias SQL prefix/suffix, filling only its production placeholder join.
    method = source[source.index("public java.util.Map<String, java.util.ArrayList<String>> contactSearchAliases"):]
    expression = re.search(r'String sql = (.*?);', method, re.S)
    if not expression or 'placeholders' not in expression.group(1):
        raise AssertionError("Missing parameterized alias query")
    parts = expression.group(1).split("placeholders")
    if len(parts) != 2:
        raise AssertionError("Unexpected alias query expression")
    prefix, suffix = ("".join(json.loads(token) for token in re.findall(r'"(?:[^"\\]|\\.)*"', part)) for part in parts)
    ids = ["friend", "x' OR 1=1 --"]
    alias_sql = prefix + ",".join("?" for _ in ids) + suffix
    aliases = db.execute(alias_sql, ids).fetchall()
    assert len(aliases) == 2 and all(len(row) == 4 for row in aliases)
    assert {row[0] for row in aliases} == set(ids)
    report = {"v1_sql_equals_head": True, "v1_columns": 3, "v2_columns": 7,
              "ordinary_ids": ordinary_ids, "notification_ids": sorted(scoped_rows),
              "v1_sql": current, "v2_sql": notification, "alias_sql": alias_sql,
              "official_cases": ["gh_ prefix", "positive verifyFlag", "negative verifyFlag"],
              "sql_engine": sqlite3.sqlite_version,
              "boundary": "SQLite local schema; actual host WCDB schema/ART are separate acceptance"}
    (work / "sql-semantics.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    db.commit()
    db.close()
    return report


def structural_checks(ui: str, settings: str, work: Path) -> str:
    start_marker = "private data class NotificationMember("
    end_marker = "/** A member list is a rule draft."
    assert ui.count(start_marker) == ui.count(end_marker) == 1
    extracted = ui[ui.index(start_marker):ui.index(end_marker)].rstrip() + "\n"
    assert "@Composable" not in extracted and "private suspend fun notificationMemberPage" in extracted
    # Verify the surrounding Compose lifecycle/callback boundaries without recompiling Compose.
    required = [
        "DisposableEffect(session) { onDispose { closeNotificationMembers(model, session) } }",
        "remember(model, group, refresh) { NotificationMemberSession(group) }",
        "LaunchedEffect(session, offset, query)",
        "query = it.take(128); offset = 0; previous = emptyList(); refresh++",
        "if (reply.getBoolean(\"failed\") || reply.getString(\"token\") != session.token || reply.getString(\"account\") != session.account)",
        "else if (!session.closed) save(requireNotNull(normalized))",
    ]
    for token in required:
        assert token in ui, f"UI lifecycle boundary changed: {token}"
    assert 'ContactSnapshotStore(notification = true) { java.io.File(application.noBackupFilesDir, "notification-contact-directory") }' in settings
    assert 'ContactSnapshotStore { java.io.File(application.noBackupFilesDir, "contact-directory") }' in settings
    assert 'notificationContactDirectory.attach(ReceiverContactDirectoryTransport(receiver, "custom_notification"))' in settings
    (work / "production-members-extracted.kt.txt").write_text(extracted)
    (work / "structure.json").write_text(json.dumps({"ui_lifecycle_boundaries": required,
        "separate_cache_directories": True, "suspend_extraction_verbatim": True,
        "compose_boundary": "Only targeted surrounding structure checked; no pixel/layout or Android acceptance"}, ensure_ascii=False, indent=2) + "\n")
    return extracted


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work", required=True, type=Path, help="Retain all evidence here; choose an empty directory")
    args = parser.parse_args()
    work = args.work.expanduser().resolve()
    work.mkdir(parents=True, exist_ok=True)
    if any(work.iterdir()):
        parser.error(f"--work must be empty (existing evidence is never overwritten): {work}")
    summary = {"status": "failed", "exit": 1, "work": str(work), "commands": [], "started_at": time.time(),
               "limitations": ["Explicit Android Bundle/ResultReceiver/Clock and host database doubles",
                               "No actual Binder/Parcel, WCDB, ART, Compose rendering, R8 or device performance",
                               "No production edits, staging, commits, pushes, Gradle, APK or full SDK compile"]}
    input_hashes = {}
    inputs = []

    def run(label: str, command: list[str], timeout: int = 180) -> str:
        log = work / f"{label}.log"
        entry = {"label": label, "command": command, "log": str(log)}
        summary["commands"].append(entry)
        (work / "commands.json").write_text(json.dumps(summary["commands"], indent=2) + "\n")
        with log.open("w") as output:
            output.write("COMMAND " + json.dumps(command, ensure_ascii=False) + "\n")
            output.flush()
            try:
                result = subprocess.run(command, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT,
                                        text=True, timeout=timeout, env={**os.environ, "PYTHONDONTWRITEBYTECODE": "1"})
                entry["exit"] = result.returncode
            except subprocess.TimeoutExpired:
                entry["exit"] = 124
                output.write(f"\nTIMEOUT after {timeout}s\n")
                raise
            finally:
                (work / "commands.json").write_text(json.dumps(summary["commands"], indent=2) + "\n")
        print(f"{label}: exit {entry['exit']} ({log})", flush=True)
        if entry["exit"] != 0:
            raise RuntimeError(f"{label} failed with exit {entry['exit']}; evidence: {log}")
        return log.read_text()

    try:
        run("git-state-before", ["git", "status", "--short"], 10)
        summary["head"] = run("git-head", ["git", "rev-parse", "HEAD"], 10).splitlines()[-1]
        baseline = run("head-host-directory", ["git", "show", "HEAD:" + HOST + "HostDirectory.java"], 10)
        # Only the logged command line is removed; baseline source itself remains unchanged.
        baseline = baseline.split("\n", 1)[1]
        production = sorted((ROOT / "core/src/main/java").rglob("*.java"))
        production += [ROOT / PROTOCOL / name for name in ("ContactDirectoryProtocol.java", "CustomNotificationGroupMembersProtocol.java")]
        production += [ROOT / HOST / name for name in ("HostDirectory.java", "HostContactPage.java", "HostGroupMembersPage.java", "RoomMemberNames.java")]
        production += [ROOT / APP / name for name in ("PaymentContact.kt", "ContactSnapshotStore.kt", "ContactDirectory.kt", "ReceiverContactDirectoryTransport.kt")]
        inspect = [ROOT / "app/src/main/java/com/nice/mm/ui/CustomNotificationPage.kt", ROOT / "app/src/main/java/com/nice/mm/SettingsModel.kt"]
        fixtures = [Path(__file__).resolve(), FIXTURE / "HostDb.java.fixture", FIXTURE / "BoundaryChecks.kt.fixture", ROOT / "scripts/check_contact_transport.py"]
        stdlib = LIBS / "kotlin-stdlib-2.4.0.jar"
        coroutines = LIBS / "kotlinx-coroutines-core-jvm-1.8.0.jar"
        # Historical run-03 loaded an older stdlib from the directory-wide glob.
        # Pin the compiler's dependencies so unrelated cached versions cannot take precedence.
        compiler_jars = [LIBS / name for name in (
            "kotlin-compiler-embeddable-2.4.0.jar", "kotlin-script-runtime-2.4.0.jar",
            "kotlin-daemon-embeddable-2.4.0.jar", "kotlin-reflect-1.6.10.jar",
            "annotations-23.0.0.jar")] + [stdlib, coroutines]
        for path in production + inspect + fixtures + compiler_jars:
            if not path.is_file():
                raise FileNotFoundError(f"Required input absent (no silent skip): {path}")
        inputs = production + inspect + fixtures + compiler_jars
        input_hashes = {str(path): sha(path) for path in inputs}
        (work / "input-sha256.json").write_text(json.dumps(input_hashes, indent=2) + "\n")
        copied = {}
        for path in production + inspect + fixtures:
            target = work / "inputs" / (path.relative_to(ROOT) if path.is_relative_to(ROOT) else Path("external") / path.name)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(path, target)
            copied[path] = target
        source = copied[ROOT / HOST / "HostDirectory.java"].read_text()
        check_sql(source, baseline, work)
        extracted = structural_checks(copied[inspect[0]].read_text(), copied[inspect[1]].read_text(), work)
        old = literal_fixtures(copied[ROOT / "scripts/check_contact_transport.py"])
        # Reuse only these explicitly identified pure data doubles, never the old test runner.
        reused = {name: old[name] for name in ("android/os/ResultReceiver.java", "com/nice/mm/runtime/config/ReceiverTransport.java", "com/nice/mm/runtime/host/HostEnvironment.java")}
        generated = work / "generated"
        java = []
        for name, text in {**reused, **STUBS, "gp0/j1.java": copied[FIXTURE / "HostDb.java.fixture"].read_text()}.items():
            target = generated / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text)
            java.append(target)
        fixture = copied[FIXTURE / "BoundaryChecks.kt.fixture"].read_text()
        if fixture.count("// __PRODUCTION_MEMBERS__") != 1:
            raise AssertionError("Expected one exact production extraction insertion point")
        kotlin_check = generated / "ContactsChecks.kt"
        kotlin_check.write_text(fixture.replace("// __PRODUCTION_MEMBERS__", extracted))
        classes = work / "classes"
        classes.mkdir()
        java += [copied[path] for path in production if path.suffix == ".java"]
        run("javac-production", ["javac", "-J-Xmx512m", "--release", "17", "-d", str(classes), *map(str, java)])
        compiler_cp = ":".join(map(str, compiler_jars))
        runtime_cp = ":".join(map(str, [classes, stdlib, coroutines]))
        kotlin = [copied[path] for path in production if path.suffix == ".kt"] + [kotlin_check]
        run("kotlinc-production", ["java", "-Xmx512m", "-cp", compiler_cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-classpath", runtime_cp, "-d", str(classes), *map(str, kotlin)])
        run("jvm-contacts", ["java", "-Xmx256m", f"-Dnice.contacts.work={work}", "-cp", runtime_cp, "com.nice.mm.contacts.ContactsChecksKt"], 180)
        run("git-diff-check", ["git", "diff", "--check"], 10)
        summary.update(status="passed", exit=0)
    except Exception as failure:
        summary["error"] = f"{type(failure).__name__}: {failure}"
        (work / "failure.log").write_text(traceback.format_exc())
        print(summary["error"], file=sys.stderr)
    finally:
        final_hashes = {str(path): sha(path) if path.is_file() else None for path in inputs}
        (work / "input-sha256-after.json").write_text(json.dumps(final_hashes, indent=2) + "\n")
        drift = [path for path, digest in input_hashes.items() if final_hashes.get(path) != digest]
        summary["source_drift"] = drift
        if drift:
            summary.update(status="failed", exit=1, error="Inputs changed during the run; evidence applies only to retained snapshots")
        summary["input_count"] = len(input_hashes)
        summary["finished_at"] = time.time()
        (work / "result.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n")
        print(f"Result: {summary['status']}; exit {summary['exit']}; {work / 'result.json'}", flush=True)
    return summary["exit"]


if __name__ == "__main__":
    raise SystemExit(main())
