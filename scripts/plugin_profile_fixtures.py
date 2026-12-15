"""Build one synthetic host at a time. Only fixture sources are translated."""
import re
import subprocess
from pathlib import Path

from check_pl_menu_message import FIXTURES, replay, replay_quote

TYPES = dict(gp0='zp0', tn3='gp3', lp0='eq0', qf5='gg5', b41='w41', u1='v1',
             pc5='gd5', p35='e55', q16='q26', ps='ws', e9='f9', f9='g9', lj='Oj',
             Ya='jb', Za='mb', o7='M7', kj5='ak5', i4='h4', ph5='fi5', rn3='ep3',
             a1='c1', qs5='lt5', v5='d5', ij='Mj', k7='l7', m1='n1', r1='s1',
             v51='q61', tc2='be2', h5='q5', h6='r6', m3='u3', x5='h6', sj='Vj',
             ny5='jz5', im='lm', ed2='me2', gd2='oe2', hd2='pe2', ee2='mf2',
             n1='o1', V8078_3180='V8080_3220')
PATTERN = re.compile(r'\b(' + '|'.join(TYPES) + r')\b')


def modern_abi(name, text):
    if name == 'com/tencent/mm/storage/f9.java':
        text = text.replace('Bb(e9 message, boolean notify)', 'a(e9 message, boolean notify, boolean dispatch)')
    if name == 'gp0/j1.java':
        text = text.replace('public Database f=', 'public qf5.k0 f=')
    if name == 'b41/u1.java':
        text = text.replace('String l(', 'String m(')
    if name == 'com/tencent/mm/pluginsdk/model/app/k0.java':
        text = text.replace('int D(', 'int F(')
    if name == 'com/tencent/mm/plugin/fav/o.java':
        name, text = name.replace('/o.java','/n.java'), text.replace('class o ', 'class n ')
    if name == 'kh5/z.java':
        name, text = 'ai5/b0.java', text.replace('package kh5;', 'package ai5;').replace('class z ', 'class b0 ')
    if name == 'kh5/b0.java':
        name, text = 'ai5/d0.java', text.replace('package kh5;', 'package ai5;').replace('class b0 ', 'class d0 ')
    if name == 'v51/r0.java' or name.endswith('PlTextChecks.java'):
        name, text = name.replace('/r0.java','/s0.java'), re.sub(r'\br0\b', 's0', text)
    if name.endswith('PluginHostChecks.java'):
        text = text.replace('"Bb", com.tencent.mm.storage.e9.class, boolean.class',
                            '"a", com.tencent.mm.storage.e9.class, boolean.class, boolean.class')
        text = text.replace('storage.Bb(message, false)', 'storage.a(message, false, true)')
        text = text.replace('public int argumentCount() { return 2; }', 'public int argumentCount() { return 3; }')
        text = text.replace('stored Bb projection', 'stored g9.a projection').replace('statement/Bb', 'statement/g9.a')
    text = text.replace('kh5.b0', 'ai5.d0').replace('kh5.z', 'ai5.b0').replace('v51.r0', 'q61.s0')
    text = text.replace('com.tencent.mm.plugin.fav.o', 'com.tencent.mm.plugin.fav.n')
    text = re.sub(r'(\b(?:gp0\.)?j1.Database\s+\w+\s*=\s*)((?:gp0\.)?j1.STORE.f)',
                  r'\1(gp0.j1.Database)\2', text)
    text = text.replace('8.0.78-', '8.0.80-').replace('V8078_3180', 'V8080_3220').replace('3180', '3220')
    # Never rewrite Java identifiers in chat IDs (e.g. @im.chatroom).
    text = text.replace('@im.chatroom', '@PROTECTED_IM.chatroom')
    return (PATTERN.sub(lambda m: TYPES[m[0]], name),
            PATTERN.sub(lambda m: TYPES[m[0]], text).replace('@PROTECTED_IM.chatroom', '@im.chatroom'))


def prepare(root, tmp, fixtures, tests, profile):
    source = root / 'scripts/fixtures/plugin'
    abi = {
        'pc5/k4.java':'package pc5; public class k4 { public q16 e,f,h; public int o; }',
        'pc5/q16.java':'package pc5; public class q16 { public String d; }',
        'pc5/p35.java':'package pc5; public class p35 {}',
        'tn3/e5.java':'package tn3; public interface e5 {}',
        'com/tencent/mm/modelbase/p0.java':'package com.tencent.mm.modelbase; public class p0 { public pc5.k4 a; }',
        'com/tencent/mm/modelbase/q0.java':'package com.tencent.mm.modelbase; public class q0 {}',
        'com/tencent/mm/plugin/messenger/foundation/a2.java':'''package com.tencent.mm.plugin.messenger.foundation;
            import com.tencent.mm.modelbase.*; public class a2 {
            public static q0 b(p0 value,pc5.p35 sync,tn3.e5 cb){return null;}
            public void c(pc5.k4 value,Object arg,int i,pc5.p35 sync,tn3.e5 cb){} }''',
    }
    sources = []
    for path in fixtures:
        if not path.is_relative_to(source) or path.name == 'FeatureUi.java':
            sources.append(path)
            continue
        name = path.relative_to(source).as_posix()
        text = path.read_text()
        if name == 'android/app/Activity.java':
            text = text.replace('private android.content.Intent intent;', 'protected void onResume(){} private android.content.Intent intent;')
        abi[name] = text
    for path in tests:
        text = path.read_text()
        if path.stem in ('PluginHostChecks', 'PluginCapabilitiesChecks', 'PluginBoundaryChecks', 'PlTextChecks'):
            text = re.sub(r',\s*3180L\);', ',PluginProfileChecks.environment());', text)
        abi['tests/' + path.name] = text
    sources.append(root/'scripts/fixtures/plugin-profiles/PluginProfileChecks.java')
    for name, text in abi.items():
        if profile != 'profile-3180' and not name.startswith('android/'):
            name, text = modern_abi(name, text)
        path = tmp/'abi'/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    return sources, []


def verify(cp, tmp, profile):
    prefix = 'com.nice.mm.runtime.plugin.'
    def run(suite, *args, classpath=cp):
        subprocess.run(['java', '-ea', '-Xmx160m', f'-Dnice.plugin.test.files={tmp}', f'-Dnice.plugin.profile={profile}',
                        '-cp', classpath, prefix+suite, *args], timeout=80, check=True)
    run('PluginProfileChecks')
    run('PluginHostChecks', 'stored-messages')
    run('PluginHostChecks', 'room-history')
    run('PlTextChecks')
    run('PluginBoundaryChecks')
    work = tmp/'reader'
    files = dict(FIXTURES)
    files['PlMenuMessageReaderChecks.java'] = (Path(__file__).parent /
            'fixtures/pl-menu-message/PlMenuMessageReaderChecks.java').read_text()
    paths = []
    for name, text in files.items():
        if profile != 'profile-3180':
            name, text = modern_abi(name, text)
        path = work/'src'/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    subprocess.run(['javac', '--release','17','-cp',cp,'-d',work,*paths],timeout=45,check=True)
    full, basic = work/'query-full.sql', work/'query-basic.sql'
    run('PlMenuMessageReaderChecks', full, basic, classpath=str(work)+':'+cp)
    replay(full.read_text(),basic.read_text())
    replay_quote(work)
