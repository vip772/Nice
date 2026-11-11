"""Execute production keyset SQL: membership, stable pages and changing earlier rows."""
from pathlib import Path
import re
import sqlite3

root = Path(__file__).resolve().parents[1]
source = (root / 'runtime/src/main/java/com/nice/mm/runtime/host/HostDirectory.java').read_text()
block = source.split('String sql = ', 1)[1].split(';', 1)[0]
sql = ''.join(re.findall(r'"([^"]*)"', block))
db = sqlite3.connect(':memory:')
db.executescript('CREATE TABLE rcontact(username TEXT PRIMARY KEY,type INTEGER,conRemark TEXT,nickname TEXT); '
                 'CREATE TABLE chatroom(chatroomname TEXT); CREATE TABLE img_flag(username TEXT,reserved1 TEXT,reserved2 TEXT);')
db.executemany('INSERT INTO rcontact VALUES(?,?,?,?)', [
    ('friend', 1, '备注', '昵称'), ('enterprise@openim', 1, '', '企业好友'),
    ('one@chatroom', 0, '', '群'), ('two@im.chatroom', 1, '', '企业群'),
    ('gh_service', 1, '', '公众号'), ('stranger', 0, '', '陌生人')])
db.execute("INSERT INTO chatroom VALUES('one@chatroom')")
db.execute("INSERT INTO img_flag VALUES('friend','https://example.invalid/avatar','')")
rows = db.execute(sql, ('',)).fetchall()
assert {row[0] for row in rows} == {'friend', 'enterprise@openim', 'one@chatroom', 'two@im.chatroom'}
assert next(row for row in rows if row[0] == 'friend')[1:] == ('备注', 'https://example.invalid/avatar')
db.executemany('INSERT INTO rcontact VALUES(?,?,?,?)', [(f'z{i:04}', 1, '', '好友') for i in range(2000)])
seen, cursor, requests = [], '', 0
while True:
    page = db.execute(sql, (cursor,)).fetchall()
    requests += 1
    accepted = page[:128]
    seen.extend(row[0] for row in accepted)
    if len(page) <= 128:
        break
    cursor = accepted[-1][0]
    if requests == 1:
        db.execute("INSERT INTO rcontact VALUES('a-new',1,'','新增')")
assert len(seen) == len(set(seen)) == 2004
assert 'z1999' in seen and 'a-new' not in seen
assert requests == 16
print('PASS production keyset SQL: membership, remark/avatar, exclusions, 2004 rows/16 bounded pages, '
      'insertion before cursor does not duplicate or skip existing later rows; not device timing')
