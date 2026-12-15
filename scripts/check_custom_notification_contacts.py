"""Independent notification directory regression; no Gradle, APK or phone.

Runs production HostDirectory SQL in local SQLite through 3180/3220-shaped JVM
host doubles, then real host pages, ResultReceiver codec, controller and disk cache.
The member pager helpers are extracted unchanged from the Compose source; Compose
layout/wiring is guarded statically, never represented as a rendered-device test.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import sqlite3
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / 'scripts/fixtures/custom-notification-contacts'
MODERN = ROOT / 'scripts/fixtures/directory8080'
LIBS = Path('/tmp/pl-kotlin-libs')

ANDROID_DOUBLES = {
    'android/database/Cursor.java': '''package android.database;
public interface Cursor extends AutoCloseable {
 int FIELD_TYPE_INTEGER=1,FIELD_TYPE_FLOAT=2,FIELD_TYPE_STRING=3;
 default int getType(int i){return FIELD_TYPE_STRING;}
 default double getDouble(int i){return Double.parseDouble(getString(i));}
 boolean moveToFirst(); boolean moveToNext(); boolean isNull(int i); String getString(int i);
 byte[] getBlob(int i); default int getInt(int i){return Integer.parseInt(getString(i));}
 default long getLong(int i){return Long.parseLong(getString(i));}
 default int getColumnIndexOrThrow(String name){throw new UnsupportedOperationException(name);} void close();
}''',
    'android/database/SQLException.java': '''package android.database;
public class SQLException extends RuntimeException {}''',
    'android/os/Bundle.java': '''package android.os;
public class Bundle {
 private final java.util.Map<String,Object> values = new java.util.HashMap<>();
 public void putInt(String k,int v){values.put(k,v);} public int getInt(String k){return getInt(k,0);}
 public int getInt(String k,int d){return (Integer)values.getOrDefault(k,d);}
 public void putBoolean(String k,boolean v){values.put(k,v);}
 public boolean getBoolean(String k){return (Boolean)values.getOrDefault(k,false);}
 public void putString(String k,String v){values.put(k,v);} public String getString(String k){return (String)values.get(k);}
 public String getString(String k,String d){return (String)values.getOrDefault(k,d);}
 public void putParcelable(String k,Object v){values.put(k,v);}
 @SuppressWarnings("unchecked") public <T>T getParcelable(String k){return (T)values.get(k);}
 public void putStringArrayList(String k,java.util.ArrayList<String> v){values.put(k,v);}
 @SuppressWarnings("unchecked") public java.util.ArrayList<String> getStringArrayList(String k){return (java.util.ArrayList<String>)values.get(k);}
 public <T>void putParcelableArrayList(String k,java.util.ArrayList<T> v){values.put(k,v);}
 @SuppressWarnings("unchecked") public <T>java.util.ArrayList<T> getParcelableArrayList(String k){return (java.util.ArrayList<T>)values.get(k);}
}''',
    'android/os/ResultReceiver.java': '''package android.os;
public class ResultReceiver {
 public ResultReceiver(Object handler){} public void send(int code,Bundle data){onReceiveResult(code,data);}
 protected void onReceiveResult(int code,Bundle data){}
}''',
    'android/os/SystemClock.java': '''package android.os;
public final class SystemClock { public static volatile long delta; public static long elapsedRealtime(){return System.nanoTime()/1000000L+delta;} }''',
    'com/nice/mm/runtime/config/ReceiverTransport.java': '''package com.nice.mm.runtime.config;
public final class ReceiverTransport { public static android.os.ResultReceiver remote(android.os.ResultReceiver receiver){return receiver;} }''',
    'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
public final class HostEnvironment { public static void requireWorker(){if(Thread.currentThread().getName().equals("main"))throw new IllegalStateException("main thread host query");} }''',
    'b41/u1.java': '''package b41;
public final class u1 { public static String l(String member,String group){return "群昵称-"+member;} }''',
    'com/nice/mm/SettingsModel.kt': '''package com.nice.mm
class SettingsModel(val members: com.nice.mm.runtime.host.HostGroupMembersPage) {
 var send: ((android.os.Bundle)->Boolean)? = null
 fun requestCustomNotificationGroupMembers(data: android.os.Bundle): Boolean = send?.invoke(data) ?: run { members.request(data); true }
}
''',
}


def create_database(path):
    with sqlite3.connect(path) as db:
        db.executescript('''CREATE TABLE userinfo(id INTEGER PRIMARY KEY,value TEXT);
        INSERT INTO userinfo VALUES(2,'alice');
        CREATE TABLE rcontact(username TEXT PRIMARY KEY,conRemark TEXT,nickname TEXT,alias TEXT,
          verifyFlag INTEGER,type INTEGER,encryptUsername TEXT,contactLabelIds TEXT);
        CREATE TABLE img_flag(username TEXT,reserved1 TEXT,reserved2 TEXT);
        CREATE TABLE chatroom(chatroomname TEXT PRIMARY KEY,memberlist TEXT,displayname TEXT,roomdata BLOB);
        CREATE TABLE ContactLabel(labelID TEXT PRIMARY KEY,labelName TEXT,isTemporary INTEGER);
        INSERT INTO ContactLabel VALUES('1','工作标签',0),('2','Family',0),('3','',0);''')
        records = [
            ('alice', '', '自己', 'SelfAlias', 0, 1, '', '2'),
            ('friend', '已备注', '原昵称', 'CustomWxId', 0, 1, 'enc', '1,2,1,3'),
            ('enterprise@openim', '', '企业联系人', 'CorpAlias', 0, 0, '', ''),
            ('no_chatroom_row@chatroom', '', '未缓存群', 'RoomAlias', 0, 0, '', ''),
            ('enterprise@im.chatroom', '', '企业群', '', 0, 0, '', ''),
            ('gh_public', '', '公众号', 'PublicAlias', 0, 0, '', ''),
            ('verified', '', '认证号', 'VerifiedAlias', 24, 0, '', ''),
            ('claw_id', '', 'ClawBot assistant', '', 0, 0, '', ''),
            ('claw_alias', '', '助手', 'ClawBotAlias', 0, 0, '', ''),
            ('stranger', '', '陌生人', '', 0, 1, '', ''),
            ('blocked', '', '黑名单', '', 0, 9, 'enc', ''),
            ('deleted', '', '已删除', '', 0, 33, 'enc', ''),
        ]
        records += [(name, '', name, '', 0, 1, 'enc', '') for name in
                    ('filehelper', 'fmessage', 'tmessage', 'qqmail', 'weixin', 'floatbottle',
                     'medianote', 'newsapp', 'masssend', 'feedsapp', 'blogapp')]
        records += [(f'friend{i:04}', f'备注{i}', f'昵称{i}', f'WxAlias{i}', 0, 1, 'enc', '1' if i % 2 else '2')
                    for i in range(300)]
        records += [(f'member{i:04}', '', f'成员本名{i}', f'MemberAlias{i}', 0, 0, '', '') for i in range(1000)]
        db.executemany('INSERT INTO rcontact VALUES(?,?,?,?,?,?,?,?)', records)
        db.executemany('INSERT INTO img_flag VALUES(?,?,?)', [(row[0], '', 'https://example.invalid/' + row[0]) for row in records])
        db.executemany('INSERT INTO chatroom VALUES(?,?,?,NULL)', [
            ('room@chatroom', ';'.join(f'member{i:04}' for i in range(300))+';', ''),
            ('large@chatroom', ';'.join(f'member{i:04}' for i in range(1000)), ''),
            ('empty@chatroom', '', ''),
        ])


def sql_checks(database):
    source = (ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/HostDirectory.java').read_text()
    fragment = source.split('String notificationSql = ', 1)[1].split(';', 1)[0]
    sql = ''.join(json.loads(match) for match in re.findall(r'"(?:[^"\\]|\\.)*"', fragment))
    with sqlite3.connect(database) as db:
        rows = []
        after = ''
        while True:
            page = list(db.execute(sql, [after]))[:128]
            if not page:
                break
            assert all(row[0] > after for row in page), 'keyset cursor did not progress'
            rows.extend(page)
            after = page[-1][0]
        ids = {row[0] for row in rows}
        required = {'alice', 'friend', 'enterprise@openim', 'no_chatroom_row@chatroom', 'enterprise@im.chatroom',
                    'gh_public', 'verified', 'claw_id', 'claw_alias'}
        forbidden = {'stranger', 'blocked', 'deleted', 'filehelper', 'fmessage', 'tmessage', 'qqmail', 'weixin',
                     'floatbottle', 'medianote', 'newsapp', 'masssend', 'feedsapp', 'blogapp'}
        assert required <= ids, f'source picker contacts missing: {required - ids}'
        assert not forbidden & ids, f'non-source contacts leaked: {forbidden & ids}'
        assert len(rows) == len(ids) == 309
        official = {row[0] for row in rows if row[6] == '1'}
        assert official == {'gh_public', 'verified'}
    # The real pre-fix predicate is expected to fail this same semantic contract.
    legacy = "SELECT username FROM rcontact WHERE ((type & 1)<>0 OR username IN (SELECT chatroomname FROM chatroom) OR substr(username,1,3)='gh_' OR COALESCE(verifyFlag,0)<>0) AND (substr(username,1,3)='gh_' OR COALESCE(verifyFlag,0)<>0 OR username NOT IN ('filehelper','weixin','newsapp','fmessage','medianote','floatbottle'))"
    with sqlite3.connect(database) as db:
        legacy_ids = {row[0] for row in db.execute(legacy)}
    assert not required <= legacy_ids and bool(forbidden & legacy_ids), 'pre-fix predicate did not reproduce both defects'
    return {'actual_sql_rows': len(rows), 'source_required': sorted(required), 'forbidden_checked': sorted(forbidden),
            'pre_fix_expected_failure': {'missing': sorted(required - legacy_ids), 'leaked': sorted(forbidden & legacy_ids)}}


def ui_guards():
    text = (ROOT / 'app/src/main/java/com/nice/mm/ui/CustomNotificationPage.kt').read_text()
    picker = text.split('private fun NotificationContactSelection(', 1)[1].split('private fun notificationMembers(', 1)[0]
    for needle in ('notificationContactRows(model.notificationContacts, category, query, selectedLabel)',
                   'PaymentChoiceRow("联系人标签"', '"公众号", "标签"',
                   'PaymentContactAvatar(model, contact, model.notificationContactsAccount)',
                   'model.notificationContactsVerified', 'selectionAccountEpoch != epoch',
                   'selectionDirectoryVersion != directoryVersion', 'onDispose { model.cancelNotificationContacts() }'):
        assert needle in picker, needle
    members = text.split('private fun NotificationMemberSelection(', 1)[1]
    for needle in ('onDispose { closeNotificationMembers(model, session) }', 'refresh++',
                   'verify = true', 'reply.getString("account") != session.account',
                   'else if (!session.closed) save(', 'if (manual) save(', 'save: (String) -> Unit'):
        assert needle in members, needle
    model = (ROOT / 'app/src/main/java/com/nice/mm/SettingsModel.kt').read_text()
    assert 'ContactSnapshotStore(notification = true)' in model
    assert '"notification-contact-directory"' in model
    assert 'notificationContactDirectory.close()' in model
    assert 'notificationContactDirectory.detach()' in model
    assert 'fun requestCustomNotificationGroupMembers' in model
    rule_list = text.split('private fun NotificationRuleList(', 1)[1].split('private fun NotificationActions(', 1)[0]
    assert 'PaymentSwitchRow("启用此规则", rule.enabled(), !model.busy)' in rule_list
    assert 'save(rules.map { current ->' in rule_list and 'toggled' not in rule_list
    assert 'NotificationDraft.batch()' in text and 'current.applyTo(it, applied)' in text
    start = text.index('private data class NotificationFlag(')
    end = text.index('private val notificationDraftSaver', start)
    drafts = text[start:end]
    start = text.index('private data class NotificationMember(')
    end = text.index('/** A member list is a rule draft.', start)
    helpers = text[start:end]
    assert 'withTimeoutOrNull(15000)' in helpers and 'received.compareAndSet(false, true)' in helpers
    return drafts + '\n' + helpers, 21


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    started = time.monotonic()
    tracked = [path for base in ('app/src/main/java/com/nice/mm/contacts',)
               for path in (ROOT / base).glob('*') if path.is_file()]
    tracked += [ROOT / path for path in (
        'runtime/src/main/java/com/nice/mm/runtime/host/HostDirectory.java',
        'runtime/src/main/java/com/nice/mm/runtime/host/HostContactPage.java',
        'runtime/src/main/java/com/nice/mm/runtime/host/HostGroupMembersPage.java',
        'runtime/src/main/java/com/nice/mm/runtime/host/RoomMemberNames.java',
        'runtime/src/main/java/com/nice/mm/runtime/config/ContactDirectoryProtocol.java',
        'runtime/src/main/java/com/nice/mm/runtime/config/EmojiChoiceProtocol.java',
        'runtime/src/main/java/com/nice/mm/runtime/config/CustomNotificationGroupMembersProtocol.java',
        'app/src/main/java/com/nice/mm/ui/CustomNotificationPage.kt',
        'app/src/main/java/com/nice/mm/ui/PaymentContactAvatar.kt',
        'app/src/main/java/com/nice/mm/SettingsModel.kt',
        'app/src/test/java/com/nice/mm/contacts/ContactDirectoryChecks.kt')]
    tracked += list((ROOT / 'core/src/main/java').rglob('*.java'))
    modern_types = [MODERN / 'gg5/k0.java', MODERN / 'zp0/b0.java']
    tracked += modern_types
    tracked += [Path(__file__).resolve(), *[path for path in FIXTURES.rglob('*') if path.is_file()]]
    before = {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in tracked}
    member_helpers, guards = ui_guards()
    with tempfile.TemporaryDirectory(prefix='nice-custom-notification-contacts-') as tmp:
        temp = Path(tmp)
        database = temp / 'contacts.sqlite'
        create_database(database)
        results = {'sql': sql_checks(database), 'ui_source_guards': guards}
        java_sources = []
        kotlin_sources = []
        for name, content in ANDROID_DOUBLES.items():
            path = temp / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
            (kotlin_sources if path.suffix == '.kt' else java_sources).append(path)
        java_sources += list((ROOT / 'core/src/main/java').rglob('*.java'))
        # Select the SQLite-backed host explicitly; the historical root j1.java is an unused row-only double.
        java_sources += [FIXTURES / 'gp0/j1.java', FIXTURES / 'zp0/j1.java', FIXTURES / 'w41/v1.java', *modern_types]
        java_sources += [ROOT / ('runtime/src/main/java/com/nice/mm/runtime/' + path) for path in (
            'config/ContactDirectoryProtocol.java', 'config/EmojiChoiceProtocol.java', 'config/CustomNotificationGroupMembersProtocol.java',
            'host/HostDirectory.java', 'host/HostContactPage.java', 'host/HostGroupMembersPage.java', 'host/RoomMemberNames.java')]
        subprocess.run(['javac', '--release', '17', '-d', tmp, *map(str, java_sources)], check=True)
        prefix = '''package com.nice.mm.ui
import android.os.Bundle
import android.os.ResultReceiver
import com.nice.mm.SettingsModel
import com.nice.mm.contacts.matchesContactSearch
import com.nice.mm.core.feature.CustomNotificationSettings as S
import com.nice.mm.core.feature.CustomNotificationSettings.Rule
import com.nice.mm.runtime.config.CustomNotificationGroupMembersProtocol as MemberProtocol
import com.nice.mm.runtime.config.ReceiverTransport
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.*
'''
        member_file = temp / 'MemberChecks.kt'
        member_file.write_text(prefix + member_helpers + '\n' + (FIXTURES / 'RuleChecks.kt').read_text() + '\n'
                               + (FIXTURES / 'MemberChecks.kt').read_text())
        kotlin_sources += list((ROOT / 'app/src/main/java/com/nice/mm/contacts').glob('*.kt'))
        kotlin_sources += [FIXTURES / 'ContactsChecks.kt', member_file,
                           ROOT / 'app/src/test/java/com/nice/mm/contacts/ContactDirectoryChecks.kt']
        stdlib = LIBS / 'kotlin-stdlib-2.4.0.jar'
        coroutines = LIBS / 'kotlinx-coroutines-core-jvm-1.8.0.jar'
        compiler_jars = [LIBS / name for name in ('kotlin-compiler-embeddable-2.4.0.jar',
                         'kotlin-script-runtime-2.4.0.jar', 'kotlin-daemon-embeddable-2.4.0.jar',
                         'kotlin-reflect-1.6.10.jar', 'annotations-23.0.0.jar')] + [stdlib, coroutines]
        assert all(path.is_file() for path in compiler_jars), 'pinned local Kotlin compiler dependencies unavailable'
        compile_classpath = ':'.join(map(str, [temp, stdlib, coroutines]))
        subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, compiler_jars)),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                        '-classpath', compile_classpath, '-d', tmp, *map(str, kotlin_sources)], check=True)
        for profile, key in [('V8078_3180', 'jvm_stdout'), ('V8080_3220', 'jvm_stdout_8080')]:
            current = temp / (profile + '.sqlite')
            create_database(current)
            completed = subprocess.run(['java', '-Xmx256m', f'-Dcontacts.query={FIXTURES / "query.py"}',
                                        f'-Dcontacts.database={current}', '-cp', compile_classpath,
                                        'com.nice.mm.contacts.ContactsChecksKt', profile], text=True, capture_output=True, timeout=120)
            print(profile, completed.stdout, end='', flush=True)
            if completed.stderr:
                print(completed.stderr, end='', flush=True)
            completed.check_returncode()
            results[key] = completed.stdout.splitlines()
        payment = subprocess.run(['java', '-Xmx256m', '-cp', compile_classpath,
                                  'com.nice.mm.contacts.ContactDirectoryChecksKt'],
                                 text=True, capture_output=True, timeout=30)
        print(payment.stdout, end='')
        if payment.stderr:
            print(payment.stderr, end='')
        payment.check_returncode()
        results['existing_payment_directory_stdout'] = payment.stdout.splitlines()
    after = {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in tracked}
    assert before == after, 'production inputs changed during this regression'
    results.update(exit_code=0, duration_seconds=round(time.monotonic() - started, 3), input_sha256=after,
                   boundaries=['Android Binder/Bundle/ResultReceiver doubles', '3180/3220-shaped reflection host doubles',
                               'local SQLite synthetic contacts only', 'Compose source guards and unchanged extracted pager helpers',
                               'no ART/R8, rendered pixels, real accounts or long-term performance'])
    print(json.dumps(results, ensure_ascii=False, indent=2))
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(results, ensure_ascii=False, indent=2) + '\n')


if __name__ == '__main__':
    main()
