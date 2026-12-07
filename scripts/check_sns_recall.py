"""Production SNS installer/codec/sharing regressions. No Gradle, APK or device access.
Run: PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_sns_recall.py
NICE_SNS_WORK keeps compiled artifacts; NICE_SNS_SKIP_SDK=1 reuses its SDK explicitly.
"""
from pathlib import Path
import ast
import hashlib
import importlib.util
import json
import os
import shutil
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_payment_joint_sdk.py'
prefix = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    prefix.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(prefix, type_ignores=[]), str(source), 'exec'), ns)
java, kotlin, libs, deps = (ns[key] for key in ('java', 'kotlin', 'libs', 'deps'))

def run(work):
    if os.environ.get('NICE_SDK_CLASSES'):
        from sdk_validation import load_sdk
        sdk, checked_deps = load_sdk(Path(os.environ['NICE_SDK_CLASSES']))
        run_suites(work, sdk, checked_deps)
        return
    sdk, tests, install = (work / name for name in ('sdk', 'runtime-tests', 'install'))
    fingerprint = {str(path): hashlib.sha256(path.read_bytes()).hexdigest()
                   for path in sorted([*java, *kotlin, *deps])}
    stamp = work / 'sdk-input-sha256.json'
    reuse = os.environ.get('NICE_SNS_SKIP_SDK') == '1'
    if reuse:
        if not stamp.is_file() or json.loads(stamp.read_text()) != fingerprint:
            raise ValueError('SDK inputs changed or stamp missing; run without NICE_SNS_SKIP_SDK')
    else:
        stamp.unlink(missing_ok=True)
        if sdk.exists():
            shutil.rmtree(sdk)
    for path in (sdk, tests, install):
        path.mkdir(parents=True, exist_ok=True)
    cp = ':'.join(map(str, [sdk, *deps]))
    if not reuse:
        subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                        *map(str, kotlin + java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
        stamp.write_text(json.dumps(fingerprint, indent=2) + '\n')
        print('PASS all production core/runtime/script SDK/API102 types; zero production substitutions', flush=True)
    else:
        assert (sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file(), 'SDK reuse requires previous full compile'
        print('REUSE SDK with matching production/dependency SHA256; not a fresh production compile', flush=True)
    run_suites(work, sdk, deps)
def run_suites(work, sdk, deps):
    tests, install = work / 'runtime-tests', work / 'install'
    tests.mkdir(parents=True, exist_ok=True); install.mkdir(parents=True, exist_ok=True)
    cp = ':'.join(map(str, [sdk, *deps]))
    paths = [p for p in (root / 'runtime/src/test/java').rglob('*.java')
             if p.parent.name != 'plugin' and p.name not in ('TransferInstallationBudgetChecks.java',
                 'PaymentInstallationBudgetChecks.java', 'PluginServiceChecks.java', 'PluginHostChecks.java')]
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(tests), *map(str, paths)], check=True)
    runtime_cp = str(tests) + ':' + os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar') + ':' + cp
    spec = importlib.util.spec_from_file_location('sns_fixtures', root / 'scripts/fixtures/sns/install_fixtures.py')
    fixtures = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(fixtures)
    declarations = []
    for name, text in fixtures.extend(root).items():
        target = install / 'fixtures' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text)
        declarations.append(target)
    declarations.extend((root / 'scripts/fixtures/sns').glob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(install), *map(str, declarations)], check=True)
    for suite in ('SnsInstallChecks', 'SnsSharingChecks', 'SnsRefreshChecks', 'SnsReplacementChecks', 'SnsImproveChecks', 'SnsStartupChecks', 'SnsWriteChecks'):
        subprocess.run(['java', '-cp', str(install) + ':' + runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=120)
    print('PASS SNS production installer, reflection codec, deletion evidence and shared adapters; native bodies are explicit JVM doubles', flush=True)

if os.environ.get('NICE_SNS_WORK'):
    work = Path(os.environ['NICE_SNS_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    if os.environ.get('NICE_SNS_SKIP_SDK') == '1':
        raise ValueError('NICE_SNS_SKIP_SDK requires NICE_SNS_WORK')
    with tempfile.TemporaryDirectory(prefix='nice-sns-recall-') as temporary:
        run(Path(temporary))
