"""Actual adapter SQL on local SQLite; not Android/Binder execution."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import base64
import hashlib
import json
import re
import sqlite3
import tempfile
root = Path(__file__).resolve().parents[1]
source = (root / 'runtime/src/main/java/com/nice/mm/runtime/config/PaymentAmountStore.java').read_text()
sql = dict(re.findall(r'static final String (\w+) = "([^"\n]+)";', source))
sql.pop('NAME')
assert set(sql) == {'CREATE_CONFIG', 'CREATE_MARKERS', 'READ_CONFIG', 'WRITE_CONFIG', 'FIND', 'INSERT', 'CLEAR', 'CREATE_META', 'INIT_META', 'READ_META', 'COUNT_EVENT', 'RESET_META'}
def identity(number):
    return base64.urlsafe_b64encode(hashlib.sha256(str(number).encode()).digest()).decode().rstrip('=')
def record(path, key, amount, fail=False):
    with sqlite3.connect(path, timeout=10) as connection:
        connection.execute('BEGIN IMMEDIATE')
        row = connection.execute(sql['READ_CONFIG']).fetchone()
        config = json.loads(row[0]) if row else {'total': 125, 'other': 'preserved'}
        found = connection.execute(sql['FIND'], (key,)).fetchone() is not None
        if not found:
            config['total'] = (config['total'] + amount + 2**31) % 2**32 - 2**31
            connection.execute(sql['INSERT'], (key,))
            connection.execute(sql['COUNT_EVENT'])
            if fail:
                raise RuntimeError('injected before config update')
            connection.execute(sql['WRITE_CONFIG'], (json.dumps(config).encode(),))
        return not found, config['total']
with tempfile.TemporaryDirectory(prefix='nice-amount-') as directory:
    path = Path(directory) / 'amount.db'
    with sqlite3.connect(path) as connection:
        connection.execute(sql['CREATE_CONFIG'])
        connection.execute(sql['CREATE_MARKERS'])
        connection.execute(sql['CREATE_META'])
        connection.execute(sql['INIT_META'], ('epoch-one',))
    assert record(path, identity(0), 100) == (True, 225)
    assert record(path, identity(0), 999) == (False, 225)
    try:
        record(path, identity('rollback'), 500, fail=True)
        raise AssertionError('Fault not injected')
    except RuntimeError:
        pass
    with sqlite3.connect(path) as connection:
        assert json.loads(connection.execute(sql['READ_CONFIG']).fetchone()[0]) == {'total': 225, 'other': 'preserved'}
        assert connection.execute(sql['FIND'], (identity('rollback'),)).fetchone() is None
    for number in range(1, 1001):
        assert record(path, identity(number), 1)[0]
    with ThreadPoolExecutor(max_workers=8) as workers:
        results = list(workers.map(lambda _: record(path, identity('concurrent'), 77), range(16)))
    assert sum(added for added, _ in results) == 1
    with sqlite3.connect(path) as connection:
        assert json.loads(connection.execute(sql['READ_CONFIG']).fetchone()[0])['total'] == 1302
        assert connection.execute('SELECT COUNT(*) FROM amount_markers').fetchone()[0] == 1002
        plan = connection.execute('EXPLAIN QUERY PLAN ' + sql['FIND'], (identity(0),)).fetchall()
        assert any('SEARCH' in row[-1] and 'PRIMARY KEY' in row[-1] for row in plan), plan
    assert record(path, identity(0), 999) == (False, 1302)
    # Import/reset must atomically replace configuration and remove excluded markers.
    try:
        with sqlite3.connect(path) as connection:
            connection.execute('BEGIN IMMEDIATE')
            connection.execute(sql['WRITE_CONFIG'], (b'{"total":0}',))
            connection.execute(sql['CLEAR'])
            connection.execute(sql['RESET_META'], ('epoch-two',))
            raise RuntimeError('replacement interrupted')
    except RuntimeError:
        pass
    assert record(path, identity(0), 999) == (False, 1302)
    with sqlite3.connect(path) as connection:
        connection.execute(sql['WRITE_CONFIG'], (b'{"total":0}',))
        connection.execute(sql['CLEAR'])
        connection.execute(sql['RESET_META'], ('epoch-two',))
    assert record(path, identity(0), 7) == (True, 7)
    # Counter payload and shared event marker commit atomically. Representative JSON payload;
    # production counter arithmetic and ConfigCodec are independently exercised by Java checks.
    def counter(key, success, interrupt=False):
        with sqlite3.connect(path, timeout=10) as connection:
            connection.execute('BEGIN IMMEDIATE')
            config = json.loads(connection.execute(sql['READ_CONFIG']).fetchone()[0])
            if connection.execute(sql['FIND'], (key,)).fetchone() is not None:
                return False
            if success:
                for name in ('count', 'today'):
                    config[name] = (config.get(name, 0) + 1 + 2**31) % 2**32 - 2**31
            else:
                config['failed'] = config.get('failed', 0) + 1
            connection.execute(sql['INSERT'], (key,))
            connection.execute(sql['COUNT_EVENT'])
            if interrupt:
                raise RuntimeError('counter interrupted before payload')
            connection.execute(sql['WRITE_CONFIG'], (json.dumps(config).encode(),))
            return True
    succeeded, failed = identity('success:packet'), identity('failure:packet')
    assert counter(succeeded, True)
    # Simulate loss of the first acknowledgement; retry after closing/reopening connection.
    assert not counter(succeeded, True)
    assert counter(failed, False)
    try:
        counter(identity('counter-rollback'), True, True)
        raise AssertionError('counter rollback not injected')
    except RuntimeError:
        pass
    with sqlite3.connect(path) as connection:
        assert connection.execute(sql['FIND'], (identity('counter-rollback'),)).fetchone() is None
        values = json.loads(connection.execute(sql['READ_CONFIG']).fetchone()[0])
        assert values == {'total': 7, 'count': 1, 'today': 1, 'failed': 1}
    assert counter(identity('counter-rollback'), True)
    with ThreadPoolExecutor(max_workers=8) as workers:
        results = list(workers.map(lambda _: counter(identity('same-counter'), True), range(16)))
    assert sum(results) == 1
    with sqlite3.connect(path) as connection:
        values = json.loads(connection.execute(sql['READ_CONFIG']).fetchone()[0])
        assert values['count'] == 3 and values['today'] == 3 and values['failed'] == 1
    # Metadata capacity, known-v1 upgrade, reset epoch and rollback use the adapter SQL.
    with sqlite3.connect(path) as connection:
        token, count = connection.execute(sql['READ_META']).fetchone()
        assert token == 'epoch-two' and count == 5
    def guarded_counter(key, token):
        with sqlite3.connect(path) as connection:
            connection.execute('BEGIN IMMEDIATE')
            current, count = connection.execute(sql['READ_META']).fetchone()
            if current != token:
                raise RuntimeError('stale epoch')
            if connection.execute(sql['FIND'], (key,)).fetchone():
                return False
            if count >= 100000:
                raise RuntimeError('capacity')
            connection.execute(sql['INSERT'], (key,))
            connection.execute(sql['COUNT_EVENT'])
            return True
    before = path.read_bytes()
    for token in ('epoch-one', 'invalid'):
        try:
            guarded_counter(identity('late'), token)
            raise AssertionError('old epoch accepted')
        except RuntimeError:
            pass
    assert path.read_bytes() == before
    with sqlite3.connect(path) as connection:
        connection.execute('UPDATE payment_epoch SET events=100000 WHERE id=1')
    assert not guarded_counter(succeeded, 'epoch-two')  # Existing event still acknowledged at limit.
    before = path.read_bytes()
    try:
        guarded_counter(identity('capacity-new'), 'epoch-two')
        raise AssertionError('capacity not enforced')
    except RuntimeError:
        pass
    assert path.read_bytes() == before
    upgrade = Path(directory) / 'known-v1.db'
    with sqlite3.connect(upgrade) as connection:
        connection.execute(sql['CREATE_CONFIG'])
        connection.execute(sql['CREATE_MARKERS'])
        connection.execute(sql['INSERT'], (identity('old-amount'),))
        connection.execute(sql['WRITE_CONFIG'], (b'{"total":42}',))
    with sqlite3.connect(upgrade) as connection:
        connection.execute('BEGIN IMMEDIATE')
        connection.execute(sql['READ_CONFIG'] + ' LIMIT 0')
        connection.execute(sql['FIND'] + ' LIMIT 0', ('',))
        connection.execute(sql['CREATE_META'])
        connection.execute(sql['INIT_META'], ('upgrade-token',))
    with sqlite3.connect(upgrade) as connection:
        assert connection.execute(sql['READ_META']).fetchone() == ('upgrade-token', 1)
        assert connection.execute(sql['READ_CONFIG']).fetchone()[0] == b'{"total":42}'
    # Open probes from the adapter must reject unknown v1 layouts without changing bytes.
    for number, statements in enumerate((
            ('CREATE TABLE amount_state(id INTEGER PRIMARY KEY, opaque BLOB)',),
            (sql['CREATE_CONFIG'],),
            ('CREATE TABLE configuration(id INTEGER PRIMARY KEY, wrong BLOB)', sql['CREATE_MARKERS']))):
        incompatible = Path(directory) / f'incompatible-{number}.db'
        with sqlite3.connect(incompatible) as connection:
            for statement in statements:
                connection.execute(statement)
        original = incompatible.read_bytes()
        try:
            with sqlite3.connect(incompatible) as connection:
                connection.execute(sql['READ_CONFIG'] + ' LIMIT 0')
                connection.execute(sql['FIND'] + ' LIMIT 0', ('',))
            raise AssertionError('Incompatible database accepted')
        except sqlite3.OperationalError:
            pass
        assert incompatible.read_bytes() == original
print('PASS: adapter SQL atomic config/marker rollback, reopen/idempotence, 1002 markers, concurrent duplicate serialization, indexed lookup, reset/import rollback and incompatible-layout rejection preserving original bytes')
print('Local SQLite uses representative payload bytes; actual ConfigCodec is covered by Java checks; Android/Binder remains pending.')
print('PASS: counter event lost-reply/reopen deduplication, separate success/failure markers, atomic rollback and concurrent duplicate commit; SQL model, not actual Android adapter execution')

print('PASS: epoch rejects stale requests, metadata count/capacity, duplicate confirmation at limit and known-v1 metadata migration preserving payload; local SQL model')
