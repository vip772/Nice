"""Bounded FriendDirectQuery JVM/SQLite regression; no Gradle, APK, or user data."""
from pathlib import Path
import shlex
import sqlite3
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
QUERY = ROOT / "runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectQuery.java"
STATISTICS = ROOT / "runtime/src/main/java/com/nice/mm/runtime/host/groupstatistics/GroupStatisticsQuery.java"
CHECKS = ROOT / "scripts/fixtures/friend-direct/FriendDirectQueryChecks.java"
BRIDGE = ROOT / "scripts/fixtures/groupstatistics/data/query.py"


def run(command: list[str], timeout: int) -> None:
    print("$ " + shlex.join(map(str, command)), flush=True)
    result = subprocess.run(command, cwd=ROOT, timeout=timeout, check=False)
    print(f"[exit code: {result.returncode}]", flush=True)
    if result.returncode:
        raise SystemExit(result.returncode)


def seed(path: Path) -> None:
    with sqlite3.connect(path) as database:
        database.executescript("""
CREATE TABLE chatroom(chatroomname TEXT PRIMARY KEY, memberlist TEXT);
CREATE TABLE rcontact(username TEXT PRIMARY KEY, nickname TEXT, conRemark TEXT,
                      verifyFlag INTEGER, type INTEGER, encryptUsername TEXT);
CREATE TABLE userinfo(id INTEGER PRIMARY KEY, value TEXT);
INSERT INTO userinfo VALUES(2,'self');
""")
        contacts = [(f"friend{index:03}", f"昵称{index}", f"备注{index}", 0, 1, "encrypted") for index in range(75)]
        contacts[0] = ("friend000", "昵称零", "备注零", 0, 1, "encrypted")
        contacts[1] = ("friend001", "", "备注一", 0, 1, "encrypted")
        contacts[2] = ("friend002", None, None, 0, 1, "encrypted")
        contacts += [
            ("self", "我", "", 0, 1, ""),
            ("nonfriend", "非好友", "", 0, 0, "encrypted"),
            ("deleted", "已删除", "", 0, 9, "encrypted"),
            ("stranger", "陌生人", "", 0, 33, "encrypted"),
            ("unverified", "非联系人", "", 0, 1, ""),
            ("official", "认证号", "", 1, 1, "encrypted"),
            ("gh_official", "公众号", "", 0, 1, "encrypted"),
            ("other@chatroom", "群", "", 0, 1, "encrypted"),
            ("other@im.chatroom", "企业群", "", 0, 1, "encrypted"),
            ("filehelper", "文件传输助手", "", 0, 1, "encrypted"),
            ("fmessage", "朋友推荐", "", 0, 1, "encrypted"),
            ("outside", "群外好友", "", 0, 1, "encrypted"),
            ("friend000prefix", "不能前缀误匹配", "", 0, 1, "encrypted"),
            ("unicode", "字" * 255 + "😀" + "尾", "", 0, 1, "encrypted"),
        ]
        database.executemany("INSERT INTO rcontact VALUES(?,?,?,?,?,?)", contacts)
        large_friends = [(f"large{index:03}", f"大群好友{index}", "", 0, 1, "encrypted") for index in range(257)]
        database.executemany("INSERT INTO rcontact VALUES(?,?,?,?,?,?)", large_friends)
        database.execute("INSERT INTO chatroom VALUES(?,?)", ("large@chatroom", ";".join(row[0] for row in large_friends)))
        members = [row[0] for row in contacts if row[0] not in ("outside", "unicode", "friend000prefix")]
        database.executemany("INSERT INTO chatroom VALUES(?,?)", [
            ("target@chatroom", ";".join(members + ["friend000", "missing", ""])) ,
            ("target@im.chatroom", "friend000;nonfriend"),
            ("empty@chatroom", "self;nonfriend"),
            ("null@chatroom", None),
            ("oversized@chatroom", "a" * (1024 * 1024 + 1)),
            ("prefix@chatroom", "friend000prefix"),
            ("unicode@chatroom", "unicode"),
        ])


def main() -> None:
    with tempfile.TemporaryDirectory(prefix="nice-friend-direct-") as temporary:
        work = Path(temporary)
        database = work / "friends.sqlite"
        seed(database)
        stub = work / "android/database/Cursor.java"
        stub.parent.mkdir(parents=True)
        stub.write_text("""package android.database;
public interface Cursor extends AutoCloseable {
    boolean moveToFirst(); boolean moveToNext(); boolean isNull(int column);
    String getString(int column); byte[] getBlob(int column); int getInt(int column);
    @Override void close();
}
""", encoding="utf-8")
        classes = work / "classes"
        classes.mkdir()
        run(["javac", "--release", "17", "-encoding", "UTF-8", "-Xlint:all", "-Werror",
             "-d", str(classes), str(stub), str(STATISTICS), str(QUERY), str(CHECKS)], 90)
        run(["java", f"-Dfriend.bridge={BRIDGE}", f"-Dfriend.database={database}",
             "-cp", str(classes), "com.nice.mm.runtime.host.frienddirect.FriendDirectQueryChecks"], 90)
    print("PASS targeted friend-direct query compilation and real SQLite/JVM regression.")


if __name__ == "__main__":
    main()
