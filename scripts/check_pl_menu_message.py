"""Replay the stored value and SQL from production; use a verified current SDK classpath."""
import argparse
import sqlite3
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JDK = Path('/usr/lib/jvm/java-17-openjdk-arm64/bin')
PREFIX = 'com.tencent.mm'
FIXTURES = {
    'com/tencent/mm/storage/e9.java': f'package {PREFIX}.storage; public class e9 {{ '
        'public long field_msgId,field_msgSvrId,field_createTime; public String field_talker; }',
    'com/tencent/mm/ui/chatting/viewitems/ps.java': f'''package {PREFIX}.ui.chatting.viewitems;
        import {PREFIX}.storage.e9;
        public class ps {{ private final e9 message; public ps(e9 value) {{ message=value; }} public e9 c() {{ return message; }} }}''',
    'lp0/a.java': 'package lp0; public interface a {}',
    'tn3/c4.java': 'package tn3; public interface c4 extends lp0.a {}',
    'com/tencent/mm/plugin/messenger/foundation/h2.java': f'''package {PREFIX}.plugin.messenger.foundation;
        import {PREFIX}.storage.f9;
        public final class h2 implements tn3.c4 {{ private final f9 store; public h2(f9 store) {{ this.store=store; }} public f9 lj() {{ return store; }} }}''',
    'gp0/b0.java': 'package gp0; public final class b0 { public qf5.k0 f; public b0(qf5.k0 db) { f=db; } }',
    'gp0/j1.java': 'package gp0; public final class j1 { public static j1 m; public b0 d; public static tn3.c4 service; '
        'public static b0 x() { return m == null ? null : m.d; } '
        'public static lp0.a v(Class<?> type) { return type.isInstance(service)?service:null; }}',
}


def replay(full, basic):
    chat, time = 'fixture@chatroom', 1780000000000
    with sqlite3.connect(':memory:') as db:
        db.execute('CREATE TABLE message_1(msgId INTEGER,msgSvrId INTEGER,type INTEGER,status INTEGER,isSend INTEGER,'
                   'createTime INTEGER,talker TEXT,content TEXT,imgPath TEXT,reserved TEXT,transContent TEXT,flag INTEGER,msgSource TEXT,lvBuffer BLOB)')
        db.execute('CREATE TABLE message(msgId INTEGER,msgSvrId INTEGER,type INTEGER,isSend INTEGER,createTime INTEGER,talker TEXT,content TEXT)')
        db.execute('INSERT INTO message VALUES(71,1,1,0,?,?,?)', (time, chat, 'base body'))
        db.execute('INSERT INTO message_1 VALUES(71,912,1,4,0,?,?,?,?,?,?,7,?,?)',
                   (time, 'not selected', 'other', '', '', '', '', b''))
        db.execute('INSERT INTO message_1 VALUES(71,511,1,4,0,?,?,?,?,?,?,7,?,?)',
                   (time, chat, 'initial', 'rel-img', 'extra', 'translated', 'source', b'source blob'))
        get = lambda: db.execute(full, (71, chat)).fetchone()
        assert get() == (71, 511, 1, 4, 0, time, chat, 'initial', 'rel-img', 'extra', 'translated', 7,
                         'source', b'source blob', 1)
        assert db.execute(full, (722, chat)).fetchone() is None
        assert db.execute(basic, (71, chat)).fetchone() == (71, 1, 1, 0, 0, time, chat, 'base body', None,
                                                           None, None, 0, None, None, 1)
        update = 'UPDATE message_1 SET content=?,imgPath=?,reserved=?,transContent=?,msgSource=?,lvBuffer=? WHERE talker=?'
        db.execute(update, ('a' * 98304, '', '', '', '', b's' * 32768, chat))
        assert get()[-1] == 1 and len(get()[7]) == 98304 and len(get()[13]) == 32768
        for over in [
            ('a' * 98305, '', '', '', '', b''),
            ('中' * 32769, '', '', '', '', b''),
            ('a', '', '', '', '', b's' * 32769),
            ('a', '', '', '', 'b' * 32769, b''),
            ('a' * 98304, '', 'b', '', '', b's' * 32768),
        ]:
            db.execute(update, (*over, chat))
            result = get()
            assert result[-1] == 0 and all(result[index] is None for index in (7, 8, 9, 10, 12, 13))
    print(f'PASS SQLite {sqlite3.sqlite_version} replay: bound ID/chat, missing columns, exact/over encoded bytes and no refused payload projection')


def replay_quote(work):
    chat, time = 'fixture@chatroom', 1780000000000
    def query(kind):
        return (work / f'quote-{kind}.sql').read_text()
    with sqlite3.connect(':memory:') as db:
        db.execute('CREATE TABLE message_1(msgId INTEGER PRIMARY KEY,msgSvrId INTEGER,type INTEGER,isSend INTEGER, '
                   'createTime INTEGER,talker TEXT,content TEXT)')
        db.execute('CREATE TABLE not_a_message_copy(name TEXT)')
        insert = 'INSERT INTO message_1 VALUES(?,?,?,?,?,?,?)'
        db.executemany(insert, [(1,991,1,0,time,chat,'exact quote'), (2,991,1,1,time+1,'another','global')])
        assert db.execute(query('tables')).fetchall() == [('message_1',)]
        assert db.execute(query('scoped'), (991, chat)).fetchone()[:2] == (1, 991)
        assert db.execute(query('global'), (991,)).fetchone()[:2] == (2, 991)
        timed = (chat, time-120000, time+120000, chat)
        assert db.execute(query('timed'), timed).fetchall() == [(1,991,1,0,time,chat,'exact quote',1)]
        for i in range(3, 9):
            db.execute(insert, (i, i, 1, 0, time+i, chat, 'a' * 87000))
        assert len(db.execute(query('timed'), timed).fetchall()) == 7
        assert all(row[-1] == 1 for row in db.execute(query('recent'), (chat,chat)))
        db.execute('UPDATE message_1 SET content=? WHERE msgId=8', ('b' * 90000,))
        assert all(row[-2:] == (None, 0) for row in db.execute(query('timed'), timed))
        db.execute('DELETE FROM message_1 WHERE msgId>2')
        db.execute('UPDATE message_1 SET content=? WHERE msgId=1', ('中' * 32769,))
        assert db.execute(query('scoped'), (991,chat)).fetchone()[-2:] == (None,0)
        db.execute('DELETE FROM message_1')
        db.executemany(insert, ((i,i,1,0,time+i,chat,'ok') for i in range(1, 202)))
        assert [row[0] for row in db.execute(query('timed'), timed)] == list(range(1,201))
        assert [row[0] for row in db.execute(query('recent'), (chat,chat))] == list(range(201,1,-1))
    print('PASS captured quote SQL: bounded table discovery, scoped/global ID, timed/recent ordering, row and aggregate payload refusal')


def run_menus(work, fixtures, classpath, modern=False):
    required = fixtures / 'com/nice/mm/runtime/QuickSettingsChecks.class'
    if not required.is_file():
        raise ValueError('menu fixture input must be the quick-menu JVM compilation output')
    sources = dict(FIXTURES)
    name = 'com/tencent/mm/storage/e9.java'
    sources[name] = sources[name].replace('public String field_talker;', 'public String field_talker,field_content;')
    sources.update({
        'android/view/Menu.java': "package android.view; public interface Menu { MenuItem add(int g,int id,int o,CharSequence label); MenuItem findItem(int id); }",
        'android/view/MenuItem.java': """package android.view; import android.graphics.drawable.Drawable;
            public interface MenuItem { int getItemId();int getGroupId();CharSequence getTitle();Drawable getIcon();MenuItem setIcon(Drawable value); }""",
        'kj5/i4.java': """package kj5; import android.view.*; import android.graphics.drawable.Drawable;
            public final class i4 implements Menu {
                public final java.util.List<MenuItem> d=new java.util.ArrayList<>();
                public MenuItem findItem(int id) { return d.stream().filter(i->i.getItemId()==id).findFirst().orElse(null); }
                public MenuItem add(int group,int id,int order,CharSequence title) {
                    var item=new MenuItem() { private Drawable icon;
                        public int getItemId(){return id;} public int getGroupId(){return group;}
                        public CharSequence getTitle(){return title;} public Drawable getIcon(){return icon;}
                        public MenuItem setIcon(Drawable value){icon=value;return this;} };
                    d.add(item);return item;
                }
            }""",
        'com/tencent/mm/ui/chatting/viewitems/o0.java': f"""package {PREFIX}.ui.chatting.viewitems;
            public final class o0 {{ public void a(kj5.i4 model, android.view.View row, android.view.ContextMenu.ContextMenuInfo info) {{
                model.add(127,7,0,"native"); }} }}""",
        'com/tencent/mm/ui/chatting/viewitems/r0.java': f"""package {PREFIX}.ui.chatting.viewitems;
            public final class r0 {{ public int calls; public void onMMMenuItemSelected(android.view.MenuItem row,int index) {{ calls++; }} }}""",
        'b41/u1.java': 'package b41; public final class u1 { public static String l(String room,String person){return person;} }',
    })
    plugin = ROOT / 'scripts/fixtures/plugin'
    for name in ('com/tencent/mm/storage/f9.java', 'qf5/k0.java', 'com/nice/mm/runtime/host/HostEnvironment.java'):
        sources[name] = (plugin/name).read_text()
    sources['PlMessageMenuChecks.java'] = (ROOT/'scripts/fixtures/pl-menu-message/PlMessageMenuChecks.java').read_text()
    generated = []
    for name, source in sources.items():
        if modern and not name.startswith('android/'):
            from plugin_profile_fixtures import modern_abi
            name,source = modern_abi(name,source)
        f = work / 'fixture-source' / name
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(source)
        generated.append(f)
    # Quick-menu tests provide a directory double; this chain must exercise the real account-bound reader.
    package = Path('com/nice/mm/runtime/host')
    production = next(Path(entry) / package for entry in classpath.split(':')
                      if (Path(entry) / package / 'HostDirectory.class').is_file())
    directory = work / package
    directory.mkdir(parents=True, exist_ok=True)
    for value in production.glob('HostDirectory*.class'):
        (directory / value.name).write_bytes(value.read_bytes())
    cp = ':'.join((str(work), str(fixtures), classpath))
    subprocess.run([str(JDK/'javac'), '--release', '17', '-cp', cp, '-d', str(work), *map(str, generated)],
                   check=True, timeout=45)
    subprocess.run([str(JDK/'java'), '-Xmx160m', f'-Dnice.install.files={work / "private"}',
                    f'-Dnice.install.source={ROOT / "scripts/check_custom_balance.py"}',
                    '-cp', cp, 'com.nice.mm.runtime.PlMessageMenuChecks', str(work/'scripts')], check=True, timeout=45)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--classpath', type=Path, required=True, help='verified SDK classpath text from current worktree')
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--menu-fixtures', type=Path, help='also run runtime/menu checks using compiled quick-menu platform doubles')
    args = parser.parse_args()
    work = args.work.resolve()
    work.mkdir(parents=True, exist_ok=True)
    cp = str(work) + ':' + args.classpath.read_text().strip()
    gen = []
    for name, source in FIXTURES.items():
        f = work / 'fixture-source' / name
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(source)
        gen.append(f)
    plugin = ROOT / 'scripts/fixtures/plugin'
    gen += [plugin / name for name in ('android/os/Looper.java', 'android/view/View.java',
                                      'com/tencent/mm/storage/f9.java', 'qf5/k0.java')]
    gen.append(ROOT / 'scripts/fixtures/pl-menu-message/PlMenuMessageReaderChecks.java')
    subprocess.run([str(JDK/'javac'), '--release', '17', '-cp', cp, '-d', str(work), *map(str, gen)], check=True, timeout=45)
    full, basic = work/'query-full.sql', work/'query-basic.sql'
    subprocess.run([str(JDK/'java'), '-Xmx128m', '-cp', cp, 'com.nice.mm.runtime.plugin.PlMenuMessageReaderChecks',
                    str(full), str(basic)], check=True, timeout=45)
    replay(full.read_text(), basic.read_text())
    replay_quote(work)
    if args.menu_fixtures:
        run_menus(work/'menu-chain', args.menu_fixtures.resolve(), args.classpath.read_text().strip())


if __name__ == '__main__':
    main()
