"""Full mention/recall + payment/balance installation under one RuntimeServices budget.
Compiles production against SDK/API102. Android/WeChat entry bodies are explicit fixtures.
No Gradle, APK, R8 or device acceptance.
"""
from pathlib import Path
import ast
import subprocess
import tempfile
from balance_coexistence_fixtures import extend

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = extend(namespace['fixtures'], root)
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
with tempfile.TemporaryDirectory(prefix='nice-full-coexistence-') as temporary:
    work = Path(temporary)
    cp = ':'.join(map(str, [work, *deps]))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', temporary,
                    *map(str, kotlin), *map(str, java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', temporary, *map(str, java)], check=True)
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend(root / 'scripts/fixtures/balance' / name for name in (
        'CustomBalanceRuntimeChecks.java', 'BalanceCoexistenceChecks.java', 'ModificationBudgetChecks.java', 'ScriptPluginInstallationChecks.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', temporary, *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    runtime_cp = '/tmp/join-json-20240303.jar:' + cp
    for suite in ('ModificationBudgetChecks', 'CustomBalanceRuntimeChecks', 'PaymentInstallationBudgetChecks', 'BalanceCoexistenceChecks', 'ScriptPluginInstallationChecks'):
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + temporary,
                        '-cp', runtime_cp, 'com.nice.mm.runtime.' + suite], check=True, timeout=60)
print('PASS full production coexistence and exact physical-owner budgets; SDK/API102 and JVM fixtures only, no device acceptance')
