"""Execute the strictly extracted production conversation-preview WHERE in in-memory SQLite.

The condition and binding expressions come from EditMessageRepository, not a second model
of its intended SQL. SQLite here validates SQL predicate behavior, not Android/WCDB/ART.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import sqlite3

ROOT = Path(__file__).resolve().parents[1]
DEFAULT = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageRepository.kt'


def extract(source):
    text = source.read_text()
    start = text.index('private fun syncConversationPreview(')
    end = text.index('\n    private fun ', start + 1)
    method = text[start:end]
    match = re.search(
        r'database\.update\("rconversation",\s*values,\s*'
        r'(?P<where>(?:"(?:[^"\\]|\\.)*"\s*(?:\+\s*)?)+),\s*'
        r'arrayOf\((?P<args>.*?)\)\)', method, re.S)
    assert match, 'Cannot strictly extract production preview UPDATE; review changed syntax'
    expression = match.group('where')
    literals = re.findall(r'"(?:[^"\\]|\\.)*"', expression)
    residue = re.sub(r'"(?:[^"\\]|\\.)*"', '', expression)
    assert re.fullmatch(r'[\s+]*', residue), 'Unreviewed dynamic SQL expression'
    condition = ''.join(json.loads(value) for value in literals)
    assert set(re.findall(r'\$[A-Za-z_][A-Za-z0-9_]*', condition)) <= {'$table'}, 'Unexpected SQL interpolation'
    condition = condition.replace('$table', 'message_current')
    arguments = [value.strip() for value in match.group('args').split(',')]
    allowed = {'message.talker', 'message.msgId.toString()', 'message.content', 'content'}
    assert set(arguments) <= allowed, 'Unreviewed production preview binding expression'
    assert condition.count('?') == len(arguments), 'Production bind count does not match extracted predicate'
    return text, condition, arguments


def run(source):
    text, condition, expressions = extract(source)
    cases = []
    with sqlite3.connect(':memory:') as database:
        database.executescript('''
            CREATE TABLE message_current(msgId INTEGER PRIMARY KEY,talker TEXT,content TEXT,createTime INTEGER);
            CREATE TABLE rconversation(username TEXT PRIMARY KEY,content TEXT,msgType TEXT,isSend INTEGER,digest TEXT,conversationTime INTEGER);
        ''')
        for name, newer, preview, expected in [
            ('latest-old-preview', None, 'old', 1),
            ('already-native-updated-preview', None, 'new', 1),
            ('foreign-preview-content', None, 'host-other', 0),
            ('newer-distinct-message', (12, 'incoming', 101), 'incoming', 0),
            ('same-content-same-time-newer-id', (12, 'old', 100), 'old', 0),
            ('larger-time-smaller-id', (9, 'old', 101), 'old', 0),
            ('older-time-larger-id', (12, 'historical', 99), 'old', 1),
        ]:
            database.execute('DELETE FROM message_current')
            database.execute('DELETE FROM rconversation')
            database.execute('INSERT INTO message_current VALUES(?,?,?,?)', (11, 'room', 'new', 100))
            if newer:
                database.execute('INSERT INTO message_current VALUES(?,?,?,?)', (newer[0], 'room', newer[1], newer[2]))
            # Foreign conversation always remains untouched, even when its local id is higher.
            database.execute('INSERT INTO message_current VALUES(?,?,?,?)', (1000, 'other', 'foreign', 999))
            database.execute('INSERT INTO rconversation VALUES(?,?,?,?,?,?)', ('room', preview, '1', 1, preview, 100))
            database.execute('INSERT INTO rconversation VALUES(?,?,?,?,?,?)', ('other', 'foreign', '1', 0, 'foreign', 999))
            mapping = {'message.talker': 'room', 'message.msgId.toString()': '11', 'message.content': 'old', 'content': 'new'}
            bindings = [mapping[expression] for expression in expressions]
            # SQL WHERE is exactly extracted above; SET is an ordinary parameterized test fixture.
            result = database.execute('UPDATE rconversation SET content=?,digest=? WHERE ' + condition,
                                      ['new', 'new', *bindings])
            assert result.rowcount == expected, f'{name}: affected={result.rowcount}, expected={expected}'
            current = database.execute('SELECT content FROM rconversation WHERE username=?', ('room',)).fetchone()[0]
            assert current == ('new' if expected else preview), name + ': unrelated preview overwritten'
            assert database.execute('SELECT content FROM rconversation WHERE username=?', ('other',)).fetchone()[0] == 'foreign'
            cases.append({'case': name, 'affected': result.rowcount, 'passed': True})
    return {'source': str(source.relative_to(ROOT)) if source.is_relative_to(ROOT) else str(source),
            'sha256': hashlib.sha256(text.encode()).hexdigest(), 'extracted_where': condition,
            'production_bindings': expressions, 'cases': cases,
            'boundary': 'Python in-memory SQLite only; not WCDB, Android transaction, ART, UI or performance acceptance'}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=DEFAULT)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    result = run(args.source.resolve())
    rendered = json.dumps(result, ensure_ascii=False, indent=2) + '\n'
    if args.output:
        args.output.write_text(rendered)
    print(rendered, end='')
    print('PASS extracted production preview SQL:', len(result['cases']), 'SQLite cases; not WCDB/ART')
