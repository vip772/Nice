"""Real registry/owner/source/card renderer. Explicit Android/3180 bodies, never ART/pixel acceptance."""
import argparse
from pathlib import Path
import subprocess
from sdk_validation import load_sdk
from sns_card_fixtures import fixtures, ROOT
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
parser.add_argument('--work', type=Path, required=True)
args = parser.parse_args()
classes, dependencies = load_sdk(args.sdk_classes)
work = args.work.resolve()
work.mkdir(parents=True, exist_ok=False)
platform, tests = work / 'platform', work / 'tests'
platform.mkdir(); tests.mkdir()
paths = []
for name, text in fixtures().items():
    path = work / 'src' / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)
    paths.append(path)
cp = ':'.join(map(str, [tests, platform, classes, Path('/tmp/join-json-20240303.jar'), *dependencies]))
subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(platform), *map(str, paths)], check=True)
drivers = [ROOT / 'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
           ROOT / 'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java',
           ROOT / 'scripts/fixtures/sns_card/SnsCardChecks.java',
           ROOT / 'scripts/fixtures/sns_card/SnsCardIntegrationChecks.java']
subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(tests), *map(str, drivers)], check=True)
for suite in ('SnsCardChecks', 'SnsCardIntegrationChecks'):
    subprocess.run(['java', '-ea', '-cp', cp, 'com.nice.mm.runtime.' + suite], check=True, timeout=120)
load_sdk(args.sdk_classes)
(work / 'classpath.txt').write_text(cp)
print('PASS current-source Moments card checks; Android/native method bodies are doubles, not device acceptance')
