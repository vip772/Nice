"""Compile current friend-direct/statistics production and exercise real owners on JVM.

Requires a completed production Android/API102 SDK for unchanged dependencies.
Android/3180 calls are explicit doubles. No Gradle/APK, device, or user data.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import os
import subprocess
import tempfile
from floating_install_fixtures import extend as floating
from group_statistics_fixtures import extend as statistics
from friend_direct_fixtures import extend as friends

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path)
    args = parser.parse_args()
    assert (args.sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file(), 'Completed production SDK required'
    source = ROOT / 'scripts/check_immersive_first_chat.py'
    prefix = []
    for node in ast.parse(source.read_text()).body:
        if isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs':
            break
        prefix.append(node)
    ns = {'__file__': str(source)}
    exec(compile(ast.Module(prefix, type_ignores=[]), str(source), 'exec'), ns)
    fixtures = friends(statistics(floating(ns['fixtures'])))
    assert not any(name.startswith('com/nice/') for name in fixtures), 'No Nice production substitutions'
    libs, deps = ns['libs'], ns['deps']
    java = list((ROOT / 'core/src/main/java').rglob('*.java'))
    java += [P / name for name in (
        'RuntimeServices.java', 'SharedChatBindings.java', 'SharedFloatingTargets.java', 'SharedEntryLifecycleTargets.java',
        'host/monet/MonetSurfaceHandoff.java', 'host/monet/MonetUiTheme.java', 'host/monet/MonetColorPolicy.java',
        'host/WindowStatusBarHandoff.java', 'host/WindowLayoutHandoff.java', 'host/HostDirectory.java', 'host/HostEnvironment.java',
        'host/groupstatistics/GroupStatisticsQuery.java', 'host/groupstatistics/GroupStatisticsStore.java',
        'platform/HostRecoverySignals.java', 'features/floating/FloatingExtensionFeature.java',
        'features/floating/FloatingGroupStatisticsFeature.java', 'features/frienddirect/FriendDirectFeature.java')]
    java += sorted((P / 'host/frienddirect').glob('*.java'))
    kotlin = sorted((P / 'host/floating').glob('*.kt')) + sorted((P / 'host/frienddirect').glob('*.kt'))
    drivers = [ROOT / 'scripts/fixtures/floating/FloatingInstallerChecks.java',
               ROOT / 'scripts/fixtures/floating/FloatingNavigationOwner.java',
               ROOT / 'scripts/fixtures/friend-direct/FriendDirectRuntimeChecks.java']
    inputs = [*java, *kotlin, *drivers, Path(__file__), ROOT / 'scripts/friend_direct_fixtures.py',
              ROOT / 'scripts/group_statistics_fixtures.py', ROOT / 'scripts/floating_install_fixtures.py', source]

    def hashes():
        return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}

    def run(work):
        work.mkdir(parents=True, exist_ok=True)
        overlay, platform, tests = (work / name for name in ('current', 'platform', 'tests'))
        for folder in (overlay, platform, tests):
            assert not folder.exists() or not any(folder.iterdir()), 'Use fresh compiler outputs'
            folder.mkdir(parents=True, exist_ok=True)
        before = hashes()
        (work / 'inputs-before.json').write_text(json.dumps(before, indent=2) + '\n')
        result = {'returncode': None, 'sdk': str(args.sdk.resolve()), 'input_count': len(before), 'stages': {},
                  'production_substitutions': False, 'gradle': False, 'apk': False, 'device': False,
                  'boundary': 'Current SDK-compiled Nice production; Android/3180 doubles; not ART/R8/pixels/real decode/performance'}

        def execute(stage, command, timeout=120):
            log = work / (stage + '.log')
            try:
                with log.open('w') as output:
                    process = subprocess.run(command, stdout=output, stderr=subprocess.STDOUT, timeout=timeout)
                code = process.returncode
            except subprocess.TimeoutExpired:
                code = 124
            result['stages'][stage] = {'returncode': code, 'log': str(log)}
            if code:
                result['returncode'] = code
                (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
                print(log.read_text()[-16000:], flush=True)
                raise SystemExit(code)
            print('PASS ' + stage + '; log=' + str(log), flush=True)

        cp = ':'.join(map(str, [overlay, args.sdk, *deps]))
        execute('compile-kotlin', ['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                                  'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                                  '-Xfriend-paths=' + str(args.sdk), '-classpath', cp, '-d', str(overlay), *map(str, kotlin + java)])
        execute('compile-java', ['javac', '--release', '17', '-cp', cp, '-d', str(overlay), *map(str, java)])
        paths = []
        for name, text in fixtures.items():
            path = platform / 'sources' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        runtime_cp = ':'.join(map(str, [platform, tests, overlay, args.sdk,
                                        Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')), *deps]))
        execute('compile-platform', ['javac', '--release', '17', '-cp', runtime_cp, '-d', str(platform), *map(str, paths)])
        execute('compile-tests', ['javac', '--release', '17', '-cp', runtime_cp, '-d', str(tests), *map(str, drivers)])
        execute('runtime', ['java', '-ea', '-Djava.awt.headless=true',
                            '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
                            '-Dnice.install.files=' + str(work / 'files'), '-cp', runtime_cp,
                            'com.nice.mm.runtime.FriendDirectRuntimeChecks'])
        after = hashes()
        result['changed_inputs'] = [name for name in before if before[name] != after[name]]
        result['returncode'] = 0 if before == after else 1
        (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
        assert before == after, 'Current production/checker inputs changed during regression'
        (work / 'inputs.json').write_text(json.dumps(before, indent=2) + '\n')
        print('PASS actual friend-direct/statistics owners, touch, paging and cleanup; JVM boundaries only', flush=True)

    if args.work:
        run(args.work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-friend-direct-runtime-') as temporary:
            run(Path(temporary))


if __name__ == '__main__':
    main()
