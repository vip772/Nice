"""Execute the production page SQL with overlapping friend/group fixtures."""
from pathlib import Path
import re
import sqlite3
root = Path(__file__).resolve().parents[1]
source = (root / 'runtime/src/main/java/com/nice/mm/runtime/host/HostDirectory.java').read_text()
block = source.split('String sql = ', 1)[1].split(';', 1)[0]
sql = ''.join(re.findall(r'"([^"]*)"', block))
db = sqlite3.connect(':memory:')
db.executescript('CREATE TABLE rcontact(username TEXT,type INTEGER,conRemark TEXT,nickname TEXT); CREATE TABLE chatroom(chatroomname TEXT); CREATE TABLE img_flag(username TEXT,reserved1 TEXT,reserved2 TEXT);')
db.executemany('INSERT INTO rcontact VALUES(?,?,?,?)', [('friend',1,'备注','昵称'),('enterprise@openim',1,'','企业好友'),('one@chatroom',0,'','群'),('two@im.chatroom',1,'','企业群'),('gh_service',1,'','公众号'),('stranger',0,'','陌生人')])
db.execute("INSERT INTO chatroom VALUES('one@chatroom')")
db.execute("INSERT INTO img_flag VALUES('friend','https://example.invalid/avatar','')")
rows = db.execute(sql, ('0',)).fetchall()
assert {row[0] for row in rows} == {'friend','enterprise@openim','one@chatroom','two@im.chatroom'}
assert next(row for row in rows if row[0]=='friend')[1:] == ('备注','https://example.invalid/avatar')
assert db.execute(sql, ('20',)).fetchall() == []
print('PASS production SQL: friend/group overlap, enterprise friend, remark, avatar join, exclusion, pagination')
