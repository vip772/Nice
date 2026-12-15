"""Current-source balance overlay and dual-profile JVM regression; no full SDK/APK claim."""
from pathlib import Path
import ast
import json
import subprocess
import tempfile
from custom_balance_fixtures import fixtures as balance_fixtures

ROOT = Path(__file__).resolve().parents[1]
SDK = Path('/tmp/nice-wechat8080-sdk-final')
receipt = json.loads((SDK / 'validation.json').read_text())
deps = [Path(p) for p in receipt['dependencies']]
classes = Path(receipt['classes_dir'])
libs = Path('/tmp/pl-kotlin-libs')
source = ROOT / 'scripts/check_payment_installation_budget.py'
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
# The native 3220 names differ only in the wallet cell model/callback parameter types.
fixtures['gd5/ss6.java'] = fixtures['pc5/zr6.java'].replace('package pc5;', 'package gd5;').replace('zr6', 'ss6')
fixtures['vd1/z0.java'] = fixtures['ad1/z0.java'].replace('package ad1;', 'package vd1;')
fixtures['com/tencent/mm/plugin/wallet_core/utils/n2.java'] = fixtures['com/tencent/mm/plugin/wallet_core/utils/j2.java'].replace('class j2', 'class n2')
cell = fixtures['com/tencent/mm/plugin/mall/ui/MallWalletSectionCellView.java']
fixtures['com/tencent/mm/plugin/mall/ui/MallWalletSectionCellView.java'] = cell.replace(
    'public void c(pc5.zr6', 'public void c(gd5.ss6').replace('ad1.z0', 'vd1.z0').replace('utils.j2', 'utils.n2')
# The 8078 declaration is generated separately so reflection sees the exact selected host inventory.
checks = (ROOT / 'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java').read_text()
with tempfile.TemporaryDirectory(prefix='nice-balance-8080-') as temp:
    work = Path(temp)
    cp = ':'.join(map(str, [work, classes, *deps]))
    core = list((ROOT / 'core/src/main/java').rglob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, core)], check=True, cwd=work)
    kotlin = [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/features/balance/CustomBalanceFeature.kt',
              *list((ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/balance').glob('*.kt'))]
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(work), *map(str, kotlin)], check=True, cwd=work)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work),
                    str(ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java')], check=True, cwd=work)
    for profile in ('8078', '8080'):
        current = dict(fixtures)
        if profile == '8078':
            current['com/tencent/mm/plugin/mall/ui/MallWalletSectionCellView.java'] = cell
            text = checks.replace('basicBehavior();failuresAndCapacity();coexistence();coexistenceFailureRollback();cleanupFailureAndRaces();boundedState();',
                                  'basicBehavior();failuresAndCapacity();cleanupFailureAndRaces();boundedState();')
        else:
            text = checks.replace('registry.apply(values, 3180)', 'registry.apply(values, environment())').replace(
                'registry.apply(values,3180)', 'registry.apply(values, environment())').replace('pc5.zr6', 'gd5.ss6').replace(
                'ad1.z0', 'vd1.z0').replace('utils.j2', 'utils.n2').replace('exact 3180', 'exact 3220')
            # Existing suites that install automatic payment consumers retain their own 8078 regressions.
            text = text.replace('basicBehavior();failuresAndCapacity();coexistence();coexistenceFailureRollback();cleanupFailureAndRaces();boundedState();',
                                'admission();basicBehavior();failuresAndCapacity();cleanupFailureAndRaces();boundedState();')
            text = text.replace('public static void main(String[] arguments)', '''private static com.nice.mm.core.feature.FeatureEnvironment environment() {
                return com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(
                    com.nice.mm.core.host.HostProfile.V8080_3220);
            }
            private static void admission() throws Exception {
                var errors = new java.util.ArrayList<Throwable>();
                try(var services = new RuntimeServices(api(), errors::add)) {
                    var owner = new FeatureContext[1];
                    try(var registry = registry(services, errors, owner)) {
                        var values = new java.util.HashMap<String,Object>(SCHEMA.defaults());
                        configure(values, 7, "fixed", "1.00");
                        registry.apply(values, new com.nice.mm.core.feature.FeatureEnvironment(
                            com.nice.mm.core.host.HostProfile.V8080_3220, java.util.Set.of(com.nice.mm.core.host.HostCapability.DEX)));
                        check(nativeHooks.isEmpty() && owner[0] == null, "Missing balance capability refuses before installer");
                        registry.apply(values, new com.nice.mm.core.feature.FeatureEnvironment(
                            com.nice.mm.core.host.HostProfile.UNKNOWN, java.util.Set.of(com.nice.mm.core.host.HostCapability.values())));
                        check(nativeHooks.isEmpty() && owner[0] == null, "UNKNOWN refuses even with all contracts");
                        clean(services);
                    }
                }
                System.out.println("PASS 3220 missing-capability/UNKNOWN pre-install admission");
            }
            public static void main(String[] arguments)''')
        check_file = work / 'fixtures/com/nice/mm/runtime/CustomBalanceRuntimeChecks.java'
        current['com/nice/mm/runtime/CustomBalanceRuntimeChecks.java'] = text
        paths = []
        for name, contents in current.items():
            path = work / 'fixtures' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(contents)
            paths.append(path)
        paths.extend(ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in
                     ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True, cwd=work)
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work),
                        '-cp', '/tmp/join-json-20240303.jar:' + cp, 'com.nice.mm.runtime.CustomBalanceRuntimeChecks'],
                       check=True, timeout=90, cwd=work)
        print('PASS balance ' + profile + ' current production overlay; explicit Android/API102/native fixtures', flush=True)
