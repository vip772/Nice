"""Real quick-read installer, drag and worker against synthetic 3180/3220 host bodies."""
import argparse
import json
from pathlib import Path
import subprocess

from chat_utility_fixtures import extend
from check_forward import fixtures as base

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
TESTS = ROOT / 'scripts/fixtures'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
parser.add_argument('--work', type=Path, required=True)
parser.add_argument('--candidate', action='store_true', help='Test the unpublished QUICK_READ contract on 3220 only')
args = parser.parse_args()
meta = json.loads((args.sdk_classes / 'validation.json').read_text())
assert meta['result'] == 'PASS' and not meta['changed_inputs']
baseline = Path(meta['classes_dir'])
current = args.work.resolve() / 'current'
current.mkdir(parents=True, exist_ok=False)
cp = ':'.join(map(str, [current, baseline, *meta['dependencies']]))
java = list((ROOT / 'core/src/main/java').rglob('*.java'))
java += [P / name for name in ('RuntimeServices.java', 'SharedHomeSurfaceTargets.java', 'SharedChatBindings.java',
         'SharedForwardTargets.java', 'platform/MessageStorage.java', 'host/versions/HostCapabilityManifest.java')]
kotlin = [s for folder in ('features/quickread', 'host/quickread') for s in (P / folder).glob('*.kt')]
libs = ':'.join(map(str, Path('/tmp/pl-kotlin-libs').glob('*.jar')))
subprocess.run(['java', '-Xmx512m', '-cp', libs, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib',
                '-no-reflect', '-jvm-target', '17', '-Xfriend-paths=' + str(baseline), '-classpath', cp,
                '-d', current, *kotlin, *java], check=True)
subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', current, *java], check=True)

# Compile the common platform once, including the existing drag and fallback checks. The
# active host types below replace only the tiny ABI used by this installer on 3220.
platform = current.parent / 'platform'
values = extend(base)
for folder in ('balance', 'message', 'forward', 'forward/im', 'chatutilities'):
    for source in (TESTS / folder).glob('*.java'):
        if source.name != 'ChatBinding8080Checks.java':
            values[str(source.relative_to(ROOT))] = source.read_text()
for name in ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'):
    values[name] = (ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name).read_text()
for name in ('scripts/fixtures/forward/ForwardChecks.java', 'scripts/fixtures/chatutilities/ChatUtilityRuntimeChecks.java'):
    assert '.apply(values,3180)' in values[name]
    values[name] = values[name].replace('.apply(values,3180)', '.apply(values,QuickReadProfileChecks.ENV)')
values['QuickReadProfileChecks.java'] = (TESTS / 'quickread/QuickReadProfileChecks.java').read_text()


def compile_fixture(folder, sources, classpath):
    paths = []
    for name, text in sources.items():
        path = folder / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    subprocess.run(['javac', '--release', '17', '-cp', classpath, '-d', folder, *paths], check=True)


compile_fixture(platform, values, cp)
for profile in ('V8078_3180', 'V8080_3220'):
    modern = profile == 'V8080_3220'
    output = current.parent / profile
    test_cp = ':'.join(map(str, [output, platform, '/tmp/join-json-20240303.jar', cp]))
    if modern:
        # h2 exposes no 8078 getters. The old storage class name f9 now denotes a message.
        replacements = {
            'eq0/a.java': 'package eq0; public interface a {}',
            'gp3/c4.java': 'package gp3; public interface c4 extends eq0.a {}',
            'zp0/j1.java': '''package zp0; public class j1 {
                public static eq0.a v(Class<?> key) {
                    if(key != gp3.c4.class) throw new AssertionError("service key");
                    return new com.tencent.mm.plugin.messenger.foundation.h2();
                }}''',
            'com/tencent/mm/plugin/messenger/foundation/h2.java': '''package com.tencent.mm.plugin.messenger.foundation;
                public class h2 implements gp3.c4 {
                    public com.tencent.mm.storage.m4 Hj(){return new com.tencent.mm.storage.m4();}
                    public com.tencent.mm.storage.g9 Oj(){return new com.tencent.mm.storage.g9();}
                }''',
            'com/tencent/mm/storage/m4.java': values['com/tencent/mm/storage/l4.java'].replace('class l4', 'class m4'),
            'lm/d8.java': '''package lm; public class d8 {
                public long field_msgId = 7; public String field_content = "voice:3200:0"; public boolean o;
                public void a1(String text){field_content=text; o=true;}
            }''',
            'com/tencent/mm/storage/f9.java': '''package com.tencent.mm.storage; public class f9 extends lm.d8 {
                @Override public void a1(String text){super.a1(text);}
            }''',
            'com/tencent/mm/storage/g9.java': '''package com.tencent.mm.storage; public class g9 {
                public static f9 message; public static boolean reject; public static int saves;
                public String mb(String user){return "message";}
                public f9 U3(String user,long server){
                    if(!user.equals("c")||server!=55)throw new AssertionError("wrong lookup");return message;
                }
                public int Qd(long id,f9 value){
                    if(id!=7 || value!=message || !value.o || !"voice:3200:1".equals(value.field_content))
                        throw new AssertionError("dirty content not serialized");
                    saves++;return reject?0:1;
                }
            }''',
            'ChatUtilityRuntimeChecks.java': values['scripts/fixtures/chatutilities/ChatUtilityRuntimeChecks.java']
                .replace('com.tencent.mm.storage.l4.marked', 'com.tencent.mm.storage.m4.marked'),
            'QuickReadNativeChecks.java': (TESTS / 'quickread/QuickReadNativeChecks.java').read_text(),
        }
        compile_fixture(output, replacements, test_cp)
    subprocess.run(['java', '-ea', '-Dnice.install.files=' + str(output / 'files'), '-Dnice.profile=' + profile,
                    '-Dnice.candidate=' + str(args.candidate and modern).lower(), '-cp', test_cp,
                    'com.nice.mm.runtime.QuickReadProfileChecks'], check=True, timeout=90)
