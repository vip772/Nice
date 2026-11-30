"""Execute verbatim SQL on the synthetic fixture, with typed/base64 text and BLOB cells."""
import base64
import sqlite3
import sys

lines = sys.stdin.read().splitlines()
sql, *arguments = [base64.b64decode(line).decode('utf-8') for line in lines]
with sqlite3.connect(sys.argv[1]) as database:
    for row in database.execute(sql, arguments):
        print('\t'.join('N' if value is None else
                        ('B' + base64.b64encode(value).decode('ascii')) if isinstance(value, bytes) else
                        'S' + base64.b64encode(str(value).encode('utf-8')).decode('ascii') for value in row))
