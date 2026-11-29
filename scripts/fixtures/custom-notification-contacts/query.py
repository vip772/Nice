"""SQLite bridge for the JVM host double; SQL is executed verbatim with bound args."""
import base64
import sqlite3
import sys

with sqlite3.connect(sys.argv[1]) as connection:
    rows = connection.execute(sys.argv[2], sys.argv[3:])
    for row in rows:
        print('\t'.join('~' if value is None else base64.b64encode(
            (value if isinstance(value, bytes) else str(value).encode('utf-8'))
        ).decode('ascii') for value in row))
