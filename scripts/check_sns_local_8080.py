"""Install all three local-only moments owners with isolated per-build JVM doubles."""
import argparse
import json
import os
from pathlib import Path
import subprocess

import check_forward
from sns_menu_fixtures import extend
from fixtures.sns_local.doubles import local_sources

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
FIXTURES = ROOT / 'scripts/fixtures'


def compile_production(work, sdk):
    manifest = json.loads((sdk / 'validation.json').read_text())
    if manifest['result'] != 'PASS' or manifest['compiler_result']['returncode'] or manifest['changed_inputs']:
        raise ValueError('Expected a successful SDK dependency build')
    current = work / 'production'
    current.mkdir(parents=True)
    deps = [current, manifest['classes_dir'], *manifest['dependencies']]
    cp = os.pathsep.join(map(str, deps))
    java = [*(ROOT / 'core/src/main/java').rglob('*.java'), *RUNTIME.glob('Shared*.java')]
    java += [RUNTIME / name for name in ('RuntimeServices.java', 'host/HostEnvironment.java',
             'host/versions/HostCapabilityManifest.java', 'host/snsfake/LocalPostIds.java',
             'host/sns/SnsDetailChecks.java', 'host/sns/SnsImproveUpdates.java', 'config/SnsFakeConfigProtocol.java')]
    kotlin = [*(RUNTIME / 'features/snsfake').glob('*.kt'), *(RUNTIME / 'host/snsfake').glob('*.kt')]
    kotlin += [RUNTIME / 'host/forward' / (name + '.kt') for name in (
        'ForwardHost', 'ForwardTargets', 'ForwardResources', 'ForwardContacts', 'ForwardUi', 'SnsContextMenuLocator',
        'SnsForwardMenus', 'SnsForwardContentResolver', 'SnsForwardLocalMediaLocator', 'SnsForwardNativeMediaLocator')]
    libs = os.pathsep.join(map(str, check_forward.libs.glob('*.jar')))
    subprocess.run(['java', '-Xmx480m', '-cp', libs, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-Xfriend-paths=' + manifest['classes_dir'],
                    '-Xplugin=' + str(check_forward.libs / 'kotlin-compose-compiler-plugin-embeddable-2.4.0.jar'),
                    '-classpath', cp, '-d', current, *kotlin, *java], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', current, *java], check=True)
    print(f'PASS targeted SDK/API102 {len(java)} Java, {len(kotlin)} Kotlin, dependencies from {sdk}', flush=True)
    return deps


def run_profile(work, deps, modern, candidate):
    folder = work / ('3220' if modern else '3180')
    cp = os.pathsep.join(map(str, [folder, os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar'), *deps]))
    sources = local_sources(extend(check_forward.fixtures, modern), modern)
    shared = (FIXTURES / 'forward/SnsFakeSharedChecks.java').read_text()
    sources['SnsFakeSharedChecks.java'] = shared.replace('im.t6', 'lm.t6') if modern else shared
    sources['SnsLocalChecks.java'] = (FIXTURES / 'sns_local/SnsLocalChecks.java').read_text()
    paths = [ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
    paths.append(FIXTURES / 'balance/CustomBalanceRuntimeChecks.java')
    for name, text in sources.items():
        path = folder / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', folder, *paths], check=True)
    for suite in ('SnsFakeSharedChecks', 'SnsLocalChecks'):
        subprocess.run(['java', '-ea', '-Dnice.install.files=' + str(folder / 'host-files'),
                        '-cp', cp, 'com.nice.mm.runtime.' + suite, folder.name,
                        'candidate' if modern and candidate else 'manifest'], check=True, timeout=120)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--candidate', action='store_true', help='Add only the three SNS local capabilities in the 3220 test JVM')
    args = parser.parse_args()
    args.work.mkdir(parents=True, exist_ok=False)
    dependencies = compile_production(args.work, args.sdk)
    for current_profile in (False, True):
        run_profile(args.work, dependencies, current_profile, args.candidate)
