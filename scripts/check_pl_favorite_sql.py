"""Replay the statements captured from the real PL interpreter on synthetic SQLite tables."""
from pathlib import Path
import sqlite3
import sys

statements = {}
for line in Path(sys.argv[1]).read_text().splitlines():
    if line.startswith('PL_FAVORITE_SQL\t'):
        _, name, sql = line.split('\t', 2)
        statements[name] = sql
assert set(statements) == {'filtered', 'core', 'old', 'single', 'tags'}, statements.keys()

db = sqlite3.connect(':memory:')
db.executescript('''
CREATE TABLE FavItemInfo(localId INTEGER PRIMARY KEY, type INTEGER, updateTime INTEGER,
    datatotalsize INTEGER, itemStatus INTEGER, starType INTEGER, sourceId TEXT, fromUser TEXT, toUser TEXT,
    realChatName TEXT, favProto BLOB, xml TEXT, ext TEXT, tagProto BLOB, sessionId TEXT, transferCtx TEXT, starBizKey TEXT);
CREATE INDEX FavItemInfo_time ON FavItemInfo(updateTime);
CREATE TABLE FavTagInfo(id INTEGER, name TEXT);
CREATE INDEX FavTagInfo_id ON FavTagInfo(id);
INSERT INTO FavItemInfo VALUES
    (1,3,100,12,1,NULL,NULL,NULL,NULL,NULL,X'1234','older',NULL,NULL,NULL,NULL,NULL),
    (2,5,200,34,1,2,NULL,NULL,NULL,NULL,X'ff','migrated',NULL,NULL,NULL,NULL,'producer'),
    (3,8,300,56,0,0,NULL,NULL,NULL,NULL,NULL,'not in list',NULL,NULL,NULL,NULL,NULL),
    (4,19,150,78,1,0,NULL,NULL,NULL,NULL,NULL,'newer',NULL,NULL,NULL,NULL,NULL);
INSERT INTO FavTagInfo VALUES(2,'second'),(3,'first &amp; notes'),(9,'unrelated');
''')

def query(name, *args):
    # Catch writes, even from a statement prefixed by a CTE. Fixtures are seeded only outside these reads.
    db.execute('PRAGMA query_only=ON')
    try:
        return db.execute(statements[name], tuple(map(str, args))).fetchall()
    finally:
        db.execute('PRAGMA query_only=OFF')

assert [r[0] for r in query('filtered', 200)] == [4, 1]
assert [r[0] for r in query('filtered', 1)] == [4]
for name in ['core', 'old']:
    assert [r[0] for r in query(name, 200)] == [2, 4, 1]
assert query('core', 1)[0][-1] == 'producer' and len(query('old', 1)[0]) == 15
assert query('single', 2)[0][10] == 'migrated'
assert query('single', 3)[0][10] == 'not in list' and not query('single', 8)
assert set(query('tags', 3, 2, 501)) == {(2, 'second', 6), (3, 'first &amp; notes', 17)}
db.execute('UPDATE FavTagInfo SET name=? WHERE id=3', ('界' * 683,))
assert (3, None, 2049) in query('tags', 3, 2, 501)

db.execute('DELETE FROM FavItemInfo')
db.executemany('INSERT INTO FavItemInfo(localId,type,updateTime,itemStatus,favProto) VALUES(?,1,?,1,?)',
               [(n, n, bytes(128 * 1024)) for n in range(1, 5)])
assert all(r[4] == 1 and len(r[9]) == 128 * 1024 for r in query('filtered', 4))
db.execute('INSERT INTO FavItemInfo(localId,type,updateTime,itemStatus,favProto) VALUES(0,1,0,1,?)', (b'x',))
assert all(r[4] == 1 for r in query('filtered', 4))
denied = query('filtered', 5)
assert len(denied) == 5 and all(r[4] == 0 and all(v is None for v in r[5:]) for r in denied)
assert query('single', 4)[0][4] == 1
# Independently hit the row ceiling with a UTF-8 text byte just beyond it (not 128 Ki characters).
db.execute('UPDATE FavItemInfo SET favProto=NULL,xml=? WHERE localId=4', ('界' * (128 * 1024 // 3 + 1),))
for name, arg in [('single', 4), ('filtered', 1), ('core', 1), ('old', 1)]:
    row, = query(name, arg)
    assert row[4] == 0 and all(value is None for value in row[5:]), (name, row[:5])
print('PASS favorite fixed SQL on SQLite:', sqlite3.sqlite_version,
      'same local ID, status/ordered/core migration filters, tag bindings, exact row/batch caps and denied raw payloads')
