"""Execute production forward SQL against SQLite; schema fixtures contain no user data."""
from pathlib import Path
import re
import sqlite3
import subprocess

root = Path(__file__).resolve().parents[1]
relative = 'runtime/src/main/java/com/nice/mm/runtime/host/forward/ForwardContacts.kt'
current = (root / relative).read_text()
baseline = subprocess.check_output(['git', 'show', '7bf094f:' + relative], cwd=root, text=True)
legacy_contact = re.search(r'val sql = "([^"\n]+)"', baseline).group(1)
legacy_labels = re.search(r'host.query\("([^"\n]+ContactLabel[^"\n]+)"', baseline).group(1)
block = current.split('val sql = ', 1)[1].split('var after = ', 1)[0]
contact_template = ''.join(re.findall(r'"([^"\n]*)"', block))
labels = re.search(r'"(SELECT [^"\n]+ FROM ContactLabel [^"\n]+)"', current).group(1)

connection = sqlite3.connect(':memory:')
connection.executescript('''
    CREATE TABLE rcontact(username TEXT PRIMARY KEY, conRemark TEXT, nickname TEXT, type INTEGER, contactLabelIds TEXT);
    CREATE TABLE chatroom(chatroomname TEXT);
    CREATE TABLE img_flag(username TEXT PRIMARY KEY, reserved1 TEXT, reserved2 TEXT);
    CREATE TABLE ContactLabel(labelID INTEGER PRIMARY KEY, labelName TEXT, isTemporary INTEGER);
''')
connection.executemany('INSERT INTO rcontact VALUES(?,?,?,?,?)', [
    ('friend', '备注', '昵称', 1, '1'), ('enterprise@openim', '', '企业好友', 1, ''),
    ('room@chatroom', '', '普通群', 0, ''), ('work@im.chatroom', '', '企业群', 1, ''),
    ('gh_service', '', '公众号', 1, ''), ('weixin', '', '系统', 1, ''), ('stranger', '', '陌生人', 0, ''),
    ('filehelper', '', '文件传输助手', 1, '')
])
connection.execute("INSERT INTO chatroom VALUES('room@chatroom')")
connection.executemany('INSERT INTO ContactLabel VALUES(?,?,?)', [(1, '家人', 0), (2, '临时', 1)])
ordinary_sql = contact_template.replace('$labelColumn', "''")
labeled_sql = contact_template.replace('$labelColumn', 'substr(contactLabelIds,1,4097)')
rows = connection.execute(ordinary_sql, ('',)).fetchall()
assert {row[0] for row in rows} == {'friend', 'enterprise@openim', 'room@chatroom', 'work@im.chatroom', 'filehelper'}
assert next(row for row in rows if row[0] == 'friend')[1] == '备注'
assert connection.execute(labels).fetchall() == [(1, '家人')]
assert next(row for row in connection.execute(labeled_sql, ('',)) if row[0] == 'friend')[2] == '1'
connection.executemany('INSERT INTO rcontact VALUES(?,?,?,?,?)', [(f'z{index:05d}', '', '好友', 1, '') for index in range(5000)])
assert len(connection.execute(legacy_contact).fetchall()) == 4097, 'Prior loader reaches its hard 4096-row failure'
seen, after, pages = [], '', 0
while True:
    page = connection.execute(ordinary_sql, (after,)).fetchall()
    assert len(page) <= 128
    pages += 1
    seen.extend(row[0] for row in page)
    if len(page) < 128:
        break
    after = page[-1][0]
assert len(seen) == len(set(seen)) == 5005 and pages == 40
connection.execute('DROP TABLE ContactLabel')
try:
    connection.execute(legacy_labels).fetchall()
    raise AssertionError('Prior ordinary loader should fail before its contact query')
except sqlite3.OperationalError:
    pass
assert connection.execute(ordinary_sql, ('',)).fetchall(), 'Ordinary picker works without label storage'
print('PASS production SQL: membership, remark/groups, official/system exclusions, permanent labels, 5005 rows/40 pages; legacy 4096 and missing-label failures reproduced')
print('BOUNDARY SQLite schema fixtures; no live account/database or device timing')
avatar_block = current.split('val sql = "SELECT username,substr(CASE WHEN reserved1', 1)[1].split('host.query', 1)[0]
avatar_sql = 'SELECT username,substr(CASE WHEN reserved1' + avatar_block.split('"', 1)[0] + ' FROM img_flag WHERE username IN (?,?) LIMIT 128'
connection.executemany('INSERT INTO img_flag VALUES(?,?,?)', [('friend', 'https://example.invalid/primary', 'https://example.invalid/secondary'), ('room@chatroom', '', 'https://example.invalid/group')])
assert connection.execute(avatar_sql, ('friend', 'room@chatroom')).fetchall() == [('friend', 'https://example.invalid/primary'), ('room@chatroom', 'https://example.invalid/group')]
connection.execute('DROP TABLE img_flag')
assert connection.execute(ordinary_sql, ('',)).fetchall(), 'Optional image storage isolated from contact membership'
print('PASS avatar SQL: primary/secondary URL choice, parameterized identity lookup and missing-avatar table isolation')
