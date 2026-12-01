"""Actual floating Header/Footer installers, API102 chains, restore and failure retries.

Reuse an explicitly supplied complete SDK only for unchanged production dependencies.
Recompile current core, resource/shared adapters and all floating Kotlin. Host/platform
methods below are explicit JVM doubles; no Gradle, APK, ART, pixels or performance claim.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import os
import subprocess
import tempfile
from floating_install_fixtures import extend

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk', required=True, type=Path)
parser.add_argument('--work', type=Path)
parser.add_argument('--footer-source', type=Path, help='Explicit original Footer source for a negative control')
parser.add_argument('--floating-ref', help='Compile every floating Kotlin production file from this exact Git commit for a negative control')
parser.add_argument('--shadow-source', type=Path, help='Explicit Shadow production source for a drawing negative control')
parser.add_argument('--suite', choices=('all', 'install', 'recovery', 'rendering', 'shadow'), default='all')
args = parser.parse_args()
assert (args.sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file(), 'Pass a completed production SDK'

# Execute only imports + fixture construction, never its run/build or image/native driver.
source = ROOT / 'scripts/check_immersive_first_chat.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs':
        break
    nodes.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), ns)
fixtures, libs, deps = extend(ns['fixtures']), ns['libs'], ns['deps']
java = list((ROOT / 'core/src/main/java').rglob('*.java'))
java += [P / name for name in ('RuntimeServices.java', 'SharedChatBindings.java', 'SharedFloatingTargets.java', 'SharedEntryLifecycleTargets.java',
                             'host/monet/MonetSurfaceHandoff.java', 'host/monet/MonetUiTheme.java', 'host/monet/MonetColorPolicy.java',
                             'host/WindowStatusBarHandoff.java', 'host/WindowLayoutHandoff.java',
                             'platform/HostRecoverySignals.java', 'features/floating/FloatingExtensionFeature.java')]
kotlin = sorted((P / 'host/floating').glob('*.kt'))
if args.footer_source:
    kotlin = [args.footer_source if path.name == 'FloatingChatFooter.kt' else path for path in kotlin]
if args.shadow_source:
    kotlin = [args.shadow_source if path.name == 'FloatingFooterShadow.kt' else path for path in kotlin]
selected = {'install': 'FloatingInstallerChecks', 'recovery': 'FloatingFooterRecoveryChecks',
            'rendering': 'FloatingFooterRenderingChecks', 'shadow': 'FloatingFooterShadowChecks'}
suites = list(selected.values()) if args.suite == 'all' else [selected[args.suite]]
driver_names = list(dict.fromkeys(['FloatingInstallerChecks', 'FloatingNavigationOwner', *suites]))
drivers = [ROOT / 'scripts/fixtures/floating' / (name + '.java') for name in driver_names]
inputs = [*java, *kotlin, *drivers, Path(__file__), ROOT / 'scripts/floating_install_fixtures.py',
          ROOT / 'scripts/first_chat_fixtures.py', source]


def fingerprints():
    return {str(path.relative_to(ROOT)) if path.is_relative_to(ROOT) else str(path): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}


def run(work):
    work.mkdir(parents=True, exist_ok=True)
    overlay, platform, tests = (work / name for name in ('current', 'platform', 'tests'))
    for folder in (overlay, platform, tests):
        if folder.exists() and any(folder.iterdir()):
            raise ValueError('Use a fresh work folder; this suite never reuses old fixture/current classes')
        folder.mkdir(parents=True, exist_ok=True)
    selected_kotlin = kotlin
    if args.floating_ref:
        assert not (args.footer_source or args.shadow_source), 'Choose either a complete floating ref or an explicit production source'
        commit = subprocess.check_output(['git', 'rev-parse', '--verify', '--end-of-options', args.floating_ref + '^{commit}'], cwd=ROOT, text=True).strip()
        tracked = subprocess.check_output(['git', 'ls-tree', '-r', '--name-only', commit, '--', 'runtime/src/main/java/com/nice/mm/runtime/host/floating'], cwd=ROOT, text=True).splitlines()
        selected_kotlin = []
        for name in tracked:
            if not name.endswith('.kt'): continue
            path = work / 'original' / Path(name).name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(subprocess.check_output(['git', 'show', commit + ':' + name], cwd=ROOT))
            selected_kotlin.append(path)
        print('Negative control: actual floating production Git', commit, flush=True)
        inputs.extend(selected_kotlin)
    if args.shadow_source:
        print('Negative control: explicit shadow production source', args.shadow_source, flush=True)
    before = fingerprints()
    # Compile against Android SDK signatures first, preserving real binary method owners.
    sdk_cp = ':'.join(map(str, [overlay, args.sdk, *deps]))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', sdk_cp, '-d', str(overlay),
                    *map(str, selected_kotlin + java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', sdk_cp, '-d', str(overlay), *map(str, java)], check=True)
    paths = []
    for name, text in fixtures.items():
        path = platform / 'sources' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    runtime_cp = ':'.join(map(str, [platform, tests, overlay, args.sdk,
                                    Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')), *deps]))
    subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(platform), *map(str, paths)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(tests), *map(str, drivers)], check=True)
    for suite in suites:
        subprocess.run(['java', '-ea', '-Djava.awt.headless=true', '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
                        '-Dnice.install.files=' + str(work / 'files'), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=120)
    if before != fingerprints():
        raise ValueError('Inputs changed during regression; rerun fresh against the final current sources')
    import json
    (work / 'input-sha256.json').write_text(json.dumps(before, indent=2) + '\n')
    print('PASS actual floating production installers/restoration; current source SHA256 retained; explicit JVM platform/host/API102 bodies, not ART/pixels/performance', flush=True)


if args.work:
    run(args.work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-floating-install-') as temporary:
        run(Path(temporary))
