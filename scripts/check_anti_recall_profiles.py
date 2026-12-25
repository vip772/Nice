"""Recompile recall production inputs and run the existing queue, owner and record suites on isolated ABIs."""
import argparse
import json
from pathlib import Path
import re
import subprocess

from check_recall_views import root, view_sources, fix_alias

runtime = root / 'runtime/src/main/java/com/nice/mm/runtime'
tests = root / 'runtime/src/test/java'
package = 'com/nice/mm/runtime/'
driver = root / 'scripts/fixtures/anti-recall/RecallProfileChecks.java'


def modernize(text):
    # Only test classes are translated. Both profiles exercise the same production bytecode.
    names = {'e9': 'f9', 'f9': 'g9', 'b41': 'w41', 'aa': 'ba', 'xw3': 'zx3', 'rn3': 'ep3',
             'p1': 'r1', 'gp0': 'zp0', 'lp0': 'eq0', 'tn3': 'gp3', 'Qc': 'Sd', 'Za': 'mb',
             'yb': 'Zb', 'lj': 'Oj', 'k1': 'j1', 'vv5': 'qw5', 'xl5': 'nm5', 'am5': 'qm5', 'hn5': 'xn5'}
    text = re.sub(r'\b(' + '|'.join(names) + r')\b', lambda m: names[m.group()], text)
    return (text.replace('w41.t.', 'w41.u.').replace('w41/t.java', 'w41/u.java')
            .replace('package w41; public class t ', 'package w41; public class u ')
            .replace('getMethod("n", String.class, long.class)', 'getMethod("o", String.class, long.class)')
            .replace('long n(String talker', 'long o(String talker')
            .replace('void f(com.tencent.mm.storage.f9 message, boolean flag)',
                     'void g(com.tencent.mm.storage.f9 message, boolean flag, w41.ja reason)')
            .replace('getMethod("f", f9.class,boolean.class)', 'getMethod("g", f9.class,boolean.class,w41.ja.class)')
            .replace('getMethod("f",com.tencent.mm.storage.f9.class,boolean.class)',
                     'getMethod("g",com.tencent.mm.storage.f9.class,boolean.class,w41.ja.class)')
            .replace('new Object[]{message,false}', 'new Object[]{message,false,w41.ja.e}')
            .replace('viewitems.ae()', 'viewitems.be()'))


def support(modern):
    values = {k: v for k, v in view_sources(modern).items() if not k.startswith('com/nice/')}
    values['android/view/View.java'] = values['android/view/View.java'].replace('public int width=',
        'public Object tag;public Object getTag(){return tag;} public int width=')
    values['android/content/res/Resources.java'] = '''package android.content.res; public class Resources {
        public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();}}'''
    values['android/util/DisplayMetrics.java'] = 'package android.util;public class DisplayMetrics { public float density=1; }'
    group = 'android/view/ViewGroup.java'
    values[group] = values[group].replace('final Overlay overlay=new Overlay(); public Overlay getOverlay()',
                                         'final ViewGroupOverlay overlay=new ViewGroupOverlay(); public ViewGroupOverlay getOverlay()')
    values['android/view/ViewGroupOverlay.java'] = 'package android.view;public class ViewGroupOverlay extends ViewGroup.Overlay {}'
    values['android/content/Context.java'] = 'package android.content;public class Context {}'
    values['android/app/Application.java'] = '''package android.app;public class Application extends android.content.Context {
        public interface ActivityLifecycleCallbacks {}
        public int observers;
        public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){observers++;}
        public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){observers--;}
        public ClassLoader getClassLoader(){return getClass().getClassLoader();}
        public java.io.File getDir(String name,int mode){var dir=new java.io.File(System.getProperty("nice.work"),name);dir.mkdirs();return dir;}
    }'''
    values['android/app/Activity.java'] = '''package android.app;public class Activity extends android.content.Context {
        public void onResume(){} public Application getApplication(){return null;} }'''
    values['android/os/IBinder.java'] = 'package android.os;public interface IBinder {}'
    values['android/os/Binder.java'] = 'package android.os;public class Binder implements IBinder {}'
    values['android/os/Handler.java'] = '''package android.os;public class Handler {
        static final java.util.Queue<Runnable> work=new java.util.concurrent.ConcurrentLinkedQueue<>();
        public Handler(Looper l){} public boolean post(Runnable r){return work.add(r);}
        public void removeCallbacks(Runnable r){work.remove(r);}
        public static void drain(){Runnable task;while((task=work.poll())!=null)task.run();}
    }'''
    values['com/tencent/mm/ui/chatting/viewitems/h0.java'] = values['com/tencent/mm/ui/chatting/viewitems/h0.java'].replace(
        'avatarIV,timeTV,userTV;', 'avatarIV,userTV; public android.widget.TextView timeTV;')
    extra = {
        'vv5/s0.java': 'package vv5; public class s0 {public android.view.View itemView;}',
        'vv5/c.java': 'package vv5; public class c {}',
        'am5/d.java': 'package am5; public class d extends vv5.c {public hn5.a d;}',
        'hn5/a.java': 'package hn5; public class a {public com.tencent.mm.storage.e9 b;}',
        'xl5/g.java': '''package xl5;public class g {public int calls;
            public void h(vv5.s0 row,vv5.c data,int pos,int flags,boolean part,java.util.List values){calls++;}}''',
        package + driver.name: driver.read_text(),
    }
    for name in ('android/content/ContentValues', 'android/database/sqlite/SQLiteDatabase', 'android/os/Looper',
                 'android/text/TextUtils', 'b41/aa', 'b41/t', 'com/tencent/mm/autogen/events/RevokeNativeMsgEvent',
                 'com/tencent/mm/modelbase/p0', 'com/tencent/mm/modelsimple/b1', 'com/tencent/mm/modelsimple/c1',
                 'com/tencent/mm/modelsimple/d1', 'com/tencent/mm/network/y0', 'com/tencent/mm/plugin/messenger/foundation/h2',
                 'com/tencent/mm/sdk/event/IEvent', 'com/tencent/mm/storage/e9', 'com/tencent/mm/storage/f9',
                 'com/tencent/wcdb/database/SQLiteDatabase', 'gp0/RecallDatabase', 'gp0/j1', 'lp0/a', 'rn3/p1',
                 'tn3/c4', 'xw3/l', 'xw3/n'):
        extra[name + '.java'] = (tests / (name + '.java')).read_text()
    for path in (tests / package / 'features/antirecall').glob('*.java'):
        extra[str(path.relative_to(tests))] = path.read_text()
    # Both scenes invoke static J and resolve the two mutators on the message superclass.
    base = 'lm.d8' if modern else 'im.c8'
    message = 'com/tencent/mm/storage/e9.java'
    extra[message] = (extra[message].replace('class e9 {', f'class e9 extends {base} {{')
                      .replace('public int field_type, field_isSend;', 'public int field_isSend;')
                      .replace('public void setType(int type) { field_type = type; }', '')
                      .replace('public void k1(int value) { }', ''))
    extra[base.replace('.', '/') + '.java'] = f'''package {base.split('.')[0]};public class {base.split('.')[1]} {{
        public int field_type, changes;
        public void setType(int type) {{field_type=type;}}
        public void k1(int value) {{changes++;}}
    }}'''
    scene = 'com/tencent/mm/modelsimple/d1.java'
    extra[scene] = (extra[scene].replace('int completed, wording;', 'int completed; public static int wording;')
                    .replace('public void J(', 'public static void J(')
                    .replace('e9.class,String.class), this,', 'e9.class,String.class), null,')
                    .replace('RuntimeHookChecks.nativeFixture(e9.class.getMethod("setType", int.class)',
                        'RuntimeHookChecks.nativeFixture(e9.class.getMethod("k1", int.class), message, new Object[]{1});\n'
                        '   RuntimeHookChecks.nativeFixture(e9.class.getMethod("setType", int.class)'))
    # Reuse only the independent API102 helper and recall suites, leaving unrelated payment/mention checks to their runners.
    source = (tests / package / 'RuntimeHookChecks.java').read_text()
    source = source.replace('if (failInstall) throw',
                            'if (failInstall || ++RecallProfileChecks.installs == RecallProfileChecks.failAt) throw')
    source = (source.replace('scene.wording == 0', 'scene.wording == 0 && message.changes == 0')
                    .replace('scene.wording == 1', 'scene.wording == 1 && message.changes == 1'))
    extra[package + 'RuntimeHookChecks.java'] = (source[:source.index('    static void paymentBudgetChecks')]
        + source[source.index('    public static Object nativeFixture'):source.index('    static void mentionNoticeChecks')]
        + source[source.index('    static void scopedChecks'):])
    extra['gp0/RecallDatabase.java'] = extra['gp0/RecallDatabase.java'].replace('public volatile long server',
        'public volatile int outgoing=1; public volatile long server').replace('1000L,1,42L', '1000L,outgoing,42L')
    if modern:
        extra = {modernize(k): modernize(v) for k, v in extra.items()}
        extra['w41/ja.java'] = 'package w41;public enum ja {d,e}'
        extra['zp0/j1.java'] = '''package zp0; public class j1 {
            public static final b0 store=new b0();public static b0 x(){return store;}
            public static eq0.a v(Class<?> key){if(key!=gp3.c4.class)throw new AssertionError("contract");
                return new com.tencent.mm.plugin.messenger.foundation.h2();}}'''
        extra['zp0/b0.java'] = 'package zp0;public class b0 {public gg5.k0 f=new gg5.k0();}'
        extra['gg5/k0.java'] = extra.pop('zp0/RecallDatabase.java').replace('package zp0;', 'package gg5;').replace(
            'class RecallDatabase', 'class k0')
        extra['com/tencent/mm/ui/chatting/adapter/k.java'] = '''package com.tencent.mm.ui.chatting.adapter;
            public class k {public void C0(qw5.s0 row,int pos){} public Object getItem(int i){return null;}}'''
        extra['com/tencent/mm/view/recyclerview/WxRecyclerAdapter.java'] = '''package com.tencent.mm.view.recyclerview;
            public class WxRecyclerAdapter {public void D0(qw5.s0 row,int pos,java.util.List l){}}'''
    for key, text in extra.items():
        values[key] = re.sub(r'\.apply\((config|settings),\s*3180\)',
            r'.apply(\1,com.nice.mm.runtime.RecallProfileChecks.environment())', text)
    return values


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--candidate', action='store_true', help='Only when ANTI_RECALL is still unpublished on 3220')
    args = parser.parse_args()
    meta = json.loads((args.sdk / 'validation.json').read_text())
    assert meta['result'] == 'PASS' and not meta['changed_inputs'] and not meta['compiler_result']['returncode']
    work = args.work.resolve()
    work.mkdir(parents=True, exist_ok=False)
    current = work / 'current'
    current.mkdir()
    cp = ':'.join(map(str, (current, meta['classes_dir'], *meta['dependencies'])))
    sources = list((root / 'core/src/main/java').rglob('*.java')) + list(runtime.glob('Shared*.java'))
    sources += list((runtime / 'features/antirecall').glob('*.java'))
    sources += [runtime / name for name in ('RuntimeServices.java', 'host/versions/HostCapabilityManifest.java',
        'host/chat/ChatBindingContract.java', 'platform/FeatureUi.java', 'platform/LocalSystemMessages.java',
        'platform/MessageStorage.java', 'platform/RecallRecords.java', 'platform/RecallBadge.java', 'platform/RecallMotion.java')]
    before = {p: p.read_bytes() for p in sources}
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', current, *sources], check=True)
    print(f'PASS targeted SDK/API102 {len(sources)} Java files, reused dependencies {meta["classes_dir"]}', flush=True)
    for modern in (False, True):
        profile = 'V8080_3220' if modern else 'V8078_3180'
        folder = work / profile
        paths = []
        for name, text in support(modern).items():
            path = folder / 'src' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        run_cp = f'{folder}:/tmp/join-json-20240303.jar:{cp}'
        subprocess.run(['javac', '--release', '17', '-cp', run_cp, '-d', folder, *paths], check=True)
        if not modern:
            fix_alias(folder)
        subprocess.run(['java', '-ea', '-Dnice.profile=' + profile, '-Dnice.work=' + str(folder),
                        '-Dnice.candidate=' + str(modern and args.candidate).lower(), '-cp', run_cp,
                        'com.nice.mm.runtime.RecallProfileChecks'], check=True, timeout=180)
    assert all(p.read_bytes() == text for p, text in before.items()), 'production inputs changed during verification'
    print('PASS stable recall production inputs, Android/host/API102 doubles, synthetic messages only')


if __name__ == '__main__':
    main()
