"""Full mention/recall/message + payment/balance under one RuntimeServices budget.
Production compiles against SDK/API102. Separate platform graphs preserve the existing
payment fixtures' synchronous delivery and the message UI's explicit queued delivery.
No Gradle, APK, R8 or device acceptance.
"""
from pathlib import Path
import ast
import argparse
from sdk_validation import load_sdk
import subprocess
import tempfile
from balance_coexistence_fixtures import extend
from profile_extension_fixtures import extend as profile_extend
from message_details_fixtures import extend as message_extend
from swipe_quote_fixtures import extend as swipe_extend

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, help='Reuse a verified full SDK compilation for runtime checks')
args = parser.parse_args()
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = extend(namespace['fixtures'], root)
complete = swipe_extend(message_extend(profile_extend(fixtures), worker_sender=False))
# The native composer signature needs storage.y3, and HostEnvironment reads PackageInfo.versionName.
# Share only those declarations: the payment graph must keep synchronous delivery.
for name in ('com/tencent/mm/storage/y3.java', 'android/content/pm/PackageInfo.java'):
    fixtures[name] = complete[name]
# Preserve both payment guards. No network or business send is allowed on installation.
for name in ('gp0/j1.java', 'com/tencent/mm/modelbase/r1.java'):
    complete[name] = fixtures[name]
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
with tempfile.TemporaryDirectory(prefix='nice-full-coexistence-') as temporary:
    work = Path(temporary)
    if args.sdk_classes:
        sdk, deps = load_sdk(args.sdk_classes)
    else:
        sdk = work / 'sdk'
        sdk.mkdir()
        sdk_cp = ':'.join(map(str, [sdk, *deps]))
        subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', sdk_cp, '-d', str(sdk),
                        *map(str, kotlin), *map(str, java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', sdk_cp, '-d', str(sdk), *map(str, java)], check=True)
    graphs = (
        ('payment', fixtures, ('ModificationBudgetChecks', 'CustomBalanceRuntimeChecks',
                               'PaymentInstallationBudgetChecks', 'ScriptPluginInstallationChecks')),
        ('complete', complete, ('BalanceCoexistenceChecks',)),
    )
    for name, declarations, suites in graphs:
        graph = work / name
        graph.mkdir()
        cp = ':'.join(map(str, [graph, sdk, *deps]))
        paths = []
        for relative, text in declarations.items():
            path = graph / 'fixtures' / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / relative for relative in (
            'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
        drivers = set(suites) | {'CustomBalanceRuntimeChecks'}
        paths.extend(root / 'scripts/fixtures/balance' / (driver + '.java') for driver in sorted(drivers)
                     if driver != 'PaymentInstallationBudgetChecks')
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(graph), *map(str, paths)], check=True)
        alias = graph / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
        alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
        runtime_cp = '/tmp/join-json-20240303.jar:' + cp
        for suite in suites:
            subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(graph),
                            '-Dnice.profile.files=' + str(graph / 'profile-files'),
                            '-cp', runtime_cp, 'com.nice.mm.runtime.' + suite], check=True, timeout=60)
print('PASS full production coexistence and exact physical-owner budgets; SDK/API102 and JVM fixtures only, no device acceptance')
