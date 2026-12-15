"""Exercise the production N-forward installer and media flows in separate 3180 and 3220 JVMs."""
import argparse
import ast
import os
from pathlib import Path
import re
import subprocess

import check_forward as base
from check_voice_extension import extend as voice_fixtures
from forward_8080_media_fixtures import extend as media

PACKAGE = 'com/nice/mm/runtime/'
MM = 'com/tencent/mm/'
FORWARD = base.root / 'scripts/fixtures/forward'
SUITES = ('ForwardChecks', 'ForwardFavoriteChecks', 'ForwardSnsMenuChecks', 'ForwardSnsEditorChecks',
          'ForwardContactChecks', 'ForwardPickerChecks', 'ForwardVoiceChecks', 'ForwardDownloadsChecks',
          'ForwardOwnershipChecks', 'ForwardShareFilesChecks', 'ForwardSharedChecks',
          'ConversationAnalysisMenuChecks', 'SnsFakeSharedChecks', 'ForwardProfileChecks')


def modern(files):
    # Change only doubles and their callers. In particular v51.r0 changes but viewitems.r0 does not.
    tokens = dict(e9='f9', f9='g9', O3='U3', Za='mb', gp0='zp0', lp0='eq0', tn3='gp3', lj='Oj',
                  b41='w41', y1='z1', k7='l7', m1='n1', r1='s1', ph5='fi5', rn3='ep3', wb0='mc0',
                  tj='Xj', ab5='rb5', qi0='fj0', kj='Mj', kj5='ak5', i4='h4', dx0='xx0', p95='ga5',
                  b72='i82', fj='Ij', V1='I1', i7='D7', vv5='qw5', xl5='nm5', am5='qm5', hn5='xn5',
                  E0='C0', F0='D0', gk5='wk5', ps='ws', dm3='qn3', mq5='er5', hm3='un3',
                  tc2='be2', m3='u3', mr0='is0', rq0='nr0', de2='lf2', ck5='sk5')
    packages = {'im/': dict(im='lm'), 'l51/': dict(l51='g61', b0='a0', b1='a1', l0='k0', C2='M2', x3='D3', ej='Hj'),
                'v51/': dict(v51='q61', r0='s0'), 'qs5/': dict(qs5='lt5', v5='d5', ij='Mj', a1='c1'),
                'rn3/': dict(a1='c1'), 'tc2/': dict(h6='r6', h5='q5', s2='a3', H='K'),
                'zd2/': dict(zd2='hf2', g='h'), 'b72/': dict(v='w', Y='Z'),
                'dm3/': dict(cj='Fj', Z0='q1'), 'b41/h9.': dict(h9='i9'),
                MM+'plugin/fav/ui/': dict(gc='cd', ea='ya', v1='c2', w4='d5', hc='dd', ia='cb', a2='h2',
                                         a5='h5', o9='ia', j2='q2', p5='w5', la='fb', J7='N7', W='Z', x5='i6'),
                MM+'plugin/fav/o.': dict(o='n', sj='Vj'),
                MM+'ui/chatting/component/': dict(m5='u5', n5='v5', l5='t5', b5='j5')}
    # Only move fully qualified references outside the declaring package.
    refs = {'im.t6':'lm.t6', 'v51.r0':'q61.s0', 'rn3.a1':'ep3.c1', 'qs5.v5':'lt5.d5', 'l51.b0':'g61.a0',
            'l51.l0':'g61.k0', 'l51.b1':'g61.a1', 'zd2.g':'hf2.h', 'tc2.h5':'be2.q5',
            'tc2.h6':'be2.r6', 'tc2.s2':'be2.a3', 'pc5.mr0':'gd5.is0', 'pc5.rq0':'gd5.nr0',
            'com.tencent.mm.plugin.fav.o':'com.tencent.mm.plugin.fav.n'}
    for pkg in (MM+'plugin/fav/ui/', MM+'ui/chatting/component/'):
        prefix = pkg.replace('/', '.')
        refs.update({prefix + k: prefix + v for k, v in packages[pkg].items()})
    qualified = re.compile(r'\b(' + '|'.join(map(re.escape, refs)) + r')\b')
    result = {}
    for name, text in files.items():
        if name.startswith(('s61/', 'qs5/d2.')):
            continue  # 3220 uses native video tasks, never 3180's record adapter.
        if name.startswith(('android/', 'androidx/')):
            result[name] = text
            continue
        local = tokens.copy()
        for prefix, changes in packages.items():
            if name.startswith(prefix):
                local.update(changes)
        if name.startswith(('pc5/kk0.', 'pc5/p16.', 'pc5/mr0.', 'pc5/rq0.')):
            local.update(pc5='gd5', kk0='el0', p16='p26')
        if name.endswith('ForwardProfileChecks.java'):
            local.update(packages[MM+'ui/chatting/component/'])
        if name.endswith('ChattingUIFragment.java'):
            local.update(a1='Z0', c1='b1')
        if name.endswith('/pluginsdk/model/app/k0.java'):
            local.update(M='O', D='F')
        if name.endswith('ForwardFavoriteChecks.java'):
            text = text.replace('p.W=adapter', 'p.Z=adapter').replace('getMethod("H",long.class)', 'getMethod("K",long.class)').replace('h5.H', 'q5.K')
        if name == 'tc2/s2.java':
            local.pop('F0')
        # One substitution for simple names, so neither f9 nor overlapping favourite names cascade.
        def translate(s):
            return re.sub(r'\b\w+\b', lambda m: local.get(m[0], m[0]), s)
        key = translate(name)
        assert key not in result, key
        result[key] = translate(qualified.sub(lambda m: refs[m[0]], text))
    # Reuse the 3220 video task graph, keeping this test's queue, storage and media row bodies.
    video = base.root / 'scripts/check_payment_video_8080.py'
    shapes = next(ast.literal_eval(n.value.args[0]) for n in ast.parse(video.read_text()).body
                  if isinstance(n, ast.Expr) and isinstance(n.value, ast.Call) and isinstance(n.value.func, ast.Attribute)
                  and n.value.func.attr == 'update')
    for key, value in shapes.items():
        if key != 'Video8080Checks.java':
            result.setdefault(key, value)
    result[MM+'plugin/msg/MsgIdTalker.java'] = shapes[MM+'plugin/msg/MsgIdTalker.java']
    row = MM+'storage/f9.java'
    result[row] = result[row].replace('class f9 {', 'class f9 {public String z0(){return field_imgPath;}')
    analysis = PACKAGE+'ConversationAnalysisMenuChecks.java'
    result[analysis] = result[analysis].replace('new Wrapper()', 'new com.tencent.mm.ui.chatting.viewitems.ws()')
    kernel = 'zp0/j1.java'
    result[kernel] = result[kernel].replace('class j1 {', 'class j1 {public static f b(){return new f();}')
    service = 'fi5/n0.java'
    result[service] = result[service].replace('if(type==ep3.u0.class)', 'if(type==gj0.a2.class)return new fj0.e3();if(type==ep3.u0.class)')
    result = media(result)
    for old in ('l51/l0', 'v51/r0', 'gp0/j1', 'kj5/i4', 'ph5/n0', 'tc2/m3', 'dm3/g0', 'qi0/d',
                'v61/d1', 'pc5/jp4', 'com/tencent/mm/storage/e9', 'com/tencent/mm/plugin/fav/ui/gc'):
        assert old + '.java' not in result, old
    return result


def fixtures(current):
    files = dict(base.fixtures)
    voice = voice_fixtures(files)
    for path in ('ck5/j.java', MM+'ui/chatting/component/n5.java', MM+'ui/chatting/component/m5.java',
                 'android/os/Looper.java', 'me/yun/silk/SilkCodec.java'):
        files[path] = voice[path]
    files[MM+'ui/chatting/viewitems/ps.java'] = '''package com.tencent.mm.ui.chatting.viewitems;
        public class ps {public final com.tencent.mm.storage.AnalysisInheritedMessage nativeMessage =
            new com.tencent.mm.storage.AnalysisInheritedMessage();
            public com.tencent.mm.storage.e9 c(){return nativeMessage;}}'''
    files['im/t6.java'] = (FORWARD/'im/t6.java').read_text()
    files[MM+'storage/AnalysisInheritedMessage.java'] = (FORWARD/'AnalysisInheritedMessage.java').read_text()
    files[PACKAGE+'CustomBalanceRuntimeChecks.java'] = (FORWARD.parent/'balance/CustomBalanceRuntimeChecks.java').read_text()
    for suite in SUITES:
        directory = FORWARD.parent/'forward-profiles' if suite == 'ForwardProfileChecks' else FORWARD
        files[PACKAGE+suite+'.java'] = (directory/(suite+'.java')).read_text()
    for name in ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'):
        files[PACKAGE+name] = (base.root/'runtime/src/test/java'/PACKAGE/name).read_text()
    key = PACKAGE+'ForwardChecks.java'
    profile = 'V8080_3220' if current else 'V8078_3180'
    assert files[key].count('registry.apply(values,3180);') == 1
    files[key] = files[key].replace('registry.apply(values,3180);', 'registry.apply(values,ForwardProfileChecks.ENV);')
    driver = PACKAGE+'ForwardProfileChecks.java'
    files[driver] = files[driver].replace('HostProfile.V8078_3180', 'HostProfile.' + profile)
    return modern(files) if current else files


def run(work, sdk, current):
    work.mkdir(parents=True, exist_ok=False)
    source = []
    for name, text in fixtures(current).items():
        path = work/'src'/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        source.append(path)
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    cp = os.pathsep.join(map(str, [work, sdk, xml, os.environ.get('NICE_TEST_JSON_JAR','/tmp/join-json-20240303.jar'), *base.deps]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',work,*source], check=True)
    if not current:
        alias = work/MM/'ui/chatting/viewitems/ix.class'
        alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix',b'viewitems/if'))
    for suite in SUITES:
        print(work.name, suite, 'manifest', flush=True)
        subprocess.run(['java','-ea',f'-Dnice.install.source={base.source}',f'-Dnice.install.files={work}/host-files',
                        f'-Dnice.profile.files={work}/profile-files','-cp',cp,'com.nice.mm.runtime.'+suite],
                       check=True,timeout=150)
    print('PASS', work.name, len(SUITES), 'offline N-forward suites', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True, help='Production SDK classes, without fixture classes')
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    if not (args.sdk/PACKAGE/'RuntimeServices.class').is_file() or (args.sdk/MM/'storage/e9.class').exists():
        parser.error('Production classes without host fixtures required')
    run(args.work/'3180', args.sdk, False)
    run(args.work/'3220', args.sdk, True)
