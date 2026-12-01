"""Check exact tab/background successful-observer sharing using current real managers and API102.

Requires a completed check_immersive_first_chat.py work directory. This reuses its
SDK/API102 production output and declaration-driven platform/native JVM doubles;
it does not recompile Kotlin, invoke Gradle/APK, use a phone or inspect CI.
"""
from pathlib import Path
import argparse
import json
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--work', type=Path, default=os.environ.get('NICE_MONET_WORK'))
args = parser.parse_args()
if args.work is None:
    parser.error('pass --work or NICE_MONET_WORK for the completed production SDK/JVM work directory')
work = args.work.resolve()

inventory = json.loads((ROOT / 'docs/evidence/home-side/immersive-install/host-3180-declarations.json').read_text())
entry = next(item for item in inventory if item['class'] == 'Lcom/tencent/mm/ui/LauncherUIBottomTabView;')
assert any(item['name'] == 'setTo' and item['signature'] == '(I)V' and item['flags'] & 1
           and not item['flags'] & (8 | 1024) for item in entry['methods'])
print('PASS retained 3180 declaration: LauncherUIBottomTabView.setTo(int):void instance/public; raw DEX is not revalidated', flush=True)

required = [work / 'sdk/com/nice/mm/runtime/RuntimeServices.class',
            work / 'native/com/tencent/mm/ui/LauncherUIBottomTabView.class',
            Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),
            Path('/tmp/nice-stage2/api102.jar'),
            Path('/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar'),
            Path('/tmp/join-json-20240303.jar')]
for path in required:
    if not path.is_file():
        raise FileNotFoundError(f'Completed SDK/declaration fixture output required: {path}')

with tempfile.TemporaryDirectory(prefix='nice-monet-tab-sharing-') as temporary:
    output = Path(temporary)
    dependencies = [output, work / 'platform', work / 'tests', work / 'native', work / 'sdk', *required[2:]]
    classpath = ':'.join(map(str, dependencies))
    sources = sorted((ROOT / 'core/src/main/java').rglob('*.java'))
    sources += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime' / name
                for name in ('SharedChatBindings.java', 'SharedFloatingTargets.java', 'SharedEntryLifecycleTargets.java')]
    sources += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/RuntimeServices.java',
                ROOT / 'scripts/fixtures/monet-sharing/MonetTabSharingChecks.java']
    subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-cp', classpath,
                    '-d', str(output), *map(str, sources)], check=True)
    subprocess.run(['java', '-ea', '-cp', classpath, 'com.nice.mm.runtime.MonetTabSharingChecks'],
                   check=True, timeout=60)
print('PASS actual current core and RuntimeServices exact-target after sharing; no Gradle/APK/device/CI operation', flush=True)
