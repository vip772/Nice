"""Rebuild swipe and its shared contracts, then exercise each reviewed host ABI separately."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess

import check_swipe_quote as swipe

ROOT = swipe.root
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
PACKAGE = 'com/nice/mm/runtime/'


def production(work, sdk):
    meta = json.loads((sdk / 'validation.json').read_text())
    if meta['result'] != 'PASS' or meta['compiler_result']['returncode'] or meta['changed_inputs']:
        raise ValueError('Expected a successful SDK dependency build')
    baseline = Path(meta['classes_dir'])
    out = work / 'current'
    out.mkdir(parents=True)
    cp = os.pathsep.join(map(str, [out, baseline, *meta['dependencies']]))
    java = [*(ROOT / 'core/src/main/java').rglob('*.java'), *RUNTIME.glob('Shared*.java'),
            *(RUNTIME / 'host/swipe').glob('*.java')]
    java += [RUNTIME / name for name in ('RuntimeServices.java', 'host/HostEnvironment.java',
        'host/versions/HostCapabilityManifest.java', 'host/chat/ChatBindingContract.java',
        'platform/MessageStorage.java', 'host/payment/PaymentNetwork.java', 'host/payment/PaymentXmlSender.java')]
    kt = [*(RUNTIME / 'host/swipe').glob('*.kt'), *(RUNTIME / 'features/swipe').glob('*.kt'),
          RUNTIME / 'host/voice/VoiceAccount.kt', RUNTIME / 'host/voice/VoiceMediaBindings.kt']
    libs = os.pathsep.join(map(str, swipe.libs.glob('*.jar')))
    plugin = next(swipe.libs.glob('kotlin-compose-compiler-plugin-embeddable-*.jar'))
    subprocess.run(['java', '-Xmx512m', '-cp', libs, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-Xplugin=' + str(plugin),
                    '-Xfriend-paths=' + str(baseline), '-classpath', cp, '-d', out, *kt, *java], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', out, *java], check=True)
    print('PASS current SDK/API102 swipe inputs:', len(java), 'Java,', len(kt), 'Kotlin. Other dependencies:', sdk, flush=True)
    return cp


def host(modern):
    files = dict(swipe.fixtures)
    footer = 'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'
    files[footer] = files[footer].replace('public void U0(boolean value){}', '')
    driver = PACKAGE + 'SwipeQuoteChecks.java'
    files[driver] = (ROOT / 'scripts/fixtures/swipe/SwipeQuoteChecks.java').read_text()
    files[PACKAGE + 'CustomBalanceRuntimeChecks.java'] = (ROOT / 'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java').read_text()
    for name in ('PaymentInstallationBudgetChecks', 'TransferInstallationBudgetChecks'):
        path = PACKAGE + name + '.java'
        files[path] = (ROOT / 'runtime/src/test/java' / path).read_text()
    if not modern:
        return files
    # Video repeat passes the record token directly to MsgRetransmitUI. No path service is needed.
    del files['ab5/q.java'], files['qi0/d.java']
    files['ph5/n0.java'] = files['ph5/n0.java'].replace('if(type==ab5.q.class)return new qi0.d();', '')
    # Do not place 3180 classes on the 3220 classpath. Change only host declarations and fixture callers.
    names = {'vv5': 'qw5', 'xl5': 'nm5', 'am5': 'qm5', 'hn5': 'xn5', 'E0': 'C0', 'F0': 'D0',
             'e9': 'f9', 'f9': 'g9', 'O3': 'U3', 'Za': 'mb', 'tn3': 'gp3', 'lp0': 'eq0', 'gp0': 'zp0',
             'lj': 'Oj', 'b41': 'w41', 'y1': 'z1', 'p95': 'ga5', 'V1': 'I1', 'i7': 'D7',
             'ph5': 'fi5', 'rn3': 'ep3', 'wb0': 'mc0', 'Dj': 'gk', 'tj': 'Xj', 'dx0': 'xx0',
             'v61': 'q71', 'd1': 'e1', 'c1': 'd1', 'ou5': 'jv5', 'qv': 'vv', 'pv': 'uv',
             'ej': 'Hj', 'l51': 'g61', 'l0': 'k0', 'C2': 'M2', 'r1': 's1', 'm1': 'n1'}
    tokens = re.compile(r'\b(' + '|'.join(names) + r')\b')
    def translate(text):
        return tokens.sub(lambda m: names[m[0]], text)
    mapped = {}
    for name, text in files.items():
        if name.startswith(('android/', 'androidx/')):
            mapped[name] = text
            continue
        if name.endswith('ChattingUIFragment.java') or name == driver:
            text = re.sub(r'\ba1\b', 'Z0', text).replace('void c1()', 'void b1()')
            text = text.replace('getMethod("c1")', 'getMethod("b1")')
        if name == 'l51/b1.java':
            name, text = name.replace('b1', 'a1'), text.replace('class b1 ', 'class a1 ')
        if name.endswith('pluginsdk/model/app/k0.java'):
            text = text.replace(' M(dx0.r ', ' O(dx0.r ')
        mapped[translate(name)] = translate(text)
    return mapped


def run_profile(out, cp, modern):
    files = host(modern)
    paths = []
    for name, text in files.items():
        path = out / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    json_jar = os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')
    runtime_cp = os.pathsep.join([str(out), str(xml), json_jar, cp])
    subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', out, *paths], check=True)
    if not modern:
        alias = out / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
        alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    subprocess.run(['java', '-ea', f'-Dnice.swipe.modern={str(modern).lower()}',
        f'-Dnice.install.source={swipe.source}', f'-Dnice.install.files={out}', f'-Dnice.profile.files={out}/profile-files',
        '-cp', runtime_cp, 'com.nice.mm.runtime.SwipeQuoteChecks'], check=True, timeout=150)
    print('PASS swipe', out.name, 'JVM checks with Android, host and media doubles', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True, help='SDK dependency build containing validation.json')
    parser.add_argument('--work', type=Path, required=True, help='Fresh output directory')
    args = parser.parse_args()
    args.work.mkdir(parents=True, exist_ok=False)
    deps = production(args.work, args.sdk)
    for current in (False, True):
        run_profile(args.work / ('3220' if current else '3180'), deps, current)
