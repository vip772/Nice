import base64
import sqlite3
import sys

path = sys.argv[1]
connection = sqlite3.connect(path, timeout=10, isolation_level=None)

def encode(value):
    if value is None:
        return 'N'
    if isinstance(value, bytes):
        return 'B:' + base64.b64encode(value).decode('ascii')
    if isinstance(value, int):
        return 'I:' + str(value)
    if isinstance(value, float):
        return 'F:' + repr(value)
    return 'T:' + base64.b64encode(str(value).encode('utf-8')).decode('ascii')

def decode(value):
    return base64.b64decode(value).decode('utf-8')

for line in sys.stdin:
    try:
        fields = line.rstrip('\n').split('\t')
        op = fields[0]
        if op == 'X':
            print('OK', flush=True)
            break
        if op == 'B':
            connection.execute('BEGIN IMMEDIATE')
            print('OK', flush=True)
        elif op == 'C':
            connection.execute('COMMIT')
            print('OK', flush=True)
        elif op == 'R':
            connection.execute('ROLLBACK')
            print('OK', flush=True)
        elif op in ('E', 'Q'):
            sql = decode(fields[1])
            count = int(fields[2])
            args = [decode(item) for item in fields[3:3 + count]]
            cursor = connection.execute(sql, args)
            if op == 'E':
                print('OK', flush=True)
            else:
                print('ROWS', flush=True)
                for row in cursor.fetchall():
                    print('ROW\t' + '\t'.join(encode(cell) for cell in row), flush=True)
                print('END', flush=True)
        else:
            raise ValueError('unknown operation')
    except Exception as error:
        message = base64.b64encode(str(error).encode('utf-8')).decode('ascii')
        print('ERR\t' + message, flush=True)
connection.close()
