"""SDK directional Java/API102 checks; does not invoke Gradle or build an APK."""
from pathlib import Path
import argparse
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument('--android-jar', type=Path, required=True)
parser.add_argument('--api-jar', type=Path, required=True)
parser.add_argument('--dexmaker-jar', type=Path, required=True)
parser.add_argument('--dexkit-jar', type=Path, required=True)
parser.add_argument('--kotlin-jar', type=Path, required=True)
args = parser.parse_args()
for dependency in (args.android_jar, args.api_jar, args.dexmaker_jar, args.dexkit_jar, args.kotlin_jar):
    if not dependency.is_file():
        parser.error(f'Missing dependency: {dependency}')
sources = list((root / 'core/src/main/java').rglob('*.java'))
sources += list((root / 'runtime/src/main/java').rglob('*.java'))
sources += list((root / 'runtime/src/test/java').rglob('*.java'))
classpath = ':'.join(map(str, (args.android_jar, args.api_jar, args.dexmaker_jar, args.dexkit_jar, args.kotlin_jar)))
with tempfile.TemporaryDirectory(prefix='nice-sdk-') as output:
    subprocess.run(['javac', '--release', '17', '-cp', classpath, '-d', output,
                    *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', output + ':' + classpath,
                    'com.nice.mm.runtime.RuntimeHookChecks'], check=True)
print('PASS: core/runtime Android SDK + official API102 directional compilation (no APK build)')