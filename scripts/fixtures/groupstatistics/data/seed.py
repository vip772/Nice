"""Create deterministic synthetic SQLite data for group-statistics source comparisons."""
import sqlite3
import struct
import sys
from pathlib import Path


def lvbuff(gender: int) -> bytes:
    # The original parser reads the big-endian int at offset 5 after requiring { ... }.
    return b"{" + struct.pack(">ii", 0, gender) + b"}"


def insert_contact(connection, username: str, gender: int = 0, *, verify: int = 0,
                   kind: int = 1, encrypted: str = "enc") -> None:
    connection.execute(
        "INSERT INTO rcontact(username,lvbuff,verifyFlag,type,encryptUsername) VALUES(?,?,?,?,?)",
        (username, lvbuff(gender), verify, kind, encrypted),
    )


def main(path: str) -> None:
    target = Path(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    if target.exists():
        target.unlink()
    with sqlite3.connect(target) as database:
        database.executescript("""
            CREATE TABLE chatroom(chatroomname TEXT PRIMARY KEY, memberlist TEXT);
            CREATE TABLE userinfo(id INTEGER PRIMARY KEY, value TEXT);
            CREATE TABLE rcontact(
                username TEXT PRIMARY KEY, lvbuff BLOB, verifyFlag INTEGER,
                type INTEGER, encryptUsername TEXT
            );
        """)
        database.execute("INSERT INTO userinfo(id,value) VALUES(2,'self')")

        # Independent truth table: 12 unique IDs -> 4 male, 4 female, 4 unknown;
        # exactly five non-self rows satisfy the source friend CASE.
        members = ["self", "m2", "m3", "m4", "f1", "f2", "f3", "f4",
                   "u1", "u2", "u3", "nested@chatroom"]
        database.execute("INSERT INTO chatroom VALUES(?,?)",
                         ("room@chatroom", ";".join(members + ["", "self", ""])))
        insert_contact(database, "self", 1, encrypted="")
        insert_contact(database, "m2", 1)
        insert_contact(database, "m3", 1)
        insert_contact(database, "m4", 1, verify=1)
        insert_contact(database, "f1", 2)
        insert_contact(database, "f2", 2)
        insert_contact(database, "f3", 2, kind=1 | 8)
        insert_contact(database, "f4", 2, kind=1 | 32)
        insert_contact(database, "u1", 0)
        # u2 intentionally has no rcontact row.
        insert_contact(database, "u3", 0, encrypted="")
        insert_contact(database, "nested@chatroom", 0)

        database.execute("INSERT INTO chatroom VALUES(?,?)",
                         ("enterprise@im.chatroom", "enterprise-member"))
        insert_contact(database, "enterprise-member", 1)
        database.execute("INSERT INTO chatroom VALUES(?,?)", ("empty@chatroom", ""))

        # 4 MiB exact must pass the same-read SQL byte CASE but then fail the stricter
        # UTF-16 character cap; 4 MiB + 1 must be rejected by the SQL CASE itself.
        byte_limit = 4 * 1024 * 1024
        database.executemany("INSERT INTO chatroom VALUES(?,?)", [
            ("byte-exact@chatroom", "x" * byte_limit),
            ("byte-over@chatroom", "x" * (byte_limit + 1)),
        ])

        # 5,000 unique participants intentionally exercise the actual 200-ID SQL batches.
        large_ids = [f"large-{index:04d}" for index in range(5000)]
        database.execute("INSERT INTO chatroom VALUES(?,?)",
                         ("large@chatroom", ";".join(large_ids)))
        for index, username in enumerate(large_ids):
            gender = 1 if index < 1250 else 2 if index < 2500 else 0
            insert_contact(database, username, gender)
        database.execute("CREATE INDEX rcontact_username ON rcontact(username)")
        database.execute("CREATE INDEX chatroom_name ON chatroom(chatroomname)")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("usage: seed.py DATABASE_PATH")
    main(sys.argv[1])
