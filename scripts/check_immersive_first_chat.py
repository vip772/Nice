"""Current production first-chat timing and resume regressions; explicit JVM Android/host bodies.
Retained declaration inventory builds doubles only. Raw host DEX is not revalidated here.
No Gradle, APK, ART, device operation or pixel/performance acceptance.
"""
from pathlib import Path
import ast
import hashlib
import json
import os
import subprocess
import tempfile
from custom_balance_fixtures import fixtures as balance
from balance_coexistence_fixtures import extend as base_extend
from profile_extension_fixtures import extend as profile
from message_details_fixtures import extend as message
from swipe_quote_fixtures import extend as swipe
from forward_fixtures import extend as forward
from game_emoji_fixtures import extend as game
from quick_terminate_fixtures import extend as terminate
from home_extension_fixtures import extend as home
from immersive_runtime_fixtures import extend as immersive
from first_chat_fixtures import extend as first_chat

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_payment_installation_budget.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), namespace)
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
fixtures = namespace['fixtures']
fixtures.update(balance())
fixtures = first_chat(immersive(home(terminate(game(forward(swipe(message(profile(base_extend(fixtures, root))))))))))


def sdk_inputs():
    production = [path for folder in ('core', 'runtime', 'script-engine')
                  for path in (root / folder / 'src/main/java').rglob('*')
                  if path.suffix in ('.java', '.kt')]
    return {str(path): hashlib.sha256(path.read_bytes()).hexdigest()
            for path in sorted([*production, *deps, *libs.glob('*.jar')])}


def run(work):
    sdk = work / 'sdk'
    if sdk.exists() and any(sdk.iterdir()):
        raise ValueError('Use a fresh NICE_CHAT_WORK; this suite always compiles current production')
    sdk.mkdir(parents=True, exist_ok=True)
    fingerprint = sdk_inputs()
    cp = ':'.join(map(str, [sdk, *deps]))
    subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(sdk), *map(str, kotlin + java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
    if sdk_inputs() != fingerprint:
        raise ValueError('Production SDK inputs changed during compilation; rerun in a fresh NICE_CHAT_WORK')
    (work / 'sdk-input-sha256.json').write_text(json.dumps(fingerprint, indent=2) + '\n')
    print('PASS all production SDK/API102 types without production substitutions; SHA256 retained', flush=True)
    platform, native, tests = (work / name for name in ('platform', 'native', 'tests'))
    paths = []
    for name, text in fixtures.items():
        path = platform / 'sources' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths += [root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in
              ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
    for folder in ('balance', 'message', 'forward', 'gameemoji', 'terminate', 'home'):
        # SNS fake's dedicated driver needs its own native im.t6 graph and is not a first-chat consumer.
        paths += [path for path in (root / 'scripts/fixtures' / folder).glob('*.java')
                  if path.name != 'SnsFakeSharedChecks.java']
    json_jar = Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar'))
    cp = ':'.join(map(str, [platform, tests, sdk, json_jar, *deps]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(platform), *map(str, paths)], check=True)
    alias = platform / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    exports = 'java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED'
    fixture_root = root / 'scripts/fixtures/immersive'
    subprocess.run(['javac', '--add-exports', exports, '-cp', cp, '-d', str(tests),
                    str(fixture_root / 'ImmersiveNativeFixtures.java')], check=True)
    inventory = root / 'docs/evidence/home-side/immersive-install/host-3180-declarations.json'
    subprocess.run(['java', '--add-exports', exports, '-cp', cp, 'ImmersiveNativeFixtures',
                    str(inventory), str(native)], check=True)
    runtime_cp = ':'.join(map(str, [platform, tests, native, sdk, json_jar, *deps]))
    drivers = ['ImmersiveRuntimeRegressionChecks', 'ImmersiveBackgroundResumeChecks',
               'ImmersiveFirstChatChecks', 'FloatingImmersiveBackgroundHandoffChecks',
               'FloatingUnderlayPaddingChecks']
    # Invoked by ImmersiveRuntimeRegressionChecks; this helper has no main entry point.
    regression_sources = [*drivers, 'ImmersiveWindowOwnershipChecks']
    subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(tests),
                    *[str(fixture_root / (name + '.java')) for name in regression_sources]], check=True)
    for driver in drivers:
        print('RUN ' + driver, flush=True)
        subprocess.run(['java', '-ea', '-Djava.awt.headless=true',
                        '-Dnice.install.source=' + str(root / 'scripts/check_custom_balance.py'),
                        '-Dnice.install.files=' + str(work / driver), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + driver], check=True, timeout=120)
    if sdk_inputs() != fingerprint:
        raise ValueError('Production SDK inputs changed during regressions; SDK stamp identifies compiled inputs')
    print('PASS first-chat and existing resume/shared consumers; JVM boundaries, not ART/pixels', flush=True)


if os.environ.get('NICE_CHAT_WORK'):
    run(Path(os.environ['NICE_CHAT_WORK']))
else:
    with tempfile.TemporaryDirectory(prefix='nice-first-chat-') as temporary:
        run(Path(temporary))
