"""Compile and execute real toolbar owners against explicit Android/3180/3220/API102 bodies.

--sdk is only an explicitly approved dependency directory. Current core, all Shared*
adapters, RuntimeServices and every toolbar owner/helper are recompiled. A supplied
--runtime-source is a real saved production source for a failure control. This suite
does not build an APK or provide Android/R8/ART/pixel/network/performance acceptance.
"""
from pathlib import Path
import argparse
import hashlib
import json
from check_chat_toolbar import Checks, ROOT, RUNTIME, CORE, FIXTURES
from check_message_menu_grid import kotlin_environment
from fixtures.chattoolbar.action_fixtures import sources as platform_sources


def run(checks, work, sdk, suite='all', runtime_source=None, candidate=False):
    if not (sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file():
        raise AssertionError('--sdk must name an explicitly approved completed dependency directory')
    current = work / 'current'
    current.mkdir(parents=True, exist_ok=False)
    jars, stdlib = kotlin_environment(Path('/tmp/pl-kotlin-libs'))
    deps = [Path('/usr/lib/android-sdk/platforms/android-36/android.jar'), Path('/tmp/nice-stage2/api102.jar'), *stdlib]
    kotlin = sorted((RUNTIME / 'host/chattoolbar').glob('*.kt'))
    kotlin.append(RUNTIME / 'features/chattoolbar/ChatToolbarFeature.kt')
    if runtime_source:
        kotlin = [runtime_source if path.name == 'ChatToolbarRuntime.kt' else path for path in kotlin]
    java = sorted(CORE.rglob('*.java')) + sorted(RUNTIME.glob('Shared*.java'))
    java += [RUNTIME / name for name in ('RuntimeServices.java', 'host/HostEnvironment.java', 'host/HostDirectory.java',
             'host/HostDomains.java', 'host/payment/PaymentTextSender.java', 'host/payment/PaymentNetwork.java',
             'host/monet/MonetUiTheme.java', 'platform/HostRecoverySignals.java', 'host/versions/HostCapabilityManifest.java',
             'config/EmojiChoiceProtocol.java', 'config/ReceiverTransport.java')]
    inputs = [*java, *kotlin, FIXTURES / 'NativeActionChecks.java', FIXTURES / 'action_fixtures.py', Path(__file__)]
    before = {str(path): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}
    (work / 'input-sha256.json').write_text(json.dumps(before, indent=2) + '\n')
    manifest = {'approved_dependency_directory': str(sdk), 'current_core_shared_runtime_and_all_toolbar_recompiled': True,
                'runtime_source': str(runtime_source or RUNTIME / 'host/chattoolbar/ChatToolbarRuntime.kt'),
                'production_substitutions': False, 'toolbar_candidate_3220': candidate,
                'boundary': 'Explicit JVM Android/host/API102 bodies; no APK/ART/R8/pixels/network/performance acceptance'}
    (work / 'scope.json').write_text(json.dumps(manifest, indent=2) + '\n')
    cp = ':'.join(map(str, [current, sdk, *deps]))
    checks.command(['java', '-Xmx384m', '-cp', ':'.join(map(str, jars)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', cp, '-d', current, *kotlin, *java], 'owner-sdk-kotlin', 240)
    checks.command(['javac', '--release', '17', '-encoding', 'UTF-8', '-cp', cp, '-d', current, *java], 'owner-sdk-java')
    for modern in (False, True):
        run_profile(checks, work, current, sdk, deps, suite, modern, candidate)
    after = {str(path): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}
    if before != after:
        raise AssertionError('Target inputs changed during owner verification; rerun against the stable final target sources')
    (work / 'input-sha256.json').write_text(json.dumps(before, indent=2) + '\n')
    print('PASS actual toolbar owner/actions; current target sources compiled, reused dependency scope in ' + str(work / 'scope.json'), flush=True)


def run_profile(checks, work, current, sdk, deps, suite, modern, candidate):
    tag = '3220' if modern else '3180'
    prefix = 'owner-' + tag + '-'
    platform, tests = work / tag / 'platform', work / tag / 'tests'
    for path in (platform, tests):
        path.mkdir(parents=True, exist_ok=False)
    generated = []
    for name, text in platform_sources(ROOT, modern).items():
        path = work / tag / 'platform-src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        generated.append(path)
    runtime_cp = ':'.join(map(str, [platform, tests, current, sdk, Path('/tmp/join-json-20240303.jar'), *deps]))
    checks.command(['javac', '--release', '17', '-encoding', 'UTF-8', '-cp', runtime_cp, '-d', platform, *generated], prefix + 'platform-compile')
    driver = FIXTURES / 'NativeActionChecks.java'
    if modern:
        # Same assertions, only the host stub types used to observe the synthetic request change.
        text = driver.read_text().replace('gp0.j1.Database', 'gg5.k0').replace('gp0.j1.', 'zp0.j1.')
        driver = work / tag / 'NativeActionChecks.java'
        driver.write_text(text.replace('com.tencent.mm.modelbase.r1.', 'com.tencent.mm.modelbase.s1.'))
    checks.command(['javac', '--release', '17', '-encoding', 'UTF-8', '-cp', runtime_cp, '-d', tests, driver], prefix + 'driver-compile')
    selected = (suite,) if isinstance(suite, str) else tuple(suite)
    selected = ('actions', 'owner', 'replies', 'inflight', 'recovery') if 'all' in selected else tuple(dict.fromkeys(selected))
    # Each suite gets an independent JVM/static budget domain. A failure remains a failure.
    for name in selected:
        checks.command(['java', '-ea', '-Dnice.toolbar.modern=' + str(modern).lower(),
                        '-Dnice.candidate=' + str(candidate and modern).lower(),
                        '-Dnice.install.source=' + str(Path(__file__)), '-Dnice.install.files=' + str(work / tag / 'files'),
                        '-cp', runtime_cp, 'fixture.NativeActionChecks', name], prefix + name, 180)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--suite', choices=('all', 'actions', 'cached', 'close', 'owner', 'replies', 'inflight', 'recovery'), nargs='+', default=('all',))
    parser.add_argument('--runtime-source', type=Path)
    parser.add_argument('--candidate', action='store_true', help='Isolate the unpublished CHAT_TOOLBAR capability on 3220')
    parser.add_argument('--report-dir', type=Path, required=True)
    args = parser.parse_args()
    args.work.mkdir(parents=True, exist_ok=False)
    run(Checks(args.report_dir), args.work, args.sdk, args.suite, args.runtime_source, args.candidate)
