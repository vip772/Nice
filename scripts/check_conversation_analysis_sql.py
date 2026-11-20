"""Execute the production analysis SQL against synthetic SQLite data."""
import json
from pathlib import Path
import re
import sqlite3

root = Path(__file__).resolve().parents[1]
source = (root / 'runtime/src/main/java/com/nice/mm/runtime/host/HostDirectory.java').read_text()

def query(method, **bindings):
    body = source[source.index(' ' + method + '('):]
    declarations = re.findall(r'String (sender|sql) = (.*?);', body, re.S)
    variables = dict(bindings)
    for name, expression in declarations:
        variables[name] = ''.join(json.loads(token) if token.startswith('"') else str(variables[token])
                                   for token in re.findall(r'"(?:[^"\\]|\\.)*"|\w+', expression))
        if name == 'sql':
            return variables[name]
    raise AssertionError(method)

with sqlite3.connect(':memory:') as db:
    db.executescript('''
        CREATE TABLE message(talker TEXT, type INTEGER, createTime INTEGER, isSend INTEGER, content TEXT);
        CREATE TABLE rcontact(username TEXT, conRemark TEXT, nickname TEXT);
        CREATE TABLE chatroom(chatroomname TEXT);
    ''')
    group = 'test@chatroom'
    db.executemany('INSERT INTO message VALUES (?, ?, ?, ?, ?)', [
        (group, 1, 100, 0, 'alice:\n早安'), (group, 1, 110, 0, 'alice:\n再聊'),
        (group, 3, 115, 0, 'bob:\n图片'), (group, 1, 120, 1, '我方文本'),
        (group, 10000, 125, 0, 'system:\n系统'), (group, 1, 200, 0, 'bob:\n界外'),
        ('other@chatroom', 1, 115, 0, 'outside:\n其他群'),
    ])
    db.executemany('INSERT INTO rcontact VALUES (?, ?, ?)', [(group, '群备注', '群原名'), ('friend', '', '好友')])
    db.execute('INSERT INTO chatroom VALUES (?)', [group])
    summary = db.execute(query('analysisSummary'), (group, 'self', 'self', group, 100, 125)).fetchone()
    assert summary[:3] == (6, 4, 3), summary
    assert db.execute(query('analysisSummary'), (group, 'self', 'self', group, 130, 140)).fetchone()[:3] == (6, 0, 0)
    ranking = db.execute(query('analysisRanking'), ('self', group, 100, 125)).fetchall()
    assert ranking[0] == ('alice', 2) and dict(ranking) == {'alice': 2, 'bob': 1, 'self': 1}, ranking
    sample = db.execute(query('analysisMessages', limit=2), (group, 100, 125)).fetchall()
    assert [row[0] for row in sample] == ['我方文本', 'alice:\n再聊'], sample
    assert db.execute(query('analysisGroups', maximum=200)).fetchall() == [(group, '群备注')]

with sqlite3.connect(':memory:') as db:
    db.executescript('''
        CREATE TABLE rcontact(username TEXT, conRemark TEXT, nickname TEXT, verifyFlag INTEGER, type INTEGER, encryptUsername TEXT);
        CREATE TABLE userinfo(id INTEGER, value TEXT);
        INSERT INTO userinfo VALUES (2, 'self');
    ''')
    rows = [
        ('friend', '好友备注', '好友昵称', 0, 1, 'encrypted'),
        ('self', '', '本人', 0, 1, ''),
        ('ghXliteral', '', '普通好友', 0, 1, 'encrypted'),
        ('notfriend', '', '未添加', 0, 0, 'encrypted'),
        ('blocked', '', '黑名单', 0, 9, 'encrypted'),
        ('deleted', '', '删除', 0, 33, 'encrypted'),
        ('official', '', '认证号', 8, 1, 'encrypted'),
        ('gh_service', '', '公众号', 0, 1, 'encrypted'),
        ('notready', '', '无好友身份', 0, 1, ''),
        ('room@chatroom', '', '群聊', 0, 1, 'encrypted'),
        ('room@im.chatroom', '', '企微群', 0, 1, 'encrypted'),
        ('weixin', '', '系统号', 0, 1, 'encrypted'),
        ('filehelper', '', '文件助手', 0, 1, 'encrypted'),
    ]
    db.executemany('INSERT INTO rcontact VALUES (?,?,?,?,?,?)', rows)
    found = db.execute(query('analysisFriends', maximum=200)).fetchall()
    assert found == [('friend', '好友备注'), ('ghXliteral', '普通好友'), ('self', '本人')], found
    db.executemany('INSERT INTO rcontact VALUES (?,?,?,?,?,?)', [(f'user{i:03}', '', f'好友{i}', 0, 1, 'encrypted') for i in range(250)])
    limited = db.execute(query('analysisFriends', maximum=200)).fetchall()
    assert len(limited) == 200 and len({row[0] for row in limited}) == 200
    assert all(row[0] not in {'blocked', 'deleted', 'official', 'weixin', 'filehelper', 'gh_service'} for row in limited)
print('PASS 截图好友生产SQL：有效好友／备注／本人保留，非好友、黑名单、已删、系统号、公众号与群聊排除，200行硬上限')

production = root / 'runtime/src/main/java/com/nice/mm/runtime/host/conversationanalysis'
report = (production / 'ConversationAnalysisReportDialog.kt').read_text()
for removed in ('高频语义特征', '聊天作息图鉴', '情绪指纹探测', '废话程度鉴定', '多维属性探测', '全天活跃频次', '内容载体偏好'):
    assert removed not in report, removed
print('PASS 群聊汇总、排行、文本采样、截图群聊查询使用生产 SQL，报告移除七项')
