"""Compile real production against SDK/API102, then run explicit JVM balance/coexistence fixtures.
No Gradle/APK/R8, no live WeChat changes and no device acceptance.
"""
from pathlib import Path
import ast
import hashlib
import json
import subprocess
import tempfile
from custom_balance_fixtures import fixtures as balance_fixtures

root = Path(__file__).resolve().parents[1]
# Reuse reviewed full transfer/redpacket declarations without executing their test suite.
source = root / 'scripts/check_payment_installation_budget.py'
tree = ast.parse(source.read_text())
prefix = []
for node in tree.body:
    if isinstance(node, ast.With):
        break
    prefix.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=prefix, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = namespace['fixtures']
fixtures.update(balance_fixtures())
assert [name for name in fixtures if name.startswith('com/nice/')] == [
    'com/nice/mm/runtime/host/HostDirectory.java'
], 'Only the existing directory-data fixture may substitute a dependency; balance production stays real'

inventory = json.loads((root / 'docs/evidence/custom-balance/host-target-inventory.json').read_text())
# These are declarations from retained host DEX, not fabricated overloads.
for entry in inventory['method_inventory']:
    dex = Path(entry['dex'])
    assert dex.is_file() and hashlib.sha256(dex.read_bytes()).hexdigest() == entry['dex_sha256'], dex
selected = {}
for entry in inventory['method_inventory']:
    methods = []
    for method in entry['methods']:
        signature, name = method['signature'], method['name']
        owner = entry['class']
        chosen = (owner.endswith('/WcPayMoneyLoadingView;') and
                  (name in ('setMoney', 'setFirstMoney', 'setNewMoney') or
                   signature in ('(Ljava/lang/String;Z)V', '(Ljava/lang/String;ZZZ)V')) or (
                  owner.endswith('/TickerView;') and name in ('setText', 'd', 'setTextSize')) or (
                  owner.endswith('/MallWalletSectionCellView;') and name == 'c') or (
                  owner.endswith('/WxCrossServices;') and name == 'startLqtDetailUseCaseWithBalanceInMMProcess'))
        if chosen:
            methods.append(name + signature)
    selected[entry['class']] = methods
assert sum(map(len, selected.values())) == 11
print('PASS retained 3180 DEX hashes and exact 11-target selection', flush=True)

java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
with tempfile.TemporaryDirectory(prefix='nice-custom-balance-') as tmp:
    work = Path(tmp)
    cp = ':'.join(map(str, [work, *deps]))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', tmp,
                    *map(str, kotlin), *map(str, java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', tmp, *map(str, java)], check=True)
    sources = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    sources.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name
                   for name in ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    sources.append(root / 'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java')
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', tmp, *map(str, sources)], check=True)
    runtime_cp = str(Path('/tmp/join-json-20240303.jar')) + ':' + cp
    subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + tmp,
                    '-cp', runtime_cp, 'com.nice.mm.runtime.CustomBalanceRuntimeChecks'], check=True, timeout=60)
print('PASS custom balance actual installer/registry/RuntimeServices and real resource budgets; explicit host/Android/native entry fixtures; no device or performance acceptance')
