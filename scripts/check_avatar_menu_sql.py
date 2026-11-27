"""Execute the production avatar menu SQL with SQLite, not a row-list transport double."""
from pathlib import Path
import json
import re
import sqlite3

ROOT = Path(__file__).resolve().parents[1]
source = (ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/avatar/AvatarMenu.kt').read_text()


def constant(name):
    match = re.search(r'private const val ' + name + r' = (.*?)(?=\n\s*private const val|\n\s*})', source, re.S)
    assert match, name
    parts = re.findall(r'"(?:\\.|[^"\\])*"|\b[A-Z][A-Z_]+\b', match.group(1))
    return ''.join(json.loads(part) if part.startswith('"') else constant(part) for part in parts)


snapshot_sql = constant('SNAPSHOT_SQL')
target_sql = constant('TARGET_SQL')
assert snapshot_sql.endswith('LIMIT 4097') and target_sql.endswith('LIMIT 1')
assert target_sql.count('?') == 1
with sqlite3.connect(':memory:') as db:
    db.executescript('CREATE TABLE rcontact(username TEXT PRIMARY KEY,verifyFlag INTEGER,type INTEGER,encryptUsername TEXT); '
                     'CREATE TABLE userinfo(id INTEGER,value TEXT); INSERT INTO userinfo VALUES(2,\'self\');')
    rows = [('friend', 0, 1, 'encrypted'), ('self', 0, 1, ''),
            ('normal@chatroom', 1, 0, ''), ('work@im.chatroom', 1, 0, ''),
            ('stranger', 0, 0, 'encrypted'), ('deleted', 0, 9, 'encrypted'),
            ('blocked', 0, 33, 'encrypted'), ('official', 8, 1, 'encrypted'),
            ('unencrypted', 0, 1, ''), ("quote'friend", 0, 1, 'encrypted')]
    db.executemany('INSERT INTO rcontact VALUES(?,?,?,?)', rows)
    expected = {'friend', 'self', 'normal@chatroom', 'work@im.chatroom', "quote'friend"}
    assert {row[0] for row in db.execute(snapshot_sql)} == expected
    for identity, *_ in rows:
        result = db.execute(target_sql, (identity,)).fetchall()
        assert result == ([(identity,)] if identity in expected else []), (identity, result)
    for identity in ('absent', 'missing@chatroom', "' OR 1=1 --"):
        assert db.execute(target_sql, (identity,)).fetchall() == [], identity
    # A group elsewhere must not satisfy an unrelated username: the OR branches need parentheses.
    db.executemany('INSERT INTO rcontact VALUES(?,?,?,?)', [(f'bulk-{index:05}', 0, 1, 'e') for index in range(10000)])
    page = db.execute(snapshot_sql).fetchall()
    assert len(page) == 4097 and page == sorted(page)
    assert ('friend',) not in page
    assert db.execute(target_sql, ('friend',)).fetchall() == [('friend',)]
    db.execute("DELETE FROM rcontact WHERE username='friend'")
    assert db.execute(target_sql, ('friend',)).fetchall() == []
print('PASS actual avatar menu SQL: source friend/group/self rules, exact parameter binding, OR isolation, '
      '10000-row bounded snapshot and outside-snapshot eligibility/deletion; WCDB/ART pending device')
