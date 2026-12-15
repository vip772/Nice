"""Production HostDirectory on two exact reflection shapes and synthetic SQLite.

No SDK rebuild, APK build/install, ART or user database. The SQL bridge and contact
dataset are shared with the existing notification-directory regression.
"""
from pathlib import Path
import subprocess
import tempfile

from check_custom_notification_contacts import ANDROID_DOUBLES, create_database

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / 'scripts/fixtures/directory8080'
CONTACTS = ROOT / 'scripts/fixtures/custom-notification-contacts'


def main():
    with tempfile.TemporaryDirectory(prefix='nice-directory8080-') as temporary:
        work = Path(temporary)
        database = work / 'directory.sqlite'
        create_database(database)
        import sqlite3
        with sqlite3.connect(database) as db:
            db.executescript("""INSERT INTO userinfo VALUES(42,'SelfAlias');
                CREATE TABLE rconversation(username TEXT PRIMARY KEY,unReadCount INTEGER);
                INSERT INTO rconversation VALUES('friend',3),('wxid_hchat_group_ignore',10);
                CREATE TABLE message(msgId INTEGER PRIMARY KEY,content TEXT,type INTEGER,
                    createTime INTEGER,isSend INTEGER,talker TEXT);
                INSERT INTO message VALUES(1,'hello',1,1000,1,'room@chatroom'),
                    (2,'member0001:'||char(10)||'hi',1,2000,0,'room@chatroom');""")
        sources = list((ROOT / 'core/src/main/java').rglob('*.java'))
        for name in ('ContactDirectoryProtocol.java', 'EmojiChoiceProtocol.java'):
            sources.append(ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config' / name)
        for name in ('HostDirectory.java', 'RoomMemberNames.java'):
            sources.append(ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host' / name)
        sources.append(CONTACTS / 'gp0/j1.java')
        platform = {name: ANDROID_DOUBLES[name] for name in (
            'android/database/Cursor.java', 'android/database/SQLException.java',
            'com/nice/mm/runtime/host/HostEnvironment.java', 'b41/u1.java')}
        for name, content in platform.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
            sources.append(path)
        sources.extend(sorted(FIXTURES.rglob('*.java')))
        subprocess.run(['javac', '--release', '17', '-d', str(work), *map(str, sources)],
                       cwd=work, check=True, timeout=60)
        subprocess.run(['java', '-ea', '-Xmx256m',
                        f'-Dcontacts.query={CONTACTS / "query.py"}', f'-Dcontacts.database={database}',
                        '-cp', str(work), 'com.nice.mm.runtime.host.Directory8080Checks'],
                       cwd=work, check=True, timeout=120)
    print('BOUNDARY: production Java directory; explicit 8078/8080 reflection doubles and synthetic SQLite; '
          'not ART, actual account timing, WCDB execution, consumer feature or device acceptance.')


if __name__ == '__main__':
    main()
